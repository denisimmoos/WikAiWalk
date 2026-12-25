package app.wikaiwalk.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.wikaiwalk.R
import app.wikaiwalk.core.ai.Prompt
import app.wikaiwalk.core.ai.StoryPrompt
import app.wikaiwalk.core.settings.AddressProblem
import app.wikaiwalk.core.settings.DataSource
import app.wikaiwalk.core.settings.GlobalSettings
import app.wikaiwalk.ui.Message

@Composable
fun InstructionsScreen(text: String, preview: () -> Prompt, onChange: (String) -> Unit, onSave: () -> Unit, onCancel: () -> Unit) =
    SubScreen(stringResource(R.string.instructions_title)) {
        var isShown by rememberSaveable { mutableStateOf(false) }
        Text(stringResource(R.string.instructions_text))
        OutlinedTextField(
            value = text,
            onValueChange = onChange,
            modifier = Modifier.fillMaxWidth(),
            label = { Text(stringResource(R.string.instructions_label)) },
            minLines = 6,
        )
        // Only fills the field, so "Cancel" still brings the own text back.
        OutlinedButton({ onChange(StoryPrompt.GLOBAL) }, enabled = text != StoryPrompt.GLOBAL) {
            Text(stringResource(R.string.instructions_reset))
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onSave, enabled = text.isNotBlank()) { Text(stringResource(R.string.profile_save)) }
            OutlinedButton(onCancel) { Text(stringResource(R.string.cancel)) }
        }
        TextButton({ isShown = !isShown }) {
            Text(stringResource(if (isShown) R.string.instructions_hide else R.string.instructions_show))
        }
        if (isShown) {
            val prompt = preview()
            SelectionContainer {
                Text(listOf(prompt.rules, prompt.material, prompt.task).joinToString("\n\n"), style = MaterialTheme.typography.bodySmall)
            }
        }
    }

@Composable
fun SourcesScreen(
    addresses: Map<DataSource, AddressState>,
    onType: (DataSource, String) -> Unit,
    onSave: (DataSource) -> Unit,
    onReset: (DataSource) -> Unit,
    onDone: () -> Unit,
) = SubScreen(stringResource(R.string.sources_title)) {
    Text(stringResource(R.string.sources_text))
    for ((source, state) in addresses) SourceSetting(source, state, { onType(source, it) }, { onSave(source) }, { onReset(source) })
    Button(onDone) { Text(stringResource(R.string.done)) }
}

@Composable
private fun SourceSetting(source: DataSource, state: AddressState, onType: (String) -> Unit, onSave: () -> Unit, onReset: () -> Unit) {
    val isWiki = source == DataSource.Wiki
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
            value = state.text,
            onValueChange = onType,
            modifier = Modifier.fillMaxWidth(),
            label = { Text(stringResource(if (isWiki) R.string.sources_wiki else R.string.sources_map)) },
            supportingText = { Text(stringResource(if (isWiki) R.string.sources_wiki_help else R.string.sources_map_help)) },
        )
        if (state.isChecking) Text(stringResource(R.string.sources_checking))
        if (state.isSaved) Text(stringResource(R.string.sources_saved))
        state.problem?.let {
            Message(
                stringResource(R.string.sources_not_saved),
                stringResource(
                    when (it) {
                        AddressProblem.NotAnAddress -> R.string.sources_not_an_address
                        AddressProblem.PlaceholderMissing -> R.string.sources_placeholder
                        AddressProblem.NoConnection -> R.string.sources_no_connection
                        AddressProblem.Busy -> R.string.sources_busy
                        AddressProblem.WrongAnswer -> R.string.sources_wrong_answer
                    },
                ),
            )
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onSave, enabled = !state.isChecking) { Text(stringResource(R.string.sources_save)) }
            OutlinedButton(onReset) { Text(usualAddressText(source)) }
        }
    }
}

/** Only there when the user has set another address, which may be the reason for a failure. */
@Composable
fun UsualAddressButton(global: GlobalSettings, source: DataSource, onReset: (DataSource) -> Unit) {
    if (global.address(source) != source.usualAddress) OutlinedButton({ onReset(source) }) { Text(usualAddressText(source)) }
}

@Composable
private fun usualAddressText(source: DataSource) =
    stringResource(if (source == DataSource.Wiki) R.string.sources_wiki_reset else R.string.sources_map_reset)
