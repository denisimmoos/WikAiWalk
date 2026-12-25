package app.wikaiwalk.core.search

import app.wikaiwalk.core.WallClock
import app.wikaiwalk.core.ai.AiException
import app.wikaiwalk.core.ai.AiProblem
import app.wikaiwalk.core.ai.AiService
import app.wikaiwalk.core.ai.AiStories
import app.wikaiwalk.core.ai.KeyKeeper
import app.wikaiwalk.core.settings.SettingsKeeper
import app.wikaiwalk.core.storage.TextStore
import app.wikaiwalk.core.wiki.Article
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.time.Instant
import java.time.ZoneId
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.EmptyCoroutineContext

/** What the internet search knows about a place. */
sealed interface FactsState {
    data object Searching : FactsState

    /** Also when there is nothing in it. */
    data class Found(val facts: Facts, val foundAtMillis: Long) : FactsState
    data class Failed(val problem: AiProblem, val detail: String?, val service: AiService) : FactsState
}

/**
 * Searches the internet for what is current at a place, and only after "Listen". The AI of the user
 * sums it up. Pages are kept for three days, so the same place isn't searched twice.
 */
class WebFacts(
    private val client: TavilyClient,
    private val names: PlaceNames,
    private val stories: AiStories,
    private val keys: KeyKeeper,
    private val store: TextStore,
    private val settings: SettingsKeeper,
    private val clock: WallClock,
    private val background: CoroutineContext = EmptyCoroutineContext,
    private val zone: () -> ZoneId = { ZoneId.systemDefault() },
) {
    private val mutableStates = MutableStateFlow<Map<String, FactsState>>(emptyMap())

    /** By the key of the article. */
    val states: StateFlow<Map<String, FactsState>> = mutableStates

    /** Shows what was found before. It never asks anybody. */
    suspend fun show(article: Article) {
        if (states.value[article.key] == FactsState.Searching) return
        val saved = withContext(background) { if (isOn) saved(article)?.found(style()) else null }
        mutableStates.update { if (saved == null) it - article.key else it + (article.key to saved) }
    }

    /** Never throws. The words for the end of the story, or null. */
    suspend fun search(article: Article): String? {
        // Without Wikidata, nobody knows in which town it is. Any castle could be found then.
        if (!isOn || article.wikidataId == null) return null
        mutableStates.update { it + (article.key to FactsState.Searching) }
        val state = try {
            withContext(background) { find(article, article.wikidataId) }
        } catch (e: CancellationException) {
            mutableStates.update { it - article.key }
            throw e
        } catch (e: Failure) {
            FactsState.Failed(e.why.problem, e.why.detail, e.service)
        }
        mutableStates.update { it + (article.key to state) }
        return (state as? FactsState.Found)?.facts?.ending
    }

    /** For the answers to questions. */
    fun lines(article: Article): List<String> {
        val found = states.value[article.key] as? FactsState.Found ?: return emptyList()
        return found.facts.facts.map { "${it.text} (${hostOf(it.url)}, read on ${dayOf(found.foundAtMillis)})" }
    }

    private val isOn get() = settings.effective.value.searchesInternet

    private fun style() = Style(settings.effective.value.language, settings.user.value.chosen.words.trim())

    private suspend fun find(article: Article, wikidataId: String): FactsState.Found {
        val style = style()
        val saved = saved(article)
        saved?.found(style)?.let { return it }
        val search = saved ?: search(article, wikidataId)
        if (search.pages.isEmpty()) return FactsState.Found(Facts(emptyList(), null), search.foundAtMillis)
        val prompt = FactsPrompt.of(
            article.title, search.town, search.website, search.pages, style.words, style.language, dayOf(clock.epochMillis()),
        )
        val answer = try {
            stories.sumUp(prompt)
        } catch (e: AiException) {
            throw Failure(e, stories.service)
        }
        val summary = Summary(style, FactsPrompt.read(answer, search.pages))
        save(search.copy(summaries = (listOf(summary) + search.summaries).take(MAX_SUMMARIES)))
        return FactsState.Found(summary.facts, search.foundAtMillis)
    }

    private suspend fun search(article: Article, wikidataId: String): Search = try {
        val key = keys.key(AiService.Tavily.name, null)
            ?: throw AiException(if (keys.has(AiService.Tavily.name, null)) AiProblem.KeyLost else AiProblem.NoKey)
        val name = names.of(wikidataId, article.language) ?: throw AiException(AiProblem.NoConnection)
        val town = name.town ?: ""
        // At most two searches. One of them is enough when the other one fails.
        val answers = coroutineScope {
            questions(article.language).map { words ->
                async {
                    try {
                        Result.success(client.search("${article.title} $town $words".replace("  ", " "), name.website, key))
                    } catch (e: AiException) {
                        Result.failure(e)
                    }
                }
            }.awaitAll()
        }
        if (answers.all { it.isFailure }) throw checkNotNull(answers.first().exceptionOrNull())
        val pages = answers.flatMap { it.getOrDefault(emptyList()) }.groupBy { it.url }.values
            .map { same -> same.first().copy(text = same.map { it.text }.distinct().joinToString("\n")) }
        Search(article.key, town, name.website, pages, clock.epochMillis()).also(::save)
    } catch (e: AiException) {
        throw Failure(e, AiService.Tavily)
    }

    /** In the language of the article, which is usually that of the place. */
    private fun questions(language: String) = QUESTIONS[language] ?: QUESTIONS.getValue("en")

    private fun dayOf(millis: Long) = Instant.ofEpochMilli(millis).atZone(zone()).toLocalDate()

    private fun saved(article: Article) =
        load().firstOrNull { it.article == article.key && clock.epochMillis() - it.foundAtMillis in 0 until KEEP_MILLIS }

    private fun save(search: Search) =
        store.write(FILE, Json.encodeToString((listOf(search) + load().filterNot { it.article == search.article }).take(MAX_SAVED)))

    private fun load(): List<Search> = try {
        store.read(FILE)?.let { Json.decodeFromString<List<Search>>(it) }.orEmpty()
    } catch (_: IllegalArgumentException) {
        emptyList() // A broken file only costs new searches.
    }

    private class Failure(val why: AiException, val service: AiService) : Exception(why)

    /** What changes the words, but not the search. */
    @Serializable
    private data class Style(val language: String, val words: String)

    @Serializable
    private data class Summary(val style: Style, val facts: Facts)

    @Serializable
    private data class Search(
        val article: String,
        val town: String,
        val website: String?,
        val pages: List<WebPage>,
        val foundAtMillis: Long,
        val summaries: List<Summary> = emptyList(),
    ) {
        fun found(style: Style) = summaries.firstOrNull { it.style == style }?.let { FactsState.Found(it.facts, foundAtMillis) }
    }

    companion object {
        const val FILE = "web-facts.json"
        const val KEEP_MILLIS = 3 * 24 * 3_600_000L
        private const val MAX_SAVED = 50
        private const val MAX_SUMMARIES = 5
        private val QUESTIONS = mapOf(
            "en" to listOf("opening hours tickets", "events news tips for visitors"),
            "de" to listOf("Öffnungszeiten Eintritt", "Veranstaltungen Aktuelles Tipps für Besucher"),
            "fr" to listOf("horaires d'ouverture tarifs", "événements actualités conseils de visite"),
            "it" to listOf("orari di apertura biglietti", "eventi notizie consigli per la visita"),
            "es" to listOf("horario de apertura entradas", "eventos noticias consejos para la visita"),
        )
    }
}
