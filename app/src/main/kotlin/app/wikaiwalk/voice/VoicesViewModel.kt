package app.wikaiwalk.voice

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import app.wikaiwalk.WikAiWalkApplication
import app.wikaiwalk.core.voice.AllVoices
import app.wikaiwalk.core.voice.StoryTeller
import app.wikaiwalk.core.voice.VoiceGender
import app.wikaiwalk.core.voice.VoiceOption
import app.wikaiwalk.core.voice.VoiceSound
import app.wikaiwalk.core.voice.bestFirst
import app.wikaiwalk.core.voice.usual
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.Locale

enum class SampleState { Preparing, Playing, Failed }

/** [line] says where on the page it was started. */
data class Sample(val language: String, val line: String?, val state: SampleState)

data class VoicesState(
    /** By language. A missing one has not been asked for yet. */
    val options: Map<String, List<VoiceOption>> = emptyMap(),
    val sample: Sample? = null,
)

class VoicesViewModel(
    private val voice: AllVoices,
    private val samples: VoiceSamples,
    private val teller: StoryTeller,
) : ViewModel() {
    private val mutableState = MutableStateFlow(VoicesState())
    val state: StateFlow<VoicesState> = mutableState

    private var playing: Job? = null

    fun load(language: String) {
        if (language !in state.value.options) viewModelScope.launch { ask(language) }
    }

    /** The voice for somebody who has not chosen one. Null when the phone chooses, or before its voices are known. */
    fun usual(language: String, gender: VoiceGender?): String? = state.value.options[language]?.usual(gender)

    /** The user may have installed a voice in the meantime, or added a key. */
    fun onPhoneChanged() {
        for (language in state.value.options.keys) viewModelScope.launch { ask(language) }
    }

    private suspend fun ask(language: String) {
        val options = bestFirst(voice.options(language), Locale.getDefault().country)
        mutableState.update { it.copy(options = it.options + (language to options)) }
    }

    /**
     * Says a word of a [country], for example "Merhaba". Google reads it when there is a key, otherwise the phone does,
     * and also when Google fails.
     */
    fun say(text: String, language: String, country: String, gender: VoiceGender?) {
        silence()
        teller.pause()
        fun show(state: SampleState?) = mutableState.update { old -> old.copy(sample = state?.let { Sample(language, text, it) }) }
        playing = viewModelScope.launch {
            show(SampleState.Preparing)
            val google = voice.usual(language, gender, country)
            suspend fun isHeard(voice: String?) = samples.play(language, voice, VoiceSound(), text) { show(SampleState.Playing) }
            show(if (google != null && isHeard(google) || isHeard(null)) null else SampleState.Failed)
        }
    }

    /** Without a [voice], the phone chooses. */
    fun listen(language: String, line: String?, voice: String?, sound: VoiceSound) {
        silence()
        teller.pause()
        fun show(state: SampleState?) = mutableState.update { old -> old.copy(sample = state?.let { Sample(language, line, it) }) }
        playing = viewModelScope.launch {
            show(SampleState.Preparing)
            val isHeard = samples.play(language, voice, sound) { show(SampleState.Playing) }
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
                VoicesViewModel(app.voice, app.voiceSamples, app.storyTeller)
            }
        }
    }
}
