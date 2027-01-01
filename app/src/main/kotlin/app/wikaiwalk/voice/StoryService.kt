package app.wikaiwalk.voice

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
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.CommandButton
import androidx.media3.session.MediaController
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaStyleNotificationHelper
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import app.wikaiwalk.MainActivity
import app.wikaiwalk.R
import app.wikaiwalk.WikAiWalkApplication
import app.wikaiwalk.core.voice.AnswerPhase
import app.wikaiwalk.core.voice.Questions
import app.wikaiwalk.core.voice.StoryState
import app.wikaiwalk.core.voice.StoryTeller
import app.wikaiwalk.core.voice.TopicPhase
import app.wikaiwalk.core.walk.AutoTour
import app.wikaiwalk.core.walk.TourPhase
import app.wikaiwalk.core.walk.TourState
import app.wikaiwalk.walk.minutesLeft
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

/**
 * Keeps a story playing while the app isn't visible. Android 17 only allows sound then to a service
 * that was started while the app was visible, so it starts with the tap and stays until the story ends.
 */
@OptIn(UnstableApi::class)
class StoryService : LifecycleService() {
    private val app get() = application as WikAiWalkApplication
    private lateinit var teller: StoryTeller
    private lateinit var questions: Questions
    private lateinit var tour: AutoTour
    private lateinit var player: StoryPlayer

    /** For another article that came up in an answer. The media controls belong to it while it is told. */
    private lateinit var topicPlayer: StoryPlayer
    internal lateinit var session: MediaSession
        private set

    /** Only with this one does Android learn that the media controls may show "Stop". It does nothing else. */
    private lateinit var forAndroid: ListenableFuture<MediaController>
    private lateinit var wakeLock: PowerManager.WakeLock
    private var following = false

    /** What Android knows about this service now. */
    private var shownTypes = 0

