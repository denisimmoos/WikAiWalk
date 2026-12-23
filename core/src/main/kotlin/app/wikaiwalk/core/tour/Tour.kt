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
    private val memory: TourMemory,
    private val log: WalkLog,
    private val clock: Clock,
    private val settings: () -> Settings,
    private val scope: CoroutineScope,
) {
    private val mutableState = MutableStateFlow(TourState())
    val state: StateFlow<TourState> = mutableState
    private val mutableInterrupted = MutableStateFlow(memory.interrupted())

    /** Not null when Android has ended the app in the middle of a tour. The user decides whether it goes on. */
    val interrupted: StateFlow<Set<String>?> = mutableInterrupted
    private var following: Job? = null
    private val waiting = ArrayDeque<TourEvent>()
    private var isBusy = false

    init {
        scope.launch { teller.state.collect { send(TourEvent.Story(it)) } }
    }

    fun start() = send(TourEvent.Start())

    fun continueInterrupted() = send(TourEvent.Start(interrupted.value.orEmpty()))

    fun forgetInterrupted() {
        memory.forget()
        mutableInterrupted.value = null
    }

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
        val before = mutableState.value
        val step = before.after(event, clock.nowMillis(), settings())
        mutableState.value = step.state
        remember(before, step.state)
        if (settings().writesWalkLog) log.record(event, before, step.state)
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

    private fun remember(before: TourState, after: TourState) {
        if (after.isRunning && (!before.isRunning || before.heard != after.heard)) {
            memory.save(after.heard)
            mutableInterrupted.value = null
        } else if (before.isRunning && !after.isRunning) {
            memory.forget()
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
