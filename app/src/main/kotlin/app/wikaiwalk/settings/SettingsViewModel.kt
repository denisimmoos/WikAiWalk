package app.wikaiwalk.settings

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import app.wikaiwalk.WikAiWalkApplication
import app.wikaiwalk.core.ai.Prompt
import app.wikaiwalk.core.ai.StoryPrompt
import app.wikaiwalk.core.settings.AddressCheck
import app.wikaiwalk.core.settings.AddressProblem
import app.wikaiwalk.core.settings.DataSource
import app.wikaiwalk.core.settings.GlobalSettings
import app.wikaiwalk.core.settings.Profile
import app.wikaiwalk.core.settings.SettingsKeeper
import app.wikaiwalk.core.settings.UserSettings
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

enum class Page {
    Start, Profiles, Profile, Settings,

    /** The topics of the global settings. */
    AiSettings, VoiceSettings, StorySettings, PlacesSettings, SearchSettings, Sources, Usage,

    /** Belongs to the topic AI. */
    Instructions,
}

data class AddressState(
    val text: String,
    val isChecking: Boolean = false,
    /** Why the address was not saved. */
    val problem: AddressProblem? = null,
    val isSaved: Boolean = false,
)

/** Which page is open, and the profile that is being edited. Both survive turning the phone. */
class SettingsViewModel(private val settings: SettingsKeeper, private val addressCheck: AddressCheck) : ViewModel() {
    val user: StateFlow<UserSettings> = settings.user
    var page by mutableStateOf(Page.Start)
        private set

    /** A message on the start screen leads right to a topic. "Done" then leads back to the start screen. */
    private var isTopicFromStart = false

    /** Not saved until the user says so. */
    var draft by mutableStateOf(Profile())

    fun open(target: Page) {
        isTopicFromStart = page == Page.Start
        if (target == Page.Sources) prepareSources()
        page = target
    }

    fun choose(id: Long) = settings.change { choose(id) }

    fun create() = edit(Profile())

    fun edit(profile: Profile) {
        draft = profile
        page = Page.Profile
    }

    fun save() {
        settings.change { save(draft.copy(name = draft.name.trim(), words = draft.words.trim())) }
        page = Page.Profiles
    }

    fun delete() {
        settings.change { delete(draft.id) }
        page = Page.Profiles
    }

    fun changeGlobal(global: GlobalSettings) = settings.change { copy(global = global) }

    /** Without a [voice], the phone chooses again. */
    fun changeGlobalVoice(language: String, voice: String?) = settings.change {
        copy(global = global.copy(voices = if (voice == null) global.voices - language else global.voices + (language to voice)))
    }

    fun resetGlobal() = settings.change { withDefaultGlobals() }

    fun phoneLanguage() = settings.phoneLanguage()

    fun onPhoneChanged() = settings.refresh()

    fun back() {
        page = when (page) {
            Page.Profile -> Page.Profiles
            Page.Instructions -> Page.AiSettings
            Page.Start, Page.Profiles, Page.Settings -> Page.Start
            else -> if (isTopicFromStart) Page.Start else Page.Settings
        }
    }

    /** Not saved until the user says so. */
    var instructions by mutableStateOf("")

    fun editInstructions() {
        instructions = settings.user.value.global.instructions ?: StoryPrompt.GLOBAL
        page = Page.Instructions
    }

    fun saveInstructions() {
        val own = instructions.trim().takeIf { it.isNotEmpty() && it != StoryPrompt.GLOBAL }
        settings.change { copy(global = global.copy(instructions = own)) }
        page = Page.AiSettings
    }

    /** What the AI would get for the chosen profile, with the text as it is now. */
    fun preview(): Prompt = settings.effective.value.let {
        StoryPrompt.example(settings.user.value.chosen, it.language, it.storySeconds, instructions.trim().ifEmpty { null })
    }

    /** What stands in the fields. It differs from the saved addresses until they are checked. */
    var addresses by mutableStateOf(emptyMap<DataSource, AddressState>())
        private set
    private val checks = mutableMapOf<DataSource, Job>()

    private fun prepareSources() {
        checks.values.forEach { it.cancel() }
        addresses = DataSource.entries.associateWith { AddressState(settings.user.value.global.address(it)) }
    }

    fun typeAddress(source: DataSource, text: String) {
        checks[source]?.cancel()
        addresses += source to AddressState(text)
    }

    fun saveAddress(source: DataSource) {
        val address = addresses.getValue(source).text.trim()
        checks[source]?.cancel()
        addresses += source to AddressState(address, isChecking = true)
        checks[source] = viewModelScope.launch {
            val problem = addressCheck.check(source, address, settings.effective.value.language)
            if (problem == null) settings.change { copy(global = global.withAddress(source, address)) }
            addresses += source to AddressState(address, problem = problem, isSaved = problem == null)
        }
    }

    /** Needs no check, so it also helps without internet. */
    fun resetAddress(source: DataSource) {
        typeAddress(source, source.usualAddress)
        settings.change { copy(global = global.withAddress(source, source.usualAddress)) }
    }

    companion object {
        val Factory = viewModelFactory {
            initializer {
                val app = this[APPLICATION_KEY] as WikAiWalkApplication
                SettingsViewModel(app.settings, app.addressCheck)
            }
        }
    }
}
