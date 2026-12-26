package app.wikaiwalk.map

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.core.graphics.createBitmap
import app.wikaiwalk.core.map.PlacedTile
import app.wikaiwalk.core.map.Point
import app.wikaiwalk.core.map.ShownName
import app.wikaiwalk.core.map.nameAt

/**
 * The map around a tap, without pins, and larger than on the tiles, because their letters are too small
 * for the reader. [tap] and the names are in pixels of the screen, while north is at the top.
 */
class TapPicture(private val tiles: List<Pair<PlacedTile, ImageBitmap>>, private val tap: Point) {
    /** The name under the finger, or null. */
    suspend fun name(reader: NameReader): ShownName? {
        val size = tiles.firstOrNull()?.first?.size ?: return null
        // Pixels of the picture for one pixel of the screen.
        val scale = TILE_PIXELS * ENLARGED / size
        val picture = draw(scale)
        val middle = Point(WIDTH / 2.0, HEIGHT / 2.0)
        val name = nameAt(reader.read(picture), middle, REACH * ENLARGED, LINE_SPACING * ENLARGED) ?: return null
        return ShownName(name.text, Point(tap.x + (name.middle.x - middle.x) / scale, tap.y + (name.middle.y - middle.y) / scale))
    }

    private fun draw(scale: Double): Bitmap {
        val picture = createBitmap(WIDTH, HEIGHT)
        val canvas = Canvas(picture)
        canvas.drawColor(Color.WHITE)
        val paint = Paint(Paint.FILTER_BITMAP_FLAG)
        for ((tile, image) in tiles) {
            val left = ((tile.left - tap.x) * scale + WIDTH / 2.0).toFloat()
            val top = ((tile.top - tap.y) * scale + HEIGHT / 2.0).toFloat()
            val side = (tile.size * scale).toFloat()
            if (left > WIDTH || top > HEIGHT || left + side < 0 || top + side < 0) continue
            canvas.drawBitmap(image.asAndroidBitmap(), Rect(0, 0, image.width, image.height), RectF(left, top, left + side, top + side), paint)
        }
        return picture
    }

    private companion object {
        /** OpenStreetMap writes with letters of about 10 pixels. The reader wants at least 16. */
        const val ENLARGED = 3.0
        const val TILE_PIXELS = 256

        /** In pixels of a tile: from the middle of a symbol to its name, and a little more for the finger. */
        const val REACH = 20.0

        /** In pixels of a tile, for a name in several lines. */
        const val LINE_SPACING = 12.5
        const val WIDTH = 960
        const val HEIGHT = 600
    }
}
