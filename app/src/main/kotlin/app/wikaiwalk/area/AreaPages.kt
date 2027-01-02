package app.wikaiwalk.area

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.wikaiwalk.MainActivity
import app.wikaiwalk.Pages
import app.wikaiwalk.R
import app.wikaiwalk.core.ai.AiModels
import app.wikaiwalk.core.ai.AiService
import app.wikaiwalk.core.area.AreaSaver
import app.wikaiwalk.core.area.AreaState
import app.wikaiwalk.core.area.SavedArea
import app.wikaiwalk.core.map.MapView
import app.wikaiwalk.core.places.Place
import app.wikaiwalk.core.usage.Money
import app.wikaiwalk.map.FrameMap
import app.wikaiwalk.settings.Page
import app.wikaiwalk.settings.Toast
import app.wikaiwalk.ui.Brand
import app.wikaiwalk.ui.GuideFace
import app.wikaiwalk.ui.Message
import app.wikaiwalk.ui.MessageAction
import app.wikaiwalk.ui.RoundButton
import app.wikaiwalk.ui.dateText
import app.wikaiwalk.usage.USUAL_STORY
import app.wikaiwalk.wiki.whereabouts
import java.time.Instant
import java.time.temporal.ChronoUnit
import kotlinx.coroutines.withContext

/** Saving areas for a walk without internet, and what the start page says about them on that walk. */
internal class AreaPages(activity: MainActivity) : Pages(activity) {
    @Composable
    fun New() {
        val user by options.user.collectAsStateWithLifecycle()
        val saved by map.saved.collectAsStateWithLifecycle()
        val bounds = areas.bounds
        val language = user.effective(options.phoneLanguage()).mapLanguage
        val stars = saved.count { it.isStarred && it.article.facts == null && !it.article.isObject && bounds?.contains(it.article.latitude, it.article.longitude) == true }
        val bestKnown = (areas.counted as? Counted.Found)?.places?.spotted?.size?.coerceIn(1, AreaSaver.BEST_KNOWN) ?: AreaSaver.BEST_KNOWN
        NewAreaScreen(
            bounds = bounds,
            counted = areas.counted,
            wishes = areas.wishes,
            hasMap = isMapWanted(),
            isOnMobileData = app.network.isMobileData(),
            stories = StoryOffer(stars, costs(if (stars > 0) stars else bestKnown), user.chosen.name, model(), hasKey(user.global.aiService), user.global.aiService.title, bestKnown),
            hasGeoapifyKey = hasKey(AiService.Geoapify),
            freeIfTooLittle = areas::freeIfTooLittle,
            onWishes = { areas.wishes = it },
            onAgain = areas::countAgain,
            onSave = {
                if (areas.save(isMapWanted())) options.open(Page.Areas)
                else options.toast = Toast(R.string.area_no_room)
            },
            onClose = options::close,
        ) { FrameMap(map, areas.view, language, apps::openLink, areas::move, it) }
    }

    /** The pictures of OpenStreetMap may not be loaded in advance. */
    private fun isMapWanted() = app.settings.effective.value.mapLanguage != null && !map.isLanguageMapImpossible

    private fun askUpdate(area: SavedArea) = areas.askUpdate(area, isMapWanted())

    /** In front of the name of a town: saves it, or loads it again when it is saved. */
    @Composable
    fun TownButton(town: String, at: MapView) {
        val all by areas.all.collectAsStateWithLifecycle()
        val area = remember(all, at) { app.areas.areaAt(at.latitude, at.longitude) }
        val isLoading = area?.state == AreaState.Loading
        val label = stringResource(if (area == null) R.string.area_save_town else if (isLoading) R.string.area_loading_town else R.string.area_update_town, town)
        RoundButton(
            if (area == null || isLoading) R.drawable.ic_save else R.drawable.ic_refresh, label,
            {
                when {
                    area == null -> {
                        areas.choose(at, town)
                        options.openNewArea()
                    }
                    // How far it is.
                    isLoading -> options.open(Page.Areas)
                    else -> askUpdate(area)
                }
            },
            color = if (isLoading) Brand.Bubble else Brand.BlueSoft, iconColor = if (isLoading) Brand.SecondText else Brand.BlueText, size = 32.dp, iconSize = 18.dp,
        )
    }

    /** The model that writes for the chosen profile. */
    @Composable
    private fun model(): String {
        val user by options.user.collectAsStateWithLifecycle()
        val now by app.settings.effective.collectAsStateWithLifecycle()
        return AiModels.find(user.global.aiService, now.aiModels[user.global.aiService]).title
    }

    @Composable
    private fun costs(stories: Int): String {
        val user by options.user.collectAsStateWithLifecycle()
        val rates by app.exchange.rates.collectAsStateWithLifecycle()
        val price = app.modelOf(user.global.aiService).price
        return Money(rates, user.effective(options.phoneLanguage()).currency).text(price.of(USUAL_STORY) * stories)
    }

