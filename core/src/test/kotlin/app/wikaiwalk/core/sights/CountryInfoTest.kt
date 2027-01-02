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
                "event: 08-01 | National Day | With fireworks\nevent: 12-30 01-02 | New Year | -\nevent: 02-30 | No such day | x\nevent: soon | Easter | x\nmoney: Franc\nshops: Most shops and companies in the whole country are closed on Sundays\nwater: Tap water is excellent everywhere, and you can drink it from every tap.",
        )
        assertEquals(FirstAdvice("In a mosque", listOf(Advice("Take off your shoes", true))), info.first)
        assertEquals(listOf(Advice("smile", true), Advice("wait", true), Advice("shout", false)), info.advice)
        assertEquals("Hello: with a smile", info.topics[CustomsTopic.Meeting])
        assertTrue(CustomsTopic.Clothes !in info.topics && CustomsTopic.Eating !in info.topics)
        assertEquals(listOf("National Day", "New Year"), info.events.map { it.name })
        assertEquals("", info.events.last().note)
        assertEquals(mapOf(CountryFact.Water to "Tap water is excellent everywhere"), info.facts)
        assertTrue(CountryInfo.read("I can't help with that.").isEmpty)
    }

    @Test
    fun `the next event comes only when it is close, and goes when it is over`() {
        val info = CountryInfo.read("event: 12-30 01-02 | New Year\nevent: 08-01 | National Day")
        fun on(date: String) = info.soon(LocalDate.parse(date))?.let { it.event.name to "${it.from}" }
        assertEquals("New Year" to "2026-12-30", on("2027-01-02"), "it is on")
        assertNull(on("2027-01-03"))
        assertEquals("National Day" to "2027-08-01", on("2027-06-10"))
        assertEquals("New Year" to "2027-12-30", on("2027-12-01"))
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
