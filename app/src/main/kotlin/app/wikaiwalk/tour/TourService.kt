package app.wikaiwalk.tour

import android.app.ForegroundServiceStartNotAllowedException
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.util.Log
import androidx.annotation.OptIn
import androidx.core.app.NotificationCompat
import androidx.lifecycle.LifecycleService
import androidx.lifecycle.lifecycleScope
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaStyleNotificationHelper
import app.wikaiwalk.MainActivity
import app.wikaiwalk.R
import app.wikaiwalk.WikAiWalkApplication
import app.wikaiwalk.core.voice.StoryState
import app.wikaiwalk.core.voice.StoryTeller
import app.wikaiwalk.voice.StoryPlayer
import kotlinx.coroutines.launch

/**
 * Keeps the app alive and allowed to play sound while it isn't visible. Android 17 only grants
 * that to a service that was started while the app was visible, so it stays until the story is over.
 */
class TourService : LifecycleService() {
    private lateinit var teller: StoryTeller
    private lateinit var session: MediaSession
    private var following = false

    override fun onCreate() {
        super.onCreate()
        val app = application as WikAiWalkApplication
        teller = app.storyTeller
        val player = StoryPlayer(app.narrator.player, onNext = teller::stop, onRepeat = teller::repeat, onStop = teller::stop)
        session = MediaSession.Builder(this, player).setSessionActivity(openApp()).build()
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL, getString(R.string.tour_channel), NotificationManager.IMPORTANCE_LOW),
        )
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        try {
            show(teller.state.value)
        } catch (e: ForegroundServiceStartNotAllowedException) {
            Log.w(TAG, "Android doesn't allow the service now", e)
            stopSelf()
            return START_NOT_STICKY
        }
        if (!following) {
            following = true
            lifecycleScope.launch { teller.state.collect(::follow) }
        }
        return START_NOT_STICKY
    }

    private fun follow(state: StoryState) {
        when (state) {
            StoryState.Idle, is StoryState.Finished, is StoryState.Failed -> stopSelf()
            else -> show(state)
        }
    }

    /** Shows the notification, or a newer one in its place. */
    private fun show(state: StoryState) =
        startForeground(NOTIFICATION, notification(state), ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)

    override fun onDestroy() {
        // Without this service nothing may go on in the background.
        val state = teller.state.value
        if (state !is StoryState.Finished && state !is StoryState.Failed) teller.stop()
        session.release()
        super.onDestroy()
    }

    @OptIn(UnstableApi::class)
    private fun notification(state: StoryState): Notification =
        NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setContentTitle((state as? StoryState.About)?.article?.title ?: getString(R.string.app_name))
            .setContentIntent(openApp())
            .setStyle(MediaStyleNotificationHelper.MediaStyle(session))
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setOngoing(true)
            .build()

    private fun openApp(): PendingIntent = PendingIntent.getActivity(
        this,
        0,
        Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    companion object {
        private const val TAG = "TourService"
        private const val CHANNEL = "tour"
        private const val NOTIFICATION = 1

        /** Call it only from a tap, while the app is visible. */
        fun start(context: Context) {
            context.startForegroundService(Intent(context, TourService::class.java))
        }
    }
}
