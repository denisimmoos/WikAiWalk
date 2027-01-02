package app.wikaiwalk.core.settings

import app.wikaiwalk.core.ai.Ages
import app.wikaiwalk.core.ai.AiModel
import app.wikaiwalk.core.ai.AiModels
import app.wikaiwalk.core.ai.AiService
import app.wikaiwalk.core.ai.Audience
import app.wikaiwalk.core.ai.GroupSize
import app.wikaiwalk.core.location.Distances
import app.wikaiwalk.core.map.LanguageMap
import app.wikaiwalk.core.search.SearchMeter
import app.wikaiwalk.core.sights.CreditMeter
import app.wikaiwalk.core.usage.Budget
import app.wikaiwalk.core.usage.Currencies
import app.wikaiwalk.core.usage.Rates
import app.wikaiwalk.core.sights.CountryRenewal
import app.wikaiwalk.core.voice.AskWaits
import app.wikaiwalk.core.voice.VoiceGender
import app.wikaiwalk.core.voice.VoiceSound
import app.wikaiwalk.core.voice.genderOf
import app.wikaiwalk.core.voice.isGoogleVoice
import app.wikaiwalk.core.voice.speaks
import app.wikaiwalk.core.walk.AutoTour
import app.wikaiwalk.core.walk.SkyWatch
import app.wikaiwalk.core.walk.NearSights
import app.wikaiwalk.core.walk.Vibration
import app.wikaiwalk.core.weather.Degrees
import app.wikaiwalk.core.weather.MapWeather
import app.wikaiwalk.core.weather.WeatherMeter
import java.util.Locale
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** The values that apply right now: those of the chosen profile, and the global ones for the rest. */
data class Settings(
    val wikiAddress: String = DEFAULT_WIKI_ADDRESS,
    val language: String = "en",
    val speakingSpeed: Float = NORMAL_SPEED,
    /** The longest an AI story may take at normal speed. */
    val storySeconds: Int = USUAL_STORY_SECONDS,
    /** The names of the voices the user has chosen, by language. For the others, the phone chooses. */
    val voices: Map<String, String> = emptyMap(),
    val mapAddress: String = DEFAULT_MAP_ADDRESS,
    /** For the names on the map, or [LanguageMap.LOCAL]. Null means the pictures of [mapAddress]. */
    val mapLanguage: String? = LanguageMap.LOCAL,
    /** What happens when the AI can't tell a story: the plain article, or silence. */
    val readsPlainArticle: Boolean = true,
    /** How the AI behaves in general, in the user's words. Null means the usual instructions of the app. */
    val instructions: String? = null,
    /** One for every service. */
    val budgets: Map<AiService, Budget> = AiService.entries.associateWith { GlobalSettings().budget(it) },
    /** The services that the user has stopped. */
    val switchedOff: Set<AiService> = emptySet(),
    /** False when the AI may only be asked on Wi-Fi. */
    val usesMobileData: Boolean = true,
    val aiService: AiService = AiService.Claude,
    /** By service, only where the user doesn't want the usual one. */
    val aiModels: Map<AiService, String> = emptyMap(),
    /** Of the usual voice, when Google reads. Null means any. */
    val voiceGender: VoiceGender? = null,
    val voicePitch: Int = 0,
    val searchesInternet: Boolean = false,
    val searchAddress: String = DEFAULT_SEARCH_ADDRESS,
    /** The Wikipedias to search besides that of [language], by their codes. Null means the best one of the country. */
    val wikis: List<String>? = null,
    /** Two letters, for a point whose country the app doesn't know. */
    val country: String? = null,
    val audience: Audience = Audience(),
    /** In which costs are shown, and from which Google's converter starts. */
    val currency: String = Rates.DOLLAR,
    /** See [GlobalSettings.tourMinutes] and [GlobalSettings.tourAddsMinutes]. */
    val tourMinutes: Int = AutoTour.USUAL_MINUTES,
    val tourAddsMinutes: Int = AutoTour.LEAST_ADDED_MINUTES,
) {
    val sound: VoiceSound get() = VoiceSound(speakingSpeed, voicePitch)

    companion object {
        /** What every older version wrote down when the user had chosen nothing. */
        const val OLD_USUAL_AI_LIMIT = 10

        /** `{language}` is replaced by the language code. */
        const val DEFAULT_WIKI_ADDRESS = "https://{language}.wikipedia.org/w/api.php"

        /** `{z}` is the zoom, `{x}` and `{y}` the number of the tile. */
        const val DEFAULT_MAP_ADDRESS = "https://tile.openstreetmap.org/{z}/{x}/{y}.png"

        /** `{search}` is replaced by what is searched. */
        const val DEFAULT_SEARCH_ADDRESS = "https://www.google.com/search?q={search}"
        const val NORMAL_SPEED = 1f
        const val SLOWEST_SPEED = 0.5f
        const val FASTEST_SPEED = 2f
        const val SHORTEST_STORY_SECONDS = 30
        const val USUAL_STORY_SECONDS = 150
        const val LONGEST_STORY_SECONDS = 300
    }
}

