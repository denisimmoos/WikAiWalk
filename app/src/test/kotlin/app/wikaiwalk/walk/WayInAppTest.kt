package app.wikaiwalk.walk

import android.Manifest.permission.ACCESS_COARSE_LOCATION
import android.Manifest.permission.ACCESS_FINE_LOCATION
import android.Manifest.permission.ACTIVITY_RECOGNITION
import android.content.Context
import android.content.Intent
import android.location.Location
import android.location.LocationManager
import android.os.SystemClock
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import app.wikaiwalk.MainActivity
import app.wikaiwalk.WorldApplication
import app.wikaiwalk.core.ai.AiService
import app.wikaiwalk.core.ai.ApiKey
import app.wikaiwalk.core.location.Distances
import app.wikaiwalk.core.voice.StoryState
import app.wikaiwalk.core.walk.FakeVibrator
import app.wikaiwalk.core.walk.TourPhase
import app.wikaiwalk.map.FakeLanguageMaps
import app.wikaiwalk.map.MapViewModel
import app.wikaiwalk.openSettings
import app.wikaiwalk.core.photo.NewPhoto
import app.wikaiwalk.photo.FakePhotoFiles
import app.wikaiwalk.voice.SilentVoice
import java.time.Duration
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLog

class WayApplication : WorldApplication() {
    override val photoFiles = FakePhotoFiles()
    override val vibrator = FakeVibrator()
    override val languageMaps = FakeLanguageMaps()
}

