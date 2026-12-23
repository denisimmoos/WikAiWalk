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
import app.wikaiwalk.ai.KeysViewModel
import app.wikaiwalk.core.ai.AiProblem
import app.wikaiwalk.core.voice.AiState
import app.wikaiwalk.core.voice.StoryProblem
import app.wikaiwalk.core.voice.StoryState
import app.wikaiwalk.settings.SpeedButtons
import app.wikaiwalk.ui.Message
import app.wikaiwalk.ui.MessageAction
import java.util.Locale

@Composable
fun StorySection(
    state: StoryState,
    ai: AiState,
    speed: Float,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onRepeat: () -> Unit,
    onStop: () -> Unit,
    onSpeed: (Float) -> Unit,
    onOpenKey: () -> Unit,
    onInstallVoice: () -> Unit,
) {
    ai.problem?.let { AiMessage(it, isCut = ai.isRetold, onOpenKey) }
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
                OutlinedButton(onStop) { Text(stringResource(R.string.story_stop)) }
            }
            if (ai.isRetold) Text(retoldText(ai))
            Text(stringResource(R.string.story_speed, speed))
            SpeedButtons(speed, onSpeed)
        }
    }
}

/** The numbers are for testing: how soon the voice starts, and what a story costs. */
@Composable
private fun retoldText(ai: AiState): String {
    val source = stringResource(R.string.story_retold)
    val usage = ai.usage ?: return source
    if (ai.isSaved) return source + " " + stringResource(R.string.story_saved)
    return source + " " + stringResource(R.string.story_numbers, (ai.firstWordsMillis ?: 0) / 1000f, usage.tokensIn, usage.tokensOut)
}

@Composable
private fun AiMessage(problem: AiProblem, isCut: Boolean, onOpenKey: () -> Unit) {
    val service = KeysViewModel.SERVICE.title
    val reason = stringResource(
        when (problem) {
            AiProblem.NoKey -> R.string.ai_no_key
            AiProblem.KeyLost -> R.string.key_lost_text
            AiProblem.Refused -> R.string.key_refused
            AiProblem.NotAllowed -> R.string.key_not_allowed
            AiProblem.Unpaid -> R.string.key_unpaid
            AiProblem.TooManyRequests -> R.string.key_too_many
            AiProblem.ServiceDown -> R.string.key_service_down
            AiProblem.NoConnection -> R.string.ai_no_connection
            AiProblem.TooSlow -> R.string.ai_too_slow
            AiProblem.NoAnswer -> R.string.ai_no_answer
            AiProblem.Unclear -> R.string.ai_unclear
        },
        service,
    )
    val isAboutKey = problem in setOf(AiProblem.NoKey, AiProblem.KeyLost, AiProblem.Refused, AiProblem.NotAllowed)
    Message(
        stringResource(if (isCut) R.string.ai_cut_title else R.string.ai_plain_title),
        reason + " " + stringResource(if (isCut) R.string.ai_cut_text else R.string.ai_plain_text),
        if (isAboutKey) MessageAction(stringResource(R.string.ai_open_key), onOpenKey) else null,
    )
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
            stringResource(R.string.story_no_voice, Locale.forLanguageTag(state.language).displayLanguage),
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
