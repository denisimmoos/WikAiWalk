package app.wikaiwalk.core.places

import app.wikaiwalk.core.WallClock
import app.wikaiwalk.core.sights.Sight
import app.wikaiwalk.core.storage.TextStore
import app.wikaiwalk.core.weather.Weather
import app.wikaiwalk.core.storage.savedByUser
import app.wikaiwalk.core.wiki.Article
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** A place that the user has starred, heard about, or both. It holds all that its card needs, also far away and without internet. */
@Serializable
data class YourPlace(
    val article: Article,
    val sight: Sight? = null,
    /** The user has tapped it on the map, where it has no pin of its own. */
    val isTappedPoint: Boolean = false,
    val starredAtMillis: Long? = null,
    val heardAtMillis: Long? = null,
    /** The keys of the same place in the languages it had here before. */
    val otherKeys: Set<String> = emptySet(),
    /** On a tour, when its story began. Null when nobody knows it. */
    val weather: Weather? = null,
) {
    val isStarred: Boolean get() = starredAtMillis != null

    /** Nothing but a name is known, see [placeWithOnlyName]. Its position can be that of the user. */
    val isOnlyName: Boolean get() = if (sight == null) isTappedPoint && article.facts != null else sight.seenAtMillis == 0L

    /** Also in another language, because the user may change the profile. */
    fun isAbout(other: Article) = article.key == other.key || (article.wikidataId != null && article.wikidataId == other.wikidataId)
}

/** The starred and the heard places. Nothing of it leaves the phone, except in a backup of the user. */
class YourPlaces(private val store: TextStore, private val clock: WallClock) {
    private val mutablePlaces = MutableStateFlow(read())
    val places: StateFlow<List<YourPlace>> = mutablePlaces

    /** The last card, which knows more about a place than the story about it does. */
    @Volatile
    private var opened: YourPlace? = null

    fun onOpened(place: Place, isTappedPoint: Boolean) {
        opened = YourPlace(place.article, place.sight, isTappedPoint)
    }

    fun star(place: YourPlace, isStarred: Boolean) = change(place) { copy(starredAtMillis = if (isStarred) clock.epochMillis() else null) }

    /** The user may look at another place while the story goes on. Then what was known about this one stays. */
    fun onHeard(article: Article) {
        if (article.isOffMap) return // An object stays with its photo.
        val place = opened?.takeIf { it.isAbout(article) }
            ?: places.value.firstOrNull { it.article.key == article.key }
            ?: YourPlace(article, isTappedPoint = article.facts != null)
        change(place) { copy(heardAtMillis = clock.epochMillis()) }
    }

    @Synchronized
    private fun change(place: YourPlace, how: YourPlace.() -> YourPlace) {
        val before = places.value.firstOrNull { it.isAbout(place.article) }
        val after = place.copy(starredAtMillis = before?.starredAtMillis, heardAtMillis = before?.heardAtMillis, otherKeys = before.keys() - place.article.key).how()
        val rest = places.value.filter { it !== before }
        save(if (after.isStarred || after.heardAtMillis != null) rest + after else rest)
    }

    private fun YourPlace?.keys() = if (this == null) emptySet() else otherKeys + article.key

    /** Takes them out of the heard ones, and gives them back as they were. A star stays. Use [HeardList], which also knows the pins. */
    @Synchronized
    internal fun forgetHeard(keys: Set<String>): List<YourPlace> {
        val gone = places.value.filter { it.heardAtMillis != null && it.article.key in keys }
        if (gone.isNotEmpty()) save(places.value.mapNotNull { if (it !in gone) it else it.copy(heardAtMillis = null).takeIf(YourPlace::isStarred) })
        return gone
    }

    /** Undoes [forgetHeard]. What the user has done with a place since then counts: its star, and a story heard again. */
    @Synchronized
    internal fun putBack(gone: List<YourPlace>) {
        val here = places.value.map { place ->
            val old = gone.firstOrNull { it.isAbout(place.article) }
            if (old == null) place else place.copy(heardAtMillis = place.heardAtMillis ?: old.heardAtMillis)
        }
        save(here + gone.filter { old -> here.none { it.isAbout(old.article) } }.map { it.copy(starredAtMillis = null) })
    }

    /** From a backup. What is here stays, unless it [replacesAll]. A place that is here gets the star or the story it doesn't have. */
    @Synchronized
    fun takeOver(new: List<YourPlace>, replacesAll: Boolean) {
        if (replacesAll) return save(new)
        val here = places.value.map { place ->
            val old = new.firstOrNull { it.isAbout(place.article) } ?: return@map place
            place.copy(
                starredAtMillis = place.starredAtMillis ?: old.starredAtMillis,
                heardAtMillis = place.heardAtMillis ?: old.heardAtMillis,
                otherKeys = place.otherKeys + old.keys() - place.article.key,
            )
        }
        save(here + new.filter { place -> here.none { it.isAbout(place.article) } })
    }

    private fun save(all: List<YourPlace>) {
        // A star is never dropped, only what was heard long ago.
        val tooOld = all.filter { !it.isStarred }.sortedByDescending { it.heardAtMillis }.drop(MAX_HEARD).toSet()
        val kept = all.filter { it !in tooOld }
        mutablePlaces.value = kept
        store.writeSoon(FILE) { Json.encodeToString(kept) }
    }

    private fun read(): List<YourPlace> = store.savedByUser<List<YourPlace>>(FILE, BROKEN_FILE).orEmpty()

    companion object {
        const val FILE = "your-places.json"
        const val BROKEN_FILE = "your-places-broken.json"
        const val MAX_HEARD = 500
    }
}

/** The newest star first. */
fun List<YourPlace>.starred(): List<YourPlace> = filter { it.isStarred }.sortedByDescending { it.starredAtMillis }

/** The last story first. */
fun List<YourPlace>.heard(): List<YourPlace> = filter { it.heardAtMillis != null }.sortedByDescending { it.heardAtMillis }
