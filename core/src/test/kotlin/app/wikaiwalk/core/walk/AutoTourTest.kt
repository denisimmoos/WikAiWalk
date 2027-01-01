@file:OptIn(ExperimentalCoroutinesApi::class)

package app.wikaiwalk.core.walk

import app.wikaiwalk.core.ai.AiStories
import app.wikaiwalk.core.ai.FakeStoryModel
import app.wikaiwalk.core.ai.KeyCipher
import app.wikaiwalk.core.ai.KeyKeeper
import app.wikaiwalk.core.ai.MemoryKeySource
import app.wikaiwalk.core.location.Position
import app.wikaiwalk.core.places.Walk
import app.wikaiwalk.core.settings.Settings
import app.wikaiwalk.core.settings.SettingsKeeper
import app.wikaiwalk.core.settings.storeOfEarlierVersion
import app.wikaiwalk.core.voice.FakeNarrator
import app.wikaiwalk.core.voice.StoryState
import app.wikaiwalk.core.voice.StoryTeller
import app.wikaiwalk.core.voice.VoiceResult
import app.wikaiwalk.core.wiki.Article
import app.wikaiwalk.core.wiki.ArticleTexts
import app.wikaiwalk.core.wiki.FakeHttpClient
import app.wikaiwalk.core.wiki.WikipediaClient
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest

class AutoTourTest {
    private val http = FakeHttpClient().apply { otherwise = { FakeHttpClient.saved("text-kursaal-en") } }
    private val narrator = FakeNarrator()
    private val store = storeOfEarlierVersion()

    /** One hundredth of a degree of latitude is 1.1 km, so [square] and [church] are 22 m apart. */
    private val kursaal = place(1, "Kursaal", 0.0)
    private val square = place(2, "Square", 0.01)
    private val church = place(3, "Church", 0.0102)
    private val town = place(4, "Town", 0.02).copy(isBroad = true)
    private val all = listOf(kursaal, square, church, town)

    private val walk = MutableSharedFlow<Walk>(replay = 1)
    private val isBusy = MutableStateFlow(false)
    private val told = mutableListOf<String>()
    private lateinit var teller: StoryTeller
    private var adds = 10
    private val guide = FakeGuide()
    private val log = FakeLog()
    private var hints = emptyList<SkyHint>()
    private var skyAsked = 0
    private var startHints: () -> List<SkyHint>? = { emptyList() }
    private val sky = object : TourSky {
        override fun hintsAt(position: Position) = hints.also { skyAsked++ }
        override fun hintsForStart(position: Position, forMillis: Long) = startHints()
    }

    private class FakeGuide : TourGuide {
        val said = mutableListOf<GuideLine>()
        var knocks = 0
        var millis = 5_000L

        /** Those that were not said to their end. */
        var cut = 0

        override suspend fun say(line: GuideLine) {
            said += line
            try {
                // With words only for the screen, it comes back without waiting at all.
                if (millis > 0) delay(millis)
            } catch (e: CancellationException) {
                cut++
                throw e
            }
        }

        override fun knock() {
            knocks++
        }
    }

    private class FakeLog : TourLog {
        val events = mutableListOf<String>()
        var id: Long? = null
        override fun onStart() { events += "start" }
        override fun onRun() { events += "run" }
        override fun onRest() { events += "rest" }
        override fun onStory(article: Article) { events += "story ${article.title}" }
        override fun onTold(article: Article) { events += "told ${article.title}" }
        override fun onEnd() = id.also { events += "end" }
        override fun onMore(id: Long) { events += "more $id" }
    }

    private fun kinds() = guide.said.map { it.kind }
    private fun AutoTour.minutesLeft(millis: Long) = state.value.leftAt(millis) / 60_000.0

    private fun TestScope.wait(millis: Long) {
        advanceTimeBy(millis)
        runCurrent()
    }

    private fun place(id: Long, title: String, latitude: Double) = Article(id, "en", title, latitude, 0.0, "https://x/$id", 1, wikidataId = "Q$id")

    private fun TestScope.tour(minutes: Int = 60): AutoTour {
        val settings = SettingsKeeper(store) { "en" }
        teller = StoryTeller(
            ArticleTexts(WikipediaClient(http), store) { Settings() },
            AiStories({ FakeStoryModel() }, KeyKeeper(store, KeyCipher(MemoryKeySource())), store, settings),
            narrator, { currentTime }, backgroundScope,
        )
        return AutoTour(teller, walk, { currentTime }, backgroundScope, isBusy, { minutes }, { adds }, guide, log, sky) { told += it.title }.also { runCurrent() }
    }

    private suspend fun TestScope.walkTo(place: Article, accuracy: Double = 5.0, articles: List<Article> = all) = walkTo(place.latitude, accuracy, articles)

    private suspend fun TestScope.walkTo(latitude: Double, accuracy: Double = 5.0, articles: List<Article> = all) {
        walk.emit(Walk(Position(latitude, 0.0, accuracy, currentTime), articles))
        runCurrent()
    }

    private fun TestScope.finishStory() {
        narrator.finish()
        breathe()
    }

    private fun TestScope.breathe() {
        advanceTimeBy(AutoTour.BREATH_MILLIS + 1)
        runCurrent()
    }

    private fun TestScope.begin(tour: AutoTour) {
        tour.start(kursaal)
        runCurrent()
    }

