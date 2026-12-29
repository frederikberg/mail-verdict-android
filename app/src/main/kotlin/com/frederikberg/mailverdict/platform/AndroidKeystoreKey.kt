package com.frederikberg.mailverdict.platform

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.security.KeyStore
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey

/**
 * The AES keys that seal what the phone keeps: the credential and the push registration under one, this phone's way into
 * the mailbox under another. Each is generated inside the AndroidKeyStore and never
 * leaves it: the app can ask the keystore to encrypt and decrypt but cannot read the key, so the
 * sealed file is useless anywhere else. No unlock is required, because the app must be able to read
 * its session in the background and after a reboot.
 */
object AndroidKeystoreKey {
    private const val PROVIDER = "AndroidKeyStore"
    private const val SESSION = "mailverdict.session"

    /** Apart from the credential's, so nothing done to one can cost the person the other. */
    const val DEVICE_KEYS = "mailverdict.device"

    @Synchronized
    fun get(): SecretKey = get(SESSION)

    /** Made only when the keystore says there is none under [alias]; a keystore that cannot answer throws. */
    @Synchronized
    fun get(alias: String): SecretKey {
        val keyStore = KeyStore.getInstance(PROVIDER).apply { load(null) }
        (keyStore.getKey(alias, null) as? SecretKey)?.let { return it }
        val spec =
            KeyGenParameterSpec
                .Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .setUserAuthenticationRequired(false)
                .build()
        return KeyGenerator
            .getInstance(KeyProperties.KEY_ALGORITHM_AES, PROVIDER)
            .apply { init(spec) }
            .generateKey()
    }
}
