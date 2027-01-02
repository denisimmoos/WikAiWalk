package app.wikaiwalk.map

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.wikaiwalk.R
import app.wikaiwalk.ai.problemAction
import app.wikaiwalk.ai.problemText
import app.wikaiwalk.core.ai.AiService
import app.wikaiwalk.core.places.Place
import app.wikaiwalk.core.search.MapsLink
import app.wikaiwalk.core.sights.Amenity
import app.wikaiwalk.core.sights.AmenityKind
import app.wikaiwalk.core.sights.CountryPage
import app.wikaiwalk.core.sights.FamilyFacts
import app.wikaiwalk.core.sights.NearbyAmenities
import app.wikaiwalk.core.sights.OpenNow
import app.wikaiwalk.core.sights.TablePlace
import app.wikaiwalk.core.sights.WheelchairAccess
import app.wikaiwalk.core.sights.readableHours
import app.wikaiwalk.settings.countryName
import app.wikaiwalk.ui.Brand
import app.wikaiwalk.ui.GuideFace
import app.wikaiwalk.ui.Message
import app.wikaiwalk.ui.MessageAction
import app.wikaiwalk.ui.Pill
import app.wikaiwalk.ui.RoundButton
import app.wikaiwalk.ui.SmallText
import app.wikaiwalk.ui.lengthText
import app.wikaiwalk.wiki.whereabouts
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.floor

class AmenitiesActions(
    val onKind: (AmenityKind) -> Unit,
    /** About the country. */
    val onInfo: () -> Unit,
    val onEmergency: () -> Unit,
    /** Its emergency numbers. */
    val onCountry: (String) -> Unit,
    /** Back from a place that was searched for to where the user is. */
    val onHere: () -> Unit,
    /** Opens the phone with the number. */
    val onCall: (String) -> Unit,
    val onOpenMaps: (MapsLink) -> Unit,
    val onFurther: () -> Unit,
    val onAgain: () -> Unit,
    val onOpenKey: () -> Unit,
    val onOpenUsage: () -> Unit,
    val onClose: () -> Unit,
)

@get:DrawableRes
internal val AmenityKind.icon get() = when (this) {
    AmenityKind.Toilet, AmenityKind.AccessibleToilet -> R.drawable.ic_toilet
    AmenityKind.ChangingTable -> R.drawable.ic_baby
    AmenityKind.Water -> R.drawable.ic_water
    AmenityKind.Bench -> R.drawable.ic_bench
    AmenityKind.CashMachine -> R.drawable.ic_cash_machine
    AmenityKind.Pharmacy -> R.drawable.ic_pharmacy
    AmenityKind.Police -> R.drawable.ic_police
    AmenityKind.Hospital -> R.drawable.ic_hospital
}

/** Only when somebody has entered it, and not when it is difficult. */
internal val Amenity.isAccessible get() = (kind in TOILETS || kind == AmenityKind.ChangingTable) && wheelchair == WheelchairAccess.Yes
/** The list of changing tables has the baby as its own symbol. */
internal val Amenity.isForBabies get() = kind in TOILETS && hasChangingTable == true
private val TOILETS = listOf(AmenityKind.Toilet, AmenityKind.AccessibleToilet)

/** What each kind is called. [words] is what Google Maps looks for. */
private class Names(@param:StringRes val one: Int, @param:StringRes val many: Int, @param:StringRes val nothing: Int, @param:StringRes val inMaps: Int, val words: String)

private val AmenityKind.names get() = when (this) {
    AmenityKind.Toilet -> Names(R.string.amenities_toilet, R.string.amenities_toilets, R.string.amenities_nothing_toilet, R.string.amenities_maps_toilet, "public toilet")
    AmenityKind.AccessibleToilet -> Names(
        R.string.amenities_toilet, R.string.amenities_accessible, R.string.amenities_nothing_accessible, R.string.amenities_maps_accessible, "wheelchair accessible toilet",
    )
    AmenityKind.ChangingTable -> Names(R.string.amenities_table, R.string.amenities_tables, R.string.amenities_nothing_table, R.string.amenities_maps_table, "baby changing room")
    AmenityKind.Water -> Names(R.string.amenities_water, R.string.amenities_waters, R.string.amenities_nothing_water, R.string.amenities_maps_water, "drinking water")
    AmenityKind.Bench -> Names(R.string.amenities_bench, R.string.amenities_benches, R.string.amenities_nothing_bench, R.string.amenities_maps_bench, "bench")
    AmenityKind.CashMachine -> Names(R.string.amenities_cash, R.string.amenities_cashes, R.string.amenities_nothing_cash, R.string.amenities_maps_cash, "atm")
    AmenityKind.Pharmacy -> Names(R.string.amenities_pharmacy, R.string.amenities_pharmacies, R.string.amenities_nothing_pharmacy, R.string.amenities_maps_pharmacy, "pharmacy")
    AmenityKind.Police -> Names(R.string.amenities_police, R.string.amenities_polices, R.string.amenities_nothing_police, R.string.amenities_maps_police, "police station")
    AmenityKind.Hospital -> Names(R.string.amenities_hospital, R.string.amenities_hospitals, R.string.amenities_nothing_hospital, R.string.amenities_maps_hospital, "hospital")
}

