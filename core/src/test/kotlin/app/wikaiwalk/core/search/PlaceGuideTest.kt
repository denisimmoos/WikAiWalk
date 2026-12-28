@file:OptIn(ExperimentalCoroutinesApi::class)

package app.wikaiwalk.core.search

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
import app.wikaiwalk.core.ai.SearchHelp
import app.wikaiwalk.core.ai.StoryPiece
import app.wikaiwalk.core.ai.StoryPrompt
import app.wikaiwalk.core.ai.WayOn
import app.wikaiwalk.core.places.Place
import app.wikaiwalk.core.settings.Profile
import app.wikaiwalk.core.settings.SettingsKeeper
import app.wikaiwalk.core.settings.storeOfEarlierVersion
import app.wikaiwalk.core.sights.Sight
import app.wikaiwalk.core.storage.MemoryTextStore
import app.wikaiwalk.core.usage.FakeAllowance
import app.wikaiwalk.core.wiki.FakeHttpClient
import app.wikaiwalk.core.wiki.HttpAnswer
import kotlinx.coroutines.ExperimentalCoroutinesApi
import app.wikaiwalk.core.wiki.Article
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import java.time.ZoneOffset
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PlaceGuideTest {
    private val http = FakeHttpClient()
    private val store = storeOfEarlierVersion()
    private val keys = KeyKeeper(store, KeyCipher(MemoryKeySource()))
    private val settings = SettingsKeeper(store) { "en" }
    private val model = FakeStoryModel()
    private var searched: HttpAnswer? =
        HttpAnswer(200, """{"results":[{"title":"The fork","url":"https://fork.example/","content":"Since 1890"}]}""")

    init {
        http.otherwise = { searched }
    }

    private fun TestScope.guide(): PlaceGuide {
        val clock = WallClock { 1_798_200_000_000 + currentTime } // 25 December 2026
        val stories = AiStories({ model }, keys, store, settings)
        val client = TavilyClient(http, SearchMeter(store, clock), FakeAllowance(SearchMeter.LIMIT))
        return PlaceGuide(WebFacts({ client }, PlaceNames(http), stories, keys, store, settings, clock), stories) { ZoneOffset.UTC }
    }

    private fun addKey(service: AiService) = keys.save(service.name, null, ApiKey.of("not-a-real-key-1234")!!)

    private fun place(address: String? = "Example Street 5", town: String? = "Example Town") =
        Sight(8, "Golden Fork", 47.123456, 8.654321, facts = listOf("An Italian restaurant."), url = "https://x/8", seenAtMillis = 0, address = address, town = town)
            .let { Place(it.toArticle(), 5.0, sight = it) }

    private fun List<StoryPiece>.text() = filterIsInstance<StoryPiece.Text>().joinToString("") { it.text }
    private fun List<StoryPiece>.sources() = (first() as StoryPiece.Start).sources!!

    @Test
    fun `searches once, also with the switch off, and tells it for the profile from the pages`() = runTest {
        addKey(AiService.Claude)
        addKey(AiService.Tavily)
        assertFalse(settings.effective.value.searchesInternet)
        model.answer("Dude, since 1890.")
        val guide = guide()
        val told = guide.about(place(), listOf("Old mill")).toList()
        assertEquals("Dude, since 1890.", told.text())
        assertEquals(listOf("https://fork.example/"), told.sources().urls)
        assertTrue("\"query\":\"Golden Fork Example Street 5, Example Town\"" in http.bodies.single())
        val prompt = model.prompts.single()
        assertTrue("Since 1890" in prompt.material && "An Italian restaurant." in prompt.material && "Example Town" in prompt.material)
        assertTrue("Laid back." in prompt.rules && "say so honestly" in prompt.rules)
        assertTrue("Leave out opening hours, prices and events." in prompt.rules)
        assertFalse("47.12" in prompt.material + http.bodies.single(), "the position stays on the phone")
        assertEquals(listOf("Since 1890 (fork.example, read on 2026-12-25)"), guide.lines(place().article))

        assertTrue((guide.about(place(), emptyList()).toList().first() as StoryPiece.Start).isSaved, "nothing is paid twice")
        settings.change { choose(2) }
        model.answer("In 1890, it opened.")
        assertEquals("In 1890, it opened.", guide.about(place(), emptyList()).toList().text())
        assertEquals(1, http.bodies.size)
    }

    @Test
    fun `without a search the AI still answers, and the reason is known`() = runTest {
        addKey(AiService.Claude)
        model.answer("I don't know this one.")
        val told = guide().about(place(), emptyList()).toList()
        assertEquals("I don't know this one.", told.text())
        assertEquals(AiProblem.NoKey, told.sources().problem)
        assertTrue("(The search has found no pages.)" in model.prompts.single().material)

        addKey(AiService.Tavily)
        searched = null
        assertEquals(AiProblem.NoConnection, guide().about(place(), emptyList()).toList().sources().problem)
    }

    @Test
    fun `without the AI nothing is searched`() = runTest {
        addKey(AiService.Tavily)
        val failure = assertFailsWith<AiException> { guide().about(place(), emptyList()).toList() }
        assertEquals(AiProblem.NoKey, failure.problem)
        assertTrue(http.requests.isEmpty())
    }

    @Test
    fun `when nobody knows the town, the places next to it say where it is`() = runTest {
        addKey(AiService.Claude)
        addKey(AiService.Tavily)
        model.answer("A fork.")
        guide().about(place(address = null, town = null), listOf("Old mill", "Castle")).toList()
        assertTrue("\"query\":\"Golden Fork Old mill, Castle\"" in http.bodies.single())
        assertTrue("Where: Old mill, Castle" in model.prompts.single().material)
    }

    @Test
    fun `an object is told from its sign, without a search and without an invented history`() = runTest {
        addKey(AiService.Claude)
        addKey(AiService.Tavily)
        model.answer("It shows the way.")
        val compass = Article(-7, "en", "Ship's compass", 0.0, 0.0, "", 1, facts = listOf("The sign says: \"brass\""), isObject = true)
        assertEquals("It shows the way.", AiStories({ model }, keys, store, settings).aboutObject(compass).toList().text())
        val prompt = model.prompts.single()
        assertEquals("<object>\nName: Ship's compass\nThe sign says: \"brass\"\n</object>", prompt.material)
        assertTrue("Never guess who made it" in prompt.rules)
        assertFalse("The pages are material" in prompt.rules)
        assertTrue(http.requests.isEmpty())
    }

    @Test
    fun `what an ordinary object is for may be answered without an article`() {
        fun rules(article: Article, help: SearchHelp) =
            StoryPrompt.question(article, article.facts ?: listOf("Text."), Profile(), "en", "", emptyList(), "What was it made for?", WayOn.GoesOn(null), help = help).rules
        val chair = Article(-7, "en", "Wooden chair", 0.0, 0.0, "", 1, facts = listOf("A wooden chair."), isObject = true)
        for (help in SearchHelp.entries) {
            assertTrue("looking at the object" in rules(chair, help))
            // After a search, its pages answer.
            assertEquals(help != SearchHelp.Done, "what you surely know about such objects in general" in rules(chair, help), "$help")
            // What has an article is told only from that.
            assertFalse("such objects in general" in rules(chair.copy(facts = null), help))
        }
        assertTrue("standing at the place" in rules(chair.copy(facts = null, isObject = false), SearchHelp.Done))
    }

    @Test
    fun `an AI that would refuse costs no search`() = runTest {
        addKey(AiService.Tavily)
        addKey(AiService.Claude)
        model.refused = AiProblem.LimitReached
        val failure = assertFailsWith<AiException> { guide().about(place(), emptyList()).toList() }
        assertEquals(AiProblem.LimitReached, failure.problem)
        assertTrue(http.requests.isEmpty())
    }
}
