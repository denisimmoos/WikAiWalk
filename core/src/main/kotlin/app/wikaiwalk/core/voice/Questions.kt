package app.wikaiwalk.core.voice

import app.wikaiwalk.core.ai.AiException
import app.wikaiwalk.core.ai.AiProblem
import app.wikaiwalk.core.ai.AiService
import app.wikaiwalk.core.ai.AiStories
import app.wikaiwalk.core.ai.AnswerStep
import app.wikaiwalk.core.ai.AnswerSteps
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
import app.wikaiwalk.core.wiki.FoundArticle
import app.wikaiwalk.core.walk.GuideWords
import app.wikaiwalk.core.walk.TourPhase
import app.wikaiwalk.core.walk.WordsBack
import app.wikaiwalk.core.wiki.WikiException
import app.wikaiwalk.core.wiki.fits
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.EmptyCoroutineContext

enum class AnswerPhase {
    None, Thinking, Speaking,

    /** No answer, but an article that came up in one is told, or waits for the user. See [QuestionState.topicPhase]. */
    Telling,
}

enum class TopicPhase { Preparing, Speaking, Paused }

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
    /** The voice has failed, so the last answer can only be read. */
    val isUnheard: Boolean = false,
    /** Another article that was told in this talk. The next question is about it. */
    val topic: Article? = null,
    /** How its story is doing. Null when it is over. */
    val topicPhase: TopicPhase? = null,
    /** The keys of such articles that were heard. */
    val heard: Set<String> = emptySet(),
    /** How the guide goes back to the story, while it is said. */
    val says: String? = null,
    /** The guide goes back to the story or the tour right now, so the screen does the same (Denis). */
    val isGoingBack: Boolean = false,
)

/** What happens while the questions are open and the user says nothing. */
enum class Quiet {
    /** Something was asked, or nothing waits for the questions. */
    No,

    /** The story or the tour waits for a question, and there is none yet. */
    Waiting,

    /** Nothing is told and nothing waits. The guide only says how a story begins. */
    NoStory,

    /** The guide has given the user more time. It does so only once (Denis). */
    Reminded,

    /** The answer was spoken, and the user has a moment to read it or to ask again before the story goes on (Denis). */
    Answered,
}

data class SearchFailure(val problem: AiProblem, val detail: String?, val service: AiService)

