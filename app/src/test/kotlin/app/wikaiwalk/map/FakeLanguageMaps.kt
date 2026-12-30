package app.wikaiwalk.map

import android.content.Context
import android.graphics.Bitmap
import android.view.View
import app.wikaiwalk.core.map.MapView
import app.wikaiwalk.core.map.NamedSpot
import app.wikaiwalk.core.map.Point
import kotlinx.coroutines.flow.MutableStateFlow

/** Draws nothing, but remembers what it should show. */
class FakeLanguageMaps : LanguageMaps {
    override val isMissing = MutableStateFlow(false)

    /** Most tests look at the map of pictures, as phones do that can only draw that one. */
    var isPossible = false

    /** The one that is open now. */
    var opened: Drawn? = null
        private set

    /** What has a name, wherever the user taps. */
    var spots = emptyList<NamedSpot>()

    override fun open(context: Context): DrawnMap? = if (isPossible) Drawn(context).also { opened = it } else null

    override suspend fun picture(context: Context, style: String, view: MapView, width: Int, height: Int, density: Float): Bitmap? = null

    inner class Drawn(context: Context) : DrawnMap {
        override val view = View(context)
        var style: String? = null
            private set
        var place: MapView? = null
            private set
        var isRunning = false
            private set

        override fun show(style: String) {
            this.style = style
        }

        override fun moveTo(view: MapView) {
            place = view
        }

        override fun spotsAt(tap: Point, reach: Double) = spots.map { if (it.point == null) it else it.copy(point = tap) }

        override fun start() {
            isRunning = true
        }

        override fun stop() {
            isRunning = false
        }

        override fun close() {
            if (opened === this) opened = null
        }
    }
}
