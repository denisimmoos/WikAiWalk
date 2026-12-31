package app.wikaiwalk.core.voice

import app.wikaiwalk.core.storage.TextStore
import app.wikaiwalk.core.storage.saved
import app.wikaiwalk.core.wiki.Article
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Who has written what was read aloud. It must be named wherever the story goes. */
enum class StoryOrigin {
    /** An article, retold by an AI. */
    Retold,

    /** An AI, about a place without an article. */
    Guide,

    /** The article itself, or what OpenStreetMap knows. */
    Plain,
}

/** Exactly the words that the user has heard about a place. */
@Serializable
data class ToldStory(
    /** Of its article. */
    val key: String,
    val wikidataId: String? = null,
    val language: String,
    val parts: List<String>,
    val origin: StoryOrigin,
    val isTranslated: Boolean = false,
    /** The number of the profile that has told it. Each one tells it in its own way. */
    val profile: Long? = null,
) {
    /** Also in another language, because the user may change the profile. */
    fun isAbout(article: Article) = key == article.key || wikidataId != null && wikidataId == article.wikidataId

    /** An article can be read for half an hour. Only its beginning is told once more. */
    fun shortened(): ToldStory {
        if (origin != StoryOrigin.Plain) return this
        var letters = 0
        val beginning = parts.takeWhile { part -> (letters + part.length <= MOST_LETTERS).also { letters += part.length } }
        return copy(parts = beginning.ifEmpty { parts.take(1) })
    }

    companion object {
        /** Takes about three minutes to speak. */
        const val MOST_LETTERS = 2_500

        fun of(article: Article, language: String, parts: List<String>, origin: StoryOrigin, isTranslated: Boolean = false, profile: Long? = null) =
            ToldStory(article.key, article.wikidataId, language, parts, origin, isTranslated, profile)
    }
}

/**
 * The last stories, so that the guide can tell one again without the AI. They stay on this phone and aren't in a backup,
 * because all of them can be told anew. It writes a file, so never use it on the main thread.
 */
class ToldStories(private val store: TextStore) {
    private val mutableAll = MutableStateFlow(store.saved<List<ToldStory>>(FILE).orEmpty())

    /** The newest first. */
    val all: StateFlow<List<ToldStory>> = mutableAll

    @Synchronized
    fun keep(story: ToldStory) {
        val short = story.shortened()
        if (all.value.firstOrNull() == short) return
        val kept = (listOf(short) + all.value.filter { it.key != short.key || it.profile != short.profile }).take(MOST)
        mutableAll.value = kept
        store.writeSoon(FILE) { Json.encodeToString(kept) }
    }

    companion object {
        const val FILE = "told-stories.json"
        const val MOST = 100
    }
}

/** As this [profile] has told it, and never another one. The one in the language of the place comes first. */
fun List<ToldStory>.about(article: Article, profile: Long): ToldStory? =
    filter { it.profile == profile && it.isAbout(article) }.let { told -> told.firstOrNull { it.key == article.key } ?: told.firstOrNull() }
