package app.wikaiwalk.area

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.wikaiwalk.R
import app.wikaiwalk.ai.problemText
import app.wikaiwalk.core.ai.AiService
import app.wikaiwalk.core.area.AreaFinder
import app.wikaiwalk.core.area.AreaSaver
import app.wikaiwalk.core.area.AreaSize
import app.wikaiwalk.core.area.AreaState
import app.wikaiwalk.core.area.AreaWishes
import app.wikaiwalk.core.area.Bounds
import app.wikaiwalk.core.area.SavedArea
import app.wikaiwalk.core.area.SavedAreas
import app.wikaiwalk.core.area.megabytes
import app.wikaiwalk.settings.SubScreen
import app.wikaiwalk.settings.languageName
import app.wikaiwalk.ui.BigButton
import app.wikaiwalk.ui.BottomSheet
import app.wikaiwalk.ui.Brand
import app.wikaiwalk.ui.Confirmation
import app.wikaiwalk.ui.Pill
import app.wikaiwalk.ui.RoundButton
import app.wikaiwalk.ui.SmallText
import app.wikaiwalk.ui.dateText
import app.wikaiwalk.ui.lengthText

/** What the AI could write for the places with a star, and for how much. */
class StoryOffer(val count: Int, val costs: String, val profile: String, val model: String, val hasKey: Boolean, val service: String, /** Without a star. */ val bestKnown: Int = AreaSaver.BEST_KNOWN)

/** The frame on the [map] is what is saved. */
@Composable
fun NewAreaScreen(
    bounds: Bounds?,
    counted: Counted,
    wishes: AreaWishes,
    hasMap: Boolean,
    isOnMobileData: Boolean,
    stories: StoryOffer,
    hasGeoapifyKey: Boolean,
    /** How many bytes are free, or null when there is room for so many. */
    freeIfTooLittle: (Long) -> Long?,
    onWishes: (AreaWishes) -> Unit,
    onAgain: () -> Unit,
    onSave: () -> Unit,
    onClose: () -> Unit,
    map: @Composable (Modifier) -> Unit,
) {
    val isTooLarge = bounds?.isSmallEnough == false
    val found = (counted as? Counted.Found)?.takeUnless { isTooLarge }
    val size = if (found == null || bounds == null) null else AreaSize.of(bounds, found.places.spotted.size, hasMap, found.toLoad.size)
    val tooLarge = stringResource(R.string.area_too_large, lengthText(Bounds.LONGEST_METERS))
    val free = size?.let { freeIfTooLittle(it.all) }
    SubScreen(
        stringResource(R.string.area_new), onClose, R.drawable.ic_place,
        footer = {
            Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterHorizontally) {
                BigButton(
                    if (size == null) stringResource(R.string.area_save) else stringResource(R.string.area_save_size, megabytes(size.all)),
                    onSave, Modifier.fillMaxWidth(), Brand.Yellow, Brand.Navy, enabled = size != null && free == null,
                )
                if (free != null || counted !is Counted.Failed) SmallText(
                    if (free != null) stringResource(R.string.area_no_room_for_it, megabytes(free)) else if (isTooLarge) tooLarge else stringResource(
                        when {
                            !isOnMobileData -> R.string.area_on_wifi
                            wishes.mobileData -> R.string.area_with_mobile_data
                            else -> R.string.area_waits_for_wifi
                        },
                    ),
                    Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                )
            }
        },
    ) {
        Text(stringResource(R.string.area_new_text))
        map(Modifier.fillMaxWidth().height(270.dp))
        Heading(stringResource(R.string.area_always))
        when {
            isTooLarge -> Text(tooLarge)
            counted is Counted.Failed -> {
                Text(stringResource(if (counted.isBusy) R.string.area_busy else R.string.area_not_counted))
                Pill(stringResource(R.string.area_try_again), onAgain)
            }
            found == null || size == null -> SmallText(stringResource(R.string.area_counting))
            else -> {
                val count = found.places.spotted.size
                val rows = listOfNotNull(
                    if (hasMap) stringResource(R.string.area_row_map) to stringResource(R.string.area_megabytes, megabytes(size.map)) else null,
                    pluralStringResource(R.plurals.area_row_places, count, count) to stringResource(R.string.area_megabytes, megabytes(size.articles)),
                    stringResource(R.string.area_row_pictures) to stringResource(R.string.area_megabytes, megabytes(size.pictures)),
                    if (found.toLoad.isEmpty()) null else
                        stringResource(R.string.area_row_translator, found.toLoad.joinToString(", ", transform = ::languageName)) to stringResource(R.string.area_megabytes_once, megabytes(size.translator)),
                )
                Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium, color = Brand.Card) {
                    Column(Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
                        rows.forEachIndexed { number, (what, much) ->
                            if (number > 0) HorizontalDivider(color = Brand.Line)
                            Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}.padding(vertical = 10.dp), Arrangement.spacedBy(12.dp)) {
                                Text(what, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                                Text(much, color = Brand.SecondText, textAlign = TextAlign.End, style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }
                }
                if (found.places.isCut) SmallText(stringResource(R.string.area_most, AreaFinder.MOST))
                if (!hasMap) SmallText(stringResource(R.string.area_no_map))
                SmallText(stringResource(R.string.area_voice))
            }
        }
        Heading(stringResource(R.string.area_wishes))
        Wish(
            stringResource(R.string.area_stories),
            when {
                !stories.hasKey -> stringResource(R.string.area_stories_no_key, stories.service)
                stories.count == 0 -> pluralStringResource(R.plurals.area_stories_no_stars, stories.bestKnown, stories.bestKnown, stories.costs, stories.model, stories.profile)
                else -> pluralStringResource(R.plurals.area_stories_text, stories.count, stories.count, stories.costs, stories.model, stories.profile)
            },
            wishes.stories, stories.hasKey,
        ) { onWishes(wishes.copy(stories = it)) }
        Wish(
            stringResource(R.string.area_hours), stringResource(if (hasGeoapifyKey) R.string.area_hours_text else R.string.area_hours_no_key),
            wishes.hours, hasGeoapifyKey,
        ) { onWishes(wishes.copy(hours = it)) }
        Heading(stringResource(R.string.area_internet))
        Wish(
            stringResource(R.string.area_mobile), stringResource(if (wishes.mobileData) R.string.area_mobile_on else R.string.area_mobile_off),
            wishes.mobileData, true,
        ) { onWishes(wishes.copy(mobileData = it)) }
        Heading(stringResource(R.string.area_not_saved))
        SmallText(stringResource(R.string.area_not_saved_text))
        SmallText(stringResource(R.string.area_kept, SavedAreas.KEPT_DAYS))
    }
}

