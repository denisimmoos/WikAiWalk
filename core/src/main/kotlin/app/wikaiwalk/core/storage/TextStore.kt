package app.wikaiwalk.core.storage

/** Small named texts that survive a restart. Failing to read or write must never throw. */
interface TextStore {
    /** Null when there is nothing, and also when it can't be read. [exists] tells the two apart. */
    fun read(name: String): String?

    /** Also true for a text that is there, but can't be read. */
    fun exists(name: String): Boolean = read(name) != null

    /** False when it is not saved. */
    fun write(name: String, text: String): Boolean

    /** For whoever must not wait. Of several quick changes, only the last [text] is needed. */
    fun writeSoon(name: String, text: () -> String) {
        write(name, text())
    }

    /** Gives it another name, which also works when nobody can read it. False when that isn't possible. */
    fun setAside(name: String, newName: String): Boolean = false
}
