package app.wikaiwalk.core.map

import app.wikaiwalk.core.location.distanceMeters
import kotlin.math.hypot
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class MapViewTest {
    private val screen = MapScreen(1080.0, 1500.0, 768.0)
    private val view = MapView.of(43.3172, -1.9821)

    @Test
    fun `on a turned map, the direction of walking is at the top`() {
        val east = view.copy(turn = 90.0)
        val ahead = east.onScreen(43.3172, -1.9771, screen)
        assertEquals(540.0, ahead.x, 0.01)
        assertTrue(ahead.y < 740)
        assertTrue(east.onScreen(43.3222, -1.9821, screen).x < 530) // North is at the left.
        assertNear(view.onScreen(43.318, -1.98, screen), east.level(east.onScreen(43.318, -1.98, screen), screen))
        assertEquals(90.0, east.centredOn(43.0, 2.0).turn)
    }

    @Test
    fun `a turned map follows the finger, and what is between two fingers stays`() {
        val turned = view.copy(turn = 37.0)
        val before = turned.onScreen(43.318, -1.98, screen)
        assertNear(Point(before.x + 100, before.y - 50), turned.moved(100.0, -50.0, screen).onScreen(43.318, -1.98, screen))
        assertNear(before, turned.zoomed(1.7, before, screen).onScreen(43.318, -1.98, screen))
    }

    @Test
    fun `a turned map covers the whole screen and loads nothing that nobody sees`() {
        for (turn in 0..350 step 10) {
            val turned = view.copy(turn = turn.toDouble(), zoom = 16.4)
            val tiles = turned.tiles(screen)
            val seen = mutableSetOf<TileId>()
            for (x in 0..1080 step 12) for (y in 0..1500 step 12) {
                val at = turned.level(Point(x.toDouble(), y.toDouble()), screen)
                seen += tiles.first { at.x >= it.left && at.x < it.left + it.size && at.y >= it.top && at.y < it.top + it.size }.id
            }
            // A corner that is only a few pixels large may be missed by the points above.
            assertTrue(tiles.size - seen.size <= 1, "$turn: ${tiles.size} loaded, ${seen.size} seen")
        }
    }

    private fun assertNear(expected: Point, real: Point) =
        assertTrue(hypot(expected.x - real.x, expected.y - real.y) < 0.01, "$expected is not $real")

    @Test
    fun `the tile numbers are those of OpenStreetMap`() {
        // The example in the OpenStreetMap wiki: Tokyo at zoom 18.
        val tokyo = MapView.of(35.6590699, 139.7006793, 18.0)
        assertEquals(TileId(18, 232798, 103246), tokyo.tiles(MapScreen(1.0, 1.0, 256.0)).single().id)
        assertEquals("https://x/18/232798/103246.png", TileId(18, 232798, 103246).address("https://x/{z}/{x}/{y}.png"))
        assertEquals(TileId(17, 116399, 51623), TileId(18, 232798, 103246).parent)
    }

    @Test
    fun `the tiles cover the screen without gaps, and there are not more than needed`() {
        for (zoom in listOf(3.0, 15.49, 15.5, 16.3, 19.0)) {
            val tiles = view.copy(zoom = zoom).tiles(screen)
            assertTrue(tiles.minOf { it.left } <= 0 && tiles.maxOf { it.left + it.size } >= screen.width)
            assertTrue(tiles.minOf { it.top } <= 0 && tiles.maxOf { it.top + it.size } >= screen.height)
            assertTrue(tiles.all { it.left < screen.width && it.left + it.size > 0 && it.size in 540.0..1090.0 })
            assertTrue(tiles.size <= 16, "${tiles.size} at $zoom")
        }
        assertEquals(emptyList(), view.tiles(MapScreen(0.0, 0.0, 768.0)))
    }

    @Test
    fun `at the edge of the world there are no wrong tiles`() {
        val tiles = MapView.of(89.0, 180.0, 3.0).tiles(screen)
        assertTrue(tiles.isNotEmpty() && tiles.all { it.id.x in 0..7 && it.id.y in 0..7 })
    }

    @Test
    fun `the map follows the finger`() {
        val moved = view.moved(100.0, -50.0, screen)
        assertNear(Point(640.0, 700.0), moved.onScreen(43.3172, -1.9821, screen))
        assertNear(Point(540.0, 750.0), moved.centredOn(43.3172, -1.9821).onScreen(43.3172, -1.9821, screen))
    }

    @Test
    fun `zooming keeps what is under the fingers, within the limits`() {
        val before = view.onScreen(43.318, -1.98, screen)
        val closer = view.zoomed(1.7, before, screen)
        assertNear(before, closer.onScreen(43.318, -1.98, screen))
        assertEquals(17.0, view.zoomed(2.0, screen).zoom, 1e-9)
        assertEquals(19.0, view.zoomed(1000.0, screen).zoom)
        assertEquals(3.0, view.zoomed(1e-9, screen).zoom)
    }

    @Test
    fun `zooms out only as far as needed to show a place`() {
        assertEquals(view, view.showing(43.3173, -1.9822, screen))
        val showing = view.showing(43.3172, -1.8, screen)
        val at = showing.onScreen(43.3172, -1.8, screen)
        assertTrue(showing.zoom in 9.0..12.0 && at.x in 540.0..918.0, "$showing $at")
        assertEquals(MapView.MIN_ZOOM, view.showing(-43.0, 178.0, screen).zoom)
    }

    @Test
    fun `metres have the right length`() {
        val a = view.onScreen(43.3172, -1.9821, screen)
        val b = view.onScreen(43.3172, -1.9771, screen)
        val meters = distanceMeters(43.3172, -1.9821, 43.3172, -1.9771)
        assertEquals(b.x - a.x, view.pixels(meters, 43.3172, screen), 3.0)
    }

    @Test
    fun `a tap takes the nearest symbol, and the next one when they are close together`() {
        val symbols = listOf("far" to Point(200.0, 0.0), "b" to Point(12.0, 0.0), "a" to Point(5.0, 0.0))
        fun tap(current: String?) = tapped(symbols, Point(0.0, 0.0), 30.0, current)
        assertEquals(listOf("a", "b", "a", "a"), listOf(tap(null), tap("a"), tap("b"), tap("far")))
        assertEquals(null, tapped(symbols, Point(100.0, 100.0), 30.0, "a"))
    }

    @Test
    fun `what can't be seen isn't drawn, but a long line across the screen is`() {
        val screen = MapScreen(100.0, 200.0, 256.0)
        assertTrue(screen.shows(-5.0, 50.0, margin = 10.0))
        assertFalse(screen.shows(-15.0, 50.0, margin = 10.0))
        assertFalse(screen.shows(50.0, 215.0, margin = 10.0))
        assertTrue(screen.mayShow(-500.0, 50.0, 500.0, 60.0, margin = 10.0))
        assertFalse(screen.mayShow(-500.0, 50.0, -20.0, 60.0, margin = 10.0))
    }
}
