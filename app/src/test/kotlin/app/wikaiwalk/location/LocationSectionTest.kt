package app.wikaiwalk.location

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import app.wikaiwalk.core.location.LocationPermission
import app.wikaiwalk.core.location.LocationStatus
import app.wikaiwalk.core.location.Position
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.test.assertEquals

@RunWith(RobolectricTestRunner::class)
class LocationSectionTest {
    @get:Rule
    val screen = createComposeRule()

    private val clicks = mutableListOf<String>()

    private fun show(permission: LocationPermission, status: LocationStatus? = null) = screen.setContent {
        LocationSection(
            permission,
            status,
            onAskPermission = { clicks += "ask" },
            onOpenAppSettings = { clicks += "app settings" },
            onOpenLocationSettings = { clicks += "location settings" },
        )
    }

    @Test
    fun `the first question says what for, also in the background, and can wait`() {
        show(LocationPermission.NotAsked)
        screen.onNodeWithText("while the screen is off", substring = true).assertIsDisplayed()
        screen.onNodeWithText("Not now").performClick()
        assertEquals(emptyList(), clicks)
        screen.onNodeWithText("Allow location").performClick()
        screen.onNodeWithText("Continue").performClick()
        assertEquals(listOf("ask"), clicks)
    }

    @Test
    fun `denied can be asked again`() {
        show(LocationPermission.Denied)
        screen.onNodeWithText("No access to your location").assertIsDisplayed()
        screen.onNodeWithText("Allow location").performClick()
        assertEquals(listOf("ask"), clicks)
    }

    @Test
    fun `blocked leads to the app settings`() {
        show(LocationPermission.Blocked)
        screen.onNodeWithText("Open app settings").performClick()
        assertEquals(listOf("app settings"), clicks)
    }

    @Test
    fun `switched off leads to the location settings`() {
        show(LocationPermission.Precise, LocationStatus.SwitchedOff)
        screen.onNodeWithText("Open location settings").performClick()
        assertEquals(listOf("location settings"), clicks)
    }

    @Test
    fun `lost position is said`() {
        show(LocationPermission.Precise, LocationStatus.Lost(Position(43.3172, -1.9821, 8.0, 0)))
        screen.onNodeWithText("No position").assertIsDisplayed()
        screen.onNodeWithText("43.31720 / -1.98210").assertDoesNotExist() // Only in the settings.
    }
}
