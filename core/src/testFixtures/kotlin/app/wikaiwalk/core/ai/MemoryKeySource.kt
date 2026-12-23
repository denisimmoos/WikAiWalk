package app.wikaiwalk.core.ai

import javax.crypto.KeyGenerator
import javax.crypto.SecretKey

/** Real encryption, but the key is only in memory and can get lost. */
class MemoryKeySource : SecretKeySource {
    var key: SecretKey? = null
    var isBroken = false

    override fun existing(): SecretKey? {
        check(!isBroken) { "The Keystore doesn't answer" }
        return key
    }

    override fun create(): SecretKey {
        check(!isBroken) { "The Keystore doesn't answer" }
        return KeyGenerator.getInstance("AES").apply { init(256) }.generateKey().also { key = it }
    }
}
