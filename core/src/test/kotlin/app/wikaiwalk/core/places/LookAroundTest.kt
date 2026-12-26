@file:OptIn(ExperimentalCoroutinesApi::class)

package app.wikaiwalk.core.places

import app.wikaiwalk.core.WallClock
import app.wikaiwalk.core.location.Position
import app.wikaiwalk.core.map.MapView
import app.wikaiwalk.core.settings.Settings
import app.wikaiwalk.core.sights.CreditMeter
import app.wikaiwalk.core.sights.GeoapifyClient
import app.wikaiwalk.core.sights.NearbySights
import app.wikaiwalk.core.storage.MemoryTextStore
import app.wikaiwalk.core.usage.FakeAllowance
import app.wikaiwalk.core.wiki.Article
import app.wikaiwalk.core.wiki.FakeCountrySource
import app.wikaiwalk.core.wiki.FakeHttpClient
import app.wikaiwalk.core.wiki.HttpAnswer
import app.wikaiwalk.core.wiki.NearbyArticles
import app.wikaiwalk.core.wiki.WikiProblem
import app.wikaiwalk.core.wiki.WikipediaClient
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest

class LookAroundTest {
    private val http = FakeHttpClient()
    private val store = MemoryTextStore()
    private val middles = MutableSharedFlow<Position>(extraBufferCapacity = 1000)
    private var seen = LookedAt()
    private val isWatched = MutableStateFlow(true)

    private fun TestScope.look() {
        val time = WallClock { 1_800_000_000_000 + currentTime }
        val sights = NearbySights(GeoapifyClient(http, CreditMeter(store, time), FakeAllowance(), time), store, { currentTime }, time) { null }
        val articles = NearbyArticles(WikipediaClient(http), store, { currentTime }, time, FakeCountrySource()) { Settings() }
        backgroundScope.launch { LookAround(articles, sights, isWatched = isWatched).at(middles).collect { seen = it } }
        runCurrent()
    }

    private fun answer(id: Int, latitude: Double) = HttpAnswer(
        200,
        """{"query":{"pages":[{"pageid":$id,"title":"A$id","fullurl":"https://x/$id","coordinates":[{"lat":$latitude,"lon":8.0}]}]}}""",
    )

    private fun at(latitude: Double) = Position(latitude, 8.0, 0.0, 0)

    @Test
    fun `a long way over the map is one search, and what was found before stays`() = runTest {
        look()
        http.add(answer(1, 47.0))
        middles.emit(at(47.0))
        advanceTimeBy(LookAround.STILL_MILLIS + 1)
        assertEquals(listOf(1L), seen.articles.map { it.id })
        repeat(100) {
            middles.emit(at(47.0 + it * 0.01))
            delay(50)
        }
        assertEquals(1, http.requests.size)
        http.add(answer(2, 48.0))
        middles.emit(at(48.0))
        advanceTimeBy(LookAround.STILL_MILLIS + 1)
        assertEquals(listOf(2L, 1L), seen.articles.map { it.id })
        middles.emit(at(47.001))
        advanceTimeBy(60_000)
        assertEquals(2, http.requests.size, "a saved search covers it")
    }

    @Test
    fun `after a failure it tries again by itself`() = runTest {
        look()
        repeat(3) { http.add(null) }
        middles.emit(at(47.0))
        advanceTimeBy(10_000)
        assertEquals(WikiProblem.NoConnection, seen.nearby.problem)
        http.add(answer(1, 47.0))
        advanceTimeBy(2 * LookAround.TRY_AGAIN_MILLIS)
        assertEquals(listOf(1L) to null, seen.articles.map { it.id } to seen.nearby.problem)
    }

    @Test
    fun `sorted by the middle of the map, with the distance from the user`() {
        fun article(id: Long, latitude: Double) = Article(id, "en", "A$id", latitude, 0.0, "https://x/$id", 1)
        val near = article(1, 0.001)
        val places = nearestToMiddle(listOf(near, article(2, 0.1), near), emptyList(), 0.0, 0.0, 0.1, 0.0)
        assertEquals(listOf(2L, 1L), places.map { it.article.id })
        assertEquals(111.2, places.last().distanceMeters, 0.5)
    }

    @Test
    fun `the middle of the map is a position`() {
        val view = MapView.of(47.55, 7.79)
        assertEquals(47.55, view.latitude, 1e-9)
        assertEquals(7.79, view.longitude, 1e-9)
    }

    @Test
    fun `with the screen off nothing is asked, and it goes on afterwards`() = runTest {
        look()
        repeat(3) { http.add(null) }
        middles.emit(at(47.0))
        advanceTimeBy(10_000)
        val asked = http.requests.size
        isWatched.value = false
        advanceTimeBy(3_600_000)
        assertEquals(asked, http.requests.size)
        http.add(answer(1, 47.0))
        isWatched.value = true
        advanceTimeBy(LookAround.TRY_AGAIN_MILLIS)
        assertEquals(listOf(1L), seen.articles.map { it.id })
    }
}
