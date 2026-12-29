package app.wikaiwalk.core.area

import app.wikaiwalk.core.location.distanceMeters
import app.wikaiwalk.core.map.MapScreen
import app.wikaiwalk.core.map.MapView
import app.wikaiwalk.core.map.TileId
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlinx.serialization.Serializable

/** A part of the map with north at the top. It never reaches over the date line. */
@Serializable
data class Bounds(val south: Double, val west: Double, val north: Double, val east: Double) {
    val latitude: Double get() = (south + north) / 2
    val longitude: Double get() = (west + east) / 2
    val widthMeters: Double get() = distanceMeters(latitude, west, latitude, east)
    val heightMeters: Double get() = distanceMeters(south, longitude, north, longitude)

    /** From the middle to a corner. */
    val reachMeters: Double get() = maxOf(distanceMeters(latitude, longitude, south, west), distanceMeters(latitude, longitude, north, west))

    /** Not more than what the services allow and what anybody can walk through. */
    val isSmallEnough: Boolean get() = widthMeters <= LONGEST_METERS && heightMeters <= LONGEST_METERS

    fun contains(latitude: Double, longitude: Double) = latitude in south..north && longitude in west..east

    /** The tiles of one zoom step that show it. */
    fun tiles(zoom: Int): List<TileId> {
        val count = 1 shl zoom
        val first = MapView.of(north, west)
        val last = MapView.of(south, east)
        fun number(part: Double) = floor(part * count).toInt().coerceIn(0, count - 1)
        return (number(first.y)..number(last.y)).flatMap { y -> (number(first.x)..number(last.x)).map { x -> TileId(zoom, x, y) } }
    }

    /** The middles of circles with this [radius] that together cover it, the one in the middle first. */
    fun circles(radius: Double): List<Pair<Double, Double>> {
        val step = radius * 1.4 // A little less than the side of the square in such a circle.
        fun parts(length: Double) = ceil(length / step).toInt().coerceAtLeast(1)
        val rows = parts(heightMeters)
        val columns = parts(widthMeters)
        return (0 until rows).flatMap { row ->
            (0 until columns).map { column -> south + (north - south) * (row + 0.5) / rows to west + (east - west) * (column + 0.5) / columns }
        }.sortedBy { distanceMeters(it.first, it.second, latitude, longitude) }
    }

    companion object {
        const val LONGEST_METERS = 10_000.0
        private const val METERS_PER_DEGREE = 111_195.0

        fun around(latitude: Double, longitude: Double, reachMeters: Double): Bounds {
            val high = reachMeters / METERS_PER_DEGREE
            val wide = high / cos(Math.toRadians(latitude)).coerceAtLeast(0.01)
            return Bounds(latitude - high, (longitude - wide).coerceAtLeast(-180.0), latitude + high, (longitude + wide).coerceAtMost(180.0))
        }

        /** What a frame of this size in the middle of the [screen] shows. */
        fun of(view: MapView, screen: MapScreen, width: Double, height: Double): Bounds {
            val first = view.level.moved(width / 2, height / 2, screen)
            val last = view.level.moved(-width / 2, -height / 2, screen)
            return Bounds(last.latitude, first.longitude, first.latitude, last.longitude)
        }
    }
}
