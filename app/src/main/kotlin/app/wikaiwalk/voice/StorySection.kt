package app.wikaiwalk.voice

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.semantics.role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import app.wikaiwalk.R
import app.wikaiwalk.ai.aiMessage
import app.wikaiwalk.ai.problemAction
import app.wikaiwalk.ai.problemText
import app.wikaiwalk.ai.reason
import app.wikaiwalk.core.ai.AiProblem
import app.wikaiwalk.core.ai.GuideSources
import app.wikaiwalk.core.search.FactsState
import app.wikaiwalk.core.settings.Profile
import app.wikaiwalk.core.sights.HoursState
import app.wikaiwalk.core.voice.AiState
import app.wikaiwalk.core.voice.StoryProblem
import app.wikaiwalk.core.voice.StoryState
import app.wikaiwalk.core.voice.spokenSentence
import app.wikaiwalk.core.wiki.Article
import app.wikaiwalk.legal.ReportLine
import app.wikaiwalk.search.Details
import app.wikaiwalk.search.Source
import app.wikaiwalk.settings.SpeedPills
import app.wikaiwalk.translate.TranslatedByGoogle
import app.wikaiwalk.ui.Brand
import app.wikaiwalk.ui.Message
import app.wikaiwalk.ui.MessageAction
import app.wikaiwalk.ui.Pill
import app.wikaiwalk.ui.RoundButton
import app.wikaiwalk.ui.SmallText
import app.wikaiwalk.ui.name
import java.util.Locale
import kotlin.math.min
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first

/** What the user can do with a story. */
class StoryActions(
    val onPause: () -> Unit,
    val onResume: () -> Unit,
    val onRepeat: () -> Unit,
    val onStop: () -> Unit,
    val onSpeed: (Float) -> Unit,
    val onTellAgain: (Article) -> Unit,
    val onOpenKey: () -> Unit,
    val onOpenSettings: () -> Unit,
    val onOpenUsage: () -> Unit,
    val onInstallVoice: () -> Unit,
    val onOpenGoogleTranslate: () -> Unit,
)

/** The text of the story, with the sentence that is spoken now. */
class StoryWords(
    val parts: List<String>,
    /** The number of the part that is spoken. */
    val part: Int,
    /** How much of the part is spoken, from 0 to 1. */
    val progress: () -> Float,
)

/** Why there is no story, or another one than expected. */
@Composable
fun StoryNotices(state: StoryState, ai: AiState, actions: StoryActions, onReport: ((List<String>) -> Unit)? = null) {
    ai.problem?.takeIf { ai.isNews }?.let { AiMessage(it, ai, readsPlainArticle = (state as? StoryState.Failed)?.problem != StoryProblem.NoAi, actions) { (state as? StoryState.About)?.let { actions.onTellAgain(it.article) } } }
    if (state is StoryState.Failed) Failure(state, ai, actions.onInstallVoice, onReport)
}

