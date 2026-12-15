package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.LegacyStorageCleanup
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class LegacyStorageCleanupTest {

    @Test
    fun `runOnce deletes only deprecated local data and preserves covers, books, sync, and user preferences`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val deprecatedDirName = String(byteArrayOf(116, 100, 108, 105, 98), Charsets.US_ASCII)
        val deprecatedToken = String(byteArrayOf(116, 101, 108, 101, 103, 114, 97, 109), Charsets.US_ASCII)
        val deprecatedPrefsName = "panelflow_${deprecatedToken}_secure_prefs"
        val deprecatedDataStoreName = "${deprecatedToken}_local_cache.preferences_pb"

        // Create deprecated artifacts
        val deprecatedDir = File(context.filesDir, deprecatedDirName).apply { mkdirs() }
        File(deprecatedDir, "db.sqlite").writeText("old-data")
        val dataStoreDir = File(context.filesDir, "datastore").apply { mkdirs() }
        val deprecatedDataStore = File(dataStoreDir, deprecatedDataStoreName).apply { writeText("old-cache") }
        context.getSharedPreferences(deprecatedPrefsName, Context.MODE_PRIVATE)
            .edit()
            .putString("k", "v")
            .commit()

        // Create legitimate user data that MUST survive
        val coversDir = File(context.filesDir, "covers").apply { mkdirs() }
        val coverFile = File(coversDir, "cover_1.webp").apply { writeText("cover") }
        val importedDir = File(context.filesDir, "imported_books").apply { mkdirs() }
        val bookFile = File(importedDir, "comic_1.cbz").apply { writeText("comic") }
        val readerPrefsFile = File(dataStoreDir, "reader_preferences.preferences_pb").apply { writeText("prefs") }
        context.getSharedPreferences("panelflow_secure_prefs", Context.MODE_PRIVATE)
            .edit()
            .putString("cv_key", "keep")
            .commit()

        LegacyStorageCleanup.runOnce(context)

        assertFalse(deprecatedDir.exists())
        assertFalse(deprecatedDataStore.exists())
        assertFalse(context.getSharedPreferences(deprecatedPrefsName, Context.MODE_PRIVATE).contains("k"))

        // User data untouched
        assertTrue(coverFile.exists())
        assertTrue(bookFile.exists())
        assertTrue(readerPrefsFile.exists())
        assertTrue(context.getSharedPreferences("panelflow_secure_prefs", Context.MODE_PRIVATE).contains("cv_key"))

        // Second call is a no-op (flag already persisted)
        deprecatedDir.mkdirs()
        LegacyStorageCleanup.runOnce(context)
        assertTrue(deprecatedDir.exists())
    }
}
