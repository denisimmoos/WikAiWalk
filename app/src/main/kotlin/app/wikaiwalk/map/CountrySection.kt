package app.wikaiwalk.map

import android.text.format.DateFormat
import android.text.format.DateUtils
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.intl.LocaleList
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import app.wikaiwalk.R
import app.wikaiwalk.ai.problemAction
import app.wikaiwalk.ai.problemText
import app.wikaiwalk.core.sights.Advice
import app.wikaiwalk.core.sights.Breastfeeding
import app.wikaiwalk.core.sights.CountryAnswer
import app.wikaiwalk.core.sights.CountryAsk
import app.wikaiwalk.core.sights.CountryFact
import app.wikaiwalk.core.sights.CountryFacts
import app.wikaiwalk.core.sights.CountryHolidays
import app.wikaiwalk.core.sights.CountryInfo
import app.wikaiwalk.core.sights.CountryPage
import app.wikaiwalk.core.sights.CountrySite
import app.wikaiwalk.core.sights.CountryState
import app.wikaiwalk.core.sights.CustomsTopic
import app.wikaiwalk.core.sights.EmergencyNumberList
import app.wikaiwalk.core.sights.FamilyFact
import app.wikaiwalk.core.sights.FamilyFacts
import app.wikaiwalk.core.sights.Holiday
import app.wikaiwalk.core.sights.TravelGuides
import app.wikaiwalk.core.sights.converterWords
import app.wikaiwalk.core.sights.moneyOf
import app.wikaiwalk.core.translate.Translation
import app.wikaiwalk.core.wiki.Article
import app.wikaiwalk.translate.TranslatedByGoogle
import app.wikaiwalk.translate.TranslationNotes
import app.wikaiwalk.ui.Brand
import app.wikaiwalk.ui.GuideFace
import app.wikaiwalk.ui.Message
import app.wikaiwalk.ui.MessageAction
import app.wikaiwalk.ui.Pill
import app.wikaiwalk.ui.SmallText
import app.wikaiwalk.ui.name
import java.net.URLEncoder
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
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

private val CountryFact.title get() = when (this) {
    CountryFact.Money -> R.string.customs_money
    CountryFact.Languages -> R.string.customs_languages
    CountryFact.Water -> R.string.customs_water
    CountryFact.Plug -> R.string.customs_plug
    CountryFact.Shops -> R.string.customs_shops
    CountryFact.Traffic -> R.string.customs_traffic
}

private val CountryAnswer.text get() = when (this) {
    CountryAnswer.WaterGood -> R.string.customs_water_good
    CountryAnswer.WaterPartly -> R.string.customs_water_partly
    CountryAnswer.WaterBad -> R.string.customs_water_bad
    CountryAnswer.ShopsDaily -> R.string.customs_shops_daily
    CountryAnswer.SundayClosed -> R.string.customs_shops_sunday_closed
    CountryAnswer.SundayPartly -> R.string.customs_shops_sunday_partly
    CountryAnswer.FridayClosed -> R.string.customs_shops_friday_closed
    CountryAnswer.FridayPartly -> R.string.customs_shops_friday_partly
    CountryAnswer.SaturdayClosed -> R.string.customs_shops_saturday_closed
    CountryAnswer.SaturdayPartly -> R.string.customs_shops_saturday_partly
}

private val FamilyFact.title get() = when (this) {
    FamilyFact.Breastfeeding -> R.string.family_feeding
    FamilyFact.CarSeat -> R.string.family_car
    FamilyFact.TaxiSeat -> R.string.family_taxi
    FamilyFact.Trains -> R.string.family_trains
}

private val Breastfeeding.words get() = when (this) {
    Breastfeeding.Law -> R.string.family_law
    Breastfeeding.Allowed -> R.string.family_allowed
    Breastfeeding.Owner -> R.string.family_owner
}

private val LABELS = listOf(
    R.string.customs_hint, R.string.customs_ai, R.string.customs_likes, R.string.customs_avoid, R.string.customs_ask, R.string.customs_ask_text, R.string.customs_friendly,
    R.string.customs_facts, R.string.customs_type, R.string.customs_left, R.string.customs_right, R.string.customs_now, R.string.customs_national, R.string.customs_about, R.string.customs_wear_unknown, R.string.customs_source, R.string.customs_working, R.string.customs_failed,
    R.string.customs_listen, R.string.customs_no_sources, R.string.customs_partly, R.string.customs_write_again, R.string.customs_written, R.string.ai_again,
    R.string.customs_dos, R.string.family, R.string.family_unknown, R.string.family_ai, R.string.family_needed, R.string.family_up_to, R.string.family_or, R.string.family_years, R.string.family_taxi_none, R.string.family_half,
    R.string.family_around, R.string.family_tables, R.string.family_supermarket, R.string.family_source,
) + FamilyFact.entries.map { it.title } + Breastfeeding.entries.map { it.words } + CustomsTopic.entries.map { it.title } + CountryFact.entries.map { it.title } + CountryAnswer.entries.map { it.text } + R.string.customs_shops_midday

