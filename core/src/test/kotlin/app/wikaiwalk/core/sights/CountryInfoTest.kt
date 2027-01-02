package app.wikaiwalk.core.sights

import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CountryInfoTest {
    @Test
    fun `the lines of the AI become the page, and what it doesn't know is missing`() {
        val info = CountryInfo.read(
            "Here is the page:\nfirst: In a mosque\nfirst-good: Take off your shoes\n- **good:** smile\ngood: wait\nBAD: shout\nmeet: Hello: with a smile\nwear: -\neat: –\nlaw: n\n" +
                "event: 08-01 | National Day\nevent: 12-30 01-02 | New Year\nevent: 02-30 | No such day\nevent: soon | Easter\nmoney: Franc\nshops: Most shops and companies in the whole country are closed on Sundays\nwater: Tap water is excellent everywhere, and you can drink it from every tap.",
        )
        assertEquals(FirstAdvice("In a mosque", listOf(Advice("Take off your shoes", true))), info.first)
        assertEquals(listOf(Advice("smile", true), Advice("wait", true), Advice("shout", false)), info.advice)
        assertEquals("Hello: with a smile", info.topics[CustomsTopic.Meeting])
        assertTrue(CustomsTopic.Clothes !in info.topics && CustomsTopic.Eating !in info.topics)
        assertEquals(listOf("National Day", "New Year"), info.events.map { it.name })
        assertEquals(mapOf(CountryFact.Water to "Tap water is excellent everywhere"), info.facts)
        assertTrue(CountryInfo.read("I can't help with that.").isEmpty)
        // A long sentence can't be shown, so the short answer to the second question counts.
        val long = "water: You should really think about it well before you drink any of the water"
        assertEquals(mapOf(CountryFact.Water to "Good to drink"), CountryInfo.read("$long\nwater: Good to drink").facts)
    }

    private fun holidays(country: String, today: String, text: String = "") =
        CountryHolidays.next(country, CountryInfo.read(text), LocalDate.parse(today)).map { "${it.name} ${it.from}" + (if (it.to != it.from) "/${it.to}" else "") + if (it.isAbout) "~" else "" }

    @Test
    fun `the national day comes first, then the next holidays, with the days of the list and the words of the AI`() {
        val words = "name: National Day | Nationalfeiertag\nname: Ascension Day | Auffahrt\nname: Easter\nevent: 08-01 | Wrong Day\nevent: 12-30 01-02 | Lights\nnational: 03-03 | Not this one"
        assertEquals(listOf("Nationalfeiertag 2027-08-01", "Lights 2026-12-30/2027-01-02", "Auffahrt 2027-05-06", "Christmas Day 2027-12-25"), holidays("CH", "2027-01-02", words))
        assertEquals("National Day 2027-08-01", holidays("CH", "2027-08-01").first(), "today")
        assertEquals("National Day 2028-08-01", holidays("CH", "2027-08-02").first())
        assertEquals(listOf("Republic Day 2027-10-29", "Eid al-Fitr 2027-03-09/2027-03-11"), holidays("TR", "2027-03-10").take(2))
        assertTrue(holidays("MA", "2027-03-01").any { it == "Eid al-Fitr 2027-03-10~" })
    }

    @Test
    fun `a country that isn't on the list gets its national day from the AI, and one with none only its next holidays`() {
        assertEquals("King's Birthday 2027-06-12", holidays("GB", "2027-01-02", "national: 06-12 | King's Birthday").first())
        assertEquals("Good Friday 2027-03-26", holidays("GB", "2027-01-02", "national: -").first())
        assertTrue(holidays("AQ", "2027-01-02").size <= 3)
    }

    @Test
    fun `every national day has a date, also after the list has ended`() {
        assertEquals(listOf("AQ", "EH", "GB", "GS", "IO", "MS", "PN", "SH"), CountryFacts.countries.filterNot(CountryHolidays::hasNationalDay).sorted())
        for (country in CountryFacts.countries) for (year in listOf(2027, 2033, 2040)) {
            val today = LocalDate.of(year, 1, 2)
            val next = CountryHolidays.next(country, null, today)
            assertEquals(CountryHolidays.hasNationalDay(country), next.firstOrNull()?.isNational == true, "$country $year")
            assertTrue(next.all { it.to >= today && it.from < today.plusDays(370) }, "$country $year")
        }
        assertEquals(CountryHolidays.names("CH"), CountryHolidays.names("CH").distinct())
    }

    @Test
    fun `the languages written in advance have the same words`() {
        val english = CountryTexts.of("de").keys
        for (language in listOf("de", "es", "fr", "it")) {
            val texts = CountryTexts.of(language)
            assertEquals(english, texts.keys, language)
            assertTrue(texts.values.none { it.isBlank() }, language)
        }
        assertEquals(CountryTexts.of("de"), CountryTexts.of("de-CH"))
        assertTrue(CountryTexts.of("pl").isEmpty())
        assertEquals("Mejor no", CountryTexts.of("es")["Better not"])
    }

    @Test
    fun `what never changes is in the app, in the language of the user`() {
        val swiss = assertNotNull(CountryFacts.of("CH"))
        assertEquals("Deutsch, Französisch, Italienisch, Rätoromanisch", swiss.languagesIn("de"))
        assertEquals("Allemand, français, italien, romanche", swiss.languagesIn("fr"))
        assertEquals(listOf("C", "J") to "230", swiss.plugs to swiss.volts)
        assertEquals(false to true, swiss.drivesLeft to CountryFacts.of("GB")?.drivesLeft)
        assertEquals(CountrySources.countries, CountryFacts.countries)
        // Only the Antarctic has no road.
        assertEquals(listOf("AQ"), CountryFacts.countries.filter { CountryFacts.of(it)?.drivesLeft == null })
    }

    @Test
    fun `the converter goes from the own money to that of the country`() {
        assertEquals("1 CHF in COP", converterWords("CO", "CHF"))
        assertEquals("1 CHF in EUR", converterWords("CH", "CHF"))
        assertEquals("1 EUR in USD", converterWords("ES", "EUR"))
        assertNull(converterWords("AQ", "CHF"))
    }

    @Test
    fun `the tapped country stays while it is close`() {
        val page = CountryPage(listOf("CH", "DE"))
        assertEquals("CH", page.country)
        val german = page.copy(country = "DE")
        assertEquals("DE", german.updated(CountryPage(listOf("CH", "DE"))).country)
        assertEquals("FR", german.updated(CountryPage(listOf("FR"))).country)
        val chosen = CountryPage(listOf("JP"), isChosen = true)
        assertEquals(chosen, chosen.updated(CountryPage(listOf("CH"))))
        assertNull(CountryPage(emptyList()).country)
    }

    @Test
    fun `countries without an entry still have their money`() {
        assertEquals("Polish Zloty", moneyOf("PL"))
        assertNull(moneyOf("AQ"))
        assertNull(moneyOf("no country"))
    }
}
