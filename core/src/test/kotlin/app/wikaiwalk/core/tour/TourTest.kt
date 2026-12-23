@file:OptIn(ExperimentalCoroutinesApi::class)

package app.wikaiwalk.core.tour

import app.wikaiwalk.core.Clock
import app.wikaiwalk.core.WallClock
import app.wikaiwalk.core.location.LocationEvent
import app.wikaiwalk.core.location.LocationSource
import app.wikaiwalk.core.location.Position
import app.wikaiwalk.core.location.ReplayLocationSource
import app.wikaiwalk.core.settings.Settings
import app.wikaiwalk.core.storage.MemoryTextStore
import app.wikaiwalk.core.voice.FakeNarrator
import app.wikaiwalk.core.voice.NarratorState
import app.wikaiwalk.core.voice.StoryTeller
import app.wikaiwalk.core.voice.VoiceResult
import app.wikaiwalk.core.wiki.Article
import app.wikaiwalk.core.wiki.ArticleTexts
import app.wikaiwalk.core.wiki.FakeHttpClient
import app.wikaiwalk.core.wiki.HttpAnswer
import app.wikaiwalk.core.wiki.HttpClient
import app.wikaiwalk.core.wiki.NearbyArticles
import app.wikaiwalk.core.wiki.WikipediaClient
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import java.io.IOException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Walks through San Sebastian with real answers of Wikipedia, a replayed GPS and a silent voice. */
class TourTest {
    private val narrator = FakeNarrator()
    private var isOnline = true
    private val store = MemoryTextStore()
    private var settings = Settings()
    private val logged = mutableListOf<String>()

    private val http = object : HttpClient {
        val nearby = FakeHttpClient.saved("san-sebastian-en")
        val text = FakeHttpClient.saved("text-kursaal-en")

        override suspend fun get(url: String): HttpAnswer = when {
            !isOnline -> throw IOException("No connection")
            "geosearch" in url -> nearby
            else -> text
        }
    }

    private fun TestScope.tour(source: LocationSource): Tour {
        val settings = { settings }
        val clock = Clock { currentTime }
        val client = WikipediaClient(http)
        val nearby = NearbyArticles(client, store, clock, WallClock { currentTime }, settings)
        val teller = StoryTeller(ArticleTexts(client, store, settings), narrator, backgroundScope)
        val log = object : LogFile {
            override fun append(line: String) {
                logged += line
            }
        }
        return Tour(
            Surroundings(source, clock, nearby, backgroundScope),
            teller,
            TourMemory(store, WallClock { currentTime }),
            WalkLog(log, clock, WallClock { currentTime }),
            clock,
            settings,
            backgroundScope,
        )
    }

    /** Lets the time pass. Every story takes [storySeconds]. */
    private fun TestScope.walk(seconds: Int, storySeconds: Int = 40) {
        var speaking = 0
        repeat(seconds) {
            advanceTimeBy(1000)
            runCurrent()
            speaking = if (narrator.state.value is NarratorState.Speaking) speaking + 1 else 0
            if (speaking == storySeconds) narrator.finish()
        }
    }

    private fun told() = narrator.played.map { it.article.title }

    private fun fix(second: Int, latitude: Double, longitude: Double, accuracy: Double = 8.0) =
        ReplayLocationSource.Step(second * 1000L, LocationEvent.Fix(Position(latitude, longitude, accuracy, second * 1000L)))

    /** Standing at one place, with a new position every 2 seconds. */
    private fun standing(latitude: Double, longitude: Double, seconds: IntRange, accuracy: Double = 8.0) =
        seconds.step(2).map { fix(it, latitude, longitude, accuracy) }

    private val atKursaal = 43.3243 to -1.9781

    @Test
    fun `a walk announces the spots along the way, each once, and always the same`() {
        val tours = List(2) {
            narrator.played.clear()
            runTest {
                val tour = tour(ReplayLocationSource.ofWalk("old-town"))
                tour.start()
                walk(1210)
            }
            told()
        }
        assertEquals(
            listOf(
                "Basilica of Saint Mary of the Chorus",
                "San Sebastián",
                "Beach of La Concha",
            ),
            tours[0],
        )
        assertEquals(tours[0], tours[1])
    }

    @Test
    fun `standing still tells a spot once, and two spots at once one after the other`() = runTest {
        // Between the castle and the hill it stands on.
        val tour = tour(ReplayLocationSource(standing(43.3249, -1.98895, 0..900)))
        tour.start()
        walk(899)
        assertEquals(listOf("La Mota Castle (San Sebastián)", "Urgull"), told())
        tour.stop()
    }

