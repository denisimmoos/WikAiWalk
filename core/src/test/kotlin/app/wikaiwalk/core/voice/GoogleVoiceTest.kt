package app.wikaiwalk.core.voice

import app.wikaiwalk.core.WallClock
import app.wikaiwalk.core.ai.AiProblem
import app.wikaiwalk.core.ai.ApiKey
import app.wikaiwalk.core.settings.GlobalSettings
import app.wikaiwalk.core.settings.Profile
import app.wikaiwalk.core.settings.UserSettings
import app.wikaiwalk.core.storage.MemoryTextStore
import app.wikaiwalk.core.storage.Take
import app.wikaiwalk.core.usage.AlertKind
import app.wikaiwalk.core.usage.FakeAllowance
import app.wikaiwalk.core.wiki.FakeHttpClient
import app.wikaiwalk.core.wiki.HttpAnswer
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import java.time.Instant
import java.util.Base64
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class GoogleVoiceTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val http = FakeHttpClient()
    private val store = MemoryTextStore()
    private var time = Instant.parse("2026-12-25T12:00:00Z")
    private val meter = CharacterMeter(store, WallClock { time.toEpochMilli() })
    private val allowance = FakeAllowance(CharacterMeter.LIMIT)
    private var now = 0L
    private var key = ApiKey.of("not-a-real-key-1234")
    private val google = GoogleVoice(http, meter, allowance, { now }) { key }
    private val file by lazy { folder.newFile() }
    private val kore = "de-DE-Chirp3-HD-Kore"

    private val sound = byteArrayOf(1, 2, 3)

    /** Google spreads its answers over several lines. */
    private val good = HttpAnswer(200, "{\n  \"audioContent\": \"${Base64.getEncoder().encodeToString(sound)}\"\n}\n")

    private fun error(status: Int, reason: String) =
        HttpAnswer(status, """{"error":{"code":$status,"message":"Told by Google.","details":[{"@type":"x","reason":"$reason"},{"locale":"en-US"}]}}""")

    @Test
    fun `speaks into a file, with the key only in the header`() = runTest {
        http.add(good)
        assertEquals(VoiceResult.Done, google.speakToFile("Schau \"hoch\".", file, kore))
        assertContentEquals(sound, file.readBytes())
        assertEquals(GoogleVoice.ADDRESS, http.requests.single())
        assertEquals("not-a-real-key-1234", http.headers.single()["X-Goog-Api-Key"])
        assertEquals(
            """{"input":{"text":"Schau \"hoch\"."},"voice":{"languageCode":"de-DE","name":"$kore"},"audioConfig":{"audioEncoding":"OGG_OPUS"}}""",
            http.bodies.single(),
        )
        assertEquals(13, meter.used.value)
        assertEquals(null, google.failure.value)
    }

    @Test
    fun `a Swiss greeting is read with its own sounds, or as it is written when Google does not know them`() = runTest {
        http.add(good)
        assertEquals(VoiceResult.Done, google.speakToFile("Grüezi", file, kore))
        assertTrue(""""customPronunciations":{"pronunciations":[{"phrase":"Grüezi","phoneticEncoding":"PHONETIC_ENCODING_IPA","pronunciation":"ˈɡʁyːətsi"}]}""" in http.bodies.last())
        http.add(HttpAnswer(400, ""))
        http.add(good)
        assertEquals(VoiceResult.Done, google.speakToFile("Grüezi", file, kore))
        assertEquals(3, http.bodies.size)
        assertTrue("customPronunciations" !in http.bodies.last())
        assertEquals(12, meter.used.value)
    }

    @Test
    fun `every failure has its reason`() = runTest {
        for ((answer, problem) in listOf(
            // The first one is what Google really answers to a wrong key.
            error(400, "API_KEY_INVALID") to AiProblem.Refused,
            error(403, "SERVICE_DISABLED") to AiProblem.NotAllowed,
            error(403, "API_KEY_SERVICE_BLOCKED") to AiProblem.NotAllowed,
            error(403, "BILLING_DISABLED") to AiProblem.Unpaid,
            error(429, "RATE_LIMIT_EXCEEDED") to AiProblem.TooManyRequests,
            HttpAnswer(503, "<html>") to AiProblem.ServiceDown,
            HttpAnswer(400, "") to AiProblem.Unclear,
            HttpAnswer(200, "<html>Welcome to our hotel</html>") to AiProblem.NoAnswer,
            HttpAnswer(200, "{}") to AiProblem.NoAnswer,
            null to AiProblem.NoConnection,
        )) {
            now += GoogleVoice.PAUSE_MILLIS
            http.add(answer)
            assertEquals(VoiceResult.Failed, google.speakToFile("Hi", file, kore))
            assertEquals(problem, google.failure.value?.problem)
        }
        // Two answers without a sound and a lost one. Google refused all others, so they cost nothing.
        assertEquals(6L, meter.used.value)
        now += GoogleVoice.PAUSE_MILLIS
        key = null
        assertEquals(VoiceResult.Failed, google.speakToFile("Hi", file, kore))
        assertEquals(AiProblem.NoKey, google.failure.value?.problem)
    }

    @Test
    fun `after a failure it is not asked for a minute, unless a key works`() = runTest {
        http.add(null)
        google.speakToFile("Hi", file, kore)
        now += GoogleVoice.PAUSE_MILLIS - 1
        assertEquals(VoiceResult.Failed, google.speakToFile("Hi", file, kore))
        assertEquals(1, http.requests.size)
        http.add(good)
        assertEquals(null, google.test(key!!))
        http.add(good)
        assertEquals(VoiceResult.Done, google.speakToFile("Hi", file, kore))
        http.add(error(403, "SERVICE_DISABLED"))
        assertEquals("Told by Google.", google.test(key!!)?.detail)
    }

    @Test
    fun `stops before the free characters are used up, and starts again next month`() = runTest {
        assertEquals(Take.Taken, meter.take(CharacterMeter.LIMIT - 5, CharacterMeter.LIMIT))
        assertEquals(VoiceResult.Failed, google.speakToFile("Too long", file, kore))
        assertEquals(GoogleVoiceFailure(null), google.failure.value)
        assertEquals(emptyList(), http.requests)
        // It is already January in London, but not yet in California.
        time = Instant.parse("2027-01-01T07:00:00Z")
        assertEquals(Take.OverLimit, meter.take(6, CharacterMeter.LIMIT))
        time = Instant.parse("2027-01-01T09:00:00Z")
        http.add(good)
        assertEquals(VoiceResult.Done, google.speakToFile("Too long", file, kore))
        assertEquals(8L, meter.used.value)
        time = Instant.parse("2026-12-25T12:00:00Z")
        assertEquals(Take.Taken, meter.take(1, CharacterMeter.LIMIT))
        assertEquals(9L, meter.used.value)
    }

    @Test
    fun `a clock that was far ahead doesn't stop the count from starting again`() {
        time = Instant.parse("2031-05-01T12:00:00Z")
        assertEquals(Take.Taken, meter.take(7, CharacterMeter.LIMIT))
        time = Instant.parse("2026-12-25T12:00:00Z")
        assertEquals(Take.Taken, meter.take(1, CharacterMeter.LIMIT))
        assertEquals(8L, meter.used.value)
        time = Instant.parse("2027-01-25T12:00:00Z")
        meter.refresh()
        assertEquals(0L, meter.used.value)
    }

    @Test
    fun `with a budget it goes on after the free characters, and says that it costs`() = runTest {
        meter.take(CharacterMeter.FREE - 2, CharacterMeter.FREE)
        allowance.limit = CharacterMeter.FREE + 5
        http.add(good)
        google.speakToFile("Hi", file, kore)
        assertEquals(emptyList(), allowance.alerts)
        http.add(good)
        assertEquals(VoiceResult.Done, google.speakToFile("Hello", file, kore))
        assertEquals(listOf(AlertKind.Costs), allowance.alerts)
        assertEquals(VoiceResult.Failed, google.speakToFile("Hi", file, kore))
        assertEquals(listOf(AlertKind.Costs, AlertKind.BudgetReached), allowance.alerts)
    }

    @Test
    fun `switched off it gets no request, and speaks at once when it is on again`() = runTest {
        allowance.isOn = false
        assertEquals(VoiceResult.Failed, google.speakToFile("Hi", file, kore))
        assertEquals(AiProblem.SwitchedOff, google.failure.value?.problem)
        assertEquals(AiProblem.SwitchedOff, google.test(key!!)?.problem)
        assertEquals(emptyList(), http.requests)
        allowance.isOn = true
        http.add(good)
        assertEquals(VoiceResult.Done, google.speakToFile("Hi", file, kore))
    }

    @Test
    fun `the count survives a restart, and an unreadable or unsaved one means stop`() {
        meter.take(100, CharacterMeter.LIMIT)
        val restarted = CharacterMeter(store, WallClock { time.toEpochMilli() })
        restarted.refresh()
        assertEquals(100L, restarted.used.value)
        store.texts[CharacterMeter.FILE] = "broken"
        assertEquals(Take.OverLimit, meter.take(1, CharacterMeter.LIMIT))
        time = Instant.parse("2027-01-15T12:00:00Z")
        assertEquals(Take.Taken, meter.take(1, CharacterMeter.LIMIT))
        val full = object : app.wikaiwalk.core.storage.TextStore {
            override fun read(name: String): String? = null
            override fun write(name: String, text: String) = false
        }
        assertEquals(Take.NotSaved, CharacterMeter(full, WallClock { 0 }).take(1, CharacterMeter.LIMIT))
    }

    @Test
    fun `Google's voices come first, in the language, and only with a key`() = runTest {
        val phoneOption = VoiceOption("de-phone", "CH", 500, needsInternet = false)
        val asked = mutableListOf<String?>()
        val phone = object : Voice {
            override suspend fun speakToFile(text: String, language: String, file: java.io.File, voice: String?) =
                VoiceResult.Done.also { asked += voice }
            override suspend fun options(language: String) = listOf(phoneOption)
        }
        var hasKey = false
        val all = AllVoices(phone, google, { hasKey }, { "CH" })
        assertEquals(listOf(phoneOption), all.options("de"))
        assertEquals(null, all.usual("de"))
        hasKey = true
        val sorted = bestFirst(all.options("de"), "CH")
        assertEquals(31, sorted.size)
        assertEquals(kore, sorted.first().name)
        assertEquals(phoneOption, sorted.last())
        assertEquals(kore, all.usual("de"))
        assertEquals(null, all.usual("ca"))
        assertEquals("de-DE-Chirp3-HD-Charon", all.usual("de", VoiceGender.Man))
        assertEquals(17, sorted.of(VoiceGender.Man).size)
        assertEquals(15, sorted.of(VoiceGender.Woman).size)
        assertEquals("en-US-Chirp3-HD-Kore", all.usual("en"))
        assertEquals("en-GB-Chirp3-HD-Kore", googleOptions("en", "GB").first().name)
        all.speakToFile("Hi", "de", file, "de-phone")
        all.speakToFile("Hi", "de", file, null)
        http.add(good)
        all.speakToFile("Hi", "de", file, kore)
        assertEquals(listOf("de-phone", null), asked)
        assertEquals(1, http.requests.size)
    }

    @Test
    fun `a new key replaces the chosen voices of the phone, but not those of Google`() {
        val user = UserSettings(
            global = GlobalSettings(voices = mapOf("en" to "phone", "de" to kore)),
            profiles = listOf(Profile(1, voice = "phone"), Profile(2, voice = kore)),
        ).withoutPhoneVoices()
        assertEquals(mapOf("de" to kore), user.global.voices)
        assertEquals(listOf(null, kore), user.profiles.map { it.voice })
    }

    @Test
    fun `its failure is no news any more when another voice reads`() = runTest {
        http.add(error(403, "API_KEY_INVALID"))
        google.speakToFile("Hallo.", file, kore)
        assertTrue(google.failure.value != null)
        google.onNotWanted()
        assertEquals(null, google.failure.value)
    }
}
