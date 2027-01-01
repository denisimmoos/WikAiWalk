package app.wikaiwalk.core.voice

import kotlinx.serialization.Serializable

/** How long the guide waits while the questions are open, as the user has set it. */
@Serializable
data class AskWaits(
    /** When it is off, the story or the tour waits until the user taps "Back", and the guide only answers. */
    val goesOn: Boolean = true,
    /** From the end of an answer until the story goes on. One of [ANSWER_SECONDS]. */
    val afterAnswerSeconds: Int = 7,
    /** When nothing is asked, until the guide says that there is no hurry. One of [SILENCE_SECONDS]. */
    val noHurrySeconds: Int = 10,
    /** From then until the story goes on. One of [SILENCE_SECONDS]. */
    val moreSeconds: Int = 10,
) {
    /** The switch is no time, so it stays as it is. */
    fun withUsualTimes() = AskWaits(goesOn)

    companion object {
        val ANSWER_SECONDS = 3..30
        val SILENCE_SECONDS = 5..60 step 5
    }
}
