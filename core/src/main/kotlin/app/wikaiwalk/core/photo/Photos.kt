package app.wikaiwalk.core.photo

import app.wikaiwalk.core.location.Position
import app.wikaiwalk.core.places.OwnNames
import app.wikaiwalk.core.places.YourPlace
import app.wikaiwalk.core.storage.TextStore
import app.wikaiwalk.core.storage.savedByUser
import app.wikaiwalk.core.storage.tolerantJson
import app.wikaiwalk.core.weather.Weather
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Where a photo was taken, as the camera has written it into the file. */
@Serializable
data class Spot(val latitude: Double, val longitude: Double) {
    val position: Position get() = Position(latitude, longitude, 0.0, 0)

    companion object {
        /** Null when it can't be right. Android writes zeros where it hides the position from an app. */
        fun of(latitude: Double, longitude: Double): Spot? =
            Spot(latitude, longitude).takeIf { latitude in -90.0..90.0 && longitude in -180.0..180.0 && (latitude != 0.0 || longitude != 0.0) }
    }
}

/** A photo of the user. The picture itself is in the gallery of the phone, and this only knows its [address] there. */
@Serializable
data class Photo(
    val id: Long,
    val address: String,
    val takenAtMillis: Long,
    /** Null until the user, or the AI with the user's yes, has found the place. */
    val place: YourPlace? = null,
    /** Taken with this app, so the app may delete it from the phone without Android asking the user. */
    val isOwn: Boolean = false,
    /** Null when the file doesn't say it, or the phone has kept it back. */
    val spot: Spot? = null,
    /** It shows an object and not a place. The [place] stays, because it says where the photo belongs. */
    val thing: Thing? = null,
    /** Where the phone was when the app took the photo. For the order in the gallery, and to check what the AI says. Nobody gets it. */
    val takenAt: Spot? = null,
    /** When and where it was taken. Null for a photo from the phone, and when nobody could say it. */
    val weather: Weather? = null,
    /** What was to be heard there. */
    val sound: Sound? = null,
    /** The phone doesn't know when it was taken, so [takenAtMillis] is only when it came into the app. */
    val isUndated: Boolean = false,
    /** What [takenAtMillis] was before the user has chosen another date. Null while it is still that one. */
    val foundAtMillis: Long? = null,
) {
    /** The same in every backup, whatever date the user has chosen since. */
    val firstMillis: Long get() = foundAtMillis ?: takenAtMillis

    /** Not when the app was there and has noted the place or the weather of that moment, which would then be wrong. */
    val mayChangeDate: Boolean get() = weather == null && takenAt == null

    /** As the user, or a better look at the file, says. */
    fun datedAt(millis: Long) = copy(takenAtMillis = millis, isUndated = false, foundAtMillis = firstMillis)

    fun isOf(other: YourPlace) = thing == null && place?.isAbout(other.article) == true

    /** They stand together in the gallery: all objects, all without a place, or all of the same place. */
    fun isWith(other: Photo) = when {
        thing != null || other.thing != null -> thing != null && other.thing != null
        place == null || other.place == null -> place == other.place
        else -> isOf(other.place)
    }

    /** Still without place and without object. */
    val isOpen: Boolean get() = place == null && thing == null

    /** Nobody has found out what it shows. The user can name it, and still find it out later. */
    val isUnknown: Boolean get() = if (thing == null) place == null else thing.article == null
}

/** A photo that is not in the list yet. */
data class NewPhoto(val address: String, val takenAtMillis: Long, val isOwn: Boolean, val spot: Spot? = null, val takenAt: Spot? = null, val isUndated: Boolean = false)

/** All photos of one place, of none, or of objects. */
data class Album(val place: YourPlace?, val photos: List<Photo>, val isOfObjects: Boolean = false)

