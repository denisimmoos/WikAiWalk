package app.wikaiwalk.core.photo

import app.wikaiwalk.core.places.YourPlace
import app.wikaiwalk.core.storage.MemoryTextStore
import app.wikaiwalk.core.weather.Weather
import app.wikaiwalk.core.wiki.Article
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull

class PhotosTest {
    private val store = MemoryTextStore()
    private val photos = Photos(store)
    private val hill = place(1, "Hill")
    private val beach = place(2, "Beach")

    private fun place(id: Long, title: String, language: String = "en", wikidataId: String? = null) =
        YourPlace(Article(id, language, title, 1.0, 2.0, "https://x/$id", 1, wikidataId = wikidataId), starredAtMillis = 5, heardAtMillis = 6)

    private fun photo(number: Int) = NewPhoto("content://photo/$number", number * 1000L, isOwn = true)

    @Test
    fun `photos are sorted by place, the newest first, and those without a place come last`() {
        photos.add(listOf(photo(1)), hill)
        photos.add(listOf(photo(2), photo(3)), beach)
        photos.add(listOf(photo(4)), null)
        val albums = photos.all.value.albums()
        assertEquals(listOf("Beach", "Hill", null), albums.map { it.place?.article?.title })
        assertEquals(listOf(3000L, 2000L), albums.first().photos.map { it.takenAtMillis })
        assertNull(albums.first().place!!.starredAtMillis, "a star belongs to another list")
    }

    @Test
    fun `everything survives a restart, and a new photo never gets an old number`() {
        val first = photos.add(listOf(photo(1)), null).single()
        photos.move(first.id, hill)
        val second = photos.add(listOf(photo(2)), beach).single()
        photos.remove(setOf(first.id))
        val later = Photos(store)
        assertEquals(listOf(second), later.all.value)
        assertEquals(second.id + 1, later.add(listOf(photo(3)), null).single().id)
    }

    @Test
    fun `a photo that is added twice is one photo, and keeps its place`() {
        photos.add(listOf(photo(1)), hill)
        val again = photos.add(listOf(photo(1), photo(1)), null).single()
        assertEquals("Hill", again.place?.article?.title)
        photos.add(listOf(photo(1)), beach)
        assertEquals("Beach", photos.all.value.single().place?.article?.title)
    }

    @Test
    fun `a photo without a date is kept as one, so that no postcard shows a wrong day`() {
        photos.add(listOf(photo(1).copy(isUndated = true), photo(2)), hill)
        assertEquals(listOf(photo(1).address), Photos(store).all.value.filter { it.isUndated }.map { it.address })
    }

    @Test
    fun `the user can give a photo another date, and it moves to its new place in the list`() {
        val old = photos.add(listOf(photo(1).copy(isUndated = true), photo(2)), hill).first()
        photos.giveDate(old.id, 5_000)
        photos.giveDate(old.id, 4_000)
        val moved = Photos(store).all.value.first()
        assertEquals(listOf(old.id, 4_000L, 1_000L), listOf(moved.id, moved.takenAtMillis, moved.firstMillis))
        assertFalse(moved.isUndated)
        // Choosing the same photo once more changes nothing.
        assertEquals(4_000L, photos.add(listOf(photo(1).copy(takenAtMillis = 9_000)), null).single().takenAtMillis)
    }

    @Test
    fun `a photo whose place or weather the app has noted keeps its date, and one with another date gets no weather`() {
        val weather = Weather(800, 12.0)
        val (seen, other) = photos.add(listOf(photo(1).copy(takenAt = Spot(43.3, -1.9)), photo(2)), null)
        photos.giveDate(seen.id, 9_000)
        photos.giveDate(other.id, 500)
        photos.giveWeather(other.address, weather)
        assertEquals(listOf(1_000L, 500L), photos.all.value.map { it.takenAtMillis })
        assertNull(photos.all.value.last().weather)
    }

    @Test
    fun `a photo without a date gets one when it is added again and its file has one now`() {
        photos.add(listOf(photo(3).copy(isUndated = true)), null)
        val again = photos.add(listOf(photo(3).copy(takenAtMillis = 1_500)), null).single()
        assertEquals(1_500L to false, again.takenAtMillis to again.isUndated)
    }

    @Test
    fun `where a photo was taken is kept, also when the phone tells it only the second time`() {
        photos.add(listOf(photo(1)), null)
        photos.add(listOf(photo(1).copy(spot = Spot(43.3, -1.9))), null)
        photos.add(listOf(photo(1)), hill)
        assertEquals(Spot(43.3, -1.9), Photos(store).all.value.single().spot)
    }

    @Test
    fun `zeros and impossible numbers are no position`() {
        assertNull(Spot.of(0.0, 0.0))
        assertNull(Spot.of(Double.NaN, 1.0))
        assertNull(Spot.of(91.0, 1.0))
        assertEquals(Spot(0.0, 9.0), Spot.of(0.0, 9.0))
    }

    @Test
    fun `the same place in another language is one album`() {
        photos.add(listOf(photo(1)), place(1, "Hill", wikidataId = "Q1"))
        photos.add(listOf(photo(2)), place(9, "Hügel", "de", "Q1"))
        assertEquals(2, photos.all.value.albums().single().photos.size)
    }

    @Test
    fun `objects stand together at the top, with and without a name`() {
        val (jug, statue, church) = photos.add(listOf(photo(1), photo(2), photo(3)), null).sortedBy { it.id }
        photos.move(statue.id, hill)
        photos.move(church.id, hill)
        photos.name(jug.id, Thing())
        photos.name(statue.id, Thing("Statue", "Sculpture"))
        val all = Photos(store).all.value
        assertEquals(listOf(true to 2, false to 1), all.albums().map { it.isOfObjects to it.photos.size })
        // It still says where the photo belongs, but it isn't a photo of this place.
        val named = all.first { it.id == statue.id }
        assertEquals("Hill" to false, named.place?.article?.title to named.isOf(hill))
        assertEquals(false, all.first { it.id == jug.id }.isOpen)
        // The user finds out that it is a place.
        photos.move(statue.id, beach)
        assertNull(photos.all.value.first { it.id == statue.id }.thing)
    }

    @Test
    fun `the user can name what nobody knows, and find it out later`() {
        val (jug, new, statue, church) = photos.add(listOf(photo(1), photo(2), photo(3), photo(4)), null).sortedBy { it.id }
        photos.name(jug.id, Thing(about = "Something red"))
        photos.name(statue.id, Thing("Statue", article = objectWithoutArticle("Statue", "Sculpture", "", "", "en", null)))
        photos.move(church.id, hill)
        fun now(id: Long) = Photos(store).all.value.first { it.id == id }
        for (photo in listOf(jug, new, statue, church)) photos.nameByHand(photo.id, " Our jug ")
        photos.nameByHand(jug.id, "  ")
        assertEquals(Thing("Our jug", about = "Something red"), now(jug.id).thing)
        assertEquals("Our jug" to true, now(new.id).let { it.thing?.name to it.isUnknown })
        // These have their name from somebody who knows them.
        assertEquals("Statue" to false, now(statue.id).let { it.thing?.name to it.isUnknown })
        assertEquals(null to false, now(church.id).let { it.thing to it.isUnknown })
    }

    @Test
    fun `a broken file is kept, and the list starts empty`() {
        store.write(Photos.FILE, "{broken")
        assertEquals(emptyList(), Photos(store).all.value)
        assertEquals("{broken", store.read(Photos.BROKEN_FILE))
    }
}
