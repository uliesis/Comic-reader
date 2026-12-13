package com.example.data.local

import android.content.Context
import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

interface ApiKeyCipher {
    fun encrypt(plainText: String): String
    fun decrypt(cipherPayload: String): String?
}

private class AndroidKeyStoreAesGcmCipher(
    private val keyAlias: String = KEY_ALIAS
) : ApiKeyCipher {

    override fun encrypt(plainText: String): String {
        val secretKey = getOrCreateKey()
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, secretKey)
        val iv = cipher.iv
        val encrypted = cipher.doFinal(plainText.toByteArray(Charsets.UTF_8))
        val ivB64 = Base64.encodeToString(iv, Base64.NO_WRAP)
        val dataB64 = Base64.encodeToString(encrypted, Base64.NO_WRAP)
        return "$ivB64:$dataB64"
    }

    override fun decrypt(cipherPayload: String): String? {
        val parts = cipherPayload.split(':', limit = 2)
        if (parts.size != 2) return null
        val iv = runCatching { Base64.decode(parts[0], Base64.NO_WRAP) }.getOrNull() ?: return null
        val encrypted = runCatching { Base64.decode(parts[1], Base64.NO_WRAP) }.getOrNull() ?: return null
        val secretKey = getExistingKey() ?: return null
        return runCatching {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, secretKey, GCMParameterSpec(GCM_TAG_LENGTH_BITS, iv))
            String(cipher.doFinal(encrypted), Charsets.UTF_8)
        }.getOrNull()
    }

    private fun getExistingKey(): SecretKey? {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        return (keyStore.getEntry(keyAlias, null) as? KeyStore.SecretKeyEntry)?.secretKey
    }

    private fun getOrCreateKey(): SecretKey {
        getExistingKey()?.let { return it }
        val keyGenerator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val spec = KeyGenParameterSpec.Builder(
            keyAlias,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setRandomizedEncryptionRequired(true)
            .build()
        keyGenerator.init(spec)
        return keyGenerator.generateKey()
    }

    companion object {
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val KEY_ALIAS = "panelflow_comic_vine_key_v1"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val GCM_TAG_LENGTH_BITS = 128
    }
}

class EncryptedApiKeyStore(
    context: Context,
    customCipher: ApiKeyCipher? = null
) {
    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val cipher: ApiKeyCipher = customCipher ?: selectDefaultCipher()

    private val lock = Any()
    private val _hasComicVineKey = MutableStateFlow(readStoredComicVineKeyInternal() != null)
    val hasComicVineKeyFlow: Flow<Boolean> = _hasComicVineKey.asStateFlow()

    private val _maskedKeyHint = MutableStateFlow(buildMaskedHint(readStoredComicVineKeyInternal()))
    val maskedKeyHintFlow: Flow<String?> = _maskedKeyHint.asStateFlow()

    fun hasComicVineApiKey(): Boolean {
        synchronized(lock) {
            val present = readStoredComicVineKeyInternal() != null
            if (_hasComicVineKey.value != present) {
                _hasComicVineKey.value = present
            }
            return present
        }
    }

    fun getMaskedComicVineApiKeyHint(): String? {
        synchronized(lock) {
            return buildMaskedHint(readStoredComicVineKeyInternal())
        }
    }

    fun saveComicVineApiKey(rawKey: String): Boolean {
        val sanitized = rawKey.trim()
        if (sanitized.isEmpty()) return false
        synchronized(lock) {
            val encrypted = runCatching { cipher.encrypt(sanitized) }.getOrNull() ?: return false
            val committed = prefs.edit().putString(KEY_COMIC_VINE_API, encrypted).commit()
            if (committed) {
                _hasComicVineKey.value = true
                _maskedKeyHint.value = buildMaskedHint(sanitized)
            }
            return committed
        }
    }

    fun clearComicVineApiKey() {
        synchronized(lock) {
            prefs.edit().remove(KEY_COMIC_VINE_API).commit()
            _hasComicVineKey.value = false
            _maskedKeyHint.value = null
        }
    }

    internal fun readComicVineApiKeyForRequest(): String? {
        synchronized(lock) {
            return readStoredComicVineKeyInternal()
        }
    }

    private fun readStoredComicVineKeyInternal(): String? {
        val payload = prefs.getString(KEY_COMIC_VINE_API, null) ?: return null
        if (payload.isBlank()) return null
        return cipher.decrypt(payload)?.trim()?.takeIf { it.isNotEmpty() }
    }

    companion object {
        const val PREFS_NAME = "panelflow_secure_prefs"
        private const val KEY_COMIC_VINE_API = "comic_vine_api_key_enc"

        fun buildMaskedHint(rawKey: String?): String? {
            val clean = rawKey?.trim()?.takeIf { it.isNotEmpty() } ?: return null
            return if (clean.length >= 8) {
                "Guardada (••••${clean.takeLast(4)})"
            } else {
                "Guardada (••••)"
            }
        }

        private fun selectDefaultCipher(): ApiKeyCipher {
            if (Build.FINGERPRINT.equals("robolectric", ignoreCase = true)) {
                return RobolectricTestCipher()
            }
            return AndroidKeyStoreAesGcmCipher()
        }
    }
}

private class RobolectricTestCipher : ApiKeyCipher {
    override fun encrypt(plainText: String): String {
        val bytes = plainText.toByteArray(Charsets.UTF_8)
        val obfuscated = ByteArray(bytes.size) { i -> (bytes[i].toInt() xor 0x5A).toByte() }
        return "robo:" + Base64.encodeToString(obfuscated, Base64.NO_WRAP)
    }

    override fun decrypt(cipherPayload: String): String? {
        if (!cipherPayload.startsWith("robo:")) return null
        val decoded = runCatching {
            Base64.decode(cipherPayload.removePrefix("robo:"), Base64.NO_WRAP)
        }.getOrNull() ?: return null
        val restored = ByteArray(decoded.size) { i -> (decoded[i].toInt() xor 0x5A).toByte() }
        return String(restored, Charsets.UTF_8)
    }
}
