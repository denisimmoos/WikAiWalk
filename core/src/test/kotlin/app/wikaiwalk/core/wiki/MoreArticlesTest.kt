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
    private val more = MoreArticles(WikipediaClient(http), { _, _ -> listOf("CH") }) { Settings(language = "de") }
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
    fun `hits about something else are neither read nor offered`() = runTest {
        http.add(hits("Abbey of Example", "Example Abbey", "Football in 1990", "Ábbeys of Éxample"))
        http.add(text("Old."))
        val found = more.search(kursaal.copy(id = 99), "Example Abbey")
        assertEquals(listOf("Abbey of Example", "Example Abbey", "Ábbeys of Éxample"), (found.articles.map { it.title } + found.others.map { it.title }))
        http.add(hits("Rafael Moneo", "Football in 1990"))
        http.add(text("Old."))
        assertEquals(listOf("Rafael Moneo"), more.search(kursaal.copy(id = 99), "Raffaele Monneo").articles.map { it.title }, "a name can be written in another way")
    }

    @Test
    fun `an article that shares only a common word with the place is not offered`() = runTest {
        val place = kursaal.copy(id = 99, language = "de", title = "Haus zum Einhorn", latitude = 47.0, longitude = 8.0)
        http.add(hits("Haus zum Seepferd", "Glashaus (Example)", "Haus Musterfrau"))
        http.add(nothing)
        assertEquals(FoundArticles(emptyList()), more.search(place, "Haus zum Einhorn"))
        fun hit(latitude: Double) = HttpAnswer(200, """{"query":{"pages":[{"pageid":5,"index":1,"title":"Einhorn","extract":"Begin","fullurl":"https://x/5","lastrevid":1,"coordinates":[{"lat":$latitude,"lon":8.0}]}]}}""")
        http.add(hit(52.0))
        http.add(nothing)
        assertEquals(emptyList(), more.search(place, "Haus zum Einhorn").articles, "the same name far away is another house")
        http.add(hit(47.01))
        http.add(text("Near."))
        assertEquals(listOf("Einhorn"), more.search(place, "Haus zum Einhorn").articles.map { it.title })
        http.add(hit(52.0))
        http.add(text("Far."))
        assertEquals(listOf("Einhorn"), more.search(place.copy(title = "Kursaal"), "Einhorn").articles.map { it.title }, "the user asked for it")
    }

    @Test
    fun `articles about years are not offered, and a year alone finds nothing`() = runTest {
        assertEquals(FoundArticles(emptyList()), more.search(kursaal, "1949"))
        assertEquals(FoundArticles(emptyList()), more.search(kursaal, "im Jahr 1949"))
        assertEquals(0, http.requests.size)
        http.add(hits("1949", "Example election 1949", "Example Abbey", "1940er", "Any 1949"))
        http.add(text("Old."))
        assertEquals(listOf("Example Abbey"), more.search(kursaal.copy(id = 99), "Example Abbey 1949").articles.map { it.title })
        assertEquals(listOf(true, true, true, false, false), listOf("1949", "1940er Jahre", "Any 1949", "Pier 39", "Studio 1949").map(::isYear))
    }

    @Test
    fun `short words count only at the beginning of a word`() {
        assertEquals(false, fits("Rom", "Die Promenade"))
        assertTrue(fits("Rom", "Die Römer in Rom"))
        assertTrue(fits("old town hall", "The old town hall of Example"))
        assertTrue(fits("architect Rafael Moneo", "Rafael Moneo is from Tudela"))
    }

    @Test
    fun `without a hit, the user's language and English are asked`() = runTest {
        repeat(3) { http.add(nothing) }
        assertEquals(FoundArticles(emptyList()), more.search(kursaal, "Nobody"))
        assertEquals(listOf("ca", "de", "en"), http.requests.map { it.substringAfter("//").substringBefore('.') })
    }

    private val fork = kursaal.copy(id = -8, language = "en", title = "Golden Fork", facts = listOf("A restaurant."))

    private fun hits(vararg titles: String) = HttpAnswer(
        200,
        titles.withIndex().joinToString(",", """{"query":{"pages":[""", "]}}") { (index, title) ->
            """{"pageid":${index + 1},"index":${index + 1},"title":"$title","extract":"Begin","fullurl":"https://de.wikipedia.org/wiki/$index","lastrevid":1}"""
        },
    )

    @Test
    fun `a place without an article is looked for by its whole name and its town, first in the languages of the country`() = runTest {
        repeat(4) { http.add(nothing) }
        assertEquals(emptyList(), more.mentions(fork, "Example Town"))
        assertEquals(listOf("de", "fr", "it", "en"), http.requests.map { it.substringAfter("//").substringBefore('.') })
        assertTrue(http.requests.all { "gsrsearch=%22Golden+Fork%22+Example+Town" in it }, http.requests.first())
        assertEquals(emptyList(), more.mentions(fork, ""), "any restaurant with this name could be found")
        assertEquals(4, http.requests.size)
    }

    @Test
    fun `only the paragraphs about the place count, and an article of its own comes first`() = runTest {
        http.add(hits("Example Town", "Golden Fork (Example Town)"))
        http.add(text("== Food ==\\nThe mill is old.\\nThe Golden Fork opened in 1890."))
        http.add(text("The inn stands in Example Town.\\nIt is red."))
        repeat(3) { http.add(nothing) }
        assertEquals(emptyList(), more.mentions(fork, "Other Town"), "another town")
        http.add(hits("Example Town", "Golden Fork (Example Town)"))
        http.add(text("== Food ==\\nThe mill is old.\\nThe Golden Fork opened in 1890."))
        http.add(text("The inn stands in Example Town.\\nIt is red."))
        val (own, mentioned) = more.mentions(fork, "Example Town")
        assertEquals(true to "The inn stands in Example Town.\nIt is red.", own.isAbout to own.text)
        assertEquals(false to "The Golden Fork opened in 1890.", mentioned.isAbout to mentioned.text)
    }

    @Test
    fun `an article that can't be read doesn't take the other one away`() = runTest {
        http.add(hits("Example Town", "Golden Fork (Example Town)"))
        http.add(HttpAnswer(200, """{"query":{"pages":[{"pageid":1,"extract":""}]}}"""))
        http.add(text("The inn stands in Example Town."))
        assertEquals(listOf("Golden Fork (Example Town)"), more.mentions(fork, "Example Town").map { it.title })
    }

    @Test
    fun `an article about such things in general is none about this place`() = runTest {
        http.add(hits("Golden Fork"))
        http.add(text("Many inns have this name. " + "x".repeat(700) + "\\nThe Golden Fork in Example Town is red."))
        assertEquals(listOf(false to "The Golden Fork in Example Town is red."), more.mentions(fork, "Example Town").map { it.isAbout to it.text })
    }

    @Test
    fun `when Wikipedia is slow or away, the place is told without it`() = runTest {
        http.otherwise = { null }
        assertEquals(emptyList(), more.mentions(fork, "Example Town"))
        http.waitFor = { delay(60_000) }
        val before = currentTime
        assertEquals(emptyList(), more.mentions(fork, "Example Town"))
        assertTrue(currentTime - before <= 5_000)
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
