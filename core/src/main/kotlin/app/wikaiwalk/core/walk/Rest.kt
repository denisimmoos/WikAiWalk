package app.wikaiwalk.core.walk

import app.wikaiwalk.core.Clock
import app.wikaiwalk.core.location.Position
import app.wikaiwalk.core.location.distanceMeters

/** Notices that a walk is over, so that a forgotten app doesn't empty the battery. */
class Rest(private val clock: Clock) {
    private var from: Position? = null
    private var sinceMillis = clock.nowMillis()

    /** Whether the user has come further since the last rest. */
    fun onPosition(position: Position): Boolean {
        val before = from
        val moved = before?.let { distanceMeters(it.latitude, it.longitude, position.latitude, position.longitude) }
        // A weak position jumps around without any walking.
        if (moved == null || moved > MOVED_METERS + position.accuracyMeters) {
            from = position
            sinceMillis = clock.nowMillis()
            return before != null
        }
        return false
    }

    /** The user looks at the app. */
    fun onUsed() {
        sinceMillis = clock.nowMillis()
    }

    val isLong: Boolean get() = lasts(LONG_MILLIS)

    fun lasts(millis: Long): Boolean = clock.nowMillis() - sinceMillis >= millis

    companion object {
        const val MOVED_METERS = 100.0
        const val LONG_MILLIS = 30 * 60_000L
    }
}
