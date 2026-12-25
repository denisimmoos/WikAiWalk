package app.wikaiwalk.settings

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import app.wikaiwalk.R
import app.wikaiwalk.core.settings.GlobalSettings

/** One topic of the global settings. A change counts at once. */
@Composable
fun TopicScreen(@StringRes title: Int, onDone: () -> Unit, content: @Composable ColumnScope.() -> Unit) = SubScreen(stringResource(title)) {
    content()
    Button(onDone) { Text(stringResource(R.string.done)) }
}

@Composable
fun AiSettingsScreen(
    global: GlobalSettings,
    onChange: (GlobalSettings) -> Unit,
    onInstructions: () -> Unit,
    onDone: () -> Unit,
    service: @Composable () -> Unit,
) = TopicScreen(R.string.topic_ai, onDone) {
    service()
    NetworkSetting(global, onChange)
    Column {
        Text(stringResource(R.string.setting_no_ai), style = MaterialTheme.typography.titleMedium)
        Choice(stringResource(R.string.setting_no_ai_plain), global.readsPlainArticle) { onChange(global.copy(readsPlainArticle = true)) }
        Choice(stringResource(R.string.setting_no_ai_silent), !global.readsPlainArticle) { onChange(global.copy(readsPlainArticle = false)) }
    }
    OutlinedButton(onInstructions) { Text(stringResource(R.string.instructions_title)) }
}

@Composable
fun VoiceSettingsScreen(
    global: GlobalSettings,
    onChange: (GlobalSettings) -> Unit,
    onDone: () -> Unit,
    voice: @Composable () -> Unit,
    google: @Composable () -> Unit,
) = TopicScreen(R.string.topic_voice, onDone) {
    Column {
        Text(stringResource(R.string.setting_speed, global.speakingSpeed))
        SpeedButtons(global.speakingSpeed) { onChange(global.copy(speakingSpeed = it)) }
    }
    voice()
    google()
}

@Composable
fun StorySettingsScreen(global: GlobalSettings, phoneLanguage: String, onChange: (GlobalSettings) -> Unit, onDone: () -> Unit) =
    TopicScreen(R.string.topic_story, onDone) {
        LanguageSetting(
            own = global.language,
            elsewhere = stringResource(R.string.setting_language_phone, languageName(phoneLanguage)),
            onChange = { onChange(global.copy(language = it)) },
        )
        LengthSetting(global.storySeconds, onChange = { onChange(global.copy(storySeconds = it)) })
    }
