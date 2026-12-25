package app.wikaiwalk.core.map

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class MapNamesTest {
    private fun word(text: String, x: Double, y: Double, angle: Double = 0.0) = ReadWord(text, Point(x, y), text.length * 10.0, 20.0, angle)

    /** A symbol at 100, 60 with its name in two lines below it, a number, a road and another shop above. */
    private val map = listOf(
        word("Golden", 74.0, 124.0), word("Fork", 132.0, 124.0), word("Restaurant", 102.0, 100.0), word("12", 100.0, 80.0),
        word("Example", 246.0, 62.0, angle = 70.0), word("Street", 270.0, 128.0, angle = 70.0), word("Bakery", 100.0, 20.0),
    )

    private fun tap(x: Double, y: Double) = nameAt(map, Point(x, y), 60.0, 24.0)

    @Test
    fun `a tap on a name or its symbol finds the whole name`() {
        for ((x, y) in listOf(100.0 to 124.0, 60.0 to 100.0, 100.0 to 60.0, 150.0 to 140.0)) {
            assertEquals("Restaurant Golden Fork", tap(x, y)?.text, "$x, $y")
        }
        assertEquals("12" in tap(100.0, 82.0)!!.text, false)
        assertEquals("Bakery", tap(100.0, 22.0)?.text)
    }

    @Test
    fun `the name of a road is found along the road`() {
        assertEquals("Example Street", tap(260.0, 100.0)?.text)
        assertEquals("Example Street", tap(280.0, 155.0)?.text)
    }

    @Test
    fun `far from every name there is none, and a number is no name`() {
        assertNull(tap(100.0, 400.0))
        assertNull(nameAt(listOf(word("12", 0.0, 0.0)), Point(0.0, 0.0), 60.0, 24.0))
        assertNull(nameAt(emptyList(), Point(0.0, 0.0), 60.0, 24.0))
    }

    /**
     * What ML Kit read on a simulated phone in pictures of the real map, around 52 taps on names and
     * their symbols. The first line of each part says which name is right. Names: © OpenStreetMap contributors.
     */
    @Test
    fun `on the real map, nearly every tap finds its name`() {
        val parts = checkNotNull(javaClass.getResource("/map-words.tsv")).readText().removePrefix("= ").split("\n= ")
        val wrong = parts.mapNotNull { part ->
            val lines = part.trim().lines()
            val words = lines.drop(1).map { line ->
                val cells = line.split('\t')
                val (x, y, width, height, angle) = cells.drop(1).map { it.toDouble() }
                ReadWord(cells[0], Point(x, y), width, height, angle)
            }
            val read = nameAt(words, Point(480.0, 300.0), reach = 60.0, lineSpacing = 37.5)?.text
            if (read != null && isSameName(read, lines[0])) null else "${lines[0]}: $read"
        }
        assertEquals(52, parts.size)
        assertTrue(wrong.size <= 2, wrong.joinToString("\n"))
    }

    @Test
    fun `small mistakes don't matter, another name does`() {
        assertTrue(isSameName("Restaurant GoIden Fork", "Restaurant Golden Fork"))
        assertTrue(isSameName("Golden Fork", "Hotel-Restaurant Golden Fork"))
        assertTrue(isSameName("Café Müller", "Cafe Müller"))
        assertFalse(isSameName("Golden Fork", "Blue Bar"))
        assertFalse(isSameName("Bar", "Barber"))
        assertFalse(isSameName("", ""))
    }
}
