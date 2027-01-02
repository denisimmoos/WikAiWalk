package app.wikaiwalk.map

import android.text.format.DateUtils
import androidx.annotation.DrawableRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import app.wikaiwalk.R
import app.wikaiwalk.core.sights.Advice
import app.wikaiwalk.core.sights.CountryInfo
import app.wikaiwalk.core.sights.CountryInfoList
import app.wikaiwalk.core.sights.CountryPage
import app.wikaiwalk.core.sights.CustomsTopic
import app.wikaiwalk.core.sights.EmergencyNumberList
import app.wikaiwalk.core.sights.LocalWord
import app.wikaiwalk.core.sights.Soon
import app.wikaiwalk.core.sights.moneyOf
import app.wikaiwalk.settings.countryName
import app.wikaiwalk.settings.languageName
import app.wikaiwalk.ui.Brand
import app.wikaiwalk.ui.GuideFace
import app.wikaiwalk.ui.Message
import app.wikaiwalk.ui.MessageAction
import app.wikaiwalk.ui.RoundButton
import app.wikaiwalk.ui.SmallText
import app.wikaiwalk.voice.Sample
import app.wikaiwalk.voice.SampleState
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

private val SIDE = 20.dp

/** Neither Google nor Android has a voice for it. */
private const val ROMANSH = "rm"

private val CustomsTopic.title get() = when (this) {
    CustomsTopic.Meeting -> R.string.customs_meet
    CustomsTopic.Clothes -> R.string.customs_wear
    CustomsTopic.Eating -> R.string.customs_eat
    CustomsTopic.Traditions -> R.string.customs_tradition
    CustomsTopic.Laws -> R.string.customs_law
}

@Composable
internal fun countryTitle(page: CountryPage): String = page.country?.let(::countryName) ?: stringResource(R.string.customs_unknown)

/** The line below the title. */
@Composable
internal fun countryHint(page: CountryPage): String = stringResource(if (page.country == null) R.string.emergency_unknown else R.string.customs_hint)

/** Customs, do's and don'ts and what else to know about the country. It is the same for every profile (Denis). */
@Composable
internal fun CountrySection(page: CountryPage, sample: Sample?, today: LocalDate, onSay: (LocalWord) -> Unit, onSilence: () -> Unit, onInstallVoice: () -> Unit, onCountry: (String) -> Unit, onLanguage: (String) -> Unit) =
    Column(Modifier.padding(horizontal = SIDE), Arrangement.spacedBy(12.dp)) {
        DisposableEffect(page.country, page.chosenLanguage) { onDispose(onSilence) }
        val context = LocalContext.current
        page.seenAtMillis?.let { SmallText(stringResource(R.string.emergency_last, names(page.countries), DateUtils.getRelativeTimeSpanString(context, it, true).toString())) }
        if (page.countries.size > 1) FlowRow(Modifier.selectableGroup(), Arrangement.spacedBy(8.dp)) {
            for (code in page.countries) CountryChip(countryName(code), code == page.country) { onCountry(code) }
        }
        if (page.seenAtMillis != null || page.isChosen || page.country == null) CountryChoice(EmergencyNumberList.countries, onCountry)
        val whole = page.country?.let(CountryInfoList::of)
        val language = page.language
        val info = remember(whole, language) { whole?.where(language) }
        info?.first?.let { AdviceCard(it.title, it.advice, Brand.YellowSoft, Brand.Navy) }
        if (info != null) {
            AdviceCard(stringResource(R.string.customs_likes), info.advice.filter { it.isGood }, Brand.GreenSoft, Brand.Green)
            AdviceCard(stringResource(R.string.customs_avoid), info.advice.filter { !it.isGood }, Brand.RedSoft, Brand.RedText)
        } else if (page.country != null) {
            Message(stringResource(R.string.customs_none), stringResource(R.string.customs_none_text), face = GuideFace.Calm)
        }
        AskTheLocals()
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Heading(stringResource(R.string.customs_friendly))
            for (line in stringArrayResource(R.array.customs_friendly_lines)) AdviceLine(Advice(line, isGood = true))
        }
        if (info != null) for (topic in CustomsTopic.entries) {
            val text = info.topics[topic] ?: continue
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Heading(stringResource(topic.title))
                if (topic == CustomsTopic.Traditions) remember(info, today) { info.soon(today) }?.let { SoonLine(it, today) }
                Text(text, style = MaterialTheme.typography.bodyLarge)
            }
        }
        val facts = info?.facts ?: page.country?.let(::moneyOf)?.let { listOf(stringResource(R.string.customs_money) to it) }.orEmpty()
        if (facts.isNotEmpty()) Facts(facts)
        if (info != null && info.words.isNotEmpty()) Words(info, sample, onSay, onSilence, onInstallVoice, onLanguage)
        if (info != null) SmallText(stringResource(R.string.customs_source))
    }

@Composable
private fun CountryChip(name: String, isChosen: Boolean, onChoose: () -> Unit) = Surface(
    shape = CircleShape,
    color = if (isChosen) Brand.BlueSoft else Color.White,
    contentColor = if (isChosen) Brand.BlueText else Brand.Navy,
    border = if (isChosen) BorderStroke(2.dp, Brand.Blue) else BorderStroke(1.dp, Brand.Line),
) {
    Box(Modifier.selectable(isChosen, role = Role.RadioButton, onClick = onChoose).heightIn(min = 48.dp).padding(horizontal = 16.dp), Alignment.Center) {
        Text(name, style = MaterialTheme.typography.titleSmall)
    }
}

