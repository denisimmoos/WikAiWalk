@file:OptIn(ExperimentalCoroutinesApi::class)

package app.wikaiwalk.core.places

import app.wikaiwalk.core.Clock
import app.wikaiwalk.core.settings.Settings
import app.wikaiwalk.core.settings.isFound
import app.wikaiwalk.core.storage.TextStore
import app.wikaiwalk.core.storage.saved
import app.wikaiwalk.core.wiki.FoundPlace
import app.wikaiwalk.core.wiki.WikiException
import app.wikaiwalk.core.wiki.WikiProblem
import app.wikaiwalk.core.wiki.WikipediaClient
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.flow.emitAll
import kotlinx.serialization.json.Json

/** What was found for the [words]. Nothing was asked while they are empty. */
data class PlaceSearchState(
    val words: String = "",
    val places: List<FoundPlace> = emptyList(),
    val isSearching: Boolean = false,
    /** Why there is nothing, or not everything. */
    val problem: WikiProblem? = null,
) {
    val areas: List<FoundPlace> get() = places.filter { it.isArea }
    val sights: List<FoundPlace> get() = places.filter { !it.isArea }
    val isNothingFound: Boolean get() = words.isNotEmpty() && places.isEmpty() && !isSearching && problem == null
}

/** Finds towns and sights anywhere in the world by their name, in the Wikipedia of the user's language and in the English one. */
class PlaceSearch(
    private val client: WikipediaClient,
    private val clock: Clock,
    private val isConnected: () -> Boolean,
    private val settings: () -> Settings,
) {
    /** Wikipedia has asked for a pause until then. */
    private var quietUntilMillis = 0L

    /**
     * Follows what the user is typing. It asks only after a pause, and an answer to older words is never shown. What
     * was found before stays as long as it fits the new words too, so that the list doesn't flicker.
     */
    fun results(typed: Flow<String>): Flow<PlaceSearchState> = flow {
        var known = emptyList<FoundPlace>()
        emitAll(
            typed.transformLatest { text ->
                val words = text.trim()
                known = if (words.isEmpty()) emptyList() else known.filter { it.isNamed(words) }
                if (words.isEmpty()) return@transformLatest emit(PlaceSearchState())
                emit(PlaceSearchState(words, known, isSearching = true))
                delay(PAUSE_MILLIS)
                if (!isConnected()) return@transformLatest emit(PlaceSearchState(words, known, problem = WikiProblem.NoConnection))
                delay(quietUntilMillis - clock.nowMillis())
                val now = settings()
                val languages = listOf(now.language, "en").distinct()
                val answers = mutableListOf<List<FoundPlace>>()
                var problem: WikiProblem? = null
                suspend fun ask(how: suspend (language: String) -> List<FoundPlace>) {
                    for (language in languages) {
                        // The other language is on the same servers.
                        if (problem == WikiProblem.TooManyRequests || problem == WikiProblem.NoConnection) return
                        try {
                            answers += how(language)
                        } catch (e: WikiException) {
                            problem = e.problem
                            if (e.problem == WikiProblem.TooManyRequests) quietUntilMillis = clock.nowMillis() + e.waitMillis
                        }
                        known = bestFirst(words, answers.flatten())
                        emit(PlaceSearchState(words, known, isSearching = true))
                    }
                }
                ask { client.beginningWith(now, it, words) }
                // For example "Eiffel Tower Paris", or a word in the middle of a name.
                if (known.size < ENOUGH && problem == null) ask { client.mentioning(now, it, words) }
                emit(PlaceSearchState(words, known, problem = problem.takeIf { known.isEmpty() }))
            },
        )
    }

    companion object {
        const val PAUSE_MILLIS = 400L

        /** With fewer, the app also searches in the texts. */
        const val ENOUGH = 3
        internal const val MOST = 20
    }
}

private fun FoundPlace.isNamed(words: String) = isFound(words, "", listOf(article.title))

/** The same place in another language counts once. Whatever has exactly this name comes first, then what has it in its name. */
internal fun bestFirst(words: String, found: List<FoundPlace>): List<FoundPlace> = found
    .distinctBy { it.article.wikidataId ?: it.article.key }
    .sortedBy { if (it.article.title.equals(words, ignoreCase = true)) 0 else if (it.isNamed(words)) 1 else 2 }
    .take(PlaceSearch.MOST)

/** Where the user has gone by a search, the last one first. It stays on this phone. */
class SearchHistory(private val store: TextStore) {
    // A broken file only costs the list.
    private val mutablePlaces = MutableStateFlow(store.saved<List<FoundPlace>>(FILE).orEmpty())
    val places: StateFlow<List<FoundPlace>> = mutablePlaces

    @Synchronized
    fun add(place: FoundPlace) = save((listOf(place) + places.value.filter { it.article.key != place.article.key }).take(MOST))

    @Synchronized
    fun clear() = save(emptyList())

    private fun save(all: List<FoundPlace>) {
        mutablePlaces.value = all
        store.writeSoon(FILE) { Json.encodeToString(all) }
    }

    companion object {
        const val FILE = "searches.json"
        const val MOST = 10
    }
}
