package app.wikaiwalk.settings

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.test.core.app.ApplicationProvider
import app.wikaiwalk.MainActivity
import app.wikaiwalk.TestApplication
import app.wikaiwalk.core.settings.GlobalSettings
import app.wikaiwalk.core.settings.Settings
import app.wikaiwalk.core.settings.SettingsKeeper
import app.wikaiwalk.core.voice.VoiceResult
import app.wikaiwalk.core.wiki.HttpAnswer
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.test.assertEquals

/** The real app, from the start screen on. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [31, 37], application = TestApplication::class)
class SettingsScreensTest {
    @get:Rule
    val screen = createAndroidComposeRule<MainActivity>()

    private val app: TestApplication = ApplicationProvider.getApplicationContext()

    private fun openSettings(topic: String) {
        screen.onNodeWithText("Global settings").performClick()
        tap(topic)
    }

    private fun closeSettings() = repeat(2) { tap("Done") }
    private fun tap(text: String) = screen.onNodeWithText(text).performScrollTo().performClick()
    private fun user() = app.settings.user.value

    @Test
    fun `a new profile with an own language is chosen and saved`() {
        screen.onNodeWithText("Profile: Surfer dude").assertExists()
        tap("Change profile")
        tap("New profile")
        screen.onNodeWithText("Save").assertIsNotEnabled()
        screen.onNodeWithText("Name").performTextInput("Food lover")
        screen.onNodeWithText("Describe your guide in your own words").performTextInput("What do people eat here?")
        screen.onNodeWithText("Language: Global: English").assertExists()
        tap("Choose language")
        tap("Spanish")
        tap("Faster")
        // Turning the phone loses nothing.
        screen.activityRule.scenario.recreate()
        screen.onNodeWithText("Language: Spanish").assertExists()
        tap("Save")
        screen.onNodeWithText("Food lover").assertIsSelected()
        tap("Done")
        screen.onNodeWithText("Profile: Food lover").assertExists()
        assertEquals("es" to 1.125f, app.settings.effective.value.let { it.language to it.speakingSpeed })
        assertEquals("Food lover", SettingsKeeper(app.store) { "en" }.user.value.chosen.name)
    }

    @Test
    fun `reset in a profile brings the global values back, and cancel changes nothing`() {
        tap("Change profile")
        screen.onNodeWithContentDescription("Edit Mit Kindern").performClick()
        screen.onNodeWithText("Language: German").assertExists()
        tap("Use global language, voice, speed and length")
        screen.onNodeWithText("Language: Global: English").assertExists()
        tap("Cancel")
        assertEquals("de", user().profiles.last().language)
        screen.onNodeWithContentDescription("Edit Mit Kindern").performClick()
        tap("Use global language, voice, speed and length")
        screen.onNodeWithText("Mit Kindern").performTextReplacement("Family")
        tap("Save")
        assertEquals(null to "Family", user().profiles.last().let { it.language to it.name })
    }

    @Test
    fun `the length has a slider, also per profile`() {
        fun slide(from: String, seconds: Float) = screen.onNodeWithContentDescription("Longest AI story: $from min")
            .performScrollTo().performSemanticsAction(SemanticsActions.SetProgress) { check(it(seconds)) }
        openSettings("Language and length")
        slide("2:30", 300f)
        assertEquals(300, user().global.storySeconds)
        closeSettings()
        tap("Change profile")
        screen.onNodeWithContentDescription("Edit Surfer dude").performClick()
        screen.onNodeWithText("Global: Longest AI story: 5:00 min").assertExists()
        slide("5:00", 60f)
        tap("Save")
        assertEquals(60, app.settings.effective.value.storySeconds)
    }

    @Test
    fun `the search for places without a website can be changed, also per profile`() {
        fun type(text: String) = screen.onNodeWithText("Address of the search").performScrollTo().performTextReplacement(text)
        fun global() = user().global.searchAddress
        openSettings("Internet search")
        screen.onNodeWithText("Use Google search").assertDoesNotExist()
        type("duckduckgo.com/?q=")
        screen.onNodeWithText("Not saved yet.", substring = true).assertExists()
        assertEquals(Settings.DEFAULT_SEARCH_ADDRESS, global())
        type("https://duckduckgo.com/?q=")
        assertEquals("https://duckduckgo.com/?q={search}", global())
        tap("Use Google search")
        assertEquals(Settings.DEFAULT_SEARCH_ADDRESS, global())
        screen.onNodeWithText(Settings.DEFAULT_SEARCH_ADDRESS).assertExists()
        closeSettings()
        tap("Change profile")
        screen.onNodeWithContentDescription("Edit Surfer dude").performClick()
        screen.onNodeWithText("Global: google.com").assertExists()
        type("https://a.example/{search}")
        tap("Save")
        assertEquals("https://a.example/{search}", app.settings.effective.value.searchAddress)
        assertEquals(Settings.DEFAULT_SEARCH_ADDRESS, global())
    }

    @Test
    fun `voices can be heard and chosen, also per profile`() {
        openSettings("Voice")
        tap("Choose voice for English")
        val british = "Voice 2, United Kingdom, very high quality, needs internet"
        val american = "Voice 1, United States, high quality, on the phone"
        app.phoneVoice.result = { VoiceResult.Failed }
        screen.onNodeWithContentDescription("Listen to $british").performScrollTo().performClick()
        val failed = "This voice doesn't work right now. If it needs internet, please check your connection."
        // The sample is prepared in the background.
        screen.waitUntil(15_000) { screen.onAllNodes(hasText(failed)).fetchSemanticsNodes().isNotEmpty() }
        assertEquals(listOf<String?>("en-gb-1"), app.phoneVoice.voices)
        tap(british)
        assertEquals(mapOf("en" to "en-gb-1"), app.settings.effective.value.voices)
        screen.onNodeWithText("Voice for English: $british").assertExists()
        closeSettings()
        tap("Change profile")
        screen.onNodeWithContentDescription("Edit Surfer dude").performClick()
        screen.onNodeWithText("Voice for English: Global: $british").assertExists()
        tap("Choose voice for English")
        tap(american)
        tap("Save")
        assertEquals("en-us-1", app.settings.effective.value.voices["en"])
        assertEquals("en-gb-1", user().global.voices["en"])
    }

    private fun waitFor(text: String) =
        screen.waitUntil(15_000) { screen.onAllNodes(hasText(text)).fetchSemanticsNodes().isNotEmpty() }

    @Test
    fun `own instructions for the AI are saved, shown and reset`() {
        fun field() = screen.onNodeWithText("Instructions for the AI").performScrollTo()
        openSettings("AI")
        tap("Story instructions")
        field().performTextReplacement("Talk like a pirate.")
        tap("Show what the AI gets")
        screen.onNodeWithText("Laid back.", substring = true).assertExists()
        assertEquals(2, screen.onAllNodes(hasText("Talk like a pirate.", substring = true)).fetchSemanticsNodes().size)
        assertEquals(null, user().global.instructions)
        screen.activityRule.scenario.recreate()
        tap("Save")
        assertEquals("Talk like a pirate.", app.settings.effective.value.instructions)
        tap("Story instructions")
        tap("Use the usual instructions")
        tap("Cancel")
        assertEquals("Talk like a pirate.", user().global.instructions)
        tap("Story instructions")
        tap("Use the usual instructions")
        screen.onNodeWithText("Use the usual instructions").assertIsNotEnabled()
        tap("Save")
        assertEquals(null, user().global.instructions)
    }

    @Test
    fun `a wrong address is not saved, a working one is, and one tap resets it`() {
        fun save(index: Int) = screen.onAllNodes(hasText("Check and save"))[index].performScrollTo().performClick()
        openSettings("Data sources")
        screen.onNodeWithText("Address of Wikipedia").performTextReplacement("https://wrong.example/api")
        app.http.add(HttpAnswer(200, "<html>Hello</html>"))
        save(0)
        waitFor("Something answers at this address, but not what the app needs.")
        assertEquals(Settings.DEFAULT_WIKI_ADDRESS, app.settings.effective.value.wikiAddress)
        tap("Use the usual address of Wikipedia")
        screen.onNodeWithText("Not saved").assertDoesNotExist()
        screen.onNodeWithText(Settings.DEFAULT_WIKI_ADDRESS).assertExists()

        val own = "https://map.example/{z}/{x}/{y}.png"
        screen.onNodeWithText("Address of the map").performScrollTo().performTextReplacement(own)
        save(1)
        waitFor("The address works and is saved.")
        assertEquals(own, app.settings.effective.value.mapAddress)
        tap("Use the usual address of the map")
        assertEquals(Settings.DEFAULT_MAP_ADDRESS, app.settings.effective.value.mapAddress)
    }

    @Test
    fun `the AI can be limited to Wi-Fi`() {
        openSettings("AI")
        tap("Only on Wi-Fi")
        assertEquals(false, app.settings.effective.value.usesMobileData)
    }

    @Test
    fun `profiles are deleted after a question, but not the last one`() {
        tap("Change profile")
        for (name in listOf("Surfer dude", "History fan")) {
            screen.onNodeWithContentDescription("Edit $name").performClick()
            tap("Delete this profile")
            screen.onNodeWithText("Delete $name?").assertExists()
            screen.onNodeWithText("Delete").performClick()
        }
        screen.onNodeWithContentDescription("Edit Mit Kindern").performClick()
        screen.onNodeWithText("Delete this profile").assertIsNotEnabled()
        assertEquals(listOf("Mit Kindern"), user().profiles.map { it.name })
    }

    @Test
    fun `global settings change at once and can be reset`() {
        fun change(topic: String, vararg texts: String) {
            tap(topic)
            texts.forEach { tap(it) }
            tap("Done")
        }
        screen.onNodeWithText("Global settings").performClick()
        change("Voice", "Slower")
        change("AI", "Stay silent and show why")
        assertEquals(false, app.settings.effective.value.readsPlainArticle)
        change("Language and length", "Choose language", "French")
        assertEquals("fr" to 0.875f, app.settings.effective.value.let { it.language to it.speakingSpeed })
        app.settings.change {
            copy(global = global.copy(instructions = "Own", wikiAddress = "https://a.example", mapAddress = "https://b.example"))
        }
        tap("Reset all settings")
        screen.onNodeWithText("Reset").performClick()
        assertEquals("en" to 1f, app.settings.effective.value.let { it.language to it.speakingSpeed })
        assertEquals(GlobalSettings(), user().global)
        assertEquals(3, user().profiles.size)
        screen.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        screen.onNodeWithText("Profile: Surfer dude").assertExists()
    }

    @Test
    fun `the Wikipedias and the country can be chosen, and automatic is the default`() {
        openSettings("Places and Wikipedias")
        assertEquals(null to null, user().global.let { it.wikis to it.country })
        tap("Only those that I choose")
        fun pick(text: String) {
            screen.onNode(hasScrollToNodeAction() and hasAnyAncestor(isDialog())).performScrollToNode(hasText(text))
            screen.onNodeWithText(text).performClick()
        }
        pick("Basque")
        pick("Spanish")
        screen.onNode(hasText("Done") and hasAnyAncestor(isDialog())).performClick()
        screen.onNodeWithText("Basque, Spanish").assertExists()
        assertEquals(setOf("es", "eu"), app.settings.effective.value.wikis?.toSet())
        tap("Automatic: the local one of the country, also where you look on the map")
        assertEquals(null, user().global.wikis)
        tap("Choose country")
        pick("Spain")
        assertEquals("ES", app.settings.effective.value.country)
        screen.onNodeWithText("Country, if the app can't find it out: Spain").assertExists()
    }
}
