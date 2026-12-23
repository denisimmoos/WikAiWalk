package app.wikaiwalk.core.ai

import app.wikaiwalk.core.wiki.HttpClient
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerialName
import kotlinx.serialization.json.Json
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
        401 -> AiProblem.Refused
        402 -> AiProblem.Unpaid
        403 -> AiProblem.NotAllowed
        429 -> AiProblem.TooManyRequests
        in 500..599 -> AiProblem.ServiceDown
        else -> AiProblem.Unclear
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
class ClaudeStoryModel(private val http: HttpClient) : StoryModel {
    override val service = AiService.Claude
    override val name = "claude-opus-5-6"

    override fun write(prompt: Prompt, key: ApiKey): Flow<AiPiece> = channelFlow {
        var tokensIn = 0
        var tokensOut = 0
        var stopReason: String? = null
        var hasEnded = false
        val headers = Claude.headers(key) + mapOf(
            "content-type" to "application/json",
            "anthropic-beta" to "server-side-fallback-2026-07-01",
        )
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
                    "error" -> throw AiException(Claude.problem(event.error?.type))
                }
            }
        } catch (e: IOException) {
            throw AiException(AiProblem.NoConnection, e)
        }
        when {
            answer.status != 200 -> throw AiException(Claude.problem(answer.status))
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
        // If Claude's safety check stops a story by mistake, another Claude model tells it.
        put("fallbacks", "default")
        put("system", prompt.rules)
        putJsonArray("messages") {
            addJsonObject {
                put("role", "user")
                put("content", "${prompt.material}\n\n${prompt.task}")
            }
        }
    }.toString()

    /** The answer comes as lines like `data: {...}`. Others only repeat the type or are empty. */
    private fun read(line: String): Event? {
        if (!line.startsWith(DATA)) return null
        return try {
            json.decodeFromString<Event>(line.removePrefix(DATA))
        } catch (e: IllegalArgumentException) {
            throw AiException(AiProblem.Unclear, e)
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
    private data class Error(val type: String? = null)

    private companion object {
        const val DATA = "data:"

        /** Far more than a story needs, because Claude's own thinking counts too. */
        const val MAX_TOKENS = 8000
        val json = Json {
            ignoreUnknownKeys = true
            coerceInputValues = true
        }
    }
}
