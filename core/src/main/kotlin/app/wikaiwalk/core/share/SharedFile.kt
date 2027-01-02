package app.wikaiwalk.core.share

import app.wikaiwalk.core.SPACES
import app.wikaiwalk.core.ai.AiService
import app.wikaiwalk.core.area.AreaPlan
import app.wikaiwalk.core.places.OwnName
import app.wikaiwalk.core.places.YourPlace
import app.wikaiwalk.core.search.searchAddressOf
import app.wikaiwalk.core.settings.Profile
import app.wikaiwalk.core.settings.Settings
import app.wikaiwalk.core.settings.SettingsKeeper
import app.wikaiwalk.core.settings.UserSettings
import app.wikaiwalk.core.usage.Currencies
import app.wikaiwalk.core.voice.VoiceSound
import app.wikaiwalk.core.walk.AutoTour
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import app.wikaiwalk.core.walk.Tour
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.encodeToJsonElement

/** A key as it is typed. [profile] is null for a global one. It is only ever written into a locked file. */
@Serializable
data class SharedKey(val service: String, val profile: Long?, val secret: String) {
    /** No key may end up in a log. */
    override fun toString() = "SharedKey($service, $profile)"
}

/** What a file holds, read completely and checked. */
sealed interface Shared {
    /** Only settings. Up to version 0.48, a file with a password also had keys. They are not read. */
    @Serializable
    data class Profiles(val profiles: List<Profile>) : Shared {
        /** What the user has picked. */
        fun only(ids: Set<Long>) = Profiles(profiles.filter { it.id in ids })
    }

    @Serializable
    data class Everything(val settings: UserSettings, val keys: List<SharedKey>, val places: List<YourPlace>, val madeAtMillis: Long, val photos: List<SavedPhoto> = emptyList(), val names: List<OwnName> = emptyList(), val areas: List<AreaPlan> = emptyList(), val tours: List<Tour> = emptyList()) : Shared
}

sealed interface FileResult {
    data class Read(val content: Shared) : FileResult

    data object NeedsPassword : FileResult

    /** Or a locked part was changed, which looks the same. */
    data object WrongPassword : FileResult

    /** Not from WikAiWalk, or cut off. */
    data object Damaged : FileResult

    /** A newer version of the app has written it. */
    data object TooNew : FileResult
}

/** Android 12 has no `readNBytes`. */
fun InputStream.readUpTo(bytes: Int): ByteArray {
    val out = ByteArrayOutputStream()
    val part = ByteArray(bytes.coerceIn(1, 16_384))
    while (out.size() < bytes) {
        val count = read(part, 0, minOf(part.size, bytes - out.size()))
        if (count < 0) break
        out.write(part, 0, count)
    }
    return out.toByteArray()
}

/**
 * The files `<profile name>.json.wikaiw` and the backups. The outside is always readable and says what it is.
 * Profiles are readable. A backup is compressed and then locked. The other way round, it would not get smaller.
 */
object SharedFile {
    const val ENDING = ".json.wikaiw"

    /** Far more than any real file. */
    const val MOST_CHARACTERS = 20_000_000
    private const val APP = "WikAiWalk"
    private const val VERSION = 1
    private const val PROFILES = "profiles"
    private const val ALL = "WikAiWalk profiles"
    private const val BACKUP = "backup"

    private val LANGUAGE = Regex("[A-Za-z]{2,8}(-[A-Za-z0-9]{1,8})*")

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    @Serializable
    private data class Outside(val app: String, val version: Int, val kind: String, val open: JsonElement? = null, val locked: Locked? = null) {
        val label get() = "$app $version $kind"
    }

    fun write(profiles: List<Profile>): String =
        json.encodeToString(Outside(APP, VERSION, PROFILES, open = json.encodeToJsonElement(Shared.Profiles(profiles))))

    fun write(content: Shared.Everything, password: String): String {
        val outside = Outside(APP, VERSION, BACKUP)
        return json.encodeToString(outside.copy(locked = PasswordCipher.lock(json.encodeToString(content).zipped(), password, outside.label)))
    }

