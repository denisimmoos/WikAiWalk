package app.wikaiwalk.photo

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import androidx.annotation.DrawableRes
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.createBitmap
import androidx.core.graphics.withTranslation
import app.wikaiwalk.R
import app.wikaiwalk.core.photo.PhotoFrame
import app.wikaiwalk.legal.REPOSITORY
import app.wikaiwalk.ui.Brand

/** What is on the postcard of a tour. The [places] have their numbers already. */
class TourCard(val map: Bitmap?, val photos: List<Bitmap>, val title: String, val places: List<String>, val walked: String, val sources: String)

/** Draws a photo in a white frame, like a Polaroid, with the place and the weather below it. */
class PostcardDrawing(private val context: Context) {
    fun draw(photo: Bitmap, text: PostcardText): Bitmap {
        val frame = PhotoFrame.of(INNER, photo.width, photo.height)
        val sky = text.weather?.let { weather -> symbolOf(weather)?.let(::icon) }
        val title = lines(text.title, 74f, Brand.Navy, isBold = true, most = 3)
        val about = text.about?.let { lines(it, 49f, Brand.Text, most = 6) }
        val weather = text.weather?.let { lines(weatherText(context, it, text.degrees), 49f, Brand.Navy, isBold = true, most = 2, width = INNER - if (sky == null) 0 else ICON + GAP) }
        val sources = sourcesOf(text)?.let { lines(it, 33f, Brand.SecondText, most = 3) }
        val badges = badgesOf(text)
        val sender = Sender()

        val height = EDGE + frame.height + 46 + title.height + (about?.let { 14 + it.height } ?: 0) + (weather?.let { 30 + maxOf(it.height, ICON) } ?: 0) +
            sender.height + (sources?.let { 24 + it.height } ?: 0) + (if (badges.isEmpty()) 0 else 24 + BADGES) + EDGE
        val card = createBitmap(WIDTH, height)
        val canvas = Canvas(card)
        canvas.drawColor(android.graphics.Color.WHITE)
        val place = Rect(EDGE + frame.left, EDGE + frame.top, EDGE + frame.left + frame.photoWidth, EDGE + frame.top + frame.photoHeight)
        canvas.drawBitmap(photo, null, place, Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG))

