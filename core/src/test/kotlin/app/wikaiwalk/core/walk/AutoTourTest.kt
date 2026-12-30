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
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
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

    private fun place(id: Long, title: String, latitude: Double) = Article(id, "en", title, latitude, 0.0, "https://x/$id", 1, wikidataId = "Q$id")

    private fun TestScope.tour(minutes: Int = 60): AutoTour {
        val settings = SettingsKeeper(store) { "en" }
        teller = StoryTeller(
            ArticleTexts(WikipediaClient(http), store) { Settings() },
            AiStories({ FakeStoryModel() }, KeyKeeper(store, KeyCipher(MemoryKeySource())), store, settings),
            narrator, { currentTime }, backgroundScope,
        )
        return AutoTour(teller, walk, { currentTime }, backgroundScope, isBusy, { minutes }) { told += it.title }.also { runCurrent() }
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
}
