package com.example.data.telegram

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject

private val Context.telegramLocalDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "telegram_local_cache"
)

data class TelegramSelectedGroupPref(
    val chatId: Long,
    val title: String
)

data class TelegramCachedGroupFiles(
    val chatId: Long,
    val loadedAtMs: Long,
    val seriesGroups: List<TelegramSeriesGroup>
)

/**
 * Reactive persistence for the selected Telegram group (`chat_id` + title) and local cache of the
 * latest grouped comic list per chat (with last-loaded timestamp).
 * Does NOT store any credentials or secrets (those remain in [EncryptedTelegramStore]).
 */
interface TelegramCacheStore {
    val selectedGroupFlow: Flow<TelegramSelectedGroupPref?>
    suspend fun saveSelectedGroup(chatId: Long, title: String)
    suspend fun clearSelectedGroup()
    suspend fun readCachedSeries(chatId: Long): TelegramCachedGroupFiles?
    suspend fun saveCachedSeries(chatId: Long, series: List<TelegramSeriesGroup>, loadedAtMs: Long)
    suspend fun clearAllCaches()
}

class TelegramLocalDataStore(
    context: Context
) : TelegramCacheStore {

    private val dataStore = context.applicationContext.telegramLocalDataStore

    override val selectedGroupFlow: Flow<TelegramSelectedGroupPref?> =
        dataStore.data.map { prefs ->
            val chatId = prefs[KEY_SELECTED_CHAT_ID]
            val title = prefs[KEY_SELECTED_CHAT_TITLE]?.trim()
            if (chatId != null && !title.isNullOrEmpty()) {
                TelegramSelectedGroupPref(chatId = chatId, title = title)
            } else {
                null
            }
        }

    override suspend fun saveSelectedGroup(chatId: Long, title: String) {
        val cleanTitle = title.trim()
        dataStore.edit { prefs ->
            prefs[KEY_SELECTED_CHAT_ID] = chatId
            prefs[KEY_SELECTED_CHAT_TITLE] = cleanTitle
        }
    }

    override suspend fun clearSelectedGroup() {
        dataStore.edit { prefs ->
            prefs.remove(KEY_SELECTED_CHAT_ID)
            prefs.remove(KEY_SELECTED_CHAT_TITLE)
        }
    }

    override suspend fun readCachedSeries(chatId: Long): TelegramCachedGroupFiles? {
        val raw = runCatching {
            dataStore.data.first()[cacheKeyFor(chatId)]
        }.getOrNull() ?: return null
        if (raw.isBlank()) return null

        return runCatching { decodePayload(raw) }.getOrNull()
    }

    override suspend fun saveCachedSeries(
        chatId: Long,
        series: List<TelegramSeriesGroup>,
        loadedAtMs: Long
    ) {
        val encoded = runCatching { encodePayload(chatId, loadedAtMs, series) }.getOrNull() ?: return
        dataStore.edit { prefs ->
            prefs[cacheKeyFor(chatId)] = encoded
        }
    }

    override suspend fun clearAllCaches() {
        dataStore.edit { prefs ->
            prefs.clear()
        }
    }

    companion object {
        private val KEY_SELECTED_CHAT_ID = longPreferencesKey("tg_selected_chat_id")
        private val KEY_SELECTED_CHAT_TITLE = stringPreferencesKey("tg_selected_chat_title")

        private fun cacheKeyFor(chatId: Long): Preferences.Key<String> =
            stringPreferencesKey("tg_cached_series_$chatId")

        internal fun encodePayload(
            chatId: Long,
            loadedAtMs: Long,
            series: List<TelegramSeriesGroup>
        ): String {
            val root = JSONObject()
            root.put("chatId", chatId)
            root.put("loadedAtMs", loadedAtMs)
            val seriesArr = JSONArray()
            for (group in series) {
                val gObj = JSONObject()
                gObj.put("normalizedTag", group.normalizedTag)
                gObj.put("displayHashtag", group.displayHashtag)
                gObj.put("title", group.title)
                gObj.put("authors", group.authors)
                gObj.put("synopsis", group.synopsis)
                gObj.put("headerMessageId", group.headerMessageId)
                gObj.put("isUnassigned", group.isUnassigned)
                val filesArr = JSONArray()
                for (file in group.files) {
                    val fObj = JSONObject()
                    fObj.put("messageId", file.messageId)
                    fObj.put("fileId", file.fileId)
                    fObj.put("displayName", file.displayName)
                    fObj.put("originalFileName", file.originalFileName)
                    fObj.put("sizeBytes", file.sizeBytes)
                    fObj.put("formatName", file.format.name)
                    fObj.put("messageDateSec", file.messageDateSec)
                    if (file.issueNumber != null) {
                        fObj.put("issueNumber", file.issueNumber)
                    }
                    filesArr.put(fObj)
                }
                gObj.put("files", filesArr)
                seriesArr.put(gObj)
            }
            root.put("series", seriesArr)
            return root.toString()
        }

        internal fun decodePayload(raw: String): TelegramCachedGroupFiles {
            val root = JSONObject(raw)
            val chatId = root.getLong("chatId")
            val loadedAtMs = root.optLong("loadedAtMs", 0L)
            val seriesArr = root.optJSONArray("series") ?: JSONArray()
            val groups = ArrayList<TelegramSeriesGroup>(seriesArr.length())
            for (i in 0 until seriesArr.length()) {
                val gObj = seriesArr.getJSONObject(i)
                val filesArr = gObj.optJSONArray("files") ?: JSONArray()
                val files = ArrayList<TelegramComicFile>(filesArr.length())
                for (j in 0 until filesArr.length()) {
                    val fObj = filesArr.getJSONObject(j)
                    val formatName = fObj.optString("formatName", TelegramComicFormat.CBZ.name)
                    val format = runCatching { TelegramComicFormat.valueOf(formatName) }
                        .getOrDefault(TelegramComicFormat.CBZ)
                    val issueNum = if (fObj.has("issueNumber") && !fObj.isNull("issueNumber")) {
                        fObj.optDouble("issueNumber").takeIf { !it.isNaN() }
                    } else {
                        null
                    }
                    files.add(
                        TelegramComicFile(
                            messageId = fObj.getLong("messageId"),
                            fileId = fObj.optInt("fileId", 0),
                            displayName = fObj.optString("displayName", ""),
                            originalFileName = fObj.optString("originalFileName", ""),
                            sizeBytes = fObj.optLong("sizeBytes", 0L),
                            format = format,
                            messageDateSec = fObj.optInt("messageDateSec", 0),
                            issueNumber = issueNum
                        )
                    )
                }
                groups.add(
                    TelegramSeriesGroup(
                        normalizedTag = gObj.optString("normalizedTag", ""),
                        displayHashtag = gObj.optString("displayHashtag", ""),
                        title = gObj.optString("title", ""),
                        authors = gObj.optString("authors", ""),
                        synopsis = gObj.optString("synopsis", ""),
                        headerMessageId = gObj.optLong("headerMessageId", 0L),
                        files = files,
                        isUnassigned = gObj.optBoolean("isUnassigned", false)
                    )
                )
            }
            return TelegramCachedGroupFiles(
                chatId = chatId,
                loadedAtMs = loadedAtMs,
                seriesGroups = groups
            )
        }
    }
}
