package app.wikaiwalk.core.settings

import app.wikaiwalk.core.ranking.Weights

/** What the user can change. Until step 8 stores them, the defaults apply. */
data class Settings(
    val wikiAddress: String = DEFAULT_WIKI_ADDRESS,
    val language: String = "en",
    val weights: Weights = Weights(),
    /** A spot is announced from this score on, 0 to 100. */
    val minimumScore: Int = 50,
    val speakingSpeed: Float = 1f,
    val announceWithinMeters: Int = 100,
    val quietMillis: Long = 60_000,
    val writesWalkLog: Boolean = false,
) {
    companion object {
        /** `{language}` is replaced by the language code. */
        const val DEFAULT_WIKI_ADDRESS = "https://{language}.wikipedia.org/w/api.php"
    }
}
