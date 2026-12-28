package app.wikaiwalk.core.usage

import app.wikaiwalk.core.ai.AiException
import app.wikaiwalk.core.ai.AiProblem
import app.wikaiwalk.core.ai.AiService
import app.wikaiwalk.core.ai.ApiKey
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update

/** What a service itself says about the user's account, for everything that uses it, not only this app. */
sealed interface Account {
    /** Money that is left, as the service writes it, such as `USD 4.20`. An account can have two currencies. */
    data class Credit(val amounts: List<String>) : Account

    /** Null as [limit] when the service names none. */
    data class Searches(val used: Long, val limit: Long?) : Account
}

/** Asks a service about the account of a key. That costs nothing. Throws an [AiException] when it doesn't work. */
fun interface AccountReader {
    suspend fun read(key: ApiKey): Account
}

sealed interface AccountState {
    data object Loading : AccountState
    data class Known(val account: Account) : AccountState
    data class Failed(val problem: AiProblem, val detail: String?) : AccountState
}

/**
 * The real numbers of the services that tell them with the user's own key. They are asked for each time and never
 * saved, so an old number can't look like a new one.
 */
class LiveAccounts(
    private val readers: Map<AiService, AccountReader>,
    private val isOn: (AiService) -> Boolean,
    private val keyOf: suspend (AiService) -> ApiKey?,
) {
    private val mutableStates = MutableStateFlow<Map<AiService, AccountState>>(emptyMap())
    val states: StateFlow<Map<AiService, AccountState>> = mutableStates

    fun knows(service: AiService): Boolean = service in readers

    /** A service that is switched off, or has no key, gets no request and shows nothing. */
    suspend fun refresh(service: AiService) {
        val reader = readers[service] ?: return
        val key = if (isOn(service)) keyOf(service) else null
        if (key == null) {
            mutableStates.update { it - service }
            return
        }
        show(service, AccountState.Loading)
        show(
            service,
            try {
                AccountState.Known(reader.read(key))
            } catch (e: AiException) {
                AccountState.Failed(e.problem, e.detail)
            },
        )
    }

    private fun show(service: AiService, state: AccountState) = mutableStates.update { it + (service to state) }
}
