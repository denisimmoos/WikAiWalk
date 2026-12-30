package app.wikaiwalk.voice

import android.app.NotificationManager
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.MediaStyleNotificationHelper
import app.wikaiwalk.TestApplication
import app.wikaiwalk.core.voice.StoryState
import app.wikaiwalk.core.voice.VoiceResult
import app.wikaiwalk.core.walk.TourPhase
import app.wikaiwalk.core.wiki.Article
import app.wikaiwalk.core.wiki.FakeHttpClient
import kotlinx.coroutines.awaitCancellation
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
class StoryServiceTest {
    private val app: TestApplication = ApplicationProvider.getApplicationContext()
    private val article = Article(1, "en", "Kursaal", 0.0, 0.0, "https://x", 1)
    private val service = Robolectric.buildService(StoryService::class.java, Intent(app, StoryService::class.java))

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
        app.storyTeller.tell(article)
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

    /** What headphones, lock screen and Android's media controls talk to. */
    private fun connect(): MediaController {
        val token = MediaStyleNotificationHelper.MediaStyle.getSessionToken(shadowOf(service.get()).lastForegroundNotification)
        val future = MediaController.Builder(app, checkNotNull(token)).buildAsync()
        waitUntil { future.isDone }
        return future.get()
    }

    @Test
    fun `headphone buttons control a story, also when the app is closed`() {
        app.phoneVoice.millisPerPart = SilentVoice.LONG
        tell()
        waitUntil { app.storyTeller.state.value is StoryState.Speaking }
        val buttons = connect()
        waitUntil { buttons.mediaMetadata.title.toString() == "Kursaal" }
        buttons.pause()
        waitUntil { app.storyTeller.state.value is StoryState.Paused }
        assertFalse(shadowOf(service.get()).isStoppedBySelf)
        buttons.play()
        waitUntil { app.storyTeller.state.value is StoryState.Speaking }
        buttons.release()
    }

    @Test
    fun `the media controls of newer Android versions have a button that stops`() {
        app.phoneVoice.millisPerPart = SilentVoice.LONG
        tell()
        waitUntil { app.storyTeller.state.value is StoryState.Speaking }
        // The simulated Android doesn't pass on the buttons themselves. Media3 only tells it about them with this one.
        val session = service.get().session
        waitUntil { session.mediaNotificationControllerInfo != null }
        assertEquals(listOf("Stop"), session.mediaButtonPreferences.map { it.displayName.toString() })
    }

    @Test
    fun `the notification can pause, go on and stop`() {
        app.phoneVoice.millisPerPart = SilentVoice.LONG
        tell()
        waitUntil { app.storyTeller.state.value is StoryState.Speaking }
        fun buttons() = shadowOf(service.get()).lastForegroundNotification.actions
        fun press(index: Int) {
            service.get().onStartCommand(shadowOf(buttons()[index].actionIntent).savedIntent, 0, 2)
        }
        assertEquals(listOf("Pause", "Stop"), buttons().map { it.title.toString() })
        press(0)
        waitUntil { app.storyTeller.state.value is StoryState.Paused }
        waitUntil { buttons()[0].title.toString() == "Go on" }
        press(0)
        waitUntil { app.storyTeller.state.value is StoryState.Speaking }
        press(1)
        assertEquals(StoryState.Idle, app.storyTeller.state.value)
        waitUntil { shadowOf(service.get()).isStoppedBySelf }
    }

    @Test
    fun `the phone stays awake while a story is prepared, and no longer`() {
        app.http.add(null)
        app.storyTeller.tell(article)
        service.create().startCommand(0, 1)
        shadowOf(Looper.getMainLooper()).idle()
        assertTrue(ShadowPowerManager.getLatestWakeLock().isHeld)
        app.storyTeller.stop()
        shadowOf(Looper.getMainLooper()).idle()
        assertFalse(ShadowPowerManager.getLatestWakeLock().isHeld)
    }

    @Test
    fun `when Android ends the service, the story stops too`() {
        app.phoneVoice.millisPerPart = SilentVoice.LONG
        tell()
        waitUntil { app.storyTeller.state.value is StoryState.Speaking }
        service.destroy()
        isDestroyed = true
        assertEquals(StoryState.Idle, app.storyTeller.state.value)
        assertTrue(!app.narrator.player.playWhenReady || app.narrator.player.mediaItemCount == 0)
    }

    private fun warnings() = shadowOf(app.getSystemService(NotificationManager::class.java)).allNotifications
        .filter { it.channelId == "warnings" }.map { shadowOf(it) }

    @Test
    fun `with the screen off, a problem of the AI is a notification, and the plain article plays`() {
        app.phoneVoice.millisPerPart = SilentVoice.LONG
        tell()
        waitUntil { app.storyTeller.state.value is StoryState.Speaking }
        val warning = warnings().single()
        assertEquals("You hear the plain article", warning.contentTitle.toString())
        assertTrue(warning.contentText.startsWith("Add a Claude key"))
        app.notice.isAppVisible = true
        assertEquals(0, warnings().size)
        app.http.add(FakeHttpClient.saved("text-kursaal-en"))
        app.storyTeller.tell(article.copy(id = 2))
        waitUntil { app.storyTeller.state.value is StoryState.Speaking }
        assertEquals(0, warnings().size)
    }

