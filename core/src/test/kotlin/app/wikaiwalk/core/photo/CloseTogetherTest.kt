package app.wikaiwalk.core.photo

import app.wikaiwalk.core.map.MapScreen
import app.wikaiwalk.core.places.YourPlace
import app.wikaiwalk.core.wiki.Article
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CloseTogetherTest {
    private var next = 1L
    private fun place(title: String, latitude: Double, longitude: Double = 6.0) =
        YourPlace(Article(title.hashCode().toLong(), "en", title, latitude, longitude, "https://x", 1))

    /** A thousandth of a degree is 111 m. */
    private fun photo(spot: Spot? = null, place: YourPlace? = null, thing: Thing? = null, takenAt: Spot? = null) =
        Photo(next, "content://${next++}", 100 - next, place, spot = spot, thing = thing, takenAt = takenAt)

    private fun at(latitude: Double, longitude: Double = 6.0) = Spot(latitude, longitude)

    @Test
    fun `photos within 150 m stand together, the closest group first and then its neighbour`() {
        val castle = place("Castle", 50.0100)
        val photos = listOf(
            photo(at(50.0200)), photo(at(50.0101), castle), photo(at(50.0021)), photo(at(50.0020)), photo(place = castle),
            photo(at(50.0099), thing = Thing("Compass")), photo(),
        )
        val groups = photos.closeTogether(at(50.0))
        assertEquals(listOf(2, 3, 1, 1), groups.map { it.photos.size })
        assertEquals(listOf(null, "Castle", null, null), groups.map { it.name })
        assertEquals(listOf(227, 1111, 2223), groups.mapNotNull { it.meters?.toInt() })
        assertNull(groups.last().spot)
        // From the other side, the way goes back.
        assertEquals(listOf(1, 3, 2, 1), photos.closeTogether(at(50.0300)).map { it.photos.size })
        // Without the user, the newest is the beginning.
        assertEquals(listOf(1, 3, 2, 1), photos.closeTogether(null).map { it.photos.size })
    }

    @Test
    fun `every photo is in one group, and a row of spots isn't one long group`() {
        val photos = (0..40).map { photo(at(50.0 + it * 0.0005)) }
        val groups = photos.closeTogether(null)
        assertEquals(photos.map { it.id }.toSet(), groups.flatMap { it.photos }.map { it.id }.toSet())
        assertEquals(photos.size, groups.sumOf { it.photos.size })
        for (group in groups) for (photo in group.photos) assertTrue(checkNotNull(photo.whereabouts).metersTo(checkNotNull(group.spot)) < 300)
    }

    @Test
    fun `an object has its name, and its own position counts before that of the place`() {
        val far = place("Museum", 10.0)
        val photo = photo(place = far, thing = Thing("Compass"), takenAt = at(50.0))
        assertEquals(at(50.0), photo.whereabouts)
        assertEquals("Compass", listOf(photo).closeTogether(null).single().name)
        assertNull(listOf(photo(at(50.0), thing = Thing())).closeTogether(null).single().name)
        // Both sides of the date line.
        assertEquals(1, listOf(photo(at(0.0, 179.9999)), photo(at(0.0, -179.9999))).closeTogether(null).size)
        assertTrue(emptyList<Photo>().closeTogether(null).isEmpty())
    }

    @Test
    fun `a group without a name is near the closest sight that is known, but not near a town`() {
        fun sight(title: String, latitude: Double, isBroad: Boolean = false) = Article(1, "en", title, latitude, 6.0, "https://x", 1, isBroad = isBroad)
        val known = listOf(sight("Mill", 50.003), sight("Tower", 50.002), sight("Town", 50.0, isBroad = true))
        assertEquals("Tower", listOf(photo(at(50.0))).closeTogether(null, known).single().near)
        assertNull(listOf(photo(at(50.1))).closeTogether(null, known).single().near)
        assertNull(listOf(photo(at(50.0), thing = Thing("Compass"))).closeTogether(null, known).single().near)
    }

    @Test
    fun `the map shows all groups, and markers that would lie on each other are one`() {
        val screen = MapScreen(900.0, 500.0, 256.0)
        val far = listOf(photo(at(50.0)), photo(at(50.003)), photo(at(50.003)), photo(at(30.0, 31.0)), photo()).closeTogether(at(50.0))
        val markers = far.markers(assertNotNull(far.view(screen)), screen, 44.0)
        assertEquals(listOf(3 to 0, 1 to 2), markers.map { it.count to it.group })
        for (marker in markers) assertTrue(marker.at.x in 0.0..900.0 && marker.at.y in 0.0..500.0)
        val near = far.take(2)
        assertEquals(listOf(1, 2), near.markers(assertNotNull(near.view(screen)), screen, 44.0).map { it.count })
        assertNull(listOf(photo()).closeTogether(null).view(screen))
    }

    @Test
    fun `an article without a point says nothing about where the photo was taken`() {
        val article = Article(1, "en", "The Kiss", 0.0, 0.0, "https://x", 1, isObject = true)
        assertNull(photo(thing = Thing("The Kiss", article = article)).whereabouts)
    }
}
