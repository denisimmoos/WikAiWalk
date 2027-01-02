package app.wikaiwalk

import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsEnabled
import android.speech.RecognizerIntent
import android.app.Activity
import android.Manifest.permission.ACCESS_COARSE_LOCATION
import android.Manifest.permission.ACCESS_FINE_LOCATION
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.ResolveInfo
import android.location.Location
import android.location.LocationManager
import android.graphics.Bitmap
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentDialog
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ComposeTimeoutException
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.click
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasStateDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performCustomAccessibilityActionWithLabel
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pinch
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.core.app.ApplicationProvider
import app.wikaiwalk.core.ai.AiService
import app.wikaiwalk.core.ai.ApiKey
import app.wikaiwalk.core.legal.Report
import app.wikaiwalk.core.legal.ReportReason
import app.wikaiwalk.core.map.Download
import app.wikaiwalk.core.map.FakeFileSource
import app.wikaiwalk.core.map.LanguageMap
import app.wikaiwalk.core.map.NamedSpot
import app.wikaiwalk.core.map.Point
import app.wikaiwalk.core.map.WebFiles
import app.wikaiwalk.core.places.YourPlaces
import app.wikaiwalk.core.settings.GlobalSettings
import app.wikaiwalk.core.usage.AlertKind
import app.wikaiwalk.core.voice.AnswerPhase
import app.wikaiwalk.core.voice.AskWaits
import app.wikaiwalk.core.voice.TopicPhase
import app.wikaiwalk.core.voice.Quiet
import app.wikaiwalk.core.voice.StoryState
import app.wikaiwalk.core.walk.Vibration
import app.wikaiwalk.core.wiki.Countries
import app.wikaiwalk.core.wiki.FakeHttpClient
import app.wikaiwalk.core.wiki.HttpAnswer
import app.wikaiwalk.map.MapCredits
import app.wikaiwalk.map.MapViewModel
import app.wikaiwalk.voice.SilentVoice
import app.wikaiwalk.voice.StoryService
import app.wikaiwalk.walk.WalkService
import java.time.Duration
import kotlin.math.abs
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.CompletableDeferred
import java.io.ByteArrayOutputStream
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog

