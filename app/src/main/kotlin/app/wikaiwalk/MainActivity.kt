package app.wikaiwalk

import android.Manifest.permission.ACCESS_COARSE_LOCATION
import android.Manifest.permission.ACCESS_FINE_LOCATION
import android.Manifest.permission.POST_NOTIFICATIONS
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager.PERMISSION_GRANTED
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.speech.tts.TextToSpeech
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions
import androidx.activity.result.contract.ActivityResultContracts.RequestPermission
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.core.net.toUri
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.wikaiwalk.ai.AiServiceSetting
import app.wikaiwalk.ai.KeySetting
import app.wikaiwalk.ai.KeysViewModel
import app.wikaiwalk.core.AppVersion
import app.wikaiwalk.core.ai.AiService
import app.wikaiwalk.core.ai.KeyStatus
import app.wikaiwalk.core.location.LocationStatus
import app.wikaiwalk.core.places.Place
import app.wikaiwalk.core.search.MapsLink
import app.wikaiwalk.core.settings.DataSource
import app.wikaiwalk.core.settings.GlobalSettings
import app.wikaiwalk.core.settings.Profile
import app.wikaiwalk.core.usage.Money
import app.wikaiwalk.core.voice.StoryState
import app.wikaiwalk.core.voice.VoiceSound
import app.wikaiwalk.core.wiki.Article
import app.wikaiwalk.location.LocationSection
import app.wikaiwalk.map.MapSection
import app.wikaiwalk.map.MapViewModel
import app.wikaiwalk.map.PlaceCardSection
import app.wikaiwalk.map.TappedSection
import app.wikaiwalk.search.SearchAddressSetting
import app.wikaiwalk.search.SearchSetting
import app.wikaiwalk.settings.AiSettingsScreen
import app.wikaiwalk.settings.InstructionsScreen
import app.wikaiwalk.settings.Page
import app.wikaiwalk.settings.ProfileScreen
import app.wikaiwalk.settings.ProfileSection
import app.wikaiwalk.settings.ProfilesScreen
import app.wikaiwalk.settings.SettingsScreen
import app.wikaiwalk.settings.SettingsViewModel
import app.wikaiwalk.settings.SourcesScreen
import app.wikaiwalk.settings.StorySettingsScreen
import app.wikaiwalk.settings.TopicScreen
import app.wikaiwalk.settings.UsualAddressButton
import app.wikaiwalk.settings.VoiceSettingsScreen
import app.wikaiwalk.settings.WikisSetting
import app.wikaiwalk.sights.SightsSetting
import app.wikaiwalk.ui.Message
import app.wikaiwalk.ui.MessageAction
import app.wikaiwalk.usage.UsageScreen
import app.wikaiwalk.usage.UsageSummary
import app.wikaiwalk.usage.alertText
import app.wikaiwalk.voice.GenderSetting
import app.wikaiwalk.voice.GoogleVoiceProblem
import app.wikaiwalk.voice.GoogleVoiceSetting
import app.wikaiwalk.voice.PitchSetting
import app.wikaiwalk.voice.QuestionSection
import app.wikaiwalk.voice.StorySection
import app.wikaiwalk.voice.StoryService
import app.wikaiwalk.voice.VoiceSetting
import app.wikaiwalk.voice.VoicesViewModel
import app.wikaiwalk.wiki.NearbySection

class MainActivity : ComponentActivity() {
    private val model: MainViewModel by viewModels { MainViewModel.Factory }
    private fun keysOf(service: AiService) =
        ViewModelProvider(this, KeysViewModel.factory(service))[service.name, KeysViewModel::class.java]
    private val map: MapViewModel by viewModels { MapViewModel.Factory }
    private val voices: VoicesViewModel by viewModels { VoicesViewModel.Factory }
    private val options: SettingsViewModel by viewModels { SettingsViewModel.Factory }

    private val locationQuestion = registerForActivityResult(RequestMultiplePermissions()) {
        model.onPermissionAnswered()
        checkLocationPermission()
    }

