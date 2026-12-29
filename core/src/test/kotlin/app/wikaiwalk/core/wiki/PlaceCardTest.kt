package app.wikaiwalk.core.wiki

import app.wikaiwalk.core.settings.Settings
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class PlaceCardTest {
    private val http = FakeHttpClient()
    private val article = Article(3305158, "en", "Kursaal", 0.0, 0.0, "https://x", 1, wikidataId = "Q1431609")
    private suspend fun cards(article: Article = this.article) = WikipediaClient(http).card(Settings(), article).toList()

    private fun page(details: String) = HttpAnswer(200, """{"query":{"pages":[{"pageid":1,"extract":"A mill.",$details}]}}""")
    private fun licence(url: String) = HttpAnswer(
        200,
        """{"query":{"pages":[{"imageinfo":[{"thumburl":"$url","extmetadata":{"LicenseShortName":{"value":"CC0"}}}]}]}}""",
    )
    private val wikidata = HttpAnswer(
        200,
        """{"claims":{"P18":[
            {"mainsnak":{"snaktype":"value","datavalue":{"value":"Old.jpg","type":"string"}},"type":"statement","rank":"normal"},
            {"mainsnak":{"snaktype":"value","datavalue":{"value":"Mill at noon.jpg","type":"string"}},"type":"statement","rank":"preferred"}
        ]}}""",
    )

    @Test
    fun `shows the first sentences at once, then the image with author and licence`() = runTest {
        http.add(FakeHttpClient.saved("card-kursaal-en"))
        http.add(FakeHttpClient.licence("https://x/960px-K.jpg"))
        val (text, card) = cards()
        assertTrue(text.introduction!!.startsWith("The Kursaal Congress Centre and Auditorium"))
        assertEquals(null, text.imageUrl)
        assertEquals(text.introduction, card.introduction)
        assertEquals("https://x/960px-K.jpg", card.imageUrl)
        assertEquals("generalpoteito" to "CC BY-SA 2.5", card.author to card.licence)
        assertTrue("titles=File%3ASan_Sebastian_Palacio_Kursaal.JPG" in http.requests.last())
    }

    @Test
    fun `knows the image with the most pixels, if Wikipedia names one`() = runTest {
        suspend fun sharp(more: String): String? {
            http.add(page(""""pageimage":"Mill.jpg""""))
            http.add(HttpAnswer(200, licence("https://x/960px-K.jpg").body.replace("\"extmetadata\"", "$more\"extmetadata\"")))
            return cards().last().also { assertEquals("https://x/960px-K.jpg", it.imageUrl) }.sharpImageUrl
        }
        assertEquals("https://x/1920px-K.jpg", sharp(""""responsiveUrls":{"1.5":"https://x/1440px-K.jpg","2":"https://x/1920px-K.jpg"},"""))
        assertEquals("https://x/1440px-K.jpg", sharp(""""responsiveUrls":{"1.5":"//x/1440px-K.jpg"},"""))
        for (none in listOf("", """"responsiveUrls":[],""", """"responsiveUrls":{"2":null},""", """"responsiveUrls":{"2":"http://x/K.jpg"},""")) assertEquals(null, sharp(none))
    }

    @Test
    fun `without an image in the article, Wikidata is asked`() = runTest {
        http.add(page(""""title":"Mill""""))
        http.add(wikidata)
        http.add(licence("https://x/mill.jpg"))
        assertEquals("https://x/mill.jpg", cards().last().imageUrl)
        assertTrue("wikidata.org" in http.requests[1] && "entity=Q1431609" in http.requests[1])
        assertTrue("titles=File%3AMill+at+noon.jpg" in http.requests[2])
    }

    @Test
    fun `a coat of arms is no image of the place`() = runTest {
        http.add(page(""""pageimage":"Wappen_Mill.svg""""))
        http.add(wikidata)
        http.add(licence("https://x/mill.jpg"))
        assertEquals("https://x/mill.jpg", cards().last().imageUrl)
    }

    @Test
    fun `without a licence or an answer there is no image, but still the text`() = runTest {
        for (answers in listOf(
            listOf(HttpAnswer(200, """{"query":{"pages":[{"title":"File:X"}]}}"""), HttpAnswer(200, """{"claims":{}}""")),
            listOf(HttpAnswer(200, """{"query":{"pages":[{"title":"File:X"}]}}"""), HttpAnswer(200, """{"claims":[]}""")),
            listOf(HttpAnswer(429, "")),
            listOf(null),
        )) {
            http.add(FakeHttpClient.saved("card-kursaal-en"))
            answers.forEach(http::add)
            assertEquals(listOf(null), cards().map { it.imageUrl })
        }
    }

    @Test
    fun `the author is shown without HTML`() {
        assertEquals("Ann & Bob", withoutHtml("""<a href="//x" title="User:Ann">Ann</a> &amp;&nbsp;<b>Bob</b>"""))
    }
}
