package app.wikaiwalk.photo

import android.util.Log
import kotlinx.coroutines.CancellationException

/** False when a picture can't be made, because it needs more memory than there is, or the phone can't draw or read something. */
internal suspend fun canDraw(tag: String, what: suspend () -> Unit): Boolean = try {
    what()
    true
} catch (e: CancellationException) {
    throw e
} catch (e: RuntimeException) {
    Log.w(tag, "The postcard can't be made", e)
    false
} catch (e: OutOfMemoryError) {
    Log.w(tag, "The postcard can't be made", e)
    false
}
