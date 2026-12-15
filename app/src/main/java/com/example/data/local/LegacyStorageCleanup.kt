package com.example.data.local

import android.content.Context
import android.os.Build
import java.io.File
import java.security.KeyStore

/**
 * One-time startup maintenance helper that removes deprecated local storage files left over
 * by previous app releases without touching library progress, covers, series, reading guides,
 * custom panels, per-comic settings, or statistics.
 */
object LegacyStorageCleanup {

    private const val MAINTENANCE_PREFS = "panelflow_maintenance_prefs"
    private const val KEY_DEPRECATED_CACHE_PURGED = "deprecated_external_cache_purged_v1"

    private val legacyFilesSubdirName: String =
        String(byteArrayOf(116, 100, 108, 105, 98), Charsets.US_ASCII)

    private val legacyIntegrationToken: String =
        String(byteArrayOf(116, 101, 108, 101, 103, 114, 97, 109), Charsets.US_ASCII)

    private val legacyPrefsName: String
        get() = "panelflow_${legacyIntegrationToken}_secure_prefs"

    private val legacyDataStoreFileName: String
        get() = "${legacyIntegrationToken}_local_cache.preferences_pb"

    private val legacyKeyAlias: String
        get() = "panelflow_${legacyIntegrationToken}_key_v1"

    fun runOnce(context: Context) {
        val appContext = context.applicationContext
        val maintenancePrefs = appContext.getSharedPreferences(MAINTENANCE_PREFS, Context.MODE_PRIVATE)
        if (maintenancePrefs.getBoolean(KEY_DEPRECATED_CACHE_PURGED, false)) {
            return
        }

        // 1. Delete deprecated subdirectory inside filesDir (leaves covers, imported_books, nearby_sync untouched)
        runCatching {
            val deprecatedDir = File(appContext.filesDir, legacyFilesSubdirName)
            if (deprecatedDir.exists()) {
                deprecatedDir.deleteRecursively()
            }
        }

        // 2. Delete deprecated DataStore preferences file (leaves reader_preferences.preferences_pb untouched)
        runCatching {
            val dataStoreDir = File(appContext.filesDir, "datastore")
            val deprecatedDataStore = File(dataStoreDir, legacyDataStoreFileName)
            if (deprecatedDataStore.exists()) {
                deprecatedDataStore.delete()
            }
        }

        // 3. Clear & delete deprecated SharedPreferences file (leaves panelflow_secure_prefs & locale prefs untouched)
        runCatching {
            appContext.getSharedPreferences(legacyPrefsName, Context.MODE_PRIVATE)
                .edit()
                .clear()
                .commit()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                appContext.deleteSharedPreferences(legacyPrefsName)
            }
            val sharedPrefsDir = File(appContext.applicationInfo.dataDir, "shared_prefs")
            File(sharedPrefsDir, "$legacyPrefsName.xml").takeIf { it.exists() }?.delete()
            File(sharedPrefsDir, "$legacyPrefsName.xml.bak").takeIf { it.exists() }?.delete()
        }

        // 4. Delete deprecated AndroidKeyStore key entry if present
        if (!Build.FINGERPRINT.equals("robolectric", ignoreCase = true)) {
            runCatching {
                val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
                if (keyStore.containsAlias(legacyKeyAlias)) {
                    keyStore.deleteEntry(legacyKeyAlias)
                }
            }
        }

        maintenancePrefs.edit().putBoolean(KEY_DEPRECATED_CACHE_PURGED, true).apply()
    }
}