/** The way that is drawn, the history, the postcard, and the last minutes of a tour. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [31, 37], application = WayApplication::class, qualifiers = "w390dp-h844dp-xhdpi")
class WayInAppTest {
    @get:Rule
    val screen = createEmptyComposeRule()

    private val app: WayApplication = ApplicationProvider.getApplicationContext()
    private val locationManager = app.getSystemService(Context.LOCATION_SERVICE) as LocationManager
    private var scenario: ActivityScenario<MainActivity>? = null

    @After
    fun close() {
        app.tour.end()
        app.way.throwAway()
        scenario?.close()
    }

    private fun open(vararg granted: String = arrayOf(ACCESS_FINE_LOCATION, ACCESS_COARSE_LOCATION), countsSteps: Boolean? = false) {
        app.phoneVoice.millisPerPart = SilentVoice.LONG
        app.settings.change { copy(global = global.copy(countsSteps = countsSteps)) }
        shadowOf(app).grantPermissions(*granted)
        shadowOf(locationManager).setLocationEnabled(true)
        shadowOf(locationManager).setProviderEnabled(LocationManager.FUSED_PROVIDER, true)
        scenario = ActivityScenario.launch(MainActivity::class.java)
        walkTo(-1.9)
        waitFor("Sight 43300 -1900")
    }

    private fun walkTo(east: Double) {
        shadowOf(app.mainLooper).idleFor(Duration.ofSeconds(3))
        shadowOf(locationManager).simulateLocation(
            Location(LocationManager.FUSED_PROVIDER).apply {
                latitude = 43.3
                longitude = east
                accuracy = 5f
                time = app.wallClock.epochMillis()
                elapsedRealtimeNanos = SystemClock.elapsedRealtimeNanos()
            },
        )
    }

    /** About 160 m, with small steps as in real life. */
    private fun walkAlong() = repeat(11) {
        shadowOf(app.mainLooper).idleFor(Duration.ofSeconds(8))
        walkTo(-1.9 + it * 0.0002)
    }

    private fun waitUntil(what: String, isTrue: () -> Boolean) {
        try {
            screen.waitUntil(20_000) {
                shadowOf(app.mainLooper).idleFor(Duration.ofMillis(10))
                isTrue()
            }
        } catch (e: Throwable) {
            val texts = screen.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Text)).fetchSemanticsNodes().map { it.config[SemanticsProperties.Text].joinToString() }
            throw AssertionError("Not: $what. There is $texts, ${app.storyTeller.state.value}, ${app.tour.state.value}, ${app.way.state.value}, ${ShadowLog.getLogsForTag("TourViewModel").map { it.msg + it.throwable?.stackTraceToString() }}", e)
        }
    }

    private fun waitFor(text: String) = waitUntil(text) { isThere(text) }
    private fun isThere(text: String) = screen.onAllNodes(hasText(text)).fetchSemanticsNodes().isNotEmpty()
    private fun has(label: String) = screen.onAllNodes(hasContentDescription(label, substring = true)).fetchSemanticsNodes().isNotEmpty()
    private fun icon(label: String) = screen.onNodeWithContentDescription(label, substring = true)
    private fun tap(text: String) = screen.onNodeWithText(text).performScrollTo().performClick()
    private fun draw() {
        icon("Draw my way").performClick()
        waitUntil("it draws") { app.way.state.value.isByHand }
        walkAlong()
        waitUntil("a way") { app.way.state.value.isLongEnough }
    }

    private fun history() {
        icon("Your places").performClick()
        waitFor("Tours")
        screen.onNodeWithText("Tours").performClick()
    }

    @Test
    fun `the feet draw the way, the second tap asks, and the walk is in the history`() {
        open()
        draw()
        waitUntil("how far") { has("Stop drawing my way") && isThere("0.2 km") }
        icon("Stop drawing").performClick()
        waitFor("Keep this way?")
        screen.onNodeWithText("Save").performScrollTo().performClick()
        waitFor("Saved in your tours")
        val kept = app.tours.all.value.single()
        assertFalse(kept.isAutomatic)
        assertNull(kept.name)
        assertNull(app.way.state.value.tour)
        assertTrue(has("Draw my way"))
        history()
        waitFor("Share as a postcard")
        assertTrue(has("Map of the tour"))
    }

    @Test
    fun `a way can be thrown away, and Undo brings the question back`() {
        open()
        draw()
        icon("Stop drawing").performClick()
        waitFor("Throw away")
        tap("Throw away")
        waitFor("Way thrown away")
        assertTrue(app.tours.all.value.isEmpty())
        screen.onNodeWithText("Undo").performClick()
        waitFor("Keep this way?")
        tap("Walk on")
        waitUntil("it goes on") { app.way.state.value.isByHand && !isThere("Keep this way?") }
    }

    @Test
    fun `too short a way can't be saved`() {
        open()
        icon("Draw my way").performClick()
        waitUntil("the button") { has("Stop drawing") }
        icon("Stop drawing").performClick()
        waitFor("This way is too short to save. Walk on, or throw it away.")
        assertFalse(isThere("Save"))
    }

    @Test
    fun `a story that the user starts on the way is a place of the walk, with its time`() {
        open()
        icon("Draw my way").performClick()
        tap("Sight 43300 -1900")
        waitFor("Listen")
        val before = app.wallClock.epochMillis()
        screen.onNodeWithText("Listen").performClick()
        waitUntil("the place") { app.way.state.value.tour?.stops?.size == 1 }
        assertTrue(assertNotNull(app.way.state.value.tour!!.stops.single().heardAtMillis) in before..app.wallClock.epochMillis())
        app.storyTeller.stop()
    }

    @Test
    fun `the steps are asked for once, and counted after a yes`() {
        open(ACCESS_FINE_LOCATION, ACCESS_COARSE_LOCATION, ACTIVITY_RECOGNITION, countsSteps = null)
        app.stepSource.count.value = 1_000
        icon("Draw my way").performClick()
        waitFor("Count your steps too?")
        tap("Count my steps")
        waitUntil("yes") { app.settings.user.value.global.countsSteps == true && !isThere("Count your steps too?") }
        shadowOf(app.mainLooper).idleFor(Duration.ofSeconds(1))
        app.stepSource.count.value = 1_120
        waitUntil("the steps") { app.way.state.value.tour?.steps == 120 }
    }

    @Test
    fun `the feet need the exact position`() {
        app.settings.change { copy(global = global.copy(countsSteps = false)) }
        shadowOf(app).grantPermissions(ACCESS_COARSE_LOCATION)
        shadowOf(locationManager).setLocationEnabled(true)
        scenario = ActivityScenario.launch(MainActivity::class.java)
        waitUntil("the button") { has("Draw my way") }
        icon("Draw my way").performClick()
        waitFor("Drawing your way needs your exact location")
        assertNull(app.way.state.value.tour)
        icon("Draw my way").performTouchInput { longClick() }
        waitFor("The automatic tour needs your exact location")
        assertFalse(app.tour.state.value.isOn)
    }

    @Test
    fun `holding the feet starts an automatic tour at the place where the user is`() {
        open()
        waitFor("Sight 43300 -1900")
        icon("Draw my way").performTouchInput { longClick() }
        waitUntil("the tour") { app.tour.state.value.isOn && has("Automatic tour") && !has("Draw my way") }
        walkTo(-1.9)
        waitUntil("the story") { (app.storyTeller.state.value as? StoryState.Speaking)?.article?.title == "Sight 43300 -1900" }
        assertTrue(app.way.state.value.tour!!.isAutomatic)
        app.tour.end()
    }

    @Test
    fun `a tour starts on the map that follows and turns, wherever the user has looked before`() {
        app.settings.change { copy(global = global.copy(turnsMap = false)) }
        open()
        tap("Sight 43300 -1899")
        waitFor("Listen")
        lateinit var map: MapViewModel
        scenario!!.onActivity {
            map = ViewModelProvider(it)[MapViewModel::class.java]
            map.look()
        }
        assertFalse(map.isFollowing)
        icon("Draw my way").performTouchInput { longClick() }
        waitUntil("the story") { (app.storyTeller.state.value as? StoryState.Speaking)?.article?.title == "Sight 43300 -1899" }
        waitUntil("the map") { map.isFollowing }
        assertTrue(app.settings.user.value.global.turnsMap)
        // The place that is told stays open.
        assertTrue(isThere("Sight 43300 -1899"))
        // During the tour, the user can still choose north.
        icon("Top of the map").performClick()
        assertFalse(app.settings.user.value.global.turnsMap)
        app.tour.end()
    }

    @Test
    fun `holding the feet takes the open place and the way that is drawn already`() {
        open()
        icon("Draw my way").performClick()
        waitUntil("the button") { has("Stop drawing") }
        val begun = app.way.state.value.tour!!.id
        tap("Sight 43300 -1899")
        waitFor("Listen")
        icon("Stop drawing").performTouchInput { longClick() }
        waitUntil("the story") { (app.storyTeller.state.value as? StoryState.Speaking)?.article?.title == "Sight 43300 -1899" }
        assertTrue(app.tour.state.value.isOn)
        assertEquals(begun, app.way.state.value.tour!!.id)
        assertTrue(app.way.state.value.tour!!.isAutomatic)
        assertFalse(isThere("Keep this way?"))
        app.tour.end()
    }

    /** [withWeather]: the guide speaks of it first. */
    private fun startTour(withWeather: Boolean = false) {
        app.settings.change { copy(global = global.copy(tourMinutes = 15)) }
        open()
        tap("Sight 43300 -1900")
        waitFor("Hold Listen for an automatic tour.")
        assertTrue(has("Draw my way"))
        // The guide has only one sentence.
        if (withWeather) app.phoneVoice.millisPerPart = 5_000
        screen.onNodeWithText("Listen").performTouchInput { longClick() }
        if (withWeather) {
            // The card of the place is still open, so the screen doesn't show it.
            waitUntil("the guide") { app.tour.state.value.isSpeaking }
            waitUntil("the end of its words") { !app.tour.state.value.isSpeaking }
            app.phoneVoice.millisPerPart = SilentVoice.LONG
        }
        waitUntil("the story") { app.storyTeller.state.value is StoryState.Speaking }
        assertFalse(has("Draw my way"))
    }

    private fun finishStory() {
        app.storyTeller.finish()
        waitUntil("the end") { app.storyTeller.state.value !is StoryState.Speaking }
    }

    @Test
    fun `the feet stay after a tour was stopped, and a tap draws a new way`() {
        startTour()
        icon("Your way is being drawn").performTouchInput { longClick() }
        waitFor("Automatic tour stopped")
        assertTrue(has("Draw my way"))
        assertEquals(TourPhase.Stopped, app.tour.state.value.phase)
        val stopped = app.way.state.value.tour!!.id
        icon("Draw my way").performClick()
        waitUntil("the new way") { app.way.state.value.isByHand && has("Stop drawing") }
        assertTrue(app.way.state.value.tour!!.id != stopped)
        assertTrue(app.tours.all.value.any { it.id == stopped })
        assertFalse(isThere("Automatic tour stopped"))
        // What is left of the undo doesn't end the new way.
        shadowOf(app.mainLooper).idleFor(Duration.ofSeconds(31))
        assertTrue(app.way.state.value.isByHand)
    }

    @Test
    fun `a new way after a tour is never lost to its last page`() {
        startTour()
        app.tour.end()
        waitFor("That was your tour!")
        // From there to a place, and with the feet on the map to a new way.
        tap("Sight 43300 -1900")
        waitUntil("the map") { has("Draw my way") }
        icon("Draw my way").performClick()
        waitUntil("the new way") { app.way.state.value.isByHand }
        screen.onNodeWithContentDescription("Back").performClick()
        waitFor("Places around you")
        assertFalse(isThere("That was your tour!"))
        assertTrue(app.way.state.value.isByHand)
    }

    @Test
    fun `holding the feet right after a tour was stopped starts a new one`() {
        startTour()
        icon("Your way is being drawn").performTouchInput { longClick() }
        waitFor("Automatic tour stopped")
        val stopped = app.way.state.value.tour!!.id
        icon("Draw my way").performTouchInput { longClick() }
        waitUntil("the new tour") { app.tour.state.value.phase == TourPhase.Running && app.storyTeller.state.value is StoryState.Speaking }
        assertTrue(app.way.state.value.tour!!.id != stopped)
        shadowOf(app.mainLooper).idleFor(Duration.ofSeconds(31))
        assertEquals(TourPhase.Running, app.tour.state.value.phase)
        app.tour.end()
    }

    @Test
    fun `during the last story, plus is there at once, and two taps give 20 minutes`() {
        startTour()
        assertFalse(has("10 more minutes"))
        finishStory()
        shadowOf(app.mainLooper).idleFor(Duration.ofSeconds(9 * 60 + 40))
        // The next place comes before the guide can ask.
        walkTo(-1.899)
        waitUntil("the next story") { app.storyTeller.state.value is StoryState.Speaking }
        // The voice needs real time to write its files.
        repeat(25) {
            shadowOf(app.mainLooper).idleFor(Duration.ofSeconds(1))
            Thread.sleep(20)
        }
        waitUntil("plus") { has("10 more minutes") }
        waitFor("5 min left. Tap + for 10 more.")
        icon("10 more minutes").performClick()
        icon("10 more minutes").performClick()
        waitFor("+20 min added")
        icon("10 minutes less").performClick()
        waitFor("+10 min added")
        assertEquals(10, app.tour.state.value.addedMinutes)
    }

    @Test
    fun `without a story the guide asks, and a no is enough`() {
        startTour()
        finishStory()
        shadowOf(app.mainLooper).idleFor(Duration.ofSeconds(10 * 60 + 5))
        waitFor("The guide says")
        waitFor("10 more minutes")
        assertTrue(app.guide.text.value.isNotBlank())
        assertTrue(app.vibrator.felt.isNotEmpty() || app.tour.state.value.isSpeaking)
        tap("No, end the tour in 5 min")
        waitUntil("the question is gone") { !isThere("The guide says") }
        assertEquals(TourPhase.Running, app.tour.state.value.phase)
        assertTrue(has("10 more minutes"))
    }

    @Test
    fun `after the tour, the user can walk on, and it stays one tour`() {
        startTour()
        finishStory()
        walkAlong()
        app.tour.end()
        waitFor("That was your tour!")
        waitFor("Saved in your tours")
        tap("Walk on for 10 minutes")
        waitUntil("it goes on") { app.tour.state.value.phase == TourPhase.Running }
        waitFor("Walk where you like")
        app.tour.end()
        waitFor("That was your tour!")
        assertEquals(1, app.tours.all.value.size)
    }

    @Test
    fun `the postcard of a tour goes to other apps with its links`() {
        app.keys.save(AiService.OpenWeather.name, null, ApiKey.of("not-a-real-key-1234")!!)
        startTour(withWeather = true)
        finishStory()
        walkAlong()
        app.tour.end()
        waitFor("That was your tour!")
        val tour = app.tours.all.value.first()
        app.photos.add(listOf(NewPhoto("content://media/1.jpg", tour.startedAtMillis + 1, isOwn = true)), null)
        assertEquals(1, tour.photosOf(app.photos.all.value).size)
        tap("Share as a postcard")
        waitFor("Your postcard")
        waitUntil("the picture") { has("Postcard") }
        // The weather of that day stays with its places, so a postcard of next week still has it.
        assertEquals(804, app.tours.all.value.first().stops.first().weather?.code)
        waitFor("Links to the places")
        // Only the postcard of a walk has some.
        assertFalse(isThere("My photos"))
        tap("The way I walked")
        // Only the picture that the user sees can be sent.
        waitFor("Send")
        app.photoFiles.hasSpaceForPostcards = false
        screen.onNodeWithText("Send").performClick()
        // The phone was full, and the user has made room.
        waitFor("Try again")
        app.photoFiles.hasSpaceForPostcards = true
        tap("Try again")
        waitUntil("no message") { !isThere("Try again") }
        waitFor("Send")
        screen.onNodeWithText("Send").performClick()
        waitUntil("sent") { app.photoFiles.shared.isNotEmpty() }
        var menu: Intent? = null
        waitUntil("the menu") {
            // The screen opens it, so it has to come to rest first. Other things, such as a permission, may have been asked before.
            screen.waitForIdle()
            menu = menu ?: generateSequence { shadowOf(app).nextStartedActivity }.firstOrNull { it.action == Intent.ACTION_CHOOSER }
            menu != null
        }
        val sent = menu!!.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)!!
        val text = sent.getStringExtra(Intent.EXTRA_TEXT)!!
        assertTrue("1. Sight 43300 -1900\nhttps://" in text, text)
        assertEquals(1200, app.photoFiles.shared.first().width)
    }

    @Test
    fun `a tour gets another name, and is deleted with an undo`() {
        startTour()
        finishStory()
        app.tour.end()
        waitFor("That was your tour!")
        screen.onAllNodesWithContentDescription("Close").onFirst().performClick()
        waitFor("Places around you")
        history()
        waitFor("Share as a postcard")
        icon("Delete").performClick()
        waitFor("Tour deleted")
        assertTrue(app.tours.all.value.isEmpty())
        screen.onNodeWithText("Undo").performClick()
        waitFor("Share as a postcard")
        icon("Map of the tour").performClick()
        waitUntil("the page of the tour") { screen.onAllNodes(hasText("Heard at", substring = true)).fetchSemanticsNodes().isNotEmpty() }
        icon("Change the name").assertIsDisplayed()
    }

    @Test
    fun `miles are a setting for the whole app`() {
        open()
        assertTrue(screen.onAllNodes(hasText(" m,", substring = true)).fetchSemanticsNodes().isNotEmpty())
        screen.openSettings("Places and internet")
        tap("Distances")
        waitFor("For example 750 ft and 0.7 mi")
        tap("Miles")
        assertEquals(Distances.Miles, app.settings.user.value.global.distances)
        screen.onAllNodesWithContentDescription("Close").onFirst().performClick()
        waitUntil("feet") { screen.onAllNodes(hasText(" ft,", substring = true)).fetchSemanticsNodes().isNotEmpty() }
    }
}
