package app.wikaiwalk.settings

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.wikaiwalk.R
import app.wikaiwalk.ai.keyStatus
import app.wikaiwalk.core.AppVersion
import app.wikaiwalk.core.ai.AiService
import app.wikaiwalk.core.search.hostOf
import app.wikaiwalk.core.settings.GlobalSettings
import app.wikaiwalk.core.settings.Profile
import app.wikaiwalk.core.settings.UserSettings
import app.wikaiwalk.core.usage.Currencies
import app.wikaiwalk.legal.MinorsNotice
import app.wikaiwalk.search.ProfileSearchAddressSetting
import app.wikaiwalk.search.ProfileSearchSetting
import app.wikaiwalk.search.SearchAddressSetting
import app.wikaiwalk.ui.BigButton
import app.wikaiwalk.ui.Brand
import app.wikaiwalk.ui.Confirmation
import app.wikaiwalk.ui.SmallText
import app.wikaiwalk.usage.ProfileCurrency
import app.wikaiwalk.walk.TourLength
import app.wikaiwalk.walk.nameOf
import java.util.Locale

@Composable
fun ProfilesScreen(
    user: UserSettings,
    phoneLanguage: String,
    onChoose: (Profile) -> Unit,
    onEdit: (Profile) -> Unit,
    onCreate: () -> Unit,
    /** To clone it or share it. */
    onMenu: (Profile) -> Unit,
    onImport: () -> Unit,
    onShareAll: () -> Unit,
    onClose: () -> Unit,
) = SubScreen(stringResource(R.string.profiles_title), onClose, R.drawable.ic_profiles, Brand.Green, Brand.GreenSoft) {
    SmallText(stringResource(R.string.profiles_text))
    for (profile in user.profiles) {
        val isChosen = profile.id == user.chosen.id
        Surface(
            Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.medium,
            color = if (isChosen) Brand.BlueSoft else Color.White,
            contentColor = Brand.Text,
            border = if (isChosen) BorderStroke(2.dp, Brand.Blue) else BorderStroke(1.dp, Brand.Line),
        ) {
            Row(
                Modifier.combinedClickable(
                    role = Role.RadioButton,
                    // TalkBack offers it by this name.
                    onLongClickLabel = stringResource(R.string.profile_menu),
                    onLongClick = { onMenu(profile) },
                ) { onChoose(profile) }.semantics { selected = isChosen },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f).padding(start = 16.dp, top = 12.dp, bottom = 14.dp), Arrangement.spacedBy(4.dp)) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(profile.name, Modifier.alignByBaseline(), style = MaterialTheme.typography.titleMedium)
                        SmallText(languageName(profile.language ?: user.global.language ?: phoneLanguage), Modifier.alignByBaseline())
                    }
                    if (profile.words.isNotBlank()) {
                        Text(
                            profile.words,
                            color = Brand.SecondText,
                            overflow = TextOverflow.Ellipsis,
                            maxLines = 3,
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                }
                EditButton(profile.name) { onEdit(profile) }
            }
        }
    }
    NewProfileButton(onCreate, Modifier.fillMaxWidth())
    val shareAll: @Composable (Modifier) -> Unit = { ListButton(R.drawable.ic_share, R.string.share_all_short, onShareAll, it) }
    val import: @Composable (Modifier) -> Unit = { ListButton(R.drawable.ic_file, R.string.import_file, onImport, it) }
    if (LocalDensity.current.fontScale > 1.3f) {
        shareAll(Modifier.fillMaxWidth())
        import(Modifier.fillMaxWidth())
    } else {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            shareAll(Modifier.weight(1f))
            import(Modifier.weight(1f))
        }
    }
    MinorsNotice()
}

@Composable
private fun ListButton(@DrawableRes icon: Int, @StringRes text: Int, onClick: () -> Unit, modifier: Modifier) =
    Surface(onClick, modifier, shape = MaterialTheme.shapes.medium, color = Brand.Bubble, contentColor = Brand.Navy) {
        Row(
            Modifier.heightIn(min = 52.dp).padding(12.dp),
            Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
            Alignment.CenterVertically,
        ) {
            Icon(painterResource(icon), contentDescription = null, Modifier.size(20.dp))
            Text(stringResource(text), style = MaterialTheme.typography.titleMedium)
        }
    }

