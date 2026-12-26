package app.wikaiwalk.core.places

import app.wikaiwalk.core.location.Direction
import app.wikaiwalk.core.wiki.Article
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class PlaceSideTest {
    /** 100 m east of the user. */
    private val place = Place(Article(1, "en", "Old mill", 0.0, 0.0009, "https://x", 1), 0.0).seenFrom(0.0, 0.0)

    @Test
    fun `the side follows from the way of the user`() {
        assertEquals(Direction.East, place.direction)
        assertEquals(Direction.East, place.side(0.0)) // On the right.
        assertEquals(Direction.North, place.side(90.0)) // Ahead.
        assertEquals(Direction.West, place.side(180.0)) // On the left.
        assertEquals(Direction.South, place.side(270.0)) // Behind.
        assertEquals(Direction.NorthEast, place.side(50.0))
    }

    @Test
    fun `there is no side without a way, right here, and far away`() {
        assertNull(place.side(null))
        assertNull(place.seenFrom(0.0, 0.0009).side(0.0))
        assertNull(place.seenFrom(0.0, 0.03).side(0.0))
    }
}
