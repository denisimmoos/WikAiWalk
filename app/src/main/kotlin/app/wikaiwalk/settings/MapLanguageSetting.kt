package app.wikaiwalk.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.wikaiwalk.R
import app.wikaiwalk.core.map.LanguageMap
import app.wikaiwalk.core.settings.GlobalSettings
import app.wikaiwalk.core.wiki.offeredLanguages
import app.wikaiwalk.ui.SmallText

/** The choice in a few words. */
@Composable
fun mapLanguageText(global: GlobalSettings): String = when (val language = global.mapLanguage) {
    null -> stringResource(if (global.showsMapPictures) R.string.map_names_pictures else R.string.map_names_signs)
    GlobalSettings.PROFILE_LANGUAGE -> stringResource(R.string.map_names_profile)
    else -> languageName(language)
}

/** In which language the names on the map are. Every choice is free. */
@Composable
fun MapLanguageSetting(global: GlobalSettings, onChange: (GlobalSettings) -> Unit) {
    var isOpen by rememberSaveable { mutableStateOf(false) }
    val own = global.mapLanguage?.takeIf { it != GlobalSettings.PROFILE_LANGUAGE }
    fun choose(language: String?) = onChange(global.copy(mapLanguage = language))
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Column {
            Choice(stringResource(R.string.map_names_signs), global.mapLanguage == null && !global.showsMapPictures) { onChange(global.withMapPictures(false)) }
            Choice(stringResource(R.string.map_names_profile), global.mapLanguage == GlobalSettings.PROFILE_LANGUAGE) { choose(GlobalSettings.PROFILE_LANGUAGE) }
            Choice(own?.let { stringResource(R.string.map_names_chosen, languageName(it)) } ?: stringResource(R.string.map_names_other), own != null) { isOpen = true }
            Choice(stringResource(R.string.map_names_pictures), global.showsMapPictures) { onChange(global.withMapPictures(true)) }
        }
        SmallText(stringResource(R.string.map_names_text))
    }
    if (isOpen) {
        LanguageDialog(own, elsewhere = null, ::choose, offered = offeredLanguages.filter { it in LanguageMap.LANGUAGES }) { isOpen = false }
    }
}
