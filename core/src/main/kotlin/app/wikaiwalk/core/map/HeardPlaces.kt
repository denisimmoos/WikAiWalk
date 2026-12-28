package app.wikaiwalk.core.map

import app.wikaiwalk.core.storage.TextStore
import app.wikaiwalk.core.wiki.Article
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Remembers which places the user has already heard about, by [Article.key]. */
class HeardPlaces(private val store: TextStore) {
    private val mutableKeys = MutableStateFlow(store.read(FILE).orEmpty().lines().filter(String::isNotBlank).toSet())
    val keys: StateFlow<Set<String>> = mutableKeys

    @Synchronized
    fun add(article: Article) {
        if (!article.isObject && article.key !in keys.value) save(keys.value + article.key)
    }

    /** From a backup. What is here stays, unless it [replacesAll]. */
    @Synchronized
    fun takeOver(articles: List<Article>, replacesAll: Boolean) =
        save((if (replacesAll) emptySet() else keys.value) + articles.map { it.key })

    /** Gives back those that were there. */
    @Synchronized
    internal fun forget(keys: Set<String>): Set<String> {
        val gone = this.keys.value intersect keys
        if (gone.isNotEmpty()) save(this.keys.value - gone)
        return gone
    }

    @Synchronized
    internal fun putBack(gone: Set<String>) = save(gone + keys.value)

    private fun save(all: Set<String>) {
        val kept = all.toList().takeLast(MAX_SAVED).toSet()
        mutableKeys.value = kept
        store.writeSoon(FILE) { kept.joinToString("\n") }
    }

    private companion object {
        const val FILE = "heard.txt"
        const val MAX_SAVED = 5000
    }
}
