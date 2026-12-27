package app.wikaiwalk.legal

import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import app.wikaiwalk.BuildConfig
import app.wikaiwalk.R
import app.wikaiwalk.WikAiWalkApplication
import app.wikaiwalk.core.legal.Report
import app.wikaiwalk.core.legal.ReportReason
import app.wikaiwalk.core.legal.ReportSender
import app.wikaiwalk.ui.BigButton
import app.wikaiwalk.ui.Brand
import app.wikaiwalk.ui.ChoiceCard
import app.wikaiwalk.ui.SmallText
import app.wikaiwalk.ui.TitledSheet
import kotlinx.coroutines.launch

/** A report before it is sent. It survives turning the phone. */
class ReportViewModel(private val sender: ReportSender?) : ViewModel() {
    val isPossible get() = sender != null

    /** What the open sheet is about. */
    var report by mutableStateOf<Report?>(null)
        private set
    var isSending by mutableStateOf(false)
        private set
    var hasFailed by mutableStateOf(false)
        private set

    fun open(isAnswer: Boolean, text: String, place: String, writer: String) {
        hasFailed = false
        report = Report(isAnswer, ReportReason.Facts, text.trim(), place, writer, BuildConfig.VERSION_NAME)
    }

    fun choose(reason: ReportReason) {
        report = report?.copy(reason = reason)
    }

    fun close() {
        if (!isSending) report = null
    }

    fun send(onSent: () -> Unit) {
        val ready = report ?: return
        if (isSending || sender == null) return
        isSending = true
        hasFailed = false
        viewModelScope.launch {
            try {
                hasFailed = !sender.send(ready)
            } finally {
                isSending = false
            }
            if (hasFailed) return@launch
            report = null
            onSent()
        }
    }

    companion object {
        val Factory = viewModelFactory { initializer { ReportViewModel((this[APPLICATION_KEY] as WikAiWalkApplication).reportSender) } }
    }
}

private class ReasonTexts(@param:StringRes val title: Int, @param:StringRes val text: Int)

private fun textsOf(reason: ReportReason) = when (reason) {
    ReportReason.Facts -> ReasonTexts(R.string.report_facts, R.string.report_facts_text)
    ReportReason.Hurtful -> ReasonTexts(R.string.report_hurtful, R.string.report_hurtful_text)
    ReportReason.Unsuitable -> ReasonTexts(R.string.report_unsuitable, R.string.report_unsuitable_text)
    ReportReason.Other -> ReasonTexts(R.string.report_other, R.string.report_other_text)
}

@Composable
fun ReportSheet(model: ReportViewModel, onSent: () -> Unit) {
    val report = model.report ?: return
    TitledSheet(stringResource(if (report.isAnswer) R.string.report_answer else R.string.report_story), model::close) {
        Text(stringResource(R.string.report_question), style = MaterialTheme.typography.titleSmall)
        for (reason in ReportReason.entries) {
            val texts = textsOf(reason)
            ChoiceCard(stringResource(texts.title), stringResource(texts.text), report.reason == reason) { model.choose(reason) }
        }
        SmallText(stringResource(if (report.isAnswer) R.string.report_note_answer else R.string.report_note_story))
        if (model.hasFailed) {
            Text(
                stringResource(R.string.report_failed),
                Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                color = Brand.RedText,
                style = MaterialTheme.typography.bodySmall,
            )
        }
        BigButton(
            stringResource(if (model.isSending) R.string.one_moment else R.string.report_send),
            { model.send(onSent) },
            Modifier.fillMaxWidth(),
            Brand.Yellow,
            Brand.Navy,
            enabled = !model.isSending,
        )
    }
}

/** Small and grey, at the end of a line of small text. Null for [onReport] shows only the line. */
@Composable
fun ReportLine(text: String, @StringRes label: Int, onReport: (() -> Unit)?) = Row(
    Modifier.fillMaxWidth(),
    Arrangement.spacedBy(12.dp),
    Alignment.CenterVertically,
) {
    SmallText(text, Modifier.weight(1f))
    if (onReport == null) return@Row
    Row(
        Modifier.clickable(onClickLabel = stringResource(label), role = Role.Button, onClick = onReport).heightIn(min = 48.dp).padding(horizontal = 6.dp),
        Arrangement.spacedBy(5.dp),
        Alignment.CenterVertically,
    ) {
        Icon(painterResource(R.drawable.ic_report), contentDescription = null, Modifier.size(14.dp), tint = Brand.SecondText)
        SmallText(stringResource(R.string.report))
    }
}
