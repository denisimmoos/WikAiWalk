package app.wikaiwalk.core.share

import app.wikaiwalk.core.WallClock
import app.wikaiwalk.core.ai.KeyCipher
import app.wikaiwalk.core.storage.TextStore
import app.wikaiwalk.core.storage.saved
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

    /** False when the file isn't there completely afterwards. */
    fun write(name: String, text: String): Boolean
    fun delete(name: String)
}

enum class BackupProblem { NoFolder, NotWritten, NoPassword }

/** What the user has set for backups on this phone. It is not in a backup itself. */
@Serializable
data class BackupPlan(
    val isDaily: Boolean = false,
    /** As Android names it, and as people do. */
    val folder: String? = null,
    val folderName: String = "",
    val keep: Int = USUAL_KEEP,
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
    private val clock: WallClock,
    private val zone: () -> ZoneId = ZoneId::systemDefault,
    private val folderOf: (String) -> BackupFolder,
) {
    private val mutablePlan = MutableStateFlow(store.saved<BackupPlan>(FILE) ?: BackupPlan())
    val plan: StateFlow<BackupPlan> = mutablePlan

    /** A folder in a cloud can take long. [change] must not wait for it. */
    private val writing = Any()

    @Synchronized
    fun change(how: BackupPlan.() -> BackupPlan) {
        mutablePlan.value = plan.value.how()
        store.write(FILE, Json.encodeToString(plan.value))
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

    private fun isDue(): Boolean = plan.value.isDaily &&
        (plan.value.problem != null || plan.value.lastMillis.let { it == null || clock.epochMillis() - it !in 0..FRESH_MILLIS })

    private fun write(isDaily: Boolean): BackupProblem? {
        val password = plan.value.password?.let(cipher::decrypt) ?: return BackupProblem.NoPassword
        val folder = plan.value.folder?.let(folderOf) ?: return BackupProblem.NoFolder
        folder.names() ?: return BackupProblem.NoFolder
        val time = TIME.format(Instant.ofEpochMilli(clock.epochMillis()).atZone(zone()))
        val name = (if (isDaily) DAILY else BY_HAND) + time + SharedFile.ENDING
        if (!folder.write(name, sharing.writeEverything(password, clock.epochMillis()))) return BackupProblem.NotWritten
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
