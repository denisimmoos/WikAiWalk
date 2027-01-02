package app.wikaiwalk.legal

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.wikaiwalk.R
import app.wikaiwalk.core.legal.Provider
import app.wikaiwalk.settings.LinkCard
import app.wikaiwalk.settings.SubScreen
import app.wikaiwalk.ui.Brand
import app.wikaiwalk.ui.Pill
import app.wikaiwalk.ui.SmallText

enum class LegalTopic(@param:StringRes val title: Int, @param:StringRes val text: Int) {
    Imprint(R.string.legal_imprint, R.string.legal_imprint_text),
    Privacy(R.string.legal_privacy, R.string.legal_privacy_text),
    Terms(R.string.legal_terms, R.string.legal_terms_text),
    Ai(R.string.legal_ai, R.string.legal_ai_text),
    Location(R.string.legal_location, R.string.legal_location_text),
    Sources(R.string.legal_sources, R.string.legal_sources_text),
}

/** What the pages say that isn't the same in every build. */
class LegalFacts(
    val version: String,
    /** Null while the page on GitHub is the only contact. */
    val provider: Provider?,
    /** Who stores the reports, or null while the app can't send any. */
    val reportReceiver: String?,
    val onOpen: (url: String) -> Unit,
    val onMail: (address: String) -> Unit,
)

/** The list of all topics, or only the [first] one. */
@Composable
fun LegalScreens(facts: LegalFacts, onClose: () -> Unit, first: LegalTopic? = null) {
    var topic by rememberSaveable { mutableStateOf(first) }
    var licence by rememberSaveable { mutableStateOf<Licence?>(null) }
    fun back() = when {
        licence != null -> licence = null
        topic != first -> topic = first
        else -> onClose()
    }
    BackHandler(onBack = ::back)
    // Each page begins at the top.
    key(topic, licence) {
        val now = topic
        val open = licence
        when {
            open != null -> LegalPage(open.title, ::back) { LicenceText(open) }
            now == null -> LegalPage(stringResource(R.string.legal_title), ::back) {
                for (each in LegalTopic.entries) LinkCard(icon = null, stringResource(each.title), stringResource(each.text)) { topic = each }
                SmallText(stringResource(R.string.legal_independent))
                SmallText(stringResource(R.string.app_name) + " · " + facts.version)
            }
            else -> LegalPage(stringResource(now.title), ::back) { Topic(now, facts) { licence = it } }
        }
    }
}

@Composable
private fun LegalPage(title: String, onClose: () -> Unit, content: @Composable () -> Unit) =
    SubScreen(title, onClose, R.drawable.ic_legal) { content() }

@Composable
private fun Topic(topic: LegalTopic, facts: LegalFacts, onLicence: (Licence) -> Unit) {
    when (topic) {
        LegalTopic.Imprint -> Imprint(facts)
        LegalTopic.Privacy -> {
            Paragraphs(stringArrayResource(R.array.privacy_first))
            facts.reportReceiver?.let { Paragraph(stringResource(R.string.privacy_reports), stringResource(R.string.privacy_reports_text, it)) }
            Paragraphs(stringArrayResource(R.array.privacy_last))
            GitHubButton(facts)
        }
        LegalTopic.Terms -> Paragraphs(stringArrayResource(R.array.terms))
        LegalTopic.Ai -> {
            Paragraphs(stringArrayResource(R.array.ai_notice))
            val canReport = facts.reportReceiver != null
            Paragraph(stringResource(R.string.ai_notice_report), stringResource(if (canReport) R.string.ai_notice_report_text else R.string.ai_notice_github_text))
            if (!canReport) GitHubButton(facts)
        }
        LegalTopic.Location -> Paragraphs(stringArrayResource(R.array.location_notice))
        LegalTopic.Sources -> {
            Paragraphs(stringArrayResource(R.array.sources_notice))
            for ((title, url) in SOURCE_LINKS) Link(title, note = null) { facts.onOpen(url) }
            Paragraph(stringResource(R.string.software), stringResource(R.string.software_text))
            Link(stringResource(R.string.software_own), Licence.Apache.title) { facts.onOpen(REPOSITORY) }
            for (part in Software.entries) Link(part.title, part.licence.title) { facts.onOpen(part.site) }
            Heading(stringResource(R.string.licence_texts))
            for (licence in Licence.entries.filter { it.file != null }) Link(licence.title, note = null) { onLicence(licence) }
        }
    }
}

@Composable
private fun Imprint(facts: LegalFacts) {
    val provider = facts.provider
    val name = provider?.name ?: stringResource(R.string.imprint_name)
    Paragraph(stringResource(R.string.imprint_provider), listOfNotNull(name, provider?.address).joinToString("\n"))
    provider?.number?.let { Paragraph(stringResource(R.string.imprint_number), it) }
    if (provider != null) {
        Paragraph(stringResource(R.string.imprint_email), provider.email)
        Pill(stringResource(R.string.imprint_mail), { facts.onMail(provider.email) })
    }
    Paragraphs(stringArrayResource(R.array.imprint_github))
    Paragraph(stringResource(R.string.imprint_content), name)
    GitHubButton(facts)
}

@Composable
private fun GitHubButton(facts: LegalFacts) = Pill(stringResource(R.string.github_open), { facts.onOpen("$REPOSITORY/issues") })

/** Headings and their texts take turns. */
@Composable
private fun Paragraphs(texts: Array<String>) {
    for ((heading, text) in texts.toList().chunked(2)) Paragraph(heading, text)
}

@Composable
private fun Paragraph(heading: String, text: String) = Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(2.dp)) {
    Heading(heading)
    SelectionContainer { Text(text, color = Brand.SecondText, style = MaterialTheme.typography.bodyMedium) }
}

@Composable
private fun Heading(text: String) = Text(text, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)

@Composable
private fun Link(title: String, note: String?, onClick: () -> Unit) = Column(
    Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick).heightIn(min = 48.dp).padding(vertical = 4.dp),
    Arrangement.Center,
) {
    Text(title, color = Brand.BlueText, style = MaterialTheme.typography.titleSmall)
    if (note != null) SmallText(note)
}

@Composable
private fun LicenceText(licence: Licence) {
    val context = LocalContext.current
    val text = remember(licence) { licence.file?.let(context::licenceText).orEmpty() }
    SelectionContainer { Text(text, style = MaterialTheme.typography.bodySmall) }
}

const val REPOSITORY = "https://github.com/denisimmoos/WikAiWalk"

/** What a friend reads who gets a postcard. */
const val README = "$REPOSITORY/blob/development/README.md"

private val SOURCE_LINKS = listOf(
    "CC BY-SA 4.0" to "https://creativecommons.org/licenses/by-sa/4.0/",
    "Open Government Licence 3.0" to "https://www.nationalarchives.gov.uk/doc/open-government-licence/version/3/",
    "OpenStreetMap" to "https://www.openstreetmap.org/copyright",
    "OpenFreeMap" to "https://openfreemap.org",
    "OpenMapTiles" to "https://www.openmaptiles.org",
    "Geoapify" to "https://www.geoapify.com",
    "OpenWeather" to "https://openweathermap.org",
)
