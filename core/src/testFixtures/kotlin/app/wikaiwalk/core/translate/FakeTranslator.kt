package app.wikaiwalk.core.translate

import kotlinx.coroutines.CompletableDeferred

/** "Hallo." becomes "[en] Hallo.", so that a test sees what was translated. */
class FakeTranslator(vararg loaded: String) : Translator {
    val loaded = mutableSetOf(*loaded)
    val unknown = mutableSetOf("eu")
    var loads = 0
    var isBroken = false

    /** Set it to let the loading wait. True means that it works. */
    var gate = CompletableDeferred(true)

    override suspend fun missing(from: String, to: String): Int? =
        if (from in unknown || to in unknown) null else setOf(from, to).count { it != "en" && it !in loaded }

    override suspend fun load(from: String, to: String): Boolean {
        loads++
        return gate.await().also { if (it) loaded += setOf(from, to) }
    }

    override suspend fun translate(text: String, from: String, to: String): String? =
        if (isBroken || missing(from, to) != 0) null else "[$to] $text"
}
