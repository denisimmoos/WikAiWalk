package app.wikaiwalk.core.photo

import app.wikaiwalk.core.WallClock
import app.wikaiwalk.core.storage.TextStore
import app.wikaiwalk.core.storage.saved
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.UUID
import kotlin.math.roundToInt
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** What was to be heard where a photo was taken. The [file] is in the app's own folder, see [SoundFiles]. */
@Serializable
data class Sound(
    val file: String,
    val seconds: Int,
    val recordedAtMillis: Long,
    /** How loud it is from begin to end, from 0 to 100. Empty when nobody knows. */
    val wave: List<Int> = emptyList(),
)

/** The sounds on this phone. No other app can open them. Nothing here throws. */
class SoundFiles(private val folder: File) {
    /** Only the last part of the name counts, because a list can come from another phone. */
    fun of(name: String) = File(folder, File(name).name)

    /** The way to a new and empty one. Null when the phone can't make it. */
    fun new(ending: String): File? = attempt {
        folder.mkdirs()
        of("${UUID.randomUUID()}.$ending").takeIf { it.createNewFile() }
    }

    fun isThere(name: String) = (bytes(name) ?: 0) > 0

    fun bytes(name: String): Long? = of(name).takeIf { it.isFile }?.length()

    fun open(name: String): InputStream? = attempt { of(name).inputStream() }

    fun delete(name: String) {
        of(name).delete()
    }

    /** From a backup. Its new name, or null when [write] says false or the phone is full, and then nothing is left of it. */
    fun putBack(like: String, write: (OutputStream) -> Boolean): String? {
        val new = new(like.substringAfterLast('.').filter { it.isLetterOrDigit() }.take(4).ifEmpty { RECORDED }) ?: return null
        val isWhole = attempt { new.outputStream().use(write) } == true
        if (!isWhole) new.delete()
        return new.name.takeIf { isWhole }
    }

    private fun <T : Any> attempt(how: () -> T?): T? = try {
        how()
    } catch (_: IOException) {
        null
    } catch (_: SecurityException) {
        null
    }

    companion object {
        /** Every piece of such a file stands for itself. When Android ends the app, all that is written can still be heard. */
        const val RECORDED = "aac"

        /** What is ready to be sent. */
        const val FINISHED = "m4a"
    }
}

/** Records sounds, and keeps them with their photos. */
class Sounds(private val store: TextStore, private val photos: Photos, private val files: SoundFiles, private val clock: WallClock) {
    /** What is being recorded, so that it isn't lost when Android ends the app. */
    @Serializable
    private data class Running(val photo: String, val file: String, val startedAtMillis: Long)

    @Serializable
    private data class Note(val running: Running? = null)

    private var running = store.saved<Note>(FILE)?.running

    /** The address of the photo whose sound is being recorded. */
    val recordedFor: String? get() = running?.photo

    private fun note(next: Running?) {
        running = next
        store.writeSoon(FILE) { Json.encodeToString(Note(next)) }
    }

    /** Where the recording for the photo at this [address] goes. Null when the phone can't make a file. */
    @Synchronized
    fun begin(address: String): File? {
        rescue()
        return files.new(SoundFiles.RECORDED)?.also { note(Running(address, it.name, clock.epochMillis())) }
    }

    /** The recorder has stopped. Null when it has heard nothing, or the photo is gone. */
    @Synchronized
    fun finish(wave: List<Int> = emptyList()): Sound? {
        val done = running ?: return null
        val seconds = files.open(done.file)?.use(::secondsOf) ?: 0.0
        val photo = photos.all.value.firstOrNull { it.address == done.photo }
        val sound = if (seconds < SHORTEST_SECONDS || photo == null) null else Sound(done.file, seconds.roundToInt(), done.startedAtMillis, wave)
        if (sound == null) files.delete(done.file) else {
            photos.giveSound(done.photo, sound)
            photo?.sound?.let { files.delete(it.file) }
        }
        note(null)
        return sound
    }

