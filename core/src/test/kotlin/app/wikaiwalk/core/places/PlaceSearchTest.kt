@file:OptIn(ExperimentalCoroutinesApi::class)

package app.wikaiwalk.core.places

import app.wikaiwalk.core.map.MapView
import app.wikaiwalk.core.settings.Settings
import app.wikaiwalk.core.storage.MemoryTextStore
import app.wikaiwalk.core.wiki.Article
import app.wikaiwalk.core.wiki.FakeHttpClient
import app.wikaiwalk.core.wiki.FoundPlace
import app.wikaiwalk.core.wiki.HttpAnswer
import app.wikaiwalk.core.wiki.WikiProblem
import app.wikaiwalk.core.wiki.WikipediaClient
import java.io.IOException
import java.net.URLDecoder
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest

class PlaceSearchTest {
    private val http = FakeHttpClient()
    private val typed = MutableStateFlow("")
    private val seen = mutableListOf<PlaceSearchState>()
    private var isConnected = true
    private var settings = Settings()
    private val now get() = seen.last()
    private val asked get() = http.requests.map { URLDecoder.decode(it, "UTF-8") }

    private fun TestScope.search() {
        val search = PlaceSearch(WikipediaClient(http), { currentTime }, { isConnected }) { settings }
        backgroundScope.launch { search.results(typed).collect { seen += it } }
        runCurrent()
    }

    /** Like Wikipedia, the pages don't come in the order of their [index]. */
    private fun page(id: Int, title: String, description: String, index: Int, more: String = "") =
        """{"pageid":$id,"title":"$title","description":"$description","index":$index,"fullurl":"https://x/$id"$more}"""

    private fun town(id: Int, title: String, index: Int, type: String = "city") =
        page(id, title, "City in Italy", index, ""","pageprops":{"wikibase_item":"Q$id"},"coordinates":[{"lat":43.77,"lon":11.25,"type":"$type"}]""")

    private fun sight(id: Int, title: String, index: Int) =
        page(id, title, "Bridge", index, ""","pageprops":{"wikibase_item":"Q$id"},"coordinates":[{"lat":43.76,"lon":11.25,"type":"landmark"}]""")

    private fun answer(vararg pages: String) = HttpAnswer(200, """{"query":{"pages":[${pages.joinToString()}]}}""")

    private val florence get() = answer(
        sight(3, "Florence Cathedral", 3), page(9, "Florence Nightingale", "English nurse", 1), town(1, "Florence", 2), sight(4, "Florence Bridge", 4),
    )

    @Test
    fun `towns and sights come apart, in Wikipedia's order, and what has no point is left out`() = runTest {
        http.add(florence)
        search()
        typed.value = "Flor"
        advanceTimeBy(5_000)
        assertEquals(listOf("Florence"), now.areas.map { it.article.title })
        assertEquals(listOf("Florence Cathedral", "Florence Bridge"), now.sights.map { it.article.title })
        assertEquals("City in Italy", now.areas.single().description)
        assertFalse(now.isSearching)
        assertTrue("generator=prefixsearch" in asked.single() && "gpssearch=Flor&" in asked.single(), asked.single())
    }

    @Test
    fun `fast typing asks once, after the pause`() = runTest {
        http.add(florence)
        search()
        for (word in listOf("F", "Fl", "Flo", "Flor")) {
            typed.value = word
            advanceTimeBy(PlaceSearch.PAUSE_MILLIS / 2)
        }
        assertEquals(0, http.requests.size)
        assertTrue(now.isSearching)
        advanceTimeBy(5_000)
        assertEquals(1, http.requests.size)
    }

    @Test
    fun `an answer to an older word never shows`() = runTest {
        http.add(florence)
        http.add(answer(town(5, "Hallstatt", 1), sight(6, "Hallstatt Museum", 2), sight(7, "Hallstatt Lake", 3)))
        http.waitFor = { if ("Flor" in it) awaitCancellation() }
        search()
        typed.value = "Flor"
        advanceTimeBy(5_000)
        typed.value = "Hall"
        advanceTimeBy(5_000)
        assertEquals(2, http.requests.size)
        assertTrue(seen.none { state -> state.places.any { "Florence" in it.article.title } })
        assertEquals(3, now.places.size)
    }

