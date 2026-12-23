package app.wikaiwalk

import android.app.Application
import android.os.SystemClock
import app.wikaiwalk.core.Clock
import app.wikaiwalk.core.WallClock
import app.wikaiwalk.core.location.LocationSource
import app.wikaiwalk.core.settings.Settings
import app.wikaiwalk.core.storage.TextStore
import app.wikaiwalk.core.wiki.HttpClient
import app.wikaiwalk.core.wiki.NearbyArticles
import app.wikaiwalk.core.wiki.WikipediaClient
import app.wikaiwalk.location.AndroidLocationSource
import app.wikaiwalk.storage.FileTextStore
import app.wikaiwalk.wiki.AndroidHttpClient
import java.util.Locale

/** Holds the outside services. Tests replace them with fakes. */
open class WikAiWalkApplication : Application() {
    open val clock: Clock = Clock { SystemClock.elapsedRealtime() }
    open val wallClock: WallClock = WallClock { System.currentTimeMillis() }
    open val locationSource: LocationSource by lazy { AndroidLocationSource(this) }
    open val http: HttpClient by lazy { AndroidHttpClient(USER_AGENT) }
    open val store: TextStore by lazy { FileTextStore(filesDir) }

    /** The language of the phone, until profiles bring their own. */
    open fun settings(): Settings = Settings(language = Locale.getDefault().toLanguageTag().substringBefore('-'))

    val nearbyArticles: NearbyArticles by lazy {
        NearbyArticles(WikipediaClient(http), store, clock, wallClock, ::settings)
    }

    companion object {
        /** Wikipedia wants every app to name itself and a contact. */
        const val USER_AGENT = "WikAiWalk/${BuildConfig.VERSION_NAME} (https://github.com/denisimmoos/WikAiWalk)"
    }
}
