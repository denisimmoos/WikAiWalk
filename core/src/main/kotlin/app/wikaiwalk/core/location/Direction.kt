package app.wikaiwalk.core.location

import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

enum class Direction { North, NorthEast, East, SouthEast, South, SouthWest, West, NorthWest }

fun direction(fromLatitude: Double, fromLongitude: Double, toLatitude: Double, toLongitude: Double): Direction =
    directionOf(bearing(fromLatitude, fromLongitude, toLatitude, toLongitude))

/** The nearest of the eight to these [degrees], clockwise from north. */
fun directionOf(degrees: Double): Direction = Direction.entries[(degrees / 45).roundToInt().mod(8)]

/** In degrees clockwise from north, from 0 to 360. */
fun bearing(fromLatitude: Double, fromLongitude: Double, toLatitude: Double, toLongitude: Double): Double {
    val from = Math.toRadians(fromLatitude)
    val to = Math.toRadians(toLatitude)
    val east = Math.toRadians(toLongitude - fromLongitude)
    return Math.toDegrees(atan2(sin(east) * cos(to), cos(from) * sin(to) - sin(from) * cos(to) * cos(east))).mod(360.0)
}
