package app.wikaiwalk.core.map

import app.wikaiwalk.core.storage.MemoryTextStore
import app.wikaiwalk.core.wiki.Article
import kotlin.test.Test
import kotlin.test.assertEquals

class HeardPlacesTest {
    @Test
    fun `heard places survive a restart`() {
        val store = MemoryTextStore()
        val article = Article(1, "en", "Kursaal", 0.0, 0.0, "https://x/1", 1)
        val heard = HeardPlaces(store)
        assertEquals(emptySet(), heard.keys.value)
        repeat(2) { heard.add(article) }
        heard.add(article.copy(language = "de"))
        assertEquals(setOf("en:1", "de:1"), HeardPlaces(store).keys.value)
    }
}