    @Test
    fun `what still fits stays while the next letters are asked, the rest goes at once`() = runTest {
        http.add(florence)
        search()
        typed.value = "Florence"
        advanceTimeBy(5_000)
        typed.value = "Florence C"
        runCurrent()
        assertEquals(listOf("Florence Cathedral"), now.places.map { it.article.title })
        typed.value = "Giverny"
        runCurrent()
        assertEquals(emptyList(), now.places)
        typed.value = " "
        advanceTimeBy(5_000)
        assertEquals(PlaceSearchState(), now)
        assertEquals(1, http.requests.size)
    }

    @Test
    fun `the language of the profile comes first, then English, and the same place counts once`() = runTest {
        settings = Settings(language = "de")
        http.add(answer(town(1, "Florenz", 1)))
        http.add(florence)
        search()
        typed.value = "Floren"
        advanceTimeBy(5_000)
        assertTrue(asked[0].startsWith("https://de.") && asked[1].startsWith("https://en."), asked.toString())
        assertEquals(listOf("Florenz", "Florence Cathedral", "Florence Bridge"), now.places.map { it.article.title })
    }

    @Test
    fun `with few names, the texts are searched too, and the exact name comes first`() = runTest {
        http.add(answer())
        http.add(answer(sight(3, "Florence Cathedral", 1), sight(4, "Old Bridge", 2), town(1, "Florence", 3)))
        search()
        typed.value = "florence"
        advanceTimeBy(5_000)
        assertTrue("gsrsearch=florence&" in asked[1], asked[1])
        assertEquals(listOf("Florence", "Florence Cathedral", "Old Bridge"), now.places.map { it.article.title })
    }

    @Test
    fun `nothing found is said only after both searches`() = runTest {
        http.add(answer())
        http.add(HttpAnswer(200, """{"batchcomplete":true}"""))
        search()
        typed.value = "Xyzzy"
        advanceTimeBy(5_000)
        assertTrue(now.isNothingFound)
        assertTrue(seen.dropLast(1).none { it.isNothingFound })
    }

    @Test
    fun `without a connection nothing is asked, and it says why`() = runTest {
        isConnected = false
        search()
        typed.value = "Florence"
        advanceTimeBy(5_000)
        assertEquals(WikiProblem.NoConnection, now.problem)
        assertFalse(now.isNothingFound || now.isSearching)
        assertEquals(0, http.requests.size)
    }

    @Test
    fun `when Wikipedia can't be reached, the second language doesn't wait for it too`() = runTest {
        settings = Settings(language = "de")
        http.otherwise = { throw IOException("No way there") }
        search()
        typed.value = "Florence"
        while (now.problem == null) advanceTimeBy(1_000)
        assertEquals(WikiProblem.NoConnection, now.problem)
        assertTrue(asked.all { it.startsWith("https://de.") }, asked.toString())
    }

    @Test
    fun `after too many requests the next word waits as long as Wikipedia says`() = runTest {
        http.otherwise = { HttpAnswer(429, "", retryAfter = "30") }
        search()
        typed.value = "Florence"
        while (now.problem == null) advanceTimeBy(1_000)
        assertEquals(WikiProblem.TooManyRequests, now.problem)
        val before = http.requests.size
        typed.value = "Giverny"
        advanceTimeBy(25_000)
        assertEquals(before, http.requests.size)
        advanceTimeBy(10_000)
        assertEquals(before + 1, http.requests.size)
    }

    private fun found(type: String?, id: Long = 1) = FoundPlace(Article(id, "en", "Place $id", 1.0, 2.0, "https://x/$id", 1, placeType = type, isBroad = type != null && type != "landmark"))

    @Test
    fun `the bigger the area, the wider the view`() {
        val zooms = listOf("country", "state", "adm2nd", "adm3rd", "city", "landmark").map { found(it).zoom }
        assertEquals(zooms.sorted().distinct(), zooms)
        assertEquals(MapView.START_ZOOM, found(null).zoom)
        assertFalse(found("event").isArea)
        assertEquals(MapView.START_ZOOM, found("event").zoom)
    }

    @Test
    fun `the last ten searches stay after a restart, the newest first and each once`() {
        val store = MemoryTextStore()
        val history = SearchHistory(store)
        for (id in 1L..12) history.add(found("city", id))
        history.add(found("city", 5))
        val ids = listOf(5L, 12, 11, 10, 9, 8, 7, 6, 4, 3)
        assertEquals(ids, SearchHistory(store).places.value.map { it.article.id })
        history.clear()
        assertEquals(emptyList(), SearchHistory(store).places.value)
        store.write(SearchHistory.FILE, "broken")
        assertEquals(emptyList(), SearchHistory(store).places.value)
    }
}
