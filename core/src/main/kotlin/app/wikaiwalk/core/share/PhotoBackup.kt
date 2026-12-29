package app.wikaiwalk.core.share

import app.wikaiwalk.core.photo.Photo
import app.wikaiwalk.core.photo.PhotoGallery
import app.wikaiwalk.core.photo.Photos
import app.wikaiwalk.core.photo.SoundFiles
import app.wikaiwalk.core.storage.TextStore
import app.wikaiwalk.core.storage.saved
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.util.UUID
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** A photo as a backup lists it. The picture is in a [file] of its own beside the backup, and only the [key] opens it. */
@Serializable
data class SavedPhoto(
    val photo: Photo,
    val file: String,
    val key: String,
    val type: String,
    /** Null when the photo has none. */
    val sound: SavedSound? = null,
    /** While it comes back: the photo itself is at this address of the phone already, and only its sound is missing. */
    val here: String? = null,
) {
    /** What lies in the folder for it. */
    val files: List<String> get() = listOfNotNull(file, sound?.file)

    /** No key may end up in a log. */
    override fun toString() = "SavedPhoto($file)"
}

/** The sound of a photo, in a [file] like that of the photo. */
@Serializable
data class SavedSound(val file: String, val key: String) {
    override fun toString() = "SavedSound($file)"
}

data class PhotoProgress(val done: Int, val total: Int)

/** The space that all photos need, in bytes. */
data class PhotoSizes(val smaller: Long, val original: Long)

/**
 * Saves each photo once into a folder beside the backups. Every backup only lists them, so seven daily ones don't need
 * the space seven times. What is saved already is known here, so the work can stop at any time and go on later.
 */
