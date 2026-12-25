package app.wikaiwalk.core.storage

import app.wikaiwalk.core.WallClock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.time.Instant
import java.time.YearMonth
import java.time.ZoneId

/**
 * Adds up what is used in a month, by the time in [zone]. It only knows what this app has used on
 * this phone since it was installed. When the saved number can't be read, [whenBroken] stands in for it.
 */
open class MonthlyMeter(
    private val store: TextStore,
    private val clock: WallClock,
    private val file: String,
    private val zone: ZoneId,
    private val whenBroken: Long,
) {
    private val mutableUsed = MutableStateFlow(0L)

    /** In this month, as of the last change or [refresh]. */
    val used: StateFlow<Long> = mutableUsed

    /** Counts before anything is used. False when it would be more than [limit], or when the phone can't save the number. */
    @Synchronized
    fun take(amount: Long, limit: Long): Boolean {
        val month = read()
        return month.used + amount <= limit && save(month.copy(used = month.used + amount))
    }

    /** Replaces what was taken as a guess by the real amount. */
    @Synchronized
    fun correct(guess: Long, real: Long) {
        val month = read()
        save(month.copy(used = (month.used - guess + real).coerceAtLeast(0)))
    }

    @Synchronized
    fun refresh() {
        mutableUsed.value = read().used
    }

    private fun save(month: Month): Boolean {
        val text = Json.encodeToString(month)
        store.write(file, text)
        if (store.read(file) != text) return false
        mutableUsed.value = month.used
        return true
    }

    private fun read(): Month {
        val now = YearMonth.from(Instant.ofEpochMilli(clock.epochMillis()).atZone(zone)).toString()
        val text = store.read(file) ?: return Month(now, 0)
        val saved = try {
            Json.decodeFromString<Month>(text)
        } catch (_: IllegalArgumentException) {
            return Month(now, whenBroken).also { store.write(file, Json.encodeToString(it)) }
        }
        // A clock that was set back must not give a second free month.
        return if (saved.month >= now) saved else Month(now, 0)
    }

    @Serializable
    private data class Month(val month: String, val used: Long)
}
