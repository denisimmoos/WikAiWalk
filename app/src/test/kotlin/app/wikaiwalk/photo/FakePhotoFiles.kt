package app.wikaiwalk.photo

import android.app.PendingIntent
import android.content.Intent
import android.content.IntentSender
import android.graphics.Bitmap
import android.net.Uri
import androidx.core.graphics.createBitmap
import androidx.core.net.toUri
import androidx.test.core.app.ApplicationProvider
import app.wikaiwalk.core.photo.NewPhoto
import app.wikaiwalk.core.photo.Spot
import app.wikaiwalk.core.photo.galleryNumber
import java.io.File
import java.util.Collections

/** A phone whose camera takes empty photos, or those of [picture]. */
class FakePhotoFiles : PhotoFiles {
    /** What is in the gallery of the phone. */
    val gallery: MutableSet<String> = Collections.synchronizedSet(mutableSetOf())
    /** What the phone tells about where a photo was taken. */
    val spots: MutableMap<String, Spot> = Collections.synchronizedMap(mutableMapOf())
    var isFull = false
    var picture: (address: String) -> Bitmap = { createBitmap(40, 30) }
    var refusesToDelete = false
    /** Only these stay. */
    val undeletable: MutableSet<String> = Collections.synchronizedSet(mutableSetOf())
    var now: () -> Long = System::currentTimeMillis

    override fun forCamera(): Uri? = if (isFull) null else "content://app/camera".toUri()

    override fun keep(): NewPhoto? = if (isFull) null else NewPhoto("content://media/${gallery.size + 1}", now(), isOwn = true).also { gallery += it.address }

    override fun hold(chosen: List<Uri>) = chosen.map { NewPhoto(it.toString(), 1_000, isOwn = false, spots[it.toString()]) }.onEach { gallery += it.address }

    override fun load(address: String, side: Int): Bitmap? = if (address in gallery) picture(address) else null

    /** The names of the copies that were made. */
    val copies: MutableList<String> = Collections.synchronizedList(mutableListOf())

    override fun copy(address: String, share: Long, number: Int): Uri? = if (address in gallery) "content://app/$number".toUri().also { copies += address } else null

    /** What stands on the postcards that were made, by the photo on them. */
    val postcards: MutableList<Pair<String, PostcardText>> = Collections.synchronizedList(mutableListOf())
    var hasSpaceForPostcards = true

    override fun postcard(address: String, text: PostcardText, share: Long, number: Int): Uri? =
        if (address in gallery && hasSpaceForPostcards) "content://app/postcard-$number".toUri().also { postcards += address to text; gallery += it.toString() } else null

    /** The postcards of tours and places. */
    val shared: MutableList<Bitmap> = Collections.synchronizedList(mutableListOf())

    override fun share(picture: Bitmap, share: Long, name: String): Uri? = if (hasSpaceForPostcards) "content://app/$name".toUri().also { shared += picture; gallery += it.toString() } else null

    override fun forVideo(share: Long, number: Int): NewVideo? = if (isFull) null else NewVideo(File("video-$number"), "content://app/video-$number".toUri())

    override fun delete(address: String) = (!refusesToDelete && address !in undeletable).also { if (it) gallery -= address }

    /** What Android has asked the user to delete. */
    val asked: MutableList<List<String>> = Collections.synchronizedList(mutableListOf())
    var canAsk = true

    override fun mayAskToDelete(address: String) = galleryNumber(address, user = 0) != null

    override fun deleteQuestion(addresses: List<String>): IntentSender? = if (!canAsk) null else {
        asked += addresses
        PendingIntent.getActivity(ApplicationProvider.getApplicationContext(), 1, Intent("delete"), PendingIntent.FLAG_IMMUTABLE).intentSender
    }

    override fun isThere(address: String) = address in gallery
}