    private fun played() = narrator.played.map { it.article.title }
    private fun AutoTour.visits() = state.value.stops.map { it.article.title to it.visit }

    @Test
    fun `begins with the chosen place and tells the next one when the user is there`() = runTest {
        val tour = tour()
        begin(tour)
        assertEquals(listOf("Kursaal"), played())
        finishStory()
        assertEquals(listOf("Kursaal"), told)
        walkTo(0.005)
        assertEquals(1, played().size)
        walkTo(square)
        assertEquals(listOf("Kursaal", "Square"), played())
        assertEquals(listOf("Kursaal" to TourVisit.Told, "Square" to TourVisit.Now), tour.visits())
    }

    @Test
    fun `without a chosen place, the first one near enough begins it`() = runTest {
        val tour = tour()
        tour.start()
        runCurrent()
        assertTrue(tour.state.value.isOn)
        walkTo(0.005)
        assertEquals(emptyList(), played())
        walkTo(square)
        assertEquals(listOf("Square"), played())
        assertEquals(listOf("Square" to TourVisit.Now), tour.visits())
        assertEquals("start", log.events.first())
    }

    @Test
    fun `without a chosen place, the story that is already running begins it, also after a pause`() = runTest {
        val tour = tour()
        teller.tell(kursaal)
        runCurrent()
        walkTo(square)
        teller.pause()
        runCurrent()
        tour.start()
        runCurrent()
        assertEquals(TourPhase.Running, tour.state.value.phase)
        assertIs<StoryState.Speaking>(teller.state.value)
        assertEquals(listOf("Kursaal" to TourVisit.Now), tour.visits())
        finishStory()
        assertEquals(listOf("Kursaal", "Square"), tour.visits().map { it.first })
    }

    @Test
    fun `the chosen place comes first, also when the user stands at another one`() = runTest {
        val tour = tour()
        walkTo(square)
        begin(tour)
        assertEquals(listOf("Kursaal"), played())
        assertEquals("Square", tour.state.value.next?.title)
    }

    @Test
    fun `never starts a story while another one is running, and says which one waits`() = runTest {
        val tour = tour()
        begin(tour)
        walkTo(square)
        assertEquals(listOf("Kursaal"), played())
        assertEquals("Square", tour.state.value.next?.title)
        finishStory()
        assertEquals(listOf("Kursaal", "Square"), played())
        // The church stands next to it.
        walkTo(square)
        assertEquals("Church", tour.state.value.next?.title)
    }

    @Test
    fun `a place that waited is left out when the user has walked on, and can come later`() = runTest {
        val tour = tour()
        begin(tour)
        walkTo(square)
        walkTo(0.005)
        assertNull(tour.state.value.next)
        finishStory()
        assertEquals(listOf("Kursaal"), played())
        walkTo(square)
        assertEquals(listOf("Kursaal", "Square"), played())
    }

    @Test
    fun `no place comes twice on a tour, also not in another language, but a new tour tells it again`() = runTest {
        val tour = tour()
        begin(tour)
        finishStory()
        walkTo(kursaal)
        walkTo(kursaal, articles = listOf(kursaal.copy(id = 77, language = "es")))
        assertEquals(listOf("Kursaal"), played())
        tour.end()
        runCurrent()
        tour.start(square)
        runCurrent()
        finishStory()
        walkTo(kursaal)
        assertEquals(listOf("Kursaal", "Square", "Kursaal"), played())
    }

    @Test
    fun `towns and places at a weak position are not told`() = runTest {
        val tour = tour()
        begin(tour)
        finishStory()
        walkTo(town)
        walkTo(square, accuracy = 80.0)
        assertEquals(listOf("Kursaal"), played())
    }

    @Test
    fun `the clock stands still during a pause and nothing starts`() = runTest {
        val tour = tour()
        begin(tour)
        advanceTimeBy(10 * 60_000L)
        tour.pause()
        runCurrent()
        assertIs<StoryState.Paused>(teller.state.value)
        advanceTimeBy(30 * 60_000L)
        assertEquals(50 * 60_000L, tour.state.value.leftAt(currentTime))
        assertEquals(0, walk.subscriptionCount.value) // GPS rests too.
        tour.resume()
        runCurrent()
        assertIs<StoryState.Speaking>(teller.state.value)
        assertEquals(TourPhase.Running, tour.state.value.phase)
        finishStory()
        tour.pause()
        runCurrent()
        assertEquals(TourPhase.Paused, tour.state.value.phase)
        val left = tour.state.value.leftAt(currentTime)
        advanceTimeBy(5 * 60_000L)
        assertEquals(left, tour.state.value.leftAt(currentTime))
        tour.resume()
        runCurrent()
        walkTo(square)
        assertEquals(listOf("Kursaal", "Square"), played())
    }

    @Test
    fun `a pause by the headphones stops the clock too`() = runTest {
        val tour = tour()
        begin(tour)
        narrator.pause()
        runCurrent()
        assertEquals(TourPhase.Paused, tour.state.value.phase)
        narrator.resume()
        runCurrent()
        assertEquals(TourPhase.Running, tour.state.value.phase)
    }

    @Test
    fun `during a call, going on waits for the voice`() = runTest {
        val tour = tour()
        begin(tour)
        tour.pause()
        runCurrent()
        val before = narrator.state.value
        teller.pause()
        tour.resume()
        narrator.state.value = before
        runCurrent()
        assertEquals(TourPhase.Paused, tour.state.value.phase)
    }

