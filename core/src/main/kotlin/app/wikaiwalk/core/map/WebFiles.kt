package app.wikaiwalk.core.map

import app.wikaiwalk.core.WallClock
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap

/** [maxAgeSeconds] is how long the server allows to use it without asking again, if it says so. */
class Download(val status: Int, val bytes: ByteArray, val etag: String? = null, val maxAgeSeconds: Long? = null)

interface FileSource {
    /** With the [etag] of an older copy, the server may answer 304: nothing has changed. */
    @Throws(IOException::class)
    suspend fun get(url: String, etag: String?): Download
}

/**
 * Pictures or other files from the web, saved in [folder]. A saved one is used as long as its server allows, and
 * longer when there is no connection. After a failure, that server is not asked for a while.
 */
class WebFiles(
    private val source: FileSource,
    private val folder: File,
    private val clock: WallClock,
    private val maxBytes: Long,
    private val disk: CoroutineDispatcher = Dispatchers.IO,
    /** What is in an area that the user has saved. */
    private val inArea: (url: String) -> ByteArray? = { null },
    private val isRight: (ByteArray) -> Boolean = ::isPicture,
) {
    private val few = Semaphore(PARALLEL)

    /** By server. */
    private val quietUntil = ConcurrentHashMap<String, Long>()

    @Volatile
    private var written = 0

    /** Null when it is neither saved nor reachable. */
    suspend fun get(url: String): ByteArray? = fresh(url) ?: withContext(disk) { inArea(url)?.takeIf(isRight) }

    private suspend fun fresh(url: String): ByteArray? = withContext(disk) {
        val file = File(folder, nameOf(url))
        read(file)?.takeIf { it.isFresh() }?.let { return@withContext it.bytes }
        few.withPermit {
            // It may no longer be needed after the waiting. Once asked for, it is always saved.
            currentCoroutineContext().ensureActive()
            val old = read(file)
            if (old?.isFresh() == true) old.bytes else withContext(NonCancellable) { ask(url, file, old) }
        }
    }

    private suspend fun ask(url: String, file: File, old: Saved?): ByteArray? {
        val now = clock.epochMillis()
        // A clock that was set back must not keep the app quiet for long.
        val server = url.substringAfter("://", "").substringBefore('/')
        val quiet = quietUntil[server] ?: 0
        if (now < quiet && quiet - now <= LONG_PAUSE_MILLIS) return old?.bytes
        val answer = try {
            source.get(url, old?.etag)
        } catch (_: IOException) {
            quietUntil[server] = now + SHORT_PAUSE_MILLIS
            return old?.bytes
        }
        val until = now + (answer.maxAgeSeconds ?: USUAL_AGE_SECONDS).coerceIn(0, LONGEST_AGE_SECONDS) * 1000
        return when {
            answer.status == 304 && old != null -> old.bytes.also { save(file, Saved(until, answer.etag ?: old.etag, it)) }
            // A hotel's login page also comes with status 200.
            answer.status == 200 && isRight(answer.bytes) ->
                answer.bytes.also { save(file, Saved(until, answer.etag, it)) }
            answer.status == 404 -> old?.bytes
            else -> {
                quietUntil[server] = now + LONG_PAUSE_MILLIS
                old?.bytes
            }
        }
    }

    private fun Saved.isFresh(): Boolean {
        val left = until - clock.epochMillis()
        return left > 0 && left <= LONGEST_AGE_SECONDS * 1000
    }

    private class Saved(val until: Long, val etag: String?, val bytes: ByteArray)

    private fun read(file: File): Saved? = try {
        if (!file.exists()) {
            null
        } else {
            DataInputStream(file.inputStream().buffered()).use {
                Saved(it.readLong(), it.readUTF().ifEmpty { null }, it.readBytes())
            }.also { file.setLastModified(clock.epochMillis()) }
        }
    } catch (_: IOException) {
        null
    }

    /** A full disk only costs new requests. */
    private fun save(file: File, saved: Saved) {
        var new: File? = null
        try {
            folder.mkdirs()
            new = File.createTempFile("new", null, folder)
            DataOutputStream(new.outputStream().buffered()).use {
                it.writeLong(saved.until)
                it.writeUTF(saved.etag.orEmpty().take(LONGEST_ETAG))
                it.write(saved.bytes)
            }
            if (!new.renameTo(file)) new.delete()
            if (written++ % CLEAN_EVERY == 0) clean()
        } catch (_: IOException) {
            // Half a file would only take the room that is missing.
            new?.delete()
        }
    }

    /** The files that were not used for the longest time go first. */
    private fun clean() {
        val files = folder.listFiles().orEmpty().map { Triple(it, it.lastModified(), it.length()) }.sortedByDescending { it.second }
        var sum = 0L
        for ((file, _, length) in files) {
            sum += length
            if (sum > maxBytes) file.delete()
        }
    }

    private fun nameOf(url: String) =
        MessageDigest.getInstance("SHA-256").digest(url.encodeToByteArray()).joinToString("") { "%02x".format(it) }

    companion object {
        const val SHORT_PAUSE_MILLIS = 10_000L
        const val LONG_PAUSE_MILLIS = 60_000L

        /** The rule of OpenStreetMap for servers that give no time: 7 days. */
        const val USUAL_AGE_SECONDS = 7 * 24 * 3600L
        private const val LONGEST_AGE_SECONDS = 365 * 24 * 3600L
        private const val PARALLEL = 4
        private const val CLEAN_EVERY = 50
        private const val LONGEST_ETAG = 1000
    }
}

/** PNG, JPEG, GIF or WebP, by their first bytes. */
internal fun isPicture(bytes: ByteArray): Boolean {
    fun starts(vararg first: Int) = bytes.size > first.size && first.indices.all { bytes[it] == first[it].toByte() }
    return starts(0x89, 'P'.code, 'N'.code, 'G'.code) || starts(0xFF, 0xD8, 0xFF) ||
        starts('G'.code, 'I'.code, 'F'.code) || starts('R'.code, 'I'.code, 'F'.code, 'F'.code)
}