class PhotoBackup(private val store: TextStore, private val photos: Photos, private val gallery: PhotoGallery, private val sounds: SoundFiles) {
    /** Of one photo or sound, in one size, in one folder. The key is no secret on this phone, where the photo itself lies open. */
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
    ) {
        /** Null for a photo. */
        val sound: String? get() = address.takeIf { it.startsWith(SOUND) }?.removePrefix(SOUND)
    }

    /** What the backups of a folder list. The [latest] one is the one to finish. */
    @Serializable
    private data class Lists(val latest: String, val files: Map<String, Set<String>>)

    @Serializable
    private data class State(val copies: List<Copy> = emptyList(), val folders: Map<String, Lists> = emptyMap())

    private var state = store.saved<State>(FILE) ?: State()

    /** In a backup that is just being written. [clean] may run at the same time and must not forget them. */
    private var beingListed = emptySet<String>()
    private val mutableProgress = MutableStateFlow<PhotoProgress?>(null)

    /** Null while nothing is being saved. */
    val progress: StateFlow<PhotoProgress?> = mutableProgress

    @Synchronized
    private fun change(how: State.() -> State) {
        val changed = state.how()
        state = changed
        store.writeSoon(FILE) { Json.encodeToString(changed) }
    }

    /** For the next backup in this [folder]. A photo that is gone from the phone is only in it when it was saved before. */
    @Synchronized
    fun list(folder: String, isSmaller: Boolean): List<SavedPhoto> {
        val all = state.copies.filter { it.folder == folder }
        val known = all.filter { it.isSmaller == isSmaller }.associateBy { it.address }
        // There is only one size of them.
        val knownSounds = all.filter { it.sound != null }.associateBy { it.address }
        val new = mutableListOf<Copy>()
        fun copyOf(address: String, old: Copy?, isThere: Boolean, isSmaller: Boolean, type: () -> String): Copy? = when {
            old?.isSaved == true -> old
            !isThere -> null
            else -> old ?: Copy(address, isSmaller, folder, "${UUID.randomUUID()}$ENDING", PhotoCipher.newKey(), type()).also(new::add)
        }
        val list = photos.all.value.mapNotNull { photo ->
            val copy = copyOf(photo.address, known[photo.address], gallery.isThere(photo.address), isSmaller) { if (isSmaller) "image/jpeg" else gallery.type(photo.address) }
                ?: return@mapNotNull null
            val sound = photo.sound?.file?.let { file -> copyOf(SOUND + file, knownSounds[SOUND + file], sounds.isThere(file), isSmaller = false) { "audio" } }
            SavedPhoto(photo, copy.file, copy.key, copy.type, sound?.let { SavedSound(it.file, it.key) })
        }
        beingListed = list.flatMap { it.files }.toSet()
        if (new.isNotEmpty()) change { copy(copies = copies + new) }
        return list
    }

    /** The [backup] is there, with this [list] in it. */
    @Synchronized
    fun onWritten(folder: String, backup: String, list: List<SavedPhoto>) {
        beingListed = emptySet()
        // Nothing to remember for somebody without photos in the backups.
        if (list.isEmpty() && folder !in state.folders) return
        change { copy(folders = folders + (folder to Lists(backup, folders[folder]?.files.orEmpty() + (backup to list.flatMap { it.files }.toSet())))) }
    }

    @Synchronized
    private fun wanted(folder: String): List<Copy> {
        val files = state.folders[folder]?.run { files[latest] }.orEmpty()
        return state.copies.filter { it.folder == folder && it.file in files }.distinctBy { it.file }
    }

    fun isUnfinished(folder: String): Boolean = wanted(folder).any { !it.isSaved }

    /**
     * Saves what the latest backup lists and is not there yet, as long as it [goesOn]. Null when nothing went wrong.
     * A photo that was deleted in the phone meanwhile is left out.
     */
    fun save(address: String, folder: BackupFolder, goesOn: () -> Boolean): BackupProblem? {
        var problem: BackupProblem? = null
        try {
            val all = wanted(address)
            if (all.isNotEmpty()) {
                val place = placeIn(folder, all) ?: return BackupProblem.PhotosNotSaved
                val there = place.names()?.toSet() ?: return BackupProblem.PhotosNotSaved
                // Somebody has deleted them in the folder. As long as a cloud is still loading, nobody knows that.
                val lost = if (place.isWhole) all.filter { it.isSaved && it.file !in there }.map { it.file }.toSet() else emptySet()
                if (lost.isNotEmpty()) change { copy(copies = copies.map { if (it.file in lost) it.copy(isSaved = false) else it }) }
                problem = saveMissing(address, place, there, goesOn)
                if (problem == BackupProblem.PhotosNotSaved) return problem
            }
            clean(address, folder)
            return problem
        } finally {
            mutableProgress.value = null
        }
    }

    /** A second folder for the photos must not be made only because the cloud doesn't show the first one yet. */
    private fun placeIn(folder: BackupFolder, all: List<Copy>): BackupFolder? =
        folder.photos(isNeeded = false) ?: if (!folder.isWhole && all.any { it.isSaved }) null else folder.photos(isNeeded = true)

    private fun saveMissing(address: String, place: BackupFolder, there: Set<String>, goesOn: () -> Boolean): BackupProblem? {
        val tried = mutableSetOf<String>()
        var failed = 0
        var isOneUnreadable = false
        var isOneNotTaken = false
        while (goesOn()) {
            // Asked anew each time, because the next backup can be written meanwhile.
            val all = wanted(address)
            mutableProgress.value = all.filter { it.sound == null }.let { photos -> PhotoProgress(photos.count { it.isSaved }, photos.size) }
            val next = all.firstOrNull { !it.isSaved && it.file !in tried } ?: break
            tried += next.file
            // Half of one, from the time when the app was ended.
            if (next.file in there) place.delete(next.file)
            val photo = open(next)?.let(::Watched)
            if (photo == null) {
                if (isThere(next)) isOneUnreadable = true
                continue
            }
            val isThere = photo.use { from -> place.write(next.file) { PhotoCipher.lock(from, it, next.key, next.file) } }
            if (isThere) {
                failed = 0
                change { copy(copies = copies.map { if (it.file == next.file) it.copy(isSaved = true) else it }) }
            } else if (photo.hasFailed) {
                // The photo itself is broken, which says nothing about the folder. Or it was deleted right now.
                if (isThere(next)) isOneUnreadable = true
            } else {
                isOneNotTaken = true
                if (++failed == 2) return BackupProblem.PhotosNotSaved
            }
        }
        return when {
            // Without Wi-Fi it just goes on later.
            isOneNotTaken && goesOn() -> BackupProblem.PhotosNotSaved
            isOneUnreadable -> BackupProblem.PhotosNotReadable
            else -> null
        }
    }

    private fun open(copy: Copy): InputStream? = copy.sound.let { if (it == null) gallery.open(copy.address, copy.isSmaller) else sounds.open(it) }

    private fun isThere(copy: Copy): Boolean = copy.sound.let { if (it == null) gallery.isThere(copy.address) else sounds.isThere(it) }

    /** Tells a photo that can't be read from a folder that can't be written. */
    private class Watched(photo: InputStream) : FilterInputStream(photo) {
        var hasFailed = false
            private set

        override fun read(): Int = watch { super.read() }

        override fun read(to: ByteArray, offset: Int, length: Int): Int = watch { super.read(to, offset, length) }

        private fun watch(read: () -> Int): Int = try {
            read()
        } catch (e: IOException) {
            hasFailed = true
            throw e
        } catch (e: RuntimeException) {
            // It comes from another app, which may throw whatever it likes.
            hasFailed = true
            throw IOException(e)
        }
    }

    /** Only what this phone has saved, and only when no backup that is still there lists it. */
    @Synchronized
    private fun clean(address: String, folder: BackupFolder) {
        val lists = state.folders[address] ?: return
        val there = folder.names().orEmpty()
        // A cloud may show only a part, without a connection or while it is loading.
        if (!folder.isWhole || lists.latest !in there) return
        val kept = lists.files.filterKeys { it in there }
        val listed = kept.values.flatten().toSet()
        // What no backup has ever listed belongs to one that is being written, or waits for the next one.
        val everListed = lists.files.values.flatten().toSet()
        val old = state.copies.filter { it.folder == address && it.file !in listed && it.file in everListed && it.file !in beingListed }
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

    /** The same for a sound, which is now in the file with this [name]. */
    fun onReturned(folder: String, saved: SavedSound, name: String) = change {
        copy(copies = copies + Copy(SOUND + name, isSmaller = false, folder, saved.file, saved.key, "audio", isSaved = true, isFromBefore = true))
    }

    /** What the user reads before deciding. Making photos smaller takes time, so only a few are tried. Null without photos. */
    fun sizes(): PhotoSizes? {
        val all = photos.all.value
        val bytes = all.mapNotNull { gallery.bytes(it.address) }
        if (bytes.isEmpty()) return null
        val some = all.filterIndexed { index, _ -> index % (all.size / SOME + 1) == 0 }
            .mapNotNull { photo -> gallery.open(photo.address, isSmaller = true)?.use { it.readBytes().size } }
        val original = bytes.sum()
        val heard = all.sumOf { photo -> photo.sound?.let { sounds.bytes(it.file) } ?: 0 }
        return PhotoSizes((if (some.isEmpty()) original else (some.average() * bytes.size).toLong().coerceAtMost(original)) + heard, original + heard)
    }

    companion object {
        const val FILE = "backup-photos.json"
        const val ENDING = ".photo"

        /** Before the name of its file. No photo has such an address. */
        private const val SOUND = "sound:"
        private const val SOME = 4
    }
}
