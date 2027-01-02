package app.wikaiwalk.walk

import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.hasSetTextAction
import android.view.MotionEvent
import android.Manifest.permission.ACCESS_COARSE_LOCATION
import android.Manifest.permission.ACCESS_FINE_LOCATION
import android.content.Context
import android.location.Location
import android.location.LocationManager
import android.os.SystemClock
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import app.wikaiwalk.MainActivity
import app.wikaiwalk.WorldApplication
import app.wikaiwalk.core.ai.AiService
import app.wikaiwalk.core.ai.ApiKey
import app.wikaiwalk.core.voice.AnswerPhase
import app.wikaiwalk.core.voice.Quiet
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.click
import kotlinx.coroutines.CompletableDeferred
import app.wikaiwalk.core.location.LocationPermission
import app.wikaiwalk.core.voice.StoryState
import app.wikaiwalk.core.walk.TourPhase
import app.wikaiwalk.core.walk.TourVisit
import app.wikaiwalk.core.weather.Degrees
import app.wikaiwalk.map.MapViewModel
import app.wikaiwalk.openSettings
import app.wikaiwalk.voice.SilentVoice
import java.time.Duration
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** A walk along sights that stand 80 m apart, the first one at 43.300, -1.900. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [31, 37], application = WorldApplication::class, qualifiers = "w390dp-h844dp-xhdpi")
class TourInAppTest {
    @get:Rule
    val screen = createEmptyComposeRule()

    private val app: WorldApplication = ApplicationProvider.getApplicationContext()
    private val locationManager = app.getSystemService(Context.LOCATION_SERVICE) as LocationManager
    private var scenario: ActivityScenario<MainActivity>? = null

    @After
    fun close() {
        app.tour.end()
        scenario?.close()
    }

    private fun open(vararg granted: String = arrayOf(ACCESS_FINE_LOCATION, ACCESS_COARSE_LOCATION)) {
        app.phoneVoice.millisPerPart = SilentVoice.LONG
        // Without the question about the steps, which has its own test.
        app.settings.change { copy(global = global.copy(countsSteps = false)) }
        shadowOf(app).grantPermissions(*granted)
        shadowOf(locationManager).setLocationEnabled(true)
        shadowOf(locationManager).setProviderEnabled(LocationManager.FUSED_PROVIDER, true)
        scenario = ActivityScenario.launch(MainActivity::class.java)
    }

