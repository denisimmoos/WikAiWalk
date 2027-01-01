package app.wikaiwalk.voice

import android.content.ActivityNotFoundException
import android.content.Intent
import android.speech.RecognizerIntent
import android.util.Log
import androidx.annotation.StringRes
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.withLink
import androidx.compose.ui.unit.dp
import app.wikaiwalk.R
import app.wikaiwalk.ai.problemText
import app.wikaiwalk.core.ai.Exchange
import app.wikaiwalk.core.ai.ReadArticle
import app.wikaiwalk.core.voice.AnswerPhase
import app.wikaiwalk.core.voice.QuestionState
import app.wikaiwalk.core.voice.TopicPhase
import app.wikaiwalk.core.wiki.androidLanguageOf
import app.wikaiwalk.legal.ReportLine
import app.wikaiwalk.search.Source
import app.wikaiwalk.ui.Brand
import app.wikaiwalk.ui.Message
import app.wikaiwalk.ui.OnHold
import app.wikaiwalk.ui.Pill
import app.wikaiwalk.ui.RoundButton
import app.wikaiwalk.ui.SmallText
import app.wikaiwalk.wiki.FoundArticles
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.launch

/** What the user can do with the other articles that were read for an answer. */
class TopicActions(
    val onTell: (ReadArticle) -> Unit,
    val onOpen: (ReadArticle) -> Unit,
    val onRepeat: () -> Unit,
    val onStop: () -> Unit,
)

/** What was asked and answered about a place, in place of its text. */
@Composable
fun QuestionSection(place: String, state: QuestionState, /** How often the user has touched the screen. */ touches: Int, onAsk: (String) -> Unit, onStop: () -> Unit, onAddSearchKey: () -> Unit, onReport: ((Exchange) -> Unit)? = null, @StringRes example: Int = R.string.question_example, topics: TopicActions? = null, notices: @Composable () -> Unit = {}) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(stringResource(R.string.question_about, place), Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineSmall)
        if (state.talk.isEmpty()) {
            SmallText(stringResource(R.string.question_hint))
            val example = stringResource(example)
            Pill(example, { onAsk(example) })
        }
        val newest = remember { BringIntoViewRequester() }
        // As the answer grows, its question moves up until it is at the top. Then there is most room to read.
        val underButtons = with(LocalDensity.current) { 28.dp.toPx() }
        // Whoever scrolls wants to read something else, so it stays where it is until the next question.
        val before = remember(state.talk.size) { touches }
        LaunchedEffect(state) { if (state.talk.isNotEmpty() && touches == before) newest.bringIntoView(Rect(0f, -underButtons, 1f, MORE_THAN_A_SCREEN)) }
        for ((index, exchange) in state.talk.withIndex()) {
            val description = stringResource(R.string.question_yours, exchange.question)
            Text(
                exchange.question,
                Modifier.align(Alignment.End).padding(start = 48.dp)
                    .then(if (index == state.talk.lastIndex) Modifier.bringIntoViewRequester(newest) else Modifier)
                    .background(Brand.BlueSoft, RoundedCornerShape(16.dp, 16.dp, 4.dp, 16.dp)).padding(horizontal = 14.dp, vertical = 10.dp)
                    .semantics { contentDescription = description },
                color = Brand.Navy,
            )
            if (exchange.topic != null && index == state.talk.lastIndex && state.phase == AnswerPhase.Telling && topics != null) TopicControls(state, topics)
            if (exchange.answer.isNotBlank()) Text(exchange.answer.trim())
            val isTopic = exchange.topic != null
            // Below a story they are offered once more, as long as nothing newer is there.
            if (exchange.articles.isNotEmpty() && (!isTopic || index == state.talk.lastIndex && state.phase == AnswerPhase.None)) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    val (told, linked) = exchange.articles.partition { topics != null && it.article != null }
                    if (topics != null && told.isNotEmpty()) FoundArticles("$place $index", told, state.heard, topics.onTell, topics.onOpen)
                    if (linked.isNotEmpty()) SmallText(stringResource(R.string.question_read))
                    for (article in linked) ArticleLink(article)
                }
            }
            if (exchange.pages.isNotEmpty()) {
                Column {
                    SmallText(stringResource(R.string.question_pages))
                    for (url in exchange.pages) Source(url, exchange.foundAtMillis)
                }
            }
        }
        if (state.isSearching) {
            SmallText(stringResource(if (state.isInWikipedia) R.string.question_in_wikipedia else R.string.search_running))
        } else if (state.phase == AnswerPhase.Thinking) {
            SmallText(stringResource(R.string.question_thinking))
        }
        if (state.isWikipediaFailed) SmallText(stringResource(R.string.question_wikipedia_failed))
        state.searchFailure?.let {
            SmallText(stringResource(R.string.search_failed) + " " + problemText(it.problem, it.detail, it.service))
        }
        if (state.isSearchMissing) {
            SmallText(stringResource(R.string.question_no_search))
            Pill(stringResource(R.string.search_add_key), onAddSearchKey)
        }
        state.problem?.let {
            Message(stringResource(R.string.question_problem), problemText(it, state.detail, state.service))
        }
        state.says?.let { Text(it) }
        notices()
        // A story has its buttons above its long text, but not when a newer question stands below it.
        if (state.phase == AnswerPhase.Telling && topics != null) {
            if (state.talk.lastOrNull()?.topic == null) TopicControls(state, topics)
        } else if (state.phase != AnswerPhase.None) {
            if (state.says == null) Pill(stringResource(R.string.question_stop), onStop)
        } else if (state.talk.isNotEmpty() && state.problem == null) {
            SmallText(stringResource(R.string.disclaimer))
            ReportLine(stringResource(R.string.question_again), R.string.report_answer, onReport?.let { { it(state.talk.last()) } })
        }
    }
}

