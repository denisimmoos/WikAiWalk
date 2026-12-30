package app.wikaiwalk.walk

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.rememberSliderState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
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
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import app.wikaiwalk.R
import app.wikaiwalk.core.Clock
import app.wikaiwalk.core.places.Place
import app.wikaiwalk.core.walk.AutoTour
import app.wikaiwalk.core.walk.NearSights
import app.wikaiwalk.core.walk.TourPhase
import app.wikaiwalk.core.walk.TourState
import app.wikaiwalk.core.walk.TourStop
import app.wikaiwalk.core.walk.TourVisit
import app.wikaiwalk.core.wiki.Article
import app.wikaiwalk.ui.Brand
import app.wikaiwalk.ui.LimitedFont
import app.wikaiwalk.ui.OnHold
import app.wikaiwalk.ui.RoundButton
import app.wikaiwalk.ui.SmallText
import app.wikaiwalk.ui.softShadow
import app.wikaiwalk.wiki.PlaceItem
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

/** Rounded up, so that 0 means that the time is up. */
fun minutesLeft(tour: TourState, nowMillis: Long): Int = ((tour.leftAt(nowMillis) + 59_999) / 60_000).toInt()

/**
 * In place of "Listen" while a tour is on: a clock whose hand goes round once in the time of the tour. What is
 * left is yellow. A tap makes a pause, and holding it stops the tour.
 */
@Composable
fun TourButton(tour: TourState, clock: Clock, onTap: () -> Unit, onStop: () -> Unit, /** Null while nothing is told. */ onSkip: (() -> Unit)?) {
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
    val isPaused = tour.phase == TourPhase.Paused
    val left = stringResource(R.string.tour_minutes, minutesLeft(tour, now))
    val label = stringResource(if (isPaused) R.string.tour_resume else R.string.tour_pause, left)
    val hold = OnHold(stringResource(R.string.tour_stop), onStop)
    // The time and the small button lie above and below it, and don't move the buttons at its side.
    Box(Modifier.size(SIZE), Alignment.Center) {
        Canvas(
            Modifier.size(SIZE).softShadow(8.dp).clip(CircleShape).background(Color.White)
                .combinedClickable(role = Role.Button, onLongClickLabel = hold.label, onLongClick = hold.action, onClick = onTap)
                .semantics { contentDescription = label },
        ) { drawClock(if (tour.wholeMillis > 0) tour.leftAt(now).toFloat() / tour.wholeMillis else 0f, isPaused) }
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
        if (onSkip != null) {
            RoundButton(
                R.drawable.ic_skip, stringResource(R.string.tour_skip), onSkip, Modifier.align(Alignment.BottomCenter).offset(y = SKIP_BELOW),
                iconColor = Brand.Navy, size = 40.dp, isRaised = true, iconSize = 20.dp,
            )
        }
    }
}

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

/** What the panel says while the user walks to the next place. */
@Composable
fun TourWalk(
    tour: TourState,
    /** Null while there is none, or no position. */
    nearest: Place?,
    placeOf: (Article) -> Place,
    onSelect: (Place) -> Unit,
    thumbnail: suspend (Article) -> ImageBitmap?,
) = Column(Modifier.padding(horizontal = 20.dp), Arrangement.spacedBy(12.dp)) {
    Column {
        Text(stringResource(R.string.tour_walk), Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineSmall)
        SmallText(stringResource(if (tour.phase == TourPhase.Paused) R.string.tour_paused else R.string.tour_walk_text))
    }
    if (nearest == null) SmallText(stringResource(R.string.tour_no_place)) else {
        Text(stringResource(R.string.tour_nearest), style = MaterialTheme.typography.titleMedium)
        PlaceItem(nearest, onSelect, thumbnail)
    }
    if (tour.stops.isNotEmpty()) {
        Text(stringResource(R.string.tour_stops), style = MaterialTheme.typography.titleMedium)
        // The last one is what the user has just heard.
        Stops(tour.stops.asReversed(), placeOf, onSelect, thumbnail)
    }
}

/** What the panel says when the time is up, until the user closes it. */
@Composable
fun TourOver(tour: TourState, placeOf: (Article) -> Place, onSelect: (Place) -> Unit, thumbnail: suspend (Article) -> ImageBitmap?, onClose: () -> Unit) =
    Column(Modifier.padding(horizontal = 20.dp), Arrangement.spacedBy(12.dp)) {
        val told = tour.stops.count { it.visit == TourVisit.Told }
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.tour_over), Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineSmall)
                SmallText(pluralStringResource(R.plurals.tour_over_text, told, stringResource(R.string.tour_minutes, (tour.wholeMillis / 60_000).toInt()), told))
            }
            RoundButton(R.drawable.ic_close, stringResource(R.string.close), onClose, color = Brand.Close, iconColor = Brand.Navy)
        }
        Stops(tour.stops, placeOf, onSelect, thumbnail)
    }

@Composable
private fun Stops(stops: List<TourStop>, placeOf: (Article) -> Place, onSelect: (Place) -> Unit, thumbnail: suspend (Article) -> ImageBitmap?) {
    for (stop in stops) key(stop.article.key) {
        val note = when (stop.visit) {
            TourVisit.Now, TourVisit.Told -> R.string.tour_told
            TourVisit.Skipped -> R.string.tour_skipped
            TourVisit.Failed -> R.string.tour_failed
        }
        PlaceItem(placeOf(stop.article), onSelect, thumbnail, note = stringResource(note)) {
            if (stop.visit == TourVisit.Told) Icon(painterResource(R.drawable.ic_check), contentDescription = null, Modifier.size(24.dp), tint = Brand.Green)
        }
    }
}

@Composable
fun TourSetting(minutes: Int, onChange: (Int) -> Unit) = Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    val text = stringResource(R.string.tour_longest, stringResource(R.string.tour_minutes, minutes))
    Text(text)
    // The saved value counts, so the slider always follows it.
    val slider = rememberSliderState(
        value = minutes.toFloat(),
        steps = (AutoTour.LONGEST_MINUTES - AutoTour.SHORTEST_MINUTES) / AutoTour.STEP_MINUTES - 1,
        trackRange = AutoTour.SHORTEST_MINUTES.toFloat()..AutoTour.LONGEST_MINUTES.toFloat(),
    )
    SideEffect { slider.value = minutes.toFloat() }
    Slider(
        state = slider,
        onValueChange = {
            val chosen = (it / AutoTour.STEP_MINUTES).roundToInt() * AutoTour.STEP_MINUTES
            if (chosen != minutes) onChange(chosen)
        },
        modifier = Modifier.semantics { contentDescription = text },
    )
    SmallText(stringResource(R.string.tour_about, NearSights.NEAR_METERS.toInt()))
    SmallText(stringResource(R.string.tour_about_time))
    SmallText(stringResource(R.string.tour_about_costs))
    SmallText(stringResource(R.string.tour_about_battery))
}

private val SIZE = 72.dp
private val TAG_WIDTH = 100.dp

/** Round enough for a finger, and clear of the clock. */
internal val SKIP_BELOW = 50.dp
private const val STEP_MILLIS = 1_000L
