package app.wikaiwalk.core.tour

import app.wikaiwalk.core.Clock
import app.wikaiwalk.core.settings.Settings
import app.wikaiwalk.core.voice.StoryTeller
import app.wikaiwalk.core.wiki.Article
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/** Feeds the rules of the tour with real events and carries out what they decide. Not for several threads. */
class Tour(
    private val surroundings: Surroundings,
    private val teller: StoryTeller,
    private val clock: Clock,
    private val settings: () -> Settings,
    private val scope: CoroutineScope,
) {
    private val mutableState = MutableStateFlow(TourState())
    val state: StateFlow<TourState> = mutableState
    private var following: Job? = null
    private val waiting = ArrayDeque<TourEvent>()
    private var isBusy = false

    init {
        scope.launch { teller.state.collect { send(TourEvent.Story(it)) } }
    }

    fun start() = send(TourEvent.Start)
    fun stop() = send(TourEvent.Stop)
    fun pause() = send(TourEvent.Pause)
    fun resume() = send(TourEvent.Resume)
    fun next() = send(TourEvent.Next)
    fun repeat() = send(TourEvent.Repeat)
    fun listen(article: Article) = send(TourEvent.Listen(article))

    /** An action can cause the next event at once. It then waits until this one is done. */
    private fun send(event: TourEvent) {
        waiting.addLast(event)
        if (isBusy) return
        isBusy = true
        try {
            while (waiting.isNotEmpty()) handle(waiting.removeFirst())
        } finally {
            isBusy = false
        }
    }

    private fun handle(event: TourEvent) {
        val step = mutableState.value.after(event, clock.nowMillis(), settings())
        mutableState.value = step.state
        step.actions.forEach(::carryOut)
        if (step.state.isRunning && following == null) {
            following = scope.launch {
                surroundings.now.collect { send(TourEvent.Around(it.location, it.nearby.articles.orEmpty())) }
            }
        } else if (!step.state.isRunning) {
            following?.cancel()
            following = null
        }
    }

    private fun carryOut(action: TourAction) = when (action) {
        is TourAction.Tell -> teller.tell(action.article, action.length)
        TourAction.PauseStory -> teller.pause()
        TourAction.ResumeStory -> teller.resume()
        TourAction.RepeatStory -> teller.repeat()
        TourAction.StopStory -> teller.stop()
    }
}
