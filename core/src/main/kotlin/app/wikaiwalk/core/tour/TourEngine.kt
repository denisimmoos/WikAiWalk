package app.wikaiwalk.core.tour

import app.wikaiwalk.core.location.LocationStatus
import app.wikaiwalk.core.location.Position
import app.wikaiwalk.core.location.distanceMeters
import app.wikaiwalk.core.ranking.Spot
import app.wikaiwalk.core.ranking.rank
import app.wikaiwalk.core.settings.Settings
import app.wikaiwalk.core.voice.StoryLength
import app.wikaiwalk.core.voice.StoryState
import app.wikaiwalk.core.wiki.Article

enum class TourPhase {
    Stopped,

    /** The position is missing or too rough. */
    Searching,
    Walking,

    /** A spot was chosen, its first words are on the way. */
    Preparing,
    Speaking,

    /** The time of rest after a story. */
    Quiet,
}

/** Everything the tour knows. Times are those of the app's clock. */
data class TourState(
    val phase: TourPhase = TourPhase.Stopped,
    val isPaused: Boolean = false,
    /** The spot of the current story. */
    val current: Article? = null,
    /** The user chose the current spot, so walking away doesn't drop it. */
    val isChosenByUser: Boolean = false,
    val quietUntilMillis: Long = 0,
    /** Keys of the articles that were heard on this tour. */
    val heard: Set<String> = emptySet(),
    /** Keys of the articles whose story failed, with the time to try them again. */
    val failed: Map<String, Long> = emptyMap(),
    val articles: List<Article> = emptyList(),
    val location: LocationStatus = LocationStatus.Searching,
    val trusted: TrustedPosition = TrustedPosition(),
) {
    val isRunning: Boolean get() = phase != TourPhase.Stopped
}

sealed interface TourEvent {
    /** [heard] is filled when an interrupted tour goes on. */
    data class Start(val heard: Set<String> = emptySet()) : TourEvent
    data object Stop : TourEvent
    data object Pause : TourEvent
    data object Resume : TourEvent
    data object Next : TourEvent
    data object Repeat : TourEvent
    data class Listen(val article: Article) : TourEvent

    /** Comes at least once a second as long as there is a position, so it also moves the time on. */
    data class Around(val location: LocationStatus, val articles: List<Article>) : TourEvent
    data class Story(val state: StoryState) : TourEvent
}

sealed interface TourAction {
    data class Tell(val article: Article, val length: StoryLength) : TourAction
    data object PauseStory : TourAction
    data object ResumeStory : TourAction
    data object RepeatStory : TourAction
    data object StopStory : TourAction
}

data class TourStep(val state: TourState, val actions: List<TourAction> = emptyList())

/** The rules of the tour. The same events always give the same tour. */
fun TourState.after(event: TourEvent, nowMillis: Long, settings: Settings): TourStep = when (event) {
    is TourEvent.Start -> if (isRunning) {
        TourStep(this)
    } else {
        TourStep(TourState(TourPhase.Searching, heard = event.heard), listOf(TourAction.StopStory))
    }
    TourEvent.Stop -> TourStep(TourState(), listOf(TourAction.StopStory))
    TourEvent.Pause -> pause()
    TourEvent.Resume -> resume()
    TourEvent.Next -> next()
    TourEvent.Repeat -> if (phase == TourPhase.Speaking || !isRunning) {
        TourStep(copy(isPaused = false), listOf(TourAction.RepeatStory))
    } else {
        TourStep(this)
    }
    is TourEvent.Listen -> listen(event.article)
    is TourEvent.Around -> if (isRunning) around(event, nowMillis, settings) else TourStep(this)
    is TourEvent.Story -> if (isRunning) story(event.state, nowMillis, settings) else TourStep(this)
}

private fun TourState.pause(): TourStep = when (phase) {
    TourPhase.Stopped -> TourStep(this, listOf(TourAction.PauseStory))
    TourPhase.Speaking -> TourStep(copy(isPaused = true), listOf(TourAction.PauseStory))
    // Nothing was heard yet, so the spot is simply announced again later.
    TourPhase.Preparing -> TourStep(walkOn().copy(isPaused = true), listOf(TourAction.StopStory))
    else -> TourStep(copy(isPaused = true))
}

private fun TourState.resume(): TourStep = when (phase) {
    TourPhase.Stopped, TourPhase.Speaking -> TourStep(copy(isPaused = false), listOf(TourAction.ResumeStory))
    else -> TourStep(copy(isPaused = false))
}

private fun TourState.next(): TourStep = when (phase) {
    TourPhase.Stopped -> TourStep(this, listOf(TourAction.StopStory))
    TourPhase.Preparing, TourPhase.Speaking ->
        TourStep(walkOn().copy(heard = heard + setOfNotNull(current?.key), isPaused = false), listOf(TourAction.StopStory))
    TourPhase.Quiet -> TourStep(walkOn().copy(isPaused = false))
    TourPhase.Searching, TourPhase.Walking -> TourStep(copy(isPaused = false))
}

private fun TourState.listen(article: Article): TourStep {
    val tell = listOf(TourAction.Tell(article, StoryLength.WholeArticle))
    if (!isRunning) return TourStep(this, tell)
    return TourStep(
        copy(phase = TourPhase.Preparing, current = article, isChosenByUser = true, isPaused = false),
        tell,
    )
}

