package app.wikaiwalk.core.map

import app.wikaiwalk.core.photo.Spot
import kotlin.math.PI
import kotlin.math.atan
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sinh
import kotlin.math.tan

/** One square picture of the map. At zoom 0, a single one shows the whole world. */
data class TileId(val zoom: Int, val x: Int, val y: Int) {
    /** The tile that shows this area and its surroundings, one zoom step further out. */
    val parent: TileId? get() = if (zoom == 0) null else TileId(zoom - 1, x / 2, y / 2)

    fun address(pattern: String): String =
        pattern.replace("{z}", "$zoom").replace("{x}", "$x").replace("{y}", "$y")
}

/** A point on the screen or on the map, in pixels from the top left corner. */
data class Point(val x: Double, val y: Double)

/** Where a tile is while north is at the top. The whole map is then turned around the middle of the screen. */
data class PlacedTile(val id: TileId, val left: Double, val top: Double, val size: Double)

/** The part of the screen with the map, in pixels. [tileSize] is how large a tile is at a whole zoom step. */
data class MapScreen(val width: Double, val height: Double, val tileSize: Double) {
    /** Whether something within [margin] of this point can be seen. */
    fun shows(x: Double, y: Double, margin: Double): Boolean = mayShow(x, y, x, y, margin)

    /** False only when no part of a line between these two points can be seen. */
    fun mayShow(fromX: Double, fromY: Double, toX: Double, toY: Double, margin: Double): Boolean =
        maxOf(fromX, toX) >= -margin && minOf(fromX, toX) <= width + margin && maxOf(fromY, toY) >= -margin && minOf(fromY, toY) <= height + margin
}

/**
 * What the map shows. [x] and [y] are the middle in the usual web projection, where the whole world
 * goes from 0 to 1. [turn] is the direction at the top of the screen, in degrees clockwise from north.
 */
data class MapView(val x: Double, val y: Double, val zoom: Double = START_ZOOM, val turn: Double = 0.0) {
    /** Of the middle. */
    val latitude: Double get() = Math.toDegrees(atan(sinh(PI * (1 - 2 * y))))
    val longitude: Double get() = x * 360 - 180

    private fun worldSize(screen: MapScreen) = screen.tileSize * 2.0.pow(zoom)

    fun centredOn(latitude: Double, longitude: Double): MapView = copy(x = worldX(longitude), y = worldY(latitude))

    /** The same with north at the top. */
    val level: MapView get() = copy(turn = 0.0)

    /** Where a point of the screen would be on the [level] map. */
    fun level(point: Point, screen: MapScreen): Point = point.around(screen, turn)

    fun onScreen(latitude: Double, longitude: Double, screen: MapScreen): Point {
        val world = worldSize(screen)
        return Point(
            screen.width / 2 + (worldX(longitude) - x) * world,
            screen.height / 2 + (worldY(latitude) - y) * world,
        ).around(screen, -turn)
    }

    /** The map follows the finger by this many pixels. */
    fun moved(right: Double, down: Double, screen: MapScreen): MapView {
        val world = worldSize(screen)
        val way = Point(right, down).turned(turn)
        return copy(x = (x - way.x / world).coerceIn(0.0, 1.0), y = (y - way.y / world).coerceIn(0.0, 1.0))
    }

    /** What is under [focus] stays there. */
    fun zoomed(factor: Double, focus: Point, screen: MapScreen): MapView {
        val zoom = (zoom + ln(factor) / ln(2.0)).coerceIn(MIN_ZOOM, MAX_ZOOM)
        val right = focus.x - screen.width / 2
        val down = focus.y - screen.height / 2
        return moved(-right, -down, screen).copy(zoom = zoom).moved(right, down, screen)
    }

    fun zoomed(factor: Double, screen: MapScreen) = zoomed(factor, Point(screen.width / 2, screen.height / 2), screen)

    /** Zooms out until this point is on the screen too. The middle stays. */
    fun showing(latitude: Double, longitude: Double, screen: MapScreen): MapView {
        var view = this
        while (view.zoom > MIN_ZOOM) {
            val at = view.onScreen(latitude, longitude, screen)
            if (at.x in screen.width * EDGE..screen.width * (1 - EDGE) && at.y in screen.height * EDGE..screen.height * (1 - EDGE)) break
            view = view.copy(zoom = (view.zoom - 0.5).coerceAtLeast(MIN_ZOOM))
        }
        return view
    }

