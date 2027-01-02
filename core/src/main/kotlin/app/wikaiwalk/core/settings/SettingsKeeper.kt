package app.wikaiwalk.core.settings

import app.wikaiwalk.core.ai.AiService
import app.wikaiwalk.core.storage.TextStore
import app.wikaiwalk.core.usage.Rates
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.decodeFromJsonElement

/** Reads the user's settings and profiles once and saves every change at once. */
class SettingsKeeper(private val store: TextStore, val phoneLanguage: () -> String) {
    private val mutableUser = MutableStateFlow(read())
    val user: StateFlow<UserSettings> = mutableUser

    private val mutableEffective = MutableStateFlow(user.value.effective(phoneLanguage()))
    val effective: StateFlow<Settings> = mutableEffective

    /** An import changes it in the background, while the user may do something else. */
    @Synchronized
    fun change(how: UserSettings.() -> UserSettings) {
        val changed = mutableUser.value.how()
        if (changed == mutableUser.value) return
        store.writeSoon(FILE) { json.encodeToString(changed) }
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
            json.decodeFromJsonElement<UserSettings>(withoutOldServices(json.parseToJsonElement(text)))
                .also { require(it.profiles.isNotEmpty()) }
                .withDefaultProfiles()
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

        /**
         * Version 0.37 and older also had the user's own AI. The name of a service that is gone would make the
         * whole file unreadable, with all profiles in it.
         */
        internal fun withoutOldServices(whole: JsonElement): JsonElement {
            val global = (whole as? JsonObject)?.get("global") as? JsonObject ?: return whole
            fun isKnown(name: JsonElement) = name !is JsonPrimitive || AiService.isKnown(name.content)
            val cleaned = global.mapNotNull { (field, value) ->
                when (field) {
                    "aiService", "searchService" -> value.takeIf(::isKnown)
                    "switchedOff" -> (value as? JsonArray)?.let { JsonArray(it.filter(::isKnown)) } ?: value
                    "budgets", "aiModels" -> (value as? JsonObject)?.let { JsonObject(it.filterKeys(AiService::isKnown)) } ?: value
                    else -> value
                }?.let { field to it }
            }
            // Nobody knows whether the dollar was chosen, so it becomes the automatic one.
            val currency = global["currency"]?.takeIf { "chosenCurrency" !in global && it != JsonPrimitive(Rates.DOLLAR) }?.let { mapOf("chosenCurrency" to it) }.orEmpty()
            return JsonObject(whole + ("global" to JsonObject(cleaned.toMap() + currency)))
        }
    }
}
