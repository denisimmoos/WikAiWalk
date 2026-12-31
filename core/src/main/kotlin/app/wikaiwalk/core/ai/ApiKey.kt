package app.wikaiwalk.core.ai

/** A service the user can bring an own key for. More follow behind the same interfaces. */
enum class AiService(
    val title: String,
    /** Where the user gets a key and pays. */
    val site: String,
    /** The page with the real costs, where the service has one. */
    val bill: String? = null,
) {
    Claude("Claude", "platform.claude.com", "https://platform.claude.com/spending/cost"),
    ChatGpt("ChatGPT", "platform.openai.com", "https://platform.openai.com/settings/organization/analytics/usage"),
    Gemini("Gemini", "aistudio.google.com", "https://aistudio.google.com/spend"),

    /** Its key is also good for an internet search. */
    DeepSeek("DeepSeek", "platform.deepseek.com", "https://platform.deepseek.com/usage"),

    /** Google's voice, not its AI. */
    GoogleVoice("Google", "console.cloud.google.com"),

    /** Not an AI, but it also needs a key: opening hours and small sights. */
    Geoapify("Geoapify", "myprojects.geoapify.com"),

    /** Not an AI either: it searches the internet. */
    Tavily("Tavily", "app.tavily.com"),

    /** The weather, for the map and for photos. */
    OpenWeather("OpenWeather", "openweathermap.org"),
    ;

    companion object {
        val FOR_STORIES = listOf(Claude, ChatGpt, Gemini, DeepSeek)

        /** Older versions had services that are gone. */
        fun isKnown(name: String): Boolean = entries.any { it.name == name }

        /** Those that can search the internet. */
        val FOR_SEARCHES = listOf(Tavily, DeepSeek)
    }
}

/** A key in the clear. It prints only its end, so that it can't slip into a log or a message. */
class ApiKey private constructor(val secret: String) {
    val lastFour: String get() = secret.takeLast(4)

    override fun toString() = "…$lastFour"

    /** What a service says about a problem, short enough to show. Hardly any repeats the key, but nothing may depend on that. */
    fun hideIn(message: String?): String? = message?.replace(secret, toString())?.take(LONGEST_DETAIL)?.ifBlank { null }

    companion object {
        private const val LONGEST_DETAIL = 300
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
