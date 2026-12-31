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
    private val recent = mutableMapOf<Sentence, List<String>>()

    /**
     * At the start of a tour, so that they are there in time. Fails silently: then only the text on the screen asks.
     * One [Part] at a time, so that sentences that came with a newer version don't replace the others.
     */
    suspend fun prepare() {
        val language = language()
        if (language.isEnglish) return
        for (part in Part.entries) {
            if (known[language]?.keys.orEmpty().containsAll(part.sentences.map { it.name })) continue
            val answer = try {
                write(promptFor(language, part))
            } catch (_: AiException) {
                return
            }
            val sentences = read(answer).filterKeys { name -> part.sentences.any { it.name == name } }
            if (sentences.size < part.sentences.size) continue
            known = known + (language to known[language].orEmpty() + sentences)
            store.writeSoon(FILE) { Json.encodeToString(known) }
        }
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
            Kind.Rain -> if (line.inMinutes <= MOST_MINUTES) Sentence.RainMinutes else Sentence.RainHours
            Kind.Snow -> Sentence.Snow
            Kind.Thunderstorm -> Sentence.Thunderstorm
            Kind.Sunset -> Sentence.Sunset
            Kind.SunsetClear -> Sentence.SunsetClear
        }
        val own = known[language]?.get(sentence.name)
        val choice = own ?: ENGLISH.getValue(sentence)
        val before = recent[sentence].orEmpty()
        val chosen = (choice - before.toSet()).ifEmpty { choice }.random(random)
        recent[sentence] = (before + chosen).takeLast((choice.size / 2).coerceAtLeast(1))
        val number = when (sentence.mark) {
            MORE -> line.moreMinutes
            // Rounded up, because it is about "within".
            HOURS -> ((line.inMinutes + 59) / 60).coerceAtLeast(2)
            MINUTES -> if (line.kind == Kind.Rain) (line.inMinutes + 9) / 10 * 10 else ((line.inMinutes + 2) / 5 * 5).coerceAtLeast(5)
            else -> 0
        }
        val text = sentence.mark?.let { chosen.replace(it, "$number") } ?: chosen
        return Words(text, if (own == null) "en" else language, canBeSaid = own != null || language.isEnglish)
    }

    data class Words(val text: String, val language: String, val canBeSaid: Boolean)

    private val String.isEnglish get() = substringBefore('-') == "en"

    /** The [mark] stands for a number that is only known when the guide speaks. */
    internal enum class Sentence(val task: String, val mark: String? = MORE) {
        Five("the tour ends in five minutes, and you ask whether we walk on together"),
        Few("the tour ends in a few minutes, and you ask whether we walk on together"),
        Nothing("the tour is nearly over and nothing new is near, but you offer to walk on together"),
        Last("the time is up, and you ask whether we walk on together"),
        Nice("I have just added time, and you are happy about it", mark = null),
        Bye("the tour is over, and you say goodbye and thank me for walking with you", mark = null),
        RainMinutes("rain is likely within the next $MINUTES minutes", MINUTES),
        RainHours("rain is likely within the next $HOURS hours", HOURS),
        Snow("snow is likely within the next $HOURS hours", HOURS),
        Thunderstorm("a thunderstorm is likely within the next $HOURS hours, and you want us to be safe", HOURS),
        Sunset("the sun sets in about $MINUTES minutes, and nobody knows whether clouds hide it", MINUTES),
        SunsetClear("the sun sets in about $MINUTES minutes, the sky is nearly clear, and the light is beautiful for photos", MINUTES),
    }

    /** What the AI writes at once. */
    internal enum class Part(val sentences: List<Sentence>, val each: Int, val wishes: String) {
        End(
            listOf(Sentence.Five, Sentence.Few, Sentence.Nothing, Sentence.Last, Sentence.Nice, Sentence.Bye), 3,
            "Where $MORE stands below, say that a tap on the plus gives $MORE more minutes.",
        ),
        Sky(
            listOf(Sentence.RainMinutes, Sentence.RainHours, Sentence.Snow, Sentence.Thunderstorm, Sentence.Sunset, Sentence.SunsetClear), 5,
            "Those of one moment differ clearly in what they say and how they begin. For bad weather, one only says how soon it may come, " +
                "one thinks of a raincoat, one of an umbrella or warm clothes, one of a dry or safe place for then, and one is a little funny, but not about a thunderstorm. " +
                "A forecast is never certain, so call it likely or say that you expect it. For the sunset, one only says when it is, one thinks of photos, " +
                "one of a place with a wide view, one of the evening that begins, and one enjoys the moment.",
        ),
    }

    companion object {
        const val FILE = "guide-words.json"
        private const val MORE = "{more}"
        private const val MINUTES = "{minutes}"
        private const val HOURS = "{hours}"

        /** A longer time is said in hours. */
        private const val MOST_MINUTES = 90
        private const val LONGEST = 240
        private const val ASKING_MINUTES = (AutoTour.ASKING_MILLIS / 60_000).toInt()

        internal fun promptFor(language: String, part: Part): Prompt {
            val name = Locale.forLanguageTag(language).getDisplayLanguage(Locale.ENGLISH)
            return Prompt(
                rules = "You are a warm, friendly walking guide. You write what you say aloud between two stories, in $name ($language). " +
                    "Each sentence is short, natural and spoken. No names of places, no emojis, no quotation marks.",
                material = part.sentences.joinToString("\n", prefix = "The moments:\n") {
                    "${it.name}: ${it.task}." + it.mark?.let { mark -> " Write $mark exactly like that, once, as it stands for a number." }.orEmpty()
                },
                task = "Write ${part.each} different ones for each moment, each at most 25 words long. ${part.wishes} Answer only with ${part.sentences.size * part.each} lines, " +
                    "each with the name of the moment as above, a colon and the words. Keep the names of the moments in English.",
            )
        }

        /** Only what is surely right, because the user would hear the rest. */
        internal fun read(answer: String): Map<String, List<String>> = answer.lines().mapNotNull { line ->
            val name = line.substringBefore(':').trim { !it.isLetter() }
            val sentence = Sentence.entries.firstOrNull { it.name.equals(name, ignoreCase = true) } ?: return@mapNotNull null
            val words = line.substringAfter(':', "").trim { it.isWhitespace() || it in "\"*„“”«»" }
            val rest = sentence.mark?.let { words.replace(it, "") } ?: words
            if (words.isEmpty() || words.length > LONGEST || sentence.mark?.let { it !in words } == true || rest.any { it in "{}<>[]" }) null else sentence.name to words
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
            Sentence.RainMinutes to listOf(
                "I expect rain within the next $MINUTES minutes. Have you got your raincoat with you?",
                "A little warning from me: it will probably rain within the next $MINUTES minutes.",
                "Keep your umbrella close. Rain is likely in the next $MINUTES minutes.",
                "The clouds have plans. Within $MINUTES minutes we may well get wet, so think of a dry place.",
                "Time to look for your raincoat! Rain is likely within the next $MINUTES minutes.",
            ),
            Sentence.RainHours to listOf(
                "I expect rain within the next $HOURS hours. Have you got your raincoat with you?",
                "A little warning from me: it will probably rain within the next $HOURS hours.",
                "Do you have an umbrella with you? Rain is likely in the next $HOURS hours.",
                "Rain is likely within the next $HOURS hours. A nice café could be a good plan for later.",
                "The sky has plans for us. Within $HOURS hours we may well get wet, so keep your raincoat ready.",
            ),
            Sentence.Snow to listOf(
                "I expect snow within the next $HOURS hours. Do you have warm gloves?",
                "Snow is likely in the next $HOURS hours. Mind your step, it can get slippery.",
                "Button up your coat! Within the next $HOURS hours it will probably snow.",
                "With a little luck, everything turns white. Snow is likely within $HOURS hours.",
            ),
            Sentence.Thunderstorm to listOf(
                "A thunderstorm is likely within the next $HOURS hours. Let's stay close to a building where we can go in.",
                "Please keep an eye on the sky. I expect a thunderstorm within the next $HOURS hours.",
                "Thunder and lightning are likely in the next $HOURS hours. When you hear the first thunder, please go inside.",
                "A warning from me: within $HOURS hours there will probably be a thunderstorm. Take your raincoat, and stay away from open fields and single trees.",
            ),
            Sentence.Sunset to listOf(
                "The sun sets in about $MINUTES minutes.",
                "In about $MINUTES minutes the sun goes down. If the clouds let it through, that is a good moment for a photo.",
                "It will get dark soon. The sun sets in about $MINUTES minutes.",
                "The evening is coming. We have about $MINUTES minutes until the sun sets.",
                "The sun says goodbye in about $MINUTES minutes. Maybe we find a place with a wide view.",
            ),
            Sentence.SunsetClear to listOf(
                "The sun sets in about $MINUTES minutes. Now comes the most beautiful light for your photos.",
                "Get your camera ready! In about $MINUTES minutes the sun goes down, and the sky is nearly clear.",
                "We have about $MINUTES minutes until sunset. A place with a wide view would be lovely now.",
                "Look how warm the light is getting. The sun sets in about $MINUTES minutes.",
                "The sky is nearly clear, and the sun sets in about $MINUTES minutes. Let's enjoy it.",
            ),
        )
    }
}