/** Opens the real app on the oldest and the newest supported Android version. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [31, 37], application = TestApplication::class)
class MainActivityTest {
    @get:Rule
    val screen = createEmptyComposeRule()

    private val app: TestApplication = ApplicationProvider.getApplicationContext()
    private val locationManager = app.getSystemService(Context.LOCATION_SERVICE) as LocationManager
    private var scenario: ActivityScenario<MainActivity>? = null

    private fun open(vararg granted: String) {
        shadowOf(app).grantPermissions(*granted)
        scenario = ActivityScenario.launch(MainActivity::class.java)
    }

    private fun switchLocation(on: Boolean) {
        shadowOf(locationManager).setLocationEnabled(on)
        shadowOf(locationManager).setProviderEnabled(LocationManager.FUSED_PROVIDER, on)
    }

    private fun simulatePosition(east: Double = 0.0) {
        shadowOf(locationManager).simulateLocation(
            Location(LocationManager.FUSED_PROVIDER).apply {
                latitude = 43.3172
                longitude = -1.9821 + east
                accuracy = 7.2f
                time = System.currentTimeMillis()
                elapsedRealtimeNanos = SystemClock.elapsedRealtimeNanos()
            },
        )
    }

    private fun waitFor(text: String) {
        try {
            screen.waitUntil(15_000) {
                // The player only works while the simulated clock runs.
                shadowOf(app.mainLooper).idleFor(Duration.ofMillis(10))
                screen.onAllNodes(hasText(text, substring = text.startsWith("in "))).fetchSemanticsNodes().isNotEmpty()
            }
        } catch (e: ComposeTimeoutException) {
            // What is there instead says more than the time.
            val texts = screen.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Text)).fetchSemanticsNodes()
                .map { it.config[SemanticsProperties.Text].joinToString() }
            throw AssertionError("No \"$text\", but $texts. The story is ${app.storyTeller.state.value}", e)
        }
    }

    /** A finger on the screen, as the phone reports it. */
    private fun touch(action: Int) {
        scenario!!.onActivity { it.dispatchTouchEvent(MotionEvent.obtain(0, 0, action, 1f, 1f, 0)) }
        screen.waitForIdle()
    }

    private fun keyboard(isOpen: Boolean) {
        scenario!!.onActivity {
            val insets = WindowInsetsCompat.Builder().setInsets(WindowInsetsCompat.Type.ime(), Insets.of(0, 0, 0, if (isOpen) 600 else 0)).build()
            ViewCompat.dispatchApplyWindowInsets(it.findViewById(android.R.id.content), insets)
        }
        screen.waitForIdle()
    }

    private fun waitForTopic(phase: TopicPhase) = screen.waitUntil(15_000) {
        shadowOf(app.mainLooper).idleFor(Duration.ofMillis(10))
        app.questions.state.value.topicPhase == phase
    }

    /** The answer is over, and the story waits until it is read. */
    private fun waitForReading() = screen.waitUntil(15_000) {
        shadowOf(app.mainLooper).idleFor(Duration.ofMillis(10))
        app.questions.quiet.value == Quiet.Answered
    }

    private fun waitForStory(title: String, isPaused: Boolean = false) = screen.waitUntil(15_000) {
        shadowOf(app.mainLooper).idleFor(Duration.ofMillis(10))
        val state = app.storyTeller.state.value
        (if (isPaused) state as? StoryState.Paused else state as? StoryState.Speaking)?.article?.title == title
    }

    @After
    fun close() {
        scenario?.close()
    }

    @Test
    fun `app opens, explains why it needs the location, and shows its version in the settings`() {
        open()
        screen.onNodeWithText("WikAiWalk needs your location").assertIsDisplayed()
        screen.onNodeWithText("Continue").performClick()
        screen.onNodeWithContentDescription("Global settings").performClick()
        screen.onNodeWithText("WikAiWalk · Version ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})").assertExists()
    }

    @Test
    fun `the logo opens the app, once, and a tap skips it`() {
        val logo = "WikAiWalk. Your travel guide, al gusto"
        app.showsOpening = true
        screen.mainClock.autoAdvance = false
        open()
        screen.onNodeWithContentDescription(logo).assertExists()
        screen.onNodeWithContentDescription(logo).performClick()
        screen.mainClock.autoAdvance = true
        screen.waitForIdle()
        screen.onNodeWithContentDescription(logo).assertDoesNotExist()
        scenario!!.recreate()
        screen.onNodeWithContentDescription(logo).assertDoesNotExist()
    }

    @Test
    fun `approximate location is explained`() {
        open(ACCESS_COARSE_LOCATION)
        waitFor("Your location is too rough")
    }

    @Test
    fun `places around the position are listed, the nearest first and the town last`() {
        app.http.add(FakeHttpClient.saved("san-sebastian-en"))
        switchLocation(on = true)
        open(ACCESS_FINE_LOCATION, ACCESS_COARSE_LOCATION)
        waitFor("Looking for your position…")
        simulatePosition()
        waitFor("Beach of La Concha")
        val places = listOf("San Sebastián Cathedral", "María Cristina Bridge", "Beach of La Concha", "San Sebastián")
            .map { screen.onNodeWithText(it).fetchSemanticsNode().positionInRoot.y }
        assertEquals(places.sorted(), places)
        waitFor("77 m, south-east")
        // Only small images, and only of the places on the screen.
        screen.waitUntil(15_000) {
            shadowOf(app.mainLooper).idle()
            "250px" in images()
        }
        assertTrue("960px" !in images() && "Atotxa" !in images(), images())
        screen.onAllNodes(hasText("Start tour")).assertCountEquals(0)
    }

    private fun images() = app.files.requests.map { it.first }.filter { "openstreetmap" !in it }.joinToString("\n")

    @Test
    fun `places in the language of the country name it`() {
        app.country.code = "AT"
        app.http.add(FakeHttpClient.saved("ocean-en"))
        app.http.add(FakeHttpClient.saved("hallstatt-de"))
        switchLocation(on = true)
        open(ACCESS_FINE_LOCATION, ACCESS_COARSE_LOCATION)
        waitFor("Looking for your position…")
        simulatePosition()
        waitFor("in German")
    }

    @Test
    fun `a tap on a place in the list shows it, and Listen reads its article aloud`() {
        app.phoneVoice.millisPerPart = SilentVoice.LONG
        app.http.add(FakeHttpClient.saved("giverny-en"))
        app.http.add(FakeHttpClient.saved("text-kursaal-en"))
        switchLocation(on = true)
        open(ACCESS_FINE_LOCATION, ACCESS_COARSE_LOCATION)
        waitFor("Looking for your position…")
        simulatePosition()
        waitFor("Giverny")
        listenTo("Giverny")
        waitForStory("Giverny")
        assertEquals(listOf(WalkService::class.java.name, StoryService::class.java.name), generateSequence { shadowOf(app).nextStartedService }.map { it.component?.className }.toList())
        screen.onNodeWithText("Pause").performClick()
        waitForStory("Giverny", isPaused = true)
        app.storyTeller.stop()
    }

    /** The same place as in the position, so its symbol is in the middle of the map. */
    private fun openMap(
        millisPerPart: Int = SilentVoice.LONG,
        page: String = """{"pageid":9,"title":"Old mill","fullurl":"https://x/9","coordinates":[{"lat":43.3172,"lon":-1.9821}]}""",
    ) {
        app.phoneVoice.millisPerPart = millisPerPart
        app.http.add(HttpAnswer(200, """{"query":{"pages":[$page]}}"""))
        switchLocation(on = true)
        open(ACCESS_FINE_LOCATION, ACCESS_COARSE_LOCATION)
        waitFor("Looking for your position…")
        simulatePosition()
        waitFor("Old mill")
        waitForMap()
    }

    /** From the list: the first tap shows the place, and only "Listen" speaks. */
    private fun listenTo(title: String) {
        app.http.addFirst(HttpAnswer(404, ""))
        screen.onNodeWithText(title).performScrollTo().performClick()
        waitFor("There is no introduction right now. You can still listen.")
        assertEquals(emptyList(), app.phoneVoice.spoken)
        screen.onNodeWithText("Listen").performClick()
    }

    private fun waitForMap(places: Int = 1) = screen.waitUntil(15_000) {
        shadowOf(app.mainLooper).idle()
        screen.onAllNodes(hasContentDescription("Map. Places on it: $places. The list shows the same places.")).fetchSemanticsNodes().isNotEmpty()
    }

    private val map get() = screen.onNodeWithContentDescription("Map. Places on it: 1. The list shows the same places.")

    @Test
    fun `holding the picture of a place shows it on the full screen, with zoom, until the X or the way back`() {
        openMap()
        app.http.add(FakeHttpClient.saved("card-kursaal-en"))
        app.http.add(FakeHttpClient.licence("https://x/960px-K.jpg").let { it.copy(body = it.body.replace("\"thumburl\"", "\"responsiveUrls\":{\"2\":\"https://x/1920px-K.jpg\"},\"thumburl\"")) })
        // The sharp one never comes, and the usual one stays.
        app.files.answerFor = { if ("1920px" in it) null else app.files.answer }
        map.performTouchInput { click(center) }
        waitFor("Image: generalpoteito, CC BY-SA 2.5")
        val full = hasAnyAncestor(isDialog())
        fun hold() = screen.onNode(hasContentDescription("Old mill") and !full).performScrollTo().performTouchInput { longClick() }
        fun picture() = screen.onNode(hasContentDescription("Old mill") and full)
        fun source() = screen.onNode(hasText("Image: generalpoteito, CC BY-SA 2.5") and full)
        fun close() = screen.onNode(hasContentDescription("Close") and full)
        hold()
        picture().assertIsDisplayed()
        source().assertIsDisplayed()
        screen.waitUntil(15_000) { app.files.requests.any { it.first == "https://x/1920px-K.jpg" } }
        // Zoomed in, nothing covers it. Two more taps show the whole picture again.
        picture().performTouchInput { doubleClick() }
        screen.waitForIdle()
        source().assertDoesNotExist()
        close().assertIsDisplayed()
        picture().performTouchInput { doubleClick() }
        screen.waitForIdle()
        source().assertIsDisplayed()
        picture().performTouchInput { pinch(center - Offset(40f, 0f), center - Offset(200f, 0f), center + Offset(40f, 0f), center + Offset(200f, 0f)) }
        screen.waitForIdle()
        source().assertDoesNotExist()
        close().performClick()
        picture().assertDoesNotExist()
        // It begins with the whole picture again. The way back only closes the picture, not the place.
        hold()
        source().assertIsDisplayed()
        screen.runOnUiThread { (ShadowDialog.getLatestDialog() as ComponentDialog).onBackPressedDispatcher.onBackPressed() }
        screen.waitForIdle()
        picture().assertDoesNotExist()
        screen.onNodeWithText("Google Maps").assertExists()
        assertEquals(emptyList(), app.phoneVoice.spoken)
    }

    private fun wideOrTall(width: Int, height: Int) = Download(200, ByteArrayOutputStream().also { Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray())

    /** Opens the picture of the place, and says how the screen may turn. */
    private fun openPicture(answer: Download): Int {
        openMap()
        app.http.add(FakeHttpClient.saved("card-kursaal-en"))
        app.http.add(FakeHttpClient.licence("https://x/960px-K.jpg"))
        app.files.answerFor = { if ("960px" in it) answer else app.files.answer }
        map.performTouchInput { click(center) }
        waitFor("Image: generalpoteito, CC BY-SA 2.5")
        screen.onNodeWithContentDescription("Old mill").performScrollTo().performTouchInput { longClick() }
        screen.waitForIdle()
        return orientation()
    }

    private fun orientation(): Int {
        var now = 0
        scenario!!.onActivity { now = it.requestedOrientation }
        return now
    }

    @Test
    @Config(qualifiers = "w320dp-h568dp")
    fun `a long name of a profile doesn't lie below the buttons of an open place`() {
        app.settings.change { save(chosen.copy(name = "Grandma's stories about old bridges")) }
        openMap()
        app.http.add(FakeHttpClient.saved("card-kursaal-en"))
        app.http.add(FakeHttpClient.licence("https://x/960px-K.jpg"))
        map.performTouchInput { click(center) }
        waitFor("Image: generalpoteito, CC BY-SA 2.5")
        val name = screen.onNodeWithContentDescription("Profile: Grandma's stories about old bridges").getUnclippedBoundsInRoot()
        assertTrue(name.right <= screen.onNodeWithContentDescription("Take a photo").getUnclippedBoundsInRoot().left, "$name")
    }

    @Test
    fun `a wide picture turns with the phone until it is closed`() {
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_SENSOR, openPicture(wideOrTall(40, 20)))
        val close = hasContentDescription("Close") and hasAnyAncestor(isDialog())
        // Android does this when the phone is turned. The panel stands elsewhere then.
        RuntimeEnvironment.setQualifiers("w640dp-h360dp-land")
        scenario!!.recreate()
        screen.waitForIdle()
        screen.onNode(close).assertIsDisplayed()
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_SENSOR, orientation())
        screen.onNode(close).performClick()
        screen.waitForIdle()
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED, orientation())
        screen.onNodeWithText("Google Maps").assertExists()
    }

    @Test
    fun `a tall picture leaves the screen as the phone wants it`() {
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED, openPicture(wideOrTall(20, 40)))
        screen.onNode(hasContentDescription("Close") and hasAnyAncestor(isDialog())).assertIsDisplayed()
    }

    @Test
    fun `a tap on a symbol shows a card, and only Listen starts the story`() {
        openMap()
        app.http.add(FakeHttpClient.saved("card-kursaal-en"))
        app.http.add(FakeHttpClient.licence("https://x/960px-K.jpg"))
        map.performTouchInput { click(center) }
        waitFor("Image: generalpoteito, CC BY-SA 2.5")
        screen.onNode(hasText("The Kursaal Congress Centre", substring = true)).assertExists()
        // A tap shows the whole picture, and the buttons don't lie on it any more.
        fun picture() = screen.onNodeWithContentDescription("Old mill").performScrollTo()
        fun isCovered() = screen.onNodeWithText("Google Maps").fetchSemanticsNode().boundsInRoot.top < picture().fetchSemanticsNode().boundsInRoot.bottom
        assertTrue(isCovered())
        picture().performClick()
        screen.waitForIdle()
        assertTrue(!isCovered())
        picture().performClick()
        screen.waitForIdle()
        assertTrue(isCovered())
        screen.onNodeWithContentDescription("Who made this map").assertIsDisplayed()
        screen.onNodeWithText("Guide").assertDoesNotExist()
        screen.onNodeWithText("Opening hours need a free key from Geoapify.").assertExists()
        screen.onNodeWithText("Add the key in the global settings").performScrollTo().performClick()
        screen.onNodeWithText("Your position").assertExists()
        scenario!!.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        assertEquals(emptyList(), app.phoneVoice.spoken)
        // The middle of the map has moved, but the tiles are those around the position.
        val tiles = app.files.requests.map { it.first }.filter { "openstreetmap" in it }
        assertTrue(tiles.isNotEmpty() && tiles.all { Regex("https://tile.openstreetmap.org/16/3240[67]/2400[12].png").matches(it) }, "$tiles")
        app.http.add(FakeHttpClient.saved("text-kursaal-en"))
        screen.onNodeWithText("Listen").performClick()
        waitForStory("Old mill")
        // It is written down in the background.
        screen.waitUntil(15_000) { app.heard.keys.value == setOf("en:9") }
        app.storyTeller.stop()
    }

    @Test
    fun `starred and heard places are kept in Your places, and a tap opens them on the map`() {
        app.phoneVoice.millisPerPart = SilentVoice.LONG
        app.http.add(FakeHttpClient.saved("giverny-en"))
        app.http.add(FakeHttpClient.saved("text-kursaal-en"))
        switchLocation(on = true)
        open(ACCESS_FINE_LOCATION, ACCESS_COARSE_LOCATION)
        waitFor("Looking for your position…")
        simulatePosition()
        waitFor("Giverny")
        screen.onNodeWithContentDescription("Your places").performClick()
        screen.onNodeWithText("Nothing starred yet. Tap the star on a place.").assertIsDisplayed()
        screen.onNodeWithText("Heard").performClick()
        screen.onNodeWithText("Nothing heard yet. Tap Listen on a place.").assertIsDisplayed()
        screen.close()
        listenTo("Giverny")
        waitForStory("Giverny")
        // It is written down in the background.
        screen.waitUntil(15_000) { app.yourPlaces.places.value.any { it.heardAtMillis != null } }
        app.storyTeller.stop()
        val star = screen.onNodeWithContentDescription("Star for Giverny")
        star.assertIsOff().performClick().assertIsOn()
        screen.onNodeWithText("Saved in Your places").assertIsDisplayed()

        // The place is far away now, and nothing else is known.
        app.http.otherwise = { HttpAnswer(404, "") }
        scenario!!.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        simulatePosition(east = 3.0)
        screen.onNodeWithContentDescription("Your places").performClick()
        // A star that is taken away can be given back.
        star.performClick().assertIsOff()
        star.performClick().assertIsOn()
        screen.onNodeWithText("Heard").performClick()
        waitForPart("Today, ")
        screen.onNodeWithText("Giverny").performClick()
        screen.onNodeWithText("Listen").assertIsDisplayed()
        star.assertIsOn()
        val saved = YourPlaces(app.store) { 0 }.places.value.single()
        assertTrue(saved.isStarred && saved.heardAtMillis != null, "$saved")
    }

    private fun opened() = shadowOf(app).nextStartedActivity?.dataString

    @Test
    fun `a place without a website opens a search, also at another address for a profile`() {
        app.http.placeName = { HttpAnswer(200, """{"claims":{}}""") }
        openMap(
            page = """{"pageid":9,"title":"Old mill","fullurl":"https://x/9","pageprops":{"wikibase_item":"Q9"},"coordinates":[{"lat":43.3172,"lon":-1.9821}]}""",
        )
        app.http.otherwise = { HttpAnswer(404, "") }
        map.performTouchInput { click(center) }
        waitFor("Web search")
        screen.onNode(hasText("Tavily", substring = true)).assertDoesNotExist()
        screen.onNodeWithText("Web search").performClick()
        assertEquals("https://www.google.com/search?q=Old%20mill%20opening%20hours", opened())
        app.settings.change { save(chosen.copy(searchAddress = "https://search.example/?q={search}", language = "de")) }
        screen.waitForIdle()
        screen.onNodeWithText("Web search").performClick()
        assertEquals("https://search.example/?q=Old%20mill%20%C3%96ffnungszeiten", opened())
        assertEquals(emptyList(), app.phoneVoice.spoken)
    }

    /** Far enough from the pin in the middle and from the buttons. */
    private fun tapRestaurant() = map.performTouchInput { click(Offset(centerX, height * 0.15f)) }

    @Test
    fun `a tap on a restaurant sums it up from the internet, and Listen reads the summary`() {
        app.phoneVoice.millisPerPart = SilentVoice.LONG
        for (service in listOf(AiService.Claude, AiService.Tavily, AiService.Geoapify)) app.keys.save(service.name, null, ApiKey.of("not-a-real-key-1234")!!)
        app.settings.change { copy(global = global.copy(searchesInternet = true)) }
        app.quickModel.answer("SUMMARY [1] An Italian restaurant with a garden.")
        openMap()
        app.http.otherwise = { url ->
            when {
                "geoapify" in url -> FakeHttpClient.restaurant()
                "tavily" in url -> HttpAnswer(200, """{"results":[{"title":"Fork","url":"https://www.fork.example/","content":"Italian food, garden"}]}""")
                else -> HttpAnswer(404, "")
            }
        }
        tapRestaurant()
        waitFor("An Italian restaurant with a garden.")
        screen.onNodeWithText("Golden Fork").assertExists()
        screen.onNode(hasText("From fork.example, found on", substring = true)).assertExists()
        screen.onNodeWithText("Google Maps").performClick()
        assertEquals("geo:43.31780,-1.98210?z=18&q=Golden%20Fork%2C%20Example%20Street%205%2C%20Example%20Town", opened())
        assertEquals(emptyList(), app.phoneVoice.spoken)
        screen.onNodeWithText("Listen").performScrollTo().performClick()
        waitForStory("Golden Fork")
        assertEquals("Golden Fork. An Italian restaurant with a garden.", app.storyTeller.text)
        assertTrue(app.storyModel.prompts.isEmpty(), "no second cost")
        app.storyTeller.stop()
    }

    @Test
    fun `a summary that is being written for one profile isn't shown to the next one`() {
        for (service in listOf(AiService.Claude, AiService.Tavily, AiService.Geoapify)) app.keys.save(service.name, null, ApiKey.of("not-a-real-key-1234")!!)
        app.settings.change { copy(global = global.copy(searchesInternet = true)) }
        app.quickModel.answer { awaitCancellation() }
        app.quickModel.answer("SUMMARY [1] The place for the second profile.")
        openMap()
        app.http.otherwise = { url ->
            when {
                "geoapify" in url -> FakeHttpClient.restaurant()
                "tavily" in url -> HttpAnswer(200, """{"results":[{"title":"Fork","url":"https://www.fork.example/","content":"Italian food, garden"}]}""")
                else -> HttpAnswer(404, "")
            }
        }
        tapRestaurant()
        screen.waitUntil(15_000) {
            shadowOf(app.mainLooper).idleFor(Duration.ofMillis(10))
            app.quickModel.prompts.size == 1
        }
        screen.onNodeWithContentDescription("Profiles").performClick()
        screen.onNodeWithText("History fan").performClick()
        waitFor("The place for the second profile.")
    }

    @Test
    fun `without the internet search, a tapped place has no Listen, but still Google Maps, and several can be chosen`() {
        openMap()
        app.http.otherwise = { url -> if ("geoapify" in url) FakeHttpClient.restaurant(withBar = true) else HttpAnswer(404, "") }
        tapRestaurant()
        waitFor("To find out what is here, the app needs a free key from Geoapify. Google Maps works without a key.")
        screen.onNodeWithText("Google Maps").performClick()
        assertTrue(opened()!!.startsWith("geo:0,0?q=43.31"))
        app.keys.save(AiService.Geoapify.name, null, ApiKey.of("not-a-real-key-1234")!!)
        tapRestaurant()
        waitFor("Blue Bar · bar")
        screen.onNodeWithText("Golden Fork · italian restaurant").performScrollTo().performClick()
        waitFor("With the AI internet search, you get a short summary of this place here.")
        screen.onNodeWithText("Listen").assertDoesNotExist()
        screen.onNodeWithText("Guide").assertExists()
        screen.onNodeWithText("Web search").assertExists()
        screen.onNodeWithText("Switch it on in the global settings").performScrollTo().performClick()
        screen.onNodeWithText("Search the internet for current facts").assertExists()
        // The place is still there.
        screen.close()
        screen.onNodeWithText("Web search").assertExists()
    }

    @Test
    fun `when only the profile has the internet search off, the card leads to the profile`() {
        app.settings.change { copy(global = global.copy(searchesInternet = true)).save(chosen.copy(searchesInternet = false)) }
        app.keys.save(AiService.Geoapify.name, null, ApiKey.of("not-a-real-key-1234")!!)
        openMap()
        app.http.otherwise = { url -> if ("geoapify" in url) FakeHttpClient.restaurant() else HttpAnswer(404, "") }
        tapRestaurant()
        waitFor("Switch it on in your profile")
        // It is on there already.
        screen.onNodeWithText("Switch it on in the global settings").assertDoesNotExist()
        screen.onNodeWithText("Switch it on in your profile").performScrollTo().performClick()
        screen.onNodeWithText("Current profile").assertExists()
    }

    @Test
    fun `the AI guide tells about a place without an article, and only a tap asks`() {
        app.phoneVoice.millisPerPart = SilentVoice.LONG
        for (service in listOf(AiService.Tavily, AiService.Geoapify)) app.keys.save(service.name, null, ApiKey.of("not-a-real-key-1234")!!)
        openMap()
        app.http.otherwise = { url ->
            when {
                "geoapify" in url -> FakeHttpClient.restaurant()
                "tavily" in url -> HttpAnswer(200, """{"results":[{"title":"Fork","url":"https://www.fork.example/","content":"Since 1890"}]}""")
                else -> HttpAnswer(404, "")
            }
        }
        tapRestaurant()
        waitFor("Golden Fork")
        waitFor("Guide")
        assertTrue(app.http.requests.none { "tavily" in it } && app.storyModel.prompts.isEmpty())
        screen.onNodeWithText("Guide").performClick()
        waitFor("The AI guide can't answer")
        assertTrue(app.http.requests.none { "tavily" in it }, "without the AI, a search is wasted")
        screen.onNodeWithContentDescription("Back").performScrollTo().performClick()
        screen.onNodeWithText("The AI guide can't answer").assertDoesNotExist()
        tapRestaurant()
        waitFor("Guide")

        app.keys.save(AiService.Claude.name, null, ApiKey.of("not-a-real-key-1234")!!)
        app.storyModel.answer("Pasta since 1890, dude.")
        screen.onNodeWithText("Guide").performClick()
        waitForStory("Golden Fork")
        assertEquals("Pasta since 1890, dude.", app.storyTeller.text)
        waitFor("The guide has read these pages:")
        screen.onNode(hasText("From fork.example, found on", substring = true)).assertExists()
        assertEquals(1, app.http.requests.count { "tavily" in it })
        app.storyTeller.stop()
    }

    @Test
    fun `where the app doesn't know the country, it asks for it once`() {
        app.country.code = null
        openMap()
        screen.onNodeWithText("Which country is this?").assertExists()
        screen.onNodeWithText("Choose the country").performScrollTo().performClick()
        screen.onNodeWithText("Country, if the app can't find it out: Not chosen").assertExists()
        app.settings.change { copy(global = global.copy(country = "US")) }
        app.http.add(HttpAnswer(200, """{"query":{"pages":[]}}"""))
        screen.close()
        simulatePosition()
        screen.waitUntil(15_000) {
            shadowOf(app.mainLooper).idle()
            screen.onAllNodes(hasText("Which country is this?")).fetchSemanticsNodes().isEmpty()
        }
    }

    /** The other tests know their country, so nothing else reads the file in the app. */
    @Test
    fun `the borders of the countries are in the app`() {
        assertEquals(listOf("NZ"), Countries().at(-41.29, 174.78))
    }

    @Test
    fun `the name under the finger goes to Google Maps, at once and also when nobody knows the place`() {
        openMap()
        app.nameOnMap = "New Shop"
        app.http.otherwise = { HttpAnswer(404, "") }
        tapRestaurant()
        waitFor("New Shop")
        waitFor("Opening hours need a free key from Geoapify.")
        screen.onNodeWithText("Google Maps").performClick()
        assertTrue(Regex("geo:43\\.31\\d+,-1\\.98\\d+\\?z=18&q=New%20Shop").matches(opened()!!))
        app.keys.save(AiService.Geoapify.name, null, ApiKey.of("not-a-real-key-1234")!!)
        app.http.otherwise = { url ->
            when {
                "geocode/reverse" in url -> HttpAnswer(200, """{"features":[{"properties":{"lat":43.3,"lon":-1.9,"city":"Example Town"}}]}""")
                "geoapify" in url -> FakeHttpClient.restaurant()
                else -> HttpAnswer(404, "")
            }
        }
        tapRestaurant()
        waitFor("Geoapify doesn't find this place in OpenStreetMap, so there are no opening hours.")
        screen.onNodeWithText("Web search").performClick()
        assertEquals("https://www.google.com/search?q=New%20Shop%20Example%20Town%20opening%20hours", opened())
        app.nameOnMap = "Golden Fork"
        tapRestaurant()
        waitFor("Golden Fork")
        screen.onNodeWithText("New Shop").assertDoesNotExist()
    }

    private val mapStyle = Download(200, """{"sources":{},"layers":[{"id":"shop","layout":{"text-field":["get","name"]}}]}""".encodeToByteArray())

    @Test
    fun `the map can have names in a language, and a tap takes the name from it`() {
        app.settings.change { copy(global = global.copy(mapLanguage = GlobalSettings.PROFILE_LANGUAGE, language = "de")) }
        app.languageMaps.isPossible = true
        app.files.answerFor = { url -> if (url == LanguageMap.STYLE_ADDRESS) mapStyle else null }
        app.http.otherwise = { HttpAnswer(404, "") }
        openMap()
        val drawn = app.languageMaps.opened!!
        screen.waitUntil(15_000) { drawn.style != null }
        assertTrue("name:de" in drawn.style!! && drawn.isRunning)
        assertEquals(43.3172, drawn.place!!.latitude, 0.001)
        screen.onNodeWithText(MapCredits.Drawn.line).assertIsDisplayed()
        assertTrue(app.files.requests.none { "tile.openstreetmap.org" in it.first })
        app.languageMaps.spots = listOf(NamedSpot(mapOf("name" to "New Shop", "name:de" to "Neuer Laden"), Point(0.0, 0.0)))
        tapRestaurant()
        waitFor("Neuer Laden")
        screen.onNodeWithContentDescription("Back").performClick()
        app.settings.change { copy(global = global.copy(mapLanguage = "fr")) }
        screen.waitUntil(15_000) { "name:fr" in drawn.style!! }
        scenario!!.moveToState(Lifecycle.State.CREATED)
        assertTrue(!drawn.isRunning)
        scenario!!.moveToState(Lifecycle.State.RESUMED)
        assertTrue(drawn.isRunning)
        // Without a connection, there is the other map.
        app.languageMaps.isMissing.value = true
        waitFor("The map can't be loaded right now. The app tries again by itself. You can still tap the places.")
        screen.onNodeWithText("Use the pictures of OpenStreetMap").performScrollTo().performClick()
        waitFor("© OpenStreetMap contributors")
        assertEquals(null, app.languageMaps.opened)
        screen.waitUntil(15_000) { app.files.requests.any { "tile.openstreetmap.org" in it.first } }
        // And the way back, to the names as on the signs.
        waitFor("Use the usual map")
        screen.onNodeWithText("Use the usual map").performScrollTo().performClick()
                screen.waitUntil(15_000) { app.languageMaps.opened?.style?.let { "name:de" !in it && "name:latin" in it } == true }
    }

    @Test
    fun `the makers of the map fold into a small button after five seconds`() {
        openMap()
        waitFor("© OpenStreetMap contributors")
        screen.mainClock.advanceTimeBy(4_000)
        screen.onNodeWithText("© OpenStreetMap contributors").assertIsDisplayed()
        screen.mainClock.advanceTimeBy(1_500)
        screen.onNodeWithText("© OpenStreetMap contributors").assertDoesNotExist()
        // Not again when the user comes back to the map, but always with a tap.
        screen.onNodeWithContentDescription("Global settings").performClick()
        screen.onNodeWithContentDescription("Close").performClick()
        screen.onNodeWithText("© OpenStreetMap contributors").assertDoesNotExist()
        screen.onNodeWithContentDescription("Who made this map").performClick()
        screen.onNodeWithText("© OpenStreetMap contributors").performClick()
        assertEquals("https://www.openstreetmap.org/copyright", opened())
        screen.onNodeWithText("© OpenStreetMap contributors").assertDoesNotExist()
    }

    @Test
    fun `the makers of the map make room as soon as a place is open`() {
        openMap()
        waitFor("© OpenStreetMap contributors")
        app.http.addFirst(HttpAnswer(404, ""))
        screen.onNodeWithText("Old mill").performScrollTo().performClick()
        screen.onNodeWithText("© OpenStreetMap contributors").assertDoesNotExist()
        screen.onNodeWithContentDescription("Who made this map").assertIsDisplayed()
    }

    @Test
    fun `a phone that can't draw the other map shows the usual one and says why`() {
        app.settings.change { copy(global = global.copy(mapLanguage = "de")) }
        openMap()
        waitFor("Your phone can't draw the map in another language. The names are as on the signs.")
        screen.onNodeWithText("© OpenStreetMap contributors").assertIsDisplayed()
        assertTrue(app.files.requests.any { "tile.openstreetmap.org" in it.first })
    }

    @Test
    fun `while Geoapify is slow, the place is there with its buttons, and a closed card stays closed`() {
        app.keys.save(AiService.Geoapify.name, null, ApiKey.of("not-a-real-key-1234")!!)
        openMap()
        app.nameOnMap = "Golden Fork"
        app.http.otherwise = { url -> if ("geoapify" in url) FakeHttpClient.restaurant() else HttpAnswer(404, "") }
        var gate = CompletableDeferred<Unit>()
        app.http.waitFor = { if ("geoapify" in it) gate.await() }
        tapRestaurant()
        waitFor("Guide")
        screen.onNodeWithText("Golden Fork").assertExists()
        screen.onNodeWithText("Web search").assertExists()
        gate.complete(Unit)
        waitFor("Example Street 5, Example Town")
        screen.onNodeWithContentDescription("Back").performClick()
        gate = CompletableDeferred()
        tapRestaurant()
        waitFor("Guide")
        screen.onNodeWithContentDescription("Back").performClick()
        gate.complete(Unit)
        screen.waitForIdle()
        Thread.sleep(500)
        screen.waitForIdle()
        screen.onNodeWithText("Golden Fork").assertDoesNotExist()
    }

    @Test
    fun `without the app of Google Maps, the browser opens it`() {
        openMap()
        app.http.otherwise = { HttpAnswer(404, "") }
        shadowOf(app).checkActivities(true)
        shadowOf(app.packageManager).addResolveInfoForIntent(
            Intent(Intent.ACTION_VIEW, "https://www.google.com/maps/search/?api=1&query=43.31720%2C-1.98210".toUri()),
            ResolveInfo().apply { activityInfo = ActivityInfo().apply { packageName = "browser"; name = "Browser" } },
        )
        map.performTouchInput { click(center) }
        waitFor("Google Maps")
        screen.onNodeWithText("Google Maps").performClick()
        assertEquals("https://www.google.com/maps/search/?api=1&query=43.31720%2C-1.98210", opened())
    }

    @Test
    fun `a link that no app can open says so`() {
        openMap()
        app.http.otherwise = { HttpAnswer(404, "") }
        shadowOf(app).checkActivities(true)
        map.performTouchInput { click(center) }
        waitFor("Google Maps")
        screen.onNodeWithText("Google Maps").performClick()
        waitFor("No app on this phone can open this")
    }

    @Test
    fun `a place with a website opens it`() {
        app.http.placeName = {
            HttpAnswer(200, """{"claims":{"P856":[{"mainsnak":{"datavalue":{"value":"https://www.mill.example/"}},"rank":"normal"}]}}""")
        }
        openMap(
            page = """{"pageid":9,"title":"Old mill","fullurl":"https://x/9","pageprops":{"wikibase_item":"Q9"},"coordinates":[{"lat":43.3172,"lon":-1.9821}]}""",
        )
        app.http.otherwise = { HttpAnswer(404, "") }
        map.performTouchInput { click(center) }
        waitFor("Website")
        screen.onNodeWithText("Website").performClick()
        assertEquals("https://www.mill.example/", opened())
    }

    @Test
    fun `without the map and Wikipedia, a place can still be heard from its card`() {
        app.files.answer = null
        openMap()
        waitFor("The map can't be loaded right now. The app tries again by itself. You can still tap the places.")
        app.http.add(HttpAnswer(404, ""))
        map.performTouchInput { click(center) }
        waitFor("There is no introduction right now. You can still listen.")
        screen.onNodeWithText("No image of this place").assertExists()
        app.http.add(FakeHttpClient.saved("text-kursaal-en"))
        screen.onNodeWithText("Listen").performClick()
        waitForStory("Old mill")
        // The real clock tells when the server may be asked again.
        app.files.answer = Download(200, FakeFileSource.PICTURE)
        Thread.sleep(WebFiles.SHORT_PAUSE_MILLIS)
        // The app tries again after 15 seconds of the simulated clock. A busy computer needs long to simulate that.
        screen.waitUntil(60_000) {
            shadowOf(app.mainLooper).idleFor(Duration.ofSeconds(1))
            screen.onAllNodes(hasText("The map can't be loaded", substring = true)).fetchSemanticsNodes().isEmpty()
        }
        app.storyTeller.stop()
    }

    private fun middle(): Double {
        var longitude = 0.0
        scenario!!.onActivity { longitude = ViewModelProvider(it)[MapViewModel::class.java].view!!.x * 360 - 180 }
        return longitude
    }

    private fun walk(east: Double) {
        shadowOf(app.mainLooper).idleFor(Duration.ofSeconds(3))
        simulatePosition(east)
        // The places are sorted in the background.
        screen.waitUntil(15_000) {
            shadowOf(app.mainLooper).idle()
            abs((mapModel().position?.longitude ?: 0.0) - (-1.9821 + east)) < 1e-9
        }
        screen.waitForIdle()
    }

    private val backToMe get() = screen.onNodeWithContentDescription("Back to me")

    @Test
    fun `the map follows the position until it is moved, and again after a tap`() {
        app.settings.change { copy(global = global.copy(turnsMap = false)) }
        openMap()
        assertEquals(-1.9821, middle(), 1e-6)
        backToMe.assertDoesNotExist()
        walk(east = 0.0002)
        assertEquals(-1.9819, middle(), 1e-6)
        map.performTouchInput { swipeLeft() }
        backToMe.assertExists()
        val moved = middle()
        assertTrue(moved > -1.9815)
        walk(east = 0.0004)
        assertEquals(moved, middle(), 1e-6)
        backToMe.performClick()
        screen.waitForIdle()
        assertEquals(-1.9817, middle(), 1e-6)
    }

    private fun mapModel(): MapViewModel {
        var model: MapViewModel? = null
        scenario!!.onActivity { model = ViewModelProvider(it)[MapViewModel::class.java] }
        return model!!
    }

    private val topOfMap get() = screen.onNodeWithContentDescription("Top of the map")

    @Test
    fun `the map turns the way the user walks, a drag stops that, and the button puts north at the top`() {
        openMap()
        topOfMap.assert(hasStateDescription("Your direction"))
        assertEquals(0.0, mapModel().view!!.turn)
        walk(east = 0.0002)
        assertEquals(90.0, mapModel().view!!.turn, 1.0)

        // The pin is where the turned map shows its place.
        val model = mapModel()
        val place = model.places.first()
        val tip = model.view!!.onScreen(place.article.latitude, place.article.longitude, model.screen!!)
        app.http.add(HttpAnswer(404, ""))
        map.performTouchInput { click(Offset(tip.x.toFloat(), tip.y.toFloat() - 20)) }
        waitFor("Listen")
        assertEquals(place.article.key, mapModel().card?.place?.article?.key)

        map.performTouchInput { swipeLeft() }
        walk(east = 0.0)
        walk(east = -0.0002)
        assertEquals(90.0, mapModel().view!!.turn, 1.0)
        backToMe.performClick()
        screen.waitForIdle()
        assertEquals(270.0, mapModel().view!!.turn, 1.0)

        topOfMap.performClick()
        waitFor("North is at the top")
        topOfMap.assert(hasStateDescription("North"))
        assertEquals(0.0, mapModel().view!!.turn)
        scenario!!.recreate()
        topOfMap.assert(hasStateDescription("North"))
        topOfMap.performClick()
        waitFor("The map turns with you")
        assertEquals(270.0, mapModel().view!!.turn, 1.0)
    }

    @Test
    fun `the list says on which side a place is, as long as the user walks`() {
        openMap()
        walk(east = 0.0002)
        walk(east = 0.0008)
        waitFor("65 m, behind you")
        repeat(25) { walk(east = 0.0008) }
        waitFor("65 m, west")
    }

    @Test
    fun `the map turns with the compass while the user stands, and the list says what is ahead`() {
        openMap()
        app.compass.degrees.value = 90.0
        screen.waitForIdle()
        assertEquals(90.0, mapModel().view!!.turn, 0.1)
        app.compass.degrees.value = 180.0
        screen.waitForIdle()
        assertEquals(126.0, mapModel().view!!.turn, 0.1) // A part of the way with each answer of the compass.
        assertTrue(app.compass.isOn)

        // North up: the map stays, only the beam turns.
        screen.onNodeWithContentDescription("Top of the map").performClick()
        screen.waitForIdle()
        assertEquals(0.0, mapModel().view!!.turn, 0.1)
        assertNotNull(mapModel().way)

        // It costs battery, so it is off while nobody sees the map.
        scenario!!.moveToState(Lifecycle.State.CREATED)
        screen.mainClock.advanceTimeByFrame()
        shadowOf(app.mainLooper).idle()
        assertFalse(app.compass.isOn)
        scenario!!.moveToState(Lifecycle.State.RESUMED)
        screen.waitForIdle()
        assertTrue(app.compass.isOn)

        walk(east = 0.0008)
        waitFor("65 m, on your right") // To the south, with the old mill in the west.
    }

    @Test
    fun `a zoom with two fingers or a double tap still follows the user`() {
        openMap()
        val before = mapModel().view!!.zoom
        map.performTouchInput { pinch(center - Offset(20f, 0f), center - Offset(90f, 15f), center + Offset(20f, 0f), center + Offset(70f, 30f)) }
        screen.waitForIdle()
        assertTrue(mapModel().view!!.zoom > before)
        backToMe.assertDoesNotExist()
        map.performTouchInput { doubleClick(center + Offset(60f, 40f)) }
        screen.waitForIdle()
        backToMe.assertDoesNotExist()
        walk(east = 0.0002)
        assertEquals(-1.9819, middle(), 1e-6)
        map.performTouchInput { swipeLeft() }
        backToMe.assertExists()
    }

    @Test
    fun `on a turned map, a tap asks for the point under the finger`() {
        app.keys.save(AiService.Geoapify.name, null, ApiKey.of("not-a-real-key-1234")!!)
        openMap()
        walk(east = 0.0002)
        app.http.otherwise = { HttpAnswer(404, "") }
        tapRestaurant()
        // Its button is there before the question is asked.
        screen.waitUntil(15_000) {
            shadowOf(app.mainLooper).idleFor(Duration.ofMillis(10))
            app.http.requests.any { "geoapify" in it }
        }
        val (longitude, latitude) = Regex("circle:(-?[\\d.]+),(-?[\\d.]+)").find(java.net.URLDecoder.decode(app.http.requests.first { "geoapify" in it }, "UTF-8"))!!.destructured
        assertTrue(longitude.toDouble() > -1.9815, "in front of the user, in the east: $longitude")
        assertEquals(43.3172, latitude.toDouble(), 0.0003) // A little above the finger, where the symbol of a name is.
    }

    @Test
    fun `looking around finds places far away, and one tap brings back those around the user`() {
        openMap()
        app.http.otherwise = { url ->
            if ("ggscoord" in url) {
                HttpAnswer(200, """{"query":{"pages":[{"pageid":8,"title":"Far tower","fullurl":"https://x/8","coordinates":[{"lat":43.3172,"lon":-1.8}]}]}}""")
            } else {
                HttpAnswer(404, "")
            }
        }
        val before = app.http.requests.size
        repeat(3) { map.performTouchInput { swipeLeft() } }
        waitFor("Far tower")
        screen.onNodeWithText("Places where you look").assertExists()
        screen.onNodeWithText("15 km, east").assertExists()
        assertEquals(1, app.http.requests.size - before)
        screen.onNodeWithText("Far tower").performScrollTo().performClick()
        waitFor("There is no introduction right now. You can still listen.")
        assertEquals(-1.8, middle(), 1e-6)
        backToMe.performClick()
        screen.onNodeWithContentDescription("Back").performScrollTo().performClick()
        waitFor("Places around you")
        screen.onNode(hasText("Far tower") and hasClickAction()).assertDoesNotExist()
        screen.onNode(hasText("Old mill") and hasClickAction()).assertExists()
    }

    @Test
    fun `the map can be moved and finds back`() {
        openMap()
        map.performTouchInput { swipeLeft() }
        map.performTouchInput { click(center) }
        screen.onNodeWithText("Listen").assertDoesNotExist()
        screen.onNodeWithContentDescription("Zoom in").performClick()
        scenario!!.recreate()
        backToMe.performClick()
        app.http.add(HttpAnswer(404, ""))
        map.performTouchInput { click(center) }
        waitFor("Listen")
    }

    @Test
    fun `with a key the AI tells the story, in the language of the profile`() {
        app.phoneVoice.millisPerPart = SilentVoice.LONG
        app.keys.save(AiService.Claude.name, null, ApiKey.of("not-a-real-key-1234")!!)
        app.settings.change { choose(3) }
        app.storyModel.answer("Schaut mal, ", "ein Garten! Hier hat ein Maler gewohnt.")
        // The sentences around the questions are written with the first story: the ways back, and the patience.
        app.quickModel.refusesGuideLines = false
        repeat(2) { app.quickModel.answer("") }
        app.http.add(FakeHttpClient.saved("ocean-en"))
        app.http.add(FakeHttpClient.saved("giverny-en"))
        app.http.add(FakeHttpClient.saved("text-kursaal-en"))
        switchLocation(on = true)
        open(ACCESS_FINE_LOCATION, ACCESS_COARSE_LOCATION)
        waitFor("Looking for your position…")
        simulatePosition()
        waitFor("Giverny")
        listenTo("Giverny")
        waitForStory("Giverny")
        screen.onNode(hasText("Retold by AI", substring = true)).assertExists()
        assertEquals("Schaut mal, ein Garten!", app.phoneVoice.spoken.first())
        // Whatever is wrong with it can be told, and nobody is thanked for what hasn't arrived.
        app.reportSender.isWorking = false
        // To the end of the card, where nothing lies below "Read along".
        screen.onNodeWithText("Speaking speed", substring = true).performScrollTo()
        screen.onNodeWithText("Report").performClick()
        screen.onNodeWithText("Not suitable").performScrollTo().performClick()
        screen.onNodeWithText("Send report").performScrollTo().performClick()
        waitFor("This could not be sent. Try again later.")
        app.reportSender.isWorking = true
        screen.onNodeWithText("Send report").performScrollTo().performClick()
        waitFor("Thank you. We look at it.")
        assertEquals(
            Report(isAnswer = false, ReportReason.Unsuitable, "Schaut mal, ein Garten! Hier hat ein Maler gewohnt.", "Giverny", "Claude, fake", BuildConfig.VERSION_NAME),
            app.reportSender.reports.last(),
        )
        assertEquals(2, app.quickModel.prompts.size)
        app.storyTeller.stop()
    }

    @Test
    fun `after Listen, bubbles show what is current, and they don't move the button`() {
        app.phoneVoice.millisPerPart = SilentVoice.LONG
        for (service in listOf(AiService.Claude, AiService.Tavily)) app.keys.save(service.name, null, ApiKey.of("not-a-real-key-1234")!!)
        app.settings.change { copy(global = global.copy(searchesInternet = true)) }
        app.http.placeName = { HttpAnswer(200, """{"claims":{}}""") }
        app.storyModel.answer("An old mill stands here.")
        app.quickModel.answer("HOURS [1] Daily until 18.\nNICE [1] The miller sells bread.")
        openMap(
            page = """{"pageid":9,"title":"Old mill","fullurl":"https://x/9","pageprops":{"wikibase_item":"Q9"},"coordinates":[{"lat":43.3172,"lon":-1.9821}]}""",
        )
        app.http.otherwise = { url ->
            when {
                "tavily" in url -> HttpAnswer(200, """{"results":[{"title":"Mill","url":"https://www.mill.example/visit","content":"Open daily until 18:00"}]}""")
                "exintro" in url || "wbgetclaims" in url -> HttpAnswer(404, "")
                else -> FakeHttpClient.saved("text-kursaal-en")
            }
        }
        map.performTouchInput { click(center) }
        waitFor("Listen")
        assertTrue(app.http.requests.none { "tavily" in it }, "opening a card is free")
        screen.onNodeWithText("⏳ Hours").assertDoesNotExist()
        val button = screen.onNodeWithText("Listen").fetchSemanticsNode().positionInRoot.y
        screen.onNodeWithText("Listen").performClick()
        waitFor("⏳ Hours")
        screen.onNodeWithText("More info").assertDoesNotExist()
        screen.onNodeWithText("Good to know").performScrollTo().performClick()
        waitFor("The miller sells bread.")
        screen.onNode(hasText("From mill.example, found on", substring = true)).assertExists()
        screen.onNodeWithText("⏳ Hours").performScrollTo().performClick()
        waitFor("Daily until 18.")
        screen.onNodeWithText("The miller sells bread.").assertDoesNotExist()
        assertEquals("An old mill stands here.", app.storyTeller.text)
        // On a slow computer, the voice may still be busy, or the story over by now.
        screen.waitUntil(15_000) {
            shadowOf(app.mainLooper).idleFor(Duration.ofMillis(10))
            screen.onAllNodes(hasText("Pause") or hasText("Listen")).fetchSemanticsNodes().isNotEmpty()
        }
        assertEquals(button, screen.onNode(hasText("Pause") or hasText("Listen")).fetchSemanticsNode().positionInRoot.y)
        app.storyTeller.stop()

        // What was found is in the language of a profile. After the way back from the settings, that can be another one.
        screen.onNodeWithContentDescription("Global settings").performClick()
        waitFor("Usage and costs")
        app.settings.change { copy(global = global.copy(searchesInternet = false)) }
        scenario!!.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        waitFor("Listen")
        screen.waitUntil(15_000) {
            shadowOf(app.mainLooper).idleFor(Duration.ofMillis(10))
            screen.onAllNodes(hasText("⏳ Hours")).fetchSemanticsNodes().isEmpty()
        }
    }

    @Test
    fun `when Google's voice fails, the phone's voice reads and the app says why`() {
        app.keys.save(AiService.GoogleVoice.name, null, ApiKey.of("not-a-real-key-1234")!!)
        openMap()
        app.http.add(HttpAnswer(404, ""))
        map.performTouchInput { click(center) }
        waitFor("There is no introduction right now. You can still listen.")
        app.http.add(FakeHttpClient.saved("text-kursaal-en"))
        app.http.add(null)
        screen.onNodeWithText("Listen").performClick()
        waitForStory("Old mill")
        screen.onNode(hasText("Your phone's voice reads now, not Google's. The app can't reach Google.", substring = true)).assertExists()
        // Only the first part was tried, so nobody waits again and again.
        assertEquals(1, app.http.requests.count { "texttospeech" in it })
        app.storyTeller.stop()
    }

    private fun hasPart(text: String) = screen.onAllNodes(hasText(text, substring = true)).fetchSemanticsNodes().isNotEmpty()

    private fun waitForPart(text: String) = screen.waitUntil(15_000) {
        shadowOf(app.mainLooper).idleFor(Duration.ofMillis(10))
        hasPart(text)
    }

    @Test
    fun `the text of a place is in the language of the profile, and the original is one tap away`() {
        openMap()
        app.settings.change { copy(global = global.copy(language = "de")) }
        app.http.add(FakeHttpClient.saved("card-kursaal-en"))
        app.http.add(FakeHttpClient.licence("https://x/960px-K.jpg"))
        map.performTouchInput { click(center) }
        waitForPart("[de] The Kursaal Congress Centre")
        screen.onNodeWithText("Deutsch").performScrollTo().assertIsSelected()
        screen.onNodeWithText("Translated from the English Wikipedia by Google Translate").assertExists()
        screen.onNodeWithText("Original").performClick().assertIsSelected()
        assertTrue(hasPart("The Kursaal Congress Centre") && !hasPart("[de]"))
        screen.onNodeWithText("Original from the English Wikipedia.").assertExists()
        // The voice reads the translation, whatever is shown.
        app.http.add(FakeHttpClient.saved("text-kursaal-en"))
        screen.onNodeWithText("Listen").performClick()
        waitForStory("Old mill")
        assertTrue(app.phoneVoice.spoken.all { it.startsWith("[de] ") })
        waitFor("Original from the English Wikipedia. The voice goes on in German.")
        assertTrue(!hasPart("[de]"))
        screen.onNodeWithText("Deutsch").performScrollTo().performClick()
        waitForPart("[de]")
        // In the language of the article there is nothing to translate.
        app.settings.change { copy(global = global.copy(language = "en")) }
        app.storyTeller.stop()
        screen.waitUntil(15_000) { screen.onAllNodes(hasText("Original")).fetchSemanticsNodes().isEmpty() }
    }

    @Test
    fun `with mobile data the translator asks first, and a story that has begun can then be translated`() {
        app.network.isMobile = true
        openMap()
        app.settings.change { copy(global = global.copy(language = "de")) }
        app.http.add(FakeHttpClient.saved("card-kursaal-en"))
        app.http.add(FakeHttpClient.licence("https://x/960px-K.jpg"))
        map.performTouchInput { click(center) }
        waitFor("To translate this with Google, the app needs 35 MB once. After that, it also works without internet.")
        assertTrue(hasPart("The Kursaal Congress Centre"))
        app.http.add(FakeHttpClient.saved("text-kursaal-en"))
        screen.onNodeWithText("Listen").performClick()
        waitForStory("Old mill")
        assertEquals(0, app.translator.loads)
        assertTrue(app.phoneVoice.spoken.none { it.startsWith("[de] ") })
        screen.onNodeWithText("Load now").performScrollTo().performClick()
        screen.waitUntil(15_000) {
            shadowOf(app.mainLooper).idleFor(Duration.ofMillis(10))
            screen.onAllNodes(hasText("Load now")).fetchSemanticsNodes().isEmpty() && screen.onAllNodes(hasText("Deutsch")).fetchSemanticsNodes().isNotEmpty()
        }
        assertEquals(1, app.translator.loads)
        screen.onNodeWithText("Deutsch").performScrollTo().performClick()
        waitForPart("[de]")
        waitForStory("Old mill")
        assertTrue(app.phoneVoice.spoken.last().startsWith("[de] "))
        app.storyTeller.stop()
    }

    @Test
    fun `another voice for the profile is heard when the story goes on`() {
        app.storyModel.answer(List(200) { "This is an old mill." }.joinToString("\n"))
        app.keys.save(AiService.Claude.name, null, ApiKey.of("not-a-real-key-1234")!!)
        openMap(millisPerPart = 15_000)
        app.http.add(HttpAnswer(404, ""))
        map.performTouchInput { click(center) }
        waitFor("There is no introduction right now. You can still listen.")
        app.http.add(FakeHttpClient.saved("text-kursaal-en"))
        screen.onNodeWithText("Listen").performClick()
        waitForStory("Old mill")
        assertEquals(setOf<String?>(null), app.phoneVoice.voices.toSet())
        screen.onNodeWithContentDescription("Profiles").performClick()
        screen.onNodeWithContentDescription("Edit Surfer dude").performClick()
        screen.onNodeWithText("Voice").performScrollTo().performClick()
        waitFor("Choose voice for English")
        screen.onNodeWithText("Choose voice for English").performScrollTo().performClick()
        waitFor("Voice 1, United States, high quality, on the phone")
        screen.onNodeWithText("Voice 1, United States, high quality, on the phone").performScrollTo().performClick()
        // The sample is heard, and the story waits.
        waitForStory("Old mill", isPaused = true)
        screen.onNodeWithText("Save profile").performClick()
        // Back over the list of profiles to the card.
        screen.onNodeWithContentDescription("Close").performClick()
        screen.onNodeWithText(app.getString(R.string.story_resume)).performClick()
        screen.waitUntil(15_000) {
            shadowOf(app.mainLooper).idleFor(Duration.ofMillis(10))
            app.phoneVoice.voices.last() == "en-us-1" && app.phoneVoice.spoken.last() == "This is an old mill."
        }
        waitForStory("Old mill")
        app.storyTeller.stop()
    }

    @Test
    fun `with the AI only on Wi-Fi, mobile data brings the plain article and the reason`() {
        app.keys.save(AiService.Claude.name, null, ApiKey.of("not-a-real-key-1234")!!)
        app.settings.change { copy(global = global.copy(usesMobileData = false)) }
        app.network.isMobile = true
        openMap()
        app.http.add(HttpAnswer(404, ""))
        map.performTouchInput { click(center) }
        waitFor("There is no introduction right now. You can still listen.")
        app.http.add(FakeHttpClient.saved("text-kursaal-en"))
        screen.onNodeWithText("Listen").performClick()
        waitForStory("Old mill")
        screen.onNode(hasText("your settings allow the AI only on Wi-Fi", substring = true)).assertExists()
        assertTrue(app.storyModel.prompts.isEmpty())
        screen.onNodeWithText("Open settings").performScrollTo().performClick()
        screen.onNodeWithText("When to use the AI").assertExists()
        app.storyTeller.stop()
    }

    @Test
    @Config(qualifiers = "w390dp-h844dp-xhdpi")
    fun `an article from an answer is told on a tap, can be paused and stopped, and then the story goes on`() {
        app.keys.save(AiService.Claude.name, null, ApiKey.of("not-a-real-key-1234")!!)
        app.storyModel.answer(List(200) { "This is an old mill." }.joinToString("\n"))
        openMap(millisPerPart = 15_000)
        app.http.add(HttpAnswer(404, ""))
        map.performTouchInput { click(center) }
        waitFor("There is no introduction right now. You can still listen.")
        app.http.add(FakeHttpClient.saved("text-kursaal-en"))
        screen.onNodeWithText("Listen").performClick()
        waitForStory("Old mill")
        app.storyModel.answer("I will look it up.\nWIKIPEDIA: Rafael Moneo")
        app.storyModel.answer("He was born in Tudela.\nFITTING: 1, 2, 3, 4, 5")
        app.http.add(FakeHttpClient.saved("search-moneo-ca"))
        app.http.add(HttpAnswer(200, """{"query":{"pages":[{"pageid":116633,"extract":"Born in Tudela."}]}}"""))
        screen.onNodeWithText("Ask").performClick()
        // A finger on the screen keeps the questions open.
        touch(MotionEvent.ACTION_DOWN)
        screen.onNode(hasSetTextAction()).performTextInput("Where was the architect born?")
        screen.onNodeWithContentDescription("Send").performClick()
        waitFor("Found in Wikipedia: 5 articles")
        waitFor("He was born in Tudela.")
        screen.onNodeWithText("Rafael Moneo").assertDoesNotExist()
        screen.onNodeWithText("Found in Wikipedia: 5 articles").performScrollTo().performClick()
        screen.onNodeWithContentDescription("Open Rafael Moneo in Wikipedia").assertExists()
        app.http.add(FakeHttpClient.saved("text-kursaal-en"))
        app.storyModel.answer(List(200) { "He draws a house." }.joinToString("\n"))
        // The box first, and then the button in it.
        screen.onNodeWithText("Hide the articles").performScrollTo()
        screen.onNodeWithText("Rafael Moneo").performScrollTo().performClick()
        waitForTopic(TopicPhase.Speaking)
        waitFor("Stop the story")
        screen.onNodeWithText("Pause").performClick()
        waitForTopic(TopicPhase.Paused)
        screen.onNodeWithText("Go on").performClick()
        waitForTopic(TopicPhase.Speaking)
        app.phoneVoice.shortTexts += "Yes, he is."
        app.storyModel.answer("Yes, he is.")
        screen.onNode(hasSetTextAction()).performTextInput("Is he alive?")
        waitForTopic(TopicPhase.Paused)
        screen.onNodeWithContentDescription("Send").performClick()
        waitFor("Yes, he is.")
        assertEquals(null, app.questions.state.value.problem)
        waitForReading()
        touch(MotionEvent.ACTION_CANCEL)
        screen.mainClock.advanceTimeBy(7_500)
        waitForTopic(TopicPhase.Speaking)
        touch(MotionEvent.ACTION_DOWN)
        app.phoneVoice.millisPerPart = 200
        screen.onNodeWithText("Stop the story").performScrollTo().performClick()
        waitForStory("Old mill")
        assertEquals(AnswerPhase.None, app.questions.state.value.phase)
        screen.onNodeWithText("Ask").assertDoesNotExist()
        screen.onNodeWithText("Back").performClick()
        waitFor("Ask")
        screen.onNodeWithText("Ask").performClick()
        waitFor("He was born in Tudela.")
        waitForStory("Old mill", isPaused = true)
        screen.onNodeWithText("Back").performClick()
        waitForStory("Old mill")
    }

    @Test
    @Config(qualifiers = "w390dp-h844dp-xhdpi")
    fun `an article goes on when the app is closed and opened again, and stopping it keeps its text`() {
        app.keys.save(AiService.Claude.name, null, ApiKey.of("not-a-real-key-1234")!!)
        app.storyModel.answer(List(200) { "This is an old mill." }.joinToString("\n"))
        openMap(millisPerPart = 15_000)
        app.http.add(HttpAnswer(404, ""))
        map.performTouchInput { click(center) }
        waitFor("There is no introduction right now. You can still listen.")
        app.http.add(FakeHttpClient.saved("text-kursaal-en"))
        screen.onNodeWithText("Listen").performClick()
        waitForStory("Old mill")
        app.phoneVoice.shortTexts += setOf("I will look it up.", "He was born in Tudela.")
        app.storyModel.answer("I will look it up.\nWIKIPEDIA: Rafael Moneo")
        app.storyModel.answer("He was born in Tudela.\nFITTING: 1, 2, 3, 4, 5")
        app.http.add(FakeHttpClient.saved("search-moneo-ca"))
        app.http.add(HttpAnswer(200, """{"query":{"pages":[{"pageid":116633,"extract":"Born in Tudela."}]}}"""))
        screen.onNodeWithText("Ask").performClick()
        touch(MotionEvent.ACTION_DOWN)
        screen.onNode(hasSetTextAction()).performTextInput("Where was the architect born?")
        screen.onNodeWithContentDescription("Send").performClick()
        waitFor("He was born in Tudela.")
        waitForReading()
        app.http.add(FakeHttpClient.saved("text-kursaal-en"))
        app.storyModel.answer(List(200) { "He draws a house." }.joinToString("\n"))
        screen.onNodeWithText("Found in Wikipedia: 5 articles").performScrollTo().performClick()
        screen.onNodeWithText("Hide the articles").performScrollTo()
        screen.onNodeWithText("Rafael Moneo").performScrollTo().performClick()
        waitForTopic(TopicPhase.Speaking)
        scenario!!.close()
        // Its place opens again.
        app.http.add(HttpAnswer(404, ""))
        open(ACCESS_FINE_LOCATION, ACCESS_COARSE_LOCATION)
        repeat(20) { screen.waitForIdle(); shadowOf(app.mainLooper).idleFor(Duration.ofMillis(50)) }
        assertEquals(TopicPhase.Speaking, app.questions.state.value.topicPhase)
        // The questions are open at their place, with the button that ends the article.
        screen.onNode(hasSetTextAction()).assertExists()
        screen.onNodeWithText("Where was the architect born?").assertExists()
        screen.onNodeWithText("Stop the story").performScrollTo().performClick()
        screen.waitForIdle()
        assertEquals(null, app.questions.state.value.topicPhase)
        assertTrue("He draws a house." in app.questions.state.value.talk.last().answer)
        app.questions.stop()
        app.storyTeller.stop()
    }

    @Test
    @Config(qualifiers = "w390dp-h844dp-xhdpi")
    fun `the story waits while the user scrolls or writes, and an article can still be tapped afterwards`() {
        app.keys.save(AiService.Claude.name, null, ApiKey.of("not-a-real-key-1234")!!)
        app.storyModel.answer(List(200) { "This is an old mill." }.joinToString("\n"))
        openMap(millisPerPart = 15_000)
        app.http.add(HttpAnswer(404, ""))
        map.performTouchInput { click(center) }
        waitFor("There is no introduction right now. You can still listen.")
        app.http.add(FakeHttpClient.saved("text-kursaal-en"))
        screen.onNodeWithText("Listen").performClick()
        waitForStory("Old mill")
        app.phoneVoice.shortTexts += setOf("I will look it up.", "He was born in Tudela.")
        app.storyModel.answer("I will look it up.\nWIKIPEDIA: Rafael Moneo")
        app.storyModel.answer("He was born in Tudela.\nFITTING: 1, 2, 3, 4, 5")
        app.http.add(FakeHttpClient.saved("search-moneo-ca"))
        app.http.add(HttpAnswer(200, """{"query":{"pages":[{"pageid":116633,"extract":"Born in Tudela."}]}}"""))
        screen.onNodeWithText("Ask").performClick()
        // A finger on the screen keeps the questions open.
        touch(MotionEvent.ACTION_DOWN)
        screen.onNode(hasSetTextAction()).performTextInput("Where was the architect born?")
        screen.onNodeWithContentDescription("Send").performClick()
        waitFor("He was born in Tudela.")
        waitForReading()
        // The story waits as long as the user scrolls or writes.
        screen.mainClock.advanceTimeBy(20_000)
        screen.onNode(hasSetTextAction()).assertExists()
        // The list itself counts too, because it still moves after the finger has thrown it. Here the window doesn't see the finger.
        touch(MotionEvent.ACTION_CANCEL)
        screen.onNodeWithText("He was born in Tudela.").performTouchInput { down(center); moveBy(Offset(0f, -60f)); moveBy(Offset(0f, -60f)) }
        shadowOf(app.mainLooper).idle()
        screen.mainClock.advanceTimeBy(20_000)
        screen.onNode(hasSetTextAction()).assertExists()
        screen.onNode(hasSetTextAction()).performTouchInput { up() }
        keyboard(isOpen = true)
        screen.mainClock.advanceTimeBy(20_000)
        screen.onNode(hasSetTextAction()).assertExists()
        assertTrue(app.storyTeller.state.value is StoryState.Paused)
        keyboard(isOpen = false)
        screen.mainClock.advanceTimeBy(7_500)
        // Then its text is there again at once, from the top.
        waitFor("Ask")
        screen.onNodeWithText("Old mill").assertIsDisplayed()
        screen.onNodeWithText("Found in Wikipedia", substring = true).assertDoesNotExist()
        waitForStory("Old mill")
        screen.onNode(hasSetTextAction()).assertDoesNotExist()
        app.http.add(FakeHttpClient.saved("text-kursaal-en"))
        app.storyModel.answer(List(200) { "He draws a house." }.joinToString("\n"))
        screen.onNodeWithText("Ask").performClick()
        screen.onNodeWithText("Found in Wikipedia: 5 articles").performScrollTo().performClick()
        screen.onNodeWithContentDescription("Open Rafael Moneo in Wikipedia").assertExists()
        // The box first, and then the button in it.
        screen.onNodeWithText("Hide the articles").performScrollTo()
        screen.onNodeWithText("Rafael Moneo").performScrollTo().performClick()
        waitForTopic(TopicPhase.Speaking)
        repeat(20) { screen.waitForIdle(); shadowOf(app.mainLooper).idleFor(Duration.ofMillis(200)) }
        assertEquals(TopicPhase.Speaking, app.questions.state.value.topicPhase)
        screen.onNode(hasSetTextAction()).assertExists()
        // Folding the panel leaves the questions, also while an article is told.
        grip(isFolded = false).performClick()
        waitForPanel(isFolded = true)
        assertEquals(null, app.questions.state.value.topicPhase)
        // Away from the place, its articles are gone.
        assertTrue(app.questions.state.value.talk.isNotEmpty())
        scenario!!.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        screen.waitUntil(15_000) {
            shadowOf(app.mainLooper).idleFor(Duration.ofMillis(10))
            // Without it, the screen may not notice for seconds that the place is closed.
            screen.waitForIdle()
            app.questions.state.value.talk.isEmpty()
        }
        app.questions.stop()
        app.storyTeller.stop()
    }

    @Test
    fun `without a question the guide waits once more, and then the page of the place and its story come back`() {
        app.keys.save(AiService.Claude.name, null, ApiKey.of("not-a-real-key-1234")!!)
        app.storyModel.answer(List(200) { "This is an old mill." }.joinToString("\n"))
        openMap(millisPerPart = 15_000)
        app.http.add(HttpAnswer(404, ""))
        map.performTouchInput { click(center) }
        waitFor("There is no introduction right now. You can still listen.")
        app.http.add(FakeHttpClient.saved("text-kursaal-en"))
        screen.onNodeWithText("Listen").performClick()
        waitForStory("Old mill")
        screen.onNodeWithText("Ask").performClick()
        waitForStory("Old mill", isPaused = true)
        app.phoneVoice.millisPerPart = 200
        // Whoever writes is not disturbed.
        keyboard(isOpen = true)
        screen.mainClock.advanceTimeBy(30_000)
        assertEquals(null, app.questions.state.value.says)
        keyboard(isOpen = false)
        screen.mainClock.advanceTimeBy(9_000)
        assertEquals(null, app.questions.state.value.says)
        app.quickModel.answer("Back to the old mill.")
        screen.mainClock.advanceTimeBy(1_500)
        assertFalse(app.questions.state.value.says == null || app.questions.state.value.isGoingBack)
        screen.onNodeWithText("Back").assertExists()
        screen.waitUntil(15_000) {
            shadowOf(app.mainLooper).idleFor(Duration.ofMillis(10))
            app.questions.state.value.says == null
        }
        screen.mainClock.advanceTimeBy(10_500)
        screen.waitUntil(15_000) {
            shadowOf(app.mainLooper).idleFor(Duration.ofMillis(10))
            app.questions.state.value.says == "Back to the old mill."
        }
        // It knows what was heard last, and nothing else of the story.
        assertTrue("This is an old mill." in app.quickModel.prompts.single().material)
        // The page is there already, while the guide still says so.
        screen.onNode(hasSetTextAction()).assertDoesNotExist()
        screen.onNodeWithText("Ask").assertExists()
        waitForStory("Old mill")
        screen.onNodeWithText("Back").assertDoesNotExist()
    }

    @Test
    fun `the times from the settings count in Ask, and switched off the story waits for Back`() {
        app.keys.save(AiService.Claude.name, null, ApiKey.of("not-a-real-key-1234")!!)
        app.storyModel.answer(List(200) { "This is an old mill." }.joinToString("\n"))
        app.settings.change { copy(global = global.copy(askWaits = AskWaits(goesOn = false))) }
        openMap(millisPerPart = 15_000)
        app.http.add(HttpAnswer(404, ""))
        map.performTouchInput { click(center) }
        waitFor("There is no introduction right now. You can still listen.")
        app.http.add(FakeHttpClient.saved("text-kursaal-en"))
        screen.onNodeWithText("Listen").performClick()
        waitForStory("Old mill")
        screen.onNodeWithText("Ask").performClick()
        waitForStory("Old mill", isPaused = true)
        app.phoneVoice.millisPerPart = 200
        screen.mainClock.advanceTimeBy(60_000)
        assertEquals(null, app.questions.state.value.says)
        app.phoneVoice.shortTexts += "A miller."
        app.storyModel.answer("A miller.")
        screen.onNode(hasSetTextAction()).performTextInput("Who lived here?")
        screen.onNodeWithContentDescription("Send").performClick()
        waitFor("A miller.")
        waitForReading()
        screen.mainClock.advanceTimeBy(60_000)
        assertTrue(app.isAsking.value)
        assertTrue(app.storyTeller.state.value is StoryState.Paused)
        screen.onNodeWithText("Back").performClick()
        waitForStory("Old mill")
        // Now with an own time.
        app.settings.change { copy(global = global.copy(askWaits = AskWaits(noHurrySeconds = 30))) }
        screen.onNodeWithText("Ask").performClick()
        waitForStory("Old mill", isPaused = true)
        screen.mainClock.advanceTimeBy(28_000)
        assertEquals(null, app.questions.state.value.says)
        app.quickModel.answer("Back to the old mill.")
        screen.mainClock.advanceTimeBy(3_000)
        assertFalse(app.questions.state.value.says == null || app.questions.state.value.isGoingBack)
    }

    @Test
    fun `a typed question is answered, and the story goes on`() {
        // The simulated speaker takes all sound at once, a real one only half a second ahead. After a pause,
        // the player would then wait for ever if more than 50 s were ready. So there are many short parts.
        app.keys.save(AiService.Claude.name, null, ApiKey.of("not-a-real-key-1234")!!)
        app.storyModel.answer(List(200) { "This is an old mill." }.joinToString("\n"))
        openMap(millisPerPart = 15_000)
        app.http.add(HttpAnswer(404, ""))
        map.performTouchInput { click(center) }
        waitFor("There is no introduction right now. You can still listen.")
        app.http.add(FakeHttpClient.saved("text-kursaal-en"))
        screen.onNodeWithText("Listen").performClick()
        waitForStory("Old mill")
        app.phoneVoice.shortTexts += "A miller."
        app.storyModel.answer("A miller.")
        screen.onNodeWithText("Ask").performClick()
        waitForStory("Old mill", isPaused = true)
        assertTrue(app.settings.user.value.chosen.words in app.quickModel.guidePrompts.first().rules, "its lines are in the style of the profile")
        // The guide says that the story goes on.
        app.phoneVoice.millisPerPart = 200
        screen.onNodeWithText("Back").performClick()
        waitForStory("Old mill")
        app.phoneVoice.millisPerPart = 15_000
        screen.onNodeWithText("Ask").performClick()
        // This phone has no app for speech.
        shadowOf(app).checkActivities(true)
        screen.onNodeWithContentDescription("Speak").performClick()
        waitFor(app.getString(R.string.question_deaf))
        screen.onNode(hasSetTextAction()).performTextInput("Who lived here?")
        screen.onNodeWithContentDescription("Send").performClick()
        waitFor("Who lived here?")
        waitFor("A miller.")
        waitForReading()
        screen.mainClock.advanceTimeBy(4_000)
        // There is a moment to read it or to ask again.
        assertTrue(app.isAsking.value)
        assertTrue(app.storyTeller.state.value is StoryState.Paused)
        // Whoever scrolls still reads, and has the whole moment again afterwards.
        touch(MotionEvent.ACTION_DOWN)
        screen.mainClock.advanceTimeBy(20_000)
        assertTrue(app.storyTeller.state.value is StoryState.Paused)
        touch(MotionEvent.ACTION_CANCEL)
        screen.mainClock.advanceTimeBy(6_000)
        assertTrue(app.isAsking.value)
        assertTrue(app.storyTeller.state.value is StoryState.Paused)
        screen.mainClock.advanceTimeBy(2_000)
        waitForStory("Old mill")
        screen.waitForIdle()
        assertFalse(app.isAsking.value)
        assertTrue("A miller." in app.phoneVoice.spoken)
        // The page of the place is back already, and the answer is where it was.
        screen.onNodeWithText("Ask").performClick()
        waitFor("A miller.")
        screen.onNodeWithText("Report").performScrollTo().performClick()
        screen.onNodeWithText("Report this answer").assertExists()
        screen.onNodeWithText("Send report").performScrollTo().performClick()
        waitFor("Thank you. We look at it.")
        assertEquals("A miller." to "Old mill", app.reportSender.reports.single().let { it.text to it.place })
        app.storyTeller.stop()
    }

    @Test
    fun `a tap on the microphone replaces the words, holding it adds to them, and only Send asks`() {
        app.keys.save(AiService.Claude.name, null, ApiKey.of("not-a-real-key-1234")!!)
        openMap(millisPerPart = 60_000)
        app.http.add(HttpAnswer(404, ""))
        map.performTouchInput { click(center) }
        waitFor("There is no introduction right now. You can still listen.")
        screen.onNodeWithText("Ask").performClick()
        fun hears(words: String?) {
            scenario!!.onActivity {
                val asked = shadowOf(it).nextStartedActivityForResult
                assertEquals(RecognizerIntent.ACTION_RECOGNIZE_SPEECH, asked.intent.action)
                shadowOf(it).receiveResult(asked.intent, if (words == null) Activity.RESULT_CANCELED else Activity.RESULT_OK, words?.let { Intent().putStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS, arrayListOf(it)) })
            }
            screen.waitForIdle()
        }
        screen.onNodeWithContentDescription("Send").assertIsNotEnabled()
        screen.onNodeWithContentDescription("Speak").performClick()
        hears("Who built the old milk")
        screen.onNodeWithText("Who built the old milk").assertExists()
        screen.onNodeWithContentDescription("Send").assertIsEnabled()
        screen.onNodeWithContentDescription("Speak again").performClick()
        hears(null)
        screen.onNodeWithText("Who built the old milk").assertExists()
        screen.onNodeWithContentDescription("Speak again").performClick()
        hears("Who built the old mill")
        screen.onNodeWithText("Who built the old mill").assertExists()
        screen.onNodeWithContentDescription("Speak again").performTouchInput { longClick() }
        hears("and when")
        screen.onNodeWithText("Who built the old mill and when").assertExists()
        assertEquals(emptyList(), app.questions.state.value.talk)
        app.http.add(FakeHttpClient.saved("text-kursaal-en"))
        app.storyModel.answer("A miller.")
        screen.onNodeWithContentDescription("Send").performClick()
        waitFor("A miller.")
        assertEquals("Who built the old mill and when", app.questions.state.value.talk.single().question)
        // The microphone is ready for the next one.
        screen.onNodeWithContentDescription("Speak").assertExists()
        app.questions.stop()
    }

    @Test
    fun `a question that Wikipedia can't answer is searched, and shows its pages`() {
        app.keys.save(AiService.Claude.name, null, ApiKey.of("not-a-real-key-1234")!!)
        openMap()
        app.http.add(HttpAnswer(404, ""))
        map.performTouchInput { click(center) }
        waitFor("There is no introduction right now. You can still listen.")
        app.http.add(FakeHttpClient.saved("text-kursaal-en"))
        app.storyModel.answer("The article does not say it.\nSEARCH:")
        screen.onNodeWithText("Ask").performClick()
        fun ask(question: String) {
            screen.onNode(hasSetTextAction()).performTextInput(question)
            screen.onNodeWithContentDescription("Send").performClick()
        }
        ask("Where can I park?")
        waitFor("The article does not say it.")
        waitFor("Add the search key in the global settings")

        app.keys.save(AiService.Tavily.name, null, ApiKey.of("not-a-real-key-1234")!!)
        app.http.otherwise = { url ->
            if ("tavily" in url) HttpAnswer(200, """{"results":[{"title":"Parking","url":"https://parking.example/mill","content":"Next to the mill."}]}""") else HttpAnswer(404, "")
        }
        app.storyModel.answer("I will look on the internet.\nSEARCH: Old mill parking")
        app.storyModel.answer("Next to the mill, says parking.example.")
        ask("Where can I park?")
        waitFor("From the internet. Read for this answer:")
        screen.onNode(hasText("parking.example, found on", substring = true)).assertExists()
        // The AI answers from the pages, so they are there first.
        waitForPart("Next to the mill, says parking.example.")
        screen.onNode(hasText("SEARCH", substring = true)).assertDoesNotExist()
        screen.onNodeWithText("Add the search key in the global settings").assertDoesNotExist()
    }

    @Test
    fun `an answer that is still spoken can be stopped after a look at the settings`() {
        app.keys.save(AiService.Claude.name, null, ApiKey.of("not-a-real-key-1234")!!)
        openMap(millisPerPart = 60_000)
        app.http.add(HttpAnswer(404, ""))
        map.performTouchInput { click(center) }
        waitFor("There is no introduction right now. You can still listen.")
        app.http.add(FakeHttpClient.saved("text-kursaal-en"))
        app.storyModel.answer("A miller.")
        screen.onNodeWithText("Ask").performClick()
        screen.onNode(hasSetTextAction()).performTextInput("Who lived here?")
        screen.onNodeWithContentDescription("Send").performClick()
        waitFor("A miller.")
        screen.waitUntil(15_000) { app.questions.state.value.phase == AnswerPhase.Speaking }
        screen.onNodeWithContentDescription("Global settings").performClick()
        screen.onNodeWithContentDescription("Close").performClick()
        waitFor("A miller.")
        waitFor("Stop the answer")
        screen.onNodeWithText("Stop the answer").performScrollTo().performClick()
        screen.waitUntil(15_000) { app.questions.state.value.phase == AnswerPhase.None }
    }

    @Test
    fun `without internet the position still works`() {
        repeat(3) { app.http.add(null) }
        switchLocation(on = true)
        open(ACCESS_FINE_LOCATION, ACCESS_COARSE_LOCATION)
        waitFor("Looking for your position…")
        simulatePosition()
        waitFor("No news from Wikipedia")
        screen.openSettings("Places and internet", "Your position")
        waitFor("Accurate to 8 m")
    }

    @Test
    fun `when an own address stops working, one tap on the start screen resets it`() {
        app.settings.change { copy(global = global.copy(wikiAddress = "https://gone.example/api")) }
        repeat(3) { app.http.add(null) }
        switchLocation(on = true)
        open(ACCESS_FINE_LOCATION, ACCESS_COARSE_LOCATION)
        waitFor("Looking for your position…")
        simulatePosition()
        waitFor("No news from Wikipedia")
        app.http.add(FakeHttpClient.saved("san-sebastian-en"))
        screen.onNodeWithText("Use the usual address of Wikipedia").performScrollTo().performClick()
        simulatePosition()
        waitFor("From Wikipedia. Tap a place to see more. Listen starts the story.")
        screen.onNodeWithText("Use the usual address of Wikipedia").assertDoesNotExist()
    }

    @Test
    fun `position from Android is shown in the settings, also after the phone is turned`() {
        app.http.add(FakeHttpClient.saved("ocean-en"))
        switchLocation(on = true)
        open(ACCESS_FINE_LOCATION, ACCESS_COARSE_LOCATION)
        waitFor("Looking for your position…")
        simulatePosition()
        waitForMap(places = 0)
        screen.onNodeWithText("43.31720 / -1.98210").assertDoesNotExist()
        screen.openSettings("Places and internet", "Your position")
        waitFor("Accurate to 8 m")
        scenario!!.recreate()
        screen.onAllNodes(hasText("43.31720 / -1.98210")).assertCountEquals(2)
    }

    @Test
    fun `switched off location shows a message and recovers`() {
        switchLocation(on = false)
        open(ACCESS_FINE_LOCATION, ACCESS_COARSE_LOCATION)
        waitFor("Location is switched off")
        switchLocation(on = true)
        waitFor("Looking for your position…")
    }

    @Test
    fun `opening the app starts the walk, and without vibration there is none`() {
        fun started() = generateSequence { shadowOf(app).nextStartedService }.count { it.component?.className == WalkService::class.java.name }
        switchLocation(on = true)
        open(ACCESS_FINE_LOCATION, ACCESS_COARSE_LOCATION)
        waitFor("Looking for your position…")
        assertEquals(1, started())
        app.settings.change { copy(global = global.copy(vibration = Vibration.Off)) }
        scenario!!.moveToState(Lifecycle.State.CREATED)
        scenario!!.moveToState(Lifecycle.State.RESUMED)
        waitFor("Looking for your position…")
        assertEquals(0, started())
    }

    @Test
    fun `GPS stops when the app is closed and no walk runs`() {
        switchLocation(on = true)
        open(ACCESS_FINE_LOCATION, ACCESS_COARSE_LOCATION)
        waitFor("Looking for your position…")
        assertEquals(1, shadowOf(locationManager).getLocationRequests(LocationManager.FUSED_PROVIDER).size)
        scenario!!.close()
        // A search in the background may need a moment to end as well.
        screen.waitUntil(15_000) {
            shadowOf(app.mainLooper).idleFor(Duration.ofSeconds(1))
            shadowOf(locationManager).getLocationRequests(LocationManager.FUSED_PROVIDER).isEmpty()
        }
    }

    @Test
    fun `with a key for Geoapify, small sights and opening hours are shown, and a failure hides no place`() {
        app.keys.save(AiService.Geoapify.name, null, ApiKey.of("not-a-real-key-1234")!!)
        var sights: HttpAnswer? = FakeHttpClient.sights()
        app.http.otherwise = { url -> if ("geoapify" in url) sights else FakeHttpClient.saved("san-sebastian-en") }
        switchLocation(on = true)
        open(ACCESS_FINE_LOCATION, ACCESS_COARSE_LOCATION)
        waitFor("Looking for your position…")
        simulatePosition()
        waitFor("Beach of La Concha")
        assertEquals(emptyList(), app.http.requests.filter { "geoapify" in it }, "nobody has tapped a place")
        app.settings.change { copy(global = global.copy(showsSmallSights = true)) }
        screen.waitUntil(15_000) {
            shadowOf(app.mainLooper).idleFor(Duration.ofMillis(100))
            simulatePosition(east = 0.0001)
            screen.onAllNodes(hasText("Statue of a whale")).fetchSemanticsNodes().isNotEmpty()
        }
        app.http.otherwise = { url -> if ("geoapify" in url) HttpAnswer(200, """{"features":[]}""") else HttpAnswer(404, "") }
        screen.onNodeWithText("San Sebastián Cathedral").performScrollTo().performClick()
        waitFor("⏳ Hours")
        screen.onNodeWithText("⏳ Hours").performScrollTo().performClick()
        waitFor("Opening hours: \nMon-Fri 09:00-13:00\nPublic holidays closed")
        screen.onNodeWithContentDescription("Back").performScrollTo().performClick()
        screen.onNodeWithText("Statue of a whale").performScrollTo().performClick()
        waitFor("Statue of a whale. This is what it is: statue. It dates from 1998.")
        waitFor("Geoapify doesn't find this place in OpenStreetMap, so there are no opening hours.")
        screen.onNodeWithText("Listen").performScrollTo().performClick()
        waitForStory("Statue of a whale")
        assertTrue(app.phoneVoice.spoken.first().startsWith("Statue of a whale."))
        app.storyTeller.stop()

        screen.onNodeWithContentDescription("Back").performScrollTo().performClick()
        sights = HttpAnswer(401, """{"statusCode":401,"error":"Unauthorized","message":"Invalid apiKey"}""")
        app.http.otherwise = { url -> if ("geoapify" in url) sights else FakeHttpClient.saved("san-sebastian-en") }
        screen.waitUntil(15_000) {
            shadowOf(app.mainLooper).idleFor(Duration.ofMillis(100))
            simulatePosition(east = 0.005)
            screen.onAllNodes(hasText("No news about opening hours", substring = true)).fetchSemanticsNodes().isNotEmpty()
        }
        screen.onNodeWithText("Beach of La Concha").assertExists()
        screen.onNode(hasText("Statue of a whale") and hasClickAction()).assertExists() // in the list
    }

    private fun grip(isFolded: Boolean) = screen.onNodeWithContentDescription(if (isFolded) "Show more" else "Fold down, more map")

    private fun waitForPanel(isFolded: Boolean) = screen.waitUntil(15_000) {
        shadowOf(app.mainLooper).idleFor(Duration.ofMillis(10))
        screen.onAllNodes(hasContentDescription(if (isFolded) "Show more" else "Fold down, more map")).fetchSemanticsNodes().isNotEmpty() &&
            screen.onAllNodes(hasText("Places around you")).fetchSemanticsNodes().isEmpty() == isFolded
    }

    @Test
    fun `the panel starts open, folds down to the nearest place, and a tap opens it again`() {
        openMap()
        fun edge(isFolded: Boolean) = grip(isFolded).fetchSemanticsNode().boundsInRoot.center.y
        val open = edge(isFolded = false)
        assertEquals(map.fetchSemanticsNode().boundsInRoot.bottom, open, 100f)
        grip(isFolded = false).performClick()
        waitForPanel(isFolded = true)
        screen.waitForIdle()
        val folded = edge(isFolded = true)
        assertTrue(folded > open * 1.3f, "$folded and $open")
        screen.onNodeWithText("Old mill").assertIsDisplayed()
        // After the phone is turned it stays as it was.
        scenario!!.recreate()
        waitForPanel(isFolded = true)
        grip(isFolded = true).performClick()
        waitForPanel(isFolded = false)
        // A new start begins open.
        grip(isFolded = false).performClick()
        waitForPanel(isFolded = true)
        scenario!!.close()
        open(ACCESS_FINE_LOCATION, ACCESS_COARSE_LOCATION)
        waitForPanel(isFolded = false)
    }

    @Test
    fun `the panel follows a finger, and a short pull changes nothing`() {
        openMap()
        grip(isFolded = false).performTouchInput { swipeDown(centerY, centerY + 35.dp.toPx(), 1000) }
        screen.waitForIdle()
        grip(isFolded = false).assertExists()
        grip(isFolded = false).performTouchInput { swipeDown(centerY, centerY + 200.dp.toPx(), 600) }
        waitForPanel(isFolded = true)
        grip(isFolded = true).performTouchInput { swipeUp(centerY, centerY - 200.dp.toPx(), 600) }
        waitForPanel(isFolded = false)
    }

    @Test
    fun `a folded place keeps its buttons, a question opens the panel, and folding ends the question`() {
        openMap()
        grip(isFolded = false).performClick()
        waitForPanel(isFolded = true)
        app.http.add(HttpAnswer(404, ""))
        map.performTouchInput { click(center) }
        waitFor("Listen")
        grip(isFolded = true).assertExists()
        screen.onNodeWithText("Google Maps").assertIsDisplayed()
        screen.onNodeWithText("Listen").assertIsDisplayed()
        screen.onNodeWithText("Ask").performClick()
        screen.waitUntil(15_000) { screen.onAllNodes(hasSetTextAction()).fetchSemanticsNodes().isNotEmpty() }
        grip(isFolded = false).performClick()
        screen.waitUntil(15_000) { screen.onAllNodes(hasSetTextAction()).fetchSemanticsNodes().isEmpty() }
        grip(isFolded = true).assertExists()
    }

    /** A story that is longer than the panel, in the large text. */
    private fun openLongStory() {
        openMap()
        app.http.addFirst(HttpAnswer(404, ""))
        screen.onNodeWithText("Old mill").performScrollTo().performClick()
        waitFor("There is no introduction right now. You can still listen.")
        val text = (1..30).joinToString(" ") { "This is sentence number $it about the old mill by the river." }
        app.http.add(HttpAnswer(200, """{"query":{"pages":[{"pageid":9,"title":"Old mill","extract":"$text"}]}}"""))
        screen.onNodeWithText("Listen").performClick()
        waitForStory("Old mill")
        waitFor("Read along")
    }

    private fun smaller() = screen.onNodeWithContentDescription("Smaller text, more map")

    private fun hasButton(description: String) = screen.onAllNodes(hasContentDescription(description)).fetchSemanticsNodes().isNotEmpty()

    private fun waitForSize(isLarge: Boolean) {
        screen.waitUntil(15_000) {
            shadowOf(app.mainLooper).idleFor(Duration.ofMillis(10))
            hasButton("Smaller text, more map") == isLarge
        }
        screen.waitForIdle()
    }

    private fun keepsScreenOn(): Boolean {
        var isOn = false
        fun View.any(): Boolean = keepScreenOn || this is ViewGroup && (0 until childCount).any { getChildAt(it).any() }
        scenario!!.onActivity { isOn = it.window.decorView.any() }
        return isOn
    }

    @Test
    @Config(qualifiers = "w390dp-h844dp-xhdpi")
    fun `Read along makes the panel high with a strip of the map, and everything comes back`() {
        // For the button that finds toilets. It knows nothing about the mill.
        app.keys.save(AiService.Geoapify.name, null, ApiKey.of("not-a-real-key-1234")!!)
        app.http.otherwise = { url -> HttpAnswer(404, "").takeIf { "geoapify" in url } }
        openLongStory()
        fun edge() = map.fetchSemanticsNode().boundsInRoot.bottom
        val half = edge()
        assertFalse(keepsScreenOn())
        screen.onNodeWithText("Read along").performClick()
        waitForSize(isLarge = true)
        assertTrue(edge() < half * 0.65f, "${edge()} and $half")
        assertTrue(keepsScreenOn(), "screen")
        // These stay, and the others have no room.
        for (button in listOf("Pause", "Ask")) screen.onNodeWithText(button).assertIsDisplayed()
        screen.onNodeWithContentDescription("Take a photo").assertIsDisplayed()
        assertTrue(hasButton("Toilets, water, pharmacies and more nearby"))
        for (button in listOf("Global settings", "Profiles", "Search a place or a town", "Zoom in")) assertFalse(hasButton(button), button)
        screen.onNodeWithText("Read along").assertDoesNotExist()
        // A pause keeps it, but the screen may go dark.
        screen.onNodeWithText("Pause").performClick()
        waitForStory("Old mill", isPaused = true)
        screen.waitForIdle()
        smaller().assertExists()
        assertFalse(keepsScreenOn())
        smaller().performClick()
        waitForSize(isLarge = false)
        assertEquals(half, edge(), 2f)
        assertTrue(hasButton("Global settings"))
        screen.onNodeWithText("Read along").assertExists()
        app.storyTeller.stop()
    }

    @Test
    @Config(qualifiers = "w390dp-h844dp-xhdpi")
    fun `the grip and the way back lead out of reading, and a pull upwards into it`() {
        openLongStory()
        grip(isFolded = false).performTouchInput { swipeUp(centerY, centerY - 150.dp.toPx(), 600) }
        waitForSize(isLarge = true)
        smaller().performTouchInput { swipeDown(centerY, centerY + 150.dp.toPx(), 600) }
        waitForSize(isLarge = false)
        grip(isFolded = false).assertExists()
        screen.onNodeWithText("Read along").performClick()
        waitForSize(isLarge = true)
        scenario!!.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        waitForSize(isLarge = false)
        // A new message is in the small panel, so it has to be seen.
        screen.onNodeWithText("Read along").performClick()
        waitForSize(isLarge = true)
        app.usage.alerts.raise(AiService.Claude, AlertKind.Costs)
        waitForSize(isLarge = false)
        // The place is still open.
        screen.onNodeWithText("Read along").assertExists()
        app.storyTeller.stop()
    }

    @Test
    @Config(qualifiers = "w390dp-h844dp-xhdpi")
    fun `a question makes the panel small, and the end of the story too`() {
        openLongStory()
        screen.onNodeWithText("Read along").performClick()
        waitForSize(isLarge = true)
        screen.onNodeWithText("Ask").performClick()
        screen.waitUntil(15_000) { screen.onAllNodes(hasSetTextAction()).fetchSemanticsNodes().isNotEmpty() }
        waitForSize(isLarge = false)
        screen.onNodeWithText("Read along").assertDoesNotExist()
        screen.onNodeWithContentDescription("Back from the questions").performClick()
        // Back to the story means back to its large text.
        waitForSize(isLarge = true)
        app.storyTeller.stop()
        waitForSize(isLarge = false)
        screen.onNodeWithText("Listen").performClick()
        waitForStory("Old mill")
        waitFor("Read along")
        screen.onNodeWithText("Read along").assertExists()
        assertFalse(hasButton("Smaller text, more map"))
        app.storyTeller.stop()
    }

    @Test
    @OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)
    @Config(qualifiers = "w390dp-h844dp-xhdpi")
    fun `a place is pulled up to read it without a story, and Listen goes on there`() {
        openMap()
        fun edge() = map.fetchSemanticsNode().boundsInRoot.bottom
        fun pullUp() {
            grip(isFolded = false).performTouchInput { swipeUp(centerY, centerY - 150.dp.toPx(), 600) }
            waitForSize(isLarge = true)
        }
        // The list has nothing to read, so it stays where it is.
        val half = edge()
        grip(isFolded = false).performTouchInput { swipeUp(centerY, centerY - 150.dp.toPx(), 600) }
        screen.waitForIdle()
        assertEquals(half, edge(), 2f)
        app.http.addFirst(HttpAnswer(404, ""))
        screen.onNodeWithText("Old mill").performScrollTo().performClick()
        waitFor("There is no introduction right now. You can still listen.")
        pullUp()
        assertTrue(edge() < half * 0.65f, "${edge()} and $half")
        // The picture with its buttons, the text, and the big buttons.
        for (text in listOf("Google Maps", "There is no introduction right now. You can still listen.", "Listen", "Ask")) screen.onNodeWithText(text).assertIsDisplayed()
        assertFalse(keepsScreenOn())
        scenario!!.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        waitForSize(isLarge = false)
        screen.onNodeWithText("Google Maps").assertExists()
        // TalkBack can't pull.
        grip(isFolded = false).performCustomAccessibilityActionWithLabel("Larger panel, for reading")
        waitForSize(isLarge = true)
        // Closed while it is high, the next place begins small.
        screen.onNodeWithContentDescription("Back").performClick()
        waitForSize(isLarge = false)
        app.http.addFirst(HttpAnswer(404, ""))
        screen.onNodeWithText("Old mill").performScrollTo().performClick()
        waitFor("There is no introduction right now. You can still listen.")
        assertFalse(hasButton("Smaller text, more map"))
    }

    @Test
    @Config(qualifiers = "w390dp-h844dp-xhdpi")
    fun `Listen in the high panel goes on with the large text of the story`() {
        // The message that there is no key for an AI comes with the first story, and it makes the panel small.
        openLongStory()
        app.storyTeller.stop()
        waitFor("Listen")
        grip(isFolded = false).performTouchInput { swipeUp(centerY, centerY - 150.dp.toPx(), 600) }
        waitForSize(isLarge = true)
        screen.onNodeWithText("Google Maps").assertIsDisplayed()
        screen.onNodeWithText("Listen").performClick()
        waitForStory("Old mill")
        screen.waitUntil(15_000) {
            shadowOf(app.mainLooper).idleFor(Duration.ofMillis(10))
            screen.onAllNodes(hasText("Google Maps")).fetchSemanticsNodes().isEmpty()
        }
        assertTrue(hasButton("Smaller text, more map"))
        assertTrue(keepsScreenOn())
        app.storyTeller.stop()
        waitForSize(isLarge = false)
    }

    @Test
    fun `a new warning opens the panel`() {
        openMap()
        grip(isFolded = false).performClick()
        waitForPanel(isFolded = true)
        app.usage.alerts.raise(AiService.Claude, AlertKind.Costs)
        waitForPanel(isFolded = false)
    }

    @Test
    fun `without GPS for a while, the places stay in the list`() {
        openMap()
        shadowOf(app.mainLooper).idleFor(Duration.ofSeconds(70))
        waitFor("No position")
        screen.onNodeWithText("Old mill").assertExists()
    }
}
