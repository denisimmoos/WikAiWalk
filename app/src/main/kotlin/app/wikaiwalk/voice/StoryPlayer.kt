package app.wikaiwalk.voice

import androidx.annotation.OptIn
import androidx.media3.common.ForwardingSimpleBasePlayer
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture

/** What the lock screen shows between two stories of a tour. */
data class Interlude(val title: String, val text: String, val isPaused: Boolean)

/**
 * What headphones, lock screen and notification see. To them a story is one piece, although it
 * is played from several files: "next" leaves the story, "previous" starts it again. Between two
 * stories the [interlude] stands in, so that the buttons keep working for the whole tour.
 */
@OptIn(UnstableApi::class)
class StoryPlayer(
    player: Player,
    private val interlude: () -> Interlude?,
    private val onPlay: () -> Unit,
    private val onPause: () -> Unit,
    private val onNext: () -> Unit,
    private val onRepeat: () -> Unit,
    private val onStop: () -> Unit,
) : ForwardingSimpleBasePlayer(player) {

    /** Call it when the [interlude] has changed. */
    fun refresh() = invalidateState()

    override fun getState(): State {
        val state = super.getState()
        val commands = state.availableCommands.buildUpon()
            .addAll(
                Player.COMMAND_PLAY_PAUSE,
                Player.COMMAND_SEEK_TO_NEXT,
                Player.COMMAND_SEEK_TO_PREVIOUS,
                Player.COMMAND_STOP,
            )
            .removeAll(
                Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM,
                Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM,
                Player.COMMAND_SEEK_TO_MEDIA_ITEM,
                Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM,
                Player.COMMAND_SEEK_BACK,
                Player.COMMAND_SEEK_FORWARD,
            )
            .build()
        val changed = state.buildUpon().setAvailableCommands(commands)
        interlude()?.let { interlude ->
            val metadata = MediaMetadata.Builder().setTitle(interlude.title).setArtist(interlude.text).build()
            val item = MediaItem.Builder().setMediaId("interlude").setMediaMetadata(metadata).build()
            changed
                .setPlaylist(listOf(MediaItemData.Builder("interlude").setMediaItem(item).setMediaMetadata(metadata).build()))
                .setCurrentMediaItemIndex(0)
                .setContentPositionMs(0)
                .setPlaybackSuppressionReason(Player.PLAYBACK_SUPPRESSION_REASON_NONE)
                .setIsLoading(false)
                .setPlayerError(null)
                .setPlaybackState(Player.STATE_READY)
                .setPlayWhenReady(!interlude.isPaused, Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST)
        }
        return changed.build()
    }

    override fun handleSetPlayWhenReady(playWhenReady: Boolean): ListenableFuture<*> {
        if (playWhenReady) onPlay() else onPause()
        return Futures.immediateVoidFuture()
    }

    override fun handleSeek(mediaItemIndex: Int, positionMs: Long, seekCommand: Int): ListenableFuture<*> {
        if (seekCommand == Player.COMMAND_SEEK_TO_NEXT) onNext()
        if (seekCommand == Player.COMMAND_SEEK_TO_PREVIOUS) onRepeat()
        return Futures.immediateVoidFuture()
    }

    override fun handleStop(): ListenableFuture<*> {
        onStop()
        return Futures.immediateVoidFuture()
    }
}
