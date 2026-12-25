package app.wikaiwalk.voice

import android.content.Context
import android.util.Log
import androidx.core.net.toUri
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import app.wikaiwalk.core.voice.Narrator
import app.wikaiwalk.core.voice.NarratorState
import app.wikaiwalk.core.voice.Story
import app.wikaiwalk.core.voice.Voice
import app.wikaiwalk.core.voice.VoiceResult
import app.wikaiwalk.core.voice.VoiceSound
import app.wikaiwalk.core.wiki.Article
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.takeWhile
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Speaks each part into a file and plays the files one after the other. The player then takes
 * care of calls, other apps and headphones. Use it on the main thread only.
 */
class PlayerNarrator(
    context: Context,
    private val voice: Voice,
    private val folder: File,
    private val scope: CoroutineScope,
    /** The name of the voice for a language. If it is null or fails, the phone chooses one. */
    private val chosenVoice: suspend (language: String) -> String?,
    /** For the notification and the lock screen. The voice doesn't wait for it. */
    private val picture: suspend (Article) -> ByteArray? = { null },
) : Narrator {
    val player: ExoPlayer = ExoPlayer.Builder(context)
        .setAudioAttributes(
            AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_SPEECH).build(),
            /* handleAudioFocus= */ true,
        )
        .setHandleAudioBecomingNoisy(true)
        .setWakeMode(C.WAKE_MODE_LOCAL)
        .build()

    private val mutableState = MutableStateFlow<NarratorState>(NarratorState.Idle)
    override val state: StateFlow<NarratorState> = mutableState

    private val playingPart = MutableStateFlow(0)
    override val part: StateFlow<Int> = playingPart

    override fun progress(): Float {
        val whole = player.duration
        return if (whole > 0) (player.currentPosition.toFloat() / whole).coerceIn(0f, 1f) else 0f
    }
    private var story: Story? = null
    private var work: Job? = null
    private var pictureWork: Job? = null
    private var pictureBytes: ByteArray? = null
    private var allPartsReady = false
    private var storyCounter = 0

    init {
        player.addListener(object : Player.Listener {
            override fun onEvents(player: Player, events: Player.Events) = update()

            override fun onPlayerError(error: PlaybackException) {
                Log.w(TAG, "The player failed", error)
                fail(VoiceResult.Failed)
            }
        })
    }

    override fun play(story: Story) {
        end()
        this.story = story
        allPartsReady = false
        playingPart.value = 0
        mutableState.value = NarratorState.Preparing(story)
        player.playWhenReady = true
        val storyFolder = File(folder, "story-${storyCounter++}")
        work = scope.launch {
            withContext(Dispatchers.IO) {
                folder.deleteRecursively()
                storyFolder.mkdirs()
            }
            speakAll(story, storyFolder)
        }
        pictureWork = scope.launch {
            pictureBytes = picture(story.article) ?: return@launch
            // The same sound with other details, so the player goes on without a break.
            for (index in 0 until player.mediaItemCount) {
                val item = player.getMediaItemAt(index)
                player.replaceMediaItem(index, item.buildUpon().setMediaMetadata(details(story)).build())
            }
        }
    }

    private fun details(story: Story) = MediaMetadata.Builder()
        .setTitle(story.article.title)
        .setArtist("WikAiWalk")
        .setArtworkData(pictureBytes, MediaMetadata.PICTURE_TYPE_ILLUSTRATION)
        .build()

    private suspend fun speakAll(story: Story, storyFolder: File) {
        var spoken = 0
        var result = VoiceResult.Failed
        var chosen = chosenVoice(story.language)
        // After a failure, what is there is still played to its end.
        story.parts.takeWhile { part ->
            // Two parts ahead are enough, and the user may stop at any time.
            playingPart.first { spoken <= it + 2 }
            val file = File(storyFolder, "$spoken.wav")
            result = voice.speakToFile(part, story.language, file, chosen)
            if (result != VoiceResult.Done && chosen != null) {
                Log.w(TAG, "The chosen voice doesn't work: $result")
                // For the rest of the story too, so that the listener doesn't wait at every part.
                chosen = null
                result = voice.speakToFile(part, story.language, file)
            }
            if (result == VoiceResult.Done) append(story, spoken++, file) else Log.w(TAG, "Part $spoken can't be spoken: $result")
            result == VoiceResult.Done
        }.collect()
        allPartsReady = true
        if (spoken == 0) fail(result) else update()
    }

    private fun append(story: Story, index: Int, file: File) {
        player.addMediaItem(
            MediaItem.Builder().setMediaId("$index").setUri(file.toUri()).setMediaMetadata(details(story)).build(),
        )
        if (player.playbackState == Player.STATE_IDLE) player.prepare()
        goOnAfterGap()
    }

    /**
     * When the voice is slower than the player, the player stops after the last part it has. It can also
     * stop just while a new part is added, so this is checked at both moments.
     */
    private fun goOnAfterGap(): Boolean {
        if (player.playbackState != Player.STATE_ENDED || !player.hasNextMediaItem()) return false
        player.seekToNextMediaItem()
        return true
    }

    override fun pause() = player.pause()

    override fun resume() = player.play()

    override fun repeat() {
        if (story == null || player.mediaItemCount == 0) return
        player.seekTo(0, 0)
        player.play()
    }

    override fun stop() {
        end()
        mutableState.value = NarratorState.Idle
    }

    override fun setSound(sound: VoiceSound) {
        player.playbackParameters = PlaybackParameters(sound.speed, sound.pitchFactor)
    }

    private fun fail(reason: VoiceResult) {
        val failed = story ?: return
        end()
        mutableState.value = NarratorState.Failed(failed, reason)
    }

    /** Silences everything. The story goes first, so that the player's last events change nothing. */
    private fun end() {
        story = null
        work?.cancel()
        work = null
        pictureWork?.cancel()
        pictureBytes = null
        player.stop()
        player.clearMediaItems()
    }

    private fun update() {
        val story = story ?: return
        if (goOnAfterGap()) return // The player reports again by itself.
        playingPart.value = player.currentMediaItemIndex
        val isInterrupted = player.playbackSuppressionReason != Player.PLAYBACK_SUPPRESSION_REASON_NONE
        mutableState.value = when {
            player.playbackState == Player.STATE_ENDED && allPartsReady -> {
                NarratorState.Finished(story)
            }
            !player.playWhenReady || isInterrupted -> NarratorState.Paused(story)
            player.isPlaying -> NarratorState.Speaking(story)
            mutableState.value is NarratorState.Speaking -> return // A short gap between two parts.
            else -> NarratorState.Preparing(story)
        }
    }

    private companion object {
        const val TAG = "PlayerNarrator"
    }
}
