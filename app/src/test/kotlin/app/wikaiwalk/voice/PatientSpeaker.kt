package app.wikaiwalk.voice

import android.media.AudioTrack
import android.os.SystemClock
import java.nio.ByteBuffer
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.annotation.RealObject
import org.robolectric.shadows.ShadowAudioTrack

/**
 * A speaker that takes half a second of sound ahead and plays it in the time of the test, as a phone does.
 * Robolectric's own one takes everything at once and calls it played, so a paused story could jump to its end.
 * Used by all tests, see robolectric.properties.
 */
@Implements(AudioTrack::class)
class PatientSpeaker : ShadowAudioTrack() {
    @RealObject
    private lateinit var track: AudioTrack
    private var writtenFrames = 0L
    private var playedMillis = 0L
    private var playsSince: Long? = null

    private fun playedFrames(): Long {
        val millis = playedMillis + (playsSince?.let { SystemClock.elapsedRealtime() - it } ?: 0)
        return minOf(writtenFrames, millis * track.sampleRate / 1000)
    }

    @Implementation
    override fun native_write_native_bytes(audioData: ByteBuffer, positionInBytes: Int, sizeInBytes: Int, audioFormat: Int, blocking: Boolean): Int {
        val frame = track.channelCount * BYTES_PER_SAMPLE
        val room = (playedFrames() + track.sampleRate * AHEAD_MILLIS / 1000 - writtenFrames).coerceAtLeast(0) * frame
        val taken = minOf(sizeInBytes.toLong(), room).toInt()
        if (taken > 0) writtenFrames += taken / frame
        return taken
    }

    @Implementation
    override fun getPlaybackHeadPosition(): Int = playedFrames().toInt()

    @Implementation
    override fun play() {
        super.play()
        if (playsSince == null) playsSince = SystemClock.elapsedRealtime()
    }

    @Implementation
    fun native_pause() {
        playsSince?.let { playedMillis += SystemClock.elapsedRealtime() - it }
        playsSince = null
    }

    @Implementation
    override fun flush() {
        super.flush()
        writtenFrames = 0
        playedMillis = 0
        if (playsSince != null) playsSince = SystemClock.elapsedRealtime()
    }

    private companion object {
        /** 16 bits. */
        const val BYTES_PER_SAMPLE = 2
        const val AHEAD_MILLIS = 500L
    }
}
