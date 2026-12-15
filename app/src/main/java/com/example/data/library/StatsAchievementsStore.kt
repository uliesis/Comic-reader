package com.example.data.library

import android.content.Context
import androidx.compose.runtime.Immutable
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.statsAchievementsDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "stats_achievements"
)

enum class ReadingAchievementId(val storageKey: String) {
    FIRST_COMIC("first_comic"),
    STREAK_7_DAYS("streak_7_days"),
    PAGES_100("pages_100"),
    MARATHON_50("marathon_50"),
    NIGHT_READER("night_reader"),
    EXPLORER_3_SERIES("explorer_3_series")
}

@Immutable
data class AchievementRecord(
    val unlockedAtMs: Long = 0L,
    val dialogShown: Boolean = false
) {
    val isUnlocked: Boolean
        get() = unlockedAtMs > 0L
}

class StatsAchievementsStore(private val context: Context) {

    private fun unlockedAtKey(id: ReadingAchievementId) =
        longPreferencesKey("achievement_unlocked_at_${id.storageKey}")

    private fun dialogShownKey(id: ReadingAchievementId) =
        booleanPreferencesKey("achievement_dialog_shown_${id.storageKey}")

    val recordsFlow: Flow<Map<ReadingAchievementId, AchievementRecord>> =
        context.applicationContext.statsAchievementsDataStore.data.map { prefs ->
            ReadingAchievementId.entries.associateWith { id ->
                AchievementRecord(
                    unlockedAtMs = prefs[unlockedAtKey(id)] ?: 0L,
                    dialogShown = prefs[dialogShownKey(id)] ?: false
                )
            }
        }

    suspend fun unlockMissing(
        ids: Collection<ReadingAchievementId>,
        unlockedAtMs: Long
    ) {
        if (ids.isEmpty()) return
        val safeTimestamp = unlockedAtMs.coerceAtLeast(1L)
        context.applicationContext.statsAchievementsDataStore.edit { prefs ->
            for (id in ids) {
                val key = unlockedAtKey(id)
                if ((prefs[key] ?: 0L) <= 0L) {
                    prefs[key] = safeTimestamp
                }
            }
        }
    }

    suspend fun markDialogShown(id: ReadingAchievementId) {
        context.applicationContext.statsAchievementsDataStore.edit { prefs ->
            prefs[dialogShownKey(id)] = true
        }
    }

    suspend fun clearAll() {
        context.applicationContext.statsAchievementsDataStore.edit { prefs ->
            prefs.clear()
        }
    }
}
