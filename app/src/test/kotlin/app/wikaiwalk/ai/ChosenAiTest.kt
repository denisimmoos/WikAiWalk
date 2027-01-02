package app.wikaiwalk.ai

import androidx.test.core.app.ApplicationProvider
import app.wikaiwalk.WikAiWalkApplication
import app.wikaiwalk.core.ai.AiException
import app.wikaiwalk.core.ai.AiProblem
import app.wikaiwalk.core.ai.AiService
import app.wikaiwalk.core.ai.ApiKey
import app.wikaiwalk.core.ai.FakeNetworkSource
import app.wikaiwalk.core.ai.MemoryKeySource
import app.wikaiwalk.core.ai.Picture
import app.wikaiwalk.core.ai.Prompt
import app.wikaiwalk.core.ai.StoryPiece
import app.wikaiwalk.core.ai.WayOn
import app.wikaiwalk.core.places.Place
import app.wikaiwalk.core.search.FactsState
import app.wikaiwalk.core.settings.GuidedStart
import app.wikaiwalk.core.sights.Sight
import app.wikaiwalk.core.storage.MemoryTextStore
import app.wikaiwalk.core.wiki.Article
import app.wikaiwalk.core.wiki.HttpAnswer
import app.wikaiwalk.core.wiki.HttpClient
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The app with its real clients. Only the internet is made up. */
class ChosenAiApplication : WikAiWalkApplication() {
    data class Request(val host: String, val key: String?, val model: String?)

    /** Those to an AI, in order. */
    val asked = mutableListOf<Request>()

    /** Services that search the internet, in order. */
    val searched = mutableListOf<Request>()
    var status = 200

    /** This model is not there. */
    var missing: String? = null

    override val showsOpening = false
    override val store = MemoryTextStore().apply { write(GuidedStart.FILE, "{}") }
    override val keySource = MemoryKeySource()
    override val network = FakeNetworkSource()
    override val http = object : HttpClient {
        override suspend fun get(url: String, headers: Map<String, String>) = HttpAnswer(404, "")

        override suspend fun post(url: String, headers: Map<String, String>, body: String, onLine: suspend (String) -> Unit): HttpAnswer {
            val host = url.substringAfter("://").substringBefore('/')
            val key = headers["x-api-key"] ?: headers["Authorization"]?.removePrefix("Bearer ")
            val request = Request(host, key, Regex("\"model\":\"([^\"]+)\"").find(body)?.groupValues?.get(1))
            if ("search" in url) {
                searched += request
                val text = if ("tavily" in url) "content" else "summary"
                onLine("""{"results":[{"title":"T","url":"https://news.example/","$text":"Open daily."}]}""")
                return HttpAnswer(200, "")
            }
            asked += request
            if (status != 200) return HttpAnswer(status, "")
            if (request.model == missing) return HttpAnswer(404, "")
            // Good enough for every question of the app.
            val text = """SUMMARY [1] A place.\n{\"name\":\"Muelle 12\",\"number\":1}"""
            if ("anthropic" in url) {
                onLine("""data: {"type":"content_block_delta","index":0,"delta":{"type":"text_delta","text":"$text"}}""")
                onLine("""data: {"type":"message_delta","delta":{"stop_reason":"end_turn"},"usage":{"input_tokens":50,"output_tokens":6}}""")
                onLine("""data: {"type":"message_stop"}""")
            } else {
                onLine("""data: {"choices":[{"delta":{"content":"$text"},"finish_reason":"stop"}],"usage":{"prompt_tokens":50,"completion_tokens":6}}""")
            }
            return HttpAnswer(200, "")
        }
    }
}

