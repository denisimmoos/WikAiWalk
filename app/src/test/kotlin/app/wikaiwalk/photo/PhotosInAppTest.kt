package app.wikaiwalk.photo

import android.Manifest.permission.ACCESS_COARSE_LOCATION
import android.Manifest.permission.ACCESS_FINE_LOCATION
import android.app.Activity
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.location.Location
import android.location.LocationManager
import android.net.Uri
import android.os.SystemClock
import android.provider.MediaStore
import androidx.activity.ComponentDialog
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.core.content.IntentCompat
import androidx.core.graphics.createBitmap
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
import app.wikaiwalk.core.photo.NewPhoto
import app.wikaiwalk.core.photo.Photos
import app.wikaiwalk.core.photo.Spot
import app.wikaiwalk.core.places.YourPlace
import app.wikaiwalk.core.weather.Degrees
import app.wikaiwalk.core.weather.Weather
import app.wikaiwalk.core.wiki.Article
import app.wikaiwalk.core.wiki.HttpAnswer
import java.io.IOException
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.awaitCancellation
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog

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

    /** Holding the camera button leads right to the photos of the phone. */
    private fun chooseFromPhone() = waitForButton("Take a photo").performTouchInput { longClick() }

    private fun takePhoto() {
        waitForButton("Take a photo").performClick()
        val asked = answer(Activity.RESULT_OK)
        assertEquals(MediaStore.ACTION_IMAGE_CAPTURE, asked.action)
    }

    @Test
    fun `a place far away comes with a warning and the places nearby`() {
        open()
        app.http.otherwise = { url ->
            if ("titles" in url) HttpAnswer(200, """{"query":{"pages":[{"pageid":20,"title":"Long Street","fullurl":"https://x/20","coordinates":[{"lat":43.3244,"lon":-1.9821}]}]}}""") else HttpAnswer(404, "")
        }
        takePhoto()
        waitFor("What is this?")
        app.storyModel.answer("""{"name": "Long Street", "how": "known", "why": "I see a street with trees."}""")
        tap("Ask the AI")
        waitFor("Probably not: it is 801 m from where you stood")
        screen.onNodeWithText("This looks like").assertDoesNotExist()
        screen.onNodeWithText("It is right, open it").assertExists()
        tap("Old mill")
        waitFor("Photo saved here")
        assertEquals("Old mill", photos().single().place?.article?.title)
    }

    @Test
    fun `a street that the AI doesn't know has its name from the position`() {
        app.keys.save(AiService.Geoapify.name, null, ApiKey.of("not-a-real-key-5678")!!)
        open()
        app.http.otherwise = { url ->
            if ("geocode/reverse" in url) HttpAnswer(200, """{"features":[{"properties":{"lat":43.3172,"lon":-1.9821,"street":"Short Street","city":"Example Town"}}]}""") else HttpAnswer(404, "")
        }
        takePhoto()
        waitFor("What is this?")
        app.storyModel.answer("""{"number": 0, "why": "I see a street with trees."}""")
        tap("Ask the AI")
        waitFor("By your position, you were in or near Short Street, Example Town.")
        tap("Open this street")
        waitFor("Photo saved here")
        assertEquals("Short Street", photos().single().place?.article?.title)
    }

    @Test
    fun `a photo leads to its spot on the main map, and what the AI said is still there afterwards`() {
        open()
        takePhoto()
        waitFor("What is this?")
        app.storyModel.answer("""{"number": 1, "how": "known", "why": "I see a wheel."}""")
        tap("Ask the AI")
        waitFor("This looks like")
        screen.onNodeWithContentDescription("Your photo", useUnmergedTree = true).performClick()
        waitFor("Back to the photo")
        waitUntil("Back to me") { screen.onAllNodes(hasContentDescription("Back to me")).fetchSemanticsNodes().isNotEmpty() }
        screen.onNodeWithText("This looks like").assertDoesNotExist()
        back()
        waitFor("This looks like")
        screen.onNodeWithText("Show on the map").performClick()
        waitFor("Back to the photo")
        // A place that is opened there can be the one on the photo.
        tap("Old mill")
        waitFor("Listen")
        screen.onNodeWithText("Back to the photo").performClick()
        waitFor("I see a wheel.")
        back()
        waitFor("Save it to Old mill")
        back()
        waitFor("Listen")
        screen.onNodeWithText("Back to the photo").assertDoesNotExist()
    }

    @Test
    fun `from the gallery, the map shows the place of a photo, and back leads to the photo again`() {
        openGallery()
        screen.onAllNodes(hasContentDescription("Old mill", substring = true))[0].performClick()
        waitFor("Open place")
        screen.onNodeWithText("Show on the map").performClick()
        waitFor("Back to the photo")
        waitFor("Listen")
        back()
        waitFor("Open place")
        waitForButton("Close").performClick()
        waitFor("By place")
    }

    private fun photos() = Photos(app.store).all.value

    private fun orientation(): Int {
        var now = 0
        scenario.onActivity { now = it.requestedOrientation }
        return now
    }

    @Test
    fun `holding an open photo shows it on the full screen, which turns with the phone, and the X leads back to the photo`() {
        openGallery()
        screen.onAllNodes(hasContentDescription("Old mill", substring = true))[0].performClick()
        waitFor("Open place")
        val full = hasAnyAncestor(isDialog())
        fun hold() {
            val photo = hasContentDescription("Old mill", substring = true) and SemanticsMatcher.keyIsDefined(SemanticsActions.OnLongClick) and !full
            waitUntil("the photo") { screen.onAllNodes(photo).fetchSemanticsNodes().isNotEmpty() }
            screen.onNode(photo).performTouchInput { longClick() }
            screen.waitForIdle()
        }
        val close = hasContentDescription("Close") and full
        hold()
        screen.onNode(hasText("Old mill") and full).assertIsDisplayed()
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_SENSOR, orientation())
        RuntimeEnvironment.setQualifiers("w640dp-h360dp-land")
        scenario.recreate()
        screen.waitForIdle()
        screen.onNode(close).assertIsDisplayed().performClick()
        screen.waitForIdle()
        screen.onNode(close).assertDoesNotExist()
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED, orientation())
        screen.onNodeWithText("Open place").assertExists()
        // A tall one stays as the phone wants it. The way back closes only the full screen.
        waitForButton("Close").performClick()
        app.photoFiles.picture = { createBitmap(30, 40) }
        waitUntil("the gallery") { screen.onAllNodes(hasText("Open place")).fetchSemanticsNodes().isEmpty() }
        screen.onAllNodes(hasContentDescription("Old mill", substring = true))[0].performScrollTo().performClick()
        waitFor("Open place")
        hold()
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED, orientation())
        screen.runOnUiThread { (ShadowDialog.getLatestDialog() as ComponentDialog).onBackPressedDispatcher.onBackPressed() }
        screen.waitForIdle()
        screen.onNode(close).assertDoesNotExist()
        screen.onNodeWithText("Open place").assertExists()
    }

    @Test
    fun `with a key, the weather comes to a new photo and stays with it`() {
        app.keys.save(AiService.OpenWeather.name, null, ApiKey.of("not-a-real-key-5678")!!)
        app.settings.change { copy(global = global.withWeather(map = false)) }
        open()
        app.http.otherwise = { url ->
            if ("openweathermap" in url) HttpAnswer(200, """{"weather":[{"id":802,"icon":"03d"}],"main":{"temp":11.6}}""") else HttpAnswer(404, "")
        }
        takePhoto()
        waitFor("Some clouds, 53 °F") // The phone of the test is American.
        screen.onNodeWithText("Weather data provided by OpenWeather").assertExists()
        assertEquals(1, app.http.requests.count { "openweathermap" in it })
        assertTrue("lat=43.32&lon=-1.98&" in app.http.requests.single { "openweathermap" in it })
        tap("Old mill")
        waitFor("Photo saved here")
        assertEquals(802 to "Old mill", photos().single().run { weather?.code to place?.article?.title })
        scenario.onActivity { ViewModelProvider(it)[PhotoViewModel::class.java].open(app.photos.all.value.single()) }
        waitFor("Open place")
        app.settings.change { copy(global = global.copy(degrees = Degrees.Celsius)) }
        waitFor("Some clouds, 12 °C")
        screen.onNodeWithText("Weather data provided by OpenWeather").performClick()
        assertEquals("https://openweathermap.org", shadowOf(app).nextStartedActivity.dataString)
    }

    @Test
    fun `without the weather, a photo is as before, and one from the phone never asks for it`() {
        app.keys.save(AiService.OpenWeather.name, null, ApiKey.of("not-a-real-key-5678")!!)
        app.settings.change { copy(global = global.withWeather(map = false)) }
        open()
        takePhoto()
        waitFor("What is this?")
        waitUntil("asked") { app.http.requests.any { "openweathermap" in it } }
        screen.onNodeWithText("Weather data provided by OpenWeather").assertDoesNotExist()
        val asked = app.http.requests.count { "openweathermap" in it }
        scenario.onActivity { ViewModelProvider(it)[PhotoViewModel::class.java].onChosen(listOf("content://phone/1".toUri())) }
        waitUntil("added") { photos().size == 2 }
        assertEquals(asked, app.http.requests.count { "openweathermap" in it })
    }

    @Test
    fun `the AI finds the place of a photo, and its card opens with the photo on it`() {
        open()
        takePhoto()
        waitFor("What is this?")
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
        waitFor("Or choose a place near you now")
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
        waitFor("I don't know this one")
        tap("Take another photo")
        waitFor("From your phone")
        screen.onNodeWithText("Take a photo").performClick()
        answer(Activity.RESULT_OK)
        waitFor("Ask the AI")
        // The first one showed nothing.
        assertEquals("content://media/2", photos().single().address)
        app.storyModel.answer("""{"number": 0}""")
        tap("Ask the AI")
        waitFor("I don't know this one")
        tap("Choose the place")
        waitFor("Old mill")
        tap("Old mill")
        waitFor("Photo saved here")
        assertEquals("Old mill", photos().single().place?.article?.title)
    }

    @Test
    fun `a place far from here without an article can be looked up elsewhere`() {
        open()
        chooseFromPhone()
        answer(Activity.RESULT_OK, Intent().setData("content://phone/5".toUri()))
        waitFor("No location in this photo")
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

    private fun ask(answer: String, first: String) {
        waitFor(first)
        screen.onNodeWithText(first).performClick()
        ask(answer)
    }

    private fun ask(answer: String) {
        waitFor("Ask the AI")
        app.storyModel.answer(answer)
        tap("Ask the AI")
    }

    @Test
    fun `a painting has a card with its article, its story and questions, and stays among the objects`() {
        open()
        app.http.otherwise = { url ->
            if ("The" in url || "pageids=77" in url) HttpAnswer(200, """{"query":{"pages":[{"pageid":77,"title":"The Kiss (Klimt)","fullurl":"https://x/77","extract":"The Kiss is a painting by Gustav Klimt. It is famous."}]}}""") else HttpAnswer(404, "")
        }
        takePhoto()
        ask("""{"kind": "object", "name": "The Kiss", "line": "Painting by Gustav Klimt, 1908", "maker": "Gustav Klimt", "famous": true, "why": "I see gold."}""")
        waitFor("Yes, tell me about it")
        screen.onNodeWithText("Painting by Gustav Klimt, 1908").assertExists()
        screen.onNodeWithText("I see gold.").assertExists()
        tap("Yes, tell me about it")
        waitFor("From Wikipedia")
        waitFor("The Kiss is a painting by Gustav Klimt. It is famous.")
        assertEquals("The Kiss", photos().single().thing?.name)
        app.storyModel.answer("Look at all this gold.")
        screen.onNodeWithText("Listen").performClick()
        waitUntil("story") { app.storyModel.prompts.size == 2 }
        assertTrue("The Kiss is a painting" in app.storyModel.prompts.last().material)
        waitFor("Look at all this gold.")
        // The way back leads to the map. From there, the story leads to the object again.
        back()
        waitForButton("Your places")
        screen.onNodeWithText("Old mill").assertExists()
        waitForButton("Your places").performClick()
        screen.onNodeWithText("Heard").performClick()
        screen.onNodeWithText("The Kiss (Klimt)").assertDoesNotExist()
        screen.onNodeWithText("Photos").performClick()
        waitFor("Objects")
        screen.onNodeWithText("The Kiss").assertExists()
        tiles("The Kiss")[0].performClick()
        waitFor("Read about it")
        screen.onNodeWithText("Read about it").performClick()
        waitFor("Ask")
        screen.onNodeWithText("Ask").performClick()
        waitFor("What was it made for?")
        back()
        scenario.recreate()
        waitFor("Painting by Gustav Klimt, 1908")
        back()
        waitFor("Something else")
        screen.onNodeWithText("Something else").performClick()
        waitFor("Or choose a place near you now")
        tap("Old mill")
        waitFor("Open place")
        assertNull(photos().single().thing)
    }

    @Test
    fun `a museum piece without an article is told from its sign`() {
        open()
        takePhoto()
        ask("""{"kind": "object", "name": "Ship's compass", "line": "Museum piece", "sign": "Ship's compass, brass", "named": true, "about": "It showed sailors the way.", "why": "I read it on the sign."}""")
        waitFor("Museum piece, named on its sign")
        screen.onNodeWithText("The AI can misread a sign, so compare it.").assertExists()
        tap("Yes, tell me about it")
        waitFor("It showed sailors the way.")
        screen.onNodeWithText("From the sign and the AI, not from Wikipedia. It can be wrong.").assertExists()
        // Nobody has paid for a story yet.
        assertEquals(1, app.storyModel.prompts.size)
        app.storyModel.answer("Its needle turns to the north.")
        screen.onNodeWithText("Listen").performClick()
        waitFor("Its needle turns to the north.")
        assertTrue("Ship's compass, brass" in app.storyModel.prompts.last().material)
        tap("Web search")
        val opened = generateSequence { shadowOf(app).nextStartedActivity }.first { it.dataString != null }
        assertTrue("Ship%27s%20compass%20Museum%20piece" in opened.dataString!!, opened.dataString)
    }

    @Test
    fun `an unknown object asks for its sign, or is kept without a name`() {
        open()
        takePhoto()
        ask("""{"kind": "object", "name": "Vase", "why": "I see a vase."}""")
        waitFor("No, something else")
        tap("No, something else")
        waitFor("I don't know this one")
        back()
        ask("""{"kind": "object", "name": "", "why": "I see a clay jug with one handle."}""")
        waitFor("I see a clay jug with one handle.")
        screen.onNodeWithText("Photo with the sign").assertExists()
        tap("Keep it without a name")
        waitFor("Kept in Photos")
        waitForButton("Your places").performClick()
        screen.onNodeWithText("Photos").performClick()
        waitFor("Objects")
        waitFor("No name yet")
        tiles("No name yet")[0].performClick()
        waitFor("Find out")
        screen.onNodeWithText("Read about it").assertDoesNotExist()
        screen.onNodeWithText("Find out").performClick()
        waitFor("Ask the AI")
        screen.onNodeWithText("Keep it without a place").assertDoesNotExist()
        // The user can name it, and the name stays when the AI still doesn't know it.
        back()
        nameIt("Give it a name", "Grandma's jug")
        ask("""{"kind": "object", "name": "", "why": "I see a jug."}""", "Find out")
        waitFor("I see a jug.")
        tap("Keep Grandma's jug")
        waitFor("Kept in Photos")
        assertEquals("Grandma's jug", photos().single().thing?.name)
    }

    private fun nameIt(pencil: String, name: String) {
        waitForButton(pencil).performClick()
        waitFor("Save")
        screen.onAllNodes(hasSetTextAction()).onLast().performTextReplacement(name)
        screen.onNodeWithText("Save").performScrollTo().performClick()
        waitFor(name)
    }

    @Test
    fun `without internet and without a key, a new photo gets a name from the user, and another one later`() {
        open(hasKey = false)
        app.http.otherwise = { throw IOException("no internet") }
        takePhoto()
        waitFor("What is this?")
        back()
        waitFor("Kept in Photos")
        waitForButton("Your places").performClick()
        screen.onNodeWithText("Photos").performClick()
        waitUntil("the photo") { tiles("No place yet").fetchSemanticsNodes().isNotEmpty() }
        tiles("No place yet")[0].performClick()
        waitFor("Find out")
        nameIt("Give it a name", "Bottle day")
        nameIt("Change the name", "Bottles")
        assertEquals("Bottles", photos().single().thing?.name)
        screen.onNodeWithText("Find out").assertExists()
        screen.onNodeWithText("Share postcard").assertExists()
    }

    @Test
    fun `photos taken close to each other stand together, with a map`() {
        app.photoFiles.gallery += listOf("content://phone/5", "content://phone/6")
        app.photos.add(listOf(NewPhoto("content://phone/5", 5_000, isOwn = false, Spot(43.3172, -1.9821)), NewPhoto("content://phone/6", 6_000, isOwn = false, Spot(43.3272, -1.9821))), null)
        openGallery()
        screen.onNodeWithText("Close together").performClick()
        waitFor("Photos taken close to each other stand together.")
        waitFor("4 photos, 0 m away")
        screen.onNodeWithText("1 photo, 1.1 km away").assertExists()
        screen.onNodeWithText("No location").assertExists()
        screen.onNodeWithText("A place without a name").assertExists()
        waitForButton("4 photos, Old mill").performClick()
        // The same groups can be shared. They are found in the background, so they can come after the title.
        tap("Select")
        waitFor("Select photos")
        waitFor("Old mill")
        back()
        waitFor("4 photos, 0 m away")
        screen.onNodeWithText("By place").performClick()
        waitFor("3 photos")
    }

    /** A photo of the phone, taken in another town. */
    private fun chooseFromElsewhere() {
        app.photoFiles.spots["content://phone/5"] = Spot(40.4200, -3.7000)
        chooseFromPhone()
        val asked = answer(Activity.RESULT_OK, Intent().setData("content://phone/5".toUri()))
        assertTrue(asked.getBooleanExtra("android.provider.extra.REQUEST_LOCATION_METADATA_ACCESS", false))
        waitFor("The photo knows where you stood.")
    }

    @Test
    fun `a photo that knows where it was taken shows the sights there, for free`() {
        open()
        app.http.otherwise = { url ->
            if ("40.42" in url) HttpAnswer(200, """{"query":{"pages":[{"pageid":20,"title":"Far tower","fullurl":"https://x/20","coordinates":[{"lat":40.4209,"lon":-3.7000}]}]}}""") else HttpAnswer(404, "")
        }
        chooseFromElsewhere()
        waitFor("Closest to the photo")
        waitFor("100 m from where you stood")
        // What is around the user now has nothing to do with it.
        screen.onNodeWithText("Old mill").assertDoesNotExist()
        app.storyModel.answer("""{"number": 1, "why": "A tower."}""")
        screen.onNodeWithText("Not sure? Ask the AI").assertIsDisplayed().performClick()
        waitFor("This looks like")
        waitFor("100 m from where you stood")
        val prompt = app.storyModel.prompts.single()
        assertTrue("1. Far tower" in prompt.material && "Old mill" !in prompt.material && "40.4" !in prompt.rules + prompt.material + prompt.task)
        tap("No, another place")
        waitFor("Far tower")
        tap("Far tower")
        waitFor("Photo saved here")
        assertEquals("Far tower", photos().single().place?.article?.title)
        assertEquals(Spot(40.4200, -3.7000), photos().single().spot)
    }

    @Test
    fun `without sights around the photo or without Wikipedia, the AI can still help`() {
        open()
        app.http.otherwise = { if ("40.42" in it) null else HttpAnswer(404, "") }
        chooseFromElsewhere()
        waitFor("Wikipedia doesn't answer now. WikAiWalk tries it again by itself.")
        screen.onNodeWithText("Not sure? Ask the AI").assertIsDisplayed()
        app.http.otherwise = { HttpAnswer(200, """{"query":{"pages":[]}}""") }
        waitFor("Wikipedia knows no sights around there.")
        screen.onNodeWithText("Not sure? Ask the AI").assertIsDisplayed()
        tap("Keep it without a place")
        waitFor("Kept in Photos")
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
        waitFor("With a key, Claude can tell you what this is.")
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
        screen.onNodeWithText("No photos yet. Tap the camera on the map, or hold it to choose a photo from your phone.").assertIsDisplayed()
        // Nobody has to know that the button can be held.
        screen.onNodeWithText("Add a photo").performClick()
        waitFor("From your phone")
        back()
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
        screen.onNode(hasText("1 of 3", substring = true)).assertExists()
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
        waitUntil("1 of 2") { screen.onAllNodes(hasText("1 of 2", substring = true)).fetchSemanticsNodes().isNotEmpty() }
        screen.onNodeWithContentDescription("Next photo").performClick()
        waitUntil("2 of 2") { screen.onAllNodes(hasText("2 of 2", substring = true)).fetchSemanticsNodes().isNotEmpty() }
        scenario.recreate()
        waitUntil("2 of 2") { screen.onAllNodes(hasText("2 of 2", substring = true)).fetchSemanticsNodes().isNotEmpty() }
        repeat(2) {
            waitFor("Remove")
            screen.onNodeWithText("Remove").performClick()
            waitFor("Remove photo")
            screen.onNodeWithText("Your phone doesn't let WikAiWalk delete this photo. You can delete it in the gallery of your phone.").assertIsDisplayed()
            screen.onNodeWithText("Delete it from the phone too").assertDoesNotExist()
            screen.onNodeWithText("Remove photo").performClick()
            waitUntil("removed") { photos().size == 1 - it }
        }
        // Back in the same list, in the same tab.
        waitFor("No photos yet. Tap the camera on the map, or hold it to choose a photo from your phone.")
        screen.onNodeWithText("Photos").assertIsSelected()
        assertEquals(2, app.photoFiles.gallery.size)
    }

    /** Three of the mill and one without a place, in the list. */
    private fun openGallery() {
        app.photoFiles.gallery += (1..4).map { "content://phone/$it" }
        val mill = YourPlace(Article(9, "en", "Old mill", 43.3172, -1.9821, "https://x/9", 1))
        app.photos.add((1..3).map { NewPhoto("content://phone/$it", it * 1_000L, isOwn = false) }, mill)
        app.photos.add(listOf(NewPhoto("content://phone/4", 4_000, isOwn = false)), null)
        open()
        waitForButton("Your places").performClick()
        screen.onNodeWithText("Photos").performClick()
        waitFor("3 photos")
    }

    @Test
    fun `after removing a photo, the next one shows and none is left out`() {
        openGallery()
        val (_, second) = photos().filter { it.place != null }.sortedByDescending { it.takenAtMillis }
        screen.onAllNodes(hasContentDescription("Old mill, ", substring = true))[0].performClick()
        waitUntil("1 of 3") { screen.onAllNodes(hasText("1 of 3", substring = true)).fetchSemanticsNodes().isNotEmpty() }
        screen.onNodeWithText("Remove").performClick()
        waitFor("Remove photo")
        screen.onNodeWithText("Remove photo").performClick()
        waitUntil("1 of 2") { screen.onAllNodes(hasText("1 of 2", substring = true)).fetchSemanticsNodes().isNotEmpty() }
        repeat(20) { screen.waitForIdle() }
        scenario.onActivity { assertEquals(second.id, ViewModelProvider(it, PhotoViewModel.Factory)[PhotoViewModel::class.java].page?.id) }
    }

    @Test
    fun `a photo gets another day and time from the user, stays open, and moves in the list`() {
        openGallery()
        val zone = ZoneId.systemDefault()

        val (newest, _, oldest) = photos().filter { it.place != null }.sortedByDescending { it.takenAtMillis }
        tiles("Old mill")[2].performClick()
        waitForText("3 of 3")
        waitForButton("Change the date").performClick()
        waitFor("When was it taken?")
        screen.onNodeWithText("Day").performClick()
        waitFor("Cancel")
        // The calendar is open at the month of the photo.
        screen.onNode(hasText("January 20, 1970", substring = true) and hasClickAction()).performClick()
        screen.onNodeWithText("OK").performClick()
        waitFor("Jan 20, 1970")
        screen.onNodeWithText("Time").performClick()
        waitFor("Cancel")
        screen.onNodeWithText("Cancel").performClick()
        tap("Save")
        waitForText("1 of 3")
        repeat(20) { screen.waitForIdle() }
        val changed = photos().first { it.id == oldest.id }
        assertEquals(LocalDate.of(1970, 1, 20), Instant.ofEpochMilli(changed.takenAtMillis).atZone(zone).toLocalDate())
        assertEquals(Instant.ofEpochMilli(oldest.takenAtMillis).atZone(zone).toLocalTime(), Instant.ofEpochMilli(changed.takenAtMillis).atZone(zone).toLocalTime())
        scenario.onActivity { assertEquals(oldest.id, ViewModelProvider(it, PhotoViewModel.Factory)[PhotoViewModel::class.java].page?.id) }
        assertTrue(changed.takenAtMillis > newest.takenAtMillis && !changed.isUndated)
    }

    private fun waitForText(part: String) = waitUntil(part) { screen.onAllNodes(hasText(part, substring = true)).fetchSemanticsNodes().isNotEmpty() }

    @Test
    fun `a photo without a date says so, and one from the camera with its position can't get another`() {
        val mill = YourPlace(Article(9, "en", "Old mill", 43.3172, -1.9821, "https://x/9", 1))
        app.photoFiles.gallery += listOf("content://phone/1", "content://phone/2")
        app.photos.add(listOf(NewPhoto("content://phone/1", 2_000, isOwn = false, isUndated = true), NewPhoto("content://phone/2", 1_000, isOwn = true, takenAt = Spot(43.3, -1.9))), mill)
        open()
        waitForButton("Your places").performClick()
        screen.onNodeWithText("Photos").performClick()
        waitUntil("the photos") { tiles("Old mill").fetchSemanticsNodes().size == 2 }
        tiles("Old mill")[0].performClick()
        waitFor("No date yet")
        waitForButton("Change the date").assertExists()
        screen.onNodeWithContentDescription("Next photo").performClick()
        waitForText("2 of 2")
        screen.onNodeWithContentDescription("Change the date").assertDoesNotExist()
    }

    /** What the share menu of the phone got. */
    private fun shared(): Intent {
        lateinit var menu: Intent
        waitUntil("share menu") {
            screen.waitForIdle()
            shadowOf(app).nextStartedActivity?.let { menu = it } != null
        }
        assertEquals(Intent.ACTION_CHOOSER, menu.action)
        return IntentCompat.getParcelableExtra(menu, Intent.EXTRA_INTENT, Intent::class.java)!!
    }

    private fun tiles(place: String) = screen.onAllNodes(hasContentDescription("$place, ", substring = true))

    @Test
    fun `one photo can be shared from its page`() {
        openGallery()
        tiles("Old mill")[1].performClick()
        waitFor("Share")
        screen.onNodeWithText("Share").performClick()
        val sent = shared()
        assertEquals(Intent.ACTION_SEND, sent.action)
        assertEquals("image/jpeg", sent.type)
        assertTrue(sent.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
        // Never the photo itself.
        assertEquals("content://app/1".toUri(), IntentCompat.getParcelableExtra(sent, Intent.EXTRA_STREAM, Uri::class.java))
        assertEquals(listOf("content://phone/2"), app.photoFiles.copies)
        // The photo is still open.
        screen.onNodeWithText("Open place").assertExists()
        app.photoFiles.gallery.clear()
        screen.onNodeWithText("Share").performClick()
        waitFor("There is nothing to share")
        assertNull(shadowOf(app).nextStartedActivity)
    }

    @Test
    fun `several photos can be ticked and shared, also of several places`() {
        openGallery()
        screen.onNodeWithText("Select").performClick()
        waitFor("Select photos")
        screen.onNodeWithText("Share").assertIsNotEnabled()
        screen.onAllNodes(hasText("Select all"))[0].performClick()
        waitFor("Share 3 photos")
        tiles("Old mill")[0].assertIsOn().performClick()
        waitFor("Share 2 photos")
        screen.onAllNodes(hasText("Select all")).assertCountEquals(2)
        scenario.recreate()
        waitFor("Share 2 photos")
        tiles("No place yet")[0].assertIsOff().performScrollTo().performClick()
        waitFor("Share 3 photos")
        // One was deleted outside of the app.
        app.photoFiles.gallery -= "content://phone/1"
        screen.onNodeWithText("Share 3 photos").performClick()
        val sent = shared()
        assertEquals(Intent.ACTION_SEND_MULTIPLE, sent.action)
        assertEquals(2, IntentCompat.getParcelableArrayListExtra(sent, Intent.EXTRA_STREAM, Uri::class.java)!!.size)
        assertEquals(2, sent.clipData!!.itemCount)
        assertEquals(setOf("content://phone/2", "content://phone/4"), app.photoFiles.copies.toSet())
        waitFor("Some photos couldn't be shared")
        // Back in the same tab.
        screen.onNodeWithText("Photos").assertIsSelected()
    }

    @Test
    fun `several photos can be removed, only from the app`() {
        openGallery()
        screen.onNodeWithText("Select").performClick()
        waitFor("Select photos")
        // It stands there already, so that nothing moves with the first tick.
        screen.onNodeWithContentDescription("Remove").assertIsNotEnabled().performClick()
        screen.onAllNodes(hasText("Select all"))[0].performClick()
        waitForButton("Remove 3 photos").performClick()
        waitFor("Remove 3 photos?")
        // Android can't ask about any of them.
        screen.onNodeWithText("Delete them from the phone too").assertDoesNotExist()
        // Behind the question is the list with its own cross.
        screen.onAllNodes(hasContentDescription("Close")).onLast().performClick()
        waitUntil("question closed") { screen.onAllNodes(hasText("Remove 3 photos?")).fetchSemanticsNodes().isEmpty() }
        assertEquals(4, photos().size)
        waitForButton("Remove 3 photos").performClick()
        waitFor("Remove 3 photos")
        screen.onNodeWithText("Remove 3 photos").performClick()
        waitFor("Removed")
        assertEquals("content://phone/4", photos().single().address)
        assertEquals(4, app.photoFiles.gallery.size)
        // Back in the same tab.
        waitFor("Select")
        screen.onNodeWithText("Photos").assertIsSelected()
    }

    @Test
    fun `several photos can be deleted from the phone too, and one that the phone keeps stays ticked`() {
        app.photoFiles.gallery += listOf("content://own/1", "content://own/2")
        app.photoFiles.undeletable += "content://own/2"
        app.photos.add((1..2).map { NewPhoto("content://own/$it", it * 1_000L, isOwn = true) }, null)
        openGallery()
        screen.onNodeWithText("Select").performClick()
        waitFor("Select photos")
        screen.onAllNodes(hasText("Select all"))[1].performScrollTo().performClick()
        waitForButton("Remove 3 photos").performClick()
        waitFor("Delete them from the phone too")
        screen.onNodeWithText("2 of 3. They can't be brought back.").assertIsDisplayed()
        screen.onNodeWithText("Delete them from the phone too").performClick()
        screen.onNodeWithText("Remove 3 photos").performClick()
        waitFor("Some photos are still there")
        screen.onNodeWithText("OK").performClick()
        // The one from the phone has left only the app.
        assertEquals((1..4).map { "content://phone/$it" }.toSet() + "content://own/2", app.photoFiles.gallery)
        assertEquals(setOf("content://phone/1", "content://phone/2", "content://phone/3", "content://own/2"), photos().map { it.address }.toSet())
        waitFor("Share 1 photo")
        app.photoFiles.undeletable.clear()
        waitForButton("Remove 1 photo").performClick()
        waitFor("Delete it from the phone too")
        screen.onNodeWithText("Delete it from the phone too").performClick()
        screen.onNodeWithText("Delete photo").performClick()
        waitFor("Deleted")
        assertEquals(3, photos().size)
        assertTrue("content://own/2" !in app.photoFiles.gallery)
    }

    /** As Android's photo picker gives them. */
    private fun picked(number: Int) = "content://media/picker/0/com.android.providers.media.photopicker/media/$number"

    /** The last one that the app has shown. */
    private var question: Any? = null

    /** To Android's question, which only then deletes them. The phone of the test can't show it. */
    private fun answerDeletion(isYes: Boolean, meanwhile: () -> Unit = {}) {
        waitUntil("Android's question") {
            // Otherwise the screen of the test doesn't move.
            screen.waitForIdle()
            var next: Any? = null
            scenario.onActivity { next = shadowOf(it).lastIntentSenderRequest }
            (next != null && next !== question).also { if (it) question = next }
        }
        meanwhile()
        if (isYes) app.photoFiles.gallery -= app.photoFiles.asked.last().toSet()
        scenario.onActivity { ViewModelProvider(it)[PhotoViewModel::class.java].onDeleteAnswer(isYes) }
        app.photoFiles.asked.clear()
    }

    @Test
    fun `a photo from the phone is deleted there too, once Android has asked`() {
        app.photoFiles.gallery += listOf(picked(1), picked(2))
        app.photos.add((1..2).map { NewPhoto(picked(it), it * 1_000L, isOwn = false) }, null)
        open()
        waitForButton("Your places").performClick()
        screen.onNodeWithText("Photos").performClick()
        waitFor("2 photos")
        screen.onAllNodes(hasContentDescription("No place yet, ", substring = true))[0].performClick()
        fun wish() {
            waitFor("Remove")
            screen.onNodeWithText("Remove").performClick()
            waitFor("Delete it from the phone too")
            // Never without a clear wish.
            screen.onNodeWithText("Remove photo").assertExists()
            screen.onNodeWithText("Delete it from the phone too").performClick()
            screen.onNodeWithText("Delete photo").performClick()
        }
        app.photoFiles.canAsk = false
        wish()
        waitFor("The photo is still there")
        screen.onNodeWithText("OK").performClick()
        app.photoFiles.canAsk = true
        wish()
        answerDeletion(isYes = false)
        waitFor("Nothing was removed")
        assertEquals(2, photos().size)
        wish()
        answerDeletion(isYes = true) {
            assertEquals(listOf(picked(2)), app.photoFiles.asked.single())
            // Turned while Android asks.
            scenario.recreate()
            assertEquals(2, photos().size)
        }
        waitFor("Deleted")
        assertEquals(picked(1), photos().single().address)
        // It can't be opened, but may still be there. So Android asks about this one too.
        app.photoFiles.gallery.clear()
        wish()
        answerDeletion(isYes = true) { assertEquals(listOf(picked(1)), app.photoFiles.asked.single()) }
        waitUntil("removed") { photos().isEmpty() }
    }

    @Test
    fun `of several photos, Android asks only about those of other apps, and a no keeps all of them`() {
        app.photoFiles.gallery += listOf("content://own/1", picked(1), picked(2))
        app.photos.add(listOf(NewPhoto("content://own/1", 1, isOwn = true), NewPhoto(picked(1), 2, isOwn = false), NewPhoto(picked(2), 3, isOwn = false)), null)
        openGallery()
        screen.onNodeWithText("Select").performClick()
        waitFor("Select photos")
        screen.onAllNodes(hasText("Select all"))[1].performScrollTo().performClick()
        fun wish() {
            waitForButton("Remove 4 photos").performClick()
            waitFor("Delete them from the phone too")
            screen.onNodeWithText("3 of 4. They can't be brought back.").assertIsDisplayed()
            screen.onNodeWithText("Delete them from the phone too").performClick()
            screen.onNodeWithText("Remove 4 photos").performClick()
            waitUntil("Android's question") { app.photoFiles.asked.isNotEmpty() }
            assertEquals(setOf(picked(1), picked(2)), app.photoFiles.asked.single().toSet())
        }
        wish()
        answerDeletion(isYes = false)
        waitFor("Nothing was removed")
        assertEquals(7, photos().size)
        assertEquals(7, app.photoFiles.gallery.size)
        wish()
        answerDeletion(isYes = true)
        waitFor("Deleted")
        assertEquals((1..3).map { "content://phone/$it" }.toSet(), photos().map { it.address }.toSet())
        assertEquals((1..4).map { "content://phone/$it" }.toSet(), app.photoFiles.gallery)
    }

    /** Wikipedia says this about the mill. */
    private fun describeMill() {
        app.http.otherwise = { url -> if ("exintro" in url) HttpAnswer(200, """{"query":{"pages":[{"pageid":9,"extract":"It ground corn for the town."}]}}""") else HttpAnswer(404, "") }
    }

    /** Several photos of the mill and one without a place. The second one of the mill is ticked first. */
    private fun tickMillAndMore() {
        openGallery()
        describeMill()
        tiles("Old mill")[1].performTouchInput { longClick() }
        waitFor("Share 1 photo")
        screen.onAllNodes(hasText("Select all"))[0].performClick()
        tiles("No place yet")[0].performScrollTo().performClick()
        waitFor("Share 4 photos")
    }

    private fun textIn(sent: Intent) = sent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString()

    @Test
    fun `a single photo goes out as its postcard, with the links`() {
        openGallery()
        describeMill()
        app.photos.giveWeather("content://phone/2", Weather(code = 800, celsius = 19.2))
        tiles("Old mill")[1].performTouchInput { longClick() }
        waitFor("Share postcard")
        screen.onNodeWithText("Share postcard").performClick()
        waitFor("1 postcard")
        waitFor("With two links to tap")
        screen.onAllNodes(hasText("Share")).onLast().performScrollTo().performClick()
        val sent = shared()
        assertEquals(Intent.ACTION_SEND, sent.action)
        assertEquals("content://app/postcard-1".toUri(), IntentCompat.getParcelableExtra(sent, Intent.EXTRA_STREAM, Uri::class.java))
        val text = textIn(sent)!!
        assertTrue("On the map: https://www.google.com/maps/" in text)
        assertTrue("https://github.com/denisimmoos/WikAiWalk/blob/development/README.md" in text)
        assertTrue(app.photoFiles.copies.isEmpty())
        val (photo, below) = app.photoFiles.postcards.single()
        assertEquals("content://phone/2", photo)
        assertEquals(PostcardText("Old mill, United States", "It ground corn for the town.", TextSource.Wikipedia, moment = Moment(app.photos.all.value.first { it.address == "content://phone/2" }.takenAtMillis, Weather(code = 800, celsius = 19.2))), below)
        waitFor("Select")
    }

    @Test
    fun `an open photo can go out as its postcard, and stays open`() {
        openGallery()
        describeMill()
        tiles("Old mill")[1].performClick()
        waitFor("Share postcard")
        screen.onNodeWithText("Share postcard").performClick()
        waitFor("1 postcard")
        waitFor("With two links to tap")
        screen.onAllNodes(hasText("Share")).onLast().performScrollTo().performClick()
        val sent = shared()
        assertEquals(Intent.ACTION_SEND, sent.action)
        assertTrue("On the map: " in textIn(sent)!!)
        assertEquals("content://phone/2", app.photoFiles.postcards.single().first)
        screen.onNodeWithText("Open place").assertExists()
    }

    @Test
    fun `an open photo without a place offers no postcard`() {
        openGallery()
        tiles("No place yet")[0].performScrollTo().performClick()
        waitForButton("Close")
        waitFor("Remove")
        screen.onNodeWithText("Share postcard").assertDoesNotExist()
    }

    @Test
    fun `several photos go out with one postcard for each place, from the first one ticked, and without a text`() {
        tickMillAndMore()
        screen.onNodeWithText("Share postcard").performClick()
        waitFor("5 pictures in all")
        assertTrue(app.photoFiles.copies.isEmpty())
        assertEquals("content://phone/2", app.photoFiles.postcards.single().first)
        screen.onAllNodes(hasText("Share")).onLast().performScrollTo().performClick()
        val sent = shared()
        assertEquals(Intent.ACTION_SEND_MULTIPLE, sent.action)
        val pictures = IntentCompat.getParcelableArrayListExtra(sent, Intent.EXTRA_STREAM, Uri::class.java)!!
        assertEquals(5, pictures.size)
        assertEquals("content://app/postcard-1".toUri(), pictures.last())
        assertEquals(4, app.photoFiles.copies.size)
        assertNull(textIn(sent))
    }

    @Test
    fun `without internet and with the first photo gone, there is still a postcard`() {
        tickMillAndMore()
        app.http.otherwise = { HttpAnswer(404, "") }
        app.photoFiles.gallery -= "content://phone/2"
        screen.onNodeWithText("Share postcard").performClick()
        waitFor("5 pictures in all")
        val (photo, below) = app.photoFiles.postcards.single()
        assertTrue(photo != "content://phone/2")
        assertEquals(PostcardText("Old mill, United States", moment = Moment(app.photos.all.value.first { it.address == photo }.takenAtMillis)), below)
        screen.onAllNodes(hasText("Share")).onLast().performScrollTo().performClick()
        assertEquals(4, IntentCompat.getParcelableArrayListExtra(shared(), Intent.EXTRA_STREAM, Uri::class.java)!!.size)
        waitFor("Some photos couldn't be shared")
    }

    @Test
    fun `no space for a postcard says so, and closing the page keeps the ticks`() {
        tickMillAndMore()
        app.photoFiles.hasSpaceForPostcards = false
        screen.onNodeWithText("Share postcard").performClick()
        waitFor("There is no postcard")
        screen.onNodeWithText("OK").performClick()
        app.photoFiles.hasSpaceForPostcards = true
        screen.onNodeWithText("Share postcard").performClick()
        waitFor("1 postcard")
        screen.onAllNodes(hasContentDescription("Close")).onLast().performClick()
        waitFor("Share 4 photos")
        assertNull(shadowOf(app).nextStartedActivity)
        // The photos can still go out without one.
        screen.onNodeWithText("Share 4 photos").performClick()
        assertNull(textIn(shared()))
    }

    @Test
    fun `a photo without a place has no postcard, and a line says why`() {
        openGallery()
        tiles("No place yet")[0].performScrollTo().performTouchInput { longClick() }
        waitFor("Share postcard")
        screen.onNodeWithText("Share postcard").assertIsNotEnabled()
        screen.onNodeWithText("A postcard needs a photo with a place", substring = true).assertExists()
    }

    @Test
    fun `holding a photo selects it, and back ends that`() {
        openGallery()
        tiles("Old mill")[2].performTouchInput { longClick() }
        waitFor("Share 1 photo")
        tiles("Old mill")[2].assertIsOn()
        back()
        waitFor("Select")
        screen.onNodeWithText("Photos").assertIsSelected()
        assertTrue(app.photoFiles.copies.isEmpty())
    }

    @Test
    fun `a photo that is gone says so, and a cancelled camera changes nothing`() {
        open()
        waitForButton("Take a photo").performClick()
        // The second of two quick taps.
        screen.onNodeWithContentDescription("Take a photo").performClick()
        scenario.onActivity {
            val cameras = generateSequence { shadowOf(it).nextStartedActivityForResult }.map { asked -> asked.intent }.filter { asked -> asked.action == MediaStore.ACTION_IMAGE_CAPTURE }.toList()
            shadowOf(it).receiveResult(cameras.single(), Activity.RESULT_CANCELED, null)
        }
        screen.waitForIdle()
        assertTrue(photos().isEmpty())
        takePhoto()
        waitFor("What is this?")
        tap("Keep it without a place")
        waitFor("Kept in Photos")
        app.photoFiles.gallery.clear()
        waitForButton("Your places").performClick()
        screen.onNodeWithText("Photos").performClick()
        waitFor("No place yet")
        screen.onAllNodes(hasContentDescription("No place yet, ", substring = true))[0].performClick()
        waitFor("Find out")
        waitFor("This photo is no longer on your phone.")
        screen.onNodeWithText("Find out").performClick()
        waitFor("What is this?")
        waitFor("This photo is no longer on your phone.")
        screen.onNodeWithText("Ask the AI").assertDoesNotExist()
    }

    @Test
    fun `a phone without a camera or without room says so`() {
        open()
        shadowOf(app).checkActivities(true)
        waitForButton("Take a photo").performClick()
        waitFor("Your phone has no app for this, or doesn't let WikAiWalk open it. On the map, tap the camera to take a photo, or hold it to choose one from your phone.")
        screen.onNodeWithText("OK").performClick()
        shadowOf(app).checkActivities(false)
        app.photoFiles.isFull = true
        waitForButton("Take a photo").performClick()
        waitFor("There is no photo")
        screen.onNodeWithText("OK").performClick()
        screen.onAllNodes(hasText("There is no photo")).assertCountEquals(0)
        assertTrue(photos().isEmpty())
    }
}
