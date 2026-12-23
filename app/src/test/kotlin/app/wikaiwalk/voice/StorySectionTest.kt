package app.wikaiwalk.voice

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import app.wikaiwalk.core.voice.StoryProblem
import app.wikaiwalk.core.voice.StoryState
import app.wikaiwalk.core.wiki.Article
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.test.assertEquals

@RunWith(RobolectricTestRunner::class)
class StorySectionTest {
    @get:Rule
    val screen = createComposeRule()

    private val article = Article(1, "de", "Hallstatt", 0.0, 0.0, 1, 1, "https://x", 1)
    private val clicks = mutableListOf<String>()

    private fun show(state: StoryState, speed: Float = 1f, isTour: Boolean = false) = screen.setContent {
        StorySection(
            state,
            speed,
            isTour = isTour,
            onPause = { clicks += "pause" },
            onResume = { clicks += "resume" },
            onRepeat = { clicks += "repeat" },
            onNext = { clicks += "next" },
            onStop = { clicks += "stop" },
            onSpeed = { clicks += "speed $it" },
            onInstallVoice = { clicks += "install" },
        )
    }

    @Test
    fun `controls while speaking`() {
        show(StoryState.Speaking(article), speed = 2f)
        screen.onNodeWithText("Now playing: Hallstatt").assertIsDisplayed()
        for (button in listOf("Pause", "Repeat", "Stop", "Slower")) screen.onNodeWithText(button).performClick()
        screen.onNodeWithText("Faster").assertIsNotEnabled()
        assertEquals(listOf("pause", "repeat", "stop", "speed 1.875"), clicks)
    }

    @Test
    fun `on a tour, next replaces stop`() {
        show(StoryState.Paused(article), isTour = true)
        screen.onNodeWithText("Next").performClick()
        screen.onNodeWithText("Stop").assertDoesNotExist()
        assertEquals(listOf("next"), clicks)
    }

    @Test
    fun `a missing voice offers to install one and shows the text`() {
        show(StoryState.Failed(article, StoryProblem.NoVoice, listOf("Hallstatt ist eine Marktgemeinde.")))
        screen.onNodeWithText("No voice for this language").assertIsDisplayed()
        screen.onNodeWithText("German", substring = true).assertIsDisplayed()
        screen.onNodeWithText("Hallstatt ist eine Marktgemeinde.").assertIsDisplayed()
        screen.onNodeWithText("Install a voice").performClick()
        assertEquals(listOf("install"), clicks)
    }
}
