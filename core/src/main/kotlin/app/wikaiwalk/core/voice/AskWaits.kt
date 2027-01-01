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
    /**
     * How long nobody may touch the screen before the guide goes one step on. Null when it never does.
     * With [hasNews], something came that nobody has heard, such as a problem, and reading it takes longer.
     */
    fun millis(quiet: Quiet, hasNews: Boolean = false): Long? = when {
        !goesOn -> null
        quiet == Quiet.Waiting || quiet == Quiet.NoStory -> noHurrySeconds
        quiet == Quiet.Reminded -> moreSeconds
        hasNews -> maxOf(afterAnswerSeconds, NEWS_SECONDS)
        else -> afterAnswerSeconds
    }?.let { it * 1000L }

    /** The switch is no time, so it stays as it is. */
    fun withUsualTimes() = AskWaits(goesOn)

    companion object {
        val ANSWER_SECONDS = 3..30
        val SILENCE_SECONDS = 5..60 step 5
        private const val NEWS_SECONDS = 10
    }
}
