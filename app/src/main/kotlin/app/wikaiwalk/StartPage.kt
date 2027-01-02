package app.wikaiwalk

import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.wikaiwalk.area.AreaPages
import app.wikaiwalk.core.ai.AiService
import app.wikaiwalk.core.location.LocationPermission
import app.wikaiwalk.core.location.LocationStatus
import app.wikaiwalk.core.photo.whereabouts
import app.wikaiwalk.core.places.TappedState
import app.wikaiwalk.core.places.YourPlace
import app.wikaiwalk.core.sights.AmenityKind
import app.wikaiwalk.core.search.MapsLink
import app.wikaiwalk.core.settings.DataSource
import app.wikaiwalk.core.settings.GlobalSettings
import app.wikaiwalk.core.settings.Profile
import app.wikaiwalk.core.voice.StoryState
import app.wikaiwalk.core.walk.TourPhase
import app.wikaiwalk.core.walk.TourState
import app.wikaiwalk.core.walk.TourVisit
import app.wikaiwalk.core.wiki.Article
import app.wikaiwalk.legal.ReportSheet
import app.wikaiwalk.location.LocationSection
import app.wikaiwalk.map.ActionButton
import app.wikaiwalk.map.AmenitiesActions
import app.wikaiwalk.map.AmenitiesSection
import app.wikaiwalk.map.CountryActions
import app.wikaiwalk.map.CountrySection
import app.wikaiwalk.map.CameraButton
import app.wikaiwalk.map.CardState
import app.wikaiwalk.map.MapSection
import app.wikaiwalk.map.PhotoOnMap
import app.wikaiwalk.map.PlaceActions
import app.wikaiwalk.map.PlaceSection
import app.wikaiwalk.map.TappedSection
import app.wikaiwalk.map.imageSource
import app.wikaiwalk.settings.NO_POSITION
import app.wikaiwalk.settings.Page
import app.wikaiwalk.settings.SettingsRow
import app.wikaiwalk.settings.Toast
import app.wikaiwalk.settings.UsualAddressButton
import app.wikaiwalk.photo.weatherText
import app.wikaiwalk.share.BackupMessage
import app.wikaiwalk.storage.StoreMessage
import app.wikaiwalk.ui.Brand
import app.wikaiwalk.ui.FullPicture
import app.wikaiwalk.ui.Message
import app.wikaiwalk.ui.MessageAction
import app.wikaiwalk.ui.OnHold
import app.wikaiwalk.ui.Pill
import app.wikaiwalk.ui.SmallText
import app.wikaiwalk.ui.name
import app.wikaiwalk.ui.walkedText
import app.wikaiwalk.usage.alertText
import app.wikaiwalk.voice.QuestionField
import app.wikaiwalk.voice.ReadAlongButton
import app.wikaiwalk.voice.StoryBar
import app.wikaiwalk.walk.SKIP_BELOW
import app.wikaiwalk.walk.TourButton
import app.wikaiwalk.walk.TourButtonActions
import app.wikaiwalk.walk.TourOver
import app.wikaiwalk.walk.TourWalk
import app.wikaiwalk.walk.lastMinutesText
import app.wikaiwalk.weather.WeatherPages
import app.wikaiwalk.wiki.NearbySection
import app.wikaiwalk.wiki.PlaceItem
import app.wikaiwalk.wiki.whereabouts
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

/** The map with the panel below it: the places around the user, or the card of one of them. */
internal class StartPage(activity: MainActivity) : Pages(activity) {
    private val areaPages = AreaPages(activity)
    private val weather = WeatherPages(activity)

