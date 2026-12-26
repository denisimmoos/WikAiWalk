package app.wikaiwalk.ai

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.wikaiwalk.R
import app.wikaiwalk.core.ai.AiService
import app.wikaiwalk.core.settings.GlobalSettings
import app.wikaiwalk.settings.Choice

/** Which AI tells the stories. Its key is asked for below. */
@Composable
fun AiServiceSetting(global: GlobalSettings, onChange: (GlobalSettings) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Column {
            for (service in AiService.FOR_STORIES) {
                Choice(service.title, service == global.aiService) { onChange(global.copy(aiService = service)) }
            }
        }
        KeyGuide(global.aiService)
        Text(stringResource(R.string.service_text), style = MaterialTheme.typography.bodySmall)
    }
}
