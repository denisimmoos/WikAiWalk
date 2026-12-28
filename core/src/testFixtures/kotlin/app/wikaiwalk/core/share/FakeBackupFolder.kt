package app.wikaiwalk.core.share

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.Collections

class FakeBackupFolder : BackupFolder {
    val files = sortedMapOf<String, String>()
    var isThere = true
    var isFull = false
    override var isInCloud = false
    override var isWhole = true

    /** A cloud that doesn't show them yet. */
    var hidden = emptySet<String>()

    /** What happens while a backup is on its way into the folder. */
    var whileWriting: () -> Unit = {}

    /** Null until the first photo needs it. */
    @Volatile
    var photos: FakePhotoFolder? = null

    override fun names() = if (isThere) files.keys.filter { it !in hidden } else null

    override fun write(name: String, content: (OutputStream) -> Unit): Boolean {
        whileWriting()
        if (!isThere || isFull) return false
        files[name] = ByteArrayOutputStream().also(content).toByteArray().decodeToString()
        return true
    }

    override fun <T : Any> read(name: String, use: (InputStream) -> T?): T? = files[name]?.let { use(it.byteInputStream()) }

    override fun delete(name: String) {
        files.remove(name)
    }

    override fun photos(isNeeded: Boolean): BackupFolder? {
        if (!isThere) return null
        if (isNeeded && photos == null) photos = FakePhotoFolder()
        return photos
    }
}

class FakePhotoFolder : BackupFolder {
    val files: MutableMap<String, ByteArray> = Collections.synchronizedMap(sortedMapOf())

    /** How many more photos fit in. */
    @Volatile
    var room = Int.MAX_VALUE

    /** Every file that was ever written, also when it was deleted later. */
    var written = 0

    override var isWhole = true
    var hidden = emptySet<String>()

    override fun names() = synchronized(files) { files.keys.filter { it !in hidden } }

    override fun write(name: String, content: (OutputStream) -> Unit): Boolean {
        val bytes = try {
            ByteArrayOutputStream().also(content).toByteArray()
        } catch (_: IOException) {
            return false
        }
        if (room <= 0) return false
        room--
        written++
        files[name] = bytes
        return true
    }

    override fun <T : Any> read(name: String, use: (InputStream) -> T?): T? = files[name]?.let { use(it.inputStream()) }

    override fun delete(name: String) {
        files.remove(name)
    }

    override fun photos(isNeeded: Boolean): BackupFolder? = null
}
