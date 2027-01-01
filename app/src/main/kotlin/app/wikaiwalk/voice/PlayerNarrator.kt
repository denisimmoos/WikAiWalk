package app.wikaiwalk.voice

import android.content.Context
import android.util.Log
import androidx.annotation.OptIn
import androidx.core.net.toUri
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.util.StuckPlayerException
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import app.wikaiwalk.core.voice.Narrator
import app.wikaiwalk.core.voice.NarratorState
import app.wikaiwalk.core.voice.SentenceStart
import app.wikaiwalk.core.voice.Story
import app.wikaiwalk.core.voice.StuckSpot
import app.wikaiwalk.core.voice.Voice
import app.wikaiwalk.core.voice.VoiceResult
import app.wikaiwalk.core.voice.VoiceSound
import app.wikaiwalk.core.voice.sentenceStart
import app.wikaiwalk.core.wiki.Article
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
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
    /** As the user calls the place, for the notification and the lock screen. */
    private val nameOf: (Article) -> String = { it.title },
    /** For the same. The voice doesn't wait for it. */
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
    private var reading: Job? = null
    private var work: Job? = null
    private var voiceCheck: Job? = null

    /** The parts that have come so far. They stay, because another voice may have to speak them again. */
    private var texts = MutableStateFlow(Texts())

    /** The part that the first sound file in the player belongs to. */
    private var firstPart = 0

    /** What [chosenVoice] has said for the files in the player, null before it was asked. */
    private var askedVoice: Asked? = null

    /** The files in the player have an old voice, and must be spoken again before they are heard. */
    private var isVoiceOld = false
    private var pictureWork: Job? = null
    private var pictureBytes: ByteArray? = null
    private var allPartsReady = false

    /** Why the voice has stopped before the last part. The listener hears the good ones first. */
    private var endedBy: VoiceResult? = null

    private var stuck = StuckSpot()

    /** Where [backToSentence] came from. */
    private var cut: Pair<MediaItem, Long>? = null

    /** Ended by [finish], before its last word. */
    private var isOver = false
    private var storyCounter = 0
    private val cleaning = Mutex()

    init {
        player.addListener(object : Player.Listener {
            override fun onEvents(player: Player, events: Player.Events) = update()

            override fun onPlayerError(error: PlaybackException) {
                Log.w(TAG, "The player failed", error)
                if (!goOnWhenStuck(error)) fail(VoiceResult.Failed)
            }
        })
    }

    override fun play(story: Story, from: Int) {
        end()
        this.story = story
        val texts = MutableStateFlow(Texts())
        this.texts = texts
        reading = scope.launch {
            story.parts.collect { part -> texts.update { it.copy(parts = it.parts + part) } }
            texts.update { it.copy(isComplete = true) }
        }
        speakFrom(story, from)
        pictureWork = scope.launch {
            pictureBytes = picture(story.article) ?: return@launch
            // The same sound with other details, so the player goes on without a break.
            for (index in 0 until player.mediaItemCount) {
                val item = player.getMediaItemAt(index)
                player.replaceMediaItem(index, item.buildUpon().setMediaMetadata(details(story)).build())
            }
        }
    }

    /** Replaces everything in the player, and plays. */
    private fun speakFrom(story: Story, first: Int) {
        work?.cancel()
        player.stop()
        player.clearMediaItems()
        player.playWhenReady = true
        firstPart = first
        askedVoice = null
        isVoiceOld = false
        allPartsReady = false
        endedBy = null
        stuck = StuckSpot()
        isOver = false
        playingPart.value = first
        mutableState.value = NarratorState.Preparing(story)
        val storyFolder = File(folder, "story-${storyCounter++}")
        work = scope.launch {
            // A clean-up that has begun can't be stopped. If it were late, it would delete the files of this story too.
            cleaning.withLock {
                withContext(Dispatchers.IO) {
                    folder.deleteRecursively()
                    storyFolder.mkdirs()
                }
            }
            speakAll(story, first, storyFolder)
        }
    }

    /**
     * Call it when [chosenVoice] may have a new answer. A story that is heard goes on with the new voice
     * from the start of the current part. One that is paused or finished waits for the user.
     */
    fun onVoiceChanged() {
        val story = story ?: return
        voiceCheck?.cancel()
        voiceCheck = scope.launch {
            isVoiceOld = askedVoice != Asked(chosenVoice(story.language))
            if (isVoiceOld && player.playWhenReady && mutableState.value !is NarratorState.Finished) {
                speakFrom(story, playingPart.value)
            }
        }
    }

    private fun details(story: Story) = MediaMetadata.Builder()
        .setTitle(nameOf(story.article))
        .setArtist("WikAiWalk")
        .setArtworkData(pictureBytes, MediaMetadata.PICTURE_TYPE_ILLUSTRATION)
        .build()

    private suspend fun speakAll(story: Story, first: Int, storyFolder: File) {
        var next = first
        var result = VoiceResult.Failed
        var chosen = chosenVoice(story.language)
        askedVoice = Asked(chosen)
        while (true) {
            val part = texts.first { it.isComplete || next < it.parts.size }.parts.getOrNull(next) ?: break
            // Two parts ahead are enough, and the user may stop at any time.
            playingPart.first { next <= it + 2 }
            val file = File(storyFolder, "$next.wav")
            result = voice.speakToFile(part, story.language, file, chosen)
            if (result != VoiceResult.Done && chosen != null) {
                Log.w(TAG, "The chosen voice doesn't work: $result")
                // For the rest of the story too, so that the listener doesn't wait at every part.
                chosen = null
                result = voice.speakToFile(part, story.language, file)
            }
            if (result != VoiceResult.Done) {
                // What is there is still played to its end.
                Log.w(TAG, "Part $next can't be spoken: $result")
                endedBy = result
                break
            }
            append(story, next++, file)
        }
        allPartsReady = true
        if (next == first) fail(result) else update()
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

    @OptIn(UnstableApi::class)
    private fun goOnWhenStuck(error: PlaybackException): Boolean {
        if (story == null || error.cause !is StuckPlayerException || !stuck.mayGoOn(playingPart.value, player.currentPosition)) return false
        player.prepare()
        return true
    }

    override fun pause() = player.pause()

    override val isHeldByPhone: Boolean
        get() = state.value is NarratorState.Paused && player.playWhenReady && player.playbackSuppressionReason != Player.PLAYBACK_SUPPRESSION_REASON_NONE

    override suspend fun backToSentence(): Int {
        val part = playingPart.value
        val item = player.currentMediaItem
        val at = player.currentPosition
        val text = texts.value.parts.getOrNull(part)
        // A new voice speaks the whole part again.
        if (item == null || text == null || isVoiceOld) return 0
        cut = item to at
        val start = withContext(Dispatchers.IO) {
            item.localConfiguration?.uri?.path?.let { soundOf(File(it)) }?.let { sentenceStart(text, it, at) }
        } ?: SentenceStart(0, 0)
        // Meanwhile the user may have gone on, or chosen another story.
        if (!player.playWhenReady && player.currentMediaItem?.localConfiguration == item.localConfiguration) player.seekTo(start.millis)
        return start.sentence
    }

    override fun backToCut() {
        val (item, at) = cut ?: return
        // With a new voice, the whole part comes again.
        if (!isVoiceOld && player.currentMediaItem?.localConfiguration == item.localConfiguration) player.seekTo(at)
    }

    override fun finish() {
        val story = story ?: return
        isOver = true
        player.pause()
        mutableState.value = NarratorState.Finished(story)
    }

    override fun resume() {
        isOver = false
        val story = story
        if (story != null && isVoiceOld && state.value !is NarratorState.Finished) speakFrom(story, playingPart.value) else player.play()
    }

    override fun repeat() {
        val story = story ?: return
        isOver = false
        if (isVoiceOld || firstPart > 0) {
            speakFrom(story, 0)
        } else if (player.mediaItemCount > 0) {
            player.seekTo(0, 0)
            player.play()
        }
    }

    override fun stop() {
        end()
        mutableState.value = NarratorState.Idle
    }

    override fun spoken(parts: List<String>, language: String): List<File>? {
        if (story?.language != language || firstPart > 0 || isVoiceOld || player.mediaItemCount < parts.size || texts.value.parts.take(parts.size) != parts) return null
        return parts.indices.map { player.getMediaItemAt(it).localConfiguration?.uri?.path?.let(::File) ?: return null }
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
        cut = null
        endedBy = null
        reading?.cancel()
        voiceCheck?.cancel()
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
        playingPart.value = firstPart + player.currentMediaItemIndex
        if (!isOver && player.playbackState == Player.STATE_ENDED && allPartsReady) endedBy?.let { return fail(it) }
        val isInterrupted = player.playbackSuppressionReason != Player.PLAYBACK_SUPPRESSION_REASON_NONE
        mutableState.value = when {
            isOver || player.playbackState == Player.STATE_ENDED && allPartsReady -> {
                NarratorState.Finished(story)
            }
            !player.playWhenReady || isInterrupted -> NarratorState.Paused(story)
            player.isPlaying -> NarratorState.Speaking(story)
            mutableState.value is NarratorState.Speaking -> return // A short gap between two parts.
            else -> NarratorState.Preparing(story)
        }
    }

    private data class Texts(val parts: List<String> = emptyList(), val isComplete: Boolean = false)

    private data class Asked(val voice: String?)

    private companion object {
        const val TAG = "PlayerNarrator"
    }
}
