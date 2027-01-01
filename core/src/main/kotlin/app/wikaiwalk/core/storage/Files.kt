package app.wikaiwalk.core.storage

import java.io.IOException

/** What [how] gives, or null when the phone is full, the file is gone or Android doesn't allow it. */
internal fun <T : Any> tryFile(how: () -> T?): T? = try {
    how()
} catch (_: IOException) {
    null
} catch (_: SecurityException) {
    null
}