@Composable
private fun NewProfileButton(onCreate: () -> Unit, modifier: Modifier) = Surface(
    onCreate,
    modifier.drawBehind {
        val line = 1.5.dp.toPx()
        drawRoundRect(
            Brand.Blue,
            topLeft = Offset(line, line),
            size = Size(size.width - 2 * line, size.height - 2 * line),
            cornerRadius = CornerRadius(16.dp.toPx()),
            style = Stroke(line, pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 3.dp.toPx()))),
        )
    },
    shape = MaterialTheme.shapes.medium,
    color = Color.Transparent,
    contentColor = Brand.BlueText,
) {
    Box(Modifier.heightIn(min = 52.dp).padding(horizontal = 12.dp, vertical = 12.dp), contentAlignment = Alignment.Center) {
        Text(stringResource(R.string.profile_new), textAlign = TextAlign.Center, style = MaterialTheme.typography.titleMedium)
    }
}

/** Large, so that it is easy to hit while walking. */
@Composable
private fun EditButton(profile: String, onClick: () -> Unit) {
    val description = stringResource(R.string.profile_edit_name, profile)
    Column(
        Modifier.clip(MaterialTheme.shapes.medium).clickable(role = Role.Button, onClick = onClick).widthIn(min = 80.dp).padding(vertical = 12.dp)
            .clearAndSetSemantics {
                contentDescription = description
                role = Role.Button
                onClick { onClick(); true }
            },
        Arrangement.spacedBy(4.dp),
        Alignment.CenterHorizontally,
    ) {
        Box(Modifier.size(52.dp).background(Brand.Green, CircleShape), Alignment.Center) {
            Icon(painterResource(R.drawable.ic_current_profile), contentDescription = null, Modifier.size(26.dp), tint = Color.White)
        }
        Text(stringResource(R.string.profile_edit), color = Brand.Green, style = MaterialTheme.typography.titleSmall)
    }
}

/** The settings that a profile can have for itself. */
class ProfileParts(
    /** What the voice is called, or null when nobody knows. */
    val voiceName: @Composable (language: String) -> String?,
    val voice: @Composable (language: String) -> Unit,
    val keyStatus: @Composable () -> String,
    val key: @Composable () -> Unit,
)

