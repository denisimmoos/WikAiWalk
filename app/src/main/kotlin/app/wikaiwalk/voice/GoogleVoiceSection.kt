package app.wikaiwalk.voice

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.wikaiwalk.R
import app.wikaiwalk.ai.KeySetting
import app.wikaiwalk.ai.KeysViewModel
import app.wikaiwalk.ai.problemText
import app.wikaiwalk.core.ai.AiService
import app.wikaiwalk.core.voice.GoogleVoiceFailure

/** The key for Google's voice. */
@Composable
fun GoogleVoiceSetting(keys: KeysViewModel, onOpenGuide: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.google_title), style = MaterialTheme.typography.titleMedium)
        KeySetting(keys, profile = null)
        OutlinedButton(onOpenGuide) { Text(stringResource(R.string.google_guide)) }
    }
}

/** Says why the phone's voice reads, while it does. */
@Composable
fun GoogleVoiceProblem(failure: GoogleVoiceFailure) {
    val reason = failure.problem?.let { problemText(it, failure.detail, AiService.GoogleVoice) } ?: stringResource(R.string.google_used_up)
    Text(stringResource(R.string.google_phone_reads) + " " + reason)
}
