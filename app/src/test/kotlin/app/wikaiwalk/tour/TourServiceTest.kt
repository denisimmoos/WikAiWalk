package app.wikaiwalk.tour

import android.Manifest
import android.content.Intent
import android.content.pm.ServiceInfo
import android.location.LocationManager
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import androidx.media3.session.MediaController
import androidx.media3.session.MediaStyleNotificationHelper
import app.wikaiwalk.TestApplication
import app.wikaiwalk.core.tour.TourPhase
import app.wikaiwalk.core.voice.StoryState
import app.wikaiwalk.core.wiki.Article
import app.wikaiwalk.core.wiki.FakeHttpClient
import app.wikaiwalk.voice.SilentVoice
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowPowerManager
import java.time.Duration
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [31, 37], application = TestApplication::class)
class TourServiceTest {
    private val app: TestApplication = ApplicationProvider.getApplicationContext()
    private val article = Article(1, "en", "Kursaal", 0.0, 0.0, 1, 1, "https://x", 1)
    private val service = Robolectric.buildService(TourService::class.java, Intent(app, TourService::class.java))

    private var isDestroyed = false

    @After
    fun destroy() {
        if (!isDestroyed) service.destroy()
    }

    private fun waitUntil(isTrue: () -> Boolean) {
        val end = System.nanoTime() + 20_000_000_000
        while (!isTrue()) {
            check(System.nanoTime() < end) { "It is ${app.storyTeller.state.value}" }
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(10))
            Thread.sleep(2)
        }
    }

    private fun tell() {
        app.http.add(FakeHttpClient.saved("text-kursaal-en"))
        app.tour.listen(article)
        service.create().startCommand(0, 1)
    }

    @Test
    fun `runs in the foreground until the story is over`() {
        tell()
        val shadow = shadowOf(service.get())
        assertEquals(ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK, service.get().foregroundServiceType)
        waitUntil { app.storyTeller.state.value is StoryState.Speaking }
        assertFalse(shadow.isStoppedBySelf)
        val shown = shadow.lastForegroundNotification
        assertEquals("Kursaal", shadowOf(shown).contentTitle.toString())
        waitUntil { app.storyTeller.state.value is StoryState.Finished }
        waitUntil { shadow.isStoppedBySelf }
    }

    @Test
    fun `stays for the whole tour, also without a story, and ends with it`() {
        shadowOf(app).grantPermissions(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
        shadowOf(app.getSystemService(LocationManager::class.java)).setProviderEnabled(LocationManager.FUSED_PROVIDER, true)
        app.tour.start()
        service.create().startCommand(0, 1)
        val both = ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION or ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
        assertEquals(both, service.get().foregroundServiceType)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMinutes(10))
        val shadow = shadowOf(service.get())
        assertFalse(shadow.isStoppedBySelf)
        val gps = shadowOf(app.getSystemService(LocationManager::class.java))
        assertEquals(1, gps.getLocationRequests(LocationManager.FUSED_PROVIDER).size)

        app.tour.stop()
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(6))
        assertTrue(shadow.isStoppedBySelf)
        waitUntil { gps.getLocationRequests(LocationManager.FUSED_PROVIDER).isEmpty() }
    }

    private fun startTour() {
        shadowOf(app).grantPermissions(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
        app.tour.start()
        service.create().startCommand(0, 1)
        shadowOf(Looper.getMainLooper()).idle()
    }

    /** What headphones, lock screen and Android's media controls talk to. */
    private fun connect(): MediaController {
        val token = MediaStyleNotificationHelper.MediaStyle.getSessionToken(shadowOf(service.get()).lastForegroundNotification)
        val future = MediaController.Builder(app, checkNotNull(token)).buildAsync()
        waitUntil { future.isDone }
        return future.get()
    }

    @Test
    fun `headphone buttons work between two stories`() {
        startTour()
        val buttons = connect()
        waitUntil { buttons.isPlaying }
        assertEquals("Your tour", buttons.mediaMetadata.title.toString())
        buttons.pause()
        waitUntil { app.tour.state.value.isPaused }
        waitUntil { !buttons.playWhenReady }
        buttons.play()
        waitUntil { !app.tour.state.value.isPaused }
        buttons.release()
    }

    @Test
    fun `headphone buttons control a story, and next leaves it`() {
        app.voice.millisPerPart = SilentVoice.LONG
        startTour()
        app.http.add(FakeHttpClient.saved("text-kursaal-en"))
        app.tour.listen(article)
        waitUntil { app.tour.state.value.phase == TourPhase.Speaking }
        val buttons = connect()
        waitUntil { buttons.mediaMetadata.title.toString() == "Kursaal" }
        buttons.pause()
        waitUntil { app.storyTeller.state.value is StoryState.Paused }
        buttons.play()
        waitUntil { app.storyTeller.state.value is StoryState.Speaking }
        buttons.seekToNext()
        waitUntil { app.tour.state.value.phase != TourPhase.Speaking }
        assertTrue(app.tour.state.value.isRunning)
        waitUntil { buttons.mediaMetadata.title.toString() == "Your tour" }
        buttons.release()
    }

    @Test
    fun `the notification can pause, skip and stop`() {
        startTour()
        val notification = shadowOf(service.get()).lastForegroundNotification
        assertEquals(listOf("Pause", "Next", "Stop tour"), notification.actions.map { it.title.toString() })
        fun press(index: Int) {
            val intent = shadowOf(shadowOf(service.get()).lastForegroundNotification.actions[index].actionIntent).savedIntent
            service.get().onStartCommand(intent, 0, 2)
            shadowOf(Looper.getMainLooper()).idle()
        }
        press(0)
        assertTrue(app.tour.state.value.isPaused)
        press(0)
        assertFalse(app.tour.state.value.isPaused)
        press(2)
        assertFalse(app.tour.state.value.isRunning)
        assertTrue(shadowOf(service.get()).isStoppedBySelf)
    }

    @Test
    fun `the phone stays awake while a story is prepared, and no longer`() {
        app.http.add(null)
        app.tour.listen(article)
        service.create().startCommand(0, 1)
        shadowOf(Looper.getMainLooper()).idle()
        assertTrue(ShadowPowerManager.getLatestWakeLock().isHeld)
        app.tour.stop()
        shadowOf(Looper.getMainLooper()).idle()
        assertFalse(ShadowPowerManager.getLatestWakeLock().isHeld)
    }

    @Test
    fun `when Android ends the service, the story stops too`() {
        app.voice.millisPerPart = SilentVoice.LONG
        tell()
        waitUntil { app.storyTeller.state.value is StoryState.Speaking }
        service.destroy()
        isDestroyed = true
        assertEquals(StoryState.Idle, app.storyTeller.state.value)
        assertTrue(!app.narrator.player.playWhenReady || app.narrator.player.mediaItemCount == 0)
    }
}
