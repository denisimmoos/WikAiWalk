package app.wikaiwalk.core.voice

import java.io.BufferedOutputStream
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/** Lets the voice tell a story into one file, for other people to hear. */
class StorySound(
    private val voice: Voice,
    /** The name of the voice for a language, or null when the phone chooses. */
    private val chosenVoice: suspend (language: String) -> String?,
    /** Reads what a voice has written. Null when that fails. */
    private val read: (File) -> Sound?,
    private val folder: File,
    private val background: CoroutineContext,
) {
    /**
     * The seconds of the finished sound in [to], or null when no voice can do it, and then nothing is left of it. The
     * [ready] files are of these parts already. [onPart] gets the number of the part that is spoken now, from 1.
     */
    suspend fun make(story: ToldStory, to: File, ready: List<File>? = null, onPart: (Int) -> Unit = {}): Int? {
        var seconds: Int? = null
        try {
            if (ready?.size == story.parts.size) seconds = join(story, to, onPart) { ready[it] }
            if (seconds == null) {
                val chosen = chosenVoice(story.language)
                // One voice for all of it. If the chosen one fails, that of the phone begins from the start.
                for (name in listOf(chosen, null).distinct()) {
                    seconds = join(story, to, onPart) { part ->
                        val file = File(folder, "part")
                        file.takeIf { voice.speakToFile(story.parts[part], story.language, it, name) == VoiceResult.Done }
                    }
                    if (seconds != null) break
                }
            }
        } finally {
            File(folder, "part").delete()
            if (seconds == null) to.delete()
        }
        return seconds
    }

    private suspend fun join(story: ToldStory, to: File, onPart: (Int) -> Unit, part: suspend (Int) -> File?): Int? = try {
        withContext(background) {
            folder.mkdirs()
            to.parentFile?.mkdirs()
        }
        WavWriter(to).use { wav ->
            for (index in story.parts.indices) {
                onPart(index + 1)
                val file = part(index) ?: return@use null
                val isWritten = withContext(background) {
                    val sound = read(file)?.takeIf { it.samples.isNotEmpty() } ?: return@withContext false
                    if (index > 0) wav.pause(PAUSE_MILLIS)
                    wav.write(sound)
                    true
                }
                if (!isWritten) return@use null
                currentCoroutineContext().ensureActive()
            }
            wav.seconds.takeIf { it > 0 }
        }
    } catch (_: IOException) {
        null // The phone is full, or Android has emptied the cache.
    }

    private companion object {
        /** A story sounds breathless without it. */
        const val PAUSE_MILLIS = 250
    }
}

/** Writes sounds of any speed one after the other, never more than one of them in the memory. */
internal class WavWriter(private val file: File) : AutoCloseable {
    private val out = BufferedOutputStream(file.outputStream()).apply { write(ByteArray(HEADER)) }
    private var samples = 0L

    /** Rounded up, so that a picture above it is never shorter than the sound. */
    val seconds: Int get() = ((samples + SAMPLES_PER_SECOND - 1) / SAMPLES_PER_SECOND).toInt()

    fun pause(millis: Int) = repeat(SAMPLES_PER_SECOND / 1000 * millis) { put(0) }

    fun write(sound: Sound) {
        val from = sound.samples
        val count = from.size.toLong() * SAMPLES_PER_SECOND / sound.samplesPerSecond
        for (index in 0 until count) {
            // Between two samples of a slower sound lies a part of each.
            val at = index * sound.samplesPerSecond
            val left = (at / SAMPLES_PER_SECOND).toInt()
            val share = at % SAMPLES_PER_SECOND
            val right = from[minOf(left + 1, from.lastIndex)]
            put(((from[left] * (SAMPLES_PER_SECOND - share) + right * share) / SAMPLES_PER_SECOND).toInt())
        }
    }

    private fun put(sample: Int) {
        out.write(sample)
        out.write(sample shr 8)
        samples++
    }

    /** Only now it is known how long it is. */
    override fun close() {
        out.close()
        RandomAccessFile(file, "rw").use { header ->
            fun number(value: Int, bytes: Int) = repeat(bytes) { header.write(value shr (8 * it)) }
            val length = (samples * 2).toInt()
            header.writeBytes("RIFF")
            number(HEADER - 8 + length, 4)
            header.writeBytes("WAVEfmt ")
            number(16, 4)
            number(1, 2) // Not compressed.
            number(1, 2) // One channel.
            number(SAMPLES_PER_SECOND, 4)
            number(SAMPLES_PER_SECOND * 2, 4)
            number(2, 2)
            number(16, 2)
            header.writeBytes("data")
            number(length, 4)
        }
    }

    companion object {
        /** Every encoder and every app knows it, unlike the speeds of the voices. */
        const val SAMPLES_PER_SECOND = 48_000
        private const val HEADER = 44
    }
}
