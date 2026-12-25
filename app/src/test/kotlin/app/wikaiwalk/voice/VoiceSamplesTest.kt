@file:OptIn(ExperimentalCoroutinesApi::class)

package app.wikaiwalk.voice

import android.app.Application
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import app.wikaiwalk.core.voice.VoiceResult
import app.wikaiwalk.core.voice.VoiceSound
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import java.io.File
import java.time.Duration
import kotlin.test.assertEquals

@RunWith(RobolectricTestRunner::class)
class VoiceSamplesTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val app: Application = ApplicationProvider.getApplicationContext()
    private val voice = SilentVoice()
    private var sounds = 0

    private fun play(name: String = "Ann"): Boolean {
        val samples = VoiceSamples(app, voice, File(folder.root, "new"))
        val heard = CoroutineScope(Dispatchers.Main.immediate).async { samples.play("en", name, VoiceSound(1.5f, pitch = -2)) { sounds++ } }
        val end = System.nanoTime() + 20_000_000_000
        while (!heard.isCompleted) {
            check(System.nanoTime() < end)
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(10))
            Thread.sleep(2)
        }
        return heard.getCompleted()
    }

    @Test
    fun `a sample plays to its end with the voice asked for`() {
        assertEquals(true to 1, play() to sounds)
        assertEquals(listOf<String?>("Ann"), voice.voices)
    }

    @Test
    fun `Google is asked only once for a sample, but again after a failure`() {
        voice.result = { if (it == 0) VoiceResult.Failed else VoiceResult.Done }
        val kore = "en-US-Chirp3-HD-Kore"
        assertEquals(listOf(false, true, true), List(3) { play(kore) })
        assertEquals(2, voice.spoken.size)
        assertEquals(true, play("en-US-Chirp3-HD-Puck"))
        assertEquals(3, voice.spoken.size)
    }

    @Test
    fun `a voice that fails is reported`() {
        voice.result = { VoiceResult.Failed }
        assertEquals(false to 0, play() to sounds)
    }
}
