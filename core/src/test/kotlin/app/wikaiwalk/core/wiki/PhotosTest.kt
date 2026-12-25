package app.wikaiwalk.core.wiki

import app.wikaiwalk.core.settings.Settings
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PhotosTest {
    private suspend fun saved(name: String) =
        WikipediaClient(FakeHttpClient(FakeHttpClient.saved(name))).nearby(Settings(), name.takeLast(2), 0.0, 0.0).articles

    @Test
    fun `maps, coats of arms and logos are no photos`() {
        for (name in listOf("Wappen_Hallstatt.jpg", "Coat of arms of X.jpg", "Map_of_Florence_1835.jpg", "Lagekarte Altstadt.jpg", "Flag.svg", "Bezirk_GM.png", "X logo.jpg")) {
            assertFalse(isPhoto(name), name)
        }
        for (name in listOf("Il_Duomo_di_Firenze.jpg", "Santa Maria.JPG", "Mapuche museum.jpeg", "Charms Tower.jpg")) {
            assertTrue(isPhoto(name), name)
        }
    }

    @Test
    fun `real places get a small photo, and a region with a map gets none`() = runTest {
        val florence = saved("florence-en").associateBy { it.title }
        assertEquals(null, florence.getValue("Province of Florence").thumbnailUrl())
        val cathedral = florence.getValue("Florence Cathedral").thumbnailUrl()!!
        assertTrue("/250px-Cattedrale" in cathedral, cathedral)
        assertEquals(null, saved("hallstatt-de").first { it.title == "Hallstatt" }.thumbnailUrl())
        val all = (florence.values + saved("san-sebastian-en")).mapNotNull { it.thumbnailUrl() }
        assertTrue(all.size >= 60, "${all.size}")
        assertTrue(all.none { '?' in it })
    }

    @Test
    fun `an image that is small already keeps its address`() {
        val article = Article(1, "en", "X", 0.0, 0.0, "https://x", 1, imageUrl = "https://u/commons/a/ab/Small.JPG?utm_source=en")
        assertEquals("https://u/commons/a/ab/Small.JPG", article.thumbnailUrl())
        assertEquals(null, article.copy(imageUrl = null).thumbnailUrl())
    }
}
