package app.wikaiwalk.photo

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import android.text.format.DateFormat
import androidx.annotation.DrawableRes
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.withTranslation
import app.wikaiwalk.R
import app.wikaiwalk.core.weather.Degrees
import app.wikaiwalk.core.weather.Weather
import app.wikaiwalk.legal.README
import app.wikaiwalk.ui.Brand
import app.wikaiwalk.ui.longDateText
import java.time.Instant
import java.time.ZoneId

/** When it was, and in which weather. What nobody knows is null, and then it isn't on the postcard. */
data class Moment(val millis: Long? = null, val weather: Weather? = null, val degrees: Degrees? = null)

/** For example "Wednesday, 30 December 2026" and below it "20:30, Cloudy, 11 °C". Null when nothing is known. */
fun momentLines(context: Context, moment: Moment): String? {
    val day = moment.millis?.let { longDateText(Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault()).toLocalDate(), context.resources.configuration.locales[0]) }
    val time = moment.millis?.let { DateFormat.getTimeFormat(context).format(it) }
    val weather = moment.weather?.let { weatherText(context, it, moment.degrees) }
    return listOfNotNull(day, listOfNotNull(time, weather).joinToString(", ").ifEmpty { null }).joinToString("\n").ifEmpty { null }
}

/** What all postcards have in common. Every part knows its height before it is drawn. */
internal class CardParts(private val context: Context) {
    val smooth = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    private val font: Typeface by lazy { context.resources.getFont(R.font.figtree) }

    fun lines(text: String, size: Float, color: Color, isBold: Boolean = false, most: Int, width: Int): StaticLayout =
        StaticLayout.Builder.obtain(text, 0, text.length, paint(size, color, isBold), width).setMaxLines(most).setEllipsize(TextUtils.TruncateAt.END).setLineSpacing(0f, 1.05f).build()

    private fun paint(size: Float, color: Color, isBold: Boolean) = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = size
        this.color = color.toArgb()
        typeface = font
        if (isBold) fontVariationSettings = "'wght' 600"
    }

    fun icon(@DrawableRes id: Int): Drawable? = context.getDrawable(id)

    /** The icon of the weather, and next to it the [momentLines]. */
    inner class Stamp(text: String, moment: Moment, size: Float, width: Int) {
        private val side = (size * 1.6f).toInt()
        private val gap = (size * 0.5f).toInt()
        private val sky = moment.weather?.let(::symbolOf)?.let(::icon)
        private val start = if (sky == null) 0 else side + gap
        private val words = lines(text, size, Brand.Navy, isBold = true, most = 4, width = width - start)
        val height = maxOf(words.height, if (sky == null) 0 else side)

        fun draw(canvas: Canvas, x: Int, y: Int) {
            sky?.let { canvas.put(it, x, y + (height - side) / 2, side) }
            canvas.put(words, x + start, y + (height - words.height) / 2)
        }
    }

    /** The sign of the app and where to find it. */
    inner class Sender(width: Int, size: Float) {
        private val logo = (size * 2.6f).toInt()
        private val gap = (size * 0.6f).toInt()
        private val room = width - logo - gap
        private val address: Layout
        private val app: Layout
        val height: Int

        init {
            // A link that is cut leads nowhere.
            val parts = README.removePrefix("https://").split("/blob").let { "${it[0]}\n/blob${it[1]}" }
            val longest = parts.lines().maxOf { paint(size, Brand.BlueText, isBold = false).measureText(it) }
            val fitting = size * minOf(1f, (room - 2) / longest)
            address = lines(parts, fitting, Brand.BlueText, most = 2, width = room)
            app = lines(context.getString(R.string.postcard_app), fitting, Brand.Navy, isBold = true, most = 1, width = room)
            height = maxOf(logo, app.height + address.height)
        }

        fun draw(canvas: Canvas, x: Int, y: Int) {
            // The sign in the icon of the app has room around it.
            icon(R.drawable.ic_launcher_foreground)?.let { sign ->
                val top = y + (height - logo) / 2
                canvas.save()
                canvas.clipRect(x, top, x + logo, top + logo)
                canvas.put(sign, x - logo * 2 / 5, top - logo * 2 / 5, logo * 9 / 5)
                canvas.restore()
            }
            val top = y + (height - app.height - address.height) / 2
            canvas.put(app, x + logo + gap, top)
            canvas.put(address, x + logo + gap, top + app.height)
        }
    }

    /** What OpenWeather and Google want to be shown next to what comes from them, in a row. */
    inner class Badges(hasWeather: Boolean, isTranslated: Boolean, private val space: Int) {
        /** With their heights. */
        private val all = listOfNotNull(
            icon(R.drawable.openweather_logo)?.takeIf { hasWeather }?.to(80),
            icon(R.drawable.google_translate_badge)?.takeIf { isTranslated }?.to(36),
        )
        val height = if (all.isEmpty()) 0 else space + 80

        fun draw(canvas: Canvas, x: Int, y: Int) {
            var left = x
            for ((badge, height) in all) {
                val width = height * badge.intrinsicWidth / badge.intrinsicHeight
                val top = y + space + (80 - height) / 2
                badge.setBounds(left, top, left + width, top + height)
                badge.draw(canvas)
                left += width + 52
            }
        }
    }
}

internal fun Canvas.put(icon: Drawable, x: Int, y: Int, side: Int) {
    icon.setBounds(x, y, x + side, y + side)
    icon.draw(this)
}

internal fun Canvas.put(words: Layout, x: Int, y: Int) = withTranslation(x.toFloat(), y.toFloat()) { words.draw(this) }
