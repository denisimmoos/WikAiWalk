package app.wikaiwalk.core.ai

import app.wikaiwalk.core.storage.TextStore
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

sealed interface KeyStatus {
    data object None : KeyStatus

    data class Saved(val lastFour: String) : KeyStatus

    /** There was a key, but the phone can't decrypt it any more. The user has to paste it again. */
    data object Lost : KeyStatus
}

/**
 * The user's keys, encrypted. There is one for each service, globally (`profile` is null) and for
 * each profile. The service is named by its [StoryModel.keyId]. Reading a key asks the Keystore, which is slow, so don't call this on the main thread.
 */
class KeyKeeper(private val store: TextStore, private val cipher: KeyCipher) {
    fun key(service: String, profile: Long?): ApiKey? =
        load().firstOrNull { it.isOf(service, profile) }?.let { cipher.decrypt(it.encrypted) }?.let(ApiKey::of)

    /** True for a lost key as well. */
    fun has(service: String, profile: Long?): Boolean = load().any { it.isOf(service, profile) }

    /** By profile. Whoever is missing has no own key. */
    fun statuses(service: String): Map<Long?, KeyStatus> =
        load().filter { it.service == service }.associate { entry ->
            entry.profile to (key(service, entry.profile)?.let { KeyStatus.Saved(it.lastFour) } ?: KeyStatus.Lost)
        }

    /** False when the phone can't encrypt or save it. */
    fun save(service: String, profile: Long?, key: ApiKey): Boolean {
        val encrypted = cipher.encrypt(key.secret) ?: return false
        return write(load().filterNot { it.isOf(service, profile) } + Entry(service, profile, encrypted))
    }

    fun remove(service: String, profile: Long?): Boolean = write(load().filterNot { it.isOf(service, profile) })

    /** For a profile that is deleted. */
    fun removeAll(profile: Long): Boolean = write(load().filterNot { it.profile == profile })

    private fun write(entries: List<Entry>): Boolean {
        val text = Json.encodeToString(entries)
        store.write(FILE, text)
        return store.read(FILE) == text
    }

    private fun load(): List<Entry> = try {
        store.read(FILE)?.let { Json.decodeFromString<List<Entry>>(it) }.orEmpty()
    } catch (_: IllegalArgumentException) {
        emptyList() // A broken file: the app asks for the keys again.
    }

    /** The service is a text, so that an unknown one doesn't make the whole file unreadable. */
    @Serializable
    private data class Entry(val service: String, val profile: Long?, val encrypted: String) {
        fun isOf(service: String, profile: Long?) = this.service == service && this.profile == profile
    }

    companion object {
        const val FILE = "keys.json"
    }
}
