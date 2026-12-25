package app.wikaiwalk.core.ai

import app.wikaiwalk.core.WallClock
import app.wikaiwalk.core.settings.Settings
import app.wikaiwalk.core.storage.MonthlyMeter
import app.wikaiwalk.core.storage.TextStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import java.time.ZoneOffset

fun interface NetworkSource {
    /** False on Wi-Fi, and also without any connection. */
    fun isMobileData(): Boolean
}

/** What the AI has cost this month, in millionths of a dollar. */
class CostMeter(store: TextStore, clock: WallClock) : MonthlyMeter(store, clock, FILE, ZoneOffset.UTC, whenBroken = 0) {
    companion object {
        const val FILE = "ai-costs.json"
        const val DOLLAR = 1_000_000L
    }
}

/**
 * Asks the AI only when the user's settings allow it. Every request goes through here, so nothing is
 * left out of the count.
 */
class GuardedStoryModel(
    private val model: StoryModel,
    private val meter: CostMeter,
    private val network: NetworkSource,
    private val settings: () -> Settings,
) : StoryModel by model {
    override fun write(prompt: Prompt, key: ApiKey): Flow<AiPiece> = flow {
        val settings = settings()
        if (!settings.usesMobileData && network.isMobileData()) throw AiException(AiProblem.OnlyWifi)
        // The real number comes with the end of the answer. When the answer is cut off, the guess stays,
        // because the part before is paid as well.
        val guess = cost(guess(prompt))
        val limit = settings.aiLimitDollars?.let { it * CostMeter.DOLLAR } ?: Long.MAX_VALUE
        if (!meter.take(guess, limit)) throw AiException(AiProblem.LimitReached)
        var hasStarted = false
        try {
            model.write(prompt, key).collect { piece ->
                hasStarted = true
                if (piece is AiPiece.Done) meter.correct(guess, cost(piece.usage))
                emit(piece)
            }
        } catch (e: AiException) {
            if (!hasStarted && e.problem in FREE) meter.correct(guess, 0)
            throw e
        }
    }

    /** A price in dollars for a million tokens is the same number in millionths of a dollar for one. */
    private fun cost(usage: Usage) = usage.tokensIn * price.tokensIn + usage.tokensOut * price.tokensOut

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
            AiProblem.ServiceDown, AiProblem.NoConnection, AiProblem.Unclear,
        )
    }
}