/** For every profile, unless a profile has its own value. */
@Serializable
data class GlobalSettings(
    /** Null means the language of the phone. */
    val language: String? = null,
    val speakingSpeed: Float = Settings.NORMAL_SPEED,
    val storySeconds: Int = Settings.USUAL_STORY_SECONDS,
    /** By language, because a voice speaks only one. */
    val voices: Map<String, String> = emptyMap(),
    val wikiAddress: String = Settings.DEFAULT_WIKI_ADDRESS,
    val mapAddress: String = Settings.DEFAULT_MAP_ADDRESS,
    /** Null means that the names on the map are as on the signs. [PROFILE_LANGUAGE] follows the profile. */
    val mapLanguage: String? = null,
    /** The map is made of the pictures of OpenStreetMap, as up to version 0.48. Null means only with an own address. */
    val usesMapPictures: Boolean? = null,
    val readsPlainArticle: Boolean = true,
    /** Null means the usual ones, which may get better with a new version. */
    val instructions: String? = null,
    /** Only older versions change it, and what the user chose there still counts. Null means no limit. */
    val aiLimitDollars: Int? = Settings.OLD_USUAL_AI_LIMIT,
    val usesMobileData: Boolean = true,
    val aiService: AiService = AiService.Claude,
    /** Only those that the user has changed, so the usual ones may get better with a new version. */
    val aiModels: Map<AiService, String> = emptyMap(),
    val voiceGender: VoiceGender? = null,
    /** In half tones, see [VoiceSound]. */
    val voicePitch: Int = 0,
    /** Only those that the user has changed. */
    val budgets: Map<AiService, Budget> = emptyMap(),
    val switchedOff: Set<AiService> = emptySet(),
    /** In which costs are shown. The services themselves charge in dollars. */
    /** Null means [Currencies.usual]. Version 0.97 and older wrote down the dollar as `currency` when the user had chosen nothing, so the name in the file is new. */
    @SerialName("chosenCurrency")
    val currency: String? = null,
    /** They need a search around the user while walking. Everything else at Geoapify needs a tap. */
    val showsSmallSights: Boolean = false,
    /**
     * Lets [searchService] search for what is current, and only after "Listen". Version 0.24 wrote down `true` as
     * `searchesInternet` when the user had chosen nothing, so the name in the file is new.
     */
    @SerialName("usesTavily")
    val searchesInternet: Boolean = false,
    /** One of [AiService.FOR_SEARCHES]. */
    val searchService: AiService = AiService.Tavily,
    /** For the button on the card of a place that has no website. */
    val searchAddress: String = Settings.DEFAULT_SEARCH_ADDRESS,
    /** Null means automatic. See [Settings.wikis]. */
    val wikis: List<String>? = null,
    val country: String? = null,
    /** When a sight from Wikipedia is near. */
    val vibration: Vibration = Vibration.Short,
    /** How long the same sight then stays silent. One of [NearSights.AGAIN_AFTER_MINUTES]. */
    val vibratesAgainAfterMinutes: Int = NearSights.AGAIN_AFTER_MINUTES.first(),
    /** The map has the direction in which the user walks at the top, and otherwise north. */
    val turnsMap: Boolean = true,
    /** The longest automatic tour, see [AutoTour]. */
    val tourMinutes: Int = AutoTour.USUAL_MINUTES,
    /** What one tap on + adds to a tour that is nearly over. */
    val tourAddsMinutes: Int = AutoTour.LEAST_ADDED_MINUTES,
    /** With the step counter of the phone. Null as long as the user wasn't asked. */
    val countsSteps: Boolean? = null,
    /** Null means as on the phone. */
    val distances: Distances? = null,
    val ages: Ages = Ages.Adults,
    val groupSize: GroupSize = GroupSize.One,
    /** For the weather. Null means as on the phone. */
    val degrees: Degrees? = null,
    /** Both only count while OpenWeather isn't [switchedOff]. See [savesWeather] and [showsWeather]. */
    val weatherWithPhotos: Boolean = true,
    val weatherOnMap: Boolean = true,
    /** After how long the map asks for new weather. One of [MapWeather.MINUTES]. */
    val weatherMinutes: Int = MapWeather.USUAL_MINUTES,
    /** How far the map must move before it shows the weather there. One of [MapWeather.KILOMETERS]. */
    val weatherKilometers: Int = MapWeather.USUAL_KILOMETERS,
    /** How long before the guide of an automatic tour speaks of the sun, one of [SkyWatch.SUN_MINUTES], and of rain, one of [SkyWatch.RAIN_MINUTES]. */
    val sunMinutes: Int = SkyWatch.USUAL_SUN_MINUTES,
    val rainMinutes: Int = SkyWatch.USUAL_RAIN_MINUTES,
    val askWaits: AskWaits = AskWaits(),
    val countryRenewal: CountryRenewal = CountryRenewal(),
) {
    fun budget(service: AiService): Budget = budgets[service] ?: when (service) {
        AiService.Claude, AiService.ChatGpt, AiService.Gemini, AiService.DeepSeek -> when (aiLimitDollars) {
            null -> Budget.NONE
            Settings.OLD_USUAL_AI_LIMIT -> Budget.usual(currency ?: Rates.DOLLAR)
            else -> Budget.dollars(aiLimitDollars)
        }
        AiService.GoogleVoice -> Budget.dollars(0) // Only what is free.
        AiService.Geoapify -> Budget(CreditMeter.LIMIT)
        AiService.Tavily -> Budget(SearchMeter.LIMIT)
        AiService.OpenWeather -> Budget(WeatherMeter.LIMIT)
    }

    fun withService(service: AiService, isOn: Boolean): GlobalSettings {
        val changed = copy(switchedOff = if (isOn) switchedOff - service else switchedOff + service)
        // Whoever switches the weather on wants to see it.
        return if (service == AiService.OpenWeather && isOn && !weatherWithPhotos && !weatherOnMap) changed.copy(weatherWithPhotos = true, weatherOnMap = true) else changed
    }

    /** With a photo that is taken in the app. */
    val savesWeather: Boolean get() = weatherWithPhotos && AiService.OpenWeather !in switchedOff
    val showsWeather: Boolean get() = weatherOnMap && AiService.OpenWeather !in switchedOff

    /** Without either of them, OpenWeather is switched off. */
    fun withWeather(photos: Boolean = savesWeather, map: Boolean = showsWeather) =
        if (photos || map) copy(weatherWithPhotos = photos, weatherOnMap = map).withService(AiService.OpenWeather, isOn = true) else withService(AiService.OpenWeather, isOn = false)

    fun model(service: AiService): AiModel = AiModels.find(service, aiModels[service])

    /** The usual one is not written down. */
    fun withModel(service: AiService, id: String) =
        copy(aiModels = if (id == AiModels.usual(service).id) aiModels - service else aiModels + (service to id))

    /** The choice counts at once, so voices that don't fit are no longer chosen. */
    fun withGender(gender: VoiceGender?) =
        copy(voiceGender = gender, voices = voicesFor(gender))

    /** The voices that also count for a profile with its own [gender]. */
    fun voicesFor(gender: VoiceGender?) = if (gender == null) voices else voices.filterValues { genderOf(it) == gender }

    /** Whoever has typed an own address wants to see that map. A chosen language needs the other one. */
    val showsMapPictures: Boolean get() = mapLanguage == null && (usesMapPictures ?: (mapAddress != Settings.DEFAULT_MAP_ADDRESS))

    fun withMapPictures(isOn: Boolean) = copy(mapLanguage = null, usesMapPictures = isOn)

    fun address(source: DataSource) = when (source) {
        DataSource.Wiki -> wikiAddress
        DataSource.Map -> mapAddress
    }

    fun withAddress(source: DataSource, address: String) = when (source) {
        DataSource.Wiki -> copy(wikiAddress = address)
        DataSource.Map -> copy(mapAddress = address, mapLanguage = null, usesMapPictures = null)
    }

    companion object {
        /** For [mapLanguage]. */
        const val PROFILE_LANGUAGE = "profile"
    }
}

