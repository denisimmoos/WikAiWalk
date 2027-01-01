package app.wikaiwalk.core.photo

import app.wikaiwalk.core.places.YourPlace
import app.wikaiwalk.core.places.placeWithOnlyName
import app.wikaiwalk.core.wiki.Article
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PostcardsTest {
    private val port = YourPlace(Article(1, "en", "Port of San Sebastián", 43.3234, -1.9877, "https://x/1", 1))
    private val tower = YourPlace(Article(2, "en", "Torreón de Igueldo", 43.3221, -2.0110, "https://x/2", 1))
    private val stood = Spot(43.11111, -1.22222)

    private fun photo(id: Long, place: YourPlace?, thing: Thing? = null) = Photo(id, "content://$id", 1_000, place, spot = stood, takenAt = stood, thing = thing)

    @Test
    fun `5 photos of the port and 6 of the tower give 2 postcards, each from the first one picked`() {
        val ports = (1L..5).map { photo(it, port) }
        val towers = (6L..11).map { photo(it, tower) }
        val picked = listOf(towers[3], ports[2]) + (towers - towers[3]) + (ports - ports[2])
        val cards = postcardsOf(picked)
        assertEquals(listOf("Torreón de Igueldo" to 9L, "Port of San Sebastián" to 3L), cards.map { it.title to it.photos.first().id })
        assertEquals(listOf(6, 5), cards.map { it.photos.size })
    }

    @Test
    fun `the same place in another language is the same place`() {
        val here = port.copy(article = port.article.copy(wikidataId = "Q1"))
        val there = port.copy(article = port.article.copy(id = 77, language = "es", title = "Puerto", wikidataId = "Q1"))
        assertEquals(listOf("Port of San Sebastián"), postcardsOf(listOf(photo(1, here), photo(2, there))).map { it.title })
    }

    @Test
    fun `a photo without a place or an object without a name has no postcard`() {
        val nameless = photo(2, port, Thing(about = "Something red"))
        assertTrue(postcardsOf(listOf(photo(1, null), nameless)).isEmpty())
        assertFalse(nameless.hasPostcard())
        assertTrue(photo(3, port).hasPostcard())
    }

    @Test
    fun `a name from the user is enough for a postcard, without what the AI only guessed`() {
        val mine = Thing("Bottle day", about = "Something green")
        val cards = postcardsOf(listOf(photo(1, null, mine), photo(2, null, mine.copy(about = "")), photo(3, null, Thing("Other day")), photo(4, port)))
        assertEquals(listOf("Bottle day", "Other day", "Port of San Sebastián"), cards.map { it.title })
        assertEquals(listOf(1L, 2L), cards.first().photos.map { it.id })
        assertNull(cards.first().note)
        assertNull(cards.first().mapLink)
    }

    @Test
    fun `an object has its own postcard, and never tells where the user stood`() {
        val made = objectWithoutArticle("Red chair", "A chair", "", "It is red", "en", stood)
        val chair = Thing("Red chair", "A chair", about = "It is red", article = made)
        val (atPort, alone) = postcardsOf(listOf(photo(1, port, chair), photo(2, port))).first() to postcardsOf(listOf(photo(3, null, chair))).single()
        assertEquals("Red chair", atPort.title)
        assertEquals("A chair", atPort.note)
        assertNull(atPort.article)
        assertTrue("43.32340" in atPort.mapLink!!)
        assertNull(alone.mapLink)
        assertEquals(2, postcardsOf(listOf(photo(1, port, chair), photo(2, port), photo(3, null, chair))).size)
    }

    @Test
    fun `the link leads to the place, and a place without a position has none`() {
        val link = postcardsOf(listOf(photo(1, port))).single().mapLink!!
        assertTrue(link.startsWith("https://www.google.com/maps/"))
        assertTrue("43.32340" in link)
        assertFalse("43.111" in link)
        assertNull(postcardsOf(listOf(photo(1, port.copy(article = port.article.copy(latitude = 0.0, longitude = 0.0))))).single().mapLink)
    }

    @Test
    fun `a place without a pin may stand where the user stood, so only its name is in the link`() {
        val here = YourPlace(port.article.copy(id = -4, title = "Blue door", latitude = stood.latitude, longitude = stood.longitude), isTappedPoint = true)
        val link = postcardsOf(listOf(photo(1, here))).single().mapLink!!
        assertTrue("Blue" in link)
        assertFalse("43.111" in link)
    }

    @Test
    fun `the frame has the shape of the photo`() {
        assertEquals(PhotoFrame(1000, 750, 0, 0, 1000, 750), PhotoFrame.of(1000, 4000, 3000))
        assertEquals(PhotoFrame(1000, 1333, 0, 0, 1000, 1333), PhotoFrame.of(1000, 3000, 4000))
        assertEquals(PhotoFrame(1000, 1000, 0, 0, 1000, 1000), PhotoFrame.of(1000, 40, 40))
    }

    @Test
    fun `a panorama and a very tall picture are whole, with white around them`() {
        assertEquals(PhotoFrame(1000, 500, 0, 125, 1000, 250), PhotoFrame.of(1000, 8000, 2000))
        assertEquals(PhotoFrame(1000, 1800, 275, 0, 450, 1800), PhotoFrame.of(1000, 1000, 4000))
    }

    @Test
    fun `nothing about a place with only a name shows a position, because the user may stand there`() {
        val street = placeWithOnlyName("Calle Mayor", stood.latitude, stood.longitude, "San Sebastián")
        // Its sight can be missing, for example after a walk that was saved.
        for (place in listOf(YourPlace(street.article, street.sight, isTappedPoint = true), YourPlace(street.article, isTappedPoint = true))) {
            assertTrue(place.isOnlyName)
            assertNull(spotOf(place))
            assertNull(readLinkOf(place))
            assertFalse("43.1" in mapLinkOf(place)!!)
        }
        assertEquals(Spot(43.3234, -1.9877), spotOf(port))
        assertEquals("https://x/1", readLinkOf(port))
        assertNull(spotOf(YourPlace(port.article.copy(latitude = 0.0, longitude = 0.0))))
    }
}