@Composable
private fun Heading(text: String) = Text(text, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)

@Composable
private fun AdviceCard(title: String, advice: List<Advice>, color: Color, titleColor: Color) = Column(
    Modifier.fillMaxWidth().background(color, MaterialTheme.shapes.large).padding(horizontal = 16.dp, vertical = 12.dp),
    Arrangement.spacedBy(8.dp),
) {
    Text(title, Modifier.semantics { heading() }, color = titleColor, style = MaterialTheme.typography.titleMedium)
    for (one in advice) AdviceLine(one)
}

/** The sign says it too, for who can't tell green from red, and TalkBack reads it. */
@Composable
private fun AdviceLine(advice: Advice) = Row(Modifier.semantics(mergeDescendants = true) {}, Arrangement.spacedBy(10.dp)) {
    @DrawableRes val sign = if (advice.isGood) R.drawable.ic_check else R.drawable.ic_close
    Icon(
        painterResource(sign), stringResource(if (advice.isGood) R.string.customs_do else R.string.customs_do_not),
        Modifier.padding(top = 2.dp).size(20.dp), tint = if (advice.isGood) Brand.Green else Brand.RedText,
    )
    Text(advice.text, style = MaterialTheme.typography.bodyLarge)
}

@Composable
private fun AskTheLocals() = Row(
    Modifier.fillMaxWidth().background(Brand.BlueSoft, MaterialTheme.shapes.large).padding(horizontal = 16.dp, vertical = 12.dp),
    Arrangement.spacedBy(12.dp),
    Alignment.CenterVertically,
) {
    Image(painterResource(GuideFace.Hello.picture), contentDescription = null, Modifier.size(56.dp))
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(stringResource(R.string.customs_ask), color = Brand.BlueText, style = MaterialTheme.typography.titleMedium)
        Text(stringResource(R.string.customs_ask_text), style = MaterialTheme.typography.bodyLarge)
    }
}

private val DAY = DateTimeFormatter.ofPattern("d MMMM", Locale.ENGLISH)

@Composable
private fun SoonLine(soon: Soon, today: LocalDate) {
    val days = if (soon.from == soon.to) DAY.format(soon.from) else stringResource(R.string.customs_days, DAY.format(soon.from), DAY.format(soon.to))
    val start = stringResource(if (soon.from <= today) R.string.customs_now else R.string.customs_soon, soon.event.name, days)
    Text(
        buildAnnotatedString {
            withStyle(SpanStyle(Brand.BlueText, fontWeight = FontWeight.SemiBold)) { append(start) }
            append(" " + soon.event.note)
        },
        style = MaterialTheme.typography.bodyLarge,
    )
}

/** Two next to each other. */
@Composable
private fun Facts(facts: List<Pair<String, String>>) = Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    Heading(stringResource(R.string.customs_facts))
    for (two in facts.chunked(2)) Row(Modifier.height(IntrinsicSize.Min), Arrangement.spacedBy(8.dp)) {
        for ((title, text) in two) Column(Modifier.weight(1f).fillMaxHeight().background(Brand.Card, MaterialTheme.shapes.medium).padding(horizontal = 12.dp, vertical = 9.dp).semantics(mergeDescendants = true) {}) {
            SmallText(title)
            Text(text, style = MaterialTheme.typography.titleSmall)
        }
        if (two.size == 1) Box(Modifier.weight(1f))
    }
}

/** Each has a button to hear it (Denis). */
@Composable
private fun Words(info: CountryInfo, sample: Sample?, onSay: (LocalWord) -> Unit, onSilence: () -> Unit, onInstallVoice: () -> Unit, onLanguage: (String) -> Unit) = Column {
    Heading(stringResource(R.string.customs_words))
    if (info.regions.isNotEmpty()) FlowRow(Modifier.padding(vertical = 6.dp).selectableGroup(), Arrangement.spacedBy(8.dp), Arrangement.spacedBy(8.dp)) {
        for (region in info.regions) CountryChip(region.name, region.words == info.words) { onLanguage(region.language) }
    }
    val isSpoken = info.words.none { it.language == ROMANSH }
    if (!isSpoken) SmallText(stringResource(R.string.customs_romansh))
    for (word in info.words) {
        val state = sample?.takeIf { it.line == word.spoken && it.language == word.voiceLanguage }?.state
        val isHeard = state == SampleState.Preparing || state == SampleState.Playing
        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(word.text, style = MaterialTheme.typography.titleMedium)
                SmallText(stringResource(R.string.customs_word, word.meaning, languageName(word.language)))
                SmallText(stringResource(R.string.customs_sound, word.sound))
            }
            if (isSpoken) RoundButton(
                if (isHeard) R.drawable.ic_stop else R.drawable.ic_voice, stringResource(if (isHeard) R.string.customs_say_stop else R.string.customs_say, word.text),
                { if (isHeard) onSilence() else onSay(word) }, color = Brand.BlueSoft, iconColor = Brand.Blue,
            )
        }
        if (state == SampleState.Failed) Message(stringResource(R.string.customs_no_voice), stringResource(R.string.customs_no_voice_text), MessageAction(stringResource(R.string.customs_install_voice), onInstallVoice), face = GuideFace.Calm)
        HorizontalDivider(color = Brand.Line)
    }
}
