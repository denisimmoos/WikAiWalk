package app.wikaiwalk.voice

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberSliderState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.wikaiwalk.R
import app.wikaiwalk.core.voice.VoiceGender
import app.wikaiwalk.core.voice.VoiceSound
import app.wikaiwalk.settings.Choice
import kotlin.math.absoluteValue
import kotlin.math.roundToInt

/** Only Google says whether a voice is a woman or a man, so this is not there without its key. */
@Composable
fun GenderSetting(model: VoicesViewModel, own: VoiceGender?, global: VoiceGender?, isProfile: Boolean, onChange: (VoiceGender?) -> Unit) {
    val state by model.state.collectAsStateWithLifecycle()
    if (state.options.values.none { options -> options.any { it.speaker != null } }) return
    Column {
        Text(stringResource(R.string.gender_title), style = MaterialTheme.typography.titleMedium)
        val any = genderName(global)
        Choice(if (isProfile) stringResource(R.string.setting_global, any) else any, own == null) { onChange(null) }
        for (gender in VoiceGender.entries) Choice(genderName(gender), own == gender) { onChange(gender) }
    }
}

@Composable
private fun genderName(gender: VoiceGender?) = stringResource(
    when (gender) {
        null -> R.string.gender_any
        VoiceGender.Woman -> R.string.gender_woman
        VoiceGender.Man -> R.string.gender_man
    },
)

/** [own] is null when the global pitch counts. [voice] is the one to hear it with, null for the phone's choice. */
@Composable
fun PitchSetting(
    model: VoicesViewModel,
    language: String,
    voice: String?,
    speed: Float,
    own: Int?,
    global: Int = 0,
    onChange: (Int) -> Unit,
    onUseGlobal: (() -> Unit)? = null,
) {
    val state by model.state.collectAsStateWithLifecycle()
    val pitch = own ?: global
    val text = when {
        pitch == 0 -> stringResource(R.string.pitch_normal)
        pitch > 0 -> stringResource(R.string.pitch_higher, pitch)
        else -> stringResource(R.string.pitch_lower, pitch.absoluteValue)
    }
    DisposableEffect(language) { onDispose(model::silence) }
    Column {
        Text(if (own == null) stringResource(R.string.setting_global, text) else text)
        // The saved value counts, so the slider always follows it.
        val slider = rememberSliderState(
            value = pitch.toFloat(),
            steps = 2 * VoiceSound.MOST_PITCH - 1,
            trackRange = -VoiceSound.MOST_PITCH.toFloat()..VoiceSound.MOST_PITCH.toFloat(),
        )
        SideEffect { slider.value = pitch.toFloat() }
        Slider(
            state = slider,
            onValueChange = { if (it.roundToInt() != pitch) onChange(it.roundToInt()) },
            modifier = Modifier.semantics { contentDescription = text },
        )
        Text(stringResource(R.string.pitch_text), style = MaterialTheme.typography.bodySmall)
        FlowRow {
            TextButton({ model.listen(language, PITCH_LINE, voice, VoiceSound(speed, pitch)) }) { Text(stringResource(R.string.pitch_listen)) }
            if (own != null && onUseGlobal != null) {
                TextButton(onUseGlobal) { Text(stringResource(R.string.setting_use_global)) }
            }
        }
        SampleText(state.sample?.takeIf { it.language == language && it.line == PITCH_LINE })
    }
}

@Composable
internal fun SampleText(sample: Sample?) {
    if (sample?.state == SampleState.Preparing) Text(stringResource(R.string.voice_preparing))
    if (sample?.state == SampleState.Failed) Text(stringResource(R.string.voice_failed))
}

private const val PITCH_LINE = "pitch"
