package app.wikaiwalk.sights

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.wikaiwalk.R
import app.wikaiwalk.ai.KeySetting
import app.wikaiwalk.ai.KeysViewModel
import app.wikaiwalk.ai.problemText
import app.wikaiwalk.core.ai.AiProblem
import app.wikaiwalk.core.ai.AiService
import app.wikaiwalk.core.settings.GlobalSettings
import app.wikaiwalk.core.sights.HoursState
import app.wikaiwalk.core.sights.readableHours
import app.wikaiwalk.settings.SwitchRow
import app.wikaiwalk.ui.dateText
import app.wikaiwalk.ui.lengthText

/** The key for Geoapify, and what the app may ask without a tap. */
@Composable
fun SightsSetting(keys: KeysViewModel, global: GlobalSettings, onChange: (GlobalSettings) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        KeySetting(keys, profile = null)
        SwitchRow(stringResource(R.string.sights_small), global.showsSmallSights) { onChange(global.copy(showsSmallSights = it)) }
        Text(stringResource(R.string.sights_small_text, lengthText(10.0)), style = MaterialTheme.typography.bodySmall)
    }
}

/** On the card of a place. When there are no hours, it says why. */
@Composable
fun HoursSection(state: HoursState, onOpenSettings: () -> Unit) {
    if (state is HoursState.Known) {
        val hours = readableHours(state.hours).ifEmpty { listOf(state.hours) }
        Column {
            Text(stringResource(R.string.sights_hours, hours.joinToString("\n", prefix = if (hours.size > 1) "\n" else "")))
            Text(stringResource(R.string.sights_hours_source, dateText(state.seenAtMillis)), style = MaterialTheme.typography.bodySmall)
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
                state is HoursState.Unknown && !state.isPlaceFound -> stringResource(R.string.hours_not_found)
                else -> stringResource(R.string.hours_unknown)
            },
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodySmall,
        )
        if (isWithoutKey) TextButton(onOpenSettings) { Text(stringResource(R.string.hours_add_key)) }
    }
}
