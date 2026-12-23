package app.wikaiwalk.settings

import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.test.core.app.ApplicationProvider
import app.wikaiwalk.MainActivity
import app.wikaiwalk.TestApplication
import app.wikaiwalk.core.settings.SettingsKeeper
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
        tap("Use global language and speed")
        screen.onNodeWithText("Language: Global: English").assertExists()
        tap("Cancel")
        assertEquals("de", user().profiles.last().language)
        screen.onNodeWithContentDescription("Edit Mit Kindern").performClick()
        tap("Use global language and speed")
        screen.onNodeWithText("Mit Kindern").performTextReplacement("Family")
        tap("Save")
        assertEquals(null to "Family", user().profiles.last().let { it.language to it.name })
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
        tap("Settings")
        tap("Slower")
        tap("Choose language")
        tap("French")
        assertEquals("fr" to 0.875f, app.settings.effective.value.let { it.language to it.speakingSpeed })
        tap("Reset settings")
        screen.onNodeWithText("Reset").performClick()
        assertEquals("en" to 1f, app.settings.effective.value.let { it.language to it.speakingSpeed })
        screen.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        screen.onNodeWithText("Profile: Surfer dude").assertExists()
    }
}
