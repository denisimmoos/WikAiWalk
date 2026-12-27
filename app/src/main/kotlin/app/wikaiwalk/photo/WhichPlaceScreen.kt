package app.wikaiwalk.photo

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import app.wikaiwalk.R
import app.wikaiwalk.ai.problemAction
import app.wikaiwalk.ai.problemText
import app.wikaiwalk.core.ai.AiService
import app.wikaiwalk.core.photo.Guess
import app.wikaiwalk.core.places.Place
import app.wikaiwalk.core.wiki.Article
import app.wikaiwalk.ui.BigButton
import app.wikaiwalk.ui.Brand
import app.wikaiwalk.ui.FloatingPill
import app.wikaiwalk.ui.GuideFace
import app.wikaiwalk.ui.Message
import app.wikaiwalk.ui.MessageAction
import app.wikaiwalk.ui.Pill
import app.wikaiwalk.ui.RoundButton
import app.wikaiwalk.ui.SmallText
import app.wikaiwalk.ui.softShadow
import app.wikaiwalk.wiki.PlaceItem
import app.wikaiwalk.wiki.whereabouts

class WhichPlaceActions(
    val onAsk: () -> Unit,
    val onChooseYourself: () -> Unit,
    val onChoose: (Place) -> Unit,
    /** To the step before, or away. */
    val onBack: () -> Unit,
    /** Null for a photo that has a place already. */
    val onKeep: (() -> Unit)?,
    val onTakeAnother: () -> Unit,
    val onOpenMaps: (Guess.OnlyName) -> Unit,
    val onWebSearch: (Guess.OnlyName) -> Unit,
    val onOpenKey: () -> Unit,
    val onOpenUsage: () -> Unit,
    val onOpenSettings: () -> Unit,
)

/** "Which place is this?" The AI is only asked after a tap, and the user has the last word. */
@Composable
fun WhichPlaceScreen(
    photo: ShownPhoto,
    look: Look,
    /** Open on the map. One tap keeps the photo with it. */
    open: Place?,
    /** The nearest first. */
    places: List<Place>,
    service: AiService,
    hasKey: Boolean,
    thumbnail: suspend (Article) -> ImageBitmap?,
    actions: WhichPlaceActions,
) {
    val scroll = rememberScrollState()
    LaunchedEffect(look) { scroll.scrollTo(0) }
    Column(Modifier.fillMaxSize().background(Color.White).safeDrawingPadding().verticalScroll(scroll).padding(bottom = 20.dp), Arrangement.spacedBy(14.dp)) {
        PhotoHeader(photo, isLarge = look is Look.Looking || look is Look.Done, isLooking = look is Look.Looking, service, actions.onBack)
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp), Arrangement.spacedBy(10.dp)) {
            when (look) {
                Look.Looking -> Unit
                Look.NotAsked -> {
                    Heading(stringResource(R.string.photo_which))
                    open?.let { Quiet(stringResource(R.string.photo_save_to, it.article.title)) { actions.onChoose(it) } }
                    if (photo.isGone) Text(stringResource(R.string.photo_gone)) else if (hasKey) {
                        Yellow(stringResource(R.string.photo_ask), actions.onAsk)
                        SmallText(stringResource(R.string.photo_ask_text, service.title))
                    } else {
                        SmallText(stringResource(R.string.photo_no_key, service.title))
                        Pill(stringResource(R.string.ai_open_key), actions.onOpenKey)
                    }
                    Choice(stringResource(R.string.photo_or_choose), places, thumbnail, actions)
                }
                Look.ChooseYourself -> {
                    Heading(stringResource(R.string.photo_which))
                    Choice(stringResource(R.string.photo_choose_place), places, thumbnail, actions)
                }
                Look.NoPicture -> {
                    Message(stringResource(R.string.photo_failed_title), stringResource(R.string.photo_gone))
                    Choice(stringResource(R.string.photo_choose_place), places, thumbnail, actions)
                }
                is Look.Failed -> {
                    Message(
                        stringResource(R.string.photo_ai_failed),
                        problemText(look.why.problem, look.why.detail, service),
                        problemAction(look.why.problem, actions.onOpenKey, actions.onOpenUsage, actions.onOpenSettings),
                        MessageAction(stringResource(R.string.ai_again), actions.onAsk),
                    )
                    Choice(stringResource(R.string.photo_choose_place), places, thumbnail, actions)
                }
                is Look.Done -> Answer(look.guess, actions)
            }
        }
    }
}

