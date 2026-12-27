package app.wikaiwalk.photo

import android.Manifest.permission.ACCESS_COARSE_LOCATION
import android.Manifest.permission.ACCESS_FINE_LOCATION
import android.app.Activity
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.location.Location
import android.location.LocationManager
import android.os.SystemClock
import android.provider.MediaStore
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.core.net.toUri
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import app.wikaiwalk.MainActivity
import app.wikaiwalk.TestApplication
import app.wikaiwalk.ai.KeysViewModel
import app.wikaiwalk.core.ai.AiProblem
import app.wikaiwalk.core.ai.AiService
import app.wikaiwalk.core.ai.ApiKey
import app.wikaiwalk.core.photo.Photos
import app.wikaiwalk.core.wiki.FakeHttpClient
import app.wikaiwalk.core.wiki.HttpAnswer
import java.time.Duration
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.awaitCancellation
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Takes photos, finds their places and looks at them, in the real app with a made-up camera. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [31, 37], application = TestApplication::class)
class PhotosInAppTest {
    @get:Rule
    val screen = createEmptyComposeRule()

    private val app: TestApplication = ApplicationProvider.getApplicationContext()
    private lateinit var scenario: ActivityScenario<MainActivity>

    /** With one place, at the position of the user. */
    private fun open(hasKey: Boolean = true) {
        if (hasKey) app.keys.save(AiService.Claude.name, null, ApiKey.of("not-a-real-key-1234")!!)
        app.http.add(HttpAnswer(200, """{"query":{"pages":[{"pageid":9,"title":"Old mill","fullurl":"https://x/9","coordinates":[{"lat":43.3172,"lon":-1.9821}]}]}}"""))
        app.http.otherwise = { HttpAnswer(404, "") }
        val locations = shadowOf(app.getSystemService(Context.LOCATION_SERVICE) as LocationManager)
        locations.setLocationEnabled(true)
        locations.setProviderEnabled(LocationManager.FUSED_PROVIDER, true)
        shadowOf(app).grantPermissions(ACCESS_FINE_LOCATION, ACCESS_COARSE_LOCATION)
        scenario = ActivityScenario.launch(MainActivity::class.java)
        waitFor("Looking for your position…")
        locations.simulateLocation(
            Location(LocationManager.FUSED_PROVIDER).apply {
                latitude = 43.3172
                longitude = -1.9821
                accuracy = 7.2f
                time = System.currentTimeMillis()
                elapsedRealtimeNanos = SystemClock.elapsedRealtimeNanos()
            },
        )
        waitFor("Old mill")
    }

    @After
    fun close() = scenario.close()

    private fun waitUntil(what: String, isTrue: () -> Boolean) = screen.waitUntil(what, 15_000) {
        shadowOf(app.mainLooper).idleFor(Duration.ofMillis(10))
        isTrue()
    }

    private fun waitFor(text: String) = waitUntil(text) { screen.onAllNodes(hasText(text)).fetchSemanticsNodes().isNotEmpty() }

    private fun waitForButton(label: String): SemanticsNodeInteraction {
        waitUntil(label) { screen.onAllNodes(hasContentDescription(label)).fetchSemanticsNodes().isNotEmpty() }
        return screen.onNodeWithContentDescription(label)
    }

    private fun tap(text: String) = screen.onNodeWithText(text).performScrollTo().performClick()

