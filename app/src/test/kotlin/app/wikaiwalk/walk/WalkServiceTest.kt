package app.wikaiwalk.walk

import android.Manifest.permission.ACCESS_COARSE_LOCATION
import android.Manifest.permission.ACCESS_FINE_LOCATION
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.location.Location
import android.location.LocationManager
import android.os.Looper
import android.os.SystemClock
import androidx.test.core.app.ApplicationProvider
import app.wikaiwalk.TestApplication
import app.wikaiwalk.core.voice.StoryState
import app.wikaiwalk.core.walk.Vibration
import app.wikaiwalk.core.wiki.FakeHttpClient
import java.time.Duration
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** The app is not on the screen in any of these. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [31, 37], application = TestApplication::class)
class WalkServiceTest {
    private val app: TestApplication = ApplicationProvider.getApplicationContext()
    private val manager = app.getSystemService(Context.LOCATION_SERVICE) as LocationManager
    private val service = Robolectric.buildService(WalkService::class.java, Intent(app, WalkService::class.java))
    private var isDestroyed = false

    /** Waits until GPS is off, because what still runs would end in the middle of the next test. */
    @After
    fun destroy() {
        if (!isDestroyed) service.destroy()
        waitUntil { shadowOf(manager).getLocationRequests(LocationManager.FUSED_PROVIDER).isEmpty() }
    }

    private fun start() {
        shadowOf(app).grantPermissions(ACCESS_FINE_LOCATION, ACCESS_COARSE_LOCATION)
        shadowOf(manager).setLocationEnabled(true)
        shadowOf(manager).setProviderEnabled(LocationManager.FUSED_PROVIDER, true)
        service.create().startCommand(0, 1)
        idle()
    }

    private fun idle(time: Duration = Duration.ofMillis(10)) = shadowOf(Looper.getMainLooper()).idleFor(time)

    private fun waitUntil(isTrue: () -> Boolean) {
        val end = System.nanoTime() + 20_000_000_000
        while (!isTrue()) {
            check(System.nanoTime() < end) { "Felt ${app.vibrator.felt}, asked ${app.http.requests}" }
            idle()
            Thread.sleep(2)
        }
    }

    private fun walkTo(latitude: Double, longitude: Double) = shadowOf(manager).simulateLocation(
        Location(LocationManager.FUSED_PROVIDER).apply {
            this.latitude = latitude
            this.longitude = longitude
            accuracy = 7f
            time = System.currentTimeMillis()
            elapsedRealtimeNanos = SystemClock.elapsedRealtimeNanos()
        },
    )

    private fun title(): String {
        val shown = shadowOf(app.getSystemService(NotificationManager::class.java)).allNotifications.single { it.channelId == "walk" }
        return shadowOf(shown).contentTitle.toString()
    }

    @Test
    fun `with the screen off, the phone vibrates near a sight and stays silent`() {
        app.http.add(FakeHttpClient.saved("san-sebastian-en"))
        start()
        assertEquals(ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION, service.get().foregroundServiceType)
        assertEquals("Your walk", title())
        walkTo(43.3243, -1.978)
        waitUntil { app.vibrator.felt.isNotEmpty() }
        assertEquals(listOf(Vibration.Short), app.vibrator.felt)
        waitUntil { title() == "Near you: Kursaal Congress Centre and Auditorium" }
        assertEquals(StoryState.Idle, app.storyTeller.state.value)
        // Android can refuse a second start while the app isn't visible.
        assertEquals("Your walk", shadowOf(shadowOf(service.get()).lastForegroundNotification).contentTitle.toString())
        // Two hundred metres on, the sight is no longer near.
        idle(Duration.ofSeconds(11))
        walkTo(43.3261, -1.978)
        waitUntil { title() == "Your walk" }
    }

    @Test
    fun `in the pocket GPS is asked less often`() {
        start()
        fun interval() = shadowOf(manager).getLocationRequests(LocationManager.FUSED_PROVIDER).single().intervalMillis
        waitUntil { shadowOf(manager).getLocationRequests(LocationManager.FUSED_PROVIDER).size == 1 }
        assertEquals(10_000, interval())
        app.notice.isAppVisible = true
        idle()
        assertEquals(10_000, interval(), "a page without the map")
        app.isMapShown.value = true
        waitUntil { interval() == 2_000L }
        app.notice.isAppVisible = false
        waitUntil { interval() == 10_000L }
    }

    @Test
    fun `it ends with its button and with the setting, and then GPS stops`() {
        start()
        waitUntil { shadowOf(manager).getLocationRequests(LocationManager.FUSED_PROVIDER).size == 1 }
        val stop = shadowOf(service.get()).lastForegroundNotification.actions.single()
        assertEquals("Stop", stop.title.toString())
        assertFalse(shadowOf(service.get()).isStoppedBySelf)
        service.get().onStartCommand(shadowOf(stop.actionIntent).savedIntent, 0, 2)
        assertEquals(true, shadowOf(service.get()).isStoppedBySelf)
        service.destroy()
        isDestroyed = true
        waitUntil { shadowOf(manager).getLocationRequests(LocationManager.FUSED_PROVIDER).isEmpty() }
    }

    @Test
    fun `switching the vibration off ends it`() {
        start()
        app.settings.change { copy(global = global.copy(vibration = Vibration.Off)) }
        waitUntil { shadowOf(service.get()).isStoppedBySelf }
    }

    @Test
    fun `an app that was only opened stops looking after ten minutes`() {
        start()
        idle(Duration.ofMinutes(9))
        assertFalse(shadowOf(service.get()).isStoppedBySelf)
        idle(Duration.ofMinutes(2))
        assertEquals(true, shadowOf(service.get()).isStoppedBySelf)
    }

    @Test
    fun `during a pause of a tour GPS is off, and it goes on afterwards`() {
        start()
        fun requests() = shadowOf(manager).getLocationRequests(LocationManager.FUSED_PROVIDER).size
        waitUntil { requests() == 1 }
        app.tour.start()
        idle()
        app.tour.pause()
        waitUntil { requests() == 0 }
        idle(Duration.ofMinutes(40))
        assertFalse(shadowOf(service.get()).isStoppedBySelf)
        app.tour.resume()
        waitUntil { requests() == 1 }
        app.tour.end()
        idle()
        assertEquals(1, requests())
    }

    @Test
    fun `on a ride GPS rests and Wikipedia isn't asked`() {
        app.http.add(FakeHttpClient.saved("san-sebastian-en"))
        start()
        fun interval() = shadowOf(manager).getLocationRequests(LocationManager.FUSED_PROVIDER).singleOrNull()?.intervalMillis
        waitUntil { interval() == 10_000L }
        walkTo(43.3229, -1.978)
        waitUntil { app.http.requests.isNotEmpty() }
        idle(Duration.ofSeconds(11))
        // A little more than the pause, or Android could leave one out.
        repeat(6) {
            walkTo(43.3243 + it * 0.0014, -1.978)
            idle(Duration.ofSeconds(11))
        }
        waitUntil { interval() == 60_000L }
        val asked = app.http.requests.size
        repeat(5) {
            walkTo(43.34 + it * 0.0072, -1.978)
            idle(Duration.ofSeconds(61))
        }
        assertEquals(asked, app.http.requests.size)
    }
}
