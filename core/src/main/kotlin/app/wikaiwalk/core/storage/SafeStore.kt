package app.wikaiwalk.core.storage

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** What the user must know about the files of the app. */
enum class StoreProblem {
    /** The last changes are not saved yet, probably because the phone is full. */
    Full,

    /** A file of the user is there, but can't be read now. Nothing writes over it, so changes to it are lost. */
    Unreadable,

    /** Such a file could not be read at the next start either. It is kept under another name, and the app began anew. */
    BegunAnew,
}

/**
 * Takes care of what the user has made. Whoever keeps such a file in the memory reads it only once, so after a
 * failure its next change would replace everything by nothing. That is why a file of [userFiles] that can't be read is
 * locked until the app starts again. Changes are written by [soon], and wait here while the phone is full.
 */
class SafeStore(
    private val disk: TextStore,
    private val userFiles: Set<String> = USER_FILES,
    private val soon: (work: () -> Unit) -> Unit = { it() },
) : TextStore {
    private val waiting = linkedMapOf<String, () -> String>()
    private val writing = Any()

    /** Of the start before. */
    private val unreadableBefore = disk.read(FILE).orEmpty().lines().filter(String::isNotBlank).toSet()
    private val locked = mutableSetOf<String>()
    private val mutableProblem = MutableStateFlow<StoreProblem?>(null)
    val problem: StateFlow<StoreProblem?> = mutableProblem

    private var isFull = false
    private var hasBegunAnew = false

    override fun read(name: String): String? {
        synchronized(waiting) { waiting[name] }?.let { return it() }
        val text = disk.read(name)
        if (name in userFiles) {
            if (text == null && disk.exists(name)) onUnreadable(name) else if (text != null && name in unreadableBefore) forget(name)
        }
        return text
    }

    override fun exists(name: String): Boolean = synchronized(waiting) { name in waiting } || disk.exists(name)

    @Synchronized
    private fun onUnreadable(name: String) {
        if (name in locked) return
        // Two starts of the app are more than bad luck. Without this, nothing could ever be saved again.
        if (name in unreadableBefore && disk.setAside(name, brokenNameOf(name))) {
            hasBegunAnew = true
            forget(name)
        } else {
            locked += name
            disk.write(FILE, (unreadableBefore + locked).joinToString("\n"))
        }
        tell()
    }

    @Synchronized
    private fun forget(name: String) {
        val marked = disk.read(FILE).orEmpty().lines().filter { it.isNotBlank() }
        if (name in marked) disk.write(FILE, (marked - name).joinToString("\n"))
    }

    @Synchronized
    private fun isLocked(name: String) = name in locked

    /** Whether some of what the user has made is missing now. A backup of it would only look like one. */
    val isIncomplete: Boolean @Synchronized get() = locked.isNotEmpty()

    @Synchronized
    private fun tell() {
        mutableProblem.value = when {
            locked.isNotEmpty() -> StoreProblem.Unreadable
            isFull -> StoreProblem.Full
            hasBegunAnew -> StoreProblem.BegunAnew
            else -> null
        }
    }

    override fun write(name: String, text: String): Boolean = synchronized(writing) {
        synchronized(waiting) { waiting.remove(name) }
        !isLocked(name) && disk.write(name, text)
    }

    override fun writeSoon(name: String, text: () -> String) {
        synchronized(waiting) { waiting[name] = text }
        soon(::flush)
    }

    override fun setAside(name: String, newName: String): Boolean = disk.setAside(name, newName)

    /** Writes what is waiting. Call it before Android may end the app, and when the user may have made room. */
    fun flush() = synchronized(writing) {
        var hasFailed = false
        for (name in synchronized(waiting) { waiting.keys.toList() }) {
            val text = synchronized(waiting) { waiting[name] } ?: continue
            if (isLocked(name) || disk.write(name, text())) {
                // Unless there is a newer one already.
                synchronized(waiting) { if (waiting[name] === text) waiting.remove(name) }
            } else {
                hasFailed = true
            }
        }
        synchronized(this) { isFull = hasFailed }
        tell()
    }

    companion object {
        /** The names of those that could not be read. */
        const val FILE = "unreadable.txt"

        /** What nobody can load again from anywhere. */
        val USER_FILES = setOf(
            "settings.json", "keys.json", "your-places.json", "heard.txt", "photos.json",
            "backups.json", "backup-photos.json", "coming-photos.json", "own-names.json", "tours.json", "way-now.json",
        )

        fun brokenNameOf(name: String) = "${name.substringBeforeLast('.')}-broken.${name.substringAfterLast('.')}"
    }
}
