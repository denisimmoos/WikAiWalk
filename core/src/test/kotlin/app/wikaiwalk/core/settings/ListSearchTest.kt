package app.wikaiwalk.core.settings

import app.wikaiwalk.core.wiki.offeredLanguages
import java.util.Locale
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals

class ListSearchTest {
    private fun found(typed: String) = offeredLanguages.filter { isFound(typed, it, namesOfLanguage(it, Locale.ENGLISH)) }

    @Test
    fun `finds a language by its English name, its own name and its code`() {
        for (typed in listOf("German", "german ", "ger", "Deutsch", "de")) assertContains(found(typed), "de", typed)
        assertContains(found("Español"), "es")
        assertContains(found("espanol"), "es")
        assertContains(found("Ελλ"), "el")
        assertContains(found("日本"), "ja")
    }

    @Test
    fun `finds it in the language of the phone too`() {
        assertEquals(true, isFound("Franz", "fr", namesOfLanguage("fr", Locale.GERMAN)))
        assertEquals(true, isFound("Schweiz", "CH", namesOfCountry("CH", phone = Locale.GERMAN)))
        assertEquals(true, isFound("switz", "CH", namesOfCountry("CH", phone = Locale.GERMAN)))
        assertEquals(true, isFound("kingdom", "GB", namesOfCountry("GB", phone = Locale.ENGLISH)))
    }

    @Test
    fun `an empty field shows all, and nonsense nothing`() {
        assertEquals(offeredLanguages, found("  "))
        assertEquals(emptyList(), found("xyzzy"))
        assertEquals(false, "de" in found("erman"), "only the beginning of a word counts")
    }
}
