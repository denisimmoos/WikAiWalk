package app.wikaiwalk.voice

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.wikaiwalk.R
import app.wikaiwalk.core.voice.VoiceGender
import app.wikaiwalk.core.voice.VoiceOption
import app.wikaiwalk.core.voice.VoiceSound
import app.wikaiwalk.core.voice.of
import app.wikaiwalk.core.voice.usual
import app.wikaiwalk.settings.Choice
import app.wikaiwalk.settings.languageName
import java.util.Locale

/**
 * The voice for one language, with a sample of each. [own] is null when another value counts. That is the
 * global one, [global], when [isInherited], and else the usual voice of the [gender] or the choice of the phone.
 */
@Composable
fun VoiceSetting(
    model: VoicesViewModel,
    language: String,
    own: String?,
    global: String?,
    isInherited: Boolean,
    gender: VoiceGender?,
    sound: VoiceSound,
    onChange: (String?) -> Unit,
    onMore: () -> Unit,
) {
    val state by model.state.collectAsStateWithLifecycle()
    var isOpen by rememberSaveable(language) { mutableStateOf(false) }
    LaunchedEffect(language) { model.load(language) }
    val options = state.options[language]

    @Composable
    fun name(voice: String?): String = nameOf(options, voice, gender)

    val elsewhere = if (isInherited) stringResource(R.string.setting_global, name(global)) else name(null)
    val languageName = languageName(language)
    Column {
        Text(stringResource(R.string.voice_current, languageName, if (own == null) elsewhere else name(own)))
        OutlinedButton({ isOpen = !isOpen }) {
            Text(if (isOpen) stringResource(R.string.voice_close) else stringResource(R.string.voice_choose, languageName))
        }
        if (!isOpen) return@Column
        DisposableEffect(language) { onDispose(model::silence) }
        Text(stringResource(R.string.voice_text))

        @Composable
        fun line(name: String, voice: String?, heard: String?) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Choice(name, own == voice, Modifier.weight(1f)) { onChange(voice) }
                val description = stringResource(R.string.voice_listen_to, name)
                TextButton({ model.listen(language, voice, heard ?: options?.usual(gender), sound) }, Modifier.semantics { contentDescription = description }) {
                    Text(stringResource(R.string.voice_listen))
                }
            }
            SampleText(state.sample?.takeIf { it.language == language && it.line == voice })
        }
        // Google's usual voice is also in the list under its name.
        val isNamed = !isInherited && options?.usual(gender) != null
        line(if (isNamed) stringResource(R.string.voice_usual, elsewhere) else elsewhere, null, if (isInherited) global else null)
        options?.of(gender)?.forEach { line(voiceName(options, it), it.name, it.name) }
        if (options == null) Text(stringResource(R.string.voice_loading))
        if (options?.isEmpty() == true) Text(stringResource(R.string.voice_none))
        OutlinedButton(onMore) { Text(stringResource(R.string.voice_more)) }
    }
}

@Composable
private fun nameOf(options: List<VoiceOption>?, voice: String?, gender: VoiceGender?, isShort: Boolean = false): String {
    val all = options.orEmpty()
    // Without it, for example after it was removed from the phone, the phone chooses.
    val option = all.firstOrNull { it.name == (voice ?: all.usual(gender)) } ?: return stringResource(R.string.voice_automatic)
    return voiceName(all, option, isShort)
}

/** For a line of the settings. */
@Composable
fun shortVoiceName(model: VoicesViewModel, language: String, voice: String?, gender: VoiceGender?): String {
    val state by model.state.collectAsStateWithLifecycle()
    LaunchedEffect(language) { model.load(language) }
    return nameOf(state.options[language], voice, gender, isShort = true)
}

/** Android gives the phone's voices only technical names, so they get a number. */
@Composable
private fun voiceName(all: List<VoiceOption>, option: VoiceOption, isShort: Boolean = false): String {
    option.speaker?.let {
        return stringResource(if (it.gender == VoiceGender.Woman) R.string.voice_google_woman else R.string.voice_google_man, it.name)
    }
    val number = all.filter { it.speaker == null }.indexOf(option) + 1
    if (isShort) return stringResource(R.string.voice_number, number)
    val quality = when {
        option.quality >= VERY_HIGH -> R.string.voice_quality_best
        option.quality >= HIGH -> R.string.voice_quality_high
        option.quality >= NORMAL -> R.string.voice_quality_normal
        else -> R.string.voice_quality_low
    }
    val country = if (option.country.isEmpty()) null else Locale.Builder().setRegion(option.country).build().displayCountry
    return listOfNotNull(
        stringResource(R.string.voice_number, number),
        country,
        stringResource(quality),
        stringResource(if (option.needsInternet) R.string.voice_online else R.string.voice_on_phone),
    ).joinToString()
}

private const val VERY_HIGH = android.speech.tts.Voice.QUALITY_VERY_HIGH
private const val HIGH = android.speech.tts.Voice.QUALITY_HIGH
private const val NORMAL = android.speech.tts.Voice.QUALITY_NORMAL
