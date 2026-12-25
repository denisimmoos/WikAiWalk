package app.wikaiwalk.ai

import android.content.pm.ApplicationInfo
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import app.wikaiwalk.MainActivity
import app.wikaiwalk.R
import app.wikaiwalk.TestApplication
import app.wikaiwalk.core.ai.AiProblem
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLog
import org.xmlpull.v1.XmlPullParser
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
        tap("Settings")
        tap("Add key")
        paste(key)
        waitFor("Claude doesn't accept this key")
        screen.onNodeWithText("Claude AI key: ends in 1234").assertExists()
        app.storyModel.fail(AiProblem.NoConnection)
        tap("Test key")
        waitFor("The app can't reach Claude")
        app.storyModel.answer("Hello")
        tap("Replace key")
        paste("not-a-real-key-5678")
        waitFor("The key works, and the AI answers.")
        screen.onNodeWithText("Claude AI key: ends in 5678").assertExists()

        val places = app.store.texts.values + ShadowLog.getLogs().map { "${it.msg} ${it.throwable?.stackTraceToString()}" }
        assertTrue(places.none { "not-a-real" in it })

        tap("Remove key")
        screen.onNodeWithText("Remove").performClick()
        waitFor("Claude AI key: none yet")
    }

    @Test
    fun `a text that is no key is not saved`() {
        tap("Settings")
        tap("Add key")
        paste("hello")
        waitFor("doesn't look like a key")
        assertTrue(app.storyModel.prompts.isEmpty())
    }

    @Test
    fun `a lost Keystore entry asks for the key again`() {
        app.storyModel.answer("Hello")
        tap("Settings")
        tap("Add key")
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
        tap("Change profile")
        screen.onNodeWithContentDescription("Edit History fan").performClick()
        screen.onNodeWithText("Claude AI key: Global: none yet").assertExists()
        tap("Add own key")
        paste(key)
        waitFor("The key works, and the AI answers.")
        screen.onNodeWithText("Claude AI key: ends in 1234").assertExists()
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
}