/** While the user looks at something else, the story can be stopped from here. */
@Composable
fun StoryBar(state: StoryState.About, actions: StoryActions, onOpen: (Article) -> Unit) {
    if (state is StoryState.Finished || state is StoryState.Failed) return
    val title = when (state) {
        is StoryState.Speaking -> R.string.story_speaking
        is StoryState.Paused -> R.string.story_paused
        else -> R.string.story_preparing
    }
    Surface(shape = MaterialTheme.shapes.medium, color = Brand.Bubble) {
        Row(Modifier.fillMaxWidth().padding(6.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
            when (state) {
                is StoryState.Speaking -> RoundButton(R.drawable.ic_pause, stringResource(R.string.story_pause), actions.onPause, color = Brand.Yellow, iconColor = Brand.Navy)
                is StoryState.Paused -> RoundButton(R.drawable.ic_listen, stringResource(R.string.story_resume), actions.onResume, color = Brand.Yellow, iconColor = Brand.Navy)
                else -> CircularProgressIndicator(Modifier.padding(10.dp).size(24.dp), color = Brand.Navy, strokeWidth = 3.dp)
            }
            Text(
                stringResource(title, state.article.name()),
                Modifier.weight(1f).heightIn(min = 48.dp).clickable(role = Role.Button) { onOpen(state.article) }.wrapContentHeight(),
                overflow = TextOverflow.Ellipsis,
                maxLines = 2,
                style = MaterialTheme.typography.titleSmall,
            )
            RoundButton(R.drawable.ic_close, stringResource(R.string.story_stop), actions.onStop, iconColor = Brand.Navy)
        }
    }
}

/** On the card of the place that the story is about. */
@Composable
fun StorySection(
    state: StoryState.About,
    ai: AiState,
    chosen: Profile,
    speed: Float,
    words: StoryWords,
    actions: StoryActions,
    hours: HoursState? = null,
    facts: FactsState? = null,
    /** Null while reports can't be sent. */
    onReport: (() -> Unit)? = null,
    /** What moves along with the voice. */
    scroll: StoryScroll? = null,
) {
    if (state is StoryState.Failed) return // The notices have its text.
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (words.parts.isEmpty()) {
            Text(stringResource(R.string.story_preparing, state.article.name()), color = Brand.SecondText)
        } else {
            SpokenText(words, isTelling = state is StoryState.Speaking || state is StoryState.Paused, scroll)
        }
        Details(hours, facts)
        if (words.parts.isNotEmpty() && !state.article.isObject) SmallText(stringResource(R.string.disclaimer))
        if (ai.isRetold) {
            ReportLine(retoldText(ai, state.article), R.string.report_story, onReport.takeIf { words.parts.isNotEmpty() })
            ai.sources?.let { GuideSourcesText(it) }
            if (chosen.id != ai.profile?.id) {
                Pill(stringResource(R.string.story_tell_for, chosen.name), { actions.onTellAgain(state.article) }, color = Brand.Yellow)
            }
        } else {
            ai.translatedFrom?.let { TranslatedByGoogle(it, state.article.facts == null, actions.onOpenGoogleTranslate) }
            ai.problem?.takeIf { !ai.isNews }?.let {
                SmallText(stringResource(R.string.ai_still_plain) + " " + problemText(it, ai.detail, ai.service))
                Pill(stringResource(R.string.ai_again), { actions.onTellAgain(state.article) }, color = Brand.Yellow)
            }
        }
        if (state is StoryState.Preparing) return@Column
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Pill(stringResource(R.string.story_repeat), {
                // The button is below the text, and the voice begins at its top.
                scroll?.goBack()
                actions.onRepeat()
            })
            Pill(stringResource(R.string.story_stop), actions.onStop)
            SpeedPills(speed, actions.onSpeed)
        }
        SmallText(stringResource(R.string.story_speed, speed))
    }
}

/** Where the spoken sentence is in the whole text, or nothing. */
@Composable
fun spokenRange(words: StoryWords, isTelling: Boolean): IntRange {
    var spoken by remember { mutableStateOf(IntRange.EMPTY) }
    val part = words.parts.getOrNull(words.part).orEmpty()
    // The player doesn't say where it is, so it is asked. This ends with the screen.
    val lifecycle = LocalLifecycleOwner.current
    LaunchedEffect(part, isTelling, lifecycle) {
        // Not while the screen is off and the story goes on.
        if (isTelling) lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                spoken = spokenSentence(part, words.progress())
                delay(LOOK_MILLIS)
            }
        }
    }
    if (!isTelling || spoken.isEmpty() || spoken.last >= part.length) return IntRange.EMPTY
    val start = words.parts.take(words.part).sumOf { it.length + 1 }
    return start + spoken.first..start + spoken.last
}

/** The whole text with its [spoken] sentence in dark and bold. */
fun storyText(words: StoryWords, spoken: IntRange) = buildAnnotatedString {
    append(words.parts.joinToString(" "))
    if (!spoken.isEmpty()) addStyle(SpanStyle(Brand.Text, fontWeight = FontWeight.SemiBold), spoken.first, spoken.last + 1)
}

