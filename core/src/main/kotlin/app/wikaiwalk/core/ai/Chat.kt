package app.wikaiwalk.core.ai

import app.wikaiwalk.core.storage.tolerantJson
import app.wikaiwalk.core.wiki.HttpClient
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import java.io.IOException

/**
 * Asks in OpenAI's format "Chat Completions", which other services understand as well. [extras]
 * are the few fields in which they differ.
 */
class ChatStoryModel private constructor(
    private val http: HttpClient,
    override val service: AiService,
    private val address: String,
    override val name: String,
    override val price: Price,
    private val rulesRole: String = "system",
    private val extras: Map<String, JsonElement> = emptyMap(),
) : StoryModel {
    override fun write(prompt: Prompt, key: ApiKey): Flow<AiPiece> = channelFlow {
        var usage = Usage(0, 0)
        var finishReason: String? = null
        val headers = mapOf("Authorization" to "Bearer ${key.secret}", "content-type" to "application/json")
        val answer = try {
            http.post(address, headers, body(prompt)) { line ->
                val chunk = read(line) ?: return@post
                chunk.error?.let { throw failure(status = 200, it, key) }
                // Some services repeat the numbers all the time. The last ones count.
                chunk.usage?.let { usage = it.toUsage() }
                val choice = chunk.choices.firstOrNull() ?: return@post
                choice.delta?.content?.takeIf { it.isNotEmpty() }?.let { send(AiPiece.Text(it)) }
                choice.finishReason?.let { finishReason = it }
            }
        } catch (e: IOException) {
            throw AiException(AiProblem.NoConnection, cause = e)
        }
        when {
            answer.status != 200 -> throw failure(answer.status, error(answer.body), key)
            finishReason == null -> throw AiException(AiProblem.NoConnection)
            // Any other reason, for example "length" or "content_filter", means that the end is missing.
            finishReason != "stop" -> throw AiException(AiProblem.NoAnswer)
        }
        send(AiPiece.Done(usage))
    }

    private fun body(prompt: Prompt): String = buildJsonObject {
        put("model", name)
        put("stream", true)
        putJsonObject("stream_options") { put("include_usage", true) }
        extras.forEach { (field, value) -> put(field, value) }
        putJsonArray("messages") {
            addJsonObject {
                put("role", rulesRole)
                put("content", prompt.rules)
            }
            addJsonObject {
                put("role", "user")
                val text = "${prompt.material}\n\n${prompt.task}"
                val picture = prompt.picture
                if (picture == null) put("content", text) else putJsonArray("content") {
                    addJsonObject {
                        put("type", "image_url")
                        putJsonObject("image_url") { put("url", "data:image/jpeg;base64,${picture.base64}") }
                    }
                    addJsonObject {
                        put("type", "text")
                        put("text", text)
                    }
                }
            }
        }
    }.toString()

    private fun failure(status: Int, error: Error?, key: ApiKey): AiException {
        val codes = listOfNotNull(error?.type, (error?.code as? JsonPrimitive)?.contentOrNull)
        val message = error?.message.orEmpty()
        val problem = when {
            codes.any { it in UNPAID } -> AiProblem.Unpaid
            // Google answers a wrong key with 400.
            status == 401 || status == 400 && "API key" in message -> AiProblem.Refused
            status == 404 -> AiProblem.NotFound
            "rate_limit_exceeded" in codes -> AiProblem.TooManyRequests
            "server_error" in codes || "server_is_overloaded" in codes -> AiProblem.ServiceDown
            else -> AiProblem.of(status)
        }
        return AiException(problem, key.hideIn(message))
    }

    /** Google puts the error into a list. A page of the network in between has none. */
    private fun error(body: String): Error? = try {
        val whole = tolerantJson.parseToJsonElement(body)
        val error = ((if (whole is JsonArray) whole.firstOrNull() else whole) as? JsonObject)?.get("error")
        when (error) {
            is JsonObject -> tolerantJson.decodeFromJsonElement<Error>(error)
            is JsonPrimitive -> Error(message = error.contentOrNull)
            else -> null
        }
    } catch (_: IllegalArgumentException) {
        null
    }

    private fun read(line: String): Chunk? {
        if (!line.startsWith(DATA)) {
            // A server that is none of the kind answers with a page.
            if (line.trimStart().startsWith("<")) throw AiException(AiProblem.Unclear)
            return null
        }
        val text = line.removePrefix(DATA).trim()
        if (text == "[DONE]") return null
        return try {
            tolerantJson.decodeFromString<Chunk>(text)
        } catch (e: IllegalArgumentException) {
            throw AiException(AiProblem.Unclear, cause = e)
        }
    }

    @Serializable
    private data class Chunk(val choices: List<Choice> = emptyList(), val usage: Tokens? = null, val error: Error? = null)

    @Serializable
    private data class Choice(val delta: Delta? = null, @SerialName("finish_reason") val finishReason: String? = null)

    @Serializable
    private data class Delta(val content: String? = null)

    @Serializable
    private data class Tokens(
        @SerialName("prompt_tokens") val input: Int = 0,
        @SerialName("completion_tokens") val output: Int = 0,
        @SerialName("total_tokens") val total: Int = 0,
    ) {
        /** Thinking is paid like an answer, but not every service adds it to the answer. */
        fun toUsage() = Usage(input, maxOf(output, total - input))
    }

    @Serializable
    private data class Error(val message: String? = null, val type: String? = null, val code: JsonElement? = null)

    companion object {
        private const val DATA = "data:"

        /** Far more than a story needs, because thinking counts too. */
        private const val MAX_TOKENS = 8000
        private val UNPAID = setOf("insufficient_quota", "credit_balance_exhausted", "billing_hard_limit_reached")

        fun chatGpt(http: HttpClient, model: AiModel = AiModels.usual(AiService.ChatGpt)) = ChatStoryModel(
            http,
            AiService.ChatGpt,
            "https://api.openai.com/v1/chat/completions",
            model.id,
            model.price,
            rulesRole = "developer",
            extras = mapOf("max_completion_tokens" to JsonPrimitive(MAX_TOKENS), "reasoning_effort" to JsonPrimitive("low")),
        )

        fun gemini(http: HttpClient, model: AiModel = AiModels.usual(AiService.Gemini)) = ChatStoryModel(
            http,
            AiService.Gemini,
            "https://generativelanguage.googleapis.com/v1beta/openai/chat/completions",
            model.id,
            model.price,
            extras = mapOf("max_tokens" to JsonPrimitive(MAX_TOKENS), "reasoning_effort" to JsonPrimitive("low")),
        )

        fun deepSeek(http: HttpClient, model: AiModel = AiModels.usual(AiService.DeepSeek)) = ChatStoryModel(
            http,
            AiService.DeepSeek,
            "https://api.deepseek.com/chat/completions",
            model.id,
            model.price,
            // Without this, it thinks before every story, and the user would wait.
            extras = mapOf("max_tokens" to JsonPrimitive(MAX_TOKENS), "thinking" to buildJsonObject { put("type", "disabled") }),
        )
    }
}
