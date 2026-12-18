package com.example.data.archive

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.ImageDecoder
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.Build
import android.os.ParcelFileDescriptor
import android.util.LruCache
import androidx.annotation.RequiresApi
import com.example.model.ArchiveFormat
import com.example.model.PageIndexEntry
import com.github.junrar.Archive
import com.github.junrar.exception.UnsupportedRarV5Exception
import com.github.junrar.rarfile.FileHeader
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.security.MessageDigest
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipInputStream
import kotlin.coroutines.coroutineContext
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

class UnsupportedArchiveException(message: String, cause: Throwable? = null) : Exception(message, cause)

class ArchivePermissionException(message: String, cause: Throwable? = null) : Exception(message, cause)

data class CachedPageIndexData(
    val format: ArchiveFormat,
    val entries: List<PageIndexEntry>
)

class OpenedBookSession(
    val documentUri: String,
    val fileSizeBytes: Long,
    val lastModifiedAt: Long,
    val detectedFormat: ArchiveFormat,
    val pageEntries: List<PageIndexEntry>,
    private val zipFile: ZipFile? = null,
    private val pfd: ParcelFileDescriptor? = null,
    private val rarArchive: Archive? = null,
    private val rarHeadersByName: Map<String, FileHeader> = emptyMap(),
    private val rar5Session: Rar5NativeSession? = null,
    private val pdfRenderer: PdfRenderer? = null,
    private val localArchiveFile: File? = null
) : Closeable {
    val pageCount: Int get() = pageEntries.size
    val ioMutex = Mutex()
    @Volatile
    private var closed = false

    fun isClosed(): Boolean = closed

    fun zipHandle(): ZipFile? = zipFile
    fun rarHandle(): Archive? = rarArchive
    fun rarHeader(entryName: String): FileHeader? = rarHeadersByName[entryName]
    internal fun rar5Handle(): Rar5NativeSession? = rar5Session
    fun pdfHandle(): PdfRenderer? = pdfRenderer
    fun archiveFileOrNull(): File? = localArchiveFile

    override fun close() {
        if (closed) return
        closed = true
        runCatching { pdfRenderer?.close() }
        runCatching { zipFile?.close() }
        runCatching { rarArchive?.close() }
        runCatching { rar5Session?.close() }
        runCatching { pfd?.close() }
    }
}

class ComicArchiveReader(private val context: Context) {

    private val archiveCacheDir = File(context.cacheDir, "archive_cache").apply { mkdirs() }
    private val coversDir = File(context.filesDir, "covers").apply { mkdirs() }
    private val bookmarkThumbsDir = File(context.filesDir, "bookmark_thumbs").apply { mkdirs() }
    private val openMutex = Mutex()
    private val pageDecodeMutex = Mutex()
    private val thumbnailSemaphore = Semaphore(2)

    private val maxMemoryKb = (Runtime.getRuntime().maxMemory() / 1024L).toInt().coerceAtLeast(32768)

    // Byte-bounded page bitmap cache (~1/8 of heap)
    val bitmapCache: LruCache<String, Bitmap> = object : LruCache<String, Bitmap>(
        (maxMemoryKb / 8).coerceIn(16384, 65536)
    ) {
        override fun sizeOf(key: String, value: Bitmap): Int {
            return (value.allocationByteCount / 1024).coerceAtLeast(1)
        }
    }

    // Separate small-dimension thumbnail cache
    val thumbnailCache: LruCache<String, Bitmap> = object : LruCache<String, Bitmap>(
        (maxMemoryKb / 32).coerceIn(4096, 10240)
    ) {
        override fun sizeOf(key: String, value: Bitmap): Int {
            return (value.allocationByteCount / 1024).coerceAtLeast(1)
        }
    }

