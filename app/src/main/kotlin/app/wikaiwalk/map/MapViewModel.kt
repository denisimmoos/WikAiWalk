package app.wikaiwalk.map

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.core.graphics.createBitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import app.wikaiwalk.MainUiState
import app.wikaiwalk.WikAiWalkApplication
import app.wikaiwalk.core.WallClock
import app.wikaiwalk.core.ai.AiException
import app.wikaiwalk.core.location.CompassSource
import app.wikaiwalk.core.location.LocationStatus
import app.wikaiwalk.core.location.Position
import app.wikaiwalk.core.location.WalkingDirection
import app.wikaiwalk.core.location.calm
import app.wikaiwalk.core.location.steadyTurn
import app.wikaiwalk.core.map.HeardPlaces
import app.wikaiwalk.core.map.LanguageMap
import app.wikaiwalk.core.map.MapScreen
import app.wikaiwalk.core.map.MapView
import app.wikaiwalk.core.map.Point
import app.wikaiwalk.core.map.ShownName
import app.wikaiwalk.core.map.TileId
import app.wikaiwalk.core.map.WebFiles
import app.wikaiwalk.core.photo.Spot
import app.wikaiwalk.core.places.LookAround
import app.wikaiwalk.core.places.LookedAt
import app.wikaiwalk.core.places.Place
import app.wikaiwalk.core.places.TappedPlaces
import app.wikaiwalk.core.places.TappedState
import app.wikaiwalk.core.places.YourPlace
import app.wikaiwalk.core.places.YourPlaces
import app.wikaiwalk.core.places.nearestToMiddle
import app.wikaiwalk.core.places.seenFrom
import app.wikaiwalk.core.places.tappedPoint
import app.wikaiwalk.core.search.FactsState
import app.wikaiwalk.core.search.PlaceName
import app.wikaiwalk.core.search.PlaceNames
import app.wikaiwalk.core.search.WebFacts
import app.wikaiwalk.core.search.WebLink
import app.wikaiwalk.core.search.webLink
import app.wikaiwalk.core.settings.SettingsKeeper
import app.wikaiwalk.core.sights.AmenitiesState
import app.wikaiwalk.core.sights.Amenity
import app.wikaiwalk.core.sights.AmenityKind
import app.wikaiwalk.core.sights.CountryAsk
import app.wikaiwalk.core.sights.CountryGuide
import app.wikaiwalk.core.sights.CountryPage
import app.wikaiwalk.core.sights.CountryState
import app.wikaiwalk.core.sights.CountryTexts
import app.wikaiwalk.core.sights.TravelGuideFinder
import app.wikaiwalk.core.sights.TravelGuides
import app.wikaiwalk.core.sights.EmergencyCountries
import app.wikaiwalk.core.sights.EmergencyNumberList
import app.wikaiwalk.core.sights.EmergencyPage
import app.wikaiwalk.core.sights.HoursState
import app.wikaiwalk.core.sights.NearbyAmenities
import app.wikaiwalk.core.sights.OpeningHours
import app.wikaiwalk.core.translate.Translation
import app.wikaiwalk.core.translate.Translations
import app.wikaiwalk.core.weather.PlaceWeather
import app.wikaiwalk.core.weather.weatherSpot
import app.wikaiwalk.core.wiki.Article
import app.wikaiwalk.core.wiki.FoundPlace
import app.wikaiwalk.core.wiki.PlaceCard
import app.wikaiwalk.core.wiki.WikiException
import app.wikaiwalk.core.wiki.WikipediaClient
import app.wikaiwalk.core.wiki.thumbnailUrl
import app.wikaiwalk.ui.Brand
import app.wikaiwalk.ui.isWide
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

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
    /** It has no pin of its own. The user has tapped something that the map shows. */
    val isTappedPoint: Boolean = false,
    /** Of the introduction. Null when it is in the user's language already. */
    val translation: Translation? = null,
    /** The user wants the text as it was written. */
    val wantsOriginal: Boolean = false,
    /** On the full screen. It is kept here, because a turned phone has another layout. */
    val isPictureOpen: Boolean = false,
) {
    val isWidePictureOpen get() = isPictureOpen && image?.isWide == true
}

/** A place that the user has searched for. The panel is about it, and not about where the user is (Denis). */
data class Away(val name: String, val latitude: Double, val longitude: Double)

/** Toilets, drinking water, pharmacies and so on, in place of the places. */
data class AmenitiesPage(
    val state: AmenitiesState = AmenitiesState(),
    /** Null while the emergency numbers or the information about the country are open. */
    val kind: AmenityKind? = null,
    /** Its sign on the map was tapped. */
    val chosen: Amenity? = null,
    /** What was asked for last, and how far away. */
    val asked: List<AmenityKind> = emptyList(),
    val radiusMeters: Int = NearbyAmenities.NEAR_METERS,
    /** The emergency numbers, in place of a list. */
    val emergency: EmergencyPage? = null,
    /** About the country. It is open at the start (Denis). */
    val country: CountryPage = CountryPage(emptyList()),
    /** Null where the user is. */
    val away: Away? = null,
) {
    val isCountryOpen get() = kind == null && emergency == null
}

