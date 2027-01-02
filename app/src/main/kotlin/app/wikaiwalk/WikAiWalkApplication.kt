package app.wikaiwalk

import android.app.Application
import android.os.Environment
import android.os.SystemClock
import app.wikaiwalk.ai.AiNotice
import app.wikaiwalk.ai.AndroidKeySource
import app.wikaiwalk.ai.AndroidNetworkSource
import app.wikaiwalk.area.AreaWork
import app.wikaiwalk.core.Clock
import app.wikaiwalk.core.WallClock
import app.wikaiwalk.core.ai.AiException
import app.wikaiwalk.core.ai.AiModels
import app.wikaiwalk.core.ai.AiProblem
import app.wikaiwalk.core.ai.AiService
import app.wikaiwalk.core.ai.AiStories
import app.wikaiwalk.core.ai.ChatStoryModel
import app.wikaiwalk.core.ai.ClaudeStoryModel
import app.wikaiwalk.core.ai.GuardedStoryModel
import app.wikaiwalk.core.ai.KeyCipher
import app.wikaiwalk.core.ai.KeyKeeper
import app.wikaiwalk.core.ai.NetworkSource
import app.wikaiwalk.core.ai.SecretKeySource
import app.wikaiwalk.core.ai.StoryModel
import app.wikaiwalk.core.area.AreaExtras
import app.wikaiwalk.core.area.AreaFinder
import app.wikaiwalk.core.area.AreaHttp
import app.wikaiwalk.core.area.AreaSaver
import app.wikaiwalk.core.area.SavedAreas
import app.wikaiwalk.core.legal.Consent
import app.wikaiwalk.core.legal.FormReportSender
import app.wikaiwalk.core.legal.Provider
import app.wikaiwalk.core.legal.ReportForm
import app.wikaiwalk.core.legal.ReportSender
import app.wikaiwalk.core.location.CompassSource
import app.wikaiwalk.core.location.Distances
import app.wikaiwalk.core.location.LocationSource
import app.wikaiwalk.core.location.Position
import app.wikaiwalk.core.location.gpsPauseMillis
import app.wikaiwalk.core.map.FileSource
import app.wikaiwalk.core.map.HeardPlaces
import app.wikaiwalk.core.map.LanguageMap
import app.wikaiwalk.core.map.WebFiles
import app.wikaiwalk.core.photo.Photo
import app.wikaiwalk.core.photo.PhotoFinder
import app.wikaiwalk.core.photo.PhotoGallery
import app.wikaiwalk.core.photo.Photos
import app.wikaiwalk.core.photo.SoundFiles
import app.wikaiwalk.core.photo.SoundPlayer
import app.wikaiwalk.core.photo.SoundRecorder
import app.wikaiwalk.core.photo.SoundWorkshop
import app.wikaiwalk.core.photo.Sounds
import app.wikaiwalk.core.photo.Spot
import app.wikaiwalk.core.places.HeardList
import app.wikaiwalk.core.places.LookAround
import app.wikaiwalk.core.places.NameHelper
import app.wikaiwalk.core.places.NewNames
import app.wikaiwalk.core.places.OwnNames
import app.wikaiwalk.core.places.PlaceSearch
import app.wikaiwalk.core.places.SearchHistory
import app.wikaiwalk.core.places.Surroundings
import app.wikaiwalk.core.places.TappedPlaces
import app.wikaiwalk.core.places.YourPlaces
import app.wikaiwalk.core.search.DeepSeekSearch
import app.wikaiwalk.core.search.PlaceGuide
import app.wikaiwalk.core.search.PlaceNames
import app.wikaiwalk.core.search.TavilyClient
import app.wikaiwalk.core.search.WebFacts
import app.wikaiwalk.core.search.WebSearch
import app.wikaiwalk.core.settings.AddressCheck
import app.wikaiwalk.core.settings.GuidedStart
import app.wikaiwalk.core.settings.SettingsKeeper
import app.wikaiwalk.core.share.BackupFolder
import app.wikaiwalk.core.share.BackupPlan
import app.wikaiwalk.core.share.BackupProblem
import app.wikaiwalk.core.share.Backups
import app.wikaiwalk.core.share.OwnBackupFolder
import app.wikaiwalk.core.share.PhotoBackup
import app.wikaiwalk.core.share.PhotoReturn
import app.wikaiwalk.core.share.Sharing
import app.wikaiwalk.core.sights.GeoapifyClient
import app.wikaiwalk.core.sights.CountryGuide
import app.wikaiwalk.core.sights.CountrySources
import app.wikaiwalk.core.sights.EmergencyCountries
import app.wikaiwalk.core.sights.NearbyAmenities
import app.wikaiwalk.core.sights.NearbySights
import app.wikaiwalk.core.sights.OpeningHours
import app.wikaiwalk.core.sights.OwnCountry
import app.wikaiwalk.core.sights.TravelGuideFinder
import app.wikaiwalk.core.sights.Sight
import app.wikaiwalk.core.storage.SafeStore
import app.wikaiwalk.core.storage.TextStore
import app.wikaiwalk.core.translate.Translations
import app.wikaiwalk.core.translate.Translator
import app.wikaiwalk.core.usage.DeepSeekAccount
import app.wikaiwalk.core.usage.ExchangeRates
import app.wikaiwalk.core.usage.LiveAccounts
import app.wikaiwalk.core.usage.Money
import app.wikaiwalk.core.usage.Rates
import app.wikaiwalk.core.usage.Usage
import app.wikaiwalk.core.voice.AllVoices
import app.wikaiwalk.core.voice.AnswerPhase
import app.wikaiwalk.core.voice.GoogleVoice
import app.wikaiwalk.core.voice.Questions
import app.wikaiwalk.core.voice.StoryState
import app.wikaiwalk.core.voice.StorySound
import app.wikaiwalk.core.voice.StoryTeller
import app.wikaiwalk.core.voice.ToldStories
import app.wikaiwalk.core.voice.Voice
import app.wikaiwalk.core.voice.isGoogleVoice
import app.wikaiwalk.core.walk.AutoTour
import app.wikaiwalk.core.walk.SkyTimes
import app.wikaiwalk.core.walk.SkyWatch
import app.wikaiwalk.core.walk.GuideWords
import app.wikaiwalk.core.walk.NearSights
import app.wikaiwalk.core.walk.StepSource
import app.wikaiwalk.core.walk.Tours
import app.wikaiwalk.core.walk.Vibrator
import app.wikaiwalk.core.walk.WayRecorder
import app.wikaiwalk.core.walk.townNear
import app.wikaiwalk.core.weather.MapWeather
import app.wikaiwalk.core.weather.MapWeathers
import app.wikaiwalk.core.weather.OpenWeatherClient
import app.wikaiwalk.core.weather.PhotoWeather
import app.wikaiwalk.core.weather.PlaceWeather
import app.wikaiwalk.core.weather.Weather
import app.wikaiwalk.core.wiki.Article
import app.wikaiwalk.core.wiki.ArticleTexts
import app.wikaiwalk.core.wiki.Countries
import app.wikaiwalk.core.wiki.CountrySource
import app.wikaiwalk.core.wiki.HttpClient
import app.wikaiwalk.core.wiki.MoreArticles
import app.wikaiwalk.core.wiki.NearbyArticles
import app.wikaiwalk.core.wiki.WikiException
import app.wikaiwalk.core.wiki.WikipediaClient
import app.wikaiwalk.core.wiki.appLanguageOf
import app.wikaiwalk.core.wiki.thumbnailUrl
import app.wikaiwalk.location.AndroidCompass
import app.wikaiwalk.location.AndroidLocationSource
import app.wikaiwalk.map.AndroidFileSource
import app.wikaiwalk.map.LanguageMaps
import app.wikaiwalk.map.MapLibreMaps
import app.wikaiwalk.map.MlKitNameReader
import app.wikaiwalk.map.NameReader
import app.wikaiwalk.photo.AndroidPhotoFiles
import app.wikaiwalk.photo.PhotoFiles
import app.wikaiwalk.photo.PostcardTexts
import app.wikaiwalk.share.AndroidBackupFolder
import app.wikaiwalk.share.PhotoJob
import app.wikaiwalk.share.PhotoWork
import app.wikaiwalk.share.SharedFiles
import app.wikaiwalk.sound.AndroidSoundPlayer
import app.wikaiwalk.sound.AndroidSoundRecorder
import app.wikaiwalk.sound.Media3Workshop
import app.wikaiwalk.storage.FileTextStore
import app.wikaiwalk.translate.MlKitTranslator
import app.wikaiwalk.ui.phoneDistances
import app.wikaiwalk.usage.alertText
import app.wikaiwalk.voice.AndroidVoice
import app.wikaiwalk.voice.PlayerNarrator
import app.wikaiwalk.voice.VoiceSamples
import app.wikaiwalk.voice.soundOf
import app.wikaiwalk.voice.tuned
import app.wikaiwalk.walk.AndroidStepSource
import app.wikaiwalk.walk.AndroidVibrator
import app.wikaiwalk.walk.SpokenGuide
import app.wikaiwalk.wiki.AndroidHttpClient
import java.io.File
import java.util.Locale
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** Holds the outside services. Tests replace them with fakes. */
open class WikAiWalkApplication : Application() {
    /** The logo at every start. Tests go on without it. */
    open val showsOpening = true

