package app.wikaiwalk.share

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import android.util.Log
import androidx.core.net.toUri
import app.wikaiwalk.core.share.BackupFolder
import java.io.InputStream
import java.io.OutputStream
import java.security.DigestInputStream
import java.security.DigestOutputStream
import java.security.MessageDigest

/**
 * A folder from Android's file list, or the one [inside] it with this address. It can also be in a cloud, where every
 * step may fail in its own way.
 */
class AndroidBackupFolder(private val context: Context, folder: String, private val inside: String? = null, private val lookAgainMillis: Long = 1_000) : BackupFolder {
    private val tree = folder.toUri()
    private val resolver = context.contentResolver

    /** Asking for the list takes long, and for photos it is needed again and again. */
    @Volatile
    private var known: Map<String, Uri>? = null

    @Volatile
    override var isWhole = true
        private set

    /** Everything else than the phone and its memory card. */
    override val isInCloud: Boolean get() = tree.authority != "com.android.externalstorage.documents"

    override fun names(): List<String>? {
        known = files()
        return known?.keys?.toList()
    }

    /** By name. Null when the folder can't be read. */
    private fun files(): Map<String, Uri>? = attempt("read the folder") {
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, id())
        var files: Map<String, Uri>? = null
        // A cloud first shows what it knows, and goes on loading the rest.
        for (attempt in 1..MOST_LOOKS) {
            if (attempt > 1) Thread.sleep(lookAgainMillis)
            isWhole = true
            files = resolver.query(children, arrayOf(Document.COLUMN_DISPLAY_NAME, Document.COLUMN_DOCUMENT_ID), null, null, null)?.use { row ->
                isWhole = row.extras?.getBoolean(DocumentsContract.EXTRA_LOADING) != true
                buildMap { while (row.moveToNext()) put(row.getString(0).orEmpty(), DocumentsContract.buildDocumentUriUsingTree(tree, row.getString(1))) }
            }
            if (isWhole) break
        }
        files
    }

    private fun find(name: String): Uri? = (known ?: files().also { known = it })?.get(name)

    override fun write(name: String, content: (OutputStream) -> Unit): Boolean {
        val file = attempt("make a file") { DocumentsContract.createDocument(resolver, parent(), FILE_TYPE, name) } ?: return false
        val isThere = attempt("write a file") {
            val written = resolver.openOutputStream(file, "wt")?.let { DigestOutputStream(it, sum()) }?.use {
                content(it)
                it.messageDigest
            }
            val read = resolver.openInputStream(file)?.let { DigestInputStream(it, sum()) }?.use {
                val piece = ByteArray(64 * 1024)
                do { val count = it.read(piece) } while (count >= 0)
                it.messageDigest
            }
            written != null && read != null && written.digest().contentEquals(read.digest())
        }
        // Half a backup would only look like one.
        if (isThere != true) remove(file) else known = known?.plus(name to file)
        return isThere == true
    }

    private fun sum() = MessageDigest.getInstance("SHA-256")

    override fun <T : Any> read(name: String, use: (InputStream) -> T?): T? =
        find(name)?.let { file -> attempt("read a file") { resolver.openInputStream(file)?.use(use) } }

    override fun delete(name: String) {
        find(name)?.let(::remove)
        known = known?.minus(name)
    }

    private fun remove(file: Uri) = attempt("delete a file") { DocumentsContract.deleteDocument(resolver, file) }

    override fun photos(isNeeded: Boolean): BackupFolder? {
        if (names() == null) return null
        val folder = find(PHOTOS) ?: (if (isNeeded) attempt("make a folder") { DocumentsContract.createDocument(resolver, parent(), Document.MIME_TYPE_DIR, PHOTOS) } else null)
        return folder?.let { AndroidBackupFolder(context, tree.toString(), DocumentsContract.getDocumentId(it), lookAgainMillis) }
    }

    /** As people call it. */
    fun title(): String = attempt("read the name of the folder") {
        resolver.query(parent(), arrayOf(Document.COLUMN_DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null }
    }.orEmpty()

    /** Without this, the app may use the folder only until the phone starts again. */
    fun keep(): Boolean = attempt("keep the folder") {
        resolver.takePersistableUriPermission(tree, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        true
    } == true

    private fun id() = inside ?: DocumentsContract.getTreeDocumentId(tree)

    private fun parent() = DocumentsContract.buildDocumentUriUsingTree(tree, id())

    /** The folder belongs to another app, which may throw whatever it likes. */
    private fun <T : Any> attempt(what: String, how: () -> T?): T? = try {
        how()
    } catch (e: Exception) {
        Log.w("BackupFolder", "Can't $what", e)
        null
    } catch (e: OutOfMemoryError) {
        // A photo can be larger than what is free.
        Log.w("BackupFolder", "Can't $what", e)
        null
    }

    private companion object {
        const val PHOTOS = "WikAiWalk photos"
        const val MOST_LOOKS = 10
    }
}

/** Android doesn't know the ending, and with this type it leaves the name as it is. */
const val FILE_TYPE = "application/octet-stream"
