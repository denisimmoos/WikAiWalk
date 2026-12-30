package app.wikaiwalk.photo

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Color
import androidx.core.graphics.createBitmap
import androidx.test.core.app.ApplicationProvider
import app.wikaiwalk.TestApplication
import app.wikaiwalk.core.places.Symbol
import app.wikaiwalk.core.weather.Degrees
import app.wikaiwalk.core.weather.Weather
import java.util.TimeZone
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [37], application = TestApplication::class, qualifiers = "en-rGB")
class PlaceCardDrawingTest {
    private val context: Application = ApplicationProvider.getApplicationContext()
    private val zone = TimeZone.getDefault().also { TimeZone.setDefault(TimeZone.getTimeZone("Europe/Madrid")) }

    /** 30 December 2026, half past eight in the evening. */
    private val moment = Moment(1_798_659_000_000, Weather(code = 804, celsius = 11.2), Degrees.Celsius)
    private val port = PostcardText("Port of San Sebastián, Spain", "The small old harbour of the city, below Monte Urgull. Fishing boats still come in here.", TextSource.Wikipedia, moment = moment)

    @After
    fun resetZone() = TimeZone.setDefault(zone)

    private fun picture(width: Int, height: Int, color: Int) = createBitmap(width, height).apply { eraseColor(color) }

    private fun card(photo: Bitmap?, text: PostcardText = port, story: String? = "The story, 1:48", hasMap: Boolean = true) = PlaceCardDrawing(context).draw(
        PlaceCard(photo, if (hasMap) picture(828, 1140, Color.GREEN) else null, Symbol.Square, text, story, "Story: Wikipedia, CC BY-SA 4.0, retold by an AI\nMap: © OpenStreetMap contributors", isTranslated = false),
    )

    @Test
    fun `the photo is on the left half and the map on the right one`() {
        for ((width, height, shown) in listOf(Triple(400, 300, 621), Triple(300, 400, 1104))) {
            val card = card(picture(width, height, Color.RED), story = null)
            assertEquals(1800, card.width)
            assertEquals(Color.WHITE, card.getPixel(20, 20))
            for ((x, y) in listOf(50 to 50, 870 to 50, 50 to 48 + shown - 3, 870 to 48 + shown - 3)) assertEquals(Color.RED, card.getPixel(x, y))
            assertEquals(Color.WHITE, card.getPixel(50, 48 + shown + 4))
            assertEquals(Color.GREEN, card.getPixel(930, 60))
            assertEquals(Color.GREEN, card.getPixel(1745, 60))
            // The pin, with its tip in the middle of the map.
            val end = (60 until card.height).first { card.getPixel(930, it) != Color.GREEN }
            assertTrue(card.getPixel(924 + 414, 48 + (end - 48) / 2 - 20) != Color.GREEN)
        }
    }

    @Test
    fun `a panorama and a very tall photo are whole, and no text makes the postcard fall apart`() {
        for (photo in listOf(picture(2000, 300, Color.RED), picture(200, 2000, Color.RED), picture(10, 10, Color.RED), null)) {
            val long = port.copy(title = "A very long name ".repeat(20), about = "A very long text. ".repeat(100))
            for (text in listOf(long, PostcardText("Mill"))) {
                val card = card(photo, text)
                assertTrue(card.height in 700..2600, "${card.height}")
                assertEquals(Color.GREEN, card.getPixel(930, 60))
            }
        }
        // Without a map, its half is not empty: the pin is there.
        assertTrue(card(null, hasMap = false).let { card -> (100 until card.height).any { card.getPixel(924 + 414, it) == Color.rgb(0x16, 0x20, 0x4A) } })
    }

    @Test
    fun `day, date, time and weather stand below each other, as far as they are known`() {
        assertEquals("Wednesday, 30 December 2026\n20:30, Overcast, 11 °C", momentLines(context, moment))
        assertEquals("Wednesday, 30 December 2026\n20:30", momentLines(context, moment.copy(weather = null)))
        assertEquals("Overcast, 11 °C", momentLines(context, moment.copy(millis = null)))
        assertNull(momentLines(context, Moment()))
    }
}