/** The round button above the panel has the pause. */
@Composable
private fun TopicControls(state: QuestionState, topics: TopicActions) = Column {
    if (state.topicPhase == TopicPhase.Preparing) SmallText(stringResource(R.string.story_preparing, state.topic?.title.orEmpty()))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (state.topicPhase != TopicPhase.Preparing) Pill(stringResource(R.string.story_repeat), topics.onRepeat)
        Pill(stringResource(R.string.topic_stop), topics.onStop)
    }
}

@Composable
private fun ArticleLink(article: ReadArticle) = Text(
    buildAnnotatedString { withLink(LinkAnnotation.Url(article.url)) { append(article.title) } },
    color = MaterialTheme.colorScheme.primary,
    style = MaterialTheme.typography.bodySmall,
)

private const val MORE_THAN_A_SCREEN = 10_000f

/** Typed or spoken. The story waits as soon as the user begins. */
@Composable
fun QuestionField(place: String, language: String, onWriting: (Boolean) -> Unit, onBegin: () -> Unit, onAsk: (String) -> Unit) {
    var question by rememberSaveable(place) { mutableStateOf("") }
    var isDeaf by rememberSaveable { mutableStateOf(false) }
    var isListening by rememberSaveable { mutableStateOf(false) }
    /** What is spoken now comes after the words that are there, and doesn't replace them. */
    var isAdding by rememberSaveable { mutableStateOf(false) }
    // The phone's own dialog listens, so this app needs no permission for the microphone.
    val microphone = rememberLauncherForActivityResult(StartActivityForResult()) { result ->
        isListening = false
        val heard = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
        // The user sees the words first and can change them. Without new ones, the old ones stay.
        if (!heard.isNullOrBlank()) question = if (isAdding && question.isNotBlank()) "${question.trim()} $heard" else heard
    }
    // Also before the first letter, and while the microphone of the keyboard listens.
    val isKeyboardOpen = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    val isWriting = isListening || isKeyboardOpen || question.isNotBlank()
    DisposableEffect(isWriting) {
        onWriting(isWriting)
        onDispose { onWriting(false) }
    }
    val focus = LocalFocusManager.current
    fun send() {
        if (question.isBlank()) return
        focus.clearFocus()
        onAsk(question)
        question = ""
    }
    fun speak(adds: Boolean) {
        isAdding = adds
        isDeaf = false
        onBegin()
        isListening = true
        try {
            microphone.launch(
                Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                    .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    .putExtra(RecognizerIntent.EXTRA_LANGUAGE, androidLanguageOf(language)),
            )
        } catch (e: ActivityNotFoundException) {
            Log.w("QuestionSection", "This phone can't turn speech into text", e)
            isListening = false
            isDeaf = true
        } catch (e: SecurityException) {
            Log.w("QuestionSection", "The app for speech refuses", e)
            isListening = false
            isDeaf = true
        }
    }

    Column(Modifier.padding(start = 20.dp, end = 20.dp, bottom = 12.dp), Arrangement.spacedBy(4.dp)) {
        if (isDeaf) SmallText(stringResource(R.string.question_deaf)) else if (question.isNotBlank()) SmallText(stringResource(R.string.question_speak_hint))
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
            // Both stay where they are, so that words that were misunderstood can be spoken again (Denis).
            val hasWords = question.isNotBlank()
            RoundButton(
                R.drawable.ic_microphone, stringResource(if (hasWords) R.string.question_speak_again else R.string.question_speak), { speak(adds = false) },
                color = Brand.Red, size = 56.dp, onHold = if (hasWords) OnHold(stringResource(R.string.question_speak_more)) { speak(adds = true) } else null,
            )
            RoundButton(
                R.drawable.ic_send, stringResource(R.string.question_ask), ::send,
                color = if (hasWords) Brand.Navy else Brand.Track, iconColor = if (hasWords) Color.White else Brand.FieldBorder, size = 56.dp, enabled = hasWords,
            )
        }
    }
}
