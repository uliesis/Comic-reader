package com.example.data.telegram

import android.content.Context
import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import com.example.data.local.ApiKeyCipher
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

private class TelegramKeyStoreAesGcmCipher(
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
        private const val KEY_ALIAS = "panelflow_telegram_key_v1"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val GCM_TAG_LENGTH_BITS = 128
    }
}

private class TelegramRobolectricCipher : ApiKeyCipher {
    override fun encrypt(plainText: String): String {
        val bytes = plainText.toByteArray(Charsets.UTF_8)
        val obfuscated = ByteArray(bytes.size) { i -> (bytes[i].toInt() xor 0x3D).toByte() }
        return "tg_robo:" + Base64.encodeToString(obfuscated, Base64.NO_WRAP)
    }

    override fun decrypt(cipherPayload: String): String? {
        if (!cipherPayload.startsWith("tg_robo:")) return null
        val decoded = runCatching {
            Base64.decode(cipherPayload.removePrefix("tg_robo:"), Base64.NO_WRAP)
        }.getOrNull() ?: return null
        val restored = ByteArray(decoded.size) { i -> (decoded[i].toInt() xor 0x3D).toByte() }
        return String(restored, Charsets.UTF_8)
    }
}

/**
 * Stores all Telegram credentials (`api_id`, `api_hash`, phone number, TDLib DB encryption key,
 * selected chat, and session display status) encrypted with Android Keystore AES-256-GCM.
 * Never persists any secret in plain text and never logs credential values.
 */
class EncryptedTelegramStore(
    context: Context,
    customCipher: ApiKeyCipher? = null
) {
    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val cipher: ApiKeyCipher = customCipher ?: selectDefaultCipher()
    private val lock = Any()

    fun readCredentials(): TelegramStoredCredentials = synchronized(lock) {
        TelegramStoredCredentials(
            apiId = readEncrypted(KEY_API_ID)?.trim().orEmpty(),
            apiHash = readEncrypted(KEY_API_HASH)?.trim().orEmpty(),
            phoneNumber = readEncrypted(KEY_PHONE_NUMBER)?.trim().orEmpty(),
            selectedChatId = readEncrypted(KEY_SELECTED_CHAT_ID)?.toLongOrNull(),
            selectedChatTitle = readEncrypted(KEY_SELECTED_CHAT_TITLE),
            connectedUserName = readEncrypted(KEY_CONNECTED_USER_NAME),
            isSessionAuthorized = readEncrypted(KEY_SESSION_AUTHORIZED) == "true"
        )
    }

    fun saveCredentials(apiId: String, apiHash: String, phoneNumber: String): Boolean = synchronized(lock) {
        val cleanId = apiId.trim()
        val cleanHash = apiHash.trim()
        val cleanPhone = phoneNumber.trim()
        val editor = prefs.edit()
        putOrRemoveEncrypted(editor, KEY_API_ID, cleanId)
        putOrRemoveEncrypted(editor, KEY_API_HASH, cleanHash)
        putOrRemoveEncrypted(editor, KEY_PHONE_NUMBER, cleanPhone)
        editor.commit()
    }

    fun saveSessionAuthorized(userName: String) = synchronized(lock) {
        val editor = prefs.edit()
        putOrRemoveEncrypted(editor, KEY_CONNECTED_USER_NAME, userName.trim())
        putOrRemoveEncrypted(editor, KEY_SESSION_AUTHORIZED, "true")
        editor.commit()
    }

    fun saveSelectedChat(chatId: Long, chatTitle: String) = synchronized(lock) {
        val editor = prefs.edit()
        putOrRemoveEncrypted(editor, KEY_SELECTED_CHAT_ID, chatId.toString())
        putOrRemoveEncrypted(editor, KEY_SELECTED_CHAT_TITLE, chatTitle.trim())
        editor.commit()
    }

    fun clearSessionData() = synchronized(lock) {
        prefs.edit()
            .remove(KEY_CONNECTED_USER_NAME)
            .remove(KEY_SESSION_AUTHORIZED)
            .remove(KEY_SELECTED_CHAT_ID)
            .remove(KEY_SELECTED_CHAT_TITLE)
            .remove(KEY_TDLIB_DB_KEY)
            .commit()
    }

    fun getOrCreateDatabaseEncryptionKey(): ByteArray = synchronized(lock) {
        val existingB64 = readEncrypted(KEY_TDLIB_DB_KEY)
        if (!existingB64.isNullOrBlank()) {
            val decoded = runCatching { Base64.decode(existingB64, Base64.NO_WRAP) }.getOrNull()
            if (decoded != null && decoded.size == 32) {
                return decoded
            }
        }
        val keyBytes = ByteArray(32)
        SecureRandom().nextBytes(keyBytes)
        val b64 = Base64.encodeToString(keyBytes, Base64.NO_WRAP)
        val editor = prefs.edit()
        putOrRemoveEncrypted(editor, KEY_TDLIB_DB_KEY, b64)
        editor.commit()
        keyBytes
    }

    private fun readEncrypted(key: String): String? {
        val payload = prefs.getString(key, null) ?: return null
        if (payload.isBlank()) return null
        return cipher.decrypt(payload)?.takeIf { it.isNotEmpty() }
    }

    private fun putOrRemoveEncrypted(
        editor: android.content.SharedPreferences.Editor,
        key: String,
        plainValue: String
    ) {
        if (plainValue.isEmpty()) {
            editor.remove(key)
        } else {
            val encrypted = runCatching { cipher.encrypt(plainValue) }.getOrNull()
            if (encrypted != null) {
                editor.putString(key, encrypted)
            }
        }
    }

    companion object {
        const val PREFS_NAME = "panelflow_telegram_secure_prefs"
        private const val KEY_API_ID = "tg_api_id_enc"
        private const val KEY_API_HASH = "tg_api_hash_enc"
        private const val KEY_PHONE_NUMBER = "tg_phone_enc"
        private const val KEY_SELECTED_CHAT_ID = "tg_chat_id_enc"
        private const val KEY_SELECTED_CHAT_TITLE = "tg_chat_title_enc"
        private const val KEY_CONNECTED_USER_NAME = "tg_user_name_enc"
        private const val KEY_SESSION_AUTHORIZED = "tg_session_auth_enc"
        private const val KEY_TDLIB_DB_KEY = "tg_db_key_enc"

        private fun selectDefaultCipher(): ApiKeyCipher {
            if (Build.FINGERPRINT.equals("robolectric", ignoreCase = true)) {
                return TelegramRobolectricCipher()
            }
            return TelegramKeyStoreAesGcmCipher()
        }
    }
}
