package app.wikaiwalk.map

import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import app.wikaiwalk.MainUiState
import app.wikaiwalk.WikAiWalkApplication
import app.wikaiwalk.core.location.LocationStatus
import app.wikaiwalk.core.location.Position
import app.wikaiwalk.core.map.HeardPlaces
import app.wikaiwalk.core.map.MapScreen
import app.wikaiwalk.core.map.MapView
import app.wikaiwalk.core.map.TileId
import app.wikaiwalk.core.map.WebFiles
import app.wikaiwalk.core.places.LookAround
import app.wikaiwalk.core.places.LookedAt
import app.wikaiwalk.core.places.Place
import app.wikaiwalk.core.places.nearestToMiddle
import app.wikaiwalk.core.search.FactsState
import app.wikaiwalk.core.search.PlaceName
import app.wikaiwalk.core.search.PlaceNames
import app.wikaiwalk.core.search.WebFacts
import app.wikaiwalk.core.search.WebLink
import app.wikaiwalk.core.search.webLink
import app.wikaiwalk.core.settings.SettingsKeeper
import app.wikaiwalk.core.sights.HoursState
import app.wikaiwalk.core.sights.OpeningHours
import app.wikaiwalk.core.wiki.Article
import app.wikaiwalk.core.wiki.PlaceCard
import app.wikaiwalk.core.wiki.WikiException
import app.wikaiwalk.core.wiki.WikipediaClient
import app.wikaiwalk.core.wiki.thumbnailUrl
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The card of the place that was tapped. */
data class CardState(
    val place: Place,
    /** Null while Wikipedia is asked, and also when [isFailed]. */
    val card: PlaceCard? = null,
    val isFailed: Boolean = false,
    val image: ImageBitmap? = null,
    /** Everything was tried, and there is none. */
    val isWithoutImage: Boolean = false,
    /** Null for a town, which never closes. */
    val hours: HoursState? = null,
    /** What Wikidata says about town and website. Null until it answers. */
    val name: PlaceName? = null,
)

