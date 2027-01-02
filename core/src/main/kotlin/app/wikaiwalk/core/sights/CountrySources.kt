package app.wikaiwalk.core.sights

import app.wikaiwalk.core.storage.tolerantJson
import app.wikaiwalk.core.wiki.HttpClient
import app.wikaiwalk.core.wiki.wikiUrl
import java.io.IOException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

enum class CountrySite(val title: String) { Wikivoyage("Wikivoyage"), TravelAdvice("GOV.UK") }

/** What one of the sites says, cut down to what the page needs. [url] is for people. */
@Serializable
data class CountrySource(val site: CountrySite, val text: String, val url: String)

/** [missing] couldn't be reached. A site that has no page about the country isn't missing. */
data class CountryReading(val sources: List<CountrySource>, val missing: List<CountrySite>)

/** Reads about a country on Wikivoyage and in the travel advice of the British government, one question each. */
class CountrySources(private val http: HttpClient) {
    /** A site that is among the [known] ones isn't asked again. */
    suspend fun read(country: String, known: List<CountrySource> = emptyList()): CountryReading = coroutineScope {
        val (page, advice) = PAGES[country] ?: return@coroutineScope CountryReading(emptyList(), emptyList())
        fun isNeeded(site: CountrySite) = known.none { it.site == site }
        val answers = listOfNotNull(
            page?.takeIf { isNeeded(CountrySite.Wikivoyage) }?.let { CountrySite.Wikivoyage to async { ask(wikiUrl(WIKIVOYAGE, "en", QUESTION + ("titles" to it)), ::ofWikivoyage) } },
            advice?.takeIf { isNeeded(CountrySite.TravelAdvice) }?.let { CountrySite.TravelAdvice to async { ask("$ADVICE/api/content/foreign-travel-advice/$it") { body -> ofAdvice(body, it) } } },
        )
        val read = answers.map { (site, answer) -> site to answer.await() }
        CountryReading((known + read.mapNotNull { (it.second as? Found.Text)?.source }).sortedBy { it.site }, read.filter { it.second == null }.map { it.first })
    }

    private sealed interface Found {
        data class Text(val source: CountrySource) : Found

        /** It has nothing about the country. */
        data object Nothing : Found
    }

    /** Null when it didn't answer, or nobody can read the answer. */
    private suspend fun ask(url: String, read: (String) -> CountrySource?): Found? {
        repeat(ATTEMPTS) { attempt ->
            val answer = try {
                http.get(url)
            } catch (_: IOException) {
                null
            }
            when (answer?.status) {
                200 -> return try {
                    read(answer.body)?.let(Found::Text) ?: Found.Nothing
                } catch (_: IllegalArgumentException) {
                    if (attempt > 0) return null
                    // Sometimes an error comes as a good answer, and is gone a moment later.
                    delay(SHORTEST_WAIT_MILLIS)
                    return@repeat
                }
                404, 410 -> return Found.Nothing
            }
            // Wikivoyage answers "too many" to whole networks at times, and says how long to wait.
            val wait = maxOf((answer?.retryAfter?.trim()?.toLongOrNull() ?: 0) * 1000, SHORTEST_WAIT_MILLIS shl attempt)
            // Without internet, more tries only keep the user waiting.
            if (attempt == ATTEMPTS - 1 || answer == null && attempt > 0 || wait > LONGEST_WAIT_MILLIS) return null
            delay(wait)
        }
        return null
    }

    @Serializable
    private data class Advice(val details: Details = Details()) {
        @Serializable
        data class Details(val parts: List<Part> = emptyList())

        @Serializable
        data class Part(val slug: String = "", val body: JsonElement? = null)
    }

