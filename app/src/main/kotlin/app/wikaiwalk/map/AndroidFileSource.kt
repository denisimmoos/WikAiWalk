package app.wikaiwalk.map

import app.wikaiwalk.core.map.Download
import app.wikaiwalk.core.map.FileSource
import app.wikaiwalk.wiki.connecting
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL

/** The connection stays open for the next file, as Android does by itself when an answer is read to its end. */
class AndroidFileSource(private val userAgent: String) : FileSource {
    override suspend fun get(url: String, etag: String?): Download = withContext(Dispatchers.IO) {
        connecting {
            val connection = URL(url).openConnection() as? HttpURLConnection ?: throw IOException("Not a web address")
            connection.connectTimeout = 10_000
            connection.readTimeout = 15_000
            connection.setRequestProperty("User-Agent", userAgent)
            etag?.let { connection.setRequestProperty("If-None-Match", it) }
            val status = connection.responseCode
            val stream = if (status < 400) connection.inputStream else connection.errorStream
            Download(status, stream?.use(::read) ?: ByteArray(0), connection.getHeaderField("ETag"), maxAge(connection))
        }
    }

    /** A wrong address could lead to something endless. */
    private fun read(stream: InputStream): ByteArray {
        val bytes = ByteArrayOutputStream()
        val buffer = ByteArray(16_384)
        while (true) {
            val count = stream.read(buffer)
            if (count < 0) return bytes.toByteArray()
            bytes.write(buffer, 0, count)
            if (bytes.size() > MAX_BYTES) throw IOException("The file is too large")
        }
    }

    private fun maxAge(connection: HttpURLConnection): Long? {
        val asked = connection.getHeaderField("Cache-Control").orEmpty()
        Regex("max-age=(\\d+)").find(asked)?.let { return it.groupValues[1].toLongOrNull() }
        val expires = connection.expiration
        val date = connection.date
        return if (expires > 0 && date > 0) ((expires - date) / 1000).coerceAtLeast(0) else null
    }

    private companion object {
        const val MAX_BYTES = 10_000_000
    }
}
