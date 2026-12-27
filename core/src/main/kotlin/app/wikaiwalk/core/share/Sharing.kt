package app.wikaiwalk.core.share

import app.wikaiwalk.core.ai.ApiKey
import app.wikaiwalk.core.ai.KeyKeeper
import app.wikaiwalk.core.map.HeardPlaces
import app.wikaiwalk.core.places.YourPlace
import app.wikaiwalk.core.places.YourPlaces
import app.wikaiwalk.core.places.heard
import app.wikaiwalk.core.settings.Profile
import app.wikaiwalk.core.settings.SettingsKeeper
import app.wikaiwalk.core.settings.UserSettings
import app.wikaiwalk.core.settings.withServiceThatHasKey

/** Writes and takes over [Shared] content. It is slow because of the keys, so never use it on the main thread. */
class Sharing(private val settings: SettingsKeeper, private val keys: KeyKeeper, private val places: YourPlaces, private val heard: HeardPlaces) {
    /** Only the [profiles] without a [password]. With one, also every global key and those of these profiles. */
    fun write(profiles: List<Profile>, password: String?): String = if (password == null) {
        SharedFile.write(profiles)
    } else {
        SharedFile.write(Shared.Profiles(profiles, keys.all()).only(profiles.map { it.id }.toSet()), password)
    }

    fun writeEverything(password: String, nowMillis: Long): String =
        SharedFile.write(Shared.Everything(settings.user.value, keys.all(), places.places.value, nowMillis), password)

    /** A copy with its own keys. The guide of now stays. */
    fun clone(profile: Profile): Boolean = add(listOf(profile), keys.all().filter { it.profile == profile.id })

    /** The services that have another key on this phone, so the user must be asked first. */
    fun keysInTheWay(content: Shared.Profiles): List<String> = content.keys.filter { it.profile == null }
        .filter { new -> keys.has(new.service, null) && keys.key(new.service, null)?.secret != new.secret }.map { it.service }

    /** What the profile will be called here. */
    fun nameFor(profile: Profile): String = settings.user.value.freeName(profile.name)

    fun isHere(profile: Profile): Boolean = settings.user.value.profiles.any { it.isSameAs(profile) }

    /** Adds the profiles. A single one is chosen at once. False when the phone can't save the keys, and then nothing has changed. */
    fun import(content: Shared.Profiles, replacesKeys: Boolean): Boolean {
        if (!add(content.profiles, content.keys.filter { it.profile != null || replacesKeys || !keys.has(it.service, null) })) return false
        if (content.profiles.size == 1) settings.change { choose(profiles.last().id) }
        useNewKeys(content.keys)
        return true
    }

    /** Everything on the phone is as in the backup afterwards. False as in [import]. */
    fun replaceAll(content: Shared.Everything): Boolean {
        if (!saveKeys(content.keys, replacesAll = true)) return false
        settings.change { content.settings }
        takeOver(content.places, replacesAll = true)
        return true
    }

    /** What is on the phone stays: settings, profiles, keys and places. Only what is missing comes from the backup. */
    fun addMissing(content: Shared.Everything): Boolean {
        val here = settings.user.value.profiles
        val same = content.settings.profiles.mapNotNull { new -> here.firstOrNull { it.isSameAs(new) }?.let { new.id to it.id } }.toMap()
        val new = content.keys.filterNot { (it.profile == null || it.profile in same) && keys.has(it.service, same[it.profile]) }
        if (!add(content.settings.profiles.filter { it.id !in same }, new, same)) return false
        takeOver(content.places, replacesAll = false)
        useNewKeys(content.keys)
        return true
    }

    /** The pins on the map show which places were heard, like the list does. */
    private fun takeOver(new: List<YourPlace>, replacesAll: Boolean) {
        places.takeOver(new, replacesAll)
        heard.takeOver(new.heard().reversed().map { it.article }, replacesAll)
    }

    /** The file may have a key for another AI than the one that is chosen here. */
    private fun useNewKeys(new: List<SharedKey>) {
        if (new.none { it.profile == null }) return
        settings.change { copy(global = global.withServiceThatHasKey { keys.has(it.name, null) }) }
    }

    /** Copies that belong to the user. The keys follow their profiles, whose numbers on this phone are [known] or new. */
    private fun add(profiles: List<Profile>, new: List<SharedKey>, known: Map<Long, Long> = emptyMap()): Boolean {
        val next = settings.user.value.nextId
        val ids = known + profiles.withIndex().associate { (index, profile) -> profile.id to next + index }
        if (!saveKeys(new.mapNotNull { key -> if (key.profile == null) key else ids[key.profile]?.let { key.copy(profile = it) } }, replacesAll = false)) return false
        settings.change { profiles.fold(this) { user, profile -> user.withCopy(profile) }.copy(chosenId = chosenId) }
        return true
    }

    private fun Profile.isSameAs(other: Profile) = copy(id = other.id, origin = other.origin) == other

    private fun saveKeys(new: List<SharedKey>, replacesAll: Boolean): Boolean =
        (new.isEmpty() && !replacesAll) || keys.takeOver(new.filter { ApiKey.of(it.secret) != null }, replacesAll)
}

/** Adds a copy that belongs to the user, under a name that no other profile has, and chooses it. */
private fun UserSettings.withCopy(profile: Profile): UserSettings =
    save(profile.copy(id = Profile.NEW, name = freeName(profile.name), origin = null))

/** "Surfer", then "Surfer (copy)", "Surfer (copy 2)". */
fun UserSettings.freeName(name: String): String {
    val taken = profiles.map { it.name.trim().lowercase() }.toSet()
    if (name.trim().lowercase() !in taken) return name
    val base = name.trim().replace(Regex(""" \(copy( \d+)?\)$"""), "")
    return generateSequence(1) { it + 1 }.map { if (it == 1) "$base (copy)" else "$base (copy $it)" }.first { it.lowercase() !in taken }
}
