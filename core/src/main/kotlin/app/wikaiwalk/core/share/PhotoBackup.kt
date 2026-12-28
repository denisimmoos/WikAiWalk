package app.wikaiwalk.core.share

import app.wikaiwalk.core.photo.Photo
import app.wikaiwalk.core.photo.PhotoGallery
import app.wikaiwalk.core.photo.Photos
import app.wikaiwalk.core.storage.TextStore
import app.wikaiwalk.core.storage.saved
import java.util.UUID
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** A photo as a backup lists it. The picture is in a [file] of its own beside the backup, and only the [key] opens it. */
@Serializable
data class SavedPhoto(val photo: Photo, val file: String, val key: String, val type: String) {
    /** No key may end up in a log. */
    override fun toString() = "SavedPhoto($file)"
}

data class PhotoProgress(val done: Int, val total: Int)

/** The space that all photos need, in bytes. */
data class PhotoSizes(val smaller: Long, val original: Long)

/**
 * Saves each photo once into a folder beside the backups. Every backup only lists them, so seven daily ones don't need
 * the space seven times. What is saved already is known here, so the work can stop at any time and go on later.
 */
class PhotoBackup(private val store: TextStore, private val photos: Photos, private val gallery: PhotoGallery) {
    /** Of one photo, in one size, in one folder. The key is no secret on this phone, where the photo itself lies open. */
    @Serializable
    private data class Copy(
        val address: String,
        val isSmaller: Boolean,
        val folder: String,
        val file: String,
        val key: String,
        val type: String,
        val isSaved: Boolean = false,
        /** By another phone or an earlier installation. Its own backups may still list it, so it is never deleted. */
        val isFromBefore: Boolean = false,
    )

    /** What the backups of a folder list. The [latest] one is the one to finish. */
    @Serializable
    private data class Lists(val latest: String, val files: Map<String, Set<String>>)

    @Serializable
    private data class State(val copies: List<Copy> = emptyList(), val folders: Map<String, Lists> = emptyMap())

    private var state = store.saved<State>(FILE) ?: State()
    private val mutableProgress = MutableStateFlow<PhotoProgress?>(null)

    /** Null while nothing is being saved. */
    val progress: StateFlow<PhotoProgress?> = mutableProgress

    @Synchronized
    private fun change(how: State.() -> State) {
        state = state.how()
        store.write(FILE, Json.encodeToString(state))
    }

    /** For the next backup in this [folder]. A photo that is gone from the phone is only in it when it was saved before. */
    @Synchronized
    fun list(folder: String, isSmaller: Boolean): List<SavedPhoto> {
        val known = state.copies.filter { it.folder == folder && it.isSmaller == isSmaller }.associateBy { it.address }
        val new = mutableListOf<Copy>()
        val list = photos.all.value.mapNotNull { photo ->
            val old = known[photo.address]
            val copy = when {
                old?.isSaved == true -> old
                !gallery.isThere(photo.address) -> null
                else -> old ?: Copy(
                    photo.address, isSmaller, folder, "${UUID.randomUUID()}$ENDING", PhotoCipher.newKey(),
                    if (isSmaller) "image/jpeg" else gallery.type(photo.address),
                ).also(new::add)
            }
            copy?.let { SavedPhoto(photo, it.file, it.key, it.type) }
        }
        if (new.isNotEmpty()) change { copy(copies = copies + new) }
        return list
    }

    /** The [backup] is there, with this [list] in it. */
    fun onWritten(folder: String, backup: String, list: List<SavedPhoto>) {
        // Nothing to remember for somebody without photos in the backups.
        if (list.isEmpty() && folder !in state.folders) return
        change { copy(folders = folders + (folder to Lists(backup, folders[folder]?.files.orEmpty() + (backup to list.map { it.file }.toSet())))) }
    }

    @Synchronized
    private fun wanted(folder: String): List<Copy> {
        val files = state.folders[folder]?.run { files[latest] }.orEmpty()
        return state.copies.filter { it.folder == folder && it.file in files }.distinctBy { it.file }
    }

    fun isUnfinished(folder: String): Boolean = wanted(folder).any { !it.isSaved }