private fun TourState.around(event: TourEvent.Around, nowMillis: Long, settings: Settings): TourStep {
    val found = event.location as? LocationStatus.Found
    val updated = copy(
        location = event.location,
        articles = event.articles,
        trusted = if (found == null) trusted else trusted.after(found.position),
    )
    val here = updated.usablePosition(settings)
    return when (phase) {
        TourPhase.Preparing -> {
            val isGone = here != null && !isChosenByUser && current != null &&
                current.distanceFrom(here.latitude, here.longitude) > settings.announceWithinMeters * WALKED_AWAY
            if (isGone) TourStep(updated.walkOn(), listOf(TourAction.StopStory)) else TourStep(updated)
        }
        TourPhase.Quiet -> if (nowMillis < quietUntilMillis) TourStep(updated) else updated.walkOn().announce(nowMillis, settings)
        TourPhase.Searching, TourPhase.Walking -> updated.announce(nowMillis, settings)
        TourPhase.Speaking, TourPhase.Stopped -> TourStep(updated)
    }
}

private fun TourState.announce(nowMillis: Long, settings: Settings): TourStep {
    val here = usablePosition(settings) ?: return TourStep(copy(phase = TourPhase.Searching))
    val walking = copy(phase = TourPhase.Walking)
    if (isPaused) return TourStep(walking)
    val spot = candidates(here, settings)
        .firstOrNull { it.distanceMeters <= settings.announceWithinMeters && (failed[it.article.key] ?: 0) <= nowMillis }
        ?: return TourStep(walking)
    return TourStep(
        copy(phase = TourPhase.Preparing, current = spot.article, isChosenByUser = false),
        listOf(TourAction.Tell(spot.article, StoryLength.Introduction)),
    )
}

private fun TourState.story(story: StoryState, nowMillis: Long, settings: Settings): TourStep {
    // Late news of an earlier story change nothing.
    if (current == null || (story as? StoryState.About)?.article?.key != current.key) return TourStep(this)
    val quiet = copy(phase = TourPhase.Quiet, current = null, isPaused = false, quietUntilMillis = nowMillis + settings.quietMillis)
    return when (story) {
        is StoryState.Speaking -> TourStep(copy(phase = TourPhase.Speaking, isPaused = false, heard = heard + current.key))
        is StoryState.Paused ->
            if (phase == TourPhase.Preparing && !isChosenByUser) {
                // Android doesn't let the story begin, probably because of a call. The spot gets another chance.
                TourStep(quiet.copy(quietUntilMillis = nowMillis + CALL_PAUSE_MILLIS), listOf(TourAction.StopStory))
            } else {
                // The user, a call or removed headphones paused it.
                TourStep(copy(phase = TourPhase.Speaking, isPaused = true))
            }
        is StoryState.Finished -> TourStep(quiet.copy(heard = heard + current.key))
        is StoryState.Failed -> TourStep(
            quiet.copy(heard = heard - current.key, failed = failed + (current.key to nowMillis + TRY_AGAIN_MILLIS)),
        )
        is StoryState.Preparing, StoryState.Idle -> TourStep(this)
    }
}

private fun TourState.walkOn() = copy(phase = TourPhase.Walking, current = null, isChosenByUser = false)

/** The position, if it is new and exact enough to say where the user stands. */
private fun TourState.usablePosition(settings: Settings): Position? {
    val found = location as? LocationStatus.Found ?: return null
    return trusted.position?.takeIf {
        found.ageSeconds <= OLDEST_POSITION_SECONDS && found.position.accuracyMeters <= settings.announceWithinMeters
    }
}

/** Spots that are worth a story and were not heard yet, the best first. */
private fun TourState.candidates(here: Position, settings: Settings): List<Spot> =
    rank(articles, here.latitude, here.longitude, settings.weights)
        .filter { it.score.total >= settings.minimumScore && it.article.key !in heard }

/** The closest spot that can be announced, to show the user where to go. */
fun TourState.nextSpot(settings: Settings): Spot? {
    val here = trusted.position?.takeIf { isRunning } ?: return null
    return candidates(here, settings).filter { it.article.key != current?.key }.minByOrNull { it.distanceMeters }
}

/**
 * GPS can jump by hundreds of metres between houses. A position that nobody can have walked
 * to is believed only after it was confirmed for [CONFIRM_MILLIS].
 */
data class TrustedPosition(
    val position: Position? = null,
    private val doubtful: Position? = null,
    private val doubtfulSinceMillis: Long = 0,
) {
    fun after(new: Position): TrustedPosition = when {
        new == position || new == doubtful -> this
        position == null || canReach(position, new) -> TrustedPosition(new)
        doubtful == null || !canReach(doubtful, new) -> copy(doubtful = new, doubtfulSinceMillis = new.timeMillis)
        new.timeMillis - doubtfulSinceMillis >= CONFIRM_MILLIS -> TrustedPosition(new)
        else -> copy(doubtful = new)
    }

    private fun canReach(from: Position, to: Position): Boolean {
        val seconds = (to.timeMillis - from.timeMillis).coerceAtLeast(0) / 1000.0
        val meters = distanceMeters(from.latitude, from.longitude, to.latitude, to.longitude)
        return meters <= FASTEST_METERS_PER_SECOND * seconds + from.accuracyMeters + to.accuracyMeters
    }

    private companion object {
        const val CONFIRM_MILLIS = 10_000L

        /** A fast bicycle. */
        const val FASTEST_METERS_PER_SECOND = 10.0
    }
}

private const val OLDEST_POSITION_SECONDS = 15
private const val TRY_AGAIN_MILLIS = 3 * 60_000L
private const val CALL_PAUSE_MILLIS = 20_000L

/** A bit more than the announcement distance, so that a wobbling position doesn't drop a story. */
private const val WALKED_AWAY = 1.5
