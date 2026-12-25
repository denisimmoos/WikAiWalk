package app.wikaiwalk.core.voice

import app.wikaiwalk.core.ai.AiException
import app.wikaiwalk.core.ai.AiProblem
import app.wikaiwalk.core.ai.AiService
import app.wikaiwalk.core.ai.AiStories
import app.wikaiwalk.core.ai.Exchange
import app.wikaiwalk.core.ai.StoryPiece
import app.wikaiwalk.core.wiki.Article
import app.wikaiwalk.core.wiki.WikiException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.EmptyCoroutineContext

enum class AnswerPhase { None, Thinking, Speaking }

data class QuestionState(
    /** What the talk is about. Without one, nothing can be asked. */
    val article: Article? = null,
    /** The last answer may still be growing. */
    val talk: List<Exchange> = emptyList(),
    val phase: AnswerPhase = AnswerPhase.None,
    /** Why the last question has no answer, or only a part of one. */
    val problem: AiProblem? = null,
    val detail: String? = null,
    val service: AiService = AiService.Claude,
)

/**
 * Answers questions about the current story. The story waits, and goes on after the answer if it was
 * playing before. The answers have their own [narrator], so that the story keeps its place.
 */
class Questions(
    private val teller: StoryTeller,
    private val stories: AiStories,
    private val narrator: Narrator,
    private val scope: CoroutineScope,
    private val background: CoroutineContext = EmptyCoroutineContext,
    /** What an internet search has found about the place. */
    private val current: (Article) -> List<String> = { emptyList() },
) {
    private val mutableState = MutableStateFlow(QuestionState())
    val state: StateFlow<QuestionState> = mutableState

    private var work: Job? = null
    private var isStoryWaiting = false

    /** What the last story was about. */
    private var told: String? = null

    init {
        scope.launch {
            teller.state.collect { story ->
                val article = (story as? StoryState.About)?.article
                if (article?.key != told) {
                    told = article?.key
                    // A talk belongs to one place. It may have begun before the story.
                    stop()
                    if (article?.key != state.value.article?.key) mutableState.value = QuestionState(article)
                } else if (story is StoryState.Speaking) {
                    // The user has let the story go on, so nothing else may speak.
                    stop()
                }
            }
        }
    }

    /** The user wants to ask about this place, also when no story is told, or one about another place. */
    fun open(article: Article) {
        if (article.key != state.value.article?.key) {
            val wasWaiting = isStoryWaiting
            stop()
            isStoryWaiting = wasWaiting
            mutableState.value = QuestionState(article)
        }
        listen()
    }

    /** Before the user speaks. Follow it with [ask] or [cancel]. */
    fun listen() {
        silence()
        if (teller.state.value is StoryState.Speaking) {
            isStoryWaiting = true
            teller.pause()
        }
    }

    /** No question after all, or no more of the answer. */
    fun cancel() {
        silence()
        goOn()
    }

    /** Nothing may go on. */
    fun stop() {
        isStoryWaiting = false
        silence()
    }

    fun ask(question: String) {
        val article = state.value.article ?: return
        val asked = question.trim().take(LONGEST_QUESTION)
        if (asked.isEmpty()) return cancel()
        listen()
        val before = state.value.talk.filter { it.answer.isNotEmpty() }
        mutableState.value = QuestionState(article, before + Exchange(asked, ""), AnswerPhase.Thinking)
        work = scope.launch {
            answer(article, before, asked)
            mutableState.update { it.copy(phase = AnswerPhase.None) }
            goOn()
        }
    }

    private suspend fun answer(article: Article, before: List<Exchange>, question: String) {
        val stream = SpeakableStream()
        val isTold = (teller.state.value as? StoryState.About)?.article?.key == article.key
        val parts = Channel<String>(Channel.UNLIMITED)
        var language = article.language

        fun speak(new: List<String>) {
            if (new.isEmpty()) return
            new.forEach(parts::trySend)
            if (state.value.phase == AnswerPhase.Speaking) return
            mutableState.update { it.copy(phase = AnswerPhase.Speaking) }
            narrator.play(Story(article, language, parts.receiveAsFlow()))
        }

        try {
            stories.answer(article, if (isTold) teller.text else "", before, question, goesOn = isStoryWaiting && isTold, current(article)) { teller.plain(article) }.flowOn(background).collect { piece ->
                when (piece) {
                    is StoryPiece.Start -> language = piece.language
                    is StoryPiece.Text -> {
                        mutableState.update { it.copy(talk = it.talk.dropLast(1) + Exchange(question, it.talk.last().answer + piece.text)) }
                        speak(stream.add(piece.text))
                    }
                    is StoryPiece.End -> speak(stream.end(isCut = false))
                }
            }
        } catch (e: AiException) {
            speak(stream.end(isCut = true))
            mutableState.update { it.copy(problem = e.problem, detail = e.detail, service = stories.service) }
        } catch (_: WikiException) {
            // An older story can be there without its article.
            mutableState.update { it.copy(problem = AiProblem.NoConnection, service = stories.service) }
        } finally {
            parts.close()
        }
        // Without a voice, the answer is still on the screen.
        if (state.value.phase == AnswerPhase.Speaking) {
            narrator.state.first { it is NarratorState.Finished || it is NarratorState.Failed || it is NarratorState.Idle }
        }
    }

    private fun silence() {
        work?.cancel()
        work = null
        narrator.stop()
        mutableState.update { it.copy(phase = AnswerPhase.None) }
    }

    private fun goOn() {
        if (!isStoryWaiting) return
        isStoryWaiting = false
        teller.resume()
    }

    private companion object {
        const val LONGEST_QUESTION = 1000
    }
}
