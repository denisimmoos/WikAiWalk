package app.wikaiwalk.core.ai

import app.wikaiwalk.core.wiki.HttpClient
import java.io.IOException

enum class KeyResult { Works, Refused, NotAllowed, Unpaid, TooManyRequests, ServiceDown, NoConnection, Unclear }

/** Finds out if a service accepts a key. */
fun interface KeyTest {
    suspend fun test(key: ApiKey): KeyResult
}

/** Asks for the list of models. That needs a valid key, but no AI has to write anything. */
class ClaudeKeyTest(private val http: HttpClient) : KeyTest {
    override suspend fun test(key: ApiKey): KeyResult {
        val status = try {
            http.get(ADDRESS, mapOf("x-api-key" to key.secret, "anthropic-version" to VERSION)).status
        } catch (_: IOException) {
            return KeyResult.NoConnection
        }
        return when (status) {
            200 -> KeyResult.Works
            401 -> KeyResult.Refused
            402 -> KeyResult.Unpaid
            403 -> KeyResult.NotAllowed
            429 -> KeyResult.TooManyRequests
            in 500..599 -> KeyResult.ServiceDown
            else -> KeyResult.Unclear
        }
    }

    companion object {
        const val ADDRESS = "https://api.anthropic.com/v1/models?limit=1"
        const val VERSION = "2026-10-21"
    }
}
