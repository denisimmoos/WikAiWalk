package app.wikaiwalk.core.storage

class MemoryTextStore(val texts: MutableMap<String, String> = mutableMapOf()) : TextStore {
    override fun read(name: String): String? = texts[name]

    override fun write(name: String, text: String) {
        texts[name] = text
    }
}
