package app.wikaiwalk.walk

import android.content.res.Resources
import android.graphics.Bitmap
import androidx.annotation.DrawableRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.wikaiwalk.R
import app.wikaiwalk.core.location.Distances
import app.wikaiwalk.core.location.walkedLength
import app.wikaiwalk.core.photo.Photo
import app.wikaiwalk.core.places.YourPlace
import app.wikaiwalk.core.walk.Tour
import app.wikaiwalk.map.WayPicture
import app.wikaiwalk.map.clockText
import app.wikaiwalk.photo.ShownPhoto
import app.wikaiwalk.photo.title
import app.wikaiwalk.settings.SubScreen
import app.wikaiwalk.ui.BigButton
import app.wikaiwalk.ui.Brand
import app.wikaiwalk.ui.CheckCard
import app.wikaiwalk.ui.LimitedFont
import app.wikaiwalk.ui.LocalDistances
import app.wikaiwalk.ui.Message
import app.wikaiwalk.ui.MessageAction
import app.wikaiwalk.ui.Pill
import app.wikaiwalk.ui.RoundButton
import app.wikaiwalk.ui.SmallText
import app.wikaiwalk.ui.Tick
import app.wikaiwalk.ui.dateText
import app.wikaiwalk.ui.name
import app.wikaiwalk.ui.number
import app.wikaiwalk.ui.walkedText
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlinx.coroutines.launch
import app.wikaiwalk.core.weather.Degrees
import app.wikaiwalk.photo.OpenWeatherSource
import app.wikaiwalk.photo.ShortWeather

/** The one that the user has given, or one that says what it is and where. */
fun Resources.tourName(tour: Tour): String = tour.name ?: tour.town?.let { getString(if (tour.isAutomatic) R.string.tour_in else R.string.walk_in, it) }
    ?: getString(if (tour.isAutomatic) R.string.tour_title else R.string.walk_mine)

/** For example "1.0 km, 1,370 steps, 60 min". */
fun Resources.tourFigures(tour: Tour, distances: Distances): String = listOfNotNull(
    walkedText(tour.meters, distances),
    tour.steps?.let { getQuantityString(R.plurals.steps, it, it) },
    getString(R.string.tour_minutes, tour.minutes),
    // No unit stands alone in the next line.
).joinToString(", ") { it.replace(' ', '\u00A0') }

@Composable
private fun dayText(day: LocalDate): String = when (ChronoUnit.DAYS.between(day, LocalDate.now())) {
    0L -> stringResource(R.string.today)
    1L -> stringResource(R.string.yesterday)
    else -> dateText(day)
}

private val Tour.day: LocalDate get() = Instant.ofEpochMilli(startedAtMillis).atZone(ZoneId.systemDefault()).toLocalDate()

class TourActions(
    val onChoose: (Tour) -> Unit,
    val onOpen: (Tour) -> Unit,
    val onRename: (Tour) -> Unit,
    val onRemove: (Tour) -> Unit,
    val onSend: (Tour) -> Unit,
    val onPlace: (YourPlace) -> Unit,
)

/** All tours and walks. The [chosen] one is on the map at the top, with its places. */
@Composable
fun TourHistory(tours: List<Tour>, chosen: Tour?, degrees: Degrees?, actions: TourActions, map: @Composable (Tour, Modifier) -> Unit) = Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
    if (chosen == null) {
        Text(stringResource(R.string.tours_none))
        SmallText(stringResource(R.string.tours_private))
        return@Column
    }
    val top = remember { BringIntoViewRequester() }
    val scope = rememberCoroutineScope()
    var shown by rememberSaveable { mutableIntStateOf(SHOWN) }
    map(chosen, Modifier.fillMaxWidth().bringIntoViewRequester(top).heightIn(min = MAP_HEIGHT, max = MAP_HEIGHT))
    DayTitle(chosen.day)
    ChosenTour(chosen, degrees, actions)
    val others = tours.filter { it.id != chosen.id }
    var day: LocalDate? = chosen.day.takeIf { chosen.id == tours.first().id }
    for (tour in others.take(shown)) key(tour.id) {
        if (tour.day != day) DayTitle(tour.day)
        day = tour.day
        TourRow(tour) {
            actions.onChoose(tour)
            // The map is far above, when the user has scrolled down.
            scope.launch { top.bringIntoView() }
        }
    }
    if (others.size > shown) Pill(stringResource(R.string.tours_older), { shown += SHOWN })
    SmallText(stringResource(R.string.tours_private))
}

