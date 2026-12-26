package app.wikaiwalk.core.location

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow

interface CompassSource {
    /**
     * Which way the user looks over the phone, in degrees clockwise from true north. Runs until the collector
     * stops, and gives nothing on a phone without a compass. [position] is needed for the difference between
     * the magnetic and the true north.
     */
    fun directions(position: () -> Position?): Flow<Double>
}

/**
 * The direction from the [matrix] with which Android turns phone into world, row by row: east, north, up.
 * It takes the top of the screen while the phone lies in the hand, the back of the phone while it is held up,
 * and in between both, which then agree. [quarterTurns] says how far the screen is turned, as Android counts it.
 * Null when the phone points straight up or down, so that nobody can tell.
 */
fun lookingDirection(matrix: FloatArray, quarterTurns: Int): Double? {
    fun along(row: Int): Double {
        val (right, top, front) = List(3) { matrix[row * 3 + it].toDouble() }
        val screenTop = when (quarterTurns.mod(4)) {
            0 -> top
            1 -> right
            2 -> -top
            else -> -right
        }
        return screenTop - front
    }
    val east = along(0)
    val north = along(1)
    return if (hypot(east, north) < LEAST_LEVEL) null else Math.toDegrees(atan2(east, north)).mod(360.0)
}

/** A compass trembles. This is calm while the phone is held still, and quick when the user turns. */
fun Flow<Double>.calm(): Flow<Double> = flow {
    var smooth: Double? = null
    var told: Double? = null
    collect { seen ->
        val before = smooth
        val after = if (before == null) seen else {
            val change = turn(before, seen)
            (before + change * if (abs(change) > QUICK_DEGREES) QUICK_PART else CALM_PART).mod(360.0)
        }
        smooth = after
        if (told?.let { abs(turn(it, after)) < LEAST_CHANGE_DEGREES } != true) {
            told = after
            emit(after)
        }
    }
}

private const val LEAST_LEVEL = 0.2
private const val QUICK_DEGREES = 20.0
private const val QUICK_PART = 0.4
private const val CALM_PART = 0.12
private const val LEAST_CHANGE_DEGREES = 2.0
