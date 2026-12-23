package app.wikaiwalk.core.ai

import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Where the key for encrypting lives. On the phone this is the Android Keystore. */
interface SecretKeySource {
    /** Null when there is none, or when the phone lost it. */
    fun existing(): SecretKey?

    /** Replaces the existing one. What was encrypted with it can't be read any more. */
    fun create(): SecretKey
}

/**
 * Encrypts texts for the storage. It never throws: phones differ a lot in how their Keystore fails,
 * so every exception counts as "doesn't work".
 */
class KeyCipher(private val source: SecretKeySource) {
    /** Null when the phone can't encrypt. */
    fun encrypt(text: String): String? =
        // The second try is for a short hiccup, before the other saved keys are given up.
        attempt { encrypt(text, source.existing() ?: source.create()) }
            ?: attempt { encrypt(text, source.existing() ?: source.create()) }
            ?: attempt { encrypt(text, source.create()) }

    /** Null when it can't be read any more. */
    fun decrypt(encrypted: String): String? = attempt {
        val bytes = Base64.getDecoder().decode(encrypted)
        val cipher = Cipher.getInstance(METHOD)
        cipher.init(Cipher.DECRYPT_MODE, source.existing(), GCMParameterSpec(TAG_BITS, bytes, 0, IV_BYTES))
        cipher.doFinal(bytes, IV_BYTES, bytes.size - IV_BYTES).decodeToString()
    }

    private fun encrypt(text: String, key: SecretKey): String {
        val cipher = Cipher.getInstance(METHOD)
        cipher.init(Cipher.ENCRYPT_MODE, key)
        check(cipher.iv.size == IV_BYTES)
        return Base64.getEncoder().encodeToString(cipher.iv + cipher.doFinal(text.encodeToByteArray()))
    }

    private fun <T : Any> attempt(what: () -> T): T? = try {
        what()
    } catch (_: Exception) {
        null
    }

    private companion object {
        const val METHOD = "AES/GCM/NoPadding"
        const val IV_BYTES = 12
        const val TAG_BITS = 128
    }
}
