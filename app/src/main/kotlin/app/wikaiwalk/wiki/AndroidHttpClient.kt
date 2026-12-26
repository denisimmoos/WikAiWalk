package app.wikaiwalk.wiki

import app.wikaiwalk.core.wiki.HttpAnswer
import app.wikaiwalk.core.wiki.HttpClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

class AndroidHttpClient(private val userAgent: String) : HttpClient {
    override suspend fun get(url: String, headers: Map<String, String>): HttpAnswer {
        val connection = open(url, headers)
        // Reading blocks and can't be cancelled. So it runs on its own, and nobody has to wait for it.
        val reading = CoroutineScope(Dispatchers.IO).async { connecting { wholeAnswer(connection) } }
        try {
            return reading.await()
        } finally {
            // After a whole answer the connection stays open, so the next question to this server is faster.
            if (!reading.isCompleted) {
                reading.cancel()
                CoroutineScope(Dispatchers.IO).launch { connection.disconnect() }
            }
        }
    }

    override suspend fun post(
        url: String,
        headers: Map<String, String>,
        body: String,
        onLine: suspend (String) -> Unit,
    ): HttpAnswer {
        val connection = open(url, headers)
        val lines = Channel<String>(Channel.UNLIMITED)
        // Reading blocks and can't be cancelled. So it runs on its own, and nobody has to wait for it.
        val reading = CoroutineScope(Dispatchers.IO).async {
            try {
                connecting {
                    connection.doOutput = true
                    connection.outputStream.use { it.write(body.encodeToByteArray()) }
                    if (connection.responseCode != 200) return@async wholeAnswer(connection)
                    connection.inputStream.bufferedReader().use { reader ->
                        while (true) lines.send(reader.readLine() ?: break)
                    }
                    HttpAnswer(200, "")
                }
            } finally {
                lines.close()
            }
        }
        try {
            for (line in lines) onLine(line)
            return reading.await()
        } finally {
            if (!reading.isCompleted) {
                reading.cancel()
                CoroutineScope(Dispatchers.IO).launch { connection.disconnect() }
            }
        }
    }

    private fun open(url: String, headers: Map<String, String>): HttpURLConnection = connecting {
        val connection = URL(url).openConnection() as? HttpURLConnection ?: throw IOException("Not a web address")
        connection.connectTimeout = 10_000
        connection.readTimeout = 20_000
        connection.setRequestProperty("User-Agent", userAgent)
        headers.forEach(connection::setRequestProperty)
        // A redirect would carry the headers, and with them a key, to another server.
        connection.instanceFollowRedirects = headers.isEmpty()
        connection
    }

    private fun wholeAnswer(connection: HttpURLConnection): HttpAnswer {
        val status = connection.responseCode
        val stream = if (status < 400) connection.inputStream else connection.errorStream
        return HttpAnswer(
            status = status,
            body = stream?.use { it.bufferedReader().readText() }.orEmpty(),
            retryAfter = connection.getHeaderField("Retry-After"),
        )
    }
}
