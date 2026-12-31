package app.wikaiwalk.weather

import android.Manifest.permission.ACCESS_COARSE_LOCATION
import android.Manifest.permission.ACCESS_FINE_LOCATION
import android.content.Context
import android.location.Location
import android.location.LocationManager
import android.os.SystemClock
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import app.wikaiwalk.MadeUpWorld
import app.wikaiwalk.MainActivity
import app.wikaiwalk.WorldApplication
import app.wikaiwalk.core.ai.AiService
import app.wikaiwalk.core.ai.ApiKey
import app.wikaiwalk.core.weather.Degrees
import app.wikaiwalk.core.wiki.HttpAnswer
import app.wikaiwalk.core.wiki.HttpClient
import app.wikaiwalk.map.FakeLanguageMaps
import java.time.Duration
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

class WeatherApplication : WorldApplication() {
    override val languageMaps = FakeLanguageMaps()

    /** What OpenWeather was asked for, such as "forecast". */
    val asked = CopyOnWriteArrayList<String>()

    override val http: HttpClient = object : HttpClient by world {
        override suspend fun get(url: String, headers: Map<String, String>): HttpAnswer {
            if ("openweathermap" in url) asked += url.substringAfter("2.5/").substringBefore('?')
            return world.get(url, headers)
        }
    }
}

