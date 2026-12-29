package app.wikaiwalk.core.area

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

/** The phone has no room for more. It is no [IOException], because that would look like a lost connection. */
class NoRoomException(cause: Throwable? = null) : RuntimeException("The phone is full", cause)

/** The answers of the web that belong to one area, each under its address. When the folder goes, nothing else is touched. */
internal class AreaFolder(val folder: File) {
    private val answers = File(folder, "answers")

    fun has(url: String): Boolean = File(answers, nameOf(url)).exists()

    /** Null when it isn't there, or when it is from before [since]. Empty when the server has nothing for this address. */
    fun read(url: String, since: Long = Long.MIN_VALUE): ByteArray? = try {
        File(answers, nameOf(url)).takeIf { it.exists() }?.let { file ->
            DataInputStream(file.inputStream().buffered()).use { stream ->
                val isPacked = stream.readBoolean()
                if (stream.readLong() < since) return null
                if (isPacked) GZIPInputStream(stream).readBytes() else stream.readBytes()
            }
        }
    } catch (_: IOException) {
        null
    }

    @Throws(NoRoomException::class)
    fun write(url: String, bytes: ByteArray, now: Long) {
        val packed = packed(bytes).takeIf { it.size < bytes.size }
        writeSafely(File(answers, nameOf(url))) { stream ->
            DataOutputStream(stream).run {
                writeBoolean(packed != null)
                writeLong(now)
                write(packed ?: bytes)
                flush()
            }
        }
    }

    fun readText(name: String): String? = try {
        File(folder, name).takeIf { it.exists() }?.readText()
    } catch (_: IOException) {
        null
    }

    @Throws(NoRoomException::class)
    fun writeText(name: String, text: String) = writeSafely(File(folder, name)) { it.write(text.encodeToByteArray()) }

    /** What an update has not brought again. */
    fun deleteBefore(time: Long) {
        for (file in answers.listFiles().orEmpty()) {
            val isOld = try {
                DataInputStream(file.inputStream().buffered()).use {
                    it.readBoolean()
                    it.readLong() < time
                }
            } catch (_: IOException) {
                true
            }
            if (isOld) file.delete()
        }
    }

    fun bytes(): Long = folder.walkBottomUp().filter { it.isFile }.sumOf { it.length() }

    /** The old file stays until the new one is complete. */
    private fun writeSafely(file: File, write: (java.io.OutputStream) -> Unit) {
        var new: File? = null
        try {
            file.parentFile?.mkdirs()
            new = File.createTempFile("new", null, file.parentFile)
            new.outputStream().buffered().use(write)
            if (!new.renameTo(file)) throw IOException("The file can't be renamed")
        } catch (e: IOException) {
            new?.delete()
            throw NoRoomException(e)
        }
    }

    private fun packed(bytes: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        GZIPOutputStream(out).use { it.write(bytes) }
        return out.toByteArray()
    }

    companion object {
        /** The map gets a new version every week, and its parts then have other addresses. */
        private val VERSION = Regex("(tiles\\.openfreemap\\.org/planet)/[^/]+/(\\d+/\\d+/\\d+)")

        fun nameOf(url: String): String {
            val plain = url.replace(VERSION, "$1/$2").replace("%20", " ")
            return MessageDigest.getInstance("SHA-256").digest(plain.encodeToByteArray()).joinToString("") { "%02x".format(it) }
        }
    }
}

/** Some servers pack their files once more. */
internal fun unpacked(bytes: ByteArray): ByteArray =
    if (bytes.size > 2 && bytes[0] == 0x1f.toByte() && bytes[1] == 0x8b.toByte()) GZIPInputStream(ByteArrayInputStream(bytes)).readBytes() else bytes
