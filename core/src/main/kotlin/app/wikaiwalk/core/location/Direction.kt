package app.wikaiwalk.core.location

import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

enum class Direction { North, NorthEast, East, SouthEast, South, SouthWest, West, NorthWest }

fun direction(fromLatitude: Double, fromLongitude: Double, toLatitude: Double, toLongitude: Double): Direction {
    val from = Math.toRadians(fromLatitude)
    val to = Math.toRadians(toLatitude)
    val east = Math.toRadians(toLongitude - fromLongitude)
    val angle = Math.toDegrees(atan2(sin(east) * cos(to), cos(from) * sin(to) - sin(from) * cos(to) * cos(east)))
    return Direction.entries[(angle / 45).roundToInt().mod(8)]
}
