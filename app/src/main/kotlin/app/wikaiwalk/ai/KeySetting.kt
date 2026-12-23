package app.wikaiwalk.ai

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.text.input.TextObfuscationMode
import androidx.compose.foundation.text.input.clearText
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedSecureTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.wikaiwalk.R
import app.wikaiwalk.core.ai.KeyResult
import app.wikaiwalk.core.ai.KeyStatus
import app.wikaiwalk.settings.Confirmation

/** The global key when [profile] is null, otherwise the own key of that profile. Changes count at once. */
@Composable
fun KeySetting(model: KeysViewModel, profile: Long?) {
    val state by model.state.collectAsStateWithLifecycle()
    var isPasting by rememberSaveable { mutableStateOf(false) }
    var isRemoving by rememberSaveable { mutableStateOf(false) }
    val status = state.status(profile)
    val hasKey = status != KeyStatus.None
    val service = KeysViewModel.SERVICE.title

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        val shown = if (profile != null && !hasKey) {
            stringResource(R.string.setting_global, statusText(state.status(null)))
        } else {
            statusText(status)
        }
        Text(stringResource(R.string.key_current, service, shown))
        if (status == KeyStatus.Lost) Text(stringResource(R.string.key_lost_text))
        if (profile == null) Text(stringResource(R.string.key_text))
        val notice = state.notices[profile]
        if (notice != null) {
            Text(noticeText(notice, service), Modifier.semantics { liveRegion = LiveRegionMode.Polite })
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton({ isPasting = true }) {
                val text = if (hasKey) R.string.key_replace else if (profile == null) R.string.key_add else R.string.key_add_own
                Text(stringResource(text))
            }
            if (status is KeyStatus.Saved) {
                OutlinedButton({ model.test(profile) }, enabled = notice != KeyNotice.Testing) {
                    Text(stringResource(R.string.key_test))
                }
            }
            if (hasKey) OutlinedButton({ isRemoving = true }) { Text(stringResource(R.string.key_remove)) }
        }
    }

    if (isPasting) {
        fun close() {
            isPasting = false
            model.input.clearText()
        }
        AlertDialog(
            onDismissRequest = ::close,
            title = { Text(stringResource(R.string.key_paste_title, service)) },
            text = {
                OutlinedSecureTextField(
                    state = model.input,
                    label = { Text(stringResource(R.string.key_label)) },
                    supportingText = { Text(stringResource(R.string.key_paste_text)) },
                    textObfuscationMode = TextObfuscationMode.Hidden,
                )
            },
            confirmButton = {
                TextButton(
                    {
                        isPasting = false
                        model.save(profile)
                    },
                    enabled = model.input.text.isNotBlank(),
                ) { Text(stringResource(R.string.key_save)) }
            },
            dismissButton = { TextButton(::close) { Text(stringResource(R.string.cancel)) } },
        )
    }
    if (isRemoving) {
        Confirmation(
            stringResource(R.string.key_remove_title),
            stringResource(if (profile == null) R.string.key_remove_text else R.string.key_remove_own_text),
            stringResource(R.string.key_remove_yes),
            onYes = {
                isRemoving = false
                model.remove(profile)
            },
            onNo = { isRemoving = false },
        )
    }
}

@Composable
private fun statusText(status: KeyStatus) = when (status) {
    KeyStatus.None -> stringResource(R.string.key_none)
    KeyStatus.Lost -> stringResource(R.string.key_lost)
    is KeyStatus.Saved -> stringResource(R.string.key_ends_in, status.lastFour)
}

@Composable
private fun noticeText(notice: KeyNotice, service: String) = when (notice) {
    KeyNotice.Testing -> stringResource(R.string.key_testing)
    KeyNotice.NotAKey -> stringResource(R.string.key_not_a_key)
    KeyNotice.NotSaved -> stringResource(R.string.key_not_saved)
    is KeyNotice.Tested -> stringResource(
        when (notice.result) {
            KeyResult.Works -> R.string.key_works
            KeyResult.Refused -> R.string.key_refused
            KeyResult.NotAllowed -> R.string.key_not_allowed
            KeyResult.Unpaid -> R.string.key_unpaid
            KeyResult.TooManyRequests -> R.string.key_too_many
            KeyResult.ServiceDown -> R.string.key_service_down
            KeyResult.NoConnection -> R.string.key_no_connection
            KeyResult.Unclear -> R.string.key_unclear
        },
        service,
    )
}
