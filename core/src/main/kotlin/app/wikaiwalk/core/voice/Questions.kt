package app.wikaiwalk.core.voice

import app.wikaiwalk.core.ai.AiException
import app.wikaiwalk.core.ai.AiProblem
import app.wikaiwalk.core.ai.AiService
import app.wikaiwalk.core.ai.AiStories
import app.wikaiwalk.core.ai.Exchange
import app.wikaiwalk.core.ai.SearchHelp
import app.wikaiwalk.core.ai.SearchWish
import app.wikaiwalk.core.ai.StoryPiece
import app.wikaiwalk.core.ai.WayOn
import app.wikaiwalk.core.search.QuestionSearch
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
import kotlinx.coroutines.withContext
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
    /** The article was not enough, so the internet is asked right now. */
    val isSearching: Boolean = false,
    /** Why this search has found nothing. */
    val searchFailure: SearchFailure? = null,
    /** The article was not enough, and there is no key for a search. */
    val isSearchMissing: Boolean = false,
)

data class SearchFailure(val problem: AiProblem, val detail: String?, val service: AiService)

/**
 * Answers questions about the current story. The story waits, and goes on after the answer if it was
 * playing before. What the article doesn't say is searched on the internet. The answers have their own [narrator], so that the story keeps its place.
 */
class Questions(
    private val teller: StoryTeller,
    private val stories: AiStories,
    private val narrator: Narrator,
    private val scope: CoroutineScope,
    private val background: CoroutineContext = EmptyCoroutineContext,
    /** What an internet search has found about the place. */
    private val current: (Article) -> List<String> = { emptyList() },
    /** For what the article doesn't say. */
    private val search: QuestionSearch? = null,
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
        if (teller.state.value.let { it is StoryState.Speaking || it is StoryState.Preparing }) {
            isStoryWaiting = true
            teller.interrupt()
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
            val isOver = answer(article, before, asked)
            mutableState.update { it.copy(phase = AnswerPhase.None) }
            if (isOver && isStoryWaiting) {
                isStoryWaiting = false
                teller.finish()
            } else {
                goOn()
            }
        }
    }

    /** True when the answer has said goodbye, and the story has nothing more to tell. */
    private suspend fun answer(article: Article, before: List<Exchange>, question: String): Boolean {
        val stream = SpeakableStream()
        val isTold = (teller.state.value as? StoryState.About)?.article?.key == article.key
        val parts = Channel<String>(Channel.UNLIMITED)
        var language = article.language
        var isOver = false
        val title = (teller.state.value as? StoryState.About)?.article?.title
        val wayOn = when {
            !isStoryWaiting -> WayOn.Nothing
            isTold -> teller.wayOn()
            else -> title?.let(WayOn::GoesBack) ?: WayOn.Nothing
        }

        fun speak(new: List<String>) {
            if (new.isEmpty()) return
            new.forEach(parts::trySend)
            if (state.value.phase == AnswerPhase.Speaking) return
            mutableState.update { it.copy(phase = AnswerPhase.Speaking) }
            narrator.play(Story(article, language, parts.receiveAsFlow()))
        }

        fun write(text: String) {
            if (text.isEmpty()) return
            mutableState.update { it.copy(talk = it.talk.dropLast(1) + it.talk.last().run { copy(answer = answer + text) }) }
            speak(stream.add(text))
        }

        /** The words to search for, when the article doesn't have the answer. */
        suspend fun tell(help: SearchHelp, pages: List<String> = emptyList()): String? {
            val wish = SearchWish()
            stories.answer(
                article, if (isTold) teller.text else "", before, question, wayOn, current(article), help, pages,
            ) { teller.plain(article) }.flowOn(background).collect { piece ->
                when (piece) {
                    is StoryPiece.Start -> {
                        language = piece.language
                        mutableState.update { it.copy(talk = it.talk.dropLast(1) + it.talk.last().copy(writer = piece.writer)) }
                    }
                    is StoryPiece.Text -> write(wish.add(piece.text))
                    is StoryPiece.End -> write(wish.end())
                }
            }
            isOver = wayOn is WayOn.Ends && wish.isOver
            return wish.words
        }

        try {
            val canSearch = search != null && withContext(background) { search.isReady }
            val words = tell(if (canSearch) SearchHelp.Ready else SearchHelp.Missing)
            if (words != null && canSearch) {
                // What was said so far is spoken now, so that the wait isn't silent.
                speak(stream.end(isCut = false))
                mutableState.update { it.copy(isSearching = true) }
                val found = search.search(article, words.ifEmpty { question })
                mutableState.update { state ->
                    val last = state.talk.last()
                    val gap = if (last.answer.isBlank()) "" else "\n\n"
                    state.copy(
                        talk = state.talk.dropLast(1) +
                            last.copy(answer = last.answer.trimEnd() + gap, pages = found.pages.map { it.url }, foundAtMillis = found.foundAtMillis),
                        searchFailure = found.failure?.let { SearchFailure(it.problem, it.detail, found.service ?: AiService.Tavily) },
                    )
                }
                tell(SearchHelp.Done, found.pages.map { "${it.url}\n${it.title}\n${it.text}" })
            } else if (words != null) {
                mutableState.update { it.copy(isSearchMissing = true) }
            }
            speak(stream.end(isCut = false))
        } catch (e: AiException) {
            speak(stream.end(isCut = true))
            mutableState.update { it.copy(problem = e.problem, detail = e.detail, service = stories.service) }
        } catch (_: WikiException) {
            // An older story can be there without its article.
            mutableState.update { it.copy(problem = AiProblem.NoConnection, service = stories.service) }
        } finally {
            parts.close()
            mutableState.update { it.copy(isSearching = false) }
        }
        // Without a voice, the answer is still on the screen.
        if (state.value.phase == AnswerPhase.Speaking) {
            narrator.state.first { it is NarratorState.Finished || it is NarratorState.Failed || it is NarratorState.Idle }
        }
        return isOver && state.value.problem == null
    }

    private fun silence() {
        work?.cancel()
        work = null
        narrator.stop()
        mutableState.update { it.copy(phase = AnswerPhase.None, isSearching = false) }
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
