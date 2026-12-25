package app.wikaiwalk.core.places

import kotlin.test.Test
import kotlin.test.assertEquals

class SymbolTest {
    private fun check(expected: Symbol, language: String, vararg texts: String?) =
        assertEquals(expected, symbolOf(language, *texts), texts.joinToString())

    @Test
    fun `the description says what it is, in five languages`() {
        check(Symbol.Church, "en", "Roman Catholic cathedral in San Sebastián, Spain")
        check(Symbol.Beach, "en", "Urban beach in San Sebastián")
        check(Symbol.Building, "en", "Museum in the castle of Turin")
        check(Symbol.Castle, "de", "Burgruine im Kanton Aargau")
        check(Symbol.Church, "de", "Pfarrkirche in Hallstatt")
        check(Symbol.Water, "de", "Straßenbrücke über den Rhein")
        check(Symbol.Square, "fr", "place de Paris, France")
        check(Symbol.Building, "it", "palazzo di Firenze")
        check(Symbol.Park, "es", "parque de Madrid")
        check(Symbol.Cafe, "en", "italian restaurant")
    }

    @Test
    fun `the last word decides in English and German`() {
        check(Symbol.Square, "en", "Church square")
        check(Symbol.Square, "de", "Kirchplatz")
    }

    @Test
    fun `without a clear description the name decides, and else there is only a dot`() {
        check(Symbol.Castle, "en", "Overview of the topic", "Windsor Castle")
        check(Symbol.Church, "en", null, "St. Mary's Church")
        check(Symbol.Place, "en", "Work by Eduardo Chillida", "Peine del Viento")
        check(Symbol.Place, "ja", null, "大聖堂")
        check(Symbol.Place, "en", "", null)
    }
}
