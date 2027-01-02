package app.wikaiwalk.settings

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.isToggleable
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
import app.wikaiwalk.close
import app.wikaiwalk.core.ai.Ages
import app.wikaiwalk.core.ai.Audience
import app.wikaiwalk.core.ai.GroupSize
import app.wikaiwalk.core.map.LanguageMap
import app.wikaiwalk.core.settings.GlobalSettings
import app.wikaiwalk.core.settings.Settings
import app.wikaiwalk.core.settings.SettingsKeeper
import app.wikaiwalk.core.sights.CountryRenewal
import app.wikaiwalk.core.voice.AskWaits
import app.wikaiwalk.core.voice.VoiceOption
import app.wikaiwalk.core.voice.VoiceResult
import app.wikaiwalk.core.walk.Vibration
import app.wikaiwalk.core.wiki.HttpAnswer
import app.wikaiwalk.openSettings
import app.wikaiwalk.openTopic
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

    private fun icon(name: String) = screen.onNodeWithContentDescription(name).performClick()

    /** From the map to a profile, and there to a row. */
    private fun openProfile(name: String, vararg rows: String) {
        icon("Profiles")
        icon("Edit $name")
        rows.forEach { tap(it) }
    }
    private fun tap(text: String) = screen.onNodeWithText(text).performScrollTo().performClick()

    private fun search(text: String) = screen.onNodeWithText("Search").performTextReplacement(text)

    /** This one doesn't scroll with the page. */
    private fun save(button: String = "Save profile") = screen.onNodeWithText(button).performClick()
    private fun user() = app.settings.user.value

    @Test
    fun `a new profile with an own language is chosen and saved`() {
        screen.onNodeWithText("Surfer dude").assertIsDisplayed() // on the map
        icon("Profiles")
        tap("New profile")
        screen.onNodeWithText("Save profile").assertIsNotEnabled()
        screen.onNodeWithContentDescription("Name").performTextInput("Food lover")
        screen.onNodeWithContentDescription("Describe your guide in your own words").performTextInput("What do people eat here?")
        tap("Global: English")
        search("xyzzy")
        screen.onNodeWithText("Nothing found.").assertIsDisplayed()
        search("espanol")
        tap("Spanish")
        tap("Speed")
        tap("Faster")
        // Turning the phone loses nothing.
        screen.activityRule.scenario.recreate()
        screen.onNodeWithText("Spanish").assertExists()
        save()
        screen.onNodeWithText("Food lover").assertIsSelected()
        screen.close()
        screen.onNodeWithText("Food lover").assertIsDisplayed()
        assertEquals("es" to 1.125f, app.settings.effective.value.let { it.language to it.speakingSpeed })
        assertEquals("Food lover", SettingsKeeper(app.store) { "en" }.user.value.chosen.name)
    }

    @Test
    fun `reset in a profile brings the global values back, and cancel changes nothing`() {
        openProfile("Mit Kindern")
        screen.onNodeWithText("German").assertExists()
        tap("Use all global values")
        screen.onNodeWithText("Global: English").assertExists()
        screen.close()
        assertEquals("de", user().profiles[2].language)
        icon("Edit Mit Kindern")
        tap("Use all global values")
        screen.onNodeWithContentDescription("Name").performTextReplacement("Family")
        save()
        assertEquals(null to "Family", user().profiles[2].let { it.language to it.name })
    }

    @Test
    fun `a profile that was opened is the chosen one, saved or not, and a new one only when it is saved`() {
        val before = user().profiles.size
        openProfile("Mit Kindern")
        save()
        screen.onNodeWithText("Mit Kindern").assertIsSelected()
        assertEquals("Mit Kindern", user().chosen.name)
        icon("Edit Surfer dude")
        screen.onNodeWithContentDescription("Name").performTextReplacement("Nobody")
        screen.close()
        screen.onNodeWithText("Surfer dude").assertIsSelected()
        assertEquals("Surfer dude", user().chosen.name)
        icon("Edit Mit Kindern")
        screen.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        screen.onNodeWithText("Mit Kindern").assertIsSelected()
        tap("New profile")
        screen.close()
        assertEquals("Mit Kindern", user().chosen.name)
        assertEquals(before, user().profiles.size)
    }

    @Test
    fun `how long the guide waits in Ask is set once for all, and the usual times come back`() {
        screen.openSettings("Questions")
        screen.onNodeWithText("Use the usual times").performScrollTo().assertIsNotEnabled()
        fun slide(name: String, to: Float) = screen.onNodeWithContentDescription(name).performScrollTo().performSemanticsAction(SemanticsActions.SetProgress) { it(to) }
        slide("After an answer, go on after 7 seconds", 15f)
        slide("When nothing is asked, say “no hurry” after 10 seconds", 20f)
        slide("Then go on after 10 more seconds", 60f)
        assertEquals(AskWaits(true, 15, 20, 60), user().global.askWaits)
        tap("Go on with the story by itself")
        // Nothing disappears, it only can't be used.
        screen.onNodeWithContentDescription("After an answer, go on after 15 seconds").assertIsNotEnabled()
        screen.onNodeWithText("Use the usual times").assertIsNotEnabled()
        assertEquals(AskWaits(false, 15, 20, 60), SettingsKeeper(app.store) { "en" }.user.value.global.askWaits)
        tap("Go on with the story by itself")
        tap("Use the usual times")
        assertEquals(AskWaits(), user().global.askWaits)
    }

    /** Not on the simulated Android 12: there, a dialog with any text field keeps the test busy for ever. */
    @Test
    @Config(sdk = [37])
    fun `the currency is found by its country, and a profile can have its own, and its own tour`() {
        screen.openSettings("Currency")
        tap("Automatic: USD")
        search("colom")
        tap("COP, Colombian Peso")
        assertEquals("COP", user().global.currency)
        screen.close()
        openProfile("Mit Kindern")
        tap("Global: COP")
        search("spain")
        tap("EUR, Euro")
        tap("Length of tours")
        screen.onNodeWithContentDescription("Longest tour: ${user().global.tourMinutes} min").performScrollTo().performSemanticsAction(SemanticsActions.SetProgress) { it(30f) }
        save()
        assertEquals(listOf<Any?>("EUR", 30, null), user().profiles[2].let { listOf(it.currency, it.tourMinutes, it.tourAddsMinutes) })
        assertEquals("EUR" to 30, app.settings.effective.value.let { it.currency to it.tourMinutes })
        assertEquals("COP", user().global.currency)
    }

    @Test
    fun `how old the country info may get is set from 7 to 30 days, and everything can be written again and undone`() {
        screen.openSettings("Country info")
        screen.onNodeWithText("Use the usual 14 days").performScrollTo().assertIsNotEnabled()
        screen.onNodeWithText("USD 0.05 with Claude Haiku 5.5", substring = true).assertExists()
        screen.onNodeWithContentDescription("Write it again when it is older than 14 days").performScrollTo().performSemanticsAction(SemanticsActions.SetProgress) { it(30f) }
        assertEquals(CountryRenewal(30), SettingsKeeper(app.store) { "en" }.user.value.global.countryRenewal)
        tap("Write everything again")
        screen.onNodeWithText("Write everything again").assertIsNotEnabled()
        assertEquals(app.wallClock.epochMillis() / 100_000, user().global.countryRenewal.sinceMillis / 100_000)
        tap("Undo")
        tap("Use the usual 14 days")
        assertEquals(CountryRenewal(), user().global.countryRenewal)
        screen.onNodeWithText("Write everything again").assertIsEnabled()
    }

    @Test
    fun `the vibration is short at first, and a tap on another one lets it be felt`() {
        screen.openSettings("Vibrate near a sight")
        screen.onNodeWithText("Twice").performScrollTo().performClick()
        assertEquals(Vibration.Twice, user().global.vibration)
        assertEquals(listOf(Vibration.Twice), app.vibrator.felt)
        app.vibrator.isSwitchedOff = true
        tap("Long")
        assertEquals(listOf(Vibration.Twice, Vibration.Long), app.vibrator.felt)
        screen.onNodeWithText("Your phone has every vibration switched off.", substring = true).assertExists()
        assertEquals(Vibration.Short, GlobalSettings().vibration)
        assertEquals(5, user().global.vibratesAgainAfterMinutes)
        tap("After 15 minutes")
        assertEquals(15, user().global.vibratesAgainAfterMinutes)
        assertEquals(2, app.vibrator.felt.size)
        screen.onAllNodes(hasText("Off"))[0].performScrollTo().performClick()
        assertEquals(Vibration.Off, user().global.vibration)
        screen.onNodeWithText("Again near the same sight").assertDoesNotExist()
    }

    @Test
    fun `the listeners have sliders, also per profile, and the whole prompt shows them as blocks`() {
        fun slide(from: String, step: Float) = screen.onNodeWithContentDescription(from)
            .performScrollTo().performSemanticsAction(SemanticsActions.SetProgress) { check(it(step)) }
        screen.openSettings("Stories", "Who's listening?")
        slide("Who's listening? Adults", 1f)
        assertEquals(Ages.Teens, user().global.ages)
        screen.onNode(hasText("Mixed ages") and isToggleable()).performScrollTo().performClick()
        assertEquals(Ages.Mixed, user().global.ages)
        screen.onNodeWithContentDescription("Who's listening? Teens").assertIsNotEnabled()
        // Off again, the slider is where it was.
        screen.onNode(hasText("Mixed ages") and isToggleable()).performScrollTo().performClick()
        assertEquals(Ages.Teens, user().global.ages)
        tap("How many of you?")
        slide("How many of you? Just me", 2f)
        assertEquals(GroupSize.Group, user().global.groupSize)
        screen.close()
        openProfile("Surfer dude", "Who's listening?")
        screen.onNodeWithText("Global: Teens").assertExists()
        slide("Who's listening? Teens", 4f)
        save()
        assertEquals(Audience(Ages.Seniors, GroupSize.Group), app.settings.effective.value.audience)
        screen.close()
        screen.openSettings("Stories", "The whole prompt")
        for (block in listOf(
            "Story instructions", "Your profile: Surfer dude", "Who's listening?", "How many of you?", "Language and longest story",
            "Fixed rules of the app", "The article", "The task",
        )) screen.onNodeWithText(block).performScrollTo().assertIsDisplayed()
        screen.onNodeWithText("older adults", substring = true).assertExists()
        screen.onNodeWithText("group of three or more", substring = true).assertExists()
        screen.close()
        screen.onNodeWithText("Who's listening?").assertExists()
    }

    @Test
    fun `the length has a slider, also per profile`() {
        fun slide(from: String, seconds: Float) = screen.onNodeWithContentDescription("Longest AI story: $from min")
            .performScrollTo().performSemanticsAction(SemanticsActions.SetProgress) { check(it(seconds)) }
        screen.openSettings("Stories", "Longest story")
        slide("2:30", 300f)
        assertEquals(300, user().global.storySeconds)
        screen.close()
        openProfile("Surfer dude")
        screen.onNodeWithText("Global: 5:00 min").assertExists()
        tap("Longest story")
        slide("5:00", 60f)
        save()
        assertEquals(60, app.settings.effective.value.storySeconds)
    }

    @Test
    fun `the search for places without a website can be changed, also per profile`() {
        fun type(text: String) = screen.onNodeWithText("Address of the search").performScrollTo().performTextReplacement(text)
        fun global() = user().global.searchAddress
        screen.openSettings("Places and internet", "Web search")
        screen.onNodeWithText("Use Google search").assertDoesNotExist()
        type("duckduckgo.com/?q=")
        screen.onNodeWithText("Not saved yet.", substring = true).assertExists()
        assertEquals(Settings.DEFAULT_SEARCH_ADDRESS, global())
        type("https://duckduckgo.com/?q=")
        assertEquals("https://duckduckgo.com/?q={search}", global())
        tap("Use Google search")
        assertEquals(Settings.DEFAULT_SEARCH_ADDRESS, global())
        screen.onNodeWithText(Settings.DEFAULT_SEARCH_ADDRESS).assertExists()
        screen.close()
        openProfile("Surfer dude")
        screen.onNodeWithText("Global: google.com").assertExists()
        tap("Web search")
        type("https://a.example/{search}")
        save()
        assertEquals("https://a.example/{search}", app.settings.effective.value.searchAddress)
        assertEquals(Settings.DEFAULT_SEARCH_ADDRESS, global())
    }

    @Test
    fun `a voice that names its country in the old way is still offered`() {
        app.phoneVoice.options = listOf(VoiceOption("old", "USA", 400, needsInternet = false), VoiceOption("odd", "?", 300, needsInternet = false))
        screen.openSettings("Voice", "Voice")
        tap("Choose voice for English")
        screen.waitUntil(15_000) { screen.onAllNodes(hasText("Voice 1, United States, high quality, on the phone")).fetchSemanticsNodes().isNotEmpty() }
        screen.onNodeWithText("Voice 2, normal quality, on the phone").assertExists()
    }

    @Test
    fun `voices can be heard and chosen, also per profile`() {
        screen.openSettings("Voice", "Voice")
        tap("Choose voice for English")
        val british = "Voice 2, United Kingdom, very high quality, needs internet"
        val american = "Voice 1, United States, high quality, on the phone"
        app.phoneVoice.result = { VoiceResult.Failed }
        tap(british)
        val failed = "This voice doesn't work right now. If it needs internet, please check your connection."
        // The sample is prepared in the background.
        screen.waitUntil(15_000) { screen.onAllNodes(hasText(failed)).fetchSemanticsNodes().isNotEmpty() }
        assertEquals(listOf<String?>("en-gb-1"), app.phoneVoice.voices)
        assertEquals(mapOf("en" to "en-gb-1"), app.settings.effective.value.voices)
        screen.onNodeWithText("Voice for English: $british").assertExists()
        screen.close()
        openProfile("Surfer dude")
        tap("Voice")
        screen.onNodeWithText("Voice for English: Global: $british").assertExists()
        tap("Choose voice for English")
        tap(american)
        save()
        assertEquals("en-us-1", app.settings.effective.value.voices["en"])
        assertEquals("en-gb-1", user().global.voices["en"])
    }

    private fun waitFor(text: String) =
        screen.waitUntil(15_000) { screen.onAllNodes(hasText(text)).fetchSemanticsNodes().isNotEmpty() }

    @Test
    fun `own instructions for the AI are saved, shown and reset`() {
        fun field() = screen.onNodeWithText("Instructions for the AI").performScrollTo()
        screen.openSettings("Stories", "Story instructions")
        field().performTextReplacement("Talk like a pirate.")
        tap("Show what the AI gets")
        screen.onNodeWithText("Laid back.", substring = true).assertExists()
        assertEquals(2, screen.onAllNodes(hasText("Talk like a pirate.", substring = true)).fetchSemanticsNodes().size)
        assertEquals(null, user().global.instructions)
        screen.activityRule.scenario.recreate()
        save("Save")
        assertEquals("Talk like a pirate.", app.settings.effective.value.instructions)
        tap("Story instructions")
        tap("Use the usual instructions")
        screen.close()
        assertEquals("Talk like a pirate.", user().global.instructions)
        tap("Story instructions")
        tap("Use the usual instructions")
        screen.onNodeWithText("Use the usual instructions").assertIsNotEnabled()
        save("Save")
        assertEquals(null, user().global.instructions)
    }

    @Test
    fun `a wrong address is not saved, a working one is, and one tap resets it`() {
        fun check(index: Int) = screen.onAllNodes(hasText("Check and save"))[index].performScrollTo().performClick()
        screen.openSettings("Data sources")
        screen.onNodeWithText("Address of Wikipedia").performTextReplacement("https://wrong.example/api")
        app.http.add(HttpAnswer(200, "<html>Hello</html>"))
        check(0)
        waitFor("Something answers at this address, but not what the app needs.")
        assertEquals(Settings.DEFAULT_WIKI_ADDRESS, app.settings.effective.value.wikiAddress)
        tap("Use the usual address of Wikipedia")
        screen.onNodeWithText("Not saved").assertDoesNotExist()
        screen.onNodeWithText(Settings.DEFAULT_WIKI_ADDRESS).assertExists()

        val own = "https://map.example/{z}/{x}/{y}.png"
        screen.onNodeWithText("Address of the map pictures").performScrollTo().performTextReplacement(own)
        check(1)
        waitFor("The address works and is saved.")
        assertEquals(own, app.settings.effective.value.mapAddress)
        tap("Use the usual map")
        assertEquals(Settings.DEFAULT_MAP_ADDRESS, app.settings.effective.value.mapAddress)
    }

    @Test
    fun `the names on the map can be in the language of the profile or in a chosen one`() {
        screen.openSettings("Languages", "Names on the map")
        tap("Language of the profile")
        assertEquals(app.settings.effective.value.language, app.settings.effective.value.mapLanguage)
        tap("Another language")
        screen.onNodeWithText("Search").performTextReplacement("Fren")
        screen.onNodeWithText("French").performClick()
        assertEquals("fr", app.settings.effective.value.mapLanguage)
        screen.onNodeWithText("Another language: French").assertExists()
        tap("As on the signs")
        assertEquals(LanguageMap.LOCAL, app.settings.effective.value.mapLanguage)
        tap("Pictures of OpenStreetMap")
        assertEquals(null, app.settings.effective.value.mapLanguage)
    }

    @Test
    fun `the AI can be limited to Wi-Fi`() {
        screen.openSettings("Stories", "When to use the AI")
        tap("Only on Wi-Fi")
        assertEquals(false, app.settings.effective.value.usesMobileData)
    }

    @Test
    fun `profiles are deleted after a question, and those of the app can only be brought back`() {
        icon("Profiles")
        for (name in listOf("Surfer dude", "History fan", "Mit Kindern")) {
            icon("Edit $name")
            tap("Delete this profile")
            screen.onNodeWithText("Delete $name?").assertExists()
            screen.onNodeWithText("Delete").performClick()
        }
        val names = listOf("Quick Facts", "History Expert", "Hoppy the Bunny")
        assertEquals(names, user().profiles.map { it.name })
        icon("Edit Hoppy the Bunny")
        screen.onNodeWithText("Delete this profile").assertDoesNotExist()
        screen.onNodeWithText("Bring the original back").assertDoesNotExist()
        screen.onNodeWithContentDescription("Name").performTextReplacement("Hase")
        save()
        assertEquals("Hase", user().profiles.last().name)
        icon("Edit Hase")
        tap("Bring the original back")
        save()
        assertEquals(names, user().profiles.map { it.name })
    }

    @Test
    fun `global settings change at once and can be reset`() {
        screen.openSettings("Voice", "Speed", "Slower")
        screen.openTopic("Stories", "When the AI can't tell a story", "Stay silent and show why")
        assertEquals(false, app.settings.effective.value.readsPlainArticle)
        screen.openTopic("Languages", "Language")
        search("fr")
        tap("French")
        assertEquals("fr" to 0.875f, app.settings.effective.value.let { it.language to it.speakingSpeed })
        app.settings.change {
            copy(global = global.copy(instructions = "Own", wikiAddress = "https://a.example", mapAddress = "https://b.example"))
        }
        screen.openTopic("Data sources")
        screen.onNodeWithText("Address of Wikipedia").performTextReplacement("https://typed.example")
        tap("Reset all settings")
        screen.onNodeWithText("Reset").performClick()
        assertEquals("en" to 1f, app.settings.effective.value.let { it.language to it.speakingSpeed })
        assertEquals(GlobalSettings(), user().global)
        assertEquals(6, user().profiles.size)
        screen.onNodeWithText(Settings.DEFAULT_WIKI_ADDRESS).assertExists()
        // First the open topic, then the settings.
        repeat(2) { screen.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() } }
        screen.onNodeWithText("Surfer dude").assertIsDisplayed()
    }

    @Test
    fun `the Wikipedias and the country can be chosen, and automatic is the default`() {
        screen.openSettings("Languages", "Wikipedias")
        assertEquals(null to null, user().global.let { it.wikis to it.country })
        tap("Only those that I choose")
        fun pick(text: String) {
            screen.onNode(hasScrollToNodeAction() and hasAnyAncestor(isDialog())).performScrollToNode(hasText(text))
            screen.onNodeWithText(text).performClick()
        }
        pick("Basque")
        search("es")
        tap("Spanish")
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
