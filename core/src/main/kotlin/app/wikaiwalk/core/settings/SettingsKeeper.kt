package app.wikaiwalk.core.settings

import app.wikaiwalk.core.storage.TextStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.json.Json

/** Reads the user's settings and profiles once and saves every change at once. */
class SettingsKeeper(private val store: TextStore, val phoneLanguage: () -> String) {
    private val mutableUser = MutableStateFlow(read())
    val user: StateFlow<UserSettings> = mutableUser

    private val mutableEffective = MutableStateFlow(user.value.effective(phoneLanguage()))
    val effective: StateFlow<Settings> = mutableEffective

    fun change(how: UserSettings.() -> UserSettings) {
        val changed = mutableUser.value.how()
        if (changed == mutableUser.value) return
        store.write(FILE, json.encodeToString(changed))
        mutableUser.value = changed
        refresh()
    }

    /** Call it when the phone's language may have changed. */
    fun refresh() {
        mutableEffective.value = user.value.effective(phoneLanguage())
    }

    private fun read(): UserSettings {
        val text = store.read(FILE) ?: return UserSettings()
        return try {
            json.decodeFromString<UserSettings>(text).also { require(it.profiles.isNotEmpty()) }.withDefaultProfiles()
        } catch (_: IllegalArgumentException) {
            // The user wrote these profiles, so the broken file is kept for a rescue by hand.
            store.write(BROKEN_FILE, text)
            UserSettings()
        }
    }

    companion object {
        const val FILE = "settings.json"
        const val BROKEN_FILE = "settings-broken.json"

        // Defaults are written too. A later version may then change them without changing what the user has.
        private val json = Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
        }
    }
}