@Composable
private fun Heading(text: String) = Text(text, Modifier.padding(top = 6.dp).semantics { heading() }, style = MaterialTheme.typography.titleSmall)

/** Something that the user can have in addition. */
@Composable
private fun Wish(title: String, text: String, isOn: Boolean, isPossible: Boolean, onSwitch: (Boolean) -> Unit) = Row(
    Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).background(Brand.Card)
        .toggleable(isOn && isPossible, enabled = isPossible, role = Role.Switch, onValueChange = onSwitch).padding(horizontal = 16.dp, vertical = 12.dp),
    Arrangement.spacedBy(12.dp),
    Alignment.CenterVertically,
) {
    Column(Modifier.weight(1f)) {
        Text(title, style = MaterialTheme.typography.titleSmall)
        SmallText(text)
    }
    Switch(isOn && isPossible, onCheckedChange = null, enabled = isPossible)
}

class SavedAreaActions(
    val onStop: (SavedArea) -> Unit,
    val onGoOn: (SavedArea) -> Unit,
    val onUpdate: (SavedArea) -> Unit,
    val onDelete: (SavedArea) -> Unit,
    /** For the profile of now, from the saved articles. */
    val onStories: (SavedArea) -> Unit,
    val onNew: () -> Unit,
    val onClose: () -> Unit,
)