    override fun onCreate() {
        super.onCreate()
        teller = app.storyTeller
        tour = app.tour
        questions = app.questions
        player = StoryPlayer(
            app.narrator.player,
            onPlay = ::resume,
            onPause = ::pause,
            onRepeat = teller::repeat,
            onStop = ::stop,
            canSkip = { tour.state.value.isOn },
            onSkip = tour::skip,
        )
        topicPlayer = StoryPlayer(app.topicNarrator.player, onPlay = ::resume, onPause = ::pause, onRepeat = questions::repeatTopic, onStop = ::stop)
        val stop = CommandButton.Builder(CommandButton.ICON_STOP)
            .setDisplayName(getString(R.string.story_stop))
            .setSessionCommand(STOP_COMMAND)
            .build()
        session = MediaSession.Builder(this, player)
            .setSessionActivity(openApp())
            .setCallback(SessionCallback())
            .setMediaButtonPreferences(listOf(stop))
            .build()
        forAndroid = MediaController.Builder(this, session.token)
            .setConnectionHints(Bundle().apply { putBoolean(MediaController.KEY_MEDIA_NOTIFICATION_CONTROLLER_FLAG, true) })
            .buildAsync()
        wakeLock = getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "WikAiWalk:preparing")
            .apply { setReferenceCounted(false) }
        app.narrator.player.addListener(gap)
        app.topicNarrator.player.addListener(gap)
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL, getString(R.string.story_channel), NotificationManager.IMPORTANCE_LOW),
        )
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        when (intent?.action) {
            ACTION_PAUSE -> pause()
            ACTION_RESUME -> resume()
            ACTION_SKIP -> tour.skip()
            ACTION_MORE -> tour.extend()
            ACTION_LESS -> tour.reduce()
            ACTION_STOP -> stop()
        }
        try {
            shownTypes = 0 // Every start wants an answer.
            show()
        } catch (e: ForegroundServiceStartNotAllowedException) {
            Log.w(TAG, "Android doesn't allow the service now", e)
            stopSelf()
            return START_NOT_STICKY
        }
        if (!following) {
            following = true
            lifecycleScope.launch {
                combine(teller.state, questions.state, tour.state) { story, talk, tour ->
                    Triple(story, talk.phase == AnswerPhase.Thinking || talk.isSearching || talk.topicPhase == TopicPhase.Preparing, listOf(talk.phase != AnswerPhase.None, talk.topicPhase, tour.phase, tour.canAdd, tour.addedMinutes, tour.isSpeaking))
                }
                    .distinctUntilChanged()
                    .collect { (story, isAnswerComing) -> follow(story, isAnswerComing) }
            }
        }
        return START_NOT_STICKY
    }

    /** The clock of a tour stops with its story, and also while the user walks between two of them. */
    private fun pause() = if (isTopicTold()) questions.pauseTopic() else if (tour.state.value.isOn) tour.pause() else teller.pause()

    private fun resume() = when {
        isTopicTold() -> questions.resumeTopic()
        tour.state.value.isOn -> tour.resume()
        // As long as the app offers the undo.
        isOnTour() -> tour.undo()
        else -> teller.resume()
    }

    private fun stop() {
        // An answer can be there without a story.
        questions.stop()
        if (isOnTour()) tour.end() else teller.stop()
    }

    private fun isTopicTold() = questions.state.value.topicPhase != null

    private fun follow(story: StoryState, isAnswerComing: Boolean) {
        // The player keeps the phone awake while it plays. The AI and the voice may still work on
        // the rest then, so this lock stays until its time is over or the story ends.
        if (story is StoryState.Preparing || isAnswerComing) wakeLock.acquire(PREPARING_MILLIS)
        // A tour takes a breath before the next story, and a sleeping phone would never end it.
        else if (tour.state.value.isSpeaking || tour.state.value.isAdding) wakeLock.acquire(PREPARING_MILLIS)
        else if (tour.state.value.phase == TourPhase.Running && !isStoryActive()) wakeLock.acquire(BETWEEN_MILLIS)
        if (isActive()) {
            player.refresh()
            val now = if (isTopicTold()) topicPlayer else player
            if (session.player !== now) session.player = now
            show()
        } else {
            releaseWakeLock()
            stopSelf()
        }
    }

    /** Between two stories of a tour too. A new start later would give no sound and no position. */
    private fun isActive() = isStoryActive() || isOnTour() || tour.state.value.isSpeaking

    private fun isStoryActive(): Boolean = questions.state.value.phase != AnswerPhase.None || when (teller.state.value) {
        StoryState.Idle, is StoryState.Finished, is StoryState.Failed -> false
        else -> true
    }

    /**
     * Shows the notification, or a newer one in its place. A tour has its own, and the story comes on top of it:
     * Android throws a notification away when it loses the media controls that it had.
     */
    private fun show() {
        val manager = getSystemService(NotificationManager::class.java)
        val story = storyNotification(teller.state.value)
        if (!isOnTour()) return showStory(story)
        val types = ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK or ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
        // With the screen off, Android looks at the right to the position again at every start.
        if (types == shownTypes) manager.notify(TOUR_NOTIFICATION, tourNotification()) else try {
            startForeground(TOUR_NOTIFICATION, tourNotification(), types)
            shownTypes = types
        } catch (e: SecurityException) {
            Log.w(TAG, "Android gives no position now", e)
            tour.end()
            return showStory(story)
        }
        if (isStoryActive()) manager.notify(NOTIFICATION, story) else manager.cancel(NOTIFICATION)
    }

    private fun showStory(notification: Notification) {
        shownTypes = ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
        startForeground(NOTIFICATION, notification, shownTypes)
    }

    private fun isOnTour() = tour.state.value.isOn || tour.state.value.phase == TourPhase.Stopped

    /** The app was swiped away. A story that is heard and a running tour go on, but one that waits is forgotten. */
    override fun onTaskRemoved(rootIntent: Intent?) {
        super.onTaskRemoved(rootIntent)
        if (tour.state.value.phase == TourPhase.Paused || tour.state.value.phase == TourPhase.Stopped) tour.end()
        if (questions.state.value.topicPhase == TopicPhase.Paused) questions.stop()
        if (teller.state.value is StoryState.Paused && questions.state.value.phase == AnswerPhase.None) teller.stop()
    }

    /** The player lets the phone sleep when it has nothing more to play, but the voice may still speak the next part. */
    private val gap = object : Player.Listener {
        override fun onPlaybackStateChanged(state: Int) {
            if (state == Player.STATE_ENDED && isStoryActive()) wakeLock.acquire(PREPARING_MILLIS)
        }
    }

    override fun onDestroy() {
        app.narrator.player.removeListener(gap)
        app.topicNarrator.player.removeListener(gap)
        // Without this service nothing may go on in the background.
        if (isActive()) {
            questions.stop()
            tour.end()
            teller.stop()
        }
        releaseWakeLock()
        // On a tour, it isn't the one that goes with the service.
        getSystemService(NotificationManager::class.java).cancel(NOTIFICATION)
        MediaController.releaseFuture(forAndroid)
        session.release()
        super.onDestroy()
    }

    private fun releaseWakeLock() {
        if (wakeLock.isHeld) wakeLock.release()
    }

    /** Android 12 shows these buttons. Newer versions take theirs from the media session. */
    private fun storyNotification(story: StoryState): Notification = notification(
        questions.state.value.takeIf { it.topicPhase != null }?.topic?.title
            ?: (story as? StoryState.About)?.let { app.ownNames.names.value.of(it.article) } ?: getString(R.string.app_name),
        isPaused = if (isTopicTold()) questions.state.value.topicPhase == TopicPhase.Paused else story is StoryState.Paused,
        canSkip = tour.state.value.isOn,
    )
        .setContentText(if (isOnTour()) getString(R.string.tour_title) else null)
        .setStyle(MediaStyleNotificationHelper.MediaStyle(session).setShowActionsInCompactView(0, 1))
        // On a tour it doesn't hold the service. Should Android end the app, the user can swipe it away.
        .setOngoing(!isOnTour())
        .build()

    /** Stays from the start to the end of the tour. */
    private fun tourNotification(): Notification {
        val now = tour.state.value
        val isPaused = now.phase != TourPhase.Running
        val left = now.leftAt(app.clock.nowMillis())
        val minutes = minutesLeft(now, app.clock.nowMillis())
        val title = when {
            now.addedMinutes > 0 -> getString(R.string.tour_added_whole, now.addedMinutes)
            now.isEnding -> getString(R.string.tour_ends_soon)
            else -> getString(R.string.tour_title)
        }
        return notification(title, isPaused, canSkip = false, now)
            .setContentText(
                when {
                    isPaused -> getString(R.string.tour_paused_left, minutes)
                    now.addedMinutes > 0 -> getString(R.string.tour_minutes_left, minutes)
                    now.canAdd -> getString(R.string.tour_walk_on_question)
                    else -> getString(R.string.tour_walk_text)
                },
            )
            // Android counts down by itself, without waking the phone.
            .apply { if (!isPaused) setWhen(System.currentTimeMillis() + left).setUsesChronometer(true).setChronometerCountDown(true) }
            // Otherwise Android folds it together with the one of the walk, and hides the clock and the buttons.
            .setGroup("tour")
            .setOngoing(true)
            .build()
    }

    /** With [adding], there are buttons for more time. Android shows three at most, so − takes the place of the pause. */
    private fun notification(title: String, isPaused: Boolean, canSkip: Boolean, adding: TourState? = null) = NotificationCompat.Builder(this, CHANNEL)
        .setSmallIcon(R.drawable.ic_listen)
        .setContentTitle(title)
        .setContentIntent(openApp())
        .addAction(
            if (adding != null && adding.addedMinutes > 0) {
                action(R.drawable.ic_minus, getString(R.string.tour_less_short, addsMinutes()), ACTION_LESS)
            } else if (isPaused) {
                action(android.R.drawable.ic_media_play, R.string.story_resume, ACTION_RESUME)
            } else {
                action(android.R.drawable.ic_media_pause, R.string.story_pause, ACTION_PAUSE)
            },
        )
        .apply { if (adding?.canAdd == true) addAction(action(R.drawable.ic_plus, getString(R.string.tour_more_short, addsMinutes()), ACTION_MORE)) }
        .apply { if (canSkip) addAction(action(android.R.drawable.ic_media_next, R.string.tour_skip_short, ACTION_SKIP)) }
        .addAction(action(android.R.drawable.ic_menu_close_clear_cancel, R.string.story_stop, ACTION_STOP))
        .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
        .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
        .setOnlyAlertOnce(true)

    private fun addsMinutes() = app.settings.user.value.global.tourAddsMinutes

    private fun action(icon: Int, label: Int, action: String) = action(icon, getString(label), action)

    private fun action(icon: Int, label: String, action: String) = NotificationCompat.Action(
        icon,
        label,
        PendingIntent.getService(this, 0, Intent(this, StoryService::class.java).setAction(action), PendingIntent.FLAG_IMMUTABLE),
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
            if (customCommand == STOP_COMMAND) stop()
            return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
        }
    }

    companion object {
        private const val TAG = "StoryService"
        private const val CHANNEL = "story"
        private const val NOTIFICATION = 1
        private const val TOUR_NOTIFICATION = 7
        private const val PREPARING_MILLIS = 60_000L
        private const val BETWEEN_MILLIS = 3_000L
        private const val ACTION_PAUSE = "app.wikaiwalk.PAUSE"
        private const val ACTION_RESUME = "app.wikaiwalk.RESUME"
        private const val ACTION_SKIP = "app.wikaiwalk.SKIP"
        private const val ACTION_MORE = "app.wikaiwalk.MORE"
        private const val ACTION_LESS = "app.wikaiwalk.LESS"
        private const val ACTION_STOP = "app.wikaiwalk.STOP"
        private val STOP_COMMAND = SessionCommand(ACTION_STOP, Bundle.EMPTY)

        /** Call it only from a tap, while the app is visible. */
        fun start(context: Context) {
            context.startForegroundService(Intent(context, StoryService::class.java))
        }
    }
}
