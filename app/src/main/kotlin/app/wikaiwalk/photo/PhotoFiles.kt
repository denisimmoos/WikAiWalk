package app.wikaiwalk.photo

import android.content.ClipData
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.IntentSender
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.media.ExifInterface
import android.net.Uri
import android.os.Environment
import android.os.Process
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.provider.MediaStore.Images.Media
import android.util.Log
import android.webkit.MimeTypeMap
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.core.content.FileProvider
import androidx.core.net.toUri
import app.wikaiwalk.core.WallClock
import app.wikaiwalk.core.photo.NewPhoto
import app.wikaiwalk.core.photo.PhotoDate
import app.wikaiwalk.core.photo.PhotoGallery
import app.wikaiwalk.core.photo.Spot
import app.wikaiwalk.core.photo.galleryNumber
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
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

    /**
     * A copy for other apps, without anything that the camera has written into the photo, such as its position.
     * [share] is the time of this share, so that copies for an app that is still sending stay a while. Null when it is gone.
     */
    fun copy(address: String, share: Long, number: Int): Uri?

    /** The photo as a postcard with [text] below it, in the same folder as the copies. Null when it is gone or there is no space. */
    fun postcard(address: String, text: PostcardText, share: Long, number: Int): Uri?

    /** A [picture] that the app has drawn, for other apps. They show its [name]. */
    fun share(picture: Bitmap, share: Long, name: String): Uri?

    /** A place for a video beside the copies. Null when the phone can't make one. */
    fun forVideo(share: Long, number: Int): NewVideo?

    /** Only for photos taken with the app. False when it is still there. */
    fun delete(address: String): Boolean

    /** Whether Android can ask the user to delete this photo, which another app has made. Quick. */
    fun mayAskToDelete(address: String): Boolean

    /** Android's own question. With a yes, Android itself deletes these photos. Null when it can't ask. */
    fun deleteQuestion(addresses: List<String>): IntentSender?

    /** False when the photo was deleted, or the app may not open it any more. */
    fun isThere(address: String): Boolean
}

/** The [address] is for the app that gets it. */
class NewVideo(val file: File, val address: Uri)

class AndroidPhotoFiles(private val context: Context, private val clock: WallClock) : PhotoFiles, PhotoGallery {
    private val resolver = context.contentResolver
    private val file = File(context.cacheDir, "camera/photo.jpg")

    /** The number of the user of the phone. Android gives each one this many numbers for apps. */
    private val user = Process.myUid() / 100_000

    override fun forCamera(): Uri? = attempt("make a file for the camera") {
        file.parentFile?.mkdirs()
        // Never the photo before, in case that the camera writes nothing.
        file.writeBytes(ByteArray(0))
        FileProvider.getUriForFile(context, "${context.packageName}.files", file)
    }

    override fun keep(): NewPhoto? {
        val now = clock.epochMillis()
        val spot = attempt("read the position of a photo") { file.inputStream().use(::spotIn) }
        val kept = attempt("save a photo") {
            if (file.length() == 0L) throw IOException("The camera has written nothing")
            insert(now, "image/jpeg") { to -> file.inputStream().use { it.copyTo(to) } == file.length() }?.let { NewPhoto(it, now, isOwn = true, spot) }
        }
        attempt("clean up") { file.delete() }
        return kept
    }

    /** Its address, or null, and then nothing is left of it. */
    private fun insert(takenAtMillis: Long, type: String, isRestored: Boolean = false, write: (OutputStream) -> Boolean): String? = attempt("save a photo") {
        // An unfinished one is not shown to other apps.
        val values = ContentValues().apply {
            put(Media.DISPLAY_NAME, "WikAiWalk ${NAME.format(Instant.ofEpochMilli(takenAtMillis).atZone(ZoneId.systemDefault()))}.${endingOf(type)}")
            put(Media.MIME_TYPE, type)
            put(Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/WikAiWalk")
            put(Media.DATE_TAKEN, takenAtMillis)
            put(Media.IS_PENDING, 1)
        }
        val address = resolver.insert(Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), values) ?: throw IOException("No place in the gallery")
        val isThere = attempt("copy a photo") {
            if (resolver.openOutputStream(address)?.use(write) != true) throw IOException("Only a part of the photo was copied")
            if (isRestored && type == "image/jpeg") attempt("write the date of a photo") { giveDate(address, takenAtMillis) }
            resolver.update(address, ContentValues().apply { put(Media.IS_PENDING, 0) }, null, null)
        }
        if (isThere == null) {
            delete(address.toString())
            null
        } else {
            address.toString()
        }
    }

