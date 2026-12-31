package app.wikaiwalk.core.weather

import app.wikaiwalk.core.photo.Spot
import kotlin.math.acos
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * When the sun sets there next, to within about two minutes, without internet and without a key. Null where it
 * doesn't set in the next day. From the [sunrise equation](https://en.wikipedia.org/wiki/Sunrise_equation).
 */
fun nextSunset(spot: Spot, nowMillis: Long): Long? {
    val today = floor(nowMillis / DAY_MILLIS + UNIX_EPOCH - EPOCH)
    return (-1..2).firstNotNullOfOrNull { day -> sunset(spot, today + day)?.takeIf { it > nowMillis } }?.takeIf { it - nowMillis <= DAY_MILLIS * 1.1 }
}

/** On the [day] since the start of the year 2000. */
private fun sunset(spot: Spot, day: Double): Long? {
    val noon = day - spot.longitude / 360
    // The sun moves on until the evening, which matters far in the north and south. So it is looked at again then.
    val evening = sunset(spot, noon, at = sunset(spot, noon, at = noon) ?: noon) ?: return null
    return ((evening + EPOCH - UNIX_EPOCH) * DAY_MILLIS).toLong()
}

/** With the sun where it stands [at] that time. */
private fun sunset(spot: Spot, noon: Double, at: Double): Double? {
    val anomaly = 357.5291 + 0.98560028 * at
    val center = 1.9148 * sine(anomaly) + 0.02 * sine(2 * anomaly) + 0.0003 * sine(3 * anomaly)
    val longitude = anomaly + center + 180 + 102.9372
    val transit = noon + 0.0053 * sine(anomaly) - 0.0069 * sine(2 * longitude)
    val tilt = sine(longitude) * sine(23.4397)
    // The upper edge of the sun, and the air that bends its light.
    val turn = (sine(-0.833) - sine(spot.latitude) * tilt) / (cos(Math.toRadians(spot.latitude)) * sqrt(1 - tilt * tilt))
    return if (turn in -1.0..1.0) transit + Math.toDegrees(acos(turn)) / 360 else null
}

private fun sine(degrees: Double) = sin(Math.toRadians(degrees))

private const val DAY_MILLIS = 86_400_000.0

/** Both as Julian days. */
private const val EPOCH = 2_451_545.0
private const val UNIX_EPOCH = 2_440_587.5
