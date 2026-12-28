package app.wikaiwalk.ai

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.res.stringResource
import app.wikaiwalk.R
import app.wikaiwalk.core.ai.AiModels
import app.wikaiwalk.core.ai.AiProblem
import app.wikaiwalk.core.ai.AiService
import app.wikaiwalk.ui.MessageAction

/** The reason in simple words, with places for the name and the site of the service. */
@StringRes
fun reason(problem: AiProblem): Int = when (problem) {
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
    AiProblem.NotFound -> R.string.ai_not_found
    AiProblem.LimitReached -> R.string.ai_limit_reached
    AiProblem.NotCounted -> R.string.ai_not_counted
    AiProblem.SwitchedOff -> R.string.ai_switched_off
    AiProblem.OnlyWifi -> R.string.ai_only_wifi
}

class AiMessageTexts(@param:StringRes val title: Int, @param:StringRes val text: Int)

/** What the problem means for the story. [isCut] is true when a part of it was already told. */
fun aiMessage(isCut: Boolean, readsPlainArticle: Boolean, isGuide: Boolean) = when {
    isCut -> AiMessageTexts(R.string.ai_cut_title, R.string.ai_cut_text)
    isGuide -> AiMessageTexts(R.string.guide_failed_title, R.string.guide_failed_text)
    readsPlainArticle -> AiMessageTexts(R.string.ai_plain_title, R.string.ai_plain_text)
    else -> AiMessageTexts(R.string.ai_silent_title, R.string.ai_silent_text)
}

/** The reason, followed by what the service itself says. */
@Composable
fun problemText(problem: AiProblem, detail: String?, service: AiService): String {
    val isGoogle = service == AiService.GoogleVoice
    val text = when {
        isGoogle && problem == AiProblem.NotAllowed -> R.string.google_not_allowed
        isGoogle && problem == AiProblem.Unpaid -> R.string.google_unpaid
        isGoogle && problem == AiProblem.NoAnswer -> R.string.google_no_answer
        isGoogle && problem == AiProblem.NoKey -> R.string.google_no_key
        service == AiService.Geoapify && problem == AiProblem.LimitReached -> R.string.geoapify_used_up
        service == AiService.Tavily && problem == AiProblem.LimitReached -> R.string.tavily_used_up
        service == AiService.OpenWeather && problem == AiProblem.LimitReached -> R.string.weather_used_up
        service == AiService.OpenWeather && problem == AiProblem.Refused -> R.string.weather_refused
        else -> reason(problem)
    }
    val reason = stringResource(text, service.title, service.site)
    val advice = if (problem == AiProblem.ServiceDown && AiModels.of(service).isNotEmpty()) stringResource(R.string.model_advice) else null
    return listOfNotNull(reason, detail?.let { stringResource(R.string.ai_detail, service.title, it) }, advice).joinToString(" ")
}

/** Where the user can do something about it, or null when only another try helps. */
@Composable
fun problemAction(problem: AiProblem, onOpenKey: () -> Unit, onOpenUsage: () -> Unit, onOpenSettings: () -> Unit): MessageAction? = when (problem) {
    AiProblem.NoKey, AiProblem.KeyLost, AiProblem.Refused, AiProblem.NotAllowed -> MessageAction(stringResource(R.string.ai_open_key), onOpenKey)
    AiProblem.LimitReached, AiProblem.SwitchedOff -> MessageAction(stringResource(R.string.usage_title), onOpenUsage)
    AiProblem.OnlyWifi, AiProblem.NotFound -> MessageAction(stringResource(R.string.ai_open_costs), onOpenSettings)
    else -> null
}
