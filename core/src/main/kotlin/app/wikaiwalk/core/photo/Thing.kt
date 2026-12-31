package app.wikaiwalk.core.photo

import app.wikaiwalk.core.wiki.Article
import kotlinx.serialization.Serializable

/** A statue, a painting, a museum piece, a sign or a chair on a photo. */
@Serializable
data class Thing(
    /** Empty while nobody knows what it is, and the user hasn't given it one. */
    val name: String = "",
    /** What it is, for example "Sculpture by Eduardo Chillida, 1976". */
    val line: String = "",
    /** Its name was read on a sign next to it. */
    val isNamedOnSign: Boolean = false,
    /** What the AI has seen, read and known about it. */
    val about: String = "",
    /** From Wikipedia, or without an article made of what is known. Null without a [name], or with one from the user. */
    val article: Article? = null,
    /** The AI that said this, for a report. */
    val writer: String = "",
) {
    val isFromWikipedia: Boolean get() = article != null && article.facts == null
}

/** Holds all that a story and an answer can use. The same thing has the same number, so its story is paid only once. */
internal fun objectWithoutArticle(name: String, line: String, sign: String, about: String, language: String, spot: Spot?): Article {
    val facts = listOfNotNull(
        line.ifEmpty { null },
        sign.ifEmpty { null }?.let { "The sign says: \"$it\"" },
        about.ifEmpty { null },
    )
    return Article(
        id = -("$name $facts".hashCode().toUInt().toLong() * 10 + 7),
        language = language,
        title = name,
        latitude = spot?.latitude ?: 0.0,
        longitude = spot?.longitude ?: 0.0,
        url = "",
        revision = facts.hashCode().toLong(),
        facts = facts,
        isObject = true,
    )
}
