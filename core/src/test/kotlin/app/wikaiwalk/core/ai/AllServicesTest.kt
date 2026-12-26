package app.wikaiwalk.core.ai

import app.wikaiwalk.core.settings.GlobalSettings
import app.wikaiwalk.core.settings.SettingsKeeper
import app.wikaiwalk.core.storage.MemoryTextStore
import app.wikaiwalk.core.wiki.Article
import app.wikaiwalk.core.wiki.FakeHttpClient
import app.wikaiwalk.core.wiki.HttpAnswer
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** What every AI service must do, whatever its format. */
class AllServicesTest {
    private val prompt = Prompt("Rules", "Article", "Task")
    private val key = ApiKey.of("not-a-real-key-global")!!

    /** The same story in the words of one service. */
    private class Dialect(
        val service: AiService,
        val model: (FakeHttpClient) -> StoryModel,
        val start: String,
        val good: String,
        val cut: String,
        val blocked: String,
        val overloaded: String,
        val wrongKey: HttpAnswer,
        val unpaid: HttpAnswer,
    )

    private fun chat(service: AiService, model: (FakeHttpClient) -> StoryModel, wrongKey: HttpAnswer): Dialect {
        fun end(reason: String) = """
            data: {"id":"1","object":"chat.completion.chunk","choices":[{"index":0,"delta":{},"finish_reason":"$reason"}],"usage":null}

            data: {"id":"1","choices":[],"usage":{"prompt_tokens":5000,"completion_tokens":300,"total_tokens":5700}}

            data: [DONE]
        """.trimIndent()
        return Dialect(
            service,
            model,
            start = """
                data: {"id":"1","choices":[{"index":0,"delta":{"role":"assistant","content":""},"finish_reason":null}]}

                : a comment

                data: {"id":"1","choices":[{"index":0,"delta":{"content":"Look "},"finish_reason":null}]}

                data: {"id":"1","choices":[{"index":0,"delta":{"content":"up!"},"finish_reason":null}]}
            """.trimIndent(),
            good = end("stop"),
            cut = end("length"),
            blocked = end("content_filter"),
            overloaded = """data: {"error":{"message":"Busy","type":"server_error","code":503}}""",
            wrongKey = wrongKey,
            unpaid = HttpAnswer(429, """{"error":{"message":"No credit.","type":"insufficient_quota","code":"credit_balance_exhausted"}}"""),
        )
    }

    private val refused = HttpAnswer(401, """{"error":{"message":"Incorrect API key provided: ${key.secret}","code":"invalid_api_key"}}""")
    private val dialects = listOf(
        Dialect(
            AiService.Claude,
            ::ClaudeStoryModel,
            start = """
                data: {"type":"message_start","message":{"usage":{"input_tokens":5000,"output_tokens":1}}}
                data: {"type":"content_block_delta","index":1,"delta":{"type":"text_delta","text":"Look "}}
                data: {"type":"content_block_delta","index":1,"delta":{"type":"text_delta","text":"up!"}}
            """.trimIndent(),
            good = claudeEnd("end_turn"),
            cut = claudeEnd("max_tokens"),
            blocked = claudeEnd("refusal"),
            overloaded = """data: {"type":"error","error":{"type":"overloaded_error","message":"Busy"}}""",
            wrongKey = HttpAnswer(401, """{"type":"error","error":{"type":"authentication_error","message":"invalid ${key.secret}"}}"""),
            unpaid = HttpAnswer(402, """{"type":"error","error":{"type":"billing_error","message":"No credit."}}"""),
        ),
        chat(AiService.ChatGpt, ChatStoryModel::chatGpt, refused),
        // Google's real answer, seen on 25 December 2026.
        chat(
            AiService.Gemini,
            ChatStoryModel::gemini,
            HttpAnswer(400, """[{"error":{"code":400,"message":"Please pass a valid API key","status":"INVALID_ARGUMENT"}}]"""),
        ),
        chat(AiService.DeepSeek, ChatStoryModel::deepSeek, refused),
        chat(AiService.Own, { ChatStoryModel.own(it, "https://ai.example.com/v1/", "my-model") }, refused),
    )