/**
 * Answers questions about the current story. The story waits, and goes on after the answer if it was
 * playing before. What the article doesn't say is looked up in
 * other articles of Wikipedia, and then on the internet. The answers have their own [narrator], so that the story keeps its place.
 * The user can also have one of those other articles told. It has its own [topics] and can be asked about like the story of the place.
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
    /** What the guide says before the story goes on after such an article. */
    private val wordsBack: WordsBack? = null,
    private val tour: () -> TourPhase = { TourPhase.Off },
    /** Whether the user sees the talk. Only then the story waits a moment after an answer, until [onSilence]. */
    private val isOpen: StateFlow<Boolean> = MutableStateFlow(false),
    private val waits: () -> AskWaits = { AskWaits() },
    /** Makes the one who tells such an article, from where its story comes. */
    tellerOfTopics: ((suspend (Article) -> Flow<StoryPiece>?) -> StoryTeller)? = null,
) {
    private val mutableState = MutableStateFlow(QuestionState())
    val state: StateFlow<QuestionState> = mutableState

    private var work: Job? = null
    private val mutableInterrupted = MutableStateFlow(false)

    /** The story has stopped for a question and goes on by itself. Its own state says so a moment later. */
    val isInterrupted: StateFlow<Boolean> = mutableInterrupted
    private var isStoryWaiting by mutableInterrupted::value

    private val mutableQuiet = MutableStateFlow(Quiet.No)
    val quiet: StateFlow<Quiet> = mutableQuiet

    /** A way back to the story that fits it, once the AI has written one. */
    private var link: GuideWords.Words? = null
    private var linking: Job? = null

    /** Something was asked since the story was interrupted, so the cut sentence comes again. */
    private var hasAsked = false

    /** How it goes on after [Quiet.Answered]. */
    private var afterReading: () -> Unit = {}
    private var reading: Job? = null

    /** It was heard already when it was interrupted. */
    private var hasStoryBegun = false

    /** The article that is told was interrupted by a question, and goes on before the story does. */
    private var isTopicWaiting = false

    /** How the guide has last asked for a moment. */
    private var moment: Moment? = null

    /** The places where the guide has said that other articles can be tapped. */
    private val hinted = mutableSetOf<String>()

    /** What the last story was about. */
    private var told: String? = null

    /** Tells other articles that came up in an answer. Null when nobody can. */
    val topics: StoryTeller? = tellerOfTopics?.invoke { article ->
        state.value.article?.let { place -> stories.tellTopic(article, place) { teller.plain(article) } }
    }

    init {
        scope.launch {
            teller.state.collect { story ->
                val article = (story as? StoryState.About)?.article
                if (article?.key != told) {
                    told = article?.key
                    // In another language the sentences around the questions are written once. When the user asks, they have to be there.
                    if (article != null) prepareWords()
                    // A tour whose story waits for a question counts as paused, until it knows that the story is over.
                    val isOnTour = tour() == TourPhase.Running || tour() == TourPhase.Paused && isStoryWaiting
                    // A talk belongs to one place. It may have begun before the story.
                    stop()
                    // On a tour the next story begins by itself, and the user may still read or want to tap something. Another place has its own talk from [open].
                    // While the questions are open, they stay about the place on the screen, whatever the story does. The next question would be about another one.
                    val isKept = state.value.article != null && (isOpen.value || article != null && state.value.talk.isNotEmpty())
                    if (article?.key != state.value.article?.key && !isKept) mutableState.value = QuestionState(article)
                    // The story was skipped, and the tour would wait for a question for ever.
                    if (article == null && isOpen.value && isOnTour) mutableQuiet.value = if (state.value.talk.isEmpty()) Quiet.Waiting else Quiet.Reminded
                } else if (story is StoryState.Speaking) {
                    // The user has let the story go on, so nothing else may speak, and questions are about its place again.
                    stop()
                    mutableState.update { it.copy(topic = null) }
                }
            }
        }
        topics?.let { topics -> scope.launch { merge(topics.state, topics.parts).collect { onTopic(topics) } } }
    }

    private fun isTopicOpen() = topics?.state?.value.let { it is StoryState.Preparing || it is StoryState.Speaking || it is StoryState.Paused }

    private fun onTopic(topics: StoryTeller) {
        val now = topics.state.value as? StoryState.About ?: return
        val topic = state.value.topic?.takeIf { it.key == now.article.key } ?: return
        val phase = when (now) {
            is StoryState.Preparing -> TopicPhase.Preparing
            is StoryState.Speaking -> TopicPhase.Speaking
            is StoryState.Paused -> TopicPhase.Paused
            is StoryState.Finished, is StoryState.Failed -> null
        }
        // Without a voice, its text is still on the screen.
        val text = topics.parts.value.joinToString(" ")
        mutableState.update { state ->
            val at = state.talk.indexOfLast { it.topic?.key == topic.key }
            // A story that is stopped loses its text first. What was told stays on the screen, and the next question can be about it.
            state.copy(
                talk = state.talk.mapIndexed { index, one -> if (index == at && text.isNotEmpty()) one.copy(answer = text, writer = topics.ai.value.writer) else one },
                topicPhase = phase,
                heard = if (phase == TopicPhase.Speaking) state.heard + topic.key else state.heard,
            )
        }
        if (phase == null && state.value.phase == AnswerPhase.Telling) {
            mutableState.update { it.copy(phase = AnswerPhase.None) }
            letRead { goBack() }
        }
    }

    /** The guide says that the story or the tour goes on now, in the words of [link] if there are any. [isAtCut] is for [goOn]. */
    private fun goBack(link: GuideWords.Words? = null, isAtCut: Boolean = false) {
        // A tour that the user has paused stays silent. One that waits only for a question goes on with its story.
        val isOnTour = tour() == TourPhase.Running || tour() == TourPhase.Paused && isStoryWaiting
        val words = when {
            isStoryWaiting && !hasStoryBegun -> wordsBack?.begin()
            isStoryWaiting || isOnTour -> link ?: wordsBack?.back(isOnTour)
            else -> null
        }
        val place = state.value.article
        if (words == null || place == null) {
            mutableState.update { it.copy(phase = AnswerPhase.None) }
            return goOn(isAtCut)
        }
        say(place, words, isGoingBack = true) { goOn(isAtCut) }
    }

    private fun say(place: Article, words: GuideWords.Words, isGoingBack: Boolean, then: () -> Unit) {
        mutableState.update { it.copy(phase = AnswerPhase.Speaking, says = words.text, isGoingBack = isGoingBack) }
        narrator.play(Story(place, words.language, flowOf(words.text)))
        work = scope.launch {
            narrator.state.first { it is NarratorState.Finished || it is NarratorState.Failed || it is NarratorState.Idle }
            mutableState.update { it.copy(phase = AnswerPhase.None, says = null, isGoingBack = false) }
            then()
        }
    }

    /** The user has opened the questions and then did nothing for some time. The guide says once that there is no hurry, and the next time it goes back to the story (Denis). */
    fun onSilence() {
        if (quiet.value == Quiet.Answered) return endReading()
        // Another article waits, and the story behind it.
        if (quiet.value == Quiet.Reminded && isTopicWaiting) {
            endQuiet()
            return goOn()
        }
        if (state.value.phase != AnswerPhase.None) return
        if (quiet.value == Quiet.Reminded) {
            if (isStoryWaiting) return close()
            endQuiet()
            return goBack()
        }
        val place = state.value.article ?: return
        if (quiet.value == Quiet.NoStory) {
            mutableQuiet.value = Quiet.No
            wordsBack?.noStory(if (place.facts == null || place.isObject) LISTEN else GUIDE)?.let { say(place, it, isGoingBack = false) {} }
            return
        }
        if (quiet.value != Quiet.Waiting) return
        mutableQuiet.value = Quiet.Reminded
        // While the user thinks, there is time to write it.
        val title = (teller.state.value as? StoryState.About)?.article?.title
        // It would repeat the tone of another profile.
        if (title != null && isStoryWaiting && hasStoryBegun && !isOther(teller.ai.value.manner)) linking = scope.launch {
            val heard = teller.lastHeard()
            link = withContext(background) { wordsBack?.link(title, heard) }
        }
        wordsBack?.noQuestion()?.let { say(place, it, isGoingBack = false) {} }
    }

    /** Written for another profile, or before its wishes have changed. */
    private fun isOther(manner: Int?) = manner != null && manner != stories.manner

    private fun endQuiet() {
        mutableQuiet.value = Quiet.No
        reading?.cancel()
        linking?.cancel()
        linking = null
        link = null
    }

    /** The user wants to hear one of the articles that were read for an answer. Everything else waits. */
    fun tell(read: ReadArticle) {
        val article = read.article ?: return
        val topics = topics ?: return
        val now = state.value
        val place = now.article ?: return
        listen()
        endQuiet()
        isTopicWaiting = false
        // Told again right away, it takes the place of the last time.
        val before = now.talk.filter { it.answer.isNotEmpty() }.let { if (it.lastOrNull()?.topic?.key == article.key) it.dropLast(1) else it }
        val offered = now.talk.lastOrNull { read in it.articles }?.articles.orEmpty()
        mutableState.value = QuestionState(
            place, before + Exchange(article.title, "", articles = offered, manner = stories.manner, topic = article), AnswerPhase.Telling,
            topic = article, topicPhase = TopicPhase.Preparing, heard = now.heard,
        )
        prepareWords()
        topics.forgetProblems()
        topics.tell(article)
    }

    /** The article that is told waits until the user goes on. */
    fun pauseTopic() {
        endQuiet()
        silence()
        isTopicWaiting = false
        topics?.pause()
    }

    fun resumeTopic() {
        endQuiet()
        silence()
        isTopicWaiting = false
        topics?.resume()
    }

    fun repeatTopic() {
        endQuiet()
        silence()
        isTopicWaiting = false
        topics?.repeat()
    }

    /** No more of it. The story goes on, if it was playing before. */
    fun stopTopic() {
        endTopic()
        silence()
        if (waits().goesOn) goBack() else letRead { goBack() }
    }

    private fun endTopic() {
        isTopicWaiting = false
        topics?.stop()
        mutableState.update { it.copy(topicPhase = null) }
    }

    /** The user leaves the talk. When a story was interrupted in the middle, the guide says that it goes on. */
    fun close() {
        endTopic()
        mutableState.update { it.copy(topic = null) }
        silence()
        if (quiet.value == Quiet.Answered) return endReading()
        // When nothing was asked, nothing of the story is said twice (Denis).
        val isAtCut = quiet.value != Quiet.No && !hasAsked
        val link = link
        endQuiet()
        if (isStoryWaiting) goBack(link, isAtCut) else goOn(isAtCut)
    }

    private fun prepareWords() {
        wordsBack?.let { scope.launch(background) { it.prepare() } }
    }

    /** The user wants to ask about this place, also when no story is told, or one about another place. */
    fun open(article: Article) {
        turnTo(article)
        listen()
        endQuiet()
        // A running tour waits for the questions too, also between two stories.
        mutableQuiet.value = when {
            isTopicOpen() -> Quiet.No
            isStoryWaiting || tour() == TourPhase.Running -> Quiet.Waiting
            // A pause is a wish for silence, and whoever has heard the story knows the button.
            tour() == TourPhase.Paused || state.value.talk.isNotEmpty() -> Quiet.No
            teller.state.value.let { it is StoryState.Paused || it is StoryState.About && it.article.key == article.key } -> Quiet.No
            else -> Quiet.NoStory
        }
        prepareWords()
    }

    /** Another place has its own talk. */
    private fun turnTo(article: Article) {
        if (article.key == state.value.article?.key) return
        val wasWaiting = isStoryWaiting
        stop()
        isStoryWaiting = wasWaiting
        mutableState.value = QuestionState(article)
    }

    /** The user sees the page of [shown] now, or of no place at all. The talk about another one is over for good, and so are its articles (Denis). */
    fun show(shown: Article?) {
        // More can be known by now about a place without an article.
        if (shown != null && shown.key == state.value.article?.key) return mutableState.update { it.copy(article = shown) }
        val now = state.value
        if (now.talk.isEmpty()) return
        // The guide may still say that the story goes on.
        if (now.phase != AnswerPhase.None && now.says == null || isTopicOpen()) close()
        mutableState.update { QuestionState(it.article, phase = it.phase, says = it.says, isGoingBack = it.isGoingBack) }
    }

    /** Before the user speaks. Follow it with [ask] or [cancel]. */
    fun listen() {
        silence()
        if (topics?.state?.value.let { it is StoryState.Speaking || it is StoryState.Preparing }) {
            isTopicWaiting = true
            topics?.interrupt()
        }
        if (teller.isHeldByPhone || teller.state.value.let { it is StoryState.Speaking || it is StoryState.Preparing }) {
            isStoryWaiting = true
            teller.interrupt()
            hasAsked = false
            hasStoryBegun = teller.wasHeard
        }
    }

    /** The user begins to speak or write. Without a question after all, the guide goes back after some silence, as if nothing had been asked. */
    fun begin() {
        listen()
        reading?.cancel()
        if (isTopicWaiting) mutableQuiet.value = Quiet.Reminded
        // It was said already that there is no hurry, or something was asked before.
        if ((quiet.value == Quiet.No || quiet.value == Quiet.Answered) && state.value.phase == AnswerPhase.None && (isStoryWaiting || tour() == TourPhase.Running)) mutableQuiet.value = Quiet.Reminded
    }

    /** No question after all, or no more of the answer. */
    fun cancel() {
        silence()
        if (waits().goesOn) leadBack() else letRead(::leadBack)
    }

    /** When no answer has done it. An article that was interrupted simply goes on. */
    private fun leadBack() {
        if (isTopicOpen()) goOn() else goBack()
    }

    /** Nothing may go on. */
    fun stop() {
        endQuiet()
        isStoryWaiting = false
        endTopic()
        silence()
    }

    /** [about] is the place on the screen. */
    fun ask(question: String, about: Article? = state.value.article) {
        turnTo(about ?: return)
        val article = state.value.article ?: return
        val asked = question.trim().take(LONGEST_QUESTION)
        if (asked.isEmpty()) return cancel()
        listen()
        hasAsked = true
        endQuiet()
        val now = state.value
        val before = now.talk.filter { it.answer.isNotEmpty() || now.topicPhase != null && it.topic?.key == now.topic?.key }
        mutableState.value = QuestionState(
            article, before + Exchange(asked, "", manner = stories.manner), AnswerPhase.Thinking, topic = now.topic, topicPhase = now.topicPhase, heard = now.heard,
        )
        val goesOn = waits().goesOn
        work = scope.launch {
            val isOver = answer(article, before, asked, goesOn)
            mutableState.update { it.copy(phase = resting()) }
            if (isOver && isTopicWaiting) {
                isTopicWaiting = false
                topics?.finish()
            } else if (isOver && isStoryWaiting) {
                isStoryWaiting = false
                teller.finish()
            } else if (state.value.problem != null) {
                letRead(::leadBack)
            } else if (!goesOn) {
                // The answer has not said that the story goes on, so the guide says it when the user taps "Back".
                letRead(::leadBack)
            } else if (isStoryWaiting || isTopicWaiting) {
                letRead(::goOn)
            } else {
                goOn()
            }
        }
    }

    /** Nothing goes on while the user still reads or scrolls in the talk (Denis). When nobody sees it, [then] comes at once. */
    private fun letRead(then: () -> Unit) {
        val waits = isTopicWaiting || !isTopicOpen() && (isStoryWaiting || tour() == TourPhase.Running)
        if (!waits || !isOpen.value) return then()
        afterReading = then
        mutableQuiet.value = Quiet.Answered
        reading?.cancel()
        reading = scope.launch {
            isOpen.first { !it }
            endReading()
        }
    }

    private fun endReading() {
        endQuiet()
        afterReading()
    }

    /** True when the answer has said goodbye, and the story has nothing more to tell. */
    private suspend fun answer(place: Article, talk: List<Exchange>, question: String, goesOn: Boolean): Boolean {
        val topic = state.value.topic
        val article = topic ?: place
        val lastTold = talk.lastOrNull { it.topic != null }
        // The one that the question is about is sent as the story. When the story of the place goes on already, a question can still be about the article
        // before it. Older ones would only cost money.
        val before = talk.filter { it.topic == null || topic == null && it === lastTold }
            .map { if (it.topic == null) it else it.copy(question = "Tell me more about \"${it.question}\".") }
            .map { if (isOther(it.manner)) it.copy(answer = "") else it }
        val stream = SpeakableStream()
        val isTold = (teller.state.value as? StoryState.About)?.article?.key == article.key
        val parts = Channel<String>(Channel.UNLIMITED)
        var language = article.language
        var isOver = false
        var nextMoment = Moment.after(moment)
        val title = (teller.state.value as? StoryState.About)?.article?.title
        val wayOn = when {
            !goesOn -> WayOn.Nothing
            isTopicWaiting -> topics?.wayOn() ?: WayOn.Nothing
            isTopicOpen() -> WayOn.Nothing
            !isStoryWaiting -> if (tour() == TourPhase.Running) WayOn.Tour else WayOn.Nothing
            isTold -> teller.wayOn().let { if (it is WayOn.GoesOn && isOther(teller.ai.value.manner)) WayOn.GoesOn(null) else it }
            else -> title?.let(WayOn::GoesBack) ?: WayOn.Nothing
        }

        // Of another profile, only the facts of the article itself count.
        val told = when {
            topic != null -> topics?.text.orEmpty().takeUnless { isOther(topics?.ai?.value?.manner) }.orEmpty().ifEmpty { lastTold?.takeUnless { isOther(it.manner) }?.answer.orEmpty() }
            isTold && !isOther(teller.ai.value.manner) -> teller.text
            else -> ""
        }

        // At most one sentence asks the user to wait, and only when it takes long.
        var wait = ""
        var hasWaited = false
        var waiting: Job? = null
        val questionScope = CoroutineScope(currentCoroutineContext())

        // What was found, each with the words that found it. The user sees only what fits.
        val found = mutableListOf<Pair<ReadArticle, String>>()

        /** The AI knows best what has to do with the question (Denis). When it says nothing, the name has to fit. */
        fun offer(fitting: List<Int>?) {
            val offered = fitting?.mapNotNull { found.getOrNull(it - 1)?.first } ?: found.filter { (one, words) -> fits(words, one.title) }.map { it.first }
            if (offered.isNotEmpty()) hinted += place.key
            mutableState.update { it.copy(talk = it.talk.dropLast(1) + it.talk.last().copy(articles = offered.distinctBy(ReadArticle::url))) }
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
            waiting?.cancel()
            mutableState.update { it.copy(talk = it.talk.dropLast(1) + it.talk.last().run { copy(answer = answer + text) }) }
            speak(stream.add(text))
        }

        /** With what to search for, when the article doesn't have the answer. */
        suspend fun tell(steps: AnswerSteps, pages: List<String> = emptyList(), articles: List<String> = emptyList()): SearchWish {
            val wish = SearchWish()
            var hasBegun = false
            // Once an answer has begun, all of it is told.
            fun take(text: String) {
                if (wish.isWish && !hasBegun && steps.internet != SearchHelp.Done) {
                    wait += text
                } else if (text.isNotEmpty()) {
                    hasBegun = true
                    write(text)
                }
            }
            stories.answer(
                article, told, before, question, wayOn, current(place), steps.internet, pages, if (steps.internet == SearchHelp.Done) WikiHelp.None else steps.wiki, articles, nextMoment,
                said = state.value.talk.last().answer.trim(),
                askedAt = place.takeIf { topic != null },
                mentionsButtons = place.key !in hinted,
                offers = if (topics == null) emptyList() else found.map { it.first.title },
                aboutPlace = {
                    try {
                        if (topic == null) emptyList() else teller.plain(place)
                    } catch (_: WikiException) {
                        emptyList() // The article that was told may be enough.
                    }
                },
            ) { teller.plain(article) }.flowOn(background).collect { piece ->
                when (piece) {
                    is StoryPiece.Start -> {
                        language = piece.language
                        mutableState.update { it.copy(talk = it.talk.dropLast(1) + it.talk.last().copy(writer = piece.writer)) }
                    }
                    is StoryPiece.Text -> take(wish.add(piece.text))
                    is StoryPiece.End -> take(wish.end())
                }
            }
            isOver = wayOn is WayOn.Ends && wish.isOver
            return wish
        }

        /** What was said so far is spoken now, so that the wait isn't silent. */
        fun startSearch(isInWikipedia: Boolean) {
            speak(stream.end(isCut = false))
            val words = wait.trim()
            wait = ""
            // What was said before the wish has filled the silence already.
            if (state.value.talk.last().answer.isNotBlank()) hasWaited = true
            if (!hasWaited && words.isNotEmpty() && waiting?.isActive != true) {
                waiting = questionScope.launch {
                    delay(LONGEST_SILENCE_MILLIS)
                    hasWaited = true
                    waiting = null
                    write(words + "\n\n")
                    speak(stream.end(isCut = false))
                }
            }
            mutableState.update { state ->
                val last = state.talk.last()
                val gap = if (last.answer.isBlank()) "" else "\n\n"
                state.copy(isSearching = true, isInWikipedia = isInWikipedia, talk = state.talk.dropLast(1) + last.copy(answer = last.answer.trimEnd() + gap))
            }
        }

        fun endSearch(change: (Exchange) -> Exchange) =
            mutableState.update { it.copy(isSearching = false, isInWikipedia = false, talk = it.talk.dropLast(1) + change(it.talk.last())) }

        try {
            val canSearch = search != null && withContext(background) { search.isReady }
            val steps = AnswerSteps(question, article, place, hasWikipedia = more != null, hasInternet = canSearch)
            val read = mutableListOf<FoundArticle>()
            var wish = tell(steps)
            var step = steps.after(wish)
            // No search follows, so it was the answer.
            if (step !is AnswerStep.Wikipedia && step !is AnswerStep.Internet) write(wait)
            while (step is AnswerStep.Wikipedia || step is AnswerStep.LastTry) {
                if (step !is AnswerStep.Wikipedia) {
                    // Nothing more is read, so its sentence that asks the user to wait would be a lie.
                    wait = ""
                    wish = tell(steps, articles = read.map { "${it.title}\n${it.text}" })
                    step = steps.after(wish)
                    if (wish.article == null) write(wait)
                    continue
                }
                moment = nextMoment
                nextMoment = Moment.after(moment)
                startSearch(isInWikipedia = true)
                val words = step.words
                val hits = withContext(background) { checkNotNull(more).search(article, words) }
                val new = hits.articles.filter { one -> read.none { it.url == one.url } }
                read += new
                val all = hits.articles.map { ReadArticle(it.title, it.url, it.article.takeIf { topics != null }) } +
                    if (topics == null) emptyList() else hits.others.map { ReadArticle(it.title, it.url, it) }
                found += all.filter { one -> found.none { it.first.url == one.url } }.map { it to words }
                endSearch { it }
                mutableState.update { it.copy(isWikipediaFailed = read.isEmpty() && hits.isFailed) }
                step = steps.afterReading(new.mapNotNull { it.article }, new.isNotEmpty(), wish) ?: run {
                    wish = tell(steps, articles = read.map { "${it.title}\n${it.text}" })
                    steps.after(wish).also { if (it is AnswerStep.Over || it is AnswerStep.KeyMissing && wish.article == null) write(wait) }
                }
            }
            if (step is AnswerStep.Internet) {
                startSearch(isInWikipedia = false)
                val result = checkNotNull(search).search(step.about, step.words)
                endSearch { it.copy(pages = result.pages.map { page -> page.url }, foundAtMillis = result.foundAtMillis) }
                mutableState.update { state ->
                    state.copy(searchFailure = result.failure?.let { SearchFailure(it.problem, it.detail, result.service ?: AiService.Tavily) })
                }
                val last = tell(steps, result.pages.map { "${it.url}\n${it.title}\n${it.text}" })
                wish = last
                // Nothing more can be searched, so a wish instead of an answer would be silence.
                if (!last.hasText) throw AiException(AiProblem.NoAnswer)
            } else if (step is AnswerStep.KeyMissing) {
                mutableState.update { it.copy(isSearchMissing = !it.isWikipediaFailed) }
                // It still wants to read, and nothing was said.
                if (wish.article != null && state.value.talk.last().answer.isBlank()) throw AiException(AiProblem.NoAnswer)
            }
            // The articles stay, also after a search of the internet, so that the user can tap them.
            if (found.isNotEmpty()) offer(wish.fitting)
            speak(stream.end(isCut = false))
        } catch (e: AiException) {
            if (found.isNotEmpty()) offer(null)
            speak(stream.end(isCut = true))
            mutableState.update { it.copy(problem = e.problem, detail = e.detail, service = stories.service) }
        } catch (_: WikiException) {
            // An older story can be there without its article.
            mutableState.update { it.copy(problem = AiProblem.NoConnection, service = stories.service) }
        } finally {
            waiting?.cancel()
            parts.close()
            mutableState.update { it.copy(isSearching = false, isInWikipedia = false) }
        }
        // Without a voice, the answer is still on the screen.
        if (state.value.phase == AnswerPhase.Speaking) {
            val end = narrator.state.first { it is NarratorState.Finished || it is NarratorState.Failed || it is NarratorState.Idle }
            if (end is NarratorState.Failed) mutableState.update { it.copy(isUnheard = true) }
        }
        return isOver && state.value.problem == null
    }

    private fun silence() {
        work?.cancel()
        work = null
        narrator.stop()
        mutableState.update { it.copy(phase = resting(), isSearching = false, isInWikipedia = false, says = null, isGoingBack = false) }
    }

    /** When nothing is answered. */
    private fun resting() = if (isTopicOpen()) AnswerPhase.Telling else AnswerPhase.None

    private fun goOn() = goOn(isAtCut = false)

    /** With [isAtCut], the sentence that was cut isn't said again from its beginning. */
    private fun goOn(isAtCut: Boolean) {
        if (isTopicWaiting) {
            isTopicWaiting = false
            topics?.resume()
            return
        }
        // The user has paused it, and everything waits with it.
        if (isTopicOpen() || !isStoryWaiting) return
        isStoryWaiting = false
        // From now on, questions are about the place again.
        mutableState.update { it.copy(topic = null) }
        if (isAtCut) teller.resumeAtCut() else teller.resume()
    }

    private companion object {
        const val LONGEST_QUESTION = 1000

        /** The names of the yellow button, as on the screen. */
        const val LISTEN = "Listen"
        const val GUIDE = "Guide"

        /** So long the user waits for an answer before the guide says something. The screen shows at once what goes on. */
        const val LONGEST_SILENCE_MILLIS = 4_000L
    }
}