/** What to know about the country, or all of one kind nearby, such as toilets or pharmacies. A tap on one leads there in Google Maps. */
@Composable
internal fun AmenitiesSection(page: AmenitiesPage, listed: List<Amenity>, placeOf: (Amenity) -> Place, actions: AmenitiesActions, isFolded: Boolean, hasPosition: Boolean, now: LocalDateTime, words: CountryWords, country: @Composable (CountryPage) -> Unit) =
    Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp)) {
        val state = page.state
        // Before the folded look, so that the line stays where the user left it.
        val choices = rememberScrollState()
        val asking = if (hasPosition) R.string.amenities_asking else R.string.location_searching
        if (isFolded && page.emergency != null) return@Column EmergencyFolded(page.emergency, actions.onCall)
        if (isFolded) {
            listed.firstOrNull()?.let { Box(Modifier.padding(horizontal = SIDE)) { Line(it, placeOf(it), isChosen = false, now, actions.onOpenMaps, isCountryShown = it.kind.isOnlyInOwnCountry && state.found[page.kind]?.country == null) } }
                ?: SmallText(if (page.isCountryOpen) countryTitle(page.country, words) else stringResource(if (state.isAsking) asking else R.string.amenities_title), Modifier.padding(horizontal = SIDE, vertical = 16.dp))
            return@Column
        }
        Row(Modifier.padding(horizontal = SIDE), Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(if (page.emergency != null) stringResource(R.string.emergency_title) else page.kind?.let { stringResource(it.names.many) } ?: countryTitle(page.country, words), Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineSmall)
                SmallText(
                    when {
                        page.emergency != null -> emergencyHint(page.emergency)
                        page.isCountryOpen -> countryHint(page.country, words)
                        page.away != null -> stringResource(R.string.amenities_hint_away, page.away.name)
                        else -> stringResource(R.string.amenities_hint)
                    },
                )
            }
            RoundButton(R.drawable.ic_close, stringResource(R.string.close), actions.onClose, color = Brand.Close, iconColor = Brand.Navy)
        }
        // Symbols alone, so that they stay in one line (Denis). The heading and TalkBack say the word.
        Choices(page, choices, actions)
        page.away?.let { AwayNote(it, page.emergency != null, actions.onHere) }
        if (page.emergency != null) EmergencySection(page.emergency, actions.onCall, actions.onCountry) else if (page.isCountryOpen) {
            // The page itself needs no internet.
            if (state.problem != null && !state.isAsking) SmallText(stringResource(R.string.amenities_map_failed), Modifier.padding(horizontal = SIDE))
            country(page.country)
        } else Column(Modifier.padding(horizontal = SIDE), Arrangement.spacedBy(10.dp)) { Found(page, listed, placeOf, actions, hasPosition, now) }
    }

/**
 * The red button and the one about the country always stay (Denis). The others slide away below them. When they don't all fit, the last one
 * is cut in half, so that everybody sees that more follows.
 */
