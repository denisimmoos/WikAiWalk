package app.wikaiwalk.core.storage

class MemoryTextStore(val texts: MutableMap<String, String> = mutableMapOf()) : TextStore {
    /** They are there, but reading them fails. */
    var unreadable = emptySet<String>()
    var isFull = false

    override fun read(name: String): String? = texts[name].takeIf { name !in unreadable }

    override fun exists(name: String) = name in texts

    override fun write(name: String, text: String): Boolean {
        if (!isFull) texts[name] = text
        return !isFull
    }

    override fun setAside(name: String, newName: String): Boolean {
        texts[newName] = texts.remove(name) ?: return false
        unreadable -= name
        return true
    }
}
