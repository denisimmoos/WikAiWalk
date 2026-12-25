package app.wikaiwalk.core.voice

import app.wikaiwalk.core.WallClock
import app.wikaiwalk.core.storage.TextStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.time.Instant
import java.time.YearMonth
import java.time.ZoneId

/**
 * Counts what is sent to Google in a month, so that the free amount is never used up. It only knows
 * what this app has sent from this phone since it was installed.
 */
class CharacterMeter(private val store: TextStore, private val clock: WallClock) {
    private val mutableUsed = MutableStateFlow(0)

    /** In this month, as of the last [take] or [refresh]. */
    val used: StateFlow<Int> = mutableUsed

    /** Counts before anything is sent. False when it would be too much, or when the phone can't save the number. */
    @Synchronized
    fun take(characters: Int): Boolean {
        val month = read()
        if (month.used + characters > LIMIT) return false
        val text = Json.encodeToString(month.copy(used = month.used + characters))
        store.write(FILE, text)
        if (store.read(FILE) != text) return false
        mutableUsed.value = month.used + characters
        return true
    }

    @Synchronized
    fun refresh() {
        mutableUsed.value = read().used
    }

    private fun read(): Month {
        val now = YearMonth.from(Instant.ofEpochMilli(clock.epochMillis()).atZone(GOOGLE_TIME)).toString()
        val text = store.read(FILE) ?: return Month(now, 0)
        val saved = try {
            Json.decodeFromString<Month>(text)
        } catch (_: IllegalArgumentException) {
            return Month(now, LIMIT) // Nobody knows how much it was. The next month starts again.
                .also { store.write(FILE, Json.encodeToString(it)) }
        }
        // A clock that was set back must not give a second free month.
        return if (saved.month >= now) saved else Month(now, 0)
    }

    @Serializable
    private data class Month(val month: String, val used: Int)

    companion object {
        const val FILE = "voice-characters.json"

        /** Google gives 1,000,000. The rest is a reserve, in case Google counts a little differently. */
        const val LIMIT = 950_000

        /** Google's bills run by the time in California. */
        private val GOOGLE_TIME = ZoneId.of("America/Los_Angeles")
    }
}
