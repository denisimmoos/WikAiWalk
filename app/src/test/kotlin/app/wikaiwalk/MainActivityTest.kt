package app.wikaiwalk

import android.Manifest.permission.ACCESS_COARSE_LOCATION
import android.Manifest.permission.ACCESS_FINE_LOCATION
import android.content.Context
import android.location.Location
import android.location.LocationManager
import android.os.SystemClock
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import app.wikaiwalk.core.tour.TourMemory
import app.wikaiwalk.core.voice.StoryState
import app.wikaiwalk.core.wiki.FakeHttpClient
import app.wikaiwalk.tour.TourService
import app.wikaiwalk.voice.SilentVoice
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration
import kotlin.test.assertEquals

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
            screen.onAllNodes(hasText(text)).fetchSemanticsNodes().isNotEmpty()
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
    fun `places around the position are listed, the best first`() {
        app.http.add(FakeHttpClient.saved("san-sebastian-en"))
        switchLocation(on = true)
        open(ACCESS_FINE_LOCATION, ACCESS_COARSE_LOCATION)
        waitFor("Looking for your position…")
        simulatePosition()
        waitFor("Beach of La Concha")
        val places = listOf("San Sebastián", "San Sebastián Cathedral", "María Cristina Bridge")
            .map { screen.onNodeWithText(it).fetchSemanticsNode().positionInRoot.y }
        assertEquals(places.sorted(), places)
        waitFor("77 m, 325 visits in 30 days")
        waitFor("Visits 50%, closeness 92%, detail 79%")
    }

    @Test
    fun `a tap on Listen reads the article aloud`() {
        app.voice.millisPerPart = SilentVoice.LONG
        app.http.add(FakeHttpClient.saved("giverny-en"))
        app.http.add(FakeHttpClient.saved("text-kursaal-en"))
        switchLocation(on = true)
        open(ACCESS_FINE_LOCATION, ACCESS_COARSE_LOCATION)
        waitFor("Looking for your position…")
        simulatePosition()
        waitFor("Giverny")
        screen.onNodeWithContentDescription("Listen to Giverny").performScrollTo().performClick()
        waitFor("Now playing: Giverny")
        assertEquals(TourService::class.java.name, shadowOf(app).nextStartedService.component?.className)
        screen.onNodeWithText("Pause").performScrollTo().performClick()
        waitFor("Paused: Giverny")
        app.tour.stop()
    }

    @Test
    fun `an interrupted tour is offered again`() {
        TourMemory(app.store, app.wallClock).save(setOf("en:1"))
        switchLocation(on = true)
        open(ACCESS_FINE_LOCATION, ACCESS_COARSE_LOCATION)
        waitFor("Your tour was cut off")
        screen.onNodeWithText("Go on with the tour").performScrollTo().performClick()
        waitFor("Your tour")
        assertEquals(setOf("en:1"), app.tour.state.value.heard)
        app.tour.stop()
    }

    @Test
    fun `a tour announces a spot by itself`() {
        app.voice.millisPerPart = SilentVoice.LONG
        app.http.add(FakeHttpClient.saved("san-sebastian-en"))
        app.http.add(FakeHttpClient.saved("text-kursaal-en"))
        switchLocation(on = true)
        open(ACCESS_FINE_LOCATION, ACCESS_COARSE_LOCATION)
        waitFor("Start tour")
        screen.onNodeWithText("Start tour").performScrollTo().performClick()
        waitFor("Waiting for an exact position…")
        simulatePosition()
        waitFor("Now playing: San Sebastián Cathedral")
        waitFor("Telling a story.")
        screen.onNodeWithText("Stop tour").performScrollTo().performClick()
        waitFor("Start tour")
        assertEquals(StoryState.Idle, app.storyTeller.state.value)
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
