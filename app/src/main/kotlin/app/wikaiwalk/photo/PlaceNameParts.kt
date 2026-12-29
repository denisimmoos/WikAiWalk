package app.wikaiwalk.photo

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.wikaiwalk.R
import app.wikaiwalk.core.places.OwnNames
import app.wikaiwalk.settings.NamedField
import app.wikaiwalk.ui.BigButton
import app.wikaiwalk.ui.Brand
import app.wikaiwalk.ui.ChoiceCard
import app.wikaiwalk.ui.InfoBox
import app.wikaiwalk.ui.Pill
import app.wikaiwalk.ui.TitledSheet
import app.wikaiwalk.ui.name

/** OpenStreetMap has another name. The user has the last word, and is asked only once for each place. */
@Composable
fun NewNameHint(title: String, newName: String, onName: (String) -> Unit, modifier: Modifier = Modifier) =
    Surface(modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite }, shape = MaterialTheme.shapes.medium, color = Brand.YellowSoft, contentColor = Brand.Text) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), Arrangement.spacedBy(12.dp)) {
            Icon(painterResource(R.drawable.ic_info), contentDescription = null, Modifier.size(24.dp), tint = Brand.Navy)
            Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) {
                Text(stringResource(R.string.name_new), style = MaterialTheme.typography.titleSmall)
                Text(stringResource(R.string.name_new_text, newName), style = MaterialTheme.typography.bodyMedium)
                FlowRow(Modifier.padding(top = 4.dp), Arrangement.spacedBy(8.dp), Arrangement.spacedBy(4.dp)) {
                    Pill(stringResource(R.string.name_use), { onName(newName) }, color = Brand.Yellow)
                    Pill(stringResource(R.string.name_keep, title), { onName(title) }, color = Color.White)
                }
            }
        }
    }

@Composable
fun NameSheet(sheet: PhotoSheet.Name, onSave: (String) -> Unit, onClose: () -> Unit) {
    val article = sheet.article
    val now = article.name()
    var name by rememberSaveable(article.key) { mutableStateOf(now) }
    TitledSheet(stringResource(R.string.name_change), onClose) {
        NamedField(stringResource(R.string.name_field), name, { name = it.take(OwnNames.LONGEST) })
        // The title is always there, so that it can come back.
        if (sheet.found != null || now != article.title) {
            Text(stringResource(R.string.name_found), Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)
            sheet.found?.let { ChoiceCard(it, stringResource(R.string.name_from_map), name.trim() == it) { name = it } }
            ChoiceCard(article.title, stringResource(if (article.facts == null) R.string.name_from_wikipedia else R.string.name_from_map), name.trim() == article.title) { name = article.title }
        }
        InfoBox(R.drawable.ic_place, stringResource(R.string.name_everywhere), stringResource(R.string.name_everywhere_text), Brand.Card, Brand.Navy)
        BigButton(stringResource(R.string.name_save), { onSave(name) }, Modifier.fillMaxWidth(), Brand.Yellow, Brand.Navy, enabled = name.isNotBlank())
    }
}
