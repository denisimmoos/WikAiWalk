package app.wikaiwalk.area

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import app.wikaiwalk.WikAiWalkApplication
import app.wikaiwalk.core.area.AreaPlaces
import app.wikaiwalk.core.area.AreaSaver
import app.wikaiwalk.core.area.AreaSize
import app.wikaiwalk.core.area.AreaState
import app.wikaiwalk.core.area.AreaWishes
import app.wikaiwalk.core.area.Bounds
import app.wikaiwalk.core.area.NoRoomException
import app.wikaiwalk.core.area.SavedArea
import app.wikaiwalk.core.map.MapScreen
import app.wikaiwalk.core.map.MapView
import app.wikaiwalk.core.wiki.Article
import app.wikaiwalk.core.wiki.WikiException
import app.wikaiwalk.core.wiki.WikiProblem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** What is in the frame. */
sealed interface Counted {
    data object Asking : Counted

    /** [toLoad] are the languages that the translator still needs. */
    data class Found(val places: AreaPlaces, val toLoad: List<String>) : Counted

    /** Wikipedia can't be reached, or [isBusy]. */
    data class Failed(val isBusy: Boolean) : Counted
}

/** The area that the user is choosing, and the saved ones. */
class AreaViewModel(private val app: WikAiWalkApplication) : ViewModel() {
    val all: StateFlow<List<SavedArea>> = app.areas.all
    val running: StateFlow<String?> = app.areaWork.running

    var view by mutableStateOf(MapView.of(0.0, 0.0))
        private set
    var bounds by mutableStateOf<Bounds?>(null)
        private set
    var counted by mutableStateOf<Counted>(Counted.Asking)
        private set
    var wishes by mutableStateOf(AreaWishes())

    /** The town that the user has searched for. */
    private var town: Pair<String, MapView>? = null
    private var isNew = false
    private var tries by mutableIntStateOf(0)

    init {
        viewModelScope.launch {
            snapshotFlow { bounds to tries }.collectLatest { (bounds, _) ->
                counted = Counted.Asking
                if (bounds == null || !bounds.isSmallEnough) return@collectLatest
                // A long way over the map costs no requests.
                delay(STILL_MILLIS)
                counted = count(bounds)
                for (wait in WAITS_MILLIS) {
                    if (counted !is Counted.Failed && (counted as? Counted.Found)?.places?.isPart != true) break
                    delay(wait)
                    val again = count(bounds)
                    // What is known already is better than nothing.
                    if (again is Counted.Found || counted is Counted.Failed) counted = again
                }
            }
        }
    }

    private suspend fun count(bounds: Bounds): Counted = withContext(Dispatchers.Default) {
        try {
            val places = app.areaFinder.find(app.wikipedia, bounds, areAllNeeded = false)
            val to = app.settings.effective.value.language
            Counted.Found(places, places.languages.filter { it != to && (app.translator.missing(it, to) ?: 0) > 0 })
        } catch (e: WikiException) {
            Counted.Failed(isBusy = e.problem != WikiProblem.NoConnection)
        }
    }

    fun countAgain() {
        tries++
    }

    /** Begins with the frame around the middle of [from]. */
    fun choose(from: MapView, town: String?) {
        this.town = town?.let { it to from }
        wishes = AreaWishes()
        view = from.level
        bounds = null
        isNew = true
    }

    /** Whenever the map has its size, and after every movement. */
    fun move(how: MapView.() -> MapView, screen: MapScreen, width: Double, height: Double) {
        view = view.how()
        if (isNew) {
            isNew = false
            val now = Bounds.of(view, screen, width, height)
            view = view.zoomed(maxOf(now.widthMeters, now.heightMeters) / USUAL_METERS, screen)
        }
        bounds = Bounds.of(view, screen, width, height)
    }

    /** False when the phone is full. */
    fun save(isMapWanted: Boolean): Boolean {
        val bounds = bounds ?: return true
        val name = town?.takeIf { (_, at) -> bounds.contains(at.latitude, at.longitude) }?.first.orEmpty()
        try {
            app.areas.add(name, bounds, wishes, isMapWanted)
        } catch (_: NoRoomException) {
            return false
        }
        app.areaWork.start()
        return true
    }

    fun stop(area: SavedArea) = app.areas.change(area.id) { copy(state = if (storiesOnly) AreaState.Saved else AreaState.Stopped, storiesOnly = false) }

