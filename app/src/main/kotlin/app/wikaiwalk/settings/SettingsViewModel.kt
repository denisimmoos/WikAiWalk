package app.wikaiwalk.settings

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import app.wikaiwalk.WikAiWalkApplication
import app.wikaiwalk.core.settings.GlobalSettings
import app.wikaiwalk.core.settings.Profile
import app.wikaiwalk.core.settings.SettingsKeeper
import app.wikaiwalk.core.settings.UserSettings
import kotlinx.coroutines.flow.StateFlow

enum class Page { Start, Profiles, Profile, Settings, Map }

/** Which page is open, and the profile that is being edited. Both survive turning the phone. */
class SettingsViewModel(private val settings: SettingsKeeper) : ViewModel() {
    val user: StateFlow<UserSettings> = settings.user
    var page by mutableStateOf(Page.Start)

    /** Not saved until the user says so. */
    var draft by mutableStateOf(Profile())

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
        page = if (page == Page.Profile) Page.Profiles else Page.Start
    }

    companion object {
        val Factory = viewModelFactory {
            initializer { SettingsViewModel((this[APPLICATION_KEY] as WikAiWalkApplication).settings) }
        }
    }
}
