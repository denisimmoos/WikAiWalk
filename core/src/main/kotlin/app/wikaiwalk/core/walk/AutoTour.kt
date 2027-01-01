package app.wikaiwalk.core.walk

import app.wikaiwalk.core.Clock
import app.wikaiwalk.core.location.Position
import app.wikaiwalk.core.places.Walk
import app.wikaiwalk.core.places.nearestFirst
import app.wikaiwalk.core.voice.StoryAside
import app.wikaiwalk.core.voice.StoryState
import app.wikaiwalk.core.voice.StoryTeller
import app.wikaiwalk.core.wiki.Article
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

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
enum class TourVisit {
    Now,

    /** Another place that the user has chosen came in between. It goes on afterwards. */
    Waiting,
    Told,
    Skipped,
    Failed,
}

data class TourStop(
    val article: Article,
    val visit: TourVisit = TourVisit.Now,
    /** By a tap of the user, see [AutoTour.visit]. */
    val isChosen: Boolean = false,
)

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
    /** Only the last minutes are left, so the user can add some. */
    val isEnding: Boolean = false,
    /** The user is adding time just now. */
    val isAdding: Boolean = false,
    /** What the taps give in all until now. Taps add up, and the other button takes them away again. */
    val addedMinutes: Int = 0,
    /** The last words of the guide, as long as they matter. */
    val says: GuideLine? = null,
    /** They are said just now. */
    val isSpeaking: Boolean = false,
    /** When it is over: its number in the [Tours]. Null when nothing was heard. */
    val savedId: Long? = null,
) {
    /** Whether the buttons for more time are there. */
    val canAdd: Boolean get() = isOn && (isEnding || isAdding)

    val isOn: Boolean get() = phase == TourPhase.Running || phase == TourPhase.Paused

    fun leftAt(nowMillis: Long): Long =
        if (phase == TourPhase.Running) (leftMillis - (nowMillis - sinceMillis)).coerceAtLeast(0) else leftMillis

    /** Whether a tap on this place tells it. One that was heard isn't told again on the same tour. */
    fun canVisit(article: Article) = isOn && !article.isObject &&
        stops.none { it.article.name == article.name && (it.visit == TourVisit.Now || it.visit == TourVisit.Told) }

    fun has(article: Article) = stops.any { it.article.name == article.name }

    /** Whether the user has tapped it on this tour. */
    fun isChosen(article: Article) = stops.any { it.isChosen && it.article.name == article.name }
}

/** The same in every language, so that another profile doesn't tell a place again. */
private val Article.name get() = wikidataId ?: key

