package app.wikaiwalk.legal

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import app.wikaiwalk.TestApplication
import app.wikaiwalk.core.weather.Degrees
import app.wikaiwalk.core.weather.Weather
import app.wikaiwalk.photo.WeatherLine
import app.wikaiwalk.translate.TranslatedByGoogle
import app.wikaiwalk.ui.Brand
import app.wikaiwalk.ui.WikAiWalkTheme
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The logos that OpenWeather and Google want to see next to what comes from them. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [37], application = TestApplication::class, qualifiers = "w390dp-h844dp-xxhdpi")
class BadgesTest {
    @get:Rule
    val screen = createComposeRule()

    private fun colours(content: @Composable () -> Unit): Set<Int> {
        screen.setContent { WikAiWalkTheme { content() } }
        val picture = screen.onRoot().captureToImage().asAndroidBitmap()
        return IntArray(picture.width * picture.height).also { picture.getPixels(it, 0, picture.width, 0, 0, picture.width, picture.height) }.toSet()
    }

    @Test
    fun `the logo of OpenWeather stands on white, also on a dark page`() {
        val dark = Color(0xFF0A0F1F)
        val colours = colours {
            Box(Modifier.background(dark).padding(20.dp)) { WeatherLine(Weather(code = 802, celsius = 18.0), Degrees.Celsius, color = Color.White, sourceColor = Brand.DarkText) }
        }
        assertTrue(Color(0xFFF65C20).toArgb() in colours && Color.White.toArgb() in colours && Color.Black.toArgb() in colours)
    }

    @Test
    fun `the badge of Google stands below a translation, and a tap opens Google Translate`() {
        var opened = 0
        val colours = colours { Box(Modifier.background(Brand.Bubble).padding(20.dp)) { TranslatedByGoogle("es", isArticle = true) { opened++ } } }
        assertTrue(Color(0xFF4285F4).toArgb() in colours)
        screen.onNodeWithText("Translated from the Spanish Wikipedia by Google Translate").performClick()
        assertEquals(1, opened)
    }
}
