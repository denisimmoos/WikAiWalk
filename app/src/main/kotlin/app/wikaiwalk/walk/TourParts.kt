package app.wikaiwalk.walk

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import app.wikaiwalk.R
import app.wikaiwalk.core.Clock
import app.wikaiwalk.core.places.Place
import app.wikaiwalk.core.settings.GlobalSettings
import app.wikaiwalk.core.walk.AutoTour
import app.wikaiwalk.core.walk.NearSights
import app.wikaiwalk.core.walk.SkyWatch
import app.wikaiwalk.core.walk.Tour
import app.wikaiwalk.core.walk.TourPhase
import app.wikaiwalk.core.walk.TourState
import app.wikaiwalk.core.walk.TourStop
import app.wikaiwalk.core.walk.TourVisit
import app.wikaiwalk.core.wiki.Article
import app.wikaiwalk.photo.OpenWeatherSource
import app.wikaiwalk.photo.degreesText
import app.wikaiwalk.settings.MinutesSlider
import app.wikaiwalk.settings.SwitchRow
import app.wikaiwalk.ui.BigButton
import app.wikaiwalk.ui.Brand
import app.wikaiwalk.ui.LimitedFont
import app.wikaiwalk.ui.OnHold
import app.wikaiwalk.ui.RoundButton
import app.wikaiwalk.ui.SmallText
import app.wikaiwalk.ui.lengthText
import app.wikaiwalk.ui.readAloud
import app.wikaiwalk.ui.softShadow
import app.wikaiwalk.ui.walkedText
import app.wikaiwalk.wiki.PlaceItem
import kotlinx.coroutines.delay

/** Rounded up, so that 0 means that the time is up. */
fun minutesLeft(tour: TourState, nowMillis: Long): Int = ((tour.leftAt(nowMillis) + 59_999) / 60_000).toInt()

/** The time of the tour, which goes on while somebody looks. */
@Composable
private fun rememberNow(tour: TourState, clock: Clock): Long {
    var now by remember { mutableLongStateOf(clock.nowMillis()) }
    val owner = LocalLifecycleOwner.current
    LaunchedEffect(tour.phase, tour.sinceMillis) {
        owner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                now = clock.nowMillis()
                if (tour.phase != TourPhase.Running) break
                delay(STEP_MILLIS)
            }
        }
    }
    return now
}

class TourButtonActions(
    val onTap: () -> Unit,
    val onStop: () -> Unit,
    /** Null while nothing is told. */
    val onSkip: (() -> Unit)?,
    /** Null unless a place is told that the user has tapped. */
    val onEndVisit: (() -> Unit)?,
    val onMore: () -> Unit,
    val onLess: () -> Unit,
)

/**
 * In place of "Listen" while a tour is on: a clock whose hand goes round once in the time of the tour. What is
 * left is yellow. A tap makes a pause, and holding it stops the tour. In the last minutes, buttons below it give
 * [step] minutes more, or take them away again. Without [hasSmallButtons], nothing lies below it.
 */
