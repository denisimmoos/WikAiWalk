package app.wikaiwalk.core.walk

import app.wikaiwalk.core.map.MapScreen
import app.wikaiwalk.core.photo.Photo
import app.wikaiwalk.core.photo.Spot
import app.wikaiwalk.core.places.YourPlace
import app.wikaiwalk.core.wiki.Article
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TourTextsTest {
    private fun place(id: Long, title: String, latitude: Double, isBroad: Boolean = false) =
        Article(id, "en", title, latitude, 11.25, "https://x/$id", 1, isBroad = isBroad)

    @Test
    fun `a long tour leaves out whole places and says how many`() {
        val places = (1..30).map { NamedPlace("Place $it", if (it == 2) null else "https://www.google.com/maps/search/?api=1&query=Place%20$it") }
        val text = linksText("A walk", places, "Made with WikAiWalk", { "and $it more" })
        assertTrue(text.length <= 1_000)
        val shown = places.count { it.link != null && it.link in text } + 1
        assertTrue("and ${30 - shown} more" in text, text)
        assertTrue(text.endsWith("Made with WikAiWalk"))
        assertTrue("2. Place 2\n\n3." in text)
        val short = linksText("A walk", places.take(2), "End", { "and $it more" })
        assertEquals("A walk\n\n1. Place 1\n${places[0].link}\n\n2. Place 2\n\nEnd", short)
    }

    @Test
    fun `the card gets one photo of each place first`() {
        val dome = YourPlace(place(1, "Dome", 43.77))
        val bridge = YourPlace(place(2, "Bridge", 43.76))
        val photos = listOf(1L to dome, 2L to dome, 3L to dome, 4L to bridge).map { (id, place) -> Photo(id, "$id", id, place) }
        assertEquals(listOf(1L, 2L, 4L), photosForCard(photos).map { it.id })
        assertEquals(2, photosForCard(photos.take(2)).size)
    }

    @Test
    fun `the name of the town is the nearest one, and none that is far away`() {
        val towns = listOf(place(1, "Florence", 43.77, isBroad = true), place(2, "Fiesole", 43.80, isBroad = true), place(3, "Dome", 43.771))
        assertEquals("Florence", townNear(towns, Spot(43.772, 11.25)))
        assertNull(townNear(towns, Spot(44.5, 11.25)))
        // Marked as an event, or not marked at all.
        val battle = place(4, "Schlacht bei Musterstadt (1678)", 43.772, isBroad = true)
        val town = place(5, "Musterstadt", 43.78, isBroad = true)
        val canton = place(6, "Musterkanton", 43.772, isBroad = true).copy(placeType = "adm1st")
        assertEquals("Musterstadt", townNear(listOf(battle, battle.copy(title = "Unruhen", placeType = "event"), canton, town), Spot(43.772, 11.25)))
        assertNull(townNear(listOf(battle), Spot(43.772, 11.25)))
        // What is marked as a town comes before a diocese or a district without a mark.
        assertEquals("Musterstadt", townNear(listOf(place(7, "Bistum Muster", 43.772, isBroad = true), town.copy(placeType = "city")), Spot(43.772, 11.25)))
    }

    @Test
    fun `the map shows the whole tour, or only its places`() {
        val stops = listOf(YourPlace(place(1, "Dome", 43.77)), YourPlace(place(2, "Unknown", 0.0).copy(longitude = 0.0)))
        val tour = Tour(1, true, 0, way = Way(listOf(listOf(Spot(43.77, 11.25), Spot(43.79, 11.25)))), stops = stops)
        val screen = MapScreen(1080.0, 720.0, 256.0)
        val whole = assertNotNull(tour.view(screen))
        assertEquals(43.78, whole.latitude, 0.001)
        assertEquals(43.77, assertNotNull(tour.view(screen, isLeftOut = true)).latitude, 0.001)
        assertNull(tour.copy(way = Way(), stops = emptyList()).view(screen))
    }
}
