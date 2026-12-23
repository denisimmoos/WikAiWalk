package app.wikaiwalk.core.wiki

import app.wikaiwalk.core.settings.Settings
import app.wikaiwalk.core.storage.MemoryTextStore
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class ArticleTextsTest {
    private val store = MemoryTextStore()
    private val article = Article(7, "en", "Kursaal", 0.0, 0.0, 1, 1, "https://x", revision = 1)

    private fun texts(http: HttpClient) = ArticleTexts(WikipediaClient(http), store) { Settings() }

    @Test
    fun `a text is asked for once, also after a restart`() = runTest {
        val http = FakeHttpClient(FakeHttpClient.saved("text-kursaal-en"))
        val text = texts(http).of(article)
        assertTrue(text.startsWith("The Kursaal"))
        assertEquals(text, texts(http).of(article))
        assertTrue("pageids=7" in http.requests.single())
    }

    @Test
    fun `a changed article is asked for again, but the old text helps without internet`() = runTest {
        val text = texts(FakeHttpClient(FakeHttpClient.saved("text-kursaal-en"))).of(article)
        val offline = FakeHttpClient(null, null, null)
        assertEquals(text, texts(offline).of(article.copy(revision = 2)))
        assertEquals(3, offline.requests.size)
    }

    @Test
    fun `without text and internet there is a clear error`() = runTest {
        val e = assertFailsWith<WikiException> { texts(FakeHttpClient(null, null, null)).of(article) }
        assertEquals(WikiProblem.NoConnection, e.problem)
    }

    @Test
    fun `a deleted page is a clear error`() = runTest {
        val gone = HttpAnswer(200, """{"query":{"pages":[{"pageid":7,"missing":true}]}}""")
        assertFailsWith<WikiException> { texts(FakeHttpClient(gone)).of(article) }
    }
}
