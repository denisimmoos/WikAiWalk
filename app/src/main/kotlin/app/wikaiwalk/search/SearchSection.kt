package app.wikaiwalk.search

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.withLink
import androidx.compose.ui.unit.dp
import app.wikaiwalk.R
import app.wikaiwalk.ai.KeySetting
import app.wikaiwalk.ai.KeysViewModel
import app.wikaiwalk.ai.problemText
import app.wikaiwalk.core.ai.AiProblem
import app.wikaiwalk.core.ai.AiService
import app.wikaiwalk.core.search.Fact
import app.wikaiwalk.core.search.FactKind
import app.wikaiwalk.core.search.FactsState
import app.wikaiwalk.core.search.hostOf
import app.wikaiwalk.core.search.searchAddressOf
import app.wikaiwalk.core.settings.GlobalSettings
import app.wikaiwalk.core.settings.Settings
import app.wikaiwalk.core.sights.HoursState
import app.wikaiwalk.core.voice.usual
import app.wikaiwalk.settings.Choice
import app.wikaiwalk.settings.SettingsRow
import app.wikaiwalk.settings.SwitchRow
import app.wikaiwalk.sights.HoursSection
import app.wikaiwalk.ui.Brand
import app.wikaiwalk.ui.Pill
import app.wikaiwalk.ui.SmallText
import app.wikaiwalk.ui.dateText

/** Where the button on the card searches when a place has no website. */
@Composable
fun SearchAddressSetting(address: String, onChange: (String) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.link_text), style = MaterialTheme.typography.bodySmall)
        SearchAddressField(address, onChange)
        if (address != Settings.DEFAULT_SEARCH_ADDRESS) {
            OutlinedButton({ onChange(Settings.DEFAULT_SEARCH_ADDRESS) }) { Text(stringResource(R.string.link_reset)) }
        }
    }
}

/** [own] is null when the global address counts. */
@Composable
fun ProfileSearchAddressSetting(own: String?, global: String, onChange: (String?) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (own == null) Text(stringResource(R.string.setting_global, hostOf(global) ?: global))
        SearchAddressField(own ?: global, onChange)
        if (own != null) TextButton({ onChange(null) }) { Text(stringResource(R.string.setting_use_global)) }
    }
}

/** Every address that works is saved at once. Until then, the old one counts and a line says why. */
@Composable
private fun SearchAddressField(address: String, onChange: (String) -> Unit) {
    var typed by rememberSaveable { mutableStateOf(address) }
    var isOwn by rememberSaveable { mutableStateOf(false) }
    val usable = searchAddressOf(typed)
    // Another address came from a reset, so it replaces what was typed.
    val text = if (isOwn && (usable == null || usable == address)) typed else address
    val isWrong = isOwn && usable == null
    OutlinedTextField(
        value = text,
        onValueChange = {
            typed = it
            isOwn = true
            searchAddressOf(it)?.let(onChange)
        },
        modifier = Modifier.fillMaxWidth(),
        label = { Text(stringResource(R.string.link_address)) },
        supportingText = { Text(stringResource(if (isWrong) R.string.link_wrong else R.string.link_help)) },
        isError = isWrong,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, autoCorrectEnabled = false),
    )
}

/** The internet search for every profile, and the key for it. */
@Composable
fun SearchSetting(keys: KeysViewModel, global: GlobalSettings, onChange: (GlobalSettings) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SwitchRow(stringResource(R.string.search_switch), global.searchesInternet) { onChange(global.copy(searchesInternet = it)) }
        Text(stringResource(R.string.search_text, global.searchService.title), style = MaterialTheme.typography.bodySmall)
        if (global.searchesInternet) {
            Text(stringResource(R.string.search_service))
            Column {
                for (service in AiService.FOR_SEARCHES) {
                    val name = if (service == AiService.DeepSeek) R.string.search_deepseek else R.string.search_tavily
                    Choice(stringResource(name), service == global.searchService) { onChange(global.copy(searchService = service)) }
                }
            }
            KeySetting(keys, profile = null)
        }
    }
}

/** [own] is null when the global switch counts. */
@Composable
fun ProfileSearchSetting(own: Boolean?, global: Boolean, onChange: (Boolean?) -> Unit) {
    val yes = stringResource(R.string.search_yes)
    val no = stringResource(R.string.search_no)
    Column {
        Choice(stringResource(R.string.setting_global, if (global) yes else no), own == null) { onChange(null) }
        Choice(yes, own == true) { onChange(true) }
        Choice(no, own == false) { onChange(false) }
    }
}

/**
 * Up to three bubbles under the name of a place. The text of the one that was tapped takes the place of
 * the [usual] one. A bubble is only there when it has something to say. A line says why there is nothing.
 */
