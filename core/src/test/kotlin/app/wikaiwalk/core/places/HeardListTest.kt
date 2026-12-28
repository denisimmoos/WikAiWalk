package app.wikaiwalk.core.places

import app.wikaiwalk.core.map.HeardPlaces
import app.wikaiwalk.core.photo.NewPhoto
import app.wikaiwalk.core.photo.Photos
import app.wikaiwalk.core.storage.MemoryTextStore
import app.wikaiwalk.core.wiki.Article
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class HeardListTest {
    private val store = MemoryTextStore()
    private var now = 1_000L
    private val yours = YourPlaces(store) { now++ }
    private val pins = HeardPlaces(store)
    private val list = HeardList(yours, pins)

    private fun article(id: Long, language: String = "en", wikidataId: String? = null) =
        Article(id, language, "Place $id", 1.0, 2.0, "https://x/$id", 1, wikidataId = wikidataId)

    private fun hear(article: Article) {
        pins.add(article)
        yours.onHeard(article)
    }

    /** As the app sees it after a restart. */
    private fun heard() = YourPlaces(store) { 0 }.places.value.heard().map { it.article.key }
    private fun starred() = YourPlaces(store) { 0 }.places.value.starred().map { it.article.key }
    private fun heardPins() = HeardPlaces(store).keys.value

    @Test
    fun `a removed place leaves the list and the map, and undo brings it back to where it was`() {
        for (id in 1L..3L) hear(article(id))
        val before = yours.places.value.heard()
        val removed = list.remove(setOf("en:2"))
        assertEquals(listOf("en:3", "en:1"), heard())
        assertEquals(setOf("en:1", "en:3"), heardPins())
        list.putBack(removed)
        assertEquals(before, YourPlaces(store) { 0 }.places.value.heard())
        assertEquals(setOf("en:1", "en:2", "en:3"), heardPins())
    }

    @Test
    fun `several places go together and come back together`() {
        for (id in 1L..4L) hear(article(id))
        val removed = list.remove(setOf("en:1", "en:3", "en:99"))
        assertEquals(2, removed.places.size)
        assertEquals(listOf("en:4", "en:2"), heard())
        list.putBack(removed)
        assertEquals(listOf("en:4", "en:3", "en:2", "en:1"), heard())
    }

    @Test
    fun `the star stays`() {
        hear(article(1))
        yours.star(YourPlace(article(1)), true)
        val removed = list.remove(setOf("en:1"))
        assertEquals(emptyList<String>() to listOf("en:1"), heard() to starred())
        list.putBack(removed)
        assertEquals(listOf("en:1") to listOf("en:1"), heard() to starred())
    }

    @Test
    fun `undo respects what has happened since`() {
        for (id in 1L..2L) hear(article(id))
        yours.star(YourPlace(article(1)), true)
        val removed = list.remove(setOf("en:1", "en:2"))
        yours.star(YourPlace(article(1)), false)
        hear(article(2))
        val heardAgain = yours.places.value.single().heardAtMillis
        list.putBack(removed)
        assertEquals(emptyList<String>(), starred())
        assertEquals(listOf("en:2", "en:1"), heard())
        assertEquals(heardAgain, yours.places.value.heard().first().heardAtMillis)
    }

    @Test
    fun `a place that is heard again is in the list again`() {
        hear(article(1))
        list.remove(setOf("en:1"))
        hear(article(1))
        assertEquals(listOf("en:1") to setOf("en:1"), heard() to heardPins())
    }

    @Test
    fun `an empty list means that no pin looks heard, also for places heard long ago`() {
        for (id in 1L..YourPlaces.MAX_HEARD + 5L) hear(article(id))
        val pinsBefore = heardPins()
        val removed = list.remove(yours.places.value.map { it.article.key }.toSet())
        assertTrue(heard().isEmpty() && heardPins().isEmpty())
        list.putBack(removed)
        assertEquals(YourPlaces.MAX_HEARD, heard().size)
        assertEquals(pinsBefore, heardPins())
    }

    @Test
    fun `a place heard in two languages leaves the map in both`() {
        hear(article(1, "en", "Q5"))
        hear(article(77, "de", "Q5"))
        hear(article(2))
        val removed = list.remove(setOf("de:77"))
        assertEquals(setOf("en:2"), heardPins())
        list.putBack(removed)
        assertEquals(setOf("en:1", "de:77", "en:2"), heardPins())
    }

    @Test
    fun `removing nothing changes nothing`() {
        pins.add(article(8))
        yours.star(YourPlace(article(1)), true)
        assertTrue(list.remove(setOf("en:1")).places.isEmpty())
        assertEquals(listOf("en:1") to setOf("en:8"), starred() to heardPins())
    }

    @Test
    fun `the photos of a removed place stay with it`() {
        for (id in 1L..2L) hear(article(id))
        Photos(store).add(listOf(NewPhoto("content://photo/1", 5, isOwn = true)), yours.places.value.first())
        val before = Photos(store).all.value
        list.remove(setOf("en:1"))
        assertEquals(before, Photos(store).all.value)
        list.remove(setOf("en:2"))
        assertEquals(before, Photos(store).all.value)
        assertEquals("Place 1", before.single().place?.article?.title)
    }
}