@Composable
fun ProfileScreen(
    draft: Profile,
    global: GlobalSettings,
    phoneLanguage: String,
    /** The profile of now, and not another one from the list. */
    isCurrent: Boolean,
    onChange: (Profile) -> Unit,
    onSave: () -> Unit,
    onDelete: () -> Unit,
    onClose: () -> Unit,
    parts: ProfileParts,
) = SubScreen(
    title = stringResource(
        when {
            draft.id == Profile.NEW -> R.string.profile_new
            isCurrent -> R.string.profile_title
            else -> R.string.profile_other
        },
    ),
    onClose = onClose,
    icon = R.drawable.ic_current_profile,
    color = Brand.Green,
    softColor = Brand.GreenSoft,
    footer = { BigButton(stringResource(R.string.profile_save), onSave, Modifier.fillMaxWidth(), enabled = draft.name.isNotBlank()) },
) {
    var isAsking by rememberSaveable { mutableStateOf(false) }
    var open by rememberSaveable { mutableStateOf<Int?>(null) }

    @Composable
    fun row(@StringRes title: Int, value: String?, isInherited: Boolean, content: @Composable ColumnScope.() -> Unit) =
        SettingRow(stringResource(title), value, open == title, { open = title.takeIf { it != open } }, isInherited, content)

    @Composable
    fun inherited(value: String, own: Any?) = if (own == null) stringResource(R.string.setting_global, value) else value

    // Side by side, unless the letters are large.
    val name: @Composable (Modifier) -> Unit = { NamedField(stringResource(R.string.profile_name), draft.name, { onChange(draft.copy(name = it)) }, it) }
    val language: @Composable (Modifier) -> Unit = { modifier ->
        LanguageField(
            own = draft.language,
            elsewhere = stringResource(R.string.setting_global, languageName(global.language ?: phoneLanguage)),
            onChange = { onChange(draft.copy(language = it, voice = null)) }, // A voice speaks only one language.
            modifier = modifier,
        )
    }
    if (LocalDensity.current.fontScale > 1.3f) {
        name(Modifier)
        language(Modifier)
    } else {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            name(Modifier.weight(1f))
            language(Modifier.weight(1f))
        }
    }
    if (draft.name.isBlank()) SmallText(stringResource(R.string.profile_name_missing))
    NamedField(stringResource(R.string.profile_words), draft.words, { onChange(draft.copy(words = it)) }, minLines = 4)

    Surface(shape = MaterialTheme.shapes.medium, color = Brand.Card) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
            Text(stringResource(R.string.profile_own_title), style = MaterialTheme.typography.titleMedium)
            SmallText(stringResource(R.string.profile_own_text), Modifier.padding(bottom = 8.dp))
            val spoken = draft.language ?: global.language ?: phoneLanguage
            row(R.string.row_voice, parts.voiceName(spoken), draft.voiceFor(spoken) == null && draft.voiceGender == null) { parts.voice(spoken) }
            val speed = draft.speakingSpeed ?: global.speakingSpeed
            row(R.string.row_speed, inherited(stringResource(R.string.row_speed_value, speed), draft.speakingSpeed), draft.speakingSpeed == null) {
                SpeedButtons(speed) { onChange(draft.copy(speakingSpeed = it)) }
                if (draft.speakingSpeed != null) {
                    TextButton({ onChange(draft.copy(speakingSpeed = null)) }) { Text(stringResource(R.string.setting_use_global)) }
                }
            }
            row(R.string.row_length, inherited(lengthText(draft.storySeconds ?: global.storySeconds), draft.storySeconds), draft.storySeconds == null) {
                LengthSetting(draft.storySeconds, global.storySeconds, onChange = { onChange(draft.copy(storySeconds = it)) }) {
                    onChange(draft.copy(storySeconds = null))
                }
            }
            row(R.string.ages_title, inherited(stringResource(nameOf(draft.ages ?: global.ages)), draft.ages), draft.ages == null) {
                AgesSetting(draft.ages, global.ages, onChange = { onChange(draft.copy(ages = it)) }) { onChange(draft.copy(ages = null)) }
            }
            row(R.string.group_title, inherited(stringResource(nameOf(draft.groupSize ?: global.groupSize)), draft.groupSize), draft.groupSize == null) {
                GroupSizeSetting(draft.groupSize, global.groupSize, onChange = { onChange(draft.copy(groupSize = it)) }) { onChange(draft.copy(groupSize = null)) }
            }
            val minutes = draft.tourMinutes ?: global.tourMinutes
            val hasTour = draft.tourMinutes != null || draft.tourAddsMinutes != null
            row(R.string.row_tour, stringResource(R.string.tour_minutes, minutes).let { if (hasTour) it else stringResource(R.string.setting_global, it) }, !hasTour) {
                TourLength(minutes, draft.tourAddsMinutes ?: global.tourAddsMinutes, { onChange(draft.copy(tourMinutes = it)) }) { onChange(draft.copy(tourAddsMinutes = it)) }
                if (hasTour) TextButton({ onChange(draft.copy(tourMinutes = null, tourAddsMinutes = null)) }) { Text(stringResource(R.string.setting_use_global)) }
            }
            ProfileCurrency(draft.currency, global.currency ?: Currencies.usual(spoken, Locale.getDefault().country)) { onChange(draft.copy(currency = it)) }
            // The key belongs to the number that a profile gets when it is saved.
            row(R.string.row_key, if (draft.id == Profile.NEW) null else parts.keyStatus(), isInherited = true) {
                if (draft.id == Profile.NEW) SmallText(stringResource(R.string.key_save_first)) else parts.key()
            }
            val address = draft.searchAddress ?: global.searchAddress
            row(R.string.link_title, inherited(hostOf(address) ?: address, draft.searchAddress), draft.searchAddress == null) {
                ProfileSearchAddressSetting(draft.searchAddress, global.searchAddress) { onChange(draft.copy(searchAddress = it)) }
            }
            val searches = stringResource(if (draft.searchesInternet ?: global.searchesInternet) R.string.value_on else R.string.value_off)
            row(R.string.search_title, inherited(searches, draft.searchesInternet), draft.searchesInternet == null) {
                ProfileSearchSetting(draft.searchesInternet, global.searchesInternet) { onChange(draft.copy(searchesInternet = it)) }
            }
        }
    }
    MinorsNotice()
    if (draft.hasOwnValues) {
        TextButton({ onChange(draft.withoutOwnValues()) }) { Text(stringResource(R.string.profile_reset)) }
    }
    val original = draft.original
    if (original != null) {
        if (draft != original) TextButton({ onChange(original) }) { Text(stringResource(R.string.profile_original)) }
        SmallText(stringResource(R.string.profile_of_app))
    } else if (draft.id != Profile.NEW) {
        BigButton(
            stringResource(R.string.profile_delete),
            { isAsking = true },
            Modifier.fillMaxWidth(),
            color = Brand.RedSoft,
            textColor = Brand.RedText,
        )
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

/** For a text that is also used in the middle of a sentence. */
private fun String.capital() = replaceFirstChar { it.titlecase() }

/** What the rows of the global settings contain, and what they say about it. */
class SettingsParts(
    val usageBars: @Composable () -> Unit,
    val usage: @Composable () -> Unit,
    val currency: @Composable () -> Unit,
    val service: @Composable () -> Unit,
    val model: @Composable () -> Unit,
    val keyStatus: @Composable (AiService) -> String,
    val key: @Composable () -> Unit,
    val voiceName: @Composable (language: String) -> String?,
    val voice: @Composable () -> Unit,
    val pitch: @Composable () -> Unit,
    val google: @Composable () -> Unit,
    /** Null while it is not known. */
    val position: String?,
    val positionDetails: @Composable () -> Unit,
    val tour: @Composable () -> Unit,
    val vibration: @Composable () -> Unit,
    val sights: @Composable () -> Unit,
    val aiSearch: @Composable () -> Unit,
    val weather: @Composable () -> Unit,
    val country: @Composable () -> Unit,
    val sources: @Composable () -> Unit,
)

@Composable
fun SettingsScreen(
    version: AppVersion,
    global: GlobalSettings,
    phoneLanguage: String,
    openTopic: Page,
    openRow: SettingsRow?,
    onTopic: (Page) -> Unit,
    onRow: (SettingsRow) -> Unit,
    onChange: (GlobalSettings) -> Unit,
    onInstructions: () -> Unit,
    onPrompt: () -> Unit,
    onReset: () -> Unit,
    onBackup: () -> Unit,
    onAreas: () -> Unit,
    onGuidedStart: () -> Unit,
    onLegal: () -> Unit,
    onClose: () -> Unit,
    parts: SettingsParts,
) = SubScreen(stringResource(R.string.settings_title), onClose) {
    var isAsking by rememberSaveable { mutableStateOf(false) }

    @Composable
    fun topic(page: Page, @StringRes title: Int, @StringRes text: Int, summary: (@Composable () -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) =
        TopicCard(stringResource(title), stringResource(text), openTopic == page, { onTopic(page) }, summary, content)

    @Composable
    fun row(row: SettingsRow, @StringRes title: Int, value: String?, content: @Composable ColumnScope.() -> Unit) =
        SettingRow(stringResource(title), value, openRow == row, { onRow(row) }, content = content)

    SmallText(stringResource(R.string.settings_text))
    LinkCard(R.drawable.ic_save, stringResource(R.string.backup_title), stringResource(R.string.topic_backup_text), onBackup)
    LinkCard(R.drawable.ic_place, stringResource(R.string.areas_title), stringResource(R.string.topic_areas_text), onAreas)
    topic(Page.Usage, R.string.usage_title, R.string.topic_usage_text, summary = { if (openTopic != Page.Usage) parts.usageBars() }) { parts.usage() }
    topic(Page.CurrencySettings, R.string.currency_title, R.string.topic_currency_text) { parts.currency() }
    topic(Page.StorySettings, R.string.topic_story, R.string.topic_story_text) {
        row(SettingsRow.Service, R.string.row_service, global.aiService.title) { parts.service() }
        row(SettingsRow.Model, R.string.row_model, global.model(global.aiService).title) { parts.model() }
        row(SettingsRow.Key, R.string.row_key, parts.keyStatus(global.aiService).capital()) { parts.key() }
        row(SettingsRow.Ages, R.string.ages_title, stringResource(nameOf(global.ages))) {
            AgesSetting(global.ages, onChange = { onChange(global.copy(ages = it)) })
        }
        row(SettingsRow.GroupSize, R.string.group_title, stringResource(nameOf(global.groupSize))) {
            GroupSizeSetting(global.groupSize, onChange = { onChange(global.copy(groupSize = it)) })
        }
        row(SettingsRow.Length, R.string.row_length, lengthText(global.storySeconds)) {
            LengthSetting(global.storySeconds, onChange = { onChange(global.copy(storySeconds = it)) })
        }
        row(SettingsRow.Network, R.string.data_title, stringResource(if (global.usesMobileData) R.string.data_all else R.string.data_wifi)) {
            NetworkSetting(global, onChange)
        }
        row(SettingsRow.Fallback, R.string.setting_no_ai, stringResource(if (global.readsPlainArticle) R.string.row_plain else R.string.row_silent)) {
            Column {
                Choice(stringResource(R.string.setting_no_ai_plain), global.readsPlainArticle) { onChange(global.copy(readsPlainArticle = true)) }
                Choice(stringResource(R.string.setting_no_ai_silent), !global.readsPlainArticle) { onChange(global.copy(readsPlainArticle = false)) }
            }
        }
        HorizontalDivider()
        ValueLine(
            stringResource(R.string.instructions_title),
            stringResource(if (global.instructions == null) R.string.value_usual else R.string.value_own),
            Modifier.clickable(role = Role.Button, onClick = onInstructions),
        )
        HorizontalDivider()
        ValueLine(stringResource(R.string.prompt_title), stringResource(R.string.prompt_show), Modifier.clickable(role = Role.Button, onClick = onPrompt))
    }
    topic(Page.QuestionSettings, R.string.topic_questions, R.string.topic_questions_text) { AskWaitsSetting(global.askWaits) { onChange(global.copy(askWaits = it)) } }
    topic(Page.VoiceSettings, R.string.topic_voice, R.string.topic_voice_text) {
        row(SettingsRow.Voice, R.string.row_voice, parts.voiceName(global.language ?: phoneLanguage)?.capital()) { parts.voice() }
        row(SettingsRow.Speed, R.string.row_speed, stringResource(R.string.row_speed_value, global.speakingSpeed)) {
            SpeedButtons(global.speakingSpeed) { onChange(global.copy(speakingSpeed = it)) }
        }
        row(SettingsRow.Pitch, R.string.row_pitch, if (global.voicePitch == 0) stringResource(R.string.value_normal) else "%+d".format(global.voicePitch)) { parts.pitch() }
        row(SettingsRow.Google, R.string.key_name_google, parts.keyStatus(AiService.GoogleVoice).capital()) { parts.google() }
    }
    topic(Page.LanguageSettings, R.string.topic_languages, R.string.topic_languages_text) {
        LanguageRow(
            own = global.language,
            elsewhere = stringResource(R.string.setting_language_phone, languageName(phoneLanguage)),
            onChange = { onChange(global.copy(language = it)) },
        )
        row(SettingsRow.MapNames, R.string.map_names_title, mapLanguageText(global)) {
            MapLanguageSetting(global, onChange)
        }
        row(SettingsRow.Wikis, R.string.wikis_title, stringResource(if (global.wikis == null) R.string.value_automatic else R.string.value_own)) {
            WikisSetting(global, onChange)
        }
        row(SettingsRow.Translation, R.string.translation_title, null) {
            Text(stringResource(R.string.translation_about))
            SmallText(stringResource(R.string.translation_disclaimer))
        }
    }
    topic(Page.TourSettings, R.string.topic_tour, R.string.topic_tour_text) { parts.tour() }
    topic(Page.VibrationSettings, R.string.vibration_title, R.string.topic_vibration_text) { parts.vibration() }
    topic(Page.WeatherSettings, R.string.weather_title, R.string.topic_weather_text) { parts.weather() }
    topic(Page.PlacesSettings, R.string.topic_places, R.string.topic_places_text) {
        row(SettingsRow.Distances, R.string.distances_title, distancesName(global.distances)) { DistancesSetting(global.distances) { onChange(global.copy(distances = it)) } }
        row(SettingsRow.Position, R.string.location_position, parts.position ?: stringResource(R.string.value_unknown)) { parts.positionDetails() }
        row(SettingsRow.Sights, R.string.sights_title, parts.keyStatus(AiService.Geoapify).capital()) { parts.sights() }
        row(SettingsRow.WebSearch, R.string.link_title, hostOf(global.searchAddress)) {
            SearchAddressSetting(global.searchAddress) { onChange(global.copy(searchAddress = it)) }
        }
        row(SettingsRow.AiSearch, R.string.search_title, stringResource(if (global.searchesInternet) R.string.value_on else R.string.value_off)) { parts.aiSearch() }
    }
    topic(Page.CountrySettings, R.string.topic_country, R.string.topic_country_text) { parts.country() }
    topic(Page.Sources, R.string.sources_title, R.string.topic_sources_text) { parts.sources() }
    LinkCard(icon = null, stringResource(R.string.start_again), stringResource(R.string.start_again_text), onGuidedStart)
    BigButton(stringResource(R.string.settings_reset), { isAsking = true }, Modifier.fillMaxWidth(), color = Brand.RedSoft, textColor = Brand.RedText)
    LinkCard(icon = null, stringResource(R.string.legal_title), stringResource(R.string.legal_text), onLegal)
    SmallText(stringResource(R.string.app_name) + " · " + stringResource(R.string.version, version.label))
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
