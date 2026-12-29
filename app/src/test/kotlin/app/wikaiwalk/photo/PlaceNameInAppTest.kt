package app.wikaiwalk.photo

import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import app.wikaiwalk.MainActivity
import app.wikaiwalk.TestApplication
import app.wikaiwalk.core.ai.AiService
import app.wikaiwalk.core.ai.ApiKey
import app.wikaiwalk.core.photo.NewPhoto
import app.wikaiwalk.core.places.OwnNames
import app.wikaiwalk.core.places.YourPlace
import app.wikaiwalk.core.wiki.Article
import app.wikaiwalk.core.wiki.HttpAnswer
import java.time.Duration
import kotlin.test.assertEquals
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** A photo of a made-up hall whose article still has the old name. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [31, 37], application = TestApplication::class)
class PlaceNameInAppTest {
    @get:Rule
    val screen = createEmptyComposeRule()

    private val app: TestApplication = ApplicationProvider.getApplicationContext()
    private lateinit var scenario: ActivityScenario<MainActivity>
    private val hall = Article(9, "es", "Sala Vieja", 43.3172, -1.9821, "https://x/9", 1, wikidataId = "Q9")

    private fun openPhoto(hasKey: Boolean) {
        if (hasKey) app.keys.save(AiService.Geoapify.name, null, ApiKey.of("not-a-real-key-1234")!!)
        app.http.otherwise = { url ->
            when {
                "aliases" in url -> HttpAnswer(200, """{"entities":{"Q9":{"labels":{},"aliases":{"es":[{"language":"es","value":"Muelle 12"}]}}}}""")
                "type=amenity" in url -> HttpAnswer(200, """{"features":[{"properties":{"name":"Muelle 12","lat":43.3173,"lon":-1.9821}}]}""")
                else -> HttpAnswer(404, "")
            }
        }
        app.photoFiles.gallery += "content://own/1"
        app.photos.add(listOf(NewPhoto("content://own/1", 10_000, isOwn = true)), YourPlace(hall))
        scenario = ActivityScenario.launch(MainActivity::class.java)
        press("Your places")
        tap("Photos")
        press("Sala Vieja, ")
        waitFor("Open place")
    }

    @After
    fun close() = scenario.close()

    private fun waitUntil(what: String, isTrue: () -> Boolean) = screen.waitUntil(what, 15_000) {
        shadowOf(app.mainLooper).idleFor(Duration.ofMillis(10))
        isTrue()
    }

    private fun waitFor(text: String) = waitUntil(text) { screen.onAllNodes(hasText(text)).fetchSemanticsNodes().isNotEmpty() }

    private fun tap(text: String) {
        waitFor(text)
        screen.onAllNodes(hasText(text)).onLast().performClick()
    }

    private fun press(label: String) {
        val node = hasContentDescription(label, substring = true)
        waitUntil(label) { screen.onAllNodes(node).fetchSemanticsNodes().isNotEmpty() }
        screen.onAllNodes(node).onLast().performClick()
    }

    private fun saved() = OwnNames(app.store).names.value.of(hall)

    private fun save() = screen.onAllNodes(hasText("Save")).onLast().performScrollTo().performClick()

    @Test
    fun `the hint offers the new name, and then everything has it`() {
        openPhoto(hasKey = true)
        waitFor("OpenStreetMap shows “Muelle 12” at this spot.")
        tap("Use this name")
        waitFor("Sala Vieja on Wikipedia")
        assertEquals("Muelle 12", saved())
        screen.onNodeWithText("New name?").assertDoesNotExist()
        press("Close")
        waitFor("Muelle 12")
        screen.onNodeWithText("Sala Vieja").assertDoesNotExist()
        // On the card of the place too.
        press("Muelle 12, ")
        tap("Open place")
        waitFor("Muelle 12")
        assertEquals("Sala Vieja", app.photos.all.value.single().place?.article?.title)
    }

    @Test
    fun `who keeps the old name isn't asked again, and the sheet still has the other one`() {
        openPhoto(hasKey = true)
        tap("Keep Sala Vieja")
        waitUntil("no hint") { screen.onAllNodes(hasText("New name?")).fetchSemanticsNodes().isEmpty() }
        assertEquals("Sala Vieja", saved())
        press("Change the name")
        waitFor("Names we found")
        screen.onAllNodes(hasText("Muelle 12")).onLast().performScrollTo().performClick()
        save()
        waitUntil("saved") { saved() == "Muelle 12" }
    }

    @Test
    fun `without a key there is no hint, but the user can type a name and take it back`() {
        openPhoto(hasKey = false)
        screen.onNodeWithText("New name?").assertDoesNotExist()
        press("Change the name")
        waitFor("The new name is used everywhere")
        screen.onAllNodes(hasSetTextAction()).onLast().performTextReplacement("Our theatre")
        save()
        waitFor("Our theatre")
        waitFor("Sala Vieja on Wikipedia")
        press("Change the name")
        waitFor("Names we found")
        screen.onAllNodes(hasText("Sala Vieja")).onLast().performScrollTo().performClick()
        save()
        waitUntil("old name") { saved() == "Sala Vieja" }
    }
}
