package app.wikaiwalk.voice

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.font.FontWeight
import app.wikaiwalk.PanelStep
import app.wikaiwalk.StartActions
import app.wikaiwalk.StartScreen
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

/** The high panel as it is in the app, with real letters, because otherwise the text is too small to scroll. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w400dp-h800dp-xhdpi")
class ReadAlongTextTest {
    @get:Rule
    val screen = createComposeRule()

    private val parts = (0..3).map { part -> (1..10).joinToString(" ") { "This is the sentence with the number ${part * 10 + it} of a long story about the lake." } }
    private var part by mutableIntStateOf(0)
    private var progress by mutableFloatStateOf(0f)
    private var repeats = 0

    private fun show() {
        screen.setContent {
            StartScreen(
                { modifier, _ -> Box(modifier) }, {}, {}, {},
                StartActions(reading = { ReadAlongText("Hallstatt", StoryWords(parts, part) { progress }, isSpeaking = true, { repeats++ }, {}) }),
                PanelStep.Reading, canRead = true, onStep = {},
            ) {}
        }
        pass()
    }

    /** Both clocks, that of the screen and that of the phone. */
    private fun pass(millis: Long = 2_000) {
        ShadowSystemClock.advanceBy(Duration.ofMillis(millis))
        screen.mainClock.advanceTimeBy(millis)
        screen.waitForIdle()
    }

    /** The upper edge of the spoken sentence and the lower one, on the screen. */
    private fun spoken(): Pair<Float, Float> {
        val node = screen.onNode(hasText("number 1 of", substring = true))
        val layouts = mutableListOf<TextLayoutResult>()
        node.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        val layout = layouts.single()
        val bold = layout.layoutInput.text.spanStyles.single { it.item.fontWeight == FontWeight.SemiBold }
        val top = node.fetchSemanticsNode().positionInRoot.y
        return top + layout.getLineTop(layout.getLineForOffset(bold.start)) to top + layout.getLineBottom(layout.getLineForOffset(bold.end - 1))
    }

    private val height get() = screen.onRoot().fetchSemanticsNode().size.height
    private fun isSeen() = spoken().let { (top, bottom) -> top > height * 0.24f && bottom < height }

    private fun pull(up: Boolean) = screen.onRoot().performTouchInput {
        val low = center.copy(y = height * 0.9f)
        val high = center.copy(y = height * 0.45f)
        if (up) swipe(low, high, 1_500) else swipe(high, low, 1_500)
    }

    private fun follow() {
        show()
        for (step in 0..39) {
            part = step / 10
            progress = step % 10 / 10f + 0.05f
            pass()
            assertTrue(isSeen(), "${spoken()} of $height at $step")
            screen.onNodeWithText("Back to the voice").assertDoesNotExist()
            // After the first ones they all stand at the same height.
            if (step > 3) assertEquals(height * 0.43f, spoken().first, height * 0.04f, "at $step")
        }
    }

    @Test
    fun `each sentence comes to the same height, from the first to the last`() = follow()

    @Test
    @Config(qualifiers = "w360dp-h640dp-xhdpi", fontScale = 2f)
    fun `also with very large letters, each sentence can be read`() {
        show()
        for (step in 0..39) {
            part = step / 10
            progress = step % 10 / 10f + 0.02f
            pass()
            assertTrue(spoken().first > height * 0.24f && spoken().first < height * 0.6f, "${spoken()} of $height at $step")
        }
    }

    @Test
    fun `whoever scrolls away stays there, and the button leads back`() {
        show()
        part = 2
        pass()
        // Not as far as the upper end: the simulated phone never finishes the movement there.
        repeat(2) { pull(up = false) }
        pass()
        screen.onNodeWithText("Back to the voice").assertIsDisplayed()
        val there = screen.onNodeWithText("Hallstatt").fetchSemanticsNode().positionInRoot.y
        part = 3
        pass(20_000)
        assertEquals(there, screen.onNodeWithText("Hallstatt").fetchSemanticsNode().positionInRoot.y)
        screen.onNodeWithText("Back to the voice").performClick()
        pass()
        assertTrue(isSeen())
        screen.onNodeWithText("Back to the voice").assertDoesNotExist()
    }

    @Test
    fun `a small move stays until the next sentence`() {
        show()
        part = 1
        pass()
        val before = spoken().first
        screen.onRoot().performTouchInput { swipe(center.copy(y = height * 0.7f), center.copy(y = height * 0.6f), 400) }
        pass(3_000)
        val moved = spoken().first
        assertTrue(moved < before - 70, "$moved and $before")
        progress = 0.15f
        pass()
        // Its first word can stand one line further.
        assertEquals(before, spoken().first, 65f)
    }
}
