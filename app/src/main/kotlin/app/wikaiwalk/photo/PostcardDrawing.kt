package app.wikaiwalk.photo

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.text.Layout
import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.createBitmap
import app.wikaiwalk.R
import app.wikaiwalk.core.photo.PhotoFrame
import app.wikaiwalk.ui.Brand

/** What is on the postcard of a tour. The [places] have their numbers already. */
class TourCard(val map: Bitmap?, val photos: List<Bitmap>, val title: String, val moment: Moment, val places: List<String>, val walked: String, val sources: String)

/** Draws a photo in a white frame, like a Polaroid, with the place, the day and the weather below it. */
class PostcardDrawing(private val context: Context) {
    private val parts = CardParts(context)

    fun draw(photo: Bitmap, text: PostcardText): Bitmap {
        val frame = PhotoFrame.of(INNER, photo.width, photo.height)
        val title = parts.lines(text.title, 74f, Brand.Navy, isBold = true, most = 3, width = INNER)
        val stamp = stampOf(text.moment)
        val about = text.about?.let { parts.lines(it, 49f, Brand.Text, most = 6, width = INNER) }
        val sources = sourcesOf(text)?.let { parts.lines(it, 33f, Brand.SecondText, most = 3, width = INNER) }
        val badges = parts.Badges(text.moment.weather != null, text.isTranslated, space = 24)
        val sender = parts.Sender(INNER, 42f)

        val height = EDGE + frame.height + 46 + title.height + (stamp?.let { 20 + it.height } ?: 0) + (about?.let { 20 + it.height } ?: 0) +
            LINE + sender.height + (sources?.let { 24 + it.height } ?: 0) + badges.height + EDGE
        val card = createBitmap(WIDTH, height)
        val canvas = Canvas(card)
        canvas.drawColor(android.graphics.Color.WHITE)
        val place = Rect(EDGE + frame.left, EDGE + frame.top, EDGE + frame.left + frame.photoWidth, EDGE + frame.top + frame.photoHeight)
        canvas.drawBitmap(photo, null, place, parts.smooth)

        var y = EDGE + frame.height + 46
        fun put(what: Layout) {
            canvas.put(what, EDGE, y)
            y += what.height
        }
        put(title)
        if (stamp != null) {
            stamp.draw(canvas, EDGE, y + 20)
            y += 20 + stamp.height
        }
        if (about != null) {
            y += 20
            put(about)
        }
        y = canvas.putLine(y)
        sender.draw(canvas, EDGE, y)
        y += sender.height
        if (sources != null) {
            y += 24
            put(sources)
        }
        badges.draw(canvas, EDGE, y)
        return card
    }

    private fun stampOf(moment: Moment) = momentLines(context, moment)?.let { parts.Stamp(it, moment, 47f, INNER) }

    /** A tour: its map, some photos in a row, and the places by their numbers. */
    fun draw(card: TourCard): Bitmap {
        val title = parts.lines(card.title, 74f, Brand.Navy, isBold = true, most = 2, width = INNER)
        val stamp = stampOf(card.moment)
        val places = card.places.map { parts.lines(it, 49f, Brand.Text, most = 1, width = INNER) }
        val walked = parts.lines(card.walked, 45f, Brand.SecondText, most = 2, width = INNER)
        val sources = parts.lines(card.sources, 33f, Brand.SecondText, most = 3, width = INNER)
        val badges = parts.Badges(card.moment.weather != null, isTranslated = false, space = 24)
        val sender = parts.Sender(INNER, 42f)
        val mapHeight = card.map?.let { INNER * it.height / it.width } ?: 0
        val photoHeight = if (card.photos.isEmpty()) 0 else PHOTO_ROW
        val height = EDGE + mapHeight + (if (photoHeight == 0) 0 else GAP + photoHeight) + 46 + title.height + (stamp?.let { 20 + it.height } ?: 0) + 20 + places.sumOf { it.height + 6 } + 14 + walked.height + LINE + sender.height + 24 + sources.height + badges.height + EDGE
        val picture = createBitmap(WIDTH, height)
        val canvas = Canvas(picture)
        canvas.drawColor(android.graphics.Color.WHITE)
        var y = EDGE
        fun put(what: Layout) {
            canvas.put(what, EDGE, y)
            y += what.height
        }
        card.map?.let { canvas.drawBitmap(it, null, Rect(EDGE, y, EDGE + INNER, y + mapHeight), parts.smooth) }
        y += mapHeight
        if (photoHeight > 0) {
            y += GAP
            val width = (INNER - GAP * (card.photos.size - 1)) / card.photos.size
            card.photos.forEachIndexed { index, photo ->
                // Its middle fills the space.
                val scale = maxOf(width.toFloat() / photo.width, photoHeight.toFloat() / photo.height)
                val cutWidth = (width / scale).toInt().coerceIn(1, photo.width)
                val cutHeight = (photoHeight / scale).toInt().coerceIn(1, photo.height)
                val from = Rect((photo.width - cutWidth) / 2, (photo.height - cutHeight) / 2, (photo.width + cutWidth) / 2, (photo.height + cutHeight) / 2)
                val left = EDGE + index * (width + GAP)
                canvas.drawBitmap(photo, from, Rect(left, y, left + width, y + photoHeight), parts.smooth)
            }
            y += photoHeight
        }
        y += 46
        put(title)
        if (stamp != null) {
            stamp.draw(canvas, EDGE, y + 20)
            y += 20 + stamp.height
        }
        y += 20
        for (place in places) {
            put(place)
            y += 6
        }
        y += 14
        put(walked)
        y = canvas.putLine(y)
        sender.draw(canvas, EDGE, y)
        y += sender.height + 24
        put(sources)
        badges.draw(canvas, EDGE, y)
        return picture
    }

    /** Between what the postcard shows and who sends it. Returns where that begins. */
    private fun Canvas.putLine(y: Int): Int {
        drawRect(EDGE.toFloat(), y + 36f, (EDGE + INNER).toFloat(), y + 39f, Paint().apply { color = Brand.Line.toArgb() })
        return y + LINE
    }

    private fun sourcesOf(text: PostcardText): String? = listOfNotNull(
        when (text.source) {
            null -> null
            TextSource.Wikipedia -> R.string.postcard_from_wikipedia
            TextSource.OpenStreetMap -> R.string.postcard_from_map
        },
        R.string.postcard_translated.takeIf { text.isTranslated },
        R.string.postcard_weather.takeIf { text.moment.weather != null },
    ).joinToString(" · ") { context.getString(it) }.ifEmpty { null }

    companion object {
        /** Large enough for the frame below, also for a tall photo. */
        const val PHOTO_SIDE = 2000
        private const val WIDTH = 1200
        private const val EDGE = 60
        private const val INNER = WIDTH - 2 * EDGE
        private const val GAP = 26
        private const val LINE = 69
        private const val PHOTO_ROW = 300
    }
}
