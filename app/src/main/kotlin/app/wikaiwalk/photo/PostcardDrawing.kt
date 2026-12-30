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

/** Draws a photo in a white frame, like a Polaroid, with the place and the weather below it. */
class PostcardDrawing(private val context: Context) {
    fun draw(photo: Bitmap, text: PostcardText): Bitmap {
        val frame = PhotoFrame.of(INNER, photo.width, photo.height)
        val sky = text.weather?.let { weather -> symbolOf(weather)?.let(::icon) }
        val title = lines(text.title, 74f, Brand.Navy, isBold = true, most = 3)
        val about = text.about?.let { lines(it, 49f, Brand.Text, most = 6) }
        val weather = text.weather?.let { lines(weatherText(context, it, text.degrees), 49f, Brand.Navy, isBold = true, most = 2, width = INNER - if (sky == null) 0 else ICON + GAP) }
        val app = lines(context.getString(R.string.app_name), 42f, Brand.Navy, isBold = true, most = 1, width = INNER - LOGO - GAP)
        val address = lines(REPOSITORY.removePrefix("https://"), 42f, Brand.BlueText, most = 1, width = INNER - LOGO - GAP)
        val sources = sourcesOf(text)?.let { lines(it, 33f, Brand.SecondText, most = 3) }
        val badges = badgesOf(text)

        val footer = maxOf(LOGO, app.height + address.height)
        val height = EDGE + frame.height + 46 + title.height + (about?.let { 14 + it.height } ?: 0) + (weather?.let { 30 + maxOf(it.height, ICON) } ?: 0) +
            36 + 3 + 30 + footer + (sources?.let { 24 + it.height } ?: 0) + (if (badges.isEmpty()) 0 else 24 + BADGES) + EDGE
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
        y += 36
        canvas.drawRect(EDGE.toFloat(), y.toFloat(), (EDGE + INNER).toFloat(), (y + 3).toFloat(), Paint().apply { color = Brand.Line.toArgb() })
        y += 3 + 30
        // The sign in the icon of the app has room around it.
        icon(R.drawable.ic_launcher_foreground)?.let { sign ->
            canvas.save()
            canvas.clipRect(EDGE, y + (footer - LOGO) / 2, EDGE + LOGO, y + (footer + LOGO) / 2)
            canvas.put(sign, EDGE - LOGO * 2 / 5, y + (footer - LOGO) / 2 - LOGO * 2 / 5, LOGO * 9 / 5)
            canvas.restore()
        }
        val top = y + (footer - app.height - address.height) / 2
        put(app, EDGE + LOGO + GAP, top)
        put(address, EDGE + LOGO + GAP, top + app.height)
        y += footer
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
    }
}
