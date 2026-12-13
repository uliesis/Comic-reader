package com.example.data.update

import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.runtime.Immutable
import androidx.core.content.FileProvider
import com.example.BuildConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import kotlin.coroutines.coroutineContext
import kotlin.math.max

@Immutable
data class GitHubReleaseInfo(
    val tagName: String,
    val normalizedVersion: String,
    val releaseNotes: String,
    val apkDownloadUrl: String,
    val apkFileName: String,
    val apkSizeBytes: Long,
    val htmlUrl: String
)

sealed interface UpdateCheckOutcome {
    data object DisabledInDebug : UpdateCheckOutcome
    data class UpdateAvailable(val release: GitHubReleaseInfo) : UpdateCheckOutcome
    data class SkippedVersion(val release: GitHubReleaseInfo) : UpdateCheckOutcome
    data object UpToDate : UpdateCheckOutcome
    data object Error : UpdateCheckOutcome
}

object UpdateVersionComparator {
    private val PRE_RELEASE_MARKER_REGEX = Regex("(?i)(alpha|beta|rc|pre|dev|snapshot)")

    fun normalizeTag(rawTag: String): String {
        return rawTag.trim().trimStart('v', 'V').trim()
    }

    fun isPreReleaseTag(rawTag: String): Boolean {
        val afterDigits = rawTag.trim().substringAfter('-', "")
        return afterDigits.isNotBlank() && PRE_RELEASE_MARKER_REGEX.containsMatchIn(afterDigits)
    }

    fun parseNumericParts(rawVersion: String): List<Int> {
        val core = normalizeTag(rawVersion)
            .substringBefore('+')
            .substringBefore('-')
            .trim()
        if (core.isEmpty()) return emptyList()
        val segments = core.split('.')
        val parsed = ArrayList<Int>(segments.size)
        for (segment in segments) {
            val digits = segment.takeWhile { it.isDigit() }
            if (digits.isEmpty()) return emptyList()
            parsed.add(digits.toIntOrNull() ?: return emptyList())
        }
        return parsed
    }

    fun compareVersions(a: String, b: String): Int {
        val aParts = parseNumericParts(a)
        val bParts = parseNumericParts(b)
        if (aParts.isEmpty() && bParts.isEmpty()) return 0
        if (aParts.isEmpty()) return -1
        if (bParts.isEmpty()) return 1
        val len = max(aParts.size, bParts.size)
        for (i in 0 until len) {
            val av = aParts.getOrElse(i) { 0 }
            val bv = bParts.getOrElse(i) { 0 }
            if (av != bv) return av.compareTo(bv)
        }
        return 0
    }

    fun isNewerVersion(candidateTag: String, currentVersion: String): Boolean {
        if (isPreReleaseTag(candidateTag)) return false
        return compareVersions(candidateTag, currentVersion) > 0
    }

    fun tagsMatch(firstTag: String, secondTag: String): Boolean {
        if (firstTag.isBlank() || secondTag.isBlank()) return false
        return firstTag.equals(secondTag, ignoreCase = true) ||
            normalizeTag(firstTag).equals(normalizeTag(secondTag), ignoreCase = true)
    }
}