@Composable
private fun Choices(page: AmenitiesPage, scroll: ScrollState, actions: AmenitiesActions) = BoxWithConstraints(Modifier.fillMaxWidth()) {
    val chosen = page.kind
    val isEmergency = page.emergency != null
    val kinds = AmenityKind.entries
    val room = maxWidth - SIDE - (LEAST_CHOICE + GAP) * 2
    val most = floor(room / (LEAST_CHOICE + GAP) - 0.5f) + 0.5f
    val step = if (most >= kinds.size) (room - SIDE + GAP) / kinds.size else room / most
    val density = LocalDensity.current
    // One that was cut in half comes into view with a part of the next one.
    LaunchedEffect(chosen, step) {
        if (chosen == null) return@LaunchedEffect
        val at = with(density) { (step * kinds.indexOf(chosen)).toPx() }
        val (one, width) = with(density) { step.toPx() to room.toPx() }
        val from = at + one * 1.5f - width
        val to = (at - one / 2).coerceAtLeast(0f)
        if (scroll.value < from) scroll.animateScrollTo(ceil(from).toInt()) else if (scroll.value > to) scroll.animateScrollTo(to.toInt())
    }
    Row(Modifier.selectableGroup()) {
        Row(Modifier.padding(start = SIDE), Arrangement.spacedBy(GAP)) {
            EmergencyButton(isEmergency, Modifier.width(LEAST_CHOICE), actions.onEmergency)
            Chip(stringResource(R.string.customs_info), R.drawable.ic_info, page.isCountryOpen, Modifier.width(LEAST_CHOICE), actions.onInfo)
        }
        Box(Modifier.weight(1f)) {
            Row(Modifier.horizontalScroll(scroll).padding(start = GAP, end = SIDE), Arrangement.spacedBy(GAP)) {
                for (kind in kinds) {
                    val icon = if (kind == AmenityKind.AccessibleToilet) R.drawable.ic_wheelchair else kind.icon
                    Chip(stringResource(kind.names.many), icon, kind == chosen && !isEmergency, Modifier.width(step - GAP)) { actions.onKind(kind) }
                }
            }
            val isMoved by remember { derivedStateOf { scroll.value > 0 } }
            if (isMoved) Box(Modifier.width(8.dp).height(48.dp).background(Brush.horizontalGradient(listOf(Brand.Navy.copy(alpha = 0.16f), Color.Transparent))))
        }
    }
}

@Composable
private fun Found(page: AmenitiesPage, listed: List<Amenity>, placeOf: (Amenity) -> Place, actions: AmenitiesActions, hasPosition: Boolean, now: LocalDateTime) {
    val state = page.state
    val country = state.found[page.kind]?.country
    // On top, also when some were found (Denis).
    if (page.kind == AmenityKind.ChangingTable && page.country.country?.let(FamilyFacts::isInEurope) == true) Supermarkets(stringResource(R.string.family_supermarket))
    for (one in listed) Line(one, placeOf(one), one == page.chosen, now, actions.onOpenMaps, isCountryShown = one.kind.isOnlyInOwnCountry && country == null)
    // Without a position, the message about it stands below.
    if (state.isAsking && hasPosition) SmallText(stringResource(R.string.amenities_asking), Modifier.semantics { liveRegion = LiveRegionMode.Polite })
    val kind = page.kind ?: return
    val inMaps = kind.names
    // Google Maps looks around the user, or in the town that was searched for.
    fun openMaps(words: String) = actions.onOpenMaps(mapsLink(if (page.away == null) words else words + " in " + page.away.name))
    val openMaps = MessageAction(stringResource(inMaps.inMaps)) { openMaps(inMaps.words) }
    Missing(page, listed.isEmpty(), openMaps, actions.onFurther)
    // What failed may be of another choice.
    state.problem?.takeIf { kind in page.asked && (state.found[kind]?.radiusMeters ?: 0) < page.radiusMeters }?.let {
        Message(
            stringResource(R.string.amenities_failed),
            problemText(it, state.detail, AiService.Geoapify),
            problemAction(it, actions.onOpenKey, actions.onOpenUsage, actions.onOpenKey) ?: MessageAction(stringResource(R.string.search_again), actions.onAgain),
            openMaps,
        )
    }
    // Geoapify can't look for these.
    if (kind == AmenityKind.ChangingTable) Pill(stringResource(R.string.amenities_maps_nursing), { openMaps("breastfeeding room") })
    // OpenStreetMap rarely knows which one is open at night.
    if (page.kind == AmenityKind.Pharmacy && listed.isNotEmpty() && listed.all { it.openNow(now) is OpenNow.Closed }) {
        Pill(stringResource(R.string.amenities_open_pharmacies), { actions.onOpenMaps(mapsLink("pharmacy open now")) }, color = Brand.Yellow)
    }
    if (listed.isNotEmpty() && country != null) SmallText(stringResource(R.string.amenities_only_country, countryName(country)))
    if (listed.isNotEmpty()) SmallText(stringResource(R.string.tapped_source))
}

