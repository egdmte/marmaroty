package com.avtgelt.marmaroty.util

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Encrypts the Avar session (tokens, user) before it goes into SharedPreferences, with an
 * AES-256-GCM key that lives in the Android Keystore and can't be exported. Plain prefs were
 * readable by anything with root on the phone; the encrypted values are useless without the key,
 * which never leaves the keystore. Values look like "k1:<iv>:<ciphertext>" (Base64).
 */
object SessionCipher {

    private const val KEYSTORE = "AndroidKeyStore"
    private const val ALIAS = "avar_id_session"
    private const val PREFIX = "k1:"
    private const val TRANSFORMATION = "AES/GCM/NoPadding"

    fun isSealed(value: String) = value.startsWith(PREFIX)

    fun seal(plain: String): String {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key())
        val sealed = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
        return PREFIX + b64(cipher.iv) + ":" + b64(sealed)
    }

    /** The plain value, or null when it can't be opened (other key, tampered). */
    fun open(value: String): String? = try {
        val (iv, sealed) = value.removePrefix(PREFIX).split(":").also { require(it.size == 2) }
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, unb64(iv)))
        String(cipher.doFinal(unb64(sealed)), Charsets.UTF_8)
    } catch (e: Exception) {
        null
    }

    @Synchronized
    private fun key(): SecretKey {
        val store = KeyStore.getInstance(KEYSTORE).apply { load(null) }
        (store.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE)
        generator.init(
            KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
        )
        return generator.generateKey()
    }

    private fun b64(bytes: ByteArray) = Base64.encodeToString(bytes, Base64.NO_WRAP)
    private fun unb64(text: String) = Base64.decode(text, Base64.NO_WRAP)
}
