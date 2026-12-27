package app.wikaiwalk.core.ai

import app.wikaiwalk.core.storage.tolerantJson
import app.wikaiwalk.core.wiki.HttpClient
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerialName
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import kotlinx.serialization.json.addJsonObject
import java.io.IOException

/** What every request to Claude has in common. */
internal object Claude {
    const val ADDRESS = "https://api.anthropic.com/v1"

    fun headers(key: ApiKey) = mapOf("x-api-key" to key.secret, "anthropic-version" to "2026-10-21")

    fun problem(status: Int) = when (status) {
        404 -> AiProblem.NotFound
        else -> AiProblem.of(status)
    }

    /** The same problems, when they come up after the answer has started. */
    fun problem(type: String?) = when (type) {
        "authentication_error" -> AiProblem.Refused
        "billing_error" -> AiProblem.Unpaid
        "permission_error" -> AiProblem.NotAllowed
        "rate_limit_error" -> AiProblem.TooManyRequests
        "api_error", "overloaded_error", "timeout_error" -> AiProblem.ServiceDown
        else -> AiProblem.Unclear
    }
}

/** Claude writes, and the text arrives while it is being written. */
class ClaudeStoryModel private constructor(
    private val http: HttpClient,
    override val name: String,
    override val price: Price,
    /** If Claude's safety check stops an answer by mistake, another Claude model writes it. */
    private val hasFallback: Boolean,
) : StoryModel {
    override val service = AiService.Claude

    constructor(http: HttpClient, model: AiModel = AiModels.usual(AiService.Claude)) :
        this(http, model.id, model.price, hasFallback = model.id in WITH_FALLBACK)

    override fun write(prompt: Prompt, key: ApiKey): Flow<AiPiece> = channelFlow {
        var tokensIn = 0
        var tokensOut = 0
        var stopReason: String? = null
        var hasEnded = false
        val headers = Claude.headers(key) + ("content-type" to "application/json") +
            if (hasFallback) mapOf("anthropic-beta" to "server-side-fallback-2026-07-01") else emptyMap()
        val answer = try {
            http.post("${Claude.ADDRESS}/messages", headers, body(prompt)) { line ->
                val event = read(line) ?: return@post
                when (event.type) {
                    "message_start" -> event.message?.usage?.let { tokensIn = it.input }
                    "content_block_delta" -> event.delta?.takeIf { it.type == "text_delta" }?.text?.let { send(AiPiece.Text(it)) }
                    "message_delta" -> {
                        event.delta?.stopReason?.let { stopReason = it }
                        event.usage?.let {
                            if (it.input > 0) tokensIn = it.input
                            tokensOut = it.output
                        }
                    }
                    "message_stop" -> hasEnded = true
                    "error" -> throw AiException(Claude.problem(event.error?.type), detail(event, key))
                }
            }
        } catch (e: IOException) {
            throw AiException(AiProblem.NoConnection, cause = e)
        }
        when {
            answer.status != 200 -> throw AiException(Claude.problem(answer.status), detail(answer.body, key))
            !hasEnded -> throw AiException(AiProblem.NoConnection)
            // Any other reason, for example "refusal" or "max_tokens", means that the end is missing.
            stopReason != "end_turn" -> throw AiException(AiProblem.NoAnswer)
        }
        send(AiPiece.Done(Usage(tokensIn, tokensOut)))
    }

    private fun body(prompt: Prompt): String = buildJsonObject {
        put("model", name)
        put("max_tokens", MAX_TOKENS)
        put("stream", true)
        // Retelling an article needs little thought, and the user is waiting.
        putJsonObject("output_config") { put("effort", "low") }
        if (hasFallback) put("fallbacks", "default")
        put("system", prompt.rules)
        putJsonArray("messages") {
            addJsonObject {
                put("role", "user")
                val text = "${prompt.material}\n\n${prompt.task}"
                val picture = prompt.picture
                if (picture == null) put("content", text) else putJsonArray("content") {
                    addJsonObject {
                        put("type", "image")
                        putJsonObject("source") {
                            put("type", "base64")
                            put("media_type", "image/jpeg")
                            put("data", picture.base64)
                        }
                    }
                    addJsonObject {
                        put("type", "text")
                        put("text", text)
                    }
                }
            }
        }
    }.toString()

    private fun detail(body: String, key: ApiKey): String? = try {
        detail(tolerantJson.decodeFromString<Event>(body), key)
    } catch (_: IllegalArgumentException) {
        null // Not from Claude itself, for example a page of the network in between.
    }

    private fun detail(event: Event, key: ApiKey): String? = key.hideIn(event.error?.message)

    /** The answer comes as lines like `data: {...}`. Others only repeat the type or are empty. */
    private fun read(line: String): Event? {
        if (!line.startsWith(DATA)) return null
        return try {
            tolerantJson.decodeFromString<Event>(line.removePrefix(DATA))
        } catch (e: IllegalArgumentException) {
            throw AiException(AiProblem.Unclear, cause = e)
        }
    }

    @Serializable
    private data class Event(
        val type: String = "",
        val message: Message? = null,
        val delta: Delta? = null,
        val usage: Tokens? = null,
        val error: Error? = null,
    )

    @Serializable
    private data class Message(val usage: Tokens? = null)

    @Serializable
    private data class Delta(
        val type: String? = null,
        val text: String? = null,
        @SerialName("stop_reason") val stopReason: String? = null,
    )

    @Serializable
    private data class Tokens(
        @SerialName("input_tokens") val input: Int = 0,
        @SerialName("output_tokens") val output: Int = 0,
    )

    @Serializable
    private data class Error(val type: String? = null, val message: String? = null)

    companion object {
        /** The others refuse a request that asks for a fallback. */
        private val WITH_FALLBACK = setOf("claude-opus-5-6", "claude-fable-5-2", "claude-sonnet-5-6")

        private const val DATA = "data:"

        /** Far more than a story needs, because Claude's own thinking counts too. */
        private const val MAX_TOKENS = 8000
    }
}