/** The spoken sentence is dark and bold, the rest is grey. */
@Composable
private fun SpokenText(words: StoryWords, isTelling: Boolean, scroll: StoryScroll?) {
    val spoken = spokenRange(words, isTelling)
    val text = storyText(words, spoken)
    if (scroll != null && isTelling) FollowStory(scroll, text.length, spoken, words)
    Text(
        text,
        Modifier.onPlaced { scroll?.text = it },
        color = if (isTelling) Brand.SecondText else Brand.Text,
        onTextLayout = { scroll?.layout = it },
    )
}

internal const val LOOK_MILLIS = 300L

/** The numbers are for testing: how soon the voice starts, and what a story costs. */
@Composable
private fun retoldText(ai: AiState, article: Article): String {
    val source = stringResource(
        when {
            ai.isGuide && article.isObject -> R.string.object_told
            ai.isGuide -> R.string.guide_told
            article.facts == null -> R.string.story_retold
            else -> R.string.story_retold_facts
        },
        ai.profile?.name.orEmpty(),
    )
    val usage = ai.usage ?: return source
    if (ai.isSaved) return source + " " + stringResource(R.string.story_saved)
    return source + " " + stringResource(R.string.story_numbers, (ai.firstWordsMillis ?: 0) / 1000f, usage.tokensIn, usage.tokensOut)
}

/** Where the guide has looked, or why it hasn't. */
@Composable
private fun GuideSourcesText(sources: GuideSources) {
    Column {
        val problem = sources.problem
        val text = when {
            problem == AiProblem.NoKey -> stringResource(if (sources.urls.isEmpty()) R.string.guide_no_key else R.string.guide_no_key_wikipedia)
            problem != null -> stringResource(R.string.search_failed) + " " + problemText(problem, sources.detail, sources.service) + " " +
                stringResource(if (sources.urls.isEmpty()) R.string.guide_only_ai else R.string.guide_only_wikipedia)
            sources.urls.isEmpty() -> stringResource(R.string.search_nothing) + " " + stringResource(R.string.guide_only_ai)
            else -> stringResource(R.string.guide_read)
        }
        SmallText(text)
        for (url in sources.urls) Source(url, sources.foundAtMillis)
    }
}

@Composable
private fun AiMessage(problem: AiProblem, ai: AiState, readsPlainArticle: Boolean, actions: StoryActions, onAgain: () -> Unit) {
    val reason = problemText(problem, ai.detail, ai.service)
    val texts = aiMessage(ai.isRetold, readsPlainArticle, ai.isGuide)
    val again = MessageAction(stringResource(R.string.ai_again), onAgain)
    Message(
        stringResource(texts.title),
        reason + " " + stringResource(texts.text),
        problemAction(problem, actions.onOpenKey, actions.onOpenUsage, actions.onOpenSettings),
        again,
        onGuide = again.copy(label = stringResource(R.string.ai_again_guide)),
    )
}

@Composable
private fun Failure(state: StoryState.Failed, ai: AiState, onInstallVoice: () -> Unit, onReport: ((List<String>) -> Unit)?) {
    when (state.problem) {
        StoryProblem.NoText -> Message(
            stringResource(R.string.story_no_text_title, state.article.name()),
            stringResource(R.string.story_no_text),
        )
        StoryProblem.NoVoice -> Message(
            stringResource(R.string.story_no_voice_title),
            stringResource(R.string.story_no_voice, Locale.forLanguageTag(state.language).displayLanguage),
            MessageAction(stringResource(R.string.story_install_voice), onInstallVoice),
        )
        StoryProblem.NoAi -> Unit // The message about the AI says it all.
        StoryProblem.VoiceFailed -> Message(
            stringResource(R.string.story_voice_failed_title),
            stringResource(R.string.story_voice_failed),
        )
    }
    if (state.text.isNotEmpty()) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(state.article.name(), style = MaterialTheme.typography.titleMedium)
            for (paragraph in state.text) Text(paragraph)
            if (ai.isRetold) ReportLine(retoldText(ai, state.article), R.string.report_story, onReport?.let { { it(state.text) } })
        }
    }
}