@Composable
fun SavedAreasScreen(
    areas: List<SavedArea>,
    running: String?,
    profile: String,
    service: AiService,
    isWaitingForWifi: (SavedArea) -> Boolean,
    /** How many stories the profile of now doesn't have yet, and what they cost. */
    newStories: @Composable (SavedArea) -> Pair<Int, String>?,
    actions: SavedAreaActions,
) {
    var asked by rememberSaveable { mutableStateOf<String?>(null) }
    SubScreen(
        stringResource(R.string.areas_title), actions.onClose, R.drawable.ic_place,
        footer = {
            BigButton(stringResource(if (areas.isEmpty()) R.string.area_new else R.string.area_another), actions.onNew, Modifier.fillMaxWidth(), Brand.Yellow, Brand.Navy)
        },
    ) {
        if (areas.isEmpty()) Text(stringResource(R.string.areas_none))
        for (area in areas) key(area.id) {
            Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium, color = Brand.Card) {
                Column(Modifier.padding(16.dp), Arrangement.spacedBy(8.dp)) {
                    if (area.state == AreaState.Loading) {
                        Text(nameOf(area), style = MaterialTheme.typography.titleMedium)
                        Loading(area, isRunning = running == area.id, isOtherRunning = running != null, isWaitingForWifi(area)) { actions.onStop(area) }
                    } else {
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(nameOf(area), style = MaterialTheme.typography.titleMedium)
                                if (area.state == AreaState.Listed) SmallText(stringResource(R.string.area_listed)) else {
                                    if (area.isReady) ReadySign()
                                    SmallText(stringResource(R.string.area_line, megabytes(area.bytes), dateText(area.savedAtMillis ?: area.startedAtMillis)))
                                    SmallText(if (area.deletedAtMillis > System.currentTimeMillis()) stringResource(R.string.area_deleted_on, dateText(area.deletedAtMillis)) else stringResource(R.string.area_deleted_soon))
                                }
                            }
                            if (area.state == AreaState.Listed) Pill(stringResource(R.string.area_load), { actions.onUpdate(area) }, color = Brand.Yellow)
                            else if (area.state == AreaState.Saved) Pill(stringResource(R.string.area_update), { actions.onUpdate(area) })
                            else Pill(stringResource(R.string.area_go_on), { actions.onGoOn(area) }, color = Brand.Yellow)
                            RoundButton(R.drawable.ic_delete, stringResource(R.string.area_delete, nameOf(area)), { asked = area.id }, color = Brand.Card, iconColor = Brand.RedText)
                        }
                        Problems(area, service)
                        newStories(area)?.let { (count, costs) ->
                            HorizontalDivider(color = Brand.Line)
                            SmallText(pluralStringResource(R.plurals.area_new_stories_text, count, profile, count, costs))
                            Pill(pluralStringResource(R.plurals.area_new_stories, count, count), { actions.onStories(area) }, color = Brand.Yellow)
                        }
                    }
                }
            }
        }
        if (areas.isNotEmpty()) SmallText(stringResource(R.string.areas_together, megabytes(areas.sumOf { it.bytes })))
        SmallText(stringResource(R.string.area_kept, SavedAreas.KEPT_DAYS))
    }
    areas.firstOrNull { it.id == asked }?.let { area ->
        Confirmation(
            stringResource(R.string.area_delete, nameOf(area)), stringResource(R.string.area_delete_text), stringResource(R.string.area_delete_yes),
            onYes = {
                asked = null
                actions.onDelete(area)
            },
            onNo = { asked = null },
        )
    }
}