    suspend fun openSession(
        documentUri: String,
        hintFormat: ArchiveFormat? = null,
        fileSizeBytes: Long = 0L,
        lastModifiedAt: Long = 0L,
        cachedIndex: CachedPageIndexData? = null
    ): OpenedBookSession = openMutex.withLock {
        val uri = Uri.parse(documentUri)
        val expectedFormat = cachedIndex?.format ?: withContext(Dispatchers.IO) {
            sniffFormatFromUri(uri, hintFormat ?: ArchiveFormat.CBZ)
        }

        when (expectedFormat) {
            ArchiveFormat.CBZ -> {
                val (zip, pfd, localFile) = withContext(Dispatchers.IO) {
                    openZipRandomAccess(uri, fileSizeBytes, lastModifiedAt)
                }
                val entries = if (cachedIndex != null && cachedIndex.entries.isNotEmpty()) {
                    cachedIndex.entries
                } else {
                    val rawEntries = withContext(Dispatchers.IO) {
                        extractZipIndexEntries(zip)
                    }
                    withContext(Dispatchers.Default) {
                        rawEntries.sortedWith(compareBy(NaturalOrderComparator) { it.entryName })
                    }
                }
                if (entries.isEmpty()) {
                    runCatching { zip.close() }
                    runCatching { pfd?.close() }
                    throw UnsupportedArchiveException("No readable comic image pages were found inside this archive.")
                }
                OpenedBookSession(
                    documentUri = documentUri,
                    fileSizeBytes = fileSizeBytes,
                    lastModifiedAt = lastModifiedAt,
                    detectedFormat = ArchiveFormat.CBZ,
                    pageEntries = entries,
                    zipFile = zip,
                    pfd = pfd,
                    localArchiveFile = localFile
                )
            }

            ArchiveFormat.CBR -> {
                val rarFile = withContext(Dispatchers.IO) {
                    ensureCachedArchive(uri, fileSizeBytes, lastModifiedAt)
                }
                // Sniff again on file in case renamed CBR was actually CBZ
                val actualFormat = withContext(Dispatchers.IO) {
                    sniffFormatFromFile(rarFile, ArchiveFormat.CBR)
                }
                if (actualFormat == ArchiveFormat.CBZ) {
                    val zip = withContext(Dispatchers.IO) { ZipFile(rarFile) }
                    val entries = if (cachedIndex != null && cachedIndex.entries.isNotEmpty()) {
                        cachedIndex.entries
                    } else {
                        val rawEntries = withContext(Dispatchers.IO) { extractZipIndexEntries(zip) }
                        withContext(Dispatchers.Default) {
                            rawEntries.sortedWith(compareBy(NaturalOrderComparator) { it.entryName })
                        }
                    }
                    if (entries.isEmpty()) {
                        runCatching { zip.close() }
                        throw UnsupportedArchiveException("No readable comic image pages were found inside this archive.")
                    }
                    return@withLock OpenedBookSession(
                        documentUri = documentUri,
                        fileSizeBytes = fileSizeBytes,
                        lastModifiedAt = lastModifiedAt,
                        detectedFormat = ArchiveFormat.CBZ,
                        pageEntries = entries,
                        zipFile = zip,
                        localArchiveFile = rarFile
                    )
                }

                val isRar5 = withContext(Dispatchers.IO) {
                    Rar5NativeReader.isRar5File(rarFile)
                }
                if (isRar5) {
                    val rar5 = withContext(Dispatchers.IO) {
                        Rar5NativeReader.open(rarFile)
                    }
                    if (rar5.entries.isEmpty()) {
                        runCatching { rar5.close() }
                        throw UnsupportedArchiveException("No readable comic image pages were found inside this archive.")
                    }
                    val entries = if (cachedIndex != null &&
                        cachedIndex.entries.isNotEmpty() &&
                        cachedIndex.entries.all { rar5.findEntry(it.entryName) != null }
                    ) {
                        cachedIndex.entries
                    } else {
                        withContext(Dispatchers.Default) {
                            rar5.entries
                                .sortedWith(compareBy(NaturalOrderComparator) { it.name })
                                .mapIndexed { idx, entry ->
                                    PageIndexEntry(
                                        entryName = entry.name,
                                        uncompressedSize = entry.unpackedSize,
                                        entryIndex = idx
                                    )
                                }
                        }
                    }
                    return@withLock OpenedBookSession(
                        documentUri = documentUri,
                        fileSizeBytes = fileSizeBytes,
                        lastModifiedAt = lastModifiedAt,
                        detectedFormat = ArchiveFormat.CBR,
                        pageEntries = entries,
                        rar5Session = rar5,
                        localArchiveFile = rarFile
                    )
                }

                val (archive, headerMap, rawEntries) = withContext(Dispatchers.IO) {
                    openRarArchiveAndIndex(rarFile)
                }
                val entries = if (cachedIndex != null && cachedIndex.entries.isNotEmpty()) {
                    cachedIndex.entries
                } else {
                    withContext(Dispatchers.Default) {
                        rawEntries.sortedWith(compareBy(NaturalOrderComparator) { it.entryName })
                    }
                }
                if (entries.isEmpty()) {
                    runCatching { archive.close() }
                    throw UnsupportedArchiveException("No readable comic image pages were found inside this archive.")
                }
                OpenedBookSession(
                    documentUri = documentUri,
                    fileSizeBytes = fileSizeBytes,
                    lastModifiedAt = lastModifiedAt,
                    detectedFormat = ArchiveFormat.CBR,
                    pageEntries = entries,
                    rarArchive = archive,
                    rarHeadersByName = headerMap,
                    localArchiveFile = rarFile
                )
            }

            ArchiveFormat.PDF -> {
                val (renderer, pfd, localFile) = withContext(Dispatchers.IO) {
                    openPdfRandomAccess(uri, fileSizeBytes, lastModifiedAt)
                }
                val totalPages = try {
                    renderer.pageCount
                } catch (e: Throwable) {
                    runCatching { renderer.close() }
                    runCatching { pfd.close() }
                    throw UnsupportedArchiveException("Could not read PDF page count.", e)
                }
                if (totalPages <= 0) {
                    runCatching { renderer.close() }
                    runCatching { pfd.close() }
                    throw UnsupportedArchiveException("No readable pages were found inside this PDF.")
                }
                val entries = List(totalPages) { idx ->
                    PageIndexEntry(
                        entryName = "page_${idx + 1}.pdf",
                        uncompressedSize = -1L,
                        entryIndex = idx
                    )
                }
                OpenedBookSession(
                    documentUri = documentUri,
                    fileSizeBytes = fileSizeBytes,
                    lastModifiedAt = lastModifiedAt,
                    detectedFormat = ArchiveFormat.PDF,
                    pageEntries = entries,
                    pfd = pfd,
                    pdfRenderer = renderer,
                    localArchiveFile = localFile
                )
            }
        }
    }

    suspend fun decodePage(
        session: OpenedBookSession,
        pageIndex: Int,
        targetWidth: Int = 1440,
        targetHeight: Int = 2160,
        highRes: Boolean = false
    ): Bitmap {
        if (pageIndex !in session.pageEntries.indices) {
            throw IndexOutOfBoundsException("Page $pageIndex out of bounds (${session.pageCount})")
        }
        val fitKey = buildPageCacheKey(session.documentUri, session.fileSizeBytes, session.lastModifiedAt, pageIndex, highRes = false)
        val hiKey = buildPageCacheKey(session.documentUri, session.fileSizeBytes, session.lastModifiedAt, pageIndex, highRes = true)

        bitmapCache.get(hiKey)?.let { cached ->
            if (!cached.isRecycled) return cached
        }
        if (!highRes) {
            bitmapCache.get(fitKey)?.let { cached ->
                if (!cached.isRecycled) return cached
            }
        }

        val isPdf = session.detectedFormat == ArchiveFormat.PDF
        val reqW = if (highRes) {
            if (isPdf) {
                max(targetWidth, targetHeight).coerceAtLeast(1200).let { (it * 1.5f).roundToInt().coerceIn(1800, 2400) }
            } else {
                max(targetWidth, targetHeight).coerceAtLeast(1440).let { (it * 2).coerceIn(2200, 3400) }
            }
        } else {
            targetWidth.coerceIn(720, 2200)
        }
        val reqH = if (highRes) {
            if (isPdf) {
                max(targetWidth, targetHeight).coerceAtLeast(1200).let { (it * 1.5f).roundToInt().coerceIn(1800, 2400) }
            } else {
                max(targetWidth, targetHeight).coerceAtLeast(1440).let { (it * 2).coerceIn(2200, 3400) }
            }
        } else {
            targetHeight.coerceIn(960, 2600)
        }

        return pageDecodeMutex.withLock {
            coroutineContext.ensureActive()
            bitmapCache.get(hiKey)?.let { cached ->
                if (!cached.isRecycled) return@withLock cached
            }
            if (!highRes) {
                bitmapCache.get(fitKey)?.let { cached ->
                    if (!cached.isRecycled) return@withLock cached
                }
            }

            val entry = session.pageEntries[pageIndex]
            val bitmap = decodeSessionEntryBitmap(
                session = session,
                entry = entry,
                reqWidth = reqW,
                reqHeight = reqH
            ) ?: throw UnsupportedArchiveException("Failed to decode image page: ${entry.entryName}")

            if (highRes) {
                bitmapCache.put(hiKey, bitmap)
                bitmapCache.remove(fitKey)
            } else {
                bitmapCache.put(fitKey, bitmap)
            }
            bitmap
        }
    }

