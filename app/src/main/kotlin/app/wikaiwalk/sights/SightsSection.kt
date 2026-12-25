package app.wikaiwalk.sights

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.wikaiwalk.R
import app.wikaiwalk.ai.KeySetting
import app.wikaiwalk.ai.KeysViewModel
import app.wikaiwalk.core.sights.CreditMeter
import app.wikaiwalk.core.sights.Sight
import app.wikaiwalk.core.sights.readableHours
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/** The key for Geoapify, and how much of the free amount is used. */
@Composable
fun SightsSetting(keys: KeysViewModel, credits: CreditMeter, onOpenGuide: () -> Unit) {
    val used by credits.used.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { credits.refresh() }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.sights_title), style = MaterialTheme.typography.titleMedium)
        KeySetting(keys, profile = null)
        OutlinedButton(onOpenGuide) { Text(stringResource(R.string.sights_guide)) }
        Text(stringResource(R.string.sights_used, used, CreditMeter.LIMIT))
    }
}

/** On the card of a place. Nothing is shown when nothing is known. */
@Composable
fun SightDetails(sight: Sight) {
    val hours = sight.openingHours?.let(::readableHours)?.ifEmpty { null } ?: return
    val locale = LocalConfiguration.current.locales[0]
    val date = Instant.ofEpochMilli(sight.seenAtMillis).atZone(ZoneId.systemDefault())
        .format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale))
    Column {
        Text(stringResource(R.string.sights_hours, hours.joinToString("\n", prefix = if (hours.size > 1) "\n" else "")))
        Text(stringResource(R.string.sights_hours_source, date), style = MaterialTheme.typography.bodySmall)
    }
}
