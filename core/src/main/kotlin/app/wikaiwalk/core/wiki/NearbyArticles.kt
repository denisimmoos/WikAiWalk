package app.wikaiwalk.core.wiki

import app.wikaiwalk.core.Clock
import app.wikaiwalk.core.RetryPause
import app.wikaiwalk.core.WallClock
import app.wikaiwalk.core.location.Position
import app.wikaiwalk.core.location.distanceMeters
import app.wikaiwalk.core.settings.Settings
import app.wikaiwalk.core.storage.TextStore
import app.wikaiwalk.core.storage.saved
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

data class NearbyState(
    /** Null until the first answer. */
    val articles: List<Article>? = null,
    val searching: Boolean = false,
    /** Why the last search failed. The articles are saved ones then. */
    val problem: WikiProblem? = null,
    /** Nobody knows which Wikipedia is the local one, so the user should say so. */
    val isCountryUnknown: Boolean = false,
    /** There is no internet, and they are from an area that the user has saved. */
    val isFromArea: Boolean = false,
)

/** Which Wikipedias are searched at a point, besides that of the user's own language. */
private data class Wikis(
    val languages: List<String>,
    /** All of them, or only the one that knows the place best. */
    val areAllWanted: Boolean,
    val isCountryUnknown: Boolean = false,
) {
    /** A saved search with others is not up to date. */
    val key = (if (areAllWanted) "+" else "") + languages.joinToString(",")
}

/**
 * Adds the articles of another language. A place that both know stays in the language of [first].
 */
internal fun joined(first: List<Article>, second: List<Article>): List<Article> {
    val others = second.filter { it.wikidataId != null }.associateBy { it.wikidataId }
    val both = first.mapNotNull { it.wikidataId }.toSet()
    return first.map { article ->
        val other = others[article.wikidataId] ?: return@map article
        article.copy(isBroad = article.isBroad || other.isBroad)
    } + second.filter { it.wikidataId == null || it.wikidataId !in both }
}

/**
 * Finds the articles around a point, in the user's language and in that of the country, or in the
 * Wikipedias that the user has chosen. Uses saved answers first, and asks Wikipedia only after [SEARCH_AGAIN_METERS] of walking or [SEARCH_AGAIN_MILLIS].
 * While nobody looks at the list, only what is near matters, and the way can be longer.
 */
