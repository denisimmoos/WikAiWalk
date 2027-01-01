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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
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
import app.wikaiwalk.ui.Pill
import app.wikaiwalk.ui.RoundButton
import app.wikaiwalk.ui.SmallText
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.launch

/** What the user can do with the other articles that were read for an answer. */
class TopicActions(
    val onTell: (ReadArticle) -> Unit,
    val onOpen: (ReadArticle) -> Unit,
    val onPause: () -> Unit,
    val onResume: () -> Unit,
    val onRepeat: () -> Unit,
    val onStop: () -> Unit,
)

/** What was asked and answered about a place, in place of its text. */
@Composable
fun QuestionSection(place: String, state: QuestionState, onAsk: (String) -> Unit, onStop: () -> Unit, onAddSearchKey: () -> Unit, onReport: ((Exchange) -> Unit)? = null, @StringRes example: Int = R.string.question_example, topics: TopicActions? = null, notices: @Composable () -> Unit = {}) {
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
        LaunchedEffect(state) { if (state.talk.isNotEmpty()) newest.bringIntoView(Rect(0f, -underButtons, 1f, MORE_THAN_A_SCREEN)) }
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
            if (exchange.answer.isNotBlank()) Text(exchange.answer.trim())
            val isTopic = exchange.topic != null
            // Below a story they are offered once more, as long as nothing newer is there.
            if (exchange.articles.isNotEmpty() && (!isTopic || index == state.talk.lastIndex && state.phase == AnswerPhase.None)) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SmallText(stringResource(if (isTopic) R.string.topic_next else if (topics == null) R.string.question_read else R.string.question_articles))
                    for (article in exchange.articles) {
                        if (topics == null || article.article == null) ArticleLink(article) else ArticleButton(article, article.article?.key in state.heard, topics)
                    }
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
        notices()
        if (state.phase == AnswerPhase.Telling && topics != null) {
            if (state.topicPhase == TopicPhase.Preparing) SmallText(stringResource(R.string.story_preparing, state.topic?.title.orEmpty()))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (state.topicPhase == TopicPhase.Speaking) Pill(stringResource(R.string.story_pause), topics.onPause)
                if (state.topicPhase == TopicPhase.Paused) Pill(stringResource(R.string.story_resume), topics.onResume, color = Brand.Yellow)
                if (state.topicPhase != TopicPhase.Preparing) Pill(stringResource(R.string.story_repeat), topics.onRepeat)
                Pill(stringResource(R.string.topic_stop), topics.onStop)
            }
        } else if (state.phase != AnswerPhase.None) {
            Pill(stringResource(R.string.question_stop), onStop)
        } else if (state.talk.isNotEmpty() && state.problem == null) {
            SmallText(stringResource(R.string.disclaimer))
            ReportLine(stringResource(R.string.question_again), R.string.report_answer, onReport?.let { { it(state.talk.last()) } })
        }
    }
}

/** The guide tells the article. The small button opens it in Wikipedia. */
@Composable
private fun ArticleButton(article: ReadArticle, isHeard: Boolean, topics: TopicActions) = Row(
    horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically,
) {
    val heard = stringResource(R.string.places_heard)
    Surface(
        { topics.onTell(article) },
        Modifier.weight(1f).minimumInteractiveComponentSize().semantics { if (isHeard) stateDescription = heard },
        shape = RoundedCornerShape(22.dp),
        color = if (isHeard) Brand.Bubble else Brand.YellowSoft,
        contentColor = Brand.Navy,
    ) {
        Row(Modifier.heightIn(min = 44.dp).padding(horizontal = 14.dp, vertical = 8.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
            Icon(painterResource(if (isHeard) R.drawable.ic_check else R.drawable.ic_listen), contentDescription = null, Modifier.size(20.dp))
            Text(article.title, style = MaterialTheme.typography.titleSmall)
        }
    }
    RoundButton(R.drawable.ic_website, stringResource(R.string.topic_open, article.title), { topics.onOpen(article) }, color = Brand.Bubble, iconColor = Brand.Navy)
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
                    .putExtra(RecognizerIntent.EXTRA_LANGUAGE, androidLanguageOf(language)),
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
