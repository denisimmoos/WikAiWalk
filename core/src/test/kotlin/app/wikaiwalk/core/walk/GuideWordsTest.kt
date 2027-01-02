package app.wikaiwalk.core.walk

import app.wikaiwalk.core.ai.Ages
import app.wikaiwalk.core.ai.AiException
import app.wikaiwalk.core.ai.AiProblem
import app.wikaiwalk.core.ai.Audience
import app.wikaiwalk.core.ai.GroupSize
import app.wikaiwalk.core.storage.MemoryTextStore
import app.wikaiwalk.core.walk.GuideLine.Kind
import app.wikaiwalk.core.walk.GuideWords.Part
import kotlin.random.Random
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
    private var hour = 1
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
    private var wishes = ""
    private val skyAnswer = GuideWords.Part.Sky.sentences.joinToString("\n") { "${it.name}: ${it.name} ${it.mark.orEmpty()} eins\n${it.name}: ${it.name} {falsch}" }

    private val startAnswer = (Part.Start.sentences + Part.Both.sentences + Part.Walk.sentences + Part.Back.sentences + Part.Wait.sentences).joinToString("\n") { "${it.name}: ${listOfNotNull(it.name, it.mark, "drei").joinToString(" ")}" }

    private fun words(sky: String = skyAnswer, write: suspend () -> String = { answer }) = GuideWords(store, { language }, { audience }, Random(1), { wishes }, hour = { hour }) { prompt, _ ->
        asked++
        if ("RainSoon" in prompt.material) sky else if (listOf("RainStays", "ColdDry", "NightWalk", "OnWithTour", "NoQuestion").any { it in prompt.material }) startAnswer else write()
    }

    @Test
    fun `English comes with the app and never says the same twice in a row`() = runTest {
        language = "en-GB"
        val words = words()
        words.prepareTour()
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
        words().prepareTour()
        val words = words()
        words.prepareTour()
        // The end of the tour, three parts about the weather, the walk, the way back to it, and the patience with a question.
        assertEquals(7, asked)
        val said = words.wordsFor(GuideLine(Kind.Ask, 5, 15))
        assertEquals("Noch fünf Minuten. Tippe auf das Plus für 15 Minuten mehr.", said.text)
        assertEquals("de", said.language)
        assertEquals("Gleich ist Schluss. Ein Tipp auf das Plus gibt uns 10 Minuten.", words.wordsFor(GuideLine(Kind.Ask, 2, 10)).text)
        // One without the number is left out.
        assertEquals("Die Zeit ist um. Mit dem Plus gibt es 10 Minuten mehr.", words.wordsFor(GuideLine(Kind.AskLast, 0, 10)).text)
    }

    @Test
    fun `each profile has its sentences in its own tone, written once, and never those of another one`() = runTest {
        language = "en"
        wishes = "Talk like a pirate."
        val words = words { answer.replace("Bye: Danke fürs Mitgehen!", "Bye: Arr, farewell!") }
        fun bye() = words.wordsFor(GuideLine(Kind.Bye)).text
        assertTrue(words.isReady, "until then, the usual ones are there")
        assertNotEquals("Arr, farewell!", bye())
        words.prepareTour()
        assertEquals(7, asked)
        repeat(2) { assertEquals("Arr, farewell!", bye()) }
        words().prepareTour()
        assertEquals(7, asked, "they are kept")
        wishes = ""
        repeat(5) { assertNotEquals("Arr, farewell!", bye()) }
        words.prepareTour()
        assertEquals(7, asked, "the usual ones come with the app")
        wishes = "Talk like a poet."
        repeat(5) { assertNotEquals("Arr, farewell!", bye()) }
        words.prepare()
        assertEquals(9, asked, "a question needs only two parts")
        wishes = "Talk like a pirate."
        assertEquals("Arr, farewell!", bye())
        for (prompt in listOf(GuideWords.promptFor("en", Part.End, audience, wishes = wishes), GuideWords.linkPrompt("en", "Mill", "It is old.", audience, "calm", wishes))) assertTrue(wishes in prompt.rules)
    }

    @Test
    fun `old wishes are forgotten, and an AI that answers nonsense isn't paid again and again`() = runTest {
        for (number in 1..14) {
            wishes = "Wish $number"
            words().prepare()
        }
        assertEquals(12, Regex("wishes-?\\d+ 2\"").findAll(store.read(GuideWords.FILE)!!).count())
        asked = 0
        wishes = "New"
        val words = GuideWords(store, { language }, { audience }, Random(1), { wishes }) { _, isGood -> "Here you are.".also { asked++; assertFalse(isGood(it)) } }
        repeat(5) { words.prepare() }
        assertEquals(4, asked, "two parts, twice each")
    }

    @Test
    fun `without an answer there is only the English text for the screen`() = runTest {
        words { throw AiException(AiProblem.NoKey) }.prepareTour()
        val words = words { "Nice: Wie schön!" }
        words.prepareTour()
        val said = words.wordsFor(GuideLine(Kind.Bye))
        assertFalse(said.canBeSaid)
        assertEquals("en", said.language)
        assertEquals(8, asked)
    }

    @Test
    fun `half of an answer is used, and only the rest is asked for and paid again`() = runTest {
        words { "Nice: Wie schön!\nFive: Ohne die Zahl." }.prepareTour()
        var again = ""
        val words = GuideWords(store, { language }, { audience }, Random(1), hour = { hour }) { prompt, isGood ->
            again += prompt.material
            answer.also { if ("Bye: " in prompt.material) assertTrue(isGood(it)) }
        }
        assertEquals(GuideWords.Words("Wie schön!", "de", canBeSaid = true), words.wordsFor(GuideLine(Kind.Nice)))
        words.prepareTour()
        assertTrue("Bye: " in again && "Five: " in again)
        assertFalse("Nice: " in again || "RainSoon" in again, again)
        assertEquals("Danke fürs Mitgehen!", words.wordsFor(GuideLine(Kind.Bye)).text)
        assertEquals("Wie schön!", words.wordsFor(GuideLine(Kind.Nice)).text)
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
        words(sky = "Snow: Es schneit.").prepareTour()
        assertEquals(7, asked)
        val words = words { error("It knows these already.") }
        words.prepareTour()
        assertEquals(8, asked)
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
        words.prepareTour()
        assertTrue(words.isReady)
        audience = Audience(Ages.Kids, GroupSize.Two)
        assertFalse(words.isReady)
        assertFalse(words.wordsFor(GuideLine(Kind.Hot)).canBeSaid)
        words.prepareTour()
        // Not again the end of the tour.
        assertEquals(13, asked)
        assertTrue(words.wordsFor(GuideLine(Kind.Hot)).canBeSaid)
        audience = Audience()
        assertTrue(words.isReady)
        language = "fr"
        words { throw AiException(AiProblem.NoKey) }.let {
            it.prepareTour()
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

    @Test
    fun `no sentence speaks of the sun or an open café where it can be dark`() {
        language = "en"
        val words = words()
        val wrong = Regex("""\bsun|rainbow|café|restaurant|daylight""", RegexOption.IGNORE_CASE)
        for (kind in Kind.entries.filter { it.isHint } - setOf(Kind.Sunset, Kind.SunsetClear, Kind.Sunrise, Kind.Sunny, Kind.ColdSunny, Kind.Hot, Kind.HotRain, Kind.HotStorm)) {
            repeat(12) { for (minutes in listOf(0, 15)) words.wordsFor(GuideLine(kind, inMinutes = minutes)).text.let { assertFalse(wrong.containsMatchIn(it), it) } }
        }
        for (kind in listOf(Kind.HotRain, Kind.HotStorm)) repeat(6) {
            val text = words.wordsFor(GuideLine(kind)).text
            assertTrue("sun cream" in text.lowercase() && Regex("drink|water", RegexOption.IGNORE_CASE).containsMatchIn(text), text)
        }
    }

    @Test
    fun `what the AI says of sunshine is left out where it can be dark`() {
        val answer = """
            RainEnds: Halte deine Kamera bereit für die ersten Sonnenstrahlen.
            RainEnds: Vielleicht sehen wir einen Regenbogen.
            RainEnds: Der Regen zieht wohl weiter.
            RainEnds: La pluie va passer, puis le soleil.
            RainEnds: Attention, le sol est glissant.
            Sunny: Setz die Sonnenbrille auf.
            Hot: Denk an die Sonnencreme.
        """.trimIndent()
        val found = GuideWords.read(answer)
        assertEquals(listOf("Der Regen zieht wohl weiter.", "Attention, le sol est glissant."), found["RainEnds"])
        assertEquals(setOf("RainEnds", "Sunny", "Hot"), found.keys)
    }

    @Test
    fun `sentences of an older version about the weather are written again`() = runTest {
        store.write(GuideWords.FILE, """{"de":{"Bye":["Tschüss!"]},"de ${audience.ages} ${audience.size}":{"RainEnds":["Gleich kommt die Sonne."]}}""")
        val words = words()
        words.prepareTour()
        assertEquals("RainEnds drei", words.wordsFor(GuideLine(Kind.RainEnds)).text)
        assertFalse("Gleich kommt" in store.read(GuideWords.FILE).orEmpty())
    }

    @Test
    fun `at the start, the guide is happy about the walk at this time of the day, in changing words`() = runTest {
        language = "en"
        val words = words()
        for ((at, name) in listOf(4 to "night|late", 5 to "morning", 10 to "morning", 11 to "today|places", 16 to "today|places", 17 to "evening|day", 21 to "evening|day", 22 to "night|late")) {
            hour = at
            val ends = List(6) {
                words.wordsFor(GuideLine(Kind.Cloudy, isStart = true)).text
            }
            for (text in ends) assertTrue(Regex(name, RegexOption.IGNORE_CASE).containsMatchIn(text), "$at: $text")
            // The same may come back by chance, but not right away.
            assertTrue(ends.distinct().size >= 3 && ends.zipWithNext().none { (one, next) -> one == next }, "$ends")
        }
        assertFalse("walk" in words.wordsFor(GuideLine(Kind.Rain, inMinutes = 15)).text)
        // Go inside, and then we walk on.
        assertFalse(Regex("glad|happy|tonight").containsMatchIn(words.wordsFor(GuideLine(Kind.ThunderstormNear, isStart = true)).text))
        language = "de"
        words.prepareTour()
        hour = 1
        assertEquals("ColdDry drei NightWalk drei", words.wordsFor(GuideLine(Kind.ColdDry, isStart = true)).text)
    }

    @Test
    fun `the guide goes back to the story or the tour in the language of the user, each time in other words`() = runTest {
        val words = words()
        assertEquals(null, words.back(isOnTour = true), "nothing is known in German yet")
        words.prepare()
        assertEquals(2, asked, "without a tour, nothing else is written")
        assertEquals("OnWithTour drei" to "de", words.back(isOnTour = true)?.let { it.text to it.language })
        language = "en"
        val said = List(5) { words.back(isOnTour = false)!!.text }
        assertEquals(said.distinct(), said)
    }

    @Test
    fun `the way back that fits the story is used only when it is one short sentence`() = runTest {
        suspend fun link(answer: String, heard: String = "The towers are old.") = words { answer }.link("Old mill", heard)
        assertEquals(GuideWords.Words("Zurück zu den Türmen.", "de", canBeSaid = true), link(" „Zurück zu den Türmen.“\n"))
        assertEquals(null, link("Gern!\nZurück zu den Türmen."))
        assertEquals(null, link("x".repeat(200)))
        assertEquals(null, link("Zurück.", heard = ""))
        assertEquals(null, words { throw AiException(AiProblem.NoConnection) }.link("Old mill", "The towers are old."))
        val prompt = GuideWords.linkPrompt("de", "Old mill", "The towers are old.", Audience(), "calm")
        assertTrue("German" in prompt.rules && "Old mill" in prompt.material && "The towers are old." in prompt.material && "calm" in prompt.task)
    }

    @Test
    fun `where nothing was told the guide names the button that begins a story`() = runTest {
        val words = words()
        words.prepare()
        assertEquals("NoStory Listen drei", words.noStory("Listen")?.text)
        language = "en"
        val said = List(4) { words.noStory("Guide")!!.text }
        assertTrue(said.all { "Guide" in it && '{' !in it })
        assertTrue(said.zipWithNext().none { (one, next) -> one == next })
    }
}
