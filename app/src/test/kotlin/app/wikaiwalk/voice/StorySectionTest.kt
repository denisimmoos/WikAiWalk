package app.wikaiwalk.voice

import androidx.compose.foundation.layout.Column
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import app.wikaiwalk.core.ai.AiProblem
import app.wikaiwalk.core.ai.AiService
import app.wikaiwalk.core.ai.Usage
import app.wikaiwalk.core.settings.EARLIER_PROFILES
import app.wikaiwalk.core.search.Fact
import app.wikaiwalk.core.search.FactKind
import app.wikaiwalk.core.search.Facts
import app.wikaiwalk.core.search.FactsState
import app.wikaiwalk.core.sights.HoursState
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

    private val actions = StoryActions(
        onRead = {},
        onPause = { clicks += "pause" },
        onResume = { clicks += "resume" },
        onRepeat = { clicks += "repeat" },
        onStop = { clicks += "stop" },
        onSpeed = { clicks += "speed $it" },
        onTellAgain = { clicks += "again ${it.title}" },
        onOpenKey = { clicks += "key" },
        onOpenSettings = {},
        onOpenUsage = {},
        onInstallVoice = { clicks += "install" },
        onOpenGoogleTranslate = { clicks += "google" },
    )

    private fun show(state: StoryState.About, speed: Float = 1f, ai: AiState = AiState()) = screen.setContent {
        Column {
            StoryNotices(state, ai, actions) { clicks += "report ${it.joinToString()}" }
            StorySection(state, ai, EARLIER_PROFILES[2], speed, StoryWords(listOf("Am See."), 0) { 0f }, actions)
        }
    }

    @Test
    fun `controls while speaking`() {
        show(StoryState.Speaking(article), speed = 2f)
        screen.onNodeWithText("Am See.").assertIsDisplayed()
        for (button in listOf("Repeat", "Stop", "Slower")) screen.onNodeWithText(button).performClick()
        screen.onNodeWithText("Faster").assertIsNotEnabled()
        assertEquals(listOf("repeat", "stop", "speed 1.875"), clicks)
    }

    @Test
    fun `next to another place, the story can be stopped, and a tap leads to it`() {
        screen.setContent { StoryBar(StoryState.Speaking(article), actions) { clicks += "open ${it.title}" } }
        screen.onNodeWithText("Now playing: Hallstatt").performClick()
        for (button in listOf("Pause", "Stop")) screen.onNodeWithContentDescription(button).performClick()
        assertEquals(listOf("open Hallstatt", "pause", "stop"), clicks)
    }

    @Test
    fun `what the voice only sums up is there in full, with its source`() {
        val facts = FactsState.Found(Facts(listOf(Fact(FactKind.Hours, "Daily until 18.", "https://a.example/b"), Fact(FactKind.Nice, "Bread.", "https://a.example/b"))), 0)
        val state = StoryState.Speaking(article)
        val ai = AiState(isRetold = true, profile = EARLIER_PROFILES[2])
        screen.setContent {
            Column { StorySection(state, ai, EARLIER_PROFILES[2], 1f, StoryWords(listOf("Am See."), 0) { 0f }, actions, HoursState.Known("Mo 09:00-13:00", 0), facts) }
        }
        for (text in listOf("For your visit", "Daily until 18.", "This information can be old. Please check before you go.")) screen.onNodeWithText(text).assertExists()
        screen.onNodeWithText("From a.example", substring = true).assertExists()
        for (text in listOf("Bread.", "Opening hours:")) screen.onNodeWithText(text, substring = true).assertDoesNotExist()
    }

    @Test
    fun `without details there is no title for them`() {
        show(StoryState.Speaking(article), ai = AiState(isRetold = true, profile = EARLIER_PROFILES[2]))
        screen.onNodeWithText("For your visit").assertDoesNotExist()
    }

    @Test
    fun `says that an AI has retold the article`() {
        show(StoryState.Speaking(article), ai = AiState(isRetold = true, profile = EARLIER_PROFILES[2], firstWordsMillis = 4230, usage = Usage(5210, 812)))
        screen.onNodeWithText(
            "Retold by AI for \"Mit Kindern\" from the Wikipedia article. For testing: first words after 4.2 s, tokens in: 5210, tokens out: 812.",
        ).assertIsDisplayed()
    }

    @Test
    fun `silence says why`() {
        show(StoryState.Failed(article, StoryProblem.NoAi, emptyList()), ai = AiState(problem = AiProblem.TooSlow, isNews = true))
        screen.onNodeWithText("The AI can't tell this story").assertIsDisplayed()
        screen.onNodeWithText("Claude took too long to answer. The app stays silent", substring = true).assertIsDisplayed()
    }

    @Test
    fun `a tap on the guide asks the AI again`() {
        show(StoryState.Speaking(article), ai = AiState(problem = AiProblem.ServiceDown, service = AiService.Gemini, isNews = true))
        screen.onNodeWithText("Gemini has a problem right now", substring = true).assertIsDisplayed()
        screen.onNodeWithContentDescription("Ask the AI again").performClick()
        screen.onNodeWithText("Try again").performClick()
        assertEquals(listOf("again Hallstatt", "again Hallstatt"), clicks)
    }

    @Test
    fun `a missing key leads to the settings`() {
        show(StoryState.Speaking(article), ai = AiState(problem = AiProblem.NoKey, isNews = true))
        screen.onNodeWithText("You hear the plain article").assertIsDisplayed()
        screen.onNodeWithText("Open key settings").performClick()
        assertEquals(listOf("key"), clicks)
    }

    @Test
    fun `a story that ends early says why, also when it is over`() {
        show(StoryState.Finished(article), ai = AiState(isRetold = true, problem = AiProblem.NoConnection, isNews = true))
        screen.onNodeWithText("This story ends early").assertIsDisplayed()
        screen.onNodeWithText("internet", substring = true).assertIsDisplayed()
    }

    @Test
    fun `the plain article always says that it is one, and why`() {
        show(StoryState.Speaking(article), ai = AiState(problem = AiProblem.Unclear, detail = "Your credit is too low."))
        screen.onNodeWithText("still the plain article", substring = true).assertIsDisplayed()
        screen.onNodeWithText("Claude says: \"Your credit is too low.\"", substring = true).assertIsDisplayed()
    }

    @Test
    fun `after another profile is chosen, the story can be told again for it`() {
        show(StoryState.Speaking(article), ai = AiState(isRetold = true, profile = EARLIER_PROFILES[0]))
        screen.onNodeWithText("Tell it for \"Mit Kindern\"").performClick()
        assertEquals(listOf("again Hallstatt"), clicks)
    }

    @Test
    fun `a missing voice offers to install one and shows the text`() {
        show(StoryState.Failed(article, StoryProblem.NoVoice, listOf("Hallstatt ist eine Marktgemeinde.")))
        screen.onNodeWithText("No voice for this language").assertIsDisplayed()
        screen.onNodeWithText("German", substring = true).assertIsDisplayed()
        screen.onNodeWithText("Hallstatt ist eine Marktgemeinde.").assertIsDisplayed()
        screen.onNodeWithText("Install a voice").performClick()
        assertEquals(listOf("install"), clicks)
        screen.onNodeWithText("Report").assertDoesNotExist()
    }

    @Test
    fun `a story of the AI without a voice still says who wrote it, and can be reported`() {
        show(StoryState.Failed(article, StoryProblem.VoiceFailed, listOf("Hallstatt ist alt.")), ai = AiState(isRetold = true, profile = EARLIER_PROFILES[0]))
        screen.onNodeWithText("Retold by AI", substring = true).assertExists()
        screen.onNodeWithText("Report").performClick()
        assertEquals(listOf("report Hallstatt ist alt."), clicks)
    }
}