/** All keys are saved, and still only the chosen AI gets work, with its own key. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [37], application = ChosenAiApplication::class)
class ChosenAiTest {
    private val app: ChosenAiApplication = ApplicationProvider.getApplicationContext()
    private val hall = Article(9, "es", "Sala Vieja", 43.3172, -1.9821, "https://x/9", 1)
    private val sight = Sight(1, "Golden Fork", 47.0, 8.0, url = "https://x", seenAtMillis = 0, address = "Example Street 5", town = "Example Town")
    private val restaurant = Place(sight.toArticle(), 0.0, sight = sight)

    private val hosts = mapOf(
        AiService.Claude to "api.anthropic.com",
        AiService.ChatGpt to "api.openai.com",
        AiService.Gemini to "generativelanguage.googleapis.com",
        AiService.DeepSeek to "api.deepseek.com",
    )

    /** The usual model, a chosen one, and the one for photos when the chosen one can't see. */
    private val chosen = mapOf(
        AiService.Claude to Triple("claude-haiku-5-5", "claude-opus-5-6", "claude-opus-5-6"),
        AiService.ChatGpt to Triple("gpt-6-luna", "gpt-6.2-sol", "gpt-6.2-sol"),
        AiService.Gemini to Triple("gemini-3.5-flash-lite", "gemini-4-carbon", "gemini-3.5-flash-lite"),
        AiService.DeepSeek to Triple("deepseek-flash", "deepseek-v4-pro", "deepseek-flash"),
    )

    private fun keyOf(service: AiService) = "not-a-real-key-of-$service"

    private fun choose(service: AiService) = app.settings.change { copy(global = global.copy(aiService = service)) }

    init {
        for (service in AiService.FOR_STORIES + AiService.Tavily) app.keys.save(service.name, null, ApiKey.of(keyOf(service))!!)
        app.settings.change { copy(global = global.copy(searchesInternet = true)) }
    }

    /** What the one new request to an AI was. */
    private fun requestOf(job: String, work: suspend () -> Unit): ChosenAiApplication.Request {
        app.asked.clear()
        runBlocking { work() }
        assertEquals(1, app.asked.size, "$job: ${app.asked}")
        return app.asked.single()
    }

    private suspend fun tell() = app.stories.tell(hall) { listOf("Two cubes.") }.toList()

    private suspend fun writerOfSummary(): String {
        app.webFacts.summarize(restaurant)
        assertIs<FactsState.Found>(app.webFacts.states.value[restaurant.article.key])
        return assertIs<StoryPiece.Start>(app.webFacts.story(restaurant.article)!!.toList().first()).writer
    }

    /** Every kind of work in the app. The true ones are small jobs, which always get the usual model. */
    private fun checkAll(service: AiService, usual: String, model: String, forPhotos: String) {
        fun check(job: String, expected: String, work: suspend () -> Unit) =
            assertEquals(ChosenAiApplication.Request(hosts.getValue(service), keyOf(service), expected), requestOf(job, work), "$service: $job")
        check("story", model) { tell() }
        check("question", model) { app.stories.answer(hall, "", emptyList(), "How old?", WayOn.Nothing) { listOf("Two cubes.") }.toList() }
        check("guide", model) { app.placeGuide.about(restaurant.copy(article = restaurant.article.copy(id = -5)), emptyList()).toList() }
        check("object", model) { app.stories.aboutObject(hall.copy(id = 77)).toList() }
        check("country", model) { assertEquals("${service.title}, $model", app.stories.pageWriter); app.stories.writePage(Prompt("Rules", "Material", "Task")) }
        check("photo", forPhotos) { app.photoFinder.find(Picture(ByteArray(3)), listOf(Place(hall, 0.0)), null) }
        check("summary", usual) { assertEquals("${service.title}, $usual", writerOfSummary()) }
        check("name", usual) { app.nameHelper.ask(hall, listOf("Sala Vieja", "Muelle 12")) }
        check("key test", model) { app.modelOf(service).write(Prompt("Rules", "Material", "Task"), ApiKey.of(keyOf(service))!!).toList() }
    }

    @Test
    fun `whatever AI is chosen does all the work, also for a place that another one has told about`() {
        // One after the other in the same app, so what the last one has written is still saved.
        for ((service, models) in chosen) {
            choose(service)
            checkAll(service, models.first, models.first, models.first)
        }
    }

    @Test
    fun `the chosen model does the work, and only small jobs and photos may get the usual one of the same AI`() {
        val models = chosen.mapValues { it.value.second }
        app.settings.change { copy(global = global.copy(aiModels = models)) }
        for ((service, models) in chosen) {
            choose(service)
            checkAll(service, models.first, models.second, models.third)
        }
    }

    @Test
    fun `when the usual model fails at a small job, the chosen one of the same AI takes over`() {
        val models = chosen.mapValues { it.value.second }
        app.settings.change { copy(global = global.copy(aiModels = models)) }
        for ((service, models) in chosen) {
            choose(service)
            app.missing = models.first
            app.asked.clear()
            runBlocking { app.nameHelper.ask(hall, listOf("Sala Vieja", "Muelle 12")) }
            assertEquals(listOf(models.first, models.second), app.asked.map { it.model }, "$service")
            assertEquals(setOf(hosts.getValue(service) to keyOf(service)), app.asked.map { it.host to it.key }.toSet())
        }
    }

    @Test
    fun `no other AI steps in when the chosen one fails or has no key`() {
        for (service in AiService.FOR_STORIES) {
            choose(service)
            app.status = 401
            val refused = requestOf("refused") { assertEquals(AiProblem.Refused, assertFailsWith<AiException> { tell() }.problem) }
            assertEquals(hosts[service], refused.host)
            app.keys.remove(service.name, null)
            app.asked.clear()
            assertEquals(AiProblem.NoKey, assertFailsWith<AiException> { runBlocking { tell() } }.problem)
            assertTrue(app.asked.isEmpty())
            app.keys.save(service.name, null, ApiKey.of(keyOf(service))!!)
        }
    }

    @Test
    fun `the internet search has its own choice, and the chosen AI still sums it up`() {
        choose(AiService.Gemini)
        for ((search, host) in listOf(AiService.Tavily to "api.tavily.com", AiService.DeepSeek to "api.deepseek.com")) {
            app.settings.change { copy(global = global.copy(searchService = search)) }
            app.searched.clear()
            val place = Place(sight.copy(id = search.ordinal + 10L).toArticle(), 0.0, sight = sight)
            val sum = requestOf("$search") { app.webFacts.summarize(place) }
            assertEquals(hosts[AiService.Gemini], sum.host)
            assertEquals(setOf(host to keyOf(search)), app.searched.map { it.host to it.key }.toSet())
        }
    }

    @Test
    fun `every AI has its own costs`() {
        for (service in AiService.FOR_STORIES) {
            choose(service)
            val before = AiService.FOR_STORIES.associateWith { app.usage.ai(it).costs.used.value }
            requestOf("story") { tell() }
            assertEquals(listOf(service), AiService.FOR_STORIES.filter { app.usage.ai(it).costs.used.value != before[it] })
        }
    }
}