/** The texts of the page about the country, by the English ones. What isn't translated stays in English, and the [translation] says why. */
data class CountryWords(val language: String = ENGLISH, private val texts: Map<String, String> = emptyMap(), val translation: Translation? = null) {
    fun of(english: String): String = texts[english] ?: english
}

private const val ENGLISH = "en"

class MapViewModel(
    private val tiles: WebFiles,
    private val images: WebFiles,
    private val styles: WebFiles,
    private val languageMaps: LanguageMaps,
    private val wikipedia: WikipediaClient,
    private val settings: SettingsKeeper,
    private val openingHours: OpeningHours,
    private val lookAround: LookAround,
    heardPlaces: HeardPlaces,
    private val webFacts: WebFacts,
    private val placeNames: PlaceNames,
    private val tappedPlaces: TappedPlaces,
    private val nameReader: NameReader,
    private val translations: Translations,
    private val yourPlaces: YourPlaces,
    private val compass: CompassSource,
    private val nearbyAmenities: NearbyAmenities,
    private val emergencyCountries: EmergencyCountries,
    private val countryGuide: CountryGuide,
    private val travelGuides: TravelGuideFinder,
    private val clock: WallClock,
) : ViewModel() {
    init {
        viewModelScope.launch(Dispatchers.Default) {
            delay(PREPARE_AFTER_MILLIS)
            // The drawn map knows its names. Only on the pictures they must be read.
            combine(settings.effective.map { it.mapLanguage == null }, snapshotFlow { isLanguageMapImpossible }) { hasPictures, isImpossible -> hasPictures || isImpossible }.first { it }
            nameReader.prepare()
        }
        viewModelScope.launch { settings.effective.map { it.language }.distinctUntilChanged().drop(1).collect { translate() } }
    }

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

    /** The names of the makers were on the map for long enough since the app has started. */
    var seenCredits by mutableStateOf(emptySet<MapCredits>())

    /** The own position stays in the middle, until the user looks around. */
    var isFollowing by mutableStateOf(true)
        private set

    /** Null while the map follows. */
    var looked by mutableStateOf<LookedAt?>(null)
        private set

    /** The last part of the map could not be loaded. */
    var isMapMissing by mutableStateOf(false)
        private set

    /** The user wants names in a language, but this phone can't draw that map. */
    var isLanguageMapImpossible by mutableStateOf(false)
        private set

    private var loading: Job? = null
    /** By address. */
    private val pictures = LruCache<String, ImageBitmap>(MAX_PICTURES)

    fun onSurroundings(surroundings: MainUiState) {
        around = surroundings
        if (isFollowing && surroundings.hasNews) places = surroundings.places
        amenities?.takeIf { it.away == null }?.let { page ->
            val here = emergencyHere()
            amenities = page.copy(emergency = page.emergency?.let { if (it.isChosen) it else here }, country = page.country.updated(here.asCountry(null)))
        }
        val now = when (val location = surroundings.location) {
            is LocationStatus.Found -> location.position
            is LocationStatus.Lost -> location.last
            else -> null
        } ?: return
        position = now
        viewModelScope.launch(Dispatchers.Default) { emergencyCountries.on(now.latitude, now.longitude) }
        if (lookingForAmenities == null && amenities?.state?.isAsking == true) askForAmenities()
        walking.on(now)
        walksTo = if (surroundings.location is LocationStatus.Found) walking.fresh(now.timeMillis) else null
        if (!isFollowing) sort()
        if (isFollowing) view = (view?.centredOn(now.latitude, now.longitude) ?: MapView.of(now.latitude, now.longitude)).copy(turn = calmTurn())
    }

    /** Also that there is nothing here any more. While the app only starts, or has no position, the last places stay. */
    private val MainUiState.hasNews get() = places.isNotEmpty() || location is LocationStatus.Found && nearby.articles != null

    private val walking = WalkingDirection()

    private var walksTo by mutableStateOf<Double?>(null)
    private var looksTo by mutableStateOf<Double?>(null)

    /** Where the user looks, or without a compass walks to right now. Null when that isn't sure. */
    val way: Double? get() = looksTo ?: walksTo

    /** Runs only while the map is visible, because the compass costs battery. */
    suspend fun followCompass() = compass.directions { position }.calm().collect {
        looksTo = it
        if (isFollowing) view = view?.copy(turn = calmTurn())
    }

    private fun calmTurn() = wantedTurn().let { wanted -> view?.takeIf { settings.user.value.global.turnsMap }?.let { steadyTurn(it.turn, wanted) } ?: wanted }

    private fun wantedTurn() = if (settings.user.value.global.turnsMap) looksTo ?: walking.degrees ?: 0.0 else 0.0

    /** The map turns at once, also where the user looks around. Whether it knows a direction to turn to. */
    fun turnWithUser(isWanted: Boolean): Boolean {
        settings.change { copy(global = global.copy(turnsMap = isWanted)) }
        view = view?.copy(turn = wantedTurn())
        return (looksTo ?: walking.degrees) != null
    }

    /** With two fingers or a double tap. While the map follows, the own position stays in the middle. */
    fun zoomAt(factor: Double, focus: Point, screen: MapScreen) {
        view = view?.run { if (isFollowing) zoomed(factor, screen) else zoomed(factor, focus, screen) }
    }

    /** By the user's fingers, so the map no longer follows the position. */
    fun move(how: MapView.() -> MapView) {
        look()
        searched = null
        view = view?.how()
    }

    /** From now on, only the user moves the map, and it shows the places where the user looks. */
    fun look() {
        if (isFollowing) startLooking()
    }

    private fun startLooking() {
        isFollowing = false
        searched = null
        looking?.cancel()
        looked = LookedAt()
        looking = viewModelScope.launch {
            val middles = snapshotFlow { view }.filterNotNull().map { Position(it.latitude, it.longitude, 0.0, 0) }.distinctUntilChanged()
            launch { followWeather(middles) }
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
        val middle = view ?: return
        val user = position
        val articles = found.articles + around.nearby.articles.orEmpty()
        val sights = found.sights + around.sights.sights
        sorting?.cancel()
        sorting = viewModelScope.launch {
            places = withContext(Dispatchers.Default) {
                nearestToMiddle(articles, sights, user?.latitude ?: middle.latitude, user?.longitude ?: middle.longitude, middle.latitude, middle.longitude)
                    .map { if (user == null) it.copy(distanceMeters = 0.0, bearing = null) else it }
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
        searched = null
        elsewhere = null
        searchedFor = null
        if (amenities?.away != null) moveAmenities(null)
        // The way back from a travel guide leads to where the user is now. Marked as asking, so that [closeGuide] asks.
        if (pageBelow?.away != null) pageBelow = pageFor(null).let { it.copy(state = it.state.copy(isAsking = true)) }
        // Without a position there is nothing to go back to, only the map that waits for it.
        if (position == null) view = null
        if (around.hasNews || position == null) places = around.places
        position?.let { view = view?.centredOn(it.latitude, it.longitude)?.copy(turn = wantedTurn()) }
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

    /** Null when this phone can't draw it. Then the usual map shows. */
    fun openLanguageMap(context: Context): DrawnMap? = languageMaps.open(context).also { isLanguageMapImpossible = it == null }

    fun closeLanguageMap() {
        isLanguageMapImpossible = false
        isMapMissing = false
    }

    /** Null when it is neither saved nor reachable. */
    suspend fun loadStyle(language: String): String? = styles.get(LanguageMap.STYLE_ADDRESS)?.let { bytes ->
        withContext(Dispatchers.Default) { LanguageMap.style(bytes.decodeToString(), language) }
    }.also { isMapMissing = it == null }

    /** The map below a postcard, without any pin. What can't be loaded stays white. */
    suspend fun picture(context: Context, view: MapView, width: Int, height: Int, density: Float): Bitmap {
        val language = settings.effective.value.mapLanguage
        if (language != null) loadStyle(language)?.let { style -> languageMaps.picture(context, style, view, width, height, density) }?.let { return it.copy(Bitmap.Config.ARGB_8888, true) }
        val picture = createBitmap((width * density).toInt(), (height * density).toInt()).apply { eraseColor(Brand.Bubble.toArgb()) }
        val screen = MapScreen(picture.width.toDouble(), picture.height.toDouble(), 256.0 * density)
        val tiles = view.tiles(screen)
        // They come side by side, and a missing one doesn't stop the postcard.
        val loaded = withTimeoutOrNull(LONGEST_WAIT_MILLIS) { coroutineScope { tiles.map { async { it.id to load(it.id) } }.awaitAll() } }.orEmpty().toMap()
        CanvasDrawScope().draw(Density(density), LayoutDirection.Ltr, Canvas(picture.asImageBitmap()), Size(picture.width.toFloat(), picture.height.toFloat())) {
            for (tile in tiles) drawTile(tile, loaded[tile.id], ::picture)
        }
        return picture
    }

    /** Its parts, after the style is there. */
    suspend fun followLanguageMap(): Unit = languageMaps.isMissing.collect { isMapMissing = it }

    /** Goes up with every tap on a place, also on the same one. */
    var taps by mutableIntStateOf(0)
        private set

    /** What the user has just chosen, on the map or in a list. An automatic tour tells it, and takes it away here. */
    var picked by mutableStateOf<Place?>(null)
        private set

    fun forgetPicked() {
        picked = null
    }

    /** The place that the user has chosen on an automatic tour, by the key of its article. After it, the map comes back to the user. */
    var visited by mutableStateOf<String?>(null)

    fun select(place: Place) {
        select(place, isTappedPoint = false)
        picked = place
    }

    private fun select(place: Place, isTappedPoint: Boolean, step: Step = Step.Whole) {
        // The late answer is not a new tap, so the card doesn't move.
        if (step != Step.Late) taps++
        if (step == Step.Early) tapped = null else clearTapped()
        loading?.cancel()
        translating?.cancel()
        summarizing?.cancel()
        pageBelow = null
        card = CardState(place, isTappedPoint = isTappedPoint)
        shown.put(place.article.key, place to isTappedPoint)
        yourPlaces.onOpened(place, isTappedPoint)
        if (step == Step.Early) card = card?.copy(hours = HoursState.Asking) else loadHours()
        loadName(place.article)
        // Without the town, the search could find another place with this name.
        if (isTappedPoint) { if (step != Step.Early) summarize() } else viewModelScope.launch { webFacts.show(place.article) }
        loading = viewModelScope.launch {
            try {
                cards[place.article.key]?.let { show(it) }
                    ?: wikipedia.card(settings.effective.value, place.article).collect {
                        show(it)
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

    private fun show(text: PlaceCard) {
        val isNew = card?.card?.introduction != text.introduction
        card = card?.copy(card = text)
        if (isNew) translate()
    }

    private var translating: Job? = null
    private val translated = LruCache<String, Translation.Done>(MAX_CARDS)

    /** Also again after a failure. Only a tap of the user may load a language with mobile data. */
    fun translate(mayUseMobileData: Boolean = false) {
        translating?.cancel()
        val now = card ?: return
        card = now.copy(translation = null)
        val text = now.card?.introduction?.takeUnless { now.isTappedPoint } ?: return
        val article = now.place.article
        val key = "${settings.effective.value.language} ${article.key}"
        translated[key]?.let {
            card = now.copy(translation = it)
            return
        }
        translating = viewModelScope.launch {
            translations.translate(text, article.language, mayUseMobileData) { step ->
                card = card?.copy(translation = step)
                if (step is Translation.Done) translated.put(key, step)
            }
        }
    }

    fun showOriginal(isWanted: Boolean) {
        card = card?.copy(wantsOriginal = isWanted)
        if (!isWanted && card?.translation is Translation.Failed) translate()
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

    /** The places next to it, which say where it is when nobody knows its town. */
    fun neighboursOf(place: Place): List<String> = places
        .filter { it.article.key != place.article.key && it.article.facts == null }
        .sortedBy { it.article.distanceFrom(place.article.latitude, place.article.longitude) }
        .take(MAX_NEIGHBOURS).map { it.article.title }

    /** With the settings of now. */
    fun linkOf(card: CardState): WebLink = webLink(card.place, card.name, settings.effective.value)

    /** What a tap without a pin has found. */
    var tapped by mutableStateOf<TappedState?>(null)
        private set
    private var asking: Job? = null

    /**
     * The user has tapped something that the map shows, but that has no pin. The name that is
     * [read] there counts. Only without one, everything around the point is offered. All of it is as [shown],
     * with north at the top, because the names are level there.
     */
    fun tapAt(shown: MapView, tap: Point, nameReach: Double, screen: MapScreen, read: suspend (NameReader) -> ShownName?) {
        taps++
        closeCard()
        clearTapped()
        tapped = TappedState.Asking(shown.tappedPoint(tap, nameReach, screen))
        val from = position
        asking = viewModelScope.launch {
            val name = withContext(Dispatchers.Default) { withTimeoutOrNull(LONGEST_READING_MILLIS) { read(nameReader) } }
            val point = shown.tappedPoint(tap, nameReach, screen, name)
            if (name == null && shown.zoom < TappedPlaces.LEAST_ZOOM) {
                tapped = TappedState.TooFar(point)
                return@launch
            }
            tapped = TappedState.Asking(point)
            var isShown = false
            val state = tappedPlaces.at(point, from?.latitude ?: point.latitude, from?.longitude ?: point.longitude, places) { early ->
                // The name with Google Maps, the web search and the guide doesn't have to wait for Geoapify.
                withContext(Dispatchers.Main.immediate) {
                    isShown = true
                    select(early, isTappedPoint = true, step = Step.Early)
                }
            }
            if (!isShown) tapped = state
            // With a single one there is nothing to choose.
            if (state is TappedState.Found) state.places.singleOrNull()?.let { choose(it, state.problem, if (isShown) Step.Late else Step.Whole) }
        }
    }

    /** One of the places that a tap has found. */
    fun choose(place: Place) = choose(place, problem = null)

    /** The key of the place that the user asks about right now. */
    var asked: String? = null

    /** Whether everything about a place comes at once, or first its name and the rest [Late]. */
    private enum class Step { Whole, Early, Late }

    private fun choose(place: Place, problem: AiException?, step: Step = Step.Whole) {
        val isAsked = step == Step.Late && asked != null && asked == card?.place?.article?.key
        // The talk is about the place with only a name, and another one would close it.
        if (isAsked && place.article.key != asked) {
            card = card?.copy(hours = HoursState.Unknown(false))
            return
        }
        select(place, isTappedPoint = places.none { it.article.key == place.article.key }, step)
        // Geoapify has just been asked about this point, so it isn't asked again.
        if (place.sight != null && place.sight?.kind == null && place.sight?.placeId == null) {
            loadingHours?.cancel()
            card = card?.copy(hours = problem?.let { HoursState.Failed(it.problem, it.detail) } ?: HoursState.Unknown(false))
        }
        // It is no new tap, so on a tour its story doesn't push the question away.
        if (!isAsked) picked = place
    }

    fun clearTapped() {
        asking?.cancel()
        tapped = null
        closeAmenities()
    }

    /** Null while they are closed. The open place stays below them, and is there again afterwards. */
    var amenities by mutableStateOf<AmenitiesPage?>(null)
        private set

    /** The card that the user sees. */
    val openCard: CardState? get() = card.takeIf { amenities == null }
    private var lookingForAmenities: Job? = null

    /** How close the map was before it showed something further away, and how close it is for that. */
    private var zoomBefore: Pair<Double, Double>? = null

    /** Around the user, wherever the map is. Only after a search they are about the place that was found (Denis). */
    fun openAmenities() {
        clearTapped()
        val away = searchedFor.takeIf { !isFollowing }
        if (!isFollowing && position != null && away == null) follow()
        taps++
        amenities = pageFor(away)
        askForAmenities()
    }

    private fun pageFor(away: Away?) = AmenitiesPage(asked = AmenityKind.TOGETHER, away = away, country = emergencyAt(away).asCountry(away))

    /** What is open stays open, for another place. */
    private fun moveAmenities(away: Away?) {
        val page = amenities ?: return
        lookingForAmenities?.cancel()
        lookingForAmenities = null
        zoomBefore = null
        amenities = pageFor(away).copy(emergency = page.emergency?.let { emergencyAt(away) })
        page.kind?.let { amenities = amenities?.copy(kind = it, asked = (AmenityKind.TOGETHER + it).distinct()) }
        askForAmenities()
    }

    fun closeAmenities() {
        lookingForAmenities?.cancel()
        lookingForAmenities = null
        amenities = null
        zoomBack()
    }

    /** What wasn't found nearby is looked for further away, and so is what has failed before. */
    fun lookFurtherForAmenities() {
        amenities = amenities?.run { copy(asked = listOfNotNull(kind?.takeIf(state::isWidenable)), radiusMeters = NearbyAmenities.FAR_METERS) }
        askForAmenities()
    }

    /** Also once more after a failure. What did arrive was saved and isn't paid again. */
    fun askForAmenities() {
        val page = amenities ?: return
        if (page.asked.isEmpty()) return
        // Without a position, it waits for the first one.
        amenities = page.copy(state = page.state.copy(isAsking = true, problem = null, detail = null))
        val from = amenitiesFrom() ?: return
        lookingForAmenities?.cancel()
        lookingForAmenities = viewModelScope.launch {
            val state = nearbyAmenities.around(from.first, from.second, page.asked, page.radiusMeters, page.state)
            amenities = amenities?.copy(state = state)
            showNearestAmenities()
            // Chosen in the meantime. What has just arrived is saved and costs nothing.
            if (amenities?.asked != page.asked) askForAmenities()
        }
    }

    fun chooseAmenities(kind: AmenityKind) {
        val page = amenities?.copy(kind = kind, chosen = null, emergency = null) ?: return
        amenities = page
        // Each is only asked for when somebody wants it. What is still missing is asked for with it.
        if (kind !in page.state.found && kind !in page.asked) {
            val isOpen = page.state.isAsking || page.state.problem != null
            amenities = if (isOpen) page.copy(asked = page.asked + kind) else page.copy(asked = listOf(kind), radiusMeters = NearbyAmenities.NEAR_METERS)
            // Breaking off what is on its way would pay for it twice.
            if (!page.state.isAsking) askForAmenities()
        } else {
            showNearestAmenities()
        }
    }

    /** The emergency numbers of the country where the user is, or was last. They need no internet and cost nothing. */
    fun showEmergency() {
        showEmergency(emergencyAt(amenities?.away))
    }

    fun showCountry() {
        amenities = amenities?.copy(kind = null, chosen = null, emergency = null) ?: return
        zoomBack()
    }

    /** One near the border, or one from the list of all. */
    fun showCountry(country: String) {
        val page = amenities ?: return
        amenities = page.copy(country = if (country in page.country.countries) page.country.copy(country = country) else CountryPage(listOf(country), isChosen = true))
    }

    val countryStates: StateFlow<Map<CountryAsk, CountryState>> = countryGuide.states

    /** What Wikivoyage has for the page about the country. */
    var guides by mutableStateOf(TravelGuides())
        private set
    private var findingGuides: Job? = null

    /** Free. What is there stays until the answer comes, unless it is about another country. */
    fun findGuides(page: CountryPage) {
        findingGuides?.cancel()
        if (page.country != guidesFor) guides = TravelGuides()
        guidesFor = page.country
        findingGuides = viewModelScope.launch { guides = travelGuides.of(page.country, page.at) }
    }

    private var guidesFor: String? = null

    /** The page about the country to which the way back from an article of Wikivoyage leads. */
    private var pageBelow: AmenitiesPage? = null

    fun openGuide(guide: Article) {
        val page = amenities
        select(Place(guide, 0.0), isTappedPoint = false)
        pageBelow = page
    }

    /** False when the card wasn't opened from there. */
    fun closeGuide(): Boolean {
        val page = pageBelow ?: return false
        closeCard()
        amenities = page
        // What was still on its way was given up with the page.
        if (page.state.isAsking) askForAmenities()
        return true
    }

    /** What the AI writes about a country. Saved texts cost nothing. */
    fun writeCountry(ask: CountryAsk, isNew: Boolean) {
        fun heading(english: String) = CountryTexts.of(ask.language)[english] ?: english
        countryGuide.open(ask, heading("Locals like it when you"), heading("Better not"), isNew)
    }

    /** The fixed words of the page about the country in the language of the profile (Denis). */
    var countryWords by mutableStateOf(CountryWords())
        private set
    private var writing: Job? = null

    /** What the translator on the phone has written, by language. */
    private val written = mutableMapOf<String, Map<String, String>>()

    /** The [english] texts that are on the page. Only a tap of the user may load a language with mobile data. */
    fun translateCountry(english: List<String>, mayUseMobileData: Boolean = false) {
        writing?.cancel()
        val language = settings.effective.value.language
        val ready = CountryTexts.of(language)
        val translated = written[language].orEmpty()
        val usesTranslator = english.any { it !in ready && it in translated }
        countryWords = CountryWords(language, ready + translated, if (usesTranslator) Translation.Done(ENGLISH, language, "") else null)
        val missing = english.filter { it !in ready && it !in translated }
        if (missing.isEmpty() || language == ENGLISH) return
        writing = viewModelScope.launch {
            val new = translations.translateEach(missing, ENGLISH, mayUseMobileData) { countryWords = countryWords.copy(translation = it) } ?: return@launch
            written[language] = translated + new
            countryWords = CountryWords(language, ready + translated + new, Translation.Done(ENGLISH, language, ""))
        }
    }

    private fun EmergencyPage.asCountry(away: Away?) =
        CountryPage(countries, seenAtMillis = seenAtMillis, at = away?.let { it.latitude to it.longitude } ?: position?.let { it.latitude to it.longitude })

    private fun emergencyAt(away: Away?) = if (away == null) emergencyHere() else EmergencyNumberList.page(emergencyCountries.at(away.latitude, away.longitude))

    private fun emergencyHere(): EmergencyPage {
        val found = around.location as? LocationStatus.Found
        val here = found?.position?.let { emergencyCountries.at(it.latitude, it.longitude) }.orEmpty()
        if (here.isNotEmpty()) return EmergencyNumberList.page(here)
        // Out at sea, the last country would be a guess. Without a position, it is the best that there is.
        val last = if (found != null) null else position?.let { old -> emergencyCountries.at(old.latitude, old.longitude).takeIf { it.isNotEmpty() }?.let { it to old.timeMillis } } ?: emergencyCountries.last()
        return EmergencyNumberList.page(last?.first.orEmpty(), last?.second)
    }

    fun showEmergency(country: String) {
        showEmergency(EmergencyNumberList.page(listOf(country)).copy(isChosen = true))
    }

    private fun showEmergency(page: EmergencyPage) {
        amenities = amenities?.copy(emergency = page, chosen = null) ?: return
        zoomBack()
    }

    fun chooseAmenity(amenity: Amenity) {
        taps++
        // From all signs together, it opens the list of its kind.
        amenities = amenities?.run { copy(kind = kind ?: amenity.kind, chosen = amenity, emergency = null) }
    }

    /** Of the list, with what was tapped on the map at the top. */
    fun listedAmenities(page: AmenitiesPage): List<Amenity> {
        val kind = page.kind ?: return emptyList()
        val from = amenitiesFrom() ?: return emptyList()
        val all = page.state.listed(kind, from.first, from.second, now())
        return listOfNotNull(page.chosen) + (all - setOfNotNull(page.chosen))
    }

    /** By the clock of the phone, which is that of the places around it. */
    fun now(): LocalDateTime = Instant.ofEpochMilli(clock.epochMillis()).atZone(ZoneId.systemDefault()).toLocalDateTime()

    fun amenitiesOnMap(): List<Amenity> {
        val page = amenities ?: return emptyList()
        val from = amenitiesFrom() ?: return emptyList()
        return page.state.onMap(page.kind, from.first, from.second)
    }

    /** Away from the user there is no left and right, only the distance from the place that was found. */
    fun placeOf(amenity: Amenity): Place = amenities?.away?.let { amenity.seenFrom(it.latitude, it.longitude).copy(bearing = null) }
        ?: (position ?: Position(amenity.latitude, amenity.longitude, 0.0, 0)).let { amenity.seenFrom(it.latitude, it.longitude) }

    /** Without a position, where the user looks. */
    private fun amenitiesFrom(): Pair<Double, Double>? = amenities?.away?.let { it.latitude to it.longitude } ?: position?.let { it.latitude to it.longitude } ?: view?.let { it.latitude to it.longitude }

    private fun showNearestAmenities() {
        val page = amenities?.takeIf { it.kind != null } ?: return
        val now = screen ?: return
        // After a hospital far away, the next toilet would be a dot among others.
        zoomBack()
        val before = view?.zoom ?: return
        listedAmenities(page).firstOrNull()?.let { view = view?.showing(it.latitude, it.longitude, now) }
        zoomBefore = view?.zoom?.takeIf { it != before }?.let { before to it }
    }

    /** Not when the user has changed it since. */
    private fun zoomBack() {
        val (before, shown) = zoomBefore ?: return
        zoomBefore = null
        view = view?.let { if (it.zoom == shown) it.copy(zoom = before) else it }
    }

    private var summarizing: Job? = null
    private var summarized: List<Any>? = null

    /** Only for what the user has tapped on the map, and also after the user has switched the search on. */
    private fun summarize() {
        val now = card?.takeIf { it.isTappedPoint } ?: return
        val before = summarizing
        // One that is being written for another profile would show its style.
        val wanted = listOf(now.place.article.key, settings.user.value.chosen.words, settings.effective.value.let { it.language to it.audience })
        if (before?.isActive == true && summarized == wanted) return
        summarized = wanted
        summarizing = viewModelScope.launch {
            before?.cancelAndJoin()
            webFacts.summarize(now.place)
        }
    }

    /** The user may have added a key or changed a switch. */
    fun onReturn() {
        if (amenities?.state?.problem != null) askForAmenities()
        if (asking?.isActive == true) return // The rest is still coming.
        loadHours()
        summarize()
        // What was found is written in the language of the profile, which may be another one now.
        card?.takeIf { !it.isTappedPoint }?.let { viewModelScope.launch { webFacts.show(it.place.article) } }
    }

    /** Set by the map. Null while it isn't drawn. */
    var screen: MapScreen? = null

    private val shown = LruCache<String, Pair<Place, Boolean>>(MAX_CARDS)

    /** The place that a story is about, which the user may have left. */
    fun show(article: Article) {
        val known = shown[article.key]
        select(known?.first ?: places.firstOrNull { it.article.key == article.key } ?: Place(article, 0.0), known?.second ?: (article.facts != null))
    }

    val saved: StateFlow<List<YourPlace>> = yourPlaces.places

    fun star(card: CardState, isStarred: Boolean) = star(YourPlace(card.place.article, card.place.sight, card.isTappedPoint), isStarred)

    fun star(place: YourPlace, isStarred: Boolean) = yourPlaces.star(place, isStarred)

    /** As seen from here, or without a distance while the position is unknown. */
    fun placeOf(saved: YourPlace): Place = Place(saved.article, 0.0, sight = saved.sight)
        .let { place -> position?.let { place.seenFrom(it.latitude, it.longitude) } ?: place }

    /** One of "Your places", which can be far away. Then the map goes there and shows what is around it. */
    fun show(saved: YourPlace) {
        val place = placeOf(saved)
        picked = place
        if (position != null && places.any { it.article.key == saved.article.key }) return selectFromList(place)
        look()
        lookAt(saved.article)
        view = (view ?: MapView.of(saved.article.latitude, saved.article.longitude)).centredOn(saved.article.latitude, saved.article.longitude)
        select(place, saved.isTappedPoint)
    }

    /** The town whose places are in the list, until the user moves the map. */
    var searched by mutableStateOf<String?>(null)
        private set

    /** A place away from the user to which the map went, and whose weather it shows. Without a [name] the user has moved it there by hand. */
    class Elsewhere(val name: String?, val spot: Spot)

    /** Null where the user is. */
    var elsewhere by mutableStateOf<Elsewhere?>(null)
        private set

    /** What the user has searched for, until the map goes back to the user. */
    private var searchedFor: Away? = null

    private fun lookAt(at: Article) {
        // Close to the user, the weather is the same.
        val isNear = position?.let { at.distanceFrom(it.latitude, it.longitude) <= PlaceWeather.SAME_METERS } == true
        elsewhere = Spot.of(at.latitude, at.longitude)?.takeIf { !isNear }?.let { Elsewhere(at.title, it) }
    }

    private suspend fun followWeather(middles: Flow<Position>) = middles.collectLatest { at ->
        delay(STILL_MILLIS)
        val middle = Spot.of(at.latitude, at.longitude) ?: return@collectLatest
        val now = weatherSpot(elsewhere?.spot, middle, position?.let { Spot.of(it.latitude, it.longitude) }, settings.user.value.global.weatherKilometers)
        if (now != elsewhere?.spot) elsewhere = now?.let { Elsewhere(null, it) }
    }

    /** To what the user has searched for. In a town, the list shows its places, and a sight opens. */
    fun goTo(found: FoundPlace) {
        val at = found.article
        if (!found.isArea && isFollowing && places.any { it.article.key == at.key }) return selectFromList(placeOf(YourPlace(at)))
        val open = amenities
        closeCard()
        clearTapped()
        view = (view ?: MapView.of(at.latitude, at.longitude)).centredOn(at.latitude, at.longitude).copy(zoom = found.zoom)
        places = emptyList()
        startLooking()
        lookAt(at)
        searchedFor = Away(at.title, at.latitude, at.longitude).takeIf { elsewhere != null }
        if (!found.isArea) return select(placeOf(YourPlace(at)))
        searched = at.title
        // The panel was open before the search, so it is about the town now.
        amenities = open
        moveAmenities(searchedFor)
    }

    /** How the map was before it showed the spot of a photo. */
    private class Before(val view: MapView?, val card: CardState?)
    private var before: Before? = null
    private var photoPlace: String? = null

    /** The map goes to the [spot] of a photo. Its [place] opens, if it has one, and is on the map too. */
    fun showPhoto(spot: Spot, place: YourPlace?) {
        before = Before(view.takeIf { !isFollowing }, card)
        photoPlace = place?.article?.key
        look()
        val now = view ?: MapView.of(spot.latitude, spot.longitude)
        view = now.centredOn(spot.latitude, spot.longitude).run { copy(zoom = zoom.coerceAtLeast(MapView.START_ZOOM)) }
        closeCard()
        clearTapped()
        if (place == null) return
        val at = place.article
        if (at.distanceFrom(spot.latitude, spot.longitude) < FURTHEST_WITH_PHOTO_METERS) screen?.let { view = view?.showing(at.latitude, at.longitude, it) }
        select(placeOf(place), place.isTappedPoint)
    }

    /** Back to the photo. A place that the user has opened meanwhile stays, because the photo may be of it. */
    fun leavePhoto() {
        val then = before ?: return
        before = null
        clearTapped()
        if (card != null && card?.place?.article?.key != photoPlace) return
        if (then.view == null) follow() else view = then.view
        if (then.card == null) closeCard() else select(then.card.place, then.card.isTappedPoint)
    }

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

    private fun loadHours() {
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

    fun showPicture(isOpen: Boolean) {
        card = card?.copy(isPictureOpen = isOpen)
    }

    /** The picture of an open card with more pixels, for zooming in. Null when there is none or it doesn't come. */
    suspend fun sharpImage(card: CardState): ImageBitmap? = card.card?.sharpImageUrl?.let { images.get(it) }?.let { decode(it) }

    /** With the distance and direction of now, which change while the user walks. */
    fun placeOf(card: CardState): Place = places.firstOrNull { it.article.key == card.place.article.key }
        ?: position?.let { card.place.seenFrom(it.latitude, it.longitude) }
        ?: card.place

    fun closeCard() {
        asking?.cancel() // Its late answer would open the card again.
        loading?.cancel()
        translating?.cancel()
        loadingHours?.cancel()
        loadingName?.cancel()
        summarizing?.cancel()
        pageBelow = null
        card = null
    }

    private suspend fun decode(bytes: ByteArray): ImageBitmap? = withContext(Dispatchers.Default) {
        try {
            val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, size)
            // A very long picture would need more memory than the app has.
            var smaller = 1
            while (size.outWidth.toLong() * size.outHeight / (smaller * smaller) > MOST_PIXELS) smaller *= 2
            val options = BitmapFactory.Options().apply { inSampleSize = smaller }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)?.asImageBitmap()
        } catch (e: CancellationException) {
            throw e
        } catch (_: RuntimeException) {
            null
        }
    }

    companion object {
        /** A screen shows about 12. A tile takes 256 KB. */
        private const val MAX_PICTURES = 80

        /** The map and the places come first. */
        private const val PREPARE_AFTER_MILLIS = 2_000L

        /** The map counts as moved only once it stands still. */
        private const val STILL_MILLIS = 2_000L
        private const val LONGEST_READING_MILLIS = 5_000L
        private const val LONGEST_WAIT_MILLIS = 15_000L

        /** A place that is further away would make the map too small. */
        private const val FURTHEST_WITH_PHOTO_METERS = 3_000
        private const val MAX_NEIGHBOURS = 2
        private const val MAX_CARDS = 100

        /** Each takes 4 bytes. */
        private const val MOST_PIXELS = 12_000_000

        /** Wikipedia names at most 50 places per language. */
        private const val MAX_THUMBNAILS = 100

        val Factory = viewModelFactory {
            initializer {
                val app = this[APPLICATION_KEY] as WikAiWalkApplication
                MapViewModel(app.tiles, app.images, app.styles, app.languageMaps, app.wikipedia, app.settings, app.openingHours, app.lookAround, app.heard, app.webFacts, app.placeNames, app.tappedPlaces, app.nameReader, app.translations, app.yourPlaces, app.compass, app.nearbyAmenities, app.emergencyCountries, app.countryGuide, app.travelGuides, app.wallClock)
            }
        }
    }
}
