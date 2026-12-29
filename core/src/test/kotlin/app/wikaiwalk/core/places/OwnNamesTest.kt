package app.wikaiwalk.core.places

import app.wikaiwalk.core.photo.Photo
import app.wikaiwalk.core.photo.postcardsOf
import app.wikaiwalk.core.storage.MemoryTextStore
import app.wikaiwalk.core.wiki.Article
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class OwnNamesTest {
    private val store = MemoryTextStore()
    private val names = OwnNames(store)
    private val hall = Article(9, "es", "Sala Vieja", 43.3172, -1.9821, "https://x/9", 1, wikidataId = "Q9")
    private val mill = Article(7, "en", "Old mill", 43.3, -1.9, "https://x/7", 1)

    @Test
    fun `a name stays after a restart, counts in every language and can change again`() {
        names.give(hall, "  Muelle 12 ")
        names.give(mill, "Mill")
        names.give(hall, " ")
        val again = OwnNames(store)
        assertEquals("Muelle 12", again.names.value.of(hall))
        assertEquals("Muelle 12", again.names.value.of(hall.copy(id = 77, language = "en", title = "Old hall")))
        assertEquals("Old mill", again.names.value.of(mill.copy(id = 8)))
        // The old name again is an answer too.
        again.give(hall, "Sala Vieja")
        assertEquals("Sala Vieja", again.names.value.given(hall))
        assertNull(again.names.value.given(mill.copy(id = 8)))
        assertEquals(2, again.names.value.all.size)
    }

    @Test
    fun `a postcard has the name, and its link still finds the place`() {
        names.give(hall, "Muelle 12")
        val card = postcardsOf(listOf(Photo(1, "a", 1, YourPlace(hall))), names.names.value).single()
        assertEquals("Muelle 12", card.title)
        assertTrue("43.31720" in card.mapLink!!, card.mapLink)
    }

    @Test
    fun `a backup adds what is missing or replaces all`() {
        names.give(hall, "Muelle 12")
        val new = listOf(OwnName("en:77", "Q9", "Circo"), OwnName("en:7", null, "Mill"))
        names.takeOver(new, replacesAll = false)
        assertEquals(listOf("Muelle 12", "Mill"), listOf(hall, mill).map(names.names.value::of))
        names.takeOver(new, replacesAll = true)
        assertEquals("Circo", names.names.value.of(hall))
    }
}