@Composable
fun Bubbles(place: String, hours: HoursState?, facts: FactsState?, onOpenSettings: (SettingsRow) -> Unit, usual: @Composable () -> Unit) {
    var open by rememberSaveable(place) { mutableStateOf<FactKind?>(null) }
    val found = facts as? FactsState.Found
    val byKind = found?.facts?.facts.orEmpty().groupBy { it.kind }
    val isMapped = hours is HoursState.Known
    val kinds = FactKind.entries.filter { it in byKind || it == FactKind.Hours && isMapped }
    if (kinds.isNotEmpty()) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (kind in kinds) {
                val isOpen = open == kind
                Pill(
                    stringResource(titleOf(kind)),
                    { open = kind.takeIf { !isOpen } },
                    Modifier.semantics { selected = isOpen },
                    color = if (isOpen) Brand.Yellow else Brand.Bubble,
                )
            }
        }
    }
    val kind = open?.takeIf { it in kinds }
    if (kind == null) usual() else {
        // The place's own page is usually newer than the map.
        byKind[kind].orEmpty().forEach { FactText(it, checkNotNull(found).foundAtMillis) }
        if (kind == FactKind.Hours) {
            if (hours is HoursState.Known) HoursSection(hours) { onOpenSettings(SettingsRow.Sights) }
            SmallText(stringResource(R.string.search_check))
        }
    }
    // The reason is only interesting while there are no hours at all.
    if (hours != null && !isMapped && FactKind.Hours !in byKind) HoursSection(hours) { onOpenSettings(SettingsRow.Sights) }
    SearchLine(facts) { onOpenSettings(SettingsRow.AiSearch) }
}

/**
 * Below a story, in full what the voice only sums up: [lines] from the story itself, and what the search
 * and the map have found.
 */
@Composable
fun Details(lines: List<String>, isFromWikipedia: Boolean, hours: HoursState?, facts: FactsState?) {
    val found = facts as? FactsState.Found
    val current = found?.facts?.facts.orEmpty().filter { it.kind != FactKind.Nice }
    // The place's own page is usually newer than the map.
    val mapped = (hours as? HoursState.Known)?.takeIf { current.none { it.kind == FactKind.Hours } }
    if (lines.isEmpty() && current.isEmpty() && mapped == null) return
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(stringResource(R.string.details_title), style = MaterialTheme.typography.titleSmall)
        current.forEach { FactText(it, checkNotNull(found).foundAtMillis) }
        mapped?.let { HoursSection(it) {} }
        if (lines.isNotEmpty()) Column {
            for (line in lines) Text(line)
            if (isFromWikipedia) SmallText(stringResource(R.string.details_wikipedia))
        }
        SmallText(stringResource(R.string.search_check))
    }
}

/** What the internet says about a place that has no article, and where. */
@Composable
fun Summary(facts: FactsState?, onSwitchOn: (() -> Unit)?, onListen: () -> Unit) {
    if (onSwitchOn != null) {
        Column {
            Text(stringResource(R.string.summary_off), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
            TextButton(onSwitchOn) { Text(stringResource(R.string.summary_switch_on)) }
        }
    }
    if (facts is FactsState.Searching && facts.pages.isNotEmpty()) {
        Column {
            facts.summary?.let { Text(it) }
            SmallText(stringResource(R.string.summary_reading, facts.pages.mapNotNull(::hostOf).distinct().joinToString()))
        }
        return
    }
    val found = facts as? FactsState.Found ?: return
    val summary = found.facts.summary ?: return
    Column {
        Text(summary)
        for (url in found.facts.summaryUrls) Source(url, found.foundAtMillis)
        Pill(stringResource(R.string.listen), onListen, color = Brand.Yellow)
    }
}

private fun titleOf(kind: FactKind) = when (kind) {
    FactKind.Hours -> R.string.bubble_hours
    FactKind.Info -> R.string.bubble_info
    FactKind.Nice -> R.string.bubble_nice
}

@Composable
private fun FactText(fact: Fact, foundAtMillis: Long) {
    Column {
        Text(fact.text)
        Source(fact.url, foundAtMillis)
    }
}

@Composable
fun Source(url: String, foundAtMillis: Long) {
    val source = stringResource(R.string.search_source, hostOf(url) ?: url, dateText(foundAtMillis))
    Text(
        buildAnnotatedString { withLink(LinkAnnotation.Url(url)) { append(source) } },
        color = MaterialTheme.colorScheme.primary,
        style = MaterialTheme.typography.bodySmall,
    )
}

@Composable
private fun SearchLine(facts: FactsState?, onOpenSettings: () -> Unit) {
    val isWithoutKey = facts is FactsState.Failed && facts.isSearch && facts.problem == AiProblem.NoKey
    val text = when {
        facts is FactsState.Searching -> if (facts.pages.isNotEmpty()) return else stringResource(R.string.search_running)
        isWithoutKey -> stringResource(R.string.search_no_key, facts.service.title)
        facts is FactsState.Failed -> stringResource(R.string.search_failed) + " " + problemText(facts.problem, facts.detail, facts.service)
        facts is FactsState.Found && facts.facts.facts.isEmpty() && facts.facts.summary == null -> stringResource(R.string.search_nothing)
        else -> return
    }
    Column {
        Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
        if (isWithoutKey) TextButton(onOpenSettings) { Text(stringResource(R.string.search_add_key)) }
    }
}
