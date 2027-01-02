package app.wikaiwalk.core.sights

import app.wikaiwalk.core.WallClock
import app.wikaiwalk.core.settings.Settings
import app.wikaiwalk.core.storage.TextStore
import app.wikaiwalk.core.storage.saved
import app.wikaiwalk.core.wiki.Article
import app.wikaiwalk.core.wiki.WikiException
import app.wikaiwalk.core.wiki.WikipediaClient
import app.wikaiwalk.core.wiki.languagesOf
import java.util.Locale
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** What Wikivoyage has about where somebody is. Each can be told like a place. */
@Serializable
data class TravelGuides(val town: Article? = null, val country: Article? = null) {
    val all: List<Article> get() = listOfNotNull(town, country).distinctBy { it.key }
}

/**
 * Finds the articles of Wikivoyage about the town and the country. It is free. Each is taken in the language of the profile, or else in
 * that of the country, or else in English. The AI retells it in the language of the profile anyway.
 */
class TravelGuideFinder(
    /** One of its own, because a busy Wikivoyage lets all its requests wait. */
    private val client: WikipediaClient,
    private val store: TextStore,
    private val clock: WallClock,
    private val background: CoroutineContext,
    private val settings: () -> Settings,
) {
    /** [at] is null when only the country is known. Never throws: what can't be reached is missing. */
    suspend fun of(country: String?, at: Pair<Double, Double>?): TravelGuides = withContext(background) {
        val settings = settings()
        val languages = (listOf(settings.language.substringBefore('-')) + country?.let(::languagesOf).orEmpty() + "en").distinct().filter { it in VOYAGES }
        // About 1 km. Whoever walks on is still in the same town.
        val question = listOf(languages.first(), country, at?.let { String.format(Locale.ROOT, "%.2f %.2f", it.first, it.second) }).joinToString("|")
        val saved = load().firstOrNull { it.question == question }
        if (saved != null && clock.epochMillis() - saved.atMillis in 0 until KEPT_MILLIS) return@withContext saved.guides
        var isWhole = true
        suspend fun first(ask: suspend (String) -> Article?): Article? = languages.firstNotNullOfOrNull {
            try {
                ask(it)
            } catch (_: WikiException) {
                isWhole = false
                null
            }
        }
        val guides = TravelGuides(
            at?.let { (latitude, longitude) -> first { client.townGuides(settings, it, latitude, longitude).firstOrNull() } },
            country?.let { code -> first { language -> titleOf(code, language)?.let { client.guide(settings, language, it) } } },
        )
        if (isWhole) store.write(FILE, Json.encodeToString((listOf(Saved(question, guides, clock.epochMillis())) + load().filter { it.question != question }).take(MAX_SAVED)))
        if (isWhole || saved == null) guides else TravelGuides(guides.town ?: saved.guides.town, guides.country ?: saved.guides.country)
    }

    private fun titleOf(country: String, language: String): String? =
        if (language == "en") CountrySources.voyageTitle(country) else Locale.Builder().setRegion(country).build().getDisplayCountry(Locale.forLanguageTag(language)).takeIf { it != country }

    private fun load(): List<Saved> = store.saved<List<Saved>>(FILE).orEmpty()

    @Serializable
    private data class Saved(val question: String, val guides: TravelGuides, val atMillis: Long)

    companion object {
        const val FILE = "travel-guides.json"
        private const val MAX_SAVED = 50

        /** As long as the sources of the country. Then an article can have a new version. */
        private const val KEPT_MILLIS = 7 * 24 * 60 * 60 * 1000L

        /** The languages in which there is a Wikivoyage. */
        private val VOYAGES = "bn cs de el en eo es fa fi fr he hi id it ja nl pl ps pt ro ru sv tr uk vi zh".split(' ').toSet()
    }
}