    @Composable
    fun Page(isOpening: Boolean) {
        val state by model.state.collectAsStateWithLifecycle()
        val user by options.user.collectAsStateWithLifecycle()
        val playing by model.story.collectAsStateWithLifecycle()
        LaunchedEffect(state) { map.onSurroundings(state) }
        val here = (state.location as? LocationStatus.Found)?.position
        LaunchedEffect(here) { here?.let { withContext(app.background) { app.areaWork.onVisit(it.latitude, it.longitude) } } }
        LaunchedEffect(Unit) { map.onReturn() }
        DisposableEffect(Unit) {
            app.isMapShown.value = true
            onDispose { app.isMapShown.value = false }
        }
        val scroll = rememberScrollState()
        // The list may be scrolled far down, and the place begins at the top.
        LaunchedEffect(map.taps, map.amenities?.kind) { if (map.card != null || map.tapped != null || map.amenities != null) scroll.scrollTo(0) }
        /** The place that the user asks about. */
        // An answer that was still spoken while another page was open has its button to stop it again.
        var asked by rememberSaveable { mutableStateOf(stories.answered()) }
        val amenities = map.amenities
        val card = map.openCard
        val article = card?.place?.article
        val story = (playing as? StoryState.About)?.takeIf { it.article.key == article?.key }
        val isAsking = article != null && asked == article.key
        SideEffect { map.asked = asked }
        /** Another article that the guide tells in the talk. */
        val talk by app.questions.state.collectAsStateWithLifecycle()
        val topic = talk.topicPhase.takeIf { isAsking }
        val tour by app.tour.state.collectAsStateWithLifecycle()
        stories.Asking(isAsking, playing, scroll, tour.isOn) { asked = null }
        // The place begins at the top, wherever the user was in the questions.
        var wasAsking by remember { mutableStateOf(isAsking) }
        LaunchedEffect(isAsking) {
            if (wasAsking && !isAsking) scroll.scrollTo(0)
            wasAsking = isAsking
        }
        /** Pausing the story or going on shows its text again. */
        fun showStory() {
            asked = null
        }
        fun closeQuestion() {
            asked = null
            app.questions.close()
        }
        LaunchedEffect(map.picked) {
            val place = map.picked ?: return@LaunchedEffect
            map.forgetPicked()
            // A pause is a wish for silence. The clock tells the open place when it goes on. A question makes a pause too.
            if ((tour.phase == TourPhase.Running || asked != null) && stories.visit(place)) asked = null
        }
        // Another place was tapped in the meantime.
        LaunchedEffect(article) {
            if (asked != null && asked != article?.key) closeQuestion()
            app.questions.show(article)
        }
        val told = followTour(tour, playing, isAsking)
        val isTelling = story is StoryState.Speaking || story is StoryState.Paused
        val words by model.teller.parts.collectAsStateWithLifecycle()
        // Every place can be read in the high panel. While it is told, the text there moves along with the voice.
        // So can the country, the emergency numbers and each list behind the same button. It stays high from one to the next.
        val canRise = card != null && !isAsking || amenities != null
        val isHigh = canRise && (if (amenities != null) options.isReadingAmenities else options.isReading) && !options.isPanelFolded
        val canRead = card != null && !isAsking && isTelling && words.isNotEmpty()
        val isTold = isTelling || story is StoryState.Preparing
        LaunchedEffect(article?.key, isTold, tour.isOn, amenities == null) {
            // A list of toilets only lies over the place.
            if (amenities == null && !options.highPanel.staysHigh(article?.key, isTold, tour.isOn)) options.isReading = false
        }
        val way by app.way.state.collectAsStateWithLifecycle()
        val step = user.effective(options.phoneLanguage()).tourAddsMinutes
        val kept by app.tours.all.collectAsStateWithLifecycle()
        val finished = kept.firstOrNull { tour.phase == TourPhase.Over && it.id == tour.savedId }
        // Whatever the user opens now is more important than the end of the tour.
        if (finished != null && card == null && map.tapped == null && amenities == null && !isAsking) return activity.tourPages.Goodbye(finished) { map.follow() }
        fun read(isWanted: Boolean) {
            if (amenities != null) options.isReadingAmenities = isWanted else options.isReading = isWanted
        }
        LaunchedEffect(amenities == null) { if (amenities == null) options.isReadingAmenities = false }
        fun close() = when {
            isAsking -> closeQuestion()
            card != null -> {
                if (map.closeGuide()) options.isReading = false else map.closeCard()
                // Its message belongs to this place, and says what to tap there.
                if (story is StoryState.Failed) model.teller.stop() else Unit
            }
            else -> map.clearTapped()
        }
        fun closeAndReturn() {
            // On a tour, the map belongs to the walk.
            if (!isAsking && tour.isOn) {
                map.visited = null
                map.follow()
            }
            close()
        }
        fun startTour() {
            if (isAsking) asked = null
            if (card == null) map.clearTapped()
            if (!stories.startTour(card?.let(map::placeOf))) return
            // The map comes back to the user and turns along the way, also when north was at the top before.
            map.turnWithUser(true)
            map.follow()
        }
        val all by photos.all.collectAsStateWithLifecycle()
        val ownPhoto = photos.page?.takeIf { photos.isOnMap }?.let { page -> all.firstOrNull { it.id == page.id } }
        val photoOnMap = ownPhoto?.whereabouts?.let { PhotoOnMap(it, activity.photoPages::backToPhoto) }
        // The card of its own place came with the photo, so it isn't a step of its own.
        BackHandler(enabled = photoOnMap != null, onBack = activity.photoPages::backToPhoto)
        BackHandler(enabled = (card != null && (photoOnMap == null || ownPhoto.place?.article?.key != article?.key)) || map.tapped != null, onBack = ::closeAndReturn)
        BackHandler(enabled = amenities != null, onBack = map::closeAmenities)
        BackHandler(enabled = isHigh) { read(false) }
        Warnings(state, playing)
        val picture = card?.image
        if (picture != null && card.isPictureOpen) {
            FullPicture(picture, card.place.article.name(), card.card?.let { imageSource(it) }, { map.sharpImage(card) }) { map.showPicture(false) }
        }
        ReportSheet(reports) { options.toast = Toast(R.string.toast_reported) }
        StartScreen(
            map = { modifier, covered ->
                // With another address, every part of the map is loaded anew.
                key(user.global.mapAddress) {
                    MapSection(
                        map, user.chosen.name, covered, user.global.turnsMap, user.effective(options.phoneLanguage()).mapLanguage,
                        onTurn = {
                            val turns = !user.global.turnsMap
                            val knowsWay = map.turnWithUser(turns)
                            options.toast = Toast(if (!turns) R.string.toast_map_north else if (knowsWay) R.string.toast_map_turns else R.string.toast_map_turns_later)
                        },
                        onSearch = {
                            activity.search.open()
                            options.open(Page.Search)
                        },
                        onOpenLicence = apps::openLink,
                        modifier,
                        isCovered = isOpening,
                        photo = photoOnMap,
                        way = way.tour?.way,
                        onAmenities = if (!hasKey(AiService.Geoapify)) null else {
                            {
                                options.isPanelFolded = false
                                if (amenities == null) map.openAmenities() else map.closeAmenities()
                            }
                        },
                        weather = { weather.OnMap(user.global) },
                        isLow = isHigh && covered > 0.dp,
                    )
                }
            },
            onSettings = { options.open(Page.Settings) },
            onProfiles = { options.open(Page.Profiles) },
            onPlaces = { options.open(Page.Places) },
            actions = StartActions(
                reading = if (!isHigh || !canRead || article == null || story == null) null else {
                    { key(article.key) { stories.ReadAlong(story, article.name()) { options.isReading = false } } }
                },
                floating = if (!canRead || isHigh) null else {
                    { ReadAlongButton { options.isReading = true } }
                },
                buttons = {
                    Row(Modifier.padding(bottom = if (it || isHigh || told == null && !tour.canAdd) 0.dp else SKIP_BELOW), Arrangement.spacedBy(10.dp)) {
                        CameraButton(onClick = { apps.takePhoto(null) }, onHold = { apps.choosePhoto(null) })
                        if (card != null || tour.isOn) Row(Modifier.padding(top = 6.dp), Arrangement.spacedBy(10.dp)) {
                            // An article that is told comes before everything else, also on a tour.
                            if (topic != null) stories.TopicButton(topic) else if (tour.isOn) {
                                TourButton(
                                    tour, app.clock, step,
                                    TourButtonActions(onTap = {
                                        showStory()
                                        app.questions.stop()
                                        if (tour.phase != TourPhase.Paused) app.tour.pause() else if (card == null || !stories.visit(map.placeOf(card))) app.tour.resume()
                                    },
                                    onStop = {
                                        app.questions.stop()
                                        app.tour.stop()
                                    },
                                    onSkip = if (told == null) null else {
                                        {
                                            app.questions.stop()
                                            app.tour.skip()
                                        }
                                    },
                                    onEndVisit = if (told == null || !tour.isChosen(told)) null else {
                                        {
                                            app.questions.stop()
                                            app.tour.endVisit()
                                        }
                                    },
                                    onMore = app.tour::extend, onLess = app.tour::reduce),
                                    // They would cover the answers, or the text. "Back" is there, and brings them back.
                                    hasSmallButtons = !isAsking && !isHigh,
                                )
                            } else if (card != null) {
                                val hold = OnHold(stringResource(R.string.tour_start), ::startTour)
                                // A tour that was just stopped keeps its story for a moment, but only for the undo.
                                stories.StoryButton(story.takeIf { tour.phase != TourPhase.Stopped }, onTap = ::showStory, hold) {
                                    if (card.place.article.facts != null) {
                                        ActionButton(stringResource(R.string.guide), it { stories.askGuide(map.placeOf(card)) }, icon = null, Brand.Yellow, isGuide = true, onHold = hold)
                                    } else {
                                        ActionButton(stringResource(R.string.listen), it { stories.tell(card.place.article) }, R.drawable.ic_listen, Brand.Yellow, onHold = hold)
                                    }
                                }
                            }
                            if (card != null) stories.AskButton(isAsking && !options.isPanelFolded) {
                                if (isAsking && options.isPanelFolded) options.isPanelFolded = false else if (isAsking) closeQuestion() else {
                                    asked = card.place.article.key
                                    // The text field needs room.
                                    options.isPanelFolded = false
                                    app.questions.open(card.place.article)
                                }
                            }
                        }
                    }
                },
                footer = if (article == null || !isAsking || options.isPanelFolded) null else {
                    {
                        QuestionField(article.key, user.effective(options.phoneLanguage()).language, activity::onWriting, app.questions::begin) { stories.ask(article, it) }
                    }
                },
                below = { activity.tourPages.FeetButton(::startTour, tour.isOn) },
            ),
            step = if (options.isPanelFolded) PanelStep.Folded else if (isHigh) PanelStep.Reading else PanelStep.Half,
            canRise = canRise,
            onStep = {
                options.isPanelFolded = it == PanelStep.Folded
                read(it == PanelStep.Reading)
                if (options.isPanelFolded && isAsking) closeQuestion()
            },
            scroll = scroll,
        ) { fold ->
            val hasList = state.location is LocationStatus.Found || state.places.isNotEmpty() || map.looked != null
            fun unfold() {
                options.isPanelFolded = false
            }
            // While the user looks at another part of the map, its places are more important.
            val isTourShown = card == null && map.tapped == null && amenities == null && map.looked == null && (tour.phase == TourPhase.Over || tour.isOn && told == null)
            val placeOf = { stop: Article -> map.placeOf(YourPlace(stop)) }
            when {
                amenities != null -> AmenitiesSection(
                    amenities, map.listedAmenities(amenities), map::placeOf,
                    AmenitiesActions(
                        onKind = map::chooseAmenities,
                        onInfo = map::showCountry,
                        onEmergency = map::showEmergency,
                        onCountry = map::showEmergency,
                        onHere = map::follow,
                        onCall = apps::openPhone,
                        onOpenMaps = apps::openMaps,
                        onFurther = map::lookFurtherForAmenities,
                        onAgain = map::askForAmenities,
                        onOpenKey = { options.open(SettingsRow.Sights) },
                        onOpenUsage = { options.open(Page.Usage) },
                        onClose = map::closeAmenities,
                    ),
                    fold.isFolded,
                    hasPosition = map.position != null || !map.isFollowing,
                    now = map.now(),
                    words = map.countryWords,
                ) { page ->
                    CountrySection(
                        page, map.countryStates.collectAsStateWithLifecycle().value, map.countryWords, user.effective(options.phoneLanguage()).language, user.effective(options.phoneLanguage()).currency, map.now().toLocalDate(),
                        map.guides, user.chosen.name,
                        CountryActions(
                            onWords = map::translateCountry,
                            onWrite = map::writeCountry,
                            onCountry = map::showCountry,
                            onOpenLink = apps::openLink,
                            onOpenKey = { options.open(SettingsRow.Key) },
                            onOpenUsage = { options.open(Page.Usage) },
                            onOpenSettings = { options.open(SettingsRow.Network) },
                            onGuides = map::findGuides,
                            onListen = { guide ->
                                map.openGuide(guide)
                                // It is told in the large panel, to read along.
                                options.highPanel.opensHigh(guide.key)
                                options.isReading = true
                                val isTold = (playing as? StoryState.About)?.takeIf { it is StoryState.Preparing || it is StoryState.Speaking || it is StoryState.Paused }?.article?.key == guide.key
                                if (isTold) model.teller.resume() else stories.tellGuide(guide)
                            },
                            onChangingTables = { map.chooseAmenities(AmenityKind.ChangingTable) },
                        ),
                    )
                }
                card != null -> Card(card, story, tour, isAsking, ::closeAndReturn, fold, ::unfold)
                map.tapped != null -> map.tapped?.let {
                    TappedSection(it, map::choose, apps::openMaps, { options.open(SettingsRow.Sights) }, ::closeAndReturn, fold, ::unfold)
                }
                fold.isFolded -> FoldedList(state, playing, user.chosen)
                isTourShown && tour.isOn -> TourWalk(
                    tour, app.clock, app.guide.text.collectAsStateWithLifecycle().value, step,
                    way.tour?.takeIf { it.meters > 0 || it.steps != null }?.let { listOfNotNull(walkedText(it.meters), it.steps?.let { steps -> pluralStringResource(R.plurals.steps, steps, steps) }).joinToString(", ") },
                    state.places.filter { !it.article.isBroad && it.article.facts == null && !tour.has(it.article) }.take(PLACES_AROUND),
                    placeOf, map::selectFromList, map::thumbnail, app.tour::extend, app.tour::decline,
                    { place -> way.tour?.stops?.firstOrNull { it.article.key == place.key }?.weather?.let { weatherText(activity, it, user.global.degrees) } },
                )
                isTourShown -> TourOver(tour, placeOf, map::selectFromList, map::thumbnail, app.tour::close) { activity.tourPages.WalkOnButton(step) }
                else -> PanelTitle(
                    map.searched?.let { stringResource(R.string.nearby_title_town, it) } ?: stringResource(if (map.looked == null) R.string.nearby_title else R.string.nearby_title_look),
                    stringResource(if (map.looked == null) R.string.nearby_order else R.string.nearby_order_look).takeIf { hasList },
                    start = map.searched?.let { town ->
                        { map.view?.let { areaPages.TownButton(town, it) } }
                    },
                )
            }
            if (fold.isFolded) return@StartScreen
            Column(Modifier.padding(horizontal = 20.dp), Arrangement.spacedBy(12.dp)) {
                (playing as? StoryState.About)?.takeIf { story == null }?.let {
                    StoryBar(it, stories.storyActions(user.chosen), stories::openStory)
                    stories.StoryProblems(it, user.chosen)
                }
                val store by app.safeStore.problem.collectAsStateWithLifecycle()
                store?.let { StoreMessage(it) }
                UsageAlertMessage(user.global)
                areaPages.OldMessage()
                areaPages.StoriesMessage()
                val plan by sharing.plan.collectAsStateWithLifecycle()
                plan.problem?.takeIf { plan.isDaily }?.let { BackupMessage(it, sharing::repair) }
                val nearby = map.looked?.nearby ?: state.nearby
                if (nearby.isFromArea) areaPages.Offline(map.view, if (map.looked == null) state.places else map.places)
                if (map.isMapMissing && !(nearby.isFromArea && map.view?.let { app.areas.hasMapAt(it.latitude, it.longitude) } == true)) {
                    SmallText(stringResource(R.string.map_missing))
                    // Whichever map doesn't come, there is the other one.
                    val hasPictures = user.global.showsMapPictures
                    if (!map.isLanguageMapImpossible) Pill(stringResource(if (hasPictures) R.string.map_usual else R.string.map_use_pictures), { options.changeGlobal(user.global.withMapPictures(!hasPictures)) })
                }
                if (map.isLanguageMapImpossible && user.global.mapLanguage != null) SmallText(stringResource(R.string.map_language_impossible))
                if ((map.looked?.nearby ?: state.nearby).problem != null) UsualAddressButton(user.global, DataSource.Wiki, options::resetAddress)
                LocationSection(
                    permission = state.permission,
                    status = state.location,
                    onAskPermission = {
                        activity.askForLocation()
                    },
                    onOpenAppSettings = {
                        activity.openAppSettings()
                    },
                    onOpenLocationSettings = { apps.open(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)) },
                )
            }
            if (card == null && map.tapped == null && amenities == null && hasList && !isTourShown) {
                val nearby = map.looked?.nearby ?: state.nearby
                val places = if (map.looked == null) state.places else map.places
                NearbySection(
                    nearby,
                    map.looked?.sightsState ?: state.sights,
                    places,
                    isLooking = map.looked != null,
                    onSelect = map::selectFromList,
                    thumbnail = map::thumbnail,
                    onOpenSettings = { options.open(SettingsRow.Wikis) },
                    note = if (nearby.isFromArea) areaPages.notes(places) else null,
                )
            }
        }
    }

    /**
     * On an automatic tour, the card of each place opens with its story and closes with its end. What the user
     * opens or closes in between stays. Returns what is told now.
     */
    @Composable
    private fun followTour(tour: TourState, playing: StoryState, isAsking: Boolean): Article? {
        val told = tour.stops.lastOrNull { tour.isOn && it.visit == TourVisit.Now && (playing as? StoryState.About)?.article?.key == it.article.key }?.article
        var shown by rememberSaveable { mutableStateOf<String?>(null) }
        // Whether the story of the place that the user has chosen is over.
        val chosen = tour.stops.lastOrNull { it.article.key == map.visited }?.takeIf { it.visit != TourVisit.Now && it.visit != TourVisit.Waiting }
        // The user looks for a toilet, and no story may close that list. Afterwards the card is there as usual.
        val isSearching = map.amenities != null
        LaunchedEffect(told?.key, tour.phase, isAsking, chosen, isSearching) {
            // Until the time for an undo is over, nobody knows whether the tour goes on.
            if (isAsking || isSearching || tour.phase == TourPhase.Stopped) return@LaunchedEffect
            val key = map.card?.place?.article?.key
            // Its story can be over before the screen has shown it, for example without internet.
            val isChosenOpen = chosen != null && key == chosen.article.key
            if (told != null) {
                if ((shown != told.key || isChosenOpen) && key != told.key) map.show(told)
            } else if (key != null && (shown == key || isChosenOpen) && (tour.isOn || tour.phase == TourPhase.Over)) {
                map.closeCard()
            }
            shown = told?.key
            if (chosen == null) return@LaunchedEffect
            map.visited = null
            // The tour goes on, so the message on its card would be gone too soon.
            if (chosen.visit == TourVisit.Failed) options.toast = Toast(R.string.tour_visit_failed, app.ownNames.names.value.of(chosen.article))
            // Unless the user has opened something else meanwhile.
            if (map.tapped == null && (map.card == null || map.card?.place?.article?.key == told?.key)) map.follow()
        }
        return told
    }

    /** One line of the folded panel, while no place is chosen: what is told, or what is nearest. */
    @Composable
    private fun FoldedList(state: MainUiState, playing: StoryState, chosen: Profile) = Box(Modifier.padding(horizontal = 20.dp)) {
        val nearby = map.looked?.nearby ?: state.nearby
        val nearest = (if (map.looked == null) state.places else map.places).firstOrNull()
        when {
            playing is StoryState.About && playing !is StoryState.Finished && playing !is StoryState.Failed ->
                StoryBar(playing, stories.storyActions(chosen), stories::openStory)
            nearest != null -> key(nearest.article.key) {
                PlaceItem(
                    nearest, map::selectFromList, map::thumbnail,
                    note = whereabouts(nearest).let { if (it.isEmpty()) it else stringResource(R.string.nearby_nearest, it) }, imageSize = DpSize(76.dp, 56.dp),
                )
            }
            else -> SmallText(
                stringResource(
                    when {
                        state.location !is LocationStatus.Found -> R.string.location_none
                        nearby.problem != null -> R.string.nearby_problem_title
                        nearby.articles == null -> R.string.nearby_searching
                        else -> R.string.nearby_none
                    },
                ),
                Modifier.padding(vertical = 16.dp),
            )
        }
    }

    /** They stand in the panel, so it can't stay folded when a new one comes. */
    @Composable
    private fun Warnings(state: MainUiState, playing: StoryState) {
        val ai by model.ai.collectAsStateWithLifecycle()
        val voice by app.googleVoice.failure.collectAsStateWithLifecycle()
        val alerts by app.usage.alerts.open.collectAsStateWithLifecycle()
        val backup by sharing.plan.collectAsStateWithLifecycle()
        val store by app.safeStore.problem.collectAsStateWithLifecycle()
        val location = state.location
        val now = setOfNotNull(
            store?.let { "store $it" },
            (playing as? StoryState.Failed)?.let { "story ${it.article.key} ${it.problem}" },
            ai.problem?.takeIf { ai.isNews }?.let { "ai $it" },
            voice?.let { "voice $it" },
            alerts.firstOrNull()?.let { "costs $it" },
            backup.problem?.takeIf { backup.isDaily }?.let { "backup $it" },
            state.permission.takeIf { it != LocationPermission.Precise }?.let { "permission $it" },
            if (location is LocationStatus.Lost || location == LocationStatus.SwitchedOff) NO_POSITION else null,
            // Something to read or to choose from.
            map.tapped?.takeIf { it !is TappedState.Asking }?.let { "tapped ${it.point}" },
        )
        LaunchedEffect(now) { options.onWarnings(now) }
    }

    @Composable
    private fun ColumnScope.Card(card: CardState, story: StoryState.About?, tour: TourState, isAsking: Boolean, onBack: () -> Unit, fold: PanelFold, onUnfold: () -> Unit) {
        val user by options.user.collectAsStateWithLifecycle()
        val facts by map.facts.collectAsStateWithLifecycle()
        val saved by map.saved.collectAsStateWithLifecycle()
        val ai by model.ai.collectAsStateWithLifecycle()
        val article = card.place.article
        PlaceSection(
            state = card,
            isLarge = options.isReading,
            place = map.placeOf(card),
            isStarred = if (article.isVoyage) null else saved.any { it.isStarred && it.isAbout(article) },
            facts = facts[article.key],
            link = map.linkOf(card),
            actions = PlaceActions(
                onOpenArticle = stories::read,
                onOpenLink = apps::openLink,
                onOpenMaps = { apps.openMaps(MapsLink.of(card.place, card.name)) },
                onListen = stories::tell,
                onSwitchOnSearch = { if (user.chosen.searchesInternet == false) options.edit(user.chosen) else options.open(SettingsRow.AiSearch) }
                    .takeIf { !(user.chosen.searchesInternet ?: user.global.searchesInternet) },
                isSearchOffInProfile = user.chosen.searchesInternet == false,
                onOpenSettings = options::open,
                onBack = onBack,
                onHoldImage = { map.showPicture(true) },
                onStar = {
                    map.star(card, it)
                    options.toast = Toast(if (it) R.string.toast_star else R.string.toast_star_gone)
                },
                onShare = { activity.placeCards.open(YourPlace(article, card.place.sight, card.isTappedPoint)) }.takeUnless { article.isVoyage },
                onOriginal = map::showOriginal,
                onTranslate = { map.translate(mayUseMobileData = true) },
            ),
            language = user.effective(options.phoneLanguage()).language,
            original = model.teller.originals.collectAsStateWithLifecycle().value,
            isToldInOriginal = story != null && story !is StoryState.Preparing && story !is StoryState.Failed && !ai.isRetold && ai.translatedFrom == null,
            talk = if (!isAsking) null else {
                { stories.Talk(article, article.name(), user.chosen) }
            },
            notices = {
                if (story != null) stories.StoryProblems(story, user.chosen)
            },
            story = if (story == null || story is StoryState.Failed) null else {
                { stories.Told(story, ai, user.chosen, card.hours, facts[article.key], stories.storyReport(article, ai)) }
            },
            fold = fold,
            onUnfold = onUnfold,
            hint = when {
                tour.phase == TourPhase.Paused -> stringResource(if (tour.canVisit(article)) R.string.tour_paused_here else R.string.tour_paused)
                tour.canAdd && story != null -> lastMinutesText(tour, app.clock, user.effective(options.phoneLanguage()).tourAddsMinutes)
                tour.isOn && story != null -> tour.next?.let { stringResource(R.string.tour_next, it.name()) }
                tour.isOn || tour.phase == TourPhase.Stopped || story != null || article.facts != null || article.isVoyage -> null
                else -> stringResource(R.string.tour_hint)
            },
            photos = {
                val own = YourPlace(article, card.place.sight, card.isTappedPoint)
                val all by photos.all.collectAsStateWithLifecycle()
                val here = remember(all, article.key) { all.filter { it.isOf(own) } }
                if (here.isNotEmpty()) Pill(pluralStringResource(R.plurals.photo_stack, here.size, here.size), { photos.open(here.first()) })
            },
        )
    }

    /** One after the other, so that they never fill the screen. */
    @Composable
    private fun UsageAlertMessage(global: GlobalSettings) {
        val alerts by app.usage.alerts.open.collectAsStateWithLifecycle()
        val alert = alerts.firstOrNull() ?: return
        val rates by app.exchange.rates.collectAsStateWithLifecycle()
        val text = LocalResources.current.alertText(alert, global.budget(alert.service), app.money(rates))
        Message(
            text.title,
            text.text,
            MessageAction(stringResource(R.string.alert_ok)) { app.usage.alerts.close(alert) },
            MessageAction(stringResource(R.string.usage_title)) { options.open(Page.Usage) },
        )
    }

    private companion object {
        /** On a tour. The user walks where they like, so none of them is better than the others. */
        const val PLACES_AROUND = 3
    }
}
