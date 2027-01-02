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
                "event: 08-01 | National Day\nevent: 12-30 01-02 | New Year\nevent: 02-30 | No such day\nevent: soon | Easter\nmoney: Franc\nshops: Most shops and companies in the whole country are closed on Sundays\nwater: Tap water is excellent everywhere, and you can drink it from every tap.\nwater: Yes.",
            "CH",
        )
        assertEquals(FirstAdvice("In a mosque", listOf(Advice("Take off your shoes", true))), info.first)
        assertEquals(listOf(Advice("smile", true), Advice("wait", true), Advice("shout", false)), info.advice)
        assertEquals("Hello: with a smile", info.topics[CustomsTopic.Meeting])
        assertTrue(CustomsTopic.Clothes !in info.topics && CustomsTopic.Eating !in info.topics)
        assertEquals(listOf("National Day", "New Year"), info.events.map { it.name })
        assertEquals(mapOf(CountryFact.Water to CountryAnswer.WaterGood), info.facts, "a sentence isn't an answer")
        assertTrue(CountryInfo.read("I can't help with that.", "CH").isEmpty)
    }

    private fun shops(answer: String, country: String = "CH") = CountryInfo.read("shops: $answer", country).let { it.facts[CountryFact.Shops] to it.hasMiddayBreak }

    @Test
    fun `shops are never just closed, and only on a day on which this country rests`() {
        for (wrong in listOf("Mostly closed", "Meist geschlossen", "closed", "open", "closed today", "sonntags", "sunday", "tuesday closed", "no")) assertEquals(null to false, shops(wrong), wrong)
        assertEquals(CountryAnswer.SundayClosed to false, shops("**Sunday closed.**"))
        assertEquals(CountryAnswer.SundayClosed to true, shops("sunday closed, midday break", "ES"))
        assertEquals(CountryAnswer.ShopsDaily to true, shops("Every day + midday break", "GR"))
        assertEquals(CountryAnswer.FridayClosed to false, shops("friday closed", "IR"))
        assertEquals(CountryAnswer.SaturdayClosed to false, shops("saturday closed", "IL"))
        for ((day, country) in listOf("sunday closed" to "IR", "sunday partly" to "IL", "friday closed" to "CH", "saturday closed" to "DE", "friday partly" to "IL")) assertEquals(null, shops(day, country).first, "$day $country")
    }

    @Test
    fun `a line that is only true now, or has lost its day, is left out`() {
        val wrong = listOf(
            "Restaurants are closed.", "Die Museen sind geschlossen.", "Los bares están cerrados.", "Les restaurants sont fermés.", "I negozi sono chiusi.",
            "Today is a holiday.", "Es ist derzeit sehr heiss.", "Ahora hay muchas fiestas.", "C'est aujourd'hui la fête.", "Oggi si mangia tardi.", "This winter it is cold.", "Aktuell gibt es Streiks.",
        )
        val right = listOf(
            "Many restaurants are closed on Mondays.", "Im Ramadan sind viele Restaurants am Tag geschlossen.", "Muchos bares están cerrados por la tarde.", "Les magasins sont fermés le dimanche.",
            "Molti negozi sono chiusi la domenica.", "People know each other well.", "Hier grüsst man sich mit drei Küssen.", "Al momento di pagare si dà la mancia.", "Kitchens are closed from 14:00 to 19:00.",
        )
        for (text in wrong) assertTrue(CountryInfo.read("eat: $text\ngood: $text\nlaw: $text", "CH").isEmpty, text)
        for (text in right) assertEquals(text, CountryInfo.read("eat: $text", "CH").topics[CustomsTopic.Eating], text)
        assertEquals(1, CountryInfo.read("wear: Closed shoes in temples.", "TH").topics.size)
        val long = "seat: Most families use one, but only on long trips, and in the big towns far more often than in the villages of the north"
        assertTrue(CountryInfo.read(long, "CO").family.isEmpty(), "half of it would be wrong")
    }

    private fun holidays(country: String, today: String, text: String = "") =
        CountryHolidays.next(country, CountryInfo.read(text, country), LocalDate.parse(today)).map { "${it.name} ${it.from}" + (if (it.to != it.from) "/${it.to}" else "") + if (it.isAbout) "~" else "" }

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