    fun pixels(meters: Double, latitude: Double, screen: MapScreen): Double =
        meters / (EARTH_METERS * cos(Math.toRadians(latitude))) * worldSize(screen)

    /** Only what is visible. The tile server forbids asking for more. */
    fun tiles(screen: MapScreen): List<PlacedTile> {
        if (screen.width <= 0 || screen.height <= 0) return emptyList()
        val step = zoom.roundToInt()
        val count = 1 shl step
        val size = worldSize(screen) / count
        val left = x * count - screen.width / 2 / size
        val top = y * count - screen.height / 2 / size
        // Around the turned screen.
        val corners = listOf(Point(0.0, 0.0), Point(screen.width, 0.0), Point(0.0, screen.height), Point(screen.width, screen.height)).map { level(it, screen) }
        val columns = floor(left + corners.minOf { it.x } / size).toInt()..floor(left + corners.maxOf { it.x } / size).toInt()
        val rows = floor(top + corners.minOf { it.y } / size).toInt()..floor(top + corners.maxOf { it.y } / size).toInt()
        return rows.filter { it in 0 until count }.flatMap { row ->
            columns.filter { it in 0 until count }.map { column ->
                PlacedTile(TileId(step, column, row), (column - left) * size, (row - top) * size, size)
            }
        }.filter { turn == 0.0 || it.isOn(screen) }
    }

    /** The corners of the area around the turned screen are not visible. */
    private fun PlacedTile.isOn(screen: MapScreen): Boolean {
        val corners = listOf(Point(left, top), Point(left + size, top), Point(left, top + size), Point(left + size, top + size)).map { it.around(screen, -turn) }
        return corners.any { it.x > 0 } && corners.any { it.x < screen.width } && corners.any { it.y > 0 } && corners.any { it.y < screen.height }
    }

    companion object {
        const val START_ZOOM = 16.0
        const val MIN_ZOOM = 3.0
        const val MAX_ZOOM = 19.0

        /** The buttons are at the edges. */
        private const val EDGE = 0.15
        private const val EARTH_METERS = 40_075_016.686

        /** The projection has no poles. */
        private const val LAST_LATITUDE = 85.0511

        fun of(latitude: Double, longitude: Double, zoom: Double = START_ZOOM) =
            MapView(worldX(longitude), worldY(latitude), zoom)

        private fun worldX(longitude: Double) = (longitude + 180) / 360

        private fun worldY(latitude: Double): Double {
            val angle = Math.toRadians(latitude.coerceIn(-LAST_LATITUDE, LAST_LATITUDE))
            return (1 - ln(tan(angle) + 1 / cos(angle)) / PI) / 2
        }
    }
}

/** Shows all of them. Null when there are none. */
fun viewAround(spots: List<Spot>, screen: MapScreen): MapView? {
    if (spots.isEmpty()) return null
    fun middle(of: (Spot) -> Double) = (spots.minOf(of) + spots.maxOf(of)) / 2
    // The corners are enough, and a long way has thousands of points.
    val corners = listOf(spots.minBy { it.latitude }, spots.maxBy { it.latitude }, spots.minBy { it.longitude }, spots.maxBy { it.longitude })
    return corners.fold(MapView.of(middle { it.latitude }, middle { it.longitude })) { view, it -> view.showing(it.latitude, it.longitude, screen) }
}

/** Clockwise around the top left corner. */
internal fun Point.turned(degrees: Double): Point {
    if (degrees == 0.0) return this
    val turn = Math.toRadians(degrees)
    return Point(x * cos(turn) - y * sin(turn), x * sin(turn) + y * cos(turn))
}

private fun Point.around(screen: MapScreen, degrees: Double): Point {
    val turned = Point(x - screen.width / 2, y - screen.height / 2).turned(degrees)
    return if (degrees == 0.0) this else Point(turned.x + screen.width / 2, turned.y + screen.height / 2)
}

/**
 * What a tap at [tap] means: the nearest of the [symbols] within [reach]. Where several are so close
 * together, every further tap takes the next one after [current].
 */
fun <T> tapped(symbols: List<Pair<T, Point>>, tap: Point, reach: Double, current: T?): T? {
    val near = symbols.map { (symbol, at) -> symbol to hypot(at.x - tap.x, at.y - tap.y) }
        .filter { it.second <= reach }
        .sortedBy { it.second }
        .map { it.first }
    return if (near.isEmpty()) null else near[(near.indexOf(current) + 1) % near.size]
}
