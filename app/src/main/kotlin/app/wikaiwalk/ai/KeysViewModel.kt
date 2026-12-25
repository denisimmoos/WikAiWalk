package app.wikaiwalk.ai

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import app.wikaiwalk.WikAiWalkApplication
import app.wikaiwalk.core.ai.AiProblem
import app.wikaiwalk.core.ai.AiService
import app.wikaiwalk.core.ai.ApiKey
import app.wikaiwalk.core.ai.KeyKeeper
import app.wikaiwalk.core.ai.KeyStatus
import app.wikaiwalk.core.ai.KeyTest
import app.wikaiwalk.core.ai.KeyTester
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.coroutines.CoroutineContext

sealed interface KeyNotice {
    data object Testing : KeyNotice

    data object NotAKey : KeyNotice

    data object NotSaved : KeyNotice

    /** No problem means that the key works. */
    data class Tested(val problem: AiProblem?, val detail: String?) : KeyNotice
}

data class KeysState(
    /** By profile, null is the global key. */
    val statuses: Map<Long?, KeyStatus> = emptyMap(),
    val notices: Map<Long?, KeyNotice> = emptyMap(),
) {
    fun status(profile: Long?) = statuses[profile] ?: KeyStatus.None
}

class KeysViewModel(
    private val keeper: KeyKeeper,
    private val tester: KeyTester,
    private val background: CoroutineContext,
    val service: AiService,
    /** Another address of the own AI has another key. */
    private val keyId: () -> String = { service.name },
    private val onSaved: () -> Unit = {},
) : ViewModel() {
    private val mutableState = MutableStateFlow(KeysState())
    val state: StateFlow<KeysState> = mutableState

    /** What the user is typing. It is only in memory, never in the state that Android may save to disk. */
    val input = TextFieldState()

    private var test: Job? = null

    init {
        viewModelScope.launch { reload() }
    }

    /** After the address of the own AI has changed. */
    fun onServerChanged() = restartTest { reload() }

    fun save(profile: Long?) {
        val key = ApiKey.of(input.text.toString())
        input.clearText()
        if (key == null) {
            stopTest()
            notice(profile, KeyNotice.NotAKey)
            return
        }
        val id = keyId()
        restartTest {
            val isSaved = withContext(background) { keeper.save(id, profile, key) }
            if (isSaved) onSaved()
            reload()
            if (isSaved) test(profile, key) else notice(profile, KeyNotice.NotSaved)
        }
    }

    fun test(profile: Long?) = restartTest {
        val key = withContext(background) { keeper.key(keyId(), profile) }
        if (key == null) reload() else test(profile, key)
    }

    fun remove(profile: Long?) = restartTest {
        val isRemoved = withContext(background) { keeper.remove(keyId(), profile) }
        reload()
        if (!isRemoved) notice(profile, KeyNotice.NotSaved)
    }

    fun onProfileDeleted(profile: Long) = restartTest {
        withContext(background) { keeper.removeAll(profile) }
        reload()
    }

    private suspend fun test(profile: Long?, key: ApiKey) {
        notice(profile, KeyNotice.Testing)
        val failure = tester.test(key)
        notice(profile, KeyNotice.Tested(failure?.problem, failure?.detail))
    }

    private suspend fun reload() {
        val statuses = withContext(background) { keeper.statuses(keyId()) }
        mutableState.update { it.copy(statuses = statuses) }
    }

    /** One after the other, so that the answer always belongs to the key that is there now. */
    private fun restartTest(what: suspend () -> Unit) {
        stopTest()
        test = viewModelScope.launch { what() }
    }

    private fun stopTest() {
        test?.cancel()
        mutableState.update { it.copy(notices = emptyMap()) }
    }

    private fun notice(profile: Long?, notice: KeyNotice) = mutableState.update { it.copy(notices = mapOf(profile to notice)) }

    companion object {
        fun factory(service: AiService) = viewModelFactory {
            initializer {
                val app = this[APPLICATION_KEY] as WikAiWalkApplication
                when (service) {
                    AiService.GoogleVoice -> KeysViewModel(app.keys, app.googleVoice, app.background, service, onSaved = {
                        app.settings.change { withoutPhoneVoices() }
                        app.narrator.onVoiceChanged()
                    })
                    AiService.Tavily -> KeysViewModel(app.keys, app.tavily, app.background, service)
                    AiService.Geoapify -> KeysViewModel(app.keys, app.geoapify, app.background, service)
                    else -> KeysViewModel(app.keys, KeyTest { app.modelOf(service) }, app.background, service, { app.modelOf(service).keyId })
                }
            }
        }
    }
}
