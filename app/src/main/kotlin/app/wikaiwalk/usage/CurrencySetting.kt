package app.wikaiwalk.usage

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.wikaiwalk.R
import app.wikaiwalk.core.settings.namesOfCountry
import app.wikaiwalk.core.usage.Currencies
import app.wikaiwalk.core.usage.ExchangeRates
import app.wikaiwalk.core.usage.Rates
import app.wikaiwalk.settings.Choice
import app.wikaiwalk.settings.ChoiceField
import app.wikaiwalk.settings.SearchList
import app.wikaiwalk.settings.ValueLine
import app.wikaiwalk.ui.SmallText
import java.util.Currency
import java.util.Locale

/** The currency for all profiles. [automatic] is the one that the language and the phone give (Denis). */
@Composable
internal fun GlobalCurrency(own: String?, automatic: String, exchange: ExchangeRates, onChange: (String?) -> Unit) = Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    val usual = stringResource(R.string.currency_automatic, automatic)
    CurrencyLine(own, usual, stringResource(R.string.currency_automatic_text), isInherited = false, onChange)
    RateLine(own ?: automatic, exchange)
    SmallText(stringResource(R.string.currency_text))
}

/** The same in a profile, where [global] counts until the user chooses another one. */
@Composable
internal fun ProfileCurrency(own: String?, global: String, onChange: (String?) -> Unit) = Column {
    CurrencyLine(own, stringResource(R.string.setting_global, global), null, isInherited = own == null, onChange)
    if (own != null) TextButton({ onChange(null) }) { Text(stringResource(R.string.setting_use_global)) }
}

@Composable
private fun CurrencyLine(own: String?, elsewhere: String, about: String?, isInherited: Boolean, onChange: (String?) -> Unit) {
    var isOpen by rememberSaveable { mutableStateOf(false) }
    HorizontalDivider()
    ValueLine(stringResource(R.string.currency_title), own?.let(Currencies::title) ?: elsewhere, Modifier.clickable(role = Role.Button) { isOpen = true }, isInherited)
    if (isOpen) CurrencyDialog(own, elsewhere, about, onChange) { isOpen = false }
}

/** The same for the first start, in the form of a text field. */
@Composable
internal fun CurrencyField(own: String?, automatic: String, onChange: (String?) -> Unit) {
    var isOpen by rememberSaveable { mutableStateOf(false) }
    val usual = stringResource(R.string.currency_automatic, Currencies.title(automatic))
    ChoiceField(stringResource(R.string.currency_title), own?.let(Currencies::title) ?: usual) { isOpen = true }
    if (isOpen) CurrencyDialog(own, usual, stringResource(R.string.currency_automatic_text), onChange) { isOpen = false }
}

@Composable
private fun CurrencyDialog(own: String?, elsewhere: String, about: String?, onChange: (String?) -> Unit, onClose: () -> Unit) {
    fun choose(code: String?) {
        onClose()
        onChange(code)
    }
    AlertDialog(
        onDismissRequest = onClose,
        confirmButton = { TextButton(onClose) { Text(stringResource(R.string.cancel)) } },
        title = { Text(stringResource(R.string.currency_choose)) },
        text = {
            SearchList(
                Currencies.all, ::namesOfCurrency,
                first = {
                    Column {
                        Choice(elsewhere, own == null) { choose(null) }
                        if (about != null) SmallText(about, Modifier.padding(bottom = 8.dp))
                    }
                },
            ) { code -> Choice(Currencies.title(code), code == own) { choose(code) } }
        },
    )
}

/** In the language of the phone, in English, and by the countries where people pay with it. */
private fun namesOfCurrency(code: String): List<String> =
    Currency.getInstance(code).let { listOf(it.getDisplayName(Locale.getDefault()), it.getDisplayName(Locale.ENGLISH)) } + Currencies.countriesOf(code).flatMap { namesOfCountry(it) }

/** What a dollar costs, because the services charge in dollars. Nothing for the dollar itself. */
@Composable
internal fun RateLine(currency: String, exchange: ExchangeRates) {
    if (currency == Rates.DOLLAR) return
    val rates by exchange.rates.collectAsStateWithLifecycle()
    var isLoading by remember { mutableStateOf(false) }
    var tries by remember { mutableIntStateOf(0) }
    LaunchedEffect(currency, tries) {
        isLoading = true
        exchange.refresh(currency)
        isLoading = false
    }
    val rate = rates?.byCurrency?.get(currency)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        when {
            rate != null -> SmallText(stringResource(R.string.currency_rate, rate.perDollar, currency, dateText(rate.date), ExchangeRates.SOURCE))
            isLoading -> Text(stringResource(R.string.currency_loading))
            else -> {
                Text(stringResource(R.string.currency_missing))
                OutlinedButton({ tries++ }) { Text(stringResource(R.string.currency_again)) }
            }
        }
    }
}