/** Stands where the sources say nothing, so that nobody takes a gap for a guess (Denis). */
private const val UNKNOWN = "-"

class CountryActions(
    /** The fixed words of the page. Only a tap of the user may load a language with mobile data. */
    val onWords: (List<String>, Boolean) -> Unit,
    /** Lets the AI write, unless it has done so before. True writes it once more. */
    val onWrite: (CountryAsk, Boolean) -> Unit,
    val onCountry: (String) -> Unit,
    val onOpenLink: (String) -> Unit,
    val onOpenKey: () -> Unit,
    val onOpenUsage: () -> Unit,
    val onOpenSettings: () -> Unit,
    /** Looks for the articles of Wikivoyage about the town and the country. */
    val onGuides: (CountryPage) -> Unit,
    /** Has one of them told like a place. */
    val onListen: (Article) -> Unit,
    /** Shows the changing tables around the user. */
    val onChangingTables: () -> Unit,
) {
    fun openGoogleTranslate() = onOpenLink("https://translate.google.com")
}

private fun search(words: String, isForPictures: Boolean = false) =
    "https://www.google.com/search?q=" + URLEncoder.encode(words, "UTF-8") + if (isForPictures) "&tbm=isch" else ""

/** Customs, do's and don'ts and what else to know about the country, by the AI. It is the same for every profile, in its language (Denis). */
@Composable
internal fun CountrySection(page: CountryPage, states: Map<CountryAsk, CountryState>, words: CountryWords, language: String, currency: String, today: LocalDate, guides: TravelGuides, profile: String, actions: CountryActions) =
    CompositionLocalProvider(LocalWords provides words) {
        val context = LocalContext.current
        val ask = page.country?.let { CountryAsk(it, page.language, language) }
        val state = ask?.let { states[it] }
        val info = state?.info
        val isWorking = state?.isWorking == true
        val friendly = stringArrayResource(R.array.customs_friendly_lines).toList()
        val labels = LABELS.map { stringResource(it) }
        val all = remember(friendly, labels) { (labels + friendly).distinct() }
        LaunchedEffect(all, language) { actions.onWords(all, false) }
        LaunchedEffect(ask) { ask?.let { actions.onWrite(it, false) } }
        // Every 100 m is often enough to notice another town.
        LaunchedEffect(ask, page.at?.let { (latitude, longitude) -> Math.round(latitude * 1000) to Math.round(longitude * 1000) }) { actions.onGuides(page) }
        Column(Modifier.padding(horizontal = SIDE), Arrangement.spacedBy(12.dp)) {
            // Seen without scrolling (Denis).
            if (info?.isEmpty == false) Text(
                written(R.string.customs_ai),
                Modifier.fillMaxWidth().background(Brand.YellowSoft, MaterialTheme.shapes.medium).padding(horizontal = 12.dp, vertical = 8.dp),
                style = MaterialTheme.typography.bodyMedium.ofWords(),
            )
            if (guides.all.isNotEmpty()) ListenCard(guides.all, profile, actions.onListen)
            page.seenAtMillis?.let { SmallText(stringResource(R.string.emergency_last, names(page.countries), DateUtils.getRelativeTimeSpanString(context, it, true).toString())) }
            if (page.countries.size > 1) FlowRow(Modifier.selectableGroup(), Arrangement.spacedBy(8.dp)) {
                for (code in page.countries) CountryChip(nameIn(words.language, code), code == page.country) { actions.onCountry(code) }
            }
            if (page.seenAtMillis != null || page.isChosen || page.country == null) CountryChoice(EmergencyNumberList.countries, actions.onCountry)
            // The English words are there at once. Why they stay, or that Google writes them, is said above them.
            words.translation?.takeIf { it !is Translation.Done }?.let { TranslationNotes(it, isOriginal = false, isArticle = false, voice = null, { actions.onWords(all, true) }, actions::openGoogleTranslate) }
            if (isWorking) Working()
            if (state != null && !isWorking) Problem(state, { actions.onWrite(ask, true) }, actions)
            if (state?.isEarlier == true && !isWorking) Text(written(R.string.customs_written) + ": " + writtenOn(state), style = MaterialTheme.typography.titleSmall.ofWords())
            info?.first?.let { AdviceCard(it.title, it.advice, Brand.YellowSoft, Brand.Navy) }
            // While the AI writes, what has arrived is there. Afterwards, every part is.
            fun isShown(isKnown: Boolean) = info != null && (isKnown || !isWorking)
            if (isShown(info?.advice.orEmpty().isNotEmpty())) Heading(written(R.string.customs_dos))
            for (isGood in listOf(true, false)) {
                val advice = info?.advice.orEmpty().filter { it.isGood == isGood }
                if (isShown(advice.isNotEmpty())) AdviceCard(written(if (isGood) R.string.customs_likes else R.string.customs_avoid), advice, if (isGood) Brand.GreenSoft else Brand.RedSoft, if (isGood) Brand.Green else Brand.RedText)
            }
            AskTheLocals()
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Heading(written(R.string.customs_friendly))
                for (line in friendly) AdviceLine(Advice(words.of(line), isGood = true))
            }
            for (topic in CustomsTopic.entries) {
                val text = info?.topics?.get(topic)
                val holidays = if (topic == CustomsTopic.Traditions && page.country != null) remember(page.country, info, today) { CountryHolidays.next(page.country!!, info, today) } else emptyList()
                if (isShown(text != null) || holidays.isNotEmpty() && !isWorking) Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Heading(written(topic.title))
                    Holidays(holidays, today)
                    if (text != null || holidays.isEmpty()) Text(text ?: if (topic == CustomsTopic.Clothes) written(R.string.customs_wear_unknown) else UNKNOWN, style = MaterialTheme.typography.bodyLarge.ofWords())
                }
            }
            if (page.country != null) Facts(page.country!!, info, language, currency, actions.onOpenLink)
            if (page.country != null) Family(page.country!!, info, isWorking, actions.onChangingTables)
            if (info?.isEmpty == false && !isWorking) Sources(state, { actions.onWrite(ask, true) }, actions.onOpenLink)
            words.translation?.takeIf { it is Translation.Done }?.let { TranslatedByGoogle(it.from, isArticle = false, actions::openGoogleTranslate) }
        }
    }

