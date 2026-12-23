package app.wikaiwalk

import android.app.Application
import android.os.SystemClock
import app.wikaiwalk.core.Clock
import app.wikaiwalk.core.WallClock
import app.wikaiwalk.core.location.LocationSource
import app.wikaiwalk.core.settings.Settings
import app.wikaiwalk.core.storage.TextStore
import app.wikaiwalk.core.tour.Surroundings
import app.wikaiwalk.core.tour.Tour
import app.wikaiwalk.core.tour.TourMemory
import app.wikaiwalk.core.tour.WalkLog
import app.wikaiwalk.core.voice.StoryTeller
import app.wikaiwalk.core.voice.Voice
import app.wikaiwalk.core.wiki.ArticleTexts
import app.wikaiwalk.core.wiki.HttpClient
import app.wikaiwalk.core.wiki.NearbyArticles
import app.wikaiwalk.core.wiki.WikipediaClient
import app.wikaiwalk.location.AndroidLocationSource
import app.wikaiwalk.log.WalkLogFile
import app.wikaiwalk.storage.FileTextStore
import app.wikaiwalk.voice.AndroidVoice
import app.wikaiwalk.voice.PlayerNarrator
import app.wikaiwalk.wiki.AndroidHttpClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import java.io.File
import java.util.Locale

/** Holds the outside services. Tests replace them with fakes. */
open class WikAiWalkApplication : Application() {
    open val clock: Clock = Clock { SystemClock.elapsedRealtime() }
    open val wallClock: WallClock = WallClock { System.currentTimeMillis() }
    open val locationSource: LocationSource by lazy { AndroidLocationSource(this) }
    open val http: HttpClient by lazy { AndroidHttpClient(USER_AGENT) }
    open val store: TextStore by lazy { FileTextStore(filesDir) }

    open val voice: Voice by lazy { AndroidVoice(this) }

    /** Kept in memory until step 8. The language is that of the phone, until profiles bring their own. */
    val settings: MutableStateFlow<Settings> by lazy { MutableStateFlow(startSettings()) }

    protected open fun startSettings(): Settings =
        Settings(language = Locale.getDefault().toLanguageTag().substringBefore('-'))

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    /** One thing at a time, so that saved files are never written twice at once. */
    private val background = Dispatchers.Default.limitedParallelism(1)
    private val wikipedia by lazy { WikipediaClient(http) }

    private val nearbyArticles by lazy {
        NearbyArticles(wikipedia, store, clock, wallClock) { settings.value }
    }

    val narrator: PlayerNarrator by lazy { PlayerNarrator(this, voice, File(cacheDir, "voice"), scope) }

    val storyTeller: StoryTeller by lazy {
        StoryTeller(ArticleTexts(wikipedia, store) { settings.value }, narrator, scope, background)
    }

    val surroundings: Surroundings by lazy { Surroundings(locationSource, clock, nearbyArticles, scope, background) }

    val walkLogFile: WalkLogFile by lazy { WalkLogFile(this) }

    val tour: Tour by lazy { 
        Tour(
            surroundings,
            storyTeller,
            TourMemory(store, wallClock),
            WalkLog(walkLogFile, clock, wallClock),
            clock,
            { settings.value },
            scope,
        )
    }

    companion object {
        /** Wikipedia wants every app to name itself and a contact. */
        const val USER_AGENT = "WikAiWalk/${BuildConfig.VERSION_NAME} (https://github.com/denisimmoos/WikAiWalk)"
    }
}
