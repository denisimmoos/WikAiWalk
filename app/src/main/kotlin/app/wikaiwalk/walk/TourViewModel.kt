package app.wikaiwalk.walk

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import app.wikaiwalk.R
import app.wikaiwalk.WikAiWalkApplication
import app.wikaiwalk.core.map.MapScreen
import app.wikaiwalk.core.map.MapView
import app.wikaiwalk.core.photo.Photo
import app.wikaiwalk.core.photo.mapLinkOf
import app.wikaiwalk.core.photo.metersTo
import app.wikaiwalk.core.photo.spotOf
import app.wikaiwalk.core.walk.NamedPlace
import app.wikaiwalk.core.walk.Tour
import app.wikaiwalk.core.walk.TourState
import app.wikaiwalk.core.walk.linksText
import app.wikaiwalk.core.walk.photosForCard
import app.wikaiwalk.core.walk.spot
import app.wikaiwalk.core.weather.Weather
import app.wikaiwalk.legal.README
import app.wikaiwalk.map.MapCredits
import app.wikaiwalk.map.drawTourOn
import app.wikaiwalk.photo.Moment
import app.wikaiwalk.photo.PostcardDrawing
import app.wikaiwalk.photo.TourCard
import app.wikaiwalk.settings.Toast
import app.wikaiwalk.ui.walkedText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** What the user has chosen for the postcard of a tour. */
data class CardWish(val tour: Tour, /** In the order of the walk. */ val photos: List<Photo>, val hasPhotos: Boolean = true, val hasWay: Boolean = true, val hasLinks: Boolean = true) {
    /** The links are only in the text below. */
    fun looksLike(other: CardWish?) = copy(hasLinks = true) == other?.copy(hasLinks = true)
}

class OutgoingTour(val picture: Uri, val text: String)

/** The history of the tours, their postcards, and the questions around the way that is drawn. */
class TourViewModel(private val app: WikAiWalkApplication) : ViewModel() {
    /** In the history. Null means the newest. */
    var chosen by mutableStateOf<Long?>(null)

    /** On a page of its own. */
    var opened by mutableStateOf<Long?>(null)
    var renaming by mutableStateOf<Tour?>(null)

    /** Deleted just now, for an undo. */
    var removed by mutableStateOf<Tour?>(null)
        private set
    var news by mutableStateOf<Toast?>(null)

    /** The question whether to count the steps too. */
    var isAskingSteps by mutableStateOf(false)

    /** The user has closed the question whether to keep the way, without an answer. */
    var isPutAside by mutableStateOf(false)

    /** Once. A yes that came with a backup from another phone still needs Android's permission here. */
    fun askForSteps() {
        if (app.settings.user.value.global.countsSteps != false && !app.mayCountSteps.value && app.stepSource.isThere) isAskingSteps = true
        // Android has allowed it already, for example in its settings.
        else if (app.settings.user.value.global.countsSteps == null && app.mayCountSteps.value) isAskingSteps = true
    }

    /** What the page at the end of an automatic tour showed, for an undo. */
    private var closed: TourState? = null

    fun remove(tour: Tour) {
        closed = app.tour.state.value.takeIf { it.savedId == tour.id }
        removed = app.tours.remove(tour.id)
        if (opened == tour.id) opened = null
        if (chosen == tour.id) chosen = null
        if (closed != null) app.tour.close()
    }

    fun undoRemove() {
        removed?.let(app.tours::put)
        chosen = removed?.id
        removed = null
        // "Walk on" there would throw away a way that the user has begun to draw in the meantime.
        if (app.way.state.value.tour == null) closed?.let(app.tour::reopen)
        closed = null
    }

    fun forgetRemoved() {
        removed = null
        closed = null
    }

    fun rename(name: String) {
        renaming?.let { app.tours.rename(it.id, name) }
        renaming = null
    }

    // The postcard.

    var wish by mutableStateOf<CardWish?>(null)
        private set

    /** Exactly what is sent. */
    var card by mutableStateOf<Bitmap?>(null)
        private set
    var hasFailed by mutableStateOf(false)
        private set
    var isSending by mutableStateOf(false)
        private set
    var outgoing by mutableStateOf<OutgoingTour?>(null)

    /** What [card] shows. */
    private var drawn by mutableStateOf<CardWish?>(null)

    /** A new wish takes a moment until its picture is there. */
    val isReady: Boolean get() = card != null && !hasFailed && !isSending && wish?.looksLike(drawn) == true

    /** The map without anything on it, because only a tick at the way changes it. */
    private var map: Pair<MapView, Bitmap>? = null

    /** Once for each postcard is enough. */
    private var hasAskedWeather = false

    fun openCard(tour: Tour, photos: List<Photo>) {
        closeCard()
        wish = CardWish(tour, if (tour.isAutomatic) emptyList() else photosForCard(photos))
    }

    fun closeCard() {
        wish = null
        card = null
        drawn = null
        map = null
        hasFailed = false
        hasAskedWeather = false
    }

    fun change(how: CardWish.() -> CardWish) {
        wish = wish?.how()
    }

    fun tick(photo: Photo, all: List<Photo>) = change {
        val ticked = if (photo in photos) photos - photo else if (photos.size < MOST_PHOTOS) photos + photo else photos
        copy(photos = all.filter { it in ticked }, hasPhotos = ticked.isNotEmpty())
    }

    /** Of sending it too, when the picture itself is there. */
    fun forgetFailure() {
        hasFailed = false
    }