class MapViewModel(
    private val tiles: WebFiles,
    private val images: WebFiles,
    private val wikipedia: WikipediaClient,
    private val settings: SettingsKeeper,
    private val openingHours: OpeningHours,
    private val lookAround: LookAround,
    heardPlaces: HeardPlaces,
    private val webFacts: WebFacts,
    private val placeNames: PlaceNames,
) : ViewModel() {
    /** What the internet search knows, by the key of the article. */
    val facts: StateFlow<Map<String, FactsState>> = webFacts.states

    val heard: StateFlow<Set<String>> = heardPlaces.keys

    /** Null until there is a position. */
    var view by mutableStateOf<MapView?>(null)
        private set
    var position by mutableStateOf<Position?>(null)
        private set

    /** The last known ones around the user, or those where the user looks. They stay when the GPS is lost, like the [position]. */
    var places by mutableStateOf(emptyList<Place>())
        private set
    var card by mutableStateOf<CardState?>(null)
        private set

    /** The own position stays in the middle, until the user looks around. */
    var isFollowing by mutableStateOf(true)
        private set

    /** Null while the map follows. */
    var looked by mutableStateOf<LookedAt?>(null)
        private set

    /** The last tile could not be loaded. */
    var isMapMissing by mutableStateOf(false)
        private set

    private var loading: Job? = null
    /** By address. */
    private val pictures = LruCache<String, ImageBitmap>(MAX_PICTURES)

    fun onSurroundings(surroundings: MainUiState) {
        around = surroundings
        if (isFollowing && surroundings.places.isNotEmpty()) places = surroundings.places
        val now = when (val location = surroundings.location) {
            is LocationStatus.Found -> location.position
            is LocationStatus.Lost -> location.last
            else -> null
        } ?: return
        position = now
        if (!isFollowing) sort()
        if (isFollowing) view = view?.centredOn(now.latitude, now.longitude) ?: MapView.of(now.latitude, now.longitude)
    }

    /** By the user's fingers, so the map no longer follows the position. */
    fun move(how: MapView.() -> MapView) {
        look()
        view = view?.how()
    }

    /** From now on, only the user moves the map, and it shows the places where the user looks. */
    fun look() {
        if (!isFollowing) return
        isFollowing = false
        looked = LookedAt()
        looking = viewModelScope.launch {
            val middles = snapshotFlow { view }.filterNotNull().map { Position(it.latitude, it.longitude, 0.0, 0) }.distinctUntilChanged()
            lookAround.at(middles).collect {
                looked = it
                sort()
            }
        }
    }

    private var looking: Job? = null
    private var sorting: Job? = null
    private var around = MainUiState()

    /** There can be hundreds of places, too many for the thread that draws. */
    private fun sort() {
        val found = looked ?: return
        val user = position ?: return
        val middle = view ?: return
        val articles = found.articles + around.nearby.articles.orEmpty()
        val sights = found.sights + around.sights.sights
        sorting?.cancel()
        sorting = viewModelScope.launch {
            places = withContext(Dispatchers.Default) {
                nearestToMiddle(articles, sights, user.latitude, user.longitude, middle.latitude, middle.longitude)
            }
        }
    }

    /** The buttons for the zoom don't change what is in the middle, so the map goes on following. */
    fun zoom(how: MapView.() -> MapView) {
        view = view?.how()
    }

    fun follow() {
        isFollowing = true
        looking?.cancel()
        sorting?.cancel()
        looked = null
        if (around.places.isNotEmpty()) places = around.places
        position?.let { view = view?.centredOn(it.latitude, it.longitude) }
    }

    /** What is there at once, or null. */
    fun picture(tile: TileId): ImageBitmap? = pictures[addressOf(tile)]

    private fun addressOf(tile: TileId) = tile.address(settings.effective.value.mapAddress)

    suspend fun load(tile: TileId): ImageBitmap? {
        val address = addressOf(tile)
        pictures[address]?.let { return it }
        val bytes = tiles.get(address)
        val picture = bytes?.let { decode(it) }
        isMapMissing = picture == null
        return picture?.also { pictures.put(address, it) }
    }

    /** Goes up with every tap on a place, also on the same one. */
    var taps by mutableIntStateOf(0)
        private set

    fun select(place: Place) {
        taps++
        loading?.cancel()
        card = CardState(place)
        loadHours()
        loadName(place.article)
        viewModelScope.launch { webFacts.show(place.article) }
        loading = viewModelScope.launch {
            try {
                cards[place.article.key]?.let { card = card?.copy(card = it) }
                    ?: wikipedia.card(settings.effective.value, place.article).collect {
                        card = card?.copy(card = it)
                        if (it.imageUrl != null) cards.put(place.article.key, it)
                    }
            } catch (_: WikiException) {
                card = card?.copy(isFailed = true, isWithoutImage = true)
                return@launch
            }
            val image = card?.card?.imageUrl?.let { images.get(it) }?.let { decode(it) }
            card = card?.copy(image = image, isWithoutImage = image == null)
        }
    }

    private val names = LruCache<String, PlaceName>(MAX_CARDS)
    private var loadingName: Job? = null

    /** Wikidata is free. Until it answers, and when it doesn't, the button on the card searches for the place. */
    private fun loadName(article: Article) {
        loadingName?.cancel()
        val id = article.wikidataId ?: return
        loadingName = viewModelScope.launch {
            val name = names[id] ?: withContext(Dispatchers.Default) { placeNames.of(id, article.language) } ?: return@launch
            names.put(id, name)
            card = card?.copy(name = name)
        }
    }

    /** With the settings of now. */
    fun linkOf(card: CardState): WebLink = webLink(card.place, card.name, settings.effective.value)

    /** Set by the map. Null while it isn't drawn. */
    var screen: MapScreen? = null

    /** From the list, where the user doesn't see which pin it is. So the map shows it. */
    fun selectFromList(place: Place) {
        select(place)
        val at = place.article
        view = if (isFollowing) {
            screen?.let { view?.showing(at.latitude, at.longitude, it) } ?: view
        } else {
            view?.centredOn(at.latitude, at.longitude)
        }
    }

    private var loadingHours: Job? = null

    /** Also when the user comes back from the settings, where the key may have been added. */
    fun loadHours() {
        val place = card?.let(::placeOf) ?: return
        loadingHours?.cancel()
        if (place.article.isBroad || card?.hours is HoursState.Known) return
        card = card?.copy(hours = HoursState.Asking)
        loadingHours = viewModelScope.launch {
            val hours = openingHours.of(place)
            card = card?.copy(hours = hours)
        }
    }

    private val cards = LruCache<String, PlaceCard>(MAX_CARDS)

    private val thumbnails = LruCache<String, ImageBitmap>(MAX_THUMBNAILS)

    /** The small image for the list. */
    suspend fun thumbnail(article: Article): ImageBitmap? {
        val url = article.thumbnailUrl() ?: return null
        return thumbnails[url] ?: images.get(url)?.let { decode(it) }?.also { thumbnails.put(url, it) }
    }

    /** With the distance and direction of now, which change while the user walks. */
    fun placeOf(card: CardState): Place = places.firstOrNull { it.article.key == card.place.article.key } ?: card.place

    fun closeCard() {
        loading?.cancel()
        loadingHours?.cancel()
        loadingName?.cancel()
        card = null
    }

    private suspend fun decode(bytes: ByteArray): ImageBitmap? = withContext(Dispatchers.Default) {
        try {
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
        } catch (e: CancellationException) {
            throw e
        } catch (_: RuntimeException) {
            null
        }
    }

    companion object {
        /** A screen shows about 12. A tile takes 256 KB. */
        private const val MAX_PICTURES = 80

        private const val MAX_CARDS = 100

        /** Wikipedia names at most 50 places per language. */
        private const val MAX_THUMBNAILS = 100

        val Factory = viewModelFactory {
            initializer {
                val app = this[APPLICATION_KEY] as WikAiWalkApplication
                MapViewModel(app.tiles, app.images, app.wikipedia, app.settings, app.openingHours, app.lookAround, app.heard, app.webFacts, app.placeNames)
            }
        }
    }
}
