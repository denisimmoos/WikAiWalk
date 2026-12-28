package app.wikaiwalk.core.places

import app.wikaiwalk.core.WallClock
import app.wikaiwalk.core.sights.Sight
import app.wikaiwalk.core.map.HeardPlaces
import app.wikaiwalk.core.storage.MemoryTextStore
import app.wikaiwalk.core.wiki.Article
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class YourPlacesTest {
    private val store = MemoryTextStore()
    private var now = 1_000L
    private val yours = YourPlaces(store) { now++ }
    private fun article(id: Long, language: String = "en", wikidataId: String? = null, facts: List<String>? = null) =
        Article(id, language, "Place $id", 1.0, 2.0, "https://x/$id", 1, wikidataId = wikidataId, facts = facts)

    private fun YourPlaces.titles() = places.value.let { all -> all.starred().map { it.article.id } to all.heard().map { it.article.id } }

    @Test
    fun `stars and heard places survive a restart, the newest first`() {
        for (id in 1L..3L) yours.star(YourPlace(article(id)), true)
        yours.onHeard(article(2))
        yours.onHeard(article(9))
        yours.onHeard(article(2))
        val again = YourPlaces(store) { now }
        assertEquals(listOf(3L, 2L, 1L) to listOf(2L, 9L), again.titles())
        assertEquals(yours.places.value, again.places.value)
    }

    @Test
    fun `the story of an object is not a heard place`() {
        yours.onHeard(article(1).copy(isObject = true))
        HeardPlaces(store).add(article(1).copy(isObject = true))
        assertTrue(yours.places.value.isEmpty() && HeardPlaces(store).keys.value.isEmpty())
    }

    @Test
    fun `without its star a place is only kept when it was heard`() {
        yours.star(YourPlace(article(1)), true)
        yours.star(YourPlace(article(2)), true)
        yours.onHeard(article(2))
        for (id in 1L..2L) yours.star(YourPlace(article(id)), false)
        assertEquals(emptyList<Long>() to listOf(2L), yours.titles())
        assertEquals(1, yours.places.value.size)
    }

    @Test
    fun `the same place in another language keeps its star`() {
        yours.star(YourPlace(article(1, "en", "Q5")), true)
        yours.onHeard(article(77, "de", "Q5"))
        assertEquals(1, yours.places.value.size)
        assertEquals("de:77", yours.places.value.single().article.key)
        assertEquals(true, yours.places.value.single().isStarred)
        // Two places that Wikidata doesn't know are two places.
        yours.star(YourPlace(article(3)), true)
        yours.star(YourPlace(article(4)), true)
        assertEquals(3, yours.places.value.size)
    }

    @Test
    fun `a heard place without an article keeps what its card knew`() {
        val cafe = article(5, facts = listOf("A café."))
        val sight = Sight(5, "Place 5", 1.0, 2.0, url = "https://x/5", seenAtMillis = 0)
        yours.onOpened(Place(cafe, 0.0, sight = sight), isTappedPoint = true)
        yours.onHeard(cafe)
        assertEquals(YourPlace(cafe, sight, true, heardAtMillis = 1_000L), yours.places.value.single())
        yours.onHeard(article(6))
        assertEquals(null, yours.places.value.last().sight)
        // The story goes on after a pause, while the user looks at another place.
        yours.onOpened(Place(article(7), 0.0), isTappedPoint = false)
        yours.onHeard(cafe)
        assertEquals(sight to true, yours.places.value.last().let { it.sight to it.isTappedPoint })
    }

    @Test
    fun `only old heard places are dropped, never a star`() {
        yours.star(YourPlace(article(0)), true)
        for (id in 1L..YourPlaces.MAX_HEARD + 5L) yours.onHeard(article(id))
        assertEquals(YourPlaces.MAX_HEARD + 1, yours.places.value.size)
        assertEquals(listOf(0L), yours.titles().first)
        assertEquals(6L, yours.titles().second.last())
    }

    @Test
    fun `a broken file is kept, and the app starts without places`() {
        store.write(YourPlaces.FILE, "[{broken")
        assertEquals(emptyList(), YourPlaces(store) { 0 }.places.value)
        assertEquals("[{broken", store.read(YourPlaces.BROKEN_FILE))
        assertEquals(emptyList(), YourPlaces(MemoryTextStore()) { 0 }.places.value)
    }
}
