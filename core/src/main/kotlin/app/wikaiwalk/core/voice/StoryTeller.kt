package app.wikaiwalk.core.voice

import app.wikaiwalk.core.Clock
import app.wikaiwalk.core.ai.AiException
import app.wikaiwalk.core.ai.AiProblem
import app.wikaiwalk.core.ai.AiService
import app.wikaiwalk.core.ai.AiStories
import app.wikaiwalk.core.ai.GuideSources
import app.wikaiwalk.core.ai.StoryPiece
import app.wikaiwalk.core.ai.Usage
import app.wikaiwalk.core.ai.WayOn
import app.wikaiwalk.core.settings.Profile
import app.wikaiwalk.core.translate.ArticleTranslation
import app.wikaiwalk.core.wiki.Article
import app.wikaiwalk.core.wiki.ArticleTexts
import app.wikaiwalk.core.wiki.WikiException
import app.wikaiwalk.core.wiki.WikiProblem
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.EmptyCoroutineContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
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
    /** The service and model that wrote the story, for a report. */
    val writer: String = "",
    /** In which one it is written, see [AiStories.manner]. Null for the plain article. */
    val manner: Int? = null,
)

/** A story that waits while another one is told, see [StoryTeller.setAside]. */
class StoryAside internal constructor(
    val article: Article,
    internal val guide: (() -> Flow<StoryPiece>)?,
    /** Null when not all of it was written yet. Then it is told anew. */
    internal val rest: Rest?,
) {
    internal class Rest(
        val teller: Long?,
        val language: String,
        val ai: AiState,
        val text: String,
        val parts: List<String>,
        val originals: List<String>,
        val whole: ToldStory?,
        /** The first of the [parts] that is not heard yet. */
        val from: Int,
    )
}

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
    /** Starts with the story and finds what is current, for the screen. The story never waits for it. */
    private val search: suspend (Article) -> Unit = {},
    /** A story that is already there, so the AI isn't asked again. */
    private val ready: suspend (Article) -> Flow<StoryPiece>? = { null },
    /** For an article in another language than the user's. Null when it is read as it is. */
    private val translation: suspend (Article) -> ArticleTranslation? = { null },
    /** The number of the one who is chosen now. */
    private val profile: () -> Long? = { null },
) {
    private val mutableState = MutableStateFlow<StoryState>(StoryState.Idle)
    val state: StateFlow<StoryState> = mutableState

    private val mutableAi = MutableStateFlow(AiState())
    val ai: StateFlow<AiState> = mutableAi

    /** A cause that stays the same is told once, and again after a story that worked. */
    private val told = mutableSetOf<AiProblem>()
    private var work: Job? = null
    private var guide: (() -> Flow<StoryPiece>)? = null

    /** Tells the current story, also when the user chooses another one meanwhile. */
    private var teller: Long? = null

    /** Before the first words are there, the narrator knows nothing that it could pause. */
    private var isGiven = false
    private var isHeld = false
    private var language = ""

    /** No more [parts] will come. */
    private var isWritten = false

    /** A story that was given up ends a moment later, and must not change what is known about the new one. */
    private var storyNumber = 0

    /** The part that was cut by a question, and the number of the sentence in it. */
    private var cut: Deferred<Pair<Int, Int>>? = null

    /** What the current story says, as far as it is known. */
    var text: String = ""
        private set

    private val mutableParts = MutableStateFlow(emptyList<String>())

    /** What is read aloud, also when it is the plain article. It grows while the story is written. */
    val parts: StateFlow<List<String>> = mutableParts

    private val mutableOriginals = MutableStateFlow(emptyList<String>())

    /** The same [parts] before they were translated. Empty when they were not. */
    val originals: StateFlow<List<String>> = mutableOriginals

    private val mutableWhole = MutableStateFlow<ToldStory?>(null)

    /** The current story, once all of it is there without a problem. */
    val whole: StateFlow<ToldStory?> = mutableWhole

    /** The number of the one of the [parts] that is spoken now. */
    val part: StateFlow<Int> get() = narrator.part

    fun progress(): Float = narrator.progress()

    /** With a [guide], its story is told instead of the article. */
    fun tell(article: Article, guide: (() -> Flow<StoryPiece>)? = null) {
        // Straight to the new story, without a moment of Idle in which the service would end.
        silence()
        this.guide = guide
        teller = profile()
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

    /**
     * What is told now, to go on with it by [goOn] after another story. It goes on with the sentence that is cut now.
     * Follow it with the other story at once. Null when nothing is told.
     */
    fun setAside(): StoryAside? {
        val article = when (val now = state.value) {
            is StoryState.Preparing, is StoryState.Speaking, is StoryState.Paused -> (now as StoryState.About).article
            StoryState.Idle, is StoryState.Finished, is StoryState.Failed -> return null
        }
        if (!isGiven || !isWritten) return StoryAside(article, guide, rest = null)
        var parts = parts.value
        var from = narrator.part.value.coerceIn(0, parts.lastIndex)
        // The originals stand beside their parts, so those can't be divided.
        if (originals.value.isEmpty()) {
            val (heard, left) = SpeakableText.heard(parts[from], narrator.progress())
            if (heard.isNotEmpty()) {
                parts = parts.take(from) + heard + left + parts.drop(from + 1)
                from++
            }
        }
        return StoryAside(article, guide, StoryAside.Rest(teller, language, ai.value, text, parts, originals.value, whole.value, from))
    }

    /** The rest of a story that was [setAside]. */
    fun goOn(story: StoryAside) {
        val rest = story.rest ?: return tell(story.article, story.guide)
        silence()
        guide = story.guide
        teller = rest.teller
        isWritten = true
        text = rest.text
        // Its problem was already told.
        mutableAi.value = rest.ai.copy(isNews = false)
        mutableParts.value = rest.parts
        mutableOriginals.value = rest.originals
        mutableWhole.value = rest.whole
        mutableState.value = StoryState.Preparing(story.article)
        val tapped = clock.nowMillis()
        work = scope.launch {
            give(Story(story.article, rest.language, rest.parts.asFlow()), rest.from)
            follow(story.article, rest.language, mutableParts, tapped)
        }
    }

    /** The user has asked for the next story by itself, so an old problem is news again. */
    internal fun forgetProblems() = told.clear()

    /** The same once more, for the profile of now. The user has asked for it, so an old problem is news again. */
    fun tellAgain() {
        told.clear()
        (state.value as? StoryState.About)?.let { tell(it.article, guide) }
    }

    /** The AI writes faster than the voice speaks, so the parts wait in [parts] and the request ends soon. */
    private suspend fun CoroutineScope.retell(article: Article, tapped: Long) {
        val number = storyNumber
        val stream = SpeakableStream()
        val parts = Channel<String>(Channel.UNLIMITED)
        val text = MutableStateFlow(emptyList<String>())
        var language = article.language
        val guide = guide
        val manner = stories.manner
        // The guide has searched itself.
        if (guide == null) launch { search(article) }

        fun speak(new: List<String>) {
            if (new.isEmpty()) return
            val isFirst = text.value.isEmpty()
            text.value += new
            mutableParts.value = text.value
            this@StoryTeller.text = text.value.joinToString(" ")
            new.forEach(parts::trySend)
            if (!isFirst) return
            mutableAi.update { it.copy(isRetold = true) }
            give(Story(article, language, parts.receiveAsFlow()))
            launch { follow(article, language, text, tapped) }
        }

        try {
            (guide?.invoke() ?: ready(article) ?: stories.tell(article) { plain(article) }).flowOn(background).collect { piece ->
                when (piece) {
                    is StoryPiece.Start -> {
                        language = piece.language
                        mutableAi.update { it.copy(isSaved = piece.isSaved, profile = piece.profile, sources = piece.sources, writer = piece.writer, manner = manner) }
                    }
                    is StoryPiece.Text -> speak(stream.add(piece.text))
                    is StoryPiece.End -> {
                        speak(stream.end(isCut = false))
                        if (text.value.isEmpty()) throw AiException(AiProblem.NoAnswer)
                        told.clear()
                        mutableAi.update { it.copy(usage = piece.usage) }
                        mutableWhole.value = ToldStory.of(article, language, text.value, if (guide == null) StoryOrigin.Retold else StoryOrigin.Guide, profile = teller)
                    }
                }
            }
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
            if (number == storyNumber) isWritten = true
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
        give(Story(article, translation.to, parts.receiveAsFlow()))
        launch { follow(article, translation.to, mutableParts, tapped) }
        // The voice is slower than the translator. A part that fails is read as it is, so nothing is left out.
        for (original in originals.drop(1)) {
            val part = translation.of(original) ?: original
            mutableParts.value += part
            parts.trySend(part)
        }
        parts.close()
        isWritten = true
        mutableWhole.value = ToldStory.of(article, translation.to, mutableParts.value, StoryOrigin.Plain, isTranslated = true, profile = teller)
    }

    private suspend fun play(article: Article, language: String, parts: List<String>, tapped: Long) {
        mutableParts.value = parts
        isWritten = true
        mutableWhole.value = ToldStory.of(article, language, parts, StoryOrigin.Plain, profile = teller)
        give(Story(article, language, parts.asFlow()))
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

    private fun give(story: Story, from: Int = 0) {
        isGiven = true
        language = story.language
        narrator.play(story, from)
        if (isHeld) narrator.pause()
    }

    /** A story that is still being written is written to its end, but waits then. */
    fun pause() {
        if (isGiven) return narrator.pause()
        val waiting = state.value as? StoryState.Preparing ?: return
        isHeld = true
        mutableState.value = StoryState.Paused(waiting.article)
    }

    fun resume() {
        if (isGiven) return narrator.resume()
        val held = state.value as? StoryState.Paused ?: return
        isHeld = false
        mutableState.value = StoryState.Preparing(held.article)
    }

    /** Pauses for a question. Afterwards the story goes on with the beginning of the sentence that is cut now. */
    fun interrupt() {
        // Between two parts, the player may be waiting for the voice.
        val isHeard = state.value is StoryState.Speaking || isHeldByPhone || isGiven && narrator.part.value > 0
        pause()
        cut = if (isHeard) scope.async { narrator.part.value to narrator.backToSentence() } else null
    }

    /** It goes on by itself in a moment, so for a question it is the same as one that speaks. */
    val isHeldByPhone: Boolean get() = isGiven && narrator.isHeldByPhone

    /** Whether the user had heard something of the story before [interrupt]. */
    val wasHeard: Boolean get() = cut != null

    /** After [interrupt], when nothing was asked: goes on exactly where it was cut. */
    fun resumeAtCut() {
        if (isGiven && cut != null) narrator.backToCut()
        resume()
    }

    /** The sentence that was cut by [interrupt], and the one before it. */
    suspend fun lastHeard(): String {
        val (part, sentence) = cut?.await() ?: return ""
        return SpeakableText.sentences(parts.value.getOrElse(part) { "" }).take(sentence + 1).takeLast(2).joinToString(" ")
    }

    /** What comes after the answer, once the story was stopped by [interrupt]. */
    suspend fun wayOn(): WayOn {
        val (part, sentence) = cut?.await() ?: return WayOn.Begins
        val parts = parts.value
        val left = SpeakableText.sentences(parts.getOrElse(part) { "" }).drop(sentence) + parts.drop(part + 1).take(1).flatMap(SpeakableText::sentences)
        return when {
            !isWritten || left.size > 1 -> WayOn.GoesOn(left.firstOrNull())
            left.isEmpty() -> WayOn.Nothing
            else -> WayOn.Ends(left.single())
        }
    }

    /** Leaves out what is left of the story. */
    fun finish() {
        if (isGiven) narrator.finish()
    }

    fun repeat() = narrator.repeat()

    fun stop() {
        silence()
        mutableState.value = StoryState.Idle
    }

    private fun silence() {
        storyNumber++
        work?.cancel()
        work = null
        isGiven = false
        isHeld = false
        isWritten = false
        cut?.cancel()
        cut = null
        mutableAi.value = AiState()
        text = ""
        mutableParts.value = emptyList()
        mutableOriginals.value = emptyList()
        mutableWhole.value = null
        narrator.stop()
    }
}
