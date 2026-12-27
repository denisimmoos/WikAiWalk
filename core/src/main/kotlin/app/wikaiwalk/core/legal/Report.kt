package app.wikaiwalk.core.legal

import app.wikaiwalk.core.wiki.HttpClient
import java.io.IOException
import java.net.URLEncoder

enum class ReportReason { Facts, Hurtful, Unsuitable, Other }

/** What the user reports. It has no position, no profile, no key and no question of the user. */
data class Report(
    val isAnswer: Boolean,
    val reason: ReportReason,
    val text: String,
    val place: String,
    /** The service and its model. */
    val writer: String,
    val appVersion: String,
)

interface ReportSender {
    /** False when it surely or maybe has not arrived. */
    suspend fun send(report: Report): Boolean
}

/**
 * Where the reports go: a form on the internet with six [fields], in the order of [FormReportSender.values]. It
 * answers with [receipt] when it has saved the report.
 */
data class ReportForm(val address: String, val fields: List<String>, val receipt: String, val receiver: String) {
    companion object {
        const val FIELDS = 6

        /** Null when it isn't complete. The app then offers no reports. */
        fun of(address: String, fields: String, receipt: String, receiver: String): ReportForm? {
            val names = fields.split(',').map { it.trim() }.filter { it.isNotEmpty() }
            if (!address.startsWith("https://") || names.size != FIELDS || receipt.isBlank() || receiver.isBlank()) return null
            return ReportForm(address.trim(), names, receipt.trim(), receiver.trim())
        }
    }
}

class FormReportSender(private val http: HttpClient, private val form: ReportForm) : ReportSender {
    override suspend fun send(report: Report): Boolean {
        var isReceived = false
        try {
            http.post(form.address, HEADERS, form.fields.zip(values(report)).joinToString("&") { (name, value) -> "${name.encoded()}=${value.encoded()}" }) {
                if (form.receipt in it) isReceived = true
            }
        } catch (_: IOException) {
            // It may have arrived before the connection broke. Twice is better than never.
            return isReceived
        }
        return isReceived
    }

    private fun values(report: Report) = listOf(
        if (report.isAnswer) "Answer" else "Story",
        report.reason.name,
        report.text.take(LONGEST_TEXT),
        report.place,
        report.writer,
        report.appVersion,
    )

    private fun String.encoded() = URLEncoder.encode(this, "UTF-8")

    private companion object {
        val HEADERS = mapOf("Content-Type" to "application/x-www-form-urlencoded; charset=utf-8")

        /** Longer than any story of five minutes. */
        const val LONGEST_TEXT = 20_000
    }
}
