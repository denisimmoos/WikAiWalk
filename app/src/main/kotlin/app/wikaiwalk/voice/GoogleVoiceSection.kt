package app.wikaiwalk.voice

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import app.wikaiwalk.R
import app.wikaiwalk.ai.problemText
import app.wikaiwalk.ai.reason
import app.wikaiwalk.core.ai.AiService
import app.wikaiwalk.core.voice.GoogleVoiceFailure

/** Says why the phone's voice reads, while it does. */
@Composable
fun GoogleVoiceProblem(failure: GoogleVoiceFailure) {
    val reason = failure.problem?.let { problemText(it, failure.detail, AiService.GoogleVoice) } ?: stringResource(R.string.google_used_up)
    Text(stringResource(R.string.google_phone_reads) + " " + reason)
}
