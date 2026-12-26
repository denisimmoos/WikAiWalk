package app.wikaiwalk.ai

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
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
import app.wikaiwalk.core.ai.AiModel
import app.wikaiwalk.core.ai.AiModels
import app.wikaiwalk.core.ai.AiService
import app.wikaiwalk.core.ai.ModelNote
import app.wikaiwalk.core.settings.GlobalSettings
import app.wikaiwalk.core.usage.Money
import app.wikaiwalk.settings.Choice
import app.wikaiwalk.ui.SmallText
import app.wikaiwalk.usage.USUAL_STORY

/** Which model of the chosen AI tells the stories, and what it costs. */
@Composable
fun ModelSetting(global: GlobalSettings, money: Money, onChange: (GlobalSettings) -> Unit) {
    val service = global.aiService
    val chosen = global.model(service)
    val models = AiModels.of(service)
    var isTyping by rememberSaveable(service) { mutableStateOf(chosen !in models) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.model_text), style = MaterialTheme.typography.bodySmall)
        Column {
            for (model in models) {
                Choice(model.title, !isTyping && model == chosen) {
                    isTyping = false
                    onChange(global.withModel(service, model.id))
                }
                Column(Modifier.padding(start = 32.dp, bottom = 8.dp)) { SmallText(about(model, money)) }
            }
            Choice(stringResource(R.string.model_other), isTyping) { isTyping = true }
        }
        if (isTyping) OtherModel(service, chosen.id.takeIf { chosen !in models }.orEmpty()) { onChange(global.withModel(service, it)) }
    }
}

@Composable
private fun about(model: AiModel, money: Money): String {
    val note = when (model.note) {
        ModelNote.Usual -> stringResource(R.string.model_usual)
        ModelNote.Strongest -> stringResource(R.string.model_strongest)
        ModelNote.Balanced -> stringResource(R.string.model_balanced)
        ModelNote.Cheapest -> stringResource(R.string.model_cheapest)
        ModelNote.Newest -> stringResource(R.string.model_newest)
        null -> null
    }
    val price = stringResource(R.string.model_price, money.text(model.price.of(USUAL_STORY)))
    val billing = if (model.needsBilling) stringResource(R.string.model_billing) else null
    return listOfNotNull(note, price, billing).joinToString(" ")
}

/** For a model that is newer than the app. */
@Composable
private fun OtherModel(service: AiService, saved: String, onSave: (String) -> Unit) {
    var typed by rememberSaveable(service, saved) { mutableStateOf(saved) }
    val name = typed.trim()
    OutlinedTextField(
        value = typed,
        onValueChange = { typed = it },
        modifier = Modifier.fillMaxWidth(),
        label = { Text(stringResource(R.string.own_model)) },
        supportingText = { Text(stringResource(R.string.model_other_help, service.title)) },
        singleLine = true,
    )
    OutlinedButton({ onSave(name) }, enabled = name.isNotEmpty() && name != saved) { Text(stringResource(R.string.model_save)) }
}
