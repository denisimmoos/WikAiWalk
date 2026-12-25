package app.wikaiwalk.ai

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.wikaiwalk.R
import app.wikaiwalk.core.ai.AiService
import app.wikaiwalk.core.settings.GlobalSettings
import app.wikaiwalk.settings.Choice

/** Which AI tells the stories. Its key is asked for below. */
@Composable
fun AiServiceSetting(global: GlobalSettings, modelName: String, onChange: (GlobalSettings) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.service_title), style = MaterialTheme.typography.titleMedium)
        Column {
            for (service in AiService.FOR_STORIES) {
                val name = if (service == AiService.Own) stringResource(R.string.service_own) else service.title
                Choice(name, service == global.aiService) { onChange(global.copy(aiService = service)) }
            }
        }
        if (global.aiService == AiService.Own) {
            OwnAi(global, onChange)
        } else {
            Text(stringResource(R.string.service_model, modelName))
        }
        Text(stringResource(R.string.service_text), style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun OwnAi(global: GlobalSettings, onChange: (GlobalSettings) -> Unit) {
    var address by rememberSaveable(global.ownAiAddress) { mutableStateOf(global.ownAiAddress) }
    var model by rememberSaveable(global.ownAiModel) { mutableStateOf(global.ownAiModel) }
    Text(stringResource(R.string.own_text))
    OutlinedTextField(
        value = address,
        onValueChange = { address = it },
        modifier = Modifier.fillMaxWidth(),
        label = { Text(stringResource(R.string.own_address)) },
        supportingText = { Text(stringResource(R.string.own_address_help)) },
    )
    OutlinedTextField(
        value = model,
        onValueChange = { model = it },
        modifier = Modifier.fillMaxWidth(),
        label = { Text(stringResource(R.string.own_model)) },
        singleLine = true,
    )
    val changed = global.copy(ownAiAddress = address.trim(), ownAiModel = model.trim())
    OutlinedButton({ onChange(changed) }, enabled = changed != global && address.isNotBlank() && model.isNotBlank()) {
        Text(stringResource(R.string.own_save))
    }
}
