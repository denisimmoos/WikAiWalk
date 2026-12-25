package app.wikaiwalk.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.wikaiwalk.R
import app.wikaiwalk.core.ai.CostMeter
import app.wikaiwalk.core.settings.GlobalSettings
import app.wikaiwalk.core.settings.Settings

/** How much the AI may cost in a month, and on which network it is asked. */
@Composable
fun CostSetting(global: GlobalSettings, costs: CostMeter, onChange: (GlobalSettings) -> Unit) {
    val used by costs.used.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { costs.refresh() }
    Column {
        Text(stringResource(R.string.cost_title), style = MaterialTheme.typography.titleMedium)
        Text(stringResource(R.string.cost_used, used.toDouble() / CostMeter.DOLLAR))
        for (dollars in Settings.AI_LIMITS) {
            val text = if (dollars == null) stringResource(R.string.cost_no_limit) else stringResource(R.string.cost_limit, dollars)
            Choice(text, global.aiLimitDollars == dollars) { onChange(global.copy(aiLimitDollars = dollars)) }
        }
        Text(stringResource(R.string.cost_text), style = MaterialTheme.typography.bodySmall)
    }
    Column {
        Text(stringResource(R.string.data_title), style = MaterialTheme.typography.titleMedium)
        Choice(stringResource(R.string.data_all), global.usesMobileData) { onChange(global.copy(usesMobileData = true)) }
        Choice(stringResource(R.string.data_wifi), !global.usesMobileData) { onChange(global.copy(usesMobileData = false)) }
    }
}
