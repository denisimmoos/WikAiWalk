package app.wikaiwalk.ai

import android.util.Log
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
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.wikaiwalk.R
import app.wikaiwalk.core.ai.AiService
import app.wikaiwalk.core.ai.KeyStatus
import app.wikaiwalk.ui.Confirmation
import kotlinx.coroutines.cancel
import java.util.Locale

/** The global key when [profile] is null, otherwise the own key of that profile. Changes count at once. */
@Composable
fun KeySetting(model: KeysViewModel, profile: Long?) {
    val state by model.state.collectAsStateWithLifecycle()
    var isPasting by rememberSaveable { mutableStateOf(false) }
    var isRemoving by rememberSaveable { mutableStateOf(false) }
    val status = state.status(profile)
    val hasKey = status != KeyStatus.None
    val service = model.service
    val name = if (service == AiService.GoogleVoice) stringResource(R.string.key_name_google) else stringResource(R.string.key_name, service.title)

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        val shown = if (profile != null && !hasKey) {
            stringResource(R.string.setting_global, statusText(state.status(null)))
        } else {
            statusText(status)
        }
        Text(stringResource(R.string.key_current, name, shown))
        if (status == KeyStatus.Lost) Text(stringResource(R.string.key_lost_text))
        if (profile == null) {
            val text = when (service) {
                AiService.GoogleVoice -> R.string.key_google_text
                AiService.Gemini -> R.string.key_gemini_text
                AiService.DeepSeek -> R.string.key_deepseek_text
                AiService.Own -> R.string.key_own_text
                AiService.Geoapify -> R.string.key_geoapify_text
                AiService.Tavily -> R.string.key_tavily_text
                else -> R.string.key_text
            }
            Text(stringResource(text, service.site))
        }
        if (profile == null && service in AiService.FOR_STORIES) KeyGuide(service)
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
            title = { Text(stringResource(R.string.key_paste_title, name)) },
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
            stringResource(
                when {
                    service == AiService.GoogleVoice -> R.string.key_remove_google_text
                    service == AiService.Geoapify -> R.string.key_remove_geoapify_text
                    service == AiService.Tavily -> R.string.key_remove_tavily_text
                    profile == null -> R.string.key_remove_text
                    else -> R.string.key_remove_own_text
                },
            ),
            stringResource(R.string.key_remove_yes),
            onYes = {
                isRemoving = false
                model.remove(profile)
            },
            onNo = { isRemoving = false },
        )
    }
}

/** Opens the steps to a key for an AI. They stand in the repository, so they can change without a new version of the app. */
@Composable
fun KeyGuide(service: AiService) {
    val browser = LocalUriHandler.current
    val name = if (service == AiService.Own) stringResource(R.string.service_own) else service.title
    OutlinedButton({
        try {
            browser.openUri(guideOf(service))
        } catch (e: IllegalArgumentException) {
            Log.w("KeyGuide", "This phone has no browser", e)
        }
    }) { Text(stringResource(R.string.key_guide, name)) }
}

private fun guideOf(service: AiService): String {
    val name = if (service == AiService.Own) "OWN_AI" else service.title.uppercase(Locale.ROOT)
    return "https://github.com/denisimmoos/WikAiWalk/blob/main/docs/KEY_$name.md"
}

/** The end of the key that counts, for a line of the settings. */
@Composable
fun keyStatus(model: KeysViewModel, profile: Long?): String {
    val state by model.state.collectAsStateWithLifecycle()
    val own = state.status(profile)
    return if (profile != null && own == KeyStatus.None) stringResource(R.string.setting_global, statusText(state.status(null))) else statusText(own)
}

@Composable
private fun statusText(status: KeyStatus) = when (status) {
    KeyStatus.None -> stringResource(R.string.key_none)
    KeyStatus.Lost -> stringResource(R.string.key_lost)
    is KeyStatus.Saved -> stringResource(R.string.key_ends_in, status.lastFour)
}

@Composable
private fun noticeText(notice: KeyNotice, service: AiService) = when (notice) {
    KeyNotice.Testing -> stringResource(R.string.key_testing)
    KeyNotice.NotAKey -> stringResource(R.string.key_not_a_key)
    KeyNotice.NotSaved -> stringResource(R.string.key_not_saved)
    is KeyNotice.Tested ->
        if (notice.problem == null) {
            stringResource(
                when (service) {
                    AiService.GoogleVoice -> R.string.key_google_works
                    AiService.Geoapify -> R.string.key_geoapify_works
                    AiService.Tavily -> R.string.key_tavily_works
                    else -> R.string.key_works
                },
            )
        } else {
            problemText(notice.problem, notice.detail, service)
        }
}
