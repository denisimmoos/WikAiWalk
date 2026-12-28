package app.wikaiwalk.core.photo

import app.wikaiwalk.core.ai.AiException
import app.wikaiwalk.core.ai.AiProblem
import app.wikaiwalk.core.ai.AiService
import app.wikaiwalk.core.ai.AiStories
import app.wikaiwalk.core.ai.Picture
import app.wikaiwalk.core.location.Position
import app.wikaiwalk.core.map.isSameName
import app.wikaiwalk.core.places.Place
import app.wikaiwalk.core.places.placeWithOnlyName
import app.wikaiwalk.core.places.seenFrom
import app.wikaiwalk.core.settings.SettingsKeeper
import app.wikaiwalk.core.wiki.Article
import app.wikaiwalk.core.wiki.WikiException
import app.wikaiwalk.core.wiki.WikipediaClient
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.withTimeoutOrNull

/** What the AI thinks of a photo. The user has the last word. */
sealed interface Guess {
    /** [why] says what the AI sees, or is empty. */
    data class Found(val place: Place, val why: String) : Guess

    /** The AI knows the place, but no article about it was found, and nobody knows where it is. */
    data class OnlyName(val name: String, val town: String, val why: String) : Guess {
        val words: String get() = if (town.isEmpty() || name.contains(town, ignoreCase = true)) name else "$name $town"
    }

    /** A thing and not a place. It has an article only if a fitting one was found. */
    data class Object(val thing: Thing, val why: String) : Guess

    /** [why] says what the AI sees anyway, or is empty. */
    data class Unknown(val why: String = "", val isObject: Boolean = false) : Guess
}

/** Finds the place or the object on a photo: with the AI, and what isn't in the list, with Wikipedia. */
class PhotoFinder(
    private val stories: AiStories,
    private val wikipedia: WikipediaClient,
    private val settings: SettingsKeeper,
) {
    val service: AiService get() = stories.service

    /**
     * [places] are the ones around the photo, or else around the user, the nearest first. [here] is where the photo
     * was taken, if that is known. The AI doesn't get it.
     */
    @Throws(AiException::class)
    suspend fun find(picture: Picture, places: List<Place>, here: Position?): Guess {
        val language = settings.effective.value.language
        val answer = PhotoPrompt.read(stories.look(PhotoPrompt.of(picture, places, here != null, language))) ?: throw AiException(AiProblem.NoAnswer)
        val why = answer.why.trim().take(LONGEST_REASON)
        places.take(PhotoPrompt.MOST_PLACES).getOrNull(answer.number - 1)?.let { return Guess.Found(it, why) }
        val names = listOf(answer.name, answer.local).map(::clean).filter { it.isNotEmpty() }.distinct()
        val town = clean(answer.town)
        val name = names.firstOrNull() ?: return Guess.Unknown(why, answer.isObject)
        // The AI may have missed it in the list.
        places.firstOrNull { place -> names.any { it.equals(place.article.title, ignoreCase = true) } }?.let { return Guess.Found(it, why) }
        if (answer.isObject) return Guess.Object(thing(answer, names, languages(language, places), here), why)
        // The user is waiting, and the name alone is worth something too.
        val article = withTimeoutOrNull(LONGEST_SEARCH) { article(names, town, languages(language, places), here) }
        if (article != null) {
            val known = places.firstOrNull { it.article.wikidataId != null && it.article.wikidataId == article.wikidataId }
            return Guess.Found(known ?: Place(article, 0.0).let { if (here == null) it else it.seenFrom(here.latitude, here.longitude) }, why)
        }
        return if (here == null) Guess.OnlyName(name, town, why) else Guess.Found(placeWithOnlyName(name, here.latitude, here.longitude, town.ifEmpty { null }), why)
    }

    private fun languages(own: String, places: List<Place>) = (listOf(own) + places.map { it.article.language } + "en").distinct().take(MOST_LANGUAGES)

    private suspend fun thing(answer: PhotoAnswer, names: List<String>, languages: List<String>, here: Position?): Thing {
        val maker = clean(answer.maker)
        // Without a maker or a fame of its own it is one of many, and Wikipedia only knows its kind.
        val found = if (!answer.famous && maker.isEmpty()) null else withTimeoutOrNull(LONGEST_SEARCH) { objectArticle(names, maker, languages) }
        val sign = answer.sign.trim().take(LONGEST_SIGN)
        val about = answer.about.trim().take(LONGEST_REASON * 3)
        val line = answer.line.trim().take(LONGEST_NAME)
        val spot = here?.let { Spot.of(it.latitude, it.longitude) }
        val article = found ?: objectWithoutArticle(names.first(), line, sign, about, settings.effective.value.language, spot)
        return Thing(names.first(), line, isNamedOnSign = answer.named && sign.isNotEmpty(), about, article, stories.photoWriter)
    }

    /** Many works have the same name, so the article must name the [maker]. */
    private suspend fun objectArticle(names: List<String>, maker: String, languages: List<String>): Article? {
        val now = settings.effective.value
        fun WikipediaClient.ObjectArticle.fits(isExact: Boolean): Boolean {
            val title = article.title.substringBefore(" (")
            if (maker.isNotEmpty() && isSameName(maker, title)) return false // About the maker, not about the work.
            val isAlike = names.any { isSameName(it.substringBefore(" ("), title) }
            val isByMaker = maker.isEmpty() || maker.split(' ').any { it.length >= SHORTEST_PART_OF_NAME && intro.contains(it, ignoreCase = true) }
            return isByMaker && (isAlike || isExact)
        }
        return try {
            // Its title can have changed, and then the old one leads there.
            languages.firstNotNullOfOrNull { language -> wikipedia.objectsTitled(now, language, names).firstOrNull { it.fits(isExact = true) } }
                ?: languages.firstNotNullOfOrNull { language ->
                    wikipedia.searchObjects(now, language, "${names.last()} $maker".trim()).firstOrNull { it.fits(isExact = false) }
                }
        } catch (_: WikiException) {
            null
        }?.article
    }

    /** Null also when Wikipedia can't be asked. The name of the place is worth something without it. */
    private suspend fun article(names: List<String>, town: String, languages: List<String>, here: Position?): Article? {
        fun fits(article: Article) = !article.isBroad && (here == null || article.distanceFrom(here.latitude, here.longitude) < FURTHEST_METERS)
        val now = settings.effective.value
        return try {
            languages.firstNotNullOfOrNull { language -> wikipedia.titled(now, language, names).firstOrNull(::fits) }
                // The title can be a little different, so the names must be alike.
                ?: languages.firstNotNullOfOrNull { language ->
                    wikipedia.search(now, language, "${names.last()} $town".trim()).firstOrNull { fits(it) && names.any { name -> isSameName(name, it.title) } }
                }
        } catch (_: WikiException) {
            null
        }
    }

    /** These signs mean something else in a question to Wikipedia. */
    private fun clean(name: String) = name.replace(Regex("[|#<>\\[\\]{}\\s]+"), " ").trim().take(LONGEST_NAME)

    private companion object {
        const val LONGEST_REASON = 300
        const val LONGEST_NAME = 120
        const val LONGEST_SIGN = 1_500
        const val SHORTEST_PART_OF_NAME = 4
        const val MOST_LANGUAGES = 3
        val LONGEST_SEARCH = 10.seconds

        /** A mountain can be seen from far away, but the church with the same name in another country can't. */
        const val FURTHEST_METERS = 100_000
    }
}