    /** After a start: what was recorded until Android ended the app. */
    fun rescue(): Sound? = finish()

    @Synchronized
    fun throwAway() {
        running?.let { files.delete(it.file) }
        note(null)
    }

    /** The same [sound] in a better file. False when the photo has another one by now, and then the new file goes. */
    @Synchronized
    fun replace(address: String, sound: Sound, better: File): Boolean {
        val isStillThere = photos.all.value.any { it.address == address && it.sound == sound }
        if (!isStillThere) {
            better.delete()
            return false
        }
        photos.giveSound(address, sound.copy(file = better.name))
        files.delete(sound.file)
        return true
    }

    @Synchronized
    fun remove(photo: Photo) {
        val sound = photo.sound ?: return
        photos.giveSound(photo.address, null)
        files.delete(sound.file)
    }

    /** These photos have left the app. */
    fun forget(gone: List<Photo>) = gone.forEach { photo -> photo.sound?.let { files.delete(it.file) } }

    /** What of these can be heard. A file may be gone. */
    fun of(wanted: List<Photo>): List<Photo> = wanted.filter { photo -> photo.sound?.let { files.isThere(it.file) } == true }

    companion object {
        const val FILE = "recording.json"
        const val LONGEST_SECONDS = 300
        private const val SHORTEST_SECONDS = 1.0

        /** Adds up the pieces of an AAC file with ADTS heads. Half a piece at the end doesn't count. */
        internal fun secondsOf(recorded: InputStream): Double {
            val from = recorded.buffered()
            val head = ByteArray(HEAD)
            var seconds = 0.0
            while (from.readNBytes(head, 0, HEAD) == HEAD) {
                fun at(index: Int) = head[index].toInt() and 0xFF
                if (at(0) != 0xFF || at(1) and 0xF0 != 0xF0) break
                val rate = RATES.getOrNull(at(2) shr 2 and 0xF) ?: break
                val rest = ((at(3) and 3 shl 11) or (at(4) shl 3) or (at(5) shr 5)) - HEAD
                if (rest < 0 || from.readNBytes(rest).size < rest) break
                seconds += ((at(6) and 3) + 1) * SAMPLES_OF_PIECE / rate
            }
            return seconds
        }

        private const val HEAD = 7
        private const val SAMPLES_OF_PIECE = 1024.0
        private val RATES = listOf(96_000, 88_200, 64_000, 48_000, 44_100, 32_000, 24_000, 22_050, 16_000, 12_000, 11_025, 8_000, 7_350)
    }
}

/** How much louder a recording can be made without a crackle. The sounds of a place are often far away. */
class Loudness {
    private val peaks = mutableListOf<Int>()

    /** The loudest point since the one before, from 0 to 32,767. Call it every [STEP_MILLIS]. */
    fun add(peak: Int) {
        peaks += peak
    }

    /** The finger on the button is to be heard at both ends, and says nothing about the place. */
    val gain: Float
        get() {
            val loudest = peaks.drop(ENDS).dropLast(ENDS).maxOrNull()?.takeIf { it > 0 } ?: return 1f
            return (WANTED / loudest).coerceIn(1f, MOST)
        }

    /** Less can't be heard, and every new file loses a little. */
    val isWorthIt: Boolean get() = gain >= LEAST

    /** For the picture of the sound, in [parts] equal parts. */
    fun wave(parts: Int): List<Int> {
        val loudest = peaks.maxOrNull()?.takeIf { it > 0 } ?: return emptyList()
        return List(parts) { part ->
            val from = part * peaks.size / parts
            peaks.subList(from, ((part + 1) * peaks.size / parts).coerceIn(from + 1, peaks.size)).max() * 100 / loudest
        }
    }

    companion object {
        const val STEP_MILLIS = 100L
        private const val ENDS = 5
        private const val WANTED = 29_000f

        /** More would mostly make the noise of the microphone loud. */
        private const val MOST = 8f
        private const val LEAST = 1.25f
    }
}
