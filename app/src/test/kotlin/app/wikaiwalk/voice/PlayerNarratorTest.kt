package app.wikaiwalk.voice

import android.app.Application
import android.content.Intent
import android.media.AudioManager
import android.os.Looper
import androidx.media3.common.Player
import androidx.test.core.app.ApplicationProvider
import app.wikaiwalk.core.voice.NarratorState
import app.wikaiwalk.core.voice.Story
import app.wikaiwalk.core.voice.VoiceResult
import app.wikaiwalk.core.wiki.Article
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** Uses the real player with files full of silence. */
@RunWith(RobolectricTestRunner::class)
class PlayerNarratorTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val app: Application = ApplicationProvider.getApplicationContext()
    private val scope = CoroutineScope(Job() + Dispatchers.Main.immediate)
    private val voice = SilentVoice()
    private val narrator by lazy { PlayerNarrator(app, voice, folder.root, scope) }

    private fun story(parts: Int, id: Long = 1) =
        Story(Article(id, "en", "Kursaal", 0.0, 0.0, 1, 1, "https://x", 1), List(parts) { "Part $it." })

    private val news = mutableListOf<NarratorState>()

    /** Also finds a state that has already passed since the last call. */
    private inline fun <reified T : NarratorState> waitFor() {
        waitUntil("${T::class.simpleName}") { news.any { it is T } }
        news.subList(0, news.indexOfFirst { it is T } + 1).clear()
    }

    private fun waitUntil(what: String, isTrue: () -> Boolean) {
        val end = System.nanoTime() + 20_000_000_000
        while (!isTrue()) {
            check(System.nanoTime() < end) { "Waited for $what, but it is ${narrator.state.value}" }
            shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(10))
            Thread.sleep(2)
        }
    }

    @Before
    fun listen() {
        scope.launch { narrator.state.collect { news += it } }
    }

    @After
    fun release() {
        narrator.stop()
        narrator.player.release()
        scope.cancel()
    }

    @Test
    fun `plays all parts to the end`() {
        narrator.play(story(6))
        assertIs<NarratorState.Preparing>(narrator.state.value)
        waitFor<NarratorState.Speaking>()
        waitFor<NarratorState.Finished>()
        assertEquals(6, voice.spoken.size)
        assertEquals(5, narrator.player.currentMediaItemIndex)
    }

    @Test
    fun `speaks only a little ahead`() {
        voice.millisPerPart = SilentVoice.LONG
        narrator.play(story(50))
        waitFor<NarratorState.Speaking>()
        waitUntil("two parts ahead") { voice.spoken.size >= 3 }
        assertTrue(voice.spoken.size <= 4, "${voice.spoken.size}")
    }

    @Test
    fun `pause, go on, repeat and stop`() {
        voice.millisPerPart = SilentVoice.LONG
        narrator.play(story(2))
        waitFor<NarratorState.Speaking>()
        narrator.pause()
        waitFor<NarratorState.Paused>()
        narrator.resume()
        waitFor<NarratorState.Speaking>()
        narrator.pause()
        waitFor<NarratorState.Paused>()
        narrator.repeat()
        waitFor<NarratorState.Speaking>()
        assertEquals(0, narrator.player.currentMediaItemIndex)
        narrator.stop()
        assertEquals(NarratorState.Idle, narrator.state.value)
        waitUntil("silence") { !narrator.player.isPlaying }
        assertEquals(NarratorState.Idle, narrator.state.value)
    }

    @Test
    fun `removed headphones pause the story`() {
        voice.millisPerPart = SilentVoice.LONG
        narrator.play(story(1))
        waitFor<NarratorState.Speaking>()
        app.sendBroadcast(Intent(AudioManager.ACTION_AUDIO_BECOMING_NOISY))
        waitFor<NarratorState.Paused>()
    }

    @Test
    fun `a call pauses the story, and it goes on afterwards`() {
        voice.millisPerPart = SilentVoice.LONG
        narrator.play(story(1))
        waitFor<NarratorState.Speaking>()
        val request = shadowOf(app.getSystemService(AudioManager::class.java)).lastAudioFocusRequest
        request.listener.onAudioFocusChange(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT)
        waitFor<NarratorState.Paused>()
        request.listener.onAudioFocusChange(AudioManager.AUDIOFOCUS_GAIN)
        waitFor<NarratorState.Speaking>()
    }

    @Test
    fun `a missing voice is reported, and the next story works`() {
        voice.result = { if (it == 0) VoiceResult.NoVoice else VoiceResult.Done }
        narrator.play(story(3))
        waitFor<NarratorState.Failed>()
        assertEquals(NarratorState.Failed(story(3), VoiceResult.NoVoice), narrator.state.value)
        narrator.play(story(1, id = 2))
        waitFor<NarratorState.Finished>()
    }

    @Test
    fun `a voice that fails in the middle ends the story after the good parts`() {
        voice.result = { if (it == 2) VoiceResult.Failed else VoiceResult.Done }
        narrator.play(story(5))
        waitFor<NarratorState.Finished>()
        assertEquals(3, voice.spoken.size)
    }

    @Test
    fun `a new story replaces the old one`() {
        voice.millisPerPart = SilentVoice.LONG
        narrator.play(story(5))
        waitFor<NarratorState.Speaking>()
        narrator.play(story(1, id = 2))
        waitFor<NarratorState.Speaking>()
        assertEquals(2, (narrator.state.value as NarratorState.Speaking).story.article.id)
        assertEquals(1, narrator.player.mediaItemCount)
    }

    @Test
    fun `next and previous on the headphones mean the story, not the part`() {
        voice.millisPerPart = SilentVoice.LONG
        val pressed = mutableListOf<String>()
        val buttons = StoryPlayer(
            narrator.player,
            interlude = { null },
            onPlay = { pressed += "play" },
            onPause = { pressed += "pause" },
            onNext = { pressed += "next" },
            onRepeat = { pressed += "repeat" },
            onStop = { pressed += "stop" },
        )
        narrator.play(story(3))
        waitFor<NarratorState.Speaking>()
        assertTrue(buttons.isCommandAvailable(Player.COMMAND_SEEK_TO_NEXT))
        buttons.seekToNext()
        buttons.seekToPrevious()
        buttons.stop()
        buttons.pause()
        buttons.play()
        assertEquals(listOf("next", "repeat", "stop", "pause", "play"), pressed)
    }
}
