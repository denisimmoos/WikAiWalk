package app.wikaiwalk.ai

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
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
    private val onSaved: () -> Unit = {},
) : ViewModel() {
    private val mutableState = MutableStateFlow(KeysState())
    val state: StateFlow<KeysState> = mutableState

    /** What the user is typing. It is only in memory, never in the state that Android may save to disk. */
    val input = TextFieldState()

    private var test: Job? = null

    init {
        viewModelScope.launch { keeper.imports.collect { reload() } }
    }

    fun save(profile: Long?) {
        val key = ApiKey.of(input.text.toString())
        input.clearText()
        if (key == null) {
            stopTest()
            notice(profile, KeyNotice.NotAKey)
            return
        }
        restartTest {
            val isSaved = withContext(background) { keeper.save(service.name, profile, key) }
            if (isSaved) onSaved()
            reload()
            if (isSaved) test(profile, key) else notice(profile, KeyNotice.NotSaved)
        }
    }

    /** What [onInput] has seen last. */
    private var seen = ""

    /** For the guided start: what was pasted is tested at once, and what is typed waits for the button. */
    fun onInput() {
        val text = input.text.toString()
        if (text == seen) return
        if (text.length - seen.length >= PASTED) return tryOut()
        seen = text
        stopTest()
    }

    fun paste(text: String) {
        input.setTextAndPlaceCursorAtEnd(text)
        tryOut()
    }

    /**
     * For the guided start: tests what is in the field and then saves it. A key that is refused is not saved, except
     * for OpenWeather, and
     * one that can't be tested right now never takes the place of another.
     */
    fun tryOut() {
        seen = input.text.toString()
        val key = ApiKey.of(seen)
        stopTest()
        if (key == null) return notice(null, KeyNotice.NotAKey)
        restartTest {
            notice(null, KeyNotice.Testing)
            val failure = tester.test(key)
            val isSaved = withContext(background) {
                val problem = failure?.problem
                when {
                    // OpenWeather refuses every new key for up to two hours.
                    problem == null || (service == AiService.OpenWeather && problem == AiProblem.Refused) -> keeper.save(service.name, null, key)
                    problem == AiProblem.Refused || problem == AiProblem.NotAllowed -> true
                    else -> keeper.has(service.name, null) || keeper.save(service.name, null, key)
                }
            }
            if (isSaved && failure == null) onSaved()
            reload()
            notice(null, if (isSaved) KeyNotice.Tested(failure?.problem, failure?.detail) else KeyNotice.NotSaved)
        }
    }

    /** The key itself is saved or given up by now. */
    fun forgetInput() {
        input.clearText()
        seen = ""
    }

    fun test(profile: Long?) = restartTest {
        val key = withContext(background) { keeper.key(service.name, profile) }
        if (key == null) reload() else test(profile, key)
    }

    fun remove(profile: Long?) = restartTest {
        val isRemoved = withContext(background) { keeper.remove(service.name, profile) }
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
        val statuses = withContext(background) { keeper.statuses(service.name) }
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
        /** Nobody types that many characters at once. */
        private const val PASTED = 8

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
                    AiService.OpenWeather -> KeysViewModel(app.keys, app.openWeather, app.background, service)
                    else -> KeysViewModel(app.keys, KeyTest { app.modelOf(service) }, app.background, service)
                }
            }
        }
    }
}
