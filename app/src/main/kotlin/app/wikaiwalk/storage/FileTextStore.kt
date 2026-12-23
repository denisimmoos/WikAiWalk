package app.wikaiwalk.storage

import android.util.AtomicFile
import android.util.Log
import app.wikaiwalk.core.storage.TextStore
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException

/** One file per text. A crash while writing leaves the old text in place. */
class FileTextStore(private val folder: File) : TextStore {
    override fun read(name: String): String? = try {
        AtomicFile(File(folder, name)).readFully().decodeToString()
    } catch (_: FileNotFoundException) {
        null
    } catch (e: IOException) {
        Log.w(TAG, "Can't read $name", e)
        null
    }

    override fun write(name: String, text: String) {
        val file = AtomicFile(File(folder, name))
        try {
            val stream = file.startWrite()
            try {
                stream.write(text.encodeToByteArray())
                file.finishWrite(stream)
            } catch (e: IOException) {
                file.failWrite(stream)
                throw e
            }
        } catch (e: IOException) {
            Log.w(TAG, "Can't save $name", e)
        }
    }

    private companion object {
        const val TAG = "FileTextStore"
    }
}