    /**
     * Saves what the latest backup lists and is not there yet, as long as it [goesOn]. False when the folder doesn't
     * take it. A photo that was deleted in the phone meanwhile is left out.
     */
    fun save(address: String, folder: BackupFolder, goesOn: () -> Boolean): Boolean {
        try {
            val all = wanted(address)
            if (all.isNotEmpty()) {
                val place = folder.photos(isNeeded = true) ?: return false
                val there = place.names()?.toSet() ?: return false
                // Somebody has deleted them in the folder.
                val lost = all.filter { it.isSaved && it.file !in there }.map { it.file }.toSet()
                if (lost.isNotEmpty()) change { copy(copies = copies.map { if (it.file in lost) it.copy(isSaved = false) else it }) }
                if (!saveMissing(address, place, there, goesOn)) return false
            }
            clean(address, folder)
            return true
        } finally {
            mutableProgress.value = null
        }
    }

    private fun saveMissing(address: String, place: BackupFolder, there: Set<String>, goesOn: () -> Boolean): Boolean {
        val tried = mutableSetOf<String>()
        var failed = 0
        var saved = 0
        while (goesOn()) {
            // Asked anew each time, because the next backup can be written meanwhile.
            val all = wanted(address)
            mutableProgress.value = PhotoProgress(all.count { it.isSaved }, all.size)
            val next = all.firstOrNull { !it.isSaved && it.file !in tried } ?: break
            tried += next.file
            // Half of one, from the time when the app was ended.
            if (next.file in there) place.delete(next.file)
            val photo = gallery.open(next.address, next.isSmaller) ?: continue
            val isThere = photo.use { from -> place.write(next.file) { PhotoCipher.lock(from, it, next.key, next.file) } }
            if (isThere) {
                saved++
                failed = 0
                change { copy(copies = copies.map { if (it.file == next.file) it.copy(isSaved = true) else it }) }
            } else if (++failed == 2) {
                // One can be broken itself. After two in a row, it is the folder.
                return false
            }
        }
        return failed == 0 || saved > 0
    }

    /** Only what this phone has saved, and only when no backup that is still there lists it. */
    @Synchronized
    private fun clean(address: String, folder: BackupFolder) {
        val lists = state.folders[address] ?: return
        val there = folder.names().orEmpty()
        // A cloud without a connection may show only a part.
        if (lists.latest !in there) return
        val kept = lists.files.filterKeys { it in there }
        val listed = kept.values.flatten().toSet()
        val old = state.copies.filter { it.folder == address && it.file !in listed }
        if (old.isEmpty() && kept.size == lists.files.size) return
        val files = old.map { it.file }.toSet()
        folder.photos(isNeeded = false)?.let { place -> old.filterNot { it.isFromBefore }.forEach { place.delete(it.file) } }
        change { copy(copies = copies.filter { it.file !in files }, folders = folders + (address to Lists(lists.latest, kept))) }
    }

    /** It came back from this [folder] and is now at a new [address], so it needn't be saved there again. */
    fun onReturned(folder: String, saved: SavedPhoto, address: String) = change {
        // The size is not known any more. What came back is all that there is.
        copy(copies = copies + listOf(true, false).map { Copy(address, it, folder, saved.file, saved.key, saved.type, isSaved = true, isFromBefore = true) })
    }

    /** What the user reads before deciding. Making photos smaller takes time, so only a few are tried. Null without photos. */
    fun sizes(): PhotoSizes? {
        val all = photos.all.value
        val bytes = all.mapNotNull { gallery.bytes(it.address) }
        if (bytes.isEmpty()) return null
        val some = all.filterIndexed { index, _ -> index % (all.size / SOME + 1) == 0 }
            .mapNotNull { photo -> gallery.open(photo.address, isSmaller = true)?.use { it.readBytes().size } }
        val original = bytes.sum()
        return PhotoSizes(if (some.isEmpty()) original else (some.average() * bytes.size).toLong().coerceAtMost(original), original)
    }

    companion object {
        const val FILE = "backup-photos.json"
        const val ENDING = ".photo"
        private const val SOME = 4
    }
}