    @Test
    fun `when the user asked in the last sentence, the clock goes on after the story`() = runTest {
        val tour = tour()
        begin(tour)
        teller.pause()
        runCurrent()
        teller.finish()
        runCurrent()
        assertEquals(TourPhase.Running, tour.state.value.phase)
    }

    @Test
    fun `skip leaves the story out, doesn't count it as heard, and goes on with a place nearby`() = runTest {
        val tour = tour()
        begin(tour)
        finishStory()
        walkTo(square)
        tour.skip()
        breathe()
        assertEquals(listOf("Kursaal", "Square", "Church"), played())
        assertEquals(listOf("Kursaal"), told)
        tour.skip()
        breathe()
        assertEquals(StoryState.Idle, teller.state.value)
        assertEquals(TourPhase.Running, tour.state.value.phase)
        walkTo(square)
        assertEquals(3, played().size)
        tour.skip() // Nothing is told, so nothing happens.
        assertEquals(TourPhase.Running, tour.state.value.phase)
        assertEquals(listOf(TourVisit.Told, TourVisit.Skipped, TourVisit.Skipped), tour.state.value.stops.map { it.visit })
    }

    @Test
    fun `skip during a pause goes on with the tour`() = runTest {
        val tour = tour()
        begin(tour)
        tour.pause()
        runCurrent()
        tour.skip()
        breathe()
        assertEquals(TourPhase.Running, tour.state.value.phase)
        walkTo(square)
        assertEquals(listOf("Kursaal", "Square"), played())
    }

    @Test
    fun `stop can be undone, and the story and the clock go on where they were`() = runTest {
        val tour = tour()
        begin(tour)
        advanceTimeBy(60_000)
        tour.stop()
        runCurrent()
        assertEquals(TourPhase.Stopped, tour.state.value.phase)
        assertIs<StoryState.Paused>(teller.state.value)
        advanceTimeBy(3_000)
        tour.undo()
        runCurrent()
        assertEquals(TourPhase.Running, tour.state.value.phase)
        assertIs<StoryState.Speaking>(teller.state.value)
        assertEquals(59 * 60_000L, tour.state.value.leftAt(currentTime))
        advanceTimeBy(10_000)
        assertEquals(TourPhase.Running, tour.state.value.phase)
        assertEquals(1, played().size)
    }

    @Test
    fun `without an undo, the tour and its story are over after a moment`() = runTest {
        val tour = tour()
        begin(tour)
        tour.stop()
        advanceTimeBy(AutoTour.UNDO_MILLIS + 1)
        assertEquals(TourState(), tour.state.value)
        assertEquals(StoryState.Idle, teller.state.value)
        assertEquals(listOf("Kursaal"), told)
        assertEquals(0, walk.subscriptionCount.value)
    }

    @Test
    fun `a story that the user starts right after stopping is left alone`() = runTest {
        val tour = tour()
        begin(tour)
        tour.stop()
        runCurrent()
        teller.tell(square)
        advanceTimeBy(AutoTour.UNDO_MILLIS + 1)
        assertEquals(TourPhase.Off, tour.state.value.phase)
        assertIs<StoryState.Speaking>(teller.state.value)
        assertEquals(listOf("Kursaal", "Square"), played())
    }

    @Test
    fun `when the time is up, the story is told to its end and no other one starts`() = runTest {
        val tour = tour(minutes = 15)
        begin(tour)
        advanceTimeBy(16 * 60_000L)
        assertEquals(TourPhase.Running, tour.state.value.phase)
        assertEquals(0L, tour.state.value.leftAt(currentTime))
        walkTo(square)
        assertNull(tour.state.value.next)
        finishStory()
        assertEquals(TourPhase.Running, tour.state.value.phase) // The guide asks for the last time.
        wait(guide.millis + AutoTour.WAITING_MILLIS + 1_000)
        assertEquals(TourPhase.Over, tour.state.value.phase)
        assertEquals(listOf("Kursaal"), played())
        assertEquals(listOf("Kursaal" to TourVisit.Told), tour.visits())
        assertEquals(0, walk.subscriptionCount.value)
        tour.close()
        assertEquals(TourState(), tour.state.value)
    }

    @Test
    fun `when the time is up between two places, the tour ends at once`() = runTest {
        val tour = tour(minutes = 15)
        begin(tour)
        finishStory()
        advanceTimeBy(15 * 60_000L + 1)
        assertEquals(TourPhase.Over, tour.state.value.phase)
    }

    @Test
    fun `no story starts while the user asks something`() = runTest {
        val tour = tour()
        begin(tour)
        finishStory()
        isBusy.value = true
        runCurrent()
        walkTo(square)
        assertEquals("Square", tour.state.value.next?.title)
        assertEquals(1, played().size)
        isBusy.value = false
        breathe()
        assertEquals(listOf("Kursaal", "Square"), played())
    }

    @Test
    fun `an old position starts no story`() = runTest {
        val tour = tour()
        begin(tour)
        walkTo(square)
        advanceTimeBy(60_000)
        finishStory()
        assertEquals(1, played().size)
    }

    @Test
    fun `a story that fails is not tried again, and the tour goes on`() = runTest {
        val tour = tour()
        begin(tour)
        narrator.fail(VoiceResult.Failed)
        runCurrent()
        assertEquals(TourPhase.Running, tour.state.value.phase)
        walkTo(kursaal)
        assertEquals(1, played().size)
        walkTo(square)
        assertEquals(listOf("Kursaal", "Square"), played())
        assertEquals(TourVisit.Failed, tour.state.value.stops.first().visit)
    }

