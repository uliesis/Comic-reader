package com.example.data.archive

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.LruCache
import com.example.model.ArchiveFormat
import com.github.junrar.Archive
import com.github.junrar.exception.UnsupportedRarV5Exception
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipInputStream

class UnsupportedArchiveException(message: String, cause: Throwable? = null) : Exception(message, cause)

class ArchivePermissionException(message: String, cause: Throwable? = null) : Exception(message, cause)

data class OpenedBookSession(
    val documentUri: String,
    val archiveFile: File,
    val detectedFormat: ArchiveFormat,
    val pageEntries: List<String>
) {
    val pageCount: Int get() = pageEntries.size
}

data class ScanMetadata(
    val pageCount: Int,
    val coverPath: String?,
    val format: ArchiveFormat
)

class ComicArchiveReader(private val context: Context) {

    private val archiveCacheDir = File(context.cacheDir, "archive_cache").apply { mkdirs() }
    private val coversDir = File(context.filesDir, "covers").apply { mkdirs() }
    private val openMutex = Mutex()
    private val decodeMutex = Mutex()

    private val bitmapCache: LruCache<String, Bitmap> = object : LruCache<String, Bitmap>(
        ((Runtime.getRuntime().maxMemory() / 1024L).toInt() / 4).coerceIn(16384, 98304)
    ) {
        override fun sizeOf(key: String, value: Bitmap): Int {
            return (value.byteCount / 1024).coerceAtLeast(1)
        }
    }

    private val thumbnailCache: LruCache<String, Bitmap> = object : LruCache<String, Bitmap>(12288) {
        override fun sizeOf(key: String, value: Bitmap): Int {
            return (value.byteCount / 1024).coerceAtLeast(1)
        }
    }

    suspend fun openSession(documentUri: String, hintFormat: ArchiveFormat? = null): OpenedBookSession =
        withContext(Dispatchers.IO) {
            openMutex.withLock {
                val uri = Uri.parse(documentUri)
                val cachedFile = ensureCachedArchive(uri)
                val detectedFormat = sniffFormat(cachedFile, hintFormat)
                val entries = listImageEntries(cachedFile, detectedFormat)
                if (entries.isEmpty()) {
                    throw UnsupportedArchiveException("No readable comic image pages were found inside this archive.")
                }
                OpenedBookSession(
                    documentUri = documentUri,
                    archiveFile = cachedFile,
                    detectedFormat = detectedFormat,
                    pageEntries = entries
                )
            }
        }

    suspend fun decodePage(
        session: OpenedBookSession,
        pageIndex: Int,
        maxDimension: Int = 3400
    ): Bitmap = withContext(Dispatchers.IO) {
        if (pageIndex !in session.pageEntries.indices) {
            throw IndexOutOfBoundsException("Page $pageIndex out of bounds (${session.pageCount})")
        }
        val cacheKey = "${session.documentUri}#$pageIndex"
        bitmapCache.get(cacheKey)?.let { cached ->
            if (!cached.isRecycled) return@withContext cached
        }

        decodeMutex.withLock {
            bitmapCache.get(cacheKey)?.let { cached ->
                if (!cached.isRecycled) return@withLock cached
            }
            val entryName = session.pageEntries[pageIndex]
            val imageBytes = extractEntryBytes(session.archiveFile, session.detectedFormat, entryName)
            val bitmap = decodeSampledBitmap(imageBytes, maxDimension)
                ?: throw UnsupportedArchiveException("Failed to decode image page: $entryName")
            bitmapCache.put(cacheKey, bitmap)
            bitmap
        }
    }

