package app.wikaiwalk.core.voice

import app.wikaiwalk.core.WallClock
import app.wikaiwalk.core.storage.Meter
import app.wikaiwalk.core.storage.TextStore
import java.time.ZoneId

/**
 * Counts what is sent to Google in a month, so that nothing costs money against the user's
 * will. When nobody knows how much it was, the free amount counts as used up until the next month.
 */
class CharacterMeter(store: TextStore, clock: WallClock) : Meter(store, clock, FILE, GOOGLE_TIME, whenBroken = LIMIT) {
    companion object {
        const val FILE = "voice-characters.json"

        const val FREE = 1_000_000L

        /** For users who don't want to pay. The rest is a reserve, in case Google counts a little differently. */
        const val LIMIT = 950_000L

        /** Google's bills run by the time in California. */
        internal val GOOGLE_TIME = ZoneId.of("America/Los_Angeles")
    }
}
