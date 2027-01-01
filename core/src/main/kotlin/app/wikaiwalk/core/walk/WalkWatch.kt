package app.wikaiwalk.core.walk

import app.wikaiwalk.core.Clock
import app.wikaiwalk.core.location.Position
import app.wikaiwalk.core.location.distanceMeters

/**
 * Says how long it is worth looking for sights near the user with the screen off, so that an app that was only
 * opened for a moment doesn't empty the battery. Whoever rides has no use for it until they walk again.
 */
class WalkWatch(private val clock: Clock) {
    private val rest = Rest(clock)
    private var hasWalked = false
    private var before: Position? = null

    /** Since when every position was fast. */
    private var fastSince: Long? = null
    private var lastFast = 0L
    private var ridesSince: Long? = null

    /** In a car or a train, where nobody stops at a sight. */
    val isRiding: Boolean get() = ridesSince != null

    fun onPosition(position: Position) {
        val speed = speed(position)
        before = position
        if (speed != null && speed >= FAST) {
            val since = fastSince ?: position.timeMillis.also { fastSince = it }
            lastFast = position.timeMillis
            if (!isRiding && position.timeMillis - since >= SURELY_RIDING_MILLIS) {
                ridesSince = clock.nowMillis()
                // The way until now was the ride too.
                hasWalked = false
            }
        } else {
            fastSince = null
            // Not at every red light.
            if (isRiding && position.timeMillis - lastFast >= SURELY_OVER_MILLIS) {
                ridesSince = null
                rest.onUsed()
            }
        }
        if (rest.onPosition(position) && !isRiding) hasWalked = true
    }

    /** The user looks at the app, or a tour has a pause. */
    fun onUsed() {
        rest.onUsed()
        if (isRiding) ridesSince = clock.nowMillis()
    }

    val isOver: Boolean
        get() = ridesSince?.let { clock.nowMillis() - it >= Rest.LONG_MILLIS } ?: rest.lasts(if (hasWalked) Rest.LONG_MILLIS else NEVER_WALKED_MILLIS)

    /** In metres per second, as the phone says, or from the way since the position before. */
    private fun speed(position: Position): Double? {
        position.course?.let { return it.metersPerSecond }
        val from = before ?: return null
        val seconds = (position.timeMillis - from.timeMillis) / 1_000.0
        if (seconds <= 0) return null
        val way = distanceMeters(from.latitude, from.longitude, position.latitude, position.longitude)
        return (way - from.accuracyMeters - position.accuracyMeters).coerceAtLeast(0.0) / seconds
    }

    companion object {
        /** 25 km/h. Nobody walks or runs so fast, and most people on a bicycle are slower. */
        const val FAST = 7.0
        const val SURELY_RIDING_MILLIS = 20_000L
        const val SURELY_OVER_MILLIS = 90_000L

        /** Somebody who has only looked at the app at home. */
        const val NEVER_WALKED_MILLIS = 10 * 60_000L
    }
}