    open val clock: Clock = Clock { SystemClock.elapsedRealtime() }
    open val wallClock: WallClock = WallClock { System.currentTimeMillis() }
    open val locationSource: LocationSource by lazy { AndroidLocationSource(this, combine(notice.visible, isMapShown, isRiding, ::gpsPauseMillis)) }

    /** The main map is on the screen. */
    val isMapShown = MutableStateFlow(false)

    /** In a car or a train, and nothing but the vibration needs the position. */
    val isRiding = MutableStateFlow(false)
    open val compass: CompassSource by lazy { AndroidCompass(this) }
    open val http: HttpClient by lazy { AndroidHttpClient(USER_AGENT) }
    open val store: TextStore by lazy { FileTextStore(filesDir) }

    /** Everything goes through here, so that nothing of the user is lost without a message. */
    open val safeStore: SafeStore by lazy { SafeStore(store, soon = ::soon) }
    private val writing = Dispatchers.IO.limitedParallelism(1)

    /** Writing waits for the storage of the phone, so never on the thread that draws. */
    protected open fun soon(work: () -> Unit) {
        scope.launch(writing) { work() }
    }

    fun saveSoon() = soon(safeStore::flush)

    open val country: CountrySource by lazy { Countries() }

    open val phoneVoice: Voice by lazy { AndroidVoice(this) }
    val googleVoice: GoogleVoice by lazy {
        GoogleVoice(http, usage.characters, usage.allowance(AiService.GoogleVoice), clock) { withContext(background) { keys.key(AiService.GoogleVoice.name, null) } }
    }
    val voice: AllVoices by lazy {
        AllVoices(
            phoneVoice,
            googleVoice,
            hasGoogleKey = { isOn(AiService.GoogleVoice) && withContext(background) { keys.has(AiService.GoogleVoice.name, null) } },
            phoneCountry = { Locale.getDefault().country },
        )
    }

