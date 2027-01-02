package app.wikaiwalk.core.places

import app.wikaiwalk.core.WallClock
import app.wikaiwalk.core.ai.AiException
import app.wikaiwalk.core.ai.AiProblem
import app.wikaiwalk.core.ai.AiService
import app.wikaiwalk.core.ai.AiStories
import app.wikaiwalk.core.ai.ApiKey
import app.wikaiwalk.core.ai.FakeStoryModel
import app.wikaiwalk.core.ai.KeyCipher
import app.wikaiwalk.core.ai.KeyKeeper
import app.wikaiwalk.core.ai.MemoryKeySource
import app.wikaiwalk.core.search.KnownNames
import app.wikaiwalk.core.search.PlaceNames
import app.wikaiwalk.core.search.SearchMeter
import app.wikaiwalk.core.search.TavilyClient
import app.wikaiwalk.core.search.WebFacts
import app.wikaiwalk.core.search.WebPage
import app.wikaiwalk.core.settings.SettingsKeeper
import app.wikaiwalk.core.storage.MemoryTextStore
import app.wikaiwalk.core.usage.FakeAllowance
import app.wikaiwalk.core.wiki.Article
import app.wikaiwalk.core.wiki.FakeHttpClient
import app.wikaiwalk.core.wiki.HttpAnswer
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest

/** A made-up hall in San Sebastián that has a new name. */
class NameHelperTest {
    private val http = FakeHttpClient()
    private val store = MemoryTextStore()
    private val keys = KeyKeeper(store, KeyCipher(MemoryKeySource()))
    private val settings = SettingsKeeper(store) { "en" }
    private val model = FakeStoryModel()
    private val clock = WallClock { 1_798_200_000_000 } // 25 December 2026
    private val hall = Article(9, "es", "Sala Vieja", 43.317234, -1.982156, "https://x/9", 1, wikidataId = "Q9")
    private val names = listOf("Sala Vieja", "Muelle 12", "Circo")

    private val quick = FakeStoryModel("cheap")
    private val helper = helper(AiStories({ model }, keys, store, settings))

    private fun helper(stories: AiStories): NameHelper {
        val web = WebFacts({ TavilyClient(http, SearchMeter(store, clock), FakeAllowance(SearchMeter.LIMIT)) }, PlaceNames(http), stories, keys, store, settings, clock)
        return NameHelper(PlaceNames(http), web, stories, settings, clock) { "A hall for concerts." }
    }

    private fun addKey(service: AiService) = keys.save(service.name, null, ApiKey.of("not-a-real-key-1234")!!)

    private fun switchSearchOn() {
        addKey(AiService.Tavily)
        settings.change { copy(global = global.copy(searchesInternet = true)) }
    }

    private fun page(text: String) = HttpAnswer(200, """{"query":"x","results":[{"title":"News","url":"https://news.example/hall","content":"$text","score":0.9}]}""")

    @Test
    fun `finds the name on a page, asks only once and never sends the position`() = runTest {
        addKey(AiService.Claude)
        switchSearchOn()
        http.add(page("The hall is now called Muelle 12."))
        model.answer("""Here it is: {"name":"MUELLE 12","why":"It has a new owner.","page":1,"notes":[{"number":3,"text":"An older name"},{"number":9,"text":"Nothing"}]}""")
        val advice = NameAdvice("Muelle 12", "It has a new owner.", "https://news.example/hall", mapOf("Circo" to "An older name"))
        assertEquals(advice, helper.ask(hall, names))
        assertEquals(advice, helper.ask(hall, names))
        val prompt = model.prompts.single()
        assertTrue("2. Muelle 12" in prompt.material && "A hall for concerts." in prompt.material && "now called" in prompt.material, prompt.material)
        assertTrue("2026-12-25" in prompt.rules && "in English" in prompt.rules)
        assertTrue("Sala Vieja nuevo nombre actual" in http.bodies.single(), http.bodies.single())
        assertTrue((http.requests + http.bodies + prompt.material).none { "43.3" in it || "1.98" in it }, "the position stays on the phone")
    }

