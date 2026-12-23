package app.wikaiwalk.core.voice

import app.wikaiwalk.core.wiki.Article
import app.wikaiwalk.core.wiki.ArticleTexts
import app.wikaiwalk.core.wiki.WikiException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.EmptyCoroutineContext

enum class StoryProblem { NoText, NoVoice, VoiceFailed }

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

    /** [text] is there to be read on the screen, if it was found. */
    data class Failed(override val article: Article, val problem: StoryProblem, val text: List<String>) : About
}

enum class StoryLength { Introduction, WholeArticle }

/** Gets the text of an article, makes it speakable and lets the [narrator] read it. */
class StoryTeller(
    private val texts: ArticleTexts,
    private val narrator: Narrator,
    private val scope: CoroutineScope,
    private val background: CoroutineContext = EmptyCoroutineContext,
) {
    private val mutableState = MutableStateFlow<StoryState>(StoryState.Idle)
    val state: StateFlow<StoryState> = mutableState
    private var work: Job? = null

    fun tell(article: Article, length: StoryLength) {
        // Straight to the new story, without a moment of Idle in which the service would end.
        silence()
        mutableState.value = StoryState.Preparing(article)
        work = scope.launch {
            val paragraphs = try {
                withContext(background) { paragraphs(article, length) }
            } catch (_: WikiException) {
                emptyList()
            }
            if (paragraphs.isEmpty()) {
                mutableState.value = StoryState.Failed(article, StoryProblem.NoText, emptyList())
                return@launch
            }
            narrator.play(Story(article, SpeakableText.parts(paragraphs)))
            narrator.state.collect { follow(it, article, paragraphs) }
        }
    }

    private suspend fun paragraphs(article: Article, length: StoryLength): List<String> {
        val text = texts.of(article)
        val introduction = SpeakableText.introduction(text)
        return if (length == StoryLength.Introduction && introduction.isNotEmpty()) introduction else SpeakableText.article(text)
    }

    private fun follow(state: NarratorState, article: Article, text: List<String>) {
        mutableState.value = when (state) {
            NarratorState.Idle -> StoryState.Idle
            is NarratorState.Preparing -> StoryState.Preparing(article)
            is NarratorState.Speaking -> StoryState.Speaking(article)
            is NarratorState.Paused -> StoryState.Paused(article)
            is NarratorState.Finished -> StoryState.Finished(article)
            is NarratorState.Failed -> StoryState.Failed(
                article,
                if (state.reason == VoiceResult.NoVoice) StoryProblem.NoVoice else StoryProblem.VoiceFailed,
                text,
            )
        }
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
        narrator.stop()
    }
}
