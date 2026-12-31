package app.wikaiwalk.core.location

import kotlin.test.Test
import kotlin.test.assertEquals

class DirectionTest {
    private fun direction(fromLatitude: Double, fromLongitude: Double, toLatitude: Double, toLongitude: Double) =
        directionOf(bearing(fromLatitude, fromLongitude, toLatitude, toLongitude))

    @Test
    fun `all eight directions`() {
        val steps = listOf(1 to 0, 1 to 1, 0 to 1, -1 to 1, -1 to 0, -1 to -1, 0 to -1, 1 to -1)
        // Near the equator a degree is equally long in both directions.
        assertEquals(Direction.entries, steps.map { (north, east) -> direction(0.0, 0.0, north * 0.01, east * 0.01) })
    }

    @Test
    fun `further north, a degree to the east is shorter`() {
        assertEquals(Direction.North, direction(60.0, 10.0, 60.01, 10.005))
        assertEquals(Direction.East, direction(0.0, 179.999, 0.0, -179.999))
    }
}
