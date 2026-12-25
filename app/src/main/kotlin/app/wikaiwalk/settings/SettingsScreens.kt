package app.wikaiwalk.settings

import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.wikaiwalk.R
import app.wikaiwalk.core.AppVersion
import app.wikaiwalk.core.settings.GlobalSettings
import app.wikaiwalk.core.settings.Profile
import app.wikaiwalk.core.settings.UserSettings
import app.wikaiwalk.search.ProfileSearchAddressSetting
import app.wikaiwalk.search.ProfileSearchSetting

/** The part of the start screen that leads to the profiles. */
@Composable
fun ProfileSection(chosen: Profile, onChange: () -> Unit) {
    Column {
        Text(stringResource(R.string.profile_current, chosen.name), style = MaterialTheme.typography.titleMedium)
        OutlinedButton(onChange) { Text(stringResource(R.string.profile_change)) }
    }
}

@Composable
fun ProfilesScreen(
    user: UserSettings,
    onChoose: (Long) -> Unit,
    onEdit: (Profile) -> Unit,
    onCreate: () -> Unit,
    onDone: () -> Unit,
) = SubScreen(stringResource(R.string.profiles_title)) {
    Text(stringResource(R.string.profiles_text))
    for (profile in user.profiles) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Choice(profile.name, profile.id == user.chosen.id, Modifier.weight(1f)) { onChoose(profile.id) }
            val description = stringResource(R.string.profile_edit_name, profile.name)
            TextButton({ onEdit(profile) }, Modifier.semantics { contentDescription = description }) {
                Text(stringResource(R.string.profile_edit))
            }
        }
    }
    OutlinedButton(onCreate) { Text(stringResource(R.string.profile_new)) }
    Button(onDone) { Text(stringResource(R.string.done)) }
}

@Composable
fun ProfileScreen(
    draft: Profile,
    global: GlobalSettings,
    phoneLanguage: String,
    canDelete: Boolean,
    onChange: (Profile) -> Unit,
    onSave: () -> Unit,
    onDelete: () -> Unit,
    onCancel: () -> Unit,
    voice: @Composable (language: String) -> Unit,
    key: @Composable () -> Unit,
) = SubScreen(stringResource(if (draft.id == Profile.NEW) R.string.profile_new else R.string.profile_title)) {
    var isAsking by rememberSaveable { mutableStateOf(false) }
    OutlinedTextField(
        value = draft.name,
        onValueChange = { onChange(draft.copy(name = it)) },
        modifier = Modifier.fillMaxWidth(),
        label = { Text(stringResource(R.string.profile_name)) },
        singleLine = true,
    )
    OutlinedTextField(
        value = draft.words,
        onValueChange = { onChange(draft.copy(words = it)) },
        modifier = Modifier.fillMaxWidth(),
        label = { Text(stringResource(R.string.profile_words)) },
        supportingText = { Text(stringResource(R.string.profile_words_later)) },
        minLines = 3,
    )
    Text(stringResource(R.string.profile_own_title), style = MaterialTheme.typography.titleMedium)
    Text(stringResource(R.string.profile_own_text))
    LanguageSetting(
        own = draft.language,
        elsewhere = stringResource(R.string.setting_global, languageName(global.language ?: phoneLanguage)),
        onChange = { onChange(draft.copy(language = it, voice = null)) }, // A voice speaks only one language.
    )
    voice(draft.language ?: global.language ?: phoneLanguage)
    Column {
        val speed = draft.speakingSpeed ?: global.speakingSpeed
        val text = stringResource(R.string.setting_speed, speed)
        Text(if (draft.speakingSpeed == null) stringResource(R.string.setting_global, text) else text)
        SpeedButtons(speed) { onChange(draft.copy(speakingSpeed = it)) }
        if (draft.speakingSpeed != null) {
            TextButton({ onChange(draft.copy(speakingSpeed = null)) }) { Text(stringResource(R.string.setting_use_global)) }
        }
    }
    LengthSetting(draft.storySeconds, global.storySeconds, onChange = { onChange(draft.copy(storySeconds = it)) }) {
        onChange(draft.copy(storySeconds = null))
    }
    ProfileSearchAddressSetting(draft.searchAddress, global.searchAddress) { onChange(draft.copy(searchAddress = it)) }
    ProfileSearchSetting(draft.searchesInternet, global.searchesInternet) { onChange(draft.copy(searchesInternet = it)) }
    OutlinedButton({ onChange(draft.withoutOwnValues()) }, enabled = draft.hasOwnValues) {
        Text(stringResource(R.string.profile_reset))
    }
    // The key belongs to the number that a profile gets when it is saved.
    if (draft.id == Profile.NEW) Text(stringResource(R.string.key_save_first)) else key()
    if (draft.name.isBlank()) Text(stringResource(R.string.profile_name_missing))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onSave, enabled = draft.name.isNotBlank()) { Text(stringResource(R.string.profile_save)) }
        OutlinedButton(onCancel) { Text(stringResource(R.string.cancel)) }
    }
    if (draft.id != Profile.NEW) {
        TextButton({ isAsking = true }, enabled = canDelete) { Text(stringResource(R.string.profile_delete)) }
        if (!canDelete) Text(stringResource(R.string.profile_last))
    }
    if (isAsking) {
        Confirmation(
            stringResource(R.string.profile_delete_title, draft.name),
            stringResource(R.string.profile_delete_text),
            stringResource(R.string.profile_delete_yes),
            onYes = {
                isAsking = false
                onDelete()
            },
            onNo = { isAsking = false },
        )
    }
}

