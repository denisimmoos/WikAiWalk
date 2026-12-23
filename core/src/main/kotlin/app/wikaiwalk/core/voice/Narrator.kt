package app.wikaiwalk.core.voice

import app.wikaiwalk.core.wiki.Article
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

/**
 * What is read aloud, in [language]. The [parts] are spoken one after the other. They may still
 * be coming while the first ones are spoken, and can be collected only once.
 */
class Story(val article: Article, val language: String, val parts: Flow<String>)

sealed interface NarratorState {
    data object Idle : NarratorState

    sealed interface WithStory : NarratorState {
        val story: Story
    }

    data class Preparing(override val story: Story) : WithStory
    data class Speaking(override val story: Story) : WithStory

    /** By the user, a phone call, another app or removed headphones. */
    data class Paused(override val story: Story) : WithStory
    data class Finished(override val story: Story) : WithStory
    data class Failed(override val story: Story, val reason: VoiceResult) : WithStory
}

/** Reads one story at a time. Every new story replaces the one before. */
interface Narrator {
    val state: StateFlow<NarratorState>

    fun play(story: Story)
    fun pause()
    fun resume()

    /** Starts the current story again. */
    fun repeat()
    fun stop()
    fun setSpeed(speed: Float)
}
