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
 * The top of the screen counts while the phone lies in the hand, and its back while it is held up. In between
 * each counts as much as it is level, so a phone that is held up and tilted to a side is still right.
 * [quarterTurns] says how far the screen is turned, as Android counts it. Null when the screen stands on its
 * side, so that nobody can tell.
 */
fun lookingDirection(matrix: FloatArray, quarterTurns: Int): Double? {
    fun front(row: Int) = matrix[row * 3 + 2].toDouble()
    fun screenTop(row: Int): Double {
        val (right, top) = List(2) { matrix[row * 3 + it].toDouble() }
        return when (quarterTurns.mod(4)) {
            0 -> top
            1 -> right
            2 -> -top
            else -> -right
        }
    }
    fun along(row: Int) = screenTop(row) * front(UP) - front(row) * screenTop(UP)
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

/**
 * Where the top of a turning map points after the user looks to [wanted]. The phone swings in the hand of someone who
 * walks, and a map that followed every swing would be drawn without a pause.
 */
fun steadyTurn(shown: Double, wanted: Double): Double = if (abs(turn(shown, wanted)) < LEAST_MAP_TURN_DEGREES) shown else wanted

private const val LEAST_MAP_TURN_DEGREES = 8.0
private const val UP = 2
private const val LEAST_LEVEL = 0.2
private const val QUICK_DEGREES = 20.0
private const val QUICK_PART = 0.4
private const val CALM_PART = 0.12
private const val LEAST_CHANGE_DEGREES = 3.0