class AppUpdater(
    private val context: Context,
    private val isDebugBuild: Boolean = BuildConfig.DEBUG,
    private val currentVersionName: String = BuildConfig.VERSION_NAME
) {

    private val updatesDir = File(context.cacheDir, "updates").apply { mkdirs() }

    fun isReleaseBuild(): Boolean = !isDebugBuild

    fun isOnline(): Boolean {
        return runCatching {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                ?: return@runCatching true
            val network = cm.activeNetwork ?: return@runCatching false
            val caps = cm.getNetworkCapabilities(network) ?: return@runCatching false
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        }.getOrDefault(true)
    }

    fun isWifiConnected(): Boolean {
        return runCatching {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                ?: return@runCatching false
            val network = cm.activeNetwork ?: return@runCatching false
            val caps = cm.getNetworkCapabilities(network) ?: return@runCatching false
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
        }.getOrDefault(false)
    }

    suspend fun checkForUpdate(
        forceManual: Boolean,
        skippedTag: String,
        fetchReleasesJson: (suspend () -> String)? = null
    ): UpdateCheckOutcome {
        if (isDebugBuild) {
            return UpdateCheckOutcome.DisabledInDebug
        }
        return withContext(Dispatchers.IO) {
            try {
                cleanupStaleApks()
                if (fetchReleasesJson == null && !isOnline()) {
                    return@withContext UpdateCheckOutcome.Error
                }
                val body = fetchReleasesJson?.invoke() ?: fetchUrlText(GITHUB_RELEASES_API_URL)
                val latestStable = parseLatestStableReleaseJson(body)
                    ?: return@withContext UpdateCheckOutcome.UpToDate

                if (!UpdateVersionComparator.isNewerVersion(latestStable.tagName, currentVersionName)) {
                    return@withContext UpdateCheckOutcome.UpToDate
                }

                if (!forceManual && UpdateVersionComparator.tagsMatch(latestStable.tagName, skippedTag)) {
                    return@withContext UpdateCheckOutcome.SkippedVersion(latestStable)
                }

                UpdateCheckOutcome.UpdateAvailable(latestStable)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                UpdateCheckOutcome.Error
            }
        }
    }

    suspend fun downloadApk(
        release: GitHubReleaseInfo,
        onProgress: (fraction: Float?, downloadedBytes: Long, totalBytes: Long) -> Unit
    ): Result<File> = withContext(Dispatchers.IO) {
        if (isDebugBuild) {
            return@withContext Result.failure(IllegalStateException("Updates disabled in debug build"))
        }
        updatesDir.mkdirs()
        val destFile = apkFileForRelease(release)
        if (isAlreadyDownloaded(destFile, release.apkSizeBytes)) {
            val size = destFile.length()
            onProgress(1f, size, size)
            return@withContext Result.success(destFile)
        }

        // Remove stale APKs / partial downloads for other versions
        updatesDir.listFiles()?.forEach { existing ->
            if (existing.isFile && existing.absolutePath != destFile.absolutePath) {
                runCatching { existing.delete() }
            }
        }

        val tempFile = File(updatesDir, "${destFile.name}.tmp")
        if (tempFile.exists()) {
            runCatching { tempFile.delete() }
        }

        var connection: HttpURLConnection? = null
        try {
            connection = openFollowingRedirects(release.apkDownloadUrl, acceptHeader = "application/octet-stream")
            val code = connection.responseCode
            if (code !in 200..299) {
                return@withContext Result.failure(IllegalStateException("HTTP $code downloading update"))
            }

            val totalBytes = connection.contentLengthLong.let { headerLen ->
                if (headerLen > 0L) headerLen else release.apkSizeBytes
            }
            var downloadedBytes = 0L
            var lastReportedPct = -1

            onProgress(if (totalBytes > 0L) 0f else null, 0L, totalBytes)

            connection.inputStream.use { input ->
                FileOutputStream(tempFile).use { output ->
                    val buffer = ByteArray(16 * 1024)
                    while (true) {
                        coroutineContext.ensureActive()
                        val read = input.read(buffer)
                        if (read <= 0) break
                        output.write(buffer, 0, read)
                        downloadedBytes += read
                        if (totalBytes > 0L) {
                            val pct = ((downloadedBytes * 100L) / totalBytes).toInt().coerceIn(0, 100)
                            if (pct != lastReportedPct) {
                                lastReportedPct = pct
                                onProgress((downloadedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f), downloadedBytes, totalBytes)
                            }
                        } else if (downloadedBytes % (128 * 1024) < buffer.size) {
                            onProgress(null, downloadedBytes, -1L)
                        }
                    }
                    output.flush()
                }
            }

            if (tempFile.length() <= 0L) {
                runCatching { tempFile.delete() }
                return@withContext Result.failure(IllegalStateException("Downloaded APK is empty"))
            }

            if (destFile.exists()) {
                runCatching { destFile.delete() }
            }
            if (!tempFile.renameTo(destFile)) {
                tempFile.copyTo(destFile, overwrite = true)
                runCatching { tempFile.delete() }
            }

            val finalSize = destFile.length()
            onProgress(1f, finalSize, finalSize)
            Result.success(destFile)
        } catch (e: CancellationException) {
            runCatching { tempFile.delete() }
            throw e
        } catch (e: Throwable) {
            runCatching { tempFile.delete() }
            Result.failure(e)
        } finally {
            runCatching { connection?.disconnect() }
        }
    }

    fun getDownloadedApkIfReady(release: GitHubReleaseInfo): File? {
        val file = apkFileForRelease(release)
        return if (isAlreadyDownloaded(file, release.apkSizeBytes)) file else null
    }

    /**
     * Deletes partial downloads and cached APKs whose version is already installed or older,
     * ensuring post-update launches never see stale cached update packages.
     */
    fun cleanupStaleApks() {
        val files = updatesDir.listFiles() ?: return
        for (file in files) {
            if (!file.isFile) continue
            val name = file.name
            if (name.endsWith(".tmp")) {
                runCatching { file.delete() }
                continue
            }
            if (name.startsWith("PanelFlow-") && name.endsWith(".apk")) {
                val cachedTag = name.removePrefix("PanelFlow-").removeSuffix(".apk")
                val hasNumericVersion = UpdateVersionComparator.parseNumericParts(cachedTag).isNotEmpty()
                if (hasNumericVersion && !UpdateVersionComparator.isNewerVersion(cachedTag, currentVersionName)) {
                    runCatching { file.delete() }
                }
            }
        }
    }

    private fun apkFileForRelease(release: GitHubReleaseInfo): File {
        val safeTag = release.tagName.replace(Regex("[^A-Za-z0-9._-]"), "_").ifBlank { "latest" }
        return File(updatesDir, "PanelFlow-$safeTag.apk")
    }

    private fun isAlreadyDownloaded(file: File, expectedSize: Long): Boolean {
        if (!file.exists() || !file.isFile || file.length() <= 0L) return false
        return expectedSize <= 0L || file.length() == expectedSize
    }

    fun canInstallPackages(): Boolean {
        return Build.VERSION.SDK_INT < Build.VERSION_CODES.O ||
            context.packageManager.canRequestPackageInstalls()
    }

    fun createInstallIntent(apkFile: File): Intent {
        val contentUri = FileProvider.getUriForFile(
            context,
            "${BuildConfig.APPLICATION_ID}.fileprovider",
            apkFile
        )
        return Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(contentUri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    fun createUnknownSourcesSettingsIntent(): Intent {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}")
            ).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        } else {
            Intent(Settings.ACTION_SECURITY_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }
    }

    private fun fetchUrlText(urlString: String): String {
        var connection: HttpURLConnection? = null
        return try {
            connection = openFollowingRedirects(urlString, acceptHeader = "application/vnd.github+json")
            val code = connection.responseCode
            if (code !in 200..299) {
                throw IllegalStateException("HTTP $code")
            }
            connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } finally {
            runCatching { connection?.disconnect() }
        }
    }

    private fun openFollowingRedirects(
        urlString: String,
        acceptHeader: String,
        maxRedirects: Int = 5
    ): HttpURLConnection {
        var currentUrl = urlString
        for (hop in 0..maxRedirects) {
            val conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                connectTimeout = 15_000
                readTimeout = 25_000
                instanceFollowRedirects = false
                setRequestProperty("Accept", acceptHeader)
                setRequestProperty("User-Agent", "PanelFlow-Android/${BuildConfig.VERSION_NAME}")
            }
            val code = conn.responseCode
            if (code == HttpURLConnection.HTTP_MOVED_TEMP ||
                code == HttpURLConnection.HTTP_MOVED_PERM ||
                code == HttpURLConnection.HTTP_SEE_OTHER ||
                code == 307 ||
                code == 308
            ) {
                val location = conn.getHeaderField("Location")
                conn.disconnect()
                if (location.isNullOrBlank()) {
                    throw IllegalStateException("Redirect missing Location header")
                }
                currentUrl = URL(URL(currentUrl), location).toString()
            } else {
                return conn
            }
        }
        throw IllegalStateException("Too many HTTP redirects")
    }

    companion object {
        const val GITHUB_REPO_OWNER = "uliesis"
        const val GITHUB_REPO_NAME = "Comic-reader"
        const val GITHUB_RELEASES_API_URL =
            "https://api.github.com/repos/$GITHUB_REPO_OWNER/$GITHUB_REPO_NAME/releases?per_page=10"
        const val UPDATE_CHECK_INTERVAL_MS = 24L * 60L * 60L * 1000L

        fun shouldRunAutomaticUpdateCheck(
            isDebugBuild: Boolean,
            autoUpdateEnabled: Boolean,
            autoUpdateWifiOnly: Boolean,
            isWifiConnected: Boolean,
            lastCheckAtMs: Long,
            nowMs: Long
        ): Boolean {
            if (isDebugBuild) return false
            if (!autoUpdateEnabled) return false
            if (autoUpdateWifiOnly && !isWifiConnected) return false
            if (lastCheckAtMs > 0L && (nowMs - lastCheckAtMs) < UPDATE_CHECK_INTERVAL_MS) return false
            return true
        }

        fun parseLatestStableReleaseJson(jsonArrayString: String): GitHubReleaseInfo? {
            val array = runCatching { JSONArray(jsonArrayString) }.getOrNull() ?: return null
            val candidates = mutableListOf<GitHubReleaseInfo>()
            for (i in 0 until array.length()) {
                val obj = array.optJSONObject(i) ?: continue
                if (obj.optBoolean("draft", false)) continue
                if (obj.optBoolean("prerelease", false)) continue

                val tagName = obj.optString("tag_name", "").trim()
                if (tagName.isEmpty() || UpdateVersionComparator.isPreReleaseTag(tagName)) continue
                if (UpdateVersionComparator.parseNumericParts(tagName).isEmpty()) continue

                val assets = obj.optJSONArray("assets") ?: continue
                var fallbackApkUrl = ""
                var fallbackApkName = ""
                var fallbackApkSize = -1L
                var preferredApkUrl = ""
                var preferredApkName = ""
                var preferredApkSize = -1L

                for (j in 0 until assets.length()) {
                    val asset = assets.optJSONObject(j) ?: continue
                    val name = asset.optString("name", "").trim()
                    val url = asset.optString("browser_download_url", "").trim()
                    val size = asset.optLong("size", -1L)
                    if (name.lowercase(Locale.ROOT).endsWith(".apk") && url.isNotEmpty()) {
                        if (fallbackApkUrl.isEmpty()) {
                            fallbackApkUrl = url
                            fallbackApkName = name
                            fallbackApkSize = size
                        }
                        if (!name.contains("debug", ignoreCase = true) && preferredApkUrl.isEmpty()) {
                            preferredApkUrl = url
                            preferredApkName = name
                            preferredApkSize = size
                        }
                    }
                }

                val apkUrl = preferredApkUrl.ifEmpty { fallbackApkUrl }
                val apkName = preferredApkName.ifEmpty { fallbackApkName }
                val apkSize = if (preferredApkUrl.isNotEmpty()) preferredApkSize else fallbackApkSize
                if (apkUrl.isEmpty()) continue

                val notes = obj.optString("body", "").trim()
                val htmlUrl = obj.optString("html_url", "").trim()
                candidates.add(
                    GitHubReleaseInfo(
                        tagName = tagName,
                        normalizedVersion = UpdateVersionComparator.normalizeTag(tagName),
                        releaseNotes = notes,
                        apkDownloadUrl = apkUrl,
                        apkFileName = apkName,
                        apkSizeBytes = apkSize,
                        htmlUrl = htmlUrl
                    )
                )
            }

            if (candidates.isEmpty()) return null
            return candidates.maxWithOrNull { a, b ->
                UpdateVersionComparator.compareVersions(a.tagName, b.tagName)
            }
        }
    }
}
