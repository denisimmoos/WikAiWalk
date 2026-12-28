package app.wikaiwalk

import android.Manifest.permission.ACCESS_COARSE_LOCATION
import android.Manifest.permission.ACCESS_FINE_LOCATION
import android.Manifest.permission.POST_NOTIFICATIONS
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Intent
import android.content.pm.PackageManager.PERMISSION_GRANTED
import android.graphics.Color.TRANSPARENT
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.provider.Settings
import android.speech.tts.TextToSpeech
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.OpenDocument
import androidx.activity.result.contract.ActivityResultContracts.OpenDocumentTree
import androidx.activity.result.contract.ActivityResultContracts.PickMultipleVisualMedia
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions
import androidx.activity.result.contract.ActivityResultContracts.RequestPermission
import androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Card
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import app.wikaiwalk.ai.AiServiceSetting
import app.wikaiwalk.ai.KeySetting
import app.wikaiwalk.ai.KeysViewModel
import app.wikaiwalk.ai.ModelSetting
import app.wikaiwalk.ai.keyStatus
import app.wikaiwalk.core.AppVersion
import app.wikaiwalk.core.ai.AiProblem
import app.wikaiwalk.core.ai.AiService
import app.wikaiwalk.core.ai.Exchange
import app.wikaiwalk.core.ai.KeyStatus
import app.wikaiwalk.core.location.LocationPermission
import app.wikaiwalk.core.location.LocationStatus
import app.wikaiwalk.core.map.tapped
import app.wikaiwalk.core.photo.Photo
import app.wikaiwalk.core.photo.PhotoGroup
import app.wikaiwalk.core.photo.albums
import app.wikaiwalk.core.photo.whereabouts
import app.wikaiwalk.core.places.Place
import app.wikaiwalk.core.places.TappedState
import app.wikaiwalk.core.places.YourPlace
import app.wikaiwalk.core.places.heard
import app.wikaiwalk.core.search.FactsState
import app.wikaiwalk.core.search.MapsLink
import app.wikaiwalk.core.search.webSearch
import app.wikaiwalk.core.settings.DataSource
import app.wikaiwalk.core.settings.GlobalSettings
import app.wikaiwalk.core.settings.Profile
import app.wikaiwalk.core.settings.UserSettings
import app.wikaiwalk.core.sights.HoursState
import app.wikaiwalk.core.usage.Money
import app.wikaiwalk.core.voice.AiState
import app.wikaiwalk.core.voice.AnswerPhase
import app.wikaiwalk.core.voice.StoryState
import app.wikaiwalk.core.voice.VoiceSound
import app.wikaiwalk.core.voice.of
import app.wikaiwalk.core.voice.usual
import app.wikaiwalk.core.walk.Vibration
import app.wikaiwalk.core.wiki.Article
import app.wikaiwalk.legal.ConsentScreen
import app.wikaiwalk.legal.LegalFacts
import app.wikaiwalk.legal.LegalScreens
import app.wikaiwalk.legal.ReportSheet
import app.wikaiwalk.legal.ReportViewModel
import app.wikaiwalk.location.LocationSection
import app.wikaiwalk.location.PositionDetails
import app.wikaiwalk.location.coordinates
import app.wikaiwalk.map.ActionButton
import app.wikaiwalk.map.CameraButton
import app.wikaiwalk.map.CardState
import app.wikaiwalk.map.GroupMap
import app.wikaiwalk.map.HeardActions
import app.wikaiwalk.map.HeardViewModel
import app.wikaiwalk.map.MapSection
import app.wikaiwalk.map.MapViewModel
import app.wikaiwalk.map.PhotoMap
import app.wikaiwalk.map.PhotoOnMap
import app.wikaiwalk.map.PlaceActions
import app.wikaiwalk.map.PlaceSection
import app.wikaiwalk.map.SelectHeardActions
import app.wikaiwalk.map.SelectHeardScreen
import app.wikaiwalk.map.TappedSection
import app.wikaiwalk.map.YourPlacesScreen
import app.wikaiwalk.photo.AndroidPhotoFiles
import app.wikaiwalk.photo.AroundPhoto
import app.wikaiwalk.photo.Gallery
import app.wikaiwalk.photo.GalleryActions
import app.wikaiwalk.photo.GalleryGroup
import app.wikaiwalk.photo.Look
import app.wikaiwalk.photo.ObjectActions
import app.wikaiwalk.photo.ObjectScreen
import app.wikaiwalk.photo.ObjectText
import app.wikaiwalk.photo.ObjectViewModel
import app.wikaiwalk.photo.PhotoActions
import app.wikaiwalk.photo.PhotoPart
import app.wikaiwalk.photo.PhotoScreen
import app.wikaiwalk.photo.PhotoSheet
import app.wikaiwalk.photo.PhotoSheets
import app.wikaiwalk.photo.PhotoSpot
import app.wikaiwalk.photo.PhotoViewModel
import app.wikaiwalk.photo.PickPhoto
import app.wikaiwalk.photo.SelectActions
import app.wikaiwalk.photo.SelectPhotosScreen
import app.wikaiwalk.photo.ShownPhoto
import app.wikaiwalk.photo.WhichPlaceActions
import app.wikaiwalk.photo.WeatherSetting
import app.wikaiwalk.photo.WhichPlaceScreen
import app.wikaiwalk.photo.asGroups
import app.wikaiwalk.search.SearchSetting
import app.wikaiwalk.settings.GuidedStartActions
import app.wikaiwalk.settings.GuidedStartScreen
import app.wikaiwalk.settings.InstructionsScreen
import app.wikaiwalk.settings.Page
import app.wikaiwalk.settings.ProfileParts
import app.wikaiwalk.settings.ProfileScreen
import app.wikaiwalk.settings.ProfilesScreen
import app.wikaiwalk.settings.PromptScreen
import app.wikaiwalk.settings.SettingsParts
import app.wikaiwalk.settings.SettingsRow
import app.wikaiwalk.settings.SettingsScreen
import app.wikaiwalk.settings.SettingsViewModel
import app.wikaiwalk.settings.SourcesSetting
import app.wikaiwalk.settings.Toast
import app.wikaiwalk.settings.UsualAddressButton
import app.wikaiwalk.share.BackupActions
import app.wikaiwalk.share.BackupJob
import app.wikaiwalk.share.BackupMessage
import app.wikaiwalk.share.BackupPhotos
import app.wikaiwalk.share.BackupScreen
import app.wikaiwalk.share.BackupStep
import app.wikaiwalk.share.ShareSheet
import app.wikaiwalk.share.ShareSheets
import app.wikaiwalk.share.SharedFiles
import app.wikaiwalk.share.SharingViewModel
import app.wikaiwalk.sights.SightsSetting
import app.wikaiwalk.storage.StoreMessage
import app.wikaiwalk.ui.Brand
import app.wikaiwalk.ui.Message
import app.wikaiwalk.ui.MessageAction
import app.wikaiwalk.ui.OpeningScreen
import app.wikaiwalk.ui.Pill
import app.wikaiwalk.ui.SmallText
import app.wikaiwalk.ui.ToastLine
import app.wikaiwalk.ui.WikAiWalkTheme
import app.wikaiwalk.usage.UsageDetails
import app.wikaiwalk.usage.UsageSummary
import app.wikaiwalk.usage.alertText
import app.wikaiwalk.voice.GenderSetting
import app.wikaiwalk.voice.GoogleVoiceProblem
import app.wikaiwalk.voice.PitchSetting
import app.wikaiwalk.voice.QuestionField
import app.wikaiwalk.voice.QuestionSection
import app.wikaiwalk.voice.StoryActions
import app.wikaiwalk.voice.StoryBar
import app.wikaiwalk.voice.StoryNotices
import app.wikaiwalk.voice.StorySection
import app.wikaiwalk.voice.StoryService
import app.wikaiwalk.voice.StoryWords
import app.wikaiwalk.voice.VoiceSetting
import app.wikaiwalk.voice.VoicesViewModel
import app.wikaiwalk.voice.shortVoiceName
import app.wikaiwalk.walk.VibrationSetting
import app.wikaiwalk.walk.WalkService
import app.wikaiwalk.wiki.LocalWay
import app.wikaiwalk.wiki.NearbySection
import app.wikaiwalk.wiki.PlaceItem
import app.wikaiwalk.wiki.whereabouts
import kotlin.coroutines.resume
import kotlin.math.roundToInt
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private val app get() = application as WikAiWalkApplication
    private val model: MainViewModel by viewModels { MainViewModel.Factory }
    private fun keysOf(service: AiService) =
        ViewModelProvider(this, KeysViewModel.factory(service))[service.name, KeysViewModel::class.java]
    private val map: MapViewModel by viewModels { MapViewModel.Factory }
    private val heard: HeardViewModel by viewModels { HeardViewModel.Factory }
    private val voices: VoicesViewModel by viewModels { VoicesViewModel.Factory }
    private val options: SettingsViewModel by viewModels { SettingsViewModel.Factory }

    private val reports: ReportViewModel by viewModels { ReportViewModel.Factory }
    private val sharing: SharingViewModel by viewModels { SharingViewModel.Factory }
    private val fileQuestion = registerForActivityResult(OpenDocument()) { if (it != null) sharing.openFile(it) }
    private val folderQuestion = registerForActivityResult(OpenDocumentTree()) { sharing.onFolder(it) }

    private val photos: PhotoViewModel by viewModels { PhotoViewModel.Factory }
    private val objects: ObjectViewModel by viewModels { ObjectViewModel.Factory }
    private val cameraQuestion = registerForActivityResult(StartActivityForResult()) {
        isCameraOpen = false
        photos.onCamera(it.resultCode == RESULT_OK, foundPosition())
    }

    /** Two quick taps on the button must not open two cameras, which would write into the same file. */
    private var isCameraOpen = false
    private val photoQuestion = registerForActivityResult(PickPhoto()) { photos.onChosen(listOfNotNull(it)) }
    private val photosQuestion = registerForActivityResult(PickMultipleVisualMedia(MOST_PHOTOS)) { photos.onChosen(it) }

    private val locationQuestion = registerForActivityResult(RequestMultiplePermissions()) {
        model.onPermissionAnswered()
        checkLocationPermission()
    }

    /** Without it, there are no warnings while the screen is off. The app shows them later. */
    private val warningQuestion = registerForActivityResult(RequestPermission()) {}
    private var hasAskedForWarnings = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Always light, so the icons of the phone are always dark.
        enableEdgeToEdge(SystemBarStyle.light(TRANSPARENT, TRANSPARENT), SystemBarStyle.light(TRANSPARENT, TRANSPARENT))
        startWalks()
        BackupJob.schedule(this, app.backups.plan.value.isDaily)
        if (savedInstanceState == null) app.photoWork.startIfLeft()
        if (savedInstanceState == null) openFileOf(intent)
        // Only for a real start, not when the phone was turned.
        var isOpening by mutableStateOf(savedInstanceState == null && app.showsOpening)
        val version = AppVersion(name = BuildConfig.VERSION_NAME, code = BuildConfig.VERSION_CODE)
        setContent {
            WikAiWalkTheme {
                val user by options.user.collectAsStateWithLifecycle()
                val guided by app.guidedStart.state.collectAsStateWithLifecycle()
                BackHandler(enabled = options.page != Page.Start, onBack = options::back)
                // The compass changes all the time, and only a new step builds the screen again.
                val way by remember { derivedStateOf { map.way?.let { (it / WAY_STEP).roundToInt() * WAY_STEP } } }
                CompositionLocalProvider(LocalWay provides way, LocalUriHandler provides links) {
                    val isReady by app.consent.isGiven.collectAsStateWithLifecycle()
                    // A file that the user has opened waits until then.
                    if (isReady) Sharing(user)
                    // It lies over the page from which it was opened, and that one is as before when the user comes back.
                    val pages = rememberSaveableStateHolder()
                    // On the main map, a photo of the gallery still waits there.
                    LaunchedEffect(options.page, photos.isOnMap) {
                        if (options.page != Page.Places && !photos.isOnMap) {
                            pages.removeState(Page.Places)
                            photos.stopSelecting()
                            heard.stopSelecting()
                            heard.forgetUndo()
                        }
                    }
                    val hasPhoto = photos.page != null && !photos.isOnMap && (options.page == Page.Start || options.page == Page.Places)
                    if (!isReady) ConsentScreen(legalFacts(version), app.consent::give) else if (guided.step != null) GuidedStart(user) else if (hasPhoto) PhotoPages() else when (options.page) {
                        Page.Start -> Start(isOpening)
                        Page.Profiles -> ProfilesScreen(user, options.phoneLanguage(), options::choose, options::edit, options::create, { sharing.open(ShareSheet.Menu(it)) }, ::chooseFile, { sharing.open(ShareSheet.Share(user.profiles)) }, options::close)
                        Page.Places -> if (photos.chosen != null) SelectPhotos() else if (heard.chosen != null) SelectHeard() else pages.SaveableStateProvider(Page.Places) { YourPlaces() }
                        Page.Profile -> ProfileScreen(
                            draft = options.draft,
                            global = user.global,
                            phoneLanguage = options.phoneLanguage(),
                            isCurrent = options.draft.id == user.chosen.id,
                            onChange = { options.draft = it },
                            onSave = options::save,
                            onDelete = {
                                keysOf(user.global.aiService).onProfileDeleted(options.draft.id)
                                options.delete()
                            },
                            onClose = options::close,
                            parts = ProfileParts(
                                voiceName = { profileVoiceName(options.draft, user.global, it) },
                                voice = { ProfileVoice(options.draft, user.global, it) },
                                keyStatus = { keyStatus(keysOf(user.global.aiService), options.draft.id) },
                                key = { KeySetting(keysOf(user.global.aiService), options.draft.id) },
                            ),
                        )
                        Page.Instructions -> InstructionsScreen(
                            text = options.instructions,
                            profile = user.chosen.name,
                            preview = options::preview,
                            onChange = { options.instructions = it },
                            onSave = options::saveInstructions,
                            onClose = options::close,
                        )
                        Page.Backup -> Backup()
                        Page.Legal -> LegalScreens(legalFacts(version), options::close)
                        Page.Prompt -> PromptScreen(options.prompt(), user.chosen.name, options::close)
                        else -> GlobalSettings(version, user)
                    }
                    if (isReady && guided.step == null) PhotoSheets(photos, ::takePhoto, ::choosePhoto)
                    OutgoingPhotos()
                    News()
                }
                if (isOpening) OpeningScreen { isOpening = false }
            }
        }
    }

    @Composable
    private fun GuidedStart(user: UserSettings) {
        val rates by app.exchange.rates.collectAsStateWithLifecycle()
        val coming by app.photoReturn.state.collectAsStateWithLifecycle()
        val photoWork by app.photoWork.state.collectAsStateWithLifecycle()
        GuidedStartScreen(
            app.guidedStart,
            user,
            options.phoneLanguage(),
            Money(rates, user.global.currency),
            coming,
            photoWork,
            GuidedStartActions(::keysOf, ::chooseFile, options::chooseGuide, options::changeGlobal, options::showMap) { sharing.chooseFolder(BackupStep.Photos) },
        )
    }

    /** Every topic opens in place, so this is one page. */
    @Composable
    private fun GlobalSettings(version: AppVersion, user: UserSettings) {
        val global = user.global
        val state by model.state.collectAsStateWithLifecycle()
        val rates by app.exchange.rates.collectAsStateWithLifecycle()
        val googleKeys = keysOf(AiService.GoogleVoice)
        val google by googleKeys.state.collectAsStateWithLifecycle()
        val aiKeys = keysOf(global.aiService)
        // With a key there are more voices to choose from.
        LaunchedEffect(google.statuses, global.switchedOff) { voices.onPhoneChanged() }
        SettingsScreen(
            version = version,
            global = global,
            phoneLanguage = options.phoneLanguage(),
            openTopic = options.page,
            openRow = options.row,
            onTopic = options::toggle,
            onRow = options::toggle,
            onChange = options::changeGlobal,
            onInstructions = options::editInstructions,
            onPrompt = options::openPrompt,
            onReset = options::resetGlobal,
            onBackup = { options.open(Page.Backup) },
            onGuidedStart = app.guidedStart::startAgain,
            onLegal = { options.open(Page.Legal) },
            onClose = options::close,
            parts = SettingsParts(
                usageBars = { UsageSummary(app.usage, global, rates, hasKey = { hasKey(it) }) },
                usage = {
                    UsageDetails(
                        usage = app.usage,
                        global = global,
                        exchange = app.exchange,
                        accounts = app.liveAccounts,
                        hasKey = { hasKey(it) },
                        priceOf = { if (it in AiService.FOR_STORIES) app.modelOf(it).price else null },
                        onChange = options::changeGlobal,
                    )
                },
                service = { AiServiceSetting(global, options::changeGlobal) },
                model = { ModelSetting(global, app.money, options::changeGlobal) },
                keyStatus = { keyStatus(keysOf(it), profile = null) },
                key = { KeySetting(aiKeys, profile = null) },
                voiceName = { shortVoiceName(voices, it, global.voices[it], global.voiceGender) },
                voice = { GlobalVoice(global, user.languages(options.phoneLanguage())) },
                pitch = { GlobalPitch(global, user.languages(options.phoneLanguage()).first()) },
                google = { KeySetting(googleKeys, profile = null) },
                position = when (val location = state.location) {
                    is LocationStatus.Found -> location.position
                    is LocationStatus.Lost -> location.last
                    else -> null
                }?.let { coordinates(it) },
                positionDetails = { PositionDetails(state.location) },
                vibration = { VibrationSetting(global, app.vibrator, { open(Intent(Settings.ACTION_SOUND_SETTINGS)) }, options::changeGlobal) },
                sights = { SightsSetting(keysOf(AiService.Geoapify), global, options::changeGlobal) },
                aiSearch = { SearchSetting(keysOf(global.searchService), global, options::changeGlobal) },
                weather = { WeatherSetting(keysOf(AiService.OpenWeather), app.photoWeather, global, options::changeGlobal) },
                sources = { SourcesSetting(options.addresses, options::typeAddress, options::saveAddress, options::resetAddress) },
            ),
        )
    }

    @Composable
    private fun YourPlaces() {
        val places by map.saved.collectAsStateWithLifecycle()
        YourPlacesScreen(
            places,
            map::placeOf,
            hasPosition = map.position != null,
            map::thumbnail,
            onOpen = {
                options.close()
                map.show(it)
            },
            onStar = map::star,
            onClose = options::close,
            HeardActions(heard::remove, heard::select, heard::undo, heard::forgetUndo),
            removed = heard.removed,
            onAddPhoto = { photos.openSheet(PhotoSheet.Add(null)) },
            gallery = photos.all.collectAsStateWithLifecycle().value.takeIf { it.isNotEmpty() }?.let { all -> { Photos(all) } },
        )
    }

    /** Lies over [YourPlaces], like [SelectPhotos]. */
    @Composable
    private fun SelectHeard() {
        BackHandler(onBack = heard::stopSelecting)
        val places = map.saved.collectAsStateWithLifecycle().value.heard()
        SelectHeardScreen(
            places, heard.chosen.orEmpty(), map::placeOf, map::thumbnail,
            SelectHeardActions(heard::tick, { heard.tickAll(places) }, heard::remove, heard::stopSelecting),
        )
    }

    @Composable
    private fun Photos(all: List<Photo>) {
        val user by options.user.collectAsStateWithLifecycle()
        val actions = GalleryActions(photos::sort, photos::open, photos::select) { photos.openSheet(PhotoSheet.Add(it)) }
        val close = closeTogether(all)
        val groups = groupsOf(all, close)
        Gallery(
            groups, photos.isCloseTogether, photos::thumbnail, actions,
            map = close?.takeIf { groups != null && it.first().spot != null }?.let { spots ->
                { onGroup ->
                    GroupMap(
                        map, spots, groups.orEmpty().map { it.title }, user.effective(options.phoneLanguage()).mapLanguage, ::openLink, onGroup,
                        Modifier.fillMaxWidth().height(200.dp),
                    )
                }
            },
        )
    }

    /**
     * Null while the photos are sorted by place, or as long as it is being found out. The position of now counts, so that
     * the groups don't change places while the user walks and looks at them.
     */
    @Composable
    private fun closeTogether(all: List<Photo>): List<PhotoGroup>? = if (!photos.isCloseTogether) null else {
        produceState<List<PhotoGroup>?>(null, all) {
            val known = (map.places + model.state.value.places).map { it.article } + map.saved.value.map { it.article }
            value = photos.groups(all, map.position, known)
        }.value
    }

    @Composable
    private fun groupsOf(all: List<Photo>, close: List<PhotoGroup>?): List<GalleryGroup>? =
        if (photos.isCloseTogether) close?.asGroups() else remember(all) { all.albums() }.asGroups()

    /** Lies over [YourPlaces], which is as before when the user comes back. */
    @Composable
    private fun SelectPhotos() {
        BackHandler(onBack = photos::stopSelecting)
        val all by photos.all.collectAsStateWithLifecycle()
        SelectPhotosScreen(
            groupsOf(all, closeTogether(all)).orEmpty(), photos.chosen.orEmpty(), photos.isPreparing, photos::thumbnail,
            SelectActions(photos::tick, photos::tickAll, photos::share, photos::stopSelecting),
        )
    }

    /** One photo, or the question where it was taken. */
    @Composable
    private fun PhotoPages() {
        val page = photos.page ?: return
        val all by photos.all.collectAsStateWithLifecycle()
        val photo = all.firstOrNull { it.id == page.id }
        if (photo == null) {
            LaunchedEffect(page) { photos.closeIfGone() }
            return
        }
        if (page.part == PhotoPart.Object) return ObjectPage(photo)
        if (page.part == PhotoPart.Photo) {
            BackHandler(onBack = photos::close)
            LightIcons()
            PhotoScreen(
                remember(all, photo) { photos.besides(photo) },
                photo,
                photos::picture,
                photos.isPreparing,
                options.user.collectAsStateWithLifecycle().value.global.degrees,
                PhotoActions(
                    onShare = { photos.share(listOf(it)) },
                    onShown = photos::onShown,
                    onOpenPlace = ::openPlaceOfPhoto,
                    onOpenObject = photos::openObject,
                    onFindPlace = photos::askForPlace,
                    onRemove = { photos.openSheet(PhotoSheet.Remove(it)) },
                    onShowOnMap = ::showOnMap,
                    onClose = photos::close,
                ),
            )
            return
        }
        fun back() = photos.leaveQuestion(photo)
        BackHandler(onBack = ::back)
        val state by model.state.collectAsStateWithLifecycle()
        val user by options.user.collectAsStateWithLifecycle()
        val storyActions = storyActions(user.chosen)
        val spot = remember(photo) { photos.spotOf(photo) }
        val around by remember(spot) { spot?.let(photos::around) ?: flowOf(AroundPhoto(isSearching = false)) }.collectAsStateWithLifecycle(AroundPhoto())
        // Around the photo, or else around the user and where the user has looked on the map.
        val near = remember(state.places, map.places) { (state.places + map.places).distinctBy { it.article.key } }
        val places = if (spot != null) around.places else near
        val shown by produceState(ShownPhoto(), photo.address) { value = photos.picture(photo) }
        // The place whose card is open on the map, because the photo is probably of it.
        val open = map.card?.takeIf { options.page == Page.Start && photo.isOpen }?.let(map::placeOf)
        fun choose(place: Place) {
            val isTappedPoint = map.card?.takeIf { it.place.article.key == place.article.key }?.isTappedPoint
                ?: (place.article.facts != null && places.none { it.article.key == place.article.key })
            val chosen = YourPlace(place.article, place.sight, isTappedPoint)
            photos.give(photo, chosen)
            if (photo.isOpen) openPlaceOfPhoto(chosen)
        }
        WhichPlaceScreen(
            shown, photos.look, open, places,
            when {
                spot != null -> PhotoSpot.Known(around) {
                    PhotoMap(map, spot, around.places, user.effective(options.phoneLanguage()).mapLanguage, ::openLink, { showOnMap(photo) }, it)
                }
                photo.isOwn -> PhotoSpot.NotNeeded
                else -> PhotoSpot.Unknown
            },
            photos.service, hasKey(photos.service), photo.weather, user.global.degrees, map::thumbnail,
            WhichPlaceActions(
                onAsk = { photos.askAi(photo, places, foundPosition()) },
                onChooseYourself = photos::chooseYourself,
                onChoose = ::choose,
                onObject = { photos.give(photo, it) },
                onSomethingElse = photos::somethingElse,
                onKeepObject = { photos.keepWithoutName(photo, it) },
                onBack = ::back,
                onKeep = photos::keep.takeIf { photo.isOpen },
                onTakeAnother = { photos.takeAnother(photo) },
                onOpenMaps = { openLink(MapsLink.search(it.words)) },
                onWebSearch = { openLink(webSearch(it.words, user.effective(options.phoneLanguage())).url) },
                onOpenKey = storyActions.onOpenKey,
                onOpenUsage = storyActions.onOpenUsage,
                onOpenSettings = { options.open(if ((photos.look as? Look.Failed)?.why?.problem == AiProblem.OnlyWifi) SettingsRow.Network else SettingsRow.Service) },
                onShowOnMap = wayToMap(photo),
            ),
        )
    }

    /** Null when nobody knows where it was taken. */
    private fun wayToMap(photo: Photo): (() -> Unit)? = if (photo.whereabouts == null) null else { { showOnMap(photo) } }

    /** Its page waits, with all that the AI has said. */
    private fun showOnMap(photo: Photo) {
        val spot = photo.whereabouts ?: return
        val isFromGallery = options.page == Page.Places
        if (isFromGallery) options.close()
        photos.goToMap(isFromGallery)
        map.showPhoto(spot, photo.place.takeIf { photo.thing == null })
    }

    private fun backToPhoto() {
        map.leavePhoto()
        if (photos.leaveMap()) options.open(Page.Places)
    }

    /** The card of an object on a photo. It has its own page, because it has no point on the map. */
    @Composable
    private fun ObjectPage(photo: Photo) {
        val thing = photo.thing
        val article = thing?.article
        if (thing == null || article == null) {
            LaunchedEffect(photo) { photos.open(photo) }
            return
        }
        val user by options.user.collectAsStateWithLifecycle()
        val playing by model.story.collectAsStateWithLifecycle()
        val ai by model.ai.collectAsStateWithLifecycle()
        val talk by app.questions.state.collectAsStateWithLifecycle()
        val shown by produceState(ShownPhoto(), photo.address) { value = photos.picture(photo) }
        val language = user.effective(options.phoneLanguage()).language
        val scroll = rememberScrollState()
        if (thing.isFromWikipedia) LaunchedEffect(article.key, language) { objects.show(article) }
        val story = (playing as? StoryState.About)?.takeIf { it.article.key == article.key }
        var isAsking by rememberSaveable(photo.id) { mutableStateOf(answered() == article.key) }
        fun closeQuestion() {
            isAsking = false
            app.questions.cancel()
        }
        LaunchedEffect(isAsking) { scroll.scrollTo(0) }
        fun back() {
            if (isAsking) return closeQuestion()
            // Its message belongs to this page.
            if (story is StoryState.Failed) model.teller.stop()
            photos.leaveObject(photo)
        }
        BackHandler(onBack = ::back)
        ReportSheet(reports) { options.toast = Toast(R.string.toast_reported) }
        ObjectScreen(
            shown, thing, objects.text?.takeIf { it.article.key == article.key } ?: ObjectText(article).takeIf { thing.isFromWikipedia }, language,
            ObjectActions(
                onBack = ::back,
                onWebSearch = { openLink(webSearch(listOf(thing.name, thing.line).joinToString(" ").trim(), user.effective(options.phoneLanguage())).url) },
                onRead = { read(article) },
                onOriginal = objects::showOriginal,
                onTranslate = { objects.translate(mayUseMobileData = true) },
                onOpenGoogleTranslate = { openLink("https://translate.google.com") },
                onReport = if (!reports.isPossible) null else {
                    { reports.open(isAnswer = false, listOf(thing.line, thing.about).joinToString("\n"), thing.name, thing.writer) }
                },
                onShowOnMap = wayToMap(photo),
            ),
            buttons = {
                StoryButton(story, onTap = { isAsking = false }) {
                    ActionButton(stringResource(R.string.listen), it { tellObject(article) }, R.drawable.ic_listen, Brand.Yellow)
                }
                AskButton(isAsking) {
                    if (isAsking) closeQuestion() else {
                        isAsking = true
                        app.questions.open(article)
                    }
                }
            },
            notices = {
                (playing as? StoryState.About)?.let {
                    if (story == null) StoryBar(it, storyActions(user.chosen), ::openStory)
                    StoryProblems(it, user.chosen)
                }
            },
            story = if (story == null || story is StoryState.Failed) null else {
                { Told(story, ai, user.chosen, hours = null, facts = null, storyReport(article, ai)) }
            },
            talk = if (!isAsking) null else {
                {
                    QuestionSection(article.title, talk, ::ask, app.questions::cancel, { options.open(SettingsRow.AiSearch) }, questionReport(article), R.string.object_question_example)
                }
            },
            footer = if (!isAsking) null else {
                { QuestionField(article.key, language, app.questions::listen, ::ask) }
            },
            scroll,
        )
    }

    private fun tellObject(article: Article) = speak { model.teller.tell(article, if (article.facts == null) null else { { app.stories.aboutObject(article) } }) }

    /** The place or the object that the story is about. */
    private fun openStory(article: Article) {
        if (!article.isObject) {
            photos.close()
            if (options.page == Page.Places) options.close()
            map.show(article)
        } else if (!photos.openObject(article)) {
            options.toast = Toast(R.string.photo_gone)
        }
    }

    /** The key of what an answer is about that is coming or spoken right now. */
    private fun answered(): String? = app.questions.state.value.takeIf { it.phase != AnswerPhase.None }?.article?.key

    private fun foundPosition() = (model.state.value.location as? LocationStatus.Found)?.position

    private fun openPlaceOfPhoto(place: YourPlace) {
        photos.close()
        if (options.page == Page.Places) options.close()
        options.isPanelFolded = false
        map.show(place)
    }

    /** The icons of the phone are dark on all other pages. */
    @Composable
    private fun LightIcons() = DisposableEffect(Unit) {
        val bars = WindowCompat.getInsetsController(window, window.decorView)
        bars.isAppearanceLightStatusBars = false
        bars.isAppearanceLightNavigationBars = false
        onDispose {
            bars.isAppearanceLightStatusBars = true
            bars.isAppearanceLightNavigationBars = true
        }
    }

    /** The camera app of the phone, so WikAiWalk needs no permission for it. Only that app may write to the new file. */
    private fun takePhoto(place: YourPlace?) {
        if (isCameraOpen) return
        val file = photos.forCamera(place) ?: return
        val camera = Intent(MediaStore.ACTION_IMAGE_CAPTURE).putExtra(MediaStore.EXTRA_OUTPUT, file)
            .addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION or Intent.FLAG_GRANT_READ_URI_PERMISSION)
        camera.clipData = ClipData.newRawUri(null, file)
        askForPhoto {
            cameraQuestion.launch(camera)
            isCameraOpen = true
        }
    }

    /** Android's own list of photos. The app only gets the ones that are chosen there. */
    private fun choosePhoto(place: YourPlace?) {
        photos.expect(place)
        val images = PickVisualMediaRequest(PickVisualMedia.ImageOnly)
        askForPhoto { if (place == null) photoQuestion.launch(images) else photosQuestion.launch(images) }
    }

    private fun askForPhoto(how: () -> Unit) = try {
        how()
    } catch (e: ActivityNotFoundException) {
        Log.w("MainActivity", "This phone has no app for photos", e)
        photos.onNoCamera()
    } catch (e: SecurityException) {
        Log.w("MainActivity", "The app for photos can't be opened", e)
        photos.onNoCamera()
    }

    /** The share menu of the phone, once the copies are ready. */
    @Composable
    private fun OutgoingPhotos() = LaunchedEffect(photos.outgoing) {
        photos.outgoing?.let {
            photos.onShared()
            open(AndroidPhotoFiles.shareIntent(it))
        }
    }

    /** A short line at the bottom, whatever page is open. */
    @Composable
    private fun News() {
        LaunchedEffect(photos.news) {
            photos.news?.let { options.toast = it }
            photos.news = null
        }
        LaunchedEffect(options.toast) {
            if (options.toast != null) {
                delay(TOAST_MILLIS)
                options.toast = null
            }
        }
        options.toast?.let { Box(Modifier.fillMaxSize()) { ToastLine(stringResource(it.text, it.name)) } }
    }

    @Composable
    private fun hasKey(service: AiService): Boolean {
        val keys by keysOf(service).state.collectAsStateWithLifecycle()
        return keys.statuses.isNotEmpty()
    }

    @Composable
    private fun Start(isOpening: Boolean) {
        val state by model.state.collectAsStateWithLifecycle()
        val user by options.user.collectAsStateWithLifecycle()
        val playing by model.story.collectAsStateWithLifecycle()
        LaunchedEffect(state) { map.onSurroundings(state) }
        LaunchedEffect(Unit) { map.onReturn() }
        val scroll = rememberScrollState()
        // The list may be scrolled far down, and the place begins at the top.
        LaunchedEffect(map.taps) { if (map.card != null || map.tapped != null) scroll.scrollTo(0) }
        /** The place that the user asks about. */
        // An answer that was still spoken while another page was open has its button to stop it again.
        var asked by rememberSaveable { mutableStateOf(answered()) }
        val card = map.card
        val article = card?.place?.article
        val story = (playing as? StoryState.About)?.takeIf { it.article.key == article?.key }
        val isAsking = article != null && asked == article.key
        fun closeQuestion() {
            asked = null
            app.questions.cancel()
        }
        // Another place was tapped in the meantime.
        LaunchedEffect(article?.key) { if (asked != null && asked != article?.key) closeQuestion() }
        fun close() = when {
            isAsking -> closeQuestion()
            card != null -> {
                map.closeCard()
                // Its message belongs to this place, and says what to tap there.
                if (story is StoryState.Failed) model.teller.stop() else Unit
            }
            else -> map.clearTapped()
        }
        val all by photos.all.collectAsStateWithLifecycle()
        val ownPhoto = photos.page?.takeIf { photos.isOnMap }?.let { page -> all.firstOrNull { it.id == page.id } }
        val photoOnMap = ownPhoto?.whereabouts?.let { PhotoOnMap(it, ::backToPhoto) }
        // The card of its own place came with the photo, so it isn't a step of its own.
        BackHandler(enabled = photoOnMap != null, onBack = ::backToPhoto)
        BackHandler(enabled = (card != null && (photoOnMap == null || ownPhoto.place?.article?.key != article?.key)) || map.tapped != null, onBack = ::close)
        Warnings(state, playing)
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
                        onOpenLicence = ::openLink,
                        modifier,
                        isCovered = isOpening,
                        photo = photoOnMap,
                    )
                }
            },
            onSettings = { options.open(Page.Settings) },
            onProfiles = { options.open(Page.Profiles) },
            onPlaces = { options.open(Page.Places) },
            actions = StartActions(
                buttons = {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        CameraButton(onClick = { takePhoto(null) }, onHold = { choosePhoto(null) })
                        if (card != null) Row(Modifier.padding(top = 6.dp), Arrangement.spacedBy(10.dp)) {
                            StoryButton(story, onTap = { if (isAsking) asked = null }) {
                                if (card.place.article.facts != null) {
                                    ActionButton(stringResource(R.string.guide), it { askGuide(map.placeOf(card)) }, icon = null, Brand.Yellow, isGuide = true)
                                } else {
                                    ActionButton(stringResource(R.string.listen), it { tell(card.place.article) }, R.drawable.ic_listen, Brand.Yellow)
                                }
                            }
                            AskButton(isAsking) {
                                if (isAsking) closeQuestion() else {
                                    asked = card.place.article.key
                                    // The text field needs room.
                                    options.isPanelFolded = false
                                    app.questions.open(card.place.article)
                                }
                            }
                        }
                    }
                },
                footer = if (article == null || !isAsking) null else {
                    {
                        QuestionField(article.key, user.effective(options.phoneLanguage()).language, app.questions::listen, ::ask)
                    }
                },
            ),
            isFolded = options.isPanelFolded,
            onFold = {
                options.isPanelFolded = it
                if (it && isAsking) closeQuestion()
            },
            scroll = scroll,
        ) { fold ->
            val hasList = state.location is LocationStatus.Found || state.places.isNotEmpty() || map.looked != null
            fun unfold() {
                options.isPanelFolded = false
            }
            when {
                card != null -> Card(card, story, isAsking, ::close, fold, ::unfold)
                map.tapped != null -> map.tapped?.let {
                    TappedSection(it, map::choose, ::openMaps, { options.open(SettingsRow.Sights) }, map::clearTapped, fold, ::unfold)
                }
                fold.isFolded -> FoldedList(state, playing, user.chosen)
                else -> PanelTitle(
                    stringResource(if (map.looked == null) R.string.nearby_title else R.string.nearby_title_look),
                    stringResource(R.string.nearby_order).takeIf { hasList },
                )
            }
            if (fold.isFolded) return@StartScreen
            Column(Modifier.padding(horizontal = 20.dp), Arrangement.spacedBy(12.dp)) {
                (playing as? StoryState.About)?.takeIf { story == null }?.let {
                    StoryBar(it, storyActions(user.chosen), ::openStory)
                    StoryProblems(it, user.chosen)
                }
                val store by app.safeStore.problem.collectAsStateWithLifecycle()
                store?.let { StoreMessage(it) }
                UsageAlertMessage(user.global)
                val plan by sharing.plan.collectAsStateWithLifecycle()
                plan.problem?.takeIf { plan.isDaily }?.let { BackupMessage(it, sharing::repair) }
                if (map.isMapMissing) {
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
                        locationQuestion.launch(arrayOf(ACCESS_FINE_LOCATION, ACCESS_COARSE_LOCATION))
                    },
                    onOpenAppSettings = {
                        open(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)))
                    },
                    onOpenLocationSettings = { open(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)) },
                )
            }
            if (card == null && map.tapped == null && hasList) {
                NearbySection(
                    map.looked?.nearby ?: state.nearby,
                    map.looked?.sightsState ?: state.sights,
                    if (map.looked == null) state.places else map.places,
                    isLooking = map.looked != null,
                    onSelect = map::selectFromList,
                    thumbnail = map::thumbnail,
                    onOpenSettings = { options.open(SettingsRow.Wikis) },
                )
            }
        }
    }

    /** One line of the folded panel, while no place is chosen: what is told, or what is nearest. */
    @Composable
    private fun FoldedList(state: MainUiState, playing: StoryState, chosen: Profile) = Box(Modifier.padding(horizontal = 20.dp)) {
        val nearby = map.looked?.nearby ?: state.nearby
        val nearest = (if (map.looked == null) state.places else map.places).firstOrNull()
        when {
            playing is StoryState.About && playing !is StoryState.Finished && playing !is StoryState.Failed ->
                StoryBar(playing, storyActions(chosen), ::openStory)
            nearest != null -> key(nearest.article.key) {
                PlaceItem(
                    nearest, map::selectFromList, map::thumbnail,
                    note = stringResource(R.string.nearby_nearest, whereabouts(nearest)), imageSize = DpSize(76.dp, 56.dp),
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
            if (location is LocationStatus.Lost || location == LocationStatus.SwitchedOff) "location" else null,
            // Something to read or to choose from.
            map.tapped?.takeIf { it !is TappedState.Asking }?.let { "tapped ${it.point}" },
        )
        LaunchedEffect(now) { options.onWarnings(now) }
    }

    /** Pause while the story is told, and otherwise the button that [begins] it. That one wraps what its tap does. */
    @Composable
    private fun StoryButton(story: StoryState.About?, onTap: () -> Unit, begins: @Composable (wrap: (() -> Unit) -> () -> Unit) -> Unit) {
        fun tap(what: () -> Unit) = {
            onTap()
            app.questions.stop()
            what()
        }
        when (story) {
            is StoryState.Speaking -> ActionButton(stringResource(R.string.story_pause), tap(model.teller::pause), R.drawable.ic_pause, Brand.Yellow)
            is StoryState.Paused -> ActionButton(stringResource(R.string.story_resume), tap(model.teller::resume), R.drawable.ic_listen, Brand.Yellow)
            is StoryState.Preparing -> ActionButton(stringResource(R.string.story_stop), tap(model.teller::stop), icon = null, Brand.Yellow)
            else -> begins(::tap)
        }
    }

    @Composable
    private fun AskButton(isAsking: Boolean, onClick: () -> Unit) = ActionButton(
        stringResource(R.string.question_open), onClick, R.drawable.ic_ask, if (isAsking) Brand.AskOpen else Color.White, Modifier.semantics { selected = isAsking },
    )

    /** The words of a story, with the sentence that is spoken now. */
    @Composable
    private fun Told(story: StoryState.About, ai: AiState, chosen: Profile, hours: HoursState?, facts: FactsState?, onReport: ((List<String>) -> Unit)?) {
        val speed by model.speed.collectAsStateWithLifecycle()
        val parts by model.teller.parts.collectAsStateWithLifecycle()
        val part by model.teller.part.collectAsStateWithLifecycle()
        StorySection(
            story, ai, chosen, speed, StoryWords(parts, part, model.teller::progress), storyActions(chosen), hours, facts,
            onReport = onReport?.let { { it(parts) } },
        )
    }

    @Composable
    private fun ColumnScope.Card(card: CardState, story: StoryState.About?, isAsking: Boolean, onBack: () -> Unit, fold: PanelFold, onUnfold: () -> Unit) {
        val user by options.user.collectAsStateWithLifecycle()
        val facts by map.facts.collectAsStateWithLifecycle()
        val saved by map.saved.collectAsStateWithLifecycle()
        val talk by app.questions.state.collectAsStateWithLifecycle()
        val ai by model.ai.collectAsStateWithLifecycle()
        val article = card.place.article
        PlaceSection(
            state = card,
            place = map.placeOf(card),
            isStarred = saved.any { it.isStarred && it.isAbout(article) },
            facts = facts[article.key],
            link = map.linkOf(card),
            actions = PlaceActions(
                onOpenArticle = ::read,
                onOpenLink = ::openLink,
                onOpenMaps = { openMaps(MapsLink.of(card.place, card.name)) },
                onListen = ::tell,
                onSwitchOnSearch = { options.open(SettingsRow.AiSearch) }.takeIf { !(user.chosen.searchesInternet ?: user.global.searchesInternet) },
                onOpenSettings = options::open,
                onBack = onBack,
                onStar = {
                    map.star(card, it)
                    options.toast = Toast(if (it) R.string.toast_star else R.string.toast_star_gone)
                },
                onOriginal = map::showOriginal,
                onTranslate = { map.translate(mayUseMobileData = true) },
            ),
            language = user.effective(options.phoneLanguage()).language,
            original = model.teller.originals.collectAsStateWithLifecycle().value,
            isToldInOriginal = story != null && story !is StoryState.Preparing && story !is StoryState.Failed && !ai.isRetold && ai.translatedFrom == null,
            talk = if (!isAsking) null else {
                { QuestionSection(article.title, talk, ::ask, app.questions::cancel, { options.open(SettingsRow.AiSearch) }, questionReport(article)) }
            },
            notices = { if (story != null) StoryProblems(story, user.chosen) },
            story = if (story == null || story is StoryState.Failed) null else {
                { Told(story, ai, user.chosen, card.hours, facts[article.key], storyReport(article, ai)) }
            },
            fold = fold,
            onUnfold = onUnfold,
            photos = {
                val own = YourPlace(article, card.place.sight, card.isTappedPoint)
                val all by photos.all.collectAsStateWithLifecycle()
                val here = remember(all, article.key) { all.filter { it.isOf(own) } }
                if (here.isNotEmpty()) Pill(pluralStringResource(R.plurals.photo_stack, here.size, here.size), { photos.open(here.first()) })
            },
        )
    }

    /** Null while there is no place for reports. */
    private fun storyReport(article: Article, ai: AiState): ((List<String>) -> Unit)? = if (!reports.isPossible) null else {
        { reports.open(isAnswer = false, it.joinToString(" "), article.title, ai.writer) }
    }

    private fun questionReport(article: Article): ((Exchange) -> Unit)? = if (!reports.isPossible) null else {
        { reports.open(isAnswer = true, it.answer, article.title, it.writer) }
    }

    /** What went wrong with the current story, also when the user already looks at another place. */
    @Composable
    private fun StoryProblems(story: StoryState.About, chosen: Profile) {
        val ai by model.ai.collectAsStateWithLifecycle()
        val googleFailure by app.googleVoice.failure.collectAsStateWithLifecycle()
        StoryNotices(story, ai, storyActions(chosen), storyReport(story.article, ai))
        googleFailure?.let { GoogleVoiceProblem(it) }
    }

    @Composable
    private fun storyActions(chosen: Profile): StoryActions {
        val service = options.user.collectAsStateWithLifecycle().value.global.aiService
        val savedKeys by keysOf(service).state.collectAsStateWithLifecycle()
        return StoryActions(
            onPause = model.teller::pause,
            onResume = model.teller::resume,
            onRepeat = model.teller::repeat,
            onStop = model.teller::stop,
            onSpeed = model::onSpeed,
            onTellAgain = {
                model.teller.tellAgain()
                StoryService.start(this)
            },
            onOpenKey = {
                // The key that was used is the profile's own one, if it has one.
                if (savedKeys.status(chosen.id) == KeyStatus.None) options.open(SettingsRow.Key) else options.edit(chosen)
            },
            onOpenSettings = {
                options.open(if (model.ai.value.problem == AiProblem.OnlyWifi) SettingsRow.Network else SettingsRow.Service)
            },
            onOpenUsage = { options.open(Page.Usage) },
            onInstallVoice = ::installVoice,
            onOpenGoogleTranslate = { openLink("https://translate.google.com") },
        )
    }

    private fun ask(question: String) {
        app.questions.ask(question)
        StoryService.start(this)
    }

    /** One after the other, so that they never fill the screen. */
    @Composable
    private fun UsageAlertMessage(global: GlobalSettings) {
        val alerts by app.usage.alerts.open.collectAsStateWithLifecycle()
        val alert = alerts.firstOrNull() ?: return
        val rates by app.exchange.rates.collectAsStateWithLifecycle()
        val text = LocalResources.current.alertText(alert, global.budget(alert.service), Money(rates, global.currency))
        Message(
            text.title,
            text.text,
            MessageAction(stringResource(R.string.alert_ok)) { app.usage.alerts.close(alert) },
            MessageAction(stringResource(R.string.usage_title)) { options.open(Page.Usage) },
        )
    }

    private fun read(article: Article) = openLink(article.url)

    @Composable
    private fun GlobalVoice(global: GlobalSettings, languages: List<String>) {
        val sound = VoiceSound(global.speakingSpeed, global.voicePitch)
        GenderSetting(voices, global.voiceGender, global = null, isProfile = false) { options.changeGlobal(global.withGender(it)) }
        for (language in languages) {
            VoiceSetting(
                model = voices,
                language = language,
                own = global.voices[language],
                global = null,
                isInherited = false,
                gender = global.voiceGender,
                sound = sound,
                onChange = { options.changeGlobalVoice(language, it) },
                onMore = ::installVoice,
            )
        }
    }

    @Composable
    private fun GlobalPitch(global: GlobalSettings, language: String) = PitchSetting(
        voices,
        language,
        voice = global.voices[language] ?: voices.usual(language, global.voiceGender),
        speed = global.speakingSpeed,
        own = global.voicePitch,
        onChange = { options.changeGlobal(global.copy(voicePitch = it)) },
    )

    @Composable
    private fun profileVoiceName(draft: Profile, global: GlobalSettings, language: String): String {
        val gender = draft.voiceGender ?: global.voiceGender
        val name = shortVoiceName(voices, language, draft.voiceFor(language) ?: global.voicesFor(draft.voiceGender)[language], gender)
        return if (draft.voiceFor(language) == null && draft.voiceGender == null) stringResource(R.string.setting_global, name) else name
    }

    /** What is heard and shown is the [draft], also before it is saved. */
    @Composable
    private fun ProfileVoice(draft: Profile, global: GlobalSettings, language: String) {
        val gender = draft.voiceGender ?: global.voiceGender
        val globalVoice = global.voicesFor(draft.voiceGender)[language]
        val speed = draft.speakingSpeed ?: global.speakingSpeed
        GenderSetting(voices, draft.voiceGender, global.voiceGender, isProfile = true) { options.draft = draft.withGender(it) }
        VoiceSetting(
            model = voices,
            language = language,
            own = draft.voiceFor(language),
            global = globalVoice,
            isInherited = draft.voiceGender == null || globalVoice != null,
            gender = gender,
            sound = VoiceSound(speed, draft.voicePitch ?: global.voicePitch),
            onChange = { options.draft = draft.copy(voice = it) },
            onMore = ::installVoice,
        )
        PitchSetting(
            voices,
            language,
            voice = draft.voiceFor(language) ?: globalVoice ?: voices.usual(language, gender),
            speed = speed,
            own = draft.voicePitch,
            global = global.voicePitch,
            onChange = { options.draft = draft.copy(voicePitch = it) },
        ) { options.draft = draft.copy(voicePitch = null) }
    }

    private fun installVoice() = open(Intent(TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA))

    private fun tell(article: Article) = speak { model.teller.tell(article) }

    private fun askGuide(place: Place) {
        val neighbours = map.neighboursOf(place)
        speak { model.teller.tell(place.article) { app.placeGuide.about(place, neighbours) } }
    }

    private fun speak(start: () -> Unit) {
        askForWarnings()
        start()
        StoryService.start(this)
    }

    /** Android shows this question at most twice. Nothing waits for the answer. */
    private fun askForWarnings() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && checkSelfPermission(POST_NOTIFICATIONS) != PERMISSION_GRANTED && !hasAskedForWarnings) {
            hasAskedForWarnings = true
            warningQuestion.launch(POST_NOTIFICATIONS)
        }
    }

    /** Every time the user opens the app, a walk begins. The service ends by itself. */
    private fun startWalks() = lifecycleScope.launch {
        repeatOnLifecycle(Lifecycle.State.STARTED) {
            // Before the user has agreed, nobody gets the position. After an update, Android already allows it.
            app.consent.isGiven.first { it }
            combine(model.state, options.user) { state, user ->
                state.permission == LocationPermission.Precise && user.global.vibration != Vibration.Off
            }.distinctUntilChanged().collect { if (it) WalkService.start(this@MainActivity) }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        openFileOf(intent)
    }

    /** The user has tapped a file in another app. From the list of recent apps, it is an old tap. */
    private fun openFileOf(intent: Intent) {
        if (intent.action != Intent.ACTION_VIEW || intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0) return
        intent.data?.let(sharing::openFile)
    }

    /** Any type, because Android doesn't know the ending. */
    private fun chooseFile() = askForFile { fileQuestion.launch(arrayOf("*/*")) }

    private fun askForFile(how: () -> Unit) = try {
        how()
    } catch (e: ActivityNotFoundException) {
        Log.w("MainActivity", "This phone has no file list", e)
        sharing.onNoFileList()
    } catch (e: SecurityException) {
        Log.w("MainActivity", "The file list can't be opened", e)
        sharing.onNoFileList()
    }

    @Composable
    private fun Sharing(user: UserSettings) {
        ShareSheets(
            sharing,
            onDelete = {
                keysOf(user.global.aiService).onProfileDeleted(it.id)
                options.delete(it)
            },
            onProfilesAdded = {
                // The first step lists them, and the keys are still to come.
                if (app.guidedStart.state.value.step != null) Unit else if (it == 1) options.onImported(Toast(R.string.toast_guide, options.user.value.chosen.name)) else options.onProfilesImported()
            },
            onBackupImported = {
                if (app.guidedStart.state.value.step != null) app.guidedStart.finish() else options.onImported(Toast(R.string.toast_imported))
            },
        )
        LaunchedEffect(sharing.outgoing) {
            sharing.outgoing?.let {
                sharing.onOutgoing()
                open(SharedFiles.intentFor(it))
            }
        }
        LaunchedEffect(sharing.wantsFolder) {
            if (sharing.wantsFolder) {
                sharing.onFolderAsked()
                askForFile { folderQuestion.launch(sharing.folderHint?.takeIf { DocumentsContract.isDocumentUri(this@MainActivity, it) } ?: DOCUMENTS) }
            }
        }
    }

    @Composable
    private fun Backup() {
        val plan by sharing.plan.collectAsStateWithLifecycle()
        val all by photos.all.collectAsStateWithLifecycle()
        val progress by app.photoBackup.progress.collectAsStateWithLifecycle()
        val coming by app.photoReturn.state.collectAsStateWithLifecycle()
        val work by app.photoWork.state.collectAsStateWithLifecycle()
        LaunchedEffect(all.size, plan.includesPhotos) { if (plan.includesPhotos) sharing.measurePhotos() }
        BackupScreen(
            plan,
            BackupPhotos(all.size, sharing.photoSizes, progress, coming, work),
            sharing.isBusy,
            BackupActions(
                onNow = { sharing.backUp(BackupStep.Now) },
                onDaily = {
                    if (it) {
                        askForWarnings()
                        sharing.backUp(BackupStep.Daily)
                    } else {
                        sharing.switchDaily(false)
                    }
                },
                onFolder = { sharing.chooseFolder() },
                onKeep = sharing::keep,
                onPassword = sharing::changePassword,
                onImport = ::chooseFile,
                onRepair = sharing::repair,
                onPhotos = sharing::includePhotos,
                onSmaller = sharing::chooseSize,
                onPhotoFolder = { sharing.chooseFolder(BackupStep.Photos) },
                onForgetPhotos = sharing::forgetPhotos,
            ),
            options::close,
        )
    }

    override fun onStart() {
        super.onStart()
        app.notice.isAppVisible = true
        // The user may have made room meanwhile.
        app.saveSoon()
    }

    override fun onStop() {
        app.notice.isAppVisible = false
        // From now on, Android may end the app at any time.
        app.safeStore.flush()
        super.onStop()
    }

    override fun onResume() {
        super.onResume()
        // The user may come back from the phone's settings.
        options.onPhoneChanged()
        voices.onPhoneChanged()
        checkLocationPermission()
    }

    private fun checkLocationPermission() = model.onPermissionChecked(
        preciseGranted = checkSelfPermission(ACCESS_FINE_LOCATION) == PERMISSION_GRANTED,
        approximateGranted = checkSelfPermission(ACCESS_COARSE_LOCATION) == PERMISSION_GRANTED,
        mayExplain = shouldShowRequestPermissionRationale(ACCESS_FINE_LOCATION),
    )

    private fun openLink(url: String) = open(Intent(Intent.ACTION_VIEW, url.toUri()))

    /** For links inside a text, which would else say nothing when they can't be opened. */
    private val links = object : UriHandler {
        override fun openUri(uri: String) = openLink(uri)
    }

    private fun legalFacts(version: AppVersion) = LegalFacts(version.label, app.provider, app.reportForm?.receiver, ::openLink) {
        open(Intent(Intent.ACTION_SENDTO, "mailto:$it".toUri()))
    }

    private fun openMaps(link: MapsLink) = try {
        startActivity(Intent(Intent.ACTION_VIEW, link.app.toUri()).setPackage("com.google.android.apps.maps"))
    } catch (_: ActivityNotFoundException) {
        openLink(link.web)
    } catch (_: SecurityException) {
        openLink(link.web)
    }

    private fun open(page: Intent) {
        try {
            startActivity(page)
        } catch (e: ActivityNotFoundException) {
            Log.w("MainActivity", "This phone has no app for this", e)
            options.toast = Toast(R.string.toast_no_app)
        } catch (e: SecurityException) {
            Log.w("MainActivity", "That app can't be opened from here", e)
            options.toast = Toast(R.string.toast_no_app)
        }
    }

    private companion object {
        const val TOAST_MILLIS = 2_500L

        /** At once, from the gallery of the phone. */
        const val MOST_PHOTOS = 20

        /** Where the file list opens. Android refuses the folder above it and the downloads. */
        val DOCUMENTS: Uri = DocumentsContract.buildDocumentUri("com.android.externalstorage.documents", "primary:Documents")

        /** The list doesn't change with every degree. */
        const val WAY_STEP = 10.0
    }
}
