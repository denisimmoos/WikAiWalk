package app.wikaiwalk.photo

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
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
import androidx.compose.material3.Icon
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
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import app.wikaiwalk.R
import app.wikaiwalk.ai.problemAction
import app.wikaiwalk.ai.problemText
import app.wikaiwalk.core.ai.AiService
import app.wikaiwalk.core.photo.Guess
import app.wikaiwalk.core.photo.Thing
import app.wikaiwalk.core.places.Place
import app.wikaiwalk.core.weather.Degrees
import app.wikaiwalk.core.weather.Weather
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
import app.wikaiwalk.ui.name
import app.wikaiwalk.ui.softShadow
import app.wikaiwalk.wiki.PlaceItem
import app.wikaiwalk.wiki.distanceText
import app.wikaiwalk.wiki.whereabouts

class WhichPlaceActions(
    val onAsk: () -> Unit,
    val onChooseYourself: () -> Unit,
    val onChoose: (Place) -> Unit,
    /** It is this object. */
    val onObject: (Thing) -> Unit,
    /** The AI took it for a wrong object. */
    val onSomethingElse: () -> Unit,
    /** Among the objects, with what the AI has seen. */
    val onKeepObject: (String) -> Unit,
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
    /** Its spot on the main map. Null when nobody knows where the photo was taken. */
    val onShowOnMap: (() -> Unit)?,
)

/** What the photo says about its place. */
sealed interface PhotoSpot {
    /** Taken just now with the app, or it has a place already. */
    data object NotNeeded : PhotoSpot
    data object Unknown : PhotoSpot
    class Known(val around: AroundPhoto, val map: @Composable (Modifier) -> Unit) : PhotoSpot
}

/** "What is this?" The AI is only asked after a tap, and the user has the last word. */
@Composable
fun WhichPlaceScreen(
    photo: ShownPhoto,
    look: Look,
    /** Open on the map. One tap keeps the photo with it. */
    open: Place?,
    /** Around the photo, or else around the user, the nearest first. */
    places: List<Place>,
    spot: PhotoSpot,
    service: AiService,
    hasKey: Boolean,
    /** From the user. Null while the photo has none. */
    ownName: String?,
    /** It comes a moment after the photo. */
    weather: Weather?,
    degrees: Degrees?,
    thumbnail: suspend (Article) -> ImageBitmap?,
    actions: WhichPlaceActions,
) {
    val scroll = rememberScrollState()
    LaunchedEffect(look) { scroll.scrollTo(0) }
    val known = spot as? PhotoSpot.Known
    Column(Modifier.fillMaxSize().background(Color.White).safeDrawingPadding()) {
        Column(Modifier.weight(1f).verticalScroll(scroll).padding(bottom = 20.dp), Arrangement.spacedBy(14.dp)) {
            PhotoHeader(photo, isLarge = look is Look.Looking || look is Look.Done, isLooking = look is Look.Looking, service, actions.onBack, actions.onShowOnMap)
            Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp), Arrangement.spacedBy(10.dp)) {
                if (weather != null) WeatherLine(weather, degrees)
                when (look) {
                    Look.Looking -> Unit
                    Look.NotAsked -> {
                        Heading(stringResource(R.string.photo_which))
                        open?.let { Quiet(stringResource(R.string.photo_save_to, it.article.name())) { actions.onChoose(it) } }
                        if (known != null) {
                            SmallText(stringResource(R.string.photo_spot))
                            known.map(Modifier.fillMaxWidth().height(170.dp))
                            if (photo.isGone) Text(stringResource(R.string.photo_gone))
                        } else {
                            if (spot == PhotoSpot.Unknown && !photo.isGone) Hint(stringResource(R.string.photo_no_spot), stringResource(R.string.photo_no_spot_text))
                            if (photo.isGone) Text(stringResource(R.string.photo_gone)) else AskAi(false, hasKey, service, actions)
                        }
                        Choice(stringResource(if (known != null) R.string.photo_spot_places else R.string.photo_or_choose), places, known, thumbnail, actions)
                    }
                    Look.ChooseYourself -> {
                        Heading(stringResource(R.string.photo_which))
                        Choice(stringResource(R.string.photo_choose_place), places, known, thumbnail, actions)
                    }
                    Look.NoPicture -> {
                        Message(stringResource(R.string.photo_failed_title), stringResource(R.string.photo_gone))
                        Choice(stringResource(R.string.photo_choose_place), places, known, thumbnail, actions)
                    }
                    is Look.Failed -> {
                        Message(
                            stringResource(R.string.photo_ai_failed),
                            problemText(look.why.problem, look.why.detail, service),
                            problemAction(look.why.problem, actions.onOpenKey, actions.onOpenUsage, actions.onOpenSettings),
                            MessageAction(stringResource(R.string.ai_again), actions.onAsk),
                        )
                        Choice(stringResource(R.string.photo_choose_place), places, known, thumbnail, actions)
                    }
                    is Look.Done -> if ((look.guess as? Guess.Found)?.isFar == true) {
                        FarAway(look.guess, actions)
                        Choice(stringResource(if (known != null) R.string.photo_spot_places else R.string.photo_or_choose), places, known, thumbnail, actions)
                    } else {
                        Answer(look.guess, known != null, ownName, actions)
                    }
                }
            }
        }
        // The list is the first choice, and it can be long.
        if (known != null && look == Look.NotAsked && !photo.isGone) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp), Arrangement.spacedBy(6.dp)) { AskAi(true, hasKey, service, actions) }
        }
    }
}