    fun read(text: String, password: String? = null): FileResult {
        val outside = try {
            json.decodeFromString<Outside>(text.removePrefix("\uFEFF"))
        } catch (_: IllegalArgumentException) {
            return FileResult.Damaged
        }
        return when {
            outside.app != APP -> FileResult.Damaged
            outside.version > VERSION -> FileResult.TooNew
            outside.locked == null -> content(outside.kind) { outside.open }
            password == null -> FileResult.NeedsPassword
            else -> {
                val inside = PasswordCipher.open(outside.locked, password, outside.label) ?: return FileResult.WrongPassword
                content(outside.kind) { inside.unzipped()?.let(json::parseToJsonElement) }
            }
        }
    }

    private fun content(kind: String, inside: () -> JsonElement?): FileResult = try {
        val element = inside()
        when {
            element == null -> FileResult.Damaged
            kind == PROFILES -> FileResult.Read(
                json.decodeFromJsonElement<Shared.Profiles>(element).run {
                    require(profiles.isNotEmpty())
                    copy(profiles = profiles.map { it.usable() })
                },
            )
            kind == BACKUP -> FileResult.Read(
                json.decodeFromJsonElement<Shared.Everything>(withoutOldServices(element)).run {
                    require(settings.profiles.isNotEmpty())
                    copy(settings = settings.withDefaultProfiles(), keys = keys.known())
                },
            )
            else -> FileResult.Damaged
        }
    } catch (_: IllegalArgumentException) {
        FileResult.Damaged
    }

    private fun String.zipped(): ByteArray =
        ByteArrayOutputStream().also { out -> GZIPOutputStream(out).use { it.write(encodeToByteArray()) } }.toByteArray()

    /** A small file can hold a huge content, which would fill the memory. Null then, or when it is broken. */
    private fun ByteArray.unzipped(): String? = try {
        GZIPInputStream(inputStream()).use { it.readUpTo(MOST_CHARACTERS + 1) }.takeIf { it.size <= MOST_CHARACTERS }?.decodeToString()
    } catch (_: IOException) {
        null
    }

    private fun withoutOldServices(everything: JsonElement): JsonElement {
        val settings = (everything as? JsonObject)?.get("settings") ?: return everything
        return JsonObject(everything + ("settings" to SettingsKeeper.withoutOldServices(settings)))
    }

    /** Anybody can write a file without a password, and for example a speed of 0 would stop the player with an error. */
    private fun Profile.usable() = copy(
        speakingSpeed = speakingSpeed?.coerceIn(Settings.SLOWEST_SPEED, Settings.FASTEST_SPEED),
        storySeconds = storySeconds?.coerceIn(Settings.SHORTEST_STORY_SECONDS, Settings.LONGEST_STORY_SECONDS),
        currency = currency?.takeIf { it in Currencies.all },
        tourMinutes = tourMinutes?.coerceIn(AutoTour.SHORTEST_MINUTES, AutoTour.LONGEST_MINUTES),
        tourAddsMinutes = tourAddsMinutes?.coerceIn(AutoTour.LEAST_ADDED_MINUTES, AutoTour.MOST_ADDED_MINUTES),
        voicePitch = voicePitch?.coerceIn(-VoiceSound.MOST_PITCH, VoiceSound.MOST_PITCH),
        searchAddress = searchAddress?.let(::searchAddressOf),
        // It becomes a part of the address of Wikipedia. Something else there would send the position to another server.
        language = language?.takeIf(LANGUAGE::matches),
    )

    private fun List<SharedKey>.known() = filter { AiService.isKnown(it.service) }

    /** A name that every phone and computer can save. */
    fun nameOf(profiles: List<Profile>): String {
        val name = (profiles.singleOrNull()?.name ?: ALL).map { if (it.isISOControl() || it in "\\/:*?\"<>|") ' ' else it }.joinToString("")
            .replace(SPACES, " ").trim().trim('.').take(60).trim()
        return name.ifEmpty { "Profile" } + ENDING
    }
}