    suspend fun decodePageThumbnail(
        session: OpenedBookSession,
        pageIndex: Int,
        targetSizePx: Int = 180
    ): Bitmap? {
        if (pageIndex !in session.pageEntries.indices) return null
        val thumbKey = buildThumbCacheKey(session.documentUri, session.fileSizeBytes, session.lastModifiedAt, pageIndex)
        thumbnailCache.get(thumbKey)?.let { cached ->
            if (!cached.isRecycled) return cached
        }

        return thumbnailSemaphore.withPermit {
            coroutineContext.ensureActive()
            thumbnailCache.get(thumbKey)?.let { cached ->
                if (!cached.isRecycled) return@withPermit cached
            }
            runCatching {
                val entry = session.pageEntries[pageIndex]
                val bitmap = decodeSessionEntryBitmap(
                    session = session,
                    entry = entry,
                    reqWidth = targetSizePx,
                    reqHeight = targetSizePx
                ) ?: return@runCatching null
                thumbnailCache.put(thumbKey, bitmap)
                bitmap
            }.getOrNull()
        }
    }

    fun getCachedPageBitmap(
        documentUri: String,
        fileSizeBytes: Long,
        lastModifiedAt: Long,
        pageIndex: Int
    ): Bitmap? {
        val hiKey = buildPageCacheKey(documentUri, fileSizeBytes, lastModifiedAt, pageIndex, highRes = true)
        bitmapCache.get(hiKey)?.let { if (!it.isRecycled) return it }
        val fitKey = buildPageCacheKey(documentUri, fileSizeBytes, lastModifiedAt, pageIndex, highRes = false)
        bitmapCache.get(fitKey)?.let { if (!it.isRecycled) return it }
        return null
    }

    fun getCachedThumbnailBitmap(
        documentUri: String,
        fileSizeBytes: Long,
        lastModifiedAt: Long,
        pageIndex: Int
    ): Bitmap? {
        val key = buildThumbCacheKey(documentUri, fileSizeBytes, lastModifiedAt, pageIndex)
        val bmp = thumbnailCache.get(key)
        return if (bmp != null && !bmp.isRecycled) bmp else null
    }

    fun isValidCoverFile(path: String?): Boolean {
        if (path.isNullOrBlank()) return false
        return isValidImageFile(File(path))
    }