/** The weather above the search, its window and its switch. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [31, 37], application = WeatherApplication::class, qualifiers = "w390dp-h844dp-xhdpi")
class WeatherInAppTest {
    @get:Rule
    val screen = createEmptyComposeRule()

    private val app: WeatherApplication = ApplicationProvider.getApplicationContext()
    private val locationManager = app.getSystemService(Context.LOCATION_SERVICE) as LocationManager
    private var scenario: ActivityScenario<MainActivity>? = null

    @After
    fun close() {
        scenario?.close()
    }

    private fun open(hasKey: Boolean = true) {
        if (hasKey) app.keys.save(AiService.OpenWeather.name, null, ApiKey.of("not-a-real-key-1234")!!)
        app.settings.change { copy(global = global.copy(degrees = Degrees.Celsius)) }
        shadowOf(app).grantPermissions(ACCESS_FINE_LOCATION, ACCESS_COARSE_LOCATION)
        shadowOf(locationManager).setLocationEnabled(true)
        shadowOf(locationManager).setProviderEnabled(LocationManager.FUSED_PROVIDER, true)
        scenario = ActivityScenario.launch(MainActivity::class.java)
        walkTo(-1.9)
        waitFor("Sight 43300 -1900")
    }

    private fun walkTo(east: Double) {
        shadowOf(app.mainLooper).idleFor(Duration.ofSeconds(3))
        shadowOf(locationManager).simulateLocation(
            Location(LocationManager.FUSED_PROVIDER).apply {
                latitude = 43.3
                longitude = east
                accuracy = 5f
                time = app.wallClock.epochMillis()
                elapsedRealtimeNanos = SystemClock.elapsedRealtimeNanos()
            },
        )
    }

    private fun waitUntil(what: String, isTrue: () -> Boolean) {
        try {
            screen.waitUntil(20_000) {
                shadowOf(app.mainLooper).idleFor(Duration.ofMillis(10))
                isTrue()
            }
        } catch (e: Throwable) {
            val texts = screen.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Text)).fetchSemanticsNodes().map { it.config[SemanticsProperties.Text].joinToString() }
            throw AssertionError("Not: $what. There is $texts, ${app.asked}, ${app.mapWeather.state.value}", e)
        }
    }

    private fun waitFor(text: String) = waitUntil(text) { isThere(text) }
    private fun isThere(text: String) = screen.onAllNodes(hasText(text)).fetchSemanticsNodes().isNotEmpty()
    private fun has(label: String) = screen.onAllNodes(hasContentDescription(label, substring = true)).fetchSemanticsNodes().isNotEmpty()
    private fun tapWeather() = screen.onNodeWithContentDescription("Weather here: Overcast, 11 °C").performClick()

    @Test
    fun `the weather stands on the map, and a tap asks again and shows the forecast`() {
        open()
        waitUntil("the weather") { has("Weather here: Overcast, 11 °C") }
        assertEquals(listOf("weather"), app.asked)
        shadowOf(app.mainLooper).idleFor(Duration.ofMinutes(2))
        tapWeather()
        waitFor("Next days")
        waitFor("Overcast, 11 °C")
        waitFor("Good")
        assertTrue(isThere("Next hours"))
        // Half of the screen has no days yet, but the way to them.
        assertTrue(!has("Saturday:"))
        screen.onNodeWithText("Overcast, 11 °C").performTouchInput { swipe(center, center.copy(y = center.y - 400f), 300) }
        waitUntil("the days") { has("Saturday:") }
        assertEquals(listOf("weather", "air_pollution", "forecast"), app.asked.drop(1).let { it.take(1) + it.drop(1).sorted() })
        screen.onNodeWithText("Weather data provided by OpenWeather").performScrollTo().performClick()
        assertEquals("https://openweathermap.org", shadowOf(app).nextStartedActivity.dataString)
        screen.onNodeWithContentDescription("Close").performClick()
        waitUntil("closed") { !isThere("Next hours") }
    }

    @Test
    fun `a swipe down goes back to half of the window and then closes it`() {
        open()
        waitUntil("the weather") { has("Weather here") }
        tapWeather()
        waitFor("Next days")
        screen.onNodeWithText("Next days").performScrollTo().performClick()
        waitUntil("the days") { has("Saturday:") }
        fun swipeDown() = screen.onNodeWithText("Overcast, 11 °C").performTouchInput { swipe(center, center.copy(y = center.y + 400f), 300) }
        swipeDown()
        waitUntil("half") { !has("Saturday:") }
        assertTrue(isThere("Next hours"))
        swipeDown()
        waitUntil("closed") { !isThere("Next hours") }
    }

    @Test
    fun `without internet the window shows the last weather, and tries again`() {
        open()
        waitUntil("the weather") { has("Weather here") }
        shadowOf(app.mainLooper).idleFor(Duration.ofMinutes(2))
        app.world.trouble = { MadeUpWorld.Trouble.NoConnection }
        tapWeather()
        waitFor("No internet right now")
        waitFor("Overcast, 11 °C")
        app.world.trouble = { null }
        screen.onNodeWithText("Try again").performClick()
        waitFor("Next days")
        assertTrue(!isThere("No internet right now"))
    }

    @Test
    fun `without the forecast the window says so`() {
        open()
        waitUntil("the weather") { has("Weather here") }
        app.world.trouble = { MadeUpWorld.Trouble.WebPage }
        tapWeather()
        waitFor("The forecast didn't come.")
        waitFor("Overcast, 11 °C")
    }

    @Test
    fun `a refused key is explained in the window`() {
        open()
        waitUntil("the weather") { has("Weather here") }
        shadowOf(app.mainLooper).idleFor(Duration.ofMinutes(2))
        app.world.trouble = { MadeUpWorld.Trouble.Refused }
        tapWeather()
        waitUntil("the reason") { screen.onAllNodes(hasText("OpenWeather doesn't accept this key", substring = true)).fetchSemanticsNodes().isNotEmpty() }
    }

    @Test
    fun `without a key, or switched off, nothing is on the map and nobody is asked`() {
        open(hasKey = false)
        shadowOf(app.mainLooper).idleFor(Duration.ofMinutes(1))
        assertTrue(!has("Weather here"))
        scenario?.close()
        app.settings.change { copy(global = global.withWeather(map = false)) }
        open()
        shadowOf(app.mainLooper).idleFor(Duration.ofMinutes(1))
        assertTrue(!has("Weather here"))
        assertEquals(emptyList<String>(), app.asked.toList())
    }

    @Test
    @Config(sdk = [37], qualifiers = "w844dp-h390dp-xhdpi")
    fun `with the phone turned and the largest font it is still there`() {
        app.resources.configuration.fontScale = 2f
        open()
        waitUntil("the weather") { has("Weather here") }
        tapWeather()
        waitFor("Next days")
    }
}
