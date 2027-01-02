package app.wikaiwalk.map

import android.text.format.DateFormat
import android.text.format.DateUtils
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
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
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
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
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.intl.LocaleList
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import app.wikaiwalk.R
import app.wikaiwalk.core.sights.Advice
import app.wikaiwalk.core.sights.CountryInfoList
import app.wikaiwalk.core.sights.CountryPage
import app.wikaiwalk.core.sights.CustomsTopic
import app.wikaiwalk.core.sights.EmergencyNumberList
import app.wikaiwalk.core.sights.Soon
import app.wikaiwalk.core.sights.moneyOf
import app.wikaiwalk.core.translate.Translation
import app.wikaiwalk.translate.TranslatedByGoogle
import app.wikaiwalk.translate.TranslationNotes
import app.wikaiwalk.ui.Brand
import app.wikaiwalk.ui.GuideFace
import app.wikaiwalk.ui.Message
import app.wikaiwalk.ui.SmallText
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

private val SIDE = 20.dp

private val CustomsTopic.title get() = when (this) {
    CustomsTopic.Meeting -> R.string.customs_meet
    CustomsTopic.Clothes -> R.string.customs_wear
    CustomsTopic.Eating -> R.string.customs_eat
    CustomsTopic.Traditions -> R.string.customs_tradition
    CustomsTopic.Laws -> R.string.customs_law
}

private val LocalWords = staticCompositionLocalOf { CountryWords() }

/** In the language of the profile. */
@Composable
private fun written(@StringRes english: Int): String = LocalWords.current.of(stringResource(english))

/** Tells TalkBack which voice it needs. */
@Composable
private fun TextStyle.ofWords() = copy(localeList = LocaleList(LocalWords.current.language))

private fun nameIn(language: String, country: String): String = Locale.Builder().setRegion(country).build().getDisplayCountry(Locale.forLanguageTag(language)).ifEmpty { country }

@Composable
internal fun countryTitle(page: CountryPage, words: CountryWords): String = page.country?.let { nameIn(words.language, it) } ?: stringResource(R.string.customs_unknown)

/** The line below the title. */
@Composable
internal fun countryHint(page: CountryPage, words: CountryWords): String = if (page.country == null) stringResource(R.string.emergency_unknown) else words.of(stringResource(R.string.customs_hint))

private val LABELS = listOf(
    R.string.customs_hint, R.string.customs_likes, R.string.customs_avoid, R.string.customs_ask, R.string.customs_ask_text, R.string.customs_friendly,
    R.string.customs_facts, R.string.customs_money, R.string.customs_soon, R.string.customs_now, R.string.customs_source, R.string.customs_none, R.string.customs_none_text,
) + CustomsTopic.entries.map { it.title }