/** What isn't there as far as the app has looked. */
@Composable
private fun Missing(page: AmenitiesPage, isEmpty: Boolean, openMaps: MessageAction, onFurther: () -> Unit) {
    val state = page.state
    val kind = page.kind ?: return
    if (!state.isMissing(kind) || state.isAsking) return
    val further = if (!state.isWidenable(kind)) null else MessageAction(stringResource(R.string.amenities_further, lengthText(FAR)), onFurther)
    val found = state.found.getValue(kind)
    val words = stringResource(kind.names.nothing, lengthText(found.radiusMeters.toDouble()))
    if (isEmpty && state.problem == null) {
        val country = found.country
        Message(stringResource(R.string.amenities_nothing), if (country == null) words else words + " " + stringResource(R.string.amenities_only_country, countryName(country)), further ?: openMaps, openMaps.takeIf { further != null }, GuideFace.Calm)
    } else {
        SmallText(words)
        further?.let { Pill(it.label, it.onClick) }
    }
}

/** Nobody may take the numbers or the toilets of another town for those around the user. */
@Composable
private fun AwayNote(away: Away, isEmergency: Boolean, onHere: () -> Unit) = Row(
    Modifier.padding(horizontal = SIDE).fillMaxWidth().background(if (isEmergency) Brand.YellowSoft else Brand.Card, MaterialTheme.shapes.medium).padding(start = 14.dp, end = 6.dp),
    Arrangement.spacedBy(8.dp),
    Alignment.CenterVertically,
) {
    Text(stringResource(if (isEmergency) R.string.away_emergency else R.string.away, away.name), Modifier.weight(1f).padding(vertical = 8.dp), style = MaterialTheme.typography.bodySmall)
    Pill(stringResource(R.string.away_back), onHere, color = if (isEmergency) Brand.Yellow else Brand.BlueSoft)
}

@Composable
private fun Chip(text: String, @DrawableRes icon: Int, isChosen: Boolean, modifier: Modifier, onChoose: () -> Unit) = Surface(
    modifier,
    shape = CircleShape,
    color = if (isChosen) Brand.BlueSoft else Color.White,
    contentColor = if (isChosen) Brand.BlueText else Brand.Navy,
    border = if (isChosen) BorderStroke(2.dp, Brand.Blue) else BorderStroke(1.dp, Brand.Line),
) {
    Box(Modifier.selectable(isChosen, role = Role.RadioButton, onClick = onChoose).heightIn(min = 48.dp).padding(horizontal = 4.dp), Alignment.Center) {
        Icon(painterResource(icon), text, Modifier.size(24.dp))
    }
}

@Composable
private fun Badge(@DrawableRes icon: Int, modifier: Modifier) = Box(
    modifier.padding(4.dp).size(22.dp).background(Color.White, CircleShape).padding(1.5.dp).background(Brand.Blue, CircleShape), Alignment.Center,
) { Icon(painterResource(icon), contentDescription = null, Modifier.size(15.dp), tint = Color.White) }

@Composable
private fun Line(amenity: Amenity, place: Place, isChosen: Boolean, now: LocalDateTime, onOpenMaps: (MapsLink) -> Unit, isCountryShown: Boolean = false) = Row(
    Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).background(if (isChosen) Brand.YellowSoft else Color.White)
        .clickable(onClickLabel = stringResource(R.string.amenities_way), role = Role.Button) { onOpenMaps(MapsLink.walkTo(amenity.latitude, amenity.longitude)) }
        .padding(vertical = if (isChosen) 6.dp else 0.dp),
    Arrangement.spacedBy(14.dp),
    Alignment.CenterVertically,
) {
    Box(Modifier.size(60.dp, 56.dp).background(Brand.Bubble, MaterialTheme.shapes.medium), Alignment.Center) {
        Icon(painterResource(amenity.kind.icon), contentDescription = null, Modifier.size(28.dp), tint = Brand.Navy)
        // The text next to it says it too.
        if (amenity.isAccessible) Badge(R.drawable.ic_wheelchair, Modifier.align(Alignment.BottomEnd))
        if (amenity.isForBabies) Badge(R.drawable.ic_baby, Modifier.align(if (amenity.isAccessible) Alignment.BottomStart else Alignment.BottomEnd))
    }
    Column(Modifier.weight(1f)) {
        val isNamed = amenity.name != null && amenity.kind != AmenityKind.CashMachine
        Text(if (isNamed) amenity.name.orEmpty() else stringResource(amenity.kind.names.one), style = MaterialTheme.typography.titleMedium)
        whereabouts(place).ifEmpty { null }?.let { SmallText(it) }
        if (isCountryShown) amenity.country?.let { SmallText(countryName(it)) }
        if (amenity.kind.isOpenAtTimes) {
            if (!isNamed) amenity.name?.let { SmallText(it) }
            OpenLine(amenity, now)
        } else {
            details(amenity).ifEmpty { null }?.let { SmallText(it) }
        }
    }
    Box(Modifier.size(44.dp).background(Brand.BlueSoft, CircleShape), Alignment.Center) {
        Icon(painterResource(R.drawable.ic_way), contentDescription = null, Modifier.size(22.dp), tint = Brand.Blue)
    }
}