/** A guide in the user's own words. A value that is null comes from the global settings. */
@Serializable
data class Profile(
    /** Given when the profile is saved for the first time. Until then it is [NEW]. */
    val id: Long = NEW,
    val name: String = "",
    val words: String = "",
    val language: String? = null,
    val speakingSpeed: Float? = null,
    val storySeconds: Int? = null,
    /** For the language of this profile. */
    val voice: String? = null,
    val voiceGender: VoiceGender? = null,
    val voicePitch: Int? = null,
    val searchesInternet: Boolean? = null,
    val searchAddress: String? = null,
    val ages: Ages? = null,
    val groupSize: GroupSize? = null,
    val currency: String? = null,
    val tourMinutes: Int? = null,
    val tourAddsMinutes: Int? = null,
    /** Null for a profile that the user has made. */
    val origin: DefaultProfile? = null,
) {
    /** As it came with the app, or null for a profile of the user. */
    val original: Profile? get() = origin?.profile(id)

    val hasOwnValues: Boolean get() = this != withoutOwnValues()

    /** Name and words stay. They are what the profile is. */
    fun withoutOwnValues() =
        copy(
            language = null, speakingSpeed = null, storySeconds = null, voice = null, voiceGender = null, voicePitch = null,
            searchesInternet = null, searchAddress = null, ages = null, groupSize = null,
            currency = null, tourMinutes = null, tourAddsMinutes = null,
        )

    /** Null when the profile follows another setting for its language, which has changed since the voice was chosen. */
    fun voiceFor(language: String): String? = voice?.takeIf { speaks(it, language) }

    fun withGender(gender: VoiceGender?) =
        copy(voiceGender = gender, voice = voice?.takeIf { gender == null || genderOf(it) == gender })

    companion object {
        const val NEW = 0L
    }
}

