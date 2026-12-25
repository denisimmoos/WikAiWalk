package app.wikaiwalk.core.search

import app.wikaiwalk.core.WallClock
import app.wikaiwalk.core.ai.AiException
import app.wikaiwalk.core.ai.AiProblem
import app.wikaiwalk.core.ai.ApiKey
import app.wikaiwalk.core.ai.KeyTester
import app.wikaiwalk.core.storage.Meter
import app.wikaiwalk.core.storage.TextStore
import app.wikaiwalk.core.usage.Allowance
import app.wikaiwalk.core.wiki.HttpAnswer
import app.wikaiwalk.core.wiki.HttpClient
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import java.io.IOException
import java.net.URI
import java.net.URISyntaxException
import java.time.ZoneOffset

/** A page that a search has found. [text] is only the part that fits the question. */
@Serializable
data class WebPage(val title: String, val url: String, val text: String)

/** Searches in a month. */
class SearchMeter(store: TextStore, clock: WallClock) : Meter(store, clock, FILE, ZoneOffset.UTC, whenBroken = 0) {
    companion object {
        const val FILE = "web-searches.json"

        /** What is free. Without a payment card, Tavily answers no more after that. */
        const val LIMIT = 1000L
    }
}

/** Searches the internet with Tavily, with the user's own key, and always without Wikipedia. */
class TavilyClient(
    private val http: HttpClient,
    private val meter: SearchMeter,
    private val allowance: Allowance,
) : KeyTester {
    /** One search. Pages of [website] come first, if it is known. */
    @Throws(AiException::class)
    suspend fun search(question: String, website: String?, key: ApiKey): List<WebPage> {
        if (!allowance.isOn) throw AiException(AiProblem.SwitchedOff)
        if (!meter.take(1, allowance.limit)) {
            allowance.onBudgetReached()
            throw AiException(AiProblem.LimitReached)
        }
        val body = StringBuilder()
        suspend fun ask(host: String?) = ask { http.post("$ADDRESS/search", headers(key), request(question, host)) { body.append(it).append('\n') } }
        // Nobody knows if Tavily has counted a lost question, so that one stays in the count.
        val host = website?.let(::hostOf)
        var answer = ask(host)
        // A search without the preference is better than none, for example when the website is written strangely.
        if (host != null && answer.status in NOT_UNDERSTOOD) answer = ask(null)
        if (answer.status != 200) {
            meter.correct(1, 0)
            throw problem(answer, key)
        }
        return try {
            json.decodeFromString<Results>(body.toString()).results
        } catch (_: IllegalArgumentException) {
            throw AiException(AiProblem.Unclear)
        }.filter { page -> isWeb(page.url) && hostOf(page.url)?.let(::isOldNews) == false }
            .map { WebPage(it.title.orEmpty(), it.url, it.content.orEmpty().take(LONGEST_TEXT)) }
    }

    /** Asks only how much the account has used, so it costs no search. */
    override suspend fun test(key: ApiKey): AiException? = try {
        val answer = ask { http.get("$ADDRESS/usage", headers(key)) }
        if (answer.status == 200) null else problem(answer, key)
    } catch (e: AiException) {
        e
    }

    private suspend fun ask(what: suspend () -> HttpAnswer): HttpAnswer = try {
        withTimeoutOrNull(LONGEST_WAIT_MILLIS) { what() } ?: throw AiException(AiProblem.TooSlow)
    } catch (e: IOException) {
        throw AiException(AiProblem.NoConnection, cause = e)
    }

    private fun headers(key: ApiKey) = mapOf("Authorization" to "Bearer ${key.secret}", "content-type" to "application/json")

    private fun request(question: String, host: String?) = buildJsonObject {
        put("query", question)
        put("search_depth", "basic")
        put("max_results", MOST)
        putJsonArray("exclude_domains") { OLD_NEWS.forEach { add(it) } }
        if (host != null) {
            putJsonArray("include_domains") { add(host) }
            put("include_domains_mode", "prefer")
        }
    }.toString()

    private fun problem(answer: HttpAnswer, key: ApiKey): AiException {
        val problem = when (answer.status) {
            401 -> AiProblem.Refused
            403 -> AiProblem.NotAllowed
            429 -> AiProblem.TooManyRequests
            // The free searches of the account are used up, maybe by another app.
            432, 433 -> AiProblem.LimitReached
            in 500..599 -> AiProblem.ServiceDown
            else -> AiProblem.Unclear
        }
        val message = try {
            json.decodeFromString<Failure>(answer.body).detail?.error
        } catch (_: IllegalArgumentException) {
            null
        }
        return AiException(problem, message?.replace(key.secret, key.toString())?.take(LONGEST_DETAIL))
    }

    @Serializable
    private data class Failure(val detail: Detail? = null)

    @Serializable
    private data class Detail(val error: String? = null)

    @Serializable
    private data class Results(val results: List<Result>)

    @Serializable
    private data class Result(val title: String? = null, val url: String = "", val content: String? = null)

    companion object {
        const val ADDRESS = "https://api.tavily.com"
        private const val MOST = 5
        private const val LONGEST_TEXT = 2000
        private const val LONGEST_WAIT_MILLIS = 20_000L
        private const val LONGEST_DETAIL = 300

        private val NOT_UNDERSTOOD = setOf(400, 422)

        /** Denis's rule: what is current never comes from Wikipedia. The others copy it. */
        private val OLD_NEWS = listOf(
            "wikipedia.org", "wikivoyage.org", "wikidata.org", "wikimedia.org", "wikiwand.com", "dbpedia.org", "alchetron.com",
        )

        private fun isOldNews(host: String) = OLD_NEWS.any { host == it || host.endsWith(".$it") }

        private fun isWeb(url: String) = url.startsWith("https://") || url.startsWith("http://")

        private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true }
    }
}

/** `museum.example` for `https://www.museum.example/visit`. Null when it is no address. */
fun hostOf(url: String): String? = try {
    URI(url.substringBefore('?').substringBefore('#').replace(" ", "%20")).host?.lowercase()?.removePrefix("www.")
} catch (_: URISyntaxException) {
    null
}
