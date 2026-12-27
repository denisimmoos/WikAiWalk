package app.wikaiwalk.photo

import android.graphics.Bitmap
import android.net.Uri
import androidx.core.graphics.createBitmap
import androidx.core.net.toUri
import app.wikaiwalk.core.photo.NewPhoto
import java.util.Collections

/** A phone whose camera takes grey photos. */
class FakePhotoFiles : PhotoFiles {
    /** What is in the gallery of the phone. */
    val gallery: MutableSet<String> = Collections.synchronizedSet(mutableSetOf())
    var isFull = false
    var refusesToDelete = false
    var now: () -> Long = System::currentTimeMillis

    override fun forCamera(): Uri? = if (isFull) null else "content://app/camera".toUri()

    override fun keep(): NewPhoto? = if (isFull) null else NewPhoto("content://media/${gallery.size + 1}", now(), isOwn = true).also { gallery += it.address }

    override fun hold(chosen: List<Uri>) = chosen.map { NewPhoto(it.toString(), 1_000, isOwn = false) }.onEach { gallery += it.address }

    override fun load(address: String, side: Int): Bitmap? = if (address in gallery) createBitmap(40, 30) else null

    override fun delete(address: String) = !refusesToDelete.also { if (!it) gallery -= address }
}