@Composable
private fun Working() = Row(Modifier.semantics { liveRegion = LiveRegionMode.Polite }, Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
    CircularProgressIndicator(Modifier.size(20.dp), color = Brand.Blue, strokeWidth = 2.dp)
    SmallText(written(R.string.customs_working))
}

/** The guide tells what Wikivoyage has, in the style of the [profile]. Everything else on this page is neutral (Denis). */
@Composable
private fun ListenCard(guides: List<Article>, profile: String, onListen: (Article) -> Unit) = Column(
    Modifier.fillMaxWidth().background(Brand.BlueSoft, MaterialTheme.shapes.large).padding(horizontal = 16.dp, vertical = 12.dp),
    Arrangement.spacedBy(2.dp),
) {
    Text(written(R.string.customs_listen), Modifier.semantics { heading() }, color = Brand.BlueText, style = MaterialTheme.typography.titleMedium.ofWords())
    SmallText("$profile · ${CountrySite.Wikivoyage.title}")
    FlowRow(Modifier.padding(top = 6.dp), Arrangement.spacedBy(8.dp)) {
        for ((i, guide) in guides.withIndex()) ListenPill(guide.name(), if (i == 0) Brand.Yellow else Color.White) { onListen(guide) }
    }
}

@Composable
private fun ListenPill(name: String, color: Color, onListen: () -> Unit) {
    val label = stringResource(R.string.listen) + ": " + name
    Surface(onListen, Modifier.semantics { contentDescription = label }, shape = CircleShape, color = color, contentColor = Brand.Navy) {
        Row(Modifier.heightIn(min = 48.dp).padding(start = 14.dp, end = 18.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
            Icon(painterResource(R.drawable.ic_play), null, Modifier.size(22.dp))
            Text(name, style = MaterialTheme.typography.titleSmall)
        }
    }
}

/** Why there is no text, or why a part of it is missing. */
@Composable
private fun Problem(state: CountryState, onAgain: () -> Unit, actions: CountryActions) {
    val again = MessageAction(written(R.string.ai_again), onAgain)
    if (state.problem != null) {
        val repair = problemAction(state.problem!!, actions.onOpenKey, actions.onOpenUsage, actions.onOpenSettings)
        Message(written(R.string.customs_failed), problemText(state.problem!!, state.detail, state.service), repair ?: again, if (repair == null) null else again)
    } else if (state.missing.isNotEmpty()) {
        val hasFailed = state.sources.isEmpty() || state.isEarlier
        val text = written(if (hasFailed) R.string.customs_no_sources else R.string.customs_partly)
        if (hasFailed) Message(written(R.string.customs_failed), text, again) else Column {
            SmallText(text)
            Pill(again.label, onAgain)
        }
    }
}

@Composable
private fun writtenOn(state: CountryState): String {
    val day = Instant.ofEpochMilli(state.writtenAtMillis).atZone(ZoneId.systemDefault()).toLocalDate()
    return DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(Locale.forLanguageTag(LocalWords.current.language)).format(day)
}

/** Where it comes from, by whom and when, as the licences want it. */
@Composable
private fun Sources(state: CountryState, onAgain: () -> Unit, onOpenLink: (String) -> Unit) = Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
    SmallText(written(R.string.customs_source))
    SmallText(state.writer + ", " + writtenOn(state))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for (url in state.sources) Pill(if ("wikivoyage" in url) CountrySite.Wikivoyage.title else CountrySite.TravelAdvice.title, { onOpenLink(url) })
        Pill(written(R.string.customs_write_again), onAgain)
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
    if (advice.isEmpty()) Text(UNKNOWN, style = MaterialTheme.typography.bodyLarge)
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
private fun dayIn(language: String, day: LocalDate, parts: String = "dMMMM"): String = Locale.forLanguageTag(language).let { DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(it, parts), it).format(day) }

