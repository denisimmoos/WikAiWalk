package app.wikaiwalk.core.walk

import app.wikaiwalk.core.ai.Ages
import app.wikaiwalk.core.ai.AiException
import app.wikaiwalk.core.ai.Audience
import app.wikaiwalk.core.ai.GroupSize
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
    private val audience: () -> Audience = { Audience() },
    private val random: Random = Random,
    private val write: suspend (Prompt) -> String,
) {
    /** By language and [keyOf] the audience, and then by [Sentence]. */
    private var known: Map<String, Map<String, List<String>>> = store.saved<Map<String, Map<String, List<String>>>>(FILE).orEmpty()
    private val recent = mutableMapOf<Sentence, List<String>>()

    /**
     * At the start of a tour, so that they are there in time. Fails silently: then only the text on the screen asks.
     * One [Part] at a time, so that sentences that came with a newer version don't replace the others.
     */
    suspend fun prepare() {
        val language = language()
        if (language.isEnglish) return
        val audience = audience()
        try {
            writeMissing(language, audience)
        } finally {
            triedFor = language to audience
        }
    }

    /** The last ones for whom [prepare] has done what it could. */
    private var triedFor: Pair<String, Audience>? = null

    /** False while they are still being written. */
    val isReady: Boolean get() {
        val language = language()
        val audience = audience()
        return language.isEnglish || triedFor == language to audience || Part.entries.all { it.isKnown(language, audience) }
    }

    private fun Part.isKnown(language: String, audience: Audience) = known[keyOf(language, audience)]?.keys.orEmpty().containsAll(sentences.map { it.name })

    /** Older versions wrote only the end of the tour, for everybody. */
    private fun Part.keyOf(language: String, audience: Audience) = if (this == Part.End) language else "$language ${audience.ages} ${audience.size}"

    private suspend fun writeMissing(language: String, audience: Audience) {
        for (part in Part.entries) {
            val name = part.keyOf(language, audience)
            if (part.isKnown(language, audience)) continue
            val answer = try {
                write(promptFor(language, part, audience))
            } catch (_: AiException) {
                return
            }
            val sentences = read(answer).filterKeys { found -> part.sentences.any { it.name == found } }
            if (sentences.size < part.sentences.size) continue
            known = known + (name to known[name].orEmpty() + sentences)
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
            Kind.Rain -> if (line.inMinutes > 0) Sentence.RainSoon else Sentence.RainNow
            Kind.Snow -> if (line.inMinutes > 0) Sentence.SnowSoon else Sentence.SnowNow
            Kind.Thunderstorm -> if (line.inMinutes > 0) Sentence.StormSoon else Sentence.StormNow
            Kind.Sunset -> Sentence.Sunset
            Kind.SunsetClear -> Sentence.SunsetClear
            Kind.Sunrise -> Sentence.Sunrise
            Kind.RainLater -> Sentence.RainLater
            Kind.SnowLater -> Sentence.SnowLater
            Kind.ThunderstormLater -> Sentence.StormLater
            Kind.Hot -> Sentence.Hot
            Kind.RainStays -> Sentence.RainStays
            Kind.RainEnds -> Sentence.RainEnds
            Kind.SnowFalls -> Sentence.SnowFalls
            Kind.ThunderstormNear -> Sentence.StormNear
            Kind.Sunny -> Sentence.Sunny
            Kind.StarryNight -> Sentence.Starry
            Kind.ClearSky -> Sentence.ClearSky
            Kind.Cloudy -> Sentence.Cloudy
            Kind.Foggy -> Sentence.Foggy
            Kind.BadAir -> Sentence.BadAir
            Kind.Windy -> Sentence.Windy
            Kind.Cold -> Sentence.Cold
        }
        val audience = audience()
        val own = known[Part.entries.first { sentence in it.sentences }.keyOf(language, audience)]?.get(sentence.name)
        val choice = own ?: english(sentence, audience)
        val before = recent[sentence].orEmpty()
        val chosen = (choice - before.toSet()).ifEmpty { choice }.random(random)
        recent[sentence] = (before + chosen).takeLast((choice.size / 2).coerceAtLeast(1))
        val number = if (sentence.mark == MORE) line.moreMinutes else line.inMinutes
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
        RainSoon("from about $MINUTES minutes from now on, rain is likely", MINUTES),
        RainNow("rain is likely at any time in the next hours", mark = null),
        SnowSoon("from about $MINUTES minutes from now on, snow is likely", MINUTES),
        SnowNow("snow is likely at any time in the next hours", mark = null),
        StormSoon("from about $MINUTES minutes from now on, a thunderstorm is likely, and you want us to be safe", MINUTES),
        StormNow("a thunderstorm is likely at any time in the next hours, and you want us to be safe", mark = null),
        Sunset("the sun sets in about $MINUTES minutes, and nobody knows whether clouds hide it", MINUTES),
        SunsetClear("the sun sets in about $MINUTES minutes, the sky is nearly clear, and the light is beautiful for photos", MINUTES),
        Sunrise("the sun rises in about $MINUTES minutes, and nobody knows whether clouds hide it", MINUTES),
        RainLater("the tour begins, and rain is likely later on the way", mark = null),
        SnowLater("the tour begins, and snow is likely later on the way", mark = null),
        StormLater("the tour begins, a thunderstorm is likely later on the way, and you want us to be safe", mark = null),
        Hot("the tour begins, it is a hot day, and you remind the listeners of sun cream and of drinking enough, both in every version, but name no temperature", mark = null),
        RainStays("the tour begins, and it rains now, and will probably go on for some time", mark = null),
        RainEnds("the tour begins, and it rains now, but will probably stop on the way", mark = null),
        SnowFalls("the tour begins, and it snows now", mark = null),
        StormNear("the tour begins, and a thunderstorm is here or very near, and you want us to be safe inside until it is over", mark = null),
        Sunny("the tour begins, and it is day, it probably stays dry, and there are hardly any clouds", mark = null),
        Starry("the tour begins, and it is dark, it probably stays dry, and there are hardly any clouds", mark = null),
        ClearSky("the tour begins, and the sky is nearly clear and it probably stays dry, but don't speak of sunshine or stars", mark = null),
        Cloudy("the tour begins, and there are clouds, but it probably stays dry, and nobody knows whether it is day or night", mark = null),
        Foggy("the tour begins, and it is misty or hazy, and the view may not reach far", mark = null),
        BadAir("the tour begins, and there may be smoke or dust in the air, and we take it slowly and go inside when it troubles us", mark = null),
        Windy("the tour begins, and a strong wind is likely, and you want us to be safe", mark = null),
        Cold("the tour begins, and it is cold on the whole way, and you think of warm clothes or a warm drink, but name no temperature", mark = null),
    }

    /** What the AI writes at once. */
    internal enum class Part(val sentences: List<Sentence>, val each: Int, val wishes: String) {
        End(
            listOf(Sentence.Five, Sentence.Few, Sentence.Nothing, Sentence.Last, Sentence.Nice, Sentence.Bye), 3,
            "Where $MORE stands below, say that a tap on the plus gives $MORE more minutes.",
        ),
        Sky(
            listOf(
                Sentence.RainSoon, Sentence.RainNow, Sentence.SnowSoon, Sentence.SnowNow, Sentence.StormSoon, Sentence.StormNow,
                Sentence.Sunset, Sentence.SunsetClear, Sentence.Sunrise,
                Sentence.RainLater, Sentence.SnowLater, Sentence.StormLater, Sentence.Hot,
            ),
            4,
            "Those of one moment differ clearly in what they say and how they begin. For bad weather, one only says that it may come, " +
                "one thinks of a raincoat, one of an umbrella or warm clothes, and one of a dry or safe place for then. " +
                "A forecast is never certain, so call it likely or say that it may come. For the sun, one only says when it is, one thinks of photos, " +
                "one of a place with a wide view, and one of the evening or the day that begins. Every number of minutes from 2 to 60 must fit into your words.",
        ),

        /** A part of its own, so that whoever has the others keeps them. */
        Start(
            listOf(
                Sentence.RainStays, Sentence.RainEnds, Sentence.SnowFalls, Sentence.StormNear, Sentence.Sunny, Sentence.Starry,
                Sentence.ClearSky, Sentence.Cloudy, Sentence.Foggy, Sentence.BadAir, Sentence.Windy, Sentence.Cold,
            ),
            3,
            "Each says what the weather will be like, and adds a remark that fits it, for example about clothes, photos, a break or the mood of the streets. " +
                "Those of one moment differ clearly in the remark and in how they begin. A forecast is never certain, so call it likely. " +
                "Name no time of the day, no season and no temperature.",
        ),
    }

    companion object {
        const val FILE = "guide-words.json"
        private const val MORE = "{more}"
        private const val MINUTES = "{minutes}"
        private const val LONGEST = 240
        private const val ASKING_MINUTES = (AutoTour.ASKING_MILLIS / 60_000).toInt()

        internal fun promptFor(language: String, part: Part, audience: Audience): Prompt {
            val name = Locale.forLanguageTag(language).getDisplayLanguage(Locale.ENGLISH)
            return Prompt(
                rules = "You are a warm, friendly walking guide. You write what you say aloud between two stories, in $name ($language). " +
                    "Each sentence is short, natural and spoken. No names of places, no emojis, no quotation marks." +
                    // Those about the end are kept for everybody.
                    if (part != Part.End) " ${audience.agesText} ${audience.sizeText}" else "",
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

        private fun english(sentence: Sentence, audience: Audience) = when {
            sentence != Sentence.Hot -> ENGLISH.getValue(sentence)
            audience.ages == Ages.Kids -> HOT_FOR_KIDS
            audience.size != GroupSize.One || audience.ages == Ages.Mixed -> HOT_FOR_ALL
            else -> ENGLISH.getValue(sentence)
        }

        private val HOT_FOR_KIDS = listOf(
            "Phew, it is hot today! Do you have sun cream on your nose? And don't forget to drink a lot.",
            "The sun is strong today. Put on sun cream and a hat, and drink some water before we start.",
            "It is a hot day for explorers! Sun cream first, then a big sip of water, and off we go.",
            "Today we look for shade like a cat. Take sun cream, and drink before you get thirsty.",
        )

        private val HOT_FOR_ALL = listOf(
            "It is hot today. Have you all put on sun cream? And please take enough to drink with you.",
            "A hot day for all of us! Sun cream first, and then let's drink something again and again.",
            "Before we start: sun cream for everybody, and enough water for the way. It is hot today.",
            "The sun means it well with us today. Share the sun cream, and remind each other to drink.",
        )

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
            Sentence.RainSoon to listOf(
                "In about $MINUTES minutes it may start to rain. Have you got your raincoat with you?",
                "A little warning from me: from about $MINUTES minutes from now, rain is likely.",
                "Keep your umbrella close. It may rain in about $MINUTES minutes.",
                "The clouds have plans. In about $MINUTES minutes we may get wet, so think of a dry place.",
                "Time to look for your raincoat! Rain is likely from about $MINUTES minutes from now.",
            ),
            Sentence.RainNow to listOf(
                "Rain is likely at any time now. Have you got your raincoat with you?",
                "A little warning from me: it may start to rain at any time in the next hours.",
                "Do you have an umbrella with you? Rain is likely in the next hours.",
                "Rain is likely in the next hours. A nice café could be a good plan for then.",
                "The sky has plans for us. We may get wet at any time now, so keep your raincoat ready.",
            ),
            Sentence.SnowSoon to listOf(
                "In about $MINUTES minutes it may start to snow. Do you have warm gloves?",
                "Snow is likely from about $MINUTES minutes from now. Mind your step then, it can get slippery.",
                "Button up your coat! In about $MINUTES minutes it may snow.",
                "With a little luck, everything turns white. It may snow in about $MINUTES minutes.",
            ),
            Sentence.SnowNow to listOf(
                "Snow is likely at any time now. Do you have warm gloves?",
                "Snow is likely in the next hours. Mind your step then, it can get slippery.",
                "Button up your coat! It may start to snow at any time now.",
                "With a little luck, everything turns white. Snow is likely in the next hours.",
            ),
            Sentence.StormSoon to listOf(
                "A thunderstorm is likely from about $MINUTES minutes from now. Let's stay close to a building where we can go in.",
                "Please keep an eye on the sky. In about $MINUTES minutes a thunderstorm may begin.",
                "Thunder and lightning may come in about $MINUTES minutes. When you hear the first thunder, please go inside.",
                "A warning from me: in about $MINUTES minutes a thunderstorm may come. Take your raincoat, and stay away from open fields and single trees.",
            ),
            Sentence.StormNow to listOf(
                "A thunderstorm is likely at any time now. Let's stay close to a building where we can go in.",
                "Please keep an eye on the sky. A thunderstorm is likely in the next hours.",
                "Thunder and lightning are likely in the next hours. When you hear the first thunder, please go inside.",
                "A warning from me: a thunderstorm may come at any time now. Take your raincoat, and stay away from open fields and single trees.",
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
            Sentence.Sunrise to listOf(
                "The sun rises in about $MINUTES minutes.",
                "A new day begins. In about $MINUTES minutes the sun comes up.",
                "In about $MINUTES minutes the sun rises. If the clouds let it through, that is a good moment for a photo.",
                "It will be light soon. We have about $MINUTES minutes until the sun rises. Maybe we find a place with a wide view.",
            ),
            Sentence.RainLater to listOf(
                "Before we start: rain is likely later on our tour. Have you got your raincoat with you?",
                "It may rain later on our way. An umbrella would be a good friend today.",
                "I expect rain later on our tour. Let's enjoy the dry part first, and keep your raincoat ready.",
                "A look at the sky before we go: later on, we will probably get wet. Think of good shoes and a raincoat.",
            ),
            Sentence.SnowLater to listOf(
                "Before we start: snow is likely later on our tour. Do you have warm gloves?",
                "It may snow later on our way. Put on something warm, and good shoes.",
                "I expect snow later on our tour. It can get slippery then, so mind your step.",
                "A look at the sky before we go: later on, everything may turn white. Dress warmly.",
            ),
            Sentence.StormLater to listOf(
                "Before we start: a thunderstorm is likely later on our tour. When you hear the first thunder, please go inside.",
                "I expect a thunderstorm later on our way. Let's keep an eye on the sky, and take a raincoat along.",
                "A look at the sky before we go: thunder and lightning may come later. Let's stay near places where we can go in.",
            ),
            Sentence.Hot to listOf(
                "It is hot today. Have you put on sun cream? And please take enough to drink with you.",
                "A hot day for a walk! Sun cream first, and then drink something again and again.",
                "Before we start: do you have sun cream and a bottle of water? It is hot today.",
                "The sun is strong today. Sun cream, a hat and enough to drink, and we are ready.",
                "Let's take it slowly in this heat. Look for the shade, use sun cream, and drink before you get thirsty.",
            ),
            Sentence.RainStays to listOf(
                "It is raining, and it will probably go on for a while. Raincoats on, and let's enjoy the shine on the streets.",
                "The rain stays with us for now. An umbrella and dry shoes, and we are ready.",
                "Rain is our companion today. If it gets too much, a café is a good place for a story.",
                "It will probably stay wet for some time. The good thing is that we have many places nearly for ourselves.",
            ),
            Sentence.RainEnds to listOf(
                "It is still raining, but it will probably get dry on our way. Maybe we even see a rainbow.",
                "The rain should leave us soon. Keep your umbrella until then.",
                "A little patience: it is wet now, but dry hours are likely after it.",
                "It is raining now, but it looks better for later. Let's begin under a roof if we find one.",
            ),
            Sentence.SnowFalls to listOf(
                "It is snowing! Dress warmly, and mind your step, it can get slippery.",
                "Snow is falling on our tour. Everything sounds softer now. Walk carefully.",
                "Look at the snowflakes! Gloves on, and small steps where it is smooth.",
            ),
            Sentence.StormNear to listOf(
                "There is a thunderstorm near us. Please go inside, and we walk on when it is over.",
                "Thunder and lightning are close. Stay away from open fields and single trees, and wait in a building.",
                "A thunderstorm is here. Let's find a safe place inside first. The stories can wait.",
            ),
            Sentence.Sunny to listOf(
                "We are lucky: sunshine is likely on our way. Sunglasses on, and off we go!",
                "It looks like a bright tour with hardly any clouds. A good day for photos.",
                "The sky is on our side. It will probably stay sunny and dry, so let's take our time.",
                "Sunshine is likely for our walk. Maybe we find a bench in the sun on the way.",
            ),
            Sentence.Starry to listOf(
                "The night will probably stay clear. Look up now and then, maybe we see some stars.",
                "Hardly any clouds tonight, and it should stay dry. A lovely night for a walk.",
                "The sky looks clear for our walk in the dark. Mind your step, and enjoy the lights.",
            ),
            Sentence.ClearSky to listOf(
                "The sky will probably stay clear on our way, and dry too. Nice weather for a walk.",
                "Hardly any clouds are expected. The light changes now, so keep your camera ready.",
                "It looks dry, with a nearly clear sky. We have chosen a good moment.",
            ),
            Sentence.Cloudy to listOf(
                "Clouds come with us, but it will probably stay dry. Good weather for a walk.",
                "We will see some clouds on our way. Rain is not likely, so let's take our time.",
                "A cloudy sky, but probably a dry one. A light jacket is a good idea.",
                "It looks cloudy, and rain is not likely. We can look at the houses instead of the sky.",
            ),
            Sentence.Foggy to listOf(
                "It may be misty on our way. Old walls look full of secrets then.",
                "The view may not reach far today. Let's look at the small things close to us.",
                "It looks hazy. Take care when you cross a street, and stay where others can see you.",
            ),
            Sentence.BadAir to listOf(
                "There may be smoke or dust in the air. Let's walk slowly, and go inside if it troubles you.",
                "The air may not be good on our way. Take breaks, and drink something now and then.",
                "A word about the air: it may be dusty or smoky. If you have to cough, let's stop and go inside.",
            ),
            Sentence.Windy to listOf(
                "A strong wind is likely on our way. Hold on to your hat, and stay away from old trees.",
                "It may get stormy. Close your jacket, and go inside if the wind becomes too strong.",
                "The wind may be strong today. Leave the umbrella closed, and take care near trees and scaffolding.",
            ),
            Sentence.Cold to listOf(
                "It stays cold on our way. Do you have a scarf and gloves?",
                "It is cold outside. A hot drink on the way would do us good.",
                "Dress warmly, it is a cold walk. The best against it is to keep moving, so let's go!",
            ),
        )
    }
}