@Composable
fun TourButton(tour: TourState, clock: Clock, step: Int, actions: TourButtonActions, hasSmallButtons: Boolean = true) {
    val now = rememberNow(tour, clock)
    val isPaused = tour.phase == TourPhase.Paused
    val left = stringResource(R.string.tour_minutes, minutesLeft(tour, now))
    val label = stringResource(if (isPaused) R.string.tour_resume else R.string.tour_pause, left)
    val hold = OnHold(stringResource(R.string.tour_stop), actions.onStop)
    // The time and the small buttons lie above and below it, and don't move the buttons at its side.
    Box(Modifier.size(SIZE), Alignment.Center) {
        Canvas(
            Modifier.size(SIZE).softShadow(8.dp).clip(CircleShape).background(Color.White)
                .combinedClickable(role = Role.Button, onLongClickLabel = hold.label, onLongClick = hold.action, onClick = actions.onTap)
                .semantics { contentDescription = label },
            // More time than the clock has makes it full.
        ) { drawClock(if (tour.wholeMillis > 0) (tour.leftAt(now).toFloat() / tour.wholeMillis).coerceAtMost(1f) else 0f, isPaused) }
        LimitedFont {
            Row(
                Modifier.align(Alignment.TopCenter).offset(y = (-26).dp).requiredWidth(TAG_WIDTH).clearAndSetSemantics {},
                Arrangement.Center,
            ) {
                Row(Modifier.background(Brand.Navy, CircleShape).padding(horizontal = 9.dp, vertical = 2.dp), Arrangement.spacedBy(3.dp), Alignment.CenterVertically) {
                    if (isPaused) Icon(painterResource(R.drawable.ic_play), contentDescription = null, Modifier.size(13.dp), tint = Color.White)
                    Text(left, color = Color.White, maxLines = 1, softWrap = false, style = MaterialTheme.typography.labelSmall)
                }
            }
        }
        // Three have no room in the middle, because the edge of the screen is near.
        val hasThree = actions.onSkip != null && tour.isAdding
        if (hasSmallButtons) Row(
            Modifier.align(if (hasThree) Alignment.BottomEnd else Alignment.BottomCenter).offset(y = SKIP_BELOW).wrapContentWidth(if (hasThree) Alignment.End else Alignment.CenterHorizontally, unbounded = true),
        ) {
            // On a very narrow screen, four would cover the button at the left. "Skip" does nearly the same then.
            val isGuideThere = actions.onEndVisit != null && !(hasThree && LocalConfiguration.current.screenWidthDp < 360)
            if (isGuideThere) actions.onEndVisit?.let { EndVisitButton(it) }
            actions.onSkip?.let { RoundButton(R.drawable.ic_skip, stringResource(R.string.tour_skip), it, iconColor = Brand.Navy, size = 40.dp, isRaised = true, iconSize = 20.dp) }
            if (tour.canAdd) {
                val canReduce = tour.addedMinutes > 0
                // It stands there from the first tap on, so that the other one never moves below the finger.
                if (tour.isAdding || actions.onSkip == null) RoundButton(
                    R.drawable.ic_minus, stringResource(R.string.tour_less, step), actions.onLess, Modifier.semantics { if (!canReduce) disabled() },
                    iconColor = if (canReduce) Brand.Navy else Brand.Grip, size = 40.dp, isRaised = true, iconSize = 20.dp,
                )
                RoundButton(R.drawable.ic_plus, stringResource(R.string.tour_more, step), actions.onMore, color = Brand.Yellow, iconColor = Brand.Navy, size = 40.dp, isRaised = true, iconSize = 20.dp)
            }
            // As wide as the guide, so that the others stay where they are when it comes and goes.
            if (isGuideThere && !hasThree) Spacer(Modifier.width(LocalMinimumInteractiveComponentSize.current))
        }
    }
}

/** The guide with a stop sign: enough of the place that the user has tapped. */
@Composable
private fun EndVisitButton(onClick: () -> Unit) {
    val label = stringResource(R.string.tour_end_visit)
    Box(Modifier.minimumInteractiveComponentSize().clickable(interactionSource = null, indication = null, role = Role.Button, onClick = onClick).semantics { contentDescription = label }) {
        Box(Modifier.size(40.dp).softShadow().background(Color.White, CircleShape).padding(2.dp).clip(CircleShape).background(Brand.Yellow)) {
            // Only the head, as there is no room for more.
            Image(painterResource(R.drawable.guide_calm), contentDescription = null, Modifier.fillMaxSize().graphicsLayer {
                scaleX = HEAD_SCALE
                scaleY = HEAD_SCALE
                translationY = size.height * 0.13f
            })
        }
        Box(Modifier.align(Alignment.TopEnd).offset(x = 4.dp, y = (-3).dp).size(16.dp).background(Color.White, CircleShape).padding(2.dp).background(Brand.Red, CircleShape), Alignment.Center) {
            Box(Modifier.size(5.dp).background(Color.White))
        }
    }
}

/** On the card of a place in the last minutes. The guide says nothing as long as the story goes on. */
@Composable
fun lastMinutesText(tour: TourState, clock: Clock, step: Int): String {
    val left = minutesLeft(tour, rememberNow(tour, clock))
    return when {
        tour.addedMinutes > 0 -> stringResource(R.string.tour_added_whole, tour.addedMinutes)
        left == 0 -> stringResource(R.string.tour_time_up, step)
        else -> stringResource(R.string.tour_last_minutes, left, step)
    }
}

/** Draws the way of a walk. While it does, it shows how long the way of the [drawn] walk is. */
@Composable
fun WayButton(drawn: Tour?, onHold: OnHold, onClick: () -> Unit) = Row(verticalAlignment = Alignment.CenterVertically) {
    if (drawn == null) {
        RoundButton(R.drawable.ic_feet, stringResource(R.string.way_start), onClick, color = Brand.Blue, border = 3.dp, isRaised = true, onHold = onHold, iconSize = 26.dp)
        return@Row
    }
    val text = listOfNotNull(walkedText(drawn.meters), drawn.steps?.let { pluralStringResource(R.plurals.steps, it, it) }).joinToString(" · ")
    LimitedFont {
        Text(
            text, Modifier.semantics { contentDescription = text.readAloud() }.background(Brand.Navy, CircleShape).padding(horizontal = 10.dp, vertical = 5.dp),
            color = Color.White, maxLines = 1, softWrap = false, style = MaterialTheme.typography.labelMedium,
        )
    }
    RoundButton(R.drawable.ic_stop, stringResource(R.string.way_stop), onClick, color = Brand.Navy, border = 3.dp, isRaised = true, onHold = onHold, iconSize = 20.dp)
}