/** Loads an area again. New stories are off until the user wants to pay for them. */
@Composable
fun UpdateSheet(name: String, /** Only known from a backup. */ isListed: Boolean, stories: StoryOffer, onYes: (withStories: Boolean) -> Unit, onNo: () -> Unit) = BottomSheet(onNo) {
    var withStories by rememberSaveable { mutableStateOf(false) }
    Text(stringResource(if (isListed) R.string.area_load_title else R.string.area_update_title, name), style = MaterialTheme.typography.headlineSmall)
    Text(stringResource(if (isListed) R.string.area_load_text else R.string.area_update_text, SavedAreas.KEPT_DAYS), color = Brand.SecondText)
    Wish(
        stringResource(if (isListed) R.string.area_load_stories else R.string.area_update_stories),
        if (!stories.hasKey) stringResource(R.string.area_stories_no_key, stories.service)
        else pluralStringResource(if (isListed) R.plurals.area_load_stories_text else R.plurals.area_update_stories_text, stories.count, stories.count, stories.costs, stories.model, stories.profile),
        withStories, stories.hasKey && stories.count > 0,
    ) { withStories = it }
    BigButton(stringResource(if (isListed) R.string.area_load else R.string.area_update), { onYes(withStories && stories.hasKey) }, Modifier.fillMaxWidth().padding(top = 6.dp), Brand.Yellow, Brand.Navy)
    BigButton(stringResource(R.string.cancel), onNo, Modifier.fillMaxWidth(), color = Brand.Bubble, textColor = Brand.Navy)
}

@Composable
private fun ReadySign() = Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
    Icon(painterResource(R.drawable.ic_check), contentDescription = null, Modifier.size(16.dp), tint = Brand.Green)
    Text(stringResource(R.string.area_ready), color = Brand.Green, style = MaterialTheme.typography.titleSmall)
}

/** Until the first articles are there, nobody knows the name of an area without a town. */
@Composable
internal fun nameOf(area: SavedArea) = area.name.ifEmpty { stringResource(R.string.area_unnamed) }

@Composable
private fun Loading(area: SavedArea, isRunning: Boolean, isOtherRunning: Boolean, isWaitingForWifi: Boolean, onStop: () -> Unit) {
    SmallText(
        when {
            isWaitingForWifi -> stringResource(if (area.wishes.mobileData || area.storiesOnly) R.string.area_waiting_internet else R.string.area_waiting_wifi)
            !isRunning -> stringResource(if (isOtherRunning) R.string.area_waiting else R.string.area_waiting_server)
            area.storiesOnly -> stringResource(R.string.area_loading_stories)
            area.total == 0 -> stringResource(R.string.area_loading_list)
            area.done == 0 -> stringResource(R.string.area_loading_map)
            area.done == area.total -> stringResource(R.string.area_loading_rest)
            else -> stringResource(R.string.area_loading, area.done, area.total)
        },
    )
    if (!area.storiesOnly) {
        val part = if (area.total == 0) 0f else area.done.toFloat() / area.total
        LinearProgressIndicator({ part }, Modifier.fillMaxWidth().height(6.dp).clip(CircleShape), color = Brand.Blue, trackColor = Brand.Track, drawStopIndicator = {})
    }
    SmallText(stringResource(if (area.wishes.mobileData || area.storiesOnly) R.string.area_leave_internet else R.string.area_leave))
    Pill(stringResource(R.string.area_stop), onStop)
}

@Composable
private fun Problems(area: SavedArea, service: AiService) {
    val lines = listOfNotNull(
        when (area.state) {
            AreaState.Full -> stringResource(R.string.area_full)
            AreaState.Stopped -> stringResource(R.string.area_stopped, area.done, area.total)
            else -> null
        },
        if (area.missing > 0) pluralStringResource(R.plurals.area_missing, area.missing, area.missing) else null,
        if (area.state == AreaState.Saved && area.isMapWanted && !area.hasMap) stringResource(R.string.area_map_missing) else null,
        if (area.untranslated.isNotEmpty()) stringResource(R.string.area_untranslated, area.untranslated.joinToString(", ", transform = ::languageName)) else null,
        area.storyProblem?.let { stringResource(R.string.area_stories_stopped) + " " + problemText(it, null, service) },
        area.hoursProblem?.let { stringResource(R.string.area_hours_stopped) + " " + problemText(it, null, AiService.Geoapify) },
    )
    for (line in lines) Text(line, style = MaterialTheme.typography.bodySmall)
}

/** Says on the walk that everything is fine. */
@Composable
fun OfflineMessage(text: String) = Surface(
    Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite },
    shape = MaterialTheme.shapes.medium,
    color = Brand.BlueSoft,
) {
    Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), Arrangement.spacedBy(2.dp)) {
        Text(stringResource(R.string.area_offline), style = MaterialTheme.typography.titleSmall)
        SmallText(text)
    }
}
