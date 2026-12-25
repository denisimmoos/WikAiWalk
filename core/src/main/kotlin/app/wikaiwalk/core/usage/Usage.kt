package app.wikaiwalk.core.usage

import app.wikaiwalk.core.WallClock
import app.wikaiwalk.core.ai.AiService
import app.wikaiwalk.core.ai.CostMeter
import app.wikaiwalk.core.search.SearchMeter
import app.wikaiwalk.core.settings.Settings
import app.wikaiwalk.core.sights.CreditMeter
import app.wikaiwalk.core.storage.Meter
import app.wikaiwalk.core.storage.TextStore
import app.wikaiwalk.core.voice.CharacterMeter
import java.time.ZoneOffset

/** What the user allows a service, and what must be told when it is used. */
interface Allowance {
    /** False when the user has stopped the service. Then it gets no request at all. */
    val isOn: Boolean

    /** In the unit of the service's meter. */
    val limit: Long

    fun onCosts()
    fun onBudgetReached()
}

/** Of one AI in a month. */
class AiMeters(store: TextStore, clock: WallClock, service: AiService) {
    val costs = CostMeter(store, clock, service)
    val stories = Meter(store, clock, "ai-stories-$service.json", ZoneOffset.UTC, whenBroken = 0)
    val questions = Meter(store, clock, "ai-questions-$service.json", ZoneOffset.UTC, whenBroken = 0)

    /** Stories and questions, for an AI whose price nobody knows. */
    fun answers(): Long {
        stories.refresh()
        questions.refresh()
        return stories.used.value + questions.used.value
    }
}

/** Everything the services have used on this phone, and what the user allows them. */
class Usage(
    store: TextStore,
    clock: WallClock,
    private val settings: () -> Settings,
    private val rates: () -> Rates?,
    onAlert: (UsageAlert) -> Unit,
) {
    private val ais = AiService.FOR_STORIES.associateWith { AiMeters(store, clock, it) }
    val characters = CharacterMeter(store, clock)
    val credits = CreditMeter(store, clock)
    val searches = SearchMeter(store, clock)
    val alerts = UsageAlerts(store, clock, onAlert)

    fun ai(service: AiService): AiMeters = ais.getValue(service)

    /** Another month or day may have begun. */
    fun refresh() {
        for (ai in ais.values) {
            ai.costs.refresh()
            ai.answers()
        }
        characters.refresh()
        credits.refresh()
        searches.refresh()
    }

    fun allowance(service: AiService): Allowance = object : Allowance {
        override val isOn get() = service !in settings().switchedOff
        override val limit get() = settings().budgets.getValue(service).limitOf(service, rates())
        override fun onCosts() = alerts.raise(service, AlertKind.Costs)
        override fun onBudgetReached() = alerts.raise(service, AlertKind.BudgetReached)
    }
}
