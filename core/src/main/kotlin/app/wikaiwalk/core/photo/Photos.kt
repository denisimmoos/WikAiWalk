package app.wikaiwalk.core.photo

import app.wikaiwalk.core.places.YourPlace
import app.wikaiwalk.core.storage.TextStore
import app.wikaiwalk.core.storage.savedByUser
import app.wikaiwalk.core.storage.tolerantJson
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** A photo of the user. The picture itself is in the gallery of the phone, and this only knows its [address] there. */
@Serializable
data class Photo(
    val id: Long,
    val address: String,
    val takenAtMillis: Long,
    /** Null until the user, or the AI with the user's yes, has found the place. */
    val place: YourPlace? = null,
    /** Taken with this app, so the app may also delete it from the phone. */
    val isOwn: Boolean = false,
) {
    fun isOf(other: YourPlace?) = if (place == null || other == null) place == other else place.isAbout(other.article)
}

/** A photo that is not in the list yet. */
data class NewPhoto(val address: String, val takenAtMillis: Long, val isOwn: Boolean)

/** All photos of one place, or of none. */
data class Album(val place: YourPlace?, val photos: List<Photo>)

/** Which photo belongs to which place. Nothing of it leaves the phone, also not in a backup. */
class Photos(private val store: TextStore) {
    private val mutableAll = MutableStateFlow(store.savedByUser<List<Photo>>(FILE, BROKEN_FILE).orEmpty())

    /** The newest first. */
    val all: StateFlow<List<Photo>> = mutableAll.asStateFlow()

    /** Gives back what is new. A photo that is here already moves to the [place], but it never loses the one it has. */
    @Synchronized
    fun add(new: List<NewPhoto>, place: YourPlace?): List<Photo> {
        val before = all.value
        var next = (before.maxOfOrNull { it.id } ?: 0) + 1
        val added = new.distinctBy { it.address }.map { photo ->
            before.firstOrNull { it.address == photo.address }?.let { it.copy(place = place?.withoutTimes() ?: it.place) }
                ?: Photo(next++, photo.address, photo.takenAtMillis, place?.withoutTimes(), photo.isOwn)
        }
        save(added + before.filter { old -> added.none { it.id == old.id } })
        return added
    }

    @Synchronized
    fun move(id: Long, place: YourPlace) = save(all.value.map { if (it.id == id) it.copy(place = place.withoutTimes()) else it })

    @Synchronized
    fun remove(id: Long) = save(all.value.filter { it.id != id })

    private fun save(photos: List<Photo>) {
        mutableAll.value = photos.sortedWith(compareByDescending<Photo> { it.takenAtMillis }.thenByDescending { it.id })
        store.write(FILE, Json.encodeToString(all.value))
    }

    /** Star and story belong to [app.wikaiwalk.core.places.YourPlaces]. */
    private fun YourPlace.withoutTimes() = copy(starredAtMillis = null, heardAtMillis = null)

    companion object {
        const val FILE = "photos.json"
        const val BROKEN_FILE = "photos-broken.json"
    }
}

/** The place with the newest photo first. Photos without a place come at the end. */
fun List<Photo>.albums(): List<Album> {
    val albums = mutableListOf<Album>()
    for (photo in this) {
        val index = albums.indexOfFirst { photo.isOf(it.place) }
        if (index < 0) albums += Album(photo.place, listOf(photo)) else albums[index] = albums[index].let { it.copy(photos = it.photos + photo) }
    }
    return albums.sortedBy { it.place == null }
}

/** For the time while another app takes the photo. Android may end this one meanwhile. */
fun YourPlace.asText(): String = Json.encodeToString(this)

/** Null when it can't be read. */
fun yourPlaceOf(text: String): YourPlace? = try {
    tolerantJson.decodeFromString<YourPlace>(text)
} catch (_: IllegalArgumentException) {
    null
}