    @Test
    fun `there is a minute of quiet between two stories`() = runTest {
        val tour = tour(ReplayLocationSource(standing(43.3249, -1.98895, 0..900)))
        tour.start()
        walk(10)
        assertEquals(TourPhase.Speaking, tour.state.value.phase)
        narrator.finish()
        walk(59)
        assertEquals(TourPhase.Quiet, tour.state.value.phase)
        assertEquals(1, told().size)
        walk(3)
        assertEquals(2, told().size)
    }

    @Test
    fun `walking back doesn't repeat a spot`() = runTest {
        val (latitude, longitude) = atKursaal
        val there = standing(latitude, longitude, 0..100)
        val away = (0..60).map { fix(102 + it * 5, latitude, longitude + it * 0.00008) }
        val back = (0..60).map { fix(410 + it * 5, latitude, longitude + (60 - it) * 0.00008) }
        tour(ReplayLocationSource(there + away + back)).start()
        walk(720)
        assertEquals(listOf("Kursaal Congress Centre and Auditorium"), told())
    }

    @Test
    fun `a jump of the GPS announces nothing`() = runTest {
        val far = standing(43.3290, -1.9900, 0..60)
        val jump = listOf(fix(61, atKursaal.first, atKursaal.second), fix(63, atKursaal.first, atKursaal.second))
        val tour = tour(ReplayLocationSource(far + jump + standing(43.3290, -1.9900, 65..120)))
        tour.start()
        walk(120)
        assertEquals(emptyList(), told())
    }

    @Test
    fun `a new position far away is believed when it stays, as after a tunnel`() = runTest {
        val far = standing(43.3290, -1.9900, 0..60)
        tour(ReplayLocationSource(far + standing(atKursaal.first, atKursaal.second, 62..120))).start()
        walk(120)
        assertEquals(listOf("Kursaal Congress Centre and Auditorium"), told())
    }

    @Test
    fun `nothing is announced with a rough position`() = runTest {
        val (latitude, longitude) = atKursaal
        val tour = tour(ReplayLocationSource(standing(latitude, longitude, 0..60, 150.0) + standing(latitude, longitude, 62..100)))
        tour.start()
        walk(60)
        assertEquals(TourPhase.Searching, tour.state.value.phase)
        assertEquals(emptyList(), told())
        walk(10)
        assertEquals(1, told().size)
    }

    @Test
    fun `a story without internet is tried again later`() = runTest {
        val (latitude, longitude) = atKursaal
        val tour = tour(ReplayLocationSource(standing(latitude, longitude, 0..900)))
        isOnline = false
        tour.start()
        walk(100)
        assertEquals(TourPhase.Walking, tour.state.value.phase)
        isOnline = true
        walk(100)
        assertEquals(listOf("Kursaal Congress Centre and Auditorium"), told())
    }

    @Test
    fun `a missing text doesn't stop the tour`() = runTest {
        val (latitude, longitude) = atKursaal
        val tour = tour(ReplayLocationSource(standing(latitude, longitude, 0..900)))
        tour.start()
        walk(3)
        narrator.fail(VoiceResult.Failed)
        walk(2)
        assertEquals(TourPhase.Quiet, tour.state.value.phase)
        walk(170)
        assertEquals(1, told().size)
        walk(20)
        assertEquals(2, told().size, "the same spot gets a second chance after 3 minutes, because it was cut off")
    }

    @Test
    fun `pause keeps quiet until the user goes on`() = runTest {
        val (latitude, longitude) = atKursaal
        val tour = tour(ReplayLocationSource(standing(latitude, longitude, 0..900)))
        tour.start()
        tour.pause()
        walk(100)
        assertEquals(emptyList(), told())
        assertTrue(tour.state.value.isPaused)
        tour.resume()
        walk(3)
        assertEquals(1, told().size)
        tour.pause()
        walk(100)
        assertEquals(TourPhase.Speaking, tour.state.value.phase)
        assertTrue(tour.state.value.isPaused)
        tour.resume()
        walk(1)
        assertFalse(tour.state.value.isPaused)
    }

    @Test
    fun `next leaves a story and doesn't come back to it`() = runTest {
        val tour = tour(ReplayLocationSource(standing(43.3249, -1.98895, 0..900)))
        tour.start()
        walk(5)
        tour.next()
        walk(5)
        tour.next()
        walk(300)
        assertEquals(listOf("La Mota Castle (San Sebastián)", "Urgull"), told())
    }

