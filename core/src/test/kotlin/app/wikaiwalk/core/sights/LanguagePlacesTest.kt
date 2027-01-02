package app.wikaiwalk.core.sights

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class LanguagePlacesTest {
    @Test
    fun `each part of a country has its language`() {
        val places = mapOf(
            "Geneva" to Triple("CH", 46.204 to 6.143, "fr"), "Zurich" to Triple("CH", 47.377 to 8.541, "de"), "Lugano" to Triple("CH", 46.004 to 8.951, "it"),
            "Scuol" to Triple("CH", 46.797 to 10.298, "rm"), "Sion" to Triple("CH", 46.233 to 7.360, "fr"), "Visp" to Triple("CH", 46.294 to 7.881, "de"),
            "Bern" to Triple("CH", 46.948 to 7.447, "de"), "Nyon" to Triple("CH", 46.383 to 6.240, "fr"),
            "Bolzano" to Triple("IT", 46.498 to 11.354, "de"), "Palermo" to Triple("IT", 38.116 to 13.361, "it"),
            "San Sebastián" to Triple("ES", 43.318 to -1.981, "eu"), "Barcelona" to Triple("ES", 41.387 to 2.170, "ca"), "Vigo" to Triple("ES", 42.24 to -8.72, "gl"),
            "Madrid" to Triple("ES", 40.417 to -3.704, "es"), "Tenerife" to Triple("ES", 28.29 to -16.63, "es"),
        )
        for ((name, place) in places) assertEquals(place.third, LanguagePlaces.at(place.first, place.second.first, place.second.second), name)
        assertNull(LanguagePlaces.at("FR", 48.85, 2.35))
    }

    @Test
    fun `the greeting and some customs follow the language`() {
        val swiss = assertNotNull(CountryInfoList.of("CH"))
        fun hello(language: String?) = swiss.where(language).advice.first().text.substringAfter("“").substringBefore("”")
        assertEquals("Bonjour", hello("fr"))
        assertEquals("Buongiorno", hello("it"))
        assertEquals("Grüezi", hello(null))
        assertEquals(6, swiss.where("fr").advice.size)
        assertEquals("fr", CountryPage(listOf("CH"), at = 46.204 to 6.143).language)
    }
}