    private suspend fun voiceFor(language: String): String? =
        settings.effective.value.let { it.voices[language] ?: voice.usual(language, it.voiceGender) }
            .also { if (it == null || !isGoogleVoice(it)) googleVoice.onNotWanted() }

    val settings: SettingsKeeper by lazy { SettingsKeeper(safeStore, ::phoneLanguage) }

    val consent: Consent by lazy { Consent(safeStore) }

    /** Both come from outside the repository, see `legal.properties` in docs/ARCHITECTURE.md. */
    open val provider: Provider? =
        Provider.of(BuildConfig.PROVIDER_NAME, BuildConfig.PROVIDER_ADDRESS, BuildConfig.PROVIDER_EMAIL, BuildConfig.PROVIDER_NUMBER)
    open val reportForm: ReportForm? =
        ReportForm.of(BuildConfig.REPORT_ADDRESS, BuildConfig.REPORT_FIELDS, BuildConfig.REPORT_RECEIPT, BuildConfig.REPORT_RECEIVER)

    /** Null while there is nowhere to send a report. Then the app doesn't offer it. */
    open val reportSender: ReportSender? by lazy { reportForm?.let { FormReportSender(http, it) } }

    val guidedStart: GuidedStart by lazy { GuidedStart(safeStore) }

    protected open fun phoneLanguage(): String = appLanguageOf(Locale.getDefault().toLanguageTag())

    open val keySource: SecretKeySource by lazy { AndroidKeySource() }
    val keys: KeyKeeper by lazy { KeyKeeper(safeStore, KeyCipher(keySource)) }
    open val storyModel: StoryModel by lazy { ClaudeStoryModel(http) }

    /** Sums up what a search has found. */
    protected open val quickModel: StoryModel by lazy { ClaudeStoryModel(http) }
    open val network: NetworkSource by lazy { AndroidNetworkSource(this) }
    val exchange: ExchangeRates by lazy { ExchangeRates(http, safeStore, wallClock) }
    val money: Money get() = money(exchange.rates.value)