    fun goOn(area: SavedArea) {
        app.areas.goOn(area.id)
        app.areaWork.start()
    }

    /** The area that the user wants to load again, until they have said how. */
    var asked by mutableStateOf<String?>(null)
        private set

    fun askUpdate(area: SavedArea, isMapWanted: Boolean) = when {
        // Stories cost money, and the backup may be old.
        area.savedAtMillis != null || area.state == AreaState.Listed && area.wishes.stories -> asked = area.id
        // It was never complete. What is there needn't be loaded again, unless it is old.
        area.state != AreaState.Listed && area.warnedAtMillis == null -> goOn(area)
        else -> {
            app.areas.update(area.id, isMapWanted)
            app.areaWork.start()
        }
    }

    fun onAnswer() {
        asked = null
    }

    /** Only [withStories] costs anything. */
    fun update(area: SavedArea, withStories: Boolean, isMapWanted: Boolean) {
        if (area.state == AreaState.Listed) app.areas.loadListed(area.id, withStories, isMapWanted)
        else app.areas.refresh(area.id, withStories, isMapWanted)
        app.areaWork.start()
    }

    fun writeStories(area: SavedArea) {
        app.areas.writeStories(area.id)
        app.areaWork.start()
    }

    fun delete(area: SavedArea) {
        app.scope.launch(Dispatchers.IO) {
            app.areas.delete(area.id)
            app.areaWork.schedule()
        }
    }

    /** The user knows now that it will be deleted. */
    fun onWarningRead(area: SavedArea) = app.areas.change(area.id) { copy(isWarningRead = true) }

    /** Null when there is enough room for so many bytes. */
    fun freeIfTooLittle(bytes: Long): Long? = app.areas.freeBytes.takeIf { it < bytes + AreaSize.RESERVE }

    fun mayLoad(area: SavedArea) = app.areaWork.mayLoad(area)

    /** The starred places of an area, and those that had a story before. */
    private fun forStories(area: SavedArea): List<Article> {
        val stars = app.areaExtras.starred()
        return app.areas.content(area.id).articles.filter { article -> article.key in area.stories || stars.any { it.key == article.key || it.wikidataId != null && it.wikidataId == article.wikidataId } }
    }

    /** How many stories the AI would write for all of them. */
    suspend fun storiesOf(area: SavedArea): Int = withContext(app.background) {
        if (area.state != AreaState.Listed) forStories(area).size.takeIf { it > 0 } ?: minOf(AreaSaver.BEST_KNOWN, app.areas.content(area.id).articles.size)
        // Its places are not known yet.
        else app.areaExtras.starred().count { it.facts == null && !it.isObject && area.bounds.contains(it.latitude, it.longitude) }.takeIf { it > 0 } ?: AreaSaver.BEST_KNOWN
    }

    /** Those of [forStories] whose story is missing for the profile of now. */
    suspend fun withoutStory(area: SavedArea): List<Article> = withContext(app.background) {
        val here = forStories(area)
        val told = app.areaExtras.withStory(here)
        here.filter { it.key !in told }
    }

    /** An area whose stories don't fit the profile any more, and how many. Null also when the user doesn't want new ones. */
    suspend fun withOtherStories(all: List<SavedArea>): Pair<SavedArea, Int>? = withContext(app.background) {
        if (!app.network.isConnected()) return@withContext null
        val style = app.stories.style
        all.filter { it.state == AreaState.Saved && it.stories.isNotEmpty() && it.storyProblem == null && it.declinedStyle != style }
            .firstNotNullOfOrNull { area -> withoutStory(area).count { it.key in area.stories }.takeIf { it > 0 }?.let { area to it } }
    }

    fun declineStories(area: SavedArea) {
        app.scope.launch(app.background) {
            val style = app.stories.style
            app.areas.change(area.id) { copy(declinedStyle = style) }
        }
    }

    companion object {
        const val STILL_MILLIS = 1_000L
        private val WAITS_MILLIS = listOf(5_000L, 15_000L, 30_000L)

        /** A town centre that one can walk through in a day. */
        private const val USUAL_METERS = 3_500.0

        val Factory = viewModelFactory { initializer { AreaViewModel(this[APPLICATION_KEY] as WikAiWalkApplication) } }
    }
}
