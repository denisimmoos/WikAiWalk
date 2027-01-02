package app.wikaiwalk.core.translate

import app.wikaiwalk.core.ai.NetworkSource
import app.wikaiwalk.core.voice.SpeakableText
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.withTimeoutOrNull

/** How a text gets into the language of the user. */
sealed interface Translation {
    /** The language of the original. */
    val from: String

    /** The language is being loaded, or the text translated. */
    data class Working(override val from: String, val isLoading: Boolean) : Translation

    data class Done(override val from: String, val to: String, val text: String) : Translation

    /** The user must agree first, because it takes [megabytes] of mobile data. */
    data class NeedsLoading(override val from: String, val megabytes: Int) : Translation

    data class Failed(override val from: String) : Translation

    /** The translator doesn't know one of the languages. */
    data class Impossible(override val from: String) : Translation
}

/** Translates a whole article, one part after the other. */
class ArticleTranslation(val from: String, val to: String, private val translator: Translator) {
    suspend fun of(text: String): String? = translator.translate(text, from, to)
}

/**
 * Everything that comes from a Wikipedia in another language goes through here. A language is loaded by itself
 * on Wi-Fi. With mobile data, only the user can start it.
 */
class Translations(
    private val translator: Translator,
    private val network: NetworkSource,
    /** Loading goes on when the user looks at something else. */
    private val scope: CoroutineScope,
    private val language: () -> String,
) {
    private val loading = ConcurrentHashMap<Pair<String, String>, Deferred<Boolean>>()

    /** Reports every step to [onStep]. Nothing is reported when the text is in the user's language already. */
    suspend fun translate(text: String, from: String, mayUseMobileData: Boolean = false, onStep: (Translation) -> Unit) {
        val to = language()
        translateEach(listOf(text), from, mayUseMobileData, onStep)?.let { onStep(Translation.Done(from, to, it.values.single())) }
    }

    /** Each of the [texts] with its translation. Null when they stay as they are, and [onStep] got the reason. */
    suspend fun translateEach(texts: List<String>, from: String, mayUseMobileData: Boolean = false, onStep: (Translation) -> Unit): Map<String, String>? {
        fun stop(why: Translation): Map<String, String>? = null.also { onStep(why) }
        val to = language()
        if (isSame(from, to)) return null
        val missing = translator.missing(from, to) ?: return stop(Translation.Impossible(from))
        if (missing > 0) {
            if (!mayLoad(from, to, mayUseMobileData)) return stop(Translation.NeedsLoading(from, missing * Translator.MEGABYTES))
            onStep(Translation.Working(from, isLoading = true))
            if (!load(from, to)) return stop(Translation.Failed(from))
        }
        onStep(Translation.Working(from, isLoading = false))
        // One sentence after the other, because the translator is made for short texts.
        return texts.associateWith { text ->
            SpeakableText.sentences(text).map { translator.translate(it, from, to) ?: return stop(Translation.Failed(from)) }.joinToString(" ")
        }
    }

    /** For reading an article aloud. Null when it has to be read as it is, also because loading takes too long. */
    suspend fun of(from: String): ArticleTranslation? {
        val to = language()
        if (isSame(from, to)) return null
        val missing = translator.missing(from, to) ?: return null
        if (missing > 0) {
            if (!mayLoad(from, to, mayUseMobileData = false)) return null
            if (withTimeoutOrNull(LONGEST_WAIT_MILLIS) { load(from, to) } != true) return null
        }
        return ArticleTranslation(from, to, translator)
    }

    /** What is on its way already may be waited for. */
    private fun mayLoad(from: String, to: String, mayUseMobileData: Boolean) =
        mayUseMobileData || !network.isMobileData() || loading[from to to]?.isActive == true

    private suspend fun load(from: String, to: String): Boolean {
        val running = loading[from to to]?.takeIf { it.isActive } ?: scope.async {
            // Android would wait for the internet without an end. What is loaded later is still found the next time.
            network.isConnected() && withTimeoutOrNull(LONGEST_LOADING_MILLIS) { translator.load(from, to) } == true
        }.also { loading[from to to] = it }
        return running.await()
    }

    private fun isSame(from: String, to: String) = from.substringBefore('-') == to.substringBefore('-')

    companion object {
        /** A story shouldn't start much later. */
        const val LONGEST_WAIT_MILLIS = 60_000L
        const val LONGEST_LOADING_MILLIS = 5 * 60_000L
    }
}
