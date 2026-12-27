package app.wikaiwalk.core.photo

import app.wikaiwalk.core.places.YourPlace
import app.wikaiwalk.core.storage.MemoryTextStore
import app.wikaiwalk.core.wiki.Article
import kotlin.test.Test
import kotlin.test.assertEquals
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
        photos.remove(first.id)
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
    fun `the same place in another language is one album`() {
        photos.add(listOf(photo(1)), place(1, "Hill", wikidataId = "Q1"))
        photos.add(listOf(photo(2)), place(9, "Hügel", "de", "Q1"))
        assertEquals(2, photos.all.value.albums().single().photos.size)
    }

    @Test
    fun `a broken file is kept, and the list starts empty`() {
        store.write(Photos.FILE, "{broken")
        assertEquals(emptyList(), Photos(store).all.value)
        assertEquals("{broken", store.read(Photos.BROKEN_FILE))
    }
}
