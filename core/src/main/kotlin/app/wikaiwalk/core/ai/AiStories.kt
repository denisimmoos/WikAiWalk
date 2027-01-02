package app.wikaiwalk.core.ai

import app.wikaiwalk.core.settings.Profile
import app.wikaiwalk.core.settings.SettingsKeeper
import app.wikaiwalk.core.storage.TextStore
import app.wikaiwalk.core.storage.saved
import app.wikaiwalk.core.wiki.Article
import app.wikaiwalk.core.wiki.WikiException
import java.time.LocalDate
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.FlowCollector
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.timeout
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

sealed interface StoryPiece {
    /** Always first. [isSaved] means that nothing has to be paid. */
    data class Start(
        val language: String,
        val isSaved: Boolean,
        val profile: Profile,
        /** Only for a story of the guide. */
        val sources: GuideSources? = null,
        /** The service and its model, for a report. */
        val writer: String = "",
    ) : StoryPiece

    data class Text(val text: String) : StoryPiece

    /** The story is complete. */
    data class End(val usage: Usage) : StoryPiece
}

/** What the guide has read before it tells about a place that has no article. */
data class GuideSources(
    /** Addresses of pages. Without any, the guide tells what the AI knows by itself. */
    val urls: List<String> = emptyList(),
    val foundAtMillis: Long = 0,
    /** Why nothing was searched, or why the search has failed. */
    val problem: AiProblem? = null,
    val detail: String? = null,
    /** Which one was asked, or should have been. */
    val service: AiService = AiService.Tavily,
)

/** One question of the user and its answer. */
data class Exchange(
    val question: String,
    val answer: String,
    /** The pages that were read for the answer, when the article was not enough. */
    val pages: List<String> = emptyList(),
    val foundAtMillis: Long = 0,
    /** The service and its model, for a report. */
    val writer: String = "",
    /** The other articles of Wikipedia that were read for the answer. */
    val articles: List<ReadArticle> = emptyList(),
    /** See [AiStories.manner]. */
    val manner: Int? = null,
    /** No question, but one of these articles that the user wants to hear. The answer is its story. */
    val topic: Article? = null,
)

data class ReadArticle(
    val title: String,
    val url: String,
    /** To have all of it told. */
    val article: Article? = null,
)

