package app.wikaiwalk.core.walk

import app.wikaiwalk.core.ai.AiException
import app.wikaiwalk.core.ai.Prompt
import app.wikaiwalk.core.storage.TextStore
import app.wikaiwalk.core.storage.saved
import app.wikaiwalk.core.walk.GuideLine.Kind
import java.util.Locale
import kotlin.random.Random
import kotlinx.serialization.json.Json

/**
 * The few sentences of the guide between two stories. In English they come with the app. In another language the AI
 * writes them once, and they are kept, so that a tour costs nothing more and needs no internet for them.
 */
class GuideWords(
    private val store: TextStore,
    private val language: () -> String,
    private val random: Random = Random,
    private val write: suspend (Prompt) -> String,
) {
    /** By language, and then by [Sentence]. */
    private var known: Map<String, Map<String, List<String>>> = store.saved<Map<String, Map<String, List<String>>>>(FILE).orEmpty()
    private val last = mutableMapOf<Sentence, String>()

    /** At the start of a tour, so that they are there in time. Fails silently: then only the text on the screen asks. */
    suspend fun prepare() {
        val language = language()
        if (language.isEnglish || language in known) return
        val answer = try {
            write(promptFor(language))
        } catch (_: AiException) {
            return
        }
        val sentences = read(answer)
        if (sentences.size < Sentence.entries.size) return
        known = known + (language to sentences)
        store.writeSoon(FILE) { Json.encodeToString(known) }
    }

    /** What the guide says now, never the same words twice in a row. [Words.canBeSaid] is false when they are only for the screen. */
    fun wordsFor(line: GuideLine): Words {
        val language = language()
        val sentence = when (line.kind) {
            Kind.Ask -> if (line.leftMinutes == ASKING_MINUTES) Sentence.Five else Sentence.Few
            Kind.AskNothingNear -> Sentence.Nothing
            Kind.AskLast -> Sentence.Last
            Kind.Nice -> Sentence.Nice
            Kind.Bye -> Sentence.Bye
        }
        val own = known[language]?.get(sentence.name)
        val choice = own ?: ENGLISH.getValue(sentence)
        val chosen = (choice - setOfNotNull(last[sentence])).ifEmpty { choice }.random(random)
        last[sentence] = chosen
        return Words(chosen.replace(MORE, "${line.moreMinutes}"), if (own == null) "en" else language, canBeSaid = own != null || language.isEnglish)
    }

    data class Words(val text: String, val language: String, val canBeSaid: Boolean)

    private val String.isEnglish get() = substringBefore('-') == "en"

    internal enum class Sentence(val task: String, val asks: Boolean = true) {
        Five("the tour ends in five minutes, and you ask whether we walk on together"),
        Few("the tour ends in a few minutes, and you ask whether we walk on together"),
        Nothing("the tour is nearly over and nothing new is near, but you offer to walk on together"),
        Last("the time is up, and you ask whether we walk on together"),
        Nice("I have just added time, and you are happy about it", asks = false),
        Bye("the tour is over, and you say goodbye and thank me for walking with you", asks = false),
    }

    companion object {
        const val FILE = "guide-words.json"
        private const val MORE = "{more}"
        private const val LONGEST = 240
        private const val ASKING_MINUTES = (AutoTour.ASKING_MILLIS / 60_000).toInt()

        internal fun promptFor(language: String): Prompt {
            val name = Locale.forLanguageTag(language).getDisplayLanguage(Locale.ENGLISH)
            return Prompt(
                rules = "You are a warm, friendly walking guide. You write what you say aloud between two stories, in $name ($language). " +
                    "Each sentence is short, natural and spoken. No names of places, no emojis, no quotation marks.",
                material = Sentence.entries.joinToString("\n", prefix = "The moments:\n") {
                    "${it.name}: ${it.task}." + if (it.asks) " Say that a tap on the plus gives $MORE more minutes, and write $MORE exactly like that, as it stands for a number." else ""
                },
                task = "Write three different ones for each moment, each at most 25 words long. Answer only with 18 lines, " +
                    "each with the name of the moment as above, a colon and the words. Keep the names of the moments in English.",
            )
        }

        /** Only what is surely right, because the user would hear the rest. */
        internal fun read(answer: String): Map<String, List<String>> = answer.lines().mapNotNull { line ->
            val name = line.substringBefore(':').trim { !it.isLetter() }
            val sentence = Sentence.entries.firstOrNull { it.name.equals(name, ignoreCase = true) } ?: return@mapNotNull null
            val words = line.substringAfter(':', "").trim { it.isWhitespace() || it in "\"*„“”«»" }
            val rest = words.replace(MORE, "")
            if (words.isEmpty() || words.length > LONGEST || (MORE in words) != sentence.asks || rest.any { it in "{}<>[]" }) null else sentence.name to words
        }.groupBy({ it.first }, { it.second })

        private val ENGLISH = mapOf(
            Sentence.Five to listOf(
                "Your tour ends in five minutes. Shall we walk on together? Tap the plus, and we have $MORE minutes more.",
                "Five more minutes, then our tour is over. If you like, tap the plus for $MORE minutes more.",
                "We have five minutes left. I would love to go on. One tap on the plus gives us $MORE more minutes.",
            ),
            Sentence.Few to listOf(
                "Your tour ends in a few minutes. Shall we walk on together? Tap the plus, and we have $MORE minutes more.",
                "Only a few minutes are left. If you like, tap the plus for $MORE minutes more.",
                "We are nearly at the end. I would love to go on. One tap on the plus gives us $MORE more minutes.",
            ),
            Sentence.Nothing to listOf(
                "Your tour is nearly over, and I know nothing new near here. If you want to walk on anyway, tap the plus for $MORE minutes more.",
                "We are nearly at the end, and nothing new is close by. A tap on the plus gives us $MORE more minutes to find something.",
            ),
            Sentence.Last to listOf(
                "The time is up. Shall we walk on together? Tap the plus, and we have $MORE minutes more.",
                "That was the last minute of our tour. If you like, tap the plus for $MORE minutes more.",
            ),
            Sentence.Nice to listOf(
                "Wonderful, I was hoping you would say that!",
                "How nice! Then let's see what else we find.",
                "I am happy that you stay. On we go!",
                "Great, there is so much more to see. Lead the way!",
            ),
            Sentence.Bye to listOf(
                "That was our tour. Thank you for walking with me. See you soon!",
                "Here our tour ends. It was lovely to walk with you. Goodbye!",
                "That's it for today. Thank you for your company, and enjoy the rest of your day!",
            ),
        )
    }
}
