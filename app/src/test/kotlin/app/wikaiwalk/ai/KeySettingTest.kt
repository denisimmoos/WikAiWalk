package app.wikaiwalk.ai

import android.content.ClipData
import android.content.ClipboardManager
import android.content.pm.ApplicationInfo
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import app.wikaiwalk.MainActivity
import app.wikaiwalk.R
import app.wikaiwalk.TestApplication
import app.wikaiwalk.close
import app.wikaiwalk.core.ai.AiProblem
import app.wikaiwalk.core.ai.AiService
import app.wikaiwalk.core.ai.ApiKey
import app.wikaiwalk.core.voice.VoiceGender
import app.wikaiwalk.core.voice.VoiceSound
import app.wikaiwalk.core.wiki.HttpAnswer
import app.wikaiwalk.openSettings
import app.wikaiwalk.openTopic
import app.wikaiwalk.core.weather.Degrees
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLog
import org.xmlpull.v1.XmlPullParser
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [31, 37], application = TestApplication::class)
class KeySettingTest {
    @get:Rule
    val screen = createAndroidComposeRule<MainActivity>()

    private val app: TestApplication = ApplicationProvider.getApplicationContext()
    private val key = "not-a-real-key-1234"

    private fun tap(text: String): SemanticsNodeInteraction = screen.onNodeWithText(text).performScrollTo().performClick()

    /** Keys are read and saved on another thread. */
    private fun waitFor(text: String) = screen.waitUntil(5000) {
        screen.onAllNodes(hasText(text, substring = true)).fetchSemanticsNodes().isNotEmpty()
    }

    private fun paste(text: String) {
        screen.onNodeWithText("Key").performTextInput(text)
        screen.onNodeWithText("Save key").performClick()
    }

    @Test
    fun `paste, test, replace and remove, and the key shows up nowhere`() {
        ShadowLog.clear()
        app.storyModel.fail(AiProblem.Refused)
        screen.openSettings("Stories", "AI key")
        addClaudeKey()
        paste(key)
        waitFor("Claude doesn't accept this key")
        screen.onNodeWithText("Claude key: ends in 1234").assertExists()
        app.storyModel.fail(AiProblem.NoConnection)
        tap("Test key")
        waitFor("The app can't reach Claude")
        app.storyModel.answer("Hello")
        tap("Replace key")
        paste("not-a-real-key-5678")
        waitFor("The key works, and the AI answers.")
        screen.onNodeWithText("Claude key: ends in 5678").assertExists()

        val places = app.store.texts.values + ShadowLog.getLogs().map { "${it.msg} ${it.throwable?.stackTraceToString()}" }
        assertTrue(places.none { "not-a-real" in it })

        tap("Remove key")
        screen.onNodeWithText("Remove").performClick()
        waitFor("Claude key: none yet")
    }

