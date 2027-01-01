package app.wikaiwalk

import app.wikaiwalk.core.ai.FakeNetworkSource
import app.wikaiwalk.core.ai.FakeStoryModel
import app.wikaiwalk.core.ai.MemoryKeySource
import app.wikaiwalk.core.legal.FakeReportSender
import app.wikaiwalk.core.legal.Provider
import app.wikaiwalk.core.legal.ReportForm
import app.wikaiwalk.core.location.Distances
import app.wikaiwalk.core.location.FakeCompass
import app.wikaiwalk.core.map.FakeFileSource
import app.wikaiwalk.core.map.Point
import app.wikaiwalk.core.map.ReadWord
import app.wikaiwalk.core.photo.FakePhotoGallery
import app.wikaiwalk.core.photo.FakeSoundPlayer
import app.wikaiwalk.core.photo.FakeSoundRecorder
import app.wikaiwalk.core.photo.FakeSoundWorkshop
import app.wikaiwalk.core.settings.storeOfEarlierVersion
import app.wikaiwalk.core.share.BackupPlan
import app.wikaiwalk.core.share.FakeBackupFolder
import app.wikaiwalk.core.translate.FakeTranslator
import app.wikaiwalk.core.walk.FakeSteps
import app.wikaiwalk.core.walk.FakeVibrator
import app.wikaiwalk.core.wiki.FakeCountrySource
import app.wikaiwalk.core.wiki.FakeHttpClient
import app.wikaiwalk.map.FakeLanguageMaps
import app.wikaiwalk.map.NameReader
import app.wikaiwalk.photo.FakePhotoFiles
import app.wikaiwalk.voice.SilentVoice

/** The real app, but without internet and voice, and with the profiles of an earlier version. */
open class TestApplication : WikAiWalkApplication() {
    override var showsOpening = false

    /** The first page has its own test. */
    protected open val hasConsent = true
    override val provider: Provider? = null
    override val reportForm: ReportForm? = null
    override val reportSender = FakeReportSender()

    override fun onCreate() {
        super.onCreate()
        if (hasConsent) consent.give()
    }

    override val http = FakeHttpClient()
    override val files = FakeFileSource()
    override val phoneVoice = SilentVoice()
    override val store = storeOfEarlierVersion()

    /** Most tests look right after a tap at what is saved. */
    override fun soon(work: () -> Unit) = work()
    protected fun reallySoon(work: () -> Unit) = super.soon(work)
    override val keySource = MemoryKeySource()
    override val storyModel = FakeStoryModel()
    public override val quickModel = FakeStoryModel().apply { refusesGuideLines = true }
    override val compass = FakeCompass()
    override val network = FakeNetworkSource()
    override val photoFiles = FakePhotoFiles()
    override val soundRecorder = FakeSoundRecorder()
    override val soundPlayer = FakeSoundPlayer()
    override val soundWorkshop = FakeSoundWorkshop()
    override val photoGallery = FakePhotoGallery()
    override val country = FakeCountrySource("US")

    /** What is written right under the finger. */
    @Volatile
    var nameOnMap: String? = null
    override val nameReader = NameReader { picture ->
        listOfNotNull(nameOnMap?.let { ReadWord(it, Point(picture.width / 2.0, picture.height / 2.0), 100.0, 30.0) })
    }
    override val stepSource = FakeSteps()
    override val usualDistances = Distances.Kilometres
    override val languageMaps = FakeLanguageMaps()
    public override val translator = FakeTranslator()
    override val vibrator = FakeVibrator()
    override fun phoneLanguage() = "en"
    val backupFolder = FakeBackupFolder()

    /** The one that the app makes by itself. */
    val ownFolder = FakeBackupFolder()
    override fun backupFolder(address: String) = if (address == BackupPlan.OWN_FOLDER) ownFolder else backupFolder
    override fun keepBackupFolder(address: String) = "Documents"
}
