package app.wikaiwalk.core.ai

import app.wikaiwalk.core.wiki.HttpClient
import java.io.IOException

/** Finds out if a service accepts a key. Null means that it works. */
fun interface KeyTest {
    suspend fun test(key: ApiKey): AiProblem?
}

/** Asks for the list of models. That needs a valid key, but no AI has to write anything. */
class ClaudeKeyTest(private val http: HttpClient) : KeyTest {
    override suspend fun test(key: ApiKey): AiProblem? = try {
        val status = http.get("${Claude.ADDRESS}/models?limit=1", Claude.headers(key)).status
        if (status == 200) null else Claude.problem(status)
    } catch (_: IOException) {
        AiProblem.NoConnection
    }
}
