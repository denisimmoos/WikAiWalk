package app.wikaiwalk.core.wiki

import app.wikaiwalk.core.settings.Settings
import kotlinx.coroutines.withTimeoutOrNull

/** Looks in other articles of Wikipedia for what the one of a place doesn't say. */
interface ArticleSearch {
    /** It never throws, a failure is part of the answer. */
    suspend fun search(article: Article, words: String): FoundArticles
}

/** Looks for what Wikipedia says about a place that has no article on the map. */
interface PlaceMentions {
    /** In at most a few seconds. Empty when there is nothing or Wikipedia doesn't answer. It never throws. */
    suspend fun mentions(article: Article, town: String): List<Mention>
}

/** [text] is only what is about the place. [isAbout] when the whole article is about it, so nobody else has to be asked. */
data class Mention(val title: String, val url: String, val text: String, val isAbout: Boolean)

/** The best one first. [isFailed] when there are none because Wikipedia didn't answer. */
data class FoundArticles(
    val articles: List<FoundArticle>,
    val isFailed: Boolean = false,
    /** What fits too, but was not read. */
    val others: List<Article> = emptyList(),
)

data class FoundArticle(
    val title: String,
    val url: String,
    val text: String,
    /** To have all of it told. */
    val article: Article? = null,
)

/** Reads the article that fits best, and how the next ones begin. It needs no key. */
class MoreArticles(
    private val client: WikipediaClient,
    /** For a place without an article, whose own language nobody knows. */
    private val country: CountrySource? = null,
    private val settings: () -> Settings,
) : ArticleSearch, PlaceMentions {
    /** The Wikipedia of the country knows most about its people and events. */
    private fun languages(article: Article, settings: Settings): List<String> {
        val own = if (article.facts == null) {
            listOf(article.language)
        } else {
            // Where people speak several languages, that of the user first.
            country?.at(article.latitude, article.longitude).orEmpty().flatMap(::languagesOf).distinct().sortedByDescending { it == settings.language }.take(MOST_READ)
        }
        return (own + settings.language + "en").distinct()
    }

    override suspend fun mentions(article: Article, town: String): List<Mention> {
        val name = article.title.replace('"', ' ').trim()
        // Without the town, any restaurant with this name could be found.
        if (name.isEmpty() || town.isBlank()) return emptyList()
        val settings = settings()
        return withTimeoutOrNull(LONGEST_MENTION_WAIT_MILLIS) {
            try {
                languages(article, settings).firstNotNullOfOrNull { language ->
                    // In quotation marks, only the whole name counts.
                    val found = client.searchObjects(settings, language, "\"$name\" ${town.replace('"', ' ')}").take(MOST_MENTIONS)
                    found.mapNotNull { mention(settings, it.article, name, town) }.sortedByDescending { it.isAbout }.ifEmpty { null }
                }
            } catch (_: WikiException) {
                null
            }
        }.orEmpty()
    }

    private suspend fun mention(settings: Settings, found: Article, name: String, town: String): Mention? {
        val text = try {
            client.text(settings, found.language, found.id)
        } catch (_: WikiException) {
            return null // The other one may say enough.
        }
        if (!text.contains(town, ignoreCase = true) && !found.title.contains(town, ignoreCase = true)) return null
        // An article about old towns in general also names this town somewhere, but not at its beginning.
        val isHere = (found.title + " " + text.take(BEGINNING)).contains(town, ignoreCase = true)
        val isAbout = isHere && found.title.substringBefore(" (").removeSuffix(" $town").equals(name, ignoreCase = true)
        val fitting = if (isAbout) text else text.lines().filter { it.contains(name, ignoreCase = true) && !it.startsWith("==") }.joinToString("\n")
        return fitting.trim().take(if (isAbout) LONGEST_TEXT else LONGEST_INTRO).ifEmpty { null }?.let { Mention(found.title, found.url, it, isAbout) }
    }

    override suspend fun search(article: Article, words: String): FoundArticles {
        if (areOnlyYears(words)) return FoundArticles(emptyList())
        val settings = settings()
        var found = emptyList<WikipediaClient.ObjectArticle>()
        var text: String? = null
        var isFailed = false
        // When the time is over, what is there already has to do.
        val isInTime = withTimeoutOrNull(LONGEST_WAIT_MILLIS) {
            for (language in languages(article, settings)) {
                try {
                    found = client.searchObjects(settings, language, words, MOST_OFFERED)
                        // The AI has read this one. The same place in another language can say more.
                        .filter { it.intro.isNotBlank() && (it.article.id != article.id || language != article.language) }
                        // The search also finds texts that have these words only somewhere. No article is better than one about something else (Denis).
                        .filterNot { isNamesake(article, words, it.article) || isYear(it.article.title) }
                        .let { all -> all.filter { fits(words, "${it.article.title} ${it.intro}") }.ifEmpty { all.take(1).filter { isMisspelled(words, it.article.title) } } }
                } catch (e: WikiException) {
                    isFailed = true
                    if (e.problem == WikiProblem.NoConnection) break
                }
                if (found.isNotEmpty()) break
            }
            val best = found.firstOrNull()?.article ?: return@withTimeoutOrNull true
            text = try {
                client.text(settings, best.language, best.id)
            } catch (_: WikiException) {
                null // Its beginning is there.
            }
            true
        } ?: false
        val articles = found.take(MOST_READ).mapIndexed { index, one ->
            FoundArticle(one.article.title, one.article.url, text?.takeIf { index == 0 }?.take(LONGEST_TEXT) ?: one.intro.take(LONGEST_INTRO), one.article.copy(isObject = false))
        }
        return FoundArticles(articles, isFailed = articles.isEmpty() && (isFailed || !isInTime), found.drop(MOST_READ).map { it.article.copy(isObject = false) })
    }

    /** Whether the [words] are the name of the [place], and [hit] is another place far away that is called the same. */
    private fun isNamesake(place: Article, words: String, hit: Article): Boolean {
        val isOnMap = hit.latitude != 0.0 || hit.longitude != 0.0
        return isOnMap && isNameOf(words, place.title) && hit.distanceFrom(place.latitude, place.longitude) > FURTHEST_METERS
    }

    private companion object {
        /** Further away, a place with the same name is another one. */
        const val FURTHEST_METERS = 30_000.0

        /** The user is standing there and waits. */
        const val LONGEST_WAIT_MILLIS = 12_000L
        const val MOST_READ = 3

        /** The user can choose from them. Wikipedia gives at most 20 beginnings at once. */
        const val MOST_OFFERED = 12

        /** The internet comes after it, and the user waits for both. */
        const val LONGEST_MENTION_WAIT_MILLIS = 5_000L
        const val MOST_MENTIONS = 2
        const val BEGINNING = 600

        /** All of a long article would cost too much. */
        const val LONGEST_TEXT = 12_000
        const val LONGEST_INTRO = 2_000
    }
}
