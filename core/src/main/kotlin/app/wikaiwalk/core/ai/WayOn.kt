package app.wikaiwalk.core.ai

import kotlin.random.Random

/** What comes after the answer to a question. The voice speaks a sentence that was cut again, from its beginning. */
sealed interface WayOn {
    /** No story waits for the answer. */
    data object Nothing : WayOn

    /** The question came before the first word of the story. */
    data object Begins : WayOn

    /** With the [sentence] that was cut, if it is known. */
    data class GoesOn(val sentence: String?) : WayOn

    /** The question was about another place than the story, which is about [title]. */
    data class GoesBack(val title: String) : WayOn

    /** Only this last [sentence] is left. When it says goodbye, nobody needs to hear it after the answer. */
    data class Ends(val sentence: String) : WayOn
}

/** How the guide finds back to the story, so that it doesn't sound the same after every question. */
enum class WayBack(val text: String) {
    Wonder("wonder aloud where you were, as in \"Let's continue, where was I?\""),
    Simple("simply say that it goes on, as in \"Right, back to our story.\""),
    Promise("say that you look forward to telling the rest"),
    Check("say that you hope it is clear now, and pick up the thread"),
    Praise("say something kind about the question, and pick up the thread"),
    Invite("invite me to listen on"),
    ;

    companion object {
        /** Never the same one twice in a row. */
        fun after(last: WayBack?, random: Random = Random): WayBack = (entries - setOfNotNull(last)).random(random)
    }
}