/** The number and its °C stay on one line, as there is little room beside the picture. */
fun noteOf(heard: String, weather: String?) = listOfNotNull(heard, weather?.replace(" °", "\u00A0°")).joinToString(", ")

/** During an automatic tour. */
@Composable
fun TourFeetButton(onHold: OnHold, onClick: () -> Unit) =
    RoundButton(R.drawable.ic_feet, stringResource(R.string.tour_feet), onClick, color = Brand.Blue, border = 3.dp, isRaised = true, onHold = onHold, iconSize = 26.dp)

/** [left] goes from 1 to 0. */
private fun DrawScope.drawClock(left: Float, isPaused: Boolean) {
    val face = size.minDimension / 2 - 4.dp.toPx()
    val yellow = if (isPaused) lerp(Brand.Yellow, Color.White, 0.5f) else Brand.Yellow
    val lines = if (isPaused) Brand.FieldBorder else Brand.Navy
    drawCircle(Brand.Bubble, face)
    val turned = 360 * (1 - left)
    drawArc(yellow, turned - 90, 360 - turned, useCenter = true, topLeft = center - Offset(face, face), size = Size(face * 2, face * 2))
    for (hour in 0 until 12) rotate(hour * 30f) {
        val isLong = hour % 3 == 0
        drawLine(lines, center - Offset(0f, face * 0.95f), center - Offset(0f, face * if (isLong) 0.78f else 0.86f), (if (isLong) 2.dp else 1.4.dp).toPx(), StrokeCap.Round)
    }
    rotate(turned) { drawLine(lines, center, center - Offset(0f, face * 0.72f), 4.dp.toPx(), StrokeCap.Round) }
    drawCircle(lines, 4.5.dp.toPx())
}

/** What the panel says while the user walks where they like. */
@Composable
fun TourWalk(
    tour: TourState,
    clock: Clock,
    /** The last words of the guide. */
    said: String,
    step: Int,
    /** For example "0.8 km, 1,180 steps". Null at the very beginning. */
    walked: String?,
    /** Places around that are not on the tour yet. */
    around: List<Place>,
    placeOf: (Article) -> Place,
    onSelect: (Place) -> Unit,
    thumbnail: suspend (Article) -> ImageBitmap?,
    onMore: () -> Unit,
    onNoMore: () -> Unit,
    /** In words, for example "Cloudy, 12 °C". */
    weatherOf: (Article) -> String?,
    // The small buttons below the clock reach into the panel.
) = Column(Modifier.padding(horizontal = 20.dp).padding(top = if (tour.canAdd) 52.dp else 0.dp), Arrangement.spacedBy(12.dp)) {
    tour.says?.let { line ->
        GuideBubble(said)
        if (line.isQuestion) {
            val left = minutesLeft(tour, rememberNow(tour, clock))
            BigButton(stringResource(R.string.tour_more, step), onMore, Modifier.fillMaxWidth(), Brand.Yellow, Brand.Navy, icon = R.drawable.ic_plus)
            BigButton(if (left > 0) stringResource(R.string.tour_no_more, left) else stringResource(R.string.tour_no_more_now), onNoMore, Modifier.fillMaxWidth(), Brand.Bubble, Brand.Navy)
        }
    }
    if (tour.addedMinutes > 0) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.tour_added_minutes, tour.addedMinutes), Modifier.alignByBaseline(), style = MaterialTheme.typography.titleLarge)
        SmallText(stringResource(R.string.tour_added), Modifier.alignByBaseline())
    }
    Column {
        Text(stringResource(R.string.tour_walk), Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineSmall)
        SmallText(
            stringResource(
                when {
                    tour.phase == TourPhase.Paused -> R.string.tour_paused
                    tour.addedMinutes > 0 -> R.string.tour_asks_again
                    else -> R.string.tour_walk_text
                },
            ),
        )
    }
    if (around.isEmpty()) SmallText(stringResource(R.string.tour_no_place))
    for (place in around) key(place.article.key) { PlaceItem(place, onSelect, thumbnail, imageSize = SMALL_PICTURE) }
    if (tour.stops.isNotEmpty() || walked != null) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.tour_stops), Modifier.weight(1f).alignByBaseline(), style = MaterialTheme.typography.titleMedium)
            walked?.let { SmallText(it, Modifier.alignByBaseline()) }
        }
        // The last one is what the user has just heard.
        Stops(tour.stops.asReversed(), placeOf, onSelect, thumbnail, weatherOf)
    }
    // Once for all of it.
    if (tour.says?.kind?.usesWeather == true || tour.stops.any { weatherOf(it.article) != null }) OpenWeatherSource(Brand.SecondText)
}

