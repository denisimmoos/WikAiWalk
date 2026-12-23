@file:OptIn(ExperimentalCoroutinesApi::class)

package app.wikaiwalk.core.wiki

import app.wikaiwalk.core.settings.Settings
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.currentTime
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
        assertEquals(311, kursaal.visits)
        assertEquals(7069, kursaal.lengthBytes)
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
    fun `visits that come in a second portion are added, and missing ones stay unknown`() = runTest {
        fun page(id: Int, visits: String) =
            """{"pageid":$id,"title":"T$id","length":10,"lastrevid":5,"fullurl":"https://x/$id",
               "coordinates":[{"lat":1.0,"lon":2.0}]$visits}"""
        val first = """{"continue":{"pvipcontinue":"T2","continue":"||info"},"query":{"pages":[
            ${page(1, ""","pageviews":{"2026-12-01":3,"2026-12-02":null}""")},${page(2, "")},${page(3, "")}]}}"""
        val second = """{"query":{"pages":[{"pageid":2,"title":"T2","pageviews":{"2026-12-01":7}}]}}"""
        val http = FakeHttpClient(HttpAnswer(200, first), HttpAnswer(200, second))
        val answer = http.nearby()
        assertEquals(listOf(3L, 7L, null), answer.articles.map { it.visits })
        assertTrue("pvipcontinue=T2" in http.requests[1])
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
