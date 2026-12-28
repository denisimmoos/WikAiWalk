package app.wikaiwalk.storage

import android.util.AtomicFile
import android.util.Log
import app.wikaiwalk.core.storage.TextStore
import java.io.File
import java.io.FileInputStream
import java.io.IOException

/** One file per text. A crash while writing leaves the old text in place. */
class FileTextStore(
    private val folder: File,
    /** Android also says that a file isn't found when it can't open it. */
    private val readFile: (File) -> ByteArray = { file -> AtomicFile(file).openRead().use(FileInputStream::readBytes) },
) : TextStore {
    override fun read(name: String): String? {
        val file = File(folder, name)
        for (attempt in 1..MOST_TRIES) {
            try {
                return readFile(file).decodeToString()
            } catch (e: IOException) {
                if (!file.exists()) return null
                Log.w(TAG, "Can't read $name", e)
                if (attempt < MOST_TRIES) Thread.sleep(TRY_AGAIN_MILLIS)
            }
        }
        return null
    }

    override fun exists(name: String): Boolean = File(folder, name).exists()

    override fun write(name: String, text: String): Boolean {
        val file = AtomicFile(File(folder, name))
        return try {
            val stream = file.startWrite()
            try {
                stream.write(text.encodeToByteArray())
                // AtomicFile keeps it to itself when the storage doesn't take the text.
                stream.fd.sync()
                file.finishWrite(stream)
                true
            } catch (e: IOException) {
                file.failWrite(stream)
                throw e
            }
        } catch (e: IOException) {
            Log.w(TAG, "Can't save $name", e)
            false
        }
    }

    override fun setAside(name: String, newName: String): Boolean = File(folder, name).renameTo(File(folder, newName))

    private companion object {
        const val TAG = "FileTextStore"
        const val MOST_TRIES = 3
        const val TRY_AGAIN_MILLIS = 20L
    }
}
