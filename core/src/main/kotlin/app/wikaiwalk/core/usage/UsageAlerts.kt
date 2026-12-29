package app.wikaiwalk.core.usage

import app.wikaiwalk.core.WallClock
import app.wikaiwalk.core.ai.AiService
import app.wikaiwalk.core.storage.TextStore
import app.wikaiwalk.core.storage.saved
import app.wikaiwalk.core.voice.CharacterMeter
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.time.Instant
import java.time.YearMonth
import java.time.ZoneOffset

enum class AlertKind { Costs, BudgetReached }

@Serializable
data class UsageAlert(
    val service: AiService,
    val kind: AlertKind,
    /** For Geoapify the day. */
    val month: String,
    val isClosed: Boolean = false,
)

/**
 * Tells the user for each service that it costs money, and that its budget is reached. Each message comes once
 * in the time that the budget is for.
 */
class UsageAlerts(private val store: TextStore, private val clock: WallClock, private val onNew: (UsageAlert) -> Unit) {
    private var all = read()
    private val mutableOpen = MutableStateFlow(all.filterNot { it.isClosed })

    /** What the user has not confirmed yet. */
    val open: StateFlow<List<UsageAlert>> = mutableOpen

    fun raise(service: AiService, kind: AlertKind) {
        val today = Instant.ofEpochMilli(clock.epochMillis()).atZone(zoneOf(service)).toLocalDate()
        // Geoapify's budget is for a day, so its message is true again on another day.
        val month = if (service == AiService.Geoapify) "$today" else "${YearMonth.from(today)}"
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

    /** As its meter counts, so that the message for a new month isn't taken for the one before. */
    private fun zoneOf(service: AiService) = if (service == AiService.GoogleVoice) CharacterMeter.GOOGLE_TIME else ZoneOffset.UTC

    private fun save(changed: List<UsageAlert>) {
        all = changed
        mutableOpen.value = changed.filterNot { it.isClosed }
        store.writeSoon(FILE) { Json.encodeToString(changed) }
    }

    /** After a broken file, a message comes twice. */
    private fun read(): List<UsageAlert> = store.saved<List<UsageAlert>>(FILE).orEmpty()

    companion object {
        const val FILE = "usage-alerts.json"
    }
}
