package app.wikaiwalk.ai

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import app.wikaiwalk.core.ai.SecretKeySource
import java.security.KeyStore
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey

/** The key for encrypting stays inside the Android Keystore. The app itself never sees it. */
class AndroidKeySource : SecretKeySource {
    override fun existing(): SecretKey? =
        KeyStore.getInstance(KEYSTORE).apply { load(null) }.getKey(NAME, null) as? SecretKey

    override fun create(): SecretKey {
        val how = KeyGenParameterSpec.Builder(NAME, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE).apply { init(how) }.generateKey()
    }

    private companion object {
        const val KEYSTORE = "AndroidKeyStore"
        const val NAME = "ai-keys"
    }
}