        var y = EDGE + frame.height + 46
        fun put(what: Layout, x: Int = EDGE, top: Int = y) = canvas.withTranslation(x.toFloat(), top.toFloat()) { what.draw(this) }
        put(title)
        y += title.height
        if (about != null) {
            y += 14
            put(about)
            y += about.height
        }
        if (weather != null) {
            y += 30
            val row = maxOf(weather.height, ICON)
            sky?.let { canvas.put(it, EDGE, y + (row - ICON) / 2, ICON) }
            put(weather, EDGE + if (sky == null) 0 else ICON + GAP, y + (row - weather.height) / 2)
            y += row
        }
        sender.draw(canvas, y)
        y += sender.height
        if (sources != null) {
            put(sources, top = y + 24)
            y += 24 + sources.height
        }
        var x = EDGE
        for ((badge, height) in badges) {
            val width = height * badge.intrinsicWidth / badge.intrinsicHeight
            val top = y + 24 + (BADGES - height) / 2
            badge.setBounds(x, top, x + width, top + height)
            badge.draw(canvas)
            x += width + 2 * GAP
        }
        return card
    }

    /** A tour: its map, some photos in a row, and the places by their numbers. */
    fun draw(card: TourCard): Bitmap {
        val title = lines(card.title, 74f, Brand.Navy, isBold = true, most = 2)
        val places = card.places.map { lines(it, 49f, Brand.Text, most = 1) }
        val walked = lines(card.walked, 45f, Brand.SecondText, most = 2)
        val sources = lines(card.sources, 33f, Brand.SecondText, most = 3)
        val sender = Sender()
        val mapHeight = card.map?.let { INNER * it.height / it.width } ?: 0
        val photoHeight = if (card.photos.isEmpty()) 0 else PHOTO_ROW
        val height = EDGE + mapHeight + (if (photoHeight == 0) 0 else GAP + photoHeight) + 46 + title.height + 14 + places.sumOf { it.height + 6 } + 14 + walked.height + sender.height + 24 + sources.height + EDGE
        val picture = createBitmap(WIDTH, height)
        val canvas = Canvas(picture)
        canvas.drawColor(android.graphics.Color.WHITE)
        val smooth = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
        var y = EDGE
        fun put(what: Layout) {
            canvas.withTranslation(EDGE.toFloat(), y.toFloat()) { what.draw(this) }
            y += what.height
        }
        card.map?.let { canvas.drawBitmap(it, null, Rect(EDGE, y, EDGE + INNER, y + mapHeight), smooth) }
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
                canvas.drawBitmap(photo, from, Rect(left, y, left + width, y + photoHeight), smooth)
            }
            y += photoHeight
        }
        y += 46
        put(title)
        y += 14
        for (place in places) {
            put(place)
            y += 6
        }
        y += 14
        put(walked)
        sender.draw(canvas, y)
        y += sender.height + 24
        put(sources)
        return picture
    }

    /** A line, the sign of the app and where to find it. */
    private inner class Sender {
        private val app = lines(context.getString(R.string.app_name), 42f, Brand.Navy, isBold = true, most = 1, width = INNER - LOGO - GAP)
        private val address = lines(REPOSITORY.removePrefix("https://"), 42f, Brand.BlueText, most = 1, width = INNER - LOGO - GAP)
        private val row = maxOf(LOGO, app.height + address.height)
        val height = 36 + 3 + 30 + row

        fun draw(canvas: Canvas, from: Int) {
            val line = from + 36
            canvas.drawRect(EDGE.toFloat(), line.toFloat(), (EDGE + INNER).toFloat(), (line + 3).toFloat(), Paint().apply { color = Brand.Line.toArgb() })
            val y = line + 3 + 30
            // The sign in the icon of the app has room around it.
            icon(R.drawable.ic_launcher_foreground)?.let { sign ->
                canvas.save()
                canvas.clipRect(EDGE, y + (row - LOGO) / 2, EDGE + LOGO, y + (row + LOGO) / 2)
                canvas.put(sign, EDGE - LOGO * 2 / 5, y + (row - LOGO) / 2 - LOGO * 2 / 5, LOGO * 9 / 5)
                canvas.restore()
            }
            val top = y + (row - app.height - address.height) / 2
            canvas.withTranslation((EDGE + LOGO + GAP).toFloat(), top.toFloat()) { app.draw(this) }
            canvas.withTranslation((EDGE + LOGO + GAP).toFloat(), (top + app.height).toFloat()) { address.draw(this) }
        }
    }

    private fun sourcesOf(text: PostcardText): String? = listOfNotNull(
        when (text.source) {
            null -> null
            TextSource.Wikipedia -> R.string.postcard_from_wikipedia
            TextSource.OpenStreetMap -> R.string.postcard_from_map
        },
        R.string.postcard_translated.takeIf { text.isTranslated },
        R.string.postcard_weather.takeIf { text.weather != null },
    ).joinToString(" · ") { context.getString(it) }.ifEmpty { null }

    /** What OpenWeather and Google want to be shown next to what comes from them, with its height. */
    private fun badgesOf(text: PostcardText): List<Pair<Drawable, Int>> = listOfNotNull(
        text.weather?.let { icon(R.drawable.openweather_logo) }?.to(BADGES),
        icon(R.drawable.google_translate_badge)?.takeIf { text.isTranslated }?.to(36),
    )

    private fun lines(text: String, size: Float, color: Color, isBold: Boolean = false, most: Int, width: Int = INNER): StaticLayout {
        val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = size
            this.color = color.toArgb()
            typeface = font
            if (isBold) fontVariationSettings = "'wght' 600"
        }
        return StaticLayout.Builder.obtain(text, 0, text.length, paint, width).setMaxLines(most).setEllipsize(TextUtils.TruncateAt.END).setLineSpacing(0f, 1.05f).build()
    }

    private val font: Typeface by lazy { context.resources.getFont(R.font.figtree) }

    private fun icon(@DrawableRes id: Int): Drawable? = context.getDrawable(id)

    private fun Canvas.put(icon: Drawable, x: Int, y: Int, side: Int) {
        icon.setBounds(x, y, x + side, y + side)
        icon.draw(this)
    }

    companion object {
        /** Large enough for the frame below, also for a tall photo. */
        const val PHOTO_SIDE = 2000
        private const val WIDTH = 1200
        private const val EDGE = 60
        private const val INNER = WIDTH - 2 * EDGE
        private const val ICON = 66
        private const val LOGO = 104
        private const val GAP = 26
        private const val BADGES = 80
        private const val PHOTO_ROW = 300
    }
}
