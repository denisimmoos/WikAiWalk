package app.wikaiwalk.core.map

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class PictureZoomTest {
    private val screen = Pixels(1000f, 2000f)
    private val picture = fitted(Pixels(960f, 720f), screen)
    private val middle = Pixels(0f, 0f)

    private fun PictureZoom.by(zoom: Float, centre: Pixels = middle, pan: Pixels = middle) = changed(zoom, centre, pan, screen, picture)

    @Test
    fun `at first the whole picture is as large as the screen allows`() {
        assertEquals(Pixels(1000f, 750f), picture)
        assertEquals(Pixels(500f, 2000f), fitted(Pixels(250f, 1000f), screen))
    }

    @Test
    fun `what is between the fingers stays there`() {
        assertEquals(PictureZoom(4f, Pixels(-600f, 300f)), PictureZoom().by(4f, Pixels(200f, -100f)))
    }

    @Test
    fun `the picture is never smaller than at first, and not larger than useful`() {
        assertEquals(PictureZoom(), PictureZoom().by(0.3f, Pixels(200f, 100f)))
        assertEquals(PictureZoom.MOST, PictureZoom().by(100f).scale)
    }

    @Test
    fun `its edge stays out of the screen, and what fits stays in the middle`() {
        assertEquals(Pixels(0f, 0f), PictureZoom().by(1f, pan = Pixels(300f, 300f)).moved)
        assertEquals(Pixels(500f, 0f), PictureZoom().by(2f, pan = Pixels(9000f, 9000f)).moved)
        val far = PictureZoom().by(4f, pan = Pixels(9000f, -9000f))
        assertEquals(Pixels(1500f, -500f), far.moved)
        assertEquals(middle, far.by(0.01f).moved)
    }

    @Test
    fun `two taps zoom in there, and two more show the whole picture`() {
        val near = PictureZoom().tappedTwice(Pixels(200f, 0f), screen, picture)
        assertTrue(near.isIn)
        assertEquals(Pixels(-300f, 0f), near.moved)
        assertEquals(PictureZoom(), near.tappedTwice(Pixels(-100f, 50f), screen, picture))
    }
}
