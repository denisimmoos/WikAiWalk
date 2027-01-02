package app.wikaiwalk.voice

import android.content.Context
import androidx.core.net.toUri
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import app.wikaiwalk.core.voice.Voice
import app.wikaiwalk.core.voice.VoiceResult
import app.wikaiwalk.core.voice.VoiceSound
import app.wikaiwalk.core.voice.isGoogleVoice
import app.wikaiwalk.core.voice.sampleText
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** Lets the user hear a voice. Use it on the main thread only. */
class VoiceSamples(private val context: Context, private val voice: Voice, private val folder: File) {
    /** Google counts every character, so each of its samples is asked for only once. */
    private suspend fun file(language: String, name: String?, text: String): File? {
        val kept = if (name != null && isGoogleVoice(name)) File(folder, "$name-${text.hashCode()}") else null
        val new = File(folder, "sample.wav")
        val isKept = withContext(Dispatchers.IO) {
            folder.mkdirs()
            new.delete()
            kept?.exists() == true
        }
        if (isKept) return kept
        if (voice.speakToFile(text, language, new, name) != VoiceResult.Done) return null
        return if (kept != null && withContext(Dispatchers.IO) { new.renameTo(kept) }) kept else new
    }

    /** Returns when the sample has ended, and says if it could be heard. Cancelling it silences it. */
    suspend fun play(language: String, name: String?, sound: VoiceSound, text: String = sampleText(language), onSound: () -> Unit): Boolean {
        val file = file(language, name, text) ?: return false
        val ended = CompletableDeferred<Boolean>()
        val player = ExoPlayer.Builder(context)
            .setAudioAttributes(
                AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_SPEECH).build(),
                /* handleAudioFocus= */ true,
            )
            .setHandleAudioBecomingNoisy(true)
            .build()
        try {
            player.addListener(object : Player.Listener {
                override fun onPlaybackStateChanged(state: Int) {
                    if (state == Player.STATE_ENDED) ended.complete(true)
                }

                // A call or removed headphones. Nobody wants the rest of a sample later.
                override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                    if (!playWhenReady) ended.complete(true)
                }

                override fun onPlayerError(error: PlaybackException) {
                    ended.complete(false)
                }
            })
            player.setMediaItem(MediaItem.fromUri(file.toUri()))
            player.playbackParameters = PlaybackParameters(sound.speed, sound.pitchFactor)
            player.prepare()
            player.play()
            onSound()
            return ended.await()
        } finally {
            player.release()
        }
    }
}
