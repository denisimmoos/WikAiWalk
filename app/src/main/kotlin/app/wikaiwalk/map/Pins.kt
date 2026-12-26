package app.wikaiwalk.map

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.wikaiwalk.core.places.Symbol
import app.wikaiwalk.ui.Brand

/** Drawn on a field of 40 x 50, with the tip at 20, 48 and the middle of the head at 20, 19. */
private val PIN by lazy { path("M20 48C14 40 3 31 3 19a17 17 0 1 1 34 0c0 12-11 21-17 29z") }

/** Lines on a field of 24 x 24. */
private val SYMBOLS by lazy {
    mapOf(
        Symbol.Castle to "M4 19V7h4v3h2.5V7h3v3H16V7h4v12zM10.5 19v-4h3v4",
        Symbol.Church to "M12 2.5v5M9.8 4.5h4.4M5 20v-7l7-5.5 7 5.5v7zM10 20v-3.5a2 2 0 0 1 4 0V20",
        Symbol.Square to "M4 20V9l8-5 8 5v11M9 20v-5a3 3 0 0 1 6 0v5",
        Symbol.Building to "M3 20L5 6l7-1 1 15zM15 20l.5-8 5-1 .8 9z",
        Symbol.Beach to "M3 12a9 9 0 0 1 18 0zM12 12v9M12 3v9",
        Symbol.Water to "M2 9c2.5-4 5-4 7 0s4.5 4 6.5 0S20 6 22 9M2 17c2.5-4 5-4 7 0s4.5 4 6.5 0S20 14 22 17",
        Symbol.Park to "M12 3a5.5 5.5 0 0 0-5.3 7A4 4 0 0 0 8 17.5h8a4 4 0 0 0 1.3-7.5A5.5 5.5 0 0 0 12 3zM12 12v9",
        Symbol.Cafe to "M4 8h13v6a5 5 0 0 1-5 5H9a5 5 0 0 1-5-5zM17 10h2a2.5 2.5 0 0 1 0 5h-2",
    ).mapValues { path(it.value) }
}

private fun path(data: String): Path = PathParser().parsePathString(data).toPath()

/** How far the middle of the head is above the tip, for a pin of this [width]. */
internal fun headHeight(width: Dp): Dp = width * (29f / 40f)

/** A pin whose tip stands on the place at [tip]. */
internal fun DrawScope.drawPin(tip: Offset, width: Dp, color: Color, border: Color = Color.White, symbolColor: Color = Color.White, symbol: Symbol = Symbol.Place) {
    val scale = width.toPx() / 40
    withTransform({
        translate(tip.x - 20 * scale, tip.y - 48 * scale)
        scale(scale, scale, Offset.Zero)
    }) {
        // It stands out from the map also where that is white.
        drawPath(PIN, Brand.Navy.copy(alpha = 0.18f), style = Stroke(5.5f, join = StrokeJoin.Round))
        drawPath(PIN, border, style = Stroke(3f, join = StrokeJoin.Round))
        drawPath(PIN, color)
        val lines = SYMBOLS[symbol]
        if (lines == null) {
            drawCircle(symbolColor, 6.5f, Offset(20f, 19f))
        } else {
            withTransform({
                translate(9.2f, 7.6f)
                scale(0.9f, 0.9f, Offset.Zero)
            }) { drawPath(lines, symbolColor, style = Stroke(2.2f, cap = StrokeCap.Round, join = StrokeJoin.Round)) }
        }
    }
}

/** Heard places are turned inside out, so that the difference isn't only a colour. */
internal fun DrawScope.drawSight(tip: Offset, symbol: Symbol, isHeard: Boolean) =
    if (isHeard) drawPin(tip, SIGHT_WIDTH, Color.White, Brand.Blue, Brand.Blue, symbol) else drawPin(tip, SIGHT_WIDTH, Brand.Blue, symbol = symbol)

internal val SIGHT_WIDTH = 36.dp
internal val CHOSEN_WIDTH = 48.dp

/**
 * The user, as on other maps: a blue dot with a white edge, and a beam in the direction [looksTo], in degrees
 * clockwise from the top of the screen. Without a direction there is only the dot.
 */
internal fun DrawScope.drawYou(at: Offset, looksTo: Double?) {
    if (looksTo != null) {
        val reach = BEAM_LENGTH.toPx()
        rotate(looksTo.toFloat(), at) {
            // Android counts from the right, so the top is at -90.
            drawArc(
                Brush.radialGradient(0.15f to Brand.You.copy(alpha = 0.65f), 1f to Color.Transparent, center = at, radius = reach),
                startAngle = -90f - BEAM_DEGREES / 2, sweepAngle = BEAM_DEGREES, useCenter = true,
                topLeft = at - Offset(reach, reach), size = Size(reach * 2, reach * 2),
            )
        }
    }
    val dot = DOT_RADIUS.toPx()
    drawCircle(Brand.Navy.copy(alpha = 0.2f), dot + 4.dp.toPx(), at)
    drawCircle(Color.White, dot + 3.dp.toPx(), at)
    drawCircle(Brand.You, dot, at)
}

private val DOT_RADIUS = 8.dp
private val BEAM_LENGTH = 52.dp
private const val BEAM_DEGREES = 64f
