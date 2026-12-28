package app.wikaiwalk.core.photo

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.Collections

/** Pictures by address. A smaller one is just the first tenth. */
class FakePhotoGallery : PhotoGallery {
    val pictures: MutableMap<String, ByteArray> = Collections.synchronizedMap(sortedMapOf())
    var isFull = false

    /** They are there, but can't be opened. */
    var unreadable = emptySet<String>()

    /** They can be opened, but reading them fails. */
    var breakingOff = emptySet<String>()

    fun add(address: String, size: Int = 1_000) {
        pictures[address] = ByteArray(size) { (it + address.hashCode()).toByte() }
    }

    override fun isThere(address: String) = address in pictures

    override fun bytes(address: String) = pictures[address]?.size?.toLong()

    override fun type(address: String) = if (address.endsWith("heic")) "image/heic" else "image/jpeg"

    override fun open(address: String, isSmaller: Boolean): InputStream? = when (address) {
        in unreadable -> null
        in breakingOff -> object : InputStream() {
            override fun read(): Int = throw IOException("It breaks off")
        }
        else -> pictures[address]?.let { if (isSmaller) it.copyOf(it.size / 10) else it }?.inputStream()
    }

    override fun putBack(takenAtMillis: Long, type: String, write: (OutputStream) -> Boolean): String? {
        val out = ByteArrayOutputStream()
        if (!write(out) || isFull) return null
        return "back/${pictures.size + 1}.${type.substringAfter('/')}".also { pictures[it] = out.toByteArray() }
    }
}
