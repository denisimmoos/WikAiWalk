package app.wikaiwalk.core.wiki

import app.wikaiwalk.core.settings.Settings
import app.wikaiwalk.core.storage.TextStore
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

/** The plain texts of articles. A text that was read once is there without internet too. */
class ArticleTexts(
    private val client: WikipediaClient,
    private val store: TextStore,
    private val settings: () -> Settings,
) {
    private var texts: List<SavedText>? = null

    @Throws(WikiException::class)
    suspend fun of(article: Article): String {
        article.facts?.let { return it.joinToString("\n") }
        val address = settings().wikiAddress
        val saved = load().firstOrNull { it.address == address && it.language == article.language && it.id == article.id }
        if (saved != null && saved.revision == article.revision) return saved.text
        val text = try {
            client.text(settings(), article.language, article.id)
        } catch (e: WikiException) {
            // An older version is better than silence.
            return saved?.text ?: throw e
        }
        val all = (listOf(SavedText(article.language, article.id, article.revision, text, address)) + (load() - setOfNotNull(saved)))
            .take(MAX_SAVED)
        texts = all
        store.write(FILE, Json.encodeToString(all))
        return text
    }

    private fun load(): List<SavedText> = texts ?: run {
        val read = try {
            store.read(FILE)?.let { Json.decodeFromString<List<SavedText>>(it) }
        } catch (_: SerializationException) {
            null // A broken file only costs new requests.
        }
        read.orEmpty().also { texts = it }
    }

    @Serializable
    private data class SavedText(
        val language: String,
        val id: Long,
        val revision: Long,
        val text: String,
        /** On another server, the same number is another article. */
        val address: String = Settings.DEFAULT_WIKI_ADDRESS,
    )

    private companion object {
        const val MAX_SAVED = 30
        const val FILE = "texts.json"
    }
}
