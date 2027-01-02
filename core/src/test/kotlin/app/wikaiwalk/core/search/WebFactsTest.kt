@file:OptIn(ExperimentalCoroutinesApi::class)

package app.wikaiwalk.core.search

import app.wikaiwalk.core.WallClock
import app.wikaiwalk.core.ai.AiException
import app.wikaiwalk.core.ai.AiPiece
import app.wikaiwalk.core.ai.AiProblem
import app.wikaiwalk.core.ai.AiService
import app.wikaiwalk.core.ai.AiStories
import app.wikaiwalk.core.ai.ApiKey
import app.wikaiwalk.core.ai.CostMeter
import app.wikaiwalk.core.ai.FakeStoryModel
import app.wikaiwalk.core.ai.KeyCipher
import app.wikaiwalk.core.ai.KeyKeeper
import app.wikaiwalk.core.ai.MemoryKeySource
import app.wikaiwalk.core.ai.StoryPiece
import app.wikaiwalk.core.ai.Usage
import app.wikaiwalk.core.places.Place
import app.wikaiwalk.core.settings.SettingsKeeper
import app.wikaiwalk.core.sights.Sight
import app.wikaiwalk.core.storage.MemoryTextStore
import app.wikaiwalk.core.usage.FakeAllowance
import app.wikaiwalk.core.wiki.Article
import app.wikaiwalk.core.wiki.FakeHttpClient
import app.wikaiwalk.core.wiki.HttpAnswer
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import java.time.ZoneOffset
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class WebFactsTest {
    private val http = FakeHttpClient()
    private val store = MemoryTextStore()
    private val keys = KeyKeeper(store, KeyCipher(MemoryKeySource()))
    private val settings = SettingsKeeper(store) { "en" }
    private val model = FakeStoryModel()
    private val allowance = FakeAllowance(SearchMeter.LIMIT)
    private val museum = Article(7, "de", "Museum Beispiel", 47.123456, 8.654321, "https://x/7", 1, wikidataId = "Q7")

    private var claims = """{"claims":{
        "P856":[{"mainsnak":{"datavalue":{"value":"https://www.museum.example/"}},"rank":"normal"}],
        "P131":[{"mainsnak":{"datavalue":{"value":{"id":"Q1"}}},"rank":"normal"}]}}"""
    private var searched: HttpAnswer? = pages(
        "https://museum.example/besuch" to "Di-So 10-17 Uhr", "https://de.wikipedia.org/wiki/Museum" to "Di-So 9-12 Uhr",
        "https://stadt.example/museum" to "Nachtführung am 28. Dezember",
    )

    private fun pages(vararg pages: Pair<String, String>) = HttpAnswer(
        200,
        pages.joinToString(",", """{"query":"x","results":[""", "]}") { (url, text) -> """{"title":"T","url":"$url","content":"$text","score":0.9}""" },
    )

    init {
        switchOn()
        http.placeName = { HttpAnswer(200, claims) }
        http.otherwise = { url ->
            when {
                "tavily" in url -> searched
                else -> HttpAnswer(200, """{"entities":{"Q1":{"labels":{"de":{"language":"de","value":"Beispielstadt"}}}}}""")
            }
        }
    }

    private fun TestScope.clock() = WallClock { 1_798_200_000_000 + currentTime } // 25 December 2026
    private fun TestScope.meter() = SearchMeter(store, clock()).also { it.refresh() }
    private fun TestScope.facts(
        search: WebSearch = TavilyClient(http, SearchMeter(store, clock()), allowance),
        stories: AiStories = AiStories({ model }, keys, store, settings),
    ) = WebFacts(
        { search }, PlaceNames(http), stories,
        keys, store, settings, clock(), zone = { ZoneOffset.UTC },
    )

    private fun switchOn() = settings.change { copy(global = global.copy(searchesInternet = true)) }

    private fun addKeys() {
        for (service in listOf(AiService.Tavily, AiService.Claude)) keys.save(service.name, null, ApiKey.of("not-a-real-key-1234")!!)
    }

    private val searches get() = http.requests.count { "tavily" in it }

    @Test
    fun `finds current facts, each with its page, and never on Wikipedia`() = runTest {
        addKeys()
        model.answer("HOURS [1] Tue to Sun, 10 to 17.\nINFO [2] Night tour on 28 December.\n", "INFO [9] Invented.")
        val facts = facts()
        facts.search(museum)
        val found = assertIs<FactsState.Found>(facts.states.value["de:7"])
        assertEquals(
            listOf(
                Fact(FactKind.Hours, "Tue to Sun, 10 to 17.", "https://museum.example/besuch"),
                Fact(FactKind.Info, "Night tour on 28 December.", "https://stadt.example/museum"),
            ),
            found.facts.facts,
        )
        assertEquals("Tue to Sun, 10 to 17. (museum.example, read on 2026-12-25)", facts.lines(museum).first())
        val prompt = model.prompts.single()
        assertFalse("wikipedia" in prompt.material || "9-12" in prompt.material)
        assertTrue("website=\"the place's own\">" in prompt.material.lines().first(), prompt.material)
        assertTrue("2026-12-25" in prompt.rules && "Beispielstadt" in prompt.rules && "in English" in prompt.rules)
        val bodies = http.bodies
        assertEquals(2, bodies.size)
        assertTrue("\"query\":\"Museum Beispiel Beispielstadt Öffnungszeiten Eintritt\"" in bodies[0], bodies[0])
        assertTrue(bodies.all { "\"wikipedia.org\"" in it && "\"include_domains\":[\"museum.example\"]" in it })
        assertTrue((bodies + http.requests).none { "47.1" in it || "8.6" in it }, "the position stays on the phone")
        assertEquals(2, meter().used.value)
    }

    @Test
    fun `a question is one search with place and town, also with the switch off`() = runTest {
        settings.change { copy(global = global.copy(searchesInternet = false)) }
        val facts = facts()
        assertFalse(facts.isReady)
        assertEquals(AiProblem.NoKey, facts.search(museum, "parking").failure?.problem)
        addKeys()
        assertTrue(facts.isReady)
        val found = facts.search(museum, "Museum Beispiel Parkplatz")
        assertEquals(listOf("https://museum.example/besuch", "https://stadt.example/museum"), found.pages.map { it.url })
        val body = http.bodies.single()
        assertTrue("\"query\":\"Beispielstadt Museum Beispiel Parkplatz\"" in body, body)
        assertEquals(1, meter().used.value)
        assertTrue((http.bodies + http.requests).none { "47.1" in it || "8.6" in it }, "the position stays on the phone")
        searched = null
        assertEquals(AiProblem.NoConnection, facts.search(museum, "parking").failure?.problem)
        assertTrue(model.prompts.isEmpty())
    }

    @Test
    fun `a tapped place shows its pages at once, and the summary while it is written`() = runTest {
        addKeys()
        val sight = Sight(1, "Golden Fork", 47.0, 8.0, url = "https://x", seenAtMillis = 0, address = "Example Street 5", town = "Beispielstadt")
        val place = Place(sight.toArticle(), 0.0, sight = sight)
        val seen = mutableListOf<FactsState?>()
        val facts = facts()
        fun look() = seen.add(facts.states.value[place.article.key])
        model.answer {
            look()
            for (text in listOf("SUMMARY [1", "] Italian food. It has", " a garden.", "\nHOURS [1] Daily.\n")) {
                emit(AiPiece.Text(text))
                look()
            }
            emit(AiPiece.Done(Usage(1, 1)))
        }
        facts.summarize(place)
        val all = listOf("https://museum.example/besuch", "https://stadt.example/museum")
        val own = all.take(1)
        assertEquals(
            listOf<FactsState?>(
                FactsState.Searching(all), FactsState.Searching(all), FactsState.Searching(own, "Italian food."),
                FactsState.Searching(own, "Italian food."), FactsState.Searching(own, "Italian food. It has a garden."),
            ),
            seen,
        )
        assertEquals("Italian food. It has a garden.", assertIs<FactsState.Found>(facts.states.value[place.article.key]).facts.summary)
    }

    @Test
    fun `the same place is searched once in three days, also for another profile and after a restart`() = runTest {
        addKeys()
        model.answer("HOURS [1] Tue to Sun.")
        facts().search(museum)
        settings.change { choose(2) }
        facts().search(museum)
        assertEquals(1, model.prompts.size, "facts have no tone")
        settings.change { save(chosen.copy(language = "fr")) }
        model.answer("HOURS [1] Mardi à dimanche.")
        facts().search(museum)
        assertEquals(2 to 2, searches to model.prompts.size)
        advanceTimeBy(WebFacts.KEEP_MILLIS)
        model.answer("NOTHING")
        facts().search(museum)
        assertEquals(4, searches)
    }

    @Test
    fun `showing a place never asks anybody`() = runTest {
        addKeys()
        val facts = facts()
        facts.show(museum)
        assertTrue(http.requests.isEmpty() && facts.states.value.isEmpty())
        model.answer("NICE [1] Free on Sundays.")
        facts().search(museum)
        val before = http.requests.size
        facts.show(museum)
        assertEquals("Free on Sundays.", (facts.states.value["de:7"] as FactsState.Found).facts.facts.single().text)
        settings.change { copy(global = global.copy(searchesInternet = false)) }
        facts.show(museum)
        facts.search(museum)
        assertTrue(facts.states.value.isEmpty())
        settings.change { save(chosen.copy(searchesInternet = true)) }
        facts.show(museum)
        assertEquals(1, facts.states.value.size, "the profile overrules it")
        assertEquals(before, http.requests.size)
    }

    @Test
    fun `nothing found is not made up, and without its town a place is not searched`() = runTest {
        addKeys()
        searched = pages("https://de.wikipedia.org/wiki/Museum" to "Di-So 9-12 Uhr")
        facts().search(museum)
        assertTrue(model.prompts.isEmpty(), "the AI has nothing to read")
        val facts = facts()
        facts.search(museum.copy(id = 8, wikidataId = null))
        assertTrue(facts.states.value.isEmpty())
        assertEquals(Facts(emptyList()), FactsPrompt.read("NOTHING", listOf(WebPage("", "https://x", ""))))
        assertEquals(Facts(emptyList()), FactsPrompt.read("HOURS Always open.\nHOURS [0] Open.", listOf(WebPage("", "https://x", ""))))
    }

    @Test
    fun `every failure has its reason and its service, and the next try is not blocked`() = runTest {
        val facts = facts()
        suspend fun failure(): Pair<AiProblem, AiService> {
            facts.search(museum)
            return assertIs<FactsState.Failed>(facts.states.value["de:7"]).let { it.problem to it.service }
        }
        assertEquals(AiProblem.NoKey to AiService.Tavily, failure())
        keys.save(AiService.Tavily.name, null, ApiKey.of("not-a-real-key-1234")!!)
        assertEquals(AiProblem.NoKey to AiService.Claude, failure())
        assertEquals(0, searches, "without the AI, a search would be paid for nothing")
        addKeys()
        for ((answer, problem) in listOf(
            HttpAnswer(401, """{"detail":{"error":"Unauthorized: not-a-real-key-1234"}}""") to AiProblem.Refused,
            HttpAnswer(429, "{}") to AiProblem.TooManyRequests,
            HttpAnswer(432, "{}") to AiProblem.LimitReached,
            HttpAnswer(502, "<html>") to AiProblem.ServiceDown,
            HttpAnswer(200, "<html>") to AiProblem.Unclear,
            null to AiProblem.NoConnection,
        )) {
            searched = answer
            assertEquals(problem to AiService.Tavily, failure())
            assertFalse("not-a-real-key" in facts.states.value.toString())
        }
        claims = "{}"
        assertEquals(AiProblem.NoConnection to AiService.Tavily, failure())
        claims = """{"claims":{}}"""
        searched = pages("https://museum.example/" to "Di-So")
        model.fail(AiProblem.Unpaid)
        assertEquals(AiProblem.Unpaid to AiService.Claude, failure())
        val before = searches
        model.answer("HOURS [1] Tue to Sun.")
        facts.search(museum)
        assertIs<FactsState.Found>(facts.states.value["de:7"])
        assertEquals(before, searches, "the pages were kept")
    }

    private val restaurant = Sight(
        501, "Golden Fork", 47.1, 8.6, kind = "restaurant", url = "https://x/501", seenAtMillis = 0,
        address = "Example Street 5", town = "Example Town",
    ).let { Place(it.toArticle(), 10.0, sight = it) }
    private val WebFacts.found get() = assertIs<FactsState.Found>(states.value[restaurant.article.key]).facts

    @Test
    fun `a tapped restaurant is searched once and summed up, and the summary is its story`() = runTest {
        addKeys()
        model.answer("HOURS [1] Tue to Sun.\nSUMMARY [1, 2, 9] An Italian restaurant with a garden.")
        val facts = facts()
        assertNull(facts.story(restaurant.article))
        facts.summarize(restaurant)
        assertEquals("An Italian restaurant with a garden.", facts.found.summary)
        assertEquals(listOf("https://museum.example/besuch", "https://stadt.example/museum"), facts.found.summaryUrls)
        assertTrue("\"query\":\"Golden Fork Example Street 5, Example Town\"" in http.bodies.single(), http.bodies.single())
        assertTrue("SUMMARY [1, 3]" in model.prompts.single().rules)
        assertTrue("(museum.example, stadt.example, read on 2026-12-25)" in facts.lines(restaurant.article).first())

        facts.search(restaurant.article)
        assertEquals(1, searches, "the story has it already")
        val again = facts()
        again.summarize(restaurant)
        assertEquals(facts.found, again.found)
        val pieces = again.story(restaurant.article)!!.toList()
        assertEquals("Golden Fork. An Italian restaurant with a garden.", pieces.filterIsInstance<StoryPiece.Text>().single().text)
        assertTrue(pieces.filterIsInstance<StoryPiece.Start>().single().writer.isNotEmpty(), "a report names the AI")
        assertEquals(1 to 1, searches to model.prompts.size)

        settings.change { choose(2) }
        assertNull(again.story(restaurant.article), "the summary was for another profile")
    }

    @Test
    fun `a summary without a page is dropped, and without an address nothing is searched`() = runTest {
        addKeys()
        model.answer("SUMMARY The best pizza in the world.\nSUMMARY [7] Invented.")
        val facts = facts()
        facts.summarize(restaurant)
        assertNull(facts.found.summary)
        assertNull(facts.story(restaurant.article))
        val nowhere = restaurant.copy(sight = restaurant.sight!!.copy(address = null, town = null))
        val other = facts()
        settings.change { copy(global = global.copy(searchesInternet = false)) }
        other.summarize(nowhere)
        assertTrue(other.states.value.isEmpty(), "switched off")
        switchOn()
        store.texts.remove(WebFacts.FILE)
        other.summarize(nowhere)
        assertEquals(Facts(emptyList()), other.found)
        assertEquals(1, searches)
    }

    @Test
    fun `when Tavily doesn't understand the website, it searches without it`() = runTest {
        val client = TavilyClient(http, SearchMeter(store, clock()), allowance)
        http.add(HttpAnswer(400, """{"detail":{"error":"Invalid domain"}}"""))
        assertEquals(2, client.search("Museum", "https://museum.example", ApiKey.of("not-a-real-key-1234")!!).size)
        assertFalse("include_domains" in http.bodies.last())
        assertEquals(1, meter().used.value)
    }

    @Test
    fun `stops at the free searches, and the test of a key costs none`() = runTest {
        addKeys()
        SearchMeter(store, clock()).take(999, SearchMeter.LIMIT)
        model.answer("HOURS [1] Tue to Sun.")
        facts().search(museum)
        assertEquals(1, searches, "one is left")
        advanceTimeBy(WebFacts.KEEP_MILLIS)
        val facts = facts()
        facts.search(museum)
        assertEquals(AiProblem.LimitReached, (facts.states.value["de:7"] as FactsState.Failed).problem)
        assertEquals(1, searches)
        searched = HttpAnswer(200, """{"key":{"usage":150,"limit":1000}}""")
        val client = TavilyClient(http, SearchMeter(store, clock()), allowance)
        assertNull(client.test(ApiKey.of("not-a-real-key-1234")!!))
        assertEquals("https://api.tavily.com/usage", http.requests.last())
        assertEquals("Bearer not-a-real-key-1234", http.headers.last()["Authorization"])
        assertEquals(1000, meter().used.value)
    }

    @Test
    fun `DeepSeek searches with the key and the budget of its AI`() = runTest {
        val key = ApiKey.of("not-a-real-key-5678")!!
        val costs = CostMeter(store, clock(), AiService.DeepSeek)
        val budget = FakeAllowance(3 * DeepSeekSearch.MICRO_DOLLARS)
        fun results(vararg pages: Pair<String, String>) = HttpAnswer(
            200,
            pages.joinToString(",", """{"type":"text","results":[""", "]}") { (url, text) ->
                """{"rerank_score":2.1,"title":"T","url":"$url","snippet":"short","summary":"$text","content":"","date":null,"authority":-1}"""
            },
        )
        keys.save(AiService.DeepSeek.name, null, key)
        keys.save(AiService.Claude.name, null, ApiKey.of("not-a-real-key-1234")!!)
        http.otherwise = { url ->
            if ("deepseek" in url) {
                results(
                    "https://stadt.example/museum" to "Night tour", "https://de.wikipedia.org/wiki/Museum" to "Old", "https://museum.example/besuch" to "",
                )
            } else HttpAnswer(200, """{"entities":{"Q1":{"labels":{"de":{"language":"de","value":"Beispielstadt"}}}}}""")
        }
        model.answer("HOURS [1] Tue to Sun.")
        val search = DeepSeekSearch(http, costs, budget)
        val facts = facts(search)
        facts.search(museum)
        // The own website comes first, and Wikipedia never.
        assertEquals("https://museum.example/besuch", assertIs<FactsState.Found>(facts.states.value["de:7"]).facts.facts.single().url)
        assertFalse("wikipedia" in model.prompts.single().material)
        assertTrue("short" in model.prompts.single().material)
        val asked = http.requests.indexOfLast { it == "https://api.deepseek.com/v1/tools/search" }
        assertEquals("Bearer not-a-real-key-5678", http.headers[asked]["Authorization"])
        assertTrue("\"query\":\"Museum Beispiel Beispielstadt" in http.bodies.first())
        assertEquals(2 * DeepSeekSearch.MICRO_DOLLARS, costs.used.value)
        // Nothing found and failures cost nothing.
        http.add(results())
        assertEquals(emptyList(), search.search("x", null, key))
        val problems = mapOf(401 to AiProblem.Refused, 402 to AiProblem.Unpaid, 429 to AiProblem.TooManyRequests, 504 to AiProblem.ServiceDown, 400 to AiProblem.Unclear)
        for ((status, problem) in problems) {
            http.add(HttpAnswer(status, """{"error":{"message":"Wrong ${key.secret}","type":"x","param":null,"code":"x"}}"""))
            val failure = assertFailsWith<AiException> { search.search("x", null, key) }
            assertEquals(problem, failure.problem)
            assertFalse(key.secret in failure.detail.orEmpty())
        }
        assertEquals(2 * DeepSeekSearch.MICRO_DOLLARS, costs.used.value)
        search.search("x", null, key)
        assertEquals(AiProblem.LimitReached, assertFailsWith<AiException> { search.search("x", null, key) }.problem)
        // Without a key, the message names the right service.
        keys.remove(AiService.DeepSeek.name, null)
        store.texts.remove(WebFacts.FILE)
        val without = facts(search)
        without.search(museum)
        assertEquals(FactsState.Failed(AiProblem.NoKey, null, AiService.DeepSeek, isSearch = true), without.states.value["de:7"])
    }

    @Test
    fun `an AI that is switched off costs no search`() = runTest {
        addKeys()
        model.refused = AiProblem.SwitchedOff
        val facts = facts()
        facts.search(museum)
        assertEquals(0, searches)
    }

    @Test
    fun `when the cheap model fails, the chosen one sums up, and is named as the writer also later`() = runTest {
        addKeys()
        val quick = FakeStoryModel("cheap")
        fun facts() = facts(stories = AiStories({ model }, keys, store, settings, quickModel = { quick }))
        quick.fail(AiProblem.NotFound)
        model.answer("SUMMARY [1] An Italian restaurant with a garden.")
        facts().summarize(restaurant)
        val again = facts()
        again.summarize(restaurant)
        assertEquals("An Italian restaurant with a garden.", again.found.summary)
        assertEquals("Claude, fake", assertIs<StoryPiece.Start>(again.story(restaurant.article)!!.toList().first()).writer)
        assertEquals(1 to 1, quick.prompts.size to model.prompts.size)
        assertEquals(1, searches)
    }
}
