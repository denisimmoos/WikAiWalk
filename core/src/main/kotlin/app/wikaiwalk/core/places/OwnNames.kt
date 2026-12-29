package app.wikaiwalk.core.places

import app.wikaiwalk.core.storage.TextStore
import app.wikaiwalk.core.storage.savedByUser
import app.wikaiwalk.core.wiki.Article
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** What the user calls a place. It can be the title of the article too, when the user has said that it is right. */
@Serializable
data class OwnName(val key: String, val wikidataId: String? = null, val name: String) {
    /** Also in another language. */
    internal fun isOf(article: Article) = key == article.key || (wikidataId != null && wikidataId == article.wikidataId)
}

/** Only for showing. A story, a search and Google Maps go on with the title of the article, because nobody else knows the name of the user. */
@Serializable
data class Names(val all: List<OwnName> = emptyList()) {
    fun of(article: Article): String = given(article) ?: article.title

    /** Null when the user hasn't said anything about its name. */
    fun given(article: Article): String? = all.firstOrNull { it.isOf(article) }?.name
}

/** The names that the user has given to places. Nothing of it leaves the phone, except in a backup and on a postcard. */
class OwnNames(private val store: TextStore) {
    private val mutableNames = MutableStateFlow(Names(store.savedByUser<List<OwnName>>(FILE, BROKEN_FILE).orEmpty()))
    val names: StateFlow<Names> = mutableNames

    @Synchronized
    fun give(article: Article, name: String) {
        val usable = name.trim().take(LONGEST).ifEmpty { return }
        save(names.value.all.filterNot { it.isOf(article) } + OwnName(article.key, article.wikidataId, usable))
    }

    /** From a backup. What is here stays, unless it [replacesAll]. */
    @Synchronized
    fun takeOver(new: List<OwnName>, replacesAll: Boolean) {
        val here = names.value.all
        fun OwnName.isSame(other: OwnName) = key == other.key || (wikidataId != null && wikidataId == other.wikidataId)
        save(if (replacesAll) new else here + new.filter { name -> here.none { it.isSame(name) } })
    }

    private fun save(all: List<OwnName>) {
        mutableNames.value = Names(all)
        store.writeSoon(FILE) { Json.encodeToString(all) }
    }

    companion object {
        const val FILE = "own-names.json"
        const val BROKEN_FILE = "own-names-broken.json"
        const val LONGEST = 80
    }
}
