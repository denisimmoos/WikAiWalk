package app.wikaiwalk.core.ranking

import app.wikaiwalk.core.settings.Settings
import app.wikaiwalk.core.wiki.Article
import app.wikaiwalk.core.wiki.FakeHttpClient
import app.wikaiwalk.core.wiki.WikipediaClient
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class RankingTest {
    private val none = Weights(0, 0, 0, 0)

    private fun article(id: Long = 1, visits: Long? = 300, bytes: Int = 5000, latitude: Double = 0.0) =
        Article(id, "en", "A$id", latitude, 0.0, visits, bytes, "https://x/$id", 1)

    private fun saved(name: String): List<Article> = runBlocking {
        WikipediaClient(FakeHttpClient(FakeHttpClient.saved(name))).nearby(Settings(), "en", 0.0, 0.0).articles
    }

    @Test
    fun `each weight alone gives its own part`() {
        fun total(article: Article, distance: Double, weights: Weights, fit: Double? = null) =
            score(article, distance, weights, fit).total
        assertEquals(0, total(article(visits = 10), 0.0, none.copy(visits = 5)))
        assertEquals(33, total(article(visits = 100), 0.0, none.copy(visits = 5)))
        assertEquals(67, total(article(visits = 1000), 0.0, none.copy(visits = 5)))
        assertEquals(100, total(article(visits = 5_000_000), 0.0, none.copy(visits = 5)))
        assertEquals(75, total(article(), 250.0, none.copy(closeness = 2)))
        assertEquals(0, total(article(), 3000.0, none.copy(closeness = 2)))
        assertEquals(0, total(article(bytes = 0), 0.0, none.copy(detail = 1)))
        assertEquals(100, total(article(bytes = 90_000), 0.0, none.copy(detail = 1)))
        assertEquals(80, total(article(), 0.0, none.copy(profileFit = 3), fit = 0.8))
    }

    @Test
    fun `the weights are mixed`() {
        // 5 x 1/3 for the visits, 3 x 1 for the profile, 2 x 1/2 for the distance, 1 x 0 for the length, out of 11.
        assertEquals(52, score(article(visits = 100, bytes = 1000), 500.0, Weights(), profileFit = 1.0).total)
    }

    @Test
    fun `all weights at zero make every spot neutral`() {
        assertEquals(50, score(article(), 0.0, none).total)
    }

    @Test
    fun `unknown visits neither help nor hurt`() {
        val weights = Weights()
        val unknown = score(article(visits = null), 100.0, weights).total
        assertTrue(score(article(visits = 0), 100.0, weights).total < unknown)
        assertTrue(score(article(visits = 100_000), 100.0, weights).total > unknown)
        assertEquals(50, score(article(visits = null), 100.0, none.copy(visits = 5)).total)
    }

    @Test
    fun `equal scores are sorted by distance and then by id`() {
        val north = article(id = 3, latitude = 0.001)
        val south = article(id = 2, latitude = -0.001)
        val far = article(id = 1, latitude = 0.002)
        val weights = Weights(closeness = 0)
        assertEquals(listOf(2L, 3L, 1L), rank(listOf(far, north, south), 0.0, 0.0, weights).map { it.article.id })
        assertEquals(listOf(2L, 3L, 1L), rank(listOf(south, north, far), 0.0, 0.0, weights).map { it.article.id })
    }

    @Test
    fun `events at the point of their town are left out`() {
        val titles = rank(saved("san-sebastian-en"), 43.3209, -1.9845, Weights()).map { it.article.title }
        assertTrue("San Sebastián" in titles)
        assertFalse(titles.any { "UCI" in it || it == "Donostialdea" })
        assertEquals(18, titles.size)
    }

    @Test
    fun `in front of a real sight its article reaches the start value`() {
        for ((file, title) in listOf(
            "san-sebastian-en" to "Kursaal Congress Centre and Auditorium",
            "san-sebastian-en" to "Beach of La Concha",
            "giverny-en" to "Fondation Monet in Giverny",
            "hallstatt-de" to "Katholische Pfarrkirche Hallstatt",
        )) {
            val articles = saved(file)
            val here = articles.single { it.title == title }
            val spot = rank(articles, here.latitude, here.longitude, Weights()).single { it.article.title == title }
            assertTrue(spot.score.total >= Settings().minimumScore, "$title: ${spot.score}")
        }
    }

    @Test
    fun `a hardly visited short article stays below the start value`() {
        val articles = saved("hallstatt-de")
        val here = articles.single { it.title == "Hallstätter Salzberg" }
        val spot = rank(articles, here.latitude, here.longitude, Weights()).single { it.article.title == here.title }
        assertTrue(spot.score.total < Settings().minimumScore, "${spot.score}")
    }
}