/** With [isLast], the user can choose from the sights around the photo first. */
@Composable
private fun AskAi(isLast: Boolean, hasKey: Boolean, service: AiService, actions: WhichPlaceActions) {
    if (!hasKey) {
        SmallText(stringResource(R.string.photo_no_key, service.title))
        Pill(stringResource(R.string.ai_open_key), actions.onOpenKey)
    } else if (isLast) {
        Quiet(stringResource(R.string.photo_ask_not_sure), actions.onAsk)
        SmallText(stringResource(R.string.photo_ask_these, service.title))
    } else {
        Yellow(stringResource(R.string.photo_ask), actions.onAsk)
        SmallText(stringResource(R.string.photo_ask_text, service.title))
    }
}

@Composable
private fun Hint(title: String, text: String) = Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium, color = Brand.YellowSoft) {
    Row(Modifier.padding(horizontal = 14.dp, vertical = 12.dp), Arrangement.spacedBy(12.dp)) {
        Icon(painterResource(R.drawable.ic_no_place), contentDescription = null, Modifier.size(24.dp), tint = Brand.Navy)
        Column {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(text, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
private fun PhotoHeader(photo: ShownPhoto, isLarge: Boolean, isLooking: Boolean, service: AiService, onBack: () -> Unit, onShowOnMap: (() -> Unit)?) {
    val screen = LocalWindowInfo.current.containerDpSize
    val height = screen.height * if (isLarge) 0.45f else 0.3f
    Box(Modifier.fillMaxWidth().padding(start = 10.dp, end = 10.dp, top = 10.dp).height(height).clip(MaterialTheme.shapes.large).background(Brand.Bubble).leadsToMap(onShowOnMap)) {
        photo.picture?.let { Image(it, stringResource(R.string.photo_yours), Modifier.fillMaxSize(), contentScale = if (isLarge) ContentScale.Fit else ContentScale.Crop) }
        RoundButton(R.drawable.ic_back, stringResource(R.string.back), onBack, Modifier.padding(8.dp), iconColor = Brand.Navy, isRaised = true)
        ShowOnMap(onShowOnMap)
        if (isLooking) Surface(Modifier.align(Alignment.BottomCenter).padding(16.dp).softShadow().semantics { liveRegion = LiveRegionMode.Polite }, shape = CircleShape, color = Color.White) {
            Row(Modifier.padding(horizontal = 18.dp, vertical = 12.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
                CircularProgressIndicator(Modifier.size(20.dp), color = Brand.Navy, strokeWidth = 3.dp)
                Text(stringResource(R.string.photo_looking, service.title), style = MaterialTheme.typography.titleSmall)
            }
        }
    }
}

/** A tap on the photo does the same as its button [ShowOnMap]. */
@Composable
fun Modifier.leadsToMap(onShowOnMap: (() -> Unit)?) =
    if (onShowOnMap == null) this else clickable(onClickLabel = stringResource(R.string.photo_on_map), onClick = onShowOnMap)

@Composable
fun BoxScope.ShowOnMap(onShowOnMap: (() -> Unit)?) {
    if (onShowOnMap != null) FloatingPill(R.drawable.ic_place, stringResource(R.string.photo_on_map), onShowOnMap, Modifier.align(Alignment.TopEnd).padding(8.dp))
}

@Composable
private fun Heading(text: String) = Text(text, Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineMedium)

@Composable
private fun Yellow(text: String, onClick: () -> Unit) = BigButton(text, onClick, Modifier.fillMaxWidth(), Brand.Yellow, Brand.Navy)

@Composable
private fun Quiet(text: String, onClick: () -> Unit) = BigButton(text, onClick, Modifier.fillMaxWidth(), Brand.Bubble, Brand.Navy)

@Composable
private fun Choice(title: String, places: List<Place>, known: PhotoSpot.Known?, thumbnail: suspend (Article) -> ImageBitmap?, actions: WhichPlaceActions) {
    if (places.isEmpty()) {
        SmallText(
            stringResource(
                when {
                    known == null -> R.string.photo_no_places
                    known.around.isSearching -> R.string.photo_spot_searching
                    known.around.isFailed -> R.string.photo_spot_failed
                    else -> R.string.photo_spot_empty
                },
            ),
            Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        )
    } else {
        Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)
        for (place in places.take(MOST_PLACES)) key(place.article.key) {
            PlaceItem(place, actions.onChoose, thumbnail, note = if (known != null) fromSpot(place) else null, imageSize = DpSize(76.dp, 56.dp))
        }
    }
    actions.onKeep?.let { Pill(stringResource(R.string.photo_keep), it) }
}

/** Not "on your left", because the user is somewhere else now. */
@Composable
private fun fromSpot(place: Place) = stringResource(R.string.photo_spot_distance, distanceText(place))

/** Where the photo was taken, by its position. */
@Composable
private fun Street(street: Place, actions: WhichPlaceActions) {
    Text(stringResource(R.string.photo_street, listOfNotNull(street.article.name(), street.sight?.town).joinToString(", ")))
    Yellow(stringResource(R.string.photo_street_open)) { actions.onChoose(street) }
}

/** The AI doesn't know where the user stood, but the app does. The places around there are below. */
@Composable
private fun FarAway(guess: Guess.Found, actions: WhichPlaceActions) {
    SmallText(stringResource(R.string.photo_could_be))
    Heading(guess.place.article.name())
    if (guess.why.isNotEmpty()) Text(guess.why)
    Hint(stringResource(R.string.photo_far, distanceText(guess.place)), stringResource(R.string.photo_far_text))
    guess.street?.let { Street(it, actions) }
    Quiet(stringResource(R.string.photo_far_yes)) { actions.onChoose(guess.place) }
}

@Composable
private fun ColumnScope.Answer(guess: Guess, hasSpot: Boolean, ownName: String?, actions: WhichPlaceActions) {
    when (guess) {
        is Guess.Found -> {
            SmallText(stringResource(R.string.photo_looks_like))
            Heading(guess.place.article.name())
            // Without a position, nobody knows how far it is.
            if (guess.place.distanceMeters > 0) SmallText(if (hasSpot) fromSpot(guess.place) else whereabouts(guess.place))
            Reason(guess.why)
            Yellow(stringResource(R.string.photo_yes)) { actions.onChoose(guess.place) }
            Quiet(stringResource(R.string.photo_no), actions.onChooseYourself)
        }
        is Guess.Object -> {
            SmallText(stringResource(R.string.photo_looks_like))
            Heading(guess.thing.name)
            objectLine(guess.thing).takeIf { it.isNotEmpty() }?.let { SmallText(it) }
            Reason(guess.why, isRead = guess.thing.isNamedOnSign)
            Yellow(stringResource(R.string.photo_yes_object)) { actions.onObject(guess.thing) }
            Quiet(stringResource(R.string.photo_no_object), actions.onSomethingElse)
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
        is Guess.Unknown -> {
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                Image(painterResource(GuideFace.Calm.picture), contentDescription = null, Modifier.size(84.dp))
                Text(stringResource(R.string.photo_unknown), Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.headlineMedium)
            }
            if (guess.why.isNotEmpty()) Text(guess.why)
            if (guess.isObject) {
                Text(
                    buildAnnotatedString {
                        withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) { append(stringResource(R.string.photo_sign)) }
                        append(' ')
                        append(stringResource(R.string.photo_sign_text))
                    },
                )
                Yellow(stringResource(R.string.photo_with_sign), actions.onTakeAnother)
                Quiet(if (ownName == null) stringResource(R.string.photo_keep_object) else stringResource(R.string.name_keep, ownName)) { actions.onKeepObject(guess.why) }
                Pill(stringResource(R.string.photo_is_place), actions.onChooseYourself)
            } else {
                val street = guess.street
                if (street == null) {
                    Text(stringResource(R.string.photo_unknown_text))
                    Yellow(stringResource(R.string.photo_another), actions.onTakeAnother)
                } else {
                    Street(street, actions)
                    Quiet(stringResource(R.string.photo_another), actions.onTakeAnother)
                }
                Quiet(stringResource(R.string.photo_choose_place), actions.onChooseYourself)
            }
        }
    }
}

@Composable
private fun Reason(why: String, isRead: Boolean = false) {
    if (why.isNotEmpty()) Text(why)
    SmallText(stringResource(if (isRead) R.string.photo_can_misread else R.string.photo_can_be_wrong))
}

/** What it is, below its name. */
@Composable
fun objectLine(thing: Thing) = listOfNotNull(thing.line.ifEmpty { null }, stringResource(R.string.photo_named_on_sign).takeIf { thing.isNamedOnSign }).joinToString(", ")

private const val MOST_PLACES = 20
