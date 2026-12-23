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
import app.wikaiwalk.core.tour.Tour
import app.wikaiwalk.core.voice.StoryState
import app.wikaiwalk.core.voice.StoryTeller
import app.wikaiwalk.voice.StoryPlayer
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/**
 * Keeps the app alive while it isn't visible, with the position and the right to play sound.
 * Android 17 only grants that to a service that was started while the app was visible, so it
 * stays until the tour has ended, or the story if there is no tour.
 */
class TourService : LifecycleService() {
    private lateinit var tour: Tour
    private lateinit var teller: StoryTeller
    private lateinit var session: MediaSession
    private var following = false

    override fun onCreate() {
        super.onCreate()
        val app = application as WikAiWalkApplication
        tour = app.tour
        teller = app.storyTeller
        val player = StoryPlayer(
            app.narrator.player,
            onPlay = tour::resume,
            onPause = tour::pause,
            onNext = tour::next,
            onRepeat = tour::repeat,
            onStop = tour::stop,
        )
        session = MediaSession.Builder(this, player).setSessionActivity(openApp()).build()
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL, getString(R.string.tour_channel), NotificationManager.IMPORTANCE_LOW),
        )
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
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
            lifecycleScope.launch { combine(tour.state, teller.state) { _, _ -> }.collect { follow() } }
        }
        return START_NOT_STICKY
    }

    private fun follow() {
        if (isNeeded()) show() else stopSelf()
    }

    private fun isNeeded(): Boolean = tour.state.value.isRunning || when (teller.state.value) {
        StoryState.Idle, is StoryState.Finished, is StoryState.Failed -> false
        else -> true
    }

    /** Shows the notification, or a newer one in its place. */
    private fun show() {
        val forTour = if (tour.state.value.isRunning) ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION else 0
        startForeground(NOTIFICATION, notification(), forTour or ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
    }

    override fun onDestroy() {
        // Without this service nothing may go on in the background.
        if (isNeeded()) tour.stop()
        session.release()
        super.onDestroy()
    }

    @OptIn(UnstableApi::class)
    private fun notification(): Notification {
        val article = (teller.state.value as? StoryState.About)?.article
        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setContentTitle(article?.title ?: getString(R.string.tour_title))
            .setContentIntent(openApp())
            .setStyle(MediaStyleNotificationHelper.MediaStyle(session))
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setOngoing(true)
            .build()
    }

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
