package app.wikaiwalk.core.translate

/** Turns text into another language on the phone. Languages are codes like `de`. Nothing here throws. */
interface Translator {
    /** How many languages must be loaded first, each about [MEGABYTES]. Null when it doesn't know one of the two. */
    suspend fun missing(from: String, to: String): Int?

    /** Loads what is [missing], and says if everything is there. */
    suspend fun load(from: String, to: String): Boolean

    /** Null when it fails, for example because a language isn't there. */
    suspend fun translate(text: String, from: String, to: String): String?

    companion object {
        const val MEGABYTES = 35
    }
}
