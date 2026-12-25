package app.wikaiwalk.core.map

import java.io.IOException
import java.util.Base64

/** Gives the same answer to everybody. Null means no connection. */
class FakeFileSource(@Volatile var answer: Download? = Download(200, PICTURE)) : FileSource {
    private val mutableRequests = mutableListOf<Pair<String, String?>>()

    /** Addresses with the etag that was sent. */
    val requests: List<Pair<String, String?>> get() = synchronized(mutableRequests) { mutableRequests.toList() }

    override suspend fun get(url: String, etag: String?): Download {
        synchronized(mutableRequests) { mutableRequests += url to etag }
        answerFor?.let { return it(url) ?: throw IOException("No connection") }
        return answer ?: throw IOException("No connection")
    }

    /** Another answer for some addresses. */
    @Volatile var answerFor: ((String) -> Download?)? = null

    companion object {
        /** A PNG with a single point. */
        val PICTURE: ByteArray = Base64.getDecoder().decode(
            "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNk+M9QDwADhgGAWjR9awAAAABJRU5ErkJggg==",
        )
    }
}
