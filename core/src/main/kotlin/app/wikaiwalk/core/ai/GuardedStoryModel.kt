package app.wikaiwalk.core.ai

import app.wikaiwalk.core.WallClock
import app.wikaiwalk.core.storage.Meter
import app.wikaiwalk.core.storage.TextStore
import app.wikaiwalk.core.usage.AiMeters
import app.wikaiwalk.core.usage.Allowance
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import java.time.ZoneOffset

fun interface NetworkSource {
    /** False on Wi-Fi, and also without any connection. */
    fun isMobileData(): Boolean

    fun isConnected(): Boolean = true
}

/** What an AI has cost this month, in millionths of a dollar. */
class CostMeter(store: TextStore, clock: WallClock, service: AiService) :
    Meter(store, clock, fileOf(service), ZoneOffset.UTC, whenBroken = 0) {
    companion object {
        const val DOLLAR = 1_000_000L

        /** Older versions counted every AI together in this one. Claude was the usual one, so it keeps the number. */
        const val FILE = "ai-costs.json"

        private fun fileOf(service: AiService) = if (service == AiService.Claude) FILE else "ai-costs-$service.json"
    }
}

/**
 * Asks the AI only when the user's settings allow it. Every request goes through here, so nothing is
 * left out of the count.
 */
class GuardedStoryModel(
    private val model: StoryModel,
    private val meters: AiMeters,
    private val network: NetworkSource,
    private val allowance: Allowance,
    private val usesMobileData: () -> Boolean,
) : StoryModel by model {
    override fun write(prompt: Prompt, key: ApiKey): Flow<AiPiece> = flow {
        if (!allowance.isOn) throw AiException(AiProblem.SwitchedOff)
        if (!usesMobileData() && network.isMobileData()) throw AiException(AiProblem.OnlyWifi)
        val price = model.price
        // The real number comes with the end of the answer. When the answer is cut off, the guess stays,
        // because the part before is paid as well.
        val guess = price?.of(guess(prompt)) ?: 0
        val isAllowed = if (price != null) meters.costs.take(guess, allowance.limit) else meters.answers() < allowance.limit
        if (!isAllowed) {
            allowance.onBudgetReached()
            throw AiException(AiProblem.LimitReached)
        }
        val answers = when (prompt.kind) {
            PromptKind.Story -> meters.stories
            PromptKind.Question -> meters.questions
            // It is a part of a story. Only where answers are the budget, it counts by itself.
            PromptKind.Facts -> if (price == null) meters.questions else null
            PromptKind.Test -> null
        }
        answers?.take(1, Long.MAX_VALUE)
        var hasStarted = false
        try {
            model.write(prompt, key).collect { piece ->
                if (!hasStarted && price != null) allowance.onCosts()
                hasStarted = true
                if (piece is AiPiece.Done) {
                    if (price != null && piece.usage.tokensIn > 0) meters.costs.correct(guess, price.of(piece.usage))
                    // Better now than when the user taps the next place.
                    val isNextAllowed =
                        if (price != null) meters.costs.used.value + guess <= allowance.limit else meters.answers() < allowance.limit
                    if (!isNextAllowed) allowance.onBudgetReached()
                }
                emit(piece)
            }
        } catch (e: AiException) {
            if (!hasStarted && e.problem in FREE) {
                if (guess > 0) meters.costs.correct(guess, 0)
                answers?.correct(1, 0)
            }
            throw e
        }
    }

    private fun guess(prompt: Prompt) = Usage(
        (prompt.rules.length + prompt.material.length + prompt.task.length) / CHARACTERS_PER_TOKEN,
        USUAL_ANSWER,
    )

    private companion object {
        const val CHARACTERS_PER_TOKEN = 3
        const val USUAL_ANSWER = 1000

        /** Nothing was written, so nothing is paid. */
        val FREE = setOf(
            AiProblem.Refused, AiProblem.NotAllowed, AiProblem.Unpaid, AiProblem.TooManyRequests,
            AiProblem.ServiceDown, AiProblem.NoConnection, AiProblem.Unclear, AiProblem.NotFound, AiProblem.NotSetUp,
        )
    }
}
