package app.wikaiwalk.core.ai

import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.withTimeoutOrNull

fun interface KeyTester {
    /** Null means that the key works. */
    suspend fun test(key: ApiKey): AiException?
}

/**
 * Finds out if stories will work with a key, by asking the same AI for one word. A list of models
 * would cost nothing, but it also comes for an account without credit.
 */
class KeyTest(private val model: () -> StoryModel) : KeyTester {
    override suspend fun test(key: ApiKey): AiException? = try {
        val answer = withTimeoutOrNull(AiStories.LONGEST_WAIT) { model().write(PROMPT, key).toList() }
        if (answer == null) AiException(AiProblem.TooSlow) else null
    } catch (e: AiException) {
        e
    }

    private companion object {
        val PROMPT = Prompt("Answer with one word.", "This is a test.", "Say hello.")
    }
}
