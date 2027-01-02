package app.wikaiwalk.map

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
import app.wikaiwalk.core.places.Place
import app.wikaiwalk.core.search.MapsLink
import app.wikaiwalk.core.sights.Amenity
import app.wikaiwalk.core.sights.AmenityKind
import app.wikaiwalk.core.sights.NearbyAmenities
import app.wikaiwalk.core.sights.WheelchairAccess
import app.wikaiwalk.core.sights.readableHours
import app.wikaiwalk.ui.Brand
import app.wikaiwalk.ui.GuideFace
import app.wikaiwalk.ui.Message
import app.wikaiwalk.ui.MessageAction
import app.wikaiwalk.ui.Pill
import app.wikaiwalk.ui.RoundButton
import app.wikaiwalk.ui.SmallText
import app.wikaiwalk.ui.lengthText
import app.wikaiwalk.wiki.whereabouts

class AmenitiesActions(
    /** Null for the nearest of each. */
    val onKind: (AmenityKind?) -> Unit,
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
    AmenityKind.Water -> R.drawable.ic_water
    AmenityKind.Bench -> R.drawable.ic_bench
}

/** Only when somebody has entered it, and not when it is difficult. */
internal val Amenity.isAccessible get() = kind in TOILETS && wheelchair == WheelchairAccess.Yes
private val TOILETS = listOf(AmenityKind.Toilet, AmenityKind.AccessibleToilet)

/** What each kind is called. [words] is what Google Maps looks for. */
private class Names(@param:StringRes val one: Int, @param:StringRes val many: Int, @param:StringRes val nothing: Int, @param:StringRes val inMaps: Int, val words: String)

private val AmenityKind.names get() = when (this) {
    AmenityKind.Toilet -> Names(R.string.amenities_toilet, R.string.amenities_toilets, R.string.amenities_nothing_toilet, R.string.amenities_maps_toilet, "public toilet")
    AmenityKind.AccessibleToilet -> Names(
        R.string.amenities_toilet, R.string.amenities_accessible, R.string.amenities_nothing_accessible, R.string.amenities_maps_accessible, "wheelchair accessible toilet",
    )
    AmenityKind.Water -> Names(R.string.amenities_water, R.string.amenities_waters, R.string.amenities_nothing_water, R.string.amenities_maps_water, "drinking water")
    AmenityKind.Bench -> Names(R.string.amenities_bench, R.string.amenities_benches, R.string.amenities_nothing_bench, R.string.amenities_maps_bench, "bench")
}

/** The nearest toilet, drinking water and bench, or all of one kind. A tap on one leads there in Google Maps. */
@Composable
internal fun AmenitiesSection(page: AmenitiesPage, listed: List<Amenity>, placeOf: (Amenity) -> Place, actions: AmenitiesActions, isFolded: Boolean, hasPosition: Boolean) =
    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp), Arrangement.spacedBy(10.dp)) {
        val state = page.state
        val asking = if (hasPosition) R.string.amenities_asking else R.string.location_searching
        if (isFolded) {
            listed.firstOrNull()?.let { Line(it, placeOf(it), isChosen = false, actions.onOpenMaps) }
                ?: SmallText(stringResource(if (state.isAsking) asking else R.string.amenities_title), Modifier.padding(vertical = 16.dp))
            return@Column
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(page.kind?.names?.many ?: R.string.amenities_title), Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineSmall)
                SmallText(stringResource(R.string.amenities_hint))
            }
            RoundButton(R.drawable.ic_close, stringResource(R.string.close), actions.onClose, color = Brand.Close, iconColor = Brand.Navy)
        }
        // Symbols alone, so that they stay in one line (Denis). The heading and TalkBack say the word.
        Row(Modifier.selectableGroup(), Arrangement.spacedBy(7.dp)) {
            for (kind in listOf(null) + AmenityKind.entries) {
                val icon = if (kind == AmenityKind.AccessibleToilet) R.drawable.ic_wheelchair else kind?.icon
                Chip(stringResource(kind?.names?.many ?: R.string.amenities_all), icon, kind == page.kind, Modifier.weight(1f)) { actions.onKind(kind) }
            }
        }
        for (one in listed) Line(one, placeOf(one), one == page.chosen, actions.onOpenMaps)
        // Without a position, the message about it stands below.
        if (state.isAsking && hasPosition) SmallText(stringResource(asking), Modifier.semantics { liveRegion = LiveRegionMode.Polite })
        val inMaps = (page.kind ?: AmenityKind.Toilet).names
        val openMaps = MessageAction(stringResource(inMaps.inMaps)) { actions.onOpenMaps(MapsLink("geo:0,0?q=" + inMaps.words.replace(" ", "+"), MapsLink.search(inMaps.words))) }
        Missing(page, listed.isEmpty(), openMaps, actions.onFurther)
        // What failed may be of another choice.
        state.problem?.takeIf { AmenityKind.of(page.kind).any { kind -> kind in page.asked } }?.let {
            Message(
                stringResource(R.string.amenities_failed),
                problemText(it, state.detail, AiService.Geoapify),
                problemAction(it, actions.onOpenKey, actions.onOpenUsage, actions.onOpenKey) ?: MessageAction(stringResource(R.string.search_again), actions.onAgain),
                openMaps,
            )
        }
        if (listed.isNotEmpty()) SmallText(stringResource(R.string.tapped_source))
    }

