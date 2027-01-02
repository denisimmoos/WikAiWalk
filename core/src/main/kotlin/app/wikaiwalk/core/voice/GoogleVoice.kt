package app.wikaiwalk.core.voice

import app.wikaiwalk.core.Clock
import app.wikaiwalk.core.ai.AiException
import app.wikaiwalk.core.ai.AiProblem
import app.wikaiwalk.core.ai.ApiKey
import app.wikaiwalk.core.ai.KeyTester
import app.wikaiwalk.core.storage.Take
import app.wikaiwalk.core.storage.tolerantJson
import app.wikaiwalk.core.usage.Allowance
import app.wikaiwalk.core.wiki.HttpClient
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import java.io.File
import java.io.IOException
import java.util.Base64

/** Why the phone's voice reads instead. [problem] is null when the budget of the month is used up. */
data class GoogleVoiceFailure(val problem: AiProblem?, val detail: String? = null)

/**
 * Google Chirp 3 HD, with the user's own [key]. Every text is counted by the [meter] first. After a
 * failure it says no at once for a while, so that nobody waits for it again and again.
 */
class GoogleVoice(
    private val http: HttpClient,
    private val meter: CharacterMeter,
    private val allowance: Allowance,
    private val clock: Clock,
    private val background: CoroutineDispatcher = Dispatchers.IO,
    private val key: suspend () -> ApiKey?,
) : KeyTester {
    private val mutableFailure = MutableStateFlow<GoogleVoiceFailure?>(null)

    /** Of the last text, null when it was spoken. */
    val failure: StateFlow<GoogleVoiceFailure?> = mutableFailure

    @Volatile
    private var quietUntil = Long.MIN_VALUE

    suspend fun speakToFile(text: String, file: File, voice: String): VoiceResult {
        if (!allowance.isOn) {
            mutableFailure.value = GoogleVoiceFailure(AiProblem.SwitchedOff)
            return VoiceResult.Failed
        }
        if (clock.nowMillis() < quietUntil) return VoiceResult.Failed
        val problem = try {
            val key = key() ?: throw AiException(AiProblem.NoKey)
            val sound = ask(text, voice, key)
            if (sound == null) {
                GoogleVoiceFailure(null)
            } else {
                withContext(background) { file.writeBytes(sound) }
                null
            }
        } catch (e: AiException) {
            quietUntil = clock.nowMillis() + PAUSE_MILLIS
            GoogleVoiceFailure(e.problem, e.detail)
        } catch (_: IOException) {
            return VoiceResult.Failed // The phone is full. Its own voice then says so.
        }
        mutableFailure.value = problem
        return if (problem == null) VoiceResult.Done else VoiceResult.Failed
    }

    /** Another voice reads from now on, so an old failure is no news any more. */
    fun onNotWanted() {
        mutableFailure.value = null
    }

    /** Speaks one word, which also shows if billing and the service itself are switched on. */
    override suspend fun test(key: ApiKey): AiException? = try {
        val sound = ask("Hello.", TEST_VOICE, key)
        quietUntil = Long.MIN_VALUE
        mutableFailure.value = if (sound == null) GoogleVoiceFailure(null) else null
        null
    } catch (e: AiException) {
        e
    }

    /** Null when the budget is used up. */
    private suspend fun ask(text: String, voice: String, key: ApiKey, sounds: String? = SOUNDS[text].takeIf { voice.startsWith("de-") }): ByteArray? {
        if (!allowance.isOn) throw AiException(AiProblem.SwitchedOff)
        when (withContext(background) { meter.take(text.length.toLong(), allowance.limit) }) {
            Take.Taken -> Unit
            Take.OverLimit -> {
                allowance.onBudgetReached()
                return null
            }
            Take.NotSaved -> throw AiException(AiProblem.NotCounted)
        }
        val body = buildJsonObject {
            putJsonObject("input") {
                put("text", text)
                if (sounds != null) putJsonObject("customPronunciations") {
                    putJsonArray("pronunciations") {
                        addJsonObject {
                            put("phrase", text)
                            put("phoneticEncoding", "PHONETIC_ENCODING_IPA")
                            put("pronunciation", sounds)
                        }
                    }
                }
            }
            putJsonObject("voice") {
                put("languageCode", voice.split('-').take(2).joinToString("-"))
                put("name", voice)
            }
            // Small to load on the way, and it sounds better than the MP3 that Google offers.
            putJsonObject("audioConfig") { put("audioEncoding", "OGG_OPUS") }
        }.toString()
        val lines = StringBuilder()
        val answer = try {
            withTimeoutOrNull(LONGEST_WAIT_MILLIS) {
                http.post(ADDRESS, mapOf("X-Goog-Api-Key" to key.secret, "Content-Type" to "application/json"), body) { lines.append(it) }
            } ?: throw AiException(AiProblem.TooSlow)
        } catch (e: IOException) {
            throw AiException(AiProblem.NoConnection, cause = e)
        }
        if (answer.status != 200) {
            // Google charges only for what it has spoken. Nobody knows if a lost answer was charged, so that one stays in the count.
            withContext(background) { meter.correct(text.length.toLong(), 0) }
            val problem = problem(answer.status, answer.body, key)
            // Google may not know one of the sounds. The word as it is written is better than none.
            if (sounds != null && problem.problem == AiProblem.of(400)) return ask(text, voice, key, sounds = null)
            throw problem
        }
        if (meter.used.value > CharacterMeter.FREE) allowance.onCosts()
        return withContext(background) {
            try {
                Base64.getDecoder().decode(tolerantJson.decodeFromString<Sound>(lines.toString()).audioContent)
            } catch (_: IllegalArgumentException) {
                null
            }
        }?.takeIf { it.isNotEmpty() } ?: throw AiException(AiProblem.NoAnswer)
    }

    private fun problem(status: Int, body: String, key: ApiKey): AiException {
        val error = try {
            tolerantJson.decodeFromString<Answer>(body).error
        } catch (_: IllegalArgumentException) {
            null // Not from Google itself, for example a page of the network in between.
        }
        val problem = when (error?.details.orEmpty().firstNotNullOfOrNull { it.reason }) {
            "API_KEY_INVALID" -> AiProblem.Refused
            "BILLING_DISABLED" -> AiProblem.Unpaid
            else -> AiProblem.of(status)
        }
        return AiException(problem, key.hideIn(error?.message))
    }

    @Serializable
    private data class Sound(val audioContent: String = "")

    @Serializable
    private data class Answer(val error: Error? = null)

    @Serializable
    private data class Error(val message: String? = null, val details: List<Detail> = emptyList())

    @Serializable
    private data class Detail(val reason: String? = null)

    companion object {
        const val ADDRESS = "https://texttospeech.googleapis.com/v1/text:synthesize"
        const val PAUSE_MILLIS = 60_000L
        const val LONGEST_WAIT_MILLIS = 15_000L
        /** Words that a German voice reads wrongly, with the sounds of their own dialect. */
        private val SOUNDS = mapOf("Grüezi" to "ˈɡʁyːətsi")
        private const val TEST_VOICE = "en-US-Chirp3-HD-Kore"
    }
}

/**
 * The phone's voices, and those of Google once there is a key. A Google voice that fails is not
 * replaced here: whoever asks decides what comes instead.
 */
class AllVoices(
    private val phone: Voice,
    private val google: GoogleVoice,
    private val hasGoogleKey: suspend () -> Boolean,
    private val phoneCountry: () -> String,
) : Voice {
    override suspend fun speakToFile(text: String, language: String, file: File, voice: String?): VoiceResult =
        ReadAloud.text(text, language).let { spoken ->
            if (voice != null && isGoogleVoice(voice)) google.speakToFile(spoken, file, voice) else phone.speakToFile(spoken, language, file, voice)
        }

    override suspend fun options(language: String): List<VoiceOption> =
        (if (hasGoogleKey()) googleOptions(language, phoneCountry()) else emptyList()) + phone.options(language)

    /** The voice for somebody who has not chosen one, from this [country] if there is one. Null means that the phone chooses. */
    suspend fun usual(language: String, gender: VoiceGender? = null, country: String = phoneCountry()): String? =
        if (hasGoogleKey()) googleOptions(language, country).usual(gender) else null
}
