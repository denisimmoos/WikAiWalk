package app.wikaiwalk.core.walk

import app.wikaiwalk.core.ai.AiException
import app.wikaiwalk.core.ai.AiProblem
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

    private val skyAnswer = """
        RainMinutes: Regen ist wahrscheinlich in den nächsten {minutes} Minuten.
        RainHours: In den nächsten {hours} Stunden kommt wohl Regen. Hast du deinen Regenmantel dabei?
        RainHours: Bald regnet es wohl.
        Snow: Schnee ist wahrscheinlich in den nächsten {hours} Stunden.
        Thunderstorm: Ein Gewitter ist wahrscheinlich in den nächsten {hours} Stunden.
        Sunset: In etwa {minutes} Minuten geht die Sonne unter.
        SunsetClear: Schönes Licht! In etwa {minutes} Minuten geht die Sonne unter.
    """.trimIndent()

    private fun words(sky: String = skyAnswer, write: suspend () -> String = { answer }) = GuideWords(store, { language }) {
        asked++
        if ("RainHours" in it.material) sky else write()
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
        // The end of the tour, and the sky.
        assertEquals(2, asked)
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
        assertEquals(3, asked)
    }

    @Test
    fun `the AI learns the language and every moment`() {
        for (part in Part.entries) {
            val prompt = GuideWords.promptFor("it", part)
            assertTrue("Italian" in prompt.rules)
            for (sentence in part.sentences) assertTrue("${sentence.name}: " in prompt.material)
        }
        assertEquals(GuideWords.Sentence.entries, Part.entries.flatMap { it.sentences })
    }

    @Test
    fun `whoever has the sentences of an older version only gets the new ones`() = runTest {
        words(sky = "Snow: Es schneit.").prepare()
        assertEquals(2, asked)
        val words = words { error("It knows these already.") }
        words.prepare()
        assertEquals(3, asked)
        assertEquals("Danke fürs Mitgehen!", words.wordsFor(GuideLine(Kind.Bye)).text)
        val said = words.wordsFor(GuideLine(Kind.Snow, inMinutes = 130))
        assertEquals("Schnee ist wahrscheinlich in den nächsten 3 Stunden.", said.text)
        assertTrue(said.canBeSaid)
    }

    @Test
    fun `the time is never shorter than it is known`() {
        language = "en"
        val words = words()
        fun said(kind: Kind, minutes: Int) = words.wordsFor(GuideLine(kind, inMinutes = minutes)).text
        for ((minutes, time) in listOf(60 to "60 minutes", 61 to "70 minutes", 90 to "90 minutes", 91 to "2 hours", 121 to "3 hours", 240 to "4 hours")) {
            assertTrue(time in said(Kind.Rain, minutes), "$minutes")
        }
        assertTrue("2 hours" in said(Kind.Snow, 60))
        assertTrue("2 hours" in said(Kind.Thunderstorm, 60))
        assertTrue("35 minutes" in said(Kind.Sunset, 36))
        assertTrue("40 minutes" in said(Kind.SunsetClear, 38))
    }

    @Test
    fun `a hint sounds different for some time`() {
        language = "en"
        val words = words()
        for (kind in Kind.entries.filter { it.isHint }) {
            val said = List(12) { words.wordsFor(GuideLine(kind, inMinutes = 60)).text }
            for (three in said.windowed(3)) assertEquals(3, three.distinct().size, "$three")
        }
    }
}
