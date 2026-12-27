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

    data object Unknown : Guess
}

/** Finds the place on a photo: with the AI, and for a place that isn't in the list, with Wikipedia. */
class PhotoFinder(
    private val stories: AiStories,
    private val wikipedia: WikipediaClient,
    private val settings: SettingsKeeper,
) {
    val service: AiService get() = stories.service

    /**
     * [places] are the ones around the user, the nearest first. [here] is where the user is, if the photo was
     * taken there. It stays on the phone.
     */
    @Throws(AiException::class)
    suspend fun find(picture: Picture, places: List<Place>, here: Position?): Guess {
        val language = settings.effective.value.language
        val answer = PhotoPrompt.read(stories.look(PhotoPrompt.of(picture, places, here != null, language))) ?: throw AiException(AiProblem.NoAnswer)
        val why = answer.why.trim().take(LONGEST_REASON)
        places.take(PhotoPrompt.MOST_PLACES).getOrNull(answer.number - 1)?.let { return Guess.Found(it, why) }
        val names = listOf(answer.name, answer.local).map(::clean).filter { it.isNotEmpty() }.distinct()
        val town = clean(answer.town)
        val name = names.firstOrNull() ?: return Guess.Unknown
        // The AI may have missed it in the list.
        places.firstOrNull { place -> names.any { it.equals(place.article.title, ignoreCase = true) } }?.let { return Guess.Found(it, why) }
        val languages = (listOf(language) + places.map { it.article.language } + "en").distinct().take(MOST_LANGUAGES)
        // The user is waiting, and the name alone is worth something too.
        val article = withTimeoutOrNull(LONGEST_SEARCH) { article(names, town, languages, here) }
        if (article != null) {
            val known = places.firstOrNull { it.article.wikidataId != null && it.article.wikidataId == article.wikidataId }
            return Guess.Found(known ?: Place(article, 0.0).let { if (here == null) it else it.seenFrom(here.latitude, here.longitude) }, why)
        }
        return if (here == null) Guess.OnlyName(name, town, why) else Guess.Found(placeWithOnlyName(name, here.latitude, here.longitude, town.ifEmpty { null }), why)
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
        const val MOST_LANGUAGES = 3
        val LONGEST_SEARCH = 10.seconds

        /** A mountain can be seen from far away, but the church with the same name in another country can't. */
        const val FURTHEST_METERS = 100_000
    }
}
