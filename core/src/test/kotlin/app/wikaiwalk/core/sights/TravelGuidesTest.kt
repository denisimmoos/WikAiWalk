package app.wikaiwalk.core.sights

import app.wikaiwalk.core.WallClock
import app.wikaiwalk.core.ai.StoryPrompt
import app.wikaiwalk.core.settings.Profile
import app.wikaiwalk.core.settings.Settings
import app.wikaiwalk.core.storage.MemoryTextStore
import app.wikaiwalk.core.wiki.Article
import app.wikaiwalk.core.wiki.ArticleTexts
import app.wikaiwalk.core.wiki.FakeHttpClient
import app.wikaiwalk.core.wiki.HttpAnswer
import app.wikaiwalk.core.wiki.WikipediaClient
import app.wikaiwalk.core.wiki.isRegion
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest

/** With two real answers of Wikivoyage, of 2 January 2027. */
class TravelGuidesTest {
    private val store = MemoryTextStore()
    private val http = FakeHttpClient().apply { otherwise = ::wikivoyage }
    private var language = "en"
    private var now = 1_000L
    private val zurich = 47.3717 to 8.5423

    private fun real(name: String) = HttpAnswer(200, javaClass.getResource("/wikivoyage/$name.json")!!.readText())
    private val nothing = HttpAnswer(200, """{"batchcomplete":true,"query":{"pages":[{"ns":0,"title":"X","missing":true}]}}""")

    private fun wikivoyage(url: String) = when {
        !url.startsWith("https://en.wikivoyage.org/") -> nothing
        "geosearch" in url -> real("nearby-zurich-en")
        "titles=Switzerland" in url -> real("switzerland-en")
        else -> nothing
    }

    private fun finder() = TravelGuideFinder(WikipediaClient(http), store, WallClock { now }, EmptyCoroutineContext) { Settings(language = language) }

    @Test
    fun `it finds the town and not its region, and the country`() = runTest {
        val guides = finder().of("CH", zurich)
        assertEquals(listOf("Zurich", "Switzerland"), guides.all.map { it.title })
        assertEquals("voyage:en:40481", guides.town?.key)
        assertTrue(guides.all.all { it.isVoyage && it.isBroad && it.isOffMap && "wikivoyage.org" in it.url })
        // Chosen from the list of all countries.
        assertEquals(listOf("Switzerland"), finder().of("CH", null).all.map { it.title })
    }

    @Test
    fun `the language of the profile comes first, then those of the country, then English`() = runTest {
        language = "sv"
        finder().of("CH", zurich)
        assertEquals(listOf("sv", "de", "fr", "it", "en"), http.requests.filter { "geosearch" in it }.map { it.substringAfter("//").substringBefore('.') })
        assertTrue(http.requests.any { it.startsWith("https://sv.") && "titles=Schweiz" in it })
        http.requests.clear()
        // There is no Wikivoyage in Basque.
        language = "eu"
        finder().of("PL", null)
        assertEquals(listOf("pl", "en"), http.requests.map { it.substringAfter("//").substringBefore('.') })
    }

    @Test
    fun `what was found is kept for a week, and longer without internet`() = runTest {
        val found = finder().of("CH", zurich)
        val asked = http.requests.size
        assertEquals(found, finder().of("CH", 47.3721 to 8.5419))
        assertEquals(asked, http.requests.size)
        now += 8 * 24 * 60 * 60 * 1000L
        http.otherwise = { null }
        assertEquals(found, finder().of("CH", zurich))
        assertEquals(TravelGuides(), finder().of("FR", null))
        http.otherwise = ::wikivoyage
        finder().of("CH", zurich)
        assertTrue(http.requests.size > asked + 2)
    }

    @Test
    fun `regions are told from towns`() {
        for ((title, description) in listOf("Zurich (region)" to null, "Hegau" to "Landschaft in Süddeutschland", "Thurgau" to "canton of Switzerland", "Aargau" to "Kanton in der Schweiz")) assertTrue(isRegion(title, description), title)
        for ((title, description) in listOf(
            "Zurich" to "most populous city in Switzerland and capital of the canton of Zurich", "Aarau" to "Hauptort des Kantons Aargau", "Singapore" to "city-state in Southeast Asia", "Stein am Rhein" to null,
            "Bregenz" to "capital of the state of Vorarlberg, Austria", "Mainz" to "Landeshauptstadt von Rheinland-Pfalz",
        )) assertFalse(isRegion(title, description), title)
    }

    @Test
    fun `the AI gets the history and the sights, and not how to get there`() = runTest {
        val extract = "Stein is a small town.\n\n\n== Hintergrund ==\nAn abbey came in 1007.\n\n\n== Anreise ==\nBy train.\n=== Auto ===\nBy car.\n\n\n== Sehenswürdigkeiten ==\nThe 2​ town hall ​47.4580555555568.5480555555556 has a tower.\n\n\n== Unterkunft ==\nA hotel."
        http.otherwise = { HttpAnswer(200, """{"query":{"pages":[{"pageid":7,"extract":${kotlinx.serialization.json.JsonPrimitive(extract)}}]}}""") }
        val article = Article(7, "de", "Stein am Rhein", 47.66, 8.86, "https://de.wikivoyage.org/wiki/Stein", 3, isVoyage = true)
        val text = ArticleTexts(WikipediaClient(http), store) { Settings(language = "en") }.of(article)
        assertTrue(http.requests.single().startsWith("https://de.wikivoyage.org/"))
        for (wanted in listOf("small town", "1007", "town hall", "has a tower")) assertTrue(wanted in text, wanted)
        for (unwanted in listOf("By train", "By car", "hotel", "47.45")) assertFalse(unwanted in text, unwanted)
        val prompt = StoryPrompt.of(article, listOf(text), Profile(1, "Surfer", "Talk like a surfer dude"), "en", 60)
        assertTrue("surfer dude" in prompt.rules && "travel guide" in prompt.rules && "something that can be seen here" !in prompt.rules)
        assertFalse("travel guide" in StoryPrompt.of(article.copy(isVoyage = false), listOf(text), Profile(1, "A", ""), "en", 60).rules)
    }
}
