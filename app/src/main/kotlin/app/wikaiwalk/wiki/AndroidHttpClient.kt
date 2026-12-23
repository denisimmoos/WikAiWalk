package app.wikaiwalk.wiki

import app.wikaiwalk.core.wiki.HttpAnswer
import app.wikaiwalk.core.wiki.HttpClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

class AndroidHttpClient(private val userAgent: String) : HttpClient {
    override suspend fun get(url: String, headers: Map<String, String>): HttpAnswer = withContext(Dispatchers.IO) {
        val connection = URL(url).openConnection() as? HttpURLConnection ?: throw IOException("Not a web address")
        try {
            connection.connectTimeout = 10_000
            connection.readTimeout = 20_000
            connection.setRequestProperty("User-Agent", userAgent)
            headers.forEach(connection::setRequestProperty)
            // A redirect would carry the headers, and with them a key, to another server.
            connection.instanceFollowRedirects = headers.isEmpty()
            val status = connection.responseCode
            val stream = if (status < 400) connection.inputStream else connection.errorStream
            HttpAnswer(
                status = status,
                body = stream?.use { it.bufferedReader().readText() }.orEmpty(),
                retryAfter = connection.getHeaderField("Retry-After"),
            )
        } finally {
            connection.disconnect()
        }
    }
}
