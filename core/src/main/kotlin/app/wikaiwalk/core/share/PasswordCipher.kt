package app.wikaiwalk.core.share

import java.security.GeneralSecurityException
import java.security.SecureRandom
import java.text.Normalizer
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec
import kotlinx.serialization.Serializable

/** What only its password opens. [rounds] is in it, so that a later version can take more. */
@Serializable
data class Locked(val salt: String, val rounds: Int, val iv: String, val data: String)

/**
 * AES-256 in GCM, which also notices every change, with a key from PBKDF2. A short password is allowed, so each
 * try has to be slow: up to a few seconds on a phone. Never call it on the main thread.
 */
object PasswordCipher {
    val LENGTHS = 6..32

    /** What OWASP advises for PBKDF2 with SHA-256. */
    const val ROUNDS = 600_000

    /** A file from somewhere else must neither be weak nor keep the phone busy for minutes. */
    private val ALLOWED_ROUNDS = 100_000..5_000_000
    private const val KEY_BITS = 256
    private const val TAG_BITS = 128

    /** [label] is not secret, but it can't be changed without the password. */
    fun lock(content: ByteArray, password: String, label: String): Locked {
        val random = SecureRandom()
        val salt = ByteArray(16).also(random::nextBytes)
        val iv = ByteArray(12).also(random::nextBytes)
        val data = cipher(Cipher.ENCRYPT_MODE, password, salt, ROUNDS, iv, label).doFinal(content)
        return Locked(salt.encoded(), ROUNDS, iv.encoded(), data.encoded())
    }

    /** Null when the password is wrong or something in the file was changed. Nobody can tell which. */
    fun open(locked: Locked, password: String, label: String): ByteArray? = try {
        require(locked.rounds in ALLOWED_ROUNDS)
        cipher(Cipher.DECRYPT_MODE, password, locked.salt.decoded(), locked.rounds, locked.iv.decoded(), label)
            .doFinal(locked.data.decoded())
    } catch (_: GeneralSecurityException) {
        null
    } catch (_: IllegalArgumentException) {
        null
    }

    private fun cipher(mode: Int, password: String, salt: ByteArray, rounds: Int, iv: ByteArray, label: String): Cipher {
        // The same letter can be written in two ways, depending on the keyboard.
        val letters = Normalizer.normalize(password, Normalizer.Form.NFC).toCharArray()
        val key = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(PBEKeySpec(letters, salt, rounds, KEY_BITS)).encoded
        return Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(mode, SecretKeySpec(key, "AES"), GCMParameterSpec(TAG_BITS, iv))
            updateAAD(label.encodeToByteArray())
        }
    }

    private fun ByteArray.encoded() = Base64.getEncoder().encodeToString(this)
    private fun String.decoded() = Base64.getDecoder().decode(this)
}
