package app.wikaiwalk.voice

import android.os.Looper
import android.speech.tts.TextToSpeech
import androidx.test.core.app.ApplicationProvider
import app.wikaiwalk.core.voice.VoiceResult
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowTextToSpeech
import java.io.File
import java.time.Duration
import java.util.Locale
import kotlin.test.assertEquals

@RunWith(RobolectricTestRunner::class)
class AndroidVoiceTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val voice by lazy { AndroidVoice(ApplicationProvider.getApplicationContext()) }

    @Before
    fun reset() {
        ShadowTextToSpeech.reset()
        ShadowTextToSpeech.addLanguageAvailability(Locale.ENGLISH)
    }

    private fun speak(language: String, engineAnswers: Int? = TextToSpeech.SUCCESS, seconds: Long = 1): VoiceResult {
        val file = File(folder.root, "part.wav")
        val result = CoroutineScope(Dispatchers.Main.immediate).async { voice.speakToFile("Hello", language, file) }
        val main = shadowOf(Looper.getMainLooper())
        repeat(3) {
            main.idle()
            val engine = ShadowTextToSpeech.getLastTextToSpeechInstance() ?: return@repeat
            engineAnswers?.let { shadowOf(engine).onInitListener.onInit(it) }
        }
        repeat(50) {
            main.idleFor(Duration.ofMillis(seconds * 20))
            Thread.sleep(2)
        }
        check(result.isCompleted)
        return runBlocking { result.await() }
    }

    @Test
    fun `a language without a voice is reported`() {
        assertEquals(VoiceResult.NoVoice, speak("de"))
    }

    @Test
    fun `an engine that can't start is a failure`() {
        assertEquals(VoiceResult.Failed, speak("en", engineAnswers = TextToSpeech.ERROR))
    }

    @Test
    fun `an engine that never answers is a failure, not an endless wait`() {
        assertEquals(VoiceResult.Failed, speak("en", engineAnswers = null, seconds = 25))
    }
}