    @Test
    fun `with the screen off, a voice that fails in the middle is a notification`() {
        app.phoneVoice.result = { if (it == 1) VoiceResult.Failed else VoiceResult.Done }
        tell()
        waitUntil { app.storyTeller.state.value is StoryState.Failed }
        assertTrue(warnings().any { it.contentTitle.toString() == "The voice doesn't work" })
        app.notice.isAppVisible = true
        assertEquals(0, warnings().size)
    }

    @Test
    fun `the phone stays awake while the player waits for the next part`() {
        app.phoneVoice.beforePart = { if (it > 0) awaitCancellation() }
        tell()
        waitUntil { app.storyTeller.state.value is StoryState.Speaking }
        val lock = ShadowPowerManager.getLatestWakeLock()
        lock.release()
        waitUntil { app.narrator.player.playbackState == Player.STATE_ENDED }
        assertTrue(lock.isHeld)
    }

    @Test
    fun `when the app is swiped away, a story goes on, but not one that waits`() {
        app.phoneVoice.millisPerPart = SilentVoice.LONG
        tell()
        waitUntil { app.storyTeller.state.value is StoryState.Speaking }
        service.get().onTaskRemoved(null)
        assertTrue(app.storyTeller.state.value is StoryState.Speaking)
        app.storyTeller.pause()
        waitUntil { app.storyTeller.state.value is StoryState.Paused }
        service.get().onTaskRemoved(null)
        assertEquals(StoryState.Idle, app.storyTeller.state.value)
        waitUntil { shadowOf(service.get()).isStoppedBySelf }
    }

    private val place = article.copy(wikidataId = "Q1")

    private fun beginTour() {
        app.phoneVoice.millisPerPart = SilentVoice.LONG
        app.http.otherwise = { FakeHttpClient.saved("text-kursaal-en") }
        app.tour.start(place)
        service.create().startCommand(0, 1)
        waitUntil { app.storyTeller.state.value is StoryState.Speaking }
    }

    private fun shown() = shadowOf(app.getSystemService(NotificationManager::class.java)).getNotification(1) ?: shadowOf(service.get()).lastForegroundNotification
    private fun titles() = shown().actions.map { it.title.toString() }
    private fun press(title: String) {
        service.get().onStartCommand(shadowOf(shown().actions.single { it.title.toString() == title }.actionIntent).savedIntent, 0, 2)
    }

    @Test
    fun `on a tour, the service may use the position and stays between two stories`() {
        beginTour()
        assertEquals(ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK or ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION, service.get().foregroundServiceType)
        assertEquals(listOf("Pause", "Skip", "Stop"), titles())
        press("Skip")
        waitUntil { titles() == listOf("Pause", "Stop") }
        assertEquals("Automatic tour", shadowOf(shown()).contentTitle.toString())
        assertFalse(shadowOf(service.get()).isStoppedBySelf)
        press("Pause")
        waitUntil { titles() == listOf("Go on", "Stop") }
        assertEquals("Paused, 60 min left", shadowOf(shown()).contentText.toString())
        assertEquals(TourPhase.Paused, app.tour.state.value.phase)
        press("Go on")
        waitUntil { app.tour.state.value.phase == TourPhase.Running }
        press("Stop")
        waitUntil { shadowOf(service.get()).isStoppedBySelf }
        assertEquals(TourPhase.Off, app.tour.state.value.phase)
    }

    @Test
    fun `next on the headphones skips a story on a tour, and a pause stops the clock`() {
        beginTour()
        val buttons = connect()
        waitUntil { buttons.isCommandAvailable(Player.COMMAND_SEEK_TO_NEXT) }
        buttons.pause()
        waitUntil { app.tour.state.value.phase == TourPhase.Paused }
        buttons.play()
        waitUntil { app.tour.state.value.phase == TourPhase.Running }
        buttons.seekToNext()
        waitUntil { app.storyTeller.state.value == StoryState.Idle }
        assertEquals(TourPhase.Running, app.tour.state.value.phase)
        buttons.release()
    }

    @Test
    fun `when the app is swiped away, a tour goes on, but not one that waits`() {
        beginTour()
        service.get().onTaskRemoved(null)
        assertEquals(TourPhase.Running, app.tour.state.value.phase)
        app.tour.pause()
        waitUntil { app.storyTeller.state.value is StoryState.Paused }
        service.get().onTaskRemoved(null)
        assertEquals(TourPhase.Off, app.tour.state.value.phase)
        waitUntil { shadowOf(service.get()).isStoppedBySelf }
    }

    @Test
    fun `when Android ends the service, the tour stops too`() {
        beginTour()
        service.destroy()
        isDestroyed = true
        assertEquals(TourPhase.Off, app.tour.state.value.phase)
        assertEquals(StoryState.Idle, app.storyTeller.state.value)
    }
}
