package app.wikaiwalk.walk

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.lifecycle.LifecycleService
import androidx.lifecycle.lifecycleScope
import app.wikaiwalk.R
import app.wikaiwalk.WikAiWalkApplication
import app.wikaiwalk.core.places.Walk
import app.wikaiwalk.core.walk.NearSights
import app.wikaiwalk.core.walk.TourPhase
import app.wikaiwalk.core.walk.Vibration
import app.wikaiwalk.core.walk.WalkWatch
import app.wikaiwalk.core.wiki.Article
import app.wikaiwalk.ui.openApp
import app.wikaiwalk.ui.showWithPosition
import app.wikaiwalk.ui.startWhileVisible
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * Vibrates when a sight is near, also with the screen off. It asks only Wikipedia, and it never speaks.
 * It ends with the button in its notification, with the setting, when the app is swiped away, or when
 * nobody walks, see [WalkWatch]. While a tour has a pause, it rests too.
 */
class WalkService : LifecycleService() {
    private lateinit var app: WikAiWalkApplication
    private lateinit var watch: WalkWatch
    private val isRiding = MutableStateFlow(false)
    private var isWatching = false

    override fun onCreate() {
        super.onCreate()
        app = application as WikAiWalkApplication
        watch = WalkWatch(app.clock)
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL, getString(R.string.walk_channel), NotificationManager.IMPORTANCE_LOW),
        )
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        watch.onUsed()
        if (!isWatching && showWithPosition(NOTIFICATION, notification(null))) {
            isWatching = true
            watch()
        }
        return START_NOT_STICKY
    }

    /** Not as a new start of the service, which Android can refuse while the app isn't visible. */
    private fun showNear(sight: String?) = getSystemService(NotificationManager::class.java).notify(NOTIFICATION, notification(sight))

    private val isTourPaused get() = app.tour.state.value.phase == TourPhase.Paused

    @OptIn(ExperimentalCoroutinesApi::class)
    private fun watch() {
        lifecycleScope.launch {
            /** What the notification names, until the user has left it. */
            var near: Article? = null
            combine(isRiding, app.tour.state.map { it.phase == TourPhase.Paused }, ::Pair).distinctUntilChanged().flatMapLatest { (isRiding, isPaused) ->
                when {
                    isPaused -> emptyFlow()
                    // Nothing is searched along a motorway.
                    isRiding -> app.surroundings.positions.map { Walk(it, emptyList()) }
                    else -> app.surroundings.walk
                }
            }.collect { walk ->
                watch.onPosition(walk.position)
                isRiding.value = watch.isRiding
                if (near?.distanceFrom(walk.position.latitude, walk.position.longitude)?.let { it > LEFT_METERS } == true) {
                    near = null
                    showNear(null)
                }
                val sight = app.nearSights.at(walk.position, walk.articles) ?: return@collect
                near = sight
                app.vibrator.vibrate(app.settings.user.value.global.vibration)
                showNear(sight.title)
            }
        }
        lifecycleScope.launch {
            // A tour and a way that is drawn need the position more often.
            combine(isRiding, app.tour.state, app.way.state) { isRiding, tour, way -> isRiding && !tour.isOn && !way.isOn }.collect { app.isRiding.value = it }
        }
        lifecycleScope.launch {
            app.settings.user.collect { if (it.global.vibration == Vibration.Off) stopSelf() }
        }
        lifecycleScope.launch {
            while (true) {
                delay(LOOK_MILLIS)
                if (app.notice.isAppVisible || isTourPaused) watch.onUsed() else if (watch.isOver) stopSelf()
            }
        }
    }

    override fun onDestroy() {
        app.isRiding.value = false
        super.onDestroy()
    }

    private fun notification(sight: String?): Notification = NotificationCompat.Builder(this, CHANNEL)
        .setSmallIcon(R.drawable.ic_back_to_me)
        .setContentTitle(if (sight == null) getString(R.string.walk_title) else getString(R.string.walk_near, sight))
        .setContentText(getString(if (sight == null) R.string.walk_text else R.string.walk_near_text))
        .setContentIntent(openApp())
        .addAction(
            android.R.drawable.ic_menu_close_clear_cancel,
            getString(R.string.walk_stop),
            PendingIntent.getService(this, 0, Intent(this, WalkService::class.java).setAction(ACTION_STOP), PendingIntent.FLAG_IMMUTABLE),
        )
        .setOngoing(true)
        .setOnlyAlertOnce(true)
        .build()

    companion object {
        private const val CHANNEL = "walk"
        private const val NOTIFICATION = 3
        private const val LOOK_MILLIS = 60_000L
        private const val LEFT_METERS = 2 * NearSights.NEAR_METERS
        private const val ACTION_STOP = "app.wikaiwalk.STOP_WALK"

        /** Call it only while the app is visible. Later, Android gives a new service no position. */
        fun start(context: Context) = context.startWhileVisible<WalkService>()
    }
}
