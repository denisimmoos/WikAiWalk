package app.wikaiwalk.core

import java.util.Locale

internal val SPACES = Regex("\\s+")

/** `German` for `de`. The AI understands that better than the code. */
internal fun englishNameOf(language: String): String = Locale.forLanguageTag(language).getDisplayLanguage(Locale.ENGLISH)
