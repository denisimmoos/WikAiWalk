package app.wikaiwalk.voice

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.wikaiwalk.R
import app.wikaiwalk.core.voice.StoryProblem
import app.wikaiwalk.core.voice.StoryState
import app.wikaiwalk.ui.Message
import app.wikaiwalk.ui.MessageAction
import java.util.Locale

// Binary fractions, so that adding steps stays exact.
private const val SPEED_STEP = 0.125f
private const val SLOWEST = 0.5f
private const val FASTEST = 2f

@Composable
fun StorySection(
    state: StoryState,
    speed: Float,
    isTour: Boolean,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onRepeat: () -> Unit,
    onNext: () -> Unit,
    onStop: () -> Unit,
    onSpeed: (Float) -> Unit,
    onInstallVoice: () -> Unit,
) {
    when (state) {
        StoryState.Idle, is StoryState.Finished -> Unit
        is StoryState.Failed -> Failure(state, onInstallVoice)
        is StoryState.About -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val title = when (state) {
                is StoryState.Speaking -> R.string.story_speaking
                is StoryState.Paused -> R.string.story_paused
                else -> R.string.story_preparing
            }
            Text(stringResource(title, state.article.title), style = MaterialTheme.typography.titleMedium)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                when (state) {
                    is StoryState.Speaking -> Button(onPause) { Text(stringResource(R.string.story_pause)) }
                    is StoryState.Paused -> Button(onResume) { Text(stringResource(R.string.story_resume)) }
                    else -> Unit
                }
                if (state !is StoryState.Preparing) {
                    OutlinedButton(onRepeat) { Text(stringResource(R.string.story_repeat)) }
                }
                if (isTour) {
                    OutlinedButton(onNext) { Text(stringResource(R.string.story_next)) }
                } else {
                    OutlinedButton(onStop) { Text(stringResource(R.string.story_stop)) }
                }
            }
            Text(stringResource(R.string.story_speed, speed))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton({ onSpeed(speed - SPEED_STEP) }, enabled = speed > SLOWEST) {
                    Text(stringResource(R.string.story_slower))
                }
                OutlinedButton({ onSpeed(speed + SPEED_STEP) }, enabled = speed < FASTEST) {
                    Text(stringResource(R.string.story_faster))
                }
            }
        }
    }
}

@Composable
private fun Failure(state: StoryState.Failed, onInstallVoice: () -> Unit) {
    when (state.problem) {
        StoryProblem.NoText -> Message(
            stringResource(R.string.story_no_text_title, state.article.title),
            stringResource(R.string.story_no_text),
        )
        StoryProblem.NoVoice -> Message(
            stringResource(R.string.story_no_voice_title),
            stringResource(R.string.story_no_voice, Locale.forLanguageTag(state.article.language).displayLanguage),
            MessageAction(stringResource(R.string.story_install_voice), onInstallVoice),
        )
        StoryProblem.VoiceFailed -> Message(
            stringResource(R.string.story_voice_failed_title),
            stringResource(R.string.story_voice_failed),
        )
    }
    if (state.text.isNotEmpty()) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(state.article.title, style = MaterialTheme.typography.titleMedium)
            for (paragraph in state.text) Text(paragraph)
        }
    }
}
