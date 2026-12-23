package app.wikaiwalk.core.settings

import kotlinx.serialization.Serializable

/** The values that apply right now: those of the chosen profile, and the global ones for the rest. */
data class Settings(
    val wikiAddress: String = DEFAULT_WIKI_ADDRESS,
    val language: String = "en",
    val speakingSpeed: Float = NORMAL_SPEED,
) {
    companion object {
        /** `{language}` is replaced by the language code. */
        const val DEFAULT_WIKI_ADDRESS = "https://{language}.wikipedia.org/w/api.php"
        const val NORMAL_SPEED = 1f
    }
}

/** For every profile, unless a profile has its own value. */
@Serializable
data class GlobalSettings(
    /** Null means the language of the phone. */
    val language: String? = null,
    val speakingSpeed: Float = Settings.NORMAL_SPEED,
    val wikiAddress: String = Settings.DEFAULT_WIKI_ADDRESS,
)

/** A guide in the user's own words. A value that is null comes from the global settings. */
@Serializable
data class Profile(
    /** Given when the profile is saved for the first time. Until then it is [NEW]. */
    val id: Long = NEW,
    val name: String = "",
    val words: String = "",
    val language: String? = null,
    val speakingSpeed: Float? = null,
) {
    val hasOwnValues: Boolean get() = language != null || speakingSpeed != null

    /** Name and words stay. They are what the profile is. */
    fun withoutOwnValues() = copy(language = null, speakingSpeed = null)

    companion object {
        const val NEW = 0L
    }
}

/** Everything the user has set. There is always at least one profile, and one of them is chosen. */
@Serializable
data class UserSettings(
    val global: GlobalSettings = GlobalSettings(),
    val profiles: List<Profile> = EXAMPLES,
    val chosenId: Long = EXAMPLES.first().id,
    /** Never used again, so that a deleted profile can't be mistaken for a new one. */
    val nextId: Long = EXAMPLES.size + 1L,
) {
    val chosen: Profile get() = profiles.firstOrNull { it.id == chosenId } ?: profiles.first()
    val canDelete: Boolean get() = profiles.size > 1

    fun effective(phoneLanguage: String) = Settings(
        wikiAddress = global.wikiAddress,
        language = chosen.language ?: global.language ?: phoneLanguage,
        speakingSpeed = chosen.speakingSpeed ?: global.speakingSpeed,
    )

    fun choose(id: Long) = if (profiles.any { it.id == id }) copy(chosenId = id) else this

    /** Adds a new profile and chooses it, or replaces the one with the same id. */
    fun save(profile: Profile): UserSettings = if (profile.id == Profile.NEW) {
        copy(profiles = profiles + profile.copy(id = nextId), chosenId = nextId, nextId = nextId + 1)
    } else {
        copy(profiles = profiles.map { if (it.id == profile.id) profile else it })
    }

    /** The last profile stays. */
    fun delete(id: Long): UserSettings {
        if (!canDelete) return this
        val rest = profiles.filterNot { it.id == id }
        return copy(profiles = rest, chosenId = if (chosenId == id) rest.first().id else chosenId)
    }

    /** Changes the value that is heard now: the profile's own one, or the global one if it has none. */
    fun withSpeed(speed: Float): UserSettings = if (chosen.speakingSpeed != null) {
        save(chosen.copy(speakingSpeed = speed))
    } else {
        copy(global = global.copy(speakingSpeed = speed))
    }

    /** Profiles stay as they are. */
    fun withDefaultGlobals() = copy(global = GlobalSettings())

    companion object {
        /** The three examples of the mockup. */
        val EXAMPLES = listOf(
            Profile(1, "Surfer dude", "Laid back. Tell me about the city, the waves and the best surfing spots."),
            Profile(2, "History fan", "I love history. Tell me what happened at the place where I am standing."),
            Profile(3, "Mit Kindern", "Kurze, lustige Geschichten für zwei Kinder, mit einer kleinen Aufgabe.", language = "de"),
        )
    }
}
