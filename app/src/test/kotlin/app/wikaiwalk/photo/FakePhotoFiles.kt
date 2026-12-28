package app.wikaiwalk.photo

import android.graphics.Bitmap
import android.net.Uri
import androidx.core.graphics.createBitmap
import androidx.core.net.toUri
import app.wikaiwalk.core.photo.NewPhoto
import app.wikaiwalk.core.photo.Spot
import java.util.Collections

/** A phone whose camera takes grey photos. */
class FakePhotoFiles : PhotoFiles {
    /** What is in the gallery of the phone. */
    val gallery: MutableSet<String> = Collections.synchronizedSet(mutableSetOf())
    /** What the phone tells about where a photo was taken. */
    val spots: MutableMap<String, Spot> = Collections.synchronizedMap(mutableMapOf())
    var isFull = false
    var refusesToDelete = false
    var now: () -> Long = System::currentTimeMillis

    override fun forCamera(): Uri? = if (isFull) null else "content://app/camera".toUri()

    override fun keep(): NewPhoto? = if (isFull) null else NewPhoto("content://media/${gallery.size + 1}", now(), isOwn = true).also { gallery += it.address }

    override fun hold(chosen: List<Uri>) = chosen.map { NewPhoto(it.toString(), 1_000, isOwn = false, spots[it.toString()]) }.onEach { gallery += it.address }

    override fun load(address: String, side: Int): Bitmap? = if (address in gallery) createBitmap(40, 30) else null

    /** The names of the copies that were made. */
    val copies: MutableList<String> = Collections.synchronizedList(mutableListOf())

    override fun copy(address: String, share: Long, number: Int): Uri? = if (address in gallery) "content://app/$number".toUri().also { copies += address } else null

    override fun delete(address: String) = !refusesToDelete.also { if (!it) gallery -= address }
}
