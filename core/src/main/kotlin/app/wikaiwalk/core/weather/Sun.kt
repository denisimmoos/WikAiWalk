package app.wikaiwalk.core.weather

import app.wikaiwalk.core.photo.Spot
import kotlin.math.acos
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin
import kotlin.math.sqrt

/** What the sun does next. */
enum class SunTurn { Rise, Set }

/**
 * When the sun rises or sets there next, to within about two minutes, without internet and without a key. Null where
 * it doesn't in the next day. From the [sunrise equation](https://en.wikipedia.org/wiki/Sunrise_equation).
 */
fun nextSun(turn: SunTurn, spot: Spot, nowMillis: Long): Long? {
    val today = floor(nowMillis / DAY_MILLIS + UNIX_EPOCH - EPOCH)
    return (-1..2).firstNotNullOfOrNull { day -> sun(turn, spot, today + day)?.takeIf { it > nowMillis } }?.takeIf { it - nowMillis <= DAY_MILLIS * 1.1 }
}

/** On the [day] since the start of the year 2000. */
private fun sun(turn: SunTurn, spot: Spot, day: Double): Long? {
    val noon = day - spot.longitude / 360
    // The sun has moved since the morning and moves on until the evening, which matters far in the north and south. So it is looked at again then.
    val then = sun(turn, spot, noon, at = sun(turn, spot, noon, at = noon) ?: noon) ?: return null
    return ((then + EPOCH - UNIX_EPOCH) * DAY_MILLIS).toLong()
}

/** With the sun where it stands [at] that time. */
private fun sun(turn: SunTurn, spot: Spot, noon: Double, at: Double): Double? {
    val anomaly = 357.5291 + 0.98560028 * at
    val center = 1.9148 * sine(anomaly) + 0.02 * sine(2 * anomaly) + 0.0003 * sine(3 * anomaly)
    val longitude = anomaly + center + 180 + 102.9372
    val transit = noon + 0.0053 * sine(anomaly) - 0.0069 * sine(2 * longitude)
    val tilt = sine(longitude) * sine(23.4397)
    // The upper edge of the sun, and the air that bends its light.
    val half = (sine(-0.833) - sine(spot.latitude) * tilt) / (cos(Math.toRadians(spot.latitude)) * sqrt(1 - tilt * tilt))
    if (half !in -1.0..1.0) return null
    val part = Math.toDegrees(acos(half)) / 360
    return if (turn == SunTurn.Set) transit + part else transit - part
}

private fun sine(degrees: Double) = sin(Math.toRadians(degrees))

private const val DAY_MILLIS = 86_400_000.0

/** Both as Julian days. */
private const val EPOCH = 2_451_545.0
private const val UNIX_EPOCH = 2_440_587.5