/** Customs, do's and don'ts and what else to know about the country. It is the same for every profile, in its language (Denis). */
@Composable
internal fun CountrySection(page: CountryPage, words: CountryWords, language: String, today: LocalDate, onWrite: (List<String>, Boolean) -> Unit, onOpenGoogle: () -> Unit, onCountry: (String) -> Unit) =
    CompositionLocalProvider(LocalWords provides words) {
        val context = LocalContext.current
        val region = page.language
        val english = remember(page.country, region) { page.country?.let(CountryInfoList::of)?.where(region) }
        val friendly = stringArrayResource(R.array.customs_friendly_lines).toList()
        val labels = LABELS.map { stringResource(it) }
        val all = remember(english, friendly, labels) { (labels + friendly + buildList { english?.written { it.also(::add) } }).filter { it.isNotBlank() }.distinct() }
        LaunchedEffect(all, language) { onWrite(all, false) }
        val info = remember(english, words) { english?.written(words::of) }
        Column(Modifier.padding(horizontal = SIDE), Arrangement.spacedBy(12.dp)) {
            page.seenAtMillis?.let { SmallText(stringResource(R.string.emergency_last, names(page.countries), DateUtils.getRelativeTimeSpanString(context, it, true).toString())) }
            if (page.countries.size > 1) FlowRow(Modifier.selectableGroup(), Arrangement.spacedBy(8.dp)) {
                for (code in page.countries) CountryChip(nameIn(words.language, code), code == page.country) { onCountry(code) }
            }
            if (page.seenAtMillis != null || page.isChosen || page.country == null) CountryChoice(EmergencyNumberList.countries, onCountry)
            // The English text is there at once. Why it stays, or that Google writes it, is said above it.
            words.translation?.takeIf { it !is Translation.Done }?.let { TranslationNotes(it, isOriginal = false, isArticle = false, voice = null, { onWrite(all, true) }, onOpenGoogle) }
            info?.first?.let { AdviceCard(it.title, it.advice, Brand.YellowSoft, Brand.Navy) }
            if (info != null) {
                AdviceCard(written(R.string.customs_likes), info.advice.filter { it.isGood }, Brand.GreenSoft, Brand.Green)
                AdviceCard(written(R.string.customs_avoid), info.advice.filter { !it.isGood }, Brand.RedSoft, Brand.RedText)
            } else if (page.country != null) {
                Message(written(R.string.customs_none), written(R.string.customs_none_text), face = GuideFace.Calm)
            }
            AskTheLocals()
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Heading(written(R.string.customs_friendly))
                for (line in friendly) AdviceLine(Advice(words.of(line), isGood = true))
            }
            if (info != null) for (topic in CustomsTopic.entries) {
                val text = info.topics[topic] ?: continue
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Heading(written(topic.title))
                    if (topic == CustomsTopic.Traditions) remember(info, today) { info.soon(today) }?.let { SoonLine(it, today) }
                    Text(text, style = MaterialTheme.typography.bodyLarge.ofWords())
                }
            }
            val facts = info?.facts ?: page.country?.let { moneyOf(it, Locale.forLanguageTag(words.language)) }?.let { listOf(written(R.string.customs_money) to it) }.orEmpty()
            if (facts.isNotEmpty()) Facts(facts)
            if (info != null) SmallText(written(R.string.customs_source))
            words.translation?.takeIf { it is Translation.Done }?.let { TranslatedByGoogle(it.from, isArticle = false, onOpenGoogle) }
        }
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
    Text(advice.text, style = MaterialTheme.typography.bodyLarge.ofWords())
}

@Composable
private fun AskTheLocals() = Row(
    Modifier.fillMaxWidth().background(Brand.BlueSoft, MaterialTheme.shapes.large).padding(horizontal = 16.dp, vertical = 12.dp),
    Arrangement.spacedBy(12.dp),
    Alignment.CenterVertically,
) {
    Image(painterResource(GuideFace.Hello.picture), contentDescription = null, Modifier.size(56.dp))
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(written(R.string.customs_ask), color = Brand.BlueText, style = MaterialTheme.typography.titleMedium)
        Text(written(R.string.customs_ask_text), style = MaterialTheme.typography.bodyLarge)
    }
}

/** In the order that the language has, for example "15. Februar". */
private fun dayIn(language: String, day: LocalDate): String = Locale.forLanguageTag(language).let { DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(it, "dMMMM"), it).format(day) }

@Composable
private fun SoonLine(soon: Soon, today: LocalDate) {
    val language = LocalWords.current.language
    val days = listOf(soon.from, soon.to).distinct().joinToString(" – ") { dayIn(language, it) }
    val start = written(if (soon.from <= today) R.string.customs_now else R.string.customs_soon) + ": " + soon.event.name + ", " + days + "."
    Text(
        buildAnnotatedString {
            withStyle(SpanStyle(Brand.BlueText, fontWeight = FontWeight.SemiBold)) { append(start) }
            append(" " + soon.event.note)
        },
        style = MaterialTheme.typography.bodyLarge.ofWords(),
    )
}

/** Two next to each other. */
@Composable
private fun Facts(facts: List<Pair<String, String>>) = Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    Heading(written(R.string.customs_facts))
    for (two in facts.chunked(2)) Row(Modifier.height(IntrinsicSize.Min), Arrangement.spacedBy(8.dp)) {
        for ((title, text) in two) Column(Modifier.weight(1f).fillMaxHeight().background(Brand.Card, MaterialTheme.shapes.medium).padding(horizontal = 12.dp, vertical = 9.dp).semantics(mergeDescendants = true) {}) {
            SmallText(title)
            Text(text, style = MaterialTheme.typography.titleSmall)
        }
        if (two.size == 1) Box(Modifier.weight(1f))
    }
}
