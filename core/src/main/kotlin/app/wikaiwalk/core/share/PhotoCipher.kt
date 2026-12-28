package app.wikaiwalk.core.share

import app.wikaiwalk.core.share.PhotoCipher.lock
import java.io.EOFException
import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.security.GeneralSecurityException
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * AES-256 in GCM for large files, piece by piece, so that a photo never has to fit into the memory as a whole. Every
 * photo has a random key of its own, which stands in the backup and is locked there with the user's password.
 */
object PhotoCipher {
    private const val PIECE = 1 shl 20
    private const val TAG = 16
    private const val START = 8

    fun newKey(): String = Base64.getEncoder().encodeToString(ByteArray(32).also(SecureRandom()::nextBytes))

    /** The [name] of the file is not secret, but no file opens under the name of another one. */
    fun lock(from: InputStream, to: OutputStream, key: String, name: String) {
        val start = ByteArray(START).also(SecureRandom()::nextBytes)
        to.write(start)
        pieces(from, PIECE) { number, piece, isLast -> to.write(cipher(Cipher.ENCRYPT_MODE, key, start, number, isLast, name).doFinal(piece)) }
    }

    /**
     * False when the file was changed, cut off, or belongs to another key. Then a part of it may be written already,
     * so throw that away.
     */
    fun open(from: InputStream, to: OutputStream, key: String, name: String): Boolean = try {
        val start = from.readUpTo(START)
        if (start.size < START) throw EOFException()
        pieces(from, PIECE + TAG) { number, piece, isLast -> to.write(cipher(Cipher.DECRYPT_MODE, key, start, number, isLast, name).doFinal(piece)) }
        true
    } catch (_: GeneralSecurityException) {
        false
    } catch (_: IllegalArgumentException) {
        false
    } catch (_: EOFException) {
        false
    }

    /** At least one, and it is known of each if it is the last one. So nobody can cut off the end unseen. */
    private fun pieces(from: InputStream, size: Int, use: (number: Int, piece: ByteArray, isLast: Boolean) -> Unit) {
        var piece = from.readUpTo(size)
        var number = 0
        while (true) {
            val next = if (piece.size < size) ByteArray(0) else from.readUpTo(size)
            use(number++, piece, next.isEmpty())
            if (next.isEmpty()) return
            piece = next
        }
    }

    /** The [start] is new for each [lock], so no two pieces ever have the same beginning. */
    private fun cipher(mode: Int, key: String, start: ByteArray, number: Int, isLast: Boolean, name: String) = Cipher.getInstance("AES/GCM/NoPadding").apply {
        val iv = ByteBuffer.allocate(12).put(start).putInt(number).array()
        init(mode, SecretKeySpec(Base64.getDecoder().decode(key), "AES"), GCMParameterSpec(TAG * 8, iv))
        updateAAD("$name $isLast".encodeToByteArray())
    }
}
