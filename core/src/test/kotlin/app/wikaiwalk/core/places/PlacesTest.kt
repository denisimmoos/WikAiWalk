package app.wikaiwalk.core.places

import app.wikaiwalk.core.settings.Settings
import app.wikaiwalk.core.sights.Sight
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

    private fun sight(id: Long, name: String, latitude: Double, hours: String? = null, wikidata: String? = null, wikipedia: String? = null) =
        Sight(id, name, latitude, 0.0, "church", hours, null, wikidata, wikipedia, listOf("$name."), "https://osm/$id", 0)

    @Test
    fun `a sight that has an article is added to it, and the others appear once`() {
        val articles = listOf(
            article(1, 0.001).copy(title = "St. Martin (Rheintal)"),
            article(2, 0.002).copy(title = "Museum of Art", wikidataId = "Q2"),
            article(3, 0.003).copy(title = "Old Bridge"),
        )
        val sights = listOf(
            sight(10, "St Martin", 0.0011),
            sight(11, "St. Martin", 0.0012, hours = "24/7"),
            sight(12, "Kunstmuseum", 0.0025, hours = "Mo-Fr 09:00-17:00", wikidata = "Q2"),
            sight(13, "Alte Brücke", 0.0031, wikipedia = "en:Old Bridge"),
            sight(14, "Museum of Art", 0.0021, wikidata = "Q9"), // another one with the same name
            sight(15, "Old Bridge", 0.009), // too far away to be the same
            sight(16, "Small statue", 0.004),
            sight(17, "Small Statue", 0.0041, hours = "Mo off"),
        )
        val places = nearestFirst(articles, 0.0, 0.0, sights)
        assertEquals(listOf(1L, 2, -14, 3, -17, -15), places.map { it.article.id })
        assertEquals(listOf("24/7", "Mo-Fr 09:00-17:00", null, null, "Mo off", null), places.map { it.sight?.openingHours })
        assertEquals(listOf("Small Statue."), places[4].article.facts)
    }

    @Test
    fun `without articles there are still sights`() {
        assertEquals(listOf(-1L), nearestFirst(emptyList(), 0.0, 0.0, listOf(sight(1, "Statue", 0.001))).map { it.article.id })
    }
}
