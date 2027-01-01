package app.wikaiwalk.map

import android.content.Context
import android.graphics.Bitmap
import android.text.format.DateFormat
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.createFontFamilyResolver
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import app.wikaiwalk.R
import app.wikaiwalk.core.map.MapScreen
import app.wikaiwalk.core.map.MapView
import app.wikaiwalk.core.photo.Spot
import app.wikaiwalk.core.walk.Tour
import app.wikaiwalk.core.walk.Way
import app.wikaiwalk.core.walk.spot
import app.wikaiwalk.ui.Brand
import app.wikaiwalk.ui.labelStyle
import java.time.ZoneId
import java.util.TimeZone

/** For example "10:34", as the phone writes it, in its own time or that of another [zone]. */
fun Context.clockText(millis: Long, zone: ZoneId? = null): String =
    DateFormat.getTimeFormat(this).apply { if (zone != null) timeZone = TimeZone.getTimeZone(zone) }.format(millis)

/** A still map with the way of a [tour] and its places, each with its number and the time when its story began. */
@Composable
fun TourMap(model: MapViewModel, tour: Tour, language: String?, onOpenLicence: (String) -> Unit, modifier: Modifier, creditsStart: Dp = 8.dp, onTapLabel: String? = null, onTap: (() -> Unit)? = null) {
    val context = LocalContext.current
    val writer = rememberTextMeasurer()
    val label = MaterialTheme.typography.labelMedium
    val times = remember(tour.stops) { tour.stops.map { stop -> stop.heardAtMillis?.let { context.clockText(it) } } }
    val description = pluralStringResource(R.plurals.tour_map, tour.stops.size, tour.stops.size)
    StillMap(model, language, onOpenLicence, modifier, viewOf = { tour.view(it) ?: MapView.of(0.0, 0.0, MapView.MIN_ZOOM) }, creditsStart) { view, screen ->
        Canvas(
            Modifier.fillMaxSize().semantics { contentDescription = description }
                .then(if (onTap == null) Modifier else Modifier.clickable(onClickLabel = onTapLabel, onClick = onTap)),
        ) { drawTour(tour, view, screen, writer, label, times) }
    }
}

/** Only the shape of the way, for a list. A real map for each line would be slow. */
@Composable
fun WayPicture(tour: Tour, modifier: Modifier) = Canvas(modifier.clip(MaterialTheme.shapes.small).background(Brand.BlueSoft)) {
    val screen = MapScreen(size.width.toDouble(), size.height.toDouble(), 256.dp.toPx().toDouble())
    val view = tour.view(screen) ?: return@Canvas
    drawWay(tour.way, view, screen)
    for (stop in tour.stops) stop.spot?.let {
        val at = view.onScreen(it, screen)
        drawCircle(Color.White, 5.dp.toPx(), at)
        drawCircle(Brand.Navy, 3.5.dp.toPx(), at)
    }
}

/** The way and the numbered places. Without [times], there are only the numbers. */
private fun DrawScope.drawTour(tour: Tour, view: MapView, screen: MapScreen, writer: TextMeasurer, style: TextStyle, times: List<String?>, hasWay: Boolean = true) {
    if (hasWay) drawWay(tour.way, view, screen)
    val taken = mutableListOf<Rect>()
    // The first ones on top, because that is where people look first.
    for (index in tour.stops.indices.reversed()) {
        val tip = tour.stops[index].spot?.let { view.onScreen(it, screen) } ?: continue
        drawPin(tip, NUMBER_WIDTH, Brand.Navy, symbolColor = Brand.Navy)
        val number = writer.measure("${index + 1}", style.copy(color = Brand.Yellow))
        drawText(number, topLeft = tip - Offset(number.size.width / 2f, headHeight(NUMBER_WIDTH).toPx() + number.size.height / 2f))
        val time = times.getOrNull(index)?.let { writer.measure(it, style.copy(color = Brand.Navy)) } ?: continue
        val box = Size(time.size.width + 10.dp.toPx(), time.size.height + 4.dp.toPx())
        val at = Offset(tip.x - box.width / 2, tip.y + 3.dp.toPx())
        // Two that lie on each other can't be read. The list says all of them.
        if (taken.any { it.overlaps(Rect(at, box)) }) continue
        taken += Rect(at, box)
        val corner = CornerRadius(box.height / 2)
        drawRoundRect(Brand.Navy.copy(alpha = 0.2f), at - Offset(1.dp.toPx(), 0f), Size(box.width + 2.dp.toPx(), box.height + 1.5.dp.toPx()), corner)
        drawRoundRect(Color.White, at, box, corner)
        drawText(time, topLeft = at + Offset(5.dp.toPx(), 2.dp.toPx()))
    }
}

/** A blue line with a white edge and a ring where it begins. Where nobody knows the way, there are dots. [end] is where the user is now. */
internal fun DrawScope.drawWay(way: Way, view: MapView, screen: MapScreen, end: Offset? = null) {
    val lines = way.lines.filter { it.isNotEmpty() }.map { line -> line.map { view.onScreen(it, screen) } }.toMutableList()
    if (lines.isEmpty()) return
    if (end != null) lines[lines.lastIndex] = lines.last() + end
    val gaps = Path()
    for ((before, after) in lines.zipWithNext()) {
        gaps.moveTo(before.last().x, before.last().y)
        gaps.lineTo(after.first().x, after.first().y)
    }
    val dots = PathEffect.dashPathEffect(floatArrayOf(0.1f, 9.dp.toPx()))
    drawPath(gaps, Brand.Blue, style = Stroke(3.5.dp.toPx(), cap = StrokeCap.Round, pathEffect = dots))
    val path = Path()
    val margin = 20.dp.toPx().toDouble()
    for (line in lines) {
        // A long way is mostly outside the screen.
        var isDrawn = false
        for ((from, to) in line.zipWithNext()) {
            val isVisible = screen.mayShow(from.x.toDouble(), from.y.toDouble(), to.x.toDouble(), to.y.toDouble(), margin)
            if (isVisible && !isDrawn) path.moveTo(from.x, from.y)
            if (isVisible) path.lineTo(to.x, to.y)
            isDrawn = isVisible
        }
    }
    drawPath(path, Color.White, style = Stroke(9.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
    drawPath(path, Brand.Blue, style = Stroke(5.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
    val start = lines.first().first()
    drawCircle(Brand.Blue, 7.dp.toPx(), start)
    drawCircle(Color.White, 4.dp.toPx(), start)
}

/** Draws the way and the numbers of a postcard onto the [map] of it. */
fun drawTourOn(map: Bitmap, context: Context, tour: Tour, view: MapView, screen: MapScreen, density: Float, hasWay: Boolean) {
    val scale = Density(density)
    val writer = TextMeasurer(createFontFamilyResolver(context), scale, LayoutDirection.Ltr)
    CanvasDrawScope().draw(scale, LayoutDirection.Ltr, androidx.compose.ui.graphics.Canvas(map.asImageBitmap()), Size(map.width.toFloat(), map.height.toFloat())) {
        drawTour(tour, view, screen, writer, labelStyle, times = emptyList(), hasWay)
    }
}

private fun MapView.onScreen(spot: Spot, screen: MapScreen) = onScreen(spot.latitude, spot.longitude, screen).offset()

private val NUMBER_WIDTH = 38.dp
