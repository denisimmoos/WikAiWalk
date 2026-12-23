package app.wikaiwalk.core.wiki

import java.io.IOException

data class HttpAnswer(val status: Int, val body: String, val retryAfter: String? = null)

interface HttpClient {
    /** Gives every answer of the server back, also errors. Throws only when there is no answer. */
    @Throws(IOException::class)
    suspend fun get(url: String, headers: Map<String, String> = emptyMap()): HttpAnswer
}
