package app.wikaiwalk.core.storage

import app.wikaiwalk.core.WallClock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

/** Whether something may be used. */
enum class Take {
    Taken,
    OverLimit,

    /** The phone can't save or read the number, probably because it is full. What can't be counted is not used. */
    NotSaved,
}

/**
 * Adds up what is used in a month or a day, by the time in [zone]. It only knows what this app has used on
 * this phone since it was installed. When the saved number can't be read, [whenBroken] stands in for it.
 */
open class Meter(
    private val store: TextStore,
    private val clock: WallClock,
    private val file: String,
    private val zone: ZoneId,
    private val whenBroken: Long,
    private val isDaily: Boolean = false,
) {
    private val mutableUsed = MutableStateFlow(0L)

    /** In this month or day, as of the last change or [refresh]. */
    val used: StateFlow<Long> = mutableUsed

    /** How often in a row the file was there, but not readable. */
    private var unreadable = 0

    /** Counts before anything is used. */
    @Synchronized
    fun take(amount: Long, limit: Long): Take {
        val now = read() ?: return Take.NotSaved
        return when {
            now.used + amount > limit -> Take.OverLimit
            save(now.copy(used = now.used + amount)) -> Take.Taken
            else -> Take.NotSaved
        }
    }

    /** Replaces what was taken as a guess by the real amount. */
    @Synchronized
    fun correct(guess: Long, real: Long) {
        val now = read() ?: return
        save(now.copy(used = (now.used - guess + real).coerceAtLeast(0)))
    }

    @Synchronized
    fun refresh() {
        mutableUsed.value = (read() ?: return).used
    }

    private fun save(period: Period): Boolean {
        val text = Json.encodeToString(period)
        if (!store.write(file, text) || store.read(file) != text) return false
        mutableUsed.value = period.used
        return true
    }

    /** Null when nobody knows the number now. Once is bad luck, and beginning again at 0 would be a second budget. */
    private fun read(): Period? {
        val today = Instant.ofEpochMilli(clock.epochMillis()).atZone(zone).toLocalDate()
        fun nameOf(day: LocalDate) = if (isDaily) "$day" else "${YearMonth.from(day)}"
        val now = nameOf(today)
        val text = store.read(file) ?: return when {
            !store.exists(file) -> Period(now, 0)
            ++unreadable < BROKEN_AFTER -> null
            else -> Period(now, whenBroken)
        }
        unreadable = 0
        val saved = try {
            Json.decodeFromString<Period>(text)
        } catch (_: IllegalArgumentException) {
            return Period(now, whenBroken).also { store.write(file, Json.encodeToString(it)) }
        }
        val next = nameOf(if (isDaily) today.plusDays(1) else today.plusMonths(1))
        return when {
            saved.month < now -> Period(now, 0)
            // A clock that was set back must not give a second free month or day.
            saved.month <= next -> saved
            // The clock was wrong before. Without this, the count would never start again.
            else -> saved.copy(month = now)
        }
    }

    /** Files of older versions call it [month], also when it is a day. */
    @Serializable
    private data class Period(val month: String, val used: Long)

    private companion object {
        const val BROKEN_AFTER = 5
    }
}
