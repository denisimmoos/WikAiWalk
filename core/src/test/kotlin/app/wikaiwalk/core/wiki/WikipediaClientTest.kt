@file:OptIn(ExperimentalCoroutinesApi::class)

package app.wikaiwalk.core.wiki

import app.wikaiwalk.core.settings.Settings
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import java.net.URLDecoder
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class WikipediaClientTest {
    private suspend fun FakeHttpClient.nearby(settings: Settings = Settings(), language: String = "en") =
        WikipediaClient(this).nearby(settings, language, 43.32094, -1.98451)

    @Test
    fun `a city`() = runTest {
        val answer = FakeHttpClient(FakeHttpClient.saved("san-sebastian-en")).nearby()
        assertTrue(answer.complete)
        assertEquals(21, answer.articles.size)
        val kursaal = answer.articles.single { it.title == "Kursaal Congress Centre and Auditorium" }
        assertEquals("Q", kursaal.wikidataId?.take(1))
        assertFalse(kursaal.isBroad)
        assertTrue(answer.articles.single { it.title == "San Sebastián" }.isBroad)
        assertEquals("landmark", kursaal.placeType)
        assertEquals("https://en.wikipedia.org/wiki/Kursaal_Congress_Centre_and_Auditorium", kursaal.url)
        assertEquals(647.0, kursaal.distanceFrom(43.3209, -1.9845), 5.0)
        assertTrue(kursaal.imageUrl!!.startsWith("https://"))
    }

    @Test
    fun `a village in another language`() = runTest {
        val answer = FakeHttpClient(FakeHttpClient.saved("hallstatt-de")).nearby(language = "de")
        assertEquals(10, answer.articles.size)
        assertTrue(answer.articles.any { it.title == "Hallstätter Salzberg" && it.language == "de" })
    }

    @Test
    fun `a place without articles`() = runTest {
        assertEquals(NearbyAnswer(emptyList(), complete = true), FakeHttpClient(FakeHttpClient.saved("ocean-en")).nearby())
    }

    @Test
    fun `the request goes to the address in the settings`() = runTest {
        val http = FakeHttpClient(FakeHttpClient.saved("ocean-en"))
        http.nearby(Settings(wikiAddress = "https://example.org/{language}/api.php"), "de")
        val url = URLDecoder.decode(http.requests.single(), "UTF-8")
        assertTrue(url.startsWith("https://example.org/de/api.php?action=query&"), url)
        assertTrue("ggscoord=43.3209|-1.9845&" in url, url)
    }

    @Test
    fun `details that come in a second portion are added`() = runTest {
        fun page(id: Int, details: String) =
            """{"pageid":$id,"title":"T$id","lastrevid":5,"fullurl":"https://x/$id",
               "coordinates":[{"lat":1.0,"lon":2.0}]$details}"""
        val first = """{"continue":{"picontinue":"2","continue":"||info"},"query":{"pages":[
            ${page(1, ""","pageprops":{"wikibase_item":"Q1"}""")},${page(2, "")},${page(3, "")}]}}"""
        val second = """{"query":{"pages":[{"pageid":2,"title":"T2","description":"Village in France","pageprops":{"wikibase_item":"Q2"}}]}}"""
        val http = FakeHttpClient(HttpAnswer(200, first), HttpAnswer(200, second))
        val articles = http.nearby().articles
        assertEquals(listOf("Q1", "Q2", null), articles.map { it.wikidataId })
        assertEquals(listOf(false, true, false), articles.map { it.isBroad })
        assertTrue("picontinue=2" in http.requests[1])
    }

    @Test
    fun `a failure in a later portion keeps what is there`() = runTest {
        val first = FakeHttpClient.saved("giverny-en")
        val portion = first.copy(body = first.body.replaceFirst("{", """{"continue":{"pvipcontinue":"X"},"""))
        val answer = FakeHttpClient(portion, null, null, null).nearby()
        assertFalse(answer.complete)
        assertEquals(2, answer.articles.size)
    }

    @Test
    fun `error 429 waits as long as asked`() = runTest {
        FakeHttpClient(HttpAnswer(429, "Slow down", "26"), FakeHttpClient.saved("ocean-en")).nearby()
        assertEquals(26_000, currentTime)
    }

    /** As the real Wikipedia answered on 29 December 2026, with status 200. */
    @Test
    fun `a search that is too busy is asked again after 5 seconds`() = runTest {
        val busy = HttpAnswer(200, """{"error":{"code":"cirrussearch-too-busy-error","info":"Search is currently too busy. Please try again later."},"servedby":"x"}""")
        assertEquals(FakeHttpClient(FakeHttpClient.saved("giverny-en")).nearby(), FakeHttpClient(busy, FakeHttpClient.saved("giverny-en")).nearby())
        assertEquals(5_000, currentTime)
        assertEquals(WikiProblem.TooManyRequests, assertFailsWith<WikiException> { FakeHttpClient(busy, busy, busy).nearby() }.problem)
    }

    @Test
    fun `a busy search doesn't hold up the text of a place`() = runTest {
        val http = FakeHttpClient()
        http.otherwise = { if ("geosearch" in it) HttpAnswer(200, """{"error":{"code":"cirrussearch-too-busy-error"}}""") else HttpAnswer(200, """{"query":{"pages":[{"extract":"All about it."}]}}""") }
        val client = WikipediaClient(http)
        val search = launch { assertFailsWith<WikiException> { client.nearby(Settings(), "en", 1.0, 2.0) } }
        runCurrent()
        assertEquals("All about it.", client.text(Settings(), Article(1, "en", "A", 1.0, 2.0, "https://x", 1)))
        assertEquals(0, currentTime)
        search.join()
        assertEquals(10_000, currentTime)
    }

    @Test
    fun `error 429 without a time waits 5 seconds`() = runTest {
        FakeHttpClient(HttpAnswer(429, ""), FakeHttpClient.saved("ocean-en")).nearby()
        assertEquals(5_000, currentTime)
    }

    @Test
    fun `a very long wait is handed to the caller`() = runTest {
        val e = assertFailsWith<WikiException> { FakeHttpClient(HttpAnswer(429, "", "600")).nearby() }
        assertEquals(WikiProblem.TooManyRequests, e.problem)
        assertEquals(600_000, e.waitMillis)
        assertEquals(0, currentTime)
    }

    @Test
    fun `no connection is tried again with growing pauses, then reported`() = runTest {
        val e = assertFailsWith<WikiException> { FakeHttpClient(null, HttpAnswer(503, ""), null).nearby() }
        assertEquals(WikiProblem.NoConnection, e.problem)
        assertEquals(6_000, currentTime)
    }

    @Test
    fun `broken answers are reported and not repeated`() = runTest {
        for (body in listOf("<html>Login</html>", "", """{"error":{"code":"x"}}""", """{"query":{"pages":[{"pageid":"x"}]}}""")) {
            val e = assertFailsWith<WikiException>(body) { FakeHttpClient(HttpAnswer(200, body)).nearby() }
            assertEquals(WikiProblem.BadAnswer, e.problem)
        }
    }

    @Test
    fun `pages without a position are left out`() = runTest {
        val body = """{"query":{"pages":[{"pageid":1,"title":"A","fullurl":"https://x"}]}}"""
        assertNull(FakeHttpClient(HttpAnswer(200, body)).nearby().articles.firstOrNull())
    }
}
