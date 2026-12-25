package app.wikaiwalk.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.unit.dp
import app.wikaiwalk.R
import app.wikaiwalk.core.settings.GlobalSettings
import app.wikaiwalk.core.wiki.languageOfWiki
import app.wikaiwalk.core.wiki.offeredWikis
import java.util.Locale
import kotlin.math.min
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.map

/** Which Wikipedias are searched, and the country for a point where the app doesn't know it. */
@Composable
fun WikisSetting(global: GlobalSettings, onChange: (GlobalSettings) -> Unit) {
    val chosen = global.wikis
    var isChoosing by rememberSaveable { mutableStateOf(false) }
    Column {
        Text(stringResource(R.string.wikis_text), style = MaterialTheme.typography.bodySmall)
        Choice(stringResource(R.string.wikis_automatic), chosen == null) { onChange(global.copy(wikis = null)) }
        Choice(stringResource(R.string.wikis_own), chosen != null) {
            if (chosen == null) onChange(global.copy(wikis = emptyList()))
            isChoosing = true
        }
        if (chosen == null) {
            CountrySetting(global.country) { onChange(global.copy(country = it)) }
        } else {
            Text(if (chosen.isEmpty()) stringResource(R.string.wikis_none) else chosen.map(::wikiName).sorted().joinToString())
            OutlinedButton({ isChoosing = true }) { Text(stringResource(R.string.wikis_choose)) }
        }
    }
    if (!isChoosing || chosen == null) return
    val offered = remember { offeredWikis.sortedBy(::wikiName) }
    AlertDialog(
        onDismissRequest = { isChoosing = false },
        confirmButton = { TextButton({ isChoosing = false }) { Text(stringResource(R.string.done)) } },
        title = { Text(stringResource(R.string.wikis_choose)) },
        text = {
            LazyColumn {
                items(offered, key = { it }) { wiki ->
                    val isOn = wiki in chosen
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(isOn, role = Role.Checkbox) {
                            onChange(global.copy(wikis = if (isOn) chosen - wiki else chosen + wiki))
                        },
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(isOn, onCheckedChange = null)
                        Text(wikiName(wiki))
                    }
                }
            }
        },
    )
}

@Composable
private fun CountrySetting(country: String?, onChange: (String?) -> Unit) {
    var isOpen by rememberSaveable { mutableStateOf(false) }
    val none = stringResource(R.string.country_none)
    Text(stringResource(R.string.country_setting, country?.let(::countryName) ?: none))
    OutlinedButton({ isOpen = true }) { Text(stringResource(R.string.country_choose)) }
    if (!isOpen) return
    fun choose(code: String?) {
        isOpen = false
        onChange(code)
    }
    val offered = remember { Locale.getISOCountries().sortedBy(::countryName) }
    AlertDialog(
        onDismissRequest = { isOpen = false },
        confirmButton = { TextButton({ isOpen = false }) { Text(stringResource(R.string.cancel)) } },
        title = { Text(stringResource(R.string.country_choose)) },
        text = {
            LazyColumn {
                item { Choice(none, country == null) { choose(null) } }
                items(offered, key = { it }) { code -> Choice(countryName(code), code == country) { choose(code) } }
            }
        },
    )
}

private fun wikiName(wiki: String) = languageName(languageOfWiki(wiki))

private fun countryName(code: String): String = Locale.Builder().setRegion(code).build().displayCountry
