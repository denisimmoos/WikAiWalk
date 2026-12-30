package app.wikaiwalk.core.walk

import app.wikaiwalk.core.Clock
import app.wikaiwalk.core.places.Walk
import app.wikaiwalk.core.places.nearestFirst
import app.wikaiwalk.core.voice.StoryState
import app.wikaiwalk.core.voice.StoryTeller
import app.wikaiwalk.core.wiki.Article
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

enum class TourPhase {
    Off,
    Running,

    /** The clock waits too. */
    Paused,

    /** By the user, who can still take it back. */
    Stopped,

    /** The time is up. */
    Over,
}

/** What became of a place on the tour. */
enum class TourVisit { Now, Told, Skipped, Failed }

data class TourStop(val article: Article, val visit: TourVisit = TourVisit.Now)

data class TourState(
    val phase: TourPhase = TourPhase.Off,
    val wholeMillis: Long = 0,
    /** What was left at [sinceMillis]. */
    val leftMillis: Long = 0,
    val sinceMillis: Long = 0,
    /** In the order of the walk. None of them is told again. */
    val stops: List<TourStop> = emptyList(),
    /** The user is there already, but another story is still running. */
    val next: Article? = null,
) {
    val isOn: Boolean get() = phase == TourPhase.Running || phase == TourPhase.Paused

    fun leftAt(nowMillis: Long): Long =
        if (phase == TourPhase.Running) (leftMillis - (nowMillis - sinceMillis)).coerceAtLeast(0) else leftMillis

    fun has(article: Article) = stops.any { it.article.name == article.name }
}

/** The same in every language, so that another profile doesn't tell a place again. */
private val Article.name get() = wikidataId ?: key

/**
 * Tells one place after the other while the user walks, until the time is up. It never starts a story while
 * another one is running or the user asks something, and no place comes twice. The time stands still during a
 * pause, and a story that has begun is told to its end. Use it on the main thread only.
 */
