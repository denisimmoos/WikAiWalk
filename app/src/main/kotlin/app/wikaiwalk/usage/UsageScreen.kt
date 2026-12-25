package app.wikaiwalk.usage

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.wikaiwalk.R
import app.wikaiwalk.core.ai.AiService
import app.wikaiwalk.core.settings.GlobalSettings
import app.wikaiwalk.core.sights.CreditMeter
import app.wikaiwalk.core.usage.Budget
import app.wikaiwalk.core.usage.ExchangeRates
import app.wikaiwalk.core.usage.Money
import app.wikaiwalk.core.usage.Rates
import app.wikaiwalk.core.usage.Usage
import app.wikaiwalk.core.usage.limitOf
import app.wikaiwalk.core.usage.voiceCosts
import app.wikaiwalk.core.voice.CharacterMeter
import app.wikaiwalk.settings.SubScreen

/** What all services together have cost this month, and the way to the rest. */
@Composable
fun UsageSummary(usage: Usage, money: Money, onOpen: () -> Unit) {
    LaunchedEffect(Unit) { usage.refresh() }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.usage_costs), style = MaterialTheme.typography.titleMedium)
        Text(stringResource(R.string.usage_total, money.text(totalCosts(usage))))
        Button(onOpen) { Text(stringResource(R.string.usage_title)) }
    }
}

@Composable
private fun totalCosts(usage: Usage): Long {
    val characters by usage.characters.used.collectAsStateWithLifecycle()
    var sum = voiceCosts(characters)
    for (service in AiService.FOR_STORIES) {
        val costs by usage.ai(service).costs.used.collectAsStateWithLifecycle()
        sum += costs
    }
    return sum
}

/** Every service with its bar, budget and switch. Those without a key come last, in one line each. */
@Composable
fun UsageScreen(
    usage: Usage,
    global: GlobalSettings,
    exchange: ExchangeRates,
    hasKey: @Composable (AiService) -> Boolean,
    onChange: (GlobalSettings) -> Unit,
    onDone: () -> Unit,
) = SubScreen(stringResource(R.string.usage_title)) {
    val rates by exchange.rates.collectAsStateWithLifecycle()
    val money = remember(rates, global.currency) { Money(rates, global.currency) }
    LaunchedEffect(Unit) { usage.refresh() }
    Text(stringResource(R.string.usage_total, money.text(totalCosts(usage))), style = MaterialTheme.typography.titleMedium)
    CurrencySetting(global.currency, rates, exchange) { onChange(global.copy(currency = it)) }
    val (inUse, others) = AiService.entries.map { it to hasKey(it) }.partition { it.second }
    for ((service) in inUse) {
        HorizontalDivider()
        ServiceUsage(service, usage, global, rates, money, onChange)
    }
    if (others.isNotEmpty()) {
        HorizontalDivider()
        val names = mutableListOf<String>()
        for ((service) in others) names += serviceName(service)
        Text(stringResource(R.string.usage_no_key, names.joinToString()))
    }
    HorizontalDivider()
    Text(stringResource(R.string.usage_text), style = MaterialTheme.typography.bodySmall)
    Button(onDone) { Text(stringResource(R.string.done)) }
}

@Composable
private fun ServiceUsage(
    service: AiService,
    usage: Usage,
    global: GlobalSettings,
    rates: Rates?,
    money: Money,
    onChange: (GlobalSettings) -> Unit,
) = Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    val name = serviceName(service)
    val budget = global.budget(service)
    val limit = budget.limitOf(service, rates)
    Text(name, style = MaterialTheme.typography.titleMedium)
    val used = when (service) {
        AiService.GoogleVoice -> voiceUsage(usage, budget, money)
        AiService.Geoapify -> {
            val credits by usage.credits.used.collectAsStateWithLifecycle()
            Text(stringResource(R.string.usage_credits, credits, limit))
            credits
        }
        else -> aiUsage(service, usage, budget, money)
    }
    if (limit != Long.MAX_VALUE) {
        val description = stringResource(R.string.usage_bar, name)
        LinearProgressIndicator(
            progress = { if (limit <= 0) 1f else (used.toFloat() / limit).coerceIn(0f, 1f) },
            modifier = Modifier.fillMaxWidth().semantics { contentDescription = description },
        )
    }
    val isOn = service !in global.switchedOff
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(isOn, role = Role.Switch) {
            onChange(global.copy(switchedOff = if (it) global.switchedOff - service else global.switchedOff + service))
        },
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(stringResource(R.string.usage_switch, name), Modifier.weight(1f))
        Switch(checked = isOn, onCheckedChange = null)
    }
    if (!isOn) Text(stringResource(R.string.usage_off))
    BudgetSetting(service, name, budget, rates, money) {
        usage.alerts.onBudgetChanged(service)
        onChange(global.copy(budgets = global.budgets + (service to it)))
    }
}

