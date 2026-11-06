package com.f3tch.core.auth

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import com.f3tch.core.common.log.F3tchLog
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.inject.Inject
import javax.inject.Singleton

/**
 * AES-GCM encryption with a key held in the Android Keystore.
 *
 * ### Why not `androidx.security:security-crypto`
 *
 * `EncryptedSharedPreferences` is the usual answer, and it has been stuck at
 * `1.1.0-alpha` for years with its Tink dependency pinned to an old version.
 * Shipping production credential storage on a long-abandoned alpha is a worse
 * trade than writing the ~60 lines below, which use only platform APIs that
 * have been stable since API 23.
 *
 * ### Properties
 *
 *  * The key is generated **inside** the keystore and never leaves it; it is
 *    hardware-backed (StrongBox or TEE) where the device supports it, so the
 *    refresh token cannot be decrypted by copying files off the device.
 *  * GCM, so ciphertext is authenticated: a tampered token fails to decrypt
 *    rather than decrypting to garbage.
 *  * A fresh random IV per encryption, prepended to the ciphertext. Reusing an
 *    IV with GCM is catastrophic, so the IV is never supplied by the caller —
 *    the cipher generates it.
 *  * No user-authentication requirement on the key. f3tch syncs in the
 *    background; requiring a biometric prompt would mean sync only worked
 *    while the user was looking at the phone.
 */
@Singleton
class KeystoreCipher @Inject constructor() {

    private val keyStore: KeyStore by lazy {
        KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
    }

    /** Base64 of `IV || ciphertext || tag`, or null if encryption is unavailable. */
    fun encrypt(plaintext: String): String? = runCatching {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, secretKey())
        val iv = cipher.iv
        val encrypted = cipher.doFinal(plaintext.toByteArray(Charsets.UTF_8))
        val combined = ByteArray(iv.size + encrypted.size)
        iv.copyInto(combined)
        encrypted.copyInto(combined, iv.size)
        Base64.encodeToString(combined, Base64.NO_WRAP)
    }.onFailure { F3tchLog.w(TAG, "encrypt failed", it) }.getOrNull()

    fun decrypt(encoded: String): String? = runCatching {
        val combined = Base64.decode(encoded, Base64.NO_WRAP)
        if (combined.size <= IV_LENGTH) return null
        val iv = combined.copyOfRange(0, IV_LENGTH)
        val body = combined.copyOfRange(IV_LENGTH, combined.size)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, secretKey(), GCMParameterSpec(TAG_BITS, iv))
        String(cipher.doFinal(body), Charsets.UTF_8)
    }.onFailure {
        // Expected after a backup restore onto another device, or if the user
        // removed their lock screen on some OEM builds: the key is gone, so
        // the ciphertext is permanently undecryptable. The caller treats this
        // as "not signed in" rather than an error.
        F3tchLog.w(TAG, "decrypt failed; stored credential is unusable", it)
    }.getOrNull()

    /** Deletes the key, making every existing ciphertext undecryptable. */
    fun deleteKey() {
        runCatching { keyStore.deleteEntry(KEY_ALIAS) }
            .onFailure { F3tchLog.w(TAG, "could not delete key", it) }
    }

    private fun secretKey(): SecretKey {
        (keyStore.getEntry(KEY_ALIAS, null) as? KeyStore.SecretKeyEntry)?.let {
            return it.secretKey
        }
        return generateKey()
    }

    private fun generateKey(): SecretKey {
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(KEY_SIZE_BITS)
            // Background sync must work with the screen off.
            .setUserAuthenticationRequired(false)
            // Randomised encryption: the cipher picks the IV, not the caller.
            .setRandomizedEncryptionRequired(true)
            .apply {
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
                    // StrongBox where available; fall back silently where not,
                    // because requesting it on a device without it throws.
                    runCatching { setIsStrongBoxBacked(true) }
                }
            }
            .build()

        return runCatching {
            generator.init(spec)
            generator.generateKey()
        }.getOrElse {
            // StrongBox was requested and refused at generation time.
            F3tchLog.w(TAG, "StrongBox unavailable; using TEE-backed key", it)
            val fallback = KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(KEY_SIZE_BITS)
                .setUserAuthenticationRequired(false)
                .setRandomizedEncryptionRequired(true)
                .build()
            generator.init(fallback)
            generator.generateKey()
        }
    }

    private companion object {
        const val TAG = "KeystoreCipher"
        const val ANDROID_KEYSTORE = "AndroidKeyStore"
        const val KEY_ALIAS = "f3tch.credentials.v1"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val KEY_SIZE_BITS = 256

        /** GCM's standard 96-bit IV, which is what the provider generates. */
        const val IV_LENGTH = 12
        const val TAG_BITS = 128
    }
}
