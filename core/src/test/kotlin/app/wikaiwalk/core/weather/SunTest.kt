package app.wikaiwalk.core.weather

import app.wikaiwalk.core.photo.Spot
import java.time.Instant
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SunTest {
    private fun millis(time: String) = Instant.parse(time).toEpochMilli()

    /** Compared with the Python library astral 3.2, which uses the formulas of NOAA. */
    @Test
    fun `the sunset is right to within two minutes, all over the world and the year`() {
        for ((spot, time) in listOf(
            Spot(43.317, -1.982) to "2026-04-19T18:55:14Z",
            Spot(43.317, -1.982) to "2026-09-05T18:35:58Z",
            Spot(43.317, -1.982) to "2026-12-31T16:41:27Z",
            Spot(43.771, 11.254) to "2026-06-20T19:00:04Z",
            Spot(-33.86, 151.2) to "2026-08-21T07:29:19Z",
            Spot(64.15, -21.94) to "2026-10-03T18:49:15Z",
            Spot(0.5, -78.5) to "2026-10-01T23:06:33Z",
            Spot(35.68, 139.7) to "2026-08-09T09:37:44Z",
        )) {
            // From every hour of the day before.
            for (hours in 1..22) {
                val found = assertNotNull(nextSun(SunTurn.Set, spot, millis(time) - hours * 3_600_000L), "$spot, $hours hours before")
                assertTrue(abs(found - millis(time)) <= 120_000, "$spot: ${Instant.ofEpochMilli(found)}, not $time")
            }
        }
    }

    @Test
    fun `the sunrise is right too`() {
        for ((spot, time) in listOf(
            Spot(43.317, -1.982) to "2026-12-31T07:40:29Z",
            Spot(-33.86, 151.2) to "2026-08-21T20:26:50Z",
            Spot(64.15, -21.94) to "2026-10-03T07:42:47Z",
            Spot(35.68, 139.7) to "2026-08-09T19:56:05Z",
        )) {
            for (hours in 1..22) {
                val found = assertNotNull(nextSun(SunTurn.Rise, spot, millis(time) - hours * 3_600_000L), "$spot, $hours hours before")
                assertTrue(abs(found - millis(time)) <= 120_000, "$spot: ${Instant.ofEpochMilli(found)}, not $time")
            }
        }
    }

    @Test
    fun `just after a sunset, it is the one of the next day`() {
        val first = assertNotNull(nextSun(SunTurn.Set, Spot(43.317, -1.982), millis("2026-12-31T12:00:00Z")))
        val next = assertNotNull(nextSun(SunTurn.Set, Spot(43.317, -1.982), first))
        assertEquals(24.0, (next - first) / 3_600_000.0, 0.1)
    }

    @Test
    fun `there is none where the sun stays up or down`() {
        assertNull(nextSun(SunTurn.Set, Spot(78.22, 15.65), millis("2026-06-20T12:00:00Z")))
        assertNull(nextSun(SunTurn.Set, Spot(78.22, 15.65), millis("2026-12-31T12:00:00Z")))
        assertNull(nextSun(SunTurn.Set, Spot(90.0, 0.0), millis("2026-12-31T12:00:00Z")))
    }
}
