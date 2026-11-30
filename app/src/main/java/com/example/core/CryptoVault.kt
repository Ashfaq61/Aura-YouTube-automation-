package com.example.core

import android.content.Context
import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import android.util.Log
import java.nio.charset.StandardCharsets
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Hardware-backed Android Keystore AES-256-GCM vault for API keys, OAuth tokens,
 * and sensitive provider secrets. Never logs plaintext secrets.
 */
class CryptoVault(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences(
        PREFS_NAME,
        Context.MODE_PRIVATE
    )

    private fun getOrCreateKey(): SecretKey {
        try {
            val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
            val existing = keyStore.getEntry(KEY_ALIAS, null) as? KeyStore.SecretKeyEntry
            if (existing != null) return existing.secretKey

            val keyGenerator = KeyGenerator.getInstance(
                KeyProperties.KEY_ALGORITHM_AES,
                ANDROID_KEYSTORE
            )
            val spec = KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
            keyGenerator.init(spec)
            return keyGenerator.generateKey()
        } catch (e: Exception) {
            if ("robolectric".equals(Build.FINGERPRINT, ignoreCase = true)) {
                return robolectricFallbackKey ?: synchronized(CryptoVault::class.java) {
                    robolectricFallbackKey ?: KeyGenerator.getInstance("AES").apply {
                        init(256)
                    }.generateKey().also { robolectricFallbackKey = it }
                }
            }
            throw e
        }
    }

    fun putSecret(key: String, plaintext: String) {
        require(key.isNotBlank()) { "Secret key identifier must not be blank" }
        if (plaintext.isBlank()) {
            deleteSecret(key)
            return
        }
        try {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
            val iv = cipher.iv
            val encrypted = cipher.doFinal(plaintext.toByteArray(StandardCharsets.UTF_8))
            val combined = ByteArray(1 + iv.size + encrypted.size)
            combined[0] = iv.size.toByte()
            System.arraycopy(iv, 0, combined, 1, iv.size)
            System.arraycopy(encrypted, 0, combined, 1 + iv.size, encrypted.size)
            val encoded = Base64.encodeToString(combined, Base64.NO_WRAP)
            prefs.edit().putString(SECRET_PREFIX + key, encoded).commit()
        } catch (e: Exception) {
            Log.e(TAG, "Encryption failed for slot=$key", e)
            throw IllegalStateException("Unable to encrypt secret in Keystore", e)
        }
    }

    fun getSecret(key: String): String? {
        val encoded = prefs.getString(SECRET_PREFIX + key, null) ?: return null
        return try {
            val combined = Base64.decode(encoded, Base64.NO_WRAP)
            if (combined.size < 14) return null
            val ivLen = combined[0].toInt() and 0xFF
            if (combined.size <= 1 + ivLen) return null
            val iv = combined.copyOfRange(1, 1 + ivLen)
            val ciphertext = combined.copyOfRange(1 + ivLen, combined.size)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(128, iv))
            String(cipher.doFinal(ciphertext), StandardCharsets.UTF_8)
        } catch (e: Exception) {
            Log.e(TAG, "Decryption failed for slot=$key", e)
            null
        }
    }

    fun hasSecret(key: String): Boolean = !getSecret(key).isNullOrBlank()

    fun getMaskedPreview(key: String): String {
        val raw = getSecret(key) ?: return "Not configured"
        if (raw.length <= 8) return "••••••••"
        return "${raw.take(4)}••••${raw.takeLast(4)}"
    }

    fun deleteSecret(key: String) {
        prefs.edit().remove(SECRET_PREFIX + key).commit()
    }

    fun listConfiguredKeys(): Set<String> {
        return prefs.all.keys
            .filter { it.startsWith(SECRET_PREFIX) && !it.startsWith("${SECRET_PREFIX}exp_") }
            .map { it.removePrefix(SECRET_PREFIX) }
            .toSet()
    }

    fun putSecretWithExpiry(key: String, plaintext: String, ttlMs: Long) {
        putSecret(key, plaintext)
        val expiresAt = System.currentTimeMillis() + ttlMs.coerceAtLeast(1000L)
        prefs.edit().putLong("${EXPIRY_PREFIX}$key", expiresAt).commit()
    }

    fun isSecretExpired(key: String): Boolean {
        val exp = prefs.getLong("${EXPIRY_PREFIX}$key", 0L)
        return exp > 0L && System.currentTimeMillis() >= exp
    }

    fun rotateSecret(key: String, newPlaintext: String, ttlMs: Long? = null): Boolean {
        if (newPlaintext.isBlank()) return false
        if (ttlMs != null) putSecretWithExpiry(key, newPlaintext, ttlMs)
        else putSecret(key, newPlaintext)
        prefs.edit().putLong("${ROTATED_AT_PREFIX}$key", System.currentTimeMillis()).commit()
        return true
    }

    fun revokeAllMatchingPrefix(prefix: String): Int {
        val matching = listConfiguredKeys().filter { it.startsWith(prefix) }
        matching.forEach {
            deleteSecret(it)
            prefs.edit().remove("${EXPIRY_PREFIX}$it").remove("${ROTATED_AT_PREFIX}$it").commit()
        }
        return matching.size
    }

    companion object {
        private const val TAG = "CryptoVault"
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val KEY_ALIAS = "aura_ai_master_aes_gcm_key"
        private const val PREFS_NAME = "aura_encrypted_vault_v1"
        private const val SECRET_PREFIX = "sec_"
        private const val EXPIRY_PREFIX = "exp_"
        private const val ROTATED_AT_PREFIX = "rot_"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"

        @Volatile
        private var robolectricFallbackKey: SecretKey? = null

        fun redactSecretsForLogs(rawText: String): String {
            return rawText
                .replace(Regex("(AIzaSy[0-9A-Za-z\\-_]{20,})"), "[REDACTED_GOOGLE_KEY]")
                .replace(Regex("(ghp_[0-9A-Za-z]{20,}|github_pat_[0-9A-Za-z_]{20,})"), "[REDACTED_GITHUB_TOKEN]")
                .replace(Regex("(sk-[0-9A-Za-z]{20,})"), "[REDACTED_API_KEY]")
                .replace(Regex("(?i)(Bearer\\s+)[A-Za-z0-9._\\-+/=]{12,}"), "$1[REDACTED_TOKEN]")
        }
    }
}
