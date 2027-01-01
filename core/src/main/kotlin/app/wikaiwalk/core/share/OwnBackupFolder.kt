package app.wikaiwalk.core.share

import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.security.DigestInputStream
import java.security.DigestOutputStream
import java.security.MessageDigest

/**
 * A folder that the app makes by itself as soon as something is saved, so nobody has to choose one. Android shows an
 * app there only what it has written since it was installed.
 */
class OwnBackupFolder(private val folder: File) : BackupFolder {
    /** A folder that isn't there yet is as good as an empty one. */
    override fun names(): List<String>? = if (!folder.exists()) emptyList() else attempt { folder.list()?.toList() }

    override fun write(name: String, content: (OutputStream) -> Unit): Boolean {
        val file = File(folder, name)
        val isThere = attempt {
            (folder.isDirectory || folder.mkdirs()) && isWrittenWell({ file.outputStream() }, { file.inputStream() }, content)
        } == true
        if (!isThere) delete(name)
        return isThere
    }

    override fun <T : Any> read(name: String, use: (InputStream) -> T?): T? = attempt { File(folder, name).inputStream().use(use) }

    override fun delete(name: String) {
        attempt { File(folder, name).delete() }
    }

    override fun photos(isNeeded: Boolean): BackupFolder? =
        File(folder, PHOTOS).takeIf { attempt { it.isDirectory || isNeeded && it.mkdirs() } == true }?.let(::OwnBackupFolder)

    private fun <T : Any> attempt(how: () -> T?): T? = try {
        how()
    } catch (_: IOException) {
        null
    } catch (_: SecurityException) {
        null
    }
}

/** Beside the backups. */
const val PHOTOS = "WikAiWalk photos"

/** Writes, and then reads it again. Half a backup would only look like one. */
fun isWrittenWell(output: () -> OutputStream?, input: () -> InputStream?, content: (OutputStream) -> Unit): Boolean {
    fun sum() = MessageDigest.getInstance("SHA-256")
    val written = output()?.let { DigestOutputStream(it, sum()) }?.use {
        content(it)
        it.messageDigest
    }
    val read = input()?.let { DigestInputStream(it, sum()) }?.use {
        val piece = ByteArray(64 * 1024)
        do { val count = it.read(piece) } while (count >= 0)
        it.messageDigest
    }
    return written != null && read != null && written.digest().contentEquals(read.digest())
}
