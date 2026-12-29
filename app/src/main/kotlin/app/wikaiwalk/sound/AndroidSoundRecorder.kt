package app.wikaiwalk.sound

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.AudioRecordingConfiguration
import android.media.MediaRecorder
import android.media.MediaRecorder.AudioSource
import android.util.Log
import app.wikaiwalk.core.photo.RecordingEnd
import app.wikaiwalk.core.photo.SoundRecorder
import app.wikaiwalk.core.photo.Sounds
import java.io.File
import java.io.IOException

/**
 * Records everything around the phone, not only the voice next to it. For calls, phones filter out what sounds like
 * noise, and that would be the sea, the wind in the trees and the birds.
 */
class AndroidSoundRecorder(private val context: Context) : SoundRecorder {
    private val audio = context.getSystemService(AudioManager::class.java)
    private var recorder: MediaRecorder? = null
    private var watcher: AudioManager.AudioRecordingCallback? = null

    /** The first one is the plain sound of the microphone, and not every phone has it. The second has no filter for noise either. */
    private val sources = listOfNotNull(
        AudioSource.UNPROCESSED.takeIf { audio.getProperty(AudioManager.PROPERTY_SUPPORT_AUDIO_SOURCE_UNPROCESSED) == "true" },
        AudioSource.VOICE_RECOGNITION,
        AudioSource.MIC,
    )

    override fun start(to: File, onEnd: (RecordingEnd) -> Unit): Boolean {
        stop()
        // With one channel for the few phones that can't do two.
        return sources.any { source -> listOf(2, 1).any { channels -> tryToStart(source, channels, to, onEnd) } }
    }

    /** The permission is asked for before. Without it, starting fails like everything else. */
    @SuppressLint("MissingPermission")
    private fun tryToStart(source: Int, channels: Int, to: File, onEnd: (RecordingEnd) -> Unit): Boolean {
        val new = MediaRecorder(context)
        var hasEnded = false
        fun end(why: RecordingEnd) {
            if (hasEnded || recorder !== new) return
            hasEnded = true
            onEnd(why)
        }
        return try {
            new.setAudioSource(source)
            new.setOutputFormat(MediaRecorder.OutputFormat.AAC_ADTS)
            new.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            new.setAudioChannels(channels)
            new.setAudioSamplingRate(48_000)
            new.setAudioEncodingBitRate(96_000 * channels)
            new.setMaxDuration(Sounds.LONGEST_SECONDS * 1_000)
            new.setOutputFile(to)
            new.setOnInfoListener { _, what, _ -> if (what == MediaRecorder.MEDIA_RECORDER_INFO_MAX_DURATION_REACHED) end(RecordingEnd.LongEnough) }
            new.setOnErrorListener { _, _, _ -> end(RecordingEnd.Failed) }
            // Not the one in the headphones, which only wants to hear a voice.
            audio.getDevices(AudioManager.GET_DEVICES_INPUTS).firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_MIC }?.let(new::setPreferredDevice)
            new.prepare()
            new.start()
            recorder = new
            // During a call, Android goes on with silence.
            val silence = object : AudioManager.AudioRecordingCallback() {
                override fun onRecordingConfigChanged(configs: List<AudioRecordingConfiguration>) {
                    if (recorder === new && new.activeRecordingConfiguration?.isClientSilenced == true) end(RecordingEnd.Interrupted)
                }
            }
            new.registerAudioRecordingCallback(context.mainExecutor, silence)
            watcher = silence
            true
        } catch (e: IOException) {
            giveUp(new, e)
        } catch (e: RuntimeException) {
            giveUp(new, e)
        }
    }

    private fun giveUp(new: MediaRecorder, why: Exception): Boolean {
        Log.w("AndroidSoundRecorder", "Can't record like this", why)
        if (recorder === new) recorder = null
        new.release()
        return false
    }

    override fun peak(): Int = try {
        recorder?.maxAmplitude ?: 0
    } catch (_: IllegalStateException) {
        0
    }

    override fun stop() {
        val running = recorder ?: return
        recorder = null
        try {
            watcher?.let(running::unregisterAudioRecordingCallback)
            running.stop()
        } catch (e: RuntimeException) {
            // It has heard nothing, or has stopped by itself. What is in the file counts.
            Log.w("AndroidSoundRecorder", "The recorder had nothing to stop", e)
        } finally {
            watcher = null
            running.release()
        }
    }
}