    fun money(rates: Rates?): Money = Money(rates, settings.effective.value.currency)
    val usage: Usage by lazy {
        Usage(safeStore, wallClock, { settings.effective.value }, { exchange.rates.value }) {
            notice.onUsage(it, resources.alertText(it, settings.user.value.global.budget(it.service), money))
        }
    }

    private fun isOn(service: AiService) = usage.allowance(service).isOn

    /**
     * Built anew every time, because the user can change the model. A small job, which only sums up pages, always
     * gets the usual and cheapest one first, see [AiStories.sumUp]. So does a photo, when the chosen model can't see.
     */
    fun modelOf(service: AiService, isQuick: Boolean = false, isForPhotos: Boolean = false): StoryModel {
        val chosen = settings.effective.value.aiModels[service]?.takeUnless { isQuick }
            ?.let { if (isForPhotos) AiModels.forPhotos(service, it).id else it }
        val model = when (service) {
            AiService.ChatGpt -> ChatStoryModel.chatGpt(http, AiModels.find(service, chosen))
            AiService.Gemini -> ChatStoryModel.gemini(http, AiModels.find(service, chosen))
            AiService.DeepSeek -> ChatStoryModel.deepSeek(http, AiModels.find(service, chosen))
            AiService.Claude, AiService.GoogleVoice, AiService.Geoapify, AiService.Tavily, AiService.OpenWeather -> when {
                isQuick -> quickModel
                chosen == null -> storyModel
                else -> ClaudeStoryModel(http, AiModels.find(AiService.Claude, chosen))
            }
        }
        return GuardedStoryModel(model, usage.ai(model.service), network, usage.allowance(model.service)) { settings.effective.value.usesMobileData }
    }

    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    /** One thing at a time, so that saved files are never written twice at once. */
    val background: CoroutineContext = Dispatchers.Default.limitedParallelism(1)

    open val files: FileSource by lazy { AndroidFileSource(USER_AGENT) }

    /** Android may empty the cache folder when the phone is full. */
    val tiles: WebFiles by lazy { WebFiles(files, File(cacheDir, "map"), wallClock, maxBytes = 100_000_000) }
    val images: WebFiles by lazy { WebFiles(files, File(cacheDir, "images"), wallClock, maxBytes = 50_000_000, inArea = areas::answer) }
    val styles: WebFiles by lazy { WebFiles(files, File(cacheDir, "style"), wallClock, maxBytes = 1_000_000, inArea = areas::answer, isRight = LanguageMap::isStyle) }
    open val languageMaps: LanguageMaps by lazy { MapLibreMaps(USER_AGENT, areas::mapPart) }
    val notice: AiNotice by lazy { AiNotice(this) }
    val heard: HeardPlaces by lazy { HeardPlaces(safeStore) }
    val yourPlaces: YourPlaces by lazy { YourPlaces(safeStore, wallClock) }
    val ownNames: OwnNames by lazy { OwnNames(safeStore) }
    val newNames: NewNames by lazy { NewNames(placeNames, geoapify, safeStore, wallClock, background) { keys.key(AiService.Geoapify.name, null) } }
    val nameHelper: NameHelper by lazy {
        NameHelper(placeNames, webFacts, stories, settings, wallClock, background) { article ->
            try {
                wikipedia.card(settings.effective.value, article).first().introduction
            } catch (_: WikiException) {
                null
            }
        }
    }
    val heardList: HeardList by lazy { HeardList(yourPlaces, heard) }
    val photos: Photos by lazy { Photos(safeStore) }
    open val photoFiles: PhotoFiles by lazy { AndroidPhotoFiles(this, wallClock) }
    open val photoGallery: PhotoGallery by lazy { AndroidPhotoFiles(this, wallClock) }
    val soundFiles: SoundFiles by lazy { SoundFiles(File(filesDir, "sounds")) }
    val sounds: Sounds by lazy { Sounds(safeStore, photos, soundFiles, wallClock) }
    open val soundRecorder: SoundRecorder by lazy { AndroidSoundRecorder(this) }
    open val soundPlayer: SoundPlayer by lazy { AndroidSoundPlayer(this) }
    open val soundWorkshop: SoundWorkshop by lazy { Media3Workshop(this, photoFiles, File(cacheDir, "workshop")) }