    internal companion object {
        private const val WIKIVOYAGE = "https://{language}.wikivoyage.org/w/api.php"
        private const val ADVICE = "https://www.gov.uk"
        private val QUESTION = mapOf("action" to "query", "format" to "json", "formatversion" to "2", "redirects" to "1", "prop" to "revisions|info", "inprop" to "url", "rvprop" to "content", "rvslots" to "main")
        private const val ATTEMPTS = 4
        private const val SHORTEST_WAIT_MILLIS = 3_000L
        private const val LONGEST_WAIT_MILLIS = 30_000L

        /** The pages on both sites, by the code of the country. */
        private val PAGES: Map<String, Pair<String?, String?>> by lazy {
            CountrySources::class.java.getResourceAsStream("/country-sources.txt")?.bufferedReader()?.use { it.readLines() }.orEmpty()
                .filter { !it.startsWith("#") && '|' in it }
                .associate { line -> line.take(2) to line.drop(3).split(" | ").map { part -> part.takeIf { it != "-" } }.let { it[0] to it[1] } }
        }
        val countries: Set<String> get() = PAGES.keys

        /** What the English Wikivoyage calls it. */
        fun voyageTitle(country: String): String? = PAGES[country]?.first

        /** What is wanted of a part: all of it, or only what stands below such a heading. And how much at most. */
        private class Wanted(val part: String, val most: Int, val below: Regex? = null)

        private fun words(words: String) = Regex(words, RegexOption.IGNORE_CASE)

        private val WANTED = listOf(
            Wanted("Respect", 9_000),
            Wanted("Understand", 5_000, words("holiday|festival|culture|people|religion|calendar")),
            Wanted("Talk", 2_500),
            Wanted("Buy", 5_000, words("tip|currenc|money|bargain|haggl|shopping|opening")),
            Wanted("Eat", 3_500),
            Wanted("Drink", 2_500),
            Wanted("Stay healthy", 2_500),
            Wanted("Cope", 2_500),
        )
        private val PART = Regex("""^==([^=].*?)==\s*$""", RegexOption.MULTILINE)
        private val SMALL_PART = Regex("""^===+([^=].*?)===+\s*$""", RegexOption.MULTILINE)
        private val NOISE = Regex("""\[\[(?:File|Image):[^\n]*]]|<!--.*?-->|<ref[^>]*/>|<ref.*?</ref>|\{\{(?:seealso|main|pagebanner|mapframe|mapshape)[^}]*\}\}""", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
        private val BOX = Regex("""^\|?\s*(currency)\s*=\s*(\S.*)$""", RegexOption.MULTILINE)

        /** The text between the headings, each with its name. */
        private fun parts(text: String, heading: Regex): List<Pair<String, String>> {
            val found = heading.findAll(text).toList()
            return found.mapIndexed { i, one -> one.groupValues[1].trim() to text.substring(one.range.last + 1, found.getOrNull(i + 1)?.range?.first ?: text.length).trim() }
        }

        private fun ofWikivoyage(body: String): CountrySource? {
            val page = ((tolerantJson.parseToJsonElement(body) as? JsonObject)?.get("query") as? JsonObject)?.get("pages")?.let { (it as? JsonArray)?.firstOrNull() as? JsonObject } ?: throw IllegalArgumentException("No page")
            val revision = (page["revisions"] as? JsonArray)?.firstOrNull() as? JsonObject ?: return null
            val text = (((revision["slots"] as? JsonObject)?.get("main") as? JsonObject)?.get("content") as? JsonPrimitive)?.contentOrNull ?: return null
            return CountrySource(CountrySite.Wikivoyage, short(text).ifEmpty { return null }, (page["fullurl"] as? JsonPrimitive)?.contentOrNull ?: "https://en.wikivoyage.org")
        }

        /** An article can have 250,000 letters, and the AI is paid by length. */
        internal fun short(article: String): String {
            val text = article.replace(NOISE, "")
            val all = parts(text, PART).toMap()
            val box = BOX.findAll(text).take(1).joinToString("\n") { "${it.groupValues[1]}: ${it.groupValues[2].trim()}" }
            val chosen = (listOf(box) + WANTED.mapNotNull { wanted ->
                val part = all[wanted.part] ?: return@mapNotNull null
                val wantedText = if (wanted.below == null) part else parts(part, SMALL_PART).filter { wanted.below.containsMatchIn(it.first) }.joinToString("\n") { "${it.first}: ${it.second}" }
                wantedText.take(wanted.most).takeIf { it.isNotBlank() }?.let { "== ${wanted.part} ==\n$it" }
            }).filter { it.isNotBlank() }.joinToString("\n\n").replace(Regex("\n{3,}"), "\n\n")
            return listOf(chosen, hours(text, chosen)).filter { it.isNotEmpty() }.joinToString("\n\n")
        }

        private const val HOURS = "== Shops and tap water, from all parts of the article =="
        private const val MOST_HOURS = 3_000
        private val SENTENCE = Regex("""(?<=[.!?])\s+""")
        private const val RAMADAN = "Ramadan"
        private val MARKUP = Regex("""\[\[(?:[^|\]]*\|)?([^\]]*)]]|'{2,}""")
        private val TIME = Regex("""\{\{time\|([^}|]*)[^}]*\}\}""")
        private val ANY_HEADING = Regex("""(?m)^==+\s*|\s*==+\s*$""")
        private val GOES_ON = Regex("""^(?:Then|They|These|This|That|During (?:this|that)|However|But|And|In that case|The exception|An exception|To compensate)\b""")
        private val SHOPS = words("""\b(?:shops?|stores?|supermarkets?|businesses|malls?)\b""")
        private val OPEN = words("""\b(?:closed?|closes|closing|open|opens|opening|re-?open\w*|siesta)\b""")
        private val DAY = words("""(?:sun|mon|tues|wednes|thurs|fri|satur)day|sabbath|weekend|afternoon|lunch|midday|siesta""")
        private val TAP = words("""\btap water\b""")

        /** The days on which shops are closed stand anywhere in an article, often above the first small heading, and got lost (Denis). Those with a day come first. */
        private fun hours(article: String, chosen: String): String {
            val text = article.replace(TIME, "$1").replace(MARKUP, "$1")
            // The heading goes along: under "Ramadan", closed restaurants are no rule for the year.
            val found = ("== ==\n$text").split(ANY_HEADING).drop(1).chunked(2).flatMap { (heading, part) -> part.lines().map { heading to it } }.flatMap { (heading, line) ->
                val all = line.split(SENTENCE).map { it.trim(' ', '*', ':') }
                all.mapIndexedNotNull { i, one ->
                    val isAbout = one.length > 20 && (TAP.containsMatchIn(one) || SHOPS.containsMatchIn(one) && OPEN.containsMatchIn(one))
                    if (isAbout) (if (heading.isBlank()) "" else "$heading: ") + (if (RAMADAN in line && RAMADAN !in one) "(in $RAMADAN) " else "") + (if (GOES_ON.containsMatchIn(one) && i > 0) all[i - 1] + " " else "") + one else null
                }
            }.distinct()
            val (first, others) = found.partition { TAP.containsMatchIn(it) || DAY.containsMatchIn(it) }
            val kept = StringBuilder()
            for (one in first + others) if (kept.length + one.length < MOST_HOURS) kept.append(one).append('\n')
            return if (kept.isEmpty()) "" else "$HOURS\n${kept.trim()}"
        }

        /** Only this part of what was read, for a small question about it. */
        internal fun hoursOf(source: CountrySource): String = source.text.substringAfter(HOURS, "").trim()

        private val LAWS = Regex("""<h2[^>]*>\s*Laws and cultural[^<]*</h2>(.*?)(?=<h2|$)""", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
        private val END = Regex("</(?:p|li|h[1-6])>")
        private const val MOST_LAWS = 9_000

        private fun ofAdvice(body: String, slug: String): CountrySource? {
            val text = tolerantJson.decodeFromString<Advice>(body).details.parts.joinToString("\n") { part -> part.body?.let(::html).orEmpty() }
            val laws = LAWS.find(text)?.let { plain(it.groupValues[1]).take(MOST_LAWS) }.orEmpty()
            return if (laws.isEmpty()) null else CountrySource(CountrySite.TravelAdvice, laws, "$ADVICE/foreign-travel-advice/$slug")
        }

        /** Mostly a text, and sometimes a list with the text in several forms. */
        private fun html(body: JsonElement): String = when (body) {
            is JsonPrimitive -> body.contentOrNull.orEmpty()
            is JsonArray -> body.filterIsInstance<JsonObject>().firstOrNull { (it["content_type"] as? JsonPrimitive)?.contentOrNull == "text/html" }?.get("content")?.let(::html).orEmpty()
            else -> ""
        }

        private fun plain(html: String) = html.replace(END, "\n").replace(Regex("<[^>]*>"), "").replace("&amp;", "&").replace("&nbsp;", " ").replace("&rsquo;", "’")
            .lines().map { it.trim() }.filter { it.isNotEmpty() }.joinToString("\n")
    }
}
