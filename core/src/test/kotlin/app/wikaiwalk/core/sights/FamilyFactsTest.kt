package app.wikaiwalk.core.sights

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class FamilyFactsTest {
    @Test
    fun `what official pages say is read, and the rest is left to the AI`() {
        assertEquals(FamilyFacts(Breastfeeding.Law, CarSeat(12, 135), true, 5, 16), FamilyFacts.of("GB"))
        assertEquals(listOf(FamilyFact.Breastfeeding), FamilyFacts.of("GB").unknown)
        assertEquals(CarSeat(null, null), FamilyFacts.of("SA").carSeat)
        assertEquals(CarSeat(4, null), FamilyFacts.of("OM").carSeat)
        assertEquals(FamilyFact.entries, FamilyFacts.of("EG").unknown)
    }

    @Test
    fun `every line of the file makes sense`() {
        assertTrue(FamilyFacts.countries.size > 35)
        for (country in FamilyFacts.countries) {
            val facts = FamilyFacts.of(country)
            assertTrue(country in CountryFacts.countries, country)
            assertTrue(facts.unknown.size < 4 || facts.breastfeeding != null, country)
            facts.carSeat?.let { assertTrue((it.years ?: 4) in 4..14 && (it.centimetres ?: 135) in 135..150, country) }
            facts.freeTrainsBelow?.let { assertTrue(it in 2..12 && (facts.halfPriceBelow ?: 99) > it, country) }
        }
    }

    @Test
    fun `the tip about supermarkets is for Europe`() {
        for (country in listOf("CH", "ES", "GB", "XK")) assertTrue(FamilyFacts.isInEurope(country))
        for (country in listOf("EG", "US", "TR", "JP")) assertFalse(FamilyFacts.isInEurope(country))
    }
}