    suspend fun decodePageThumbnail(
        session: OpenedBookSession,
        pageIndex: Int,
        maxDimension: Int = 200
    ): Bitmap? = withContext(Dispatchers.IO) {
        if (pageIndex !in session.pageEntries.indices) return@withContext null
        val thumbKey = "${session.documentUri}#thumb#$pageIndex"
        thumbnailCache.get(thumbKey)?.let { cached ->
            if (!cached.isRecycled) return@withContext cached
        }
        runCatching {
            val entryName = session.pageEntries[pageIndex]
            val imageBytes = extractEntryBytes(session.archiveFile, session.detectedFormat, entryName)
            val bitmap = decodeSampledBitmap(imageBytes, maxDimension) ?: return@runCatching null
            thumbnailCache.put(thumbKey, bitmap)
            bitmap
        }.getOrNull()
    }

    fun getCachedPageBitmap(documentUri: String, pageIndex: Int): Bitmap? {
        val bmp = bitmapCache.get("$documentUri#$pageIndex")
        return if (bmp != null && !bmp.isRecycled) bmp else null
    }

    fun getCachedThumbnailBitmap(documentUri: String, pageIndex: Int): Bitmap? {
        val bmp = thumbnailCache.get("$documentUri#thumb#$pageIndex")
        return if (bmp != null && !bmp.isRecycled) bmp else null
    }

    suspend fun extractScanMetadata(
        documentUri: String,
        hintFormat: ArchiveFormat
    ): ScanMetadata = withContext(Dispatchers.IO) {
        val uri = Uri.parse(documentUri)
        val hash = sha256(documentUri)
        val coverFile = File(coversDir, "$hash.jpg")

        // Peek magic bytes first to detect renamed archives accurately
        val format = sniffFormatFromUri(uri, hintFormat)

        return@withContext when (format) {
            ArchiveFormat.CBZ -> extractCbzMetadataFast(uri, coverFile)
            ArchiveFormat.CBR -> extractCbrMetadata(uri, coverFile)
        }
    }

    private fun extractCbzMetadataFast(uri: Uri, coverFile: File): ScanMetadata {
        val imageNames = mutableListOf<String>()
        var bestEntryName: String? = null
        var bestEntryBytes: ByteArray? = null

        try {
            val stream = if (uri.scheme == "file") {
                uri.path?.let { FileInputStream(File(it)) }
            } else {
                context.contentResolver.openInputStream(uri)
            }
            stream?.use { input ->
                ZipInputStream(input.buffered()).use { zis ->
                    var entry: ZipEntry? = zis.nextEntry
                    while (entry != null) {
                        val name = entry.name
                        if (!entry.isDirectory && isSupportedImageEntry(name)) {
                            imageNames.add(name)
                            if (bestEntryName == null || NaturalOrderComparator.compare(name, bestEntryName!!) < 0) {
                                // Read candidate cover bytes only if smaller natural-order name
                                val bytes = readStreamBytes(zis)
                                if (bytes.isNotEmpty()) {
                                    bestEntryName = name
                                    bestEntryBytes = bytes
                                }
                            }
                        }
                        zis.closeEntry()
                        entry = zis.nextEntry
                    }
                }
            }
        } catch (e: SecurityException) {
            throw ArchivePermissionException(
                "Storage permission for this archive expired. Please re-link the folder.",
                e
            )
        }

        val savedCover = bestEntryBytes?.let { bytes ->
            saveThumbnail(bytes, coverFile)
        }
        return ScanMetadata(
            pageCount = imageNames.size,
            coverPath = savedCover,
            format = ArchiveFormat.CBZ
        )
    }

    private fun extractCbrMetadata(uri: Uri, coverFile: File): ScanMetadata {
        return try {
            val cached = ensureCachedArchive(uri)
            val entries = listImageEntries(cached, ArchiveFormat.CBR)
            val coverPath = if (entries.isNotEmpty()) {
                val bytes = extractEntryBytes(cached, ArchiveFormat.CBR, entries.first())
                saveThumbnail(bytes, coverFile)
            } else {
                null
            }
            ScanMetadata(
                pageCount = entries.size,
                coverPath = coverPath,
                format = ArchiveFormat.CBR
            )
        } catch (t: Throwable) {
            if (t is CancellationException) throw t
            ScanMetadata(pageCount = 0, coverPath = null, format = ArchiveFormat.CBR)
        }
    }

