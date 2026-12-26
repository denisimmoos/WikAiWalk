package app.wikaiwalk.core.search

import app.wikaiwalk.core.wiki.Article

/** Looks on the internet for what an article doesn't say. */
interface QuestionSearch {
    /** Whether there is a key for it. */
    val isReady: Boolean

    /** One search with these [words]. It never throws, a failure is part of the answer. */
    suspend fun search(article: Article, words: String): WebFacts.Pages
}
