package app.wikaiwalk.core.photo

import java.io.File
import kotlinx.coroutines.awaitCancellation

/** A microphone that hears [seconds] of silence at once. */
class FakeSoundRecorder : SoundRecorder {
    var seconds = 24.0
    var isBlocked = false
    var peak = 3_000
    private var onEnd: ((RecordingEnd) -> Unit)? = null
    val isRunning get() = onEnd != null

    override fun start(to: File, onEnd: (RecordingEnd) -> Unit): Boolean {
        if (isBlocked) return false
        to.writeBytes(if (seconds > 0) recorded(seconds) else ByteArray(0))
        this.onEnd = onEnd
        return true
    }

    override fun peak() = peak

    override fun stop() {
        onEnd = null
    }

    /** For example a call. */
    fun end(why: RecordingEnd) = onEnd?.invoke(why)
}

class FakeSoundPlayer : SoundPlayer {
    var playing: File? = null
        private set
    private var onEnd: ((Boolean) -> Unit)? = null
    override val seconds = 11

    override fun play(sound: File, onEnd: (couldBeHeard: Boolean) -> Unit) {
        playing = sound
        this.onEnd = onEnd
    }

    override fun stop() {
        playing = null
        onEnd = null
    }

    fun end(couldBeHeard: Boolean) = onEnd?.invoke(couldBeHeard)
}

class FakeSoundWorkshop : SoundWorkshop {
    var works = true

    /** Otherwise a video is ready at once. */
    var isSlow = false

    /** How loud each recording was made. */
    val gains = mutableListOf<Float>()

    /** The pictures of the videos that were made. */
    val videos = mutableListOf<String>()

    override suspend fun louder(sound: File, gain: Float, to: File): Boolean {
        if (works) to.writeBytes(sound.readBytes())
        gains += gain
        return works
    }

    override suspend fun video(address: String, sound: File, seconds: Int, to: File, onProgress: (Int) -> Unit): Boolean {
        check(sound.length() > 0)
        onProgress(50)
        if (isSlow) awaitCancellation()
        if (works) videos += address
        return works
    }
}
