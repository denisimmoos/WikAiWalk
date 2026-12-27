package app.wikaiwalk.core.legal

class FakeReportSender : ReportSender {
    val reports = mutableListOf<Report>()
    var isWorking = true

    override suspend fun send(report: Report): Boolean {
        reports += report
        return isWorking
    }
}
