package app.wikaiwalk.core.area

import app.wikaiwalk.core.map.MapScreen
import app.wikaiwalk.core.map.MapView
import app.wikaiwalk.core.map.TileId
import java.io.ByteArrayOutputStream
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** A field of the tile format, with its content. */
internal fun field(number: Int, content: ByteArray): ByteArray = ByteArrayOutputStream().apply {
    write(number shl 3 or 2)
    check(content.size < 128 * 128)
    if (content.size >= 128) write(content.size and 0x7f or 0x80)
    write(if (content.size >= 128) content.size shr 7 else content.size)
    write(content)
}.toByteArray()

/** A tile with one place that has these names. */
internal fun tileWith(vararg names: Pair<String, String>): ByteArray {
    val tags = names.indices.flatMap { listOf(it.toByte(), it.toByte()) }.toByteArray()
    val layer = field(1, "place".encodeToByteArray()) + field(2, field(2, tags)) +
        names.map { field(3, it.first.encodeToByteArray()) }.reduce(ByteArray::plus) +
        names.map { field(4, field(1, it.second.encodeToByteArray())) }.reduce(ByteArray::plus)
    return field(3, layer)
}

internal const val STYLE = """{"version":8,"sources":{
    "shades":{"type":"raster","maxzoom":8,"tiles":["https://tiles.openfreemap.org/natural_earth/ne2sr/{z}/{x}/{y}.png"]},
    "openmaptiles":{"type":"vector","url":"https://tiles.openfreemap.org/planet"}},
    "sprite":"https://tiles.openfreemap.org/sprites/ofm","glyphs":"https://tiles.openfreemap.org/fonts/{fontstack}/{range}.pbf",
    "layers":[{"id":"town","type":"symbol","layout":{"text-field":["get","name"],"text-font":["Noto Sans Bold"]}},{"id":"water","type":"fill"}]}"""

class MapPartsTest {
    private val florence = Bounds.around(43.7696, 11.2558, 1_500.0)

    @Test
    fun `reads from the style what the map needs`() {
        val parts = assertNotNull(MapParts.of(STYLE.encodeToByteArray()))
        assertEquals(listOf("https://tiles.openfreemap.org/planet"), parts.descriptions)
        assertEquals(6..8, parts.tiles.single().zooms)
        assertEquals(4, parts.symbols.size)
        assertEquals(
            listOf("https://tiles.openfreemap.org/fonts/Noto%20Sans%20Bold/0-255.pbf", "https://tiles.openfreemap.org/fonts/Noto%20Sans%20Bold/1024-1279.pbf"),
            parts.letters(setOf(4, 0)),
        )
    }

    @Test
    fun `reads from a tile which letters its names need, only in the languages of the user`() {
        val tile = tileWith("name" to "Firenze", "name:ru" to "Флоренция", "name:he" to "פירנצה", "name:ja" to "フィレンツェ", "name:latin" to "Ōsaka")
        assertEquals(setOf(0, 1), MapParts.blocks(tile, setOf("de")))
        assertEquals(setOf(0, 1, 4), MapParts.blocks(tile, setOf("ru")))
        // The phone draws Chinese and Japanese signs itself.
        assertFalse(0x30 in MapParts.blocks(tileWith("name" to "漢字"), emptySet()))
        assertEquals(emptySet(), MapParts.blocks(byteArrayOf(26, 100, 1), emptySet()), "a broken tile")
    }

    @Test
    fun `an area is covered by tiles and circles`() {
        assertEquals(1, florence.tiles(2).size)
        assertTrue(TileId(14, 8704, 5973).let { it.zoom == 14 } && florence.tiles(14).size in 4..9)
        val circles = Bounds.around(43.7696, 11.2558, 5_000.0).circles(1_000.0)
        assertEquals(64, circles.size)
        assertTrue(Bounds.around(43.7696, 11.2558, 4_900.0).isSmallEnough)
        assertFalse(Bounds.around(43.7696, 11.2558, 5_100.0).isSmallEnough)
    }

    @Test
    fun `a frame on the screen is a part of the map`() {
        val screen = MapScreen(1000.0, 1000.0, 256.0)
        val view = MapView.of(43.7696, 11.2558, 14.0)
        val frame = Bounds.of(view, screen, 800.0, 400.0)
        assertEquals(view.latitude, frame.latitude, 0.001)
        assertEquals(view.longitude, frame.longitude, 0.000_001)
        assertEquals(800.0, view.pixels(frame.widthMeters, frame.latitude, screen), 2.0)
        assertEquals(400.0, view.pixels(frame.heightMeters, frame.latitude, screen), 2.0)
        val turned = Bounds.of(view.copy(turn = 90.0), screen, 800.0, 400.0)
        assertEquals(frame, turned)
    }
}
