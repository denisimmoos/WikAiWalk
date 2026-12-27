package app.wikaiwalk.core.legal

import app.wikaiwalk.core.storage.MemoryTextStore
import app.wikaiwalk.core.wiki.FakeHttpClient
import app.wikaiwalk.core.wiki.HttpAnswer
import java.net.URLDecoder
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LegalTest {
    private val form = assertNotNull(ReportForm.of("https://forms.example/send", "a,b, c,d,e,f", "Report saved", "Example Forms"))
    private val report = Report(isAnswer = false, ReportReason.Hurtful, "Rude & wrong = bad.\nÄ", "Old Bridge", "Claude, a-model", "0.49.0")

    @Test
    fun `consent is asked once, and again when it is broken`() {
        val store = MemoryTextStore()
        assertFalse(Consent(store).isGiven.value)
        Consent(store).give()
        assertTrue(Consent(store).isGiven.value)
        for (broken in listOf("x", "{}", """{"terms":0}""")) {
            store.write(Consent.FILE, broken)
            assertFalse(Consent(store).isGiven.value, broken)
        }
    }

    @Test
    fun `the imprint is complete or not there at all`() {
        assertNull(Provider.of("Name", " ", "mail@example.org", ""))
        assertEquals(Provider("Name", "Street 1", "mail@example.org"), Provider.of(" Name", "Street 1", "mail@example.org ", " "))
    }

    @Test
    fun `a form that isn't complete is no form`() {
        assertNull(ReportForm.of("", "a,b,c,d,e,f", "Saved", "X"))
        assertNull(ReportForm.of("http://forms.example", "a,b,c,d,e,f", "Saved", "X"))
        assertNull(ReportForm.of("https://forms.example", "a,b,c", "Saved", "X"))
        assertNull(ReportForm.of("https://forms.example", "a,b,c,d,e,f", "", "X"))
    }

    @Test
    fun `a report has its six fields, and counts only with a receipt`() = runTest {
        val http = FakeHttpClient(HttpAnswer(200, "<html>\n<p>Report saved.</p>"), HttpAnswer(200, "Please sign in"), HttpAnswer(400, "Report saved"), null)
        val sender = FormReportSender(http, form)
        assertTrue(sender.send(report))
        val fields = http.bodies.single().split('&').associate { it.substringBefore('=') to URLDecoder.decode(it.substringAfter('='), "UTF-8") }
        assertEquals(mapOf("a" to "Story", "b" to "Hurtful", "c" to report.text, "d" to "Old Bridge", "e" to "Claude, a-model", "f" to "0.49.0"), fields)
        repeat(3) { assertFalse(sender.send(report), "try $it") }
    }
}
