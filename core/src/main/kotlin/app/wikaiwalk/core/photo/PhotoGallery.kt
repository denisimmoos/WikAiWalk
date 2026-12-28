package app.wikaiwalk.core.photo

import java.io.InputStream
import java.io.OutputStream

/** The gallery of the phone, as the backup needs it. Nothing here throws, and it is slow. */
interface PhotoGallery {
    /** False when the photo was deleted, or the app may not open it any more. */
    fun isThere(address: String): Boolean

    /** Null when the phone doesn't know it. */
    fun bytes(address: String): Long?

    /** What kind of picture it is, for example "image/jpeg". */
    fun type(address: String): String

    /** As it is, or in a [smaller][isSmaller] size, which is always a JPEG. Null when it is gone. */
    fun open(address: String, isSmaller: Boolean): InputStream?

    /**
     * A new photo in the album of the app. Its address, or null when that isn't possible or [write] says false, and
     * then nothing is left of it.
     */
    fun putBack(takenAtMillis: Long, type: String, write: (OutputStream) -> Boolean): String?
}
