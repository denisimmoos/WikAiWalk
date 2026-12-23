@file:OptIn(ExperimentalCoroutinesApi::class)

package app.wikaiwalk.core.wiki

import app.wikaiwalk.core.Clock
import app.wikaiwalk.core.WallClock
import app.wikaiwalk.core.location.Position
import app.wikaiwalk.core.settings.Settings
import app.wikaiwalk.core.storage.MemoryTextStore
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class NearbyArticlesTest {
    private val http = FakeHttpClient()
    private val store = MemoryTextStore()
    private var settings = Settings()

    private fun TestScope.nearby() =
        NearbyArticles(WikipediaClient(http), store, Clock { currentTime }, WallClock { 1_000_000 + currentTime }) { settings }

    /** Standing [north] metres north of the centre of San Sebastian. */
    private suspend fun NearbyArticles.at(north: Double): NearbyState =
        around(flowOf(Position(43.3209 + north / 111_195, -1.9845, 5.0, 0))).toList().last()

    private fun city() = FakeHttpClient.saved("san-sebastian-en")

    @Test
    fun `the same place within 15 minutes causes no second request`() = runTest {
        http.add(city())
        val nearby = nearby()
        val found = nearby.at(0.0)
        assertEquals(21, found.articles?.size)
        advanceTimeBy(14 * 60_000L)
        assertEquals(found, nearby.at(290.0))
        assertEquals(found, nearby().at(0.0), "after a restart of the app")
        assertEquals(1, http.requests.size)
    }

    @Test
    fun `asks again after 15 minutes or 300 metres`() = runTest {
        repeat(3) { http.add(city()) }
        val nearby = nearby()
        nearby.at(0.0)
        nearby.at(310.0)
        assertEquals(2, http.requests.size)
        advanceTimeBy(15 * 60_000L)
        nearby.at(310.0)
        assertEquals(3, http.requests.size)
    }

    @Test
    fun `without internet the saved places stay, and the app tries again after a pause`() = runTest {
        http.add(city())
        val nearby = nearby()
        nearby.at(0.0)
        repeat(3) { http.add(null) }
        val offline = nearby.at(400.0)
        assertEquals(21, offline.articles?.size)
        assertEquals(WikiProblem.NoConnection, offline.problem)

        assertEquals(offline, nearby.at(400.0), "no request during the pause")
        assertEquals(4, http.requests.size)

        advanceTimeBy(10_001)
        http.add(city())
        assertNull(nearby.at(400.0).problem)
    }

    @Test
    fun `far from every saved place there is nothing to show offline`() = runTest {
        repeat(3) { http.add(null) }
        assertEquals(NearbyState(null, problem = WikiProblem.NoConnection), nearby().at(5000.0))
    }

    @Test
    fun `English is asked when the own language has nothing`() = runTest {
        settings = Settings(language = "de")
        http.add(FakeHttpClient.saved("ocean-en"))
        http.add(city())
        assertEquals("en", nearby().at(0.0).articles?.first()?.language)
        assertEquals(listOf("https://de.", "https://en."), http.requests.map { it.take(11) })
    }

    @Test
    fun `another address or language doesn't use the saved places`() = runTest {
        repeat(3) { http.add(city()) }
        val nearby = nearby()
        nearby.at(0.0)
        settings = Settings(language = "de")
        nearby.at(0.0)
        settings = Settings(wikiAddress = "https://example.org/api.php")
        nearby.at(0.0)
        assertEquals(3, http.requests.size)
    }

    @Test
    fun `a broken file is ignored`() = runTest {
        store.texts["nearby.json"] = "[{\"address\":"
        http.add(city())
        assertEquals(21, nearby().at(0.0).articles?.size)
    }
}
