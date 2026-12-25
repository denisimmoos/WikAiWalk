package app.wikaiwalk.usage

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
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
import app.wikaiwalk.core.ai.Price
import app.wikaiwalk.core.search.SearchMeter
import app.wikaiwalk.core.settings.GlobalSettings
import app.wikaiwalk.core.sights.CreditMeter
import app.wikaiwalk.core.usage.Budget
import app.wikaiwalk.core.usage.ExchangeRates
import app.wikaiwalk.core.usage.MICRO_DOLLARS_PER_CHARACTER
import app.wikaiwalk.core.usage.Money
import app.wikaiwalk.core.usage.PRICES_CHECKED
import app.wikaiwalk.core.usage.Rates
import app.wikaiwalk.core.usage.Usage
import app.wikaiwalk.core.usage.limitOf
import app.wikaiwalk.core.usage.voiceCosts
import app.wikaiwalk.core.voice.CharacterMeter
import app.wikaiwalk.settings.SubScreen

/** The bars of the services in use, always with the chosen AI, and the way to the rest. */
@Composable
fun UsageSummary(usage: Usage, global: GlobalSettings, rates: Rates?, hasKey: @Composable (AiService) -> Boolean, onOpen: () -> Unit) {
    val money = remember(rates, global.currency) { Money(rates, global.currency) }
    LaunchedEffect(Unit) { usage.refresh() }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.usage_costs), style = MaterialTheme.typography.titleMedium)
        Text(stringResource(R.string.usage_total, money.text(totalCosts(usage))))
        for (service in AiService.entries) {
            if (!hasKey(service) && service != global.aiService) continue
            val budget = global.budget(service)
            val limit = budget.limitOf(service, rates)
            val used = usedOf(service, usage)
            Text(
                when (service) {
                    AiService.Own -> stringResource(R.string.usage_short_answers, serviceName(service), used)
                    AiService.GoogleVoice -> stringResource(R.string.usage_short_characters, serviceName(service), used, limit)
                    AiService.Geoapify -> stringResource(R.string.usage_short_credits, serviceName(service), used, limit)
                    AiService.Tavily -> stringResource(R.string.usage_short_searches, serviceName(service), used, limit)
                    else -> stringResource(
                        R.string.usage_short_money,
                        serviceName(service),
                        money.text(used),
                        if (budget.amount == null) stringResource(R.string.usage_short_endless) else money.text(budget),
                    )
                },
            )
            UsageBar(service, usage, limit)
        }
        Button(onOpen) { Text(stringResource(R.string.usage_title)) }
    }
}

/** How much of the budget is used, also as a number. */
@Composable
private fun UsageBar(service: AiService, usage: Usage, limit: Long) {
    val used = usedOf(service, usage)
    if (limit == Long.MAX_VALUE) {
        Text(stringResource(R.string.budget_none), style = MaterialTheme.typography.bodySmall)
        return
    }
    val part = if (limit <= 0) 1f else (used.toFloat() / limit).coerceIn(0f, 1f)
    val description = stringResource(R.string.usage_bar, serviceName(service))
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        LinearProgressIndicator(
            progress = { part },
            // With an outline, because an empty bar is hard to see in the dark theme.
            modifier = Modifier.weight(1f).border(1.dp, MaterialTheme.colorScheme.outline, CircleShape).padding(3.dp).height(12.dp)
                .semantics { contentDescription = description },
        )
        Text(stringResource(R.string.usage_percent, (part * 100).toInt()))
    }
}