/** What isn't there as far as the app has looked. */
@Composable
private fun Missing(page: AmenitiesPage, isEmpty: Boolean, openMaps: MessageAction, onFurther: () -> Unit) {
    val state = page.state
    val missing = state.missing(page.kind)
    if (missing.isEmpty() || state.isAsking) return
    val further = if (state.widenable(page.kind).isEmpty()) null else MessageAction(stringResource(R.string.amenities_further, lengthText(FAR)), onFurther)
    @Composable
    fun within(kind: AmenityKind) = lengthText(state.found.getValue(kind).radiusMeters.toDouble())
    if (isEmpty && state.problem == null) {
        val text = if (page.kind == null) R.string.amenities_nothing_all else page.kind.names.nothing
        Message(stringResource(R.string.amenities_nothing), stringResource(text, within(missing.first())), further ?: openMaps, openMaps.takeIf { further != null }, GuideFace.Calm)
    } else {
        for (kind in missing) SmallText(stringResource(kind.names.nothing, within(kind)))
        further?.let { Pill(it.label, it.onClick) }
    }
}

@Composable
private fun Chip(text: String, @DrawableRes icon: Int?, isChosen: Boolean, modifier: Modifier, onChoose: () -> Unit) = Surface(
    modifier,
    shape = CircleShape,
    color = if (isChosen) Brand.BlueSoft else Color.White,
    contentColor = if (isChosen) Brand.BlueText else Brand.Navy,
    border = if (isChosen) BorderStroke(2.dp, Brand.Blue) else BorderStroke(1.dp, Brand.Line),
) {
    Box(Modifier.selectable(isChosen, role = Role.RadioButton, onClick = onChoose).heightIn(min = 48.dp).padding(horizontal = 4.dp), Alignment.Center) {
        if (icon == null) Text(text, style = MaterialTheme.typography.titleSmall, maxLines = 1) else Icon(painterResource(icon), text, Modifier.size(24.dp))
    }
}

@Composable
private fun Line(amenity: Amenity, place: Place, isChosen: Boolean, onOpenMaps: (MapsLink) -> Unit) = Row(
    Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).background(if (isChosen) Brand.YellowSoft else Color.White)
        .clickable(onClickLabel = stringResource(R.string.amenities_way), role = Role.Button) { onOpenMaps(MapsLink.walkTo(amenity.latitude, amenity.longitude)) }
        .padding(vertical = if (isChosen) 6.dp else 0.dp),
    Arrangement.spacedBy(14.dp),
    Alignment.CenterVertically,
) {
    Box(Modifier.size(60.dp, 56.dp).background(Brand.Bubble, MaterialTheme.shapes.medium), Alignment.Center) {
        Icon(painterResource(amenity.kind.icon), contentDescription = null, Modifier.size(28.dp), tint = Brand.Navy)
        // The text next to it says it too.
        if (amenity.isAccessible) Box(
            Modifier.align(Alignment.BottomEnd).padding(4.dp).size(22.dp).background(Color.White, CircleShape).padding(1.5.dp).background(Brand.Blue, CircleShape), Alignment.Center,
        ) { Icon(painterResource(R.drawable.ic_wheelchair), contentDescription = null, Modifier.size(15.dp), tint = Color.White) }
    }
    Column(Modifier.weight(1f)) {
        Text(stringResource(amenity.kind.names.one), style = MaterialTheme.typography.titleMedium)
        whereabouts(place).ifEmpty { null }?.let { SmallText(it) }
        details(amenity).ifEmpty { null }?.let { SmallText(it) }
    }
    Box(Modifier.size(44.dp).background(Brand.BlueSoft, CircleShape), Alignment.Center) {
        Icon(painterResource(R.drawable.ic_way), contentDescription = null, Modifier.size(22.dp), tint = Brand.Blue)
    }
}

@Composable
private fun details(amenity: Amenity): String = listOfNotNull(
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
    amenity.openingHours?.let { readableHours(it).joinToString("; ") },
).joinToString(", ").replaceFirstChar { it.uppercase() }

private const val FAR = NearbyAmenities.FAR_METERS.toDouble()
