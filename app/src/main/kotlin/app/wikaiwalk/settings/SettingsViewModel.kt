package app.wikaiwalk.settings

import androidx.annotation.StringRes
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import app.wikaiwalk.R
import app.wikaiwalk.WikAiWalkApplication
import app.wikaiwalk.core.HighPanel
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
    Start, Profiles, Profile, Places, Search, Settings,

    /** The topics of the global settings. They open in place, so each is the page [Settings] with one open card. */
    Usage, CurrencySettings, StorySettings, QuestionSettings, VoiceSettings, LanguageSettings, TourSettings, VibrationSettings, WeatherSettings, PlacesSettings, CountrySettings, Sources,

    /** Both belong to the topic [StorySettings]. */
    Instructions, Prompt,

    /** Opened from the global settings. */
    Backup, Areas, Legal,

    /** From the page [Areas], or from the list after a search. */
    NewArea,
}

/** A line of a topic that opens in place. */
enum class SettingsRow(val page: Page) {
    Service(Page.StorySettings), Model(Page.StorySettings), Key(Page.StorySettings), Ages(Page.StorySettings), GroupSize(Page.StorySettings), Length(Page.StorySettings), Network(Page.StorySettings), Fallback(Page.StorySettings),
    Voice(Page.VoiceSettings), Speed(Page.VoiceSettings), Pitch(Page.VoiceSettings), Google(Page.VoiceSettings),
    MapNames(Page.LanguageSettings), Wikis(Page.LanguageSettings), Translation(Page.LanguageSettings),
    Distances(Page.PlacesSettings), Position(Page.PlacesSettings), Sights(Page.PlacesSettings), WebSearch(Page.PlacesSettings), AiSearch(Page.PlacesSettings),
}

/** A short line on the start screen after something was done. */
data class Toast(@StringRes val text: Int, val name: String = "")

data class AddressState(
    val text: String,
    val isChecking: Boolean = false,
    /** Why the address was not saved. */
    val problem: AddressProblem? = null,
    val isSaved: Boolean = false,
)

/** The warning that the position is missing for now. */
const val NO_POSITION = "location"

/** Which page is open, and the profile that is being edited. Both survive turning the phone. */
class SettingsViewModel(private val settings: SettingsKeeper, private val addressCheck: AddressCheck) : ViewModel() {
    val user: StateFlow<UserSettings> = settings.user
    var page by mutableStateOf(Page.Start)
        private set

    /** The open line of the open topic. */
    var row by mutableStateOf<SettingsRow?>(null)
        private set

    var toast by mutableStateOf<Toast?>(null)

    /** The lower part of the start screen. Each start of the app begins with it open. */
    var isPanelFolded by mutableStateOf(false)

    /** The user has made the panel high, to read a place or its story. */
    var isReading by mutableStateOf(false)
    val highPanel = HighPanel()

    /** The same for the country, the emergency numbers, toilets and so on. */
    var isReadingAmenities by mutableStateOf(false)

    private var warnings = emptySet<String>()

    /** What the user has to know now is in the panel, so a new warning opens it. It can be folded again. */
    fun onWarnings(now: Set<String>) {
        val new = now - warnings
        if (new.isNotEmpty()) isPanelFolded = false
        // Indoors GPS comes and goes, and the story goes on without it.
        if (new.any { it != NO_POSITION }) isReading = false
        warnings = now
    }

    /** A message on the start screen leads right to a topic. Back then leads to the start screen. */
    private var isTopicFromStart = false

    /** A message on the start screen can lead right to the profile. */
    private var isProfileFromStart = false

    /** Not saved until the user says so. */
    var draft by mutableStateOf(Profile())

    fun open(target: Page) {
        // Back to where the user came from, also after a new area was saved.
        if (target == Page.Areas) isAreasFromStart = if (page == Page.NewArea) isAreaFromStart || isAreasFromStart else page == Page.Start
        isTopicFromStart = page == Page.Start
        if (target == Page.Sources) prepareSources()
        row = null
        page = target
    }

