package app.wikaiwalk.voice

import android.os.SystemClock
import androidx.annotation.DrawableRes
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import app.wikaiwalk.R
import app.wikaiwalk.core.voice.ReadAlong
import app.wikaiwalk.core.voice.SpokenPlace
import app.wikaiwalk.core.voice.spokenSentence
import app.wikaiwalk.ui.Brand
import app.wikaiwalk.ui.KeepScreenOn
import app.wikaiwalk.ui.Pill
import app.wikaiwalk.ui.SmallText
import app.wikaiwalk.ui.softShadow
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** The story in large letters. The spoken sentence always comes to the same height, unless the user scrolls away from it. */
@Composable
fun ReadAlongText(name: String, words: StoryWords, isSpeaking: Boolean, onRepeat: () -> Unit, onSmaller: () -> Unit, /** For an article of Wikivoyage, which has to be named. */ onOpenVoyage: (() -> Unit)? = null) {
    // Nobody touches the screen while reading, and it would go dark in the middle of a sentence.
    if (isSpeaking) KeepScreenOn()
    val scroll = rememberScrollState()
    val follow = remember { ReadAlong() }
    val spoken = spokenRange(words, isTelling = true)
    var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
    var textTop by remember { mutableFloatStateOf(0f) }
    var isAway by remember { mutableStateOf(false) }
    var isAbove by remember { mutableStateOf(false) }
    val text = remember(words.parts, spoken) { storyText(words, spoken) }
    val place by rememberUpdatedState { layout?.takeIf { it.layoutInput.text.length == text.length && !spoken.isEmpty() }?.let { spokenPlace(it, textTop, spoken, words, scroll) } }
    FollowVoice(follow, scroll, { place() }) { away ->
        // The voice can be above or below what the user reads. Asked here and not while drawing, or each answer would draw it again.
        isAbove = away && place()?.let { it.top < it.scroll } == true
        isAway = away
    }
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().verticalScroll(scroll).padding(horizontal = 20.dp)) {
            Text(name, Modifier.padding(top = 4.dp, bottom = 12.dp).semantics { heading() }, color = Brand.SecondText, style = MaterialTheme.typography.titleMedium)
            Text(
                text,
                Modifier.fillMaxWidth().onPlaced { textTop = it.positionInParent().y },
                color = Brand.SecondText,
                style = readingStyle(),
                onTextLayout = { layout = it },
            )
            SmallText(listOfNotNull(onOpenVoyage?.let { stringResource(R.string.voyage_source) }, stringResource(R.string.disclaimer)).joinToString(" "), Modifier.padding(top = 16.dp, bottom = 12.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Pill(stringResource(R.string.story_repeat), onRepeat)
                Pill(stringResource(R.string.read_along_smaller), onSmaller)
                onOpenVoyage?.let { Pill(stringResource(R.string.voyage_open), it) }
            }
            // Also the last sentence comes up to where the others are.
            val height = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.height.toDp() }
            Spacer(Modifier.height(height * 0.35f))
        }
        if (isAway) LargePill(
            if (isAbove) R.drawable.ic_up else R.drawable.ic_down, stringResource(R.string.read_along_back),
            {
                follow.goBack()
                isAway = false
            },
            Brand.Navy, Color.White, Modifier.align(Alignment.BottomCenter).padding(bottom = 12.dp),
        )
    }
}

/** For reading in the high panel. Somebody with a very large font gets not more than that, or a sentence would fill the panel. */
@Composable
fun readingStyle(): TextStyle {
    val scale = LocalDensity.current.fontScale
    val size = maxOf(LARGE * scale.coerceAtMost(LARGEST), USUAL * scale) / scale
    return MaterialTheme.typography.bodyLarge.copy(fontSize = size.sp, lineHeight = (size * 1.42f).sp)
}

/** The [textTop] is where the text begins in what scrolls. */
internal fun spokenPlace(layout: TextLayoutResult, textTop: Float, spoken: IntRange, words: StoryWords, scroll: ScrollState): SpokenPlace {
    val first = layout.getLineForOffset(spoken.first)
    val last = layout.getLineForOffset(spoken.last)
    // The estimate of the sentence, made finer.
    val part = words.parts.getOrNull(words.part).orEmpty()
    val start = spokenSentence(part, words.progress())
    val length = (start.last - start.first + 1).coerceAtLeast(1)
    val progress = ((words.progress() * part.length - start.first) / length).coerceIn(0f, 1f)
    return SpokenPlace(
        spoken.first, textTop + layout.getLineTop(first), textTop + layout.getLineBottom(last), progress,
        scroll.value, scroll.maxValue, scroll.viewportSize,
    )
}

/** Moves the [scroll] along with the voice, as [follow] decides. Says whether the user is away from it. */
@Composable
internal fun FollowVoice(follow: ReadAlong, scroll: ScrollState, place: () -> SpokenPlace?, onAway: (Boolean) -> Unit) {
    val lifecycle = LocalLifecycleOwner.current
    LaunchedEffect(follow, lifecycle) {
        // Not while the screen is off.
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            var movesItself = false
            // Whoever comes back wants to see what is spoken now, and at once.
            follow.goBack()
            var isFirst = true
            launch {
                snapshotFlow { scroll.isScrollInProgress }.collect { if (it && !movesItself) follow.onUserScroll(SystemClock.elapsedRealtime()) }
            }
            while (true) {
                val now = SystemClock.elapsedRealtime()
                if (scroll.isScrollInProgress) follow.onUserScroll(now)
                val spoken = place()
                if (spoken != null) {
                    onAway(follow.isAway(spoken))
                    follow.target(spoken, now)?.let { target ->
                        movesItself = true
                        // A finger ends this movement, but not the whole following.
                        launch { if (isFirst) scroll.scrollTo(target) else scroll.animateScrollTo(target) }.join()
                        movesItself = false
                    }
                    isFirst = false
                }
                delay(FOLLOW_MILLIS)
            }
        }
    }
}

/** On the text of a story that is told. */
@Composable
fun ReadAlongButton(onClick: () -> Unit) = LargePill(R.drawable.ic_guide_book, stringResource(R.string.read_along), onClick, Brand.Yellow, Brand.Navy)

@Composable
internal fun LargePill(@DrawableRes icon: Int, text: String, onClick: () -> Unit, color: Color, textColor: Color, modifier: Modifier = Modifier) = Surface(
    onClick,
    modifier.softShadow(),
    shape = CircleShape,
    color = color,
) {
    Row(Modifier.heightIn(min = 48.dp).padding(horizontal = 18.dp, vertical = 8.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
        Icon(painterResource(icon), contentDescription = null, Modifier.size(22.dp), tint = textColor)
        Text(text, color = textColor, style = MaterialTheme.typography.titleSmall)
    }
}

private const val LARGE = 22f
private const val USUAL = 16f
private const val LARGEST = 1.3f
private const val FOLLOW_MILLIS = 150L
