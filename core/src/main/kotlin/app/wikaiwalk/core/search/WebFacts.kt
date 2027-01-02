package app.wikaiwalk.core.search

import app.wikaiwalk.core.WallClock
import app.wikaiwalk.core.ai.AiException
import app.wikaiwalk.core.ai.AiProblem
import app.wikaiwalk.core.ai.AiService
import app.wikaiwalk.core.ai.AiStories
import app.wikaiwalk.core.ai.Audience
import app.wikaiwalk.core.ai.KeyKeeper
import app.wikaiwalk.core.ai.StoryPiece
import app.wikaiwalk.core.ai.Usage
import app.wikaiwalk.core.places.Place
import app.wikaiwalk.core.settings.SettingsKeeper
import app.wikaiwalk.core.storage.TextStore
import app.wikaiwalk.core.storage.saved
import app.wikaiwalk.core.wiki.Article
import app.wikaiwalk.core.wiki.Mention
import app.wikaiwalk.core.wiki.PlaceMentions
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.time.Instant
import java.time.ZoneId
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.EmptyCoroutineContext

/** What the internet search knows about a place. */
sealed interface FactsState {
    /** For a tapped place, what is there already: the [pages], and then the first sentences of the [summary]. */
    data class Searching(val pages: List<String> = emptyList(), val summary: String? = null) : FactsState

    /** Also when there is nothing in it. */
    data class Found(
        val facts: Facts,
        val foundAtMillis: Long,
        /** Of its summary, see [AiStories.manner]. */
        val manner: Int? = null,
        /** Only when it wasn't the usual one for this job. */
        val writer: String? = null,
    ) : FactsState
    data class Failed(val problem: AiProblem, val detail: String?, val service: AiService, val isSearch: Boolean) : FactsState
}

/**
 * Searches the internet for what is current at a place, and only after "Listen". The AI of the user
 * sums it up. Pages are kept for three days, so the same place isn't searched twice.
 */
