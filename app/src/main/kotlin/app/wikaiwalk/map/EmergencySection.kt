package app.wikaiwalk.map

import android.text.format.DateUtils
import androidx.annotation.DrawableRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.wikaiwalk.R
import app.wikaiwalk.core.settings.namesOfCountry
import app.wikaiwalk.core.sights.EmergencyNumberList
import app.wikaiwalk.core.sights.EmergencyNumbers
import app.wikaiwalk.core.sights.EmergencyPage
import app.wikaiwalk.core.sights.EmergencyService
import app.wikaiwalk.settings.Choice
import app.wikaiwalk.settings.SearchList
import app.wikaiwalk.settings.countryName
import app.wikaiwalk.ui.Brand
import app.wikaiwalk.ui.Pill
import app.wikaiwalk.ui.SmallText

private val SIDE = 20.dp

private val EmergencyService.title get() = when (this) {
    EmergencyService.Police -> R.string.emergency_police
    EmergencyService.Ambulance -> R.string.emergency_ambulance
    EmergencyService.Fire -> R.string.emergency_fire
}

@get:DrawableRes
private val EmergencyService.icon get() = when (this) {
    EmergencyService.Police -> R.drawable.ic_police
    EmergencyService.Ambulance -> R.drawable.ic_ambulance
    EmergencyService.Fire -> R.drawable.ic_fire
}

/** "Spain", or "Spain and France". */
@Composable
internal fun names(countries: List<String>): String {
    val names = countries.map(::countryName)
    return if (names.size < 2) names.joinToString() else stringResource(R.string.emergency_and, names.dropLast(1).joinToString(), names.last())
}

/** The line below the title. */
@Composable
internal fun emergencyHint(page: EmergencyPage): String = when {
    page.countries.isEmpty() -> stringResource(R.string.emergency_unknown)
    page.seenAtMillis != null -> stringResource(R.string.emergency_no_position)
    page.countries.size > 1 -> stringResource(R.string.emergency_border, names(page.countries))
    page.forAll == null && page.each.all { it.own.isEmpty() } -> names(page.countries)
    else -> stringResource(R.string.emergency_hint, names(page.countries))
}

/** The first one in the line of symbols, light red with a white symbol (Denis). */
@Composable
internal fun EmergencyButton(isChosen: Boolean, modifier: Modifier, onChoose: () -> Unit) = Surface(
    modifier,
    shape = CircleShape,
    color = Brand.Emergency,
    border = if (isChosen) BorderStroke(3.dp, Brand.RedText) else null,
) {
    Box(Modifier.selectable(isChosen, role = Role.RadioButton, onClick = onChoose).height(48.dp), Alignment.Center) {
        Icon(painterResource(R.drawable.ic_siren), stringResource(R.string.emergency_title), Modifier.size(27.dp), tint = Color.White)
    }
}

/** The number for everything first. Near a border, what works in both countries. */
@Composable
internal fun EmergencySection(page: EmergencyPage, onCall: (String) -> Unit, onCountry: (String) -> Unit) = Column(Modifier.padding(horizontal = SIDE), Arrangement.spacedBy(8.dp)) {
    val context = LocalContext.current
    val hasSeveral = page.countries.size > 1
    page.seenAtMillis?.let { SmallText(stringResource(R.string.emergency_last, names(page.countries), DateUtils.getRelativeTimeSpanString(context, it, true).toString())) }
    page.forAll?.let { ForAll(it, if (hasSeveral) names(page.countries) else stringResource(R.string.emergency_all), onCall) }
    for (numbers in page.each) {
        if (hasSeveral) {
            val name = countryName(numbers.country)
            Text(if (page.forAll != null) stringResource(R.string.emergency_only_in, name) else name, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleSmall)
        }
        Numbers(numbers, isForAllShown = page.forAll == null, onCall)
    }
    if (page.seenAtMillis != null || page.isChosen || page.countries.isEmpty()) CountryChoice(EmergencyNumberList.countries, onCountry)
    if (page.forAll != null || page.each.any { it.forAll != null || it.own.isNotEmpty() }) SmallText(stringResource(R.string.emergency_source))
}

