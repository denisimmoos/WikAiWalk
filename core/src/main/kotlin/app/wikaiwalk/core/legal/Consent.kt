package app.wikaiwalk.core.legal

import app.wikaiwalk.core.storage.TextStore
import app.wikaiwalk.core.storage.saved
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * Whether the user has said on this phone that they are of legal age, and has accepted the terms. Nobody else can
 * say it for them, so it is in no backup.
 */
class Consent(private val store: TextStore) {
    /** The [TERMS] that were accepted. */
    @Serializable
    private data class Saved(val terms: Int)

    private val mutableIsGiven = MutableStateFlow((store.saved<Saved>(FILE)?.terms ?: 0) >= TERMS)
    val isGiven: StateFlow<Boolean> = mutableIsGiven

    fun give() {
        store.writeSoon(FILE) { Json.encodeToString(Saved(TERMS)) }
        mutableIsGiven.value = true
    }

    companion object {
        const val FILE = "consent.json"

        /** Raise it when the terms change so much that everybody has to accept them again. */
        const val TERMS = 1
    }
}
