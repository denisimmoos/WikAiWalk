@file:OptIn(ExperimentalCoroutinesApi::class)

package app.wikaiwalk.core.wiki

import app.wikaiwalk.core.settings.Settings
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class MoreArticlesTest {
    private val http = FakeHttpClient()
    private val more = MoreArticles(WikipediaClient(http)) { Settings(language = "de") }
    private val kursaal = Article(1, "ca", "Kursaal", 0.0, 0.0, "https://x/1", 1)
    private val nothing = HttpAnswer(200, """{"batchcomplete":true}""")
    private fun text(words: String) = HttpAnswer(200, """{"query":{"pages":[{"pageid":116633,"extract":"$words"}]}}""")

    @Test
    fun `the best article is read, and the beginning of the next ones`() = runTest {
        http.add(FakeHttpClient.saved("search-moneo-ca"))
        http.add(text("Moneo. " + "x".repeat(20_000)))
        val found = more.search(kursaal, "Rafael Moneo")
        assertEquals(2, http.requests.size)
        assertTrue("//ca.wikipedia.org" in http.requests[0] && "gsrsearch=Rafael+Moneo" in http.requests[0], http.requests[0])
        assertTrue("pageids=116633" in http.requests[1])
        assertEquals("Rafael Moneo", found.articles.first().title)
        assertTrue(found.articles.first().url.startsWith("https://ca.wikipedia.org/"))
        assertEquals(12_000, found.articles.first().text.length)
        assertEquals(3, found.articles.size)
        assertTrue(found.articles.drop(1).all { it.text.length in 1..2_000 })
        assertEquals(false, found.isFailed)
    }

    @Test
    fun `the article of the place itself was read already`() = runTest {
        http.add(FakeHttpClient.saved("search-moneo-ca"))
        http.add(text("Another one."))
        assertTrue(more.search(kursaal.copy(id = 116633), "Rafael Moneo").articles.none { it.title == "Rafael Moneo" })
    }

    @Test
    fun `without a hit, the user's language and English are asked`() = runTest {
        repeat(3) { http.add(nothing) }
        assertEquals(FoundArticles(emptyList()), more.search(kursaal, "Nobody"))
        assertEquals(listOf("ca", "de", "en"), http.requests.map { it.substringAfter("//").substringBefore('.') })
    }

    @Test
    fun `without a connection it fails soon, and when only the text is missing, the beginnings do`() = runTest {
        http.otherwise = { null }
        assertEquals(FoundArticles(emptyList(), isFailed = true), more.search(kursaal, "Rafael Moneo"))
        assertTrue(currentTime <= 12_000, "$currentTime")
        assertTrue(http.requests.all { "//ca." in it })

        http.addFirst(FakeHttpClient.saved("search-moneo-ca"))
        val found = more.search(kursaal, "Rafael Moneo")
        assertEquals("Rafael Moneo" to false, found.articles.first().title to found.isFailed)
        assertTrue(found.articles.first().text.isNotBlank())
    }

    @Test
    fun `a slow or busy Wikipedia doesn't let the user wait for long`() = runTest {
        http.otherwise = { HttpAnswer(429, "", "50") }
        assertEquals(FoundArticles(emptyList(), isFailed = true), more.search(kursaal, "Rafael Moneo"))
        assertEquals(12_000, currentTime)
        http.otherwise = { nothing }
        http.waitFor = { delay(60_000) }
        assertTrue(more.search(kursaal, "Rafael Moneo").isFailed)
        assertEquals(24_000, currentTime)
    }
}
