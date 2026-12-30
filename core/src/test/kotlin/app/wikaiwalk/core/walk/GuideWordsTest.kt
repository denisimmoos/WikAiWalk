package app.wikaiwalk.core.walk

import app.wikaiwalk.core.ai.AiException
import app.wikaiwalk.core.ai.AiProblem
import app.wikaiwalk.core.storage.MemoryTextStore
import app.wikaiwalk.core.walk.GuideLine.Kind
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

    private fun words(write: suspend () -> String = { answer }) = GuideWords(store, { language }) {
        asked++
        write()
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
        assertEquals(1, asked)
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
        assertEquals(2, asked)
    }

    @Test
    fun `the AI learns the language and every moment`() {
        val prompt = GuideWords.promptFor("it")
        assertTrue("Italian" in prompt.rules)
        for (sentence in GuideWords.Sentence.entries) assertTrue("${sentence.name}: " in prompt.material)
    }
}
