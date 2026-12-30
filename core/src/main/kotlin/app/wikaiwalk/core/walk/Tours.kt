package app.wikaiwalk.core.walk

import app.wikaiwalk.core.map.MapScreen
import app.wikaiwalk.core.map.MapView
import app.wikaiwalk.core.map.viewAround
import app.wikaiwalk.core.photo.Photo
import app.wikaiwalk.core.photo.Spot
import app.wikaiwalk.core.places.YourPlace
import app.wikaiwalk.core.storage.TextStore
import app.wikaiwalk.core.storage.savedByUser
import app.wikaiwalk.core.weather.Weather
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** An automatic tour, or a walk whose way the user has kept. */
@Serializable
data class Tour(
    val id: Long,
    val isAutomatic: Boolean,
    val startedAtMillis: Long,
    val endedAtMillis: Long = startedAtMillis,
    /** Without the pauses. */
    val walkedMillis: Long = 0,
    /** Given by the user. Null means that the app makes one of the [town]. */
    val name: String? = null,
    val town: String? = null,
    val way: Way = Way(),
    val meters: Double = 0.0,
    /** Null when nobody has counted them. */
    val steps: Int? = null,
    /** The places that were heard, in the order of the walk. Each knows when its story began. */
    val stops: List<YourPlace> = emptyList(),
    /** For its postcard. Null when nobody has asked for it in time. */
    val weather: Weather? = null,
) {
    val minutes: Int get() = ((walkedMillis + 30_000) / 60_000).toInt()

    /** Taken on the way, the first one first. */
    fun photosOf(all: List<Photo>): List<Photo> = all.filter { it.takenAtMillis in startedAtMillis..endedAtMillis }.sortedWith(compareBy({ it.takenAtMillis }, { it.id }))

    /** With the whole way, or only with the places when the way [isLeftOut]. Null when nobody knows where it was. */
    fun view(screen: MapScreen, isLeftOut: Boolean = false): MapView? = viewAround(stops.mapNotNull { it.spot } + if (isLeftOut) emptyList() else way.spots, screen)
}

/** Null when nobody knows where it is. */
val YourPlace.spot: Spot? get() = Spot.of(article.latitude, article.longitude)

/** The tours and walks that are over. Nothing of it leaves the phone, except in a backup when the user wants that, and on a postcard. */
class Tours(private val store: TextStore) {
    private val mutableAll = MutableStateFlow(store.savedByUser<List<Tour>>(FILE, BROKEN_FILE).orEmpty())

    /** The newest first. */
    val all: StateFlow<List<Tour>> = mutableAll

    /** In place of the one with the same id, if there is one. */
    @Synchronized
    fun put(tour: Tour) = save(all.value.filter { it.id != tour.id } + tour)

    @Synchronized
    fun rename(id: Long, name: String) = save(all.value.map { if (it.id == id) it.copy(name = name.trim().take(LONGEST_NAME).ifEmpty { null }) else it })

    @Synchronized
    fun remove(id: Long): Tour? = all.value.firstOrNull { it.id == id }?.also { gone -> save(all.value - gone) }

    /** From a backup. What is here stays, unless it [replacesAll]. */
    @Synchronized
    fun takeOver(new: List<Tour>, replacesAll: Boolean) {
        val here = if (replacesAll) emptyList() else all.value
        save(here + new.filter { tour -> here.none { it.id == tour.id } }.distinctBy { it.id })
    }

    private fun save(tours: List<Tour>) {
        val sorted = tours.sortedByDescending { it.startedAtMillis }
        mutableAll.value = sorted
        store.writeSoon(FILE) { Json.encodeToString(sorted) }
    }

    companion object {
        const val FILE = "tours.json"
        const val BROKEN_FILE = "tours-broken.json"
        const val LONGEST_NAME = 60
    }
}
