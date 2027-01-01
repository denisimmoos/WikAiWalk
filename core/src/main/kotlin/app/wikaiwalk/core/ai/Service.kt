package app.wikaiwalk.core.ai

import app.wikaiwalk.core.storage.tolerantJson
import app.wikaiwalk.core.wiki.HttpAnswer
import java.io.IOException
import kotlinx.coroutines.withTimeoutOrNull

/** One question to a service that answers at once. Every failure but a refusal becomes an [AiException]. */
@Throws(AiException::class)
internal suspend fun askService(what: suspend () -> HttpAnswer): HttpAnswer = try {
    withTimeoutOrNull(LONGEST_WAIT_MILLIS) { what() } ?: throw AiException(AiProblem.TooSlow)
} catch (_: IOException) {
    // Without the cause. Some services want the key in the address, and the cause could contain it.
    throw AiException(AiProblem.NoConnection)
}

/** Why the service has refused. [T] is how it writes that, and [words] are its own words in it. */
internal inline fun <reified T> refusal(answer: HttpAnswer, key: ApiKey, problem: AiProblem = AiProblem.of(answer.status), words: T.() -> String?): AiException {
    val message = try {
        tolerantJson.decodeFromString<T>(answer.body).words()
    } catch (_: IllegalArgumentException) {
        null
    }
    return AiException(problem, key.hideIn(message))
}

private const val LONGEST_WAIT_MILLIS = 20_000L
