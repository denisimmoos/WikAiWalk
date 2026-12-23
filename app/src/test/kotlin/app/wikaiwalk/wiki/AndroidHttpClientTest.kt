package app.wikaiwalk.wiki

import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.IOException
import java.net.InetSocketAddress
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

@RunWith(RobolectricTestRunner::class)
class AndroidHttpClientTest {
    private val agents = mutableListOf<String?>()
    private val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
        createContext("/") { exchange ->
            agents += exchange.requestHeaders.getFirst("User-Agent")
            val tooMany = exchange.requestURI.path == "/429"
            if (tooMany) exchange.responseHeaders.add("Retry-After", "26")
            val body = "Größe".toByteArray()
            exchange.sendResponseHeaders(if (tooMany) 429 else 200, body.size.toLong())
            exchange.responseBody.use { it.write(body) }
        }
        createContext("/moved") { exchange ->
            exchange.responseHeaders.add("Location", "/ok")
            exchange.sendResponseHeaders(302, -1)
            exchange.close()
        }
        start()
    }
    private val address = "http://127.0.0.1:${server.address.port}"
    private val client = AndroidHttpClient("WikAiWalk/test (contact)")

    @After
    fun stop() = server.stop(0)

    @Test
    fun `names the app and reads the answer`() = runBlocking {
        val answer = client.get("$address/ok")
        assertEquals(200, answer.status)
        assertEquals("Größe", answer.body)
        assertEquals(listOf<String?>("WikAiWalk/test (contact)"), agents)
    }

    @Test
    fun `an error is an answer too`() = runBlocking {
        val answer = client.get("$address/429")
        assertEquals(429, answer.status)
        assertEquals("26", answer.retryAfter)
    }

    @Test
    fun `a request with a key doesn't follow to another address`() = runBlocking {
        assertEquals(200, client.get("$address/moved").status)
        assertEquals(302, client.get("$address/moved", mapOf("x-api-key" to "not-a-real-key")).status)
    }

    @Test
    fun `no server, no address`() {
        server.stop(0)
        assertFailsWith<IOException> { runBlocking { client.get("$address/ok") } }
        assertFailsWith<IOException> { runBlocking { client.get("not an address") } }
        assertFailsWith<IOException> { runBlocking { client.get("file:///etc/hosts") } }
    }
}