/** The national day first, and always with its date, then the next ones (Denis). */
@Composable
private fun Holidays(holidays: List<Holiday>, today: LocalDate) {
    val language = LocalWords.current.language
    val national = written(R.string.customs_national)
    for (one in holidays) {
        val days = if (one.from == one.to) dayIn(language, one.from, if (one.from.year == today.year) "EEEdMMMM" else "EEEdMMMMy") else dayIn(language, one.from) + " – " + dayIn(language, one.to)
        val title = if (one.isNational) national else one.name
        Text(
            buildAnnotatedString {
                withStyle(SpanStyle(Brand.BlueText, fontWeight = FontWeight.SemiBold)) { append("$title: ") }
                append((if (one.from <= today) written(R.string.customs_now) + ", " else "") + days + if (one.isAbout) " *" else "")
                if (one.isNational && !one.name.equals(national, ignoreCase = true)) append(" · " + one.name)
            },
            style = MaterialTheme.typography.bodyLarge.ofWords(),
        )
    }
    if (holidays.any { it.isAbout }) SmallText("* " + written(R.string.customs_about))
}

/** Two next to each other. Money leads to Google's converter, and the plug to pictures of it, both in a browser (Denis). */
@Composable
private fun Facts(country: String, info: CountryInfo?, language: String, currency: String, onOpenLink: (String) -> Unit) = Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    Heading(written(R.string.customs_facts))
    val name = nameIn(language, country)
    val fixed = remember(country) { CountryFacts.of(country) }
    val plug = fixed?.takeIf { it.plugs.isNotEmpty() }?.let { listOfNotNull(written(R.string.customs_type) + " " + it.plugs.joinToString(", "), it.volts?.plus(" V")).joinToString(" · ") }
    for (two in CountryFact.entries.chunked(2)) Row(Modifier.height(IntrinsicSize.Min), Arrangement.spacedBy(8.dp)) {
        for (fact in two) {
            val title = written(fact.title)
            val text = when (fact) {
                CountryFact.Money -> moneyOf(country, Locale.forLanguageTag(language))
                CountryFact.Languages -> fixed?.languagesIn(language)
                CountryFact.Plug -> plug
                CountryFact.Traffic -> fixed?.drivesLeft?.let { written(if (it) R.string.customs_left else R.string.customs_right) }
                CountryFact.Water, CountryFact.Shops -> info?.facts?.get(fact)?.let { written(it.text) + if (fact == CountryFact.Shops && info.hasMiddayBreak) ". " + written(R.string.customs_shops_midday) else "" }
            }
            val link = when (fact) {
                CountryFact.Money -> stringResource(R.string.customs_money_open) to search(converterWords(country, currency) ?: "$title $name")
                CountryFact.Plug -> stringResource(R.string.customs_plug_open) to search(listOfNotNull(title, name, text?.substringBefore(" ·")).joinToString(" "), isForPictures = true)
                else -> null
            }
            Tile(title, listOf(text ?: UNKNOWN), Modifier.weight(1f).fillMaxHeight(), openLabel = link?.first, onOpen = link?.let { { onOpenLink(it.second) } })
        }
    }
}

