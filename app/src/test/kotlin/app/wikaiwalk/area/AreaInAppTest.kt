package app.wikaiwalk.area

import android.app.NotificationManager
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.os.Looper
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pinch
import androidx.compose.ui.geometry.Offset
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import app.wikaiwalk.MainActivity
import app.wikaiwalk.TestApplication
import app.wikaiwalk.core.ai.AiService
import app.wikaiwalk.core.ai.ApiKey
import app.wikaiwalk.core.area.AreaPlan
import app.wikaiwalk.core.area.AreaState
import app.wikaiwalk.core.area.AreaWishes
import app.wikaiwalk.core.area.Bounds
import app.wikaiwalk.core.map.Download
import app.wikaiwalk.core.map.FakeFileSource
import app.wikaiwalk.core.map.LanguageMap
import app.wikaiwalk.core.places.YourPlace
import app.wikaiwalk.core.wiki.Article
import app.wikaiwalk.core.wiki.HttpAnswer
import app.wikaiwalk.openSettings
import java.net.URLDecoder
import java.time.Duration
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.awaitCancellation
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadow.api.Shadow
import org.robolectric.util.ReflectionHelpers

/** Saves a town after a search and walks there without internet, in the real app. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [31, 37], application = TestApplication::class, qualifiers = "w390dp-h844dp")
class AreaInAppTest {
    @get:Rule
    val screen = createEmptyComposeRule()

    private val app: TestApplication = ApplicationProvider.getApplicationContext()
    private val network = app.network
    private val bounds = Bounds.around(43.771, 11.256, 1_500.0)
    private lateinit var scenario: ActivityScenario<MainActivity>

    private fun page(id: Int, title: String, type: String, lat: Double) =
        """{"pageid":$id,"title":"$title","description":"${if (type == "city") "City in Italy" else "Church"}","index":$id,"fullurl":"https://x/$id","lastrevid":1,
           "extract":"All about $title. It is old.","coordinates":[{"lat":$lat,"lon":11.256,"type":"$type"}]}"""

    private val town = page(1, "Florence", "city", 43.771)
    private val sights = listOf(page(2, "Florence Cathedral", "landmark", 43.773), page(3, "Florence Bridge", "landmark", 43.768))

    init {
        app.languageMaps.isPossible = true
        app.http.otherwise = { url ->
            val asked = URLDecoder.decode(url, "UTF-8")
            val ids = Regex("pageids=([0-9|]+)").find(asked)?.groupValues?.get(1)?.split('|')
            when {
                !network.isOn -> null
                "gpssearch=Flor" in asked -> HttpAnswer(200, """{"query":{"pages":[$town]}}""")
                "gpssearch" in asked || "gsrsearch" in asked -> HttpAnswer(200, """{"batchcomplete":true}""")
                "ggscoord=43.7" in asked && "//en." in asked -> HttpAnswer(200, """{"query":{"pages":[${sights.joinToString()}]}}""")
                "ggscoord" in asked -> HttpAnswer(200, """{"batchcomplete":true}""")
                ids != null -> HttpAnswer(200, """{"query":{"pages":[${sights.filter { page -> ids.any { "\"pageid\":$it," in page } }.joinToString()}]}}""")
                else -> HttpAnswer(404, "")
            }
        }
        app.files.answerFor = { url ->
            when {
                !network.isOn -> null
                url == LanguageMap.STYLE_ADDRESS -> Download(200, """{"version":8,"sources":{"a":{"type":"vector","url":"https://tiles.openfreemap.org/planet"}},"layers":[]}""".encodeToByteArray())
                url.endsWith("/planet") -> Download(200, """{"tiles":["https://tiles.openfreemap.org/planet/1/{z}/{x}/{y}.pbf"],"maxzoom":14}""".encodeToByteArray())
                else -> Download(200, FakeFileSource.PICTURE)
            }
        }
    }

    private fun launch() {
        scenario = ActivityScenario.launch(MainActivity::class.java)
        waitUntil("the search button") { screen.onAllNodes(hasContentDescription(SEARCH)).fetchSemanticsNodes().isNotEmpty() }
    }

    private fun openTown() {
        launch()
        screen.onNodeWithContentDescription(SEARCH).performClick()
        screen.onNode(hasSetTextAction()).performTextReplacement("Flor")
        waitFor("City in Italy")
        screen.onNodeWithText("Florence").performClick()
        waitFor("Places in Florence")
    }

    @After
    fun close() = if (::scenario.isInitialized) scenario.close() else Unit

    private fun waitUntil(what: String, isTrue: () -> Boolean) = screen.waitUntil(what, 20_000) {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(20))
        isTrue()
    }

    private fun waitFor(text: String) = waitUntil(text) { screen.onAllNodes(hasText(text, substring = true)).fetchSemanticsNodes().isNotEmpty() }

    @Test
    fun `a town is saved after a search, and works without internet`() {
        openTown()
        val button = screen.onNodeWithContentDescription("Save Florence for a walk without internet")
        val title = screen.onNodeWithText("Places in Florence").getUnclippedBoundsInRoot()
        assertTrue(button.getUnclippedBoundsInRoot().right <= title.left, "in front of the name")
        button.performClick()
        waitFor("2 places with the whole article")
        screen.onNodeWithText("Map, down to single streets").assertExists()
        screen.onNodeWithText("You are on Wi-Fi.").assertExists()
        screen.onNode(isToggleable() and hasText("AI stories")).assertIsNotEnabled()
        screen.onNode(isToggleable() and hasText("Also with mobile data")).performScrollTo().assertIsOff().performClick().assertIsOn().performClick()
        screen.onNodeWithText("Save 4 MB").assertIsEnabled().performClick()
        waitFor("Saved areas")
        waitFor("Ready for offline")
        screen.onNodeWithText("Deleted by itself on", substring = true).assertExists()
        val area = app.areas.all.value.single()
        assertEquals(listOf("Florence", AreaState.Saved, 2, true), listOf(area.name, area.state, area.done, area.hasMap))
        assertNotNull(app.getSystemService(JobScheduler::class.java).getPendingJob(AreaJob.CLEANING_ID))

        // Back to the start page, where the user came from.
        screen.onNodeWithContentDescription("Close").performClick()
        waitFor("Places in Florence")
        // The small button now loads it again.
        val before = area.startedAtMillis
        screen.onNodeWithContentDescription("Update the saved area Florence").performClick()
        waitFor("Update Florence?")
        screen.onNode(isToggleable() and hasText("Also write new AI stories")).assertIsNotEnabled()
        screen.onNodeWithText("Update").performClick()
        waitFor("Florence is being updated")
        waitUntil("the update") { app.areas.all.value.single().let { it.isReady && it.startedAtMillis > before } }

        network.isOn = false
        waitFor("No internet, but this area is saved")
        waitFor("article is ready")
        screen.onNodeWithText("The map, places and pictures work.", substring = true).assertExists()
        screen.onNodeWithText("No news from Wikipedia").assertDoesNotExist()
        screen.onNodeWithText("Florence Cathedral").performScrollTo().performClick()
        waitFor("All about Florence Cathedral.")
        screen.onNodeWithText("Listen").performClick()
        waitUntil("the voice") { app.storyTeller.parts.value.isNotEmpty() }
        assertTrue("All about Florence Cathedral" in app.storyTeller.parts.value.first())
    }

    @Test
    fun `a pinch changes the size of the area, up to a limit`() {
        openTown()
        screen.onNodeWithContentDescription("Save Florence for a walk without internet").performClick()
        waitFor("2 places with the whole article")
        fun width(): Double {
            var width = 0.0
            scenario.onActivity { width = it.areas.bounds!!.widthMeters }
            return width
        }
        val before = width()
        screen.onNodeWithContentDescription(FRAME).performTouchInput { pinch(center - Offset(40f, 0f), center - Offset(160f, 0f), center + Offset(40f, 0f), center + Offset(160f, 0f)) }
        assertTrue(width() < before * 0.7, "$before ${width()}")
        // TalkBack keeps the gestures for itself, so there are actions.
        fun north(): Double {
            var north = 0.0
            scenario.onActivity { north = it.areas.view.latitude }
            return north
        }
        val middle = north()
        val ways = screen.onNodeWithContentDescription(FRAME).fetchSemanticsNode().config[SemanticsActions.CustomActions]
        assertEquals(listOf("Move north", "Move south", "Move west", "Move east"), ways.map { it.label })
        scenario.onActivity { ways.first().action() }
        assertTrue(north() > middle)
        repeat(6) { screen.onNodeWithContentDescription("Zoom out").performClick() }
        waitFor("The area is too large.")
        screen.onNodeWithText("Save").assertIsNotEnabled()
    }

    @Test
    fun `the settings lead to the saved areas, where one is deleted after a question`() {
        app.areas.add("Hallstatt", bounds, AreaWishes()).let { app.areas.change(it.id) { copy(state = AreaState.Stopped, done = 1, total = 5) } }
        launch()
        screen.openSettings("Saved areas")
        waitFor("Stopped after 1 of 5 places.")
        screen.onNodeWithText("Go on").assertExists()
        scenario.recreate()
        waitFor("Hallstatt")
        screen.onNodeWithContentDescription("Delete Hallstatt?").performClick()
        waitFor("AI stories stay")
        screen.onNodeWithText("Delete").performClick()
        waitUntil("no area") { app.areas.all.value.isEmpty() }
        waitFor("Save an area while you have Wi-Fi")
        screen.onNodeWithText("Save an area").performClick()
        waitFor("Always saved, free")
        screen.onNodeWithContentDescription("Close").performClick()
        waitFor("Save an area while you have Wi-Fi")
    }

    @Test
    fun `it waits for Wi-Fi, also after a new start, and Android wakes it then`() {
        network.isMobile = true
        val area = app.areas.add("Florence", bounds, AreaWishes())
        launch()
        val scheduler = app.getSystemService(JobScheduler::class.java)
        waitUntil("the job") { scheduler.getPendingJob(AreaJob.ID) != null }
        @Suppress("DEPRECATION")
        assertEquals(JobInfo.NETWORK_TYPE_UNMETERED, scheduler.getPendingJob(AreaJob.ID)!!.networkType)
        screen.openSettings("Saved areas")
        waitFor("Waits for Wi-Fi")
        assertEquals(0, app.areas.find(area.id)?.done)
        network.isMobile = false
        app.areaWork.start()
        waitFor("Ready for offline")
    }

    @Test
    fun `an area from a backup asks before the AI writes stories for it`() {
        app.keys.save(AiService.Claude.name, null, ApiKey.of("not-a-real-key-1234")!!)
        app.areas.takeOver(listOf(AreaPlan("Florence", bounds, AreaWishes(stories = true))))
        launch()
        screen.openSettings("Saved areas")
        waitFor("From your backup.")
        screen.onNodeWithText("Load").performClick()
        waitFor("Load Florence?")
        screen.onNode(isToggleable() and hasText("Up to 10 stories", substring = true)).assertIsOff()
        screen.onAllNodesWithText("Load").onLast().performClick()
        waitUntil("the area") { app.areas.all.value.single().isReady }
        assertEquals(0, app.storyModel.prompts.size)
    }

    @Test
    fun `after a change of the profile, the stories are written anew from the saved articles`() {
        app.keys.save(AiService.Claude.name, null, ApiKey.of("not-a-real-key-1234")!!)
        app.yourPlaces.star(YourPlace(Article(2, "en", "Florence Cathedral", 43.773, 11.256, "https://x/2", 1)), true)
        app.storyModel.answer("The first story.")
        app.areas.add("Florence", bounds, AreaWishes(stories = true))
        launch()
        waitUntil("the area") { app.areas.all.value.single().isReady }
        assertEquals(1, app.storyModel.prompts.size)
        val requests = app.http.requests.count { "explaintext" in it }

        app.settings.change { choose(profiles.first { it.id != chosen.id }.id) }
        app.storyModel.answer("The second story.")
        waitFor("New stories for Florence?")
        screen.onAllNodesWithText("Not now").onFirst().performScrollTo().performClick()
        waitUntil("no message") { screen.onAllNodes(hasText("New stories for Florence?")).fetchSemanticsNodes().isEmpty() }
        screen.openSettings("Saved areas")
        waitFor("has no story yet for 1 of your starred places here")
        assertEquals(1, app.storyModel.prompts.size, "nothing without a tap")
        screen.onNodeWithText("Write 1 story").performClick()
        waitUntil("the second story") { app.storyModel.prompts.size == 2 && app.areas.all.value.single().state == AreaState.Saved }
        assertEquals(requests, app.http.requests.count { "explaintext" in it })
        waitUntil("no offer") { screen.onAllNodes(hasText("Write 1 story")).fetchSemanticsNodes().isEmpty() }

        // The same settings, but the user wants new ones.
        app.storyModel.answer("The third story.")
        screen.onNodeWithText("Update").performClick()
        waitFor("Update Florence?")
        screen.onNode(isToggleable() and hasText("1 story from the new article", substring = true)).assertIsOff().performClick().assertIsOn()
        screen.onAllNodesWithText("Update").onLast().performClick()
        waitUntil("the third story") { app.storyModel.prompts.size == 3 && app.areas.all.value.single().isReady }
    }

    @Test
    fun `a failure that nobody has thought of doesn't end the app`() {
        val usual = app.http.otherwise!!
        // Only the search for a whole area asks for so many.
        app.http.otherwise = { if ("ggslimit=500" in it) error("Broken") else usual(it) }
        val area = app.areas.add("Florence", bounds, AreaWishes())
        launch()
        app.areaWork.start()
        waitUntil("the work") { app.http.requests.any { "ggslimit=500" in it } && app.areaWork.running.value == null }
        assertEquals(AreaState.Loading, app.areas.find(area.id)?.state)
        app.http.otherwise = usual
        app.areaWork.start()
        waitUntil("the area") { app.areas.find(area.id)!!.isReady }
    }

    @Test
    fun `a busy Wikipedia is asked again by itself, while counting and while saving`() {
        val usual = app.http.otherwise!!
        var isBusy = true
        app.http.otherwise = { if (isBusy && "ggslimit=500" in it) HttpAnswer(200, """{"error":{"code":"x"}}""") else usual(it) }
        openTown()
        screen.onNodeWithContentDescription("Save Florence for a walk without internet").performClick()
        waitFor("Wikipedia has too much to do right now.")
        screen.onNodeWithText("Wikipedia can't be reached", substring = true).assertDoesNotExist()
        isBusy = false
        waitFor("2 places with the whole article")
        screen.onNodeWithContentDescription("Close").performClick()

        isBusy = true
        val area = app.areas.add("Pisa", Bounds.around(43.7715, 11.256, 1_400.0), AreaWishes())
        app.areaWork.start()
        screen.openSettings("Saved areas")
        waitFor("Wikipedia is busy or doesn't answer.")
        isBusy = false
        waitUntil("the area") { app.areas.find(area.id)!!.isReady }
    }

    @Test
    fun `the end of one job doesn't stop the other`() {
        val job = Robolectric.setupService(AreaJob::class.java)
        app.areas.add("Florence", bounds, AreaWishes())
        app.http.waitFor = { awaitCancellation() }
        fun with(id: Int) = Shadow.newInstanceOf(JobParameters::class.java).also { ReflectionHelpers.setField(it, "jobId", id) }
        job.onStartJob(with(AreaJob.ID))
        waitUntil("the work") { app.areaWork.running.value != null }
        job.onStartJob(with(AreaJob.CLEANING_ID))
        job.onStopJob(with(AreaJob.CLEANING_ID))
        repeat(20) {
            Thread.sleep(20) // The work is on another thread, and would end a moment later.
            shadowOf(Looper.getMainLooper()).idle()
        }
        assertNotNull(app.areaWork.running.value)
        job.onStopJob(with(AreaJob.ID))
        waitUntil("the end") { app.areaWork.running.value == null }
    }

    @Test
    fun `the app says some days before that an area is deleted`() {
        val area = app.areas.add("Hallstatt", bounds, AreaWishes())
        app.areas.change(area.id) { copy(state = AreaState.Saved, startedAtMillis = System.currentTimeMillis() - 28L * 24 * 3_600_000) }
        app.notice.isAppVisible = false
        app.areaWork.startIfLeft()
        val notices = shadowOf(app.getSystemService(NotificationManager::class.java))
        waitUntil("the notice") { notices.size() == 1 }
        launch()
        waitFor("“Hallstatt” is deleted on")
        screen.onNodeWithText("OK").performScrollTo().performClick()
        waitUntil("no message") { screen.onAllNodes(hasText("“Hallstatt” is deleted on", substring = true)).fetchSemanticsNodes().isEmpty() }
        assertNull(app.areas.all.value.firstOrNull { !it.isWarningRead })
    }

    private companion object {
        const val SEARCH = "Search a place or a town"
        const val FRAME = "Map with a frame. Move and zoom it to choose the area."
    }
}
