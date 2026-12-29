package app.wikaiwalk.photo

import android.graphics.Bitmap
import android.graphics.Color
import androidx.core.graphics.createBitmap
import androidx.test.core.app.ApplicationProvider
import app.wikaiwalk.TestApplication
import app.wikaiwalk.core.weather.Weather
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [37], application = TestApplication::class)
class PostcardDrawingTest {
    private val drawing = PostcardDrawing(ApplicationProvider.getApplicationContext())
    private val mill = PostcardText("Old mill", "It ground corn for the town.", TextSource.Wikipedia, weather = Weather(code = 800, celsius = 19.2))

    private fun photo(width: Int, height: Int) = createBitmap(width, height).apply { eraseColor(Color.RED) }

    private fun Bitmap.isRed(x: Int, y: Int) = getPixel(x, y) == Color.RED

    @Test
    fun `a horizontal and a vertical photo are whole inside of a white frame`() {
        for ((width, height, shown) in listOf(Triple(400, 300, 810), Triple(300, 400, 1440))) {
            val card = drawing.draw(photo(width, height), mill)
            assertEquals(1200, card.width)
            assertEquals(Color.WHITE, card.getPixel(30, 30))
            assertTrue(card.isRed(64, 64) && card.isRed(1135, 64) && card.isRed(64, 60 + shown - 4) && card.isRed(1135, 60 + shown - 4))
            assertEquals(Color.WHITE, card.getPixel(64, 60 + shown + 4))
        }
    }

    @Test
    fun `a panorama has white above and below`() {
        val card = drawing.draw(photo(800, 200), mill)
        assertEquals(Color.WHITE, card.getPixel(600, 70))
        assertTrue(card.isRed(600, 60 + 270))
    }

    @Test
    fun `what is missing takes no room, and a long text is cut`() {
        val full = drawing.draw(photo(400, 300), mill).height
        val bare = drawing.draw(photo(400, 300), PostcardText("Old mill")).height
        assertTrue(bare < full)
        val long = drawing.draw(photo(400, 300), mill.copy(title = "A very long name ".repeat(40), about = "A very long text. ".repeat(200))).height
        assertTrue(long < full + 700, "$long and $full")
    }
}
