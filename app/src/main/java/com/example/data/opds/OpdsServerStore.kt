package com.example.data.opds

import android.content.Context
import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.data.local.ApiKeyCipher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject
import java.security.KeyStore
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

private val Context.opdsDataStore: DataStore<Preferences> by preferencesDataStore(name = "opds_servers")

class OpdsServerStore(
    context: Context,
    customCipher: ApiKeyCipher? = null
) {
    private val appContext = context.applicationContext
    private val cipher: ApiKeyCipher = customCipher ?: selectDefaultCipher()

    private object Keys {
        val SERVERS_JSON = stringPreferencesKey("opds_servers_json")
        val DOWNLOAD_FOLDER_URI = stringPreferencesKey("opds_download_folder_uri")
    }

    private data class StoredServerRecord(
        val id: String,
        val name: String,
        val url: String,
        val username: String,
        val passwordEnc: String,
        val isConnected: Boolean,
        val createdAt: Long
    ) {
        fun toPublicModel(): OpdsServer = OpdsServer(
            id = id,
            name = name,
            url = url,
            username = username,
            isConnected = isConnected,
            createdAt = createdAt
        )
    }

    val servers: Flow<List<OpdsServer>> = appContext.opdsDataStore.data.map { prefs ->
        decodeRecords(prefs[Keys.SERVERS_JSON]).map { it.toPublicModel() }
    }

    val downloadFolderUri: Flow<String?> = appContext.opdsDataStore.data.map { prefs ->
        prefs[Keys.DOWNLOAD_FOLDER_URI]?.takeIf { it.isNotBlank() }
    }

    suspend fun getAllServersOnce(): List<OpdsServer> {
        val prefs = appContext.opdsDataStore.data.first()
        return decodeRecords(prefs[Keys.SERVERS_JSON]).map { it.toPublicModel() }
    }

    suspend fun getServerById(serverId: String): OpdsServer? {
        return getAllServersOnce().firstOrNull { it.id == serverId }
    }

    suspend fun saveServer(
        name: String,
        url: String,
        username: String,
        password: String,
        isConnected: Boolean
    ): OpdsServer {
        val cleanName = name.trim()
        val exactUrl = url.trim()
        val cleanUser = username.trim()
        val encryptedPassword = if (password.isNotEmpty()) {
            cipher.encrypt(password)
        } else {
            ""
        }
        val newRecord = StoredServerRecord(
            id = UUID.randomUUID().toString(),
            name = cleanName,
            url = exactUrl,
            username = cleanUser,
            passwordEnc = encryptedPassword,
            isConnected = isConnected,
            createdAt = System.currentTimeMillis()
        )
        appContext.opdsDataStore.edit { prefs ->
            val list = decodeRecords(prefs[Keys.SERVERS_JSON]).toMutableList()
            list.add(newRecord)
            prefs[Keys.SERVERS_JSON] = encodeRecords(list)
        }
        return newRecord.toPublicModel()
    }

    suspend fun updateConnectionStatus(serverId: String, isConnected: Boolean) {
        appContext.opdsDataStore.edit { prefs ->
            val list = decodeRecords(prefs[Keys.SERVERS_JSON])
            val updated = list.map { rec ->
                if (rec.id == serverId) rec.copy(isConnected = isConnected) else rec
            }
            prefs[Keys.SERVERS_JSON] = encodeRecords(updated)
        }
    }

    suspend fun deleteServer(serverId: String) {
        appContext.opdsDataStore.edit { prefs ->
            val list = decodeRecords(prefs[Keys.SERVERS_JSON]).filterNot { it.id == serverId }
            prefs[Keys.SERVERS_JSON] = encodeRecords(list)
        }
    }

    internal suspend fun readPasswordForRequest(serverId: String): String {
        val prefs = appContext.opdsDataStore.data.first()
        val record = decodeRecords(prefs[Keys.SERVERS_JSON]).firstOrNull { it.id == serverId }
            ?: return ""
        if (record.passwordEnc.isBlank()) return ""
        return cipher.decrypt(record.passwordEnc).orEmpty()
    }

    suspend fun getDownloadFolderUriOnce(): String? {
        val prefs = appContext.opdsDataStore.data.first()
        return prefs[Keys.DOWNLOAD_FOLDER_URI]?.takeIf { it.isNotBlank() }
    }

    suspend fun setDownloadFolderUri(treeUri: String?) {
        appContext.opdsDataStore.edit { prefs ->
            if (treeUri.isNullOrBlank()) {
                prefs.remove(Keys.DOWNLOAD_FOLDER_URI)
            } else {
                prefs[Keys.DOWNLOAD_FOLDER_URI] = treeUri
            }
        }
    }

    internal suspend fun clearAllForTest() {
        appContext.opdsDataStore.edit { it.clear() }
    }

    internal suspend fun rawStoredJsonForTest(): String? {
        return appContext.opdsDataStore.data.first()[Keys.SERVERS_JSON]
    }

    private fun encodeRecords(records: List<StoredServerRecord>): String {
        val array = JSONArray()
        for (rec in records) {
            array.put(
                JSONObject().apply {
                    put("id", rec.id)
                    put("name", rec.name)
                    put("url", rec.url)
                    put("username", rec.username)
                    put("passwordEnc", rec.passwordEnc)
                    put("isConnected", rec.isConnected)
                    put("createdAt", rec.createdAt)
                }
            )
        }
        return array.toString()
    }

    private fun decodeRecords(raw: String?): List<StoredServerRecord> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            buildList(array.length()) {
                for (i in 0 until array.length()) {
                    val obj = array.optJSONObject(i) ?: continue
                    val id = obj.optString("id", "").trim()
                    val name = obj.optString("name", "").trim()
                    val url = obj.optString("url", "").trim()
                    if (id.isEmpty() || url.isEmpty()) continue
                    add(
                        StoredServerRecord(
                            id = id,
                            name = name.ifBlank { url },
                            url = url,
                            username = obj.optString("username", ""),
                            passwordEnc = obj.optString("passwordEnc", ""),
                            isConnected = obj.optBoolean("isConnected", false),
                            createdAt = obj.optLong("createdAt", 0L)
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    companion object {
        private fun selectDefaultCipher(): ApiKeyCipher {
            if (Build.FINGERPRINT.equals("robolectric", ignoreCase = true)) {
                return OpdsRobolectricCipher()
            }
            return OpdsKeyStoreAesGcmCipher()
        }
    }
}

private class OpdsKeyStoreAesGcmCipher(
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
        private const val KEY_ALIAS = "panelflow_opds_password_key_v1"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val GCM_TAG_LENGTH_BITS = 128
    }
}

private class OpdsRobolectricCipher : ApiKeyCipher {
    override fun encrypt(plainText: String): String {
        val bytes = plainText.toByteArray(Charsets.UTF_8)
        val obfuscated = ByteArray(bytes.size) { i -> (bytes[i].toInt() xor 0x3C).toByte() }
        return "opds_robo:" + Base64.encodeToString(obfuscated, Base64.NO_WRAP)
    }

    override fun decrypt(cipherPayload: String): String? {
        if (!cipherPayload.startsWith("opds_robo:")) return null
        val decoded = runCatching {
            Base64.decode(cipherPayload.removePrefix("opds_robo:"), Base64.NO_WRAP)
        }.getOrNull() ?: return null
        val restored = ByteArray(decoded.size) { i -> (decoded[i].toInt() xor 0x3C).toByte() }
        return String(restored, Charsets.UTF_8)
    }
}
