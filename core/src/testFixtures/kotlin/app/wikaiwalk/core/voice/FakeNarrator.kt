package app.wikaiwalk.core.voice

import kotlinx.coroutines.flow.MutableStateFlow

/** Says nothing, but remembers what it was told. The test decides when a story ends. */
class FakeNarrator : Narrator {
    override val state = MutableStateFlow<NarratorState>(NarratorState.Idle)
    override val part = MutableStateFlow(0)
    val played = mutableListOf<Story>()

    /** As during a phone call, when Android gives no sound to other apps. */
    var isBlocked = false

    /** How much of the part was spoken. */
    var progress = 0f
    override fun progress() = progress

    override fun play(story: Story, from: Int) {
        played += story
        part.value = from
        state.value = if (isBlocked) NarratorState.Paused(story) else NarratorState.Speaking(story)
    }

    override var isHeldByPhone = false

    /** The sound of another app begins. */
    fun hold() {
        pause()
        isHeldByPhone = true
    }

    override fun pause() = change { NarratorState.Paused(it) }.also { isHeldByPhone = false }

    override fun resume() = change { NarratorState.Speaking(it) }

    /** The sentence that is spoken when a question comes. */
    var sentence = 0

    /** False once the cut sentence would be said again from its beginning. */
    var isAtCut = true

    override suspend fun backToSentence() = sentence.also { isAtCut = false }

    override fun backToCut() {
        isAtCut = true
    }

    override fun repeat() = change { NarratorState.Speaking(it) }

    override fun stop() {
        state.value = NarratorState.Idle
    }

    override fun setSound(sound: VoiceSound) = Unit

    override fun finish() = change { NarratorState.Finished(it) }

    fun fail(reason: VoiceResult) = change { NarratorState.Failed(it, reason) }

    private fun change(next: (Story) -> NarratorState) {
        (state.value as? NarratorState.WithStory)?.let { state.value = next(it.story) }
    }
}