class AutoTour(
    private val teller: StoryTeller,
    /** Collected only while the tour runs, because it needs GPS. */
    private val walk: Flow<Walk>,
    private val clock: Clock,
    private val scope: CoroutineScope,
    /** The user asks something, or hears an answer. */
    isBusy: Flow<Boolean>,
    private val longestMinutes: () -> Int,
    /** A place was told and not skipped. */
    private val onTold: (Article) -> Unit = {},
) {
    private val mutableState = MutableStateFlow(TourState())
    val state: StateFlow<TourState> = mutableState

    private var watching: Job? = null
    private var timer: Job? = null
    private var undoTime: Job? = null
    private var breath: Job? = null
    private var isBusy = false
    private var last: Walk? = null
    private var lastMillis = 0L

    /** The one that is told now, and whether the voice has begun. */
    private var current: Article? = null
    private var isSpoken = false

    /** Before [stop], for [undo]. */
    private var wasPaused = false

    init {
        scope.launch { teller.state.collect(::onStory) }
        scope.launch {
            isBusy.distinctUntilChanged().collect {
                this@AutoTour.isBusy = it
                lookSoon()
            }
        }
    }

    /** At this place. A story about it that is already running belongs to the tour then, otherwise [tell] starts it. */
    fun start(article: Article, tell: () -> Unit = { teller.tell(article) }) {
        val story = teller.state.value
        forget()
        val whole = longestMinutes() * 60_000L
        mutableState.value = TourState(TourPhase.Running, whole, whole, clock.nowMillis())
        val isRunning = story.running?.key == article.key
        // Before the first position comes, or a nearer place would be told in its place.
        if (isRunning) onStory(story) else tell()
        if (state.value.phase == TourPhase.Paused) resume() else run()
    }

    fun pause() {
        if (state.value.phase != TourPhase.Running) return
        if (teller.state.value.running != null) teller.pause()
        hold()
    }

    fun resume() {
        if (state.value.phase != TourPhase.Paused) return
        // The clock follows the voice, which may not be allowed to go on, for example during a call.
        if (teller.state.value is StoryState.Paused) return teller.resume()
        run()
        look()
    }

    /** Leaves out the rest of the story that is told now. */
    fun skip() {
        val article = current?.takeIf { state.value.isOn } ?: return
        mark(article, TourVisit.Skipped)
        teller.stop()
    }

    /** The story waits for a moment, so that [undo] finds everything as it was. */
    fun stop() {
        if (!state.value.isOn) return
        wasPaused = state.value.phase == TourPhase.Paused
        hold()
        mutableState.value = state.value.copy(phase = TourPhase.Stopped, next = null)
        if (teller.state.value.running != null) teller.pause()
        undoTime = scope.launch {
            delay(UNDO_MILLIS)
            end()
        }
    }

    fun undo() {
        if (state.value.phase != TourPhase.Stopped) return
        undoTime?.cancel()
        mutableState.value = state.value.copy(phase = TourPhase.Paused)
        if (!wasPaused) resume()
    }

    /** At once and with its story, for the lock screen and when Android ends the app. */
    fun end() {
        if (!state.value.isOn && state.value.phase != TourPhase.Stopped) return
        forget()
        teller.stop()
    }

    /** The user has seen that it is over. */
    fun close() {
        if (state.value.phase == TourPhase.Over) mutableState.value = TourState()
    }

    /** What is known of the story counts, but the story itself is left alone. */
    private fun forget() {
        rest()
        undoTime?.cancel()
        if (isSpoken) current?.let(onTold)
        current = null
        isSpoken = false
        mutableState.value = TourState()
    }

    private fun onStory(story: StoryState) {
        val running = story.running
        if (state.value.phase == TourPhase.Stopped) {
            // The user has started something else, or the story has just ended.
            if (story is StoryState.Preparing || story is StoryState.Speaking) forget()
            return
        }
        if (!state.value.isOn) return
        val before = current
        if (before != null && running?.key != before.key) leave(before, hasFailed = story is StoryState.Failed && story.article.key == before.key)
        if (running == null) {
            // A pause belongs to the story that is over now.
            if (before != null && state.value.phase == TourPhase.Paused) run()
            return lookSoon()
        }
        // A thing on a photo is no place on the way.
        if (!running.isObject && running.key != before?.key) {
            current = running
            mutableState.value = state.value.let { tour -> tour.copy(stops = tour.stops.filterNot { it.article.name == running.name } + TourStop(running), next = null) }
        }
        if (story is StoryState.Speaking && !running.isObject) isSpoken = true
        // Also when the pause came from the headphones, a call or a question.
        if (story is StoryState.Paused) hold() else if (state.value.phase == TourPhase.Paused) run()
    }

    private fun leave(article: Article, hasFailed: Boolean) {
        val isSkipped = state.value.stops.any { it.article.key == article.key && it.visit == TourVisit.Skipped }
        if (!isSkipped) mark(article, if (hasFailed || !isSpoken) TourVisit.Failed else TourVisit.Told)
        if (isSpoken && !isSkipped) onTold(article)
        current = null
        isSpoken = false
    }

    private fun mark(article: Article, visit: TourVisit) {
        mutableState.value = state.value.let { tour -> tour.copy(stops = tour.stops.map { if (it.article.key == article.key) it.copy(visit = visit) else it }) }
    }

    /** After a breath. The story before is only then really over: a new one in the middle of its last step would be ended with it. */
    private fun lookSoon() {
        breath?.cancel()
        breath = scope.launch {
            delay(BREATH_MILLIS)
            look()
        }
    }

    /** Starts the next story, says which one waits, or ends the tour. */
    private fun look() {
        val tour = state.value
        if (tour.phase != TourPhase.Running) return
        val isTelling = teller.state.value.running != null
        val isTimeUp = tour.leftAt(clock.nowMillis()) == 0L
        if (isTimeUp && !isTelling && !isBusy) {
            rest()
            mutableState.value = tour.copy(phase = TourPhase.Over, leftMillis = 0, next = null)
            return
        }
        val near = if (isTimeUp) null else near(tour)
        if (near != null && !isTelling && !isBusy) return teller.tell(near)
        if (near?.key != tour.next?.key) mutableState.value = tour.copy(next = near)
    }

    /** The nearest new place that the user stands at. */
    private fun near(tour: TourState): Article? {
        val walk = last?.takeIf { clock.nowMillis() - lastMillis <= FRESH_MILLIS } ?: return null
        if (walk.position.accuracyMeters > NearSights.NEAR_METERS) return null // It could be anywhere.
        return nearestFirst(walk.articles, walk.position.latitude, walk.position.longitude)
            .firstOrNull { !it.article.isBroad && it.distanceMeters <= NearSights.NEAR_METERS && !tour.has(it.article) }?.article
    }

    private fun run() {
        val now = clock.nowMillis()
        rest()
        mutableState.value = state.value.copy(phase = TourPhase.Running, sinceMillis = now)
        watching = scope.launch {
            walk.collect {
                last = it
                lastMillis = clock.nowMillis()
                look()
            }
        }
        timer = scope.launch {
            // While the phone sleeps, this can come late. Every new position looks at the time too.
            while (true) {
                delay(state.value.leftAt(clock.nowMillis()).coerceAtLeast(LOOK_MILLIS))
                look()
            }
        }
    }

    private fun hold() {
        if (state.value.phase != TourPhase.Running) return
        rest()
        mutableState.value = state.value.let { it.copy(phase = TourPhase.Paused, leftMillis = it.leftAt(clock.nowMillis())) }
    }

    /** No GPS and no timer. */
    private fun rest() {
        watching?.cancel()
        timer?.cancel()
        breath?.cancel()
    }

    private val StoryState.running: Article?
        get() = when (this) {
            is StoryState.Preparing, is StoryState.Speaking, is StoryState.Paused -> article
            StoryState.Idle, is StoryState.Finished, is StoryState.Failed -> null
        }

    companion object {
        const val SHORTEST_MINUTES = 15
        const val USUAL_MINUTES = 60
        const val LONGEST_MINUTES = 180
        const val STEP_MINUTES = 15
        const val BREATH_MILLIS = 800L

        /** The screen offers the undo for a shorter time and then calls [end]. This is for a screen that is gone. */
        const val UNDO_MILLIS = 30_000L

        /** An older position could be of another street. */
        private const val FRESH_MILLIS = 30_000L
        private const val LOOK_MILLIS = 1_000L
    }
}