@Composable
private fun GuideBubble(text: String) = Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }, Arrangement.spacedBy(8.dp), Alignment.Bottom) {
    Image(painterResource(R.drawable.guide_hello), contentDescription = null, Modifier.size(56.dp))
    Surface(Modifier.weight(1f), shape = MaterialTheme.shapes.large, color = Brand.BlueSoft, contentColor = Brand.Text) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(painterResource(R.drawable.ic_voice), contentDescription = null, Modifier.size(16.dp), tint = Brand.BlueText)
                Text(stringResource(R.string.tour_guide_says), color = Brand.BlueText, style = MaterialTheme.typography.labelMedium)
            }
            Text(text, style = MaterialTheme.typography.bodyLarge)
        }
    }
}

/** What the panel says when the time is up and nothing was heard, until the user closes it. */
@Composable
fun TourOver(tour: TourState, placeOf: (Article) -> Place, onSelect: (Place) -> Unit, thumbnail: suspend (Article) -> ImageBitmap?, onClose: () -> Unit, walkOn: @Composable () -> Unit) =
    Column(Modifier.padding(horizontal = 20.dp), Arrangement.spacedBy(12.dp)) {
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.tour_over), Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineSmall)
                SmallText(stringResource(R.string.tour_over_nothing))
            }
            RoundButton(R.drawable.ic_close, stringResource(R.string.close), onClose, color = Brand.Close, iconColor = Brand.Navy)
        }
        walkOn()
        Stops(tour.stops, placeOf, onSelect, thumbnail)
    }

@Composable
private fun Stops(stops: List<TourStop>, placeOf: (Article) -> Place, onSelect: (Place) -> Unit, thumbnail: suspend (Article) -> ImageBitmap?, weatherOf: (Article) -> String? = { null }) {
    for (stop in stops) key(stop.article.key) {
        val note = when (stop.visit) {
            TourVisit.Now, TourVisit.Told -> R.string.tour_told
            TourVisit.Waiting -> R.string.tour_waiting
            TourVisit.Skipped -> R.string.tour_skipped
            TourVisit.Failed -> R.string.tour_failed
        }
        PlaceItem(placeOf(stop.article), onSelect, thumbnail, note = noteOf(stringResource(note), weatherOf(stop.article)), imageSize = SMALL_PICTURE) {
            if (stop.visit == TourVisit.Told) Icon(painterResource(R.drawable.ic_check), contentDescription = null, Modifier.size(24.dp), tint = Brand.Green)
        }
    }
}

/** For all profiles or for one (Denis). */
@Composable
internal fun TourLength(longest: Int, adds: Int, onLongest: (Int) -> Unit, onAdds: (Int) -> Unit) {
    MinutesSlider(R.string.tour_longest, longest, AutoTour.SHORTEST_MINUTES..AutoTour.LONGEST_MINUTES step AutoTour.STEP_MINUTES, onLongest)
    MinutesSlider(R.string.tour_adds, adds, AutoTour.LEAST_ADDED_MINUTES..AutoTour.MOST_ADDED_MINUTES step AutoTour.ADDED_STEP_MINUTES, onAdds)
}

@Composable
fun TourSetting(global: GlobalSettings, hasStepCounter: Boolean, countsSteps: Boolean, onCountSteps: (Boolean) -> Unit, onChange: (GlobalSettings) -> Unit) = Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    TourLength(global.tourMinutes, global.tourAddsMinutes, { onChange(global.copy(tourMinutes = it)) }) { onChange(global.copy(tourAddsMinutes = it)) }
    if (hasStepCounter) SwitchRow(stringResource(R.string.steps_count), countsSteps, onCountSteps)
    SmallText(stringResource(if (hasStepCounter) R.string.steps_count_text else R.string.steps_missing))
    SmallText(stringResource(R.string.tour_about, lengthText(NearSights.NEAR_METERS)))
    SmallText(stringResource(R.string.tour_about_time))
    SmallText(stringResource(R.string.tour_about_sky, degreesText(LocalContext.current, SkyWatch.HOT_CELSIUS.toDouble(), global.degrees)))
    SmallText(stringResource(R.string.tour_about_costs))
    SmallText(stringResource(R.string.tour_about_battery))
}

private val SIZE = 72.dp
private val TAG_WIDTH = 100.dp
private val SMALL_PICTURE = DpSize(76.dp, 56.dp)

/** Round enough for a finger, and clear of the clock. */
internal val SKIP_BELOW = 50.dp

/** The guide without the shoulders. */
private const val HEAD_SCALE = 1.36f
private const val STEP_MILLIS = 1_000L