@Composable
private fun PhotoHeader(photo: ShownPhoto, isLarge: Boolean, isLooking: Boolean, service: AiService, onBack: () -> Unit) {
    val screen = LocalWindowInfo.current.containerDpSize
    val height = screen.height * if (isLarge) 0.45f else 0.3f
    Box(Modifier.fillMaxWidth().padding(start = 10.dp, end = 10.dp, top = 10.dp).height(height).clip(MaterialTheme.shapes.large).background(Brand.Bubble)) {
        photo.picture?.let { Image(it, stringResource(R.string.photo_yours), Modifier.fillMaxSize(), contentScale = if (isLarge) ContentScale.Fit else ContentScale.Crop) }
        RoundButton(R.drawable.ic_back, stringResource(R.string.back), onBack, Modifier.padding(8.dp), iconColor = Brand.Navy, isRaised = true)
        if (isLooking) Surface(Modifier.align(Alignment.BottomCenter).padding(16.dp).softShadow().semantics { liveRegion = LiveRegionMode.Polite }, shape = CircleShape, color = Color.White) {
            Row(Modifier.padding(horizontal = 18.dp, vertical = 12.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
                CircularProgressIndicator(Modifier.size(20.dp), color = Brand.Navy, strokeWidth = 3.dp)
                Text(stringResource(R.string.photo_looking, service.title), style = MaterialTheme.typography.titleSmall)
            }
        }
    }
}

@Composable
private fun Heading(text: String) = Text(text, Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineMedium)

@Composable
private fun Yellow(text: String, onClick: () -> Unit) = BigButton(text, onClick, Modifier.fillMaxWidth(), Brand.Yellow, Brand.Navy)

@Composable
private fun Quiet(text: String, onClick: () -> Unit) = BigButton(text, onClick, Modifier.fillMaxWidth(), Brand.Bubble, Brand.Navy)

@Composable
private fun Choice(title: String, places: List<Place>, thumbnail: suspend (Article) -> ImageBitmap?, actions: WhichPlaceActions) {
    if (places.isEmpty()) SmallText(stringResource(R.string.photo_no_places)) else {
        Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)
        for (place in places.take(MOST_PLACES)) key(place.article.key) { PlaceItem(place, actions.onChoose, thumbnail, imageSize = DpSize(76.dp, 56.dp)) }
    }
    actions.onKeep?.let { Pill(stringResource(R.string.photo_keep), it) }
}

@Composable
private fun ColumnScope.Answer(guess: Guess, actions: WhichPlaceActions) {
    when (guess) {
        is Guess.Found -> {
            SmallText(stringResource(R.string.photo_looks_like))
            Heading(guess.place.article.title)
            // Without a position, nobody knows how far it is.
            if (guess.place.distanceMeters > 0) SmallText(whereabouts(guess.place))
            Reason(guess.why)
            Yellow(stringResource(R.string.photo_yes)) { actions.onChoose(guess.place) }
            Quiet(stringResource(R.string.photo_no), actions.onChooseYourself)
        }
        is Guess.OnlyName -> {
            SmallText(stringResource(R.string.photo_looks_like))
            Heading(guess.name)
            if (guess.town.isNotEmpty()) SmallText(guess.town)
            Reason(guess.why)
            Text(stringResource(R.string.photo_only_name))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FloatingPill(R.drawable.ic_google_maps, stringResource(R.string.link_google_maps), { actions.onOpenMaps(guess) })
                FloatingPill(R.drawable.ic_website, stringResource(R.string.link_search), { actions.onWebSearch(guess) })
            }
            Quiet(stringResource(R.string.photo_choose_place), actions.onChooseYourself)
        }
        Guess.Unknown -> {
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                Image(painterResource(GuideFace.Calm.picture), contentDescription = null, Modifier.size(84.dp))
                Text(stringResource(R.string.photo_unknown), Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.headlineMedium)
            }
            Text(stringResource(R.string.photo_unknown_text))
            Yellow(stringResource(R.string.photo_another), actions.onTakeAnother)
            Quiet(stringResource(R.string.photo_choose_place), actions.onChooseYourself)
        }
    }
}

@Composable
private fun Reason(why: String) {
    if (why.isNotEmpty()) Text(why)
    SmallText(stringResource(R.string.photo_can_be_wrong))
}

private const val MOST_PLACES = 20