    @Test
    fun `a story that is already running becomes the first one of the tour`() = runTest {
        val tour = tour()
        teller.tell(kursaal)
        runCurrent()
        teller.pause()
        runCurrent()
        begin(tour)
        assertEquals(1, played().size)
        assertIs<StoryState.Speaking>(teller.state.value)
        assertEquals(TourPhase.Running, tour.state.value.phase)
        assertEquals(listOf("Kursaal" to TourVisit.Now), tour.visits())
        tour.end()
        runCurrent()
        assertEquals(StoryState.Idle, teller.state.value)
        assertEquals(TourPhase.Off, tour.state.value.phase)
    }

    @Test
    fun `asks once, 5 minutes before the end, and then the tour ends on time with a goodbye`() = runTest {
        val tour = tour(minutes = 15)
        begin(tour)
        finishStory()
        walkTo(kursaal)
        wait(9 * 60_000L)
        assertFalse(tour.state.value.canAdd)
        wait(60_000)
        assertTrue(tour.state.value.canAdd)
        assertEquals(listOf(GuideLine(GuideLine.Kind.Ask, 5, 10)), guide.said)
        assertEquals(0, guide.knocks)
        wait(4 * 60_000L)
        assertEquals(TourPhase.Running, tour.state.value.phase)
        wait(60_000)
        assertEquals(TourPhase.Over, tour.state.value.phase)
        assertEquals(listOf(GuideLine.Kind.Ask, GuideLine.Kind.Bye), kinds())
    }

    @Test
    fun `the goodbye stops when something else needs silence`() = runTest {
        val tour = tour(minutes = 15)
        begin(tour)
        finishStory()
        walkTo(kursaal)
        wait(15 * 60_000L)
        assertTrue(tour.state.value.isSpeaking && GuideLine.Kind.Bye in kinds())
        tour.pause()
        runCurrent()
        assertEquals(1, guide.cut)
        assertFalse(tour.state.value.isSpeaking)
        assertEquals(TourPhase.Over, tour.state.value.phase)
    }

    @Test
    fun `never speaks into a story, and no story starts while the guide speaks`() = runTest {
        val tour = tour(minutes = 15)
        begin(tour)
        wait(11 * 60_000L)
        assertEquals(1, guide.knocks)
        assertTrue(tour.state.value.canAdd)
        assertEquals(emptyList(), guide.said)
        walkTo(square)
        finishStory()
        assertEquals(listOf(GuideLine(GuideLine.Kind.Ask, 4, 10)), guide.said)
        walkTo(square)
        assertEquals(1, played().size)
        assertTrue(tour.state.value.isSpeaking)
        wait(guide.millis)
        breathe()
        assertEquals(listOf("Kursaal", "Square"), played())
        assertNull(tour.state.value.says)
        assertEquals(1, guide.said.size)
        assertEquals(0, guide.cut)
    }

    @Test
    fun `taps on plus add up, minus takes them away down to the old end, and the guide is happy once`() = runTest {
        val tour = tour(minutes = 15)
        begin(tour)
        finishStory()
        wait(10 * 60_000L)
        tour.reduce() // Nothing was added yet.
        val before = tour.minutesLeft(currentTime)
        tour.extend()
        runCurrent()
        assertEquals(1, guide.cut)
        wait(3_000)
        tour.extend()
        assertEquals(20, tour.state.value.addedMinutes)
        assertEquals(before + 20 - 0.05, tour.minutesLeft(currentTime), 0.01)
        wait(8_000)
        tour.reduce()
        assertEquals(10, tour.state.value.addedMinutes)
        tour.reduce()
        tour.reduce()
        assertEquals(0, tour.state.value.addedMinutes)
        assertEquals(before - 11.0 / 60, tour.minutesLeft(currentTime), 0.01)
        tour.extend()
        tour.extend()
        wait(AutoTour.ADDING_MILLIS)
        assertFalse(tour.state.value.canAdd)
        assertEquals(listOf(GuideLine.Kind.Ask, GuideLine.Kind.Nice), kinds())
        // 5 minutes before the new end, the guide asks again.
        wait(21 * 60_000L)
        assertEquals(listOf(GuideLine.Kind.Ask, GuideLine.Kind.Nice, GuideLine.Kind.Ask), kinds())
        assertTrue(tour.state.value.canAdd)
    }

    @Test
    fun `back at the old end, the guide doesn't ask again`() = runTest {
        val tour = tour(minutes = 15)
        begin(tour)
        finishStory()
        wait(10 * 60_000L)
        tour.extend()
        tour.reduce()
        wait(AutoTour.ADDING_MILLIS)
        assertTrue(tour.state.value.canAdd)
        assertFalse(tour.state.value.isAdding)
        wait(5 * 60_000L)
        assertEquals(TourPhase.Over, tour.state.value.phase)
        assertEquals(listOf(GuideLine.Kind.Ask, GuideLine.Kind.Bye), kinds())
    }