    @Test
    fun `without the search nobody else is asked`() = runTest {
        addKey(AiService.Claude)
        addKey(AiService.Tavily)
        assertFalse(helper.isSearching)
        model.answer("""{"name":"Muelle 12","page":1}""")
        assertEquals(NameAdvice("Muelle 12"), helper.ask(hall, names))
        assertTrue(http.requests.isEmpty())
    }

    @Test
    fun `after a failed search the AI still answers, and the next try searches again`() = runTest {
        addKey(AiService.Claude)
        switchSearchOn()
        http.add(HttpAnswer(500, ""))
        model.answer("""{"name":""}""")
        assertEquals(NameAdvice(null, hasSearchFailed = true), helper.ask(hall, names))
        http.add(page("The hall is now called Muelle 12."))
        model.answer("""{"name":"Muelle 12","page":1}""")
        assertEquals("https://news.example/hall", helper.ask(hall, names).page)
    }

    @Test
    fun `without a key for the AI no search is paid for, and a strange answer is a failure`() = runTest {
        switchSearchOn()
        assertEquals(AiProblem.NoKey, assertFailsWith<AiException> { helper.ask(hall, names) }.problem)
        assertTrue(http.requests.isEmpty())
        addKey(AiService.Claude)
        settings.change { copy(global = global.copy(searchesInternet = false)) }
        for (answer in listOf("I don't know.", "{\"name\": [}")) {
            model.answer(answer)
            assertEquals(AiProblem.NoAnswer, assertFailsWith<AiException> { helper.ask(hall, names) }.problem)
        }
    }

    @Test
    fun `the title is no new name, and a page without the name doesn't count`() {
        val pages = listOf(WebPage("News", "https://news.example/hall", "About another hall."))
        assertNull(NamePrompt.read("""{"name":"Sala Vieja (San Sebastián)"}""", "Sala Vieja", names, pages)?.name)
        assertNull(NamePrompt.read("""{"name":"Muelle 12","page":1}""", "Sala Vieja", names, pages)?.page)
    }

    @Test
    fun `other names begin with those of the user and of the place`() = runTest {
        http.add(
            HttpAnswer(
                200,
                """{"entities":{"Q9":{"labels":{"en":{"value":"Old Hall"},"ru":{"value":"Старый зал"},"fr":{"value":"Salle"},"it":{"value":"Salle"},"de":{"value":"Saal"}},
                "aliases":{"es":[{"value":"Circo (San Sebastián)"},{"value":"Sala Vieja"}],"ca":[{"value":"circo"}]}}}}""",
            ),
        )
        assertEquals(listOf("Circo", "Old Hall", "Salle", "Saal"), helper.others(hall).let { it.take(2).sorted() + it.drop(2) })
        assertEquals(emptyList(), helper.others(hall.copy(wikidataId = null)))
        http.add(null)
        assertEquals(emptyList(), helper.others(hall))
        // Greek names are fine for somebody who reads Greek.
        val greek = KnownNames(emptySet(), emptySet(), mapOf("Θέατρο" to setOf("el"), "Teatr" to setOf("pl")))
        assertEquals(listOf("Θέατρο", "Teatr"), otherNames("Theatre", greek, listOf("el", "en")))
    }

    @Test
    fun `each name is only once in the list`() {
        assertEquals(
            listOf(FoundName("Sala Vieja", NameSource.Wikipedia), FoundName("Muelle 12", NameSource.OpenStreetMap), FoundName("Circo", NameSource.Wikidata)),
            namesToChoose(hall, "Muelle 12", listOf("MUELLE 12", "Circo")),
        )
        assertEquals(NameSource.OpenStreetMap, namesToChoose(hall.copy(facts = emptyList()), null, emptyList()).single().source)
    }

    @Test
    fun `an answer that can't be read goes to the chosen model`() = runTest {
        addKey(AiService.Claude)
        quick.answer("It is Muelle 12, I think.")
        model.answer("""{"name":"Muelle 12"}""")
        assertEquals(NameAdvice("Muelle 12"), helper(AiStories({ model }, keys, store, settings, quickModel = { quick })).ask(hall, names))
    }
}
