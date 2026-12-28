package app.wikaiwalk.usage

import android.content.res.Resources
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import app.wikaiwalk.R
import app.wikaiwalk.core.ai.AiService
import app.wikaiwalk.core.usage.AlertKind
import app.wikaiwalk.core.usage.Budget
import app.wikaiwalk.core.usage.Money
import app.wikaiwalk.core.usage.UsageAlert

@StringRes
private fun nameOf(service: AiService): Int? = when (service) {
    AiService.GoogleVoice -> R.string.google_title
    AiService.Geoapify -> R.string.usage_geoapify
    AiService.Tavily -> R.string.usage_tavily
    AiService.OpenWeather -> R.string.usage_weather
    else -> null
}

@Composable
fun serviceName(service: AiService): String = nameOf(service)?.let { stringResource(it) } ?: service.title

data class AlertText(val title: String, val text: String)

/** The same words on the screen and in a notification. */
fun Resources.alertText(alert: UsageAlert, budget: Budget, money: Money): AlertText {
    val name = nameOf(alert.service)?.let(::getString) ?: alert.service.title
    if (alert.kind == AlertKind.BudgetReached) {
        val text = when (alert.service) {
            AiService.GoogleVoice -> R.string.alert_budget_google
            AiService.Geoapify -> R.string.alert_budget_geoapify
            AiService.Tavily -> R.string.alert_budget_tavily
            AiService.OpenWeather -> R.string.alert_budget_weather
            else -> R.string.alert_budget_ai
        }
        return AlertText(getString(R.string.alert_budget_title, name), getString(text))
    }
    val start = getString(if (alert.service == AiService.GoogleVoice) R.string.alert_costs_google else R.string.alert_costs_ai, name)
    val end = if (budget.amount == null) getString(R.string.alert_costs_endless) else getString(R.string.alert_costs_budget, money.text(budget))
    return AlertText(getString(R.string.alert_costs_title, name), "$start $end")
}