    private fun claudeEnd(reason: String) = """
        data: {"type":"message_delta","delta":{"stop_reason":"$reason"},"usage":{"output_tokens":700}}
        data: {"type":"message_stop"}
    """.trimIndent()

    @Test
    fun `every service is tested here`() = assertEquals(AiService.FOR_STORIES, dialects.map { it.service })

    @Test
    fun `reads the answer while it is written, and what it used`() = runTest {
        for (it in dialects) {
            val http = FakeHttpClient(HttpAnswer(200, it.start + "\n" + it.good))
            val model = it.model(http)
            assertEquals(it.service, model.service)
            assertEquals(listOf(AiPiece.Text("Look "), AiPiece.Text("up!"), AiPiece.Done(Usage(5000, 700))), model.write(prompt, key).toList())
            assertFalse(key.secret in http.bodies.single() + http.requests.single())
            assertTrue(http.requests.single().startsWith("https://"))
            assertEquals(model.name, Json.parseToJsonElement(http.bodies.single()).jsonObject.getValue("model").jsonPrimitive.content)
            for (part in listOf("Rules", "Article", "Task")) assertTrue(part in http.bodies.single())
        }
    }

    @Test
    fun `tells the failures apart, and never shows the key`() = runTest {
        for (it in dialects) {
            val expected = listOf(
                null to AiProblem.NoConnection,
                it.wrongKey to AiProblem.Refused,
                it.unpaid to AiProblem.Unpaid,
                HttpAnswer(403, "{}") to AiProblem.NotAllowed,
                HttpAnswer(404, """{"error":{"message":"No such model"}}""") to AiProblem.NotFound,
                HttpAnswer(429, "{}") to AiProblem.TooManyRequests,
                HttpAnswer(503, "<html>") to AiProblem.ServiceDown,
                HttpAnswer(400, "{}") to AiProblem.Unclear,
                HttpAnswer(200, it.start) to AiProblem.NoConnection,
                HttpAnswer(200, it.start + "\n" + FakeHttpClient.BREAK) to AiProblem.NoConnection,
                HttpAnswer(200, it.start + "\n" + it.overloaded) to AiProblem.ServiceDown,
                HttpAnswer(200, it.start + "\n" + it.cut) to AiProblem.NoAnswer,
                HttpAnswer(200, it.start + "\n" + it.blocked) to AiProblem.NoAnswer,
                HttpAnswer(200, "data: <html>") to AiProblem.Unclear,
            )
            for ((answer, problem) in expected) {
                val failure = assertFailsWith<AiException> { it.model(FakeHttpClient(answer)).write(prompt, key).toList() }
                assertEquals(problem, failure.problem, "${it.service} $answer")
                assertFalse(key.secret in failure.detail.orEmpty())
            }
        }
    }

    @Test
    fun `every service has models to choose from, and a typed one counts like the dearest`() {
        for (service in AiService.FOR_STORIES - AiService.Own) {
            val models = AiModels.of(service)
            assertEquals(ModelNote.Usual, models.first().note)
            assertEquals(models.size, models.map { it.id }.distinct().size)
            assertEquals(models.first(), AiModels.find(service, null))
            assertEquals(dialects.first { it.service == service }.model(FakeHttpClient()).name, models.first().id)
            for (model in models) assertEquals(model, AiModels.find(service, model.id))
            val typed = AiModels.find(service, "brand-new")
            assertEquals("brand-new", typed.id)
            assertTrue(models.all { it.price.of(Usage(5000, 800)) <= typed.price.of(Usage(5000, 800)) })
        }
        val global = GlobalSettings().withModel(AiService.Gemini, "gemini-helium")
        assertEquals("Gemini Helium", global.model(AiService.Gemini).title)
        assertEquals(GlobalSettings(), global.withModel(AiService.Gemini, "gemini-3.8-flash"))
    }

