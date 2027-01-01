package app.wikaiwalk

import android.Manifest.permission.ACCESS_COARSE_LOCATION
import android.Manifest.permission.ACCESS_FINE_LOCATION
import android.Manifest.permission.ACTIVITY_RECOGNITION
import android.Manifest.permission.POST_NOTIFICATIONS
import android.Manifest.permission.RECORD_AUDIO
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager.PERMISSION_GRANTED
import android.graphics.Color.TRANSPARENT
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.provider.Settings
import android.view.MotionEvent
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts.OpenDocument
import androidx.activity.result.contract.ActivityResultContracts.OpenDocumentTree
import androidx.activity.result.contract.ActivityResultContracts.PickMultipleVisualMedia
import androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions
import androidx.activity.result.contract.ActivityResultContracts.RequestPermission
import androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult
import androidx.activity.result.contract.ActivityResultContracts.StartIntentSenderForResult
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import app.wikaiwalk.ai.KeySetting
import app.wikaiwalk.ai.KeysViewModel
import app.wikaiwalk.ai.keyStatus
import app.wikaiwalk.area.AreaPages
import app.wikaiwalk.area.AreaViewModel
import app.wikaiwalk.core.AppVersion
import app.wikaiwalk.core.ai.AiService
import app.wikaiwalk.core.location.LocationPermission
import app.wikaiwalk.core.location.LocationStatus
import app.wikaiwalk.core.photo.Photo
import app.wikaiwalk.core.settings.GlobalSettings
import app.wikaiwalk.core.settings.Profile
import app.wikaiwalk.core.walk.TourPhase
import app.wikaiwalk.core.walk.Vibration
import app.wikaiwalk.legal.ConsentScreen
import app.wikaiwalk.legal.LegalFacts
import app.wikaiwalk.legal.LegalScreens
import app.wikaiwalk.legal.ReportViewModel
import app.wikaiwalk.map.HeardViewModel
import app.wikaiwalk.map.MapViewModel
import app.wikaiwalk.map.PlaceSearchViewModel
import app.wikaiwalk.map.SearchPage
import app.wikaiwalk.map.YourPlacesPages
import app.wikaiwalk.photo.ObjectViewModel
import app.wikaiwalk.photo.PhotoPages
import app.wikaiwalk.photo.PhotoSheets
import app.wikaiwalk.photo.PhotoViewModel
import app.wikaiwalk.photo.PickPhoto
import app.wikaiwalk.photo.PlacePostcardPages
import app.wikaiwalk.photo.PlacePostcardViewModel
import app.wikaiwalk.settings.InstructionsScreen
import app.wikaiwalk.settings.Page
import app.wikaiwalk.settings.ProfileParts
import app.wikaiwalk.settings.ProfileScreen
import app.wikaiwalk.settings.ProfilesScreen
import app.wikaiwalk.settings.PromptScreen
import app.wikaiwalk.settings.SettingsPages
import app.wikaiwalk.settings.SettingsViewModel
import app.wikaiwalk.settings.Toast
import app.wikaiwalk.share.BackupJob
import app.wikaiwalk.share.ShareSheet
import app.wikaiwalk.share.SharingPages
import app.wikaiwalk.share.SharingViewModel
import app.wikaiwalk.sound.SoundViewModel
import app.wikaiwalk.ui.LocalDistances
import app.wikaiwalk.ui.LocalNames
import app.wikaiwalk.ui.OpeningScreen
import app.wikaiwalk.ui.ToastLine
import app.wikaiwalk.ui.UndoLine
import app.wikaiwalk.ui.WikAiWalkTheme
import app.wikaiwalk.ui.isWide
import app.wikaiwalk.voice.StoryParts
import app.wikaiwalk.voice.VoicePages
import app.wikaiwalk.voice.VoicesViewModel
import app.wikaiwalk.walk.TourPages
import app.wikaiwalk.walk.TourViewModel
import app.wikaiwalk.walk.WalkService
import app.wikaiwalk.wiki.LocalWay
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    internal val app get() = application as WikAiWalkApplication
    internal val model: MainViewModel by viewModels { MainViewModel.Factory }
    internal fun keysOf(service: AiService) =
        ViewModelProvider(this, KeysViewModel.factory(service))[service.name, KeysViewModel::class.java]
    internal val map: MapViewModel by viewModels { MapViewModel.Factory }
    internal val heard: HeardViewModel by viewModels { HeardViewModel.Factory }
    internal val voices: VoicesViewModel by viewModels { VoicesViewModel.Factory }
    internal val search: PlaceSearchViewModel by viewModels { PlaceSearchViewModel.Factory }
    internal val options: SettingsViewModel by viewModels { SettingsViewModel.Factory }

    internal val areas: AreaViewModel by viewModels { AreaViewModel.Factory }
    internal val reports: ReportViewModel by viewModels { ReportViewModel.Factory }
    internal val sharing: SharingViewModel by viewModels { SharingViewModel.Factory }
    internal val fileQuestion = registerForActivityResult(OpenDocument()) { if (it != null) sharing.openFile(it) }
    internal val folderQuestion = registerForActivityResult(OpenDocumentTree()) { sharing.onFolder(it) }

    internal val photos: PhotoViewModel by viewModels { PhotoViewModel.Factory }
    internal val sounds: SoundViewModel by viewModels { SoundViewModel.Factory }
    internal val objects: ObjectViewModel by viewModels { ObjectViewModel.Factory }
    internal val tours: TourViewModel by viewModels { TourViewModel.Factory }
    internal val placeCards: PlacePostcardViewModel by viewModels { PlacePostcardViewModel.Factory }
    internal val cameraQuestion = registerForActivityResult(StartActivityForResult()) {
        apps.isCameraOpen = false
        photos.onCamera(it.resultCode == RESULT_OK, foundPosition())
    }

    internal val photoQuestion = registerForActivityResult(PickPhoto()) { photos.onChosen(listOfNotNull(it)) }
    internal val photosQuestion = registerForActivityResult(PickMultipleVisualMedia(MOST_PHOTOS)) { photos.onChosen(it) }

    /** Android asks before the app may delete photos that it hasn't taken. */
    internal val deleteQuestion = registerForActivityResult(StartIntentSenderForResult()) { photos.onDeleteAnswer(it.resultCode == RESULT_OK) }

    private val soundQuestion = registerForActivityResult(RequestPermission()) { sounds.onPermission(it, shouldShowRequestPermissionRationale(RECORD_AUDIO)) }

    private val locationQuestion = registerForActivityResult(RequestMultiplePermissions()) {
        model.onPermissionAnswered()
        checkLocationPermission()
    }

    /** Without it, there are no warnings while the screen is off. The app shows them later. */
    private val warningQuestion = registerForActivityResult(RequestPermission()) {}
    private var hasAskedForWarnings = false

    private val stepsQuestion = registerForActivityResult(RequestPermission()) {
        app.mayCountSteps.value = it
        options.changeGlobal(options.user.value.global.copy(countsSteps = it))
        if (!it) options.toast = Toast(R.string.steps_not_allowed)
    }

    /** Asks Android first. The kilometres work without the steps. */
    internal fun countSteps(isWanted: Boolean) {
        tours.isAskingSteps = false
        if (isWanted) stepsQuestion.launch(ACTIVITY_RECOGNITION) else options.changeGlobal(options.user.value.global.copy(countsSteps = false))
    }

    internal val apps = OtherApps(this)
    internal val stories = StoryParts(this)
    internal val photoPages = PhotoPages(this)
    internal val tourPages = TourPages(this)
    private val placeCardPages = PlacePostcardPages(this)
    internal val voicePages = VoicePages(this)
    private val startPage = StartPage(this)
    private val yourPlacesPages = YourPlacesPages(this)
    private val settingsPages = SettingsPages(this)
    private val sharingPages = SharingPages(this)
    private val areaPages = AreaPages(this)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Always light, so the icons of the phone are always dark.
        enableEdgeToEdge(SystemBarStyle.light(TRANSPARENT, TRANSPARENT), SystemBarStyle.light(TRANSPARENT, TRANSPARENT))
        startWalks()
        BackupJob.schedule(this, app.backups.plan.value.isDaily)
        if (savedInstanceState == null) app.photoWork.startIfLeft()
        if (savedInstanceState == null) app.areaWork.startIfLeft()
        lifecycleScope.launch { app.settings.effective.map { it.language to it.mapLanguage }.distinctUntilChanged().drop(1).collect { app.areaWork.onLanguage() } }
        // What was recorded until Android ended the app.
        if (sounds.recording == null) app.sounds.rescue()
        // The app was closed while an answer or an article was told. Without its place, the questions would end, and the voice with them.
        if (map.card == null && photos.page == null) app.questions.state.value.article?.takeIf { it.key == stories.answered() }?.let(stories::openStory)
        if (savedInstanceState == null) openFileOf(intent)
        // Only for a real start, not when the phone was turned.
        var isOpening by mutableStateOf(savedInstanceState == null && app.showsOpening)
        val version = AppVersion(name = BuildConfig.VERSION_NAME, code = BuildConfig.VERSION_CODE)
        setContent {
            WikAiWalkTheme {
                val user by options.user.collectAsStateWithLifecycle()
                val names by app.ownNames.names.collectAsStateWithLifecycle()
                val guided by app.guidedStart.state.collectAsStateWithLifecycle()
                // Android builds the screen anew after a turn, and this stays as it is until the picture is closed.
                val turns = photos.full?.picture?.isWide ?: (options.page == Page.Start && map.card?.isWidePictureOpen == true)
                LaunchedEffect(turns) { requestedOrientation = if (turns) ActivityInfo.SCREEN_ORIENTATION_SENSOR else ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED }
                BackHandler(enabled = options.page != Page.Start, onBack = options::back)
                // The compass changes all the time, and only a new step builds the screen again.
                val way by remember { derivedStateOf { map.way?.let { (it / WAY_STEP).roundToInt() * WAY_STEP } } }
                CompositionLocalProvider(LocalWay provides way, LocalUriHandler provides apps.links, LocalNames provides names, LocalDistances provides (user.global.distances ?: app.usualDistances)) {
                    val isReady by app.consent.isGiven.collectAsStateWithLifecycle()
                    // A file that the user has opened waits until then.
                    if (isReady) sharingPages.Sharing(user)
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
                    val wish = tours.wish
                    val allTours by app.tours.all.collectAsStateWithLifecycle()
                    val opened = allTours.firstOrNull { it.id == tours.opened }
                    if (!isReady) ConsentScreen(legalFacts(version), app.consent::give) else if (guided.step != null) settingsPages.GuidedStart(user) else if (hasPhoto) photoPages.Page() else if (wish != null) tourPages.Postcard(wish) else if (placeCards.isShown) placeCardPages.Postcard() else if (opened != null && options.page == Page.Places) tourPages.Large(opened) else when (options.page) {
                        Page.Start -> startPage.Page(isOpening)
                        Page.Profiles -> ProfilesScreen(user, options.phoneLanguage(), options::choose, options::edit, options::create, { sharing.open(ShareSheet.Menu(it)) }, apps::chooseFile, { sharing.open(ShareSheet.Share(user.profiles)) }, options::close)
                        Page.Places -> if (photos.chosen != null) photoPages.SelectPhotos() else if (heard.chosen != null) yourPlacesPages.SelectHeard() else pages.SaveableStateProvider(Page.Places) { yourPlacesPages.YourPlaces() }
                        Page.Search -> SearchPage(this@MainActivity).Page()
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
                                voiceName = { voicePages.profileVoiceName(options.draft, user.global, it) },
                                voice = { voicePages.ProfileVoice(options.draft, user.global, it) },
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
                        Page.Backup -> sharingPages.Backup()
                        Page.Areas -> areaPages.Saved()
                        Page.NewArea -> areaPages.New()
                        Page.Legal -> LegalScreens(legalFacts(version), options::close)
                        Page.Prompt -> PromptScreen(options.prompt(), user.chosen.name, options::close)
                        else -> settingsPages.GlobalSettings(version, user)
                    }
                    if (isReady && guided.step == null) PhotoSheets(photos, sounds, apps::takePhoto, apps::choosePhoto, ::openAppSettings) { photoPages.Name(it) }
                    if (isReady && guided.step == null) tourPages.Sheets()
                    if (isReady && guided.step == null) placeCardPages.Sheets()
                    photoPages.OutgoingPhotos()
                    photoPages.DeleteQuestion()
                    areaPages.UpdateQuestion()
                    News()
                }
                if (isOpening) OpeningScreen { isOpening = false }
            }
        }
    }

    internal fun foundPosition() = (model.state.value.location as? LocationStatus.Found)?.position

    internal fun openAppSettings() = apps.open(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)))

    /** A short line at the bottom, whatever page is open. */
    @Composable
    private fun News() {
        LaunchedEffect(photos.news) {
            photos.news?.let { options.toast = it }
            photos.news = null
        }
        LaunchedEffect(sounds.news) {
            sounds.news?.let { options.toast = it }
            sounds.news = null
        }
        LaunchedEffect(options.toast) {
            if (options.toast != null) {
                delay(TOAST_MILLIS)
                options.toast = null
            }
        }
        val tour by app.tour.state.collectAsStateWithLifecycle()
        if (tour.phase == TourPhase.Stopped) Box(Modifier.fillMaxSize()) { UndoLine(stringResource(R.string.tour_stopped), app.tour::undo, app.tour::end) }
        val way by app.way.state.collectAsStateWithLifecycle()
        way.thrown?.let { key(it.id) { Box(Modifier.fillMaxSize()) { UndoLine(stringResource(R.string.way_thrown), app.way::undoThrow, app.way::forgetThrown) } } }
        tours.removed?.let { key(it.id) { Box(Modifier.fillMaxSize()) { UndoLine(stringResource(R.string.tour_deleted), tours::undoRemove, tours::forgetRemoved) } } }
        // Above the undo, which is there only for a short time.
        val hasUndo = tour.phase == TourPhase.Stopped || way.thrown != null || tours.removed != null || options.page == Page.Places && heard.removed != null
        options.toast?.let { Box(Modifier.fillMaxSize()) { ToastLine(stringResource(it.text, it.name), isAboveUndo = hasUndo) } }
    }

    /** Android shows this question at most twice. Nothing waits for the answer. */
    internal fun askForWarnings() {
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

    /** What the finger of the user does. It changes with every touch. */
    val touch = MutableStateFlow(Touch())

    /** The user writes or speaks a question. The keyboard keeps its touches for itself. */
    val isWriting = MutableStateFlow(false)

    fun onWriting(isNow: Boolean) {
        if (isWriting.value && !isNow) touch.update { it.copy(atMillis = SystemClock.uptimeMillis()) }
        isWriting.value = isNow
    }

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> touch.update { Touch(it.count + 1, isDown = true, SystemClock.uptimeMillis()) }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> touch.update { Touch(it.count + 1, isDown = false, SystemClock.uptimeMillis()) }
        }
        return super.dispatchTouchEvent(event)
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

    override fun onStart() {
        super.onStart()
        app.notice.isAppVisible = true
        // The user may have made room meanwhile.
        app.saveSoon()
    }

    override fun onStop() {
        app.notice.isAppVisible = false
        if (!isChangingConfigurations) {
            sounds.onLeave()
            placeCards.stopPlaying()
        }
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
        app.mayCountSteps.value = checkSelfPermission(ACTIVITY_RECOGNITION) == PERMISSION_GRANTED
    }

    /** Android shows no question when the user has already said yes. */
    internal fun askForSound(photo: Photo) {
        sounds.expect(photo)
        soundQuestion.launch(RECORD_AUDIO)
    }

    internal fun askForLocation() = locationQuestion.launch(arrayOf(ACCESS_FINE_LOCATION, ACCESS_COARSE_LOCATION))

    private fun checkLocationPermission() = model.onPermissionChecked(
        preciseGranted = checkSelfPermission(ACCESS_FINE_LOCATION) == PERMISSION_GRANTED,
        approximateGranted = checkSelfPermission(ACCESS_COARSE_LOCATION) == PERMISSION_GRANTED,
        mayExplain = shouldShowRequestPermissionRationale(ACCESS_FINE_LOCATION),
    )

    private fun legalFacts(version: AppVersion) = LegalFacts(version.label, app.provider, app.reportForm?.receiver, apps::openLink) {
        apps.open(Intent(Intent.ACTION_SENDTO, "mailto:$it".toUri()))
    }

    private companion object {
        const val TOAST_MILLIS = 2_500L

        /** At once, from the gallery of the phone. */
        const val MOST_PHOTOS = 20

        /** The list doesn't change with every degree. */
        const val WAY_STEP = 10.0
    }
}

/** [count] makes a touch differ from the one before. */
data class Touch(val count: Int = 0, val isDown: Boolean = false, val atMillis: Long = 0)
