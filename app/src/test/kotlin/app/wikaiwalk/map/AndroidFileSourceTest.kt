package app.wikaiwalk.map

import app.wikaiwalk.core.map.FakeFileSource
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.IOException
import java.net.InetSocketAddress
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

@RunWith(RobolectricTestRunner::class)
class AndroidFileSourceTest {
    private val asked = mutableListOf<List<String?>>()
    private val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
        createContext("/tile") { exchange ->
            val etag = exchange.requestHeaders.getFirst("If-None-Match")
            asked += listOf(exchange.requestHeaders.getFirst("User-Agent"), exchange.requestHeaders.getFirst("Referer"), etag)
            exchange.responseHeaders.add("ETag", "\"abc\"")
            exchange.responseHeaders.add("Cache-Control", "max-age=600, stale-while-revalidate=5")
            if (etag == null) {
                exchange.sendResponseHeaders(200, FakeFileSource.PICTURE.size.toLong())
                exchange.responseBody.write(FakeFileSource.PICTURE)
            } else {
                exchange.sendResponseHeaders(304, -1)
            }
            exchange.close()
        }
        start()
    }
    private val address = "http://127.0.0.1:${server.address.port}"
    private val source = AndroidFileSource("WikAiWalk/test (contact)")

    @After
    fun stop() = server.stop(0)

    @Test
    fun `names the app and follows the caching rules of the server`() = runBlocking {
        val first = source.get("$address/tile", null)
        assertContentEquals(FakeFileSource.PICTURE, first.bytes)
        assertEquals("\"abc\"" to 600L, first.etag to first.maxAgeSeconds)
        assertEquals(304, source.get("$address/tile", first.etag).status)
        assertEquals(listOf(listOf("WikAiWalk/test (contact)", null, null), listOf("WikAiWalk/test (contact)", null, "\"abc\"")), asked)
    }

    @Test
    fun `an error is an answer too`() = runBlocking {
        assertEquals(404, source.get("$address/nothing", null).status)
    }

    @Test
    fun `whatever goes wrong is a missing connection`() {
        assertFailsWith<IOException> { runBlocking { source.get("not an address", null) } }
        assertFailsWith<IOException> { runBlocking { source.get("$address/tile", "two\nlines") } }
    }
}