/** One thing to know. With [onOpen], it is blue and leads somewhere. */
@Composable
private fun Tile(title: String, lines: List<String>, modifier: Modifier, note: String? = null, openLabel: String? = null, onOpen: (() -> Unit)? = null) = Row(
    modifier.clip(MaterialTheme.shapes.medium).background(if (onOpen == null) Brand.Card else Brand.BlueSoft)
        .then(if (onOpen == null) Modifier.semantics(mergeDescendants = true) {} else Modifier.clickable(onClickLabel = openLabel, role = Role.Button, onClick = onOpen))
        .padding(horizontal = 12.dp, vertical = 9.dp),
    Arrangement.spacedBy(4.dp), Alignment.CenterVertically,
) {
    Column(Modifier.weight(1f)) {
        SmallText(title)
        for (line in lines) Text(line, style = MaterialTheme.typography.titleSmall.ofWords())
        note?.let { SmallText(it) }
    }
    if (onOpen != null) Icon(painterResource(R.drawable.ic_open_topic), contentDescription = null, Modifier.size(20.dp).rotate(-90f), tint = Brand.BlueText)
}

/**
 * For mothers and fathers (Denis). First what official pages say, then what the AI knows, marked as such. What neither knows is said in
 * words, and never guessed.
 */
@Composable
private fun Family(country: String, info: CountryInfo?, isWorking: Boolean, onChangingTables: () -> Unit) = Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    Heading(written(R.string.family))
    val facts = remember(country) { FamilyFacts.of(country) }
    val years = written(R.string.family_years)
    @Composable
    fun official(fact: FamilyFact): List<String> = when (fact) {
        FamilyFact.Breastfeeding -> listOfNotNull(facts.breastfeeding?.let { written(it.words) })
        FamilyFact.CarSeat -> listOfNotNull(
            facts.carSeat?.let { seat ->
                val limits = listOfNotNull(seat.years?.let { "$it $years" }, seat.centimetres?.let { "$it cm" })
                if (limits.isEmpty()) written(R.string.family_needed) else written(R.string.family_up_to) + " " + limits.joinToString(" " + written(R.string.family_or) + " ")
            },
        )
        FamilyFact.TaxiSeat -> if (facts.isTaxiWithoutSeatAllowed) listOf(written(R.string.family_taxi_none)) else emptyList()
        FamilyFact.Trains -> facts.freeTrainsBelow?.let { free -> listOfNotNull("0–${free - 1} $years", facts.halfPriceBelow?.let { "${written(R.string.family_half)}: $free–${it - 1} $years" }) }.orEmpty()
    }

    @Composable
    fun Fact(fact: FamilyFact, modifier: Modifier) {
        val official = official(fact)
        val own = info?.family?.get(fact)?.takeIf { fact in facts.unknown }
        val lines = official + listOfNotNull(own)
        Tile(written(fact.title), lines.ifEmpty { listOf(if (isWorking) "…" else written(R.string.family_unknown)) }, modifier, note = own?.let { written(R.string.family_ai) })
    }
    Fact(FamilyFact.Breastfeeding, Modifier.fillMaxWidth())
    Row(Modifier.height(IntrinsicSize.Min), Arrangement.spacedBy(8.dp)) {
        for (fact in listOf(FamilyFact.CarSeat, FamilyFact.TaxiSeat)) Fact(fact, Modifier.weight(1f).fillMaxHeight())
    }
    Fact(FamilyFact.Trains, Modifier.fillMaxWidth())
    Tile(written(R.string.family_around), listOf(written(R.string.family_tables)), Modifier.fillMaxWidth(), onOpen = onChangingTables)
    if (FamilyFacts.isInEurope(country)) Supermarkets(written(R.string.family_supermarket))
    if (country in FamilyFacts.countries) SmallText(written(R.string.family_source))
}

/** Nobody has entered most of these on the map (Denis). */
@Composable
internal fun Supermarkets(text: String, modifier: Modifier = Modifier) = Row(
    modifier.fillMaxWidth().background(Brand.YellowSoft, MaterialTheme.shapes.medium).padding(horizontal = 12.dp, vertical = 8.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically,
) {
    Icon(painterResource(R.drawable.ic_baby), contentDescription = null, Modifier.size(22.dp), tint = Brand.Navy)
    Text(text, style = MaterialTheme.typography.bodyMedium)
}
