package app.wikaiwalk.core.legal

/**
 * Who offers the app, for the imprint. It comes from a file on the computer that builds the app, because this
 * repository is public.
 */
data class Provider(val name: String, val address: String, val email: String, val number: String? = null) {
    companion object {
        /** Null as long as something is missing that the law wants. */
        fun of(name: String, address: String, email: String, number: String): Provider? {
            val texts = listOf(name, address, email).map { it.trim() }
            if (texts.any { it.isEmpty() }) return null
            return Provider(texts[0], texts[1], texts[2], number.trim().ifEmpty { null })
        }
    }
}