/** Everything the user has set. The [DefaultProfile]s are always there, and one profile is chosen. */
@Serializable
data class UserSettings(
    val global: GlobalSettings = GlobalSettings(),
    val profiles: List<Profile> = DEFAULTS,
    val chosenId: Long = DEFAULTS.first().id,
    /** Never used again, so that a deleted profile can't be mistaken for a new one. */
    val nextId: Long = DEFAULTS.size + 1L,
) {
    val chosen: Profile get() = profiles.firstOrNull { it.id == chosenId } ?: profiles.first()

    /** [phoneCountry] has two letters and only helps to find the currency. */
    fun effective(phoneLanguage: String, phoneCountry: String = Locale.getDefault().country): Settings {
        val language = chosen.language ?: global.language ?: phoneLanguage
        return Settings(
            wikiAddress = global.wikiAddress,
            mapAddress = global.mapAddress,
            mapLanguage = when {
                global.showsMapPictures -> null
                global.mapLanguage == GlobalSettings.PROFILE_LANGUAGE -> language
                else -> global.mapLanguage ?: LanguageMap.LOCAL
            },
            readsPlainArticle = global.readsPlainArticle,
            instructions = global.instructions,
            budgets = AiService.entries.associateWith(global::budget),
            switchedOff = global.switchedOff,
            usesMobileData = global.usesMobileData,
            aiService = global.aiService,
            aiModels = global.aiModels,
            language = language,
            speakingSpeed = chosen.speakingSpeed ?: global.speakingSpeed,
            storySeconds = chosen.storySeconds ?: global.storySeconds,
            voices = global.voicesFor(chosen.voiceGender) + listOfNotNull(chosen.voiceFor(language)?.let { language to it }),
            voiceGender = chosen.voiceGender ?: global.voiceGender,
            voicePitch = chosen.voicePitch ?: global.voicePitch,
            searchesInternet = chosen.searchesInternet ?: global.searchesInternet,
            searchAddress = chosen.searchAddress ?: global.searchAddress,
            wikis = global.wikis,
            country = global.country,
            audience = Audience(chosen.ages ?: global.ages, chosen.groupSize ?: global.groupSize),
            currency = chosen.currency ?: global.currency ?: Currencies.usual(language, phoneCountry),
            tourMinutes = chosen.tourMinutes ?: global.tourMinutes,
            tourAddsMinutes = chosen.tourAddsMinutes ?: global.tourAddsMinutes,
        )
    }

    /** Every language a story may be told in, that of the global settings first. */
    fun languages(phoneLanguage: String): List<String> =
        (listOf(global.language ?: phoneLanguage) + profiles.mapNotNull { it.language }).distinct()

    fun choose(id: Long) = if (profiles.any { it.id == id }) copy(chosenId = id) else this

    /** Adds a new profile and chooses it, or replaces the one with the same id. */
    fun save(profile: Profile): UserSettings = if (profile.id == Profile.NEW) {
        copy(profiles = profiles + profile.copy(id = nextId), chosenId = nextId, nextId = nextId + 1)
    } else {
        copy(profiles = profiles.map { if (it.id == profile.id) profile else it })
    }

    /** Those that are missing come last, for example after an update from a version without them. */
    fun withDefaultProfiles(): UserSettings =
        DefaultProfile.entries.filter { default -> profiles.none { it.origin == default } }.fold(this) { user, default ->
            user.copy(profiles = user.profiles + default.profile(user.nextId), nextId = user.nextId + 1)
        }

    /** The profiles of the app stay. */
    fun delete(id: Long): UserSettings {
        val rest = profiles.filterNot { it.id == id && it.origin == null }
        return copy(profiles = rest, chosenId = if (rest.any { it.id == chosenId }) chosenId else rest.first().id)
    }

    /** Changes the value that is heard now: the profile's own one, or the global one if it has none. */
    fun withSpeed(speed: Float): UserSettings = if (chosen.speakingSpeed != null) {
        save(chosen.copy(speakingSpeed = speed))
    } else {
        copy(global = global.copy(speakingSpeed = speed))
    }

    /** After a key for Google: its voice reads now, also where a voice of the phone was chosen before. */
    fun withoutPhoneVoices() = copy(
        global = global.copy(voices = global.voices.filterValues(::isGoogleVoice)),
        profiles = profiles.map { it.copy(voice = it.voice?.takeIf(::isGoogleVoice)) },
    )

    /** Profiles stay as they are. */
    fun withDefaultGlobals() = copy(global = GlobalSettings())

    companion object {
        private val DEFAULTS = DefaultProfile.entries.mapIndexed { index, default -> default.profile(index + 1L) }
    }
}