    /** Before something is recorded. A story can be continued afterwards. */
    fun silence() {
        questions.stop()
        tour.pause()
        storyTeller.pause()
    }

    val photoBackup: PhotoBackup by lazy { PhotoBackup(safeStore, photos, photoGallery, soundFiles) }
    val photoReturn: PhotoReturn by lazy { PhotoReturn(safeStore, photos, photoGallery, photoBackup, soundFiles) }
    val photoWork: PhotoWork by lazy { PhotoWork(this, backups, photoReturn, network, scope, ::backupFolder) }
    val photoFinder: PhotoFinder by lazy { PhotoFinder(stories, wikipedia, settings, geoapify) { keys.key(AiService.Geoapify.name, null) } }

    val postcardTexts: PostcardTexts by lazy { PostcardTexts(wikipedia, settings, translations, ::countryAt) }

    /** Its name in the language of the phone. The borders are in the app, so nobody is asked. */
    fun countryAt(spot: Spot): String? =
        country.at(spot.latitude, spot.longitude).firstOrNull()?.let { Locale.Builder().setRegion(it).build().getDisplayCountry(resources.configuration.locales[0]) }?.ifEmpty { null }

    /** The weather of now, for a postcard. Null without a key, and when OpenWeather doesn't answer soon. */
    suspend fun weatherAt(spot: Spot): Weather? = withTimeoutOrNull(LONGEST_WEATHER_WAIT_MILLIS) {
        withContext(background) {
            try {
                keys.key(AiService.OpenWeather.name, null)?.let { openWeather.now(spot.latitude, spot.longitude, it) }
            } catch (_: AiException) {
                null
            }
        }
    }

    val openWeather: OpenWeatherClient by lazy { OpenWeatherClient(http, usage.weather, usage.allowance(AiService.OpenWeather)) }
    val photoWeather: PhotoWeather by lazy { PhotoWeather(openWeather, photos, wallClock) { keys.key(AiService.OpenWeather.name, null)?.takeIf { settings.user.value.global.savesWeather } } }
    val mapWeathers: MapWeathers by lazy { MapWeathers { MapWeather(openWeather, wallClock) { keys.key(AiService.OpenWeather.name, null) } } }
    val mapWeather: MapWeather get() = mapWeathers.here
    /** For the places of a tour. */
    private val placeWeather: PlaceWeather by lazy {
        PlaceWeather(wallClock, { mapWeather.state.value.view }) { spot -> settings.user.value.global.run { showsWeather || savesWeather }.let { isWanted -> if (isWanted) weatherAt(spot) else null } }
    }
    /** For the hints of the guide on an automatic tour. */
    private val skyWatch: SkyWatch by lazy {
        SkyWatch(openWeather, wallClock, scope, { settings.user.value.global.run { SkyTimes(sunMinutes, rainMinutes) } }, { isOn(AiService.OpenWeather) && keys.has(AiService.OpenWeather.name, null) }) {
            withContext(background) { keys.key(AiService.OpenWeather.name, null) }
        }
    }
    fun noteWeather(photo: Photo, spot: Spot?) {
        scope.launch(background) { photoWeather.note(photo, spot) }
    }

    val sharing: Sharing by lazy { Sharing(settings, keys, yourPlaces, heard, ownNames, areas, tours) }
    val sharedFiles: SharedFiles by lazy { SharedFiles(this) }
    val backups: Backups by lazy { Backups(safeStore, KeyCipher(keySource), sharing, photoBackup, wallClock, isComplete = { !safeStore.isIncomplete }, appName = getString(R.string.app_name), folderOf = ::backupFolder) }
    open fun backupFolder(address: String): BackupFolder = if (address == BackupPlan.OWN_FOLDER) OwnBackupFolder(ownBackupFolder) else AndroidBackupFolder(this, address)

