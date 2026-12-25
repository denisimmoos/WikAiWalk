package app.wikaiwalk.voice

import android.content.ActivityNotFoundException
import android.content.Intent
import android.speech.RecognizerIntent
import android.util.Log
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import app.wikaiwalk.R
import app.wikaiwalk.ai.problemText
import app.wikaiwalk.core.voice.AnswerPhase
import app.wikaiwalk.core.voice.QuestionState
import app.wikaiwalk.ui.Brand
import app.wikaiwalk.ui.Message
import app.wikaiwalk.ui.Pill
import app.wikaiwalk.ui.RoundButton
import app.wikaiwalk.ui.SmallText
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.launch

/** What was asked and answered about a place, in place of its text. */
@Composable
fun QuestionSection(place: String, state: QuestionState, onAsk: (String) -> Unit, onStop: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(stringResource(R.string.question_about, place), Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineSmall)
        if (state.talk.isEmpty()) {
            SmallText(stringResource(R.string.question_hint))
            val example = stringResource(R.string.question_example)
            Pill(example, { onAsk(example) })
        }
        for (exchange in state.talk) {
            val description = stringResource(R.string.question_yours, exchange.question)
            Text(
                exchange.question,
                Modifier.align(Alignment.End).padding(start = 48.dp)
                    .background(Brand.BlueSoft, RoundedCornerShape(16.dp, 16.dp, 4.dp, 16.dp)).padding(horizontal = 14.dp, vertical = 10.dp)
                    .semantics { contentDescription = description },
                color = Brand.Navy,
            )
            if (exchange.answer.isNotEmpty()) Text(exchange.answer)
        }
        if (state.phase == AnswerPhase.Thinking) SmallText(stringResource(R.string.question_thinking))
        state.problem?.let {
            Message(stringResource(R.string.question_problem), problemText(it, state.detail, state.service))
        }
        if (state.phase != AnswerPhase.None) {
            Pill(stringResource(R.string.question_stop), onStop)
        } else if (state.talk.isNotEmpty() && state.problem == null) {
            SmallText(stringResource(R.string.question_again))
        }
    }
}

/** Typed or spoken. The story waits as soon as the user begins. */
@Composable
fun QuestionField(place: String, language: String, onBegin: () -> Unit, onAsk: (String) -> Unit) {
    var question by rememberSaveable(place) { mutableStateOf("") }
    var isDeaf by rememberSaveable { mutableStateOf(false) }
    // The phone's own dialog listens, so this app needs no permission for the microphone.
    val microphone = rememberLauncherForActivityResult(StartActivityForResult()) { result ->
        val heard = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
        // The user sees the words first and can change them.
        if (!heard.isNullOrBlank()) question = heard
    }
    val focus = LocalFocusManager.current
    fun send() {
        if (question.isBlank()) return
        focus.clearFocus()
        onAsk(question)
        question = ""
    }
    fun speak() {
        isDeaf = false
        onBegin()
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
    }

    Column(Modifier.padding(start = 20.dp, end = 20.dp, bottom = 12.dp), Arrangement.spacedBy(4.dp)) {
        if (isDeaf) SmallText(stringResource(R.string.question_deaf))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = question,
                onValueChange = {
                    if (question.isEmpty() && it.isNotEmpty()) onBegin()
                    question = it
                },
                modifier = Modifier.weight(1f),
                placeholder = { Text(stringResource(R.string.question_label)) },
                shape = RoundedCornerShape(28.dp),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = { send() }),
                maxLines = 3,
            )
            if (question.isBlank()) {
                RoundButton(R.drawable.ic_microphone, stringResource(R.string.question_speak), ::speak, color = Brand.Red, size = 56.dp)
            } else {
                RoundButton(R.drawable.ic_send, stringResource(R.string.question_ask), ::send, color = Brand.Navy, size = 56.dp)
            }
        }
    }
}