    @Test
    fun `the weather has two switches, its minutes, a key and its own degrees`() {
        screen.openSettings("Weather")
        tap("Add key")
        app.http.add(HttpAnswer(401, """{"cod":401,"message":"Invalid API key"}"""))
        app.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("", " $key\n"))
        screen.onNodeWithText("Paste").performClick()
        screen.onNodeWithText("Save key").performClick()
        waitFor("A new one can take up to two hours")
        screen.onNodeWithText("OpenWeather key: ends in 1234").assertExists()
        app.http.add(HttpAnswer(200, """{"weather":[{"id":800,"icon":"01d"}],"main":{"temp":20.0}}"""))
        tap("Test key")
        waitFor("The key works. The weather now stands on the map")
        // The phone of the test is American.
        screen.onNodeWithText("As on the phone: Fahrenheit, °F").assertIsSelected()
        tap("Celsius, °C")
        assertEquals(Degrees.Celsius, app.settings.user.value.global.degrees)
        screen.onNodeWithContentDescription("Ask for new weather every 15 min").performScrollTo().performSemanticsAction(SemanticsActions.SetProgress) { check(it(23f)) }
        assertEquals(23, app.settings.user.value.global.weatherMinutes)
        screen.onNodeWithContentDescription("Show the weather there when the map has moved 30 km").performScrollTo().performSemanticsAction(SemanticsActions.SetProgress) { check(it(50f)) }
        assertEquals(50, app.settings.user.value.global.weatherKilometers)
        tap("Save the weather with new photos")
        assertEquals(emptySet(), app.settings.user.value.global.switchedOff)
        tap("Show the weather on the map")
        screen.onNodeWithText("Ask for new weather every 23 min").assertDoesNotExist()
        assertEquals(setOf(AiService.OpenWeather), app.settings.user.value.global.switchedOff)
        screen.onNodeWithText("Test key").assertDoesNotExist()
    }

    @Test
    fun `a text that is no key is not saved`() {
        screen.openSettings("Stories", "AI key")
        addClaudeKey()
        paste("hello")
        waitFor("doesn't look like a key")
        assertTrue(app.storyModel.prompts.isEmpty())
    }

    @Test
    fun `a lost Keystore entry asks for the key again`() {
        app.storyModel.answer("Hello")
        screen.openSettings("Stories", "AI key")
        addClaudeKey()
        paste(key)
        waitFor("The key works, and the AI answers.")
        app.keySource.key = null
        tap("Test key")
        waitFor("Please paste it again.")
        app.storyModel.answer("Hello")
        tap("Replace key")
        paste(key)
        waitFor("The key works, and the AI answers.")
    }

    @Test
    fun `an own key belongs to its profile and goes with it`() {
        app.storyModel.answer("Hello")
        screen.onNodeWithContentDescription("Profiles").performClick()
        screen.onNodeWithContentDescription("Edit History fan").performClick()
        tap("AI key")
        screen.onNodeWithText("Claude key: Global: none yet").assertExists()
        tap("Add own key")
        paste(key)
        waitFor("The key works, and the AI answers.")
        screen.onNodeWithText("Claude key: ends in 1234").assertExists()
        tap("Delete this profile")
        screen.onNodeWithText("Delete").performClick()
        screen.waitUntil(5000) { app.store.texts["keys.json"] == "[]" }
    }

    @Test
    fun `nothing goes into a backup or to a new phone`() {
        assertEquals(0, app.applicationInfo.flags and ApplicationInfo.FLAG_ALLOW_BACKUP)
        val rules = app.resources.getXml(R.xml.data_extraction_rules)
        val excluded = mutableMapOf<String, MutableSet<String>>()
        var part = ""
        while (rules.next() != XmlPullParser.END_DOCUMENT) {
            if (rules.eventType != XmlPullParser.START_TAG) continue
            assertFalse(rules.name == "include")
            if (rules.name == "exclude") {
                excluded.getOrPut(part) { mutableSetOf() } += rules.getAttributeValue(null, "domain")
            } else {
                part = rules.name
            }
        }
        for (where in listOf("cloud-backup", "device-transfer")) {
            assertTrue(excluded.getValue(where).containsAll(listOf("root", "file", "sharedpref", "database")))
        }
    }

    private fun addClaudeKey() = tap("Add key")

    @Test
    fun `with a key for Google, its voice reads and can be chosen`() {
        val key = "not-a-real-key-9999"
        app.settings.change { copy(global = global.copy(voices = mapOf("en" to "en-gb-1"))) }
        screen.openSettings("Voice", "Voice")
        waitFor("Voice for English: Voice")
        tap("Google voice key")
        app.http.add(HttpAnswer(403, """{"error":{"message":"Not used before.","details":[{"reason":"SERVICE_DISABLED"}]}}"""))
        tap("Add key")
        paste(key)
        waitFor("Please enable the Cloud Text-to-Speech API")
        screen.onNodeWithText("Google voice key: ends in 9999").assertExists()
        waitFor("Google Kore")
        app.http.add(HttpAnswer(200, """{"audioContent":"AAAA"}"""))
        tap("Test key")
        waitFor("The key works. From now on, Google reads the stories.")
        assertEquals(6L, app.usage.characters.used.value) // Only for the test that Google has answered.
        screen.openTopic("Voice") // closes it
        screen.openTopic("Voice", "Voice")
        waitFor("Voice for English: Google Kore, woman")
        tap("Choose voice for English")
        app.http.add(HttpAnswer(200, """{"audioContent":"AAAA"}""")) // its sample
        tap("Google Charon, man")
        assertEquals("en-US-Chirp3-HD-Charon", app.settings.effective.value.voices["en"])
        assertTrue(app.store.texts.values.none { key in it })
    }

    @Test
    fun `another AI asks for its own key`() {
        app.keys.save(AiService.Claude.name, null, ApiKey.of(key)!!)
        screen.openSettings("Stories", "AI key")
        waitFor("Claude key: ends in 1234")
        tap("AI service")
        tap("ChatGPT")
        screen.onNodeWithText("GPT-6 Luna").assertExists()
        tap("AI key")
        waitFor("ChatGPT key: none yet")
        tap("AI service")
        tap("Claude")
        waitFor("Ends in 1234")
        tap("AI key")
        waitFor("Claude key: ends in 1234")
    }

    @Test
    fun `the model of an AI can be chosen or typed, and the next request uses it`() {
        app.settings.change { copy(global = global.copy(aiService = AiService.Gemini)) }
        screen.openSettings("Stories", "AI model")
        tap("Gemini 3.8 Flash")
        assertEquals("gemini-3.8-flash", app.modelOf(AiService.Gemini).name)
        tap("Another model")
        screen.onNodeWithText("Name of the model").performScrollTo().performTextInput(" gemini-9 ")
        tap("Use this model")
        assertEquals("gemini-9", app.modelOf(AiService.Gemini).name)
        assertEquals("gemini-3.5-flash-lite", app.modelOf(AiService.Gemini, isQuick = true).name)
        app.http.add(HttpAnswer(503, """[{"error":{"code":503,"message":"High demand"}}]"""))
        tap("AI key")
        tap("Add key")
        paste("not-a-real-key-7777")
        waitFor("You can also choose another model")
        assertTrue("\"model\":\"gemini-9\"" in app.http.bodies.last())
        tap("AI model")
        tap("Gemini 3.5 Flash-Lite")
        assertEquals(emptyMap(), app.settings.user.value.global.aiModels)
        assertEquals(app.storyModel.name, app.modelOf(AiService.Claude).name)
    }

    @Test
    fun `every AI has a button for its own guide`() {
        screen.openSettings("Stories", "AI service")
        for (service in AiService.FOR_STORIES) {
            screen.onNode(hasText(service.title) and isSelectable()).performScrollTo().performClick()
            screen.onNodeWithText("How to get a key: ${service.title}").performScrollTo().performClick()
            assertEquals(guideOf(service), shadowOf(app).nextStartedActivity.dataString)
        }
    }

    @Test
    fun `the guide of every service is where the app looks for it`() {
        for (service in AiService.entries) {
            val file = guideOf(service).removePrefix("https://github.com/denisimmoos/WikAiWalk/blob/development/")
            assertTrue("## Get the key" in File("../$file").readLines(), file)
        }
        // Versions 0.36.1 and 0.37.0 open this one too.
        assertTrue(File("../docs/guides/own-ai-key.md").exists())
    }

    @Test
    fun `one key for DeepSeek is good for its AI and its search`() {
        app.keys.save(AiService.DeepSeek.name, null, ApiKey.of("not-a-real-key-5678")!!)
        screen.openSettings("Stories", "AI service")
        screen.onNodeWithText("DeepSeek").performScrollTo().performClick()
        assertEquals(AiService.DeepSeek, app.settings.effective.value.aiService)
        screen.onNodeWithText("DeepSeek Flash").assertExists()
        screen.close()
        screen.openSettings("Places and internet", "AI internet search")
        screen.onNodeWithText("Search the internet for current facts").performScrollTo().performClick()
        assertEquals(AiService.Tavily, app.settings.user.value.global.searchService)
        screen.onNodeWithText("DeepSeek, with the key and the budget of its AI").performScrollTo().performClick()
        assertEquals(AiService.DeepSeek, app.settings.user.value.global.searchService)
        screen.onNodeWithText("servers in China", substring = true).assertExists()
        screen.onNodeWithText("5678", substring = true).assertExists()
        screen.onNodeWithText("How to get a key: DeepSeek").assertExists()
    }

    @Test
    fun `the key for the internet search can be added while the search is off, because questions use it too`() {
        screen.openSettings("Places and internet", "AI internet search")
        assertFalse(app.settings.user.value.global.searchesInternet)
        screen.onNodeWithText("How to get a key: Tavily").assertExists()
        screen.onNodeWithText("Add key").performScrollTo().assertExists()
    }

    @Test
    fun `woman or man filters Google's voices, and a profile can differ`() {
        app.keys.save(AiService.GoogleVoice.name, null, ApiKey.of("not-a-real-key-9999")!!)
        app.http.add(HttpAnswer(500, ""))
        screen.openSettings("Voice", "Voice")
        waitFor("Voice for English: Google Kore, woman")
        tap("Man")
        waitFor("Voice for English: Google Charon, man")
        tap("Pitch")
        tap("Hear this pitch")
        waitFor("This voice doesn't work right now. If it needs internet, please check your connection.")
        assertTrue("en-US-Chirp3-HD-Charon" in app.http.bodies.single())
        screen.openTopic("Voice")
        screen.openTopic("Voice", "Voice")
        tap("Choose voice for English")
        screen.onNodeWithText("Google Puck, man").assertExists()
        screen.onNodeWithText("Google Leda, woman").assertDoesNotExist()
        screen.close()
        screen.onNodeWithContentDescription("Profiles").performClick()
        screen.onNodeWithContentDescription("Edit Surfer dude").performClick()
        tap("Voice")
        screen.onNodeWithText("Global: Man").assertExists()
        screen.onNodeWithText("Voice for English: Global: Google Charon, man").assertExists()
        tap("Woman")
        waitFor("Voice for English: Google Kore, woman")
        screen.onNodeWithContentDescription("Pitch of the voice: normal").performScrollTo()
            .performSemanticsAction(SemanticsActions.SetProgress) { it(-2f) }
        waitFor("Pitch of the voice: lower by 2")
        screen.onNodeWithText("Save profile").performClick()
        assertEquals(VoiceGender.Woman to -2, app.settings.effective.value.let { it.voiceGender to it.voicePitch })
        assertEquals(VoiceGender.Man to 0, app.settings.user.value.global.let { it.voiceGender to it.voicePitch })
        assertEquals(VoiceSound(1f, -2).pitchFactor, app.narrator.player.playbackParameters.pitch)
    }
}
