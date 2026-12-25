package app.wikaiwalk.voice

import android.content.ActivityNotFoundException
import android.content.Intent
import android.speech.RecognizerIntent
import android.util.Log
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import app.wikaiwalk.R
import app.wikaiwalk.ai.problemText
import app.wikaiwalk.core.voice.AnswerPhase
import app.wikaiwalk.core.voice.QuestionState
import app.wikaiwalk.core.voice.StoryState

/** One button interrupts the story for a question, typed or spoken. After the answer, the story goes on. */
@Composable
fun QuestionSection(
    story: StoryState,
    state: QuestionState,
    language: String,
    onListen: () -> Unit,
    onCancel: () -> Unit,
    onAsk: (String) -> Unit,
) {
    val article = state.article ?: return
    if (story !is StoryState.Speaking && story !is StoryState.Paused && story !is StoryState.Finished) return
    var question by rememberSaveable(article.key) { mutableStateOf("") }
    var isOpen by rememberSaveable(article.key) { mutableStateOf(false) }
    var isDeaf by rememberSaveable { mutableStateOf(false) }
    // The phone's own dialog listens, so this app needs no permission for the microphone.
    val microphone = rememberLauncherForActivityResult(StartActivityForResult()) { result ->
        val heard = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
        // The user sees the words first and can change them. The story waits until then.
        if (!heard.isNullOrBlank()) question = heard
    }
    val focus = LocalFocusManager.current
    fun send() {
        if (question.isBlank()) return
        focus.clearFocus()
        onAsk(question)
        question = ""
        isOpen = false
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        for (exchange in state.talk) {
            Text(stringResource(R.string.question_yours, exchange.question))
            if (exchange.answer.isNotEmpty()) Text(exchange.answer)
        }
        if (state.phase == AnswerPhase.Thinking) Text(stringResource(R.string.question_thinking))
        state.problem?.let {
            Text(stringResource(R.string.question_problem) + " " + problemText(it, state.detail, state.service))
        }
        if (state.phase != AnswerPhase.None) {
            OutlinedButton(onCancel) { Text(stringResource(R.string.question_stop)) }
        }
        if (!isOpen) {
            Button({
                isOpen = true
                onListen()
            }) { Text(stringResource(R.string.question_open)) }
            return@Column
        }
        OutlinedTextField(
            value = question,
            onValueChange = { question = it },
            modifier = Modifier.fillMaxWidth(),
            label = { Text(stringResource(R.string.question_label)) },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
            keyboardActions = KeyboardActions(onSend = { send() }),
            maxLines = 4,
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(::send, enabled = question.isNotBlank()) { Text(stringResource(R.string.question_ask)) }
            OutlinedButton({
                isDeaf = false
                try {
                    microphone.launch(
                        Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, language),
                    )
                } catch (e: ActivityNotFoundException) {
                    Log.w("QuestionSection", "This phone can't turn speech into text", e)
                    isDeaf = true
                } catch (e: SecurityException) {
                    Log.w("QuestionSection", "The app for speech refuses", e)
                    isDeaf = true
                }
            }) { Text(stringResource(R.string.question_speak)) }
            OutlinedButton({
                isOpen = false
                onCancel()
            }) { Text(stringResource(R.string.cancel)) }
        }
        if (isDeaf) Text(stringResource(R.string.question_deaf))
    }
}
