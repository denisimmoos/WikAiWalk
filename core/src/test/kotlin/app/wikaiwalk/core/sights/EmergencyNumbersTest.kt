package app.wikaiwalk.core.sights

import app.wikaiwalk.core.WallClock
import app.wikaiwalk.core.sights.EmergencyService.Ambulance
import app.wikaiwalk.core.sights.EmergencyService.Fire
import app.wikaiwalk.core.sights.EmergencyService.Police
import app.wikaiwalk.core.storage.MemoryTextStore
import app.wikaiwalk.core.wiki.Countries
import app.wikaiwalk.core.wiki.FakeCountrySource
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class EmergencyNumbersTest {
    @Test
    fun `one number for everything, and the others only where they differ`() {
        assertEquals(EmergencyNumbers("ES", "112", emptyMap()), EmergencyNumberList.of("ES"))
        assertEquals(EmergencyNumbers("FR", "112", mapOf(Police to "17", Ambulance to "15", Fire to "18")), EmergencyNumberList.of("FR"))
        assertEquals(EmergencyNumbers("CH", "112", mapOf(Police to "117", Ambulance to "144", Fire to "118")), EmergencyNumberList.of("CH"))
        assertEquals(EmergencyNumbers("JP", null, mapOf(Police to "110", Ambulance to "119", Fire to "119")), EmergencyNumberList.of("JP"))
        assertEquals("911", EmergencyNumberList.of("US").forAll)
    }

    @Test
    fun `every line can be dialled, and says nothing twice`() {
        assertTrue(EmergencyNumberList.countries.size > 200)
        for (country in EmergencyNumberList.countries.map(EmergencyNumberList::of)) {
            val numbers = listOfNotNull(country.forAll) + country.own.values
            assertTrue(country.country.matches(Regex("[A-Z]{2}")) && numbers.isNotEmpty() && numbers.all { it.matches(Regex("\\d{2,5}")) }, "$country")
            assertTrue(country.forAll !in country.own.values, "$country")
        }
    }

    @Test
    fun `what isn't confirmed is named, and a country without any number has none`() {
        assertEquals(listOf(Fire), EmergencyNumberList.of("MY").missing)
        assertEquals(EmergencyService.entries, EmergencyNumberList.of("LY").missing)
        assertEquals(emptyList(), EmergencyNumberList.of("ES").missing)
    }

    @Test
    fun `near a border, what works in both countries comes first`() {
        val page = EmergencyNumberList.page(listOf("ES", "FR"))
        assertEquals("112", page.forAll)
        assertEquals(listOf("FR"), page.each.map { it.country })
        val other = EmergencyNumberList.page(listOf("US", "MX", "CA"))
        assertEquals("911" to emptyList(), other.forAll to other.each)
        val different = EmergencyNumberList.page(listOf("TH", "MM"))
        assertNull(different.forAll)
        assertEquals(listOf("TH", "MM"), different.each.map { it.country })
        // Nothing shared may hide that one of them has no number.
        assertEquals(listOf("LY", "TN"), EmergencyNumberList.page(listOf("LY", "TN")).each.map { it.country })
        assertEquals(listOf("LY"), EmergencyNumberList.page(listOf("LY")).each.map { it.country })
    }

    @Test
    fun `the last country is remembered with its time, and a place without one doesn't delete it`() {
        var now = 1_000_000L
        val borders = FakeCountrySource("ES")
        val store = MemoryTextStore()
        val countries = EmergencyCountries(borders, store, WallClock { now })
        assertNull(countries.last())
        countries.on(43.3, -1.98)
        assertEquals(listOf("ES") to 1_000_000L, countries.last())
        borders.code = "FR"
        now += 60_000
        countries.on(43.4, -1.7)
        assertEquals(listOf("ES") to 1_000_000L, countries.last())
        now += 600_000
        countries.on(43.41, -1.7)
        assertEquals(listOf("FR") to now, EmergencyCountries(borders, store, WallClock { now }).last())
        borders.code = null
        now += 600_000
        countries.on(40.0, -30.0)
        assertEquals(listOf("FR"), countries.last()?.first)
    }

    @Test
    fun `Bonaire isn't the Netherlands, and a border town has both countries`() {
        val countries = EmergencyCountries(Countries(), MemoryTextStore(), WallClock { 0 })
        assertEquals(listOf("BQ"), countries.at(12.15, -68.27))
        assertEquals(listOf("BQ"), countries.at(17.63, -63.24))
        assertEquals("CW", countries.at(12.11, -68.93).first())
        assertEquals(setOf("ES", "FR"), countries.at(43.3437, -1.7833).toSet())
        assertEquals(listOf("ES"), countries.at(43.3235, -1.9803))
    }
}
