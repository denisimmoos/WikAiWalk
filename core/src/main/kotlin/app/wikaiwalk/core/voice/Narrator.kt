package app.wikaiwalk.core.voice

import app.wikaiwalk.core.wiki.Article
import java.io.File
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlin.math.pow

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

/**
 * What the player does with every voice. It costs nothing, while Google would count the marks for
 * the pitch as characters. [pitch] is in half tones, and 0 is the voice as it is.
 */
data class VoiceSound(val speed: Float = 1f, val pitch: Int = 0) {
    val pitchFactor: Float get() = 2f.pow(pitch.coerceIn(-MOST_PITCH, MOST_PITCH) / 12f)

    companion object {
        /** Further away, a voice sounds like a cartoon. */
        const val MOST_PITCH = 5
    }
}

/** Reads one story at a time. Every new story replaces the one before. */
interface Narrator {
    val state: StateFlow<NarratorState>

    /** The number of the part of the story that is spoken, from 0. */
    val part: StateFlow<Int>

    /** How much of this part is already spoken, from 0 to 1. */
    fun progress(): Float

    /** Begins with the part [from], when the ones before were already heard. */
    fun play(story: Story, from: Int = 0)
    fun pause()

    /** Paused by a phone call or the sound of another app, and goes on by itself when that is over. */
    val isHeldByPhone: Boolean get() = false
    fun resume()

    /**
     * After [pause]: goes back to the beginning of the sentence that was cut. Its number in the part, from 0,
     * or the number after the last one when the part was just over.
     */
    suspend fun backToSentence(): Int

    /** After [backToSentence]: forward again to where it was cut, so that nothing is said twice. */
    fun backToCut()

    /** The rest is not needed any more. The story is over, but can still be repeated. */
    fun finish()

    /** Starts the current story again. */
    fun repeat()
    fun stop()

    /** The sounds of these [parts] in their order, if all of them were spoken for the current story. The next one deletes them. */
    fun spoken(parts: List<String>, language: String): List<File>? = null
    fun setSound(sound: VoiceSound)
}