/** In the unit of the service's budget. */
@Composable
private fun usedOf(service: AiService, usage: Usage): Long = when (service) {
    AiService.GoogleVoice -> usage.characters.used.collectAsStateWithLifecycle().value
    AiService.Tavily -> usage.searches.used.collectAsStateWithLifecycle().value
    AiService.Geoapify -> usage.credits.used.collectAsStateWithLifecycle().value
    AiService.Own -> usage.ai(service).let {
        it.stories.used.collectAsStateWithLifecycle().value + it.questions.used.collectAsStateWithLifecycle().value
    }
    else -> usage.ai(service).costs.used.collectAsStateWithLifecycle().value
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

/** Every service with its bar, prices, budget and switch. Those without a key come last. */
@Composable
fun UsageScreen(
    usage: Usage,
    global: GlobalSettings,
    exchange: ExchangeRates,
    hasKey: @Composable (AiService) -> Boolean,
    priceOf: (AiService) -> Price?,
    onChange: (GlobalSettings) -> Unit,
    onDone: () -> Unit,
) = SubScreen(stringResource(R.string.usage_title)) {
    val rates by exchange.rates.collectAsStateWithLifecycle()
    val money = remember(rates, global.currency) { Money(rates, global.currency) }
    LaunchedEffect(Unit) { usage.refresh() }
    Text(stringResource(R.string.usage_total, money.text(totalCosts(usage))), style = MaterialTheme.typography.titleMedium)
    CurrencySetting(global.currency, rates, exchange) { onChange(global.copy(currency = it)) }
    for ((service, isInUse) in AiService.entries.map { it to hasKey(it) }.sortedByDescending { it.second }) {
        HorizontalDivider()
        ServiceUsage(service, isInUse, priceOf(service), usage, global, rates, money, onChange)
    }
    HorizontalDivider()
    Text(stringResource(R.string.usage_text), style = MaterialTheme.typography.bodySmall)
    Button(onDone) { Text(stringResource(R.string.done)) }
}

@Composable
private fun ServiceUsage(
    service: AiService,
    isInUse: Boolean,
    price: Price?,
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
    UsageBar(service, usage, limit)
    if (!isInUse) Text(stringResource(R.string.usage_no_key))
    when (service) {
        AiService.GoogleVoice -> VoiceUsage(usage, budget, money)
        AiService.Tavily -> Text(stringResource(R.string.usage_searches, usedOf(service, usage), limit))
        AiService.Geoapify -> Text(stringResource(R.string.usage_credits, usedOf(service, usage), limit))
        else -> AiUsage(service, usage, budget, money)
    }
    Prices(service, price, money)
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
private fun AiUsage(service: AiService, usage: Usage, budget: Budget, money: Money) {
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
}

@Composable
private fun VoiceUsage(usage: Usage, budget: Budget, money: Money) {
    val characters by usage.characters.used.collectAsStateWithLifecycle()
    Text(stringResource(R.string.usage_characters, characters, CharacterMeter.FREE))
    Text(
        if (budget.microDollars > 0) {
            stringResource(R.string.usage_month_of, money.text(voiceCosts(characters)), money.text(budget))
        } else {
            stringResource(R.string.usage_stays_free, CharacterMeter.LIMIT)
        },
    )
}

/** What the service charges, in the chosen currency. */
@Composable
private fun Prices(service: AiService, price: Price?, money: Money) {
    val text = when {
        service == AiService.GoogleVoice -> stringResource(R.string.price_google, money.text(MICRO_DOLLARS_PER_CHARACTER * 1_000_000))
        service == AiService.Geoapify -> stringResource(R.string.price_geoapify)
        service == AiService.Tavily -> stringResource(R.string.price_tavily)
        price == null -> return
        else -> stringResource(
            R.string.price_ai,
            money.text(price.tokensIn * 1_000_000),
            money.text(price.tokensOut * 1_000_000),
            money.text(price.of(USUAL_STORY)),
        )
    }
    Text(text + " " + stringResource(R.string.price_date, service.site, dateText(PRICES_CHECKED)), style = MaterialTheme.typography.bodySmall)
}

/** A guess for a long article. A token is a piece of a word. */
private val USUAL_STORY = app.wikaiwalk.core.ai.Usage(tokensIn = 5000, tokensOut = 800)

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
    val isMoney = service != AiService.Own && service != AiService.Geoapify && service != AiService.Tavily
    /** What is free. */
    val most = when (service) {
        AiService.Geoapify -> CreditMeter.LIMIT
        AiService.Tavily -> SearchMeter.LIMIT
        else -> Long.MAX_VALUE
    }
    Text(
        when {
            budget.amount == null -> stringResource(R.string.budget_none)
            service == AiService.GoogleVoice && budget.microDollars <= 0 -> stringResource(R.string.budget_free)
            isMoney -> stringResource(R.string.budget_money, money.text(budget))
            service == AiService.Geoapify -> stringResource(R.string.budget_credits, budget.amount!!)
            service == AiService.Tavily -> stringResource(R.string.budget_searches, budget.amount!!)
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
            service == AiService.Tavily -> stringResource(R.string.budget_label_searches)
            else -> stringResource(R.string.budget_label_answers)
        },
        help = when (service) {
            AiService.GoogleVoice -> stringResource(R.string.budget_help_google)
            AiService.Geoapify, AiService.Tavily -> stringResource(R.string.budget_help_geoapify, most)
            else -> null
        },
        start = if (budget.amount == null) "" else if (isMoney) money.plain(budget) else "${budget.amount}",
        read = { typed ->
            if (isMoney) {
                Money.hundredths(typed)?.let { Budget.money(it, money.currency, rates) }
            } else {
                typed.trim().toLongOrNull()?.takeIf { it in 0..most }?.let { Budget(it) }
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
