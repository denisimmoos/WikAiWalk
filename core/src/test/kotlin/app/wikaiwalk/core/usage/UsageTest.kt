package app.wikaiwalk.core.usage

import app.wikaiwalk.core.WallClock
import app.wikaiwalk.core.ai.AiService
import app.wikaiwalk.core.settings.GlobalSettings
import app.wikaiwalk.core.settings.SettingsKeeper
import app.wikaiwalk.core.sights.CreditMeter
import app.wikaiwalk.core.storage.MemoryTextStore
import app.wikaiwalk.core.voice.CharacterMeter
import app.wikaiwalk.core.wiki.FakeHttpClient
import app.wikaiwalk.core.wiki.HttpAnswer
import kotlinx.coroutines.test.runTest
import java.time.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class UsageTest {
    private val store = MemoryTextStore()
    private var time = Instant.parse("2026-12-25T12:00:00Z")
    private val clock = WallClock { time.toEpochMilli() }
    private val http = FakeHttpClient()

    private fun rates() = ExchangeRates(http, store, clock)

    @Test
    fun `rates are loaded once in half a day, and kept without internet`() = runTest {
        val rates = rates()
        http.add(null)
        assertFalse(rates.refresh())
        assertEquals(null, rates.rates.value)
        http.add(FakeHttpClient.rates())
        assertTrue(rates.refresh())
        assertTrue(rates.refresh())
        assertEquals(2, http.requests.size)
        assertEquals(Rate(0.8, "2026-12-24"), rates.rates.value?.byCurrency?.get("CHF"))
        time = time.plusSeconds(13 * 3600)
        for (bad in listOf(HttpAnswer(200, "<html>Hotel</html>"), HttpAnswer(200, "[]"), HttpAnswer(500, ""),
            HttpAnswer(200, """[{"date":"2026-12-26","base":"USD","quote":"CHF","rate":0}]"""))) {
            http.add(bad)
            assertFalse(rates.refresh())
            assertEquals(0.8, rates.rates.value?.perDollar("CHF"))
        }
        assertEquals(0.8, rates().rates.value?.perDollar("CHF"))
        store.texts[ExchangeRates.FILE] = "broken"
        assertEquals(null, rates().rates.value)
    }

    @Test
    fun `a budget follows the rate, and still counts without one`() {
        val then = Rates(mapOf("CHF" to Rate(0.8, "2026-12-24")), 0)
        val budget = Budget.money(800, "CHF", then)!!
        assertEquals(10_000_000L, budget.limitOf(AiService.Claude, then))
        assertEquals(8_000_000L, budget.limitOf(AiService.Claude, Rates(mapOf("CHF" to Rate(1.0, "2027-12-24")), 0)))
        assertEquals(10_000_000L, budget.limitOf(AiService.Claude, null))
        assertEquals(null, Budget.money(800, "CHF", null))
        assertEquals(500L, Budget.money(5, "USD", null)!!.limitOf(AiService.Claude, null) / 100)
    }

    @Test
    fun `money is written in the chosen currency, or in dollars without a rate`() {
        val rates = Rates(mapOf("CHF" to Rate(0.8, "2026-12-24"), "JPY" to Rate(150.0, "2026-12-24")), 0)
        assertEquals("CHF 1,000.00", Money(rates, "CHF").text(1_250_000_000))
        assertEquals("CHF 0.00", Money(rates, "CHF").text(0))
        assertEquals("less than CHF 0.01", Money(rates, "CHF").text(100))
        assertEquals("JPY 300", Money(rates, "JPY").text(2_000_000))
        assertEquals("USD 2.00", Money(rates, "EUR").text(2_000_000))
        assertEquals("USD 2.00", Money(null, "CHF").text(2_000_000))
        val typed = Budget.money(750, "CHF", rates)!!
        assertEquals("CHF 7.50" to "7.50", Money(rates, "CHF").let { it.text(typed) to it.plain(typed) })
        assertEquals("8" to "10", Money(rates, "CHF").plain(Budget.dollars(10)) to Money(null, "CHF").plain(Budget.dollars(10)))
        assertEquals(listOf(750L, 750L, 700L, 700L, 0L), listOf("7.5", " 7,50 ", "7", "7.", "0").map(Money::hundredths))
        for (wrong in listOf("", "-1", "1e9", "1.234", "ten", "9999999999")) assertEquals(null, Money.hundredths(wrong))
    }

    @Test
    fun `nothing that is free costs money unless the user wants it`() {
        val usual = GlobalSettings()
        assertEquals(CharacterMeter.LIMIT, usual.budget(AiService.GoogleVoice).limitOf(AiService.GoogleVoice, null))
        assertEquals(1_100_000L, Budget.dollars(3).limitOf(AiService.GoogleVoice, null))
        assertEquals(0L, voiceCosts(1_000_000))
        assertEquals(3_000_000L, voiceCosts(1_100_000))
        assertEquals(CreditMeter.LIMIT, Budget(99_999).limitOf(AiService.Geoapify, null))
        assertEquals(100L, Budget(100).limitOf(AiService.Geoapify, null))
    }

    @Test
    fun `the limit and the costs of an older version survive the update`() {
        store.texts[SettingsKeeper.FILE] = """{"global":{"aiLimitDollars":5}}"""
        store.texts["ai-costs.json"] = """{"month":"2026-12","used":1230000}"""
        val settings = SettingsKeeper(store) { "en" }
        val usage = Usage(store, clock, { settings.effective.value }, { null }) {}
        usage.refresh()
        assertEquals(5_000_000L, usage.allowance(AiService.Claude).limit)
        assertEquals(1_230_000L, usage.ai(AiService.Claude).costs.used.value)
        assertEquals(0L, usage.ai(AiService.Gemini).costs.used.value)
    }

    @Test
    fun `the usual budget is five in the currency of the user, but a changed limit stays`() {
        val rates = Rates(mapOf("CHF" to Rate(0.8, "2026-12-24")), 0)
        val swiss = GlobalSettings(currency = "CHF")
        assertEquals("CHF 5.00", Money(rates, "CHF").text(swiss.budget(AiService.Claude)))
        assertEquals(6_250_000L, swiss.budget(AiService.Claude).limitOf(AiService.Claude, rates))
        assertEquals("USD 5.00", Money(null, "CHF").text(swiss.budget(AiService.Claude)))
        assertEquals(Budget.dollars(20), swiss.copy(aiLimitDollars = 20).budget(AiService.Claude))
        assertEquals(Budget.NONE, swiss.copy(aiLimitDollars = null).budget(AiService.Claude))
        assertEquals(500_00L, GlobalSettings(currency = "JPY").budget(AiService.Claude).amount)
    }

    @Test
    fun `every service has its own budget and switch`() {
        val settings = SettingsKeeper(store) { "en" }
        val usage = Usage(store, clock, { settings.effective.value }, { null }) {}
        settings.change {
            copy(global = global.copy(budgets = mapOf(AiService.Claude to Budget.dollars(1)), switchedOff = setOf(AiService.Geoapify)))
        }
        assertEquals(1_000_000L, usage.allowance(AiService.Claude).limit)
        assertEquals(5_000_000L, usage.allowance(AiService.Gemini).limit)
        assertEquals(listOf(AiService.Geoapify), AiService.entries.filterNot { usage.allowance(it).isOn })
        // It is read again after a restart.
        assertEquals(settings.effective.value, SettingsKeeper(store) { "en" }.effective.value)
    }

    @Test
    fun `a message comes once a month for each service, until the budget changes`() {
        val told = mutableListOf<UsageAlert>()
        fun alerts() = UsageAlerts(store, clock) { told += it }
        val alerts = alerts()
        repeat(2) { alerts.raise(AiService.Claude, AlertKind.Costs) }
        alerts.raise(AiService.Claude, AlertKind.BudgetReached)
        alerts.raise(AiService.Gemini, AlertKind.Costs)
        assertEquals(3, told.size)
        alerts.close(told[0])
        val restarted = alerts()
        assertEquals(told.drop(1), restarted.open.value)
        restarted.raise(AiService.Claude, AlertKind.Costs)
        assertEquals(3, told.size)
        restarted.onBudgetChanged(AiService.Claude)
        assertEquals(1, restarted.open.value.size)
        restarted.raise(AiService.Claude, AlertKind.BudgetReached)
        assertEquals(4, told.size)
        time = Instant.parse("2027-01-01T00:00:00Z")
        restarted.raise(AiService.Claude, AlertKind.Costs)
        assertEquals("2027-01", told.last().month)
        store.texts[UsageAlerts.FILE] = "broken"
        assertEquals(emptyList(), alerts().open.value)
    }

    @Test
    fun `the budget of a day is told again on another day`() {
        val told = mutableListOf<UsageAlert>()
        val alerts = UsageAlerts(store, clock) { told += it }
        time = Instant.parse("2026-12-25T10:00:00Z")
        repeat(2) { alerts.raise(AiService.Geoapify, AlertKind.BudgetReached) }
        assertEquals(1, told.size)
        time = Instant.parse("2026-12-26T10:00:00Z")
        repeat(2) { alerts.raise(AiService.Geoapify, AlertKind.BudgetReached) }
        assertEquals(listOf("2026-12-25", "2026-12-26"), told.map { it.month })
        assertEquals(1, alerts.open.value.size, "the old one is over")
    }

    @Test
    fun `the month of Google's voice ends by the time in California, as it is counted`() {
        val told = mutableListOf<UsageAlert>()
        val alerts = UsageAlerts(store, clock) { told += it }
        // Still December there, although it is January elsewhere.
        time = Instant.parse("2027-01-01T03:00:00Z")
        alerts.raise(AiService.GoogleVoice, AlertKind.BudgetReached)
        time = Instant.parse("2027-01-20T12:00:00Z")
        alerts.raise(AiService.GoogleVoice, AlertKind.BudgetReached)
        assertEquals(listOf("2026-12", "2027-01"), told.map { it.month })
    }
}
