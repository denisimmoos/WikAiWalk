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
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class NearbyArticlesTest {
    private val http = FakeHttpClient()
    private val store = MemoryTextStore()
    private val country = FakeCountrySource("US")
    private var settings = Settings()

    private fun TestScope.nearby() =
        NearbyArticles(WikipediaClient(http), store, Clock { currentTime }, WallClock { 1_000_000 + currentTime }, country) { settings }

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
    fun `another address is asked at once, whatever happened to the one before`() = runTest {
        settings = Settings(wikiAddress = "https://wrong.example/api")
        repeat(3) { http.add(null) }
        val nearby = nearby()
        assertEquals(WikiProblem.NoConnection, nearby.at(0.0).problem)
        settings = Settings()
        http.add(city())
        assertEquals(NearbyState(nearby.at(0.0).articles), nearby.at(0.0))
        assertEquals(4, http.requests.size)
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
        country.code = null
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

    /** Made-up places. "Q1 Bridge" is the place Q1 with the title Bridge. */
    private fun places(vararg names: String) = HttpAnswer(
        200,
        names.withIndex().joinToString(",", """{"query":{"pages":[""", "]}}") { (index, name) ->
            val (id, title) = name.split(" ", limit = 2)
            """{"pageid":${index + 1},"title":"$title","lastrevid":1,"fullurl":"https://x/$index",
               "coordinates":[{"lat":43.32,"lon":-1.98}],"pageprops":{"wikibase_item":"$id"}}"""
        },
    )

    private fun NearbyState.titles() = articles?.map { "${it.language} ${it.title}" }
    private fun asked() = http.requests.map { it.substringAfter("//").substringBefore('.') }

    @Test
    fun `the language of the country is searched too, and a place in both appears once`() = runTest {
        country.code = "DE"
        http.add(places("Q1 Bridge", "Q2 Town"))
        http.add(places("Q1 Brücke", "Q3 Brunnen"))
        val nearby = nearby()
        assertEquals(listOf("en Bridge", "en Town", "de Brunnen"), nearby.at(0.0).titles())
        nearby.at(100.0)
        assertEquals(listOf("en", "de"), asked())
    }

    @Test
    fun `with several languages in a country the one that knows most is kept for the region`() = runTest {
        country.code = "CH"
        http.add(places("Q1 Bridge"))
        http.add(places("Q2 Turm"))
        http.add(places("Q1 Pont", "Q3 Tour", "Q4 Fontaine"))
        http.add(places())
        val nearby = nearby()
        assertEquals(listOf("en Bridge", "fr Tour", "fr Fontaine"), nearby.at(0.0).titles())
        repeat(2) { http.add(places("Q5 X")) }
        nearby.at(400.0)
        assertEquals(listOf("en", "de", "fr", "it", "en", "fr"), asked())
        // Another region is compared again.
        repeat(4) { http.add(places("Q5 X")) }
        nearby.at(30_000.0)
        assertEquals(listOf("en", "de", "fr", "it"), asked().takeLast(4))
    }

    @Test
    fun `the own language is not asked twice in its own country`() = runTest {
        country.code = "DE"
        settings = Settings(language = "de")
        http.add(places("Q1 Brücke"))
        nearby().at(0.0)
        assertEquals(listOf("de"), asked())
    }

    @Test
    fun `when only the second language fails, the places of the first are shown and the rest comes later`() = runTest {
        country.code = "DE"
        http.add(places("Q1 Bridge"))
        repeat(3) { http.add(null) }
        val nearby = nearby()
        val half = nearby.at(0.0)
        assertEquals(listOf("en Bridge"), half.titles())
        assertEquals(WikiProblem.NoConnection, half.problem)
        advanceTimeBy(10_001)
        http.add(places("Q1 Bridge"))
        http.add(places("Q3 Brunnen"))
        val whole = nearby.at(0.0)
        assertEquals(listOf("en Bridge", "de Brunnen"), whole.titles())
        assertNull(whole.problem)
    }

    @Test
    fun `behind a border the languages are compared again, and saved places of the other side don't count`() = runTest {
        country.code = "AT"
        http.add(places("Q1 Bridge"))
        http.add(places("Q2 Turm"))
        val nearby = nearby()
        nearby.at(0.0)
        country.code = "SI"
        http.add(places("Q1 Bridge"))
        http.add(places("Q3 Stolp"))
        assertEquals(listOf("en Bridge", "sl Stolp"), nearby.at(100.0).titles())
        assertEquals(listOf("en", "de", "en", "sl"), asked())
    }

    @Test
    fun `without a country the user is asked, and the choice counts at once`() = runTest {
        country.code = null
        http.add(places("Q1 Bridge"))
        val nearby = nearby()
        assertTrue(nearby.at(0.0).isCountryUnknown)
        assertTrue(nearby.at(0.0).isCountryUnknown, "also with saved places")
        settings = Settings(country = "DE")
        http.add(places("Q1 Bridge"))
        http.add(places("Q3 Brunnen"))
        val known = nearby.at(0.0)
        assertEquals(listOf("en Bridge", "de Brunnen"), known.titles())
        assertFalse(known.isCountryUnknown)
        country.code = "FR"
        http.add(places("Q1 Bridge"))
        http.add(places("Q4 Tour"))
        assertEquals(listOf("en Bridge", "fr Tour"), nearby.at(100.0).titles(), "what the app knows wins")
    }

    @Test
    fun `chosen Wikipedias are all searched, and nothing else`() = runTest {
        country.code = "ES"
        settings = Settings(wikis = listOf("als", "fr"))
        http.add(places())
        http.add(places("Q1 Brugg"))
        http.add(places("Q1 Pont", "Q2 Tour"))
        val nearby = nearby()
        assertEquals(listOf("als Brugg", "fr Tour"), nearby.at(0.0).titles())
        assertEquals(listOf("en", "als", "fr"), asked())
        settings = Settings(language = "de", wikis = emptyList())
        http.add(places())
        assertEquals(emptyList(), nearby.at(0.0).titles())
        assertEquals("de", asked().last(), "no English, because it was not chosen")
    }

    @Test
    fun `every country code is known by its two letters`() {
        assertEquals(listOf("de", "fr", "it"), languagesOf("ch"))
        assertEquals(listOf("en"), languagesOf("US"))
    }

    @Test
    fun `a few steps don't look for the country again`() = runTest {
        country.code = "DE"
        repeat(2) { http.add(places("Q1 Bridge")) }
        val nearby = nearby()
        for (north in 0..40 step 5) nearby.at(north.toDouble())
        assertEquals(1, country.asked)
    }

    @Test
    fun `when the connection is back, nobody waits for the end of the pause`() = runTest {
        var isConnected = false
        val nearby = NearbyArticles(WikipediaClient(http), store, Clock { currentTime }, WallClock { 1_000_000 + currentTime }, country, { isConnected }) { settings }
        repeat(6) {
            repeat(3) { http.add(null) }
            nearby.at(0.0)
            advanceTimeBy(5 * 60_000L)
        }
        repeat(3) { http.add(null) }
        assertEquals(WikiProblem.NoConnection, nearby.at(0.0).problem)
        val asked = http.requests.size
        nearby.at(0.0)
        assertEquals(asked, http.requests.size)
        isConnected = true
        http.add(city())
        assertNull(nearby.at(0.0).problem)
        // A server that is down is not asked more often because of it.
        repeat(3) { http.add(null) }
        nearby.at(400.0)
        val after = http.requests.size
        nearby.at(400.0)
        assertEquals(after, http.requests.size)
    }

    @Test
    fun `with the screen off a wide answer lasts longer, and with the screen on the list is new at once`() = runTest {
        var isWatched = false
        repeat(3) { http.add(city()) }
        val nearby = NearbyArticles(WikipediaClient(http), store, Clock { currentTime }, WallClock { 1_000_000 + currentTime }, country, isWatched = { isWatched }) { settings }
        nearby.at(0.0)
        nearby.at(590.0)
        assertEquals(1, http.requests.size)
        nearby.at(610.0)
        assertEquals(2, http.requests.size)
        isWatched = true
        nearby.at(1000.0)
        assertEquals(3, http.requests.size)
    }

    @Test
    fun `where the answer holds only the nearest 50, it is asked as often as before`() = runTest {
        val crowded = (0 until 50).joinToString(",", """{"query":{"pages":[""", "]}}") {
            """{"pageid":$it,"title":"House $it","lastrevid":1,"fullurl":"https://x/$it","coordinates":[{"lat":${43.3209 + it * 0.00005},"lon":-1.9845}]}"""
        }
        repeat(2) { http.add(HttpAnswer(200, crowded)) }
        val nearby = NearbyArticles(WikipediaClient(http), store, Clock { currentTime }, WallClock { 1_000_000 + currentTime }, country, isWatched = { false }) { settings }
        nearby.at(0.0)
        nearby.at(310.0)
        assertEquals(2, http.requests.size)
    }
}
