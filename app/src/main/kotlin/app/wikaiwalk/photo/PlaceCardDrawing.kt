package app.wikaiwalk.photo

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.text.StaticLayout
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.core.graphics.createBitmap
import app.wikaiwalk.R
import app.wikaiwalk.core.places.Symbol
import app.wikaiwalk.map.CHOSEN_WIDTH
import app.wikaiwalk.map.drawPin
import app.wikaiwalk.ui.Brand
import kotlin.math.roundToInt

/** What is on the postcard of a place. */
class PlaceCard(
    /** Null when there is none, and then the guide waves. */
    val photo: Bitmap?,
    /** With the place in its middle, [PlaceCardDrawing.HALF] wide. Null when its position is nobody's business. */
    val map: Bitmap?,
    val symbol: Symbol,
    val text: PostcardText,
    /** For example "The story, 1:48". Null when nobody tells it. */
    val story: String?,
    /** One source below the other. */
    val sources: String,
    /** The text or the story. */
    val isTranslated: Boolean,
)

/** Draws a place like a postcard: the picture on the left half, the map and the links on the right one. */
class PlaceCardDrawing(private val context: Context) {
    private val parts = CardParts(context)

    fun draw(card: PlaceCard): Bitmap {
        val photo = card.photo
        val isTall = photo != null && photo.height > photo.width
        val pictureHeight = when {
            photo == null -> GUIDE_HEIGHT
            else -> (HALF * photo.height.toDouble() / photo.width).roundToInt().coerceIn(FLATTEST, TALLEST)
        }
        val moment = card.text.moment
        val title = parts.lines(card.text.title, 69f, Brand.Navy, isBold = true, most = 3, width = HALF)
        val stamp = momentLines(context, moment)?.let { parts.Stamp(it, moment, 45f, HALF) }
        val sender = parts.Sender(HALF, 42f)
        val sources = parts.lines(card.sources, 29f, Brand.SecondText, most = 6, width = HALF)
        val badges = parts.Badges(moment.weather != null, card.isTranslated, space = 18)
        fun about(most: Int) = card.text.about?.let { parts.lines(it, 48f, Brand.Text, most = most, width = HALF) }
        fun textHeight(about: StaticLayout?) = 30 + title.height + (stamp?.let { 16 + it.height } ?: 0) + (about?.let { 28 + it.height } ?: 0)
        val foot = 30 + sender.height + 20 + sources.height + badges.height

        // Next to a tall photo stands all the rest. A long text gives way, so that no half stays empty.
        val about = if (!isTall) about(4) else about((4 downTo 2).firstOrNull { LEAST_MAP + textHeight(about(it)) + foot <= pictureHeight } ?: 2)
        val left = pictureHeight + if (isTall) 0 else textHeight(about)
        val right = foot + if (isTall) textHeight(about) else 0
        val inner = maxOf(left, right + LEAST_MAP)
        val mapHeight = inner - right

        val picture = createBitmap(WIDTH, inner + 2 * EDGE)
        val canvas = Canvas(picture)
        canvas.drawColor(android.graphics.Color.WHITE)
        canvas.drawRect(WIDTH / 2 - 1.5f, EDGE.toFloat(), WIDTH / 2 + 1.5f, (EDGE + inner).toFloat(), Paint().apply { color = Brand.Track.toArgb() })

        fun drawText(x: Int, from: Int): Int {
            var y = from + 30
            canvas.put(title, x, y)
            y += title.height
            if (stamp != null) {
                stamp.draw(canvas, x, y + 16)
                y += 16 + stamp.height
            }
            if (about != null) {
                canvas.put(about, x, y + 28)
                y += 28 + about.height
            }
            return y
        }

        val place = Rect(EDGE, EDGE, EDGE + HALF, EDGE + pictureHeight)
        if (photo == null) canvas.drawGuide(place) else canvas.drawWhole(photo, place)
        card.story?.let { canvas.drawStory(it, place, hasFace = photo != null) }
        if (!isTall) drawText(EDGE, EDGE + pictureHeight)

        canvas.drawMap(card, Rect(RIGHT, EDGE, RIGHT + HALF, EDGE + mapHeight))
        var y = EDGE + mapHeight
        if (isTall) y = drawText(RIGHT, y)
        y += 30
        sender.draw(canvas, RIGHT, y)
        y += sender.height + 20
        canvas.put(sources, RIGHT, y)
        badges.draw(canvas, RIGHT, y + sources.height)
        return picture
    }

