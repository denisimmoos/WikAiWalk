package app.wikaiwalk.core.ai

/** A service the user can bring an own key for. More follow behind the same interfaces. */
enum class AiService(val title: String) {
    Claude("Claude"),

    /** Google's voice, not its AI. */
    GoogleVoice("Google"),
}

/** A key in the clear. It prints only its end, so that it can't slip into a log or a message. */
class ApiKey private constructor(val secret: String) {
    val lastFour: String get() = secret.takeLast(4)

    override fun toString() = "…$lastFour"

    companion object {
        private const val SHORTEST = 16

        /**
         * Null when the text can't be a key. Copied text often brings spaces and line breaks along.
         * Other characters would make the request fail with the whole key in the error.
         */
        fun of(pasted: String): ApiKey? {
            val text = pasted.filterNot { it.isWhitespace() }
            return if (text.length >= SHORTEST && text.all { it in '!'..'~' }) ApiKey(text) else null
        }
    }
}
