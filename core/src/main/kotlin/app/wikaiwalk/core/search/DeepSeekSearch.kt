package app.wikaiwalk.core.search

import app.wikaiwalk.core.ai.AiException
import app.wikaiwalk.core.ai.AiProblem
import app.wikaiwalk.core.ai.AiService
import app.wikaiwalk.core.ai.ApiKey
import app.wikaiwalk.core.ai.CostMeter
import app.wikaiwalk.core.usage.Allowance
import app.wikaiwalk.core.wiki.HttpAnswer
import app.wikaiwalk.core.wiki.HttpClient
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.io.IOException

/**
 * Searches the internet with DeepSeek. The key and the budget are those of its AI, so [costs] is the
 * meter of both.
 */
class DeepSeekSearch(
    private val http: HttpClient,
    private val costs: CostMeter,
    private val allowance: Allowance,
) : WebSearch {
    override val service = AiService.DeepSeek

    override suspend fun search(question: String, website: String?, key: ApiKey): List<WebPage> {
        if (!allowance.isOn) throw AiException(AiProblem.SwitchedOff)
        if (!costs.take(MICRO_DOLLARS, allowance.limit)) {
            allowance.onBudgetReached()
            throw AiException(AiProblem.LimitReached)
        }
        val body = StringBuilder()
        val request = buildJsonObject {
            put("query", question)
            put("count", MOST_ASKED)
        }.toString()
        val headers = mapOf("Authorization" to "Bearer ${key.secret}", "content-type" to "application/json")
        // Nobody knows if a lost question was paid, so that one stays in the count.
        val answer = try {
            withTimeoutOrNull(LONGEST_WAIT_MILLIS) { http.post(ADDRESS, headers, request) { body.append(it).append('\n') } }
                ?: throw AiException(AiProblem.TooSlow)
        } catch (e: IOException) {
            throw AiException(AiProblem.NoConnection, cause = e)
        }
        if (answer.status != 200) {
            costs.correct(MICRO_DOLLARS, 0)
            throw problem(answer, key)
        }
        val results = try {
            json.decodeFromString<Results>(body.toString()).results
        } catch (_: IllegalArgumentException) {
            throw AiException(AiProblem.Unclear)
        }
        // DeepSeek charges only when it has found something.
        if (results.isEmpty()) costs.correct(MICRO_DOLLARS, 0) else allowance.onCosts()
        val own = website?.let(::hostOf)
        return results.filter { isCurrentPage(it.url) }
            .sortedByDescending { own != null && hostOf(it.url) == own } // The order stays for the others.
            .take(MOST)
            .map { WebPage(it.title.orEmpty(), it.url, (it.summary?.ifBlank { null } ?: it.snippet).orEmpty().take(LONGEST_TEXT)) }
    }

    private fun problem(answer: HttpAnswer, key: ApiKey): AiException {
        val problem = when (answer.status) {
            401 -> AiProblem.Refused
            402 -> AiProblem.Unpaid
            403 -> AiProblem.NotAllowed
            429 -> AiProblem.TooManyRequests
            in 500..599 -> AiProblem.ServiceDown
            else -> AiProblem.Unclear
        }
        val message = try {
            json.decodeFromString<Failure>(answer.body).error?.message
        } catch (_: IllegalArgumentException) {
            null
        }
        return AiException(problem, message?.replace(key.secret, key.toString())?.take(LONGEST_DETAIL))
    }

    @Serializable
    private data class Failure(val error: Error? = null)

    @Serializable
    private data class Error(val message: String? = null)

    @Serializable
    private data class Results(val results: List<Result>)

    @Serializable
    private data class Result(val title: String? = null, val url: String = "", val snippet: String? = null, val summary: String? = null)

    companion object {
        /** Format and price from DeepSeek's pages, December 2026. */
        const val ADDRESS = "https://api.deepseek.com/v1/tools/search"

        /** 0.75 dollars for 1,000 searches. */
        const val MICRO_DOLLARS = 750L

        /** Their number doesn't change the price, and Wikipedia can't be excluded in the question. */
        private const val MOST_ASKED = 10
        private const val MOST = 5
        private const val LONGEST_TEXT = 2000
        private const val LONGEST_WAIT_MILLIS = 20_000L
        private const val LONGEST_DETAIL = 300
        private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true }
    }
}
