package app.wikaiwalk.tour

import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import app.wikaiwalk.TestApplication
import app.wikaiwalk.core.voice.StoryLength
import app.wikaiwalk.core.voice.StoryState
import app.wikaiwalk.core.wiki.Article
import app.wikaiwalk.core.wiki.FakeHttpClient
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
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
        app.storyTeller.tell(article, StoryLength.Introduction)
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
        service.destroy()
    }

    @Test
    fun `when Android ends the service, the story stops too`() {
        app.voice.millisPerPart = 60_000
        tell()
        waitUntil { app.storyTeller.state.value is StoryState.Speaking }
        service.destroy()
        assertEquals(StoryState.Idle, app.storyTeller.state.value)
        assertTrue(!app.narrator.player.playWhenReady || app.narrator.player.mediaItemCount == 0)
    }
}
