package app.wikaiwalk.log

import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.core.content.FileProvider
import app.wikaiwalk.core.tour.LogFile
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.io.File
import java.io.IOException

/** The walk log on the phone. It leaves the phone only when the user shares it. */
class WalkLogFile(private val context: Context) : LogFile {
    private val file = File(File(context.filesDir, FOLDER), "walk.csv")
    private val mutableExists = MutableStateFlow(file.exists())
    val exists: StateFlow<Boolean> = mutableExists

    override fun append(line: String) {
        try {
            if (file.length() > LARGEST_BYTES) return
            file.parentFile?.mkdirs()
            file.appendText(line + "\n")
            mutableExists.value = true
        } catch (e: IOException) {
            Log.w("WalkLogFile", "Can't write the walk log", e)
        }
    }

    fun delete() {
        file.delete()
        mutableExists.value = file.exists()
    }

    fun shareIntent(title: String): Intent {
        val address = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
        val send = Intent(Intent.ACTION_SEND)
            .setType("text/csv")
            .putExtra(Intent.EXTRA_STREAM, address)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        return Intent.createChooser(send, title)
    }

    private companion object {
        const val FOLDER = "walklog"
        const val LARGEST_BYTES = 5_000_000L
    }
}
