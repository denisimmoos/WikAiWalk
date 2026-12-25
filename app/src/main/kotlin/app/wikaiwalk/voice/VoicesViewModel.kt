package app.wikaiwalk.voice

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import app.wikaiwalk.WikAiWalkApplication
import app.wikaiwalk.core.settings.SettingsKeeper
import app.wikaiwalk.core.voice.AllVoices
import app.wikaiwalk.core.voice.StoryTeller
import app.wikaiwalk.core.voice.VoiceOption
import app.wikaiwalk.core.voice.bestFirst
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.Locale

enum class SampleState { Preparing, Playing, Failed }

/** [voice] is null for the voice of somebody who has not chosen one. */
data class Sample(val language: String, val voice: String?, val state: SampleState)

data class VoicesState(
    /** By language. A missing one has not been asked for yet. */
    val options: Map<String, List<VoiceOption>> = emptyMap(),
    /** The voice of somebody who has not chosen one. Null when the phone chooses. */
    val usual: Map<String, String?> = emptyMap(),
    val sample: Sample? = null,
)

class VoicesViewModel(
    private val voice: AllVoices,
    private val samples: VoiceSamples,
    private val teller: StoryTeller,
    private val settings: SettingsKeeper,
) : ViewModel() {
    private val mutableState = MutableStateFlow(VoicesState())
    val state: StateFlow<VoicesState> = mutableState

    private var playing: Job? = null

    fun load(language: String) {
        if (language !in state.value.options) viewModelScope.launch { ask(language) }
    }

    /** The user may have installed a voice in the meantime, or added a key. */
    fun onPhoneChanged() {
        for (language in state.value.options.keys) viewModelScope.launch { ask(language) }
    }

    private suspend fun ask(language: String) {
        val options = bestFirst(voice.options(language), Locale.getDefault().country)
        val usual = voice.usual(language)
        mutableState.update { it.copy(options = it.options + (language to options), usual = it.usual + (language to usual)) }
    }

    fun listen(language: String, voice: String?) {
        silence()
        teller.pause()
        fun show(state: SampleState?) = mutableState.update { old -> old.copy(sample = state?.let { Sample(language, voice, it) }) }
        playing = viewModelScope.launch {
            show(SampleState.Preparing)
            val isHeard = samples.play(language, voice ?: this@VoicesViewModel.voice.usual(language), settings.effective.value.speakingSpeed) { show(SampleState.Playing) }
            show(if (isHeard) null else SampleState.Failed)
        }
    }

    fun silence() {
        playing?.cancel()
        mutableState.update { it.copy(sample = null) }
    }

    companion object {
        val Factory = viewModelFactory {
            initializer {
                val app = this[APPLICATION_KEY] as WikAiWalkApplication
                VoicesViewModel(app.voice, app.voiceSamples, app.storyTeller, app.settings)
            }
        }
    }
}
