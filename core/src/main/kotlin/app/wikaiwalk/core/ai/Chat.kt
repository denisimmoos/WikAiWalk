package app.wikaiwalk.core.ai

import app.wikaiwalk.core.settings.isSecureAddress
import app.wikaiwalk.core.wiki.HttpClient
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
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
import java.net.URI
import java.net.URISyntaxException

/**
 * Asks in OpenAI's format "Chat Completions", which many other services understand as well. [extras]
 * are the few fields in which they differ.
 */
class ChatStoryModel(
    private val http: HttpClient,
    override val service: AiService,
    private val address: String,
    override val name: String,
    override val price: Price? = null,
    override val keyId: String = service.name,
    private val rulesRole: String = "system",
    private val extras: Map<String, JsonElement> = emptyMap(),
) : StoryModel {
    override fun write(prompt: Prompt, key: ApiKey): Flow<AiPiece> = channelFlow {
        if (name.isBlank() || !isSecureAddress(address)) throw AiException(AiProblem.NotSetUp)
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
                put("content", "${prompt.material}\n\n${prompt.task}")
            }
        }
    }.toString()

    private fun failure(status: Int, error: Error?, key: ApiKey): AiException {
        val codes = listOfNotNull(error?.type, (error?.code as? JsonPrimitive)?.contentOrNull)
        val message = error?.message.orEmpty()
        val problem = when {
            codes.any { it in UNPAID } || status == 402 -> AiProblem.Unpaid
            // Google answers a wrong key with 400.
            status == 401 || status == 400 && "API key" in message -> AiProblem.Refused
            status == 403 -> AiProblem.NotAllowed
            status == 404 -> AiProblem.NotFound
            status == 429 || "rate_limit_exceeded" in codes -> AiProblem.TooManyRequests
            status >= 500 || "server_error" in codes || "server_is_overloaded" in codes -> AiProblem.ServiceDown
            else -> AiProblem.Unclear
        }
        // OpenAI repeats a part of a wrong key, which is fine. The whole one must never be shown.
        return AiException(problem, message.replace(key.secret, key.toString()).take(LONGEST_DETAIL).ifEmpty { null })
    }

    /** Google puts the error into a list. A page of the network in between has none. */
    private fun error(body: String): Error? = try {
        val whole = json.parseToJsonElement(body)
        val error = ((if (whole is JsonArray) whole.firstOrNull() else whole) as? JsonObject)?.get("error")
        when (error) {
            is JsonObject -> json.decodeFromJsonElement<Error>(error)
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
            json.decodeFromString<Chunk>(text)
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
        private const val LONGEST_DETAIL = 300

        /** Far more than a story needs, because thinking counts too. */
        private const val MAX_TOKENS = 8000
        private val UNPAID = setOf("insufficient_quota", "credit_balance_exhausted", "billing_hard_limit_reached")
        private val json = Json {
            ignoreUnknownKeys = true
            coerceInputValues = true
        }

        /** Model and price from OpenAI's pages, December 2026. */
        fun chatGpt(http: HttpClient) = ChatStoryModel(
            http,
            AiService.ChatGpt,
            "https://api.openai.com/v1/chat/completions",
            "gpt-6.2-sol",
            Price(tokensIn = 2, tokensOut = 10),
            rulesRole = "developer",
            extras = mapOf("max_completion_tokens" to JsonPrimitive(MAX_TOKENS), "reasoning_effort" to JsonPrimitive("low")),
        )

        /** Model and price from Google's pages, December 2026. The price is rounded up from $1.50 and $7.50. */
        fun gemini(http: HttpClient) = ChatStoryModel(
            http,
            AiService.Gemini,
            "https://generativelanguage.googleapis.com/v1beta/openai/chat/completions",
            "gemini-3.8-flash",
            Price(tokensIn = 2, tokensOut = 8),
            extras = mapOf("max_tokens" to JsonPrimitive(MAX_TOKENS), "reasoning_effort" to JsonPrimitive("low")),
        )

        /** Model and price from DeepSeek's pages, December 2026. It is the price of the busy hours. In the others it is half. */
        fun deepSeek(http: HttpClient) = ChatStoryModel(
            http,
            AiService.DeepSeek,
            "https://api.deepseek.com/chat/completions",
            "deepseek-flash",
            Price(tokensIn = 30, tokensOut = 120, parts = 100),
            // Without this, it thinks before every story, and the user would wait.
            extras = mapOf("max_tokens" to JsonPrimitive(MAX_TOKENS), "thinking" to buildJsonObject { put("type", "disabled") }),
        )

        /** The user's own one. [address] may end before or after `/chat/completions`. Nobody knows its price. */
        fun own(http: HttpClient, address: String, model: String): ChatStoryModel {
            val whole = address.trim().trimEnd('/').let { if (it.endsWith(PATH) || it.isEmpty()) it else it + PATH }
            return ChatStoryModel(http, AiService.Own, whole, model.trim(), keyId = ownKeyId(address))
        }

        /** Every server has its own key, so a new address never gets the key of the one before. */
        fun ownKeyId(address: String): String = "${AiService.Own.name} ${serverOf(address)}"

        private fun serverOf(address: String): String = try {
            URI(address.trim()).rawAuthority?.lowercase().orEmpty()
        } catch (_: URISyntaxException) {
            ""
        }

        private const val PATH = "/chat/completions"
    }
}
