package app.wikaiwalk.core.storage

/** Small named texts that survive a restart. Failing to read or write must never throw. */
interface TextStore {
    fun read(name: String): String?
    fun write(name: String, text: String)
}
