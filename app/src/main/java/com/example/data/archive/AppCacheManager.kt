package com.example.data.archive

import android.content.Context
import coil.annotation.ExperimentalCoilApi
import coil.imageLoader
import com.example.BuildConfig
import com.example.data.update.UpdateVersionComparator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

object AppCacheManager {

    private const val ARCHIVE_CACHE_DIR = "archive_cache"
    private const val UPDATES_CACHE_DIR = "updates"
    private const val NEARBY_SYNC_CACHE_DIR = "nearby_sync"
    private const val COIL_DEFAULT_CACHE_DIR = "image_cache"
    private const val RECAP_SHARES_CACHE_DIR = "recap_shares"

    @OptIn(ExperimentalCoilApi::class)
    suspend fun calculateClearableCacheBytes(
        context: Context,
        currentVersionName: String = BuildConfig.VERSION_NAME
    ): Long = withContext(Dispatchers.IO) {
        val appContext = context.applicationContext
        val cacheRoot = appContext.cacheDir
        if (!cacheRoot.exists()) return@withContext 0L

        var totalBytes = 0L

        // 1) archive_cache: .archive, .meta, .tmp
        val archiveDir = File(cacheRoot, ARCHIVE_CACHE_DIR)
        if (isInsideCacheDir(cacheRoot, archiveDir)) {
            archiveDir.listFiles()?.forEach { file ->
                if (isClearableArchiveFile(file)) {
                    totalBytes += file.length().coerceAtLeast(0L)
                }
            }
        }

        // 2) updates: only stale .apk and .tmp (never the APK of the installed version or a newer ready update)
        val updatesDir = File(cacheRoot, UPDATES_CACHE_DIR)
        if (isInsideCacheDir(cacheRoot, updatesDir)) {
            updatesDir.listFiles()?.forEach { file ->
                if (isClearableUpdateFile(file, currentVersionName)) {
                    totalBytes += file.length().coerceAtLeast(0L)
                }
            }
        }

        // 3) nearby_sync: all temp files inside cacheDir/nearby_sync
        val nearbySyncDir = File(cacheRoot, NEARBY_SYNC_CACHE_DIR)
        if (isInsideCacheDir(cacheRoot, nearbySyncDir)) {
            totalBytes += directoryFilesSize(nearbySyncDir)
        }

        // 4) Coil disk cache
        totalBytes += measureCoilDiskCacheBytes(appContext, cacheRoot)

        // 5) Recap share images folder inside cacheDir
        val recapSharesDir = File(cacheRoot, RECAP_SHARES_CACHE_DIR)
        if (isInsideCacheDir(cacheRoot, recapSharesDir)) {
            totalBytes += directoryFilesSize(recapSharesDir)
        }

        totalBytes
    }

    @OptIn(ExperimentalCoilApi::class)
    suspend fun clearAppCache(
        context: Context,
        currentVersionName: String = BuildConfig.VERSION_NAME
    ): Long = withContext(Dispatchers.IO) {
        val appContext = context.applicationContext
        val cacheRoot = appContext.cacheDir
        if (!cacheRoot.exists()) return@withContext 0L

        var freedBytes = 0L

        // 1) archive_cache: all .archive, .meta, .tmp
        val archiveDir = File(cacheRoot, ARCHIVE_CACHE_DIR)
        if (isInsideCacheDir(cacheRoot, archiveDir)) {
            archiveDir.listFiles()?.forEach { file ->
                if (isClearableArchiveFile(file)) {
                    val size = file.length().coerceAtLeast(0L)
                    if (runCatching { file.delete() }.getOrDefault(false) || !file.exists()) {
                        freedBytes += size
                    }
                }
            }
        }

        // 2) updates: only stale .apk and .tmp, preserving current installed version APK (and newer update APK)
        val updatesDir = File(cacheRoot, UPDATES_CACHE_DIR)
        if (isInsideCacheDir(cacheRoot, updatesDir)) {
            updatesDir.listFiles()?.forEach { file ->
                if (isClearableUpdateFile(file, currentVersionName)) {
                    val size = file.length().coerceAtLeast(0L)
                    if (runCatching { file.delete() }.getOrDefault(false) || !file.exists()) {
                        freedBytes += size
                    }
                }
            }
        }

        // 3) nearby_sync: all temporary files in cacheDir/nearby_sync
        val nearbySyncDir = File(cacheRoot, NEARBY_SYNC_CACHE_DIR)
        if (isInsideCacheDir(cacheRoot, nearbySyncDir)) {
            freedBytes += deleteChildrenRecursively(nearbySyncDir)
        }

        // 4) Coil disk cache: use ImageLoader diskCache.clear() when available, fallback to folder cleanup
        freedBytes += clearCoilDiskCache(appContext, cacheRoot)

        // 5) Recap share images folder in cacheDir
        val recapSharesDir = File(cacheRoot, RECAP_SHARES_CACHE_DIR)
        if (isInsideCacheDir(cacheRoot, recapSharesDir)) {
            freedBytes += deleteChildrenRecursively(recapSharesDir)
        }

        freedBytes
    }

