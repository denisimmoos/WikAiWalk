package app.wikaiwalk.tour

import android.app.ForegroundServiceStartNotAllowedException
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Bundle
import android.os.PowerManager
import android.util.Log
import androidx.annotation.OptIn
import androidx.core.app.NotificationCompat
import androidx.lifecycle.LifecycleService
import androidx.lifecycle.lifecycleScope
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.CommandButton
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaStyleNotificationHelper
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import app.wikaiwalk.MainActivity
import app.wikaiwalk.R
import app.wikaiwalk.WikAiWalkApplication
import app.wikaiwalk.core.tour.Tour
import app.wikaiwalk.core.voice.StoryState
import app.wikaiwalk.core.voice.StoryTeller
import app.wikaiwalk.voice.Interlude
import app.wikaiwalk.voice.StoryPlayer
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/**
 * Keeps the app alive while it isn't visible, with the position and the right to play sound.
 * Android 17 only grants that to a service that was started while the app was visible, so it
 * stays until the tour has ended, or the story if there is no tour.
 */
@OptIn(UnstableApi::class)
class TourService : LifecycleService() {
    private lateinit var tour: Tour
    private lateinit var teller: StoryTeller
    private lateinit var player: StoryPlayer
    private lateinit var session: MediaSession
    private lateinit var wakeLock: PowerManager.WakeLock
    private var following = false

