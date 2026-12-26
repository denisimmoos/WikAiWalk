package app.wikaiwalk.core.ai

import app.wikaiwalk.core.share.SharedKey
import app.wikaiwalk.core.storage.TextStore
import app.wikaiwalk.core.storage.saved
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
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
 * each profile. The service is the name of an [AiService]. Reading a key asks the Keystore, which is slow,
 * so don't call this on the main thread.
 */
class KeyKeeper(private val store: TextStore, private val cipher: KeyCipher) {
    private val mutableImports = MutableStateFlow(0)

    /** Goes up when keys came from a file, so that whoever shows them looks again. */
    val imports: StateFlow<Int> = mutableImports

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
    @Synchronized
    fun save(service: String, profile: Long?, key: ApiKey): Boolean {
        val encrypted = cipher.encrypt(key.secret) ?: return false
        return write(load().filterNot { it.isOf(service, profile) } + Entry(service, profile, encrypted))
    }

    @Synchronized
    fun remove(service: String, profile: Long?): Boolean = write(load().filterNot { it.isOf(service, profile) })

    /** For a profile that is deleted. */
    @Synchronized
    fun removeAll(profile: Long): Boolean = write(load().filterNot { it.profile == profile })

    /** In the clear, for a locked file. Those that can't be read any more are left out. */
    fun all(): List<SharedKey> = load().mapNotNull { entry -> cipher.decrypt(entry.encrypted)?.let { SharedKey(entry.service, entry.profile, it) } }

    /** Saves all [new] ones together, or none. With [replacesAll], the others are gone. */
    @Synchronized
    fun takeOver(new: List<SharedKey>, replacesAll: Boolean): Boolean {
        val entries = new.map { Entry(it.service, it.profile, cipher.encrypt(it.secret) ?: return false) }
        // Encrypting can have replaced the key of the phone. Then the first ones can't be read any more.
        if (entries.any { cipher.decrypt(it.encrypted) == null }) return false
        val rest = if (replacesAll) emptyList() else load().filter { old -> entries.none { it.isOf(old.service, old.profile) } }
        return write(rest + entries).also { mutableImports.update { it + 1 } }
    }

    private fun write(entries: List<Entry>): Boolean {
        val text = Json.encodeToString(entries)
        store.write(FILE, text)
        return store.read(FILE) == text
    }

    /**
     * Version 0.37 and older had a key for the user's own AI too. The next change drops it. After a broken file,
     * the app asks for the keys again.
     */
    private fun load(): List<Entry> = store.saved<List<Entry>>(FILE).orEmpty().filter { AiService.isKnown(it.service) }

    /** The service is a text, so that an unknown one doesn't make the whole file unreadable. */
    @Serializable
    private data class Entry(val service: String, val profile: Long?, val encrypted: String) {
        fun isOf(service: String, profile: Long?) = this.service == service && this.profile == profile
    }

    companion object {
        const val FILE = "keys.json"
    }
}
