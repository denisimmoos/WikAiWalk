package app.wikaiwalk.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import app.wikaiwalk.R
import app.wikaiwalk.core.settings.GlobalSettings

/** On which network the AI is asked. */
@Composable
fun NetworkSetting(global: GlobalSettings, onChange: (GlobalSettings) -> Unit) {
    Column {
        Text(stringResource(R.string.data_title), style = MaterialTheme.typography.titleMedium)
        Choice(stringResource(R.string.data_all), global.usesMobileData) { onChange(global.copy(usesMobileData = true)) }
        Choice(stringResource(R.string.data_wifi), !global.usesMobileData) { onChange(global.copy(usesMobileData = false)) }
    }
}
