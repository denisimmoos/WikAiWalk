package app.wikaiwalk.core.ai

import kotlinx.coroutines.flow.Flow
import java.util.Base64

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

    /** The service doesn't know the model. */
    NotFound,

    /** The user's own budget. */
    LimitReached,

    /** The phone can't save what it would cost, probably because it is full. So nothing was asked. */
    NotCounted,

    /** The user has stopped this service. */
    SwitchedOff,

    /** The user allows the AI only on Wi-Fi, and the phone uses mobile data. */
    OnlyWifi,
    ;

    /** It is probably over in a moment, and the same question can be asked again. */
    val isPassing: Boolean get() = this == NoConnection || this == TooSlow || this == ServiceDown || this == TooManyRequests

    companion object {
        /** What the status of an answer means for every service. Some know better, from what else they say. */
        fun of(status: Int): AiProblem = when (status) {
            401 -> Refused
            402 -> Unpaid
            403 -> NotAllowed
            429 -> TooManyRequests
            in 500..599 -> ServiceDown
            else -> Unclear
        }
    }
}

/** [detail] is what the service itself says about it, for the user to read. */
class AiException(val problem: AiProblem, val detail: String? = null, cause: Throwable? = null) : Exception(problem.name, cause)

data class Usage(val tokensIn: Int, val tokensOut: Int)

/** In dollars for a million tokens. */
data class Price(
    val tokensIn: Long,
    val tokensOut: Long,
    /** For prices of less than a dollar: 1 and 10 parts is a tenth of a dollar. */
    val parts: Int = 1,
) {
    /** In millionths of a dollar. One token costs as many of them as a million tokens cost dollars. */
    fun of(usage: Usage): Long = (usage.tokensIn * tokensIn + usage.tokensOut * tokensOut + parts - 1) / parts
}

/** What the AI is asked. [rules] come from the app and the user, [material] and [task] make up the message. */
data class Prompt(
    val rules: String,
    val material: String,
    val task: String,
    val kind: PromptKind = PromptKind.Test,
    /** What [rules] is made of, to show it to the user. */
    val blocks: List<PromptBlock> = emptyList(),
    /** A photo of the user, which stands before the [material]. */
    val picture: Picture? = null,
) {
    constructor(blocks: List<PromptBlock>, material: String, task: String, kind: PromptKind) :
        this(blocks.joinToString("\n\n") { it.text }, material, task, kind, blocks)
}

/** A small JPEG that holds nothing but what is to be seen, so no position and no time. */
class Picture(val jpeg: ByteArray) {
    val base64: String get() = Base64.getEncoder().encodeToString(jpeg)
}

/** Where a part of the prompt comes from. */
enum class BlockKind { Instructions, Profile, Ages, GroupSize, Place, Length, Rules }

data class PromptBlock(val kind: BlockKind, val text: String)

enum class PromptKind { Story, Question, Facts, Photo, Test }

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

    /** Why a question wouldn't be sent right now, for example because the budget is used up. */
    fun refusal(): AiProblem? = null

    /** Ends with an [AiException] when something goes wrong, also in the middle. */
    fun write(prompt: Prompt, key: ApiKey): Flow<AiPiece>
}