class WebFacts(
    /** The one that the user has chosen. */
    private val client: () -> WebSearch,
    private val names: PlaceNames,
    private val stories: AiStories,
    private val keys: KeyKeeper,
    private val store: TextStore,
    private val settings: SettingsKeeper,
    private val clock: WallClock,
    private val background: CoroutineContext = EmptyCoroutineContext,
    /** What Wikipedia says about places without an article. The searches of the internet leave it out. */
    private val wikipedia: PlaceMentions? = null,
    private val zone: () -> ZoneId = { ZoneId.systemDefault() },
) : QuestionSearch {
    private val mutableStates = MutableStateFlow<Map<String, FactsState>>(emptyMap())

    /** By the key of the article. */
    val states: StateFlow<Map<String, FactsState>> = mutableStates

    /** Shows what was found before. It never asks anybody. */
    suspend fun show(article: Article) {
        if (states.value[article.key] is FactsState.Searching) return
        val saved = withContext(background) { if (isOn) saved(article.key)?.found(style(hasTone = false)) else null }
        mutableStates.update { if (saved == null) it - article.key else it + (article.key to saved) }
    }

    /**
     * Searches for a place that the user has tapped on the map and that has no article. The summary says
     * what it is. Without town and address, any restaurant with this name could be found.
     */
    suspend fun summarize(place: Place) {
        val sight = place.sight ?: return
        val where = sight.where
        if (!isOn) return
        val known = withContext(background) { saved(TAPPED + place.article.key)?.found(style()) }
            ?: FactsState.Found(Facts(emptyList()), clock.epochMillis()).takeIf { where.isEmpty() }
        if (known != null) {
            mutableStates.update { it + (place.article.key to known.copy(manner = stories.manner)) }
            return
        }
        run(place.article) {
            find(place.article, TAPPED + place.article.key, wantsSummary = true, known = { mentions(place).map(Mention::page) }) {
                val name = PlaceName(where, sight.website)
                name to listOf("${place.article.title} $where")
            }
        }
    }

    /** The summary as a story that is ready to be read, or null. While a search is running, this waits for it. */
    suspend fun story(article: Article): Flow<StoryPiece>? {
        withTimeoutOrNull(LONGEST_WAIT_MILLIS) { states.first { it[article.key] !is FactsState.Searching } }
        val found = withContext(background) { if (isOn) saved(TAPPED + article.key)?.found(style()) else null } ?: return null
        val summary = found.facts.summary ?: return null
        val text = "${article.title}. $summary"
        return flowOf(
            StoryPiece.Start(settings.effective.value.language, isSaved = true, settings.user.value.chosen, writer = found.writer ?: stories.quickWriter),
            StoryPiece.Text(text),
            StoryPiece.End(Usage(0, 0)),
        )
    }

    /** The pages about a place without an article, and where it is. */
    data class Pages(val near: String, val pages: List<WebPage>, val foundAtMillis: Long, val failure: AiException? = null, val service: AiService? = null)

    /**
     * For the guide. The tap on its button is the wish to search, so the switch doesn't matter. When
     * nobody knows the town, [neighbours] say where the place is. [beforeSearch] can stop it.
     */
    suspend fun pages(place: Place, neighbours: List<String>, beforeSearch: () -> Unit): Pages = withContext(background) {
        val key = TAPPED + place.article.key
        val sight = place.sight
        val where = sight?.where.orEmpty()
        // The card may be searching for the same place right now.
        withTimeoutOrNull(LONGEST_WAIT_MILLIS) { states.first { it[place.article.key] !is FactsState.Searching } }
        (saved(key) ?: saved(WIKIPEDIA + key))?.let { return@withContext Pages(it.town, it.pages, it.foundAtMillis) }
        beforeSearch()
        var near = where.ifEmpty { neighbours.joinToString(", ") }
        val mentions = mentions(place)
        val known = mentions.map(Mention::page)
        if (mentions.any { it.isAbout }) {
            // The internet is only for what Wikipedia doesn't have. The card can still look there for opening hours.
            val found = Search(WIKIPEDIA + key, near, sight?.website, known, clock.epochMillis()).also(::save)
            return@withContext Pages(near, known, found.foundAtMillis)
        }
        try {
            val found = search(key, known = { known }) {
                val name = if (where.isEmpty()) place.article.wikidataId?.let { names.of(it, settings.effective.value.language) } else null
                name?.town?.let { near = it }
                PlaceName(near, sight?.website ?: name?.website) to listOf("${place.article.title} $near".trim())
            }
            Pages(near, found.pages, found.foundAtMillis)
        } catch (e: Failure) {
            Pages(near, known, clock.epochMillis(), e.why, e.service)
        }
    }

    private suspend fun mentions(place: Place) = wikipedia?.mentions(place.article, place.sight?.town.orEmpty()).orEmpty()

    /** The user has asked, and that is the wish to search. So the switch doesn't matter here either. */
    override val isReady: Boolean get() = keys.has(client().service.name, null)

    /** Not saved, because nobody asks the same twice. */
    override suspend fun search(article: Article, words: String): Pages = withContext(background) {
        val name = article.wikidataId?.let { withTimeoutOrNull(LONGEST_NAME_WAIT_MILLIS) { names.of(it, article.language) } }
        val near = name?.town.orEmpty()
        // The AI should have named both. Without them, any castle could be found.
        val question = listOf(article.title, near).filter { !words.contains(it, ignoreCase = true) } + words
        try {
            val found = ask(article.key) { PlaceName(near, name?.website) to listOf(question.joinToString(" ").trim()) }
            Pages(near, found.pages, found.foundAtMillis)
        } catch (e: Failure) {
            Pages(near, emptyList(), clock.epochMillis(), e.why, e.service)
        }
    }

    /** After "Listen", for the text on the screen. The voice tells only the story. Never throws. */
    suspend fun search(article: Article) {
        // Without Wikidata, nobody knows in which town it is. Any castle could be found then.
        if (!isOn || article.wikidataId == null) return
        // A painting has no opening hours.
        if (article.isOffMap) return
        // Its summary was the story.
        if ((states.value[article.key] as? FactsState.Found)?.facts?.summary != null) return
        run(article) {
            find(article, article.key, wantsSummary = false) {
                val name = names.of(article.wikidataId, article.language) ?: throw AiException(AiProblem.NoConnection)
                name to questions(article.language).map { "${article.title} ${name.town.orEmpty()} $it".replace("  ", " ") }
            }
        }
    }

    private suspend fun run(article: Article, find: suspend () -> FactsState.Found) {
        mutableStates.update { it + (article.key to FactsState.Searching()) }
        val manner = stories.manner
        val state = try {
            withContext(background) { find() }
        } catch (e: CancellationException) {
            mutableStates.update { it - article.key }
            throw e
        } catch (e: Failure) {
            FactsState.Failed(e.why.problem, e.why.detail, e.service, e.isSearch)
        }
        mutableStates.update { it + (article.key to if (state is FactsState.Found) state.copy(manner = manner) else state) }
    }

    /** For the answers to questions. */
    fun lines(article: Article): List<String> {
        val found = states.value[article.key] as? FactsState.Found ?: return emptyList()
        val summary = found.facts.summary?.takeIf { found.manner == null || found.manner == stories.manner }?.let { "$it (${found.facts.summaryUrls.mapNotNull(::hostOf).joinToString()}, read on ${dayOf(found.foundAtMillis)})" }
        return listOfNotNull(summary) + found.facts.facts.map { "${it.text} (${hostOf(it.url)}, read on ${dayOf(found.foundAtMillis)})" }
    }

    private val isOn get() = settings.effective.value.searchesInternet

    /**
     * Only a summary has a tone. Bare facts are the same for every profile with the same language. After a change
     * of the AI, the new one reads the saved pages again.
     */
    private fun style(hasTone: Boolean = true) = Style(
        settings.effective.value.language,
        if (hasTone) listOfNotNull(settings.user.value.chosen.words.trim().ifEmpty { null }, audience()).joinToString("\n") else "",
        stories.quickWriter,
    )

    /** Null for the usual one, so that what older versions have saved still counts. */
    private fun audience() = settings.effective.value.audience.takeIf { it != Audience() }?.let { it.agesText + "\n" + it.sizeText }

    /** [questions] is only asked when nothing is saved under [key]. */
    private suspend fun find(
        article: Article,
        key: String,
        wantsSummary: Boolean,
        known: suspend () -> List<WebPage> = { emptyList() },
        questions: suspend () -> Pair<PlaceName, List<String>>,
    ): FactsState.Found {
        val style = style(hasTone = wantsSummary)
        val saved = saved(key)
        saved?.found(style)?.let { return it }
        // Without the AI, nobody could sum the pages up, and the search would be paid for nothing.
        val search = saved ?: search(key, beforeSearch = ::requireAi, known, questions)
        if (search.pages.isEmpty()) return FactsState.Found(Facts(emptyList()), search.foundAtMillis)
        val prompt = FactsPrompt.of(
            article.title, search.town, search.website, search.pages, style.words, style.language, dayOf(clock.epochMillis()),
            wantsSummary,
        )
        val urls = search.pages.map { it.url }
        fun show(state: FactsState) = mutableStates.update { it + (article.key to state) }
        if (wantsSummary) show(FactsState.Searching(urls))
        val written = try {
            stories.sumUp(prompt) { text ->
                if (wantsSummary) FactsPrompt.readBeginning(text, search.pages)?.let { (summary, own) -> show(FactsState.Searching(own, summary)) }
            }
        } catch (e: AiException) {
            throw Failure(e, stories.service, isSearch = false)
        }
        val facts = FactsPrompt.read(written.text, search.pages).let { if (wantsSummary) it else it.copy(summary = null, summaryUrls = emptyList()) }
        val summary = Summary(style, facts, written.writer.takeIf { it != style.writer })
        save(search.copy(summaries = (listOf(summary) + search.summaries).take(MAX_SUMMARIES)))
        return FactsState.Found(summary.facts, search.foundAtMillis, writer = summary.writer)
    }

    private fun requireAi() = try {
        stories.requireAi()
    } catch (e: AiException) {
        throw Failure(e, stories.service, isSearch = false)
    }

    /** [known] are pages that are there without the search. They come first. */
    private suspend fun search(
        place: String,
        beforeSearch: () -> Unit = {},
        known: suspend () -> List<WebPage> = { emptyList() },
        questions: suspend () -> Pair<PlaceName, List<String>>,
    ): Search = coroutineScope {
        // At the same time, because the user waits.
        val first = async { known() }
        val search = try {
            ask(place, beforeSearch, questions)
        } catch (e: Failure) {
            first.cancel()
            throw e
        }
        search.copy(pages = first.await() + search.pages).also(::save)
    }

    private suspend fun ask(place: String, beforeSearch: () -> Unit = {}, questions: suspend () -> Pair<PlaceName, List<String>>): Search {
        val client = client()
        return try {
            val key = keys.key(client.service.name, null)
                ?: throw AiException(if (keys.has(client.service.name, null)) AiProblem.KeyLost else AiProblem.NoKey)
            beforeSearch()
            val (name, all) = questions()
            // At most two searches. One of them is enough when the other one fails.
            val answers = coroutineScope {
                all.map { words ->
                    async {
                        try {
                            Result.success(client.search(words, name.website, key))
                        } catch (e: AiException) {
                            Result.failure(e)
                        }
                    }
                }.awaitAll()
            }
            if (answers.all { it.isFailure }) throw checkNotNull(answers.first().exceptionOrNull())
            val pages = answers.flatMap { it.getOrDefault(emptyList()) }.groupBy { it.url }.values
                .map { same -> same.first().copy(text = same.map { it.text }.distinct().joinToString("\n")) }
            Search(place, name.town.orEmpty(), name.website, pages, clock.epochMillis())
        } catch (e: AiException) {
            throw Failure(e, client.service, isSearch = true)
        }
    }

    /** In the language of the article, which is usually that of the place. */
    private fun questions(language: String) = QUESTIONS[language] ?: QUESTIONS.getValue("en")

    private fun dayOf(millis: Long) = Instant.ofEpochMilli(millis).atZone(zone()).toLocalDate()

    private fun saved(key: String) =
        load().firstOrNull { it.article == key && clock.epochMillis() - it.foundAtMillis in 0 until KEEP_MILLIS }

    private fun save(search: Search) =
        store.write(FILE, Json.encodeToString((listOf(search) + load().filterNot { it.article == search.article }).take(MAX_SAVED)))

    private fun load(): List<Search> = store.saved<List<Search>>(FILE).orEmpty() // A broken file only costs new searches.

    private class Failure(val why: AiException, val service: AiService, val isSearch: Boolean) : Exception(why)

    /** What changes the words, but not the search. */
    @Serializable
    private data class Style(
        val language: String,
        val words: String,
        /** Versions up to 0.73.3 have not written down which AI it was. */
        val writer: String = "",
    )

    @Serializable
    private data class Summary(val style: Style, val facts: Facts, /** See [FactsState.Found.writer]. */ val writer: String? = null)

    @Serializable
    private data class Search(
        val article: String,
        val town: String,
        val website: String?,
        val pages: List<WebPage>,
        val foundAtMillis: Long,
        val summaries: List<Summary> = emptyList(),
    ) {
        fun found(style: Style) = summaries.firstOrNull { it.style == style }?.let { FactsState.Found(it.facts, foundAtMillis, writer = it.writer) }
    }

    companion object {
        const val FILE = "web-facts.json"
        const val KEEP_MILLIS = 3 * 24 * 3_600_000L

        /** A place can also be asked for after "Listen", and then other things are searched. */
        private const val TAPPED = "tapped:"

        /** Before the other sign, when Wikipedia was enough and the internet wasn't asked. */
        private const val WIKIPEDIA = "wikipedia:"
        private const val LONGEST_WAIT_MILLIS = 25_000L
        private const val LONGEST_NAME_WAIT_MILLIS = 3_000L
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

private fun Mention.page() = WebPage(title, url, text)
