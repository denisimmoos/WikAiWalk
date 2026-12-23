package app.wikaiwalk.log

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import app.wikaiwalk.R

@Composable
fun WalkLogSection(isOn: Boolean, exists: Boolean, onSwitch: (Boolean) -> Unit, onShare: () -> Unit, onDelete: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            Modifier.fillMaxWidth().toggleable(isOn, role = Role.Switch, onValueChange = onSwitch),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(stringResource(R.string.log_title))
            Switch(checked = isOn, onCheckedChange = null)
        }
        Text(stringResource(R.string.log_text))
        if (exists) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onShare) { Text(stringResource(R.string.log_share)) }
                OutlinedButton(onDelete) { Text(stringResource(R.string.log_delete)) }
            }
        }
    }
}
