package app.wikaiwalk.voice

import android.content.Context
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import app.wikaiwalk.core.voice.Voice
import app.wikaiwalk.core.voice.VoiceResult
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/** The phone's own voice. Its engine is another app, which can be missing, slow or crash. */
class AndroidVoice(private val context: Context) : Voice {
    private val oneAtATime = Mutex()
    private var engine: TextToSpeech? = null
    private var language: String? = null
    private var counter = 0
    private val waiting = ConcurrentHashMap<String, CompletableDeferred<Boolean>>()

    override suspend fun speakToFile(text: String, language: String, file: File): VoiceResult = oneAtATime.withLock {
        var result = trySpeak(text, language, file)
        if (result == VoiceResult.Failed) {
            // A fresh engine helps when Android has ended the old one.
            shutDown()
            result = trySpeak(text, language, file)
        }
        result
    }

    private suspend fun trySpeak(text: String, language: String, file: File): VoiceResult {
        val engine = engine ?: start() ?: return VoiceResult.Failed
        if (language != this.language) {
            if (!choose(engine, language)) return VoiceResult.NoVoice
            this.language = language
        }
        val id = "part-${counter++}"
        val done = CompletableDeferred<Boolean>()
        waiting[id] = done
        try {
            if (engine.synthesizeToFile(text, Bundle(), file, id) != TextToSpeech.SUCCESS) return VoiceResult.Failed
            val spoken = withTimeoutOrNull(SPEAK_TIMEOUT_MILLIS) { done.await() } ?: false
            return if (spoken && file.length() > 0) VoiceResult.Done else VoiceResult.Failed
        } finally {
            waiting.remove(id)
        }
    }

    private suspend fun start(): TextToSpeech? {
        val ready = CompletableDeferred<Int>()
        val started = withContext(Dispatchers.Main) { TextToSpeech(context) { ready.complete(it) } }
        val status = withTimeoutOrNull(START_TIMEOUT_MILLIS) { ready.await() }
        if (status != TextToSpeech.SUCCESS) {
            Log.w(TAG, "The voice engine doesn't start: $status")
            started.shutdown()
            return null
        }
        started.setOnUtteranceProgressListener(Listener())
        engine = started
        return started
    }

    private fun choose(engine: TextToSpeech, language: String): Boolean {
        // The phone's own locale also names the country, so de-CH is preferred over plain de there.
        val phone = Locale.getDefault()
        val locale = if (phone.language == language) phone else Locale.forLanguageTag(language)
        if (engine.setLanguage(locale) < TextToSpeech.LANG_AVAILABLE) return false

        fun isOnPhone(voice: android.speech.tts.Voice) =
            !voice.isNetworkConnectionRequired && TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED !in voice.features.orEmpty()

        val chosen = engine.voice ?: return true
        if (isOnPhone(chosen)) return true
        val better = engine.voices.orEmpty()
            .filter { it.locale.language == chosen.locale.language && isOnPhone(it) }
            .maxWithOrNull(compareBy({ it.quality }, { it.name }))
        if (better != null) return engine.setVoice(better) == TextToSpeech.SUCCESS
        return TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED !in chosen.features.orEmpty()
    }

    private fun shutDown() {
        engine?.shutdown()
        engine = null
        language = null
    }

    private inner class Listener : UtteranceProgressListener() {
        override fun onStart(id: String) = Unit

        override fun onDone(id: String) = finish(id, true)

        @Deprecated("Android still calls it on some engines", ReplaceWith("onError(id, errorCode)"))
        override fun onError(id: String) = finish(id, false)

        override fun onError(id: String, errorCode: Int) {
            Log.w(TAG, "The voice engine reports error $errorCode")
            finish(id, false)
        }

        override fun onStop(id: String, interrupted: Boolean) = finish(id, false)

        private fun finish(id: String, spoken: Boolean) {
            waiting[id]?.complete(spoken)
        }
    }

    private companion object {
        const val TAG = "AndroidVoice"
        const val START_TIMEOUT_MILLIS = 10_000L
        const val SPEAK_TIMEOUT_MILLIS = 30_000L
    }
}
