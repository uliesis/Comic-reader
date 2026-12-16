package com.example

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import com.example.data.archive.AppCacheManager
import com.example.data.archive.ComicArchiveReader
import com.example.data.local.EncryptedApiKeyStore
import com.example.data.local.ReaderPreferences
import com.example.model.AppLanguage
import com.example.ui.i18n.AppLocaleManager
import com.example.ui.i18n.ProvideAppLocale
import com.example.ui.library.PreferencesBottomSheet
import com.example.ui.theme.PanelFlowTheme
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.io.RandomAccessFile

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class CacheManagementTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var context: Context
    private lateinit var archiveCacheDir: File

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        archiveCacheDir = File(context.cacheDir, "archive_cache").apply { mkdirs() }
        cleanDir(context.cacheDir)
        archiveCacheDir.mkdirs()
        AppLocaleManager.persistLanguageSync(context, AppLanguage.ENGLISH)
    }

    @After
    fun tearDown() {
        cleanDir(context.cacheDir)
        File(context.filesDir, "covers").deleteRecursively()
        File(context.filesDir, "imported_books").deleteRecursively()
        File(context.filesDir, "nearby_sync").deleteRecursively()
        EncryptedApiKeyStore(context).clearComicVineApiKey()
        AppLocaleManager.persistLanguageSync(context, AppLanguage.ENGLISH)
    }

    private fun cleanDir(dir: File) {
        dir.listFiles()?.forEach { it.deleteRecursively() }
    }

    private fun createSizedFile(file: File, sizeBytes: Long, lastModifiedMs: Long): File {
        file.parentFile?.mkdirs()
        RandomAccessFile(file, "rw").use { raf ->
            raf.setLength(sizeBytes)
        }
        file.setLastModified(lastModifiedMs)
        return file
    }

    @Test
    fun trimArchiveCacheEnforces200MbAnd2FilesDeletingOldestFirst() {
        val reader = ComicArchiveReader(context)
        val mb = 1024L * 1024L

        val f1 = createSizedFile(File(archiveCacheDir, "hash1.archive"), 50L * mb, 1_000L)
        val m1 = File(archiveCacheDir, "hash1.meta").apply { writeText("1") }
        val f2 = createSizedFile(File(archiveCacheDir, "hash2.archive"), 60L * mb, 2_000L)
        val m2 = File(archiveCacheDir, "hash2.meta").apply { writeText("2") }
        val f3 = createSizedFile(File(archiveCacheDir, "hash3.archive"), 70L * mb, 3_000L)
        val m3 = File(archiveCacheDir, "hash3.meta").apply { writeText("3") }

        // Total is 180 MB (<= 200 MB) but 3 files (> 2) -> oldest (hash1) must be evicted
        reader.trimArchiveCacheIfNeeded(protectedHash = "hash3")

        assertFalse("Oldest archive should be evicted when > 2 files", f1.exists())
        assertFalse("Oldest meta should be evicted alongside archive", m1.exists())
        assertTrue("Second newest archive should stay", f2.exists())
        assertTrue(m2.exists())
        assertTrue("Current archive should stay", f3.exists())
        assertTrue(m3.exists())
    }

    @Test
    fun trimArchiveCacheProtectsCurrent300MbFileWhileEvictingOlderOnes() {
        val reader = ComicArchiveReader(context)
        val mb = 1024L * 1024L

        val old1 = createSizedFile(File(archiveCacheDir, "old1.archive"), 150L * mb, 1_000L)
        val old1Meta = File(archiveCacheDir, "old1.meta").apply { writeText("1") }
        val old2 = createSizedFile(File(archiveCacheDir, "old2.archive"), 150L * mb, 2_000L)
        val old2Meta = File(archiveCacheDir, "old2.meta").apply { writeText("2") }
        val current300 = createSizedFile(File(archiveCacheDir, "current300.archive"), 300L * mb, 3_000L)
        val currentMeta = File(archiveCacheDir, "current300.meta").apply { writeText("3") }

        reader.trimArchiveCacheIfNeeded(protectedHash = "current300")

        assertFalse("Older 150MB file 1 should be deleted", old1.exists())
        assertFalse(old1Meta.exists())
        assertFalse("Older 150MB file 2 should be deleted", old2.exists())
        assertFalse(old2Meta.exists())
        assertTrue("Current 300MB archive must NEVER be deleted", current300.exists())
        assertTrue(currentMeta.exists())
    }

    @Test
    fun trimArchiveCacheKeepsSingleOver1GbCurrentFileAndEvictsItWhenNextComicOpens() {
        val reader = ComicArchiveReader(context)
        val mb = 1024L * 1024L

        // Step 1: Single > 1 GB current comic in cache -> must NOT delete itself
        val giant = createSizedFile(File(archiveCacheDir, "giant1gb.archive"), 1_100L * mb, 1_000L)
        val giantMeta = File(archiveCacheDir, "giant1gb.meta").apply { writeText("giant") }

        reader.trimArchiveCacheIfNeeded(protectedHash = "giant1gb")

        assertTrue("Single > 1 GB current archive must stay", giant.exists())
        assertTrue(giantMeta.exists())

        // Step 2: Next comic opens -> giant > 1 GB is now the oldest non-protected file and MUST be deleted
        val nextComic = createSizedFile(File(archiveCacheDir, "next50mb.archive"), 50L * mb, 2_000L)
        val nextMeta = File(archiveCacheDir, "next50mb.meta").apply { writeText("next") }

        reader.trimArchiveCacheIfNeeded(protectedHash = "next50mb")

        assertFalse("Previous > 1 GB archive must be deleted when opening next comic", giant.exists())
        assertFalse(giantMeta.exists())
        assertTrue("New current comic must remain", nextComic.exists())
        assertTrue(nextMeta.exists())
    }

    @Test
    fun clearAppCacheRemovesOnlyAllowedCacheDirItemsAndNeverTouchesUserData() = runBlocking {
        val mb = 1024L * 1024L

        // 1) archive_cache (.archive, .meta, .tmp)
        val cachedArchive = createSizedFile(File(archiveCacheDir, "abc.archive"), 10L * mb, 1_000L)
        val cachedMeta = File(archiveCacheDir, "abc.meta").apply { writeText("123:456") }
        val cachedTmp = createSizedFile(File(archiveCacheDir, "abc.tmp"), 2L * mb, 1_000L)

        // 2) updates: stale APK + .tmp should be deleted; installed current version APK must stay!
        val updatesDir = File(context.cacheDir, "updates").apply { mkdirs() }
        val staleApk = createSizedFile(File(updatesDir, "PanelFlow-v1.0.0.apk"), 5L * mb, 1_000L)
        val staleTmp = createSizedFile(File(updatesDir, "PanelFlow-v1.7.0.apk.tmp"), 1L * mb, 1_000L)
        val currentVersionApk = createSizedFile(File(updatesDir, "PanelFlow-v1.6.1.apk"), 8L * mb, 2_000L)

        // 3) nearby_sync temp files in cacheDir
        val nearbyCacheDir = File(context.cacheDir, "nearby_sync").apply { mkdirs() }
        val nearbyTmp = createSizedFile(File(nearbyCacheDir, "panelflow_comic_123.json"), 1L * mb, 1_000L)

        // 4) Coil cache folder in cacheDir
        val coilCacheDir = File(context.cacheDir, "image_cache").apply { mkdirs() }
        val coilEntry = createSizedFile(File(coilCacheDir, "cached_cover.1"), 3L * mb, 1_000L)

        // 5) recap_shares in cacheDir
        val recapSharesDir = File(context.cacheDir, "recap_shares").apply { mkdirs() }
        val recapPng = createSizedFile(File(recapSharesDir, "panelflow_recap_2026_card_1.png"), 1L * mb, 1_000L)

        // Protected user data outside cacheDir that MUST NEVER be touched
        val coversDir = File(context.filesDir, "covers").apply { mkdirs() }
        val savedCover = File(coversDir, "cover_1.jpg").apply { writeText("cover-data") }
        val importedDir = File(context.filesDir, "imported_books").apply { mkdirs() }
        val importedComic = File(importedDir, "Batman.cbz").apply { writeText("cbz-data") }
        val safetyBackupDir = File(context.filesDir, "nearby_sync").apply { mkdirs() }
        val safetyBackup = File(safetyBackupDir, "pre_import_safety_backup.json").apply { writeText("{}") }
        val keyStore = EncryptedApiKeyStore(context)
        keyStore.saveComicVineApiKey("MY_COMIC_VINE_SECRET_KEY")

        val measuredBefore = AppCacheManager.calculateClearableCacheBytes(
            context = context,
            currentVersionName = "1.6.1"
        )
        // Must include archive (12MB) + stale updates (6MB) + nearby_sync (1MB) + coil (3MB) + recap (1MB) = >= 23MB,
        // and must NOT include currentVersionApk (8MB)
        assertTrue("Expected at least 23 MB clearable cache, got $measuredBefore", measuredBefore >= 23L * mb)
        assertTrue("Current installed APK should not be counted as clearable", measuredBefore < 30L * mb)

        val freed = AppCacheManager.clearAppCache(
            context = context,
            currentVersionName = "1.6.1"
        )
        assertTrue("Expected freed bytes >= 20 MB, got $freed", freed >= 20L * mb)

        // Verify all 5 cache targets cleaned
        assertFalse(cachedArchive.exists())
        assertFalse(cachedMeta.exists())
        assertFalse(cachedTmp.exists())
        assertFalse(staleApk.exists())
        assertFalse(staleTmp.exists())
        assertFalse(nearbyTmp.exists())
        assertFalse(recapPng.exists())
        // Current installed version APK MUST be preserved
        assertTrue("Installed version APK must NOT be deleted", currentVersionApk.exists())

        // Verify protected files & API key are untouched
        assertTrue("filesDir/covers must never be deleted", savedCover.exists())
        assertTrue("filesDir/imported_books must never be deleted", importedComic.exists())
        assertTrue("filesDir/nearby_sync safety backup must never be deleted", safetyBackup.exists())
        assertEquals("MY_COMIC_VINE_SECRET_KEY", keyStore.readComicVineApiKeyForRequest())

        // Re-verify Coil cache entry was cleared (either via DiskCache.clear() or fallback folder delete)
        assertFalse("Coil cache entry should be cleared", coilEntry.exists())
    }

    @Test
    fun settingsClearCacheButtonShowsConfirmationDialogAndFreesCacheInSpanish() {
        val mb = 1024L * 1024L
        val cachedArchive = createSizedFile(File(archiveCacheDir, "test_comic.archive"), 25L * mb, 1_000L)
        AppLocaleManager.setLanguage(AppLanguage.SPANISH)

        composeRule.setContent {
            ProvideAppLocale(language = AppLanguage.SPANISH) {
                PanelFlowTheme {
                    PreferencesBottomSheet(
                        preferences = ReaderPreferences(appLanguage = AppLanguage.SPANISH),
                        onDismiss = {},
                        onDefaultModeChange = {},
                        onDefaultTypeChange = {},
                        onShowGuidesChange = {},
                        onDimOutsideChange = {},
                        onAutoRotateWidePanelsChange = {},
                        onPanelSwipeActionChange = {},
                        onThemeModeChange = {},
                        onDoubleTapZoomChange = {},
                        onPageTurnAnimationChange = {},
                        onPanelTransitionAnimatedChange = {}
                    )
                }
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("settings_clear_cache_button").performScrollTo()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("settings_clear_cache_button").assertIsDisplayed().performClick()

        composeRule.waitUntil(timeoutMillis = 5_000L) {
            runCatching {
                composeRule.onNodeWithTag("confirm_clear_cache_button").assertIsDisplayed()
                true
            }.getOrDefault(false)
        }

        composeRule.onNodeWithText("Limpiar").assertIsDisplayed()
        composeRule.onNodeWithText("Cancelar").assertIsDisplayed()
        composeRule.onNodeWithTag("confirm_clear_cache_button").performClick()

        composeRule.waitUntil(timeoutMillis = 5_000L) {
            runCatching {
                composeRule.onNodeWithTag("clear_cache_status_text").assertExists()
                true
            }.getOrDefault(false)
        }

        assertFalse("Archive cache file must be deleted after confirming", cachedArchive.exists())
        composeRule.onNodeWithTag("clear_cache_status_text").performScrollTo()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Liberaste 25 MB", substring = true).assertIsDisplayed()
    }
}