    @Test
    fun `after a story that took all the time, one minute is left for an answer`() = runTest {
        val tour = tour(minutes = 15)
        begin(tour)
        wait(16 * 60_000L)
        finishStory()
        assertEquals(listOf(GuideLine.Kind.AskLast), kinds())
        wait(30_000)
        assertEquals(TourPhase.Running, tour.state.value.phase)
        adds = 25
        tour.extend()
        assertEquals(25.0, tour.minutesLeft(currentTime))
        wait(AutoTour.ADDING_MILLIS)
        assertEquals(TourPhase.Running, tour.state.value.phase)
        assertEquals(GuideLine.Kind.Nice, kinds().last())
    }

    @Test
    fun `a no ends the waiting`() = runTest {
        val tour = tour(minutes = 15)
        begin(tour)
        wait(16 * 60_000L)
        finishStory()
        tour.decline()
        breathe()
        assertEquals(TourPhase.Over, tour.state.value.phase)
    }

    @Test
    fun `a pause in the last minutes stops the clock and nothing is asked twice`() = runTest {
        val tour = tour(minutes = 15)
        begin(tour)
        finishStory()
        wait(10 * 60_000L)
        tour.pause()
        wait(20 * 60_000L)
        assertEquals(TourPhase.Paused, tour.state.value.phase)
        assertTrue(tour.state.value.canAdd)
        tour.extend()
        wait(AutoTour.ADDING_MILLIS)
        assertEquals(1, guide.said.size)
        tour.resume()
        runCurrent()
        assertEquals(listOf(GuideLine.Kind.Ask, GuideLine.Kind.Nice), kinds())
    }

    @Test
    fun `waits for an open question, and says when nothing new is near`() = runTest {
        val tour = tour(minutes = 15)
        begin(tour)
        finishStory()
        isBusy.value = true
        wait(10 * 60_000L)
        assertEquals(emptyList(), guide.said)
        assertEquals(1, guide.knocks)
        walkTo(0.3, articles = listOf(kursaal, town))
        isBusy.value = false
        breathe()
        assertEquals(listOf(GuideLine.Kind.AskNothingNear), kinds())
    }

    @Test
    fun `a voice that hangs doesn't hold the tour`() = runTest {
        val tour = tour(minutes = 15)
        guide.millis = Long.MAX_VALUE / 2
        begin(tour)
        finishStory()
        wait(16 * 60_000L)
        assertEquals(TourPhase.Over, tour.state.value.phase)
    }

    @Test
    fun `its end can be shown again, and the user can walk on, but not over another tour`() = runTest {
        val tour = tour(minutes = 15)
        log.id = 7
        begin(tour)
        finishStory()
        tour.end()
        val over = tour.state.value
        tour.close()
        assertEquals(TourPhase.Off, tour.state.value.phase)
        tour.reopen(over)
        assertEquals(over, tour.state.value)
        tour.extend()
        assertEquals(TourPhase.Running, tour.state.value.phase)
        assertEquals("more 7", log.events.last { it.startsWith("more") })
        tour.reopen(over)
        assertEquals(TourPhase.Running, tour.state.value.phase)
    }

    @Test
    fun `tells its history when each story began, and can go on after the end`() = runTest {
        val tour = tour(minutes = 15)
        log.id = 7
        begin(tour)
        finishStory()
        tour.pause()
        tour.resume()
        wait(16 * 60_000L)
        assertEquals(listOf("start", "run", "story Kursaal", "told Kursaal", "rest", "run", "end"), log.events)
        assertEquals(7, tour.state.value.savedId)
        assertEquals(0, tour.state.value.leftAt(currentTime))
        tour.extend()
        wait(5_000)
        assertEquals(TourPhase.Running, tour.state.value.phase)
        assertEquals(adds * 60_000L - 5_000, tour.state.value.leftAt(currentTime))
        assertEquals(listOf("more 7", "run"), log.events.takeLast(2))
        assertEquals(GuideLine.Kind.Nice, kinds().last())
        walkTo(kursaal)
        assertEquals(1, played().size)
        walkTo(square)
        wait(guide.millis)
        breathe()
        assertEquals(listOf("Kursaal", "Square"), played())
    }

    @Test
    fun `stopped by hand, the tour shows what was heard, without a word`() = runTest {
        val tour = tour()
        log.id = 3
        begin(tour)
        wait(60_000)
        tour.stop()
        advanceTimeBy(AutoTour.UNDO_MILLIS + 1)
        assertEquals(TourPhase.Over, tour.state.value.phase)
        assertEquals(59 * 60_000L, tour.state.value.leftAt(currentTime))
        assertEquals(listOf("Kursaal" to TourVisit.Told), tour.visits())
        assertEquals(emptyList(), guide.said)
        assertEquals(StoryState.Idle, teller.state.value)
        assertEquals(listOf("told Kursaal", "end"), log.events.takeLast(2))
    }

    @Test
    fun `a place that the user chooses is told at once, and the story before goes on after it`() = runTest {
        val tour = tour()
        begin(tour)
        narrator.part.value = 2
        assertTrue(tour.visit(church))
        assertEquals(listOf("Kursaal" to TourVisit.Waiting, "Church" to TourVisit.Now), tour.visits())
        runCurrent()
        assertEquals(listOf("Kursaal", "Church"), played())
        assertEquals(TourPhase.Running, tour.state.value.phase)
        finishStory()
        assertEquals(listOf("Kursaal", "Church", "Kursaal"), played())
        assertEquals(2, narrator.part.value)
        assertEquals(listOf("Kursaal" to TourVisit.Now, "Church" to TourVisit.Told), tour.visits())
        finishStory()
        assertEquals(listOf("Church", "Kursaal"), told)
        // Each has begun and was heard once, although one of them came in two pieces.
        assertEquals(listOf("story Kursaal", "story Church", "told Church", "told Kursaal"), log.events.filter { it.startsWith("story") || it.startsWith("told") })
        walkTo(church)
        assertEquals("Square", played().last())
    }

