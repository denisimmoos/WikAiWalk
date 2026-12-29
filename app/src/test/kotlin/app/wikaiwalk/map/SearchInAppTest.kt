package app.wikaiwalk.map

import android.os.Looper
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import app.wikaiwalk.MainActivity
import app.wikaiwalk.TestApplication
import app.wikaiwalk.core.places.YourPlace
import app.wikaiwalk.core.wiki.Article
import app.wikaiwalk.core.wiki.HttpAnswer
import java.time.Duration
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Searches for a town and a sight in the real app, on a phone that doesn't know where it is. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [31, 37], application = TestApplication::class, qualifiers = "w390dp-h844dp")
class SearchInAppTest {
    @get:Rule
    val screen = createEmptyComposeRule()

    private val app: TestApplication = ApplicationProvider.getApplicationContext()
    private lateinit var scenario: ActivityScenario<MainActivity>

    private fun page(id: Int, title: String, description: String, type: String, lat: Double) =
        """{"pageid":$id,"title":"$title","description":"$description","index":$id,"fullurl":"https://x/$id","lastrevid":1,
           "coordinates":[{"lat":$lat,"lon":11.256,"type":"$type"}]}"""

    private val cathedral = page(2, "Florence Cathedral", "Church in Florence", "landmark", 43.773)
    private val town = page(1, "Florence", "City in Italy", "city", 43.771)
    private val bridge = page(3, "Florence Bridge", "Bridge", "landmark", 43.768)

    private fun open() {
        app.http.otherwise = { url ->
            when {
                "gpssearch=Flor" in url -> HttpAnswer(200, """{"query":{"pages":[$town,$cathedral,$bridge]}}""")
                "gpssearch" in url || "gsrsearch" in url -> HttpAnswer(200, """{"batchcomplete":true}""")
                "ggscoord=43.77" in url -> HttpAnswer(200, """{"query":{"pages":[$cathedral]}}""")
                else -> HttpAnswer(404, "")
            }
        }
        scenario = ActivityScenario.launch(MainActivity::class.java)
        waitUntil("the search button") { screen.onAllNodes(hasContentDescription(SEARCH)).fetchSemanticsNodes().isNotEmpty() }
        screen.onNodeWithContentDescription(SEARCH).performClick()
    }

    @After
    fun close() = scenario.close()

    private fun waitUntil(what: String, isTrue: () -> Boolean) = screen.waitUntil(what, 15_000) {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(20))
        isTrue()
    }

    private fun waitFor(text: String) = waitUntil(text) { screen.onAllNodes(hasText(text)).fetchSemanticsNodes().isNotEmpty() }
    private fun type(words: String) = screen.onNode(hasSetTextAction()).performTextReplacement(words)

    private fun model(): MapViewModel {
        var model: MapViewModel? = null
        scenario.onActivity { model = ViewModelProvider(it)[MapViewModel::class.java] }
        return model!!
    }

    @Test
    fun `a town moves the map there and lists its places, and back to me leads back`() {
        open()
        waitFor("Type a name, for example Florence or Eiffel Tower. The map then goes there.")
        type("Flor")
        waitFor("City in Italy")
        screen.onNodeWithText("Towns and areas").assertIsDisplayed()
        screen.onNodeWithText("From Wikipedia").assertExists()
        scenario.recreate()
        waitFor("City in Italy")
        screen.onNodeWithText("Florence").performClick()
        waitFor("Places in Florence")
        assertEquals(43.771, model().view!!.latitude, 1e-6)
        assertEquals(14.0, model().view!!.zoom)
        assertNull(model().card)
        waitFor("Florence Cathedral")
        // Nobody knows how far away it is.
        assertTrue(screen.onAllNodes(hasText("0 m", substring = true)).fetchSemanticsNodes().isEmpty())

        val search = screen.onNodeWithContentDescription(SEARCH).assertHeightIsEqualTo(44.dp).getUnclippedBoundsInRoot()
        val back = screen.onNodeWithContentDescription("Back to me").assertHeightIsEqualTo(44.dp).getUnclippedBoundsInRoot()
        assertTrue(back.top >= search.bottom && back.left == search.left, "$search $back")
        // Turned, the map has no room for one below the other.
        RuntimeEnvironment.setQualifiers("w640dp-h360dp-land")
        scenario.recreate()
        waitFor("Places in Florence")
        val turned = listOf(SEARCH, "Back to me", "Top of the map").map { screen.onNodeWithContentDescription(it).getUnclippedBoundsInRoot() }
        assertTrue(turned[1].left >= turned[0].right && (turned[2].top >= turned[0].bottom || turned[2].right <= turned[0].left), turned.toString())
        screen.onNodeWithContentDescription("Back to me").performClick()
        screen.waitForIdle()
        assertTrue(model().isFollowing)
        screen.onNodeWithText("Places in Florence").assertDoesNotExist()

        screen.onNodeWithContentDescription(SEARCH).performClick()
        waitFor("Searched before")
        screen.onNodeWithText("Clear").performClick()
        waitFor("Type a name, for example Florence or Eiffel Tower. The map then goes there.")
    }

    @Test
    fun `a sight opens its card`() {
        open()
        type("Flor")
        waitFor("Church in Florence")
        screen.onNodeWithText("Florence Cathedral").performScrollTo().performClick()
        waitFor("Listen")
        assertEquals("en:2", model().card?.place?.article?.key)
        assertEquals(43.773, model().view!!.latitude, 1e-6)
    }

    @Test
    fun `without a result or without internet, the page says what to do`() {
        app.yourPlaces.star(YourPlace(Article(7, "en", "Water garden", 49.07, 1.53, "https://x/7", 1)), true)
        open()
        waitFor("Water garden")
        type("Xyzzy")
        waitFor("Wikipedia knows no such place. Please check the name. Streets and addresses can't be found here.")
        screen.onNodeWithText("Water garden").assertDoesNotExist()
        app.network.isOn = false
        type("Flor")
        waitFor("The search needs the internet. Places you know already are below.")
        app.network.isOn = true
        screen.onNodeWithText("Try again").performClick()
        waitFor("City in Italy")
        app.network.isOn = false
        type("Gi")
        waitFor("Water garden")
        screen.onNodeWithText("Water garden").performScrollTo().performClick()
        waitFor("Listen")
        assertEquals(49.07, model().view!!.latitude, 1e-6)
    }

    private companion object {
        const val SEARCH = "Search a place or a town"
    }
}
