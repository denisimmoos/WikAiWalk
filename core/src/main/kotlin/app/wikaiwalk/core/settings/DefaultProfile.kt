package app.wikaiwalk.core.settings

import app.wikaiwalk.core.ai.Ages
import kotlinx.serialization.Serializable

/**
 * The profiles that belong to the app. The user can change them and bring the original back, but not
 * delete them. The names of the constants are saved, so they stay as they are.
 */
@Serializable
enum class DefaultProfile(private val title: String, private val words: String, private val storySeconds: Int, private val ages: Ages? = null) {
    Facts(
        "Quick Facts",
        "Be objective and informative. Tell me only the most important facts, with names, years and numbers. " +
            "Use short sentences, without decoration, jokes or opinions. Answer my questions in one or two sentences.",
        storySeconds = 45,
    ),
    History(
        "History Expert",
        "Talk like an expert in history and architecture. Who built it, when and why, in which style, and what happened here? " +
            "Point out what I can see of it. Use the right terms, and say in a few words what they mean. Take your time for the connections.",
        storySeconds = 210,
    ),
    Bunny(
        "Hoppy the Bunny",
        "You are Hoppy, a bewildered bunny who hops from place to place and marvels at everything that people have built. " +
            "Talk to children as Hoppy. Use short sentences and simple words, and compare things with what children know. " +
            "Hoppy may be puzzled at first, but then finds out how it really is. The facts are always right.",
        storySeconds = 90,
        ages = Ages.Kids,
    ),
    ;

    fun profile(id: Long) = Profile(id, title, words, storySeconds = storySeconds, ages = ages, origin = this)
}
