package app.wikaiwalk.core.walk

import app.wikaiwalk.core.ai.Ages
import app.wikaiwalk.core.ai.AiException
import app.wikaiwalk.core.ai.AiProblem
import app.wikaiwalk.core.ai.Audience
import app.wikaiwalk.core.ai.GroupSize
import app.wikaiwalk.core.storage.MemoryTextStore
import app.wikaiwalk.core.walk.GuideLine.Kind
import app.wikaiwalk.core.walk.GuideWords.Part
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest

class GuideWordsTest {
    private val store = MemoryTextStore()
    private var language = "de"
    private var asked = 0
    private val answer = """
        **Five**: Noch fünf Minuten. Tippe auf das Plus für {more} Minuten mehr.
        Few: "Gleich ist Schluss. Ein Tipp auf das Plus gibt uns {more} Minuten."
        Nothing: Nichts Neues hier. Mit dem Plus gibt es {more} Minuten mehr.
        Last: Die Zeit ist um. Mit dem Plus gibt es {more} Minuten mehr.
        Last: Die Zeit ist um.
        Nice: Wie schön!
        Nice: Wunderbar, weiter geht es!
        Bye: Danke fürs Mitgehen!
        Here you are.
    """.trimIndent()

    private var audience = Audience()
    private val skyAnswer = GuideWords.Part.Sky.sentences.joinToString("\n") { "${it.name}: ${it.name} ${it.mark.orEmpty()} eins\n${it.name}: ${it.name} {falsch}" }

    private val startAnswer = GuideWords.Part.Start.sentences.joinToString("\n") { "${it.name}: ${it.name} drei" }

    private fun words(sky: String = skyAnswer, write: suspend () -> String = { answer }) = GuideWords(store, { language }, { audience }) {
        asked++
        if ("RainSoon" in it.material) sky else if ("RainStays" in it.material) startAnswer else write()
    }

    @Test
    fun `English comes with the app and never says the same twice in a row`() = runTest {
        language = "en-GB"
        val words = words()
        words.prepare()
        assertEquals(0, asked)
        for (kind in Kind.entries) {
            val first = words.wordsFor(GuideLine(kind, 5, 20))
            assertTrue(first.canBeSaid)
            assertFalse('{' in first.text)
            assertEquals(GuideLine(kind).isQuestion, "20" in first.text)
            assertNotEquals(first.text, words.wordsFor(GuideLine(kind, 5, 20)).text)
        }
    }

    @Test
    fun `another language is written once and kept`() = runTest {
        words().prepare()
        val words = words()
        words.prepare()
        // The end of the tour, the sky and the start.
        assertEquals(3, asked)
        val said = words.wordsFor(GuideLine(Kind.Ask, 5, 15))
        assertEquals("Noch fünf Minuten. Tippe auf das Plus für 15 Minuten mehr.", said.text)
        assertEquals("de", said.language)
        assertEquals("Gleich ist Schluss. Ein Tipp auf das Plus gibt uns 10 Minuten.", words.wordsFor(GuideLine(Kind.Ask, 2, 10)).text)
        // One without the number is left out.
        assertEquals("Die Zeit ist um. Mit dem Plus gibt es 10 Minuten mehr.", words.wordsFor(GuideLine(Kind.AskLast, 0, 10)).text)
    }

    @Test
    fun `without an answer, or with half of one, there is only the English text for the screen`() = runTest {
        words { throw AiException(AiProblem.NoKey) }.prepare()
        val words = words { "Nice: Wie schön!" }
        words.prepare()
        val said = words.wordsFor(GuideLine(Kind.Nice))
        assertFalse(said.canBeSaid)
        assertEquals("en", said.language)
        assertEquals(4, asked)
    }

    @Test
    fun `the AI learns the language and every moment`() {
        for (part in Part.entries) {
            val prompt = GuideWords.promptFor("it", part, Audience(Ages.Kids, GroupSize.Group))
            assertTrue("Italian" in prompt.rules)
            for (sentence in part.sentences) assertTrue("${sentence.name}: " in prompt.material)
            assertEquals(part != Part.End, "children" in prompt.rules && "group" in prompt.rules)
        }
        assertEquals(GuideWords.Sentence.entries, Part.entries.flatMap { it.sentences })
    }

    @Test
    fun `whoever has the sentences of an older version only gets the new ones`() = runTest {
        words(sky = "Snow: Es schneit.").prepare()
        assertEquals(3, asked)
        val words = words { error("It knows these already.") }
        words.prepare()
        assertEquals(4, asked)
        // Of the same listeners, and neither has replaced the other.
        assertEquals("Cloudy drei", words.wordsFor(GuideLine(Kind.Cloudy)).text)
        assertEquals("Danke fürs Mitgehen!", words.wordsFor(GuideLine(Kind.Bye)).text)
        val said = words.wordsFor(GuideLine(Kind.Snow, inMinutes = 13))
        assertEquals("SnowSoon 13 eins", said.text)
        assertTrue(said.canBeSaid)
    }

    @Test
    fun `other listeners get other words about the sky, and the guide waits for them`() = runTest {
        val words = words()
        assertFalse(words.isReady)
        words.prepare()
        assertTrue(words.isReady)
        audience = Audience(Ages.Kids, GroupSize.Two)
        assertFalse(words.isReady)
        assertFalse(words.wordsFor(GuideLine(Kind.Hot)).canBeSaid)
        words.prepare()
        // Not again the end of the tour.
        assertEquals(5, asked)
        assertTrue(words.wordsFor(GuideLine(Kind.Hot)).canBeSaid)
        audience = Audience()
        assertTrue(words.isReady)
        language = "fr"
        words { throw AiException(AiProblem.NoKey) }.let {
            it.prepare()
            // There is nothing to wait for.
            assertTrue(it.isReady)
        }
    }

    @Test
    fun `the words fit the time, and in the heat always the listeners`() {
        language = "en"
        val words = words()
        fun said(kind: Kind, minutes: Int = 0) = words.wordsFor(GuideLine(kind, inMinutes = minutes)).text
        for (kind in listOf(Kind.Rain, Kind.Snow, Kind.Thunderstorm)) {
            assertTrue("14 minutes" in said(kind, 14))
            assertFalse("minutes" in said(kind))
        }
        assertTrue("37 minutes" in said(Kind.Sunset, 37))
        assertTrue("20 minutes" in said(Kind.Sunrise, 20))
        for (ages in Ages.entries) for (size in GroupSize.entries) {
            audience = Audience(ages, size)
            repeat(6) {
                val text = said(Kind.Hot)
                assertTrue("sun cream" in text.lowercase() && Regex("drink|water").containsMatchIn(text), text)
            }
        }
    }

    @Test
    fun `a hint sounds different for some time`() {
        language = "en"
        val words = words()
        for (kind in Kind.entries.filter { it.isHint }) {
            val said = List(12) { words.wordsFor(GuideLine(kind, inMinutes = 60)).text }
            for (two in said.windowed(2)) assertEquals(2, two.distinct().size, "$two")
            assertTrue(said.distinct().size >= 3)
        }
    }
}
