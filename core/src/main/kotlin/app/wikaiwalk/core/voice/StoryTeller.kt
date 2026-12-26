package app.wikaiwalk.core.voice

import app.wikaiwalk.core.Clock
import app.wikaiwalk.core.ai.AiException
import app.wikaiwalk.core.ai.AiProblem
import app.wikaiwalk.core.ai.AiService
import app.wikaiwalk.core.ai.AiStories
import app.wikaiwalk.core.ai.GuideSources
import app.wikaiwalk.core.ai.StoryDetails
import app.wikaiwalk.core.ai.StoryPiece
import app.wikaiwalk.core.ai.Usage
import app.wikaiwalk.core.settings.Profile
import app.wikaiwalk.core.translate.ArticleTranslation
import app.wikaiwalk.core.wiki.Article
import app.wikaiwalk.core.wiki.ArticleTexts
import app.wikaiwalk.core.wiki.WikiException
import app.wikaiwalk.core.wiki.WikiProblem
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.EmptyCoroutineContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

enum class StoryProblem {
    NoText,
    NoVoice,
    VoiceFailed,

    /** The AI can't help, and the user doesn't want the plain article. [AiState] has the cause. */
    NoAi,
}

sealed interface StoryState {
    data object Idle : StoryState

    sealed interface About : StoryState {
        val article: Article
    }

    /** Getting the text, or waiting for the first words. */
    data class Preparing(override val article: Article) : About
    data class Speaking(override val article: Article) : About
    data class Paused(override val article: Article) : About
    data class Finished(override val article: Article) : About

    /** [text] is there to be read on the screen, if it was found. It is in [language]. */
    data class Failed(
        override val article: Article,
        val problem: StoryProblem,
        val text: List<String>,
        val language: String = article.language,
    ) : About
}

/** How the AI is doing with the current story. */
data class AiState(
    /** False for the plain article. */
    val isRetold: Boolean = false,
    /** For whom it is retold. */
    val profile: Profile? = null,
    /** Why the plain article is read, or why the story ends early. */
    val problem: AiProblem? = null,
    /** What the AI service says about the [problem]. */
    val detail: String? = null,
    /** Which AI service has the [problem]. */
    val service: AiService = AiService.Claude,
    /** False when the same problem was already there for the story before. A short line is enough then. */
    val isNews: Boolean = false,
    val isSaved: Boolean = false,
    val firstWordsMillis: Long? = null,
    val usage: Usage? = null,
    /** The guide tells about a place without an article, so there is no plain article either. */
    val isGuide: Boolean = false,
    val sources: GuideSources? = null,
    /** The language of the plain article, when it is translated for the user. */
    val translatedFrom: String? = null,
    /** Opening hours, prices and the like in full. The voice only sums them up. */
    val details: List<String> = emptyList(),
)

/**
 * Lets the AI retell an article, makes the text speakable and lets the [narrator] read it, while
 * the rest is still being written. When the AI can't help, the plain article is read.
 */
