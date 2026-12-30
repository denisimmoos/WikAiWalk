package app.wikaiwalk.photo

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.wikaiwalk.R
import app.wikaiwalk.ai.problemAction
import app.wikaiwalk.ai.problemText
import app.wikaiwalk.core.ai.AiService
import app.wikaiwalk.core.places.FoundName
import app.wikaiwalk.core.places.NameAdvice
import app.wikaiwalk.core.places.NameSource
import app.wikaiwalk.core.places.OwnNames
import app.wikaiwalk.core.search.hostOf
import app.wikaiwalk.core.wiki.Article
import app.wikaiwalk.settings.NamedField
import app.wikaiwalk.ui.BigButton
import app.wikaiwalk.ui.Brand
import app.wikaiwalk.ui.ChoiceCard
import app.wikaiwalk.ui.InfoBox
import app.wikaiwalk.ui.Message
import app.wikaiwalk.ui.MessageAction
import app.wikaiwalk.ui.Pill
import app.wikaiwalk.ui.SmallText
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

class NameActions(
    val onAsk: (List<String>) -> Unit,
    val onSave: (String) -> Unit,
    val onOpenPage: (String) -> Unit,
    val onOpenKey: () -> Unit,
    val onOpenUsage: () -> Unit,
    val onOpenSettings: () -> Unit,
    val onClose: () -> Unit,
)

/** To type a name, to choose one of the [names], or to ask the AI for the one of today. Nothing changes before "Save". */
@Composable
fun NameSheet(article: Article, names: List<FoundName>, help: NameHelp, service: AiService, hasKey: Boolean, isSearching: Boolean, actions: NameActions) {
    val now = article.name()
    var name by rememberSaveable(article.key) { mutableStateOf(now) }
    // What stood there when the user asked. If it is still the same, the answer may take its place.
    var asked by rememberSaveable(article.key) { mutableStateOf<String?>(null) }
    var showsAll by rememberSaveable(article.key) { mutableStateOf(false) }
    val advice = (help as? NameHelp.Done)?.advice
    LaunchedEffect(advice) {
        advice?.name?.takeIf { asked == name }?.let { name = it }
        if (advice != null) asked = null
    }
    fun ask() {
        asked = name
        actions.onAsk(names.map { it.name })
    }
    TitledSheet(stringResource(R.string.name_change), actions.onClose) {
        NamedField(stringResource(R.string.name_field), name, { name = it.take(OwnNames.LONGEST) })
        advice?.name?.let { Suggestion(it, advice, name.trim() == it, service, actions.onOpenPage) { name = it } }
        val others = names.filter { it.name != advice?.name }
        if (others.isNotEmpty()) {
            FlowRow(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, itemVerticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(if (advice?.name == null) R.string.name_choose else R.string.name_others), Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)
                if (others.size > FIRST_NAMES && !showsAll) Pill(stringResource(R.string.name_all, others.size), { showsAll = true })
            }
            for (other in if (showsAll) others else others.take(FIRST_NAMES)) {
                val source = when (other.source) {
                    NameSource.Wikipedia -> R.string.name_from_wikipedia
                    NameSource.OpenStreetMap -> R.string.name_from_map
                    NameSource.Wikidata -> R.string.name_from_wikidata
                }
                val note = advice?.notes?.get(other.name)
                ChoiceCard(other.name, listOfNotNull(stringResource(source), note).joinToString(" · "), name.trim() == other.name, maxLines = 4) { name = other.name }
            }
        }
        when {
            help is NameHelp.Failed -> Message(
                stringResource(R.string.photo_ai_failed),
                problemText(help.why.problem, help.why.detail, service),
                problemAction(help.why.problem, actions.onOpenKey, actions.onOpenUsage, actions.onOpenSettings),
                MessageAction(stringResource(R.string.ai_again), ::ask),
            )
            advice != null -> {
                if (advice.name == null) InfoBox(R.drawable.ic_info, stringResource(R.string.name_no_newer), stringResource(R.string.name_no_newer_text), Brand.Card, Brand.Navy)
                if (advice.hasSearchFailed) {
                    SmallText(stringResource(R.string.name_search_failed))
                    Pill(stringResource(R.string.ai_again), ::ask)
                }
                if (advice.name != null) SmallText(stringResource(R.string.name_ai_wrong))
            }
            hasKey -> AskForName(help == NameHelp.Asking, isSearching, service, ::ask)
            else -> {
                SmallText(stringResource(R.string.name_no_key, service.title))
                Pill(stringResource(R.string.ai_open_key), actions.onOpenKey)
            }
        }
        BigButton(stringResource(R.string.name_save), { actions.onSave(name) }, Modifier.fillMaxWidth(), Brand.Yellow, Brand.Navy, enabled = name.isNotBlank())
    }
}

/** It comes into view, because the button for it is further down. */
@Composable
private fun Suggestion(name: String, advice: NameAdvice, isChosen: Boolean, service: AiService, onOpenPage: (String) -> Unit, onChoose: () -> Unit) {
    val view = remember { BringIntoViewRequester() }
    LaunchedEffect(name) { view.bringIntoView() }
    Column(Modifier.bringIntoViewRequester(view).semantics { liveRegion = LiveRegionMode.Polite }, Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.name_suggested), Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)
        val page = advice.page
        val why = listOfNotNull(advice.why.ifEmpty { null }, if (page == null) stringResource(R.string.name_no_page, service.title) else null).joinToString(" ")
        ChoiceCard(name, why, isChosen, maxLines = 8, below = {
            if (page != null) Row(
                Modifier.clickable(role = Role.Button) { onOpenPage(page) }.heightIn(min = 48.dp).padding(start = 14.dp, end = 14.dp, bottom = 6.dp),
                Arrangement.spacedBy(8.dp), Alignment.CenterVertically,
            ) {
                Icon(painterResource(R.drawable.ic_website), contentDescription = null, Modifier.size(18.dp), tint = Brand.BlueText)
                Text(stringResource(R.string.name_page, hostOf(page).orEmpty()), color = Brand.BlueText, style = MaterialTheme.typography.titleSmall)
            }
        }, onChoose = onChoose)
    }
}

@Composable
private fun AskForName(isAsking: Boolean, isSearching: Boolean, service: AiService, onAsk: () -> Unit) =
    Surface(onAsk, Modifier.fillMaxWidth(), enabled = !isAsking, shape = MaterialTheme.shapes.medium, color = Brand.BlueSoft, contentColor = Brand.Text) {
        Row(Modifier.padding(14.dp), Arrangement.spacedBy(12.dp)) {
            if (isAsking) CircularProgressIndicator(Modifier.size(24.dp), color = Brand.Navy, strokeWidth = 3.dp)
            else Icon(painterResource(R.drawable.ic_ask), contentDescription = null, Modifier.size(24.dp), tint = Brand.BlueText)
            Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) {
                Text(
                    if (isAsking) stringResource(R.string.name_asking, service.title) else stringResource(R.string.photo_ask),
                    Modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = Brand.BlueText, style = MaterialTheme.typography.titleSmall,
                )
                if (!isAsking) SmallText(stringResource(if (isSearching) R.string.name_ask_search else R.string.name_ask_text, service.title))
            }
        }
    }

/** More would push the button for the AI out of sight. */
private const val FIRST_NAMES = 3
