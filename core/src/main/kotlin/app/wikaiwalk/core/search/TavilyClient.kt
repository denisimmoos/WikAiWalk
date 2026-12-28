package app.wikaiwalk.core.search

import app.wikaiwalk.core.WallClock
import app.wikaiwalk.core.ai.AiException
import app.wikaiwalk.core.ai.AiProblem
import app.wikaiwalk.core.ai.AiService
import app.wikaiwalk.core.ai.ApiKey
import app.wikaiwalk.core.ai.KeyTester
import app.wikaiwalk.core.storage.Meter
import app.wikaiwalk.core.storage.TextStore
import app.wikaiwalk.core.storage.tolerantJson
import app.wikaiwalk.core.usage.Account
import app.wikaiwalk.core.usage.AccountReader
import app.wikaiwalk.core.usage.Allowance
import app.wikaiwalk.core.wiki.HttpAnswer
import app.wikaiwalk.core.wiki.HttpClient
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import java.io.IOException
import java.net.URI
import java.net.URISyntaxException
import java.time.ZoneOffset

/** Searches in a month. */
class SearchMeter(store: TextStore, clock: WallClock) : Meter(store, clock, FILE, ZoneOffset.UTC, whenBroken = 0) {
    companion object {
        const val FILE = "web-searches.json"

        /** What is free. Without a payment card, Tavily answers no more after that. */
        const val LIMIT = 1000L
    }
}

/** Searches the internet with Tavily. */
class TavilyClient(
    private val http: HttpClient,
    private val meter: SearchMeter,
    private val allowance: Allowance,
) : WebSearch, KeyTester, AccountReader {
    override val service = AiService.Tavily

    override suspend fun search(question: String, website: String?, key: ApiKey): List<WebPage> {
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
            tolerantJson.decodeFromString<Results>(body.toString()).results
        } catch (_: IllegalArgumentException) {
            throw AiException(AiProblem.Unclear)
        }.filter { isCurrentPage(it.url) }
            .map { WebPage(it.title.orEmpty(), it.url, it.content.orEmpty().take(LONGEST_TEXT)) }
    }

    /** Asks only how much the account has used, so it costs no search. */
    override suspend fun test(key: ApiKey): AiException? = try {
        val answer = ask { http.get("$ADDRESS/usage", headers(key)) }
        if (answer.status == 200) null else problem(answer, key)
    } catch (e: AiException) {
        e
    }

    /** Counts everything that uses the account, so it can be more than what this phone has counted. */
    override suspend fun read(key: ApiKey): Account {
        val answer = ask { http.get("$ADDRESS/usage", headers(key)) }
        if (answer.status != 200) throw problem(answer, key)
        val account = try {
            tolerantJson.decodeFromString<Used>(answer.body).account
        } catch (e: IllegalArgumentException) {
            throw AiException(AiProblem.Unclear, cause = e)
        }
        return Account.Searches(account.used, account.limit)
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
            // The free searches of the account are used up, maybe by another app.
            432, 433 -> AiProblem.LimitReached
            else -> AiProblem.of(answer.status)
        }
        val message = try {
            tolerantJson.decodeFromString<Failure>(answer.body).detail?.error
        } catch (_: IllegalArgumentException) {
            null
        }
        return AiException(problem, key.hideIn(message))
    }

    @Serializable
    private data class Failure(val detail: Detail? = null)

    @Serializable
    private data class Detail(val error: String? = null)

    @Serializable
    private data class Used(val account: Plan)

    @Serializable
    private data class Plan(@SerialName("plan_usage") val used: Long, @SerialName("plan_limit") val limit: Long? = null)

    @Serializable
    private data class Results(val results: List<Result>)

    @Serializable
    private data class Result(val title: String? = null, val url: String = "", val content: String? = null)

    companion object {
        const val ADDRESS = "https://api.tavily.com"
        private const val MOST = 5
        private const val LONGEST_TEXT = 2000
        private const val LONGEST_WAIT_MILLIS = 20_000L

        private val NOT_UNDERSTOOD = setOf(400, 422)
    }
}

/** `museum.example` for `https://www.museum.example/visit`. Null when it is no address. */
fun hostOf(url: String): String? = try {
    URI(url.substringBefore('?').substringBefore('#').replace(" ", "%20")).host?.lowercase()?.removePrefix("www.")
} catch (_: URISyntaxException) {
    null
}
