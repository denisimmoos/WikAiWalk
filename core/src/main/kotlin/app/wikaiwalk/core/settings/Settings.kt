package app.wikaiwalk.core.settings

/** What the user can change. Until step 8 stores them, the defaults apply. */
data class Settings(
    val wikiAddress: String = DEFAULT_WIKI_ADDRESS,
    val language: String = "en",
    val speakingSpeed: Float = 1f,
) {
    companion object {
        /** `{language}` is replaced by the language code. */
        const val DEFAULT_WIKI_ADDRESS = "https://{language}.wikipedia.org/w/api.php"
    }
}
