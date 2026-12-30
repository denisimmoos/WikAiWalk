package app.wikaiwalk.core.map

/** Width and height in pixels, or a point seen from the middle of the screen. */
data class Pixels(val x: Float, val y: Float)

/** How a picture on the full screen is enlarged and moved. At first, all of it is visible. */
data class PictureZoom(
    val scale: Float = 1f,
    /** How far the middle of the picture is from the middle of the screen. */
    val moved: Pixels = Pixels(0f, 0f),
) {
    val isIn: Boolean get() = scale > 1f

    /**
     * After two fingers around [centre] have changed the size by [zoom] and moved by [pan]. What was between the
     * fingers stays there. [picture] is its size while all of it is visible. Its edge never comes into the screen.
     */
    fun changed(zoom: Float, centre: Pixels, pan: Pixels, screen: Pixels, picture: Pixels): PictureZoom {
        val new = (scale * zoom).coerceIn(1f, MOST)
        val by = new / scale
        fun along(centre: Float, moved: Float, pan: Float, screen: Float, picture: Float): Float {
            val most = (picture * new - screen) / 2
            // What fits stays in the middle.
            return if (most <= 0) 0f else (centre - (centre - moved) * by + pan).coerceIn(-most, most)
        }
        return PictureZoom(new, Pixels(along(centre.x, moved.x, pan.x, screen.x, picture.x), along(centre.y, moved.y, pan.y, screen.y, picture.y)))
    }

    /** Two quick taps with one finger zoom in at this place, or show the whole picture again. */
    fun tappedTwice(at: Pixels, screen: Pixels, picture: Pixels): PictureZoom =
        if (isIn) PictureZoom() else changed(TAPPED, at, Pixels(0f, 0f), screen, picture)

    companion object {
        const val MOST = 6f
        const val TAPPED = 2.5f
    }
}

/** The size of a picture that is as large as the screen allows, without cutting anything off. */
fun fitted(picture: Pixels, screen: Pixels): Pixels =
    if (picture.x * screen.y > picture.y * screen.x) Pixels(screen.x, picture.y * screen.x / picture.x) else Pixels(picture.x * screen.y / picture.y, screen.y)
