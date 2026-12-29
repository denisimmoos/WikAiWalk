package app.wikaiwalk.core.places

import app.wikaiwalk.core.WallClock
import app.wikaiwalk.core.ai.AiException
import app.wikaiwalk.core.ai.ApiKey
import app.wikaiwalk.core.search.KnownNames
import app.wikaiwalk.core.search.PlaceNames
import app.wikaiwalk.core.sights.GeoapifyClient
import app.wikaiwalk.core.storage.TextStore
import app.wikaiwalk.core.storage.saved
import app.wikaiwalk.core.wiki.Article
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.EmptyCoroutineContext
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * Finds out whether OpenStreetMap already has a newer name than the title in Wikipedia. It is only a question to the
 * user, and an extra: without a key or an answer, nothing is said. Answers are kept for a month.
 */
class NewNames(
    private val wikidata: PlaceNames,
    private val geoapify: GeoapifyClient,
    private val store: TextStore,
    private val clock: WallClock,
    private val background: CoroutineContext = EmptyCoroutineContext,
    private val key: () -> ApiKey?,
) {
    /** Null when there is none, or nobody can say it now. It costs one credit at most. */
    suspend fun of(article: Article): String? = withContext(background) {
        // What comes from OpenStreetMap has its name from there already.
        val id = article.wikidataId?.takeIf { article.facts == null && !article.isBroad && !article.isObject } ?: return@withContext null
        val now = clock.epochMillis()
        load().firstOrNull { it.place == article.key && it.title == article.title && now - it.askedAtMillis in 0 until ASK_AGAIN_MILLIS }?.let { return@withContext it.name }
        try {
            val key = key() ?: return@withContext null
            val known = wikidata.namesOf(id) ?: return@withContext null
            // Without other names nothing could fit, so the credit is saved.
            val name = if (known.others.isEmpty()) null else newName(article.title, known, geoapify.namesAt(article.latitude, article.longitude, MOST_METERS, key))
            val new = Saved(article.key, article.title, name, now)
            store.write(FILE, Json.encodeToString((listOf(new) + load().filterNot { it.place == new.place }).take(MAX_SAVED)))
            name
        } catch (_: AiException) {
            null
        }
    }

    private fun load(): List<Saved> = store.saved<List<Saved>>(FILE).orEmpty() // A broken file only costs new requests.

    @Serializable
    private data class Saved(val place: String, val title: String, val name: String?, val askedAtMillis: Long)

    companion object {
        const val FILE = "new-names.json"

        /** The point in Wikipedia can be some steps away. */
        const val MOST_METERS = 100
        private const val ASK_AGAIN_MILLIS = 30 * 24 * 3_600_000L
        private const val MAX_SAVED = 500
    }
}

/**
 * The one of the names [onMap] that belongs to this place. The house next door doesn't count: Wikidata must know the
 * name as another one of the same place. As long as the map also has the [title], or its translation, nothing is new.
 */
internal fun newName(title: String, known: KnownNames, onMap: List<String>): String? {
    val old = plain(title)
    val usual = known.usual.map(::plain).toSet() + old
    if (onMap.any { plain(it) in usual }) return null
    val others = known.others.map(::plain).toSet()
    return onMap.firstOrNull { name -> plain(name).let { it.isNotEmpty() && it in others && it !in old && old !in it } }
}