    private fun back() = scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }

    /** What the other app gives back. */
    private fun answer(result: Int, data: Intent? = null): Intent {
        lateinit var asked: Intent
        scenario.onActivity {
            asked = generateSequence { shadowOf(it).nextStartedActivityForResult }.last().intent
            shadowOf(it).receiveResult(asked, result, data)
        }
        return asked
    }

    private fun takePhoto() {
        waitForButton("Take a photo").performClick()
        waitFor("From your phone")
        screen.onNodeWithText("Take a photo").performClick()
        val asked = answer(Activity.RESULT_OK)
        assertEquals(MediaStore.ACTION_IMAGE_CAPTURE, asked.action)
    }

    private fun photos() = Photos(app.store).all.value

    @Test
    fun `the AI finds the place of a photo, and its card opens with the photo on it`() {
        open()
        takePhoto()
        waitFor("Which place is this?")
        // Nothing has left the phone yet.
        assertTrue(app.storyModel.prompts.isEmpty())
        app.storyModel.answer("""{"number": 1, "why": "I see a wheel."}""")
        tap("Ask the AI")
        waitFor("This looks like")
        screen.onNodeWithText("I see a wheel.").assertExists()
        val prompt = app.storyModel.prompts.single()
        assertTrue(prompt.picture!!.jpeg.isNotEmpty() && "43.3" !in prompt.rules + prompt.material + prompt.task)
        tap("Yes, open it")
        waitFor("Photo saved here")
        screen.onNodeWithText("Listen").assertIsDisplayed()
        tap("Your photo of this place")
        waitFor("Open place")
        assertEquals("Old mill", photos().single().place?.article?.title)
        // A photo that belongs to a place can get another one, and stays open.
        screen.onNodeWithText("Change place").performClick()
        waitFor("Or choose it yourself")
        screen.onNodeWithText("Keep it without a place").assertDoesNotExist()
        tap("Old mill")
        waitFor("Open place")
        screen.onNodeWithText("Open place").performClick()
        waitFor("Listen")
    }

    @Test
    fun `an unknown place can be chosen by hand, and the photo can be taken again`() {
        open()
        takePhoto()
        waitFor("Ask the AI")
        app.storyModel.answer("""{"number": 0}""")
        tap("Ask the AI")
        waitFor("I don't recognise this")
        tap("Take another photo")
        waitFor("From your phone")
        screen.onNodeWithText("Take a photo").performClick()
        answer(Activity.RESULT_OK)
        waitFor("Ask the AI")
        // The first one showed nothing.
        assertEquals("content://media/2", photos().single().address)
        app.storyModel.answer("""{"number": 0}""")
        tap("Ask the AI")
        waitFor("I don't recognise this")
        tap("Choose the place")
        waitFor("Old mill")
        tap("Old mill")
        waitFor("Photo saved here")
        assertEquals("Old mill", photos().single().place?.article?.title)
    }

    @Test
    fun `a place far from here without an article can be looked up elsewhere`() {
        open()
        waitForButton("Take a photo").performClick()
        waitFor("From your phone")
        screen.onNodeWithText("From your phone").performClick()
        answer(Activity.RESULT_OK, Intent().setData("content://phone/5".toUri()))
        waitFor("Ask the AI")
        app.storyModel.answer("""{"number": 0, "name": "Golden Fork", "town": "Example Town", "why": "The sign."}""")
        tap("Ask the AI")
        waitFor("Golden Fork")
        tap("Google Maps")
        assertEquals("https://www.google.com/maps/search/?api=1&query=Golden%20Fork%20Example%20Town", shadowOf(app).nextStartedActivity.dataString)
        tap("Web search")
        assertTrue("Golden%20Fork%20Example%20Town" in shadowOf(app).nextStartedActivity.dataString!!)
        back()
        waitFor("Ask the AI")
        back()
        waitFor("Kept in Photos")
        assertNull(photos().single().place)
    }

    @Test
    fun `each problem of the AI has its message, and the photo stays`() {
        open()
        takePhoto()
        waitFor("Ask the AI")
        app.storyModel.fail(AiProblem.LimitReached)
        tap("Ask the AI")
        waitFor("The AI can't help now")
        screen.onNodeWithText("Usage and costs").assertExists()
        app.storyModel.answer("I can't say.")
        tap("Try again")
        waitFor("The AI can't help now")
        repeat(2) { app.storyModel.fail(AiProblem.NoConnection) }
        tap("Try again")
        waitFor("The AI can't help now")
        waitUntil("asked twice") { app.storyModel.prompts.size == 4 }
        waitFor("The AI can't help now")
        // The user can stop it, and a late answer changes nothing.
        app.storyModel.answer { awaitCancellation() }
        tap("Try again")
        waitFor("Claude looks at your photo")
        back()
        waitFor("Ask the AI")
        app.photoFiles.gallery.clear()
        tap("Ask the AI")
        waitFor("This photo is no longer on your phone.")
        assertEquals(1, photos().size)
    }

    @Test
    fun `without a key, the user chooses the place or adds the key, and comes back to the photo`() {
        open(hasKey = false)
        takePhoto()
        waitFor("With a key, Claude can tell you which place this is.")
        screen.onNodeWithText("Ask the AI").assertDoesNotExist()
        tap("Open key settings")
        waitFor("Global settings")
        // Every new key is tried out.
        app.storyModel.answer("OK")
        scenario.onActivity { ViewModelProvider(it, KeysViewModel.factory(AiService.Claude))[AiService.Claude.name, KeysViewModel::class.java].paste("not-a-real-key-1234") }
        back()
        waitFor("Ask the AI")
    }

    @Test
    fun `photos are kept by place, and can be looked at and removed`() {
        open()
        waitForButton("Your places").performClick()
        waitFor("Photos")
        screen.onNodeWithText("Photos").performClick()
        screen.onNodeWithText("No photos yet. Tap the camera on the map.").assertIsDisplayed()
        screen.onNodeWithContentDescription("Close").performClick()
        tap("Old mill")
        takePhoto()
        waitFor("Save it to Old mill")
        tap("Save it to Old mill")
        waitFor("Your photo of this place")
        waitForButton("Your places").performClick()
        screen.onNodeWithText("Photos").performClick()
        waitForButton("Add a photo of Old mill").performClick()
        waitFor("Photo of Old mill")
        screen.onNodeWithText("From your phone").performClick()
        answer(
            Activity.RESULT_OK,
            Intent().apply { clipData = ClipData.newRawUri(null, "content://phone/1".toUri()).apply { addItem(ClipData.Item("content://phone/2".toUri())) } },
        )
        waitFor("Photos saved here")
        waitFor("3 photos")
        screen.onNodeWithContentDescription("Close").performClick()
        waitFor("Your photos of this place: 3")
        waitForButton("Your places").performClick()
        screen.onNodeWithText("Photos").performClick()
        waitFor("3 photos")
        // Its own photo is the newest, and can be deleted from the phone too.
        screen.onAllNodes(hasContentDescription("Old mill, ", substring = true))[0].performClick()
        waitFor("Open place")
        screen.onNode(hasText(", 1 of 3", substring = true)).assertExists()
        screen.onNodeWithText("Remove").performClick()
        waitFor("Remove this photo?")
        screen.onNodeWithText("Delete it from the phone too").performClick()
        app.photoFiles.refusesToDelete = true
        screen.onNodeWithText("Delete photo").performClick()
        waitFor("The photo is still there")
        screen.onNodeWithText("OK").performClick()
        assertEquals(3, photos().size)
        app.photoFiles.refusesToDelete = false
        screen.onNodeWithText("Remove").performClick()
        waitFor("Remove this photo?")
        screen.onNodeWithText("Delete it from the phone too").performClick()
        screen.onNodeWithText("Delete photo").performClick()
        waitFor("Deleted")
        assertEquals(setOf("content://phone/1", "content://phone/2"), app.photoFiles.gallery)
        // The next one of the same place, which the app can't delete from the phone.
        waitUntil("1 of 2") { screen.onAllNodes(hasText(", 1 of 2", substring = true)).fetchSemanticsNodes().isNotEmpty() }
        screen.onNodeWithContentDescription("Next photo").performClick()
        waitUntil("2 of 2") { screen.onAllNodes(hasText(", 2 of 2", substring = true)).fetchSemanticsNodes().isNotEmpty() }
        scenario.recreate()
        waitUntil("2 of 2") { screen.onAllNodes(hasText(", 2 of 2", substring = true)).fetchSemanticsNodes().isNotEmpty() }
        repeat(2) {
            waitFor("Remove")
            screen.onNodeWithText("Remove").performClick()
            waitFor("Remove photo")
            screen.onNodeWithText("Delete it from the phone too").assertDoesNotExist()
            screen.onNodeWithText("Remove photo").performClick()
            waitUntil("removed") { photos().size == 1 - it }
        }
        // Back in the same list, in the same tab.
        waitFor("No photos yet. Tap the camera on the map.")
        screen.onNodeWithText("Photos").assertIsSelected()
        assertEquals(2, app.photoFiles.gallery.size)
    }

    @Test
    fun `a photo that is gone says so, and a cancelled camera changes nothing`() {
        open()
        waitForButton("Take a photo").performClick()
        waitFor("From your phone")
        screen.onNodeWithText("Take a photo").performClick()
        answer(Activity.RESULT_CANCELED)
        screen.waitForIdle()
        assertTrue(photos().isEmpty())
        takePhoto()
        waitFor("Which place is this?")
        tap("Keep it without a place")
        waitFor("Kept in Photos")
        app.photoFiles.gallery.clear()
        waitForButton("Your places").performClick()
        screen.onNodeWithText("Photos").performClick()
        waitFor("No place yet")
        screen.onAllNodes(hasContentDescription("No place yet, ", substring = true))[0].performClick()
        waitFor("Find the place")
        waitFor("This photo is no longer on your phone.")
        screen.onNodeWithText("Find the place").performClick()
        waitFor("Which place is this?")
        waitFor("This photo is no longer on your phone.")
        screen.onNodeWithText("Ask the AI").assertDoesNotExist()
    }

    @Test
    fun `a phone without a camera or without room says so`() {
        open()
        shadowOf(app).checkActivities(true)
        waitForButton("Take a photo").performClick()
        waitFor("From your phone")
        screen.onNodeWithText("Take a photo").performClick()
        waitFor("Your phone has no app for this, or doesn't let WikAiWalk open it. You can try the other way.")
        screen.onNodeWithText("OK").performClick()
        shadowOf(app).checkActivities(false)
        app.photoFiles.isFull = true
        waitForButton("Take a photo").performClick()
        waitFor("From your phone")
        screen.onNodeWithText("Take a photo").performClick()
        waitFor("There is no photo")
        screen.onNodeWithText("OK").performClick()
        screen.onAllNodes(hasText("There is no photo")).assertCountEquals(0)
        assertTrue(photos().isEmpty())
    }
}