    private fun walkTo(east: Double) {
        // GPS reports every two seconds.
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

    private fun waitUntil(what: String, isTrue: () -> Boolean) {
        try {
            screen.waitUntil(20_000) {
                shadowOf(app.mainLooper).idleFor(Duration.ofMillis(10))
                isTrue()
            }
        } catch (e: Throwable) {
            val texts = screen.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Text)).fetchSemanticsNodes().map { it.config[SemanticsProperties.Text].joinToString() }
            throw AssertionError("Not: $what. There is $texts, ${app.storyTeller.state.value}, ${app.tour.state.value}", e)
        }
    }

    private fun waitFor(text: String) = waitUntil(text) { isThere(text) }
    private fun isThere(text: String) = screen.onAllNodes(hasText(text)).fetchSemanticsNodes().isNotEmpty()
    private fun waitForStory(title: String) = waitUntil("story $title") { (app.storyTeller.state.value as? StoryState.Speaking)?.article?.title == title }
    /** The words are on the screen before the voice has them. A longer voice for the story would make the guide speak for a minute. */
    private fun waitForGuideVoice() = waitUntil("the voice of the guide") { app.phoneVoice.spoken.isNotEmpty() }
    private fun has(label: String) = screen.onAllNodesWithContentDescription(label).fetchSemanticsNodes().isNotEmpty()
    private fun icon(label: String) = screen.onNodeWithContentDescription(label, substring = true)
    private fun finishStory() {
        fun spoken() = (app.storyTeller.state.value as? StoryState.Speaking)?.article?.key
        val finished = spoken()
        app.storyTeller.finish()
        // On a slow computer, the next story may already have begun.
        waitUntil("the end") { spoken() == null || spoken() != finished }
    }

    /** [withWeather]: the guide speaks of it first. */
    private fun begin(withWeather: Boolean = false) {
        open()
        walkTo(-1.9)
        waitFor("Sight 43300 -1900")
        screen.onNodeWithText("Sight 43300 -1900").performScrollTo().performClick()
        waitFor("Hold Listen for an automatic tour.")
        // The guide has only one sentence.
        if (withWeather) app.phoneVoice.millisPerPart = 5_000
        screen.onNodeWithText("Listen").performTouchInput { longClick() }
        if (withWeather) {
            // The card of the place is still open, so the screen doesn't show it.
            waitUntil("the guide") { app.tour.state.value.isSpeaking }
            waitUntil("the end of its words") { !app.tour.state.value.isSpeaking }
            app.phoneVoice.millisPerPart = SilentVoice.LONG
        }
        waitForStory("Sight 43300 -1900")
        // With a key, it begins a moment later. The card only closes after a story that the screen has shown.
        waitUntil("the button to skip it") { screen.onAllNodesWithContentDescription("Skip this story").fetchSemanticsNodes().isNotEmpty() }
    }

    @Test
    fun `holding Listen starts a tour, and the next place opens and speaks by itself`() {
        begin()
        icon("Automatic tour, 60 min left").assertIsDisplayed()
        assertFalse(isThere("Listen"))
        assertFalse(isThere("Hold Listen for an automatic tour."))
        // Between two sights, 40 m from the next one, while the first story still runs.
        walkTo(-1.8993)
        waitFor("Next: Sight 43300 -1899, when this story is over.")
        assertEquals("Sight 43300 -1900", (app.storyTeller.state.value as StoryState.Speaking).article.title)
        walkTo(-1.9)
        finishStory()
        waitFor("Walk where you like")
        icon("Automatic tour").assertIsDisplayed()
        assertEquals(0, screen.onAllNodes(SemanticsMatcher.expectValue(SemanticsProperties.ContentDescription, listOf("Skip this story"))).fetchSemanticsNodes().size)
        waitFor("Already on this tour")
        waitUntil("heard") { app.yourPlaces.places.value.any { it.heardAtMillis != null && it.article.title == "Sight 43300 -1900" } }
        walkTo(-1.899)
        waitForStory("Sight 43300 -1899")
        waitUntil("its card") { app.tour.state.value.stops.size == 2 && isThere("Sight 43300 -1899") && !isThere("Walk where you like") }
    }

    @Test
    fun `between two stories, the card of a place doesn't offer another tour`() {
        begin()
        finishStory()
        waitFor("Walk where you like")
        screen.onAllNodes(hasText("Sight 43300 -1899")).onFirst().performScrollTo().performClick()
        waitUntil("the card") { !isThere("Walk where you like") && isThere("Sight 43300 -1899") }
        icon("Automatic tour").assertIsDisplayed()
        assertFalse(isThere("Hold Listen for an automatic tour."))
    }

    @Test
    fun `the small button skips a story, and the place is not in Heard`() {
        begin()
        icon("Skip this story").performClick()
        waitFor("Walk where you like")
        waitFor("Skipped")
        assertEquals(TourVisit.Skipped, app.tour.state.value.stops.single().visit)
        assertTrue(app.yourPlaces.places.value.none { it.heardAtMillis != null })
        assertTrue(app.heard.keys.value.isEmpty())
        assertEquals(TourPhase.Running, app.tour.state.value.phase)
    }

    @Test
    fun `a tap on the clock makes a pause, also between two places`() {
        begin()
        icon("Automatic tour, 60 min left").performClick()
        waitFor("Paused. The clock waits too.")
        assertTrue(app.storyTeller.state.value is StoryState.Paused)
        icon("Automatic tour, paused").performClick()
        waitForStory("Sight 43300 -1900")
        finishStory()
        waitFor("Walk where you like")
        icon("left. Pause").performClick()
        waitFor("Paused. The clock waits too.")
        walkTo(-1.899)
        shadowOf(app.mainLooper).idleFor(Duration.ofSeconds(5))
        assertFalse(app.storyTeller.state.value is StoryState.Speaking)
        icon("Automatic tour, paused").performClick()
        walkTo(-1.8991)
        waitForStory("Sight 43300 -1899")
    }

    @Test
    fun `holding the clock stops the tour, Undo brings it back, and without it Listen is there again`() {
        begin()
        icon("left. Pause").performTouchInput { longClick() }
        waitFor("Automatic tour stopped")
        waitFor("Listen")
        screen.onNodeWithText("Undo").performClick()
        waitForStory("Sight 43300 -1900")
        icon("left. Pause").performSemanticsAction(SemanticsActions.OnLongClick) // As TalkBack does it.
        waitFor("Automatic tour stopped")
        waitUntil("the undo is over") { app.tour.state.value.phase == TourPhase.Over }
        waitFor("That was your tour!")
        assertEquals(StoryState.Idle, app.storyTeller.state.value)
        assertFalse(isThere("Automatic tour stopped"))
        screen.onAllNodesWithContentDescription("Close").onFirst().performClick()
        waitFor("Places around you")
    }

    @Test
    fun `when the time is up, a page shows the places of the tour`() {
        app.settings.change { copy(global = global.copy(tourMinutes = 15)) }
        begin()
        finishStory()
        waitFor("Walk where you like")
        shadowOf(app.mainLooper).idleFor(Duration.ofMinutes(16))
        waitFor("That was your tour!")
        waitUntil("the figures") { app.tours.all.value.single().minutes in 15..16 }
        waitFor("Saved in your tours")
        assertFalse(isThere("Walk where you like"))
        screen.onAllNodesWithContentDescription("Close").onFirst().performClick()
        waitFor("Places around you")
    }

    @Test
    fun `a tour can be deleted on its last page, Undo shows it again, and its places stay in Heard`() {
        begin()
        finishStory()
        waitFor("Walk where you like")
        app.tour.end()
        waitFor("That was your tour!")
        val saved = app.tours.all.value.single()
        screen.onNodeWithText("Delete tour").performScrollTo().performClick()
        waitFor("Tour deleted")
        waitFor("Places around you")
        assertTrue(app.tours.all.value.isEmpty())
        screen.onNodeWithText("Undo").performClick()
        waitFor("That was your tour!")
        assertEquals(saved, app.tours.all.value.single())
        // It is a whole tour again, so the user can also walk on with it.
        screen.onNodeWithText("Walk on for 10 minutes").performScrollTo().performClick()
        waitUntil("the same tour") { app.tour.state.value.phase == TourPhase.Running }
        app.tour.end()
        waitFor("That was your tour!")
        assertEquals(saved.id, app.tours.all.value.single().id)
        screen.onNodeWithText("Delete tour").performScrollTo().performClick()
        waitFor("Places around you")
        shadowOf(app.mainLooper).idleFor(Duration.ofSeconds(10))
        waitUntil("the undo is over") { !isThere("Undo") }
        assertTrue(app.tours.all.value.isEmpty())
        assertTrue(app.yourPlaces.places.value.any { it.heardAtMillis != null && it.article.title == "Sight 43300 -1900" })
    }

    @Test
    fun `a guide without words in the language of the profile writes them, and the tour still ends`() {
        app.settings.change { copy(global = global.copy(tourMinutes = 15)) }
        begin()
        // Nobody can write its sentences, because there is no AI.
        app.settings.change { copy(profiles = profiles.map { it.copy(language = "de") }) }
        finishStory()
        waitFor("Walk where you like")
        shadowOf(app.mainLooper).idleFor(Duration.ofMinutes(30))
        waitFor("That was your tour!")
    }

    @Test
    fun `a new tour tells a place again that was heard before`() {
        begin()
        finishStory()
        waitFor("Walk where you like")
        app.tour.end()
        waitFor("That was your tour!")
        screen.onAllNodesWithContentDescription("Close").onFirst().performClick()
        waitFor("Places around you")
        screen.onAllNodes(hasText("Sight 43300 -1899")).onFirst().performScrollTo().performClick()
        waitFor("Hold Listen for an automatic tour.")
        screen.onNodeWithText("Listen").performTouchInput { longClick() }
        waitForStory("Sight 43300 -1899")
        walkTo(-1.9)
        finishStory()
        waitForStory("Sight 43300 -1900")
    }

    @Test
    fun `while the user writes a question, no other story begins`() {
        begin()
        screen.onNodeWithText("Ask").performClick()
        waitUntil("the clock waits") { app.tour.state.value.phase == TourPhase.Paused }
        // The guide says that the tour goes on.
        app.phoneVoice.millisPerPart = 200
        screen.onNodeWithText("Back").performClick()
        waitUntil("the words of the guide") { app.questions.state.value.says != null }
        waitForStory("Sight 43300 -1900")
        app.phoneVoice.millisPerPart = SilentVoice.LONG
        screen.onNodeWithText("Ask").performClick()
        waitUntil("the field") { app.isAsking.value }
        app.tour.skip()
        walkTo(-1.899)
        shadowOf(app.mainLooper).idleFor(Duration.ofSeconds(3))
        assertFalse(app.storyTeller.state.value is StoryState.Speaking)
        screen.onNodeWithText("Back").performClick()
        walkTo(-1.8991)
        waitForStory("Sight 43300 -1899")
    }

    @Test
    fun `a story skipped in the notification while the questions are open doesn't stop the tour, and its card moves on`() {
        begin()
        screen.onNodeWithText("Ask").performClick()
        waitUntil("the clock waits") { app.tour.state.value.phase == TourPhase.Paused }
        waitUntil("the field") { app.isAsking.value }
        app.phoneVoice.millisPerPart = 200
        app.tour.skip()
        waitUntil("the silence") { app.questions.quiet.value == Quiet.Waiting }
        assertEquals("Sight 43300 -1900", app.questions.state.value.article?.title)
        walkTo(-1.899)
        // More time once, and then the way back.
        screen.mainClock.advanceTimeBy(10_500)
        waitUntil("no hurry") { app.questions.quiet.value == Quiet.Reminded && app.questions.state.value.says == null }
        screen.mainClock.advanceTimeBy(10_500)
        waitUntil("the questions are closed") { !app.isAsking.value }
        // They close while the guide still speaks. A longer voice now would make it speak for a minute.
        waitUntil("the end of the words") { app.questions.state.value.says == null }
        app.phoneVoice.millisPerPart = SilentVoice.LONG
        walkTo(-1.8991)
        waitForStory("Sight 43300 -1899")
        waitUntil("its card") { isThere("Sight 43300 -1899") }
        assertFalse(app.isAsking.value)
    }

    @Test
    fun `a question that was begun before the tour went on in the pocket is still about its place`() {
        begin()
        screen.onNodeWithText("Ask").performClick()
        waitUntil("the clock waits") { app.tour.state.value.phase == TourPhase.Paused }
        screen.onNode(hasSetTextAction()).performTextInput("Who built it?")
        scenario!!.moveToState(Lifecycle.State.CREATED)
        app.tour.skip()
        walkTo(-1.899)
        waitForStory("Sight 43300 -1899")
        scenario!!.moveToState(Lifecycle.State.RESUMED)
        waitFor("Ask about Sight 43300 -1900")
        screen.onNodeWithContentDescription("Send").performClick()
        waitUntil("the question") { app.questions.state.value.talk.isNotEmpty() }
        assertEquals("Sight 43300 -1900", app.questions.state.value.article?.title)
    }

    @Test
    fun `after a problem the story waits while the user reads, and then the questions close and the tour goes on`() {
        begin()
        fun touch(action: Int) = scenario!!.onActivity { it.dispatchTouchEvent(MotionEvent.obtain(0, 0, action, 1f, 1f, 0)) }
        fun ask() {
            screen.onNodeWithText("Ask").performClick()
            waitUntil("the clock waits") { app.tour.state.value.phase == TourPhase.Paused }
            assertFalse(has("Skip this story"), "It would cover the answers")
            screen.onNode(hasSetTextAction()).performTextInput("Who built it?")
            // Without a key there is no answer, and the guide leads back.
            app.phoneVoice.millisPerPart = 200
            screen.onNodeWithContentDescription("Send").performClick()
            waitUntil("the moment to read") { app.questions.quiet.value == Quiet.Answered }
        }
        fun goOn() {
            screen.mainClock.advanceTimeBy(10_500)
            waitForStory("Sight 43300 -1900")
            app.phoneVoice.millisPerPart = SilentVoice.LONG
            waitFor("Ask")
        }
        ask()
        goOn()
        assertFalse(app.isAsking.value)
        waitUntil("the button to skip it") { has("Skip this story") }
        touch(MotionEvent.ACTION_DOWN)
        ask()
        screen.mainClock.advanceTimeBy(30_000)
        assertTrue(app.isAsking.value)
        assertFalse(app.storyTeller.state.value is StoryState.Speaking)
        touch(MotionEvent.ACTION_CANCEL)
        goOn()
        walkTo(-1.899)
        finishStory()
        waitForStory("Sight 43300 -1899")
    }

    @Test
    fun `another page doesn't disturb the tour, and coming back shows the place of now`() {
        begin()
        icon("Global settings").performClick()
        finishStory()
        walkTo(-1.899)
        waitForStory("Sight 43300 -1899")
        screen.onAllNodesWithContentDescription("Close").onFirst().performClick()
        waitUntil("its card") { isThere("Sight 43300 -1899") && !isThere("Sight 43300 -1900") }
    }

    @Test
    fun `turning the phone keeps the tour and its card`() {
        begin()
        finishStory()
        waitFor("Walk where you like")
        scenario!!.recreate()
        waitFor("Walk where you like")
        walkTo(-1.899)
        waitForStory("Sight 43300 -1899")
        scenario!!.recreate()
        waitFor("Sight 43300 -1899")
        icon("Skip this story").assertIsDisplayed()
    }

    @Test
    fun `without the exact position, no tour begins`() {
        open()
        walkTo(-1.9)
        waitFor("Sight 43300 -1900")
        screen.onNodeWithText("Sight 43300 -1900").performScrollTo().performClick()
        waitFor("Listen")
        shadowOf(app).denyPermissions(ACCESS_FINE_LOCATION)
        scenario!!.moveToState(Lifecycle.State.STARTED).moveToState(Lifecycle.State.RESUMED)
        waitUntil("the button") {
            var isPrecise = true
            scenario!!.onActivity { isPrecise = it.model.state.value.permission == LocationPermission.Precise }
            !isPrecise && isThere("Listen")
        }
        screen.onNodeWithText("Listen").performTouchInput { longClick() }
        waitFor("The automatic tour needs your exact location")
        assertEquals(TourPhase.Off, app.tour.state.value.phase)
        assertEquals(StoryState.Idle, app.storyTeller.state.value)
    }

    @Test
    fun `the longest time is a setting`() {
        open()
        walkTo(-1.9)
        screen.openSettings("Tours")
        waitFor("Longest tour: 60 min")
        icon("Longest tour: 60 min").performScrollTo().performSemanticsAction(SemanticsActions.SetProgress) { it(90f) }
        waitFor("Longest tour: 90 min")
        assertEquals(90, app.settings.user.value.global.tourMinutes)
    }

    private fun map(block: (MapViewModel) -> Unit) = scenario!!.onActivity { block(it.map) }

    private fun isFollowing(): Boolean {
        var isFollowing = false
        map { isFollowing = it.isFollowing }
        return isFollowing
    }

    /** As with a finger: the map is moved, and then a pin is tapped. */
    @Test
    fun `after the questions about another place the screen goes back to the place of the story, and without one nothing goes back`() {
        open()
        walkTo(-1.9)
        waitFor("Sight 43300 -1900")
        // Nothing was told yet, so the guide only names the button.
        tapPin("Sight 43300 -1899")
        screen.onNodeWithText("Ask").performClick()
        app.phoneVoice.millisPerPart = 200
        screen.mainClock.advanceTimeBy(10_500)
        assertTrue("Listen" in app.questions.state.value.says.orEmpty())
        waitUntil("the end of its words") { app.questions.state.value.says == null }
        screen.mainClock.advanceTimeBy(30_000)
        assertEquals(null, app.questions.state.value.says)
        assertTrue(app.isAsking.value)
        screen.onNodeWithText("Back").performClick()
        app.phoneVoice.millisPerPart = SilentVoice.LONG
        tapPin("Sight 43300 -1900")
        screen.onNodeWithText("Listen").performClick()
        waitForStory("Sight 43300 -1900")
        tapPin("Sight 43300 -1899")
        app.phoneVoice.millisPerPart = 200
        screen.onNodeWithText("Ask").performClick()
        screen.mainClock.advanceTimeBy(10_500)
        waitUntil("the end of the reminder") { app.questions.state.value.says == null }
        screen.mainClock.advanceTimeBy(10_500)
        waitForStory("Sight 43300 -1900")
        map { assertEquals("Sight 43300 -1900", it.card?.place?.article?.title) }
        assertFalse(app.isAsking.value)
    }

    private fun tapPin(title: String) {
        map { it.look() }
        waitUntil("the pin $title") {
            var isThere = false
            map { isThere = it.places.any { place -> place.article.title == title } }
            isThere
        }
        map { model -> model.select(model.places.first { it.article.title == title }) }
    }

    @Test
    fun `a tapped place is told at once, then the map comes back and the story before goes on`() {
        begin()
        tapPin("Sight 43300 -1899")
        waitForStory("Sight 43300 -1899")
        assertFalse(isFollowing())
        assertEquals(listOf(TourVisit.Waiting, TourVisit.Now), app.tour.state.value.stops.map { it.visit })
        finishStory()
        waitForStory("Sight 43300 -1900")
        waitUntil("the own position") { isFollowing() }
        waitUntil("its card") { isThere("Sight 43300 -1900") && !isThere("Sight 43300 -1899") }
        finishStory()
        waitFor("Walk where you like")
        waitUntil("both on the tour") { app.way.state.value.tour?.stops?.map { it.article.title } == listOf("Sight 43300 -1900", "Sight 43300 -1899") }
        // It was heard, so another tap only opens it. Closing it brings the map back too.
        tapPin("Sight 43300 -1899")
        waitUntil("its card") { !isThere("Walk where you like") && isThere("Sight 43300 -1899") }
        assertFalse(app.storyTeller.state.value is StoryState.Speaking)
        screen.onAllNodesWithContentDescription("Back").onFirst().performClick()
        waitUntil("the own position") { isFollowing() }
        waitFor("Walk where you like")
    }

    @Test
    fun `the guide beside skip is only there for a tapped place, and a tap on it ends that one`() {
        begin()
        val guide = "Stop telling about this place"
        assertFalse(has(guide))
        tapPin("Sight 43300 -1899")
        waitForStory("Sight 43300 -1899")
        waitUntil("the guide") { has(guide) }
        icon(guide).performClick()
        waitForStory("Sight 43300 -1900")
        waitUntil("no guide") { !has(guide) }
        waitUntil("the own position") { isFollowing() }
        assertEquals(listOf(TourVisit.Now, TourVisit.Told), app.tour.state.value.stops.map { it.visit })
    }

    @Test
    fun `during a pause a tapped place only opens, and the clock tells it`() {
        begin()
        icon("left. Pause").performClick()
        waitFor("Paused. The clock waits too.")
        tapPin("Sight 43300 -1899")
        waitFor("Paused. Tap the clock to hear this place.")
        assertTrue(app.storyTeller.state.value is StoryState.Paused)
        icon("Automatic tour, paused").performClick()
        waitForStory("Sight 43300 -1899")
        finishStory()
        waitForStory("Sight 43300 -1900")
    }

    @Test
    fun `a tapped place comes also before a question that is still being written`() {
        begin()
        screen.onNodeWithText("Ask").performClick()
        waitUntil("the clock waits") { app.tour.state.value.phase == TourPhase.Paused }
        tapPin("Sight 43300 -1899")
        waitForStory("Sight 43300 -1899")
        assertFalse(app.isAsking.value)
    }

    @Test
    fun `a late answer about a place without an article doesn't end the question about it`() {
        app.keys.save(AiService.Geoapify.name, null, ApiKey.of("not-a-real-key-1234")!!)
        begin()
        val gate = CompletableDeferred<Unit>()
        app.world.waitFor = { if ("geoapify" in it) gate.await() }
        screen.onNodeWithContentDescription("Map. Places on it", substring = true).performTouchInput { click(Offset(centerX, height * 0.15f)) }
        waitUntil("its name") { var isThere = false; map { isThere = it.card?.place?.article?.title == "Other" }; isThere }
        waitFor("Ask")
        screen.onNodeWithText("Ask").performClick()
        waitUntil("the field") { app.isAsking.value }
        gate.complete(Unit)
        waitUntil("the whole place") { var isThere = false; map { isThere = it.card?.place?.sight?.address != null }; isThere }
        shadowOf(app.mainLooper).idleFor(Duration.ofSeconds(1))
        screen.waitForIdle()
        assertTrue(app.isAsking.value)
        assertEquals("Other", app.questions.state.value.article?.title)
        assertTrue(app.questions.state.value.article?.facts.orEmpty().any { "Street" in it }, "The answer needs all that is known")
        assertTrue(app.storyTeller.state.value is StoryState.Paused)
    }

    @Test
    fun `between two stories the answer stays for a moment, and then the tour goes on`() {
        begin()
        finishStory()
        waitFor("Walk where you like")
        app.keys.save(AiService.Claude.name, null, ApiKey.of("not-a-real-key-1234")!!)
        screen.onAllNodes(hasText("Sight 43300 -1899")).onFirst().performScrollTo().performClick()
        waitFor("Ask")
        screen.onNodeWithText("Ask").performClick()
        screen.onNode(hasSetTextAction()).performTextInput("Who built it?")
        app.phoneVoice.millisPerPart = 200
        screen.onNodeWithContentDescription("Send").performClick()
        waitUntil("the whole answer") { app.questions.state.value.let { it.talk.isNotEmpty() && it.phase == AnswerPhase.None } }
        assertEquals(null, app.questions.state.value.problem)
        screen.waitForIdle()
        assertTrue(app.isAsking.value)
        screen.mainClock.advanceTimeBy(10_500)
        waitUntil("the end of the questions") { !app.isAsking.value }
    }

    @Test
    fun `the two feet stay during a tour, a tap only says how to stop, and holding them stops it with an undo`() {
        begin()
        icon("Your way is being drawn").performClick()
        waitFor("Hold the two feet to stop the tour")
        assertEquals(TourPhase.Running, app.tour.state.value.phase)
        icon("Your way is being drawn").performTouchInput { longClick() }
        waitFor("Automatic tour stopped")
        // The hint is still there, and doesn't lie on the undo.
        val hint = screen.onNodeWithText("Hold the two feet to stop the tour").fetchSemanticsNode().boundsInRoot
        assertTrue(hint.bottom <= screen.onNodeWithText("Undo").fetchSemanticsNode().boundsInRoot.top)
        screen.onNodeWithText("Undo").performClick()
        waitForStory("Sight 43300 -1900")
        icon("Your way is being drawn").assertIsDisplayed()
    }

    @Test
    fun `with a key, each place of the tour shows its weather, during the tour and in the history`() {
        app.keys.save(AiService.OpenWeather.name, null, ApiKey.of("not-a-real-key-1234")!!)
        app.settings.change { copy(global = global.copy(degrees = Degrees.Celsius)) }
        begin(withWeather = true)
        finishStory()
        waitFor("Walk where you like")
        waitFor("Heard, Overcast, 11\u00A0°C")
        waitFor("Weather data provided by OpenWeather")
        app.tour.end()
        waitFor("That was your tour!")
        waitUntil("the weather on the last page") { screen.onAllNodes(hasText(", Overcast, 11\u00A0°C", substring = true)).fetchSemanticsNodes().isNotEmpty() }
        screen.onAllNodesWithContentDescription("Close").onFirst().performClick()
        waitFor("Places around you")
        icon("Your places").performClick()
        waitUntil("the tabs") { screen.onAllNodes(hasText("Tours", substring = true)).fetchSemanticsNodes().isNotEmpty() }
        screen.onAllNodes(hasText("Tours", substring = true)).onFirst().performClick()
        waitUntil("the weather in the history") { screen.onAllNodesWithContentDescription("Overcast, 11 °C").fetchSemanticsNodes().isNotEmpty() }
    }

    @Test
    fun `with a key, the guide warns of rain before the first story, and says where that comes from`() {
        app.keys.save(AiService.OpenWeather.name, null, ApiKey.of("not-a-real-key-1234")!!)
        app.world.firstRain = 1
        open()
        // The guide has only one sentence.
        app.phoneVoice.millisPerPart = 5_000
        walkTo(-1.9)
        waitFor("Sight 43300 -1900")
        icon("Draw my way").performTouchInput { longClick() }
        waitFor("The guide says")
        val said = app.guide.text.value
        assertTrue(Regex("[Rr]ain|wet").containsMatchIn(said), said)
        waitFor(said)
        assertEquals(StoryState.Idle, app.storyTeller.state.value)
        screen.onNodeWithText("Weather data provided by OpenWeather").performScrollTo().assertIsDisplayed()
        waitForGuideVoice()
        app.phoneVoice.millisPerPart = SilentVoice.LONG
        waitForStory("Sight 43300 -1900")
    }

    @Test
    fun `with a key and dry weather, the guide says at the start what is coming`() {
        app.keys.save(AiService.OpenWeather.name, null, ApiKey.of("not-a-real-key-1234")!!)
        open()
        app.phoneVoice.millisPerPart = 2_000
        walkTo(-1.9)
        waitFor("Sight 43300 -1900")
        icon("Draw my way").performTouchInput { longClick() }
        waitFor("The guide says")
        waitFor(app.guide.text.value)
        assertEquals(StoryState.Idle, app.storyTeller.state.value)
        waitForGuideVoice()
        app.phoneVoice.millisPerPart = SilentVoice.LONG
        waitForStory("Sight 43300 -1900")
    }

    @Test
    fun `how long before the guide speaks of rain and sun is a setting`() {
        app.keys.save(AiService.OpenWeather.name, null, ApiKey.of("not-a-real-key-1234")!!)
        open()
        walkTo(-1.9)
        screen.openSettings("Weather")
        val sun = "On a tour, speak of sunrise and sunset 20 min before"
        waitFor(sun)
        icon(sun).performScrollTo().performSemanticsAction(SemanticsActions.SetProgress) { it(47f) }
        waitFor("On a tour, speak of sunrise and sunset 47 min before")
        val rain = "On a tour, speak of rain, snow and thunderstorms 15 min before"
        icon(rain).performScrollTo().performSemanticsAction(SemanticsActions.SetProgress) { it(30f) }
        waitFor("On a tour, speak of rain, snow and thunderstorms 30 min before")
        assertEquals(47, app.settings.user.value.global.sunMinutes)
        assertEquals(30, app.settings.user.value.global.rainMinutes)
    }

    @Test
    fun `without a key, there is no word about rain`() {
        app.world.firstRain = 1
        begin()
        finishStory()
        waitFor("Walk where you like")
        walkTo(-1.8993)
        shadowOf(app.mainLooper).idleFor(Duration.ofSeconds(5))
        assertFalse(isThere("The guide says"))
    }
}
