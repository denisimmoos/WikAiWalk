package app.wikaiwalk

import android.Manifest.permission.ACCESS_COARSE_LOCATION
import android.Manifest.permission.ACCESS_FINE_LOCATION
import android.content.Context
import android.location.Location
import android.location.LocationManager
import android.os.SystemClock
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import app.wikaiwalk.core.ai.AiService
import app.wikaiwalk.core.ai.ApiKey
import app.wikaiwalk.core.wiki.FakeHttpClient
import app.wikaiwalk.core.wiki.HttpAnswer
import app.wikaiwalk.voice.SilentVoice
import app.wikaiwalk.voice.StoryService
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Opens the real app on the oldest and the newest supported Android version. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [31, 37], application = TestApplication::class)
class MainActivityTest {
    @get:Rule
    val screen = createEmptyComposeRule()

    private val app: TestApplication = ApplicationProvider.getApplicationContext()
    private val locationManager = app.getSystemService(Context.LOCATION_SERVICE) as LocationManager
    private var scenario: ActivityScenario<MainActivity>? = null

    private fun open(vararg granted: String) {
        shadowOf(app).grantPermissions(*granted)
        scenario = ActivityScenario.launch(MainActivity::class.java)
    }

    private fun switchLocation(on: Boolean) {
        shadowOf(locationManager).setLocationEnabled(on)
        shadowOf(locationManager).setProviderEnabled(LocationManager.FUSED_PROVIDER, on)
    }

    private fun simulatePosition() {
        shadowOf(locationManager).simulateLocation(
            Location(LocationManager.FUSED_PROVIDER).apply {
                latitude = 43.3172
                longitude = -1.9821
                accuracy = 7.2f
                time = System.currentTimeMillis()
                elapsedRealtimeNanos = SystemClock.elapsedRealtimeNanos()
            },
        )
    }

    private fun waitFor(text: String) {
        screen.waitUntil(15_000) {
            shadowOf(app.mainLooper).idle()
            screen.onAllNodes(hasText(text, substring = text.startsWith("in "))).fetchSemanticsNodes().isNotEmpty()
        }
    }

    @After
    fun close() {
        scenario?.close()
    }

    @Test
    fun `app opens, shows its version and explains why it needs the location`() {
        open()
        screen.onNodeWithText("WikAiWalk").assertIsDisplayed()
        screen.onNodeWithText("Version ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})").assertExists()
        screen.onNodeWithText("WikAiWalk needs your location").assertIsDisplayed()
        screen.onNodeWithText("Allow location").performClick()
    }

    @Test
    fun `approximate location is explained`() {
        open(ACCESS_COARSE_LOCATION)
        waitFor("Your location is too rough")
    }

    @Test
    fun `places around the position are listed, the nearest first and the town last`() {
        app.http.add(FakeHttpClient.saved("san-sebastian-en"))
        switchLocation(on = true)
        open(ACCESS_FINE_LOCATION, ACCESS_COARSE_LOCATION)
        waitFor("Looking for your position…")
        simulatePosition()
        waitFor("Beach of La Concha")
        val places = listOf("San Sebastián Cathedral", "María Cristina Bridge", "Beach of La Concha", "San Sebastián")
            .map { screen.onNodeWithText(it).fetchSemanticsNode().positionInRoot.y }
        assertEquals(places.sorted(), places)
        waitFor("77 m")
        screen.onAllNodes(hasText("Start tour")).assertCountEquals(0)
    }

    @Test
    fun `places in the language of the country name it`() {
        app.country.code = "AT"
        app.http.add(FakeHttpClient.saved("ocean-en"))
        app.http.add(FakeHttpClient.saved("hallstatt-de"))
        switchLocation(on = true)
        open(ACCESS_FINE_LOCATION, ACCESS_COARSE_LOCATION)
        waitFor("Looking for your position…")
        simulatePosition()
        waitFor("in German")
    }

    @Test
    fun `a tap on a place reads its article aloud`() {
        app.voice.millisPerPart = SilentVoice.LONG
        app.http.add(FakeHttpClient.saved("giverny-en"))
        app.http.add(FakeHttpClient.saved("text-kursaal-en"))
        switchLocation(on = true)
        open(ACCESS_FINE_LOCATION, ACCESS_COARSE_LOCATION)
        waitFor("Looking for your position…")
        simulatePosition()
        waitFor("Giverny")
        screen.onNodeWithText("Giverny").performScrollTo().performClick()
        waitFor("Now playing: Giverny")
        assertEquals(StoryService::class.java.name, shadowOf(app).nextStartedService.component?.className)
        screen.onNodeWithText("Pause").performScrollTo().performClick()
        waitFor("Paused: Giverny")
        app.storyTeller.stop()
    }

    /** The same place as in the position, so its symbol is in the middle of the map. */
    private fun openMap() {
        app.voice.millisPerPart = SilentVoice.LONG
        app.http.add(HttpAnswer(200, """{"query":{"pages":[{"pageid":9,"title":"Old mill","fullurl":"https://x/9","coordinates":[{"lat":43.3172,"lon":-1.9821}]}]}}"""))
        switchLocation(on = true)
        open(ACCESS_FINE_LOCATION, ACCESS_COARSE_LOCATION)
        waitFor("Looking for your position…")
        simulatePosition()
        waitFor("Old mill")
        screen.onNodeWithText("Show the map").performScrollTo().performClick()
    }

    private val map get() = screen.onNodeWithContentDescription("Map. Places on it: 1. The list shows the same places.")

