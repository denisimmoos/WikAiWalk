package app.wikaiwalk.sights

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.wikaiwalk.R
import app.wikaiwalk.ai.KeySetting
import app.wikaiwalk.ai.KeysViewModel
import app.wikaiwalk.ai.problemText
import app.wikaiwalk.core.ai.AiProblem
import app.wikaiwalk.core.ai.AiService
import app.wikaiwalk.core.sights.HoursState
import app.wikaiwalk.core.sights.readableHours
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/** The key for Geoapify. */
@Composable
fun SightsSetting(keys: KeysViewModel, onOpenGuide: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.sights_title), style = MaterialTheme.typography.titleMedium)
        KeySetting(keys, profile = null)
        OutlinedButton(onOpenGuide) { Text(stringResource(R.string.sights_guide)) }
    }
}

/** On the card of a place. When there are no hours, it says why. */
@Composable
fun HoursSection(state: HoursState, onOpenSettings: () -> Unit) {
    if (state is HoursState.Known) {
        val hours = readableHours(state.hours).ifEmpty { listOf(state.hours) }
        val locale = LocalConfiguration.current.locales[0]
        val date = Instant.ofEpochMilli(state.seenAtMillis).atZone(ZoneId.systemDefault())
            .format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale))
        Column {
            Text(stringResource(R.string.sights_hours, hours.joinToString("\n", prefix = if (hours.size > 1) "\n" else "")))
            Text(stringResource(R.string.sights_hours_source, date), style = MaterialTheme.typography.bodySmall)
        }
        return
    }
    val isWithoutKey = state is HoursState.Failed && state.problem == AiProblem.NoKey
    Column {
        Text(
            when {
                state is HoursState.Asking -> stringResource(R.string.hours_asking)
                isWithoutKey -> stringResource(R.string.hours_no_key)
                state is HoursState.Failed ->
                    stringResource(R.string.hours_failed) + " " + problemText(state.problem, state.detail, AiService.Geoapify)
                else -> stringResource(R.string.hours_unknown)
            },
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodySmall,
        )
        if (isWithoutKey) TextButton(onOpenSettings) { Text(stringResource(R.string.hours_add_key)) }
    }
}
