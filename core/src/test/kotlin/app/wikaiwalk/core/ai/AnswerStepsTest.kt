package app.wikaiwalk.core.ai

import app.wikaiwalk.core.wiki.Article
import kotlin.test.Test
import kotlin.test.assertEquals

class AnswerStepsTest {
    private val place = Article(1, "en", "Kursaal", 0.0, 0.0, "https://x/1", 1)
    private val moneo = Article(7, "en", "Rafael Moneo", 0.0, 0.0, "https://x/moneo", 1)

    private fun steps(about: Article = place, hasInternet: Boolean = true) = AnswerSteps("Where was he born?", about, place, hasWikipedia = true, hasInternet)
    private fun wish(text: String) = SearchWish().apply { add(text + "\n") }

    @Test
    fun `an answer ends it, and what is current goes straight to the internet`() {
        assertEquals(AnswerStep.Over, steps().after(wish("In Tudela.")))
        assertEquals(AnswerStep.Internet("Kursaal tickets", place), steps().after(wish("SEARCH: Kursaal tickets")))
        assertEquals(AnswerStep.KeyMissing, steps(hasInternet = false).after(wish("SEARCH: Kursaal tickets")))
    }

    @Test
    fun `Wikipedia is read twice at most, never for the same again, and then comes the internet`() {
        val steps = steps()
        assertEquals(AnswerStep.Wikipedia("Rafael Moneo"), steps.after(wish("WIKIPEDIA: Rafael Moneo")))
        assertEquals(WikiHelp.More, steps.wiki)
        assertEquals(null, steps.afterReading(listOf(moneo), isNew = true, wish("WIKIPEDIA: Rafael Moneo")))
        assertEquals(AnswerStep.Wikipedia("Tudela"), steps.after(wish("WIKIPEDIA: Tudela")))
        assertEquals(WikiHelp.Done, steps.wiki)
        assertEquals(AnswerStep.Internet("Tudela Where was he born?", place), steps.after(wish("WIKIPEDIA: Tudela")))
        assertEquals(AnswerStep.Over, steps.after(wish("SEARCH: more")))

        val offline = steps(hasInternet = false)
        offline.after(wish("WIKIPEDIA: Rafael Moneo"))
        assertEquals(AnswerStep.LastTry, offline.after(wish("WIKIPEDIA: rafael moneo")))
        assertEquals(WikiHelp.Done, offline.wiki)
        assertEquals(AnswerStep.KeyMissing, offline.after(wish("WIKIPEDIA: rafael moneo")), "only once")

        val same = steps()
        same.after(wish("WIKIPEDIA: Rafael Moneo"))
        assertEquals(AnswerStep.Internet("rafael moneo Where was he born?", place), same.after(wish("WIKIPEDIA: rafael moneo")))
    }

    @Test
    fun `the internet is asked about what the words are about`() {
        val told = steps(about = moneo)
        assertEquals(AnswerStep.Internet("birthplace", moneo), told.after(wish("SEARCH: birthplace")), "the article that was told")
        assertEquals(AnswerStep.Internet("Kursaal tickets", place), steps(about = moneo).after(wish("SEARCH: Kursaal tickets")))
        val read = steps()
        read.after(wish("WIKIPEDIA: Rafael Moneo"))
        read.afterReading(listOf(moneo), isNew = true, wish("WIKIPEDIA: Rafael Moneo"))
        assertEquals(AnswerStep.Internet("Moneo food", moneo), read.after(wish("SEARCH: Moneo food")), "an article that was read")
    }
}