@Composable
private fun aiUsage(service: AiService, usage: Usage, budget: Budget, money: Money): Long {
    val meters = usage.ai(service)
    val costs by meters.costs.used.collectAsStateWithLifecycle()
    val stories by meters.stories.used.collectAsStateWithLifecycle()
    val questions by meters.questions.used.collectAsStateWithLifecycle()
    Text(
        when {
            service == AiService.Own -> stringResource(R.string.usage_unknown)
            budget.amount == null -> stringResource(R.string.usage_month, money.text(costs))
            else -> stringResource(R.string.usage_month_of, money.text(costs), money.text(budget))
        },
    )
    Text(
        stringResource(
            R.string.usage_answers,
            pluralStringResource(R.plurals.usage_stories, stories.toInt(), stories.toInt()),
            pluralStringResource(R.plurals.usage_questions, questions.toInt(), questions.toInt()),
        ),
    )
    if (service == AiService.Gemini) Text(stringResource(R.string.usage_gemini), style = MaterialTheme.typography.bodySmall)
    return if (service == AiService.Own) stories + questions else costs
}

@Composable
private fun voiceUsage(usage: Usage, budget: Budget, money: Money): Long {
    val characters by usage.characters.used.collectAsStateWithLifecycle()
    Text(stringResource(R.string.usage_characters, characters, CharacterMeter.FREE))
    Text(
        if (budget.microDollars > 0) {
            stringResource(R.string.usage_month_of, money.text(voiceCosts(characters)), money.text(budget))
        } else {
            stringResource(R.string.usage_stays_free, CharacterMeter.LIMIT)
        },
    )
    return characters
}

@Composable
private fun BudgetSetting(
    service: AiService,
    name: String,
    budget: Budget,
    rates: Rates?,
    money: Money,
    onChange: (Budget) -> Unit,
) {
    var isOpen by rememberSaveable { mutableStateOf(false) }
    val isMoney = service != AiService.Own && service != AiService.Geoapify
    Text(
        when {
            budget.amount == null -> stringResource(R.string.budget_none)
            service == AiService.GoogleVoice && budget.microDollars <= 0 -> stringResource(R.string.budget_free)
            isMoney -> stringResource(R.string.budget_money, money.text(budget))
            service == AiService.Geoapify -> stringResource(R.string.budget_credits, budget.amount!!)
            else -> stringResource(R.string.budget_answers, budget.amount!!)
        },
    )
    val description = stringResource(R.string.budget_change_name, name)
    OutlinedButton({ isOpen = true }, Modifier.semantics { contentDescription = description }) {
        Text(stringResource(R.string.budget_change))
    }
    if (!isOpen) return
    BudgetDialog(
        title = description,
        label = when {
            isMoney -> stringResource(R.string.budget_label_money, money.currency)
            service == AiService.Geoapify -> stringResource(R.string.budget_label_credits)
            else -> stringResource(R.string.budget_label_answers)
        },
        help = when (service) {
            AiService.GoogleVoice -> stringResource(R.string.budget_help_google)
            AiService.Geoapify -> stringResource(R.string.budget_help_geoapify, CreditMeter.LIMIT)
            else -> null
        },
        start = if (budget.amount == null) "" else if (isMoney) money.plain(budget) else "${budget.amount}",
        read = { typed ->
            if (isMoney) {
                Money.hundredths(typed)?.let { Budget.money(it, money.currency, rates) }
            } else {
                typed.trim().toLongOrNull()?.takeIf { it >= 0 && (service != AiService.Geoapify || it <= CreditMeter.LIMIT) }?.let { Budget(it) }
            }
        },
        mayBeEndless = service in AiService.FOR_STORIES,
        onChoose = {
            isOpen = false
            onChange(it)
        },
        onCancel = { isOpen = false },
    )
}

@Composable
private fun CurrencySetting(currency: String, rates: Rates?, exchange: ExchangeRates, onChange: (String) -> Unit) {
    var isLoading by remember { mutableStateOf(false) }
    var tries by remember { mutableIntStateOf(0) }
    LaunchedEffect(currency, tries) {
        if (currency == Rates.DOLLAR) return@LaunchedEffect
        isLoading = true
        exchange.refresh()
        isLoading = false
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        CurrencyChoice(currency, onChange)
        if (currency == Rates.DOLLAR) return
        val rate = rates?.byCurrency?.get(currency)
        when {
            rate != null -> Text(
                stringResource(R.string.currency_rate, rate.perDollar, currency, dateText(rate.date), ExchangeRates.SOURCE),
                style = MaterialTheme.typography.bodySmall,
            )
            isLoading -> Text(stringResource(R.string.currency_loading))
            else -> {
                Text(stringResource(R.string.currency_missing))
                OutlinedButton({ tries++ }) { Text(stringResource(R.string.currency_again)) }
            }
        }
    }
}
