package app.wikaiwalk.map

import android.os.Looper
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import app.wikaiwalk.MainActivity
import app.wikaiwalk.TestApplication
import app.wikaiwalk.core.photo.NewPhoto
import app.wikaiwalk.core.photo.Photos
import app.wikaiwalk.core.places.YourPlace
import app.wikaiwalk.core.places.YourPlaces
import app.wikaiwalk.core.places.heard
import app.wikaiwalk.core.wiki.Article
import app.wikaiwalk.core.wiki.HttpAnswer
import java.time.Duration
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Removes places from "Heard" with real gestures, in the real app. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [31, 37], application = TestApplication::class)
class HeardInAppTest {
    @get:Rule
    val screen = createEmptyComposeRule()

    private val app: TestApplication = ApplicationProvider.getApplicationContext()
    private lateinit var scenario: ActivityScenario<MainActivity>

    private fun article(id: Long) = Article(id, "en", "Place $id", 43.3172, -1.9821, "https://x/$id", 1)

    /** With [count] heard places, of which the first has a star and a photo. */
    private fun openHeard(count: Int = 4) {
        app.http.otherwise = { HttpAnswer(404, "") }
        for (id in 1L..count) {
            app.heard.add(article(id))
            app.yourPlaces.onHeard(article(id))
            Thread.sleep(2) // The newest stands first.
        }
        app.yourPlaces.star(YourPlace(article(1)), true)
        app.photos.add(listOf(NewPhoto("content://phone/1", 5, isOwn = false)), YourPlace(article(1)))
        scenario = ActivityScenario.launch(MainActivity::class.java)
        waitUntil("Your places") { screen.onAllNodes(hasContentDescription("Your places")).fetchSemanticsNodes().isNotEmpty() }
        screen.onNodeWithContentDescription("Your places").performClick()
        screen.onNodeWithText("Heard").performClick()
        waitFor("Clear all")
    }

    @After
    fun close() = scenario.close()

    private fun waitUntil(what: String, isTrue: () -> Boolean) = screen.waitUntil(what, 15_000) {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(10))
        isTrue()
    }

    private fun waitFor(text: String) = waitUntil(text) { screen.onAllNodes(hasText(text)).fetchSemanticsNodes().isNotEmpty() }
    private fun back() = scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
    private fun place(id: Long): SemanticsNodeInteraction = screen.onNodeWithText("Place $id")

    private fun swipeLeft(id: Long, part: Float, millis: Long = 200) = place(id).performScrollTo().performTouchInput {
        swipe(centerRight.copy(x = right * 0.8f), centerRight.copy(x = right * (0.8f - part)), millis)
    }

    /** As the app sees them after a restart. */
    private fun heard() = YourPlaces(app.store) { 0 }.places.value.heard().map { it.article.id }
    private fun expect(vararg ids: Long) {
        waitUntil("${ids.toList()} in the list, but it is ${heard()}") { heard() == ids.toList() }
        waitUntil("the same pins") { app.heard.keys.value == ids.map { "en:$it" }.toSet() }
    }

    @Test
    fun `a swipe removes a place, and undo brings it back`() {
        openHeard()
        screen.onNodeWithText("Swipe left to remove a place, or hold it to select several.").assertIsDisplayed()
        swipeLeft(3, 0.7f)
        waitFor("Place 3 removed")
        expect(4, 2, 1)
        screen.onNodeWithText("Undo").performClick()
        expect(4, 3, 2, 1)
        waitFor("Place 3")
        screen.onNodeWithText("Undo").assertDoesNotExist()
        // The row works as before.
        swipeLeft(3, 0.7f)
        expect(4, 2, 1)
    }

    @Test
    fun `a short swipe, a swipe to the right and scrolling remove nothing`() {
        openHeard()
        swipeLeft(3, 0.25f, millis = 40)
        swipeLeft(3, -0.2f)
        place(3).performTouchInput { swipe(center, center.copy(y = center.y - 300f), 200) }
        screen.waitForIdle()
        screen.onNodeWithText("Undo").assertDoesNotExist()
        screen.onNodeWithText("Remove").assertDoesNotExist()
        expect(4, 3, 2, 1)
    }

    @Test
    fun `a star and a photo stay when their place is removed`() {
        openHeard()
        swipeLeft(1, 0.7f)
        expect(4, 3, 2)
        screen.onNodeWithText("Starred").performScrollTo().performClick()
        waitFor("Place 1")
        screen.onNodeWithText("Photos").performClick()
        waitFor("1 photo")
        place(1).assertExists()
        assertEquals("Place 1", Photos(app.store).all.value.single().place?.article?.title)
    }

    @Test
    fun `holding a place selects several, which go and come back together`() {
        openHeard()
        place(3).performTouchInput { longClick() }
        waitFor("Remove 1 place")
        place(3).assertIsOn()
        place(1).assertIsOff().performClick()
        screen.onNodeWithText("2 places").assertExists()
        screen.onNodeWithText("Remove 2 places").performClick()
        waitFor("2 places removed")
        expect(4, 2)
        screen.onNodeWithText("Heard").assertIsSelected()
        screen.onNodeWithText("Undo").performClick()
        expect(4, 3, 2, 1)
    }

    @Test
    fun `all can be selected with a button, and back removes nothing`() {
        openHeard()
        screen.onNodeWithText("Select").performClick()
        waitFor("Select places")
        screen.onNodeWithText("Remove").assertIsNotEnabled()
        screen.onNodeWithText("Select all").performClick()
        waitFor("Remove 4 places")
        screen.onNodeWithText("Select none").performClick()
        waitFor("Select places")
        back()
        waitFor("Clear all")
        expect(4, 3, 2, 1)
    }

    @Test
    fun `Clear all asks first, and undo is only there for a while`() {
        openHeard()
        screen.onNodeWithText("Clear all").performClick()
        waitFor("All 4 places are removed from the list. Your stars and photos stay.")
        screen.onNodeWithText("Cancel").performClick()
        expect(4, 3, 2, 1)
        screen.onNodeWithText("Clear all").performClick()
        waitFor("Clear the Heard list?")
        screen.onAllNodes(hasText("Clear all"))[1].performClick()
        waitFor("Nothing heard yet. Tap Listen on a place.")
        waitFor("4 places removed")
        screen.onNodeWithText("Clear all").assertDoesNotExist()
        expect()
        assertTrue(YourPlaces(app.store) { 0 }.places.value.single().isStarred)
        screen.mainClock.advanceTimeBy(6_000)
        waitUntil("no undo") { screen.onAllNodes(hasText("Undo")).fetchSemanticsNodes().isEmpty() }
        expect()
    }

    @Test
    fun `TalkBack removes a place without a swipe`() {
        openHeard()
        val actions = place(2).fetchSemanticsNode().config.getOrNull(SemanticsActions.CustomActions).orEmpty()
        scenario.onActivity { assertTrue(actions.single { it.label == "Remove from Heard" }.action()) }
        expect(4, 3, 1)
        assertEquals("Select", place(3).fetchSemanticsNode().config.getOrNull(SemanticsActions.OnLongClick)?.label)
    }

    @Test
    fun `selecting survives a new start of the page`() {
        openHeard()
        place(3).performTouchInput { longClick() }
        waitFor("Remove 1 place")
        scenario.recreate()
        waitFor("Remove 1 place")
        place(3).assertIsOn()
    }
}