/** Only what somebody in a hurry needs. */
@Composable
internal fun EmergencyFolded(page: EmergencyPage, onCall: (String) -> Unit) = Box(Modifier.padding(horizontal = SIDE)) {
    val first = page.forAll
    if (first != null) ForAll(first, names(page.countries), onCall) else SmallText(stringResource(R.string.emergency_title), Modifier.padding(vertical = 16.dp))
}

@Composable
private fun Numbers(numbers: EmergencyNumbers, isForAllShown: Boolean, onCall: (String) -> Unit) {
    if (isForAllShown) numbers.forAll?.let { ForAll(it, stringResource(R.string.emergency_all), onCall) }
    for ((service, number) in numbers.own) CallLine(number, stringResource(service.title), onCall) {
        Box(Modifier.size(60.dp, 46.dp).background(Brand.Bubble, MaterialTheme.shapes.medium), Alignment.Center) {
            Icon(painterResource(service.icon), contentDescription = null, Modifier.size(27.dp), tint = Brand.Navy)
        }
    }
    val missing = numbers.missing.map { stringResource(it.title) }
    if (missing.isNotEmpty()) SmallText(stringResource(R.string.emergency_missing, missing.joinToString()))
}

@Composable
private fun ForAll(number: String, title: String, onCall: (String) -> Unit) = CallLine(number, title, onCall, isForAll = true)

@Composable
private fun CallLine(number: String, title: String, onCall: (String) -> Unit, isForAll: Boolean = false, sign: @Composable () -> Unit = {}) = Row(
    Modifier.fillMaxWidth().clip(MaterialTheme.shapes.large).background(if (isForAll) Brand.RedSoft else Color.White)
        .clickable(onClickLabel = stringResource(R.string.emergency_call, number), role = Role.Button) { onCall(number) }
        .then(if (isForAll) Modifier.padding(start = 16.dp, top = 10.dp, end = 8.dp, bottom = 10.dp) else Modifier),
    Arrangement.spacedBy(14.dp),
    Alignment.CenterVertically,
) {
    sign()
    Column(Modifier.weight(1f)) {
        Text(title, style = MaterialTheme.typography.titleMedium)
        if (isForAll) SmallText(stringResource(R.string.emergency_services))
    }
    Text(
        number, color = if (isForAll) Brand.RedText else Brand.Navy, fontWeight = FontWeight.SemiBold,
        style = if (isForAll) MaterialTheme.typography.headlineMedium else MaterialTheme.typography.headlineSmall,
    )
    Box(Modifier.size(44.dp).background(if (isForAll) Brand.RedText else Brand.BlueSoft, CircleShape), Alignment.Center) {
        Icon(painterResource(R.drawable.ic_phone), contentDescription = null, Modifier.size(22.dp), tint = if (isForAll) Color.White else Brand.Blue)
    }
}

@Composable
internal fun CountryChoice(countries: Set<String>, onCountry: (String) -> Unit) {
    var isOpen by rememberSaveable { mutableStateOf(false) }
    Pill(stringResource(R.string.emergency_country), { isOpen = true }, color = Brand.Yellow)
    if (!isOpen) return
    val offered = remember(countries) { countries.sortedBy(::countryName) }
    AlertDialog(
        onDismissRequest = { isOpen = false },
        confirmButton = { TextButton({ isOpen = false }) { Text(stringResource(R.string.cancel)) } },
        title = { Text(stringResource(R.string.emergency_country)) },
        text = {
            SearchList(offered, { namesOfCountry(it) }, moreNamesOf = { namesOfCountry(it, inMany = true) }) { code ->
                Choice(countryName(code), isChosen = false) {
                    isOpen = false
                    onCountry(code)
                }
            }
        },
    )
}
