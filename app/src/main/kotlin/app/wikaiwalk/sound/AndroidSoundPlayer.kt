package app.wikaiwalk.sound

import android.content.Context
import androidx.core.net.toUri
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import app.wikaiwalk.core.photo.SoundPlayer
import java.io.File

class AndroidSoundPlayer(private val context: Context) : SoundPlayer {
    private var player: ExoPlayer? = null

    override val seconds: Int get() = ((player?.currentPosition ?: 0) / 1_000).toInt()

    override fun play(sound: File, onEnd: (couldBeHeard: Boolean) -> Unit) {
        stop()
        val new = ExoPlayer.Builder(context)
            .setAudioAttributes(
                AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(),
                /* handleAudioFocus= */ true,
            )
            .setHandleAudioBecomingNoisy(true)
            .build()
        player = new
        fun end(couldBeHeard: Boolean) {
            if (player !== new) return
            stop()
            onEnd(couldBeHeard)
        }
        new.addListener(object : Player.Listener {
            override fun onPlaybackStateChanged(state: Int) {
                if (state == Player.STATE_ENDED) end(true)
            }

            // A call, a story or removed headphones.
            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                if (!playWhenReady) end(true)
            }

            override fun onPlayerError(error: PlaybackException) = end(false)
        })
        new.setMediaItem(MediaItem.fromUri(sound.toUri()))
        new.prepare()
        new.play()
    }

    override fun stop() {
        val old = player ?: return
        player = null
        old.release()
    }
}
