package app.wikaiwalk.legal

import android.Manifest.permission.ACCESS_COARSE_LOCATION
import android.Manifest.permission.ACCESS_FINE_LOCATION
import android.app.Application
import android.location.LocationManager
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ApplicationProvider
import app.wikaiwalk.MainActivity
import app.wikaiwalk.TestApplication
import app.wikaiwalk.core.legal.Consent
import app.wikaiwalk.core.legal.Provider
import app.wikaiwalk.core.legal.ReportForm
import app.wikaiwalk.walk.WalkService
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Somebody who has updated the app, and has not seen the first page yet. */
class NoConsentApplication : TestApplication() {
    override val hasConsent = false
    override var provider: Provider? = null
    override var reportForm: ReportForm? = null
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [31, 37], application = NoConsentApplication::class)
class LegalScreensTest {
    @get:Rule
    val screen = createAndroidComposeRule<MainActivity>()

    private val app: NoConsentApplication = ApplicationProvider.getApplicationContext()
    private fun tap(text: String) = screen.onNodeWithText(text).performScrollTo().performClick()
    private fun close() = screen.onNodeWithContentDescription("Close").performClick()
    private fun shows(text: String) = screen.onNodeWithText(text, substring = true).assertExists()

    private fun openLegal() {
        app.consent.give()
        screen.waitForIdle()
        screen.onNodeWithContentDescription("Global settings").performClick()
        tap("Legal")
    }

    @Test
    fun `without the tick nobody gets in, and with it nobody is asked again`() {
        shows("Before you start")
        screen.onNodeWithContentDescription("Global settings").assertDoesNotExist()
        screen.onNodeWithText("Continue").assertIsNotEnabled()
        screen.onNodeWithText("I am at least 18 years old and of legal age where I live.").performClick()
        // Both pages lead back, with the tick still there, also after turning the phone.
        screen.onNodeWithText("Terms of use").performClick()
        shows("Liability")
        close()
        screen.onNodeWithText("Privacy").performClick()
        shows("DeepSeek keeps the data in China.")
        screen.activityRule.scenario.recreate()
        shows("DeepSeek keeps the data in China.")
        close()
        screen.onNodeWithText("Continue").assertIsEnabled().performClick()
        screen.onNodeWithContentDescription("Global settings").assertExists()
        assertTrue(Consent(app.store).isGiven.value)
        screen.activityRule.scenario.recreate()
        screen.onNodeWithText("Before you start").assertDoesNotExist()
    }

    @Test
    fun `every page opens from the settings, and nothing unfinished shows a gap`() {
        openLegal()
        for (topic in LegalTopic.entries) {
            tap(app.getString(topic.title))
            screen.onAllNodes(hasText("[", substring = true)).fetchSemanticsNodes().let { assertEquals(0, it.size, topic.name) }
            if (topic == LegalTopic.Privacy) screen.onNodeWithText("When you report a story").assertDoesNotExist()
            if (topic == LegalTopic.Imprint) screen.onNodeWithText("Email").assertDoesNotExist()
            // Without a place for reports, GitHub is the way to tell what is wrong.
            if (topic == LegalTopic.Ai) shows("File an issue on GitHub")
            if (topic in setOf(LegalTopic.Imprint, LegalTopic.Privacy, LegalTopic.Ai)) {
                tap("Open GitHub issues")
                assertEquals("https://github.com/denisimmoos/WikAiWalk/issues", shadowOf(app as Application).nextStartedActivity.dataString)
            }
            close()
        }
        shows("WikAiWalk is not made or endorsed by Wikipedia")
        close()
        shows("Reset all settings")
    }

    @Test
    fun `the imprint and the receiver of reports come from the build`() {
        app.provider = Provider("Example Name", "Example Street 1\n1234 Example", "mail@example.org")
        app.reportForm = ReportForm("https://forms.example", List(6) { "$it" }, "Saved", "Example Forms")
        openLegal()
        tap("Imprint")
        shows("Example Name\nExample Street 1")
        screen.onNodeWithText("Company number").assertDoesNotExist()
        tap("Write an email")
        assertEquals("mailto:mail@example.org", shadowOf(app as Application).nextStartedActivity.dataString)
        close()
        tap("Privacy")
        shows("Example Forms stores it for us.")
        close()
        tap("Stories made by AI")
        shows("Tap “Report” below a story")
    }

    @Test
    fun `before the user has agreed, no walk begins and nobody gets the position`() {
        fun walks() = generateSequence { shadowOf(app as Application).nextStartedService }.count { it.component?.className == WalkService::class.java.name }
        val location = app.getSystemService(LocationManager::class.java)
        shadowOf(location).setLocationEnabled(true)
        shadowOf(location).setProviderEnabled(LocationManager.FUSED_PROVIDER, true)
        // Allowed in an older version.
        shadowOf(app as Application).grantPermissions(ACCESS_FINE_LOCATION, ACCESS_COARSE_LOCATION)
        screen.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        screen.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        screen.waitForIdle()
        assertEquals(0, walks())
        assertEquals(emptyList(), shadowOf(location).getLocationRequests(LocationManager.FUSED_PROVIDER))
        app.consent.give()
        // The app reacts on another thread, so it can take a moment.
        var begun = 0
        val end = System.nanoTime() + 10_000_000_000
        while (begun == 0 && System.nanoTime() < end) {
            Thread.sleep(2)
            screen.waitForIdle()
            shadowOf(app.mainLooper).idle()
            begun += walks()
        }
        assertEquals(1, begun + walks())
    }

    @Test
    fun `every library in the app has its licence, and the texts are there`() {
        val libraries = app.licenceText("libraries.txt").lines()
        assertTrue(libraries.size > 50, "$libraries")
        for (library in libraries) assertEquals(1, Software.entries.count { part -> part.groups.any(library::startsWith) }, library)
        for (part in Software.entries.filter { it.groups.isNotEmpty() }) assertTrue(libraries.any { library -> part.groups.any(library::startsWith) }, part.name)
        for (licence in Licence.entries) licence.file?.let { assertTrue(app.licenceText(it).length > 1000, licence.name) }
        openLegal()
        tap("Sources and licences")
        screen.onAllNodes(hasText("SIL Open Font License 1.1"))[2].performScrollTo().performClick()
        shows("The Figtree Project Authors")
        close()
        shows("Software in this app")
    }
}
