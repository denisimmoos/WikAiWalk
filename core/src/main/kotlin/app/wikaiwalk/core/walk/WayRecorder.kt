package app.wikaiwalk.core.walk

import app.wikaiwalk.core.Clock
import app.wikaiwalk.core.WallClock
import app.wikaiwalk.core.location.Position
import app.wikaiwalk.core.photo.Spot
import app.wikaiwalk.core.places.YourPlace
import app.wikaiwalk.core.storage.TextStore
import app.wikaiwalk.core.storage.saved
import app.wikaiwalk.core.wiki.Article
import app.wikaiwalk.core.weather.Weather
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json

/** What an [AutoTour] tells about itself, for its history. */
interface TourLog {
    fun onStart()

    /** The clock runs. */
    fun onRun()
    fun onRest()

    /** The voice has begun to speak about it. */
    fun onStory(article: Article)

    /** It was heard and not skipped. */
    fun onTold(article: Article)

    /** The number of the saved tour. Null when nothing was heard, because there is nothing to keep then. */
    fun onEnd(): Long?

    /** The user walks on with a tour that was over. */
    fun onMore(id: Long)
}

data class WayState(
    /** What is drawn now, or was drawn until the app was ended. Null when nothing is. */
    val tour: Tour? = null,
    /** GPS runs for it. */
    val isOn: Boolean = false,
    /** The user has to say whether to keep it. It can go on meanwhile. */
    val isAsking: Boolean = false,
    /** Thrown away just now, for an undo. */
    val thrown: Tour? = null,
) {
    /** The user draws by hand, and no automatic tour does it. */
    val isByHand: Boolean get() = isOn && tour?.isAutomatic == false

    /** Of a walk by hand that is long enough to be kept. */
    val isLongEnough: Boolean get() = tour != null && tour.meters >= SHORTEST_METERS

    companion object {
        const val SHORTEST_METERS = 50.0
    }
}

/**
 * Draws the way that the user walks, during an automatic tour or when the user wants it, and counts metres, steps and
 * minutes. An automatic tour is kept in [tours] by itself. It writes down what it has about once a minute, so that
 * nothing is lost when Android ends the app. Use it on the main thread only.
 */
