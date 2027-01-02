package app.wikaiwalk.core.wiki

import app.wikaiwalk.core.settings.Settings
import app.wikaiwalk.core.storage.TextStore
import app.wikaiwalk.core.storage.saved
import kotlinx.serialization.Serializable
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
        val settings = settings().of(article)
        val address = settings.wikiAddress
        val saved = load().firstOrNull { it.address == address && it.language == article.language && it.id == article.id }
        if (saved != null && saved.revision == article.revision) return saved.text
        val text = try {
            client.text(settings, article).let { if (article.isVoyage) VoyageText.short(it) else it }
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
        // A broken file only costs new requests.
        store.saved<List<SavedText>>(FILE).orEmpty().also { texts = it }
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
