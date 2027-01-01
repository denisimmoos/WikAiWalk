package app.wikaiwalk.voice

import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.Voice
import androidx.test.core.app.ApplicationProvider
import app.wikaiwalk.core.voice.VoiceOption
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
import kotlin.test.assertFalse
import kotlin.test.assertNotSame
import kotlin.test.assertTrue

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

    private fun speak(language: String, engineAnswers: Int? = TextToSpeech.SUCCESS, seconds: Long = 1, name: String? = null) =
        ask(engineAnswers, seconds) { voice.speakToFile("Hello", language, File(folder.root, "part.wav"), name) }

    private fun <T> ask(engineAnswers: Int? = TextToSpeech.SUCCESS, seconds: Long = 1, question: suspend () -> T): T {
        val result = CoroutineScope(Dispatchers.Main.immediate).async { question() }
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
    fun `an engine in use that knows no voice is started afresh, as Android may have ended it`() {
        speak("de")
        val first = ShadowTextToSpeech.getLastTextToSpeechInstance()
        assertFalse(shadowOf(first).isShutdown)
        assertEquals(VoiceResult.NoVoice, speak("de"))
        val second = ShadowTextToSpeech.getLastTextToSpeechInstance()
        assertTrue(shadowOf(first).isShutdown)
        assertNotSame(first, second)
        ask { voice.options("de") }
        assertTrue(shadowOf(second).isShutdown)
    }

    @Test
    fun `an engine that can't start is a failure`() {
        assertEquals(VoiceResult.Failed, speak("en", engineAnswers = TextToSpeech.ERROR))
    }

    @Test
    fun `an engine that never answers is a failure, not an endless wait`() {
        assertEquals(VoiceResult.Failed, speak("en", engineAnswers = null, seconds = 25))
    }

    @Test
    fun `only installed voices of the language are offered, and only those can speak`() {
        fun voice(name: String, language: Locale, vararg features: String) =
            ShadowTextToSpeech.addVoice(Voice(name, language, Voice.QUALITY_HIGH, Voice.LATENCY_NORMAL, true, features.toSet()))
        voice("Ann", Locale.UK)
        voice("Uwe", Locale.GERMANY)
        voice("Bob", Locale.UK, TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED)
        assertEquals(listOf(VoiceOption("Ann", "GB", Voice.QUALITY_HIGH, needsInternet = true)), ask { this.voice.options("en") })
        assertEquals(VoiceResult.NoVoice, speak("en", name = "Bob"))
        // Android has another code for Norwegian than Wikipedia.
        voice("Kari", Locale.forLanguageTag("nb-NO"))
        assertEquals(listOf("Kari"), ask { this.voice.options("no") }.map { it.name })
    }
}