    private var isAreaFromStart = false
    private var isAreasFromStart = false

    fun openNewArea() {
        isAreaFromStart = page == Page.Start
        page = Page.NewArea
    }

    fun open(target: SettingsRow) {
        open(target.page)
        row = target
    }

    /** Opens a topic, or closes it. Only one is open at a time. */
    fun toggle(topic: Page) = open(if (page == topic) Page.Settings else topic)

    fun toggle(target: SettingsRow) {
        row = target.takeIf { it != row }
    }

    fun chooseGuide(profile: Profile) = settings.change { choose(profile.id) }

    /** The user goes on with the new guide right away. */
    fun choose(profile: Profile) {
        chooseGuide(profile)
        toast = Toast(R.string.toast_guide, profile.name)
        page = Page.Start
    }

    fun create() = edit(Profile())

    fun edit(profile: Profile) {
        isProfileFromStart = page == Page.Start
        draft = profile
        page = Page.Profile
    }

    /** Whoever changes a profile wants to hear it, so it is the chosen one from then on. */
    fun save() {
        val saved = draft.copy(name = draft.name.trim(), words = draft.words.trim())
        settings.change { save(saved).choose(saved.id) }
        if (isProfileFromStart) toast = Toast(R.string.toast_saved, saved.name)
        page = if (isProfileFromStart) Page.Start else Page.Profiles
    }

    /** From wherever the user is, back to the map or to the page before. */
    fun close() {
        // Also without saving. A new one that isn't saved doesn't exist, and changes nothing.
        if (page == Page.Profile) settings.change { choose(draft.id) }
        page = when (page) {
            Page.Profile -> if (isProfileFromStart) Page.Start else Page.Profiles
            Page.Instructions, Page.Prompt -> Page.StorySettings
            Page.Backup, Page.Legal -> Page.Settings
            Page.Areas -> if (isAreasFromStart) Page.Start else Page.Settings
            Page.NewArea -> if (isAreaFromStart) Page.Start else Page.Areas
            else -> Page.Start
        }
    }

    /** After an import: the first look at the app as it is now. */
    fun onImported(news: Toast) {
        toast = news
        page = Page.Start
    }

    /** After the guided start, wherever it was started. */
    fun showMap() {
        page = Page.Start
    }

    /** The user chooses one of them, or none. */
    fun onProfilesImported() {
        page = Page.Profiles
    }

    fun delete(profile: Profile = draft) {
        settings.change { delete(profile.id) }
        page = Page.Profiles
    }

    fun changeGlobal(global: GlobalSettings) = settings.change { copy(global = global) }

    /** Without a [voice], the phone chooses again. */
    fun changeGlobalVoice(language: String, voice: String?) = settings.change {
        copy(global = global.copy(voices = if (voice == null) global.voices - language else global.voices + (language to voice)))
    }

    fun resetGlobal() {
        settings.change { withDefaultGlobals() }
        prepareSources()
    }

    fun phoneLanguage() = settings.phoneLanguage()

    fun onPhoneChanged() = settings.refresh()

    /** Like [close], but it closes an open topic first. */
    fun back() {
        val isTopic = page !in setOf(Page.Start, Page.Profiles, Page.Profile, Page.Places, Page.Search, Page.Settings, Page.Instructions, Page.Prompt, Page.Backup, Page.Areas, Page.NewArea, Page.Legal)
        if (isTopic && !isTopicFromStart) open(Page.Settings) else close()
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
        page = Page.StorySettings
    }

    fun openPrompt() {
        page = Page.Prompt
    }

    /** What the AI would get for the chosen profile, with the text as it is now. */
    fun preview(): Prompt = prompt(instructions.trim().ifEmpty { null })

    /** What the AI gets for the chosen profile. */
    fun prompt(own: String? = settings.user.value.global.instructions): Prompt = settings.effective.value.let {
        StoryPrompt.example(settings.user.value.chosen, it.language, it.storySeconds, own, it.audience)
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
