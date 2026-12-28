package app.wikaiwalk.core.usage

import app.wikaiwalk.core.WallClock
import app.wikaiwalk.core.ai.AiException
import app.wikaiwalk.core.ai.AiProblem
import app.wikaiwalk.core.ai.AiService
import app.wikaiwalk.core.ai.CostMeter
import app.wikaiwalk.core.search.SearchMeter
import app.wikaiwalk.core.settings.Settings
import app.wikaiwalk.core.sights.CreditMeter
import app.wikaiwalk.core.storage.Meter
import app.wikaiwalk.core.storage.Take
import app.wikaiwalk.core.storage.TextStore
import app.wikaiwalk.core.voice.CharacterMeter
import app.wikaiwalk.core.weather.WeatherMeter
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

/** Counts what a request will use before it is sent. */
@Throws(AiException::class)
fun Meter.takeOrFail(amount: Long, allowance: Allowance) = when (take(amount, allowance.limit)) {
    Take.Taken -> Unit
    Take.OverLimit -> {
        allowance.onBudgetReached()
        throw AiException(AiProblem.LimitReached)
    }
    Take.NotSaved -> throw AiException(AiProblem.NotCounted)
}

/** Of one AI in a month. */
class AiMeters(store: TextStore, clock: WallClock, service: AiService) {
    val costs = CostMeter(store, clock, service)
    val stories = Meter(store, clock, "ai-stories-$service.json", ZoneOffset.UTC, whenBroken = 0)
    val questions = Meter(store, clock, "ai-questions-$service.json", ZoneOffset.UTC, whenBroken = 0)

    fun refresh() {
        costs.refresh()
        stories.refresh()
        questions.refresh()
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
    val weather = WeatherMeter(store, clock)
    val alerts = UsageAlerts(store, clock, onAlert)

    fun ai(service: AiService): AiMeters = ais.getValue(service)

    /** Another month or day may have begun. */
    fun refresh() {
        ais.values.forEach { it.refresh() }
        characters.refresh()
        credits.refresh()
        searches.refresh()
        weather.refresh()
    }

    fun allowance(service: AiService): Allowance = object : Allowance {
        override val isOn get() = service !in settings().switchedOff
        override val limit get() = settings().budgets.getValue(service).limitOf(service, rates())
        override fun onCosts() = alerts.raise(service, AlertKind.Costs)
        override fun onBudgetReached() = alerts.raise(service, AlertKind.BudgetReached)
    }
}
