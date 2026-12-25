package app.wikaiwalk.core.map

import app.wikaiwalk.core.storage.TextStore
import app.wikaiwalk.core.wiki.Article
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Remembers which places the user has already heard about, by [Article.key]. */
class HeardPlaces(private val store: TextStore) {
    private val mutableKeys = MutableStateFlow(store.read(FILE).orEmpty().lines().filter(String::isNotBlank).toSet())
    val keys: StateFlow<Set<String>> = mutableKeys

    fun add(article: Article) {
        if (article.key in keys.value) return
        mutableKeys.value = (keys.value + article.key).toList().takeLast(MAX_SAVED).toSet()
        store.write(FILE, keys.value.joinToString("\n"))
    }

    private companion object {
        const val FILE = "heard.txt"
        const val MAX_SAVED = 5000
    }
}
