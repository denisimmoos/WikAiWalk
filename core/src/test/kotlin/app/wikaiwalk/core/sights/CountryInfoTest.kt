package app.wikaiwalk.core.sights

import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CountryInfoTest {
    private val all = CountryInfoList.countries.map { checkNotNull(CountryInfoList.of(it)) }

    @Test
    fun `every country has all parts`() {
        assertTrue(all.size >= 20)
        for (one in all) {
            assertTrue(one.country.matches(Regex("[A-Z]{2}")), one.country)
            assertTrue(one.advice.count { it.isGood } == 3 && one.advice.count { !it.isGood } == 3, one.country)
            assertTrue(one.topics.keys.containsAll(CustomsTopic.entries - CustomsTopic.Laws) && one.events.isNotEmpty(), one.country)
            assertTrue(one.facts.any { it.first == "Money" } && one.facts.any { it.first == "Traffic" }, one.country)
            // A forgotten sign would be read out to the user.
            val texts = one.advice.map { it.text } + one.topics.values + one.facts.flatMap { it.toList() }
            assertTrue(texts.none { "|" in it || it.isBlank() }, one.country)
        }
    }

    @Test
    fun `what matters most is on its own, and nothing of it is among the rest`() {
        val turkey = assertNotNull(CountryInfoList.of("TR"))
        assertEquals("In a mosque", turkey.first?.title)
        assertEquals(listOf(true, true, true, false), turkey.first?.advice?.map { it.isGood })
        assertTrue(turkey.advice.none { "scarf" in it.text })
        assertNull(CountryInfoList.of("CH")?.first)
    }

    @Test
    fun `the languages written in advance have every text, and nothing that is gone`() {
        val english = buildSet { for (one in all.flatMap { country -> listOf(country.where(null)) + country.regions.map { country.where(it.language) } } + all) one.written { it.also(::add) } } - ""
        for (language in listOf("de", "es", "fr", "it")) {
            val texts = CountryTexts.of(language)
            assertEquals(emptyList(), english.filter { it !in texts }, language)
            assertTrue(texts.values.none { it.isBlank() } && texts.keys.none { it.isBlank() }, language)
        }
        assertEquals(CountryTexts.of("de"), CountryTexts.of("de-CH"))
        assertTrue(CountryTexts.of("pl").isEmpty())
        assertEquals("Mejor no", CountryTexts.of("es")["Better not"])
    }

    @Test
    fun `the next event comes only when it is close, and goes when it is over`() {
        val turkey = assertNotNull(CountryInfoList.of("TR"))
        fun on(date: String) = turkey.soon(LocalDate.parse(date))?.let { it.event.name.substringBefore(" (") to "${it.from}" }
        val ramadan = "Ramadan" to "2027-02-08"
        assertEquals(ramadan, on("2027-01-02"))
        assertEquals(ramadan, on("2027-03-09"), "it is on")
        assertNull(on("2027-03-10"))
        assertEquals("Republic Day" to "2027-10-29", on("2027-10-01"))
        // A festival that moves is only known for its year.
        assertNull(on("2028-01-10"))
        val italy = assertNotNull(CountryInfoList.of("IT"))
        assertEquals("2028-01-06", "${italy.soon(LocalDate.parse("2027-12-20"))?.from}")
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