    @Test
    fun `a tap on a symbol shows a card, and only Listen starts the story`() {
        openMap()
        app.http.add(FakeHttpClient.saved("card-kursaal-en"))
        app.http.add(FakeHttpClient.saved("licence-kursaal-en"))
        map.performTouchInput { click(center) }
        waitFor("Image: generalpoteito, CC BY-SA 2.5")
        screen.onNode(hasText("The Kursaal Congress Centre", substring = true)).assertExists()
        screen.onNodeWithText("© OpenStreetMap contributors").assertIsDisplayed()
        assertEquals(emptyList(), app.voice.spoken)
        // The middle of the map has moved, but the tiles are those around the position.
        val tiles = app.files.requests.map { it.first }.filter { "openstreetmap" in it }
        assertTrue(tiles.isNotEmpty() && tiles.all { Regex("https://tile.openstreetmap.org/16/3240[67]/2400[12].png").matches(it) }, "$tiles")
        app.http.add(FakeHttpClient.saved("text-kursaal-en"))
        screen.onNodeWithText("Listen").performScrollTo().performClick()
        waitFor("Now playing: Old mill")
        assertEquals(setOf("en:9"), app.heard.keys.value)
        app.storyTeller.stop()
        screen.onNodeWithText("Back to the list").performScrollTo().performClick()
        screen.onNodeWithText("Show the map").assertExists()
    }

    @Test
    fun `without the map and Wikipedia, a place can still be heard from its card`() {
        app.files.answer = null
        openMap()
        waitFor("The map can't be loaded right now. The app tries again by itself. You can still tap the places.")
        app.http.add(HttpAnswer(404, ""))
        map.performTouchInput { click(center) }
        waitFor("There is no introduction right now. You can still listen.")
        app.http.add(FakeHttpClient.saved("text-kursaal-en"))
        screen.onNodeWithText("Listen").performScrollTo().performClick()
        waitFor("Now playing: Old mill")
        app.storyTeller.stop()
    }

    @Test
    fun `the map can be moved and finds back`() {
        openMap()
        map.performTouchInput { swipeLeft() }
        map.performTouchInput { click(center) }
        screen.onNodeWithText("Listen").assertDoesNotExist()
        screen.onNodeWithContentDescription("Zoom in").performClick()
        scenario!!.recreate()
        screen.onNodeWithText("Where I am").performClick()
        app.http.add(HttpAnswer(404, ""))
        map.performTouchInput { click(center) }
        waitFor("Listen")
    }

    @Test
    fun `with a key the AI tells the story, in the language of the profile`() {
        app.voice.millisPerPart = SilentVoice.LONG
        app.keys.save(AiService.Claude, null, ApiKey.of("not-a-real-key-1234")!!)
        app.settings.change { choose(3) }
        app.storyModel.answer("Schaut mal, ", "ein Garten! Hier hat ein Maler gewohnt.")
        app.http.add(FakeHttpClient.saved("ocean-en"))
        app.http.add(FakeHttpClient.saved("giverny-en"))
        app.http.add(FakeHttpClient.saved("text-kursaal-en"))
        switchLocation(on = true)
        open(ACCESS_FINE_LOCATION, ACCESS_COARSE_LOCATION)
        waitFor("Looking for your position…")
        simulatePosition()
        waitFor("Giverny")
        screen.onNodeWithText("Giverny").performScrollTo().performClick()
        waitFor("Now playing: Giverny")
        screen.onNode(hasText("Retold by AI", substring = true)).assertExists()
        assertEquals("Schaut mal, ein Garten!", app.voice.spoken.first())
        app.storyTeller.stop()
    }

    @Test
    fun `without internet the position still works`() {
        repeat(3) { app.http.add(null) }
        switchLocation(on = true)
        open(ACCESS_FINE_LOCATION, ACCESS_COARSE_LOCATION)
        waitFor("Looking for your position…")
        simulatePosition()
        waitFor("No news from Wikipedia")
        waitFor("Accurate to 8 m")
    }

    @Test
    fun `position from Android is shown, also after the phone is turned`() {
        app.http.add(FakeHttpClient.saved("ocean-en"))
        switchLocation(on = true)
        open(ACCESS_FINE_LOCATION, ACCESS_COARSE_LOCATION)
        waitFor("Looking for your position…")
        simulatePosition()
        waitFor("43.31720 / -1.98210")
        waitFor("Accurate to 8 m")
        scenario!!.recreate()
        waitFor("43.31720 / -1.98210")
    }

    @Test
    fun `switched off location shows a message and recovers`() {
        switchLocation(on = false)
        open(ACCESS_FINE_LOCATION, ACCESS_COARSE_LOCATION)
        waitFor("Location is switched off")
        switchLocation(on = true)
        waitFor("Looking for your position…")
    }

    @Test
    fun `GPS stops when the app is closed`() {
        switchLocation(on = true)
        open(ACCESS_FINE_LOCATION, ACCESS_COARSE_LOCATION)
        waitFor("Looking for your position…")
        assertEquals(1, shadowOf(locationManager).getLocationRequests(LocationManager.FUSED_PROVIDER).size)
        scenario!!.close()
        // A search in the background may need a moment to end as well.
        screen.waitUntil(15_000) {
            shadowOf(app.mainLooper).idleFor(Duration.ofSeconds(1))
            shadowOf(locationManager).getLocationRequests(LocationManager.FUSED_PROVIDER).isEmpty()
        }
    }
}
