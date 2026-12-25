package app.wikaiwalk.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import app.wikaiwalk.R
import app.wikaiwalk.core.settings.GlobalSettings

/** On which network the AI is asked. */
@Composable
fun NetworkSetting(global: GlobalSettings, onChange: (GlobalSettings) -> Unit) {
    Column {
        Choice(stringResource(R.string.data_all), global.usesMobileData) { onChange(global.copy(usesMobileData = true)) }
        Choice(stringResource(R.string.data_wifi), !global.usesMobileData) { onChange(global.copy(usesMobileData = false)) }
    }
}
