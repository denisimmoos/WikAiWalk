package app.wikaiwalk

import android.app.Application
import android.os.SystemClock
import app.wikaiwalk.core.Clock
import app.wikaiwalk.core.location.LocationSource
import app.wikaiwalk.location.AndroidLocationSource

/** Holds the outside services. Tests replace them with fakes. */
open class WikAiWalkApplication : Application() {
    open val clock: Clock = Clock { SystemClock.elapsedRealtime() }
    open val locationSource: LocationSource by lazy { AndroidLocationSource(this) }
}