/** Which photo belongs to which place. Nothing of it leaves the phone, except in a backup when the user wants that. */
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
            before.firstOrNull { it.address == photo.address }?.let { it.copy(place = place?.withoutTimes() ?: it.place, thing = it.thing.takeIf { place == null }, spot = photo.spot ?: it.spot).let { old -> if (old.isUndated && !photo.isUndated) old.datedAt(photo.takenAtMillis) else old } }
                ?: Photo(next++, photo.address, photo.takenAtMillis, place?.withoutTimes(), photo.isOwn, photo.spot, takenAt = photo.takenAt, isUndated = photo.isUndated)
        }
        save(added + before.filter { old -> added.none { it.id == old.id } })
        return added
    }

    @Synchronized
    fun move(id: Long, place: YourPlace) = save(all.value.map { if (it.id == id) it.copy(place = place.withoutTimes(), thing = null) else it })

    /** It shows an object. */
    @Synchronized
    fun name(id: Long, thing: Thing) = save(all.value.map { if (it.id == id) it.copy(thing = thing) else it })

    /** What the user calls a photo that [Photo.isUnknown]. Needs no internet. From then on it stands among the objects. */
    @Synchronized
    fun nameByHand(id: Long, name: String) {
        val usable = name.trim().take(OwnNames.LONGEST).ifEmpty { return }
        save(all.value.map { if (it.id == id && it.isUnknown) it.copy(thing = (it.thing ?: Thing()).copy(name = usable)) else it })
    }

    /** The user knows better when it was taken. The file on the phone stays as it is. */
    @Synchronized
    fun giveDate(id: Long, millis: Long) = save(all.value.map { if (it.id == id && it.mayChangeDate) it.datedAt(millis) else it })

    /** It comes some time after the photo, which may have moved or be gone by then. A number could belong to another one now. */
    @Synchronized
    fun giveWeather(address: String, weather: Weather) = save(all.value.map { if (it.address == address && it.foundAtMillis == null) it.copy(weather = weather) else it })

    /** Null takes it away. The files belong to [Sounds]. */
    @Synchronized
    fun giveSound(address: String, sound: Sound?) = save(all.value.map { if (it.address == address) it.copy(sound = sound) else it })

    @Synchronized
    fun remove(ids: Set<Long>) = save(all.value.filter { it.id !in ids })

    fun remove(id: Long) = remove(setOf(id))

    /** With another place or thing. */
    @Synchronized
    fun put(photo: Photo) = save(all.value.map { if (it.id == photo.id) photo else it })

    /** From a backup, with a new number. It takes the place of the [lost] one, whose picture is gone, but not its sound. */
    @Synchronized
    fun takeBack(photo: Photo, lost: Photo?) =
        save(all.value.filter { it.id != lost?.id } + photo.copy(id = (all.value.maxOfOrNull { it.id } ?: 0) + 1, sound = lost?.sound))

    private fun save(photos: List<Photo>) {
        val sorted = photos.sortedWith(compareByDescending<Photo> { it.takenAtMillis }.thenByDescending { it.id })
        mutableAll.value = sorted
        store.writeSoon(FILE) { Json.encodeToString(sorted) }
    }

    /** Star and story belong to [app.wikaiwalk.core.places.YourPlaces]. */
    private fun YourPlace.withoutTimes() = copy(starredAtMillis = null, heardAtMillis = null)

    companion object {
        const val FILE = "photos.json"
        const val BROKEN_FILE = "photos-broken.json"
    }
}

/** First the objects, then the place with the newest photo. Photos without a place come at the end. */
fun List<Photo>.albums(): List<Album> {
    val together = mutableListOf<MutableList<Photo>>()
    for (photo in this) together.firstOrNull { it.first().isWith(photo) }?.add(photo) ?: together.add(mutableListOf(photo))
    return together.map { photos -> photos.first().let { Album(if (it.thing == null) it.place else null, photos, isOfObjects = it.thing != null) } }
        .sortedBy { if (it.isOfObjects) 0 else if (it.place != null) 1 else 2 }
}

/** For the time while another app takes the photo. Android may end this one meanwhile. */
fun YourPlace.asText(): String = Json.encodeToString(this)

/** Null when it can't be read. */
fun yourPlaceOf(text: String): YourPlace? = try {
    tolerantJson.decodeFromString<YourPlace>(text)
} catch (_: IllegalArgumentException) {
    null
}