    override fun onCreate() {
        super.onCreate()
        val app = application as WikAiWalkApplication
        tour = app.tour
        teller = app.storyTeller
        player = StoryPlayer(
            app.narrator.player,
            interlude = ::interlude,
            onPlay = tour::resume,
            onPause = tour::pause,
            onNext = tour::next,
            onRepeat = tour::repeat,
            onStop = tour::stop,
        )
        val stop = CommandButton.Builder(CommandButton.ICON_STOP)
            .setDisplayName(getString(R.string.tour_stop))
            .setSessionCommand(STOP_COMMAND)
            .build()
        session = MediaSession.Builder(this, player)
            .setSessionActivity(openApp())
            .setCallback(SessionCallback())
            .setMediaButtonPreferences(listOf(stop))
            .build()
        wakeLock = getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "WikAiWalk:preparing")
            .apply { setReferenceCounted(false) }
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL, getString(R.string.tour_channel), NotificationManager.IMPORTANCE_LOW),
        )
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        when (intent?.action) {
            ACTION_PAUSE -> tour.pause()
            ACTION_RESUME -> tour.resume()
            ACTION_NEXT -> tour.next()
            ACTION_STOP -> tour.stop()
        }
        try {
            show()
        } catch (e: ForegroundServiceStartNotAllowedException) {
            Log.w(TAG, "Android doesn't allow the service now", e)
            stopSelf()
            return START_NOT_STICKY
        } catch (e: SecurityException) {
            Log.w(TAG, "The permission for the location is gone", e)
            stopSelf()
            return START_NOT_STICKY
        }
        if (!following) {
            following = true
            lifecycleScope.launch { combine(tour.state, teller.state) { _, _ -> Shown(isNeeded(), content()) }.collect(::follow) }
        }
        return START_NOT_STICKY
    }

    private fun follow(shown: Shown) {
        // The player keeps the phone awake while it plays. Before that, somebody else has to.
        if (teller.state.value is StoryState.Preparing) wakeLock.acquire(PREPARING_MILLIS) else releaseWakeLock()
        player.refresh()
        if (shown.isNeeded) show() else stopSelf()
    }

    private fun isNeeded(): Boolean = tour.state.value.isRunning || isStoryActive()

    private fun isStoryActive(): Boolean = when (teller.state.value) {
        StoryState.Idle, is StoryState.Finished, is StoryState.Failed -> false
        else -> true
    }

    private fun interlude(): Interlude? {
        val state = tour.state.value
        val isStoryAudible = teller.state.value is StoryState.Speaking || teller.state.value is StoryState.Paused
        if (!state.isRunning || isStoryAudible) return null
        return Interlude(
            getString(R.string.tour_title),
            getString(if (state.isPaused) R.string.tour_paused else R.string.tour_walking),
            state.isPaused,
        )
    }

    /** Shows the notification, or a newer one in its place. */
    private fun show() {
        val forTour = if (tour.state.value.isRunning) ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION else 0
        startForeground(NOTIFICATION, notification(content()), forTour or ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
    }

    override fun onDestroy() {
        // Without this service nothing may go on in the background.
        if (isNeeded()) tour.stop()
        releaseWakeLock()
        session.release()
        super.onDestroy()
    }

    private fun releaseWakeLock() {
        if (wakeLock.isHeld) wakeLock.release()
    }

    private data class Shown(val isNeeded: Boolean, val content: Content)

    private data class Content(val title: String, val text: String?, val isPaused: Boolean)

    private fun content(): Content {
        val interlude = interlude()
        if (interlude != null) return Content(interlude.title, interlude.text, interlude.isPaused)
        val story = teller.state.value
        return Content((story as? StoryState.About)?.article?.title ?: getString(R.string.app_name), null, story is StoryState.Paused)
    }

    /** Android 12 shows these buttons. Newer versions take theirs from the media session. */
    private fun notification(content: Content): Notification =
        NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setContentTitle(content.title)
            .setContentText(content.text)
            .setContentIntent(openApp())
            .addAction(
                if (content.isPaused) {
                    action(android.R.drawable.ic_media_play, R.string.story_resume, ACTION_RESUME)
                } else {
                    action(android.R.drawable.ic_media_pause, R.string.story_pause, ACTION_PAUSE)
                },
            )
            .addAction(action(android.R.drawable.ic_media_next, R.string.story_next, ACTION_NEXT))
            .addAction(action(android.R.drawable.ic_menu_close_clear_cancel, R.string.tour_stop, ACTION_STOP))
            .setStyle(MediaStyleNotificationHelper.MediaStyle(session).setShowActionsInCompactView(0, 1, 2))
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .build()

    private fun action(icon: Int, label: Int, action: String) = NotificationCompat.Action(
        icon,
        getString(label),
        PendingIntent.getService(this, 0, Intent(this, TourService::class.java).setAction(action), PendingIntent.FLAG_IMMUTABLE),
    )

    private fun openApp(): PendingIntent = PendingIntent.getActivity(
        this,
        0,
        Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private inner class SessionCallback : MediaSession.Callback {
        override fun onConnect(session: MediaSession, controller: MediaSession.ControllerInfo): MediaSession.ConnectionResult =
            MediaSession.ConnectionResult.AcceptedResultBuilder(session, controller)
                .setAvailableSessionCommands(
                    MediaSession.ConnectionResult.DEFAULT_SESSION_COMMANDS.buildUpon().add(STOP_COMMAND).build(),
                )
                .build()

        override fun onCustomCommand(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
            customCommand: SessionCommand,
            args: Bundle,
        ): ListenableFuture<SessionResult> {
            if (customCommand == STOP_COMMAND) tour.stop()
            return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
        }
    }

    companion object {
        private const val TAG = "TourService"
        private const val CHANNEL = "tour"
        private const val NOTIFICATION = 1
        private const val PREPARING_MILLIS = 60_000L
        private const val ACTION_PAUSE = "app.wikaiwalk.PAUSE"
        private const val ACTION_RESUME = "app.wikaiwalk.RESUME"
        private const val ACTION_NEXT = "app.wikaiwalk.NEXT"
        private const val ACTION_STOP = "app.wikaiwalk.STOP"
        private val STOP_COMMAND = SessionCommand(ACTION_STOP, Bundle.EMPTY)

        /** Call it only from a tap, while the app is visible. */
        fun start(context: Context) {
            context.startForegroundService(Intent(context, TourService::class.java))
        }
    }
}
