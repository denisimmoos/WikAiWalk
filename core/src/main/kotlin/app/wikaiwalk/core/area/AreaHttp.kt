package app.wikaiwalk.core.area

import app.wikaiwalk.core.Clock
import app.wikaiwalk.core.wiki.HttpAnswer
import app.wikaiwalk.core.wiki.HttpClient
import java.io.IOException

/** Answers from the saved areas what the web can't answer now. */
class AreaHttp(private val web: HttpClient, private val areas: SavedAreas, private val clock: Clock, private val isConnected: () -> Boolean) : HttpClient by web {
    @Volatile
    private var quietUntil = 0L

    override suspend fun get(url: String, headers: Map<String, String>): HttpAnswer {
        // With a weak signal, every request would first wait until it fails.
        val isQuiet = !isConnected() || clock.nowMillis() < quietUntil
        if (isQuiet) saved(url)?.let { return it }
        val answer = try {
            web.get(url, headers)
        } catch (e: IOException) {
            return saved(url)?.also { quietUntil = clock.nowMillis() + QUIET_MILLIS } ?: throw e
        }
        return if (answer.status == 429 || answer.status >= 500) saved(url) ?: answer else answer
    }

    private fun saved(url: String) = areas.answer(url)?.let { HttpAnswer(200, it.decodeToString()) }

    private companion object {
        const val QUIET_MILLIS = 30_000L
    }
}
