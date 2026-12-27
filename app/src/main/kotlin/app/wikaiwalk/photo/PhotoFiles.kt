package app.wikaiwalk.photo

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import android.provider.MediaStore.Images.Media
import android.util.Log
import androidx.core.content.FileProvider
import androidx.core.net.toUri
import app.wikaiwalk.core.WallClock
import app.wikaiwalk.core.photo.NewPhoto
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** The camera and the gallery of the phone. Nothing here throws. Call all but [forCamera] in the background. */
interface PhotoFiles {
    /** An empty file for the camera app. Null when the phone can't make one. */
    fun forCamera(): Uri?

    /** Puts what the camera app has written there into the gallery of the phone. Null when that isn't possible. */
    fun keep(): NewPhoto?

    /** Photos that the user has chosen on the phone. From now on, the app may always open them. */
    fun hold(chosen: List<Uri>): List<NewPhoto>

    /** As the user has held the phone, and not much larger than [side] at its longer side. Null when it is gone. */
    fun load(address: String, side: Int): Bitmap?

    /** Only for photos taken with the app. False when it is still there. */
    fun delete(address: String): Boolean
}

class AndroidPhotoFiles(private val context: Context, private val clock: WallClock) : PhotoFiles {
    private val resolver = context.contentResolver
    private val file = File(context.cacheDir, "camera/photo.jpg")

    override fun forCamera(): Uri? = attempt("make a file for the camera") {
        file.parentFile?.mkdirs()
        // Never the photo before, in case that the camera writes nothing.
        file.writeBytes(ByteArray(0))
        FileProvider.getUriForFile(context, "${context.packageName}.files", file)
    }

    override fun keep(): NewPhoto? {
        val now = clock.epochMillis()
        val kept = attempt("save a photo") {
            if (file.length() == 0L) throw IOException("The camera has written nothing")
            // An unfinished one is not shown to other apps.
            val values = ContentValues().apply {
                put(Media.DISPLAY_NAME, "WikAiWalk ${NAME.format(Instant.ofEpochMilli(now).atZone(ZoneId.systemDefault()))}.jpg")
                put(Media.MIME_TYPE, "image/jpeg")
                put(Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/WikAiWalk")
                put(Media.IS_PENDING, 1)
            }
            val address = resolver.insert(Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), values) ?: throw IOException("No place in the gallery")
            val isThere = attempt("copy a photo") {
                val copied = resolver.openOutputStream(address)?.use { to -> file.inputStream().use { it.copyTo(to) } }
                if (copied != file.length()) throw IOException("Only a part of the photo was copied")
                resolver.update(address, ContentValues().apply { put(Media.IS_PENDING, 0) }, null, null)
            }
            if (isThere == null) {
                delete(address.toString())
                null
            } else {
                NewPhoto(address.toString(), now, isOwn = true)
            }
        }
        attempt("clean up") { file.delete() }
        return kept
    }

    override fun hold(chosen: List<Uri>): List<NewPhoto> = chosen.mapNotNull { address ->
        attempt("keep a photo of the phone") {
            resolver.takePersistableUriPermission(address, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            NewPhoto(address.toString(), takenAt(address) ?: clock.epochMillis(), isOwn = false)
        }
    }

    /** Not every list of photos knows it. */
    private fun takenAt(address: Uri): Long? = attempt("read the date of a photo") {
        resolver.query(address, arrayOf(MediaStore.MediaColumns.DATE_TAKEN), null, null, null)
            ?.use { if (it.moveToFirst() && !it.isNull(0)) it.getLong(0).takeIf { taken -> taken > 0 } else null }
    }

    override fun load(address: String, side: Int): Bitmap? = attempt("open a photo") {
        ImageDecoder.decodeBitmap(ImageDecoder.createSource(resolver, address.toUri())) { decoder, info, _ ->
            val longest = maxOf(info.size.width, info.size.height)
            if (longest > side) decoder.setTargetSize((info.size.width * side / longest).coerceAtLeast(1), (info.size.height * side / longest).coerceAtLeast(1))
            // Otherwise its points can't be read again to make a small file of it.
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        }
    }

    override fun delete(address: String): Boolean = attempt("delete a photo") {
        // Zero means that the user has already deleted it somewhere else.
        resolver.delete(address.toUri(), null, null)
        true
    } == true

    /** Camera, gallery and photo picker are other apps, which may throw whatever they like. */
    private fun <T : Any> attempt(what: String, how: () -> T?): T? = try {
        how()
    } catch (e: Exception) {
        Log.w("PhotoFiles", "Can't $what", e)
        null
    }

    private companion object {
        val NAME: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH.mm.ss")
    }
}

/** Only what is to be seen. Position, time and the name of the phone don't come along. */
fun Bitmap.asJpeg(): ByteArray = ByteArrayOutputStream().also { compress(Bitmap.CompressFormat.JPEG, 85, it) }.toByteArray()
