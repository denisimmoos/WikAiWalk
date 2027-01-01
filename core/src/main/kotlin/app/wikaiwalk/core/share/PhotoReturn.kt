package app.wikaiwalk.core.share

import app.wikaiwalk.core.photo.Photo
import app.wikaiwalk.core.photo.PhotoGallery
import app.wikaiwalk.core.photo.Photos
import app.wikaiwalk.core.photo.SoundFiles
import app.wikaiwalk.core.storage.TextStore
import app.wikaiwalk.core.storage.saved
import java.io.OutputStream
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

enum class ReturnProblem {
    /** No folder yet, or one without these photos. */
    WrongFolder,

    /** Most came back, but these are not in the folder. */
    Missing,

    /** The phone doesn't take them, probably because it is full. */
    NotSaved,
}

/** The photos of an imported backup that are still to come. */
@Serializable
data class ComingPhotos(
    val photos: List<SavedPhoto> = emptyList(),
    /** With those that are back already. */
    val total: Int = 0,
    /** Where the user says they are. */
    val folder: String? = null,
    val problem: ReturnProblem? = null,
) {
    val back: Int get() = total - photos.size
}

/** Brings the photos of a backup back into the phone, each with its place. It can stop at any time and go on later. */
class PhotoReturn(
    private val store: TextStore,
    private val photos: Photos,
    private val gallery: PhotoGallery,
    private val backup: PhotoBackup,
    private val sounds: SoundFiles,
) {
    private val mutableState = MutableStateFlow(store.saved<ComingPhotos>(FILE) ?: ComingPhotos())
    val state: StateFlow<ComingPhotos> = mutableState

    @Synchronized
    private fun change(how: ComingPhotos.() -> ComingPhotos) {
        val changed = state.value.how()
        mutableState.value = changed
        store.writeSoon(FILE) { Json.encodeToString(changed) }
    }

    /** From a backup. Photos that are on this phone already don't come a second time. */
    fun expect(list: List<SavedPhoto>, replacesAll: Boolean) {
        val here = photos.all.value.filter { gallery.isThere(it.address) }.toMutableList()
        val twins = mutableMapOf<SavedPhoto, Photo>()
        // First those that surely are the same, because two photos can have the same time.
        for (isSame in listOf(Photo::isSameFile, Photo::isTakenWith)) for (saved in list) {
            if (saved !in twins) here.firstOrNull { isSame(it, saved.photo) }?.let {
                here -= it
                twins[saved] = it
            }
        }
        for ((saved, twin) in twins) {
            // What is only in the backup comes back in any case.
            val whole = twin.copy(spot = twin.spot ?: saved.photo.spot, takenAt = twin.takenAt ?: saved.photo.takenAt, weather = twin.weather ?: saved.photo.weather)
            val placed = if (replacesAll || twin.isOpen) whole.copy(place = saved.photo.place, thing = saved.photo.thing) else whole
            val next = if (replacesAll || twin.foundAtMillis == null) placed.withDateOf(saved.photo) else placed
            if (next != twin) photos.put(next)
        }
        change {
            val waiting = this.photos.map { it.file }.toSet()
            val new = list.filter { it.file !in waiting }.mapNotNull { saved ->
                val twin = twins[saved] ?: return@mapNotNull saved.copy(here = null)
                // The photo is here, but its sound isn't.
                saved.copy(here = twin.address).takeIf { it.sound != null && twin.sound?.let { sound -> sounds.isThere(sound.file) } != true }
            }
            // What is back already only counts as long as the rest is on its way.
            ComingPhotos(this.photos + new, (if (this.photos.isEmpty()) 0 else total) + new.size, folder, ReturnProblem.WrongFolder.takeIf { folder == null })
        }
    }

    /** At least one of them. */
    fun areIn(folder: BackupFolder): Boolean {
        val there = (folder.photos(isNeeded = false) ?: folder).names().orEmpty().toSet()
        return state.value.photos.any { it.nextFile in there }
    }

    fun lookIn(folder: String) = change { copy(folder = folder, problem = null) }

    /** Takes what is in the [folder], as long as it [goesOn]. */
    fun bring(folder: BackupFolder, goesOn: () -> Boolean) {
        val address = state.value.folder ?: return
        // Whoever chooses the folder of the photos itself is right too.
        val place = folder.photos(isNeeded = false) ?: folder
        val there = place.names().orEmpty().toSet()
        val wanted = state.value.photos.filter { it.nextFile in there }
        if (wanted.isEmpty()) {
            if (state.value.photos.isNotEmpty()) change { copy(problem = if (back > 0) ReturnProblem.Missing else ReturnProblem.WrongFolder) }
            return
        }
        change { copy(problem = null) }
        var failed = 0
        for (saved in wanted) {
            if (!goesOn()) return
            var isDamaged = false
            fun unlock(file: String, key: String, to: OutputStream): Boolean {
                val isWhole = place.read(file) { PhotoCipher.open(it, to, key, file) }
                isDamaged = isWhole == false
                return isWhole == true
            }
            val here = saved.here ?: gallery.putBack(saved.photo.takenAtMillis, saved.type) { unlock(saved.file, saved.key, it) }
            if (here != null && saved.here == null) {
                val lost = photos.all.value.firstOrNull { it.isTakenWith(saved.photo) && !gallery.isThere(it.address) }
                photos.takeBack(saved.photo.copy(address = here, isOwn = true), lost)
                backup.onReturned(address, saved, here)
            }
            val isWhole = here != null && bringSound(address, saved, here) { file, to -> unlock(file.file, file.key, to) }
            change { copy(photos = if (isWhole) photos - saved else photos.map { if (it == saved) saved.copy(here = here) else it }) }
            // A damaged one says nothing about the phone, so the others still have their chance.
            if (isWhole) failed = 0 else if (!isDamaged && (here == null || saved.sound?.file in there)) {
                // After two in a row, the phone is full or the folder is gone.
                if (++failed == 2) return change { copy(problem = ReturnProblem.NotSaved) }
            }
        }
        if (state.value.photos.isNotEmpty()) change { copy(problem = ReturnProblem.Missing) }
    }

    /** To the photo that is [here] now. True when nothing of it is missing any more. */
    private fun bringSound(folder: String, saved: SavedPhoto, here: String, unlock: (SavedSound, OutputStream) -> Boolean): Boolean {
        val wanted = saved.sound ?: return true
        val about = saved.photo.sound ?: return true
        val photo = photos.all.value.firstOrNull { it.address == here } ?: return true
        // The user has recorded a new one meanwhile.
        if (photo.sound?.let { sounds.isThere(it.file) } == true) return true
        val name = sounds.putBack(about.file) { unlock(wanted, it) } ?: return false
        photos.giveSound(here, about.copy(file = name))
        backup.onReturned(folder, wanted, name)
        return true
    }

    /** The user goes on without the rest. */
    fun forget() = change { ComingPhotos() }

    companion object {
        const val FILE = "coming-photos.json"
    }
}

/** What of it is still missing. */
private val SavedPhoto.nextFile: String get() = if (here == null) file else sound?.file ?: file

/** The date that the user has chosen, or the first one. */
private fun Photo.withDateOf(other: Photo) = copy(takenAtMillis = other.takenAtMillis, isUndated = other.isUndated, foundAtMillis = other.foundAtMillis)

private fun Photo.isSameFile(other: Photo) = address == other.address && firstMillis == other.firstMillis

private fun Photo.isTakenWith(other: Photo) = firstMillis == other.firstMillis && spot == other.spot && takenAt == other.takenAt
