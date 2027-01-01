package app.wikaiwalk.core.location

import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

private const val EARTH_RADIUS_METERS = 6_371_000.0

/** Of latitude, everywhere. */
internal const val METERS_PER_DEGREE = 111_195.0

fun distanceMeters(fromLatitude: Double, fromLongitude: Double, toLatitude: Double, toLongitude: Double): Double {
    val dLatitude = Math.toRadians(toLatitude - fromLatitude)
    val dLongitude = Math.toRadians(toLongitude - fromLongitude)
    val a = sin(dLatitude / 2).pow(2) +
        cos(Math.toRadians(fromLatitude)) * cos(Math.toRadians(toLatitude)) * sin(dLongitude / 2).pow(2)
    return 2 * EARTH_RADIUS_METERS * asin(min(1.0, sqrt(a)))
}
