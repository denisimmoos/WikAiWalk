package app.wikaiwalk.core.share

import app.wikaiwalk.core.WallClock
import app.wikaiwalk.core.ai.KeyCipher
import app.wikaiwalk.core.storage.TextStore
import app.wikaiwalk.core.storage.saved
import java.io.InputStream
import java.io.OutputStream
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** A folder on the phone or in a cloud that the user has chosen. Nothing here may throw. */
interface BackupFolder {
    /** Null when the folder is gone or may not be read any more. */
    fun names(): List<String>?

    /** False when the last answer of [names] can be incomplete, because a cloud was still loading. */
    val isWhole: Boolean get() = true

    /** False when the file isn't there completely afterwards. */
    fun write(name: String, content: (OutputStream) -> Unit): Boolean

    /** Null when it isn't there or can't be read. */
    fun <T : Any> read(name: String, use: (InputStream) -> T?): T?
    fun delete(name: String)

    /** The folder in it for the photos. Null when there is none and it isn't [needed][isNeeded], or can't be made. */
    fun photos(isNeeded: Boolean): BackupFolder?

    /** Photos go there only over Wi-Fi. */
    val isInCloud: Boolean get() = false
}

enum class BackupProblem(val isOfPhotos: Boolean = false) {
    NoFolder,
    NotWritten,
    NoPassword,

    /** Some of the user's data could not be read. A backup without it would push the good ones out. */
    NotComplete,

    /** The backup itself is there. */
    PhotosNotSaved(isOfPhotos = true),

    /** The backup is there with all other photos. These are on the phone, but can't be opened. */
    PhotosNotReadable(isOfPhotos = true),
}

/** What the user has set for backups on this phone. It is not in a backup itself. */
@Serializable
data class BackupPlan(
    val isDaily: Boolean = false,
    /** As Android names it, and as people do. */
    val folder: String? = null,
    val folderName: String = "",
    val keep: Int = USUAL_KEEP,
    val includesPhotos: Boolean = false,
    /** The history of the tours, which says where the user was and when. */
    val includesTours: Boolean = false,
    /** Otherwise the photos are saved as they are. */
    val hasSmallerPhotos: Boolean = true,
    /** Encrypted like a key. */
    val password: String? = null,
    val lastMillis: Long? = null,
    /** Of the last try. */
    val problem: BackupProblem? = null,
) {
    companion object {
        const val USUAL_KEEP = 7
        val KEEPS = 1..30
    }
}

/** Saves everything into the chosen folder, on a tap or once a day. It is slow, so never use it on the main thread. */
class Backups(
    private val store: TextStore,
    private val cipher: KeyCipher,
    private val sharing: Sharing,
    private val photos: PhotoBackup,
    private val clock: WallClock,
    private val zone: () -> ZoneId = ZoneId::systemDefault,
    /** False when the app could not read all that the user has made. */
    private val isComplete: () -> Boolean = { true },
    private val folderOf: (String) -> BackupFolder,
) {
    private val mutablePlan = MutableStateFlow(store.saved<BackupPlan>(FILE) ?: BackupPlan())
    val plan: StateFlow<BackupPlan> = mutablePlan

    /** A folder in a cloud can take long. [change] must not wait for it. */
    private val writing = Any()

    @Synchronized
    fun change(how: BackupPlan.() -> BackupPlan) {
        val changed = plan.value.how()
        mutablePlan.value = changed
        store.writeSoon(FILE) { Json.encodeToString(changed) }
    }

    /** False when the phone can't encrypt it. Then the old one stays. */
    fun setPassword(password: String): Boolean {
        val encrypted = cipher.encrypt(password) ?: return false
        change { copy(password = encrypted) }
        return true
    }

    /** Null when it worked. The older files are only touched after the new one is there. */
    fun backUp(isDaily: Boolean): BackupProblem? = synchronized(writing) {
        val problem = write(isDaily)
        change { if (problem == null) copy(lastMillis = clock.epochMillis(), problem = null) else copy(problem = problem) }
        problem
    }

    /** For the daily job. Android may run it right after the user has made a backup, or even while it is being written. */
    fun backUpIfDue(): BackupProblem? = synchronized(writing) { if (isDue()) backUp(isDaily = true) else null }

    /** Whether photos of the last backup are still to be saved. */
    val hasPhotosToSave: Boolean get() = plan.value.folder?.let(photos::isUnfinished) == true

    /** After a backup, as long as it [goesOn]. It takes long, and what is left is saved the next time. */
    fun savePhotos(goesOn: () -> Boolean) {
        val address = plan.value.folder ?: return
        val found = photos.save(address, folderOf(address), goesOn)
        // A problem of the backup itself matters more.
        if (plan.value.problem != found) change { if (problem == null || problem.isOfPhotos) copy(problem = found) else this }
    }

    private fun isDue(): Boolean = plan.value.isDaily &&
        // Another backup doesn't make a broken photo readable.
        (plan.value.problem.let { it != null && it != BackupProblem.PhotosNotReadable } || plan.value.lastMillis.let { it == null || clock.epochMillis() - it !in 0..FRESH_MILLIS })

    private fun write(isDaily: Boolean): BackupProblem? {
        val password = plan.value.password?.let(cipher::decrypt) ?: return BackupProblem.NoPassword
        val address = plan.value.folder ?: return BackupProblem.NoFolder
        val folder = folderOf(address)
        folder.names() ?: return BackupProblem.NoFolder
        val time = TIME.format(Instant.ofEpochMilli(clock.epochMillis()).atZone(zone()))
        val name = (if (isDaily) DAILY else BY_HAND) + time + SharedFile.ENDING
        val list = if (plan.value.includesPhotos) photos.list(address, plan.value.hasSmallerPhotos) else emptyList()
        val everything = sharing.writeEverything(password, clock.epochMillis(), list, plan.value.includesTours).encodeToByteArray()
        // Only now all of it was read.
        if (!isComplete()) return BackupProblem.NotComplete
        if (!folder.write(name) { it.write(everything) }) return BackupProblem.NotWritten
        photos.onWritten(address, name, list)
        if (isDaily) {
            // Only what this app has written by itself. Their names sort by time.
            folder.names().orEmpty().filter { it != name && it.matches(DAILY_NAME) }.sortedDescending().drop(plan.value.keep - 1).forEach(folder::delete)
        }
        return null
    }

    companion object {
        const val FILE = "backups.json"
        private const val FRESH_MILLIS = 6 * 3_600_000L
        private const val DAILY = "WikAiWalk daily "
        private const val BY_HAND = "WikAiWalk backup "
        private val TIME = DateTimeFormatter.ofPattern("uuuu-MM-dd HH-mm-ss")
        private val DAILY_NAME = Regex("""WikAiWalk daily \d{4}-\d\d-\d\d \d\d-\d\d-\d\d\.json\.wikaiw""")
    }
}