    private fun isValidImageFile(file: File): Boolean {
        if (!file.exists() || !file.isFile || file.length() <= 0L) return false
        return runCatching {
            val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, opts)
            opts.outWidth > 0 && opts.outHeight > 0
        }.getOrDefault(false)
    }

    /**
     * Extracts ONLY the cover (first natural-order image, page 1) decoded directly to a small thumbnail.
     * Never decompresses all pages and never throws to abort library import.
     */
    suspend fun extractCoverThumbnailOnly(
        documentUri: String,
        hintFormat: ArchiveFormat,
        fileSizeBytes: Long,
        lastModifiedAt: Long,
        targetWidthPx: Int = 260,
        targetHeightPx: Int = 380
    ): Pair<String?, ArchiveFormat> {
        val reqW = targetWidthPx.coerceIn(180, 420)
        val reqH = targetHeightPx.coerceIn(240, 620)
        val uri = Uri.parse(documentUri)
        val hash = sha256("p1_v2#$documentUri#$fileSizeBytes#$lastModifiedAt")
        val coverFile = File(coversDir, "page1_v2_$hash.jpg")
        val hasValidCached = withContext(Dispatchers.IO) { isValidImageFile(coverFile) }
        if (hasValidCached) {
            return coverFile.absolutePath to hintFormat
        }

        val format = withContext(Dispatchers.IO) {
            runCatching { sniffFormatFromUri(uri, hintFormat) }.getOrDefault(hintFormat)
        }

        val coverPath = when (format) {
            ArchiveFormat.CBZ -> extractCbzCoverOnly(uri, coverFile, reqW, reqH)
            ArchiveFormat.CBR -> extractCbrCoverOnly(uri, fileSizeBytes, lastModifiedAt, coverFile, reqW, reqH)
            ArchiveFormat.PDF -> extractPdfCoverOnly(uri, fileSizeBytes, lastModifiedAt, coverFile, reqW, reqH)
        }
        return coverPath to format
    }

    /**
     * Saves the user's chosen reading page bitmap as a dedicated custom cover thumbnail
     * without recycling the caller's sourceBitmap.
     */
    suspend fun saveBitmapAsCustomCover(
        documentUri: String,
        sourceBitmap: Bitmap,
        oldCoverPath: String?,
        maxWidthPx: Int = 380,
        maxHeightPx: Int = 560
    ): String? = withContext(Dispatchers.IO) {
        if (sourceBitmap.isRecycled || sourceBitmap.width <= 0 || sourceBitmap.height <= 0) {
            return@withContext null
        }
        val scale = minOf(
            maxWidthPx.toFloat() / sourceBitmap.width.toFloat(),
            maxHeightPx.toFloat() / sourceBitmap.height.toFloat(),
            1f
        )
        val dstW = (sourceBitmap.width * scale).toInt().coerceAtLeast(1)
        val dstH = (sourceBitmap.height * scale).toInt().coerceAtLeast(1)
        val thumb = withContext(Dispatchers.Default) {
            if (dstW == sourceBitmap.width && dstH == sourceBitmap.height) {
                sourceBitmap.copy(Bitmap.Config.ARGB_8888, false)
            } else {
                Bitmap.createScaledBitmap(sourceBitmap, dstW, dstH, true)
            }
        }
        val hash = sha256(documentUri)
        val destFile = File(coversDir, "custom_cover_${hash}_${System.currentTimeMillis()}.jpg")
        val savedPath = saveThumbnailBitmap(thumb, destFile)
        if (savedPath != null && !oldCoverPath.isNullOrBlank() && oldCoverPath != savedPath) {
            runCatching { File(oldCoverPath).delete() }
        }
        savedPath
    }

    /**
     * Saves a lightweight JPEG thumbnail for a bookmarked comic page in internal storage
     * without recycling [sourceBitmap].
     */
    suspend fun saveBitmapAsBookmarkThumbnail(
        documentUri: String,
        pageIndex: Int,
        sourceBitmap: Bitmap,
        maxWidthPx: Int = 220,
        maxHeightPx: Int = 320
    ): String? = withContext(Dispatchers.IO) {
        if (sourceBitmap.isRecycled || sourceBitmap.width <= 0 || sourceBitmap.height <= 0) {
            return@withContext null
        }
        val scale = minOf(
            maxWidthPx.toFloat() / sourceBitmap.width.toFloat(),
            maxHeightPx.toFloat() / sourceBitmap.height.toFloat(),
            1f
        )
        val dstW = (sourceBitmap.width * scale).toInt().coerceAtLeast(1)
        val dstH = (sourceBitmap.height * scale).toInt().coerceAtLeast(1)
        val thumb = withContext(Dispatchers.Default) {
            if (dstW == sourceBitmap.width && dstH == sourceBitmap.height) {
                sourceBitmap.copy(Bitmap.Config.ARGB_8888, false)
            } else {
                Bitmap.createScaledBitmap(sourceBitmap, dstW, dstH, true)
            }
        }
        val hash = sha256(documentUri)
        val destFile = File(bookmarkThumbsDir, "bookmark_${hash}_${pageIndex}.jpg")
        saveThumbnailBitmap(thumb, destFile)
    }

    private suspend fun extractCbzCoverOnly(
        uri: Uri,
        coverFile: File,
        targetWidthPx: Int,
        targetHeightPx: Int
    ): String? {
        // 1. Try direct random-access ZipFile (file:// or seekable SAF FD) -> reads ONLY central directory + 1st page!
        val seekablePair = withContext(Dispatchers.IO) {
            runCatching { openZipRandomAccessIfSeekable(uri) }.getOrNull()
        }
        if (seekablePair != null) {
            val (zip, pfd) = seekablePair
            return try {
                val sortedEntryNames = withContext(Dispatchers.Default) {
                    val names = mutableListOf<String>()
                    val entriesEnum = zip.entries()
                    while (entriesEnum.hasMoreElements()) {
                        coroutineContext.ensureActive()
                        val entry = entriesEnum.nextElement()
                        if (!entry.isDirectory && isSupportedImageEntry(entry.name)) {
                            names.add(entry.name)
                        }
                    }
                    names.sortedWith(NaturalOrderComparator)
                }
                if (sortedEntryNames.isEmpty()) return null

                withContext(Dispatchers.IO) {
                    // Always prefer index 0 (true Page 1); only try next if index 0 fails to decode
                    for (candidate in sortedEntryNames.take(3)) {
                        coroutineContext.ensureActive()
                        val entry = zip.getEntry(candidate) ?: continue
                        val thumb = runCatching {
                            decodeZipEntrySampledBitmap(zip, entry, targetWidthPx, targetHeightPx)
                        }.getOrNull()
                        if (thumb != null) {
                            return@withContext saveThumbnailScaled(thumb, coverFile, targetWidthPx, targetHeightPx)
                        }
                    }
                    null
                }
            } finally {
                runCatching { zip.close() }
                runCatching { pfd?.close() }
            }
        }

        // 2. Fallback for non-seekable SAF providers: inspect ALL entry names so we strictly pick Page 1,
        //    retaining up to 3 earliest natural-order candidates in case Page 1 is corrupt.
        return withContext(Dispatchers.IO) {
            runCatching {
                context.contentResolver.openInputStream(uri)?.use { raw ->
                    ZipInputStream(BufferedInputStream(raw, 32 * 1024)).use { zis ->
                        val topCandidates = mutableListOf<Pair<String, ByteArray>>()
                        var entry: ZipEntry? = zis.nextEntry
                        while (entry != null) {
                            coroutineContext.ensureActive()
                            val name = entry.name
                            if (!entry.isDirectory && isSupportedImageEntry(name)) {
                                val shouldRead = topCandidates.size < 3 ||
                                    NaturalOrderComparator.compare(name, topCandidates.last().first) < 0
                                if (shouldRead) {
                                    val bytes = readStreamBytes(zis)
                                    if (bytes.isNotEmpty()) {
                                        topCandidates.add(name to bytes)
                                        topCandidates.sortWith(compareBy(NaturalOrderComparator) { it.first })
                                        if (topCandidates.size > 3) {
                                            topCandidates.removeAt(topCandidates.lastIndex)
                                        }
                                    }
                                }
                            }
                            entry = zis.nextEntry
                        }
                        for ((_, bytes) in topCandidates) {
                            coroutineContext.ensureActive()
                            val thumb = runCatching {
                                decodeSampledBitmapFromBytes(bytes, targetWidthPx, targetHeightPx)
                            }.getOrNull()
                            if (thumb != null) {
                                return@use saveThumbnailScaled(thumb, coverFile, targetWidthPx, targetHeightPx)
                            }
                        }
                        null
                    }
                }
            }.getOrNull()
        }
    }

    private suspend fun extractCbrCoverOnly(
        uri: Uri,
        fileSizeBytes: Long,
        lastModifiedAt: Long,
        coverFile: File,
        targetWidthPx: Int,
        targetHeightPx: Int
    ): String? {
        return withContext(Dispatchers.IO) {
            runCatching {
                val cached = ensureCachedArchive(uri, fileSizeBytes, lastModifiedAt)
                if (Rar5NativeReader.isRar5File(cached)) {
                    Rar5NativeReader.open(cached).use { rar5 ->
                        val sorted = rar5.entries.sortedWith(compareBy(NaturalOrderComparator) { it.name })
                        if (sorted.isEmpty()) return@runCatching null
                        for (entry in sorted.take(3)) {
                            coroutineContext.ensureActive()
                            val bytes = runCatching { rar5.extractEntryBytes(entry) }.getOrNull() ?: continue
                            val thumb = runCatching {
                                decodeSampledBitmapFromBytes(bytes, targetWidthPx, targetHeightPx)
                            }.getOrNull()
                            if (thumb != null) {
                                return@runCatching saveThumbnailScaled(thumb, coverFile, targetWidthPx, targetHeightPx)
                            }
                        }
                        null
                    }
                } else {
                    Archive(cached).use { archive ->
                        if (archive.isEncrypted) return@runCatching null
                        val sortedHeaders = archive.fileHeaders
                            .filter { !it.isDirectory && isSupportedImageEntry(it.fileName) }
                            .sortedWith(compareBy(NaturalOrderComparator) { it.fileName })
                        if (sortedHeaders.isEmpty()) return@runCatching null

                        // Always prefer index 0 (true Page 1); only try next if index 0 fails to decode
                        for (targetHeader in sortedHeaders.take(3)) {
                            coroutineContext.ensureActive()
                            val estSize = targetHeader.fullUnpackSize.toInt().coerceIn(4096, 16 * 1024 * 1024)
                            val out = ByteArrayOutputStream(estSize)
                            archive.extractFile(targetHeader, out)
                            val bytes = out.toByteArray()
                            val thumb = runCatching {
                                decodeSampledBitmapFromBytes(bytes, targetWidthPx, targetHeightPx)
                            }.getOrNull()
                            if (thumb != null) {
                                return@runCatching saveThumbnailScaled(thumb, coverFile, targetWidthPx, targetHeightPx)
                            }
                        }
                        null
                    }
                }
            }.getOrNull()
        }
    }

    private suspend fun extractPdfCoverOnly(
        uri: Uri,
        fileSizeBytes: Long,
        lastModifiedAt: Long,
        coverFile: File,
        targetWidthPx: Int,
        targetHeightPx: Int
    ): String? {
        return withContext(Dispatchers.IO) {
            runCatching {
                val (renderer, pfd, _) = openPdfRandomAccess(uri, fileSizeBytes, lastModifiedAt)
                try {
                    if (renderer.pageCount <= 0) return@runCatching null
                    val thumb = renderPdfPage(renderer, 0, targetWidthPx, targetHeightPx)
                        ?: return@runCatching null
                    saveThumbnailScaled(thumb, coverFile, targetWidthPx, targetHeightPx)
                } finally {
                    runCatching { renderer.close() }
                    runCatching { pfd.close() }
                }
            }.getOrNull()
        }
    }

    private suspend fun decodeSessionEntryBitmap(
        session: OpenedBookSession,
        entry: PageIndexEntry,
        reqWidth: Int,
        reqHeight: Int
    ): Bitmap? {
        return withContext(Dispatchers.IO) {
            session.ioMutex.withLock {
                coroutineContext.ensureActive()
                if (session.isClosed()) return@withLock null
                when (session.detectedFormat) {
                    ArchiveFormat.CBZ -> {
                        val zip = session.zipHandle() ?: return@withLock null
                        val zipEntry = zip.getEntry(entry.entryName)
                            ?: throw UnsupportedArchiveException("Missing page entry: ${entry.entryName}")
                        decodeZipEntrySampledBitmap(zip, zipEntry, reqWidth, reqHeight)
                    }

                    ArchiveFormat.CBR -> {
                        val rar5 = session.rar5Handle()
                        if (rar5 != null) {
                            val rar5Entry = rar5.findEntry(entry.entryName)
                                ?: throw UnsupportedArchiveException("Missing page entry: ${entry.entryName}")
                            val bytes = rar5.extractEntryBytes(rar5Entry)
                            withContext(Dispatchers.Default) {
                                decodeSampledBitmapFromBytes(bytes, reqWidth, reqHeight)
                            }
                        } else {
                            val archive = session.rarHandle() ?: return@withLock null
                            val header = session.rarHeader(entry.entryName)
                                ?: throw UnsupportedArchiveException("Missing page entry: ${entry.entryName}")
                            val estSize = header.fullUnpackSize.toInt().coerceIn(4096, 20 * 1024 * 1024)
                            val out = ByteArrayOutputStream(estSize)
                            try {
                                archive.extractFile(header, out)
                            } catch (e: UnsupportedRarV5Exception) {
                                throw UnsupportedArchiveException(
                                    "This CBR file uses RAR5 compression, which isn't supported yet.",
                                    e
                                )
                            }
                            val bytes = out.toByteArray()
                            withContext(Dispatchers.Default) {
                                decodeSampledBitmapFromBytes(bytes, reqWidth, reqHeight)
                            }
                        }
                    }

                    ArchiveFormat.PDF -> {
                        val renderer = session.pdfHandle() ?: return@withLock null
                        renderPdfPage(renderer, entry.entryIndex.coerceAtLeast(0), reqWidth, reqHeight)
                    }
                }
            }
        }
    }

    private fun renderPdfPage(
        renderer: PdfRenderer,
        pageIndex: Int,
        reqWidth: Int,
        reqHeight: Int
    ): Bitmap? {
        if (pageIndex < 0 || pageIndex >= renderer.pageCount) return null
        val page = try {
            renderer.openPage(pageIndex)
        } catch (_: Throwable) {
            return null
        }
        return try {
            val srcW = page.width.coerceAtLeast(1)
            val srcH = page.height.coerceAtLeast(1)
            val targetW = reqWidth.coerceAtLeast(120)
            val targetH = reqHeight.coerceAtLeast(160)
            val fitScale = min(
                targetW.toFloat() / srcW.toFloat(),
                targetH.toFloat() / srcH.toFloat()
            ).coerceIn(0.1f, 3.5f)
            var dstW = (srcW * fitScale).roundToInt().coerceAtLeast(1)
            var dstH = (srcH * fitScale).roundToInt().coerceAtLeast(1)

            // Guard against excessive pixel allocations on low-memory devices
            val maxPixels = 5_500_000L
            val pixelCount = dstW.toLong() * dstH.toLong()
            if (pixelCount > maxPixels) {
                val shrink = kotlin.math.sqrt(maxPixels.toDouble() / pixelCount.toDouble()).toFloat()
                dstW = (dstW * shrink).roundToInt().coerceAtLeast(1)
                dstH = (dstH * shrink).roundToInt().coerceAtLeast(1)
            }

            val bitmap = Bitmap.createBitmap(dstW, dstH, Bitmap.Config.ARGB_8888)
            bitmap.eraseColor(Color.WHITE)
            page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
            bitmap
        } catch (_: OutOfMemoryError) {
            null
        } catch (_: Throwable) {
            null
        } finally {
            runCatching { page.close() }
        }
    }

    private fun decodeZipEntrySampledBitmap(
        zip: ZipFile,
        entry: ZipEntry,
        reqWidth: Int,
        reqHeight: Int
    ): Bitmap? {
        val isWebpOrGif = entry.name.substringAfterLast('.', "").lowercase(Locale.ROOT)
            .let { it == "webp" || it == "gif" }

        if (!isWebpOrGif) {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            zip.getInputStream(entry).use { stream ->
                BufferedInputStream(stream, 16 * 1024).use { buffered ->
                    BitmapFactory.decodeStream(buffered, null, bounds)
                }
            }
            if (bounds.outWidth > 0 && bounds.outHeight > 0) {
                val sampleSize = calculateInSampleSize(bounds.outWidth, bounds.outHeight, reqWidth, reqHeight)
                val opts = BitmapFactory.Options().apply {
                    inSampleSize = sampleSize
                    inPreferredConfig = Bitmap.Config.ARGB_8888
                }
                val decoded = zip.getInputStream(entry).use { stream ->
                    BufferedInputStream(stream, 32 * 1024).use { buffered ->
                        BitmapFactory.decodeStream(buffered, null, opts)
                    }
                }
                if (decoded != null) return decoded
            }
        }

        // Fallback (and primary path for WebP/animated WebP): read entry bytes so ImageDecoder / BitmapFactory
        // can inspect RIFF/ANIM headers and extract the first frame cleanly.
        val bytes = zip.getInputStream(entry).use { stream ->
            readStreamBytes(BufferedInputStream(stream, 32 * 1024))
        }
        return decodeSampledBitmapFromBytes(bytes, reqWidth, reqHeight)
    }

    internal fun decodeSampledBitmapFromBytes(
        bytes: ByteArray,
        reqWidth: Int,
        reqHeight: Int
    ): Bitmap? {
        if (bytes.isEmpty()) return null

        // On API 28+, decode animated WebP (or GIF) via ImageDecoder first so frame 0 is guaranteed
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && isAnimatedWebP(bytes)) {
            decodeWithImageDecoder(bytes, reqWidth, reqHeight)?.let { return it }
        }

        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth > 0 && bounds.outHeight > 0) {
            val sampleSize = calculateInSampleSize(bounds.outWidth, bounds.outHeight, reqWidth, reqHeight)
            val opts = BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)?.let { return it }
        }

        // General API 28+ fallback for WebP/VP8X/GIF variants where BitmapFactory returned null
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            decodeWithImageDecoder(bytes, reqWidth, reqHeight)?.let { return it }
        }

        return null
    }

    @RequiresApi(Build.VERSION_CODES.P)
    private fun decodeWithImageDecoder(
        bytes: ByteArray,
        reqWidth: Int,
        reqHeight: Int
    ): Bitmap? {
        return runCatching {
            val source = ImageDecoder.createSource(ByteBuffer.wrap(bytes))
            ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                val srcW = info.size.width.coerceAtLeast(1)
                val srcH = info.size.height.coerceAtLeast(1)
                val sample = calculateInSampleSize(srcW, srcH, reqWidth, reqHeight)
                if (sample > 1) {
                    decoder.setTargetSampleSize(sample)
                }
            }
        }.getOrNull()
    }

    private fun openZipRandomAccessIfSeekable(uri: Uri): Pair<ZipFile, ParcelFileDescriptor?>? {
        if (uri.scheme == "file") {
            val localFile = uri.path?.let { File(it) }
            if (localFile != null && localFile.exists() && localFile.length() > 0L) {
                return ZipFile(localFile) to null
            }
            throw UnsupportedArchiveException("Imported archive file could not be found.")
        }

        val pfd = try {
            context.contentResolver.openFileDescriptor(uri, "r")
        } catch (e: SecurityException) {
            throw ArchivePermissionException(
                "Permission to read this file from storage was revoked or expired. Please re-link its folder.",
                e
            )
        } catch (_: Throwable) {
            return null
        } ?: return null

        return try {
            val fdFile = File("/proc/self/fd/${pfd.fd}")
            val zip = ZipFile(fdFile)
            zip.size()
            zip to pfd
        } catch (_: Throwable) {
            runCatching { pfd.close() }
            null
        }
    }

    private fun openZipRandomAccess(
        uri: Uri,
        fileSizeBytes: Long,
        lastModifiedAt: Long
    ): Triple<ZipFile, ParcelFileDescriptor?, File?> {
        openZipRandomAccessIfSeekable(uri)?.let { (zip, pfd) ->
            return Triple(zip, pfd, null)
        }
        val cached = ensureCachedArchive(uri, fileSizeBytes, lastModifiedAt)
        return Triple(ZipFile(cached), null, cached)
    }

    private fun openPdfRandomAccess(
        uri: Uri,
        fileSizeBytes: Long,
        lastModifiedAt: Long
    ): Triple<PdfRenderer, ParcelFileDescriptor, File?> {
        if (uri.scheme == "file") {
            val localFile = uri.path?.let { File(it) }
            if (localFile != null && localFile.exists() && localFile.length() > 0L) {
                val pfd = ParcelFileDescriptor.open(localFile, ParcelFileDescriptor.MODE_READ_ONLY)
                return try {
                    Triple(PdfRenderer(pfd), pfd, localFile)
                } catch (e: SecurityException) {
                    runCatching { pfd.close() }
                    throw UnsupportedArchiveException("Password-protected PDF files are not supported.", e)
                } catch (e: Throwable) {
                    runCatching { pfd.close() }
                    throw UnsupportedArchiveException("Could not open PDF file (${e.localizedMessage ?: "corrupt"}).", e)
                }
            }
            throw UnsupportedArchiveException("Imported PDF file could not be found.")
        }

        val pfd = try {
            context.contentResolver.openFileDescriptor(uri, "r")
        } catch (e: SecurityException) {
            throw ArchivePermissionException(
                "Permission to read this file from storage was revoked or expired. Please re-link its folder.",
                e
            )
        } catch (_: Throwable) {
            null
        }

        if (pfd != null) {
            try {
                return Triple(PdfRenderer(pfd), pfd, null)
            } catch (e: SecurityException) {
                runCatching { pfd.close() }
                throw UnsupportedArchiveException("Password-protected PDF files are not supported.", e)
            } catch (_: Throwable) {
                // Non-seekable SAF pipe descriptor: fall back to cached local file below
                runCatching { pfd.close() }
            }
        }

        val cached = ensureCachedArchive(uri, fileSizeBytes, lastModifiedAt)
        val cachedPfd = ParcelFileDescriptor.open(cached, ParcelFileDescriptor.MODE_READ_ONLY)
        return try {
            Triple(PdfRenderer(cachedPfd), cachedPfd, cached)
        } catch (e: SecurityException) {
            runCatching { cachedPfd.close() }
            throw UnsupportedArchiveException("Password-protected PDF files are not supported.", e)
        } catch (e: Throwable) {
            runCatching { cachedPfd.close() }
            throw UnsupportedArchiveException("Could not open PDF file (${e.localizedMessage ?: "corrupt"}).", e)
        }
    }

    private fun extractZipIndexEntries(zip: ZipFile): List<PageIndexEntry> {
        val list = mutableListOf<PageIndexEntry>()
        val entriesEnum = zip.entries()
        var idx = 0
        while (entriesEnum.hasMoreElements()) {
            val entry = entriesEnum.nextElement()
            if (!entry.isDirectory && isSupportedImageEntry(entry.name)) {
                list.add(
                    PageIndexEntry(
                        entryName = entry.name,
                        uncompressedSize = entry.size,
                        entryIndex = idx
                    )
                )
            }
            idx++
        }
        return list
    }

    private fun openRarArchiveAndIndex(
        file: File
    ): Triple<Archive, Map<String, FileHeader>, List<PageIndexEntry>> {
        return try {
            val archive = Archive(file)
            if (archive.isEncrypted) {
                runCatching { archive.close() }
                throw UnsupportedArchiveException("Password-protected CBR archives are not supported.")
            }
            val headersMap = HashMap<String, FileHeader>()
            val entries = mutableListOf<PageIndexEntry>()
            val headers = archive.fileHeaders
            for ((idx, header) in headers.withIndex()) {
                if (!header.isDirectory && isSupportedImageEntry(header.fileName)) {
                    headersMap[header.fileName] = header
                    entries.add(
                        PageIndexEntry(
                            entryName = header.fileName,
                            uncompressedSize = header.fullUnpackSize,
                            entryIndex = idx
                        )
                    )
                }
            }
            Triple(archive, headersMap, entries)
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

    private fun ensureCachedArchive(
        uri: Uri,
        fileSizeBytes: Long,
        lastModifiedAt: Long
    ): File {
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

        val hash = sha256(uri.toString())
        val target = File(archiveCacheDir, "$hash.archive")
        val metaFile = File(archiveCacheDir, "$hash.meta")
        val expectedStamp = "$fileSizeBytes:$lastModifiedAt"

        if (target.exists() && target.length() > 0L) {
            val storedStamp = runCatching { if (metaFile.exists()) metaFile.readText().trim() else "" }.getOrDefault("")
            val stampMatches = (fileSizeBytes <= 0L && lastModifiedAt <= 0L) || storedStamp == expectedStamp
            if (stampMatches) {
                target.setLastModified(System.currentTimeMillis())
                return target
            }
        }

        trimArchiveCacheIfNeeded(protectedHash = hash)

        val temp = File(archiveCacheDir, "$hash.tmp")
        try {
            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(temp).use { output ->
                    input.copyTo(output, bufferSize = 64 * 1024)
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
        runCatching { metaFile.writeText(expectedStamp) }
        runCatching { target.setLastModified(System.currentTimeMillis()) }
        trimArchiveCacheIfNeeded(protectedHash = hash)
        return target
    }

    internal fun trimArchiveCacheIfNeeded(
        protectedHash: String? = null,
        maxCacheBytes: Long = MAX_ARCHIVE_CACHE_BYTES,
        maxCachedFiles: Int = MAX_ARCHIVE_CACHE_FILES
    ) {
        val files = archiveCacheDir.listFiles()
            ?.filter { it.isFile && it.name.endsWith(".archive") }
            ?.sortedBy { it.lastModified() }
            ?: return
        val protectedFileName = protectedHash?.takeIf { it.isNotBlank() }?.let { "$it.archive" }
        var remainingFiles = files.size
        var totalSize = files.sumOf { it.length() }

        for (candidate in files) {
            if (remainingFiles <= maxCachedFiles && totalSize <= maxCacheBytes) {
                break
            }
            if (protectedFileName != null && candidate.name == protectedFileName) {
                continue
            }
            val candidateSize = candidate.length()
            val metaVictim = File(archiveCacheDir, candidate.name.removeSuffix(".archive") + ".meta")
            val deleted = candidate.delete()
            metaVictim.delete()
            if (deleted || !candidate.exists()) {
                remainingFiles--
                totalSize = (totalSize - candidateSize).coerceAtLeast(0L)
            }
        }
    }

    private fun sniffFormatFromUri(uri: Uri, fallback: ArchiveFormat): ArchiveFormat {
        val header = ByteArray(16)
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
        return parseMagicFormat(header, read) ?: fallback
    }

    private fun sniffFormatFromFile(file: File, fallback: ArchiveFormat): ArchiveFormat {
        val header = ByteArray(16)
        val read = FileInputStream(file).use { it.read(header) }
        return parseMagicFormat(header, read) ?: fallback
    }

    private fun parseMagicFormat(header: ByteArray, read: Int): ArchiveFormat? {
        if (read >= 2 && header[0] == 0x50.toByte() && header[1] == 0x4B.toByte()) {
            return ArchiveFormat.CBZ
        }
        if (read >= 4 && header[0] == 0x52.toByte() && header[1] == 0x61.toByte() &&
            header[2] == 0x72.toByte() && header[3] == 0x21.toByte()
        ) {
            return ArchiveFormat.CBR
        }
        if (read >= 4) {
            for (i in 0..(read - 4)) {
                if (header[i] == 0x25.toByte() && header[i + 1] == 0x50.toByte() &&
                    header[i + 2] == 0x44.toByte() && header[i + 3] == 0x46.toByte()
                ) {
                    return ArchiveFormat.PDF
                }
            }
        }
        return null
    }

    private fun saveThumbnailScaled(
        thumb: Bitmap,
        destFile: File,
        targetWidthPx: Int,
        targetHeightPx: Int
    ): String? {
        val maxW = targetWidthPx.coerceAtLeast(160)
        val maxH = targetHeightPx.coerceAtLeast(220)
        if (!thumb.isRecycled && (thumb.width > maxW * 1.25f || thumb.height > maxH * 1.25f)) {
            val scale = min(maxW.toFloat() / thumb.width.toFloat(), maxH.toFloat() / thumb.height.toFloat())
            val dstW = (thumb.width * scale).roundToInt().coerceAtLeast(1)
            val dstH = (thumb.height * scale).roundToInt().coerceAtLeast(1)
            val scaled = runCatching { Bitmap.createScaledBitmap(thumb, dstW, dstH, true) }.getOrNull()
            if (scaled != null) {
                if (scaled !== thumb) thumb.recycle()
                return saveThumbnailBitmap(scaled, destFile)
            }
        }
        return saveThumbnailBitmap(thumb, destFile)
    }

    private fun saveThumbnailBitmap(thumb: Bitmap, destFile: File): String? {
        return try {
            val tmp = File(destFile.parentFile, "${destFile.name}.tmp")
            FileOutputStream(tmp).use { fos ->
                thumb.compress(Bitmap.CompressFormat.JPEG, 82, fos)
            }
            if (destFile.exists()) destFile.delete()
            tmp.renameTo(destFile)
            destFile.absolutePath
        } catch (_: Throwable) {
            null
        } finally {
            thumb.recycle()
        }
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
        val normalized = rawName.replace('\\', '/').removePrefix("./")
        if (normalized.contains("__MACOSX/") || normalized.startsWith(".")) return false
        val leaf = normalized.substringAfterLast('/')
        if (leaf.startsWith(".") || leaf.equals("Thumbs.db", ignoreCase = true)) return false
        val ext = leaf.substringAfterLast('.', "").lowercase(Locale.ROOT)
        return ext in SUPPORTED_IMAGE_EXTENSIONS
    }

    private fun sha256(value: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(value.toByteArray())
        return digest.joinToString("") { "%02x".format(it) }.take(24)
    }

    companion object {
        internal const val MAX_ARCHIVE_CACHE_BYTES = 200L * 1024L * 1024L
        internal const val MAX_ARCHIVE_CACHE_FILES = 2
        private val SUPPORTED_IMAGE_EXTENSIONS = setOf("jpg", "jpeg", "png", "webp", "bmp", "gif")

        internal fun isAnimatedWebP(bytes: ByteArray): Boolean {
            if (bytes.size < 21) return false
            // "RIFF" .... "WEBP"
            if (bytes[0] != 0x52.toByte() || bytes[1] != 0x49.toByte() ||
                bytes[2] != 0x46.toByte() || bytes[3] != 0x46.toByte() ||
                bytes[8] != 0x57.toByte() || bytes[9] != 0x45.toByte() ||
                bytes[10] != 0x42.toByte() || bytes[11] != 0x50.toByte()
            ) {
                return false
            }
            // "VP8X" extended chunk with Animation flag (bit 1 = 0x02 at byte 20)
            if (bytes[12] == 0x56.toByte() && bytes[13] == 0x50.toByte() &&
                bytes[14] == 0x38.toByte() && bytes[15] == 0x58.toByte() &&
                (bytes[20].toInt() and 0x02) != 0
            ) {
                return true
            }
            // Also scan initial header bytes for "ANIM" chunk
            val limit = min(bytes.size - 4, 128)
            for (i in 12..limit) {
                if (bytes[i] == 0x41.toByte() && bytes[i + 1] == 0x4E.toByte() &&
                    bytes[i + 2] == 0x49.toByte() && bytes[i + 3] == 0x4D.toByte()
                ) {
                    return true
                }
            }
            return false
        }

        fun calculateInSampleSize(
            srcWidth: Int,
            srcHeight: Int,
            reqWidth: Int,
            reqHeight: Int
        ): Int {
            var inSampleSize = 1
            if (srcHeight > reqHeight || srcWidth > reqWidth) {
                val halfHeight = srcHeight / 2
                val halfWidth = srcWidth / 2
                while (halfHeight / inSampleSize >= reqHeight && halfWidth / inSampleSize >= reqWidth) {
                    inSampleSize *= 2
                }
            }
            return inSampleSize.coerceAtLeast(1)
        }

        fun buildPageCacheKey(
            documentUri: String,
            fileSizeBytes: Long,
            lastModifiedAt: Long,
            pageIndex: Int,
            highRes: Boolean
        ): String = "$documentUri#$fileSizeBytes#$lastModifiedAt#$pageIndex#${if (highRes) "hi" else "fit"}"

        fun buildThumbCacheKey(
            documentUri: String,
            fileSizeBytes: Long,
            lastModifiedAt: Long,
            pageIndex: Int
        ): String = "$documentUri#$fileSizeBytes#$lastModifiedAt#thumb#$pageIndex"
    }
}
