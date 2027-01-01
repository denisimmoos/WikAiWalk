package app.wikaiwalk.core.wiki

import app.wikaiwalk.core.location.METERS_PER_DEGREE
import java.io.ByteArrayInputStream
import java.io.IOException
import java.io.InputStream
import kotlin.math.cos
import kotlin.math.hypot

/** Tells in which countries a point is, as two letters like `CH`. */
fun interface CountrySource {
    /**
     * The country of the point first, then its neighbours when their border is close, because the best
     * articles can be on the other side. Empty when unknown, for example far out at sea.
     */
    fun at(latitude: Double, longitude: Double): List<String>
}

/**
 * Knows the borders of all countries from a file in the app, so it needs no internet, and nobody learns
 * the position. The borders are those of Natural Earth, up to about 1 km wrong. `tools/make_countries.py`
 * makes the file.
 */
class Countries : CountrySource {
    /** A border, or the coast of an island. Neighbours share the line between them. */
    private class Line(val longitudes: IntArray, val latitudes: IntArray) {
        val west = longitudes.min()
        val east = longitudes.max()
        val south = latitudes.min()
        val north = latitudes.max()
    }

    private class Country(val code: String, val lines: List<Line>)

    private val countries: List<Country> by lazy {
        try {
            Countries::class.java.getResourceAsStream(FILE)?.use { read(ByteArrayInputStream(it.readBytes())) }.orEmpty()
        } catch (_: IOException) {
            emptyList() // Then the user is asked for the country.
        }
    }

    override fun at(latitude: Double, longitude: Double): List<String> {
        val near = countries.mapNotNull { country ->
            val meters = if (country.contains(latitude, longitude)) 0.0 else country.metersTo(latitude, longitude)
            if (meters < COAST_METERS) country.code to meters else null
        }.sortedBy { it.second }
        val nearest = near.firstOrNull()?.second ?: return emptyList()
        return near.filter { it.second <= nearest + BORDER_METERS }.map { it.first }
    }

    /** Counts how many lines there are to the east. */
    private fun Country.contains(latitude: Double, longitude: Double): Boolean {
        val x = longitude * STEPS
        val y = latitude * STEPS
        var isInside = false
        for (line in lines) {
            if (y < line.south || y > line.north || x > line.east) continue
            for (i in 1 until line.latitudes.size) {
                val y1 = line.latitudes[i - 1]
                val y2 = line.latitudes[i]
                if ((y1 > y) == (y2 > y)) continue
                val x1 = line.longitudes[i - 1]
                if (x < x1 + (y - y1) / (y2 - y1) * (line.longitudes[i] - x1)) isInside = !isInside
            }
        }
        return isInside
    }

    /** To the nearest line, or infinite when it is further than [COAST_METERS]. */
    private fun Country.metersTo(latitude: Double, longitude: Double): Double {
        val up = METERS_PER_DEGREE / STEPS
        val right = up * cos(Math.toRadians(latitude)).coerceAtLeast(0.01)
        val y = latitude * STEPS
        var nearest = Double.POSITIVE_INFINITY
        // The world ends at 180 degrees, but Fiji goes on.
        for (x in doubleArrayOf(longitude * STEPS, (longitude - 360) * STEPS, (longitude + 360) * STEPS)) {
            for (line in lines) {
                if ((line.south - y) * up > COAST_METERS || (y - line.north) * up > COAST_METERS) continue
                if ((line.west - x) * right > COAST_METERS || (x - line.east) * right > COAST_METERS) continue
                for (i in 1 until line.latitudes.size) {
                    val meters = metersToOrigin(
                        (line.longitudes[i - 1] - x) * right, (line.latitudes[i - 1] - y) * up,
                        (line.longitudes[i] - x) * right, (line.latitudes[i] - y) * up,
                    )
                    if (meters < nearest) nearest = meters
                }
            }
        }
        return nearest
    }

    /** From the line between two points. */
    private fun metersToOrigin(x1: Double, y1: Double, x2: Double, y2: Double): Double {
        val x = x2 - x1
        val y = y2 - y1
        val length = x * x + y * y
        val part = if (length == 0.0) 0.0 else (-(x1 * x + y1 * y) / length).coerceIn(0.0, 1.0)
        return hypot(x1 + part * x, y1 + part * y)
    }

    private fun read(file: InputStream): List<Country> {
        fun number(): Int {
            var value = 0
            var shift = 0
            while (true) {
                val byte = file.read()
                if (byte < 0) throw IOException("The file ends early")
                value = value or ((byte and 127) shl shift)
                if (byte < 128) return value
                shift += 7
            }
        }
        fun signed() = number().let { if (it % 2 == 0) it / 2 else -(it + 1) / 2 }
        val lines = List(number()) {
            val size = number()
            val longitudes = IntArray(size)
            val latitudes = IntArray(size)
            var x = 0
            var y = 0
            for (i in 0 until size) {
                x += signed()
                y += signed()
                longitudes[i] = x
                latitudes[i] = y
            }
            Line(longitudes, latitudes)
        }
        return List(number()) {
            val code = "${file.read().toChar()}${file.read().toChar()}"
            var line = 0
            Country(code, List(number()) { lines[number().let { step -> line += step; line }] })
        }
    }

    private companion object {
        const val FILE = "/countries.bin"

        /** For one degree. */
        const val STEPS = 1000.0

        /** The borders are not exact, and the best articles can be on the other side of a river. */
        const val BORDER_METERS = 3_000.0

        /** For piers, ferries and islands that are too small for the file. */
        const val COAST_METERS = 25_000.0
    }
}
