package app.wikaiwalk

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.wikaiwalk.core.ai.AiService

/** What every group of pages gets from the activity. It only draws and passes on, and the view models keep what must stay. */
internal abstract class Pages(protected val activity: MainActivity) {
    protected val app get() = activity.app
    protected val model get() = activity.model
    protected val map get() = activity.map
    protected val heard get() = activity.heard
    protected val voices get() = activity.voices
    protected val options get() = activity.options
    protected val reports get() = activity.reports
    protected val areas get() = activity.areas
    protected val sharing get() = activity.sharing
    protected val photos get() = activity.photos
    protected val placeCards get() = activity.placeCards
    protected val sounds get() = activity.sounds
    protected val objects get() = activity.objects
    protected val apps get() = activity.apps
    protected val stories get() = activity.stories

    protected fun keysOf(service: AiService) = activity.keysOf(service)

    @Composable
    protected fun hasKey(service: AiService): Boolean {
        val keys by keysOf(service).state.collectAsStateWithLifecycle()
        return keys.statuses.isNotEmpty()
    }
}
