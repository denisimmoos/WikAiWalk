package app.wikaiwalk.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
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
import app.wikaiwalk.core.ai.BlockKind
import app.wikaiwalk.core.ai.Prompt
import app.wikaiwalk.core.ai.StoryPrompt
import app.wikaiwalk.core.settings.AddressProblem
import app.wikaiwalk.core.settings.DataSource
import app.wikaiwalk.core.settings.GlobalSettings
import app.wikaiwalk.ui.BigButton
import app.wikaiwalk.ui.Brand
import app.wikaiwalk.ui.Message
import app.wikaiwalk.ui.Pill

@Composable
fun InstructionsScreen(text: String, profile: String, preview: () -> Prompt, onChange: (String) -> Unit, onSave: () -> Unit, onClose: () -> Unit) =
    SubScreen(
        stringResource(R.string.instructions_title),
        onClose,
        footer = { BigButton(stringResource(R.string.instructions_save), onSave, Modifier.fillMaxWidth(), enabled = text.isNotBlank()) },
    ) {
        var isShown by rememberSaveable { mutableStateOf(false) }
        Text(stringResource(R.string.instructions_text))
        OutlinedTextField(
            value = text,
            onValueChange = onChange,
            modifier = Modifier.fillMaxWidth(),
            label = { Text(stringResource(R.string.instructions_label)) },
            minLines = 6,
        )
        // Only fills the field, so closing the page still brings the own text back.
        OutlinedButton({ onChange(StoryPrompt.GLOBAL) }, enabled = text != StoryPrompt.GLOBAL) {
            Text(stringResource(R.string.instructions_reset))
        }
        TextButton({ isShown = !isShown }) {
            Text(stringResource(if (isShown) R.string.instructions_hide else R.string.instructions_show))
        }
        if (isShown) PromptBlocks(preview(), profile)
    }

/** The whole prompt for the chosen profile, one card for each building block, in the order the AI gets them. */
@Composable
fun PromptScreen(prompt: Prompt, profile: String, onClose: () -> Unit) = SubScreen(stringResource(R.string.prompt_title), onClose) {
    Text(stringResource(R.string.prompt_text, profile))
    PromptBlocks(prompt, profile)
}

@Composable
private fun PromptBlocks(prompt: Prompt, profile: String) = SelectionContainer {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        for (block in prompt.blocks) Block(blockTitle(block.kind, profile), block.text)
        Block(stringResource(R.string.prompt_article), prompt.material)
        Block(stringResource(R.string.prompt_task), prompt.task)
    }
}

@Composable
private fun Block(title: String, text: String) = Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium, color = Brand.Card) {
    Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), Arrangement.spacedBy(4.dp)) {
        Text(title, color = Brand.BlueText, style = MaterialTheme.typography.titleSmall)
        Text(text, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun blockTitle(kind: BlockKind, profile: String) = when (kind) {
    BlockKind.Instructions -> stringResource(R.string.instructions_title)
    BlockKind.Profile -> stringResource(R.string.prompt_profile, profile)
    BlockKind.Ages -> stringResource(R.string.ages_title)
    BlockKind.GroupSize -> stringResource(R.string.group_title)
    BlockKind.Place -> stringResource(R.string.prompt_place)
    BlockKind.Length -> stringResource(R.string.prompt_length)
    BlockKind.Rules -> stringResource(R.string.prompt_rules)
}

@Composable
fun SourcesSetting(
    addresses: Map<DataSource, AddressState>,
    onType: (DataSource, String) -> Unit,
    onSave: (DataSource) -> Unit,
    onReset: (DataSource) -> Unit,
) = Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
    Text(stringResource(R.string.sources_text))
    for ((source, state) in addresses) SourceSetting(source, state, { onType(source, it) }, { onSave(source) }, { onReset(source) })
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
    if (global.address(source) != source.usualAddress) Pill(usualAddressText(source), { onReset(source) })
}

@Composable
private fun usualAddressText(source: DataSource) =
    stringResource(if (source == DataSource.Wiki) R.string.sources_wiki_reset else R.string.sources_map_reset)
