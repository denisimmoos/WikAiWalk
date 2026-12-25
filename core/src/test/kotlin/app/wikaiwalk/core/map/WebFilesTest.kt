package app.wikaiwalk.core.map

import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.test.runTest
import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class WebFilesTest {
    private val folder: File = Files.createTempDirectory("tiles").toFile()
    private val source = FakeFileSource()
    private var now = 1_000_000_000L
    private val day = 24 * 3600 * 1000L
    private fun files(maxBytes: Long = 1_000_000) = WebFiles(source, File(folder, "map"), { now }, maxBytes)

    @AfterTest
    fun clean() {
        folder.deleteRecursively()
    }

    @Test
    fun `a file is kept for 7 days, also after a restart, and then asked for with its etag`() = runTest {
        source.answer = Download(200, FakeFileSource.PICTURE, "abc")
        files().get("a")
        now += 6 * day
        assertContentEquals(FakeFileSource.PICTURE, files().get("a"))
        assertEquals(1, source.requests.size)
        now += 2 * day
        source.answer = Download(304, ByteArray(0))
        assertContentEquals(FakeFileSource.PICTURE, files().get("a"))
        now += 6 * day
        files().get("a")
        assertEquals(listOf("a" to null, "a" to "abc"), source.requests)
    }

    @Test
    fun `the time of the server counts`() = runTest {
        source.answer = Download(200, FakeFileSource.PICTURE, maxAgeSeconds = 60)
        files().get("a")
        now += 59_000
        files().get("a")
        assertEquals(1, source.requests.size)
        now += 2_000
        files().get("a")
        assertEquals(2, source.requests.size)
    }

    @Test
    fun `without a connection an old file is good enough, and the app doesn't ask all the time`() = runTest {
        val files = files()
        files.get("a")
        now += 30 * day
        source.answer = null
        assertContentEquals(FakeFileSource.PICTURE, files.get("a"))
        assertEquals(null, files.get("b"))
        assertEquals(2, source.requests.size)
        now += WebFiles.SHORT_PAUSE_MILLIS
        source.answer = Download(200, FakeFileSource.PICTURE)
        assertContentEquals(FakeFileSource.PICTURE, files.get("b"))
    }

    @Test
    fun `a refusal means a longer pause, a missing file does not`() = runTest {
        val files = files()
        source.answer = Download(404, ByteArray(0))
        assertEquals(null, files.get("a"))
        source.answer = Download(429, ByteArray(0))
        assertEquals(null, files.get("b"))
        assertEquals(null, files.get("c"))
        assertEquals(listOf("a", "b"), source.requests.map { it.first })
        now += WebFiles.LONG_PAUSE_MILLIS
        source.answer = Download(200, "<html>Please log in</html>".encodeToByteArray())
        assertEquals(null, files.get("c"))
        assertEquals(3, source.requests.size)
    }

    @Test
    fun `one server that fails doesn't stop the others`() = runTest {
        val files = files()
        source.answer = null
        assertEquals(null, files.get("https://a.example/1"))
        source.answer = Download(200, FakeFileSource.PICTURE)
        assertEquals(null, files.get("https://a.example/2"))
        assertContentEquals(FakeFileSource.PICTURE, files.get("https://b.example/2"))
    }

    @Test
    fun `a broken file is asked for again`() = runTest {
        val files = files()
        List(8) { async { files.get("a") } }.awaitAll()
        assertTrue(source.requests.size <= 4)
        File(folder, "map").listFiles()!!.forEach { it.writeText("x") }
        assertContentEquals(FakeFileSource.PICTURE, files().get("a"))
    }

    @Test
    fun `the folder doesn't grow without end`() = runTest {
        val files = files(maxBytes = 1000)
        repeat(101) {
            now += 1000
            files.get("$it")
        }
        val left = File(folder, "map").listFiles()!!
        assertTrue(left.sumOf { it.length() } <= 1000 && left.isNotEmpty())
        assertEquals(101, source.requests.size)
        files.get("100")
        assertEquals(101, source.requests.size)
    }
}
