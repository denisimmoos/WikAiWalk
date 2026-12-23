package app.wikaiwalk

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Opens the real app on the oldest and the newest supported Android version. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [31, 37])
class MainActivityTest {
    @get:Rule
    val app = createAndroidComposeRule<MainActivity>()

    @Test
    fun `app opens and shows its name and version`() {
        app.onNodeWithText("WikAiWalk").assertIsDisplayed()
        app.onNodeWithText("Version ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})").assertIsDisplayed()
    }

    @Test
    fun `app survives being recreated, as when the phone is turned`() {
        app.activityRule.scenario.recreate()
        app.onNodeWithText("WikAiWalk").assertIsDisplayed()
    }
}
