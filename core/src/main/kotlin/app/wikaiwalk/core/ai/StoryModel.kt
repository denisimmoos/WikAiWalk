package app.wikaiwalk.core.ai

import kotlinx.coroutines.flow.Flow

/** Why an AI service can't help. The user needs different help for each. */
enum class AiProblem {
    NoKey,

    /** The phone can't decrypt the key any more. */
    KeyLost,
    Refused,
    NotAllowed,
    Unpaid,

    /** Too many in a short time, or a limit of the account. */
    TooManyRequests,
    ServiceDown,
    NoConnection,
    TooSlow,

    /** The answer was empty, or the AI didn't want to write about this. */
    NoAnswer,
    Unclear,

    /** The user's own limit for the month. */
    LimitReached,

    /** The user allows the AI only on Wi-Fi, and the phone uses mobile data. */
    OnlyWifi,
}

/** [detail] is what the service itself says about it, for the user to read. */
class AiException(val problem: AiProblem, val detail: String? = null, cause: Throwable? = null) : Exception(problem.name, cause)

data class Usage(val tokensIn: Int, val tokensOut: Int)

/** In dollars for a million tokens. */
data class Price(val tokensIn: Long, val tokensOut: Long)

/** What the AI is asked. [rules] come from the app and the user, [material] and [task] make up the message. */
data class Prompt(val rules: String, val material: String, val task: String)

sealed interface AiPiece {
    data class Text(val text: String) : AiPiece

    /** Always the last piece. Without it the answer is not complete. */
    data class Done(val usage: Usage) : AiPiece
}

/** An AI that writes stories. */
interface StoryModel {
    val service: AiService

    /** Which AI model writes, for example `claude-opus-5-6`. */
    val name: String
    val price: Price

    /** Ends with an [AiException] when something goes wrong, also in the middle. */
    fun write(prompt: Prompt, key: ApiKey): Flow<AiPiece>
}
