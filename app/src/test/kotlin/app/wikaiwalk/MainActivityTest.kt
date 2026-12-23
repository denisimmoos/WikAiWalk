package app.wikaiwalk

import android.Manifest.permission.ACCESS_COARSE_LOCATION
import android.Manifest.permission.ACCESS_FINE_LOCATION
import android.app.Application
import android.content.Context
import android.location.Location
import android.location.LocationManager
import android.os.SystemClock
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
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
@Config(sdk = [31, 37])
class MainActivityTest {
    @get:Rule
    val screen = createEmptyComposeRule()

    private val app: Application = ApplicationProvider.getApplicationContext()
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

    private fun waitFor(text: String) {
        screen.waitUntil(5000) {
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
    fun `position from Android is shown, also after the phone is turned`() {
        switchLocation(on = true)
        open(ACCESS_FINE_LOCATION, ACCESS_COARSE_LOCATION)
        waitFor("Looking for your position…")
        shadowOf(locationManager).simulateLocation(
            Location(LocationManager.FUSED_PROVIDER).apply {
                latitude = 43.3172
                longitude = -1.9821
                accuracy = 7.2f
                time = System.currentTimeMillis()
                elapsedRealtimeNanos = SystemClock.elapsedRealtimeNanos()
            },
        )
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
        shadowOf(app.mainLooper).idleFor(Duration.ofSeconds(6))
        assertEquals(0, shadowOf(locationManager).getLocationRequests(LocationManager.FUSED_PROVIDER).size)
    }
}