    /** A smaller copy has lost it, and then the gallery of the phone would show the photo as one of today. */
    private fun giveDate(address: Uri, takenAtMillis: Long) = resolver.openFileDescriptor(address, "rw")?.use {
        val notes = ExifInterface(it.fileDescriptor)
        if (notes.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL) == null) {
            notes.setAttribute(ExifInterface.TAG_DATETIME_ORIGINAL, PhotoDate.WRITTEN.format(Instant.ofEpochMilli(takenAtMillis).atZone(ZoneId.systemDefault())))
            notes.saveAttributes()
        }
    }

    private fun endingOf(type: String) = MimeTypeMap.getSingleton().getExtensionFromMimeType(type) ?: "jpg"

    override fun isThere(address: String): Boolean = attempt("look for a photo") { resolver.openFileDescriptor(address.toUri(), "r")?.use { true } } == true

    override fun bytes(address: String): Long? =
        attempt("measure a photo") { resolver.openFileDescriptor(address.toUri(), "r")?.use { it.statSize.takeIf { size -> size > 0 } } }

    override fun type(address: String): String = attempt("read the kind of a photo") { resolver.getType(address.toUri()) } ?: "image/jpeg"

    override fun open(address: String, isSmaller: Boolean): InputStream? =
        if (!isSmaller) attempt("open a photo") { resolver.openInputStream(address.toUri()) }
        else load(address, BACKUP_SIDE)?.let { picture -> attempt("make a photo smaller") { picture.asJpeg().inputStream() }.also { picture.recycle() } }

    override fun putBack(takenAtMillis: Long, type: String, write: (OutputStream) -> Boolean): String? = insert(takenAtMillis, type, isRestored = true, write)

    override fun hold(chosen: List<Uri>): List<NewPhoto> = chosen.mapNotNull { address ->
        attempt("keep a photo of the phone") {
            resolver.takePersistableUriPermission(address, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            val now = clock.epochMillis()
            val date = PhotoDate(writtenAt(address), galleryDate(address), fileDate(address)).best(now)
            NewPhoto(address.toString(), date ?: now, isOwn = false, spotIn(address), isUndated = date == null)
        }
    }

    /** Only there when the user lets the phone include it, see [PickPhoto]. A changed copy may have lost it, but not the original. */
    private fun spotIn(address: Uri): Spot? = sequenceOf(address, null).firstNotNullOfOrNull { given ->
        attempt("read the position of a photo") { resolver.openInputStream(given ?: MediaStore.setRequireOriginal(address))?.use(::spotIn) }
    }

    private fun spotIn(photo: InputStream): Spot? {
        val found = FloatArray(2)
        return if (ExifInterface(photo).getLatLong(found)) Spot.of(found[0].toDouble(), found[1].toDouble()) else null
    }

    private fun galleryDate(address: Uri): Long? = number(address, MediaStore.MediaColumns.DATE_TAKEN)

    /** The gallery counts it in seconds, a list of files in milliseconds. */
    private fun fileDate(address: Uri): Long? =
        number(address, DocumentsContract.Document.COLUMN_LAST_MODIFIED) ?: number(address, MediaStore.MediaColumns.DATE_MODIFIED)?.let { it * 1000 }

    /** Each one by itself, because not every list of photos knows all of them, and some then refuse the whole question. */
    private fun number(address: Uri, column: String): Long? = attempt("read the date of a photo") {
        resolver.query(address, arrayOf(column), null, null, null)?.use { found ->
            // Some answer with other columns than those asked for.
            val index = found.getColumnIndex(column)
            if (index >= 0 && found.moveToFirst() && !found.isNull(index)) found.getLong(index).takeIf { it > 0 } else null
        }
    }

    /** By the camera, or else by the scanner or the app that has made the picture. */
    private fun writtenAt(address: Uri): Long? = attempt("read the date in a photo") {
        resolver.openInputStream(address)?.use { stream ->
            val notes = ExifInterface(stream)
            WRITTEN_IN.firstNotNullOfOrNull { (date, offset) -> PhotoDate.written(notes.getAttribute(date), notes.getAttribute(offset), ZoneId.systemDefault()) }
        }
    }

    override fun load(address: String, side: Int): Bitmap? = attempt("open a photo") {
        ImageDecoder.decodeBitmap(ImageDecoder.createSource(resolver, address.toUri())) { decoder, info, _ ->
            val longest = maxOf(info.size.width, info.size.height)
            if (longest > side) decoder.setTargetSize((info.size.width * side / longest).coerceAtLeast(1), (info.size.height * side / longest).coerceAtLeast(1))
            // Otherwise its points can't be read again to make a small file of it.
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        }
    }

    override fun copy(address: String, share: Long, number: Int): Uri? {
        val picture = load(address, SHARED_SIDE) ?: return null
        return write(picture, share, "WikAiWalk-$number.jpg").also { picture.recycle() }
    }

    override fun postcard(address: String, text: PostcardText, share: Long, number: Int): Uri? {
        val photo = load(address, PostcardDrawing.PHOTO_SIDE) ?: return null
        val card = attempt("draw a postcard") { PostcardDrawing(context).draw(photo, text) }
        photo.recycle()
        return card?.let { write(it, share, "WikAiWalk-postcard-$number.jpg") }.also { card?.recycle() }
    }

    override fun share(picture: Bitmap, share: Long, name: String): Uri? = write(picture, share, "$name.jpg")

    /** For other apps. */
    private fun write(picture: Bitmap, share: Long, name: String): Uri? {
        return attempt("write a picture to share") {
            val copy = newCopy(share, name)
            val isWritten = copy.outputStream().use { picture.compress(Bitmap.CompressFormat.JPEG, 92, it) }
            if (!isWritten) throw IOException("The photo can't be written")
            FileProvider.getUriForFile(context, "${context.packageName}.files", copy)
        }
    }

    override fun forVideo(share: Long, number: Int): NewVideo? = attempt("make a file for a video") {
        val file = newCopy(share, "WikAiWalk-$number.mp4")
        NewVideo(file, FileProvider.getUriForFile(context, "${context.packageName}.files", file))
    }

    private fun newCopy(share: Long, name: String): File {
        val shares = File(context.cacheDir, "photos")
        attempt("remove old copies") {
            shares.listFiles()?.filter { share - (it.name.toLongOrNull() ?: 0) !in 0..KEPT_MILLIS }?.forEach { it.deleteRecursively() }
        }
        return File(shares, "$share/$name").also { it.parentFile?.mkdirs() }
    }

    override fun delete(address: String): Boolean = attempt("delete a photo") {
        // Zero means that the user has already deleted it somewhere else.
        resolver.delete(address.toUri(), null, null)
        true
    } == true

    override fun mayAskToDelete(address: String): Boolean = numberOf(address) != null

    override fun deleteQuestion(addresses: List<String>): IntentSender? = attempt("ask to delete photos") {
        val images = Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
        val wanted = addresses.map { ContentUris.withAppendedId(images, numberOf(it) ?: throw IOException("Not in the gallery")) }
        MediaStore.createDeleteRequest(resolver, wanted).intentSender
    }

    private fun numberOf(address: String): Long? = galleryNumber(address, user)

    /** Camera, gallery and photo picker are other apps, which may throw whatever they like. */
    private fun <T : Any> attempt(what: String, how: () -> T?): T? = try {
        how()
    } catch (e: Exception) {
        Log.w("PhotoFiles", "Can't $what", e)
        null
    } catch (e: OutOfMemoryError) {
        // A photo can be larger than what is free.
        Log.w("PhotoFiles", "Can't $what", e)
        null
    }

    companion object {
        /** Twelve million points, as most cameras of phones take them. */
        private const val SHARED_SIDE = 4096
        /** Sharp on every phone, also when the user looks closer. */
        private const val BACKUP_SIDE = 2048
        private const val KEPT_MILLIS = 60 * 60_000L

        /** Opens the share menu of the phone. So many of the [copies] are [videos]. */
        fun shareIntent(copies: List<Uri>, text: String? = null, videos: Int = 0): Intent {
            val share = if (copies.size == 1) Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, copies.single())
            else Intent(Intent.ACTION_SEND_MULTIPLE).putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(copies))
            // Only for one picture. Of several, some apps drop the text, and others repeat it below each.
            if (text != null && copies.size == 1) share.putExtra(Intent.EXTRA_TEXT, text)
            // Shows small pictures in the menu, and lets the chosen app read the copies.
            share.clipData = ClipData.newRawUri(null, copies.first()).apply { copies.drop(1).forEach { addItem(ClipData.Item(it)) } }
            val type = when (videos) {
                0 -> "image/jpeg"
                copies.size -> "video/mp4"
                // Android has no other word for pictures and videos together.
                else -> "*/*"
            }
            return Intent.createChooser(share.setType(type).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), null)
        }

        /** Where a photo has its date, the best first, each with its distance from UTC. */
        private val WRITTEN_IN = listOf(
            ExifInterface.TAG_DATETIME_ORIGINAL to ExifInterface.TAG_OFFSET_TIME_ORIGINAL,
            ExifInterface.TAG_DATETIME_DIGITIZED to ExifInterface.TAG_OFFSET_TIME_DIGITIZED,
            ExifInterface.TAG_DATETIME to ExifInterface.TAG_OFFSET_TIME,
        )

        private val NAME: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH.mm.ss")
    }
}

/**
 * The photo picker of the phone. It has a switch with which the user can include where the photo was taken.
 * Older pickers don't know it, and leave the position out.
 */
class PickPhoto : PickVisualMedia() {
    override fun createIntent(context: Context, input: PickVisualMediaRequest): Intent =
        super.createIntent(context, input).putExtra(WITH_POSITION, true)

    private companion object {
        /** MediaStore.EXTRA_REQUEST_LOCATION_METADATA_ACCESS, which is newer than the Android that the app is built with. */
        const val WITH_POSITION = "android.provider.extra.REQUEST_LOCATION_METADATA_ACCESS"
    }
}

/** Only what is to be seen. Position, time and the name of the phone don't come along. */
fun Bitmap.asJpeg(): ByteArray = ByteArrayOutputStream().also { compress(Bitmap.CompressFormat.JPEG, 85, it) }.toByteArray()