/** What stands in the list of the global settings, in this order. */
private val TOPICS = listOf(
    Topic(Page.AiSettings, R.string.topic_ai, R.string.topic_ai_text),
    Topic(Page.VoiceSettings, R.string.topic_voice, R.string.topic_voice_text),
    Topic(Page.StorySettings, R.string.topic_story, R.string.topic_story_text),
    Topic(Page.PlacesSettings, R.string.topic_places, R.string.topic_places_text),
    Topic(Page.SearchSettings, R.string.topic_search, R.string.topic_search_text),
    Topic(Page.Sources, R.string.sources_title, R.string.topic_sources_text),
)

private class Topic(val page: Page, @param:StringRes val title: Int, @param:StringRes val text: Int)

@Composable
fun SettingsScreen(
    version: AppVersion,
    onOpen: (Page) -> Unit,
    onReset: () -> Unit,
    onDone: () -> Unit,
    usage: @Composable () -> Unit,
) = SubScreen(stringResource(R.string.settings_title)) {
    var isAsking by rememberSaveable { mutableStateOf(false) }
    Text(stringResource(R.string.version, version.label), style = MaterialTheme.typography.bodySmall)
    usage()
    Column {
        Text(stringResource(R.string.settings_topics), style = MaterialTheme.typography.titleMedium)
        Text(stringResource(R.string.settings_text))
        for (topic in TOPICS) {
            HorizontalDivider()
            ListItem(
                modifier = Modifier.clickable(role = Role.Button) { onOpen(topic.page) },
                supportingContent = { Text(stringResource(topic.text)) },
            ) { Text(stringResource(topic.title)) }
        }
        HorizontalDivider()
    }
    OutlinedButton({ isAsking = true }) { Text(stringResource(R.string.settings_reset)) }
    Button(onDone) { Text(stringResource(R.string.done)) }
    if (isAsking) {
        Confirmation(
            stringResource(R.string.settings_reset_title),
            stringResource(R.string.settings_reset_text),
            stringResource(R.string.settings_reset_yes),
            onYes = {
                isAsking = false
                onReset()
            },
            onNo = { isAsking = false },
        )
    }
}

@Composable
fun SubScreen(title: String, content: @Composable ColumnScope.() -> Unit) {
    Scaffold { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(title, style = MaterialTheme.typography.headlineMedium)
            content()
        }
    }
}
