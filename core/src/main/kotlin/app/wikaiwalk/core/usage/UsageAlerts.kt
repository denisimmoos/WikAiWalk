package app.wikaiwalk.core.usage

import app.wikaiwalk.core.WallClock
import app.wikaiwalk.core.ai.AiService
import app.wikaiwalk.core.storage.TextStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.time.Instant
import java.time.YearMonth
import java.time.ZoneOffset

enum class AlertKind { Costs, BudgetReached }

@Serializable
data class UsageAlert(val service: AiService, val kind: AlertKind, val month: String, val isClosed: Boolean = false)

/** Tells the user once a month for each service that it costs money, and that its budget is reached. */
class UsageAlerts(private val store: TextStore, private val clock: WallClock, private val onNew: (UsageAlert) -> Unit) {
    private var all = read()
    private val mutableOpen = MutableStateFlow(all.filterNot { it.isClosed })

    /** What the user has not confirmed yet. */
    val open: StateFlow<List<UsageAlert>> = mutableOpen

    fun raise(service: AiService, kind: AlertKind) {
        val month = YearMonth.from(Instant.ofEpochMilli(clock.epochMillis()).atZone(ZoneOffset.UTC)).toString()
        val alert = UsageAlert(service, kind, month)
        synchronized(this) {
            // A clock that was set back brings no message twice.
            if (all.any { it.service == service && it.kind == kind && it.month >= month }) return
            save(all.filterNot { it.service == service && it.kind == kind } + alert)
        }
        onNew(alert)
    }

    @Synchronized
    fun close(alert: UsageAlert) = save(all.map { if (it == alert) it.copy(isClosed = true) else it })

    /** The budget has changed, so the user wants to know about the next one too. */
    @Synchronized
    fun onBudgetChanged(service: AiService) = save(all.filterNot { it.service == service && it.kind == AlertKind.BudgetReached })

    private fun save(changed: List<UsageAlert>) {
        all = changed
        mutableOpen.value = changed.filterNot { it.isClosed }
        store.write(FILE, Json.encodeToString(changed))
    }

    private fun read(): List<UsageAlert> = try {
        store.read(FILE)?.let { Json.decodeFromString<List<UsageAlert>>(it) }.orEmpty()
    } catch (_: IllegalArgumentException) {
        emptyList() // Then a message comes twice.
    }

    companion object {
        const val FILE = "usage-alerts.json"
    }
}