    /** Android lets every app make a folder in the documents, without a permission. It stays when the app is removed. */
    val ownBackupFolder: File get() = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS), Backups.FOLDER)

    /** Its name, or null when the app may not go on using it after the next start of the phone. */
    open fun keepBackupFolder(address: String): String? = AndroidBackupFolder(this, address).run { if (keep()) title() else null }

    /** For Android's daily job. */
    suspend fun dailyBackup() = withContext(Dispatchers.IO) {
        val before = backups.plan.value.problem
        val problem = backups.backUpIfDue()
        // Also when it is not due, because photos can be left from the last time.
        if (problem == null) photoWork.run()
        (problem ?: backups.plan.value.problem?.takeIf { it.isOfPhotos })
            // The same broken photo is no news every day. The start screen still says it.
            ?.takeUnless { it == BackupProblem.PhotosNotReadable && it == before }
            ?.let(notice::onBackupFailed)
        if (photoWork.state.value.waitsForWifi) PhotoJob.schedule(this@WikAiWalkApplication, needsWifi = true)
    }

    val addressCheck: AddressCheck by lazy { AddressCheck(http, files) }
    val wikipedia by lazy { WikipediaClient(AreaHttp(http, areas, clock, network::isConnected)) }

    /** What the user has saved for a walk without internet. */
    val areas: SavedAreas by lazy { SavedAreas(File(filesDir, "areas"), wallClock) }
    val areaFinder: AreaFinder by lazy { AreaFinder(country, wallClock) { settings.effective.value } }
    val areaExtras: AreaExtras by lazy {
        object : AreaExtras {
            override fun starred() = yourPlaces.places.value.filter { it.isStarred }.map { it.article }
            override fun withStory(articles: List<Article>) = stories.saved(articles)

            // Two stories that are saved at the same time would lose one of them.
            override fun tell(article: Article, isNew: Boolean, paragraphs: suspend () -> List<String>) = stories.tell(article, isNew, paragraphs).flowOn(background)
            override suspend fun sights(latitude: Double, longitude: Double): List<Sight> {
                val key = withContext(background) { keys.key(AiService.Geoapify.name, null) } ?: throw AiException(AiProblem.NoKey)
                return geoapify.nearby(latitude, longitude, key)
            }
        }
    }
    val areaWork: AreaWork by lazy {
        AreaWork(this, areas, { AreaSaver(areas, http, files, areaFinder, translator, areaExtras, wallClock) { settings.effective.value } }, network, scope, notice::onAreaOld) { settings.effective.value }
    }

    private val nearbyArticles by lazy {
        NearbyArticles(wikipedia, safeStore, clock, wallClock, country, network::isConnected, { areas.articlesAt(it.latitude, it.longitude, WikipediaClient.SEARCH_RADIUS_METERS.toDouble()) }, isWatched = notice::isAppVisible) { settings.effective.value }
    }

    val geoapify: GeoapifyClient by lazy { GeoapifyClient(http, usage.credits, usage.allowance(AiService.Geoapify), wallClock) }
    val openingHours: OpeningHours by lazy {
        OpeningHours(geoapify, safeStore, wallClock, background, areas::sightOf) { keys.key(AiService.Geoapify.name, null) }
    }
    val emergencyCountries: EmergencyCountries by lazy { EmergencyCountries(country, safeStore, wallClock) }
    val nearbyAmenities: NearbyAmenities by lazy { NearbyAmenities(geoapify, OwnCountry(geoapify, safeStore, country), safeStore, wallClock, background) { keys.key(AiService.Geoapify.name, null) } }
    open val nameReader: NameReader by lazy { MlKitNameReader() }
    open val translator: Translator by lazy { MlKitTranslator() }
    val translations: Translations by lazy { Translations(translator, network, scope) { settings.effective.value.language } }
    val tappedPlaces: TappedPlaces by lazy { TappedPlaces(geoapify, background) { keys.key(AiService.Geoapify.name, null) } }
    private fun sightsInArea(position: Position): List<Sight>? =
        areas.sightsAt(position.latitude, position.longitude, GeoapifyClient.RADIUS_METERS.toDouble())

    private val nearbySights by lazy {
        NearbySights(geoapify, safeStore, clock, wallClock, network::isConnected, ::sightsInArea) {
            if (settings.user.value.global.showsSmallSights && isOn(AiService.Geoapify)) withContext(background) { keys.key(AiService.Geoapify.name, null) } else null
        }
    }

    val narrator: PlayerNarrator by lazy {
        PlayerNarrator(this, voice, File(cacheDir, "voice"), scope, ::voiceFor, { ownNames.names.value.of(it) }) { article ->
            article.thumbnailUrl()?.let { images.get(it) }
        }.also { narrator -> scope.launch { settings.effective.collect { narrator.onVoiceChanged() } } }
    }

    val voiceSamples: VoiceSamples by lazy { VoiceSamples(this, voice, File(cacheDir, "sample")) }

    val stories: AiStories by lazy {
        AiStories(
            { modelOf(settings.effective.value.aiService) }, keys, safeStore, settings,
            quickModel = { modelOf(settings.effective.value.aiService, isQuick = true) },
            photoModel = { modelOf(settings.effective.value.aiService, isForPhotos = true) },
            kept = areas::stories,
            isConnected = network::isConnected,
        )
    }

    val travelGuides: TravelGuideFinder by lazy { TravelGuideFinder(WikipediaClient(http), safeStore, wallClock, background) { settings.effective.value } }
    val countryGuide: CountryGuide by lazy { CountryGuide(CountrySources(http), stories, safeStore, wallClock, scope, background, network::isConnected) { settings.user.value.global.countryRenewal } }

    val tavily: TavilyClient by lazy { TavilyClient(http, usage.searches, usage.allowance(AiService.Tavily)) }
    val liveAccounts: LiveAccounts by lazy {
        LiveAccounts(mapOf(AiService.DeepSeek to DeepSeekAccount(http), AiService.Tavily to tavily), ::isOn) {
            withContext(background) { keys.key(it.name, null) }
        }
    }
    private val deepSeekSearch by lazy { DeepSeekSearch(http, usage.ai(AiService.DeepSeek).costs, usage.allowance(AiService.DeepSeek)) }
    val placeNames: PlaceNames by lazy { PlaceNames(http) }
    private fun webSearch(): WebSearch =
        if (settings.user.value.global.searchService == AiService.DeepSeek) deepSeekSearch else tavily

    val webFacts: WebFacts by lazy { WebFacts(::webSearch, placeNames, stories, keys, safeStore, settings, wallClock, background, moreArticles) }

    private val moreArticles by lazy { MoreArticles(wikipedia, country) { settings.effective.value } }

    val placeGuide: PlaceGuide by lazy { PlaceGuide(webFacts, stories) }

    val questions: Questions by lazy {
        val answers = PlayerNarrator(this, voice, File(cacheDir, "answers"), scope, ::voiceFor)
        scope.launch { settings.effective.collect { answers.setSound(it.sound) } }
        Questions(storyTeller, stories, answers, scope, background, current = { webFacts.lines(it) + placeGuide.lines(it) }, search = webFacts, more = moreArticles, guideWords, { tour.state.value.phase }, isAsking, { settings.user.value.global.askWaits }) { story ->
            StoryTeller(
                articleTexts,
                stories,
                topicNarrator,
                clock,
                scope,
                background,
                readsPlainArticle = { settings.effective.value.readsPlainArticle },
                ready = story,
                translation = { translations.of(it.language) },
                profile = { settings.user.value.chosen.id },
            ).also(::noteProblems)
        }
    }

    /** For other articles that came up in an answer. The story of the place keeps its own place meanwhile. */
    val topicNarrator: PlayerNarrator by lazy {
        PlayerNarrator(this, voice, File(cacheDir, "topics"), scope, ::voiceFor).also { narrator ->
            scope.launch {
                settings.effective.collect {
                    narrator.setSound(it.sound)
                    narrator.onVoiceChanged()
                }
            }
        }
    }

    /** While nobody looks at the app. */
    private fun noteProblems(teller: StoryTeller) {
        scope.launch {
            teller.ai.distinctUntilChangedBy { it.problem to it.isNews }.collect { ai ->
                ai.problem?.takeIf { ai.isNews }?.let { notice.onProblem(it, ai, settings.effective.value.readsPlainArticle) }
            }
        }
        scope.launch { teller.state.collect { if (it is StoryState.Failed) notice.onStoryFailed(it) } }
    }

    /** One for all, because it keeps its texts in one file. */
    private val articleTexts by lazy { ArticleTexts(wikipedia, safeStore) { settings.effective.value } }

    val storyTeller: StoryTeller by lazy {
        StoryTeller(
            articleTexts,
            stories,
            narrator,
            clock,
            scope,
            background,
            readsPlainArticle = { settings.effective.value.readsPlainArticle },
            search = webFacts::search,
            ready = webFacts::story,
            translation = { translations.of(it.language) },
            profile = { settings.user.value.chosen.id },
        ).also { teller ->
            noteProblems(teller)
            scope.launch {
                // Only what the user can hear. It writes a file.
                combine(teller.whole, teller.state) { story, state -> story.takeIf { state is StoryState.Speaking || state is StoryState.Paused || state is StoryState.Finished } }
                    .distinctUntilChanged().collect { story -> if (story != null) withContext(background) { toldStories.keep(story) } }
            }
            scope.launch {
                teller.state.collect {
                    // On a saved walk, the time of a place is that of the tap.
                    if (it is StoryState.Preparing) way.onTap(it.article)
                    if (it !is StoryState.Speaking) return@collect
                    // The tour says it at the end, because a place that is skipped doesn't count.
                    if (tour.state.value.isOn && !it.article.isOffMap) return@collect
                    way.onHeard(it.article)
                    // Writes hundreds of places into a file, so never on the thread that draws.
                    noteHeard(it.article)
                }
            }
        }
    }

    /** So that the guide can tell them once more on a postcard. */
    val toldStories: ToldStories by lazy { ToldStories(safeStore) }

    /** For a postcard, with the voice of the user. */
    val storySound: StorySound by lazy { StorySound(voice, ::voiceFor, { soundOf(it)?.tuned(settings.effective.value.sound) }, File(cacheDir, "postcard/parts"), Dispatchers.IO) }

    private suspend fun noteHeard(article: Article) = withContext(background) {
        heard.add(article)
        yourPlaces.onHeard(article)
    }

    /** The field for a question is open. */
    val isAsking = MutableStateFlow(false)

    open val stepSource: StepSource by lazy { AndroidStepSource(this) }

    /** Android's permission. The activity keeps it up to date. */
    val mayCountSteps = MutableStateFlow(false)
    val tours: Tours by lazy { Tours(safeStore) }

    /** Use it on the main thread only, as the [tour]. */
    val way: WayRecorder by lazy {
        WayRecorder(
            surroundings.positions,
            stepSource,
            combine(settings.user, mayCountSteps) { user, isAllowed -> isAllowed && user.global.countsSteps == true }.distinctUntilChanged(),
            safeStore, tours, clock, wallClock, scope,
            townAt = { townNear(surroundings.lastArticles, it) },
            weatherAt = { placeWeather.at(it) },
        )
    }
    val distances: Distances get() = settings.user.value.global.distances ?: usualDistances

    /** What people use where the phone is from. */
    open val usualDistances: Distances get() = phoneDistances()

    private val guideWords by lazy { GuideWords(safeStore, { settings.effective.value.language }, { settings.effective.value.audience }, wishes = { settings.user.value.chosen.words }) { prompt, isGood -> stories.sumUp(prompt, isGood).text } }

    val guide: SpokenGuide by lazy {
        SpokenGuide(
            guideWords,
            narrator = { PlayerNarrator(this, voice, File(cacheDir, "guide"), scope, ::voiceFor) },
            { vibrator }, { settings.effective.value }, getString(R.string.tour_title),
        )
    }

    val tour: AutoTour by lazy {
        AutoTour(
            storyTeller,
            surroundings.walk,
            clock,
            scope,
            // Whoever has put the phone away with an open field asks nothing any more.
            isBusy = combine(questions.state, isAsking, notice.visible) { talk, isAsking, isVisible -> talk.phase != AnswerPhase.None || isAsking && isVisible },
            longestMinutes = { settings.effective.value.tourMinutes },
            addsMinutes = { settings.effective.value.tourAddsMinutes },
            guide, way,
            skyWatch,
        ) { article -> scope.launch { noteHeard(article) } }.also { tour ->
            // Long before the guide needs them.
            scope.launch { tour.state.map { it.isOn }.distinctUntilChanged().collect { if (it) guide.prepare() } }
        }
    }

    val placeSearch: PlaceSearch by lazy { PlaceSearch(wikipedia, clock, network::isConnected) { settings.effective.value } }
    val searchHistory: SearchHistory by lazy { SearchHistory(safeStore) }
    val lookAround: LookAround by lazy { LookAround(nearbyArticles, nearbySights, background, notice.visible) }
    val surroundings: Surroundings by lazy { Surroundings(locationSource, clock, nearbyArticles, nearbySights, scope, background) }
    open val vibrator: Vibrator by lazy { AndroidVibrator(this) }
    val nearSights: NearSights by lazy { NearSights(safeStore, wallClock) { settings.user.value.global.vibratesAgainAfterMinutes } }

    companion object {
        private const val LONGEST_WEATHER_WAIT_MILLIS = 8_000L

        /** Wikipedia wants every app to name itself and a contact. */
        const val USER_AGENT = "WikAiWalk/${BuildConfig.VERSION_NAME} (https://github.com/denisimmoos/WikAiWalk)"
    }
}
