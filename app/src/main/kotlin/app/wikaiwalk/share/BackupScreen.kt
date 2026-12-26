package app.wikaiwalk.share

import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.wikaiwalk.R
import app.wikaiwalk.core.share.BackupPlan
import app.wikaiwalk.core.share.BackupProblem
import app.wikaiwalk.settings.SubScreen
import app.wikaiwalk.settings.ValueLine
import app.wikaiwalk.ui.BigButton
import app.wikaiwalk.ui.Brand
import app.wikaiwalk.ui.Message
import app.wikaiwalk.ui.MessageAction
import app.wikaiwalk.ui.Pill
import app.wikaiwalk.ui.SmallText
import app.wikaiwalk.ui.momentText

class BackupActions(
    val onNow: () -> Unit,
    val onDaily: (Boolean) -> Unit,
    val onFolder: () -> Unit,
    val onKeep: (Int) -> Unit,
    val onPassword: () -> Unit,
    val onImport: () -> Unit,
    val onRepair: (BackupProblem) -> Unit,
)

@Composable
fun BackupScreen(plan: BackupPlan, isBusy: Boolean, actions: BackupActions, onClose: () -> Unit) =
    SubScreen(stringResource(R.string.backup_title), onClose, R.drawable.ic_save) {
        plan.problem?.let { BackupMessage(it, actions.onRepair) }
        SmallText(stringResource(R.string.backup_about))
        BigButton(
            stringResource(if (isBusy) R.string.backup_working else R.string.backup_now),
            actions.onNow,
            Modifier.fillMaxWidth(),
            Brand.Yellow,
            Brand.Navy,
            enabled = !isBusy,
        )
        SmallText(
            plan.lastMillis?.let { stringResource(R.string.backup_last, momentText(it).replaceFirstChar { letter -> letter.lowercase() }) } ?: stringResource(R.string.backup_none),
            Modifier.align(Alignment.CenterHorizontally).semantics { liveRegion = LiveRegionMode.Polite },
        )
        Surface(shape = MaterialTheme.shapes.medium, color = Brand.Card) {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                Row(
                    Modifier.fillMaxWidth().toggleable(plan.isDaily, enabled = !isBusy, role = Role.Switch, onValueChange = actions.onDaily).heightIn(min = 52.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(stringResource(R.string.backup_daily), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                    Switch(plan.isDaily, onCheckedChange = null, colors = SwitchDefaults.colors(checkedTrackColor = Brand.Green))
                }
                HorizontalDivider()
                ValueLine(
                    stringResource(R.string.backup_folder),
                    if (plan.folder == null) stringResource(R.string.backup_folder_none) else plan.folderName,
                    Modifier.clickable(enabled = !isBusy, role = Role.Button, onClick = actions.onFolder),
                )
                if (plan.isDaily) {
                    HorizontalDivider()
                    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                        Text(stringResource(R.string.backup_keep), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                        Step("−", R.string.backup_fewer, plan.keep > BackupPlan.KEEPS.first) { actions.onKeep(plan.keep - 1) }
                        Text(
                            plan.keep.toString(),
                            Modifier.widthIn(min = 24.dp).semantics { liveRegion = LiveRegionMode.Polite },
                            textAlign = TextAlign.Center,
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Step("+", R.string.backup_more, plan.keep < BackupPlan.KEEPS.last) { actions.onKeep(plan.keep + 1) }
                    }
                }
            }
        }
        Surface(shape = MaterialTheme.shapes.medium, color = Brand.Card) {
            ValueLine(
                stringResource(R.string.import_password),
                stringResource(if (plan.password == null) R.string.backup_not_set else R.string.backup_change),
                Modifier.clickable(enabled = !isBusy, role = Role.Button, onClick = actions.onPassword).padding(horizontal = 16.dp),
            )
        }
        BigButton(stringResource(R.string.backup_import), actions.onImport, Modifier.fillMaxWidth(), Brand.Bubble, Brand.Navy, enabled = !isBusy)
    }

@Composable
private fun Step(sign: String, @StringRes label: Int, isOn: Boolean, onClick: () -> Unit) {
    val description = stringResource(label)
    Pill(sign, onClick, Modifier.semantics { contentDescription = description }, isOn, Color.White)
}

/** Also on the start screen, because nobody looks at the backups every day. */
@Composable
fun BackupMessage(problem: BackupProblem, onRepair: (BackupProblem) -> Unit) = Message(
    stringResource(R.string.backup_failed_title),
    stringResource(textOf(problem)),
    MessageAction(stringResource(if (problem == BackupProblem.NoPassword) R.string.backup_password_title else R.string.backup_choose_folder)) { onRepair(problem) },
)

@StringRes
fun textOf(problem: BackupProblem): Int = when (problem) {
    BackupProblem.NoFolder -> R.string.backup_failed_folder
    BackupProblem.NotWritten -> R.string.backup_failed_write
    BackupProblem.NoPassword -> R.string.backup_failed_password
}
