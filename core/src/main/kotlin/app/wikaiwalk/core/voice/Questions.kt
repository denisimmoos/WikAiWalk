package app.wikaiwalk.core.voice

import app.wikaiwalk.core.ai.AiException
import app.wikaiwalk.core.ai.AiProblem
import app.wikaiwalk.core.ai.AiService
import app.wikaiwalk.core.ai.AiStories
import app.wikaiwalk.core.ai.Exchange
import app.wikaiwalk.core.ai.Moment
import app.wikaiwalk.core.ai.ReadArticle
import app.wikaiwalk.core.ai.SearchHelp
import app.wikaiwalk.core.ai.SearchWish
import app.wikaiwalk.core.ai.StoryPiece
import app.wikaiwalk.core.ai.WayOn
import app.wikaiwalk.core.ai.WikiHelp
import app.wikaiwalk.core.search.QuestionSearch
import app.wikaiwalk.core.wiki.Article
import app.wikaiwalk.core.wiki.ArticleSearch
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
    /** The article was not enough, so other articles or the internet are asked right now. */
    val isSearching: Boolean = false,
    /** While [isSearching], that it is other articles of Wikipedia. */
    val isInWikipedia: Boolean = false,
    /** Other articles would have helped, but Wikipedia didn't answer. */
    val isWikipediaFailed: Boolean = false,
    /** Why this search has found nothing. */
    val searchFailure: SearchFailure? = null,
    /** The article was not enough, and there is no key for a search. */
    val isSearchMissing: Boolean = false,
)

data class SearchFailure(val problem: AiProblem, val detail: String?, val service: AiService)

/**
 * Answers questions about the current story. The story waits, and goes on after the answer if it was
 * playing before. What the article doesn't say is looked up in
 * other articles of Wikipedia, and then on the internet. The answers have their own [narrator], so that the story keeps its place.
 */
class Questions(
    private val teller: StoryTeller,
    private val stories: AiStories,
    private val narrator: Narrator,
    private val scope: CoroutineScope,
    private val background: CoroutineContext = EmptyCoroutineContext,
    /** What an internet search has found about the place. */
    private val current: (Article) -> List<String> = { emptyList() },
    /** For what the article doesn't say, and other articles neither. */
    private val search: QuestionSearch? = null,
    /** For what the article doesn't say. It is asked before the internet, because it needs no key. */
    private val more: ArticleSearch? = null,
) {
    private val mutableState = MutableStateFlow(QuestionState())
    val state: StateFlow<QuestionState> = mutableState

    private var work: Job? = null
    private var isStoryWaiting = false

    /** How the guide has last asked for a moment. */
    private var moment: Moment? = null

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
        val nextMoment = Moment.after(moment)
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

        /** With what to search for, when the article doesn't have the answer. */
        suspend fun tell(help: SearchHelp, pages: List<String> = emptyList(), wiki: WikiHelp = WikiHelp.None, articles: List<String> = emptyList()): SearchWish {
            val wish = SearchWish()
            stories.answer(
                article, if (isTold) teller.text else "", before, question, wayOn, current(article), help, pages, wiki, articles, nextMoment,
                said = state.value.talk.last().answer.trim(),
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
            return wish
        }

        /** What was said so far is spoken now, so that the wait isn't silent. */
        fun startSearch(isInWikipedia: Boolean) {
            speak(stream.end(isCut = false))
            mutableState.update { state ->
                val last = state.talk.last()
                val gap = if (last.answer.isBlank()) "" else "\n\n"
                state.copy(isSearching = true, isInWikipedia = isInWikipedia, talk = state.talk.dropLast(1) + last.copy(answer = last.answer.trimEnd() + gap))
            }
        }

        fun found(change: (Exchange) -> Exchange) =
            mutableState.update { it.copy(isSearching = false, isInWikipedia = false, talk = it.talk.dropLast(1) + change(it.talk.last())) }

        try {
            val canSearch = search != null && withContext(background) { search.isReady }
            val help = if (canSearch) SearchHelp.Ready else SearchHelp.Missing
            val wish = tell(help, wiki = if (more != null) WikiHelp.Ready else WikiHelp.None)
            var words = wish.words
            val title = wish.article
            if (title != null && more != null) {
                moment = nextMoment
                startSearch(isInWikipedia = true)
                val read = withContext(background) { more.search(article, title.ifEmpty { question }) }
                found { it.copy(articles = read.articles.map { one -> ReadArticle(one.title, one.url) }) }
                mutableState.update { it.copy(isWikipediaFailed = read.isFailed) }
                words = if (read.articles.isEmpty() && canSearch) {
                    // Asking the AI in between would only cost time and money.
                    words?.ifEmpty { null } ?: "$title $question".trim()
                } else {
                    val second = tell(help, wiki = WikiHelp.Done, articles = read.articles.map { "${it.title}\n${it.text}" })
                    // Once is enough. An AI that wants yet another article gets the internet.
                    second.words ?: second.article?.let { "$it $question" }
                }
            }
            if (words != null && canSearch) {
                startSearch(isInWikipedia = false)
                val found = search.search(article, words.ifEmpty { question })
                // Only what the answer is from is shown.
                found { it.copy(pages = found.pages.map { page -> page.url }, foundAtMillis = found.foundAtMillis, articles = emptyList()) }
                mutableState.update { state ->
                    state.copy(searchFailure = found.failure?.let { SearchFailure(it.problem, it.detail, found.service ?: AiService.Tavily) })
                }
                val last = tell(SearchHelp.Done, found.pages.map { "${it.url}\n${it.title}\n${it.text}" })
                // Nothing more can be searched, so a wish instead of an answer would be silence.
                if (!last.hasText) throw AiException(AiProblem.NoAnswer)
            } else if (words != null) {
                mutableState.update { it.copy(isSearchMissing = !it.isWikipediaFailed) }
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
            mutableState.update { it.copy(isSearching = false, isInWikipedia = false) }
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
        mutableState.update { it.copy(phase = AnswerPhase.None, isSearching = false, isInWikipedia = false) }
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
