package app.wikaiwalk.wiki

import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.IOException
import java.net.InetSocketAddress
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

@RunWith(RobolectricTestRunner::class)
class AndroidHttpClientTest {
    private val agents = mutableListOf<String?>()
    private val received = mutableListOf<String>()
    private val canGoOn = CountDownLatch(1)
    private val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
        createContext("/") { exchange ->
            agents += exchange.requestHeaders.getFirst("User-Agent")
            val tooMany = exchange.requestURI.path == "/429"
            if (tooMany) exchange.responseHeaders.add("Retry-After", "26")
            val body = "Größe".toByteArray()
            exchange.sendResponseHeaders(if (tooMany) 429 else 200, body.size.toLong())
            exchange.responseBody.use { it.write(body) }
        }
        createContext("/story") { exchange ->
            received += exchange.requestBody.bufferedReader().readText() + exchange.requestHeaders.getFirst("x-api-key")
            exchange.sendResponseHeaders(200, 0)
            exchange.responseBody.use { stream ->
                stream.write("one\n".toByteArray())
                stream.flush()
                canGoOn.await(20, TimeUnit.SECONDS)
                stream.write("two\n".toByteArray())
            }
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
    fun stop() {
        canGoOn.countDown()
        server.stop(0)
    }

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
    fun `the answer to a post arrives line by line`() = runBlocking {
        val lines = mutableListOf<String>()
        val answer = client.post("$address/story", mapOf("x-api-key" to "not-a-real-key"), "Größe ") {
            lines += it
            canGoOn.countDown() // The server sends the second line only now.
        }
        assertEquals(listOf("one", "two"), lines)
        assertEquals(200, answer.status)
        assertEquals(listOf("Größe not-a-real-key"), received)
        assertEquals("Größe", client.post("$address/429", emptyMap(), "") { error("No lines") }.body)
    }

    @Test
    fun `cancelling ends a request that is still waiting`() = runBlocking {
        val first = CompletableDeferred<Unit>()
        val request = launch(Dispatchers.Default) {
            client.post("$address/story", emptyMap(), "") { first.complete(Unit) }
        }
        first.await()
        withTimeout(5000) { request.cancelAndJoin() }
    }

    @Test
    fun `no server, no address`() {
        server.stop(0)
        assertFailsWith<IOException> { runBlocking { client.get("$address/ok") } }
        assertFailsWith<IOException> { runBlocking { client.get("not an address") } }
        assertFailsWith<IOException> { runBlocking { client.get("file:///etc/hosts") } }
        // Android itself calls this one an IllegalArgumentException.
        val broken = mapOf("x-api-key" to "two\nlines")
        assertFailsWith<IOException> { runBlocking { client.get("$address/ok", broken) } }
        assertFailsWith<IOException> { runBlocking { client.post("$address/ok", broken, "") { } } }
    }
}