class StoryTeller(
    private val texts: ArticleTexts,
    private val stories: AiStories,
    private val narrator: Narrator,
    private val clock: Clock,
    private val scope: CoroutineScope,
    private val background: CoroutineContext = EmptyCoroutineContext,
    private val readsPlainArticle: () -> Boolean = { true },
    /** Starts with the story, and says something current at its end. The story never waits for it. */
    private val ending: suspend (Article) -> String? = { null },
    /** A story that is already there, so the AI isn't asked again. */
    private val ready: suspend (Article) -> Flow<StoryPiece>? = { null },
    /** For an article in another language than the user's. Null when it is read as it is. */
    private val translation: suspend (Article) -> ArticleTranslation? = { null },
) {
    private val mutableState = MutableStateFlow<StoryState>(StoryState.Idle)
    val state: StateFlow<StoryState> = mutableState

    private val mutableAi = MutableStateFlow(AiState())
    val ai: StateFlow<AiState> = mutableAi

    /** A cause that stays the same is told once, and again after a story that worked. */
    private val told = mutableSetOf<AiProblem>()
    private var work: Job? = null
    private var guide: (() -> Flow<StoryPiece>)? = null

    /** What the current story says, as far as it is known. */
    var text: String = ""
        private set

    private val mutableParts = MutableStateFlow(emptyList<String>())

    /** What is read aloud, also when it is the plain article. It grows while the story is written. */
    val parts: StateFlow<List<String>> = mutableParts

    private val mutableOriginals = MutableStateFlow(emptyList<String>())

    /** The same [parts] before they were translated. Empty when they were not. */
    val originals: StateFlow<List<String>> = mutableOriginals

    /** The number of the one of the [parts] that is spoken now. */
    val part: StateFlow<Int> get() = narrator.part

    fun progress(): Float = narrator.progress()

    /** With a [guide], its story is told instead of the article. */
    fun tell(article: Article, guide: (() -> Flow<StoryPiece>)? = null) {
        // Straight to the new story, without a moment of Idle in which the service would end.
        silence()
        this.guide = guide
        mutableAi.value = AiState(isGuide = guide != null)
        mutableState.value = StoryState.Preparing(article)
        val tapped = clock.nowMillis()
        work = scope.launch {
            try {
                retell(article, tapped)
            } catch (_: WikiException) {
                mutableState.value = StoryState.Failed(article, StoryProblem.NoText, emptyList())
            }
        }
    }

    /** The same once more, for the profile of now. The user has asked for it, so an old problem is news again. */
    fun tellAgain() {
        told.clear()
        (state.value as? StoryState.About)?.let { tell(it.article, guide) }
    }

    /** The AI writes faster than the voice speaks, so the parts wait in [parts] and the request ends soon. */
    private suspend fun CoroutineScope.retell(article: Article, tapped: Long) {
        val stream = SpeakableStream()
        val details = StoryDetails()
        val parts = Channel<String>(Channel.UNLIMITED)
        val text = MutableStateFlow(emptyList<String>())
        var language = article.language
        val guide = guide
        // The guide has searched itself.
        val last = async { if (guide == null) ending(article) else null }

        fun speak(new: List<String>) {
            if (new.isEmpty()) return
            val isFirst = text.value.isEmpty()
            text.value += new
            mutableParts.value = text.value
            this@StoryTeller.text = text.value.joinToString(" ")
            new.forEach(parts::trySend)
            if (!isFirst) return
            mutableAi.update { it.copy(isRetold = true) }
            narrator.play(Story(article, language, parts.receiveAsFlow()))
            launch { follow(article, language, text, tapped) }
        }

        try {
            (guide?.invoke() ?: ready(article) ?: stories.tell(article) { plain(article) }).flowOn(background).collect { piece ->
                when (piece) {
                    is StoryPiece.Start -> {
                        language = piece.language
                        mutableAi.update { it.copy(isSaved = piece.isSaved, profile = piece.profile, sources = piece.sources) }
                    }
                    is StoryPiece.Text -> {
                        speak(stream.add(details.add(piece.text)))
                        if (details.lines.isNotEmpty()) mutableAi.update { it.copy(details = details.lines) }
                    }
                    is StoryPiece.End -> {
                        speak(stream.add(details.end()))
                        speak(stream.end(isCut = false))
                        if (text.value.isEmpty()) throw AiException(AiProblem.NoAnswer)
                        told.clear()
                        mutableAi.update { it.copy(usage = piece.usage) }
                    }
                }
            }
            // The voice is still busy with the story.
            withTimeoutOrNull(LONGEST_ENDING_WAIT_MILLIS) { last.await() }?.let { speak(SpeakableText.parts(listOf(it))) }
        } catch (e: AiException) {
            if (text.value.isEmpty()) {
                if (guide == null && readsPlainArticle()) return readPlain(article, e, tapped)
                // Silence always says why, or it would look like a broken app.
                mutableAi.value = AiState(problem = e.problem, detail = e.detail, service = stories.service, isNews = true, isGuide = guide != null)
                mutableState.value = StoryState.Failed(article, StoryProblem.NoAi, emptyList())
                return
            }
            // Too late for the plain article. The good sentences are still spoken.
            speak(stream.end(isCut = true))
            mutableAi.update { it.copy(problem = e.problem, detail = e.detail, service = stories.service, isNews = true) }
        } finally {
            parts.close()
        }
    }

    private suspend fun CoroutineScope.readPlain(article: Article, failure: AiException, tapped: Long) {
        mutableAi.value = AiState(problem = failure.problem, detail = failure.detail, service = stories.service, isNews = told.add(failure.problem))
        val paragraphs = plain(article)
        text = "" // The questions get the whole article anyway.
        val originals = SpeakableText.parts(paragraphs)
        val translation = translation(article)
        val first = translation?.of(originals.first())
        if (translation == null || first == null) return play(article, article.language, originals, tapped)
        mutableAi.update { it.copy(translatedFrom = translation.from) }
        mutableOriginals.value = originals
        val parts = Channel<String>(Channel.UNLIMITED)
        mutableParts.value = listOf(first)
        parts.trySend(first)
        narrator.play(Story(article, translation.to, parts.receiveAsFlow()))
        launch { follow(article, translation.to, mutableParts, tapped) }
        // The voice is slower than the translator. A part that fails is read as it is, so nothing is left out.
        for (original in originals.drop(1)) {
            val part = translation.of(original) ?: original
            mutableParts.value += part
            parts.trySend(part)
        }
        parts.close()
    }

    private suspend fun play(article: Article, language: String, parts: List<String>, tapped: Long) {
        mutableParts.value = parts
        narrator.play(Story(article, language, parts.asFlow()))
        follow(article, language, mutableParts, tapped)
    }

    /** An empty article is the same to the user as one that can't be reached. */
    internal suspend fun plain(article: Article): List<String> =
        withContext(background) { SpeakableText.article(texts.of(article)) }
            .ifEmpty { throw WikiException(WikiProblem.BadAnswer) }

    private suspend fun follow(article: Article, language: String, text: StateFlow<List<String>>, tapped: Long) {
        combine(narrator.state, text) { state, words ->
            if (state is NarratorState.Speaking && mutableAi.value.firstWordsMillis == null) {
                mutableAi.update { it.copy(firstWordsMillis = clock.nowMillis() - tapped) }
            }
            when (state) {
                NarratorState.Idle -> StoryState.Idle
                is NarratorState.Preparing -> StoryState.Preparing(article)
                is NarratorState.Speaking -> StoryState.Speaking(article)
                is NarratorState.Paused -> StoryState.Paused(article)
                is NarratorState.Finished -> StoryState.Finished(article)
                is NarratorState.Failed -> StoryState.Failed(
                    article,
                    if (state.reason == VoiceResult.NoVoice) StoryProblem.NoVoice else StoryProblem.VoiceFailed,
                    words,
                    language,
                )
            }
        }.collect { mutableState.value = it }
    }

    fun pause() = narrator.pause()

    fun resume() = narrator.resume()

    fun repeat() = narrator.repeat()

    fun stop() {
        silence()
        mutableState.value = StoryState.Idle
    }

    private fun silence() {
        work?.cancel()
        work = null
        mutableAi.value = AiState()
        text = ""
        mutableParts.value = emptyList()
        mutableOriginals.value = emptyList()
        narrator.stop()
    }

    private companion object {
        const val LONGEST_ENDING_WAIT_MILLIS = 15_000L
    }
}