/** Lets the AI retell articles for the chosen profile, and keeps the stories so that none is paid for twice. */
class AiStories(
    /** The one the user has chosen now. */
    private val model: () -> StoryModel,
    private val keys: KeyKeeper,
    private val store: TextStore,
    private val settings: SettingsKeeper,
    /** Of the same service, for small jobs that a cheaper one does well enough. */
    private val quickModel: () -> StoryModel = model,
    /** Of the same service. It understands photos. */
    private val photoModel: () -> StoryModel = model,
    /** The articles whose stories stay, however many there are. */
    private val kept: () -> Set<String> = { emptySet() },
    private val isConnected: () -> Boolean = { true },
    private val today: () -> LocalDate = LocalDate::now,
) {
    val service: AiService get() = model().service

    /**
     * Ends with an [AiException] when the AI can't help, also in the middle. [paragraphs] is only
     * called when the story isn't saved yet. Its own exceptions pass through.
     */
    fun tell(article: Article, /** Also when there is one already. That one stays until the new one is complete. */ isNew: Boolean = false, paragraphs: suspend () -> List<String>): Flow<StoryPiece> = flow {
        // Asked for once, so that key and service always belong together.
        val model = model()
        val profile = settings.user.value.chosen
        val now = settings.effective.value
        tell(model, profile, question(article, model), isNew = isNew) {
            StoryPrompt.of(article, paragraphs(), profile, now.language, now.storySeconds, now.instructions, now.audience, nextOpening())
        }
    }

    /** Tells an [article] that came up in an answer at the place [askedAt], in the same way as a place. Ends like [tell]. */
    fun tellTopic(article: Article, askedAt: Article, paragraphs: suspend () -> List<String>): Flow<StoryPiece> = flow {
        val model = model()
        val profile = settings.user.value.chosen
        val now = settings.effective.value
        val place = question(article, model)
        // Begins with what it has to do with the place, so it is another story at another one.
        val question = place.copy(article = "topic:${askedAt.key}:${article.key}", promptVersion = place.promptVersion * 100 + StoryPrompt.TOPIC_VERSION)
        tell(model, profile, question) {
            StoryPrompt.of(article, paragraphs(), profile, now.language, now.storySeconds, now.instructions, now.audience, askedAt = askedAt)
        }
    }

    private fun question(article: Article, model: StoryModel): Question {
        val now = settings.effective.value
        return Question(
            article.key, article.revision, settings.user.value.chosen.words.trim(), now.language, StoryPrompt.VERSION, model.name,
            now.storySeconds, now.instructions, now.audience.ages, now.audience.size,
        )
    }

    /** The keys of those [articles] whose story for the profile of now is saved, also from an older version of the article. It reads a file. */
    fun saved(articles: Collection<Article>): Set<String> {
        val model = model()
        val stories = load().map { it.question.copy(revision = 0) }.toSet()
        return articles.filter { question(it, model).copy(revision = 0) in stories }.map { it.key }.toSet()
    }

    /**
     * How the guide speaks now: the wishes of the chosen profile, the general ones and the listeners. An AI goes on in the tone of what it reads,
     * so it gets no text of the guide that was written in another manner.
     */
    val manner: Int get() = settings.effective.value.let { listOf(settings.user.value.chosen.words.trim(), it.instructions, it.audience).hashCode() }

    /** Changes with everything in the settings that changes the stories, and with nothing else. */
    val style: Int get() = Json.encodeToString(question(NOTHING, model())).hashCode()

    /** Without internet, the story from an older version of the article is better than none. */
    private fun List<Saved>.find(question: Question): Saved? = firstOrNull { it.question == question }
        ?: if (isConnected()) null else older(question)

    private fun List<Saved>.older(question: Question): Saved? = firstOrNull { it.question.copy(revision = question.revision) == question }

    /** Ends with an [AiException] before anything is searched or paid. */
    fun requireAi() {
        val model = model()
        key(model, settings.user.value.chosen.id)
        model.refusal()?.let { throw AiException(it) }
    }

    /**
     * Tells about a place that has no article, from [pages] and from what the AI surely knows itself.
     * [near] says where it is. Ends like [tell].
     */
    fun guide(article: Article, near: String, pages: List<String>, sources: GuideSources?): Flow<StoryPiece> = flow {
        val model = model()
        val profile = settings.user.value.chosen
        val now = settings.effective.value
        val question = Question(
            // Newly found pages are a new story.
            "guide:${article.key}", pages.hashCode().toLong(), profile.words.trim(), now.language, StoryPrompt.GUIDE_VERSION, model.name,
            now.storySeconds, now.instructions, now.audience.ages, now.audience.size,
        )
        tell(model, profile, question, sources) {
            StoryPrompt.guide(article, near, pages, profile, now.language, now.storySeconds, now.instructions, now.audience, nextOpening())
        }
    }

    @Volatile
    private var opening: Opening? = null

    @Volatile
    private var wayBack: WayBack? = null

    private fun nextWayBack(): String = WayBack.after(wayBack).also { wayBack = it }.text

    private fun nextOpening(): String = Opening.after(opening).also { opening = it }.text

    /** Tells about a thing on a photo that has no article, from its sign and from what the AI surely knows itself. Ends like [tell]. */
    fun aboutObject(article: Article): Flow<StoryPiece> = guide(article, near = "", pages = emptyList(), sources = null)

    /** From the saved stories, or from the AI. */
    private suspend fun FlowCollector<StoryPiece>.tell(
        model: StoryModel,
        profile: Profile,
        question: Question,
        sources: GuideSources? = null,
        isNew: Boolean = false,
        prompt: suspend () -> Prompt,
    ) {
        suspend fun again(story: Saved) {
            emit(StoryPiece.Start(question.language, isSaved = true, profile, sources, model.writer))
            emit(StoryPiece.Text(story.text))
            emit(StoryPiece.End(Usage(story.tokensIn, story.tokensOut)))
        }
        load().takeUnless { isNew }?.find(question)?.let { return again(it) }

        // With a weak signal the phone says that it is connected, but nothing comes.
        fun older() = if (isNew) null else load().older(question)
        val key = key(model, profile.id)
        val asked = try {
            prompt()
        } catch (e: WikiException) {
            return again(older() ?: throw e)
        }
        val text = StringBuilder()
        emit(StoryPiece.Start(question.language, isSaved = false, profile, sources, model.writer))
        try {
            write(model, asked, key).collect { piece ->
                when (piece) {
                    is AiPiece.Text -> {
                        text.append(piece.text)
                        emit(StoryPiece.Text(piece.text))
                    }
                    is AiPiece.Done -> {
                        if (text.isBlank()) throw AiException(AiProblem.NoAnswer)
                        save(Saved(question, text.toString(), piece.usage.tokensIn, piece.usage.tokensOut))
                        emit(StoryPiece.End(piece.usage))
                    }
                }
            }
        } catch (e: AiException) {
            if (text.isNotEmpty() || e.problem != AiProblem.NoConnection) throw e
            again(older() ?: throw e)
        }
    }

    /**
     * An answer about the place, from the article and the talk [before]. It is not saved, because nobody
     * asks the same twice. [wayOn] is what comes after it.
     */
    fun answer(
        article: Article,
        story: String,
        before: List<Exchange>,
        question: String,
        wayOn: WayOn,
        /** What an internet search has found, each with its source. */
        current: List<String> = emptyList(),
        help: SearchHelp = SearchHelp.Missing,
        /** For [SearchHelp.Done], what was found for this question. */
        pages: List<String> = emptyList(),
        wiki: WikiHelp = WikiHelp.None,
        /** For [WikiHelp.More] and [WikiHelp.Done], what other articles say. */
        articles: List<String> = emptyList(),
        moment: Moment = Moment.Think,
        /** What the voice has already said about this question. */
        said: String = "",
        /** Where the user is, when the [article] is another one that was told there. */
        askedAt: Article? = null,
        aboutPlace: suspend () -> List<String> = { emptyList() },
        mentionsButtons: Boolean = true,
        /** The names of the found articles that the app can offer. */
        offers: List<String> = emptyList(),
        paragraphs: suspend () -> List<String>,
    ): Flow<StoryPiece> = flow {
        val model = model()
        val profile = settings.user.value.chosen
        val language = settings.effective.value.language
        val key = key(model, profile.id)
        val prompt = StoryPrompt.question(
            article, paragraphs(), profile, language, story, before.takeLast(MAX_BEFORE), question, wayOn, nextWayBack(),
            settings.effective.value.instructions,
            current,
            settings.effective.value.audience,
            help,
            pages,
            wiki,
            articles,
            today(),
            moment.text,
            said,
            askedAt,
            aboutPlace(),
            mentionsButtons,
            offers,
        )
        emit(StoryPiece.Start(language, isSaved = false, profile, writer = model.writer))
        var isEmpty = true
        write(model, prompt, key).collect { piece ->
            when (piece) {
                is AiPiece.Text -> {
                    if (piece.text.isNotBlank()) isEmpty = false
                    emit(StoryPiece.Text(piece.text))
                }
                is AiPiece.Done -> {
                    if (isEmpty) throw AiException(AiProblem.NoAnswer)
                    emit(StoryPiece.End(piece.usage))
                }
            }
        }
    }

    /** What [sumUp] has got, and who wrote it. */
    class Written(val text: String, val writer: String)

    /**
     * A small job. When the cheap model fails or its answer is not [isGood], the one that the user has chosen takes
     * over, once (Denis). If that can't help either, all stays as if it had not been asked. [onText] gets all that
     * is written so far, again and again, and from the beginning when the other one takes over.
     */
    suspend fun sumUp(prompt: Prompt, isGood: (String) -> Boolean = String::isNotBlank, onText: (String) -> Unit = {}): Written {
        val quick = quickModel()
        val first = try {
            Result.success(Written(whole(quick, prompt, onText), quick.writer))
        } catch (e: AiException) {
            Result.failure(e)
        }
        val problem = (first.exceptionOrNull() as AiException?)?.problem
        val isDone = first.getOrNull()?.let { isGood(it.text) } ?: (problem !in OF_ONE_MODEL)
        val chosen = model()
        if (isDone || chosen.writer == quick.writer || chosen.refusal() != null) return first.getOrThrow()
        return try {
            Written(whole(chosen, prompt, onText), chosen.writer)
        } catch (_: AiException) {
            first.getOrThrow()
        }
    }

    /** A page that is kept, by the AI that is set for the stories. The app never takes another model by itself (Denis). */
    suspend fun writePage(prompt: Prompt, onText: (String) -> Unit = {}): String = whole(model(), prompt, onText)

    /** What the AI says about the photo in the [prompt]. */
    suspend fun look(prompt: Prompt): String = whole(photoModel(), prompt)

    private suspend fun whole(model: StoryModel, prompt: Prompt, onText: (String) -> Unit = {}): String {
        val text = StringBuilder()
        write(model, prompt, key(model, settings.user.value.chosen.id)).collect {
            if (it is AiPiece.Text) onText(text.append(it.text).toString())
        }
        return text.toString()
    }

    /** Who answers in [look]. */
    val photoWriter: String get() = photoModel().writer

    /** Who writes in [writePage]. */
    val pageWriter: String get() = model().writer

    /** Who usually writes in [sumUp]. */
    val quickWriter: String get() = quickModel().writer

    private val StoryModel.writer get() = "${service.title}, $name"

    private fun key(model: StoryModel, profile: Long): ApiKey {
        val owner = listOf(profile, null).firstOrNull { keys.has(model.service.name, it) }
        if (owner == null && !keys.has(model.service.name, null)) throw AiException(AiProblem.NoKey)
        return keys.key(model.service.name, owner) ?: throw AiException(AiProblem.KeyLost)
    }

    /** Tries again after a hiccup, but only as long as nothing has been told. A busy service gets a little time. */
    private fun write(model: StoryModel, prompt: Prompt, key: ApiKey): Flow<AiPiece> = flow {
        var hasStarted = false
        suspend fun attempt() = answer(model, prompt, key).collect {
            hasStarted = true
            emit(it)
        }
        var tries = 0
        while (true) {
            try {
                return@flow attempt()
            } catch (e: AiException) {
                val pause = PAUSES[e.problem]?.getOrNull(tries++)
                if (hasStarted || pause == null) throw e
                delay(pause)
            }
        }
    }

    /** A failure travels as a value through [timeout], which would otherwise lose the words right before it. */
    @OptIn(FlowPreview::class)
    private fun answer(model: StoryModel, prompt: Prompt, key: ApiKey): Flow<AiPiece> = model.write(prompt, key)
        .map { Result.success(it) }
        .catch { emit(Result.failure(it)) }
        .timeout(LONGEST_WAIT)
        .catch { throw if (it is TimeoutCancellationException) AiException(AiProblem.TooSlow, cause = it) else it }
        .map { it.getOrThrow() }

    private fun save(story: Saved) {
        val kept = kept()
        var others = 0
        store.write(FILE, Json.encodeToString((listOf(story) + load().filter { it.question != story.question }).filter { it.question.article in kept || others++ < MAX_SAVED }))
    }

    private fun load(): List<Saved> = store.saved<List<Saved>>(FILE).orEmpty() // A broken file only costs new stories.

    /** Everything that changes the story. */
    @Serializable
    private data class Question(
        val article: String,
        val revision: Long,
        val words: String,
        val language: String,
        val promptVersion: Int,
        val model: String,
        /** Stories from before this setting have none. */
        val seconds: Int = 0,
        val instructions: String? = null,
        val ages: Ages = Ages.Adults,
        val size: GroupSize = GroupSize.One,
    )

    @Serializable
    private data class Saved(val question: Question, val text: String, val tokensIn: Int, val tokensOut: Int)

    companion object {
        const val FILE = "stories.json"
        private val NOTHING = Article(id = 0, language = "", title = "", latitude = 0.0, longitude = 0.0, url = "", revision = 0)
        const val MAX_SAVED = 100
        private const val MAX_BEFORE = 10
        val LONGEST_WAIT = 20.seconds

        /** Another model of the same AI may still be able to help. With the others, it has the same problem. */
        private val OF_ONE_MODEL = setOf(
            AiProblem.NotAllowed, AiProblem.TooManyRequests, AiProblem.ServiceDown, AiProblem.TooSlow,
            AiProblem.NoAnswer, AiProblem.Unclear, AiProblem.NotFound,
        )

        /** Before each new try. */
        private val PAUSES = mapOf(
            AiProblem.NoConnection to listOf(0.seconds),
            AiProblem.ServiceDown to listOf(2.seconds, 5.seconds),
        )
    }
}
