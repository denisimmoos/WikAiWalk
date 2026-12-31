package app.wikaiwalk.voice

import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.SonicAudioProcessor
import androidx.media3.common.util.UnstableApi
import app.wikaiwalk.core.voice.Sound
import app.wikaiwalk.core.voice.VoiceSound
import app.wikaiwalk.core.voice.soundOf
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Reads what a voice has written. The phone's own ones write WAV, Google's come compressed. Null when that fails. */
fun soundOf(file: File): Sound? = try {
    soundOf(file.readBytes()) ?: decoded(file)
} catch (e: IOException) {
    Log.w(TAG, "The sound can't be read", e)
    null
} catch (e: IllegalArgumentException) {
    Log.w(TAG, "The phone doesn't know this sound", e)
    null
} catch (e: IllegalStateException) {
    Log.w(TAG, "The phone can't decode the sound", e)
    null
}

private fun decoded(file: File): Sound? {
    val extractor = MediaExtractor()
    try {
        extractor.setDataSource(file.path)
        val format = (0 until extractor.trackCount).map(extractor::getTrackFormat).firstOrNull() ?: return null
        extractor.selectTrack(0)
        val codec = MediaCodec.createDecoderByType(format.getString(MediaFormat.KEY_MIME) ?: return null)
        try {
            codec.configure(format, null, null, 0)
            codec.start()
            return samples(extractor, codec)
        } finally {
            codec.release()
        }
    } finally {
        extractor.release()
    }
}

private fun samples(extractor: MediaExtractor, codec: MediaCodec): Sound? {
    val info = MediaCodec.BufferInfo()
    var samples = ShortArray(0)
    var size = 0
    var isRead = false
    val end = System.nanoTime() + LONGEST_NANOS
    while (System.nanoTime() < end) {
        // The sound comes in hundreds of small pieces. Waiting for each one would take seconds.
        var input = if (isRead) -1 else codec.dequeueInputBuffer(0)
        while (input >= 0) {
            val length = extractor.readSampleData(codec.getInputBuffer(input) ?: return null, 0)
            isRead = length < 0
            codec.queueInputBuffer(input, 0, maxOf(length, 0), extractor.sampleTime.coerceAtLeast(0), if (isRead) MediaCodec.BUFFER_FLAG_END_OF_STREAM else 0)
            extractor.advance()
            input = if (isRead) -1 else codec.dequeueInputBuffer(0)
        }
        val output = codec.dequeueOutputBuffer(info, WAIT_MICROS)
        if (output < 0) continue
        val new = codec.getOutputBuffer(output)?.order(ByteOrder.nativeOrder())?.asShortBuffer() ?: return null
        if (size + new.remaining() > samples.size) samples = samples.copyOf(2 * (size + new.remaining()))
        val count = new.remaining()
        new.get(samples, size, count)
        size += count
        codec.releaseOutputBuffer(output, false)
        if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) {
            val format = codec.outputFormat
            return Sound(samples.copyOf(size), format.getInteger(MediaFormat.KEY_SAMPLE_RATE) * format.getInteger(MediaFormat.KEY_CHANNEL_COUNT))
        }
    }
    return null
}

private const val TAG = "SoundFile"
private const val WAIT_MICROS = 2_000L

/** The user speaks or types the question meanwhile. A slow phone needs a few seconds. */
private const val LONGEST_NANOS = 10_000_000_000L

/** With the speed and the pitch of the user, changed in the same way as the player does it. */
@OptIn(UnstableApi::class)
fun Sound.tuned(to: VoiceSound): Sound {
    if (to.speed == 1f && to.pitch == 0) return this
    val sonic = SonicAudioProcessor().apply {
        setSpeed(to.speed)
        setPitch(to.pitchFactor)
        configure(AudioProcessor.AudioFormat(samplesPerSecond, 1, C.ENCODING_PCM_16BIT))
        flush(AudioProcessor.StreamMetadata.DEFAULT)
    }
    val input = ByteBuffer.allocateDirect(samples.size * 2).order(ByteOrder.nativeOrder())
    input.asShortBuffer().put(samples)
    sonic.queueInput(input)
    sonic.queueEndOfStream()
    val pieces = mutableListOf<ShortArray>()
    while (true) {
        val piece = sonic.output.asShortBuffer()
        if (!piece.hasRemaining()) break
        pieces += ShortArray(piece.remaining()).also(piece::get)
    }
    sonic.reset()
    val tuned = ShortArray(pieces.sumOf { it.size })
    var at = 0
    for (piece in pieces) {
        piece.copyInto(tuned, at)
        at += piece.size
    }
    return Sound(tuned, samplesPerSecond)
}
