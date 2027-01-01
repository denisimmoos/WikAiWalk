package app.wikaiwalk.voice

import android.app.Application
import android.content.Intent
import android.media.AudioManager
import android.os.Looper
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.test.core.app.ApplicationProvider
import app.wikaiwalk.core.voice.NarratorState
import app.wikaiwalk.core.voice.Story
import app.wikaiwalk.core.voice.VoiceResult
import app.wikaiwalk.core.wiki.Article
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.asFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import kotlin.test.assertEquals
import kotlin.test.assertFalse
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
    private var chosenVoice: String? = null
    private val picture = CompletableDeferred<ByteArray?>()
    private var ownName: String? = null
    private val narrator by lazy { PlayerNarrator(app, voice, folder.root, scope, { chosenVoice }, { ownName ?: it.title }) { picture.await() } }

    private fun story(parts: Int, id: Long = 1) =
        Story(Article(id, "en", "Kursaal", 0.0, 0.0, "https://x", 1), "en", List(parts) { "Part $it." }.asFlow())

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
    fun `when the chosen voice stops working, the phone's own one goes on`() {
        chosenVoice = "Ann"
        voice.result = { if (it == 1) VoiceResult.Failed else VoiceResult.Done }
        narrator.play(story(3))
        waitFor<NarratorState.Finished>()
        assertEquals(listOf("Part 0.", "Part 1.", "Part 1.", "Part 2."), voice.spoken)
        assertEquals(listOf("Ann", "Ann", null, null), voice.voices)
        assertEquals(3, narrator.player.mediaItemCount)
    }

    private fun changeVoice(name: String?) {
        chosenVoice = name
        narrator.onVoiceChanged()
    }

    @Test
    fun `another voice goes on with the story at once, from the part that is spoken`() {
        chosenVoice = "Ann"
        voice.shortTexts += "Part 0."
        voice.millisPerPart = SilentVoice.LONG
        narrator.play(story(3))
        waitUntil("the second part") { narrator.part.value == 1 }
        voice.spoken.clear()
        voice.voices.clear()
        changeVoice("Ben")
        waitUntil("the new voice") { voice.voices.isNotEmpty() && narrator.state.value is NarratorState.Speaking }
        assertEquals("Part 1.", voice.spoken.first())
        assertEquals(setOf<String?>("Ben"), voice.voices.toSet())
        assertEquals(1, narrator.part.value)
        // From the start, nothing of the old voice is left.
        voice.spoken.clear()
        narrator.repeat()
        waitUntil("the first part") { "Part 0." in voice.spoken && narrator.part.value == 1 }
        assertEquals(setOf<String?>("Ben"), voice.voices.toSet())
    }

    @Test
    fun `a paused story stays silent, and goes on with the new voice`() {
        voice.millisPerPart = SilentVoice.LONG
        chosenVoice = "Ann"
        narrator.play(story(1))
        waitFor<NarratorState.Speaking>()
        narrator.pause()
        waitFor<NarratorState.Paused>()
        changeVoice("Ben")
        shadowOf(Looper.getMainLooper()).idle()
        assertIs<NarratorState.Paused>(narrator.state.value)
        assertEquals(listOf<String?>("Ann"), voice.voices)
        narrator.resume()
        waitFor<NarratorState.Speaking>()
        assertEquals(listOf<String?>("Ann", "Ben"), voice.voices)
    }

    @Test
    fun `a finished story is repeated with the new voice`() {
        chosenVoice = "Ann"
        narrator.play(story(2))
        waitFor<NarratorState.Finished>()
        changeVoice("Ben")
        shadowOf(Looper.getMainLooper()).idle()
        assertIs<NarratorState.Finished>(narrator.state.value)
        narrator.repeat()
        waitFor<NarratorState.Speaking>()
        waitFor<NarratorState.Finished>()
        assertEquals(listOf<String?>("Ann", "Ann", "Ben", "Ben"), voice.voices)
        assertEquals(listOf("Part 0.", "Part 1.", "Part 0.", "Part 1."), voice.spoken)
    }

    @Test
    fun `the same voice again changes nothing`() {
        voice.millisPerPart = SilentVoice.LONG
        chosenVoice = "Ann"
        voice.result = { if (it == 0) VoiceResult.Failed else VoiceResult.Done }
        narrator.play(story(1))
        waitFor<NarratorState.Speaking>()
        changeVoice("Ann")
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(listOf("Ann", null), voice.voices)
        assertIs<NarratorState.Speaking>(narrator.state.value)
    }

    @Test
    fun `waits for parts that are still being written`() {
        val slow = flow {
            repeat(3) {
                emit("Part $it.")
                delay(3000)
            }
        }
        narrator.play(Story(Article(1, "de", "Kursaal", 0.0, 0.0, "https://x", 1), "en", slow))
        waitFor<NarratorState.Speaking>()
        waitFor<NarratorState.Finished>()
        assertEquals(3, voice.spoken.size)
    }

    @Test
    fun `a story without words fails`() {
        narrator.play(story(0))
        waitFor<NarratorState.Failed>()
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
    fun `a story that was interrupted begins in its middle, and a repeat begins at its start`() {
        voice.millisPerPart = SilentVoice.LONG
        narrator.play(story(4), from = 2)
        assertEquals(2, narrator.part.value)
        waitFor<NarratorState.Speaking>()
        assertEquals(2, narrator.part.value)
        assertEquals("2", narrator.player.currentMediaItem?.mediaId)
        narrator.repeat()
        waitUntil("the start") { narrator.state.value is NarratorState.Speaking && narrator.part.value == 0 }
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
        assertTrue(narrator.isHeldByPhone)
        request.listener.onAudioFocusChange(AudioManager.AUDIOFOCUS_GAIN)
        waitFor<NarratorState.Speaking>()
        narrator.pause()
        waitFor<NarratorState.Paused>()
        assertTrue(!narrator.isHeldByPhone)
    }

    @Test
    fun `after a call of a quarter of an hour, the story still goes on`() {
        voice.millisPerPart = SilentVoice.LONG
        narrator.play(story(1))
        waitFor<NarratorState.Speaking>()
        val request = shadowOf(app.getSystemService(AudioManager::class.java)).lastAudioFocusRequest
        request.listener.onAudioFocusChange(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT)
        waitFor<NarratorState.Paused>()
        repeat(15) {
            shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMinutes(1))
            Thread.sleep(20) // The player has a thread of its own.
        }
        assertIs<NarratorState.Paused>(narrator.state.value)
        request.listener.onAudioFocusChange(AudioManager.AUDIOFOCUS_GAIN)
        waitFor<NarratorState.Speaking>()
    }

    @Test
    fun `a player that was stuck for a moment goes on, and the story isn't lost`() {
        voice.millisPerPart = 3_000
        narrator.play(story(2))
        waitFor<NarratorState.Speaking>()
        // The clock runs ahead while the thread of the player doesn't come along.
        shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(12))
        waitUntil("the end") { narrator.state.value is NarratorState.Finished || narrator.state.value is NarratorState.Failed }
        assertIs<NarratorState.Finished>(narrator.state.value)
    }

    /** Lists its files late the first time, like a phone that is busy. */
    private class SlowFolder(folder: File, private val until: CountDownLatch) : File(folder.path) {
        private val wasAsked = AtomicBoolean()

        override fun listFiles(): Array<File>? {
            if (!wasAsked.getAndSet(true)) until.await(1, TimeUnit.SECONDS)
            return super.listFiles()
        }
    }

    @Test
    fun `the clean-up of the story before doesn't delete the new one`() {
        val isNewThere = CountDownLatch(1)
        val narrator = PlayerNarrator(app, voice, SlowFolder(folder.root, isNewThere), scope, { null })
        voice.beforePart = {
            isNewThere.countDown()
            // Enough for the late clean-up.
            Thread.sleep(300)
        }
        voice.result = { if (folder.root.list().orEmpty().isEmpty()) VoiceResult.Failed else VoiceResult.Done }
        narrator.play(story(2))
        Thread.sleep(100) // The first clean-up has begun.
        narrator.play(story(2, id = 2))
        waitUntil("the end") { narrator.state.value is NarratorState.Finished || narrator.state.value is NarratorState.Failed }
        assertIs<NarratorState.Finished>(narrator.state.value)
        narrator.stop()
        narrator.player.release()
    }

    @Test
    fun `a missing voice is reported, and the next story works`() {
        voice.result = { if (it == 0) VoiceResult.NoVoice else VoiceResult.Done }
        narrator.play(story(3))
        waitFor<NarratorState.Failed>()
        assertEquals(VoiceResult.NoVoice, assertIs<NarratorState.Failed>(narrator.state.value).reason)
        narrator.play(story(1, id = 2))
        waitFor<NarratorState.Finished>()
    }

    @Test
    fun `a voice that fails in the middle says so after the good parts`() {
        voice.result = { if (it == 2) VoiceResult.Failed else VoiceResult.Done }
        val heard = mutableSetOf<Int>()
        narrator.player.addListener(object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                if (isPlaying) heard += narrator.player.currentMediaItemIndex
            }

            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                if (mediaItem != null) heard += narrator.player.currentMediaItemIndex
            }
        })
        narrator.play(story(5))
        waitFor<NarratorState.Failed>()
        assertEquals(3, voice.spoken.size)
        assertEquals(setOf(0, 1), heard)
        // The next story knows nothing of it.
        voice.result = { VoiceResult.Done }
        narrator.play(story(2, id = 2))
        waitFor<NarratorState.Finished>()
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
    fun `previous on the headphones means the story, not the part, and next is only there on a tour`() {
        voice.millisPerPart = SilentVoice.LONG
        val pressed = mutableListOf<String>()
        var isTour = false
        val buttons = StoryPlayer(
            narrator.player,
            onPlay = { pressed += "play" },
            onPause = { pressed += "pause" },
            onRepeat = { pressed += "repeat" },
            onStop = { pressed += "stop" },
            canSkip = { isTour },
            onSkip = { pressed += "skip" },
        )
        narrator.play(story(3))
        waitFor<NarratorState.Speaking>()
        assertFalse(buttons.isCommandAvailable(Player.COMMAND_SEEK_TO_NEXT))
        buttons.seekToPrevious()
        buttons.stop()
        buttons.pause()
        buttons.play()
        isTour = true
        buttons.refresh()
        buttons.seekToNext()
        assertEquals(listOf("repeat", "stop", "pause", "play", "skip"), pressed)
    }

    @Test
    fun `the lock screen shows the name that the user has given to the place`() {
        ownName = "The casino"
        narrator.play(story(parts = 1))
        waitFor<NarratorState.Speaking>()
        assertEquals("The casino", narrator.player.mediaMetadata.title)
    }

    @Test
    fun `a late picture changes only the notification, not the sound`() {
        voice.millisPerPart = 2_000
        narrator.play(story(parts = 5))
        waitFor<NarratorState.Speaking>()
        assertEquals(null, narrator.player.mediaMetadata.artworkData)
        val part = narrator.player.currentMediaItemIndex
        news.clear()
        picture.complete(byteArrayOf(1, 2))
        waitUntil("the picture") { narrator.player.mediaMetadata.artworkData?.size == 2 }
        assertEquals(part, narrator.player.currentMediaItemIndex)
        assertEquals("Kursaal", narrator.player.mediaMetadata.title)
        waitFor<NarratorState.Finished>()
        assertFalse(news.any { it is NarratorState.Preparing || it is NarratorState.Paused })
        assertEquals(2, narrator.player.mediaMetadata.artworkData?.size)
    }

    @Test
    fun `after a question, the cut sentence starts again, and a goodbye can be left out`() {
        voice.millisPerPart = SilentVoice.LONG
        voice.shortTexts += "Part 0."
        narrator.play(story(3))
        waitUntil("the second part") { narrator.part.value == 1 && narrator.player.currentPosition > 0 }
        narrator.pause()
        waitFor<NarratorState.Paused>()
        var sentence = -1
        scope.launch { sentence = narrator.backToSentence() }
        waitUntil("the beginning of the sentence") { sentence == 0 && narrator.player.currentPosition == 0L }
        assertEquals(1, narrator.part.value)
        narrator.resume()
        waitFor<NarratorState.Speaking>()
        narrator.pause()
        waitFor<NarratorState.Paused>()
        narrator.finish()
        shadowOf(Looper.getMainLooper()).idle()
        assertIs<NarratorState.Finished>(narrator.state.value)
        assertTrue(!narrator.player.isPlaying)
        narrator.repeat()
        waitFor<NarratorState.Speaking>()
    }
}
