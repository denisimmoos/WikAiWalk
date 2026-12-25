package app.wikaiwalk.core.ai

import app.wikaiwalk.core.settings.Profile
import app.wikaiwalk.core.settings.SettingsKeeper
import app.wikaiwalk.core.storage.TextStore
import app.wikaiwalk.core.wiki.Article
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.timeout
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlin.time.Duration.Companion.seconds

sealed interface StoryPiece {
    /** Always first. [isSaved] means that nothing has to be paid. */
    data class Start(val language: String, val isSaved: Boolean, val profile: Profile) : StoryPiece

    data class Text(val text: String) : StoryPiece

    /** The story is complete. */
    data class End(val usage: Usage) : StoryPiece
}

/** One question of the user and its answer. */
data class Exchange(val question: String, val answer: String)

/** Lets the AI retell articles for the chosen profile, and keeps the stories so that none is paid for twice. */
class AiStories(
    /** The one the user has chosen now. */
    private val model: () -> StoryModel,
    private val keys: KeyKeeper,
    private val store: TextStore,
    private val settings: SettingsKeeper,
    /** Of the same service, for small jobs that a cheaper one does well enough. */
    private val quickModel: () -> StoryModel = model,
) {
    val service: AiService get() = model().service

    /**
     * Ends with an [AiException] when the AI can't help, also in the middle. [paragraphs] is only
     * called when the story isn't saved yet. Its own exceptions pass through.
     */
    fun tell(article: Article, paragraphs: suspend () -> List<String>): Flow<StoryPiece> = flow {
        // Asked for once, so that key and service always belong together.
        val model = model()
        val profile = settings.user.value.chosen
        val language = settings.effective.value.language
        val seconds = settings.effective.value.storySeconds
        val instructions = settings.effective.value.instructions
        val question = Question(
            article.key, article.revision, profile.words.trim(), language, StoryPrompt.VERSION, model.name, seconds, instructions,
        )
        load().firstOrNull { it.question == question }?.let {
            emit(StoryPiece.Start(language, isSaved = true, profile))
            emit(StoryPiece.Text(it.text))
            emit(StoryPiece.End(Usage(it.tokensIn, it.tokensOut)))
            return@flow
        }

        val key = key(model, profile.id)
        val prompt = StoryPrompt.of(article, paragraphs(), profile, language, seconds, instructions)
        val text = StringBuilder()
        emit(StoryPiece.Start(language, isSaved = false, profile))
        write(model, prompt, key).collect { piece ->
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
    }

    /**
     * An answer about the place, from the article and the talk [before]. It is not saved, because nobody
     * asks the same twice. With [goesOn], the story continues after it.
     */
    fun answer(
        article: Article,
        story: String,
        before: List<Exchange>,
        question: String,
        goesOn: Boolean,
        /** What an internet search has found, each with its source. */
        current: List<String> = emptyList(),
        paragraphs: suspend () -> List<String>,
    ): Flow<StoryPiece> = flow {
        val model = model()
        val profile = settings.user.value.chosen
        val language = settings.effective.value.language
        val key = key(model, profile.id)
        val prompt = StoryPrompt.question(
            article, paragraphs(), profile, language, story, before.takeLast(MAX_BEFORE), question, goesOn,
            settings.effective.value.instructions,
            current,
        )
        emit(StoryPiece.Start(language, isSaved = false, profile))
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

    /** A small job that is not told word by word. */
    suspend fun sumUp(prompt: Prompt): String {
        val model = quickModel()
        val text = StringBuilder()
        write(model, prompt, key(model, settings.user.value.chosen.id)).collect { if (it is AiPiece.Text) text.append(it.text) }
        return text.toString()
    }

    private fun key(model: StoryModel, profile: Long): ApiKey {
        val owner = listOf(profile, null).firstOrNull { keys.has(model.keyId, it) }
        if (owner == null && !keys.has(model.keyId, null)) throw AiException(AiProblem.NoKey)
        return keys.key(model.keyId, owner) ?: throw AiException(AiProblem.KeyLost)
    }

    /** One more try after a hiccup, but only as long as nothing has been told. */
    private fun write(model: StoryModel, prompt: Prompt, key: ApiKey): Flow<AiPiece> = flow {
        var hasStarted = false
        suspend fun attempt() = answer(model, prompt, key).collect {
            hasStarted = true
            emit(it)
        }
        val failure = try {
            return@flow attempt()
        } catch (e: AiException) {
            e
        }
        if (hasStarted || failure.problem !in WORTH_ANOTHER_TRY) throw failure
        attempt()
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
        store.write(FILE, Json.encodeToString((listOf(story) + load()).take(MAX_SAVED)))
    }

    private fun load(): List<Saved> = try {
        store.read(FILE)?.let { Json.decodeFromString<List<Saved>>(it) }.orEmpty()
    } catch (_: IllegalArgumentException) {
        emptyList() // A broken file only costs new stories.
    }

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
    )

    @Serializable
    private data class Saved(val question: Question, val text: String, val tokensIn: Int, val tokensOut: Int)

    companion object {
        const val FILE = "stories.json"
        const val MAX_SAVED = 100
        private const val MAX_BEFORE = 10
        val LONGEST_WAIT = 20.seconds
        private val WORTH_ANOTHER_TRY = setOf(AiProblem.NoConnection, AiProblem.ServiceDown)
    }
}