class NearbyArticles(
    private val client: WikipediaClient,
    private val store: TextStore,
    clock: Clock,
    private val wallClock: WallClock,
    private val country: CountrySource,
    private val isConnected: () -> Boolean = { true },
    /** What is in an area that the user has saved. */
    private val inArea: (Position) -> List<Article>? = { null },
    private val isWatched: () -> Boolean = { true },
    private val settings: () -> Settings,
) {
    private var searches: List<Search>? = null
    private val pause = RetryPause(clock, isConnected)
    private var lastProblem: WikiProblem? = null
    private var lastAddress: String? = null

    /** While a search runs, older positions are dropped, so the next search uses the newest one. */
    fun around(positions: Flow<Position>): Flow<NearbyState> = flow {
        positions.conflate().collect { position ->
            val settings = settings()
            if (settings.wikiAddress != lastAddress) {
                // The pauses were for the server before.
                lastAddress = settings.wikiAddress
                pause.reset()
                lastProblem = null
            }
            val wikis = wikis(settings, position)
            val saved = saved(settings, position, wikis)
            val area = if (isConnected()) null else inArea(position)
            if (area != null) {
                emit(NearbyState(area.with(saved?.articles), isFromArea = true))
            } else if (saved != null && isFresh(saved, position, wikis)) {
                emit(NearbyState(saved.articles, isCountryUnknown = wikis.isCountryUnknown))
            } else {
                val state = NearbyState(saved?.articles, problem = lastProblem, isCountryUnknown = wikis.isCountryUnknown)
                if (!pause.isOver) {
                    emit(state.orArea(position))
                } else {
                    emit(state.copy(searching = true))
                    emit(search(settings, position, wikis).copy(isCountryUnknown = wikis.isCountryUnknown).orArea(position))
                }
            }
        }
    }.distinctUntilChanged()

    /** The phone can think that it is connected and still get no answer. */
    private fun NearbyState.orArea(position: Position): NearbyState {
        if (problem != WikiProblem.NoConnection) return this
        return copy(articles = (inArea(position) ?: return this).with(articles), problem = null, isFromArea = true)
    }

    private fun List<Article>.with(saved: List<Article>?) = joined(this, saved.orEmpty()).distinctBy { it.key }

    private fun wikis(settings: Settings, position: Position): Wikis {
        settings.wikis?.let { return Wikis(it, areAllWanted = true) }
        val countries = countriesAt(position).ifEmpty { listOfNotNull(settings.country) }
        return Wikis(countries.flatMap(::languagesOf).distinct(), areAllWanted = false, isCountryUnknown = countries.isEmpty())
    }

    private var lastCountries: Pair<Position, List<String>>? = null

    /** Comparing with all borders of the world for every few steps would only cost battery. */
    private fun countriesAt(position: Position): List<String> {
        lastCountries?.let { (there, countries) ->
            if (distanceMeters(there.latitude, there.longitude, position.latitude, position.longitude) < SAME_COUNTRY_METERS) return countries
        }
        return country.at(position.latitude, position.longitude).also { lastCountries = position to it }
    }

    private suspend fun search(settings: Settings, position: Position, wikis: Wikis): NearbyState {
        val answers = LinkedHashMap<String, NearbyAnswer>()
        var failure: WikiException? = null

        /** After a failure nothing more is asked. What is there already is still used. */
        suspend fun ask(language: String) {
            if (failure != null || language in answers) return
            try {
                answers[language] = client.nearby(settings, language, position.latitude, position.longitude)
            } catch (e: WikiException) {
                failure = e
            }
        }

        val own = settings.language
        val known = if (wikis.areAllWanted) null else knownLocalLanguage(settings, position, wikis)
        val candidates = if (known != null) listOf(known) else wikis.languages
        ask(own)
        candidates.forEach { ask(it) }
        // The language with the most articles knows the place best.
        val local = candidates.filter { it in answers }.maxByOrNull { answers.getValue(it).articles.size }
        val wanted = if (wikis.areAllWanted) candidates else listOfNotNull(local)
        if (!wikis.areAllWanted && answers.values.all { it.articles.isEmpty() }) ask(FALLBACK_LANGUAGE)

        failure?.let {
            lastProblem = it.problem
            pause.begin(it.waitMillis)
        }
        val articles = (listOf(own) + wanted + listOfNotNull(FALLBACK_LANGUAGE.takeUnless { wikis.areAllWanted || it in candidates })).distinct()
            .mapNotNull { answers[it]?.articles }
            .fold(emptyList(), ::joined)
        val saved = saved(settings, position, wikis)
        if (failure != null && (articles.isEmpty() || saved != null && saved.articles.size > articles.size)) {
            return NearbyState(saved?.articles, problem = lastProblem)
        }
        val isComplete = failure == null && answers.values.all { it.complete }
        remember(
            Search(
                settings.wikiAddress,
                own,
                position.latitude,
                position.longitude,
                wallClock.epochMillis(),
                isComplete,
                articles,
                localLanguage = if (wikis.areAllWanted) null else if (failure == null) local else known,
                wikis = wikis.key,
                coveredMeters = answers.filterKeys { it == own || it in wanted }.values.filter { it.isCut }
                    .minOfOrNull { answer -> answer.articles.maxOfOrNull { it.distanceFrom(position.latitude, position.longitude) } ?: 0.0 }
                    ?: WikipediaClient.SEARCH_RADIUS_METERS.toDouble(),
            ),
        )
        if (isComplete) {
            pause.reset()
            lastProblem = null
        } else if (failure == null) {
            pause.begin()
        }
        return NearbyState(articles, problem = lastProblem)
    }

    /**
     * Which language knows a region best is compared only once, because every comparison costs requests.
     * Next to a border and behind it, there are others to compare.
     */
    private fun knownLocalLanguage(settings: Settings, position: Position, wikis: Wikis): String? = load()
        .filter { it.address == settings.wikiAddress && it.localLanguage != null && it.wikis == wikis.key && it.distanceTo(position) < SAME_REGION_METERS }
        .minByOrNull { it.distanceTo(position) }
        ?.localLanguage

    private fun isFresh(search: Search, position: Position, wikis: Wikis): Boolean =
        search.complete && search.wikis == wikis.key &&
            wallClock.epochMillis() - search.savedAtMillis in 0 until SEARCH_AGAIN_MILLIS &&
            search.distanceTo(position) < if (isWatched()) SEARCH_AGAIN_METERS else search.reachMeters

    /** The closest saved search that still covers the position, however old it is. */
    private fun saved(settings: Settings, position: Position, wikis: Wikis): Search? = load()
        .filter { it.address == settings.wikiAddress && it.language == settings.language }
        .filter { it.distanceTo(position) < WikipediaClient.SEARCH_RADIUS_METERS }
        .minWithOrNull(compareBy({ !isFresh(it, position, wikis) }, { it.distanceTo(position) }))

    private fun load(): List<Search> = searches ?: run {
        // A broken file only costs new requests.
        store.saved<List<Search>>(FILE).orEmpty().also { searches = it }
    }

    private fun remember(search: Search) {
        // A search replaces those it makes useless, so the file doesn't fill up while standing still.
        val others = load().filterNot {
            it.address == search.address && it.language == search.language &&
                distanceMeters(it.latitude, it.longitude, search.latitude, search.longitude) < SEARCH_AGAIN_METERS / 2
        }
        val all = (listOf(search) + others).take(MAX_SAVED)
        searches = all
        store.write(FILE, Json.encodeToString(all))
    }

    @Serializable
    private data class Search(
        val address: String,
        val language: String,
        val latitude: Double,
        val longitude: Double,
        val savedAtMillis: Long,
        val complete: Boolean,
        val articles: List<Article>,
        /** Null when only the user's own language was asked. */
        val localLanguage: String?,
        /** Null in searches of older versions, which are only used until there is a new one. */
        val wikis: String? = null,
        /** All places up to here are in it. Null in searches of older versions. */
        val coveredMeters: Double? = null,
    ) {
        /** So far the user can walk and still has everything around. */
        val reachMeters get() = ((coveredMeters ?: 0.0) - AHEAD_METERS).coerceAtLeast(SEARCH_AGAIN_METERS)

        fun distanceTo(position: Position) =
            distanceMeters(latitude, longitude, position.latitude, position.longitude)
    }

    companion object {
        const val SEARCH_AGAIN_METERS = 300.0
        const val SEARCH_AGAIN_MILLIS = 15 * 60_000L

        /** What a walk with the screen off must know in front of it, also for "nothing near" at the end of a tour. */
        private const val AHEAD_METERS = 400.0
        private const val FALLBACK_LANGUAGE = "en"
        private const val SAME_COUNTRY_METERS = 50.0
        private const val SAME_REGION_METERS = 5_000.0
        private const val MAX_SAVED = 50
        private const val FILE = "nearby.json"
    }
}
