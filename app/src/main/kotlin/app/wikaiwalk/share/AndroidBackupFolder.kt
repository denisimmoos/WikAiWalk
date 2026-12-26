package app.wikaiwalk.share

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import android.util.Log
import androidx.core.net.toUri
import app.wikaiwalk.core.share.BackupFolder

/** A folder from Android's file list. It can also be in a cloud, where every step may fail in its own way. */
class AndroidBackupFolder(private val context: Context, folder: String) : BackupFolder {
    private val tree = folder.toUri()
    private val resolver = context.contentResolver

    override fun names(): List<String>? = files()?.keys?.toList()

    /** By name. Null when the folder can't be read. */
    private fun files(): Map<String, Uri>? = attempt("read the folder") {
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
        resolver.query(children, arrayOf(Document.COLUMN_DISPLAY_NAME, Document.COLUMN_DOCUMENT_ID), null, null, null)?.use { row ->
            buildMap { while (row.moveToNext()) put(row.getString(0).orEmpty(), DocumentsContract.buildDocumentUriUsingTree(tree, row.getString(1))) }
        }
    }

    override fun write(name: String, text: String): Boolean {
        val bytes = text.encodeToByteArray()
        val file = attempt("make a file") { DocumentsContract.createDocument(resolver, parent(), FILE_TYPE, name) } ?: return false
        val isThere = attempt("write a backup") {
            resolver.openOutputStream(file, "wt")?.use { it.write(bytes) }
            resolver.openInputStream(file)?.use { it.readBytes() }.contentEquals(bytes)
        }
        // Half a backup would only look like one.
        if (isThere != true) attempt("delete a broken backup") { DocumentsContract.deleteDocument(resolver, file) }
        return isThere == true
    }

    override fun delete(name: String) {
        files()?.get(name)?.let { attempt("delete an old backup") { DocumentsContract.deleteDocument(resolver, it) } }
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

    private fun parent() = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))

    /** The folder belongs to another app, which may throw whatever it likes. */
    private fun <T : Any> attempt(what: String, how: () -> T?): T? = try {
        how()
    } catch (e: Exception) {
        Log.w("BackupFolder", "Can't $what", e)
        null
    }
}

/** Android doesn't know the ending, and with this type it leaves the name as it is. */
const val FILE_TYPE = "application/octet-stream"
