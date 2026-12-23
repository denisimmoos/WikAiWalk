package app.wikaiwalk.core.places

import app.wikaiwalk.core.settings.Settings
import app.wikaiwalk.core.wiki.Article
import app.wikaiwalk.core.wiki.FakeHttpClient
import app.wikaiwalk.core.wiki.WikipediaClient
import app.wikaiwalk.core.wiki.joined
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PlacesTest {
    private fun article(id: Long, latitude: Double, isBroad: Boolean = false, type: String? = null) =
        Article(id, "en", "A$id", latitude, 0.0, "https://x/$id", 1, placeType = type, isBroad = isBroad)

    private fun saved(name: String): List<Article> = runBlocking {
        WikipediaClient(FakeHttpClient(FakeHttpClient.saved(name))).nearby(Settings(), name.takeLast(2), 0.0, 0.0).articles
    }

    private fun ids(vararg articles: Article) = nearestFirst(articles.toList(), 0.0, 0.0).map { it.article.id }

    @Test
    fun `the nearest comes first, and broad places last`() {
        assertEquals(listOf(2L, 3L, 1L), ids(article(1, 0.001, isBroad = true), article(3, 0.003), article(2, -0.002)))
        assertEquals(listOf(1L, 2L), ids(article(2, 0.001), article(1, -0.001)), "equal distances by id")
    }

    @Test
    fun `at the point of a town only sights stay`() {
        assertEquals(
            listOf(3L, 1L),
            ids(article(1, 0.001, isBroad = true), article(2, 0.001), article(3, 0.001, type = "landmark")),
        )
        assertEquals(listOf(4L, 5L), ids(article(4, 0.002), article(5, 0.002)), "a church and its fresco")
    }

    @Test
    fun `events at the point of San Sebastian are left out`() {
        val titles = nearestFirst(saved("san-sebastian-en"), 43.3209, -1.9845).map { it.article.title }
        assertFalse(titles.any { "UCI" in it })
        assertTrue(titles.indexOf("Beach of La Concha") < titles.indexOf("San Sebastián"))
    }

    @Test
    fun `in a big city only the town and its regions come after the sights`() {
        val places = nearestFirst(saved("florence-en"), 43.7731, 11.2560)
        assertEquals(50, places.size)
        assertEquals(
            setOf("Archdiocese of Florence", "Metropolitan City of Florence", "Florence", "Province of Florence", "Tuscan wine"),
            places.filter { it.article.isBroad }.map { it.article.title }.toSet(),
        )
        assertTrue(places.take(10).any { it.article.title == "Florence Cathedral" })
    }

    @Test
    fun `in a village the sights come before the village`() {
        val titles = nearestFirst(saved("hallstatt-de"), 47.5613, 13.6493).map { it.article.title }
        assertEquals("Hallstatt", titles.last())
        assertEquals(10, titles.size)
    }

    @Test
    fun `a place that two languages know appears once, in the first language`() {
        val places = nearestFirst(joined(saved("hallstatt-en"), saved("hallstatt-de")), 47.5613, 13.6493).map { it.article }
        assertEquals(places.size, places.map { it.wikidataId ?: it.key }.toSet().size)
        assertEquals("en", places.single { it.title == "Hallstatt" }.language)
        assertEquals("de", places.single { it.title == "Katholische Pfarrkirche Hallstatt" }.language)
        assertEquals("Hallstatt", places.last().title)
    }
}
