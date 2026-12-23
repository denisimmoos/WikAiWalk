package app.wikaiwalk.voice

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import app.wikaiwalk.core.ai.AiProblem
import app.wikaiwalk.core.ai.Usage
import app.wikaiwalk.core.voice.AiState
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

    private val article = Article(1, "de", "Hallstatt", 0.0, 0.0, "https://x", 1)
    private val clicks = mutableListOf<String>()

    private fun show(state: StoryState, speed: Float = 1f, ai: AiState = AiState()) = screen.setContent {
        StorySection(
            state,
            ai,
            speed,
            onPause = { clicks += "pause" },
            onResume = { clicks += "resume" },
            onRepeat = { clicks += "repeat" },
            onStop = { clicks += "stop" },
            onSpeed = { clicks += "speed $it" },
            onOpenKey = { clicks += "key" },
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
    fun `says that an AI has retold the article`() {
        show(StoryState.Speaking(article), ai = AiState(isRetold = true, firstWordsMillis = 4230, usage = Usage(5210, 812)))
        screen.onNodeWithText(
            "Retold by AI from the Wikipedia article. For testing: first words after 4.2 s, tokens in: 5210, tokens out: 812.",
        ).assertIsDisplayed()
    }

    @Test
    fun `a missing key leads to the settings`() {
        show(StoryState.Speaking(article), ai = AiState(problem = AiProblem.NoKey))
        screen.onNodeWithText("You hear the plain article").assertIsDisplayed()
        screen.onNodeWithText("Open key settings").performClick()
        assertEquals(listOf("key"), clicks)
    }

    @Test
    fun `a story that ends early says why, also when it is over`() {
        show(StoryState.Finished(article), ai = AiState(isRetold = true, problem = AiProblem.NoConnection))
        screen.onNodeWithText("This story ends early").assertIsDisplayed()
        screen.onNodeWithText("internet", substring = true).assertIsDisplayed()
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