    @Test
    fun `enough of a chosen place ends only that one, and it stays on the tour`() = runTest {
        val tour = tour()
        begin(tour)
        tour.endVisit() // The tour's own story isn't meant.
        runCurrent()
        assertFalse(tour.state.value.isChosen(kursaal))
        assertIs<StoryState.Speaking>(teller.state.value)
        tour.visit(church)
        runCurrent()
        assertTrue(tour.state.value.isChosen(church))
        tour.endVisit()
        breathe()
        assertEquals(listOf("Kursaal", "Church", "Kursaal"), played())
        assertEquals(listOf("Kursaal" to TourVisit.Now, "Church" to TourVisit.Told), tour.visits())
        assertEquals(listOf("Church"), told)
        // Before its first words nothing was heard, and nothing went wrong.
        tour.visit(square)
        tour.endVisit()
        breathe()
        assertEquals(TourVisit.Skipped, tour.visits().toMap()["Square"])
        assertEquals(listOf("Church"), told)
        assertEquals("Kursaal", played().last())
    }

    @Test
    fun `chosen places can interrupt each other, and one that waits goes on when it is chosen again`() = runTest {
        val tour = tour()
        begin(tour)
        tour.visit(square)
        runCurrent()
        tour.visit(church)
        runCurrent()
        tour.visit(kursaal)
        runCurrent()
        assertEquals(listOf("Kursaal", "Square", "Church", "Kursaal"), played())
        finishStory()
        finishStory()
        finishStory()
        assertEquals(listOf("Kursaal", "Square", "Church", "Kursaal", "Church", "Square"), played())
        assertEquals(listOf("Kursaal", "Church", "Square"), told)
        assertIs<StoryState.Finished>(teller.state.value)
    }

    @Test
    fun `a place that was heard or is told now isn't told again by a tap, but a skipped one is`() = runTest {
        val tour = tour()
        assertFalse(tour.visit(kursaal)) // No tour.
        begin(tour)
        assertFalse(tour.visit(kursaal))
        tour.visit(square)
        runCurrent()
        tour.skip()
        breathe()
        assertEquals(listOf("Kursaal" to TourVisit.Now, "Square" to TourVisit.Skipped), tour.visits())
        finishStory()
        assertFalse(tour.visit(kursaal))
        assertTrue(tour.visit(square))
        runCurrent()
        assertEquals("Square", played().last())
        assertEquals(listOf("Kursaal"), told)
    }

    @Test
    fun `when a chosen place fails, the story before goes on`() = runTest {
        val tour = tour()
        begin(tour)
        tour.visit(church)
        runCurrent()
        narrator.fail(VoiceResult.Failed)
        breathe()
        assertEquals("Kursaal", played().last())
        assertEquals(TourVisit.Now, tour.state.value.stops.first().visit)
    }

    @Test
    fun `a chosen place ends a pause, and stopping the tour counts what was interrupted`() = runTest {
        val tour = tour()
        begin(tour)
        tour.pause()
        runCurrent()
        tour.visit(church)
        runCurrent()
        assertEquals(TourPhase.Running, tour.state.value.phase)
        tour.stop()
        runCurrent()
        tour.undo()
        runCurrent()
        assertIs<StoryState.Speaking>(teller.state.value)
        log.id = 7
        tour.end()
        runCurrent()
        assertEquals(listOf("Kursaal", "Church"), told)
        assertEquals(listOf(TourVisit.Told, TourVisit.Told), tour.state.value.stops.map { it.visit })
        breathe()
        assertEquals(listOf("Kursaal", "Church"), played())
    }

    @Test
    fun `an interrupted story is told to its end, also when the time is up`() = runTest {
        val tour = tour(minutes = 15)
        begin(tour)
        tour.visit(church)
        runCurrent()
        wait(16 * 60_000L)
        finishStory()
        assertEquals("Kursaal", played().last())
        assertTrue(guide.said.isEmpty())
        finishStory()
        assertEquals(listOf(GuideLine.Kind.AskLast), kinds())
    }

    @Test
    fun `a chosen place between two stories silences the guide`() = runTest {
        val tour = tour(minutes = 15)
        begin(tour)
        finishStory()
        wait(10 * 60_000L + 1_000)
        assertTrue(tour.state.value.isSpeaking)
        tour.visit(church)
        runCurrent()
        assertEquals(1, guide.cut)
        assertEquals("Church", played().last())
    }

    @Test
    fun `the guide speaks of the sky after the story, once, and before the next one`() = runTest {
        val tour = tour()
        begin(tour)
        hints = listOf(SkyHint(GuideLine.Kind.Rain, 90), SkyHint(GuideLine.Kind.Sunset, 30, "Set"))
        walkTo(square)
        assertEquals(emptyList(), kinds())
        assertEquals(0, guide.knocks)
        finishStory()
        assertEquals(listOf(GuideLine.Kind.Rain), kinds())
        assertEquals(90, guide.said.single().inMinutes)
        assertFalse(guide.said.single().isStart)
        assertEquals(GuideLine.Kind.Rain, tour.state.value.says?.kind)
        wait(guide.millis + AutoTour.BREATH_MILLIS)
        // Not a second one in a row, but after the next story.
        assertEquals(listOf(GuideLine.Kind.Rain), kinds())
        assertEquals(listOf("Kursaal", "Square"), played())
        finishStory()
        assertEquals(listOf(GuideLine.Kind.Rain, GuideLine.Kind.Sunset), kinds())
        hints = listOf(SkyHint(GuideLine.Kind.Rain, 70), SkyHint(GuideLine.Kind.SunsetClear, 25, "Set"))
        wait(AutoTour.BETWEEN_HINTS_MILLIS)
        walkTo(square)
        assertEquals(2, guide.said.size)
    }