    @Test
    fun `Claude gets a fallback only for the models that know it`() = runTest {
        for (model in AiModels.of(AiService.Claude) + AiModels.find(AiService.Claude, "brand-new")) {
            val http = FakeHttpClient(HttpAnswer(200, dialects.first().let { it.start + "\n" + it.good }))
            ClaudeStoryModel(http, model).write(prompt, key).toList()
            assertEquals(model.id !in setOf("claude-haiku-5-5", "brand-new"), "fallbacks" in http.bodies.single())
        }
    }

    @Test
    fun `DeepSeek doesn't think first, and less than a dollar for a million tokens is counted right`() = runTest {
        val http = FakeHttpClient(HttpAnswer(200, dialects.first { it.service == AiService.DeepSeek }.let { it.start + "\n" + it.good }))
        val model = ChatStoryModel.deepSeek(http)
        model.write(prompt, key).toList()
        assertTrue("\"thinking\":{\"type\":\"disabled\"}" in http.bodies.single())
        assertEquals(2460, model.price?.of(Usage(5000, 800)))
    }

    @Test
    fun `the own AI needs a complete address and a model`() = runTest {
        suspend fun address(typed: String): String {
            val http = FakeHttpClient(HttpAnswer(200, dialects.last().start + "\n" + dialects.last().good))
            ChatStoryModel.own(http, typed, "m").write(prompt, key).toList()
            return http.requests.single()
        }
        val whole = "https://ai.example.com/v1/chat/completions"
        for (typed in listOf("https://ai.example.com/v1", "$whole/", " $whole ")) assertEquals(whole, address(typed))
        for ((typed, model) in listOf("" to "m", "http://ai.example.com/v1" to "m", "https://ai.example.com/v1" to " ")) {
            val own = ChatStoryModel.own(FakeHttpClient(), typed, model)
            assertEquals(AiProblem.NotSetUp, assertFailsWith<AiException> { own.write(prompt, key).toList() }.problem)
        }
        val page = ChatStoryModel.own(FakeHttpClient(HttpAnswer(200, "<!DOCTYPE html>")), "https://example.com", "m")
        assertEquals(AiProblem.Unclear, assertFailsWith<AiException> { page.write(prompt, key).toList() }.problem)
    }

    @Test
    fun `a key never goes to another service or another address`() = runTest {
        val store = MemoryTextStore()
        val settings = SettingsKeeper(store) { "en" }
        val keys = KeyKeeper(store, KeyCipher(MemoryKeySource()))
        val http = FakeHttpClient()
        var own = "https://one.example/v1"
        val stories = AiStories({
            when (settings.effective.value.aiService) {
                AiService.Claude -> ClaudeStoryModel(http)
                AiService.ChatGpt -> ChatStoryModel.chatGpt(http)
                AiService.Gemini -> ChatStoryModel.gemini(http)
                else -> ChatStoryModel.own(http, own, "m")
            }
        }, keys, store, settings)
        suspend fun problem() = assertFailsWith<AiException> {
            stories.tell(Article(1, "en", "Kursaal", 0.0, 0.0, "https://x/1", 7)) { listOf("Two cubes.") }.toList()
        }.problem

        keys.save(AiService.Claude.name, null, key)
        for (service in AiService.FOR_STORIES - AiService.Claude) {
            settings.change { copy(global = global.copy(aiService = service)) }
            assertEquals(AiProblem.NoKey, problem())
        }
        keys.save(ChatStoryModel.ownKeyId(own), null, key)
        own = "https://two.example/v1"
        assertEquals(AiProblem.NoKey, problem())
        assertTrue(http.requests.isEmpty())
        own = "https://ONE.example/other"
        http.add(HttpAnswer(404, "{}"))
        assertEquals(AiProblem.NotFound, problem())
        assertEquals("https://ONE.example/other/chat/completions", http.requests.single())
    }
}