/**
 * Tells one place after the other while the user walks, until the time is up. It never starts a story while
 * another one is running or the user asks something, and no place comes twice. Only a place that the user chooses
 * interrupts a story, which goes on afterwards. The time stands still during a
 * pause, and a story that has begun is told to its end. At the start and between two stories, the guide says when rain is likely
 * and when the sun rises or sets, see [SkyWatch]. Some minutes before the end, the [TourGuide] asks once
 * whether the user wants more time. Use it on the main thread only.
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
    /** What one tap on + gives. */
    private val addsMinutes: () -> Int = { LEAST_ADDED_MINUTES },
    private val guide: TourGuide = TourGuide.Silent,
    private val log: TourLog = NoLog,
    private val sky: TourSky = TourSky.Unknown,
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

    /** The guide speaks. */
    private var speaking: Job? = null

    /** The end of the time in which taps on + and − belong together. */
    private var adding: Job? = null

    /** The guide has asked, or was told not to, for the end that is planned now. */
    private var hasAsked = false

    /** Waits until nobody else speaks. */
    private var mustAsk = false
    private var mustThank = false

    /** The hints that were begun on this tour, and those that need no second try. */
    private val begunHints = mutableSetOf<String>()
    private val saidHints = mutableSetOf<String>()

    /** Null when a story was told since then. */
    private var hintSaidAt: Long? = null

    /** Where the tour begins. Null until the user is at a place. */
    private var begins: Position? = null

    /** Begins the first story, which waits for a moment so that the guide can say what to expect from the sky. */
    private var first: (() -> Unit)? = null
    private var firstArticle: Article? = null
    private var firstUntil = 0L

    /** All that is to say about the sky at the start was said. */
    private var hasOpened = false

    /** The time is up, but the user can still answer. */
    private var waitsUntil = 0L
    private var last: Walk? = null
    private var lastMillis = 0L

    /** The one that is told now, and whether the voice has begun. */
    private var current: Article? = null
    private var isSpoken = false

    private class Waiting(val story: StoryAside, val isSpoken: Boolean)

    /** The stories that a [visit] has interrupted. The last one goes on first. */
    private val waiting = ArrayDeque<Waiting>()

    /** Before [stop], for [undo]. */
    private var wasPaused = false

    init {
        scope.launch { teller.state.collect(::onStory) }
        scope.launch {
            isBusy.distinctUntilChanged().collect {
                this@AutoTour.isBusy = it
                if (it) hush()
                lookSoon()
            }
        }
    }

    /** At this place. A story about it that is already running belongs to the tour then, otherwise [tell] starts it. */
    fun start(article: Article, tell: () -> Unit = { teller.tell(article) }) = begin(article, { it.key == article.key }, tell)

    /** Where the user is. A story that is already running goes on and belongs to the tour, otherwise the first one starts at the first place that is near enough. */
    fun start() = begin(null, { true }, {})

    private fun begin(article: Article?, belongs: (Article) -> Boolean, tell: () -> Unit) {
        val story = teller.state.value
        forget()
        begunHints.clear()
        saidHints.clear()
        hintSaidAt = null
        val whole = longestMinutes() * 60_000L
        mutableState.value = TourState(TourPhase.Running, whole, whole, clock.nowMillis())
        log.onStart()
        val isRunning = story.running?.let(belongs) == true
        // Before the first position comes, or a nearer place would be told in its place.
        when {
            isRunning -> onStory(story)
            story.running != null -> tell()
            else -> {
                firstUntil = clock.nowMillis() + OPENING_MILLIS
                if (article != null) {
                    begins = Position(article.latitude, article.longitude, 0.0, clock.nowMillis())
                    first = tell
                    firstArticle = article
                }
            }
        }
        if (state.value.phase == TourPhase.Paused) resume() else run()
        if (firstUntil == 0L) return
        look()
        scope.launch {
            while (!hasOpened && clock.nowMillis() < firstUntil) {
                delay(OPENING_STEP_MILLIS)
                look()
            }
        }
    }

    /** True while the first story waits. Then nothing else may begin. */
    private fun open(left: Long): Boolean {
        if (!hasOpened) {
            val hints = if (guide.isReady) (begins ?: last?.position)?.let { sky.hintsForStart(it, left) } else null
            // Only one. When it was cut, it is looked at again, because a pause can lie in between, and then it may be over.
            val hint = hints?.firstOrNull()?.takeIf { it.id !in saidHints }
            if (hint != null) {
                say(hint, isStart = true) { hasOpened = true }
                return true
            }
            if (hints != null) hasOpened = true else if (clock.nowMillis() < firstUntil) return true
        }
        val tell = first ?: return false
        val isStillNew = firstArticle?.let { !state.value.has(it) } != false
        first = null
        firstArticle = null
        if (!isStillNew) return false
        tell()
        onStory(teller.state.value)
        return true
    }

    fun pause() {
        // Also the goodbye, when the tour is over already.
        hush()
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

    /**
     * The user has chosen this place, which can be far away. It is told at once and belongs to the tour. What is told
     * now goes on after it. Also during a pause, which is over then. False when it isn't told, see [TourState.canVisit].
     */
    fun visit(article: Article, tell: () -> Unit = { teller.tell(article) }): Boolean {
        if (!state.value.canVisit(article)) return false
        hush()
        val chosen = waiting.firstOrNull { it.story.article.key == article.key }?.also(waiting::remove)
        val before = current
        teller.setAside()?.let { story ->
            val isStop = story.article.key == before?.key
            waiting += Waiting(story, isStop && isSpoken)
            if (isStop) {
                mark(story.article, TourVisit.Waiting)
                current = null
                isSpoken = false
            }
        }
        // It has just ended, and nobody has noted that yet.
        current?.let { leave(it, hasFailed = false) }
        if (chosen != null) goOn(chosen) else {
            tell()
            onStory(teller.state.value)
        }
        mutableState.value = state.value.let { tour -> tour.copy(stops = tour.stops.map { if (it.article.key == article.key) it.copy(isChosen = true) else it }) }
        return true
    }

    private fun goOn(story: Waiting) {
        val article = story.story.article
        if (!article.isObject) {
            current = article
            isSpoken = story.isSpoken
            mark(article, TourVisit.Now)
        }
        teller.goOn(story.story)
        onStory(teller.state.value)
    }

    /** Leaves out the rest of the story that is told now. */
    fun skip() {
        val article = current?.takeIf { state.value.isOn } ?: return
        mark(article, TourVisit.Skipped)
        teller.stop()
    }

    /** Enough of a place that the user has chosen by [visit]. It stays on the tour, and what was told before goes on. */
    fun endVisit() {
        val article = current?.takeIf { state.value.isOn && state.value.isChosen(it) } ?: return
        // Nothing was heard yet, but nothing went wrong either.
        if (!isSpoken) mark(article, TourVisit.Skipped)
        teller.stop()
    }

    /** The story waits for a moment, so that [undo] finds everything as it was. */
    fun stop() {
        if (!state.value.isOn) return
        wasPaused = state.value.phase == TourPhase.Paused
        hush()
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

    /** One more step of time. After the end, the tour goes on with it. */
    fun extend() {
        val tour = state.value
        if (tour.phase == TourPhase.Over) return walkOn()
        if (!tour.canAdd) return
        add(addsMinutes())
    }

    /** Takes it away again, but not more than was added. */
    fun reduce() {
        val tour = state.value
        if (!tour.isOn || !tour.isAdding || tour.addedMinutes == 0) return
        add(-minOf(addsMinutes(), tour.addedMinutes))
    }

    /** The user has seen the question and wants no more time. */
    fun decline() {
        if (state.value.says?.isQuestion != true) return
        hush()
        waitsUntil = 0
        mutableState.value = state.value.copy(says = null)
        lookSoon()
    }

    private fun add(minutes: Int) {
        hush()
        mustAsk = false
        mustThank = false
        val now = clock.nowMillis()
        val tour = state.value
        val left = (tour.leftAt(now) + minutes * 60_000L).coerceAtLeast(0)
        mutableState.value = tour.copy(
            leftMillis = left, sinceMillis = now,
            isAdding = true, addedMinutes = tour.addedMinutes + minutes, says = null,
        )
        adding?.cancel()
        adding = scope.launch {
            delay(ADDING_MILLIS)
            endAdding()
        }
        if (state.value.phase == TourPhase.Running) startTimer()
    }

    private fun endAdding() {
        adding?.cancel()
        val tour = state.value
        if (!tour.isAdding) return
        val hasMore = tour.addedMinutes > 0
        mutableState.value = tour.copy(isAdding = false, addedMinutes = 0, isEnding = tour.isEnding && !hasMore)
        if (hasMore) {
            hasAsked = false
            mustThank = true
        }
        look()
    }

    private fun walkOn() {
        val id = state.value.savedId
        hush()
        clear()
        // What the weather will be like was said at the start.
        hasOpened = true
        val more = addsMinutes() * 60_000L
        mutableState.value = state.value.let {
            it.copy(leftMillis = more, savedId = null, says = null, isEnding = false)
        }
        if (id == null) log.onStart() else log.onMore(id)
        mustThank = true
        run()
        lookSoon()
    }

    /** At once and with its story, for the lock screen and when Android ends the app. What was heard is shown afterwards. */
    fun end() {
        if (!state.value.isOn && state.value.phase != TourPhase.Stopped) return
        val tour = state.value
        val left = tour.leftAt(clock.nowMillis())
        val id = forget()
        teller.stop()
        if (id != null) mutableState.value = tour.copy(
            phase = TourPhase.Over, leftMillis = left, next = null, savedId = id, stops = finished(tour.stops),
            isEnding = false, isAdding = false, addedMinutes = 0, says = null, isSpeaking = false,
        )
    }

    /** The user has seen that it is over. */
    fun close() {
        if (state.value.phase != TourPhase.Over) return
        hush()
        mutableState.value = TourState()
    }

    /** Takes [close] back, with what its state was before. Not over a tour that has begun in the meantime. */
    fun reopen(closed: TourState) {
        if (closed.phase == TourPhase.Over && state.value.phase == TourPhase.Off) mutableState.value = closed
    }

    /** What is known of the story counts, but the story itself is left alone. Gives the number of the saved tour. */
    private fun forget(): Long? {
        val wasOn = state.value.isOn || state.value.phase == TourPhase.Stopped
        rest()
        undoTime?.cancel()
        hush()
        waiting.filter { it.isSpoken }.forEach { noteTold(it.story.article) }
        if (isSpoken) current?.let(::noteTold)
        clear()
        val id = if (wasOn) log.onEnd() else null
        mutableState.value = TourState()
        return id
    }

    private fun clear() {
        adding?.cancel()
        waiting.clear()
        begins = null
        first = null
        firstArticle = null
        firstUntil = 0
        hasOpened = false
        current = null
        isSpoken = false
        hasAsked = false
        mustAsk = false
        mustThank = false
        waitsUntil = 0
    }

    private fun noteTold(article: Article) {
        onTold(article)
        log.onTold(article)
    }

    private fun finished(stops: List<TourStop>) = stops.map { if (it.visit == TourVisit.Now || it.visit == TourVisit.Waiting) it.copy(visit = TourVisit.Told) else it }

    /** The guide is silent at once. What it said can still be read. */
    private fun hush() {
        speaking?.cancel()
        speaking = null
        if (state.value.isSpeaking) mutableState.value = state.value.copy(isSpeaking = false)
    }

    /** Once on each tour. When something cuts it, for example a question, it is tried one more time. */
    private fun say(hint: SkyHint, isStart: Boolean = false, onSaid: () -> Unit = {}) {
        if (!begunHints.add(hint.id)) saidHints += hint.id
        say(hint.kind, inMinutes = hint.minutes, isStart = isStart) {
            saidHints += hint.id
            hintSaidAt = clock.nowMillis()
            onSaid()
        }
    }

    private fun say(kind: GuideLine.Kind, leftMillis: Long = 0, inMinutes: Int = 0, isStart: Boolean = false, onSaid: () -> Unit = {}) {
        hush()
        val line = GuideLine(kind, ((leftMillis + 59_999) / 60_000).toInt(), addsMinutes(), inMinutes, isStart)
        mutableState.value = state.value.copy(says = line, isSpeaking = true)
        if (kind == GuideLine.Kind.AskLast) waitsUntil = clock.nowMillis() + WAITING_MILLIS
        // Known before it begins, because a guide that has the words only for the screen is ready at once.
        val saying = scope.launch(start = CoroutineStart.LAZY) {
            withTimeoutOrNull(SPEAKING_MILLIS) { guide.say(line) }
            speaking = null
            onSaid()
            mutableState.value = state.value.copy(isSpeaking = false)
            if (kind == GuideLine.Kind.AskLast) waitsUntil = clock.nowMillis() + WAITING_MILLIS
            lookSoon()
            if (line.isQuestion) return@launch
            delay(if (kind.isHint) READING_HINT_MILLIS else READING_MILLIS)
            if (state.value.says == line) mutableState.value = state.value.copy(says = null)
        }
        speaking = saying
        saying.start()
    }

    private fun onStory(story: StoryState) {
        val running = story.running
        if (running != null && !(state.value.phase == TourPhase.Stopped || story is StoryState.Paused)) {
            hush()
            hintSaidAt = null
            if (state.value.says != null) mutableState.value = state.value.copy(says = null)
        }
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
        if (story is StoryState.Speaking && !running.isObject && !isSpoken) {
            isSpoken = true
            log.onStory(running)
        }
        // Also when the pause came from the headphones, a call or a question.
        if (story is StoryState.Paused) hold() else if (state.value.phase == TourPhase.Paused) run()
    }

    private fun leave(article: Article, hasFailed: Boolean) {
        val isSkipped = state.value.stops.any { it.article.key == article.key && it.visit == TourVisit.Skipped }
        if (!isSkipped) mark(article, if (hasFailed || !isSpoken) TourVisit.Failed else TourVisit.Told)
        if (isSpoken && !isSkipped) noteTold(article)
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

    /** Starts the next story, says which one waits, lets the guide speak, or ends the tour. */
    private fun look() {
        if (state.value.phase != TourPhase.Running) return
        val now = clock.nowMillis()
        val left = state.value.leftAt(now)
        val isTelling = teller.state.value.running != null
        val isFree = !isTelling && !isBusy && speaking == null
        if (left <= ASKING_MILLIS && !state.value.isEnding && !state.value.isAdding) mutableState.value = state.value.copy(isEnding = true)
        if (state.value.isEnding && !hasAsked && !state.value.isAdding) {
            hasAsked = true
            mustAsk = true
            mustThank = false
            // Its own remark is over in a moment.
            if (isTelling || isBusy) guide.knock()
        }
        // Before anything else, also when the time is up: a story that has begun is told to its end.
        if (isFree) waiting.removeLastOrNull()?.let { return goOn(it) }
        if (isFree && left > 0 && state.value.says?.isQuestion != true && open(left)) return
        if (isFree && mustAsk) {
            mustAsk = false
            return say(if (left == 0L) GuideLine.Kind.AskLast else if (isNothingNear()) GuideLine.Kind.AskNothingNear else GuideLine.Kind.Ask, left)
        }
        if (isFree && mustThank) {
            mustThank = false
            return say(GuideLine.Kind.Nice)
        }
        val isTimeUp = left == 0L
        val hint = if (isTimeUp) null else last?.let { sky.hintsAt(it.position) }?.firstOrNull { it.id !in saidHints }
        // A question on the screen stays there until it is answered.
        // Two in a row would be too much, unless the second one is about safety.
        val isSoonAfterAnother = hint?.kind != GuideLine.Kind.Thunderstorm && hintSaidAt?.let { now - it < BETWEEN_HINTS_MILLIS } == true
        if (hint != null && !isSoonAfterAnother && isFree && !state.value.isAdding && state.value.says?.isQuestion != true) return say(hint)
        if (isTimeUp && isFree && !state.value.isAdding && now >= waitsUntil) return finish()
        val near = if (isTimeUp) null else near(state.value)
        if (near != null && isFree) return teller.tell(near)
        if (near?.key != state.value.next?.key) mutableState.value = state.value.copy(next = near)
    }

    /** The time is up. */
    private fun finish() {
        rest()
        clear()
        val id = log.onEnd()
        mutableState.value = state.value.copy(phase = TourPhase.Over, leftMillis = 0, next = null, isEnding = false, savedId = id, says = null)
        say(GuideLine.Kind.Bye)
    }

    /** Only when it is known. Then the guide says so before the user adds time for nothing. */
    private fun isNothingNear(): Boolean {
        val walk = last?.takeIf { clock.nowMillis() - lastMillis <= FRESH_MILLIS } ?: return false
        return walk.articles.none { !it.isBroad && !state.value.has(it) }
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
        log.onRun()
        startTimer()
        // The first position can be there at once, and end the tour or its time.
        val walking = scope.launch(start = CoroutineStart.LAZY) {
            walk.collect {
                last = it
                lastMillis = clock.nowMillis()
                look()
            }
        }
        watching = walking
        walking.start()
    }

    private fun startTimer() {
        timer?.cancel()
        timer = scope.launch {
            // While the phone sleeps, this can come late. Every new position looks at the time too.
            while (true) {
                val left = state.value.leftAt(clock.nowMillis())
                delay((if (left > ASKING_MILLIS) left - ASKING_MILLIS else left).coerceAtLeast(LOOK_MILLIS))
                look()
            }
        }
    }

    private fun hold() {
        if (state.value.phase != TourPhase.Running) return
        rest()
        mutableState.value = state.value.let { it.copy(phase = TourPhase.Paused, leftMillis = it.leftAt(clock.nowMillis())) }
        log.onRest()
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
        const val LEAST_ADDED_MINUTES = 10
        const val MOST_ADDED_MINUTES = 30
        const val ADDED_STEP_MINUTES = 5

        /** The guide asks this long before the end. */
        const val ASKING_MILLIS = 5 * 60_000L

        /** After a story that took all the time. */
        const val WAITING_MILLIS = 60_000L

        /** After the last tap on + or −. */
        const val ADDING_MILLIS = 10_000L

        /** A voice that hangs doesn't stop the tour. */
        const val SPEAKING_MILLIS = 40_000L
        private const val READING_MILLIS = 8_000L

        /** So long the first story waits for the forecast. */
        const val OPENING_MILLIS = 4_000L
        private const val OPENING_STEP_MILLIS = 200L

        /** Time to take the phone out of the pocket. */
        const val READING_HINT_MILLIS = 30_000L

        /** Less than the time in which the sun can be announced at all. */
        const val BETWEEN_HINTS_MILLIS = 3 * 60_000L
        const val BREATH_MILLIS = 800L

        /** The screen offers the undo for a shorter time and then calls [end]. This is for a screen that is gone. */
        const val UNDO_MILLIS = 30_000L

        /** An older position could be of another street. */
        private const val FRESH_MILLIS = 30_000L
        private const val LOOK_MILLIS = 1_000L
    }
}