    @Test
    fun `where nothing is near, the next hint waits, but a thunderstorm doesn't`() = runTest {
        val tour = tour()
        begin(tour)
        hints = listOf(SkyHint(GuideLine.Kind.Rain, 15), SkyHint(GuideLine.Kind.Sunset, 20))
        finishStory()
        walkTo(0.005)
        wait(AutoTour.BETWEEN_HINTS_MILLIS / 2)
        walkTo(0.005)
        assertEquals(listOf(GuideLine.Kind.Rain), kinds())
        wait(AutoTour.BETWEEN_HINTS_MILLIS)
        walkTo(0.005)
        assertEquals(listOf(GuideLine.Kind.Rain, GuideLine.Kind.Sunset), kinds())
        hints = listOf(SkyHint(GuideLine.Kind.Thunderstorm, 10))
        wait(guide.millis + AutoTour.BREATH_MILLIS)
        walkTo(0.005)
        assertEquals(GuideLine.Kind.Thunderstorm, kinds().last())
    }

    @Test
    fun `rain is said again when it is news, and on a new tour`() = runTest {
        val tour = tour()
        begin(tour)
        finishStory()
        for (id in listOf("wet 1", "wet 1", "wet 2")) {
            hints = listOf(SkyHint(GuideLine.Kind.Rain, 15, id))
            walkTo(0.005)
            wait(AutoTour.BETWEEN_HINTS_MILLIS + 10_000)
        }
        assertEquals(2, guide.said.size)
        tour.end()
        begin(tour)
        finishStory()
        assertEquals(3, guide.said.size)
    }

    @Test
    fun `at the start, the guide says what to expect, and then the first story begins`() = runTest {
        startHints = { if (currentTime < 1_000) null else listOf(SkyHint(GuideLine.Kind.HotRain, 50)) }
        val tour = tour()
        begin(tour)
        walkTo(square)
        assertEquals(emptyList(), played())
        wait(1_000)
        assertEquals(listOf(GuideLine.Kind.HotRain), kinds())
        assertTrue(guide.said.single().isStart)
        // The weather changes meanwhile, and it stays the only hint.
        startHints = { listOf(SkyHint(GuideLine.Kind.Rain, 15, "wet 1")) }
        wait(guide.millis + AutoTour.BREATH_MILLIS)
        assertEquals(listOf("Kursaal"), played())
        finishStory()
        assertEquals(listOf("Kursaal", "Square"), played())
        assertEquals(1, guide.said.size)
    }

    @Test
    fun `also without a chosen place, the first story waits for the forecast`() = runTest {
        startHints = { if (currentTime < 1_000) null else listOf(SkyHint(GuideLine.Kind.Hot, 0)) }
        val tour = tour()
        tour.start()
        walkTo(square)
        assertEquals(emptyList(), played())
        wait(1_200)
        assertEquals(listOf(GuideLine.Kind.Hot), kinds())
        wait(guide.millis + AutoTour.BREATH_MILLIS)
        assertEquals(listOf("Square"), played())
    }

    @Test
    fun `the first story doesn't wait long for the forecast, which is said after it`() = runTest {
        var known: List<SkyHint>? = null
        startHints = { known }
        val tour = tour()
        begin(tour)
        wait(AutoTour.OPENING_MILLIS - 300)
        assertEquals(emptyList(), played())
        wait(600)
        assertEquals(listOf("Kursaal"), played())
        known = listOf(SkyHint(GuideLine.Kind.Hot, 0))
        finishStory()
        assertEquals(listOf(GuideLine.Kind.Hot), kinds())
    }

    @Test
    fun `after a pause at the start, the guide only says what still counts`() = runTest {
        startHints = { if (currentTime < 60_000) listOf(SkyHint(GuideLine.Kind.RainLater, 50)) else listOf(SkyHint(GuideLine.Kind.Cloudy, 0)) }
        val tour = tour()
        begin(tour)
        wait(1_000)
        tour.pause()
        wait(60_000)
        tour.resume()
        wait(guide.millis + AutoTour.BREATH_MILLIS)
        assertEquals(listOf(GuideLine.Kind.RainLater, GuideLine.Kind.Cloudy), kinds())
        wait(guide.millis + AutoTour.BREATH_MILLIS)
        assertEquals(listOf("Kursaal"), played())
    }

    @Test
    fun `a pause, another place and a stop at the start lose nothing`() = runTest {
        startHints = { listOf(SkyHint(GuideLine.Kind.Hot, 0)) }
        val tour = tour()
        begin(tour)
        wait(1_000)
        tour.pause()
        wait(60_000)
        assertEquals(emptyList(), played())
        tour.resume()
        wait(1_000)
        assertEquals(2, guide.said.size)
        // Tapped while the guide speaks.
        assertTrue(tour.visit(church))
        runCurrent()
        assertEquals(listOf("Church"), played())
        finishStory()
        assertEquals(listOf("Church", "Kursaal"), played())
        assertEquals(2, guide.said.size)
        tour.end()
        begin(tour)
        tour.stop()
        tour.end()
        wait(60_000)
        assertEquals(2, played().size)
    }

