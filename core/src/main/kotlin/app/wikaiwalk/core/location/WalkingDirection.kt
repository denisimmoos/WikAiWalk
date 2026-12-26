package app.wikaiwalk.core.location

import kotlin.math.abs
import kotlin.math.max

/**
 * Which way the user walks, worked out from the positions. It is calm enough to turn a map: small changes
 * and a single wrong position don't count, and whoever stands still keeps the last direction.
 */
class WalkingDirection {
    /** In degrees clockwise from north, from 0 to 360. Null until the user has walked a little. */
    var degrees: Double? = null
        private set

    /** When a position last said something about it. */
    private var seenMillis = 0L

    /**
     * Null also when the user hasn't walked for a while, and may have turned round. A map can keep the last
     * direction, but "on your left" must be true.
     */
    fun fresh(nowMillis: Long): Double? = degrees?.takeIf { nowMillis - seenMillis <= FRESH_MILLIS }

    private var smooth: Double? = null

    /** A sharp turn that the next position must confirm. */
    private var doubtful: Double? = null

    /** Where the way to the next position is measured from. */
    private var from: Position? = null

    fun on(position: Position) {
        if (position.timeMillis == from?.timeMillis || position.accuracyMeters > WORST_ACCURACY_METERS) return
        val seen = seen(position) ?: return
        seenMillis = position.timeMillis
        val before = smooth
        val after = when {
            before == null -> seen
            abs(turn(before, seen)) <= SHARP_DEGREES -> (before + turn(before, seen) / 2).mod(360.0)
            doubtful?.let { abs(turn(it, seen)) <= SHARP_DEGREES } == true -> seen
            else -> {
                doubtful = seen
                return
            }
        }
        doubtful = null
        smooth = after
        if (degrees?.let { abs(turn(it, after)) >= LEAST_DEGREES } != false) degrees = after
    }

    /** What this position says about the direction, if anything. */
    private fun seen(position: Position): Double? {
        val course = position.course
        if (course?.direction != null && course.metersPerSecond >= WALKING) {
            from = position
            return course.direction.mod(360.0)
        }
        // The phone doesn't know. Then the way tells, once it is longer than the position is inexact.
        val start = from ?: position.also { from = it }
        val way = distanceMeters(start.latitude, start.longitude, position.latitude, position.longitude)
        // Some phones say that the user stands although that isn't so. A long way proves it.
        val shortest = if (course != null && course.metersPerSecond < STANDING) SHORTEST_WAY_STANDING_METERS else SHORTEST_WAY_METERS
        if (way < max(shortest, max(start.accuracyMeters, position.accuracyMeters) * 1.5)) return null
        from = position
        return bearing(start.latitude, start.longitude, position.latitude, position.longitude)
    }

    private companion object {
        const val FRESH_MILLIS = 60_000L
        const val WORST_ACCURACY_METERS = 30.0

        /** In meters per second. Someone who walks slowly does about 0.8. */
        const val STANDING = 0.3
        const val WALKING = 0.6
        const val SHORTEST_WAY_METERS = 12.0
        const val SHORTEST_WAY_STANDING_METERS = 30.0
        const val LEAST_DEGREES = 10.0
        const val SHARP_DEGREES = 60.0
    }
}

/** The short way round [from] one direction [to] the other, from -180 to 180 degrees, clockwise when positive. */
fun turn(from: Double, to: Double): Double = (to - from + 180).mod(360.0) - 180