    @Composable
    fun Saved() {
        val all by areas.all.collectAsStateWithLifecycle()
        val running by areas.running.collectAsStateWithLifecycle()
        val user by options.user.collectAsStateWithLifecycle()
        val saved by map.saved.collectAsStateWithLifecycle()
        SavedAreasScreen(
            all, running,
            profile = user.chosen.name,
            service = user.global.aiService,
            isWaitingForWifi = { !areas.mayLoad(it) },
            newStories = { area ->
                val missing by produceState(0, area, user, saved) { value = if (area.stories.isEmpty()) 0 else areas.withoutStory(area).size }
                if (missing > 0) missing to costs(missing) else null
            },
            actions = SavedAreaActions(
                onStop = areas::stop,
                onGoOn = areas::goOn,
                onUpdate = ::askUpdate,
                onDelete = areas::delete,
                onStories = areas::writeStories,
                onNew = {
                    areas.choose(map.view ?: MapView.of(WORLD_LATITUDE, WORLD_LONGITUDE), town = null)
                    options.openNewArea()
                },
                onClose = options::close,
            ),
        )
    }

    /** Some days before an area is deleted by itself. One after the other. */
    @Composable
    fun OldMessage() {
        val all by areas.all.collectAsStateWithLifecycle()
        val area = all.lastOrNull { it.warnedAtMillis != null && !it.isWarningRead && it.state != AreaState.Loading } ?: return
        Message(
            stringResource(R.string.area_old_title, nameOf(area), dateText(area.deletedAtMillis)),
            stringResource(R.string.area_old_text),
            MessageAction(stringResource(R.string.area_update)) { askUpdate(area) },
            MessageAction(stringResource(R.string.alert_ok)) { areas.onWarningRead(area) },
            GuideFace.Calm,
        )
    }

    /** After a change in the profile that changes the stories. */
    @Composable
    fun StoriesMessage() {
        val all by areas.all.collectAsStateWithLifecycle()
        val user by options.user.collectAsStateWithLifecycle()
        val found by produceState<Pair<SavedArea, Int>?>(null, all, user) { value = areas.withOtherStories(all) }
        val (area, count) = found ?: return
        Message(
            stringResource(R.string.area_other_stories, nameOf(area)),
            pluralStringResource(R.plurals.area_other_stories_text, count, user.chosen.name, count, costs(count)),
            MessageAction(pluralStringResource(R.plurals.area_new_stories, count, count)) { areas.writeStories(area) },
            MessageAction(stringResource(R.string.location_later)) { areas.declineStories(area) },
            GuideFace.Calm,
        )
    }

    /** What is loaded again, from everywhere. */
    @Composable
    fun UpdateQuestion() {
        val all by areas.all.collectAsStateWithLifecycle()
        val user by options.user.collectAsStateWithLifecycle()
        val area = all.firstOrNull { it.id == areas.asked } ?: return
        val stories by produceState(0, area.id, user) { value = areas.storiesOf(area) }
        val name = nameOf(area)
        val isListed = area.state == AreaState.Listed
        UpdateSheet(
            name, isListed,
            StoryOffer(stories, costs(stories), user.chosen.name, model(), hasKey(user.global.aiService), user.global.aiService.title),
            onYes = { withStories ->
                areas.onAnswer()
                areas.update(area, withStories, isMapWanted())
                if (!isListed) options.toast = Toast(R.string.toast_area_update, name)
            },
            onNo = areas::onAnswer,
        )
    }

    private class Ready(val articles: Set<String> = emptySet(), val stories: Set<String> = emptySet())

    /** What can be told without internet, by the keys of the articles. */
    @Composable
    private fun ready(places: List<Place>): Ready {
        val all by areas.all.collectAsStateWithLifecycle()
        val user by options.user.collectAsStateWithLifecycle()
        val articles = places.map { it.article }
        var ready by remember { mutableStateOf(Ready()) }
        LaunchedEffect(all, user, articles.map { it.key }) {
            ready = withContext(app.background) { Ready(app.areas.ready, app.areaExtras.withStory(articles)) }
        }
        return ready
    }

    /** For the list of places: what a tap on "Listen" gives. */
    @Composable
    fun notes(places: List<Place>): @Composable (Place) -> String? {
        val ready = ready(places)
        return { place ->
            val what = when (place.article.key) {
                in ready.stories -> R.string.area_story_ready
                in ready.articles -> R.string.area_article_ready
                else -> null
            }
            listOfNotNull(whereabouts(place).ifEmpty { null }, what?.let { stringResource(it) }).joinToString(", ").ifEmpty { null }
        }
    }

    /** Why the app works although there is no internet. */
    @Composable
    fun Offline(view: MapView?, places: List<Place>) {
        val all by areas.all.collectAsStateWithLifecycle()
        val area = all.firstOrNull { view != null && it.bounds.contains(view.latitude, view.longitude) }
        val stories = ready(places).stories.size
        val hasMap = view != null && app.areas.hasMapAt(view.latitude, view.longitude)
        OfflineMessage(
            listOfNotNull(
                stringResource(if (hasMap) R.string.area_offline_map else R.string.area_offline_no_map),
                if (stories > 0) pluralStringResource(R.plurals.area_offline_stories, stories, stories) else null,
                if (stories == 0 && area?.stories?.isNotEmpty() == true) stringResource(R.string.area_offline_other_profile) else null,
                stringResource(R.string.area_offline_voice),
                area?.takeIf(app.areas::isOld)?.let { stringResource(R.string.area_offline_old, ChronoUnit.DAYS.between(Instant.ofEpochMilli(it.savedAtMillis ?: it.startedAtMillis), Instant.now()).toInt()) },
            ).joinToString(" "),
        )
    }

    private companion object {
        /** While nobody knows where the user is, the frame begins in Florence. */
        const val WORLD_LATITUDE = 43.771
        const val WORLD_LONGITUDE = 11.254
    }
}
