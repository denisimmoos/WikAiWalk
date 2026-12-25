package app.wikaiwalk.core.settings

import app.wikaiwalk.core.map.Download
import app.wikaiwalk.core.map.FakeFileSource
import app.wikaiwalk.core.wiki.FakeHttpClient
import app.wikaiwalk.core.wiki.HttpAnswer
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AddressCheckTest {
    private val http = FakeHttpClient()
    private val files = FakeFileSource()
    private val check = AddressCheck(http, files)

    private suspend fun wiki(answer: HttpAnswer?): AddressProblem? {
        http.add(answer)
        return check.check(DataSource.Wiki, "https://{language}.wiki.example/api", "de")
    }

    private suspend fun map(answer: Download?): AddressProblem? {
        files.answer = answer
        return check.check(DataSource.Map, "https://map.example/{z}/{x}/{y}.png?key=1", "de")
    }

    @Test
    fun `a wiki must be able to search nearby`() = runTest {
        assertNull(wiki(HttpAnswer(200, """{"batchcomplete":true,"query":{"geosearch":[]}}""")))
        assertTrue(http.requests.single().startsWith("https://de.wiki.example/api?action=query&"))
        val unknown = """{"batchcomplete":true,"warnings":{"query":{"warnings":"Unrecognized value"}}}"""
        for (body in listOf(unknown, "<html>Welcome</html>", "", "[]", """{"query":[]}""")) {
            assertEquals(AddressProblem.WrongAnswer, wiki(HttpAnswer(200, body)), body)
        }
        assertEquals(AddressProblem.WrongAnswer, wiki(HttpAnswer(404, "")))
        assertEquals(AddressProblem.Busy, wiki(HttpAnswer(429, "")))
        assertEquals(AddressProblem.Busy, wiki(HttpAnswer(503, "")))
        assertEquals(AddressProblem.NoConnection, wiki(null))
    }

    @Test
    fun `a map must give a picture`() = runTest {
        assertNull(map(Download(200, FakeFileSource.PICTURE)))
        assertEquals("https://map.example/0/0/0.png?key=1", files.requests.single().first)
        assertEquals(AddressProblem.WrongAnswer, map(Download(200, "<html>".encodeToByteArray())))
        assertEquals(AddressProblem.WrongAnswer, map(Download(403, ByteArray(0))))
        assertEquals(AddressProblem.NoConnection, map(null))
    }

    @Test
    fun `typing errors are found without asking anybody`() = runTest {
        for (address in listOf("", "wikipedia", "http://{language}.wikipedia.org/w/api.php", "https://", "https:// x.org", "file:///etc")) {
            assertEquals(AddressProblem.NotAnAddress, check.check(DataSource.Wiki, address, "en"), address)
        }
        assertEquals(AddressProblem.PlaceholderMissing, check.check(DataSource.Map, "https://map.example/{z}/{x}.png", "en"))
        assertTrue(http.requests.isEmpty() && files.requests.isEmpty())
    }

    @Test
    fun `the usual addresses pass the check`() = runTest {
        http.add(HttpAnswer(200, """{"query":{"geosearch":[]}}"""))
        for (source in DataSource.entries) assertNull(check.check(source, source.usualAddress, "en"))
    }
}
