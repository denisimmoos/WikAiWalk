package app.wikaiwalk.core.ai

import app.wikaiwalk.core.wiki.Article
import app.wikaiwalk.core.wiki.fits

/** Where the answer to a question is looked for next. */
sealed interface AnswerStep {
    /** The AI has answered, or nobody can look any further. */
    data object Over : AnswerStep

    /** Other articles of Wikipedia, for [words]. */
    data class Wikipedia(val words: String) : AnswerStep

    /** With [words], about the article [about]. */
    data class Internet(val words: String, val about: Article) : AnswerStep

    /** The AI wants the same article once more, and there is no internet to search. Now it has to say what it knows. */
    data object LastTry : AnswerStep

    /** The internet could help, but there is no key for it. */
    data object KeyMissing : AnswerStep
}

/**
 * The order in which one [question] is answered: from the article it is [about], then from other articles of Wikipedia, twice at
 * most, and from the internet only at last. The AI says each time whether it has the answer. Only for what is current, which Wikipedia
 * never has, it may ask for the internet at once.
 */
class AnswerSteps(
    private val question: String,
    private val about: Article,
    /** Where the user is. It is another article when the question is about one that was told there. */
    private val place: Article,
    private val hasWikipedia: Boolean,
    private val hasInternet: Boolean,
) {
    private val asked = mutableListOf<String>()
    private val read = mutableListOf<Article>()
    private var isInternetAsked = false
    private var isLastTry = false

    /** What the AI may still ask for in its next answer. */
    val wiki: WikiHelp
        get() = when {
            !hasWikipedia -> WikiHelp.None
            isLastTry -> WikiHelp.Done
            asked.isEmpty() -> WikiHelp.Ready
            asked.size < MOST_ROUNDS -> WikiHelp.More
            else -> WikiHelp.Done
        }

    val internet: SearchHelp get() = if (isInternetAsked) SearchHelp.Done else if (hasInternet) SearchHelp.Ready else SearchHelp.Missing

    /** After an answer of the AI that ends with this [wish]. */
    fun after(wish: SearchWish): AnswerStep {
        if (isInternetAsked) return AnswerStep.Over
        val title = wish.article ?: return wish.words?.let(::atLast) ?: AnswerStep.Over
        val words = title.ifEmpty { question }
        // The same once more would find the same.
        if (!hasInternet && wiki == WikiHelp.More && asked.any { it.equals(words, ignoreCase = true) }) {
            isLastTry = true
            return AnswerStep.LastTry
        }
        if (wiki == WikiHelp.None || wiki == WikiHelp.Done || asked.any { it.equals(words, ignoreCase = true) }) return atLast(wish.words.orEmpty().ifEmpty { "$title $question" })
        asked += words
        return AnswerStep.Wikipedia(words)
    }

    /** Null when the AI has to read the [articles]. When nothing [isNew], asking it in between would only cost time and money. */
    fun afterReading(articles: List<Article>, isNew: Boolean, wish: SearchWish): AnswerStep? {
        read += articles
        return if (isNew || !hasInternet) null else atLast(wish.words.orEmpty().ifEmpty { "${wish.article.orEmpty()} $question" })
    }

    private fun atLast(words: String): AnswerStep {
        if (!hasInternet) return AnswerStep.KeyMissing
        isInternetAsked = true
        val wanted = words.trim().ifEmpty { question }
        return AnswerStep.Internet(wanted, subject(wanted))
    }

    /** The search adds the name of its article. With the wrong one, it would find something else. */
    private fun subject(words: String): Article =
        listOf(place, about).firstOrNull { fits(it.title, words) } ?: read.firstOrNull { fits(it.title, words, isOneEnough = true) } ?: about

    private companion object {
        const val MOST_ROUNDS = 2
    }
}
