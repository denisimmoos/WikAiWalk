package app.wikaiwalk.core.voice

import app.wikaiwalk.core.settings.Settings
import app.wikaiwalk.core.wiki.Article
import app.wikaiwalk.core.wiki.FakeHttpClient
import app.wikaiwalk.core.wiki.WikipediaClient
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SpeakableTextTest {
    private fun saved(name: String) = runBlocking {
        WikipediaClient(FakeHttpClient(FakeHttpClient.saved(name))).text(Settings(), Article(1, "en", "A", 1.0, 2.0, "https://x", 1))
    }

    @Test
    fun `beginning of a real English article`() {
        val article = SpeakableText.article(saved("text-kursaal-en"))
        assertTrue(
            article[0].startsWith(
                "The Kursaal Congress Centre and Auditorium is a multi-purpose exhibition complex located in " +
                    "Donostia-San Sebastián, Basque Country, Spain. Opened in 1999",
            ),
            article[0],
        )
    }

    @Test
    fun `whole German article without headings, leftovers and closing lists`() {
        val article = SpeakableText.article(saved("text-hallstatt-de"))
        assertFalse(article.any { "==" in it || "!547" in it || "ISBN" in it }, article.toString())
        assertTrue("(800 bis 450 v. Chr.)" in article[0], "years in brackets stay")
        assertTrue(article.any { "erste Volksbefragung" in it })
    }

    @Test
    fun `the lists at the end are left out in every language that is known`() {
        val headings = listOf(
            "Ver também", "Referências", "Zie ook", "Zobacz też", "Vegeu també", "Se även", "Примечания", "См. также", "Виноски",
            "Ikus, gainera", "Véxase tamén", "Se også", "Katso myös", "Δείτε επίσης", "Ayrıca bakınız", "関連項目", "外部链接", "انظر أيضا", "ראו גם",
        )
        for (heading in headings) {
            assertEquals(listOf("A text."), SpeakableText.article("A text.\n\n\n== $heading ==\nAn entry of the list\n\n== X ==\nMore"), heading)
        }
    }

    @Test
    fun `a last section that only sounds like a list of books is read`() {
        for (end in listOf("The hotel was closed in the 1990s.", "It moved here from the House of Commons.")) {
            assertEquals(listOf("A text.", end), SpeakableText.article("A text.\n== Today ==\n$end"))
        }
    }

    @Test
    fun `literature can be a list of books or a real section`() {
        val long = "Многие писатели жили в этом городе, и о нём написано много книг, которые до сих пор читают во всём мире, от первых рассказов до новых романов."
        assertEquals(listOf("Text.", long, "End."), SpeakableText.article("Text.\n== Литература ==\n$long\n== Парки ==\nEnd."))
        assertEquals(listOf("Text."), SpeakableText.article("Text.\n== Литература ==\nИванов И. Город. Москва, 1990"))
        val book = "Иванов И. И., Петров П. П. История города с древнейших времён до наших дней, с картами, рисунками и указателем имён. — М.: Наука, 1990. — 350 с."
        assertEquals(listOf("Text."), SpeakableText.article("Text.\n== Литература ==\n$book"))
        assertEquals(listOf("Text.", long), SpeakableText.article("Text.\n== Литература ==\n=== XX век ===\n$long"))
    }

    @Test
    fun `in an unknown language, books and what follows the footnotes are left out, but no real section`() {
        val start = "A text.\n== One ==\nMore text."
        assertEquals(listOf("A text.", "More text."), SpeakableText.article("$start\n== Zyx ==\nA. Writer: A book. ISBN 978-3-16-148410-0\nB. Writer: Two. ISBN 1"))
        assertEquals(listOf("A text.", "More text."), SpeakableText.article("$start\n== Zyx ==\n\n== Wvu ==\nAnother place\nA town"))
        // The towns are a real list, and so is one with a title of its own below another one.
        assertEquals(listOf("A text.", "More text.", "Kyoto, Japan", "Florence, Italy"), SpeakableText.article("$start\n== Towns ==\nKyoto, Japan\nFlorence, Italy\n== Zyx ==\n"))
        assertEquals(listOf("A text.", "More text.", "Club one"), SpeakableText.article("$start\n== Sport ==\n=== Clubs ===\nClub one"))
    }

    @Test
    fun `brackets for the eye are removed`() {
        fun clean(text: String) = SpeakableText.article(text).single()
        assertEquals("Bern is a city.", clean("Bern (German: [bɛrn] (listen)) is a city.[3]"))
        assertEquals("Bern is a city.", clean("Bern (/bɜːrn/) is a city."))
        assertEquals("Bern is a city.", clean("Bern ( ; ) is a city ."))
        assertEquals("The tower (built in 1405) burned.", clean("The tower (built in 1405) burned."))
        assertEquals("An open bracket (stays.", clean("An open bracket (stays."))
    }

    @Test
    fun `nothing to say gives nothing`() {
        assertEquals(emptyList(), SpeakableText.article("\n\n== History ==\n\n== References ==\nBook"))
        assertEquals(emptyList(), SpeakableText.parts(emptyList()))
    }

    @Test
    fun `parts end at sentences and keep every word`() {
        for (name in listOf("text-kursaal-en", "text-hallstatt-de")) {
            val paragraphs = SpeakableText.article(saved(name))
            val parts = SpeakableText.parts(paragraphs)
            assertTrue(parts.all { it.length <= 500 })
            assertEquals(paragraphs.joinToString(" "), parts.joinToString(" "))
        }
    }

    @Test
    fun `a short word can end a sentence`() {
        assertEquals(listOf("She won a prize for it.", "It is old.", "Look up!"), SpeakableText.sentences("She won a prize for it. It is old. Look up!"))
        for (one in listOf("There are ca. Zwanzig of them.", "It is in vol. Two of the book.", "See p. Ten.", "It was built by the r. Bank.")) {
            assertEquals(listOf(one), SpeakableText.sentences(one))
        }
    }

    @Test
    fun `abbreviations don't end a sentence`() {
        val text = "Am 3. Mai sah J. S. Bach die St. Anna Kirche. Sie war neu. Danach kam der Regen!"
        assertEquals(
            listOf("Am 3. Mai sah J. S. Bach die St. Anna Kirche.", "Sie war neu.", "Danach kam der Regen!"),
            SpeakableText.parts(listOf(text), maxLength = 45, firstLength = 10).flatMap { part ->
                if (part == "Sie war neu. Danach kam der Regen!") listOf("Sie war neu.", "Danach kam der Regen!") else listOf(part)
            },
        )
    }

    @Test
    fun `a very long sentence is cut between words`() {
        val parts = SpeakableText.parts(listOf("wort ".repeat(300).trim()), maxLength = 100)
        assertTrue(parts.all { it.length <= 100 && it.startsWith("wort") && it.endsWith("wort") })
    }
}