    /** Nothing is cut off. A panorama and a very tall picture get a soft ground around them. */
    private fun Canvas.drawWhole(photo: Bitmap, place: Rect) {
        val scale = minOf(place.width().toFloat() / photo.width, place.height().toFloat() / photo.height)
        val width = (photo.width * scale).roundToInt()
        val height = (photo.height * scale).roundToInt()
        drawRect(place, Paint().apply { color = Brand.Bubble.toArgb() })
        val left = place.left + (place.width() - width) / 2
        val top = place.top + (place.height() - height) / 2
        drawBitmap(photo, null, Rect(left, top, left + width, top + height), parts.smooth)
    }

    private fun Canvas.drawGuide(place: Rect) {
        drawRect(place, Paint().apply { shader = LinearGradient(0f, place.top.toFloat(), 0f, place.bottom.toFloat(), Brand.AskOpen.toArgb(), Brand.BlueSoft.toArgb(), Shader.TileMode.CLAMP) })
        val side = place.height() * 4 / 5
        save()
        clipRect(place)
        parts.icon(R.drawable.guide_hello)?.let { put(it, place.right - side - 24, place.bottom - side, side) }
        restore()
    }

    private fun Canvas.drawStory(text: String, place: Rect, hasFace: Boolean) {
        val words = parts.lines(text, 45f, Brand.Navy, isBold = true, most = 1, width = HALF - 200)
        val start = if (hasFace) 114 else 42
        val pill = RectF(place.left + 30f, place.bottom - 138f, place.left + 30f + start + words.getLineWidth(0) + 42f, place.bottom - 30f)
        drawRoundRect(pill, 54f, 54f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = android.graphics.Color.WHITE })
        if (hasFace) {
            drawCircle(pill.left + 57f, pill.centerY(), 42f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Brand.BlueSoft.toArgb() })
            parts.icon(R.drawable.guide_calm)?.let { put(it, pill.left.toInt() + 17, pill.centerY().toInt() - 40, 80) }
        }
        put(words, (pill.left + start).toInt(), (pill.centerY() - words.height / 2f).toInt())
    }

    /** The place stays in the middle, whatever is cut off above and below. */
    private fun Canvas.drawMap(card: PlaceCard, place: Rect) {
        drawRect(place, Paint().apply { color = Brand.Bubble.toArgb() })
        save()
        clipRect(place)
        card.map?.let { map ->
            // Up to a text that is unusually long, the map is high enough.
            val scale = maxOf(1f, place.height().toFloat() / map.height)
            val width = (map.width * scale).roundToInt()
            val height = (map.height * scale).roundToInt()
            val left = place.centerX() - width / 2
            val top = place.centerY() - height / 2
            drawBitmap(map, null, Rect(left, top, left + width, top + height), parts.smooth)
        }
        restore()
        val pin = createBitmap(place.width(), place.height())
        CanvasDrawScope().draw(Density(DENSITY), LayoutDirection.Ltr, androidx.compose.ui.graphics.Canvas(pin.asImageBitmap()), Size(pin.width.toFloat(), pin.height.toFloat())) {
            // The tip stands on the place. Without a map, the whole pin is in the middle.
            val tip = Offset(size.width / 2, size.height / 2 + if (card.map == null) CHOSEN_WIDTH.toPx() / 2 else 0f)
            drawPin(tip, CHOSEN_WIDTH, Brand.Navy, Brand.Yellow, symbol = card.symbol)
        }
        drawBitmap(pin, place.left.toFloat(), place.top.toFloat(), parts.smooth)
        pin.recycle()
    }

    companion object {
        /** As sharp as a phone shows it. The map is asked for in the same way, so its names are as large as in the app. */
        const val DENSITY = 3f

        /** Of the map in points. */
        const val MAP_WIDTH = 276
        const val MAP_HEIGHT = 380
        const val HALF = 828
        private const val WIDTH = 1800
        private const val EDGE = 48
        private const val RIGHT = WIDTH - EDGE - HALF
        private const val GUIDE_HEIGHT = 621
        private const val FLATTEST = 380
        private const val TALLEST = 1472
        private const val LEAST_MAP = 360
    }
}
