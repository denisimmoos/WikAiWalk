package app.wikaiwalk.ai

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import app.wikaiwalk.R
import app.wikaiwalk.core.ai.AiProblem

/** The reason in simple words, followed by what the service itself says. */
@Composable
fun problemText(problem: AiProblem, detail: String?, service: String): String {
    val reason = stringResource(
        when (problem) {
            AiProblem.NoKey -> R.string.ai_no_key
            AiProblem.KeyLost -> R.string.key_lost_text
            AiProblem.Refused -> R.string.key_refused
            AiProblem.NotAllowed -> R.string.key_not_allowed
            AiProblem.Unpaid -> R.string.key_unpaid
            AiProblem.TooManyRequests -> R.string.key_too_many
            AiProblem.ServiceDown -> R.string.key_service_down
            AiProblem.NoConnection -> R.string.ai_no_connection
            AiProblem.TooSlow -> R.string.ai_too_slow
            AiProblem.NoAnswer -> R.string.ai_no_answer
            AiProblem.Unclear -> R.string.ai_unclear
        },
        service,
    )
    return if (detail == null) reason else reason + " " + stringResource(R.string.ai_detail, service, detail)
}
