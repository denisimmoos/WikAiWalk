package app.wikaiwalk.core.usage

import app.wikaiwalk.core.WallClock
import app.wikaiwalk.core.ai.AiService
import app.wikaiwalk.core.settings.Profile
import app.wikaiwalk.core.settings.Searchable
import app.wikaiwalk.core.settings.SettingsKeeper
import app.wikaiwalk.core.settings.UserSettings
import app.wikaiwalk.core.settings.namesOfCountry
import app.wikaiwalk.core.settings.namesOfCurrency
import app.wikaiwalk.core.storage.MemoryTextStore
import app.wikaiwalk.core.wiki.FakeHttpClient
import app.wikaiwalk.core.wiki.HttpAnswer
import app.wikaiwalk.core.wiki.offeredLanguages
import java.util.Locale
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runTest

class CurrenciesTest {
    private val store = MemoryTextStore()

    @Test
    fun `the currency follows the language, and the country of the phone where people speak it`() {
        val expected = mapOf(
            ("de" to "CH") to "CHF", ("fr" to "CH") to "CHF", ("de" to "DE") to "EUR", ("de" to "US") to "EUR", ("en" to "GB") to "GBP", ("en" to "CH") to "USD",
            ("es" to "CO") to "COP", ("es" to "CH") to "EUR", ("ja" to "CH") to "JPY", ("pl" to "") to "PLN", ("pt" to "BR") to "BRL", ("no" to "DE") to "NOK", ("xx" to "yy") to "USD",
        )
        assertEquals(expected, expected.mapValues { (from, _) -> Currencies.usual(from.first, from.second) })
        assertTrue(offeredLanguages.all { Currencies.usual(it, "") in Currencies.all })
    }

    @Test
    fun `there are more than 140 currencies, which can be found by country, and no metals`() {
        assertTrue(Currencies.all.size > 140, "${Currencies.all.size}")
        assertTrue("XAU" !in Currencies.all)
        assertEquals(listOf("CO"), Currencies.countriesOf("COP"))
        assertTrue("ES" in Currencies.countriesOf("EUR"))
        assertEquals("CHF, Swiss Franc", Currencies.title("CHF"))
        assertEquals("???", Currencies.title("???"))
        for (phone in listOf(Locale.ENGLISH, Locale.GERMAN, Locale.JAPANESE)) {
            val names = Currencies.all.associateWith { Searchable(it, namesOfCurrency(it, inMany = true, phone)) }
            fun found(typed: String) = Currencies.all.filter { names.getValue(it).isFound(typed) }
            for (typed in listOf("Kolumbien", "colombia", "Colombie", "kolumbianischer", "cop")) assertEquals(listOf("COP"), found(typed), "$typed $phone")
            assertTrue("CHF" in found("Schweiz") && "CHF" in found("franken") && "EUR" in found("Deutschland"))
            val euro = "AT BE BG CY DE EE ES FI FR GR HR IE IT LT LU LV MT NL PT SI SK".split(' ')
            for (country in euro) for (name in namesOfCountry(country, inMany = true, phone)) assertTrue("EUR" in found(name), "$name $phone")
        }
    }

    @Test
    fun `the profile counts first, then the global currency, then the automatic one`() {
        val profile = Profile(9, "A", language = "de")
        val user = UserSettings(profiles = listOf(profile), chosenId = 9)
        fun UserSettings.currency() = effective("en", "CH").currency
        assertEquals("CHF", user.currency())
        val global = user.copy(global = user.global.copy(currency = "GBP", tourMinutes = 90))
        assertEquals("GBP", global.currency())
        val own = global.save(profile.copy(currency = "EUR", tourMinutes = 30, tourAddsMinutes = 20))
        assertEquals(listOf<Any>("EUR", 30, 20), own.effective("en", "CH").run { listOf(currency, tourMinutes, tourAddsMinutes) })
        assertEquals(profile, own.chosen.withoutOwnValues().copy(language = "de"))
        assertEquals(listOf<Any>("GBP", 90, 10), own.save(own.chosen.withoutOwnValues()).effective("en", "CH").run { listOf(currency, tourMinutes, tourAddsMinutes) })
        // A budget is the same for all profiles.
        assertEquals(global.effective("en", "CH").budgets, own.effective("en", "CH").budgets)
    }

    @Test
    fun `a currency chosen in an older version stays, and the dollar becomes the automatic one`() {
        fun after(global: String): String? {
            store.texts[SettingsKeeper.FILE] = """{"global":$global}"""
            return SettingsKeeper(store) { "en" }.user.value.global.currency
        }
        assertEquals(listOf("CHF", null, null, "USD"), listOf(after("""{"currency":"CHF"}"""), after("""{"currency":"USD"}"""), after("{}"), after("""{"chosenCurrency":"USD"}""")))
        // A choice is still there after the next start.
        SettingsKeeper(store) { "en" }.change { copy(global = global.copy(currency = "COP")) }
        assertEquals("COP", SettingsKeeper(store) { "en" }.user.value.global.currency)
    }

    @Test
    fun `where money has many zeros, the usual budget is five dollars`() {
        val rates = Rates(mapOf("COP" to Rate(3455.0, "2027-01-02")), 0)
        assertEquals(5_000_000L, Budget.usual("COP").limitOf(AiService.Claude, rates))
        assertEquals("COP 17,275.00", Money(rates, "COP").text(Budget.usual("COP")))
    }

    @Test
    fun `rates are asked for once, and again only for a currency that is missing`() = runTest {
        val http = FakeHttpClient()
        val exchange = ExchangeRates(http, store, WallClock { 1 })
        http.add(FakeHttpClient.rates())
        listOf(async { exchange.refresh("CHF") }, async { exchange.refresh("EUR") }).forEach { assertTrue(it.await()) }
        assertEquals(1, http.requests.size)
        http.add(HttpAnswer(200, """[{"date":"2027-01-02","base":"USD","quote":"COP","rate":3455.34},{"date":"2027-01-02","base":"USD","quote":"XAU","rate":0.0002}]"""))
        exchange.refresh("COP")
        assertEquals(setOf("CHF", "EUR", "COP"), exchange.rates.value?.byCurrency?.keys)
    }
}