@Composable
private fun DayTitle(day: LocalDate) = Text(dayText(day), Modifier.semantics { heading() }, color = Brand.SecondText, style = MaterialTheme.typography.titleSmall)

@Composable
private fun ChosenTour(tour: Tour, degrees: Degrees?, actions: TourActions) = Surface(
    Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium, color = Brand.BlueSoft, contentColor = Brand.Text, border = BorderStroke(2.dp, Brand.Blue),
) {
    val resources = LocalResources.current
    val name = resources.tourName(tour)
    Column(Modifier.padding(start = 14.dp, end = 6.dp, top = 6.dp, bottom = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).clickable(onClickLabel = stringResource(R.string.tour_open), role = Role.Button) { actions.onOpen(tour) }.padding(vertical = 6.dp)) {
                Text(name, style = MaterialTheme.typography.titleMedium)
                SmallText(aboutText(tour))
            }
            RoundButton(R.drawable.ic_pencil, stringResource(R.string.tour_rename), { actions.onRename(tour) }, color = Color.Transparent, iconColor = Brand.Navy)
            RoundButton(R.drawable.ic_delete, stringResource(R.string.tour_delete, name), { actions.onRemove(tour) }, color = Color.Transparent, iconColor = Brand.Red)
        }
        tour.stops.forEachIndexed { index, stop -> StopLine(index + 1, stop, degrees) { actions.onPlace(stop) } }
        if (tour.stops.any { it.weather != null }) OpenWeatherSource(Brand.SecondText)
        BigButton(stringResource(R.string.tour_share), { actions.onSend(tour) }, Modifier.fillMaxWidth().padding(top = 8.dp, end = 8.dp), Brand.Yellow, Brand.Navy, icon = R.drawable.ic_share)
    }
}

/** What it was, unless the name says that already, and how long. */
@Composable
private fun aboutText(tour: Tour): String {
    val resources = LocalResources.current
    val kind = stringResource(if (tour.isAutomatic) R.string.tour_title else R.string.walk_kind)
    return listOfNotNull(kind.takeIf { it != resources.tourName(tour) }, resources.tourFigures(tour, LocalDistances.current)).joinToString(", ")
}

/** The number is that on the map. */
@Composable
private fun StopLine(number: Int, stop: YourPlace, degrees: Degrees?, onClick: () -> Unit) = Row(
    Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick).heightIn(min = 40.dp).padding(end = 8.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically,
) {
    Number(number)
    // Beside large letters, the name would have no room.
    val isBelow = LocalDensity.current.fontScale > 1.3f
    Column(Modifier.weight(1f).padding(vertical = if (isBelow) 6.dp else 0.dp)) {
        Text(stop.article.name(), style = MaterialTheme.typography.bodyMedium)
        if (isBelow) Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) { WhenHeard(stop, degrees) }
    }
    if (!isBelow) WhenHeard(stop, degrees)
}

/** The weather and the time. */
@Composable
private fun WhenHeard(stop: YourPlace, degrees: Degrees?) {
    stop.weather?.let { ShortWeather(it, degrees) }
    stop.heardAtMillis?.let { SmallText(LocalContext.current.clockText(it)) }
}

@Composable
private fun Number(number: Int) = LimitedFont {
    Box(Modifier.widthIn(min = 22.dp).heightIn(min = 22.dp).background(Brand.Navy, MaterialTheme.shapes.extraLarge).padding(horizontal = 5.dp), Alignment.Center) {
        Text("$number", color = Brand.Yellow, style = MaterialTheme.typography.labelMedium)
    }
}

@Composable
private fun TourRow(tour: Tour, onChoose: () -> Unit) = Row(
    Modifier.fillMaxWidth().clip(MaterialTheme.shapes.small).clickable(role = Role.Button, onClick = onChoose), Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
) {
    val resources = LocalResources.current
    WayPicture(tour, Modifier.size(76.dp, 56.dp))
    Column(Modifier.weight(1f)) {
        Text(resources.tourName(tour), style = MaterialTheme.typography.titleMedium)
        SmallText(aboutText(tour))
    }
    Icon(painterResource(R.drawable.ic_next), contentDescription = null, Modifier.size(20.dp), tint = Brand.Navy)
}

