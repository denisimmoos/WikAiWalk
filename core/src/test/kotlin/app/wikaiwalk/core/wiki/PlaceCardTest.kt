package app.wikaiwalk.core.wiki

import app.wikaiwalk.core.settings.Settings
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class PlaceCardTest {
    private val http = FakeHttpClient()
    private suspend fun card() = WikipediaClient(http).card(Settings(), "en", 3305158)

    @Test
    fun `shows the first sentences and an image with author and licence`() = runTest {
        http.add(FakeHttpClient.saved("card-kursaal-en"))
        http.add(FakeHttpClient.saved("licence-kursaal-en"))
        val card = card()
        assertTrue(card.introduction!!.startsWith("The Kursaal Congress Centre and Auditorium"))
        assertTrue("960px-San_Sebastian_Palacio_Kursaal.JPG" in card.imageUrl!!)
        assertEquals("generalpoteito" to "CC BY-SA 2.5", card.author to card.licence)
        assertTrue("titles=File%3ASan_Sebastian_Palacio_Kursaal.JPG" in http.requests.last())
    }

    @Test
    fun `without a licence there is no image, but still the text`() = runTest {
        http.add(FakeHttpClient.saved("card-kursaal-en"))
        http.add(HttpAnswer(200, """{"query":{"pages":[{"title":"File:X"}]}}"""))
        val card = card()
        assertEquals(null, card.imageUrl)
        assertTrue(card.introduction!!.isNotEmpty())
    }

    @Test
    fun `the author is shown without HTML`() {
        assertEquals("Ann & Bob", withoutHtml("""<a href="//x" title="User:Ann">Ann</a> &amp;&nbsp;<b>Bob</b>"""))
    }
}
