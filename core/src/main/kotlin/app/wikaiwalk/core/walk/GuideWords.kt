package app.wikaiwalk.core.walk

import app.wikaiwalk.core.ai.Ages
import app.wikaiwalk.core.ai.AiException
import app.wikaiwalk.core.ai.Audience
import app.wikaiwalk.core.ai.GroupSize
import app.wikaiwalk.core.ai.Prompt
import app.wikaiwalk.core.englishNameOf
import app.wikaiwalk.core.storage.TextStore
import app.wikaiwalk.core.storage.saved
import app.wikaiwalk.core.walk.GuideLine.Kind
import java.time.LocalTime
import kotlin.random.Random
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json

/** How the guide goes back after something else was told, each time in other words. */
interface WordsBack {
    /** They may have to be written first. Fails silently. */
    suspend fun prepare()

    /** To the story that waits, or to the tour. Null when nothing can be said in the language of the user. */
    fun back(isOnTour: Boolean): GuideWords.Words?

    /** To a story that the user hasn't heard anything of yet. Null like [back]. */
    fun begin(): GuideWords.Words?

    /** The user has opened the questions, but asks nothing. Null like [back]. */
    fun noQuestion(): GuideWords.Words?

    /** The same where nothing was told. It says which [button] begins a story. */
    fun noStory(button: String): GuideWords.Words?

    /** Like [back], but names what the story about [place] was just at, when it said [heard]. Costs a small call of the AI. Null when it fails. */
    suspend fun link(place: String, heard: String): GuideWords.Words?
}

/**
 * The few sentences of the guide between two stories. In English they come with the app. In another language, and for the special
 * wishes of a profile (Denis), the AI writes them once, and they are kept, so that a tour costs nothing more and needs no internet for them.
 * Until they are there, the guide says the usual ones, and never those of another profile.
 */