class WayRecorder(
    /** Collected only while it draws, because it needs GPS. */
    private val positions: Flow<Position>,
    private val steps: StepSource,
    /** Whether the user wants them and Android allows it. */
    private val countsSteps: Flow<Boolean>,
    private val store: TextStore,
    private val tours: Tours,
    private val clock: Clock,
    private val wallClock: WallClock,
    private val scope: CoroutineScope,
    /** The name of the town there, if the app knows it already. */
    private val townAt: (Spot) -> String? = { null },
    /** The user has been in one place for long, so GPS rests. */
    private val onForgotten: () -> Unit = {},
    /** The weather of now. It may take a while. */
    private val weatherAt: suspend (Spot) -> Weather? = { null },
) : TourLog {
    private val mutableState = MutableStateFlow(WayState())
    val state: StateFlow<WayState> = mutableState

    private var work: Job? = null
    private var tracker = WayTracker()
    private var meter = StepMeter()
    private var rest = Rest(clock)
    private var sinceMillis = 0L

    /** The user had begun to draw before the automatic tour. */
    private var wasByHand = false

    /** When the story about a place began, by its key. */
    private val begun = mutableMapOf<String, Long>()

    /** The weather there then, by the key of the place. Null until it is known. */
    private val skies = mutableMapOf<String, Weather?>()

    init {
        // Android has ended the app on the way.
        store.saved<Tour>(FILE)?.let { left ->
            if (!left.isAutomatic) mutableState.value = WayState(left, isAsking = true)
            else {
                if (left.stops.isNotEmpty()) tours.put(left)
                forget()
            }
        }
    }

    // By the user.

    fun start() {
        if (state.value.tour != null) return goOn()
        begin(isAutomatic = false)
        run()
    }

    fun ask() = mutableState.update { it.copy(isAsking = it.tour != null) }

    /** "Walk on". */
    fun goOn() {
        val now = state.value
        if (now.tour == null || now.tour.isAutomatic) return
        mutableState.update { it.copy(isAsking = false) }
        if (!now.isOn) run()
    }

    /** GPS rests, and the user decides later. */
    fun halt() {
        if (!state.value.isByHand) return
        stopWork()
        write()
        mutableState.update { it.copy(isOn = false, isAsking = true) }
    }

    fun keep(name: String?): Tour? {
        val tour = finished() ?: return null
        val kept = tour.copy(name = name?.trim()?.take(Tours.LONGEST_NAME)?.ifEmpty { null })
        tours.put(kept)
        mutableState.value = WayState()
        forget()
        return kept
    }

    /** It is in no file any more, but [undoThrow] can still bring it back. */
    fun throwAway() {
        val tour = finished() ?: return
        mutableState.value = WayState(thrown = tour)
        forget()
    }

    fun undoThrow() {
        val tour = state.value.thrown ?: return
        // Something new may be drawn already.
        if (state.value.tour != null) return forgetThrown()
        mutableState.value = WayState(tour, isAsking = true)
        write()
    }

    fun forgetThrown() = mutableState.update { it.copy(thrown = null) }

    /** The user has tapped "Listen" there. Another try after a failure counts anew. */
    fun onTap(article: Article) {
        if (state.value.isByHand) begun[article.key] = wallClock.epochMillis()
    }

    /** A story that the user has started has begun, while a walk is drawn. The first time counts. */
    fun onHeard(article: Article) {
        if (article.isOffMap || !state.value.isByHand) return
        onStory(article)
        add(article)
    }

    // By an automatic tour.

    override fun onStart() {
        val before = state.value
        if (before.tour != null && !before.isOn) {
            // An older walk is still waiting for an answer. It isn't a part of this tour.
            if (before.isLongEnough) keep(name = null) else forget()
        }
        // What the user has already drawn is the beginning of the tour.
        wasByHand = state.value.isByHand
        if (wasByHand) mutableState.update { it.copy(tour = it.tour?.copy(isAutomatic = true), isAsking = false) }
        else begin(isAutomatic = true)
    }

    override fun onRun() {
        if (state.value.tour?.isAutomatic == true && !state.value.isOn) run()
    }

    override fun onRest() {
        if (state.value.tour?.isAutomatic != true || !state.value.isOn) return
        stopWork()
        write()
        mutableState.update { it.copy(isOn = false) }
    }

    override fun onStory(article: Article) {
        begun.getOrPut(article.key) { wallClock.epochMillis() }
        if (article.key in skies) return
        val spot = Spot.of(article.latitude, article.longitude) ?: return
        val id = state.value.tour?.id
        skies[article.key] = null
        scope.launch {
            val weather = weatherAt(spot) ?: return@launch
            // Another tour may have begun meanwhile.
            if (state.value.tour?.id != id) return@launch
            skies[article.key] = weather
            change { copy(stops = stops.map { if (it.article.key == article.key) it.copy(weather = weather) else it }) }
        }
    }

    override fun onTold(article: Article) = add(article)

    override fun onEnd(): Long? {
        val tour = finished() ?: return null
        if (tour.stops.isEmpty() && wasByHand) {
            // Nothing was told, but the way was wanted.
            mutableState.value = WayState(tour.copy(isAutomatic = false), isAsking = true)
            write()
            return null
        }
        mutableState.value = WayState()
        forget()
        if (tour.stops.isEmpty()) return null
        tours.put(tour)
        return tour.id
    }

    override fun onMore(id: Long) {
        val tour = tours.all.value.firstOrNull { it.id == id }
        wasByHand = false
        // It stays in the history, and takes its own place again at the end.
        if (tour == null) begin(isAutomatic = true) else set(tour)
    }

    // Both.

    private fun begin(isAutomatic: Boolean) {
        val now = wallClock.epochMillis()
        // The number must be new, also after a clock was set back.
        val id = generateSequence(now) { it + 1 }.first { id -> tours.all.value.none { it.id == id } }
        begun.clear()
        skies.clear()
        set(Tour(id, isAutomatic, startedAtMillis = now))
    }

    private fun set(tour: Tour) {
        stopWork()
        mutableState.value = WayState(tour)
        write()
    }

    private fun run() {
        val tour = state.value.tour ?: return
        tracker = WayTracker(tour.way, tour.meters)
        meter = StepMeter(tour.steps)
        rest = Rest(clock)
        sinceMillis = clock.nowMillis()
        mutableState.update { it.copy(isOn = true) }
        work = scope.launch {
            launch { positions.collect(::onPosition) }
            launch {
                countsSteps.collectLatest { isWanted ->
                    meter.rest()
                    if (isWanted && steps.isThere) steps.counts().collect(::onSteps)
                }
            }
            while (true) {
                delay(WRITE_MILLIS)
                countTime()
                write()
                if (rest.isLong && state.value.isByHand) {
                    onForgotten()
                    return@launch halt()
                }
            }
        }
    }

    private fun onPosition(position: Position) {
        rest.onPosition(position)
        val hasGrown = tracker.on(position)
        val town = state.value.tour?.town ?: tracker.way.lines.firstOrNull()?.firstOrNull()?.let(townAt)
        if (hasGrown || town != state.value.tour?.town) change { copy(way = tracker.way, meters = tracker.meters, town = town) }
    }

    private fun onSteps(count: Long) {
        meter.on(count)
        if (meter.steps != state.value.tour?.steps) change { copy(steps = meter.steps) }
    }

    private fun add(article: Article) = change {
        val place = YourPlace(article, isTappedPoint = article.facts != null, heardAtMillis = begun[article.key] ?: wallClock.epochMillis(), weather = skies[article.key])
        if (stops.any { it.isAbout(article) }) this
        // One that was interrupted by another ends after it, but came first.
        else copy(stops = (stops + place).sortedBy { it.heardAtMillis ?: 0 })
    }

    private fun change(how: Tour.() -> Tour) = mutableState.update { it.copy(tour = it.tour?.how()) }

    private fun countTime() {
        if (!state.value.isOn) return
        val now = clock.nowMillis()
        val new = now - sinceMillis
        sinceMillis = now
        change { copy(walkedMillis = walkedMillis + new, endedAtMillis = wallClock.epochMillis()) }
    }

    private fun stopWork() {
        countTime()
        work?.cancel()
        work = null
    }

    /** Nothing runs for it any more. */
    private fun finished(): Tour? {
        stopWork()
        return state.value.tour
    }

    private fun write() {
        var tour = state.value.tour ?: return
        // Without a story, nothing is kept of a tour. But this way was wanted before the tour, so it must ask.
        if (wasByHand && tour.stops.isEmpty()) tour = tour.copy(isAutomatic = false)
        store.writeSoon(FILE) { Json.encodeToString(tour) }
    }

    private fun forget() = store.writeSoon(FILE) { "null" }

    companion object {
        const val FILE = "way-now.json"
        private const val WRITE_MILLIS = 60_000L
    }
}