    @Test
    fun `a tap plays any spot, even far away, and the tour goes on afterwards`() = runTest {
        val (latitude, longitude) = atKursaal
        val tour = tour(ReplayLocationSource(standing(latitude, longitude, 0..900)))
        tour.start()
        walk(5)
        tour.listen(tour.state.value.articles.single { it.title == "Tabakalera" })
        walk(20)
        assertEquals("Tabakalera", tour.state.value.current?.title)
        walk(100)
        assertEquals(listOf("Kursaal Congress Centre and Auditorium", "Tabakalera"), told())
        assertEquals(TourPhase.Walking, tour.state.value.phase)
    }

    @Test
    fun `a tap works without a tour too`() = runTest {
        val tour = tour(ReplayLocationSource(emptyList()))
        val article = Article(1, "en", "Kursaal", 0.0, 0.0, 1, 1, "https://x", 1)
        tour.listen(article)
        walk(2)
        assertEquals(listOf("Kursaal"), told())
        assertEquals(TourPhase.Stopped, tour.state.value.phase)
        tour.next()
        assertEquals(NarratorState.Idle, narrator.state.value)
    }

    @Test
    fun `stop ends everything, and a new tour starts fresh`() = runTest {
        val (latitude, longitude) = atKursaal
        val tour = tour(ReplayLocationSource(standing(latitude, longitude, 0..20)))
        tour.start()
        walk(5)
        tour.stop()
        assertEquals(TourState(), tour.state.value)
        assertEquals(NarratorState.Idle, narrator.state.value)
        walk(3)
        assertEquals(1, told().size)
        tour.start()
        walk(5)
        assertEquals(2, told().size)
    }

    @Test
    fun `a story that can't begin because of a call comes a little later`() = runTest {
        val (latitude, longitude) = atKursaal
        val tour = tour(ReplayLocationSource(standing(latitude, longitude, 0..900)))
        narrator.isBlocked = true
        tour.start()
        walk(10)
        assertEquals(TourPhase.Quiet, tour.state.value.phase)
        narrator.isBlocked = false
        walk(20)
        assertEquals(TourPhase.Speaking, tour.state.value.phase)
    }

    @Test
    fun `after a restart in the middle the tour is offered again and doesn't repeat itself`() = runTest {
        val source = ReplayLocationSource(standing(43.3249, -1.98895, 0..900))
        val first = tour(source)
        assertNull(first.interrupted.value)
        first.start()
        walk(5)
        narrator.stop()

        val second = tour(source)
        assertEquals(1, second.interrupted.value?.size)
        walk(100)
        assertEquals(1, told().size, "never speaks unasked")
        second.continueInterrupted()
        assertNull(second.interrupted.value)
        // The clock of this test ran on while the walk begins again, so only the state is compared.
        assertEquals(first.state.value.heard, second.state.value.heard)

        second.stop()
        assertNull(tour(source).interrupted.value)
    }

    @Test
    fun `an interrupted tour can be ended, and is forgotten after a while or when the file is broken`() = runTest {
        val source = ReplayLocationSource(emptyList())
        tour(source).start()
        val next = tour(source)
        next.forgetInterrupted()
        assertNull(next.interrupted.value)
        assertNull(tour(source).interrupted.value)

        tour(source).start()
        advanceTimeBy(7 * 60 * 60_000L)
        assertNull(tour(source).interrupted.value)

        store.texts["tour.json"] = "{"
        assertNull(tour(source).interrupted.value)
    }

    @Test
    fun `the walk log is off by default and can be replayed`() = runTest {
        val source = ReplayLocationSource.ofWalk("old-town")
        val tour = tour(source)
        tour.start()
        walk(100)
        assertEquals(emptyList(), logged)
        tour.stop()

        settings = Settings(writesWalkLog = true)
        tour.start()
        walk(700)
        assertTrue(logged.first().startsWith("# 0 tour started 1970-01-01T00:01:4"), logged.first())
        assertTrue(logged.any { "Speaking: Basilica of Saint Mary of the Chorus, " in it }, logged.toString())
        val fixes = logged.filterNot { it.startsWith("#") }
        assertTrue(fixes.size > 50 && fixes.all { Regex("\\d+,43\\.\\d{6},-1\\.\\d{6},\\d+").matches(it) }, fixes.toString())
    }

    @Test
    fun `the next spot is the closest one that is worth a story`() = runTest {
        val (latitude, longitude) = atKursaal
        val tour = tour(ReplayLocationSource(standing(latitude, longitude, 0..900)))
        assertNull(tour.state.value.nextSpot(Settings()))
        tour.start()
        walk(5)
        val next = tour.state.value.nextSpot(Settings())!!
        assertTrue(next.article.title != "Kursaal Congress Centre and Auditorium" && next.score.total >= 50, "$next")
    }
}
