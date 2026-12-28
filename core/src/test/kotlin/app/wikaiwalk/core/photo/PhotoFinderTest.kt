package app.wikaiwalk.core.photo

import app.wikaiwalk.core.ai.AiException
import app.wikaiwalk.core.ai.AiModels
import app.wikaiwalk.core.ai.AiProblem
import app.wikaiwalk.core.ai.AiService
import app.wikaiwalk.core.ai.AiStories
import app.wikaiwalk.core.ai.ApiKey
import app.wikaiwalk.core.ai.FakeStoryModel
import app.wikaiwalk.core.ai.KeyCipher
import app.wikaiwalk.core.ai.KeyKeeper
import app.wikaiwalk.core.ai.MemoryKeySource
import app.wikaiwalk.core.ai.Picture
import app.wikaiwalk.core.ai.PromptKind
import app.wikaiwalk.core.location.Position
import app.wikaiwalk.core.places.Place
import app.wikaiwalk.core.settings.SettingsKeeper
import app.wikaiwalk.core.settings.storeOfEarlierVersion
import app.wikaiwalk.core.wiki.Article
import app.wikaiwalk.core.wiki.FakeHttpClient
import app.wikaiwalk.core.wiki.HttpAnswer
import app.wikaiwalk.core.wiki.WikipediaClient
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.test.runTest
import java.net.URLDecoder
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PhotoFinderTest {
    private val http = FakeHttpClient()
    private val store = storeOfEarlierVersion()
    private val keys = KeyKeeper(store, KeyCipher(MemoryKeySource())).apply { save(AiService.Claude.name, null, ApiKey.of("not-a-real-key-1234")!!) }
    private val settings = SettingsKeeper(store) { "en" }
    private val story = FakeStoryModel()
    private val model = FakeStoryModel()
    private val finder = PhotoFinder(AiStories({ story }, keys, store, settings, photoModel = { model }), WikipediaClient(http), settings)
    private val picture = Picture(byteArrayOf(1, 2, 3))
    private val here = Position(50.9402, 6.9612, 5.0, 0)
    private val places = listOf(place(1, "Hohenzollern Bridge"), place(2, "Museum Ludwig"))

    private fun place(id: Long, title: String) = Place(Article(id, "de", title, 50.9410, 6.9620, "https://x/$id", 1), 100.0)
    private fun nothing() = HttpAnswer(200, """{"query":{"pages":[{"title":"x","missing":true}]}}""")
    private fun asked() = http.requests.map { URLDecoder.decode(it, "UTF-8") }

    @Test
    fun `a place in the list needs no other question, and the AI never gets the position`() = runTest {
        model.answer("""```json {"number": 2, "why": "I see the roof."} ```""")
        assertEquals(Guess.Found(places[1], "I see the roof."), finder.find(picture, places, here))
        val prompt = model.prompts.single()
        assertEquals(PromptKind.Photo to picture, prompt.kind to prompt.picture)
        assertTrue("2. Museum Ludwig" in prompt.material)
        val all = prompt.rules + prompt.material + prompt.task
        for (secret in listOf("50.9", "6.96", "100")) assertFalse(secret in all, secret)
        assertTrue(http.requests.isEmpty() && story.prompts.isEmpty())
    }

    @Test
    fun `another place is looked up in Wikipedia, also under its name in the country`() = runTest {
        model.answer("""{"number": 0, "name": "Kölner Dom", "local": "Kölner Dom", "town": "Köln", "why": "Two towers."}""")
        http.add(FakeHttpClient.saved("title-cologne-en"))
        val found = finder.find(picture, places, here) as Guess.Found
        assertEquals("Cologne Cathedral", found.place.article.title)
        assertNotNull(found.place.article.wikidataId)
        assertTrue(found.place.distanceMeters in 50.0..500.0)
        assertTrue("titles=Kölner Dom&redirects=1" in asked().single())
    }

    @Test
    fun `without the exact title, a search finds it, but only with a name that is alike`() = runTest {
        repeat(2) {
            model.answer("""{"number": 0, "name": "Bremer Rathaus", "local": "Rathaus Bremen", "town": "Bremen"}""")
        }
        http.otherwise = { url -> if ("gsrsearch" in url && "//de." in url) FakeHttpClient.saved("search-bremen-de") else nothing() }
        val far = finder.find(picture, places, here = null) as Guess.Found
        assertTrue("Rathaus" in far.place.article.title, far.place.article.title)
        assertTrue(asked().any { "gsrsearch=Rathaus Bremen Bremen" in it })
        // Taken just now, it can't be a town hall that is 270 km away.
        val near = finder.find(picture, places, here) as Guess.Found
        assertNotNull(near.place.article.facts)
    }

    @Test
    fun `a place without an article has its name, here with a card and elsewhere for a search`() = runTest {
        http.otherwise = { nothing() }
        repeat(2) { model.answer("""{"name": "Golden | Fork", "local": null, "town": "Example Town", "why": "The sign."}""") }
        val found = (finder.find(picture, places, here) as Guess.Found).place
        assertEquals("Golden Fork" to "Example Town", found.article.title to found.sight?.town)
        assertEquals(here.latitude, found.article.latitude)
        val name = finder.find(picture, places, here = null) as Guess.OnlyName
        assertEquals("Golden Fork Example Town", name.words)
    }

    @Test
    fun `without Wikipedia the name still helps`() = runTest {
        http.otherwise = { null }
        model.answer("""{"name": "Golden Fork"}""")
        assertEquals(Guess.OnlyName("Golden Fork", "", ""), finder.find(picture, places, here = null))
        // Nobody waits long for it.
        http.waitFor = { awaitCancellation() }
        model.answer("""{"name": "Golden Fork"}""")
        assertEquals(Guess.OnlyName("Golden Fork", "", ""), finder.find(picture, places, here = null))
    }

    @Test
    fun `the AI may say that it doesn't know, and a number outside of the list is no place`() = runTest {
        for ((answer, guess) in listOf(
            """{"number": 0, "name": "", "why": "Too dark."}""" to Guess.Unknown("Too dark."),
            """{"number": 7}""" to Guess.Unknown(),
            """{"number": -1}""" to Guess.Unknown(),
            """{"kind": "object", "name": "", "why": "I see a clay jug."}""" to Guess.Unknown("I see a clay jug.", isObject = true),
        )) {
            model.answer(answer)
            assertEquals(guess, finder.find(picture, places, here))
        }
        assertTrue(http.requests.isEmpty())
    }

    private fun page(title: String, extract: String, more: String = "") =
        """{"pageid": 77, "title": "$title", "lastrevid": 5, "fullurl": "https://en.wikipedia.org/wiki/77", "extract": "$extract"$more}"""

    private fun pages(vararg pages: String) = HttpAnswer(200, """{"query": {"pages": [${pages.joinToString()}]}}""")

    private suspend fun thingOf(answer: String): Thing {
        model.answer(answer)
        return (finder.find(picture, places, here) as Guess.Object).thing
    }

    private val kiss = """{"kind": "object", "name": "The Kiss", "maker": "Gustav Klimt", "famous": true, "line": "Painting", "about": "Two people.", "why": "I see gold."}"""

    @Test
    fun `an object has its article, also without a point on the map`() = runTest {
        http.otherwise = { url -> if ("titles" in url) pages(page("The Kiss (Klimt)", "A painting by Gustav Klimt.")) else nothing() }
        val thing = thingOf(kiss)
        assertEquals("The Kiss" to "Painting", thing.name to thing.line)
        assertTrue(thing.isFromWikipedia)
        assertEquals("The Kiss (Klimt)" to true, thing.article?.title to thing.article?.isObject)
        assertEquals("Claude, ${model.name}", thing.writer)
    }

    @Test
    fun `an article about something else with this name doesn't count`() = runTest {
        val wrong = listOf(
            page("The Kiss (Rodin)", "A sculpture by Auguste Rodin."),
            page("The Kiss", "Gustav Klimt and others.", """, "pageprops": {"disambiguation": ""}"""),
            page("Gustav Klimt", "Gustav Klimt was a painter."),
        )
        for (page in wrong) {
            http.otherwise = { pages(page) }
            val article = assertNotNull(thingOf(kiss).article)
            assertEquals(listOf("Painting", "Two people."), article.facts, page)
        }
        http.otherwise = { null }
        assertFalse(thingOf(kiss).isFromWikipedia)
    }

    @Test
    fun `an ordinary thing or a sign doesn't ask Wikipedia, and what is written there is kept`() = runTest {
        val chair = thingOf("""{"kind": "object", "name": "Wooden armchair", "about": "It has carved legs.", "why": "I see a chair."}""")
        assertEquals("Wooden armchair" to listOf("It has carved legs."), chair.name to chair.article?.facts)
        val compass = thingOf("""{"kind": "OBJECT", "name": "Ship's compass", "line": "Museum piece", "sign": "Ship's compass, brass", "named": true, "about": "It shows the way."}""")
        assertTrue(compass.isNamedOnSign)
        assertEquals(listOf("Museum piece", "The sign says: \"Ship's compass, brass\"", "It shows the way."), compass.article?.facts)
        assertEquals("en" to here.latitude, compass.article?.language to compass.article?.latitude)
        assertTrue(http.requests.isEmpty())
    }

    @Test
    fun `an object that is a place of the list is this place`() = runTest {
        model.answer("""{"kind": "object", "number": 0, "name": "Museum Ludwig"}""")
        assertEquals(places[1], (finder.find(picture, places, here) as Guess.Found).place)
    }

    @Test
    fun `failures and answers that can't be read have a reason`() = runTest {
        for (answer in listOf("I can't help with that.", "{broken", "}{")) {
            model.answer(answer)
            assertEquals(AiProblem.NoAnswer, assertFailsWith<AiException> { finder.find(picture, places, here) }.problem)
        }
        model.fail(AiProblem.Refused)
        assertEquals(AiProblem.Refused, assertFailsWith<AiException> { finder.find(picture, places, here) }.problem)
        assertNull(PhotoPrompt.read(""))
    }

    @Test
    fun `a model that may not understand photos is replaced by the usual one`() {
        for (service in AiService.FOR_STORIES) assertTrue(AiModels.usual(service).seesPhotos)
        assertEquals("deepseek-flash", AiModels.forPhotos(AiService.DeepSeek, "deepseek-v4-pro").id)
        assertEquals("gemini-3.5-flash-lite", AiModels.forPhotos(AiService.Gemini, "typed-by-hand").id)
        assertEquals("claude-opus-5-6", AiModels.forPhotos(AiService.Claude, "claude-opus-5-6").id)
    }
}