/** Hours that the app doesn't understand for sure stand there as they were written. */
@Composable
private fun OpenLine(amenity: Amenity, now: LocalDateTime) {
    val context = LocalContext.current
    fun clock(at: LocalDateTime) = context.clockText(at.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli())
    val state = amenity.openNow(now)
    val text = when (state) {
        OpenNow.Always -> stringResource(R.string.amenities_always_open)
        is OpenNow.Open -> stringResource(R.string.amenities_open_until, clock(state.until))
        is OpenNow.Closed -> {
            val opens = state.opens
            when (opens?.toLocalDate()) {
                null -> stringResource(R.string.amenities_closed)
                now.toLocalDate() -> stringResource(R.string.amenities_opens, clock(opens))
                now.toLocalDate().plusDays(1) -> stringResource(R.string.amenities_opens_tomorrow, clock(opens))
                else -> stringResource(R.string.amenities_opens_on, opens.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.ENGLISH), clock(opens))
            }
        }
        null -> {
            val hours = amenity.openingHours?.let { readableHours(it).joinToString("; ") }
            // Most cash machines are always open, and nobody writes that down.
            if (hours != null || amenity.kind != AmenityKind.CashMachine) SmallText(hours ?: stringResource(R.string.amenities_hours_unknown))
            return
        }
    }
    val end = if (state == OpenNow.Always) text.length else text.indexOfFirst { it == ' ' || it == ',' }.takeIf { it > 0 } ?: text.length
    val color = if (state is OpenNow.Closed) Brand.RedText else Brand.Green
    Text(
        buildAnnotatedString { append(text); addStyle(SpanStyle(color, fontWeight = FontWeight.SemiBold), 0, end) },
        color = Brand.SecondText, style = MaterialTheme.typography.bodySmall,
    )
}

private fun mapsLink(words: String) = MapsLink("geo:0,0?q=" + words.replace(" ", "+"), MapsLink.search(words))

@Composable
private fun details(amenity: Amenity): String = listOfNotNull(
    amenity.hasEmergencyRoom?.let { stringResource(if (it) R.string.amenities_emergency else R.string.amenities_no_emergency) },
    amenity.isFree?.let { stringResource(if (it) R.string.amenities_free else R.string.amenities_paid) },
    if (amenity.isForCustomers) stringResource(R.string.amenities_customers) else null,
    amenity.wheelchair?.let {
        stringResource(
            when (it) {
                WheelchairAccess.Yes -> R.string.amenities_wheelchair
                WheelchairAccess.Limited -> R.string.amenities_wheelchair_limited
                WheelchairAccess.No -> R.string.amenities_wheelchair_no
            },
        )
    },
    if (amenity.isForBabies) stringResource(R.string.amenities_with_table) else null,
    amenity.tablePlace?.takeIf { amenity.kind == AmenityKind.ChangingTable }?.let {
        stringResource(
            when (it) {
                TablePlace.ForAll -> R.string.amenities_table_all
                TablePlace.WomensToilet -> R.string.amenities_table_women
                TablePlace.MensToilet -> R.string.amenities_table_men
                TablePlace.AccessibleToilet -> R.string.amenities_table_accessible
                TablePlace.OwnRoom -> R.string.amenities_table_room
            },
        )
    },
    amenity.openingHours?.takeIf { amenity.kind != AmenityKind.Hospital }?.let { readableHours(it).joinToString("; ") },
).joinToString(", ").replaceFirstChar { it.uppercase() }

private val SIDE = 20.dp
private val GAP = 6.dp
private val LEAST_CHOICE = 54.dp
private const val FAR = NearbyAmenities.FAR_METERS.toDouble()
