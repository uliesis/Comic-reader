package com.example

import android.content.Context
import android.content.Intent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.ReaderPreferences
import com.example.data.update.AppUpdater
import com.example.data.update.GitHubReleaseInfo
import com.example.data.update.UpdateCheckOutcome
import com.example.data.update.UpdateVersionComparator
import com.example.ui.library.AppUpdateUiState
import com.example.ui.library.PreferencesBottomSheet
import com.example.ui.theme.PanelFlowTheme
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AppUpdaterTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `debug build never runs automatic or manual network update checks`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val now = 1_750_000_000_000L

        assertFalse(
            AppUpdater.shouldRunAutomaticUpdateCheck(
                isDebugBuild = true,
                autoUpdateEnabled = true,
                autoUpdateWifiOnly = false,
                isWifiConnected = true,
                lastCheckAtMs = 0L,
                nowMs = now
            )
        )

        val updater = AppUpdater(
            context = context,
            isDebugBuild = true,
            currentVersionName = "1.0"
        )
        val networkCalled = AtomicBoolean(false)
        val outcome = updater.checkForUpdate(
            forceManual = true,
            skippedTag = "",
            fetchReleasesJson = {
                networkCalled.set(true)
                "[]"
            }
        )
        assertEquals(UpdateCheckOutcome.DisabledInDebug, outcome)
        assertFalse("Network fetcher must not be invoked in debug builds", networkCalled.get())
    }

    @Test
    fun `automatic check respects 24h interval toggle and wifi-only setting`() {
        val dayMs = AppUpdater.UPDATE_CHECK_INTERVAL_MS
        val now = 2_000_000_000_000L

        // First run ever (lastCheckAtMs == 0)
        assertTrue(
            AppUpdater.shouldRunAutomaticUpdateCheck(
                isDebugBuild = false,
                autoUpdateEnabled = true,
                autoUpdateWifiOnly = false,
                isWifiConnected = false,
                lastCheckAtMs = 0L,
                nowMs = now
            )
        )

        // Checked 2 hours ago -> skip
        assertFalse(
            AppUpdater.shouldRunAutomaticUpdateCheck(
                isDebugBuild = false,
                autoUpdateEnabled = true,
                autoUpdateWifiOnly = false,
                isWifiConnected = true,
                lastCheckAtMs = now - (2L * 60L * 60L * 1000L),
                nowMs = now
            )
        )

        // Checked 25 hours ago -> check
        assertTrue(
            AppUpdater.shouldRunAutomaticUpdateCheck(
                isDebugBuild = false,
                autoUpdateEnabled = true,
                autoUpdateWifiOnly = false,
                isWifiConnected = false,
                lastCheckAtMs = now - dayMs - 60_000L,
                nowMs = now
            )
        )

        // Wi-Fi only enabled without Wi-Fi -> skip
        assertFalse(
            AppUpdater.shouldRunAutomaticUpdateCheck(
                isDebugBuild = false,
                autoUpdateEnabled = true,
                autoUpdateWifiOnly = true,
                isWifiConnected = false,
                lastCheckAtMs = 0L,
                nowMs = now
            )
        )

        // Wi-Fi only enabled with Wi-Fi -> check
        assertTrue(
            AppUpdater.shouldRunAutomaticUpdateCheck(
                isDebugBuild = false,
                autoUpdateEnabled = true,
                autoUpdateWifiOnly = true,
                isWifiConnected = true,
                lastCheckAtMs = 0L,
                nowMs = now
            )
        )

        // Auto-check disabled -> skip
        assertFalse(
            AppUpdater.shouldRunAutomaticUpdateCheck(
                isDebugBuild = false,
                autoUpdateEnabled = false,
                autoUpdateWifiOnly = false,
                isWifiConnected = true,
                lastCheckAtMs = 0L,
                nowMs = now
            )
        )
    }

    @Test
    fun `version comparator handles semver tags accurately`() {
        assertTrue(UpdateVersionComparator.isNewerVersion("v1.2.0", "1.0"))
        assertTrue(UpdateVersionComparator.isNewerVersion("1.0.10", "1.0.2"))
        assertTrue(UpdateVersionComparator.isNewerVersion("v2.0", "1.9.9"))
        assertFalse(UpdateVersionComparator.isNewerVersion("v1.0.0", "1.0"))
        assertFalse(UpdateVersionComparator.isNewerVersion("0.9.5", "1.0"))
        assertFalse(UpdateVersionComparator.isNewerVersion("v2.0.0-beta.1", "1.0"))
    }

    @Test
    fun `github releases parser ignores prereleases and drafts and selects release apk`() {
        val sampleJson = """
            [
              {
                "tag_name": "v2.0.0-rc1",
                "draft": false,
                "prerelease": true,
                "body": "RC notes",
                "html_url": "https://github.com/uliesis/Comic-reader/releases/tag/v2.0.0-rc1",
                "assets": [
                  {"name": "PanelFlow-v2.0.0-rc1.apk", "browser_download_url": "https://example.com/rc.apk", "size": 1000}
                ]
              },
              {
                "tag_name": "v1.4.0",
                "draft": true,
                "prerelease": false,
                "body": "Draft notes",
                "html_url": "https://github.com/uliesis/Comic-reader/releases/tag/v1.4.0",
                "assets": [
                  {"name": "PanelFlow-v1.4.0.apk", "browser_download_url": "https://example.com/draft.apk", "size": 1000}
                ]
              },
              {
                "tag_name": "v1.2.0",
                "draft": false,
                "prerelease": false,
                "body": "- Soporte PDF\n- Mejoras",
                "html_url": "https://github.com/uliesis/Comic-reader/releases/tag/v1.2.0",
                "assets": [
                  {"name": "app-debug.apk", "browser_download_url": "https://example.com/debug.apk", "size": 500},
                  {"name": "PanelFlow-v1.2.0-release.apk", "browser_download_url": "https://example.com/release.apk", "size": 456789}
                ]
              },
              {
                "tag_name": "v1.1.0",
                "draft": false,
                "prerelease": false,
                "body": "Older",
                "html_url": "https://github.com/uliesis/Comic-reader/releases/tag/v1.1.0",
                "assets": [
                  {"name": "PanelFlow-v1.1.0.apk", "browser_download_url": "https://example.com/old.apk", "size": 400000}
                ]
              }
            ]
        """.trimIndent()

        val parsed = AppUpdater.parseLatestStableReleaseJson(sampleJson)
        assertNotNull(parsed)
        assertEquals("v1.2.0", parsed!!.tagName)
        assertEquals("1.2.0", parsed.normalizedVersion)
        assertEquals("https://example.com/release.apk", parsed.apkDownloadUrl)
        assertEquals("PanelFlow-v1.2.0-release.apk", parsed.apkFileName)
        assertEquals(456789L, parsed.apkSizeBytes)
        assertTrue(parsed.releaseNotes.contains("Soporte PDF"))
    }

    @Test
    fun `skipped tag suppresses automatic check but allows manual check`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val updater = AppUpdater(
            context = context,
            isDebugBuild = false,
            currentVersionName = "1.0"
        )
        val json = """
            [
              {
                "tag_name": "v1.2.0",
                "draft": false,
                "prerelease": false,
                "body": "Release notes",
                "html_url": "https://github.com/uliesis/Comic-reader/releases/tag/v1.2.0",
                "assets": [
                  {"name": "PanelFlow-v1.2.0.apk", "browser_download_url": "https://example.com/app.apk", "size": 1234}
                ]
              }
            ]
        """.trimIndent()

        val autoOutcome = updater.checkForUpdate(
            forceManual = false,
            skippedTag = "v1.2.0",
            fetchReleasesJson = { json }
        )
        assertTrue(autoOutcome is UpdateCheckOutcome.SkippedVersion)

        val manualOutcome = updater.checkForUpdate(
            forceManual = true,
            skippedTag = "v1.2.0",
            fetchReleasesJson = { json }
        )
        assertTrue(manualOutcome is UpdateCheckOutcome.UpdateAvailable)
    }

    @Test
    fun `cached apk avoids duplicate download and builds valid fileprovider install intent`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val updater = AppUpdater(
            context = context,
            isDebugBuild = false,
            currentVersionName = "1.0"
        )
        val updatesDir = File(context.cacheDir, "updates").apply { mkdirs() }
        val cachedApk = File(updatesDir, "PanelFlow-v9.9.9.apk")
        try {
            val payload = ByteArray(1024) { 0x42 }
            cachedApk.writeBytes(payload)

            val release = GitHubReleaseInfo(
                tagName = "v9.9.9",
                normalizedVersion = "9.9.9",
                releaseNotes = "Notes",
                apkDownloadUrl = "https://invalid.local/should-not-download.apk",
                apkFileName = "PanelFlow-v9.9.9.apk",
                apkSizeBytes = payload.size.toLong(),
                htmlUrl = ""
            )

            assertNotNull(updater.getDownloadedApkIfReady(release))
            val result = updater.downloadApk(release) { _, _, _ -> }
            assertTrue(result.isSuccess)
            assertEquals(cachedApk.absolutePath, result.getOrNull()?.absolutePath)

            val installIntent = updater.createInstallIntent(cachedApk)
            assertEquals(Intent.ACTION_VIEW, installIntent.action)
            assertEquals("application/vnd.android.package-archive", installIntent.type)
            assertTrue((installIntent.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION) != 0)
            assertEquals("content", installIntent.data?.scheme)
            assertTrue(installIntent.data.toString().contains("fileprovider"))
        } finally {
            cachedApk.delete()
        }
    }

    @Test
    fun `default AppUpdater uses BuildConfig version and monotonic versionCode`() = runBlocking {
        val currentVersion = BuildConfig.VERSION_NAME
        assertFalse(currentVersion.startsWith("v", ignoreCase = true))
        val parts = currentVersion.substringBefore('-').split('.').map { it.toInt() }
        assertTrue("Expected numeric semver in BuildConfig.VERSION_NAME, got $currentVersion", parts.size >= 2)
        val expectedCode = parts[0] * 10_000 + parts[1] * 100 + parts.getOrElse(2) { 0 }
        assertEquals(expectedCode, BuildConfig.VERSION_CODE)

        val nextMinorTag = "v${parts[0]}.${parts[1] + 1}.0"
        val prevPatchTag = if (parts.getOrElse(2) { 0 } > 0) {
            "v${parts[0]}.${parts[1]}.${parts[2] - 1}"
        } else {
            "v${(parts[0] - 1).coerceAtLeast(0)}.9.9"
        }
        assertTrue(UpdateVersionComparator.isNewerVersion(nextMinorTag, currentVersion))
        assertFalse(UpdateVersionComparator.isNewerVersion("v$currentVersion", currentVersion))
        assertFalse(UpdateVersionComparator.isNewerVersion(prevPatchTag, currentVersion))

        val context = ApplicationProvider.getApplicationContext<Context>()
        val updater = AppUpdater(context = context, isDebugBuild = false)

        val sameVersionJson = """
            [
              {
                "tag_name": "v$currentVersion",
                "draft": false,
                "prerelease": false,
                "body": "Current",
                "html_url": "https://github.com/uliesis/Comic-reader/releases/tag/v$currentVersion",
                "assets": [
                  {"name": "PanelFlow-v$currentVersion.apk", "browser_download_url": "https://example.com/current.apk", "size": 1000}
                ]
              }
            ]
        """.trimIndent()
        assertEquals(
            UpdateCheckOutcome.UpToDate,
            updater.checkForUpdate(forceManual = true, skippedTag = "") { sameVersionJson }
        )

        val newerReleaseJson = """
            [
              {
                "tag_name": "$nextMinorTag",
                "draft": false,
                "prerelease": false,
                "body": "Next",
                "html_url": "https://github.com/uliesis/Comic-reader/releases/tag/$nextMinorTag",
                "assets": [
                  {"name": "PanelFlow-$nextMinorTag.apk", "browser_download_url": "https://example.com/next.apk", "size": 1000}
                ]
              }
            ]
        """.trimIndent()
        val available = updater.checkForUpdate(forceManual = true, skippedTag = "") { newerReleaseJson }
        assertTrue(available is UpdateCheckOutcome.UpdateAvailable)
    }

    @Test
    fun `cleanupStaleApks removes cached apks up to current BuildConfig version`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val updatesDir = File(context.cacheDir, "updates").apply { mkdirs() }
        val staleOld = File(updatesDir, "PanelFlow-v1.8.0.apk").apply { writeBytes(byteArrayOf(1, 2, 3)) }
        val staleInstalled = File(updatesDir, "PanelFlow-v${BuildConfig.VERSION_NAME}.apk").apply { writeBytes(byteArrayOf(1, 2, 3)) }
        val partialTmp = File(updatesDir, "PanelFlow-v9.9.9.apk.tmp").apply { writeBytes(byteArrayOf(1)) }
        val newerKept = File(updatesDir, "PanelFlow-v9.9.9.apk").apply { writeBytes(byteArrayOf(1, 2, 3)) }

        try {
            val updater = AppUpdater(context = context, isDebugBuild = false)
            updater.cleanupStaleApks()
            assertFalse(staleOld.exists())
            assertFalse(staleInstalled.exists())
            assertFalse(partialTmp.exists())
            assertTrue(newerKept.exists())
        } finally {
            staleOld.delete()
            staleInstalled.delete()
            partialTmp.delete()
            newerKept.delete()
        }
    }

    @Test
    fun `settings sheet shows BuildConfig version and build in Acerca de and update check message`() {
        composeRule.setContent {
            PanelFlowTheme {
                PreferencesBottomSheet(
                    preferences = ReaderPreferences(),
                    updateState = AppUpdateUiState(
                        isReleaseBuild = true,
                        lastCheckMessage = "Tienes la versión ${BuildConfig.VERSION_NAME} (ya es la última)."
                    ),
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

        composeRule.onNodeWithTag("settings_about_version_text")
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithText("PanelFlow v${BuildConfig.VERSION_NAME} (build ${BuildConfig.VERSION_CODE})")
            .assertIsDisplayed()
        composeRule.onNodeWithTag("update_check_status_text")
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithText("Tienes la versión ${BuildConfig.VERSION_NAME} (ya es la última).")
            .assertIsDisplayed()
    }
}
