package app.wikaiwalk.core.usage

import app.wikaiwalk.core.ai.AiException
import app.wikaiwalk.core.ai.AiProblem
import app.wikaiwalk.core.ai.ApiKey
import app.wikaiwalk.core.ai.askService
import app.wikaiwalk.core.storage.tolerantJson
import app.wikaiwalk.core.wiki.HttpClient
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** The credit that is left at DeepSeek. It doesn't tell what was spent. Format from its pages, December 2026. */
class DeepSeekAccount(private val http: HttpClient) : AccountReader {
    override suspend fun read(key: ApiKey): Account {
        val answer = askService { http.get(ADDRESS, mapOf("Authorization" to "Bearer ${key.secret}")) }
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
    }
}