    /** Draws what the user wishes now. Cancel it when that changes. */
    suspend fun draw(context: Context, mapPicture: suspend (MapView, Int, Int, Float) -> Bitmap) {
        val wanted = wish ?: return
        if (wanted.looksLike(drawn) && card != null) return
        hasFailed = false
        try {
            val screen = MapScreen(MAP_WIDTH * DENSITY.toDouble(), MAP_HEIGHT * DENSITY.toDouble(), 256.0 * DENSITY)
            val view = wanted.tour.view(screen, isLeftOut = !wanted.hasWay)
            val empty = if (view == null) null else map?.takeIf { it.first == view }?.second ?: mapPicture(view, MAP_WIDTH, MAP_HEIGHT, DENSITY).also { map = view to it }
            val moment = Moment(wanted.tour.startedAtMillis, weatherOf(wanted.tour), app.settings.user.value.global.degrees)
            val picture = withContext(Dispatchers.Default) {
                val drawnMap = empty?.copy(Bitmap.Config.ARGB_8888, true)
                if (drawnMap != null && view != null) drawTourOn(drawnMap, context, wanted.tour, view, screen, DENSITY, wanted.hasWay)
                val photos = if (!wanted.hasPhotos) emptyList() else withContext(Dispatchers.IO) { wanted.photos.mapNotNull { app.photoFiles.load(it.address, PHOTO_SIDE) } }
                PostcardDrawing(context).draw(cardOf(context, wanted, drawnMap, photos, moment))
            }
            card = picture
            drawn = wanted
        } catch (e: CancellationException) {
            throw e
        } catch (e: RuntimeException) {
            fail(e)
        } catch (e: OutOfMemoryError) {
            fail(e)
        }
    }

    private fun fail(e: Throwable) {
        Log.w("TourViewModel", "The postcard can't be drawn", e)
        hasFailed = true
    }

    /** Of a photo on the way, or of a place. Otherwise OpenWeather is asked for the first place, as long as the weather is still the same. */
    private suspend fun weatherOf(tour: Tour): Weather? {
        (tour.weather ?: tour.photosOf(app.photos.all.value).firstNotNullOfOrNull { it.weather })?.let { return it }
        // One that was tapped far away has another weather.
        val start = tour.way.spots.firstOrNull()
        val near = tour.stops.filter { stop -> val spot = stop.spot; spot != null && (start == null || start.metersTo(spot) <= NEAR_METERS) }
        near.firstNotNullOfOrNull { it.weather }?.let { return it }
        val kept = app.tours.all.value.firstOrNull { it.id == tour.id } ?: return null
        if (kept.weather != null || hasAskedWeather || app.wallClock.epochMillis() - tour.endedAtMillis !in 0..STILL_THE_SAME_MILLIS) return kept.weather
        hasAskedWeather = true
        return near.firstNotNullOfOrNull(::spotOf)?.let { app.weatherAt(it) }
            ?.also { weather -> withContext(app.background) { app.tours.put(kept.copy(weather = weather)) } }
    }

    private fun withCountry(name: String, tour: Tour): String {
        val country = tour.stops.firstNotNullOfOrNull { it.spot }?.let(app::countryAt) ?: return name
        return if (name.contains(country, ignoreCase = true)) name else "$name, $country"
    }

    private fun cardOf(context: Context, wish: CardWish, map: Bitmap?, photos: List<Bitmap>, moment: Moment): TourCard {
        val names = app.ownNames.names.value
        val stops = wish.tour.stops
        val more = stops.size - MOST_PLACES
        return TourCard(
            map, photos,
            withCountry(context.resources.tourName(wish.tour), wish.tour), moment,
            stops.take(MOST_PLACES).mapIndexed { index, stop -> "${index + 1}  ${names.of(stop.article)}" } +
                listOfNotNull(if (more > 0) context.resources.getQuantityString(R.plurals.tour_more_places, more, more) else null),
            context.getString(R.string.tour_card_walked, context.resources.walkedText(wish.tour.meters, app.distances)),
            context.getString(R.string.tour_card_map, (if (app.settings.effective.value.mapLanguage == null) MapCredits.Pictures else MapCredits.Drawn).line),
        )
    }

    fun send(context: Context) {
        val wanted = wish ?: return
        val picture = card ?: return
        if (!isReady) return
        isSending = true
        viewModelScope.launch {
            val address = withContext(Dispatchers.IO) { app.photoFiles.share(picture, app.wallClock.epochMillis(), "WikAiWalk-tour") }
            isSending = false
            if (address == null) hasFailed = true else outgoing = OutgoingTour(address, textOf(context, wanted))
        }
    }

    /** The links, because nobody can tap one inside of a picture. */
    private fun textOf(context: Context, wish: CardWish): String {
        val names = app.ownNames.names.value
        return linksText(
            context.resources.tourName(wish.tour),
            if (wish.hasLinks) wish.tour.stops.map { NamedPlace(names.of(it.article), mapLinkOf(it)) } else emptyList(),
            context.getString(R.string.postcard_made_with, README),
            more = { context.resources.getQuantityString(R.plurals.tour_more_places, it, it) },
        )
    }

    companion object {
        /** From the start of the way. */
        private const val NEAR_METERS = 5_000
        const val MOST_PHOTOS = 3
        private const val STILL_THE_SAME_MILLIS = 60 * 60_000L
        private const val MOST_PLACES = 5
        private const val PHOTO_SIDE = 800

        /** In points of the map, so that its names are as large as in the app. */
        private const val MAP_WIDTH = 432
        private const val MAP_HEIGHT = 288
        private const val DENSITY = 2.5f

        val Factory = viewModelFactory { initializer { TourViewModel(this[APPLICATION_KEY] as WikAiWalkApplication) } }
    }
}