/** The photos of a tour, and what a tap on one does. */
class TourPhotos(val all: List<Photo>, val thumbnail: suspend (Photo) -> ShownPhoto, val onOpen: (Photo) -> Unit)

/** One tour on a page of its own: its map, what it was, and its places. [head] and [buttons] say why the user sees it. */
@Composable
fun TourPage(
    tour: Tour,
    @DrawableRes closeIcon: Int,
    onClose: () -> Unit,
    photos: TourPhotos,
    map: @Composable (Tour, Modifier) -> Unit,
    head: @Composable ColumnScope.() -> Unit,
    buttons: @Composable ColumnScope.() -> Unit,
    place: @Composable (YourPlace) -> Unit,
) = BoxWithConstraints(Modifier.fillMaxSize().background(Color.White).safeDrawingPadding()) {
    val content = @Composable { modifier: Modifier ->
        Column(modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 12.dp), Arrangement.spacedBy(12.dp)) {
            head()
            Figures(tour, photos.all.size)
            buttons()
            if (tour.stops.isNotEmpty() || photos.all.isNotEmpty()) {
                val title = if (photos.all.isEmpty()) R.string.tour_places else if (tour.stops.isEmpty()) R.string.places_photos else R.string.tour_places_photos
                Text(stringResource(title), Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)
            }
            if (photos.all.isNotEmpty()) PhotoRow(photos.all, photos.thumbnail) { photo, picture -> PhotoButton(photo, picture) { photos.onOpen(photo) } }
            for (stop in tour.stops) key(stop.article.key) { place(stop) }
            if (tour.stops.any { it.weather != null }) OpenWeatherSource(Brand.SecondText)
        }
    }
    val picture = @Composable { modifier: Modifier ->
        Box(modifier.padding(horizontal = 8.dp)) {
            map(tour, Modifier.fillMaxSize())
            RoundButton(closeIcon, stringResource(R.string.close), onClose, Modifier.padding(6.dp), iconColor = Brand.Navy, isRaised = true)
        }
    }
    if (maxWidth > maxHeight) Row {
        picture(Modifier.weight(1f).fillMaxHeight())
        content(Modifier.weight(1f).fillMaxHeight())
    } else Column {
        picture(Modifier.fillMaxWidth().weight(0.42f))
        content(Modifier.fillMaxWidth().weight(0.58f))
    }
}

/** What was walked and seen, side by side. */
@Composable
private fun Figures(tour: Tour, photos: Int) = Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium, color = Brand.Bubble) {
    val length = walkedLength(tour.meters, LocalDistances.current)
    val isMiles = LocalDistances.current == Distances.Miles
    LimitedFont {
        Row(Modifier.padding(vertical = 10.dp, horizontal = 4.dp)) {
            val one = Modifier.weight(1f)
            Figure("${tour.minutes}", stringResource(R.string.figure_min), one)
            Figure(length.number(), stringResource(if (isMiles) R.string.figure_mi else R.string.figure_km), one)
            tour.steps?.let { Figure(String.format(Locale.ENGLISH, "%,d", it), pluralStringResource(R.plurals.figure_steps, it), one) }
            Figure("${tour.stops.size}", pluralStringResource(R.plurals.figure_places, tour.stops.size), one)
            if (photos > 0) Figure("$photos", pluralStringResource(R.plurals.figure_photos, photos), one)
        }
    }
}

@Composable
private fun Figure(number: String, unit: String, modifier: Modifier) = Column(modifier.semantics(mergeDescendants = true) {}, horizontalAlignment = Alignment.CenterHorizontally) {
    Text(number, maxLines = 1, softWrap = false, style = MaterialTheme.typography.titleMedium)
    Text(unit, color = Brand.SecondText, maxLines = 1, softWrap = false, style = MaterialTheme.typography.bodySmall)
}

