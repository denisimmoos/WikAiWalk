package app.wikaiwalk.share

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Log
import androidx.core.content.FileProvider
import app.wikaiwalk.core.share.SharedFile
import app.wikaiwalk.core.share.readUpTo
import java.io.File
import java.io.InputStream

class OpenedFile(val name: String, val text: String)

/** Files that go to other apps and come from them. Call it in the background. */
class SharedFiles(private val context: Context) {
    /** Null when the phone can't save it, for whatever reason. Only the last file stays, because it may hold keys, even if they are locked. */
    fun offer(name: String, text: String): Uri? = try {
        val folder = File(context.cacheDir, "shared")
        folder.deleteRecursively()
        folder.mkdirs()
        val file = File(folder, name).apply { writeText(text) }
        FileProvider.getUriForFile(context, "${context.packageName}.files", file)
    } catch (e: Exception) {
        Log.w(TAG, "Can't make the file", e)
        null
    }

    /** Null when it can't be read. The other app may throw whatever it likes. */
    fun read(file: Uri): OpenedFile? = try {
        val name = context.contentResolver.query(file, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { if (it.moveToFirst()) it.getString(0) else null }
        context.contentResolver.openInputStream(file)?.use { OpenedFile(name.orEmpty(), it.text()) }
    } catch (e: Exception) {
        Log.w(TAG, "Can't read the file", e)
        null
    }

    /** Anything can be opened with the app, also a film. Then a piece is enough to see that it is not ours. */
    private fun InputStream.text(): String = readUpTo(SharedFile.MOST_CHARACTERS).decodeToString()

    companion object {
        private const val TAG = "SharedFiles"

        fun intentFor(file: Uri): Intent = Intent.createChooser(
            Intent(Intent.ACTION_SEND).setType(FILE_TYPE).putExtra(Intent.EXTRA_STREAM, file)
                .apply { clipData = ClipData.newRawUri(null, file) }
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION),
            null,
        )
    }
}