class GuideWords(
    private val store: TextStore,
    private val language: () -> String,
    private val audience: () -> Audience = { Audience() },
    private val random: Random = Random,
    /** How the profile of now wants to hear the guide, in the user's words. */
    private val wishes: () -> String = { "" },
    /** Of the day, from 0 to 23, where the user is. */
    private val hour: () -> Int = { LocalTime.now().hour },
    /** The second one says whether an answer can be used. */
    private val write: suspend (Prompt, (String) -> Boolean) -> String,
) : WordsBack {
    /** For whom the sentences are. Without [wishes] they are the usual ones. */
    private data class Listener(val language: String, val audience: Audience, val wishes: String = "")

    private fun listener() = Listener(language(), audience(), wishes().trim())

    /** By [keyOf] the listener, and then by [Sentence]. */
    private var known: Map<String, Map<String, List<String>>> = store.saved<Map<String, Map<String, List<String>>>>(FILE).orEmpty()

    /** A story and a tour can begin together, and nothing should be paid twice. */
    private val writing = Mutex()
    private val recent = mutableMapOf<Sentence, List<String>>()

    /**
     * At the start of a tour, so that they are there in time. Fails silently: then only the text on the screen asks.
     * One [Part] at a time, so that sentences that came with a newer version don't replace the others.
     */
    suspend fun prepareTour() {
        val listener = listener()
        if (listener.hasAll) return
        try {
            writeMissing(listener)
        } finally {
            triedFor = listener
        }
    }

    /** Only those around the questions, for a story without a tour. */
    override suspend fun prepare(): Unit = listener().let { if (!it.hasAll) writeMissing(it, listOf(Part.Back, Part.Wait)) }

    /** They come with the app. */
    private val Listener.hasAll get() = language.isEnglish && wishes.isEmpty()

    override fun back(isOnTour: Boolean): Words? =
        say(if (isOnTour) Sentence.OnWithTour else Sentence.OnWithStory, mark = null, language()).takeIf { it.canBeSaid }

    override fun noQuestion(): Words? = say(Sentence.NoQuestion, mark = null, language()).takeIf { it.canBeSaid }

    override fun begin(): Words? = say(Sentence.LetsBegin, mark = null, language()).takeIf { it.canBeSaid }

    override fun noStory(button: String): Words? = say(Sentence.NoStory, button, language()).takeIf { it.canBeSaid }

    override suspend fun link(place: String, heard: String): Words? {
        if (heard.isBlank()) return null
        val language = language()
        val answer = try {
            write(linkPrompt(language, place, heard, audience(), LINK_MOODS.random(random), wishes().trim())) { linkIn(it) != null }
        } catch (_: AiException) {
            return null
        }
        return linkIn(answer)?.let { Words(it, language, canBeSaid = true) }
    }

    /** Null for anything longer than what was asked for, because the user would hear it. */
    private fun linkIn(answer: String): String? = answer.trim().trim { it.isWhitespace() || it in QUOTES }
        .takeUnless { words -> words.isEmpty() || words.length > LONGEST_LINK || words.any { it in "{}<>[]\n" } }

    /** The last ones for whom [prepareTour] has done what it could. */
    private var triedFor: Listener? = null

    /** How often something was missing in an answer since the app runs. Each one costs money. */
    private val incomplete = mutableMapOf<String, Int>()

    /** False while they are still being written and there are no usual ones either. */
    val isReady: Boolean get() {
        val listener = listener()
        val usual = listener.copy(wishes = "")
        return usual.hasAll || triedFor == listener || Part.entries.all { it.isKnown(listener) || it.isKnown(usual) }
    }

    private fun Part.isKnown(listener: Listener) = known[keyOf(listener)]?.keys.orEmpty().containsAll(sentences.map { it.name })

    /** Older versions wrote only the end of the tour, for everybody. */
    private fun Part.keyOf(listener: Listener) = listener.run {
        when {
            wishes.isNotEmpty() -> "$language ${audience.ages} ${audience.size} $WISHES${wishes.hashCode()} $VERSION"
            this@keyOf == Part.End -> language
            else -> "$language ${audience.ages} ${audience.size} $VERSION"
        }
    }

    /** Each change of the wishes leaves some behind, so only the newest stay. */
    private fun Map<String, Map<String, List<String>>>.withoutOld(): Map<String, Map<String, List<String>>> {
        val old = keys.filter { " $WISHES" in it }.dropLast(MOST_WISHES).toSet()
        return filterKeys { it !in old && (' ' !in it || it.endsWith(" $VERSION")) }
    }

    private suspend fun writeMissing(listener: Listener, parts: List<Part> = Part.entries) = writing.withLock {
        for (part in parts) {
            val name = part.keyOf(listener)
            val missing = part.sentences.filter { it.name !in known[name].orEmpty() }
            if (missing.isEmpty() || incomplete.getOrDefault(name + part, 0) >= MOST_TRIES) continue
            fun rightIn(answer: String) = read(answer).filterKeys { found -> missing.any { it.name == found } }
            val answer = try {
                write(promptFor(listener.language, part, listener.audience, missing, listener.wishes)) { rightIn(it).isNotEmpty() }
            } catch (_: AiException) {
                return@withLock
            }
            // What is right is paid for and stays. Only the rest is asked for the next time.
            val sentences = rightIn(answer)
            if (sentences.size < missing.size) incomplete.merge(name + part, 1, Int::plus)
            if (sentences.isEmpty()) continue
            // Those of an older version spoke of sunshine at night.
            known = (known - name + (name to known[name].orEmpty() + sentences)).withoutOld()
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
            Kind.ColdRain -> Sentence.ColdRain
            Kind.ColdRainStays -> Sentence.ColdRainStays
            Kind.ColdRainEnds -> Sentence.ColdRainEnds
            Kind.ColdSunny -> Sentence.ColdSunny
            Kind.ColdStarry -> Sentence.ColdStarry
            Kind.ColdDry -> Sentence.ColdDry
            Kind.ColdFog -> Sentence.ColdFog
            Kind.ColdWind -> Sentence.ColdWind
            Kind.HotRain -> Sentence.HotRain
            Kind.HotStorm -> Sentence.HotStorm
            Kind.WindyRain -> Sentence.WindyRain
            Kind.WindySnow -> Sentence.WindySnow
            Kind.Ice -> Sentence.Ice
        }
        val words = say(sentence, line, language)
        // Whoever should go inside hears nothing of a nice walk.
        if (!line.isStart || line.kind == Kind.ThunderstormNear) return words
        val walk = say(walkAt(hour()), line, language)
        return if (walk.language == words.language) words.copy(text = "${words.text} ${walk.text}") else words
    }

    private fun walkAt(hour: Int) = when (hour) {
        in 5..10 -> Sentence.MorningWalk
        in 11..16 -> Sentence.DayWalk
        in 17..21 -> Sentence.EveningWalk
        else -> Sentence.NightWalk
    }

    private fun say(sentence: Sentence, line: GuideLine, language: String): Words =
        say(sentence, if (sentence.mark == MORE) line.moreMinutes else line.inMinutes, language)

    private fun say(sentence: Sentence, mark: Any?, language: String): Words {
        val audience = audience()
        val part = Part.entries.first { sentence in it.sentences }
        val listener = Listener(language, audience, wishes().trim())
        val own = known[part.keyOf(listener)]?.get(sentence.name) ?: known[part.keyOf(listener.copy(wishes = ""))]?.get(sentence.name)
        val choice = own ?: english(sentence, audience)
        val before = recent[sentence].orEmpty()
        val chosen = (choice - before.toSet()).ifEmpty { choice }.random(random)
        recent[sentence] = (before + chosen).takeLast((choice.size / 2).coerceAtLeast(1))
        val text = sentence.mark?.let { chosen.replace(it, "$mark") } ?: chosen
        return Words(text, if (own == null) "en" else language, canBeSaid = own != null || language.isEnglish)
    }

    data class Words(val text: String, val language: String, val canBeSaid: Boolean)

    private val String.isEnglish get() = substringBefore('-') == "en"

    /** The [mark] stands for a number or a name that is only known when the guide speaks. */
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
        RainStays("the tour begins, and it rains now, and may go on for some time", mark = null),
        RainEnds("the tour begins, and it rains now, but will probably stop on the way", mark = null),
        SnowFalls("the tour begins, and it snows now", mark = null),
        StormNear("the tour begins, and a thunderstorm is here or very near, and you want us to be safe inside until it is over", mark = null),
        Sunny("the tour begins, and it is day, it probably stays dry, and there are hardly any clouds", mark = null),
        Starry("the tour begins, and it is dark, it probably stays dry, and there are hardly any clouds, but say neither morning nor evening nor night", mark = null),
        ClearSky("the tour begins, and the sky is nearly clear and it probably stays dry, but don't speak of sunshine or stars", mark = null),
        Cloudy("the tour begins, and there are clouds, but it probably stays dry, and nobody knows whether it is day or night", mark = null),
        Foggy("the tour begins, and it is misty or hazy, and the view may not reach far", mark = null),
        BadAir("the tour begins, and there may be smoke or dust in the air, and we take it slowly and go inside when it troubles us", mark = null),
        Windy("the tour begins, and a strong wind is likely, and you want us to be safe", mark = null),
        ColdRain("the tour begins, and rain is likely on the way, and it is cold, and you think of both", mark = null),
        ColdRainStays("the tour begins, and it rains now and may go on for some time, and it is cold, and you think of both", mark = null),
        ColdRainEnds("the tour begins, and it rains now but will probably stop on the way, and it stays cold, and you think of both", mark = null),
        ColdSunny("the tour begins, and it is day, it is cold but dry, and there are hardly any clouds", mark = null),
        ColdStarry("the tour begins, and it is dark, cold and dry, and there are hardly any clouds, but say neither morning nor evening nor night", mark = null),
        ColdDry("the tour begins, and it is cold, but it probably stays dry, and you think of both", mark = null),
        ColdFog("the tour begins, and it is cold and misty, the view may not reach far, and you think of both", mark = null),
        ColdWind("the tour begins, and a strong wind is likely and it is cold, so it feels colder still, and you want us to be safe", mark = null),
        HotRain("the tour begins, and it is a hot day and rain falls or is likely on the way, and you remind the listeners of sun cream, of drinking enough and of the rain, all in every version", mark = null),
        HotStorm("the tour begins, and it is a hot day and a thunderstorm is likely on the way, and you want us to be safe and remind the listeners of sun cream and of drinking enough, all in every version", mark = null),
        WindyRain("the tour begins, and rain falls or is likely on the way, and a strong wind too, so it feels colder, and you want us to be safe and think of both", mark = null),
        WindySnow("the tour begins, and snow falls or is likely on the way, and a strong wind too, so it feels colder, and you want us to be safe and think of both", mark = null),
        Ice("the tour begins, and rain that freezes on the ground falls or is likely on the way, so it can be very slippery, and you want us to walk with care or to wait inside", mark = null),
        MorningWalk("the tour begins, and you are happy to guide the listeners on this morning walk", mark = null),
        DayWalk("the tour begins, and you are happy to guide the listeners on this day walk", mark = null),
        EveningWalk("the tour begins, and you are happy to guide the listeners on this evening walk", mark = null),
        NightWalk("the tour begins, and you are happy to guide the listeners on this night walk", mark = null),
        OnWithStory("you have told me about something else in between, and now you go back to the story that you had begun before", mark = null),
        OnWithTour("you have told me about something else in between, and now we go back to our tour", mark = null),
        NoQuestion("I have stopped your story to ask something, but I say nothing, and you let me take my time", mark = null),
        LetsBegin("we have talked before your story, and now you begin to tell it", mark = null),
        NoStory("I could ask something about a place, but I say nothing, and you tell me that there is no hurry and that a tap on $BUTTON lets you tell its story", BUTTON),
        ;

        /** All others can be said in the dark or while it rains. */
        val maySpeakOfSun: Boolean get() = when (this) {
            Sunset, SunsetClear, Sunrise, Sunny, ColdSunny, Hot, HotRain, HotStorm -> true
            else -> false
        }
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
                "one of a place with a wide view, and one of the evening or the day that begins. Every number of minutes from 2 to 60 must fit into your words. $ALSO_AT_NIGHT",
        ),

        /** A part of its own, so that whoever has the others keeps them. */
        Start(
            listOf(
                Sentence.RainStays, Sentence.RainEnds, Sentence.SnowFalls, Sentence.StormNear, Sentence.Sunny, Sentence.Starry,
                Sentence.ClearSky, Sentence.Cloudy, Sentence.Foggy, Sentence.BadAir, Sentence.Windy,
            ),
            3,
            "Each says what the weather will be like, and adds a remark that fits it, for example about clothes, photos, a break or the mood of the streets. " +
                "Those of one moment differ clearly in the remark and in how they begin. A forecast is never certain, so call it likely. " +
                "Name no time of the day, no season and no temperature. $ALSO_AT_NIGHT",
        ),

        /** The weather and the cold or the heat in one. */
        Both(
            listOf(
                Sentence.ColdRain, Sentence.ColdRainStays, Sentence.ColdRainEnds, Sentence.ColdSunny, Sentence.ColdStarry,
                Sentence.ColdDry, Sentence.ColdFog, Sentence.ColdWind, Sentence.HotRain, Sentence.HotStorm,
                Sentence.WindyRain, Sentence.WindySnow, Sentence.Ice,
            ),
            3,
            "Each is one thought that holds all of its moment, and nothing in it contradicts the rest. " +
                "Those of one moment differ clearly in the remark and in how they begin. A forecast is never certain, so call it likely. " +
                "Name no season and no temperature. $ALSO_AT_NIGHT",
        ),

        /** Comes right after one of those about the weather. */
        Walk(
            listOf(Sentence.MorningWalk, Sentence.DayWalk, Sentence.EveningWalk, Sentence.NightWalk), 6,
            "You have just said what the weather will be like, so don't greet, don't speak of the weather, the sun or the light, and keep it at most 15 words long. " +
                "Name that time of the day in most of them. Those of one moment differ clearly in the thought and in how they begin.",
        ),

        /** After an article that came up in an answer. */
        Back(
            listOf(Sentence.OnWithStory, Sentence.OnWithTour), 8,
            "Keep them very short, at most 6 words, and name neither a place nor a subject. Those of one moment differ clearly: some wonder aloud where you were, some " +
                "simply say that it goes on, some are playful. Say nothing of what comes next, and do not greet.",
        ),

        /** While the questions are open and nothing is asked. */
        Wait(
            listOf(Sentence.NoQuestion, Sentence.LetsBegin, Sentence.NoStory), 6,
            "Keep them at most 15 words long. They are never a reproach. Those of one moment differ clearly. For ${Sentence.NoQuestion.name}, some wonder whether I forgot my question, some joke, " +
                "and some only say that there is no hurry, and none says that the story goes on. Do not greet.",
        ),
    }

    companion object {
        const val FILE = "guide-words.json"

        /** Of all sentences but those about the end. A new one has them written again. */
        private const val VERSION = "2"
        private const val WISHES = "wishes"
        private const val MOST_WISHES = 12
        private const val MOST_TRIES = 2

        /** The words of a profile are about stories, so they only count for how it sounds. */
        private fun toneOf(wishes: String) = if (wishes.isEmpty()) "" else "\nHow I want to hear you, in my own words:\n$wishes\n" +
            "These words decide your tone and your vocabulary here. They change neither what the sentences say nor their length, nor the form of your answer."
        private const val MORE = "{more}"
        private const val MINUTES = "{minutes}"
        private const val BUTTON = "{button}"
        private const val ALSO_AT_NIGHT = "You can say them in the middle of the night. So speak of the sun, its light, a rainbow or the day only where the moment itself does, " +
            "and never of a café or anything else that could be closed."

        /** In the languages of most users. The AI can forget what it was told. */
        private val SUN = Regex("""\b(sun|sunny|sunshine|sunlight|sunbeams?|rainbow|soleil|ensoleill\p{L}*|arc-en-ciel|sole|soleggiat\p{L}*|arcobaleno|soleado|arcoíris)\b|sonne|sonni|regenbogen|\b(el|del|al) sol\b""", RegexOption.IGNORE_CASE)
        private const val LONGEST = 240
        private const val LONGEST_LINK = 160
        private const val QUOTES = "\"*„“”«»"

        /** One of them goes along each time, because the AI doesn't know what it said before. */
        private val LINK_MOODS = listOf("light-hearted", "calm", "curious", "playful", "warm", "matter-of-fact")

        internal fun linkPrompt(language: String, place: String, heard: String, audience: Audience, mood: String, wishes: String = "") = Prompt(
            rules = "You are a friendly walking guide and speak ${englishNameOf(language)} ($language). ${audience.agesText} ${audience.sizeText}${toneOf(wishes)}",
            material = "Your story is about: $place\nYour last words, cut at the end: $heard",
            task = "I stopped you for a question, but then asked nothing. Say one short, $mood sentence of at most 15 words that leads back to your story, " +
                "and name in a few words what it was just about. The story goes on right after it, so tell nothing new, repeat none of your last words in full, " +
                "ask me nothing and don't greet. Answer only with this sentence, without quotation marks.",
        )

        private const val ASKING_MINUTES = (AutoTour.ASKING_MILLIS / 60_000).toInt()

        internal fun promptFor(language: String, part: Part, audience: Audience, sentences: List<Sentence> = part.sentences, wishes: String = ""): Prompt {
            val name = englishNameOf(language)
            return Prompt(
                rules = "You are a warm, friendly walking guide. You write what you say aloud between two stories, in $name ($language). " +
                    "Each sentence is short, natural and spoken. No names of places, no emojis, no quotation marks." +
                    // Without wishes, those about the end are kept for everybody.
                    (if (part != Part.End || wishes.isNotEmpty()) " ${audience.agesText} ${audience.sizeText}" else "") + toneOf(wishes),
                material = sentences.joinToString("\n", prefix = "The moments:\n") {
                    "${it.name}: ${it.task}." + it.mark?.let { mark -> " Write $mark exactly like that, once, as it stands for ${if (mark == BUTTON) "the name of a button" else "a number"}." }.orEmpty()
                },
                task = "Write ${part.each} different ones for each moment, each at most 25 words long. ${part.wishes} Answer only with ${sentences.size * part.each} lines, " +
                    "each with the name of the moment as above, a colon and the words. Keep the names of the moments in English.",
            )
        }

        /** Only what is surely right, because the user would hear the rest. */
        internal fun read(answer: String): Map<String, List<String>> = answer.lines().mapNotNull { line ->
            val name = line.substringBefore(':').trim { !it.isLetter() }
            val sentence = Sentence.entries.firstOrNull { it.name.equals(name, ignoreCase = true) } ?: return@mapNotNull null
            val words = line.substringAfter(':', "").trim { it.isWhitespace() || it in QUOTES }
            val rest = sentence.mark?.let { words.replace(it, "") } ?: words
            if (words.isEmpty() || !sentence.maySpeakOfSun && SUN.containsMatchIn(words) || words.length > LONGEST || sentence.mark?.let { it !in words } == true || rest.any { it in "{}<>[]" }) null else sentence.name to words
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
            Sentence.OnWithStory to listOf(
                "So, where were we?",
                "Now back to our story.",
                "Where was I? Ah yes.",
                "Back to where we stopped.",
                "Let's pick up the thread.",
                "And on with the story.",
                "On we go.",
                "Now for the rest.",
            ),
            Sentence.OnWithTour to listOf(
                "So, back to the tour.",
                "On with our tour.",
                "And on with our walk!",
                "Let's continue our tour.",
                "Back to the tour. Ready?",
                "And now, on we go.",
                "Back to our walk.",
                "Our tour is waiting.",
            ),
            Sentence.NoQuestion to listOf(
                "Seems you forgot your question. Never mind, I'll give you some time to think.",
                "No hurry. I am still here when your question comes back.",
                "Hm, did your question run away? Take your time.",
                "Take a moment. Good questions need a little time.",
                "I am all ears. Think about it in peace.",
                "Was it on the tip of your tongue? I can wait a little.",
                "Lost for words? That happens to me too. Take your time.",
                "It is quiet here. I'll give you another moment.",
            ),
            Sentence.LetsBegin to listOf(
                "Then let's begin.",
                "All right, here comes the story.",
                "Good, then I'll start.",
                "Well then, listen to this.",
                "Here we go.",
            ),
            Sentence.NoStory to listOf(
                "No hurry with your question. Or tap $BUTTON, and I'll tell you the story.",
                "Take your time. If you would rather hear the story, tap $BUTTON.",
                "No question yet? That's fine. A tap on $BUTTON, and I begin to tell.",
                "I am here when you need me. With $BUTTON I tell you about this place.",
            ),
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
                "Rain is likely in the next hours. Let's keep a dry place in mind for then.",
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
                "It is raining, and it may go on for a while. Raincoats on, and let's enjoy the shine on the streets.",
                "The rain stays with us for now. An umbrella and dry shoes, and we are ready.",
                "Rain is our companion today. If it gets too much, a dry doorway is a good place for a story.",
                "It will probably stay wet for some time. The good thing is that we have many places nearly for ourselves.",
            ),
            Sentence.RainEnds to listOf(
                "It is still raining, but it will probably get dry on our way. Mind the puddles until then.",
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
                "The sky will probably stay clear. Look up now and then, maybe we see some stars.",
                "Hardly any clouds up there, and it should stay dry. Lovely weather for a walk in the dark.",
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
            Sentence.ColdRain to listOf(
                "It is cold, and rain is likely on our way. A warm raincoat and dry shoes are the right choice.",
                "Cold and probably wet: that is our weather. Scarf, umbrella, and off we go.",
                "Dress warmly and keep your umbrella close. Rain is likely, and it stays cold.",
            ),
            Sentence.ColdRainStays to listOf(
                "It is raining, and it is cold. Keep your hood up and your hands warm, and let's walk at a good pace.",
                "Rain and cold, both at once. If you get wet, let's find a dry place to warm up.",
                "It is wet and cold out here. Warm jacket, good shoes, and I keep you company.",
            ),
            Sentence.ColdRainEnds to listOf(
                "It is still raining, but it will probably get dry on our way. It stays cold, so keep your jacket closed.",
                "The rain should leave us later, the cold won't. Umbrella now, and gloves all the way.",
                "Wet and cold for now, and probably drier later. Keep moving, that warms best.",
            ),
            Sentence.ColdSunny to listOf(
                "Cold air and probably a lot of sunshine. Put on a scarf, and enjoy the clear view.",
                "It is cold, but the sun will probably stay with us. Let's walk on the sunny side.",
                "A bright and cold walk is likely. Gloves on, sunglasses too, and off we go.",
            ),
            Sentence.ColdStarry to listOf(
                "It is cold, dark and clear. Dress warmly, and look up now and then, maybe we see some stars.",
                "It will probably stay clear and cold. Hat and gloves on, and mind your step in the dark.",
                "Cold, dry and hardly any clouds. A warm scarf, and the quiet streets are ours.",
            ),
            Sentence.ColdDry to listOf(
                "It is cold, but it will probably stay dry. Do you have a scarf and gloves?",
                "Dress warmly, it is a cold walk. At least rain is not likely.",
                "Cold, but probably dry. The best against it is to keep moving, so let's go!",
            ),
            Sentence.ColdFog to listOf(
                "It is cold, and it may be misty. Dress warmly, and stay where others can see you.",
                "Mist and cold air: old walls look full of secrets then. Keep your scarf up, and take care when you cross a street.",
                "The view may not reach far, and it is cold. Gloves on, and let's look at the small things close to us.",
            ),
            Sentence.ColdWind to listOf(
                "It is cold, and a strong wind is likely. Close your jacket, and stay away from old trees.",
                "The wind makes the cold feel even colder. Hat on tight, and go inside if it becomes too strong.",
                "Cold and windy: pull up your scarf, and take care near trees and scaffolding.",
            ),
            Sentence.HotRain to listOf(
                "It is hot today, and rain is likely too. Take sun cream, enough to drink, and something against the rain.",
                "Heat and maybe a shower on our way. Sun cream on, drink often, and keep a light raincoat with you.",
                "A hot day, and we may get wet. Pack water, sun cream and an umbrella, and we are ready for both.",
            ),
            Sentence.WindyRain to listOf(
                "Rain and a strong wind are likely on our way. A raincoat with a hood is better than an umbrella now.",
                "It may get wet and stormy. Close your jacket well, and let's keep away from old trees.",
                "Wind and rain, both may come. Hold on to your hood, and go inside if it becomes too much.",
            ),
            Sentence.WindySnow to listOf(
                "Snow and a strong wind are likely on our way. Pull your hat down, and mind your step.",
                "It may snow and storm. Dress warmly, and let's go inside if we can't see well any more.",
                "Wind and snow, both may come. Warm gloves, a tight scarf, and small steps where it is slippery.",
            ),
            Sentence.Ice to listOf(
                "Please take care: rain may freeze on the ground, and it can be very slippery. Small steps, and hold on where you can.",
                "The ground may turn to ice on our way. If it gets slippery, let's wait inside. No story is worth a fall.",
                "Freezing rain is likely. Walk slowly, keep your hands free, and stay away from steep steps.",
            ),
            Sentence.HotStorm to listOf(
                "It is hot, and a thunderstorm is likely on our way. Use sun cream, drink enough, and go inside at the first thunder.",
                "Heat first, and maybe thunder later. Sun cream and water now, and let's stay near places where we can go in.",
                "A hot day that may end in a thunderstorm. Drink often, don't forget the sun cream, and keep an eye on the sky.",
            ),
            Sentence.MorningWalk to listOf(
                "I am happy to guide you on this morning walk.",
                "How nice to begin the morning with you. Let's go!",
                "A morning walk together, that is just what I like.",
                "I look forward to showing you around this morning.",
                "This morning I am your guide, and I am glad about it.",
                "Lovely that we walk together this morning.",
            ),
            Sentence.DayWalk to listOf(
                "I am happy to guide you on today's walk.",
                "How nice to be on the way with you today. Let's go!",
                "I look forward to our walk today.",
                "Today I am your guide, and I am glad about it.",
                "Lovely that you take me along today.",
                "I can't wait to tell you what I know about the places here.",
            ),
            Sentence.EveningWalk to listOf(
                "I am happy to guide you on this evening walk.",
                "How nice to end the day with a walk. I am glad to come along.",
                "I look forward to showing you around this evening.",
                "An evening walk together, that is just what I like.",
                "This evening I am your guide, and I am glad about it.",
                "Lovely that we walk together this evening.",
            ),
            Sentence.NightWalk to listOf(
                "I am happy to guide you on this night walk.",
                "A walk at night is something special. How nice to be your guide!",
                "I look forward to showing you around tonight.",
                "So late, and still on the way. I am glad to keep you company.",
                "Tonight I am your guide, and I am happy about it.",
                "The streets are quiet now. Lovely that we walk together tonight.",
            ),
        )
    }
}