@Composable
internal fun PhotoRow(photos: List<Photo>, thumbnail: suspend (Photo) -> ShownPhoto, one: @Composable (Photo, ShownPhoto) -> Unit) =
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
        for (photo in photos) key(photo.id) {
            val shown by produceState(ShownPhoto(), photo.address) { value = thumbnail(photo) }
            one(photo, shown)
        }
    }

@Composable
private fun PhotoButton(photo: Photo, shown: ShownPhoto, onClick: () -> Unit) = Picture(photo, shown, Modifier.clickable(role = Role.Button, onClick = onClick))

@Composable
internal fun Picture(photo: Photo, shown: ShownPhoto, modifier: Modifier) = Box(Modifier.size(84.dp, 64.dp).clip(MaterialTheme.shapes.small).background(Brand.Bubble).then(modifier)) {
    val label = stringResource(R.string.photo_of, photo.title())
    shown.picture?.let { Image(it, label, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
}

/** Shows what is sent, and lets the user leave out some of it. */
@Composable
fun TourCardScreen(
    wish: CardWish,
    card: Bitmap?,
    hasFailed: Boolean,
    /** The [card] shows what the user wishes now. */
    isReady: Boolean,
    photos: TourPhotos,
    onChange: (CardWish.() -> CardWish) -> Unit,
    onTick: (Photo) -> Unit,
    onSend: () -> Unit,
    onAgain: () -> Unit,
    onClose: () -> Unit,
) = SubScreen(
    stringResource(R.string.tour_card_title), onClose, icon = null,
    footer = {
        BigButton(
            stringResource(if (isReady || hasFailed) R.string.tour_card_send else R.string.photos_preparing), onSend, Modifier.fillMaxWidth(), Brand.Yellow, Brand.Navy,
            enabled = isReady, icon = R.drawable.ic_send,
        )
    },
) {
    val name = LocalResources.current.tourName(wish.tour)
    if (hasFailed) Message(stringResource(R.string.postcard_failed_title), stringResource(R.string.postcard_failed), MessageAction(stringResource(R.string.area_try_again), onAgain))
    Box(Modifier.fillMaxWidth().background(Brand.Bubble, MaterialTheme.shapes.medium).padding(12.dp).heightIn(min = 220.dp), Alignment.Center) {
        if (card != null) Image(remember(card) { card.asImageBitmap() }, stringResource(R.string.postcard_of, name), Modifier.widthIn(max = 260.dp), contentScale = ContentScale.FillWidth)
        else if (!hasFailed) SmallText(stringResource(R.string.tour_card_drawing))
    }
    if (wish.tour.stops.isNotEmpty()) CheckCard(stringResource(R.string.tour_card_links), pluralStringResource(R.plurals.tour_card_links_text, wish.tour.stops.size, wish.tour.stops.size), wish.hasLinks) { onChange { copy(hasLinks = it) } }
    // The postcard of a tour has none (Denis).
    if (!wish.tour.isAutomatic && photos.all.isNotEmpty()) {
        CheckCard(stringResource(R.string.tour_card_photos), stringResource(R.string.tour_card_photos_text, TourViewModel.MOST_PHOTOS), wish.hasPhotos && wish.photos.isNotEmpty()) {
            if (wish.photos.isEmpty()) onTick(photos.all.first()) else onChange { copy(hasPhotos = it) }
        }
        if (wish.hasPhotos && photos.all.size > 1) PhotoRow(photos.all, photos.thumbnail) { photo, shown ->
            val isTicked = photo in wish.photos
            Box {
                Picture(photo, shown, Modifier.toggleable(isTicked, isTicked || wish.photos.size < TourViewModel.MOST_PHOTOS, Role.Checkbox) { onTick(photo) })
                Tick(isTicked, Modifier.align(Alignment.TopEnd).padding(4.dp), Color.White, Brand.FieldBorder)
            }
        }
    }
    // Without any place, the way is all there is.
    if (wish.tour.stops.isNotEmpty() && wish.tour.way.spots.size > 1) CheckCard(stringResource(R.string.tour_card_way), stringResource(R.string.tour_card_way_text), wish.hasWay) { onChange { copy(hasWay = it) } }
}

private val MAP_HEIGHT = 200.dp

/** So many in the list at first. */
private const val SHOWN = 30