    fun formatCacheSize(bytes: Long): String {
        val safeBytes = bytes.coerceAtLeast(0L)
        if (safeBytes == 0L) return "0 MB"
        if (safeBytes < 1024L) return "$safeBytes B"
        val kb = safeBytes / 1024.0
        if (kb < 1024.0) return String.format(Locale.getDefault(), "%.1f KB", kb)
        val mb = kb / 1024.0
        if (mb < 1024.0) {
            return if (mb >= 10.0) {
                String.format(Locale.getDefault(), "%.0f MB", mb)
            } else {
                String.format(Locale.getDefault(), "%.1f MB", mb)
            }
        }
        return String.format(Locale.getDefault(), "%.2f GB", mb / 1024.0)
    }

    internal fun isClearableArchiveFile(file: File): Boolean {
        if (!file.isFile) return false
        val name = file.name
        return name.endsWith(".archive", ignoreCase = true) ||
            name.endsWith(".meta", ignoreCase = true) ||
            name.endsWith(".tmp", ignoreCase = true)
    }

    internal fun isClearableUpdateFile(file: File, currentVersionName: String): Boolean {
        if (!file.isFile) return false
        val name = file.name
        if (name.endsWith(".tmp", ignoreCase = true)) return true
        if (name.endsWith(".apk", ignoreCase = true)) {
            if (name.startsWith("PanelFlow-")) {
                val cachedTag = name.removePrefix("PanelFlow-").removeSuffix(".apk")
                if (UpdateVersionComparator.tagsMatch(cachedTag, currentVersionName)) {
                    return false
                }
                if (UpdateVersionComparator.isNewerVersion(cachedTag, currentVersionName)) {
                    return false
                }
            }
            return true
        }
        return false
    }

    @OptIn(ExperimentalCoilApi::class)
    private fun measureCoilDiskCacheBytes(context: Context, cacheRoot: File): Long {
        val diskCache = runCatching { context.imageLoader.diskCache }.getOrNull()
        val diskCacheDir = runCatching { diskCache?.directory?.toFile() }.getOrNull()
        val targetDir = when {
            diskCacheDir != null && isInsideCacheDir(cacheRoot, diskCacheDir) -> diskCacheDir
            else -> File(cacheRoot, COIL_DEFAULT_CACHE_DIR)
        }
        val dirBytes = if (isInsideCacheDir(cacheRoot, targetDir)) directoryFilesSize(targetDir) else 0L
        val reportedSize = runCatching { diskCache?.size ?: 0L }.getOrDefault(0L)
        return maxOf(dirBytes, reportedSize)
    }

    @OptIn(ExperimentalCoilApi::class)
    private fun clearCoilDiskCache(context: Context, cacheRoot: File): Long {
        val beforeBytes = measureCoilDiskCacheBytes(context, cacheRoot)
        val diskCache = runCatching { context.imageLoader.diskCache }.getOrNull()
        val clearedViaLoader = if (diskCache != null) {
            runCatching {
                diskCache.clear()
                true
            }.getOrDefault(false)
        } else {
            false
        }

        if (clearedViaLoader) {
            val coilDir = runCatching { diskCache?.directory?.toFile() }.getOrNull()
                ?.takeIf { isInsideCacheDir(cacheRoot, it) }
                ?: File(cacheRoot, COIL_DEFAULT_CACHE_DIR)
            if (isInsideCacheDir(cacheRoot, coilDir)) {
                coilDir.listFiles()?.forEach { child ->
                    if (!child.name.startsWith("journal")) {
                        deleteEntryRecursively(child)
                    }
                }
            }
        } else {
            val fallbackDir = File(cacheRoot, COIL_DEFAULT_CACHE_DIR)
            if (isInsideCacheDir(cacheRoot, fallbackDir)) {
                deleteChildrenRecursively(fallbackDir)
            }
        }

        val afterBytes = measureCoilDiskCacheBytes(context, cacheRoot)
        return (beforeBytes - afterBytes).coerceAtLeast(0L)
    }

    private fun isInsideCacheDir(cacheRoot: File, target: File): Boolean {
        return runCatching {
            val rootPath = cacheRoot.canonicalPath
            val targetPath = target.canonicalPath
            targetPath != rootPath && targetPath.startsWith(rootPath + File.separator)
        }.getOrDefault(false)
    }

    private fun directoryFilesSize(dir: File): Long {
        if (!dir.exists()) return 0L
        if (dir.isFile) return dir.length().coerceAtLeast(0L)
        var total = 0L
        dir.listFiles()?.forEach { child ->
            total += if (child.isDirectory) directoryFilesSize(child) else child.length().coerceAtLeast(0L)
        }
        return total
    }

    private fun deleteChildrenRecursively(dir: File): Long {
        if (!dir.exists() || !dir.isDirectory) return 0L
        var freed = 0L
        dir.listFiles()?.forEach { child ->
            freed += deleteEntryRecursively(child)
        }
        return freed
    }

    private fun deleteEntryRecursively(entry: File): Long {
        if (!entry.exists()) return 0L
        if (entry.isDirectory) {
            var freed = 0L
            entry.listFiles()?.forEach { child ->
                freed += deleteEntryRecursively(child)
            }
            runCatching { entry.delete() }
            return freed
        }
        val size = entry.length().coerceAtLeast(0L)
        return if (runCatching { entry.delete() }.getOrDefault(false) || !entry.exists()) {
            size
        } else {
            0L
        }
    }
}
