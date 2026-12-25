package app.wikaiwalk.core.voice

import app.wikaiwalk.core.WallClock
import app.wikaiwalk.core.storage.MonthlyMeter
import app.wikaiwalk.core.storage.TextStore
import java.time.ZoneId

/**
 * Counts what is sent to Google in a month, so that the free amount is never used up. When nobody
 * knows how much it was, it counts as used up until the next month.
 */
class CharacterMeter(store: TextStore, clock: WallClock) : MonthlyMeter(store, clock, FILE, GOOGLE_TIME, whenBroken = LIMIT) {
    fun take(characters: Int): Boolean = take(characters.toLong(), LIMIT)

    companion object {
        const val FILE = "voice-characters.json"

        /** Google gives 1,000,000. The rest is a reserve, in case Google counts a little differently. */
        const val LIMIT = 950_000L

        /** Google's bills run by the time in California. */
        private val GOOGLE_TIME = ZoneId.of("America/Los_Angeles")
    }
}
