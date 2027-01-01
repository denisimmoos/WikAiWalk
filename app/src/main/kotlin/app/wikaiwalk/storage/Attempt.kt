package app.wikaiwalk.storage

import android.util.Log

/** What [how] gives, or null. Camera, gallery, folders and clouds are other apps, which may throw whatever they like. [what] is for the log. */
internal inline fun <T : Any> attempt(tag: String, what: String, how: () -> T?): T? = try {
    how()
} catch (e: Exception) {
    Log.w(tag, "Can't $what", e)
    null
} catch (e: OutOfMemoryError) {
    // A photo can be larger than what is free.
    Log.w(tag, "Can't $what", e)
    null
}