    /** Without it, there are no warnings while the screen is off. The app shows them later. */
    private val warningQuestion = registerForActivityResult(RequestPermission()) {}
    private var hasAskedForWarnings = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val version = AppVersion(name = BuildConfig.VERSION_NAME, code = BuildConfig.VERSION_CODE)
        setContent {
            MaterialTheme(colorScheme = if (isSystemInDarkTheme()) darkColorScheme() else lightColorScheme()) {
                val app = application as WikAiWalkApplication
                val user by options.user.collectAsStateWithLifecycle()
                BackHandler(enabled = options.page != Page.Start, onBack = options::back)
                when (options.page) {
                    Page.Start -> Start(version)
                    Page.Profiles -> ProfilesScreen(user, options::choose, options::edit, options::create, options::back)
                    Page.Profile -> ProfileScreen(
                        draft = options.draft,
                        global = user.global,
                        phoneLanguage = options.phoneLanguage(),
                        canDelete = user.canDelete,
                        onChange = { options.draft = it },
                        onSave = options::save,
                        onDelete = {
                            keysOf(user.global.aiService).onProfileDeleted(options.draft.id)
                            options.delete()
                        },
                        onCancel = options::back,
                        voice = { ProfileVoice(options.draft, user.global, it) },
                    ) { KeySetting(keysOf(user.global.aiService), options.draft.id) }
                    Page.Settings -> SettingsScreen(version, options::open, options::resetGlobal, options::back) {
                        val rates by app.exchange.rates.collectAsStateWithLifecycle()
                        UsageSummary(app.usage, user.global, rates, hasKey = { hasKey(it) }) { options.open(Page.Usage) }
                    }
                    Page.AiSettings -> AiSettingsScreen(user.global, options::changeGlobal, options::editInstructions, options::back) {
                        AiServiceSetting(user.global, app.modelOf(user.global.aiService).name, options::changeGlobal)
                        val keys = keysOf(user.global.aiService)
                        LaunchedEffect(keys, user.global.ownAiAddress) { keys.onServerChanged() }
                        KeySetting(keys, profile = null)
                    }
                    Page.VoiceSettings -> VoiceSettingsScreen(
                        global = user.global,
                        onChange = options::changeGlobal,
                        onDone = options::back,
                        voice = { GlobalVoice(user.global, user.languages(options.phoneLanguage())) },
                        google = {
                            val googleKeys = keysOf(AiService.GoogleVoice)
                            val google by googleKeys.state.collectAsStateWithLifecycle()
                            // With a key there are more voices to choose from.
                            LaunchedEffect(google.statuses, user.global.switchedOff) { voices.onPhoneChanged() }
                            GoogleVoiceSetting(googleKeys) { open(Intent(Intent.ACTION_VIEW, GOOGLE_GUIDE.toUri())) }
                        },
                    )
                    Page.StorySettings -> StorySettingsScreen(user.global, options.phoneLanguage(), options::changeGlobal, options::back)
                    Page.PlacesSettings -> TopicScreen(R.string.topic_places, options::back) {
                        WikisSetting(user.global, options::changeGlobal)
                        SightsSetting(keysOf(AiService.Geoapify), user.global, options::changeGlobal) {
                            open(Intent(Intent.ACTION_VIEW, GEOAPIFY_GUIDE.toUri()))
                        }
                    }
                    Page.SearchSettings -> TopicScreen(R.string.topic_search, options::back) {
                        SearchAddressSetting(user.global.searchAddress) { options.changeGlobal(user.global.copy(searchAddress = it)) }
                        SearchSetting(keysOf(AiService.Tavily), user.global, options::changeGlobal) {
                            open(Intent(Intent.ACTION_VIEW, TAVILY_GUIDE.toUri()))
                        }
                    }
                    Page.Usage -> UsageScreen(
                        usage = app.usage,
                        global = user.global,
                        exchange = app.exchange,
                        hasKey = { hasKey(it) },
                        priceOf = { if (it in AiService.FOR_STORIES) app.modelOf(it).price else null },
                        onChange = options::changeGlobal,
                        onDone = options::back,
                    )
                    Page.Instructions -> InstructionsScreen(
                        text = options.instructions,
                        preview = options::preview,
                        onChange = { options.instructions = it },
                        onSave = options::saveInstructions,
                        onCancel = options::back,
                    )
                    Page.Sources -> SourcesScreen(
                        addresses = options.addresses,
                        onType = options::typeAddress,
                        onSave = options::saveAddress,
                        onReset = options::resetAddress,
                        onDone = options::back,
                    )
                }
            }
        }
    }

    @Composable
    private fun hasKey(service: AiService): Boolean {
        val keys by keysOf(service).state.collectAsStateWithLifecycle()
        return keys.statuses.isNotEmpty()
    }

    @Composable
    private fun Start(version: AppVersion) {
        val state by model.state.collectAsStateWithLifecycle()
        val user by options.user.collectAsStateWithLifecycle()
        LaunchedEffect(state) { map.onSurroundings(state) }
        LaunchedEffect(Unit) { map.onReturn() }
        val scroll = rememberScrollState()
        // The card comes above the list, so it must be scrolled into view.
        LaunchedEffect(map.taps) { if (map.card != null || map.tapped != null) scroll.animateScrollTo(0) }
        StartScreen(
            version,
            map = {
                // With another address, every part of the map is loaded anew.
                key(user.global.mapAddress) {
                    MapSection(map, onOpenLicence = { open(Intent(Intent.ACTION_VIEW, LICENCE.toUri())) }, it)
                }
            },
            onSettings = { options.open(Page.Settings) },
            scroll = scroll,
        ) {
            UsageAlertMessage(user.global)
            if (map.isMapMissing) {
                Text(stringResource(R.string.map_missing))
                UsualAddressButton(user.global, DataSource.Map, options::resetAddress)
            }
            if ((map.looked?.nearby ?: state.nearby).problem != null) UsualAddressButton(user.global, DataSource.Wiki, options::resetAddress)
            val location: @Composable () -> Unit = {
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
            val isFound = state.location is LocationStatus.Found
            // What is missing comes first, mere numbers come last.
            if (!isFound) location()
            val facts by map.facts.collectAsStateWithLifecycle()
            val search = user.chosen.searchesInternet ?: user.global.searchesInternet
            val card: @Composable () -> Unit = {
                map.tapped?.let { TappedSection(it, map::choose, ::openMaps, { options.open(Page.PlacesSettings) }, map::clearTapped) }
                map.card?.let {
                    PlaceCardSection(
                        state = it,
                        place = map.placeOf(it),
                        facts = facts[it.place.article.key],
                        link = map.linkOf(it),
                        onListen = ::tell,
                        onAskGuide = { askGuide(map.placeOf(it)) },
                        onOpenArticle = ::read,
                        onOpenLink = ::openLink,
                        onOpenMaps = { openMaps(MapsLink.of(it.place, it.name)) },
                        onSwitchOnSearch = { options.open(Page.SearchSettings) }.takeIf { !search },
                        onOpenSettings = options::open,
                        onClose = map::closeCard,
                    )
                }
            }
            // After "Listen", the buttons for the story come first. After a tap on another place, its card does.
            val playing by model.story.collectAsStateWithLifecycle()
            if ((playing as? StoryState.About)?.article?.key == map.card?.place?.article?.key) {
                Story()
                card()
            } else {
                card()
                Story()
            }
            ProfileSection(user.chosen, onChange = { options.open(Page.Profiles) })
            if (isFound) {
                NearbySection(
                    map.looked?.nearby ?: state.nearby,
                    map.looked?.sightsState ?: state.sights,
                    if (map.looked == null) state.places else map.places,
                    isLooking = map.looked != null,
                    onSelect = map::selectFromList,
                    thumbnail = map::thumbnail,
                    onOpenSettings = { options.open(Page.PlacesSettings) },
                )
                location()
            }
        }
    }

    /** One after the other, so that they never fill the screen. */
    @Composable
    private fun UsageAlertMessage(global: GlobalSettings) {
        val app = application as WikAiWalkApplication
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

    @Composable
    private fun Story() {
        val user by options.user.collectAsStateWithLifecycle()
        val story by model.story.collectAsStateWithLifecycle()
        val speed by model.speed.collectAsStateWithLifecycle()
        val ai by model.ai.collectAsStateWithLifecycle()
        val savedKeys by keysOf(user.global.aiService).state.collectAsStateWithLifecycle()
        StorySection(
            state = story,
            ai = ai,
            chosen = user.chosen,
            speed = speed,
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
                if (savedKeys.status(user.chosen.id) == KeyStatus.None) options.open(Page.AiSettings) else options.edit(user.chosen)
            },
            onOpenSettings = { options.open(Page.AiSettings) },
            onOpenUsage = { options.open(Page.Usage) },
            onInstallVoice = ::installVoice,
        )
        val app = application as WikAiWalkApplication
        val googleFailure by app.googleVoice.failure.collectAsStateWithLifecycle()
        if (story is StoryState.About) googleFailure?.let { GoogleVoiceProblem(it) }
        val questions = app.questions
        val talk by questions.state.collectAsStateWithLifecycle()
        QuestionSection(
            story,
            talk,
            user.effective(options.phoneLanguage()).language,
            onListen = questions::listen,
            onCancel = questions::cancel,
            onAsk = {
                questions.ask(it)
                StoryService.start(this)
            },
        )
    }

    private fun read(article: Article) = open(Intent(Intent.ACTION_VIEW, article.url.toUri()))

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
        val language = languages.first()
        PitchSetting(
            voices,
            language,
            voice = global.voices[language] ?: voices.usual(language, global.voiceGender),
            speed = global.speakingSpeed,
            own = global.voicePitch,
            onChange = { options.changeGlobal(global.copy(voicePitch = it)) },
        )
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
            own = draft.voice,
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
            voice = draft.voice ?: globalVoice ?: voices.usual(language, gender),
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
        speak { model.teller.tell(place.article) { (application as WikAiWalkApplication).placeGuide.about(place, neighbours) } }
    }

    private fun speak(start: () -> Unit) {
        // Android shows this question at most twice. The story doesn't wait for the answer.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && checkSelfPermission(POST_NOTIFICATIONS) != PERMISSION_GRANTED && !hasAskedForWarnings) {
            hasAskedForWarnings = true
            warningQuestion.launch(POST_NOTIFICATIONS)
        }
        start()
        StoryService.start(this)
    }

    override fun onStart() {
        super.onStart()
        (application as WikAiWalkApplication).notice.isAppVisible = true
    }

    override fun onStop() {
        (application as WikAiWalkApplication).notice.isAppVisible = false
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

    private fun openMaps(link: MapsLink) = try {
        startActivity(Intent(Intent.ACTION_VIEW, link.app.toUri()).setPackage("com.google.android.apps.maps"))
    } catch (_: ActivityNotFoundException) {
        openLink(link.web)
    }

    private fun open(page: Intent) {
        try {
            startActivity(page)
        } catch (e: ActivityNotFoundException) {
            Log.w("MainActivity", "This phone has no app for this", e)
        }
    }

    private companion object {
        const val GOOGLE_GUIDE = "https://github.com/denisimmoos/WikAiWalk/blob/main/docs/GOOGLE_VOICE.md"
        const val TAVILY_GUIDE = "https://github.com/denisimmoos/WikAiWalk/blob/main/docs/TAVILY.md"
        const val GEOAPIFY_GUIDE = "https://github.com/denisimmoos/WikAiWalk/blob/main/docs/GEOAPIFY.md"
        const val LICENCE = "https://www.openstreetmap.org/copyright"
    }
}
