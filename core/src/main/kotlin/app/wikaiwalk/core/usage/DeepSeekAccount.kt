package app.wikaiwalk.core.usage

import app.wikaiwalk.core.ai.AiException
import app.wikaiwalk.core.ai.AiProblem
import app.wikaiwalk.core.ai.ApiKey
import app.wikaiwalk.core.storage.tolerantJson
import app.wikaiwalk.core.wiki.HttpClient
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.io.IOException

/** The credit that is left at DeepSeek. It doesn't tell what was spent. Format from its pages, December 2026. */
class DeepSeekAccount(private val http: HttpClient) : AccountReader {
    override suspend fun read(key: ApiKey): Account {
        val answer = try {
            withTimeoutOrNull(LONGEST_WAIT_MILLIS) { http.get(ADDRESS, mapOf("Authorization" to "Bearer ${key.secret}")) }
                ?: throw AiException(AiProblem.TooSlow)
        } catch (e: IOException) {
            throw AiException(AiProblem.NoConnection, cause = e)
        }
        if (answer.status != 200) throw AiException(AiProblem.of(answer.status))
        val balances = try {
            tolerantJson.decodeFromString<Balances>(answer.body).balances
        } catch (e: IllegalArgumentException) {
            throw AiException(AiProblem.Unclear, cause = e)
        }
        if (balances.isEmpty()) throw AiException(AiProblem.Unclear)
        return Account.Credit(balances.map { "${it.currency} ${it.total}" })
    }

    @Serializable
    private data class Balances(@SerialName("balance_infos") val balances: List<Balance>)

    @Serializable
    private data class Balance(val currency: String, @SerialName("total_balance") val total: String)

    companion object {
        const val ADDRESS = "https://api.deepseek.com/user/balance"
        private const val LONGEST_WAIT_MILLIS = 20_000L
    }
}