    private fun ensureCachedArchive(uri: Uri): File {
        if (uri.scheme == "file") {
            val path = uri.path
            if (path != null) {
                val localFile = File(path)
                if (localFile.exists() && localFile.length() > 0L) {
                    return localFile
                }
            }
            throw UnsupportedArchiveException("Imported archive file could not be found.")
        }

        val target = File(archiveCacheDir, "${sha256(uri.toString())}.archive")
        if (target.exists() && target.length() > 0L) {
            target.setLastModified(System.currentTimeMillis())
            return target
        }

        trimArchiveCacheIfNeeded()

        val temp = File(archiveCacheDir, "${sha256(uri.toString())}.tmp")
        try {
            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(temp).use { output ->
                    input.copyTo(output, bufferSize = 32 * 1024)
                }
            } ?: throw UnsupportedArchiveException("Unable to read archive from storage.")
        } catch (e: SecurityException) {
            temp.delete()
            throw ArchivePermissionException(
                "Permission to read this file from storage was revoked or expired. Please re-link its folder.",
                e
            )
        }

        if (temp.length() == 0L) {
            temp.delete()
            throw UnsupportedArchiveException("The selected archive file appears to be empty.")
        }
        if (target.exists()) target.delete()
        temp.renameTo(target)
        return target
    }

    private fun trimArchiveCacheIfNeeded() {
        val files = archiveCacheDir.listFiles()
            ?.filter { it.isFile && it.name.endsWith(".archive") }
            ?.sortedBy { it.lastModified() }
            ?: return
        var totalSize = files.sumOf { it.length() }
        val maxCacheBytes = 350L * 1024L * 1024L
        var index = 0
        while ((files.size - index > 4 || totalSize > maxCacheBytes) && index < files.size) {
            val victim = files[index]
            totalSize -= victim.length()
            victim.delete()
            index++
        }
    }

    private fun sniffFormatFromUri(uri: Uri, fallback: ArchiveFormat): ArchiveFormat {
        val header = ByteArray(4)
        val read = try {
            if (uri.scheme == "file") {
                val path = uri.path
                if (path != null) FileInputStream(File(path)).use { it.read(header) } else 0
            } else {
                context.contentResolver.openInputStream(uri)?.use { it.read(header) } ?: 0
            }
        } catch (e: SecurityException) {
            throw ArchivePermissionException(
                "Permission to read this file from storage was revoked or expired. Please re-link its folder.",
                e
            )
        }
        if (read >= 2 && header[0] == 0x50.toByte() && header[1] == 0x4B.toByte()) {
            return ArchiveFormat.CBZ
        }
        if (read >= 4 && header[0] == 0x52.toByte() && header[1] == 0x61.toByte() &&
            header[2] == 0x72.toByte() && header[3] == 0x21.toByte()
        ) {
            return ArchiveFormat.CBR
        }
        return fallback
    }

    private fun sniffFormat(file: File, fallback: ArchiveFormat?): ArchiveFormat {
        val header = ByteArray(4)
        val read = FileInputStream(file).use { it.read(header) }
        if (read >= 2 && header[0] == 0x50.toByte() && header[1] == 0x4B.toByte()) {
            return ArchiveFormat.CBZ
        }
        if (read >= 4 && header[0] == 0x52.toByte() && header[1] == 0x61.toByte() &&
            header[2] == 0x72.toByte() && header[3] == 0x21.toByte()
        ) {
            return ArchiveFormat.CBR
        }
        return fallback ?: ArchiveFormat.CBZ
    }

    private fun listImageEntries(file: File, format: ArchiveFormat): List<String> {
        return when (format) {
            ArchiveFormat.CBZ -> {
                ZipFile(file).use { zip ->
                    zip.entries().asSequence()
                        .filter { !it.isDirectory && isSupportedImageEntry(it.name) }
                        .map { it.name }
                        .sortedWith(NaturalOrderComparator)
                        .toList()
                }
            }
            ArchiveFormat.CBR -> {
                try {
                    Archive(file).use { archive ->
                        if (archive.isEncrypted) {
                            throw UnsupportedArchiveException("Password-protected CBR archives are not supported.")
                        }
                        archive.fileHeaders
                            .filter { !it.isDirectory && isSupportedImageEntry(it.fileName) }
                            .map { it.fileName }
                            .sortedWith(NaturalOrderComparator)
                    }
                } catch (e: UnsupportedRarV5Exception) {
                    throw UnsupportedArchiveException(
                        "This CBR file uses RAR5 compression, which isn't supported yet. Please convert it to CBZ or RAR4.",
                        e
                    )
                } catch (e: CancellationException) {
                    throw e
                } catch (e: UnsupportedArchiveException) {
                    throw e
                } catch (e: Exception) {
                    throw UnsupportedArchiveException(
                        "Could not open CBR archive (${e.localizedMessage ?: "unsupported format"}).",
                        e
                    )
                }
            }
        }
    }

    private fun extractEntryBytes(file: File, format: ArchiveFormat, entryName: String): ByteArray {
        return when (format) {
            ArchiveFormat.CBZ -> {
                ZipFile(file).use { zip ->
                    val entry = zip.getEntry(entryName)
                        ?: throw UnsupportedArchiveException("Missing page entry: $entryName")
                    zip.getInputStream(entry).use { readStreamBytes(it) }
                }
            }
            ArchiveFormat.CBR -> {
                try {
                    Archive(file).use { archive ->
                        val header = archive.fileHeaders.firstOrNull { it.fileName == entryName }
                            ?: throw UnsupportedArchiveException("Missing page entry: $entryName")
                        val out = ByteArrayOutputStream()
                        archive.extractFile(header, out)
                        out.toByteArray()
                    }
                } catch (e: UnsupportedRarV5Exception) {
                    throw UnsupportedArchiveException(
                        "This CBR file uses RAR5 compression, which isn't supported yet.",
                        e
                    )
                }
            }
        }
    }

    private fun saveThumbnail(bytes: ByteArray, destFile: File): String? {
        val thumb = decodeSampledBitmap(bytes, maxDimension = 420) ?: return null
        return try {
            FileOutputStream(destFile).use { fos ->
                thumb.compress(Bitmap.CompressFormat.JPEG, 84, fos)
            }
            thumb.recycle()
            destFile.absolutePath
        } catch (_: Throwable) {
            thumb.recycle()
            null
        }
    }

    private fun decodeSampledBitmap(bytes: ByteArray, maxDimension: Int): Bitmap? {
        if (bytes.isEmpty()) return null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

        var sampleSize = 1
        var w = bounds.outWidth
        var h = bounds.outHeight
        while (w / 2 >= maxDimension || h / 2 >= maxDimension) {
            w /= 2
            h /= 2
            sampleSize *= 2
        }

        val opts = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
    }

    private fun readStreamBytes(input: java.io.InputStream): ByteArray {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(16 * 1024)
        while (true) {
            val n = input.read(buf)
            if (n <= 0) break
            out.write(buf, 0, n)
        }
        return out.toByteArray()
    }

    private fun isSupportedImageEntry(rawName: String): Boolean {
        val normalized = rawName.replace('\\', '/')
        if (normalized.contains("__MACOSX/") || normalized.startsWith(".")) return false
        val leaf = normalized.substringAfterLast('/')
        if (leaf.startsWith("._") || leaf.equals("Thumbs.db", ignoreCase = true)) return false
        val ext = leaf.substringAfterLast('.', "").lowercase()
        return ext in SUPPORTED_IMAGE_EXTENSIONS
    }

    private fun sha256(value: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(value.toByteArray())
        return digest.joinToString("") { "%02x".format(it) }.take(24)
    }

    companion object {
        private val SUPPORTED_IMAGE_EXTENSIONS = setOf("jpg", "jpeg", "png", "webp", "bmp", "gif")
    }
}