    @Test
    fun `the place that waits at the start isn't told twice when the user taps it`() = runTest {
        startHints = { listOf(SkyHint(GuideLine.Kind.Hot, 0)) }
        val tour = tour()
        begin(tour)
        tour.visit(kursaal)
        runCurrent()
        finishStory()
        wait(60_000)
        assertEquals(listOf("Kursaal"), played())
    }

    @Test
    fun `a hint that was cut is tried once more`() = runTest {
        val tour = tour()
        begin(tour)
        finishStory()
        hints = listOf(SkyHint(GuideLine.Kind.Rain, 90))
        walkTo(0.005)
        repeat(3) {
            isBusy.value = true
            breathe()
            isBusy.value = false
            breathe()
            walkTo(0.005)
        }
        assertEquals(2, guide.said.size)
        assertEquals(2, guide.cut)
    }

    @Test
    fun `no hint replaces the question at the end, and none comes in a pause or after the time`() = runTest {
        val tour = tour(minutes = 15)
        begin(tour)
        finishStory()
        wait(10 * 60_000L)
        assertEquals(listOf(GuideLine.Kind.Ask), kinds())
        wait(10_000)
        hints = listOf(SkyHint(GuideLine.Kind.Rain, 90))
        walkTo(0.005)
        assertEquals(listOf(GuideLine.Kind.Ask), kinds())
        tour.pause()
        walkTo(0.005)
        assertEquals(1, guide.said.size)
        tour.resume()
        runCurrent()
        tour.decline()
        breathe()
        assertEquals(listOf(GuideLine.Kind.Ask, GuideLine.Kind.Rain), kinds())
        wait(5 * 60_000L)
        assertEquals(GuideLine.Kind.Bye, kinds().last())
        val asked = skyAsked
        walkTo(0.005)
        assertEquals(asked, skyAsked)
        assertEquals(3, guide.said.size)
    }

    @Test
    fun `the end is not knocked for while the guide only speaks of the sky`() = runTest {
        val tour = tour(minutes = 15)
        begin(tour)
        finishStory()
        wait(10 * 60_000L - currentTime - 2_000)
        hints = listOf(SkyHint(GuideLine.Kind.Sunset, 30))
        walkTo(0.005)
        assertEquals(listOf(GuideLine.Kind.Sunset), kinds())
        wait(10_000)
        assertEquals(listOf(GuideLine.Kind.Sunset, GuideLine.Kind.Ask), kinds())
        assertEquals(0, guide.knocks)
    }

    /** As in the app, where work begins at once and not a moment later. */
    private fun TestScope.tourAtOnce(minutes: Int = 60): AutoTour {
        tour(minutes)
        val scope = CoroutineScope(backgroundScope.coroutineContext + UnconfinedTestDispatcher(testScheduler))
        return AutoTour(teller, walk, { currentTime }, scope, isBusy, { minutes }, { adds }, guide, log, sky) { told += it.title }
    }

    @Test
    fun `a guide that has only words for the screen doesn't hold up the tour`() = runTest {
        guide.millis = 0
        startHints = { listOf(SkyHint(GuideLine.Kind.Sunny, 0)) }
        val tour = tourAtOnce()
        tour.start(kursaal)
        runCurrent()
        breathe()
        assertEquals(listOf(GuideLine.Kind.Sunny), kinds())
        assertEquals(listOf("Kursaal"), played())
    }

    @Test
    fun `without an answer to a question that was only written, the tour still ends`() = runTest {
        guide.millis = 0
        val tour = tourAtOnce(minutes = 15)
        tour.start(kursaal)
        runCurrent()
        finishStory()
        wait(20 * 60_000L)
        assertEquals(TourPhase.Over, tour.state.value.phase)
    }

    @Test
    fun `a tour that ends as soon as it goes on needs no position any more`() = runTest {
        guide.millis = 0
        val tour = tourAtOnce(minutes = 15)
        tour.start(kursaal)
        runCurrent()
        walkTo(town)
        wait(15 * 60_000L)
        // The story took all the time, and the user has said no.
        finishStory()
        assertEquals(GuideLine.Kind.AskLast, kinds().last())
        tour.pause()
        wait(10 * 60_000L)
        walkTo(town)
        tour.resume()
        breathe()
        assertEquals(TourPhase.Over, tour.state.value.phase)
        assertEquals(0, walk.subscriptionCount.value)
        assertEquals("end", log.events.last())
    }

    @Test
    fun `whoever walks on hears nothing about the start again`() = runTest {
        log.id = 7
        startHints = { listOf(SkyHint(GuideLine.Kind.RainLater, 90)) }
        val tour = tour(minutes = 15)
        tour.start(kursaal)
        runCurrent()
        breathe()
        wait(6_000)
        finishStory()
        wait(20 * 60_000L)
        assertEquals(TourPhase.Over, tour.state.value.phase)
        startHints = { listOf(SkyHint(GuideLine.Kind.Sunny, 0, "start")) }
        walkTo(town)
        tour.extend()
        wait(20_000)
        assertFalse(GuideLine.Kind.Sunny in kinds())
    }
}
