package app.wikaiwalk.walk

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.lifecycle.LifecycleService
import androidx.lifecycle.lifecycleScope
import app.wikaiwalk.MainActivity
import app.wikaiwalk.R
import app.wikaiwalk.WikAiWalkApplication
import app.wikaiwalk.core.walk.Tour
import app.wikaiwalk.core.walk.WayState
import app.wikaiwalk.ui.walkedText
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.launch

/** Lets the way of a normal walk be drawn with the screen off too. An automatic tour has its own service. */
class WayService : LifecycleService() {
    private val app get() = application as WikAiWalkApplication
    private val manager get() = getSystemService(NotificationManager::class.java)
    private var isWatching = false

    override fun onCreate() {
        super.onCreate()
        manager.createNotificationChannel(NotificationChannel(CHANNEL, getString(R.string.way_channel), NotificationManager.IMPORTANCE_LOW))
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        if (intent?.action == ACTION_STOP) app.way.halt()
        val state = app.way.state.value
        if (!state.isByHand) {
            end(state)
            return START_NOT_STICKY
        }
        if (!isWatching && show(state)) {
            isWatching = true
            lifecycleScope.launch {
                // Not for every step. The steps come along with the next 100 m.
                app.way.state.distinctUntilChangedBy { Triple(it.isByHand, it.isAsking, it.tour?.meters?.let { meters -> resources.walkedText(meters, app.distances) }) }.collect {
                    if (it.isByHand) manager.notify(NOTIFICATION, notification(it)) else end(it)
                }
            }
        }
        return START_NOT_STICKY
    }

    private fun end(state: WayState) {
        stopForeground(STOP_FOREGROUND_REMOVE)
        // The user may have put the phone away, and the way waits for an answer.
        if (state.isAsking && !app.notice.isAppVisible) manager.notify(QUESTION, question())
        stopSelf()
    }

    private fun show(state: WayState): Boolean = try {
        startForeground(NOTIFICATION, notification(state), ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION)
        true
    } catch (e: SecurityException) {
        fail(e)
    } catch (e: IllegalStateException) {
        fail(e)
    }

    private fun fail(e: Exception): Boolean {
        Log.w(TAG, "Android doesn't allow the service now", e)
        // As long as the app is visible, the way is drawn anyway.
        stopSelf()
        return false
    }

    private fun text(tour: Tour) = listOfNotNull(
        resources.walkedText(tour.meters, app.distances),
        tour.steps?.let { resources.getQuantityString(R.plurals.steps, it, it) },
    ).joinToString(", ")

    private fun notification(state: WayState): Notification = builder()
        .setContentTitle(getString(R.string.way_title))
        .setContentText(state.tour?.let { getString(R.string.way_so_far, text(it)) })
        .addAction(R.drawable.ic_place, getString(R.string.way_open), openApp())
        .addAction(
            R.drawable.ic_close,
            getString(R.string.story_stop),
            PendingIntent.getService(this, 0, Intent(this, WayService::class.java).setAction(ACTION_STOP), PendingIntent.FLAG_IMMUTABLE),
        )
        .setOngoing(true)
        .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
        .setGroup("way")
        .build()

    private fun question(): Notification = builder()
        .setContentTitle(getString(R.string.way_keep))
        .setContentText(getString(R.string.way_waits))
        .setAutoCancel(true)
        .build()

    private fun builder() = NotificationCompat.Builder(this, CHANNEL)
        .setSmallIcon(R.drawable.ic_feet)
        .setContentIntent(openApp())
        .setOnlyAlertOnce(true)

    private fun openApp(): PendingIntent = PendingIntent.getActivity(
        this,
        0,
        Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    companion object {
        private const val TAG = "WayService"
        private const val CHANNEL = "way"
        private const val NOTIFICATION = 8
        private const val QUESTION = 9
        private const val ACTION_STOP = "app.wikaiwalk.STOP_WAY"

        /** Call it only while the app is visible. Later, Android gives a new service no position. */
        fun start(context: Context) {
            try {
                context.startService(Intent(context, WayService::class.java))
            } catch (e: IllegalStateException) {
                Log.w(TAG, "The app is no longer visible", e)
            }
        }

        /** The app asks now. */
        fun hideQuestion(context: Context) = context.getSystemService(NotificationManager::class.java).cancel(QUESTION)
    }
}
