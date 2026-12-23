package app.wikaiwalk.core.wiki

import java.io.IOException

data class HttpAnswer(val status: Int, val body: String, val retryAfter: String? = null)

interface HttpClient {
    /** Gives every answer of the server back, also errors. Throws only when there is no answer. */
    @Throws(IOException::class)
    suspend fun get(url: String, headers: Map<String, String> = emptyMap()): HttpAnswer

    /**
     * Hands over the answer line by line while it arrives, if the status is 200. The body in the
     * result is empty then. Cancelling ends the connection.
     */
    @Throws(IOException::class)
    suspend fun post(
        url: String,
        headers: Map<String, String>,
        body: String,
        onLine: suspend (String) -> Unit,
    ): HttpAnswer
}
