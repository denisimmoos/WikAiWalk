package app.wikaiwalk.voice

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.unit.dp
import app.wikaiwalk.StartActions
import app.wikaiwalk.StartScreen
import app.wikaiwalk.core.settings.EARLIER_PROFILES
import app.wikaiwalk.core.voice.AiState
import app.wikaiwalk.core.voice.StoryState
import app.wikaiwalk.core.wiki.Article
import java.time.Duration
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowSystemClock
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The half panel as it is in the app, with a story that is longer than it. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w400dp-h800dp-xhdpi")
class StoryScrollTest {
    @get:Rule
    val screen = createComposeRule()

    private val article = Article(1, "de", "Hallstatt", 0.0, 0.0, "https://x", 1)
    private val text = (1..40).joinToString(" ") { "This is the sentence with the number $it of a long story about the lake." }
    private var progress by mutableFloatStateOf(0f)
    private var state by mutableStateOf<StoryState.About>(StoryState.Speaking(article))
    private lateinit var reading: StoryScroll
    private var repeats = 0

    private fun show() {
        val actions = StoryActions({}, {}, { repeats++ }, {}, {}, {}, {}, {}, {}, {}, {})
        screen.setContent {
            reading = rememberStoryScroll()
            StartScreen({ modifier, _ -> Box(modifier) }, {}, {}, {}, StartActions(), isFolded = false, onFold = {}, reading = reading) {
                Spacer(Modifier.height(150.dp))
                StorySection(state, AiState(), EARLIER_PROFILES[2], 1f, StoryWords(listOf(text), 0) { progress }, actions, scroll = reading)
            }
        }
        pass()
    }

    /** Both clocks, that of the screen and that of the phone. */
    private fun pass(millis: Long = 2_000) {
        ShadowSystemClock.advanceBy(Duration.ofMillis(millis))
        screen.mainClock.advanceTimeBy(millis)
        screen.waitForIdle()
    }

    private fun spoken() = screen.runOnIdle { reading.place(text.length, app.wikaiwalk.core.voice.spokenSentence(text, progress), StoryWords(listOf(text), 0) { progress })!! }

    private fun assertSpokenIsSeen() = spoken().let {
        assertTrue(it.top >= it.scroll && it.bottom <= it.scroll + it.height, "${it.top} to ${it.bottom} in ${it.scroll} and ${it.height} more, at $progress")
    }

    private fun pull(up: Boolean) = screen.onRoot().performTouchInput {
        val low = bottomCenter.copy(y = height * 0.9f)
        val high = bottomCenter.copy(y = height * 0.6f)
        if (up) swipe(low, high, 400) else swipe(high, low, 400)
    }

    @Test
    fun `the spoken sentence is always in the panel, from the first to the last`() {
        show()
        assertEquals(0, reading.scroll.value)
        var moves = 0
        for (step in 0..100) {
            val before = reading.scroll.value
            progress = step / 100f
            pass(1_000)
            if (reading.scroll.value != before) moves++
            assertSpokenIsSeen()
            screen.onNodeWithText("Back to the voice").assertDoesNotExist()
        }
        // It rests in between, and doesn't move with every sentence.
        assertTrue(moves in 3..25, "$moves")
    }

    @Test
    fun `whoever scrolls away stays there, and the button leads back`() {
        show()
        repeat(3) { pull(up = true) }
        pass()
        val there = reading.scroll.value
        progress = 0.1f
        pass(20_000)
        assertEquals(there, reading.scroll.value)
        screen.onNodeWithText("Back to the voice").assertIsDisplayed().performClick()
        pass()
        assertSpokenIsSeen()
        screen.onNodeWithText("Back to the voice").assertDoesNotExist()
    }

    @Test
    fun `at the end nothing moves and no button stays`() {
        show()
        repeat(3) { pull(up = true) }
        pass()
        screen.onNodeWithText("Back to the voice").assertExists()
        val there = reading.scroll.value
        state = StoryState.Finished(article)
        pass()
        screen.onNodeWithText("Back to the voice").assertDoesNotExist()
        assertEquals(there, reading.scroll.value)
    }

    @Test
    fun `repeat leads to the beginning`() {
        show()
        repeat(12) { pull(up = true) }
        pass()
        screen.onNodeWithText("Repeat").assertIsDisplayed().performClick()
        pass()
        assertEquals(1, repeats)
        assertSpokenIsSeen()
    }
}
