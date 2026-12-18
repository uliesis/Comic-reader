package com.example.data.repository

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.SystemClock
import android.provider.DocumentsContract
import android.util.LruCache
import androidx.compose.runtime.Immutable
import androidx.documentfile.provider.DocumentFile
import androidx.room.withTransaction
import com.example.data.archive.CachedPageIndexData
import com.example.data.archive.ComicArchiveReader
import com.example.data.archive.FolderScanner
import com.example.data.archive.OpenedBookSession
import com.example.data.library.ReadingStatsCalculator
import com.example.data.local.AppDatabase
import com.example.data.local.BookPageIndexEntity
import com.example.data.local.ComicBookEntity
import com.example.data.local.CustomPageBubblesEntity
import com.example.data.local.CustomPagePanelsEntity
import com.example.data.local.DetectedPagePanelsEntity
import com.example.data.local.LinkedFolderEntity
import com.example.data.local.PageBookmarkEntity
import com.example.data.local.ReaderPreferences
import com.example.data.local.ReaderPreferencesStore
import com.example.data.local.ReadingDailyStatsEntity
import com.example.data.local.ReadingHistoryEntity
import com.example.R
import com.example.model.AppLanguage
import com.example.model.AppThemeMode
import com.example.model.ArchiveFormat
import com.example.model.ComicType
import com.example.model.FullPageFitMode
import com.example.model.LibraryDisplayLayout
import com.example.model.LibraryViewMode
import com.example.model.NormalizedRect
import com.example.model.PageTurnAnimation
import com.example.model.PanelSwipeAction
import com.example.model.ReadingMode
import com.example.model.ScanPreset
import com.example.widget.ReadingProgressWidgetUpdater
import com.example.ui.i18n.AppLocaleManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.coroutineContext

@Immutable
data class ImportProgressState(
    val isImporting: Boolean = false,
    val folderName: String = "",
    val discoveredCount: Int = 0,
    val processedCount: Int = 0,
    val totalCount: Int = 0,
    val phaseLabel: String = ""
) {
    val fraction: Float?
        get() = when {
            totalCount > 0 -> (processedCount.toFloat() / totalCount.toFloat()).coerceIn(0f, 1f)
            else -> null
        }
}

class LibraryRepository(context: Context) {

    private val appContext = context.applicationContext
    private val database = AppDatabase.getInstance(appContext)
    private val dao = database.libraryDao()
    private val statsDao = database.readingStatsDao()
    private val collectionDao = database.collectionDao()
    private val prefsStore = ReaderPreferencesStore(appContext)
    private val scanner = FolderScanner(appContext)
    private val archiveReader = ComicArchiveReader(appContext)

    private val coverSemaphore = Semaphore(3)
    private val inFlightOrAttemptedCovers = ConcurrentHashMap.newKeySet<String>()
    private val statsResetMutex = Mutex()

    // In-memory LRU cache for auto-detected panel bounding boxes per comic + file version + page
    private val detectedPanelMemoryCache = LruCache<String, List<NormalizedRect>>(150)

    private val _importProgress = MutableStateFlow(ImportProgressState())
    val importProgress: StateFlow<ImportProgressState> = _importProgress.asStateFlow()

    val folders: Flow<List<LinkedFolderEntity>> = dao.observeFolders()
    val books: Flow<List<ComicBookEntity>> = dao.observeAllBooks()
    val preferences: Flow<ReaderPreferences> = prefsStore.preferences
    val readingHistory: Flow<List<ReadingHistoryEntity>> = statsDao.observeAllHistory()
    val readingDailyStats: Flow<List<ReadingDailyStatsEntity>> = statsDao.observeAllDailyStats()

    fun observeBook(documentUri: String): Flow<ComicBookEntity?> = dao.observeBook(documentUri)

    suspend fun linkAndScanFolder(treeUri: Uri): Int = withContext(Dispatchers.IO) {
        takePersistablePermissionSafe(treeUri)
        scanFolder(treeUri)
    }

    private fun takePersistablePermissionSafe(uri: Uri) {
        try {
            appContext.contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            )
        } catch (_: SecurityException) {
            try {
                appContext.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            } catch (_: SecurityException) {
            }
        }
    }

    suspend fun pruneUnpermittedEntries(): Int = withContext(Dispatchers.IO) {
        val persistedReadUris = appContext.contentResolver.persistedUriPermissions
            .filter { it.isReadPermission }
            .map { it.uri.toString() }
            .toSet()

        var removed = 0
        val currentFolders = dao.getAllFoldersOnce()
        for (folder in currentFolders) {
            if (folder.treeUri !in persistedReadUris) {
                val folderBooks = dao.getBooksForFolderOnce(folder.treeUri)
                deleteCoverFiles(folderBooks)
                dao.deleteBooksForFolder(folder.treeUri)
                dao.deleteFolder(folder.treeUri)
                removed++
            }
        }

        val singleFiles = dao.getBooksForFolderOnce(SINGLE_FILES_FOLDER_URI)
        for (book in singleFiles) {
            val isLocalFile = book.documentUri.startsWith("file://")
            if (isLocalFile) {
                val localExists = Uri.parse(book.documentUri).path?.let { File(it).exists() } == true
                if (!localExists) {
                    deleteBookAndCaches(book)
                    removed++
                }
            } else if (book.documentUri !in persistedReadUris) {
                deleteBookAndCaches(book)
                removed++
            }
        }
        removed
    }

    suspend fun rescanAllFolders(): Int = withContext(Dispatchers.IO) {
        pruneUnpermittedEntries()
        val currentFolders = dao.getAllFoldersOnce()
        var totalFound = 0
        try {
            for ((index, folder) in currentFolders.withIndex()) {
                ensureActive()
                try {
                    totalFound += scanFolder(
                        treeUri = Uri.parse(folder.treeUri),
                        folderStepPrefix = if (currentFolders.size > 1) "${index + 1}/${currentFolders.size}: " else "",
                        manageProgressLifecycle = false
                    )
                } catch (_: SecurityException) {
                    val folderBooks = dao.getBooksForFolderOnce(folder.treeUri)
                    deleteCoverFiles(folderBooks)
                    dao.deleteBooksForFolder(folder.treeUri)
                    dao.deleteFolder(folder.treeUri)
                }
            }
            val singleBooksMissingCover = dao.getBooksForFolderOnce(SINGLE_FILES_FOLDER_URI)
                .filter { !hasWorkingCover(it) }
            if (singleBooksMissingCover.isNotEmpty()) {
                backfillMissingCovers(
                    books = singleBooksMissingCover,
                    folderLabel = AppLocaleManager.getString(appContext, R.string.folders_import_imported_files),
                    totalBooksInScope = singleBooksMissingCover.size,
                    emitProgress = { state, force ->
                        if (force || state.processedCount == state.totalCount) {
                            _importProgress.value = state
                        }
                    }
                )
            }
        } finally {
            _importProgress.value = ImportProgressState()
        }
        totalFound
    }

    suspend fun scanFolder(
        treeUri: Uri,
        folderStepPrefix: String = "",
        manageProgressLifecycle: Boolean = true
    ): Int = withContext(Dispatchers.IO) {
        val treeUriString = treeUri.toString()
        val now = System.currentTimeMillis()
        var lastProgressEmitMs = 0L

        fun emitThrottled(state: ImportProgressState, force: Boolean = false) {
            val elapsed = SystemClock.elapsedRealtime() - lastProgressEmitMs
            if (force || elapsed >= PROGRESS_THROTTLE_MS) {
                lastProgressEmitMs = SystemClock.elapsedRealtime()
                _importProgress.value = state
            }
        }

        if (manageProgressLifecycle) {
            emitThrottled(
                ImportProgressState(
                    isImporting = true,
                    folderName = "$folderStepPrefix${AppLocaleManager.getString(appContext, R.string.folders_import_scanning)}",
                    phaseLabel = AppLocaleManager.getString(appContext, R.string.folders_import_listing)
                ),
                force = true
            )
        }

        try {
            val scanResult = scanner.scanTreeFolder(treeUri) { discoveredCount ->
                emitThrottled(
                    ImportProgressState(
                        isImporting = true,
                        folderName = "$folderStepPrefix${treeUri.lastPathSegment ?: AppLocaleManager.getString(appContext, R.string.folders_import_folder_fallback)}",
                        discoveredCount = discoveredCount,
                        phaseLabel = AppLocaleManager.getString(appContext, R.string.folders_import_found, discoveredCount)
                    )
                )
            }

            ensureActive()

            emitThrottled(
                ImportProgressState(
                    isImporting = true,
                    folderName = "$folderStepPrefix${scanResult.folderDisplayName}",
                    discoveredCount = scanResult.files.size,
                    processedCount = 0,
                    totalCount = scanResult.files.size,
                    phaseLabel = AppLocaleManager.getString(appContext, R.string.folders_import_saving)
                ),
                force = true
            )

            val existingBooks = dao.getBooksForFolderOnce(treeUriString).associateBy { it.documentUri }
            val prefs = prefsStore.preferences.first()
            val scannedUris = HashSet<String>(scanResult.files.size)
            val staleCacheUris = mutableListOf<String>()

            val updatedBooks = withContext(Dispatchers.Default) {
                scanResult.files.mapIndexed { idx, file ->
                    coroutineContext.ensureActive()
                    scannedUris.add(file.documentUri)

                    val prev = existingBooks[file.documentUri]
                    val isUnchanged = prev != null &&
                        prev.fileSizeBytes == file.fileSizeBytes &&
                        prev.lastModifiedAt == file.lastModifiedAt

                    if (prev != null && !isUnchanged) {
                        staleCacheUris.add(file.documentUri)
                        if (!prev.hasCustomCover) {
                            prev.coverPath?.let { oldCover -> runCatching { File(oldCover).delete() } }
                            inFlightOrAttemptedCovers.remove(
                                coverAttemptKey(file.documentUri, file.fileSizeBytes, file.lastModifiedAt)
                            )
                        }
                    }

                    if ((idx + 1) % 50 == 0 || idx + 1 == scanResult.files.size) {
                        emitThrottled(
                            ImportProgressState(
                                isImporting = true,
                                folderName = "$folderStepPrefix${scanResult.folderDisplayName}",
                                discoveredCount = scanResult.files.size,
                                processedCount = idx + 1,
                                totalCount = scanResult.files.size,
                                phaseLabel = AppLocaleManager.getString(
                                    appContext,
                                    R.string.folders_import_preparing_batch,
                                    idx + 1,
                                    scanResult.files.size
                                )
                            )
                        )
                    }

                    if (isUnchanged && prev != null) {
                        val validAutoCover = prev.hasCustomCover ||
                            (prev.coverPath != null && prev.coverPath.contains("page1_v2_"))
                        prev.copy(
                            fileName = file.fileName,
                            coverPath = if (validAutoCover) prev.coverPath else null
                        )
                    } else {
                        ComicBookEntity(
                            documentUri = file.documentUri,
                            folderUri = treeUriString,
                            title = prev?.title ?: file.title,
                            fileName = file.fileName,
                            format = file.format.name,
                            fileSizeBytes = file.fileSizeBytes,
                            lastModifiedAt = file.lastModifiedAt,
                            pageCount = 0,
                            currentPage = prev?.currentPage ?: 0,
                            currentPanelIndex = prev?.currentPanelIndex ?: 0,
                            readingMode = prev?.readingMode ?: prefs.defaultReadingMode.name,
                            comicType = prev?.comicType ?: prefs.defaultComicType.name,
                            coverPath = if (prev?.hasCustomCover == true) prev.coverPath else null,
                            hasCustomCover = prev?.hasCustomCover ?: false,
                            lastReadAt = prev?.lastReadAt ?: 0L,
                            addedAt = prev?.addedAt ?: now,
                            manualSeriesName = prev?.manualSeriesName,
                            seriesExcluded = prev?.seriesExcluded ?: false
                        )
                    }
                }
            }

            // Validate on IO whether existing cover files actually exist and are decodable (never overwriting working/custom covers)
            val validatedBooks = updatedBooks.map { candidate ->
                ensureActive()
                if (candidate.coverPath != null && !archiveReader.isValidCoverFile(candidate.coverPath)) {
                    candidate.copy(coverPath = null, hasCustomCover = false)
                } else {
                    candidate
                }
            }

            ensureActive()

            val removedBooks = existingBooks.values.filter { it.documentUri !in scannedUris }
            deleteCoverFiles(removedBooks)
            val removedUris = removedBooks.map { it.documentUri }
            for (removedUri in removedUris) {
                collectionDao.handleFileDeletion(removedUri, now)
            }

            val existingFolder = dao.getAllFoldersOnce().firstOrNull { it.treeUri == treeUriString }
            val folderEntity = LinkedFolderEntity(
                treeUri = treeUriString,
                displayName = scanResult.folderDisplayName,
                addedAt = existingFolder?.addedAt ?: now,
                lastScannedAt = now,
                fileCount = validatedBooks.size
            )

            // Single atomic Room transaction with batched upserts and deletes
            dao.commitFolderScanBatch(
                folder = folderEntity,
                booksToUpsert = validatedBooks,
                removedBookUris = removedUris,
                staleCacheBookUris = staleCacheUris
            )

            // Restore any pending backup progress, settings, panels, and guide links matched strictly by (fileName, fileSizeBytes)
            runCatching {
                com.example.data.sync.BackupSyncRepository(appContext, database, prefsStore)
                    .applyPendingBackupToScannedBooks(validatedBooks)
            }

            val missingCovers = validatedBooks.filter { it.coverPath.isNullOrBlank() }
            if (missingCovers.isNotEmpty()) {
                backfillMissingCovers(
                    books = missingCovers,
                    folderLabel = "$folderStepPrefix${scanResult.folderDisplayName}",
                    totalBooksInScope = validatedBooks.size,
                    emitProgress = { state, force -> emitThrottled(state, force) }
                )
            }

            validatedBooks.size
        } finally {
            if (manageProgressLifecycle) {
                _importProgress.value = ImportProgressState()
            }
        }
    }

    private fun hasWorkingCover(book: ComicBookEntity): Boolean {
        val path = book.coverPath ?: return false
        val isFreshOrCustom = book.hasCustomCover || path.contains("page1_v2_")
        return isFreshOrCustom && archiveReader.isValidCoverFile(path)
    }

    private suspend fun backfillMissingCovers(
        books: List<ComicBookEntity>,
        folderLabel: String,
        totalBooksInScope: Int,
        emitProgress: (ImportProgressState, Boolean) -> Unit
    ) {
        for (book in books) {
            inFlightOrAttemptedCovers.remove(
                coverAttemptKey(book.documentUri, book.fileSizeBytes, book.lastModifiedAt)
            )
        }
        val total = books.size
        books.forEachIndexed { index, book ->
            coroutineContext.ensureActive()
            emitProgress(
                ImportProgressState(
                    isImporting = true,
                    folderName = folderLabel,
                    discoveredCount = totalBooksInScope,
                    processedCount = index,
                    totalCount = total,
                    phaseLabel = AppLocaleManager.getString(appContext, R.string.folders_import_generating_covers)
                ),
                index == 0
            )
            try {
                ensureCoverThumbnail(book, targetWidthPx = 260, targetHeightPx = 380)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                // Skip unreadable or corrupt comic files without interrupting the remaining queue
            }
        }
        emitProgress(
            ImportProgressState(
                isImporting = true,
                folderName = folderLabel,
                discoveredCount = totalBooksInScope,
                processedCount = total,
                totalCount = total,
                phaseLabel = AppLocaleManager.getString(appContext, R.string.folders_import_generating_covers)
            ),
            true
        )
    }

    /**
     * Lazily extracts ONLY the first cover image at small thumbnail bounds using a Semaphore(3).
     * Failures on any individual file are isolated and never interrupt the rest of the library.
     */
    suspend fun ensureCoverThumbnail(
        book: ComicBookEntity,
        targetWidthPx: Int = 260,
        targetHeightPx: Int = 380
    ) {
        val attemptKey = coverAttemptKey(book.documentUri, book.fileSizeBytes, book.lastModifiedAt)
        val existingCover = book.coverPath
        if (existingCover != null) {
            val isFreshOrCustom = book.hasCustomCover || existingCover.contains("page1_v2_")
            val valid = if (isFreshOrCustom) {
                withContext(Dispatchers.IO) { archiveReader.isValidCoverFile(existingCover) }
            } else {
                false
            }
            if (valid) return
        }
        if (!inFlightOrAttemptedCovers.add(attemptKey)) return

        try {
            coverSemaphore.withPermit {
                coroutineContext.ensureActive()
                val latestBook = withContext(Dispatchers.IO) { dao.getBookOnce(book.documentUri) } ?: return@withPermit
                if (latestBook.coverPath != null) {
                    val isFreshOrCustom = latestBook.hasCustomCover || latestBook.coverPath.contains("page1_v2_")
                    if (isFreshOrCustom && withContext(Dispatchers.IO) { archiveReader.isValidCoverFile(latestBook.coverPath) }) {
                        return@withPermit
                    }
                }
                val (coverPath, detectedFormat) = archiveReader.extractCoverThumbnailOnly(
                    documentUri = latestBook.documentUri,
                    hintFormat = latestBook.archiveFormatEnum(),
                    fileSizeBytes = latestBook.fileSizeBytes,
                    lastModifiedAt = latestBook.lastModifiedAt,
                    targetWidthPx = targetWidthPx,
                    targetHeightPx = targetHeightPx
                )
                withContext(Dispatchers.IO) {
                    if (coverPath != null) {
                        dao.updateBookCover(latestBook.documentUri, coverPath, hasCustomCover = false)
                        ReadingProgressWidgetUpdater.requestUpdate(appContext)
                    }
                    if (detectedFormat.name != latestBook.format) {
                        dao.updateBookPageCountAndFormat(
                            latestBook.documentUri,
                            latestBook.pageCount,
                            detectedFormat.name
                        )
                    }
                }
            }
        } catch (e: CancellationException) {
            inFlightOrAttemptedCovers.remove(attemptKey)
            throw e
        } catch (_: Throwable) {
            // Keep attempted key recorded for this file version so corrupt books aren't retried in a loop
        }
    }

    suspend fun setCustomCoverFromBitmap(documentUri: String, bitmap: Bitmap): Boolean {
        val book = withContext(Dispatchers.IO) { dao.getBookOnce(documentUri) } ?: return false
        val savedPath = archiveReader.saveBitmapAsCustomCover(
            documentUri = documentUri,
            sourceBitmap = bitmap,
            oldCoverPath = book.coverPath
        ) ?: return false

        inFlightOrAttemptedCovers.remove(
            coverAttemptKey(book.documentUri, book.fileSizeBytes, book.lastModifiedAt)
        )
        withContext(Dispatchers.IO) {
            dao.updateBookCover(documentUri, savedPath, hasCustomCover = true)
        }
        ReadingProgressWidgetUpdater.requestUpdate(appContext)
        return true
    }

    suspend fun resetCoverToFirstPage(documentUri: String): Boolean {
        val book = withContext(Dispatchers.IO) { dao.getBookOnce(documentUri) } ?: return false
        withContext(Dispatchers.IO) {
            book.coverPath?.let { old -> runCatching { File(old).delete() } }
            dao.updateBookCover(documentUri, null, hasCustomCover = false)
        }
        inFlightOrAttemptedCovers.remove(
            coverAttemptKey(book.documentUri, book.fileSizeBytes, book.lastModifiedAt)
        )
        val (page1Path, detectedFormat) = archiveReader.extractCoverThumbnailOnly(
            documentUri = book.documentUri,
            hintFormat = book.archiveFormatEnum(),
            fileSizeBytes = book.fileSizeBytes,
            lastModifiedAt = book.lastModifiedAt
        )
        withContext(Dispatchers.IO) {
            if (page1Path != null) {
                dao.updateBookCover(documentUri, page1Path, hasCustomCover = false)
            }
            if (detectedFormat.name != book.format) {
                dao.updateBookPageCountAndFormat(book.documentUri, book.pageCount, detectedFormat.name)
            }
        }
        ReadingProgressWidgetUpdater.requestUpdate(appContext)
        return page1Path != null
    }

    suspend fun importSingleFile(uri: Uri): ComicBookEntity? = withContext(Dispatchers.IO) {
        takePersistablePermissionSafe(uri)
        val inspected = scanner.inspectSingleFile(uri) ?: return@withContext null

        val isPersisted = appContext.contentResolver.persistedUriPermissions
            .any { it.isReadPermission && it.uri == uri }

        val finalUriString = if (isPersisted) {
            uri.toString()
        } else {
            val importedDir = File(appContext.filesDir, "imported_books").apply { mkdirs() }
            val ext = inspected.format.extension.lowercase()
            val hash = sha256(uri.toString())
            val destFile = File(importedDir, "$hash.$ext")
            appContext.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(destFile).use { output ->
                    input.copyTo(output, bufferSize = 64 * 1024)
                }
            } ?: return@withContext null
            Uri.fromFile(destFile).toString()
        }

        val existing = dao.getBookOnce(finalUriString)
        if (existing != null &&
            existing.fileSizeBytes == inspected.fileSizeBytes &&
            existing.lastModifiedAt == inspected.lastModifiedAt
        ) {
            return@withContext existing
        }

        val prefs = prefsStore.preferences.first()
        val entity = ComicBookEntity(
            documentUri = finalUriString,
            folderUri = SINGLE_FILES_FOLDER_URI,
            title = existing?.title ?: inspected.title,
            fileName = inspected.fileName,
            format = inspected.format.name,
            fileSizeBytes = inspected.fileSizeBytes,
            lastModifiedAt = inspected.lastModifiedAt,
            pageCount = 0,
            currentPage = existing?.currentPage ?: 0,
            currentPanelIndex = existing?.currentPanelIndex ?: 0,
            readingMode = existing?.readingMode ?: prefs.defaultReadingMode.name,
            comicType = existing?.comicType ?: prefs.defaultComicType.name,
            coverPath = if (existing?.hasCustomCover == true) existing.coverPath else null,
            hasCustomCover = existing?.hasCustomCover ?: false,
            lastReadAt = existing?.lastReadAt ?: 0L,
            addedAt = existing?.addedAt ?: System.currentTimeMillis(),
            manualSeriesName = existing?.manualSeriesName,
            seriesExcluded = existing?.seriesExcluded ?: false
        )
        dao.upsertBook(entity)
        entity
    }

    suspend fun unlinkFolder(treeUri: String) = withContext(Dispatchers.IO) {
        try {
            appContext.contentResolver.releasePersistableUriPermission(
                Uri.parse(treeUri),
                Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
        } catch (_: Throwable) {
        }
        val booksToRemove = dao.getBooksForFolderOnce(treeUri)
        deleteCoverFiles(booksToRemove)
        val uris = booksToRemove.map { it.documentUri }
        if (uris.isNotEmpty()) {
            deleteBookmarkFilesByUris(uris)
            uris.chunked(400).forEach { chunk ->
                dao.deleteBookPageIndexesByUris(chunk)
                dao.deleteAllDetectedPanelsByUris(chunk)
                dao.deleteAllBookmarksByUris(chunk)
            }
        }
        dao.deleteBooksForFolder(treeUri)
        dao.deleteFolder(treeUri)
        ReadingProgressWidgetUpdater.requestUpdate(appContext)
    }

    data class BatchDeleteResult(
        val deletedCount: Int,
        val failedCount: Int,
        val deletedUris: Set<String>
    )

    suspend fun deleteBooks(
        books: List<ComicBookEntity>,
        deleteFromDevice: Boolean = true
    ): BatchDeleteResult = withContext(Dispatchers.IO) {
        if (books.isEmpty()) {
            return@withContext BatchDeleteResult(0, 0, emptySet())
        }
        ensureCleanStatsResetOnce()
        val deletedBooks = mutableListOf<ComicBookEntity>()
        var failedCount = 0
        for (book in books) {
            val deletedPhysical = if (deleteFromDevice) {
                deletePhysicalFile(book.documentUri)
            } else {
                true
            }
            if (!deleteFromDevice || deletedPhysical) {
                deletedBooks.add(book)
            } else {
                failedCount++
            }
        }
        if (deletedBooks.isNotEmpty()) {
            deleteCoverFiles(deletedBooks)
            deleteBookmarkFilesByUris(deletedBooks.map { it.documentUri })
            val now = System.currentTimeMillis()
            for (deleted in deletedBooks) {
                collectionDao.handleFileDeletion(deleted.documentUri, now)
            }
            dao.deleteBooksAndCachesBatch(deletedBooks.map { it.documentUri })
            ReadingProgressWidgetUpdater.requestUpdate(appContext)
        }
        BatchDeleteResult(
            deletedCount = deletedBooks.size,
            failedCount = failedCount,
            deletedUris = deletedBooks.mapTo(LinkedHashSet()) { it.documentUri }
        )
    }

    suspend fun deleteBook(
        book: ComicBookEntity,
        deleteFromDevice: Boolean
    ): Boolean = withContext(Dispatchers.IO) {
        ensureCleanStatsResetOnce()
        var deletedPhysical = true
        if (deleteFromDevice) {
            deletedPhysical = deletePhysicalFile(book.documentUri)
        }
        if (!deleteFromDevice || deletedPhysical) {
            deleteBookAndCaches(book)
            ReadingProgressWidgetUpdater.requestUpdate(appContext)
        }
        deletedPhysical
    }

    private suspend fun deleteBookAndCaches(book: ComicBookEntity) {
        book.coverPath?.let { path -> runCatching { File(path).delete() } }
        deleteBookmarkFilesByUris(listOf(book.documentUri))
        collectionDao.handleFileDeletion(book.documentUri, System.currentTimeMillis())
        dao.deleteBook(book.documentUri)
        dao.deleteAllCustomPanelsForBook(book.documentUri)
        dao.deleteAllCustomBubblesForBook(book.documentUri)
        dao.deleteBookPageIndex(book.documentUri)
        dao.deleteAllDetectedPanelsForBook(book.documentUri)
        dao.deleteAllBookmarksForBook(book.documentUri)
    }

    private fun deleteCoverFiles(books: List<ComicBookEntity>) {
        for (book in books) {
            book.coverPath?.let { path -> runCatching { File(path).delete() } }
        }
    }

    private suspend fun deleteBookmarkFilesByUris(uris: List<String>) {
        for (uri in uris) {
            runCatching {
                dao.getBookmarksForBookOnce(uri).forEach { bookmark ->
                    bookmark.thumbnailPath?.let { path -> runCatching { File(path).delete() } }
                }
            }
        }
    }

    private fun deletePhysicalFile(documentUri: String): Boolean {
        val uri = Uri.parse(documentUri)
        if (uri.scheme == "file") {
            val file = uri.path?.let { File(it) } ?: return false
            return !file.exists() || file.delete()
        }
        return try {
            val deletedByContract = DocumentsContract.deleteDocument(appContext.contentResolver, uri)
            if (deletedByContract) {
                true
            } else {
                val doc = DocumentFile.fromSingleUri(appContext, uri)
                doc == null || !doc.exists() || doc.delete()
            }
        } catch (_: Exception) {
            try {
                val doc = DocumentFile.fromSingleUri(appContext, uri)
                doc == null || !doc.exists() || doc.delete()
            } catch (_: Exception) {
                false
            }
        }
    }

    private fun sha256(value: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(value.toByteArray())
        return digest.joinToString("") { "%02x".format(it) }.take(24)
    }

    suspend fun updateBookReadingSettings(
        documentUri: String,
        readingMode: ReadingMode,
        comicType: ComicType,
        scanPreset: ScanPreset,
        scanContrast: Float
    ) {
        val now = System.currentTimeMillis()
        database.withTransaction {
            dao.updateBookSettings(
                documentUri = documentUri,
                readingMode = readingMode.name,
                comicType = comicType.name,
                scanPreset = scanPreset.name,
                scanContrast = scanContrast
            )
            collectionDao.updateLinkedStepsComicTypeByUri(
                documentUri = documentUri,
                comicType = comicType.name,
                nowMs = now
            )
        }
    }

    suspend fun updateReadingProgress(
        documentUri: String,
        page: Int,
        panelIndex: Int,
        pageCount: Int
    ) {
        dao.updateReadingProgress(
            documentUri = documentUri,
            page = page,
            panelIndex = panelIndex,
            pageCount = pageCount,
            lastReadAt = System.currentTimeMillis()
        )
        ReadingProgressWidgetUpdater.requestUpdate(appContext)
    }

    suspend fun openBookSession(documentUri: String): OpenedBookSession {
        val book = withContext(Dispatchers.IO) { dao.getBookOnce(documentUri) }
        val fileSize = book?.fileSizeBytes ?: 0L
        val lastMod = book?.lastModifiedAt ?: 0L

        val isPdfBook = book?.archiveFormatEnum() == ArchiveFormat.PDF
        val cachedEntity = if (isPdfBook) {
            null
        } else {
            withContext(Dispatchers.IO) { dao.getBookPageIndex(documentUri) }
        }
        val cachedData = if (cachedEntity != null &&
            cachedEntity.fileSizeBytes == fileSize &&
            cachedEntity.lastModifiedAt == lastMod
        ) {
            val entries = withContext(Dispatchers.Default) { cachedEntity.toEntries() }
            if (entries.isNotEmpty()) {
                val fmt = runCatching { ArchiveFormat.valueOf(cachedEntity.format) }
                    .getOrDefault(book?.archiveFormatEnum() ?: ArchiveFormat.CBZ)
                CachedPageIndexData(fmt, entries)
            } else {
                null
            }
        } else {
            null
        }

        val session = archiveReader.openSession(
            documentUri = documentUri,
            hintFormat = book?.archiveFormatEnum(),
            fileSizeBytes = fileSize,
            lastModifiedAt = lastMod,
            cachedIndex = cachedData
        )

        if (cachedData == null) {
            if (session.detectedFormat != ArchiveFormat.PDF) {
                val encodedJson = withContext(Dispatchers.Default) {
                    BookPageIndexEntity.encodeEntriesJson(session.pageEntries)
                }
                withContext(Dispatchers.IO) {
                    dao.upsertBookPageIndex(
                        BookPageIndexEntity(
                            documentUri = documentUri,
                            fileSizeBytes = fileSize,
                            lastModifiedAt = lastMod,
                            format = session.detectedFormat.name,
                            entriesJson = encodedJson,
                            updatedAt = System.currentTimeMillis()
                        )
                    )
                }
            }
            if (book != null && (book.pageCount != session.pageCount || book.format != session.detectedFormat.name)) {
                withContext(Dispatchers.IO) {
                    dao.updateBookPageCountAndFormat(documentUri, session.pageCount, session.detectedFormat.name)
                }
            }
        } else if (book != null && book.pageCount != session.pageCount) {
            withContext(Dispatchers.IO) {
                dao.updateBookPageCountAndFormat(documentUri, session.pageCount, session.detectedFormat.name)
            }
        }

        return session
    }

    suspend fun decodePage(
        session: OpenedBookSession,
        pageIndex: Int,
        targetWidth: Int = 1440,
        targetHeight: Int = 2160,
        highRes: Boolean = false
    ): Bitmap {
        return archiveReader.decodePage(session, pageIndex, targetWidth, targetHeight, highRes)
    }

    suspend fun decodePageThumbnail(session: OpenedBookSession, pageIndex: Int): Bitmap? {
        return archiveReader.decodePageThumbnail(session, pageIndex)
    }

    fun getCachedPageBitmap(session: OpenedBookSession, pageIndex: Int): Bitmap? {
        return archiveReader.getCachedPageBitmap(
            documentUri = session.documentUri,
            fileSizeBytes = session.fileSizeBytes,
            lastModifiedAt = session.lastModifiedAt,
            pageIndex = pageIndex
        )
    }

    fun getCachedThumbnailBitmap(session: OpenedBookSession, pageIndex: Int): Bitmap? {
        return archiveReader.getCachedThumbnailBitmap(
            documentUri = session.documentUri,
            fileSizeBytes = session.fileSizeBytes,
            lastModifiedAt = session.lastModifiedAt,
            pageIndex = pageIndex
        )
    }

    suspend fun getCustomPagePanels(documentUri: String, pageIndex: Int): List<NormalizedRect>? {
        val entity = withContext(Dispatchers.IO) { dao.getCustomPagePanels(documentUri, pageIndex) } ?: return null
        val rects = entity.toNormalizedRects()
        return rects.takeIf { it.isNotEmpty() }
    }

    suspend fun saveCustomPagePanels(
        documentUri: String,
        pageIndex: Int,
        panels: List<NormalizedRect>
    ) {
        if (documentUri.isBlank()) return
        val json = CustomPagePanelsEntity.encodeCustomPanelsJson(panels)
        withContext(Dispatchers.IO) {
            dao.upsertCustomPagePanels(
                CustomPagePanelsEntity(
                    documentUri = documentUri,
                    pageIndex = pageIndex,
                    panelsJson = json,
                    updatedAt = System.currentTimeMillis()
                )
            )
        }
    }

    suspend fun clearCustomPagePanels(documentUri: String, pageIndex: Int) {
        if (documentUri.isBlank()) return
        withContext(Dispatchers.IO) {
            dao.deleteCustomPagePanels(documentUri, pageIndex)
        }
    }

    suspend fun getCustomPageBubbles(documentUri: String, pageIndex: Int): List<NormalizedRect>? {
        if (documentUri.isBlank()) return null
        return try {
            val entity = withContext(Dispatchers.IO) { dao.getCustomPageBubbles(documentUri, pageIndex) } ?: return null
            entity.toNormalizedRects()
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            android.util.Log.e("PanelFlowBookmarks", "Failed to get custom page bubbles for $documentUri at page $pageIndex", t)
            null
        }
    }

    suspend fun saveCustomPageBubbles(
        documentUri: String,
        pageIndex: Int,
        bubbles: List<NormalizedRect>
    ) {
        if (documentUri.isBlank()) return
        val json = CustomPagePanelsEntity.encodeCustomPanelsJson(bubbles)
        withContext(Dispatchers.IO) {
            dao.upsertCustomPageBubbles(
                CustomPageBubblesEntity(
                    documentUri = documentUri,
                    pageIndex = pageIndex,
                    bubblesJson = json,
                    updatedAt = System.currentTimeMillis()
                )
            )
        }
    }

    suspend fun clearCustomPageBubbles(documentUri: String, pageIndex: Int) {
        if (documentUri.isBlank()) return
        withContext(Dispatchers.IO) {
            dao.deleteCustomPageBubbles(documentUri, pageIndex)
        }
    }

    fun observeBookmarks(documentUri: String): Flow<List<PageBookmarkEntity>> =
        dao.observeBookmarksForBook(documentUri)
            .catch { t ->
                android.util.Log.e("PanelFlowBookmarks", "Error in observeBookmarks Flow for $documentUri", t)
                emit(emptyList())
            }

    suspend fun getBookmarksOnce(documentUri: String): List<PageBookmarkEntity> =
        if (documentUri.isBlank()) emptyList()
        else try {
            withContext(Dispatchers.IO) { dao.getBookmarksForBookOnce(documentUri) }
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            android.util.Log.e("PanelFlowBookmarks", "Failed to getBookmarksOnce for $documentUri", t)
            emptyList()
        }

    /**
     * Toggles a page bookmark for [documentUri] at [pageIndex].
     * Returns true if the page is now bookmarked, false if the bookmark was removed.
     */
    suspend fun togglePageBookmark(
        documentUri: String,
        pageIndex: Int,
        pageBitmap: Bitmap?
    ): Boolean {
        if (documentUri.isBlank() || pageIndex < 0) return false
        val existing = withContext(Dispatchers.IO) { dao.getBookmarkOnce(documentUri, pageIndex) }
        return if (existing != null) {
            withContext(Dispatchers.IO) {
                existing.thumbnailPath?.let { path -> runCatching { File(path).delete() } }
                dao.deleteBookmark(documentUri, pageIndex)
            }
            false
        } else {
            val savedThumb = if (pageBitmap != null && !pageBitmap.isRecycled) {
                archiveReader.saveBitmapAsBookmarkThumbnail(
                    documentUri = documentUri,
                    pageIndex = pageIndex,
                    sourceBitmap = pageBitmap
                )
            } else {
                null
            }
            withContext(Dispatchers.IO) {
                dao.upsertBookmark(
                    PageBookmarkEntity(
                        documentUri = documentUri,
                        pageIndex = pageIndex,
                        thumbnailPath = savedThumb,
                        createdAt = System.currentTimeMillis()
                    )
                )
            }
            true
        }
    }

    suspend fun ensureBookmarkThumbnails(documentUri: String) = withContext(Dispatchers.IO) {
        if (documentUri.isBlank()) return@withContext
        val bookmarks = dao.getBookmarksForBookOnce(documentUri)
        val missing = bookmarks.filter { bm ->
            bm.thumbnailPath.isNullOrBlank() || !File(bm.thumbnailPath).exists()
        }
        if (missing.isEmpty()) return@withContext
        var session: OpenedBookSession? = null
        try {
            session = openBookSession(documentUri)
            for (bookmark in missing) {
                ensureActive()
                if (bookmark.pageIndex !in 0 until session.pageCount) continue
                val bmp = archiveReader.decodePageThumbnail(session, bookmark.pageIndex) ?: continue
                val path = archiveReader.saveBitmapAsBookmarkThumbnail(
                    documentUri = documentUri,
                    pageIndex = bookmark.pageIndex,
                    sourceBitmap = bmp
                )
                if (!path.isNullOrBlank()) {
                    dao.upsertBookmark(bookmark.copy(thumbnailPath = path))
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
        } finally {
            runCatching { session?.close() }
        }
    }

    suspend fun getCachedDetectedPanels(
        documentUri: String,
        fileSizeBytes: Long,
        lastModifiedAt: Long,
        pageIndex: Int
    ): List<NormalizedRect>? {
        if (documentUri.isBlank()) return null
        val memKey = panelCacheKey(documentUri, fileSizeBytes, lastModifiedAt, pageIndex)
        detectedPanelMemoryCache.get(memKey)?.let { cached ->
            if (cached.isNotEmpty()) return cached
        }
        val entity = withContext(Dispatchers.IO) {
            dao.getDetectedPagePanels(documentUri, pageIndex)
        } ?: return null

        if (entity.fileSizeBytes != fileSizeBytes || entity.lastModifiedAt != lastModifiedAt) {
            withContext(Dispatchers.IO) { dao.deleteDetectedPagePanels(documentUri, pageIndex) }
            return null
        }

        val rects = entity.toNormalizedRects()
        if (rects.isNotEmpty()) {
            detectedPanelMemoryCache.put(memKey, rects)
            return rects
        }
        return null
    }

    suspend fun saveCachedDetectedPanels(
        documentUri: String,
        fileSizeBytes: Long,
        lastModifiedAt: Long,
        pageIndex: Int,
        panels: List<NormalizedRect>
    ) {
        if (documentUri.isBlank() || panels.isEmpty()) return
        val memKey = panelCacheKey(documentUri, fileSizeBytes, lastModifiedAt, pageIndex)
        detectedPanelMemoryCache.put(memKey, panels)
        val json = CustomPagePanelsEntity.encodeCustomPanelsJson(panels)
        withContext(Dispatchers.IO) {
            dao.upsertDetectedPagePanels(
                DetectedPagePanelsEntity(
                    documentUri = documentUri,
                    pageIndex = pageIndex,
                    fileSizeBytes = fileSizeBytes,
                    lastModifiedAt = lastModifiedAt,
                    panelsJson = json,
                    updatedAt = System.currentTimeMillis()
                )
            )
        }
    }

    suspend fun setDefaultReadingMode(mode: ReadingMode) = prefsStore.setDefaultReadingMode(mode)
    suspend fun setDefaultComicType(type: ComicType) = prefsStore.setDefaultComicType(type)
    suspend fun setShowPanelGuides(enabled: Boolean) = prefsStore.setShowPanelGuides(enabled)
    suspend fun setDimOutsidePanel(enabled: Boolean) = prefsStore.setDimOutsidePanel(enabled)
    suspend fun setAutoRotateWidePanels(enabled: Boolean) = prefsStore.setAutoRotateWidePanels(enabled)
    suspend fun setPanelSwipeAction(action: PanelSwipeAction) = prefsStore.setPanelSwipeAction(action)
    suspend fun setThemeMode(mode: AppThemeMode) {
        prefsStore.setThemeMode(mode)
        ReadingProgressWidgetUpdater.requestUpdate(appContext)
    }
    suspend fun setVolumeKeysNavigate(enabled: Boolean) = prefsStore.setVolumeKeysNavigate(enabled)
    suspend fun setDoubleTapZoomScale(scale: Float) = prefsStore.setDoubleTapZoomScale(scale)
    suspend fun setPageTurnAnimation(animation: PageTurnAnimation) = prefsStore.setPageTurnAnimation(animation)
    suspend fun setPanelTransitionAnimated(animated: Boolean) = prefsStore.setPanelTransitionAnimated(animated)
    suspend fun setEInkMode(enabled: Boolean) = prefsStore.setEInkMode(enabled)
    suspend fun setKeepScreenOn(enabled: Boolean) = prefsStore.setKeepScreenOn(enabled)
    suspend fun setLibraryViewMode(mode: LibraryViewMode) = prefsStore.setLibraryViewMode(mode)
    suspend fun setLibraryDisplayLayout(layout: LibraryDisplayLayout) = prefsStore.setLibraryDisplayLayout(layout)
    suspend fun setLibraryDefaultExpanded(expanded: Boolean) = prefsStore.setLibraryDefaultExpanded(expanded)
    suspend fun setFullPageFitMode(mode: FullPageFitMode) = prefsStore.setFullPageFitMode(mode)
    suspend fun setTwoPageLandscapeEnabled(enabled: Boolean) = prefsStore.setTwoPageLandscapeEnabled(enabled)
    suspend fun setAlwaysShowInPairs(enabled: Boolean) = prefsStore.setAlwaysShowInPairs(enabled)
    suspend fun setAutoUpdateEnabled(enabled: Boolean) = prefsStore.setAutoUpdateEnabled(enabled)
    suspend fun setAutoUpdateWifiOnly(wifiOnly: Boolean) = prefsStore.setAutoUpdateWifiOnly(wifiOnly)
    suspend fun setLastUpdateCheckAtMs(timestampMs: Long) = prefsStore.setLastUpdateCheckAtMs(timestampMs)
    suspend fun setSkippedUpdateTag(tag: String) = prefsStore.setSkippedUpdateTag(tag)
    suspend fun setAppLanguage(language: AppLanguage) = prefsStore.setAppLanguage(language)
    suspend fun setAutoTranslateEnabled(enabled: Boolean) = prefsStore.setAutoTranslateEnabled(enabled)
    suspend fun setPreferBubbleZoomGuidedMode(enabled: Boolean) = prefsStore.setPreferBubbleZoomGuidedMode(enabled)
    suspend fun setAutoPageBackgroundColor(enabled: Boolean) = prefsStore.setAutoPageBackgroundColor(enabled)
    suspend fun setAutoMarginCrop(enabled: Boolean) = prefsStore.setAutoMarginCrop(enabled)

    suspend fun moveBookToSeries(documentUri: String, targetSeriesName: String) {
        val trimmed = targetSeriesName.trim()
        if (trimmed.isEmpty()) return
        withContext(Dispatchers.IO) {
            dao.updateBookManualSeries(
                documentUri = documentUri,
                manualSeriesName = trimmed,
                seriesExcluded = false
            )
        }
    }

    suspend fun moveBooksToSeries(documentUris: List<String>, targetSeriesName: String) {
        val trimmed = targetSeriesName.trim()
        if (trimmed.isEmpty() || documentUris.isEmpty()) return
        withContext(Dispatchers.IO) {
            dao.updateBooksManualSeriesBatch(
                documentUris = documentUris,
                manualSeriesName = trimmed
            )
        }
    }

    suspend fun removeBookFromSeries(documentUri: String) {
        withContext(Dispatchers.IO) {
            dao.updateBookManualSeries(
                documentUri = documentUri,
                manualSeriesName = null,
                seriesExcluded = true
            )
        }
    }

    suspend fun removeBooksFromSeries(documentUris: List<String>) {
        if (documentUris.isEmpty()) return
        withContext(Dispatchers.IO) {
            dao.removeBooksFromSeriesBatch(documentUris)
        }
    }

    suspend fun renameSeriesBooks(documentUris: List<String>, newSeriesName: String) {
        val trimmed = newSeriesName.trim()
        if (trimmed.isEmpty() || documentUris.isEmpty()) return
        withContext(Dispatchers.IO) {
            dao.updateBooksManualSeriesBatch(
                documentUris = documentUris,
                manualSeriesName = trimmed
            )
        }
    }

    suspend fun resetAllSeriesGrouping() {
        withContext(Dispatchers.IO) {
            dao.resetAllManualSeriesOverrides()
        }
    }

    suspend fun updateBooksComicType(documentUris: List<String>, comicType: ComicType): Int {
        if (documentUris.isEmpty()) return 0
        return withContext(Dispatchers.IO) {
            updateBooksComicTypeInTransaction(
                db = database,
                documentUris = documentUris,
                comicType = comicType
            )
        }
    }

    suspend fun updateLinkedGuidesComicTypeAtomically(
        guideIds: Collection<Long>,
        comicType: ComicType
    ): Int {
        if (guideIds.isEmpty()) return 0
        return withContext(Dispatchers.IO) {
            updateLinkedGuidesComicTypeInTransaction(
                db = database,
                guideIds = guideIds,
                comicType = comicType
            )
        }
    }

    suspend fun resetReadingBooks(
        books: List<ComicBookEntity>,
        alsoResetStats: Boolean
    ) {
        if (books.isEmpty()) return
        val uris = books.map { it.documentUri }
        val now = System.currentTimeMillis()
        withContext(Dispatchers.IO) {
            dao.resetBooksProgressBatch(uris)
            for (uri in uris) {
                collectionDao.resetReadingStateForDocumentUri(uri, now)
            }
            if (alsoResetStats) {
                statsDao.deleteStatsForBooksBatch(uris)
            }
        }
        ReadingProgressWidgetUpdater.requestUpdate(appContext)
    }

    suspend fun markBooksAsRead(books: List<ComicBookEntity>) {
        if (books.isEmpty()) return
        val now = System.currentTimeMillis()
        withContext(Dispatchers.IO) {
            for (book in books) {
                val resolvedPageCount = book.pageCount.coerceAtLeast(1)
                val targetPage = if (book.pageCount > 1) book.pageCount - 1 else 1
                dao.updateReadingProgress(
                    documentUri = book.documentUri,
                    page = targetPage,
                    panelIndex = 0,
                    pageCount = resolvedPageCount,
                    lastReadAt = now
                )
                collectionDao.markFinishedForDocumentUri(
                    documentUri = book.documentUri,
                    pageCount = resolvedPageCount,
                    nowMs = now
                )
            }
        }
        ReadingProgressWidgetUpdater.requestUpdate(appContext)
    }

    suspend fun ensureCleanStatsResetOnce() {
        statsResetMutex.withLock {
            val prefs = prefsStore.preferences.first()
            if (prefs.statsResetV2Completed) return
            withContext(Dispatchers.IO) {
                statsDao.clearAllStats()
            }
            prefsStore.setStatsResetV2Completed(true)
        }
    }

    suspend fun getCountedPagesForBookOnDay(documentUri: String, dayKey: String): Set<Int> {
        if (documentUri.isBlank() || dayKey.isBlank()) return emptySet()
        return withContext(Dispatchers.IO) {
            statsDao.getCountedPagesForBookOnDay(documentUri, dayKey).toHashSet()
        }
    }

    suspend fun isBookFinishedInHistory(documentUri: String): Boolean {
        if (documentUri.isBlank()) return false
        return withContext(Dispatchers.IO) {
            statsDao.getHistoryForBook(documentUri)?.isFinished == true
        }
    }

    suspend fun resetCountedPagesForBookOnDay(documentUri: String, dayKey: String) {
        if (documentUri.isBlank() || dayKey.isBlank()) return
        withContext(Dispatchers.IO) {
            statsDao.clearCountedPagesForBookOnDay(documentUri, dayKey)
        }
    }

    suspend fun recordReadingStatsEvent(
        documentUri: String,
        fallbackTitle: String,
        totalPages: Int,
        deltaPagesRead: Int,
        deltaTimeMs: Long,
        reachedLastPage: Boolean,
        eventTimestampMs: Long = System.currentTimeMillis(),
        countedPageIndex: Int? = null
    ) {
        if (documentUri.isBlank()) return
        ensureCleanStatsResetOnce()
        withContext(Dispatchers.IO) {
            val book = dao.getBookOnce(documentUri)
            val resolvedTitle = book?.title?.takeIf { it.isNotBlank() } ?: fallbackTitle
            val resolvedSeries = book?.let { ReadingStatsCalculator.resolveSeriesName(it) }
            val resolvedTotalPages = maxOf(totalPages, book?.pageCount ?: 0)
            val dayKey = ReadingStatsCalculator.formatDayKey(eventTimestampMs)
            val yearMonth = ReadingStatsCalculator.formatYearMonth(eventTimestampMs)
            statsDao.recordReadingActivity(
                documentUri = documentUri,
                title = resolvedTitle,
                seriesName = resolvedSeries,
                totalPages = resolvedTotalPages,
                deltaPagesRead = deltaPagesRead,
                deltaTimeMs = deltaTimeMs,
                reachedLastPage = reachedLastPage,
                eventTimestampMs = eventTimestampMs,
                dayKey = dayKey,
                yearMonth = yearMonth,
                countedPageIndex = countedPageIndex
            )
        }
    }

    suspend fun clearAllReadingStats() {
        statsResetMutex.withLock {
            prefsStore.setStatsResetV2Completed(true)
            withContext(Dispatchers.IO) {
                statsDao.clearAllStats()
            }
        }
    }

    companion object {
        const val SINGLE_FILES_FOLDER_URI = "single_files"
        private const val PROGRESS_THROTTLE_MS = 150L

        private fun coverAttemptKey(uri: String, size: Long, lastMod: Long): String =
            "$uri#$size#$lastMod"

        private fun panelCacheKey(uri: String, size: Long, lastMod: Long, page: Int): String =
            "$uri#$size#$lastMod#$page"

        /**
         * Atomically updates the comicType of one or more linked reading guides,
         * all of their linked reading guide steps, and all of their linked library books
         * inside a single Room database transaction. If any write throws, Room rolls back
         * every change so no partial state is persisted.
         */
        suspend fun updateLinkedGuidesComicTypeInTransaction(
            db: AppDatabase,
            guideIds: Collection<Long>,
            comicType: ComicType,
            nowMs: Long = System.currentTimeMillis(),
            onBeforeCommit: (suspend () -> Unit)? = null
        ): Int {
            val distinctGuideIds = guideIds.distinct()
            if (distinctGuideIds.isEmpty()) return 0
            val guideIdSet = distinctGuideIds.toHashSet()
            val libraryDao = db.libraryDao()
            val collectionDao = db.collectionDao()

            return db.withTransaction {
                val stepsForGuides = distinctGuideIds.flatMap { guideId ->
                    collectionDao.getStepsForGuideOnce(guideId)
                }
                val guideStepIdSet = stepsForGuides.mapTo(HashSet()) { it.id }
                val allLinks = collectionDao.getAllComicLinksOnce()
                val linkedStepIdsFromLinks = HashSet<Long>()
                val linkedUris = LinkedHashSet<String>()

                for (step in stepsForGuides) {
                    val uri = step.linkedDocumentUri?.trim()
                    if (!uri.isNullOrEmpty()) {
                        linkedUris.add(uri)
                    }
                }
                for (link in allLinks) {
                    val matchesGuide = link.guideId != null && link.guideId in guideIdSet
                    val matchesStep = link.guideStepId != null && link.guideStepId in guideStepIdSet
                    if (matchesGuide || matchesStep) {
                        val uri = link.documentUri.trim()
                        if (uri.isNotEmpty()) {
                            linkedUris.add(uri)
                        }
                        link.guideStepId?.let { linkedStepIdsFromLinks.add(it) }
                    }
                }

                val linkedStepIds = stepsForGuides
                    .filter { step ->
                        !step.linkedDocumentUri.isNullOrBlank() || step.id in linkedStepIdsFromLinks
                    }
                    .map { it.id }

                val linkedUriList = linkedUris.toList()
                if (linkedUriList.isNotEmpty()) {
                    if (comicType == ComicType.WEBTOON) {
                        libraryDao.updateBooksComicTypeAndModeBatch(
                            documentUris = linkedUriList,
                            comicType = comicType.name,
                            readingMode = ReadingMode.VERTICAL_SCROLL.name
                        )
                    } else {
                        libraryDao.updateBooksComicTypeBatch(linkedUriList, comicType.name)
                    }
                }
                for (guideId in distinctGuideIds) {
                    collectionDao.updateGuideComicType(
                        guideId = guideId,
                        comicType = comicType.name,
                        nowMs = nowMs
                    )
                }
                if (linkedStepIds.isNotEmpty()) {
                    collectionDao.updateStepsComicTypeBatch(
                        stepIds = linkedStepIds,
                        comicType = comicType.name,
                        nowMs = nowMs
                    )
                }
                onBeforeCommit?.invoke()
                linkedUriList.size
            }
        }

        /**
         * Atomically updates the comicType of ONLY the specified selected library books
         * and any linked reading guide steps inside a single Room transaction.
         * For any reading guide touched by those books, also keeps reading_guides.comicType
         * in sync (uniform type if all linked books in that guide share one type, or null if mixed)
         * without ever modifying unselected books.
         */
        suspend fun updateBooksComicTypeInTransaction(
            db: AppDatabase,
            documentUris: Collection<String>,
            comicType: ComicType,
            nowMs: Long = System.currentTimeMillis(),
            onBeforeCommit: (suspend () -> Unit)? = null
        ): Int {
            val distinctUris = documentUris.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
            if (distinctUris.isEmpty()) return 0
            val uriSet = distinctUris.toHashSet()
            val libraryDao = db.libraryDao()
            val collectionDao = db.collectionDao()

            return db.withTransaction {
                if (comicType == ComicType.WEBTOON) {
                    libraryDao.updateBooksComicTypeAndModeBatch(
                        documentUris = distinctUris,
                        comicType = comicType.name,
                        readingMode = ReadingMode.VERTICAL_SCROLL.name
                    )
                } else {
                    libraryDao.updateBooksComicTypeBatch(distinctUris, comicType.name)
                }

                val allSteps = collectionDao.getAllGuideStepsOnce()
                val allLinks = collectionDao.getAllComicLinksOnce()
                val affectedStepIds = LinkedHashSet<Long>()
                val affectedGuideIds = LinkedHashSet<Long>()

                for (step in allSteps) {
                    val linkedUri = step.linkedDocumentUri?.trim()
                    if (linkedUri != null && linkedUri in uriSet) {
                        affectedStepIds.add(step.id)
                        affectedGuideIds.add(step.guideId)
                    }
                }
                for (link in allLinks) {
                    if (link.documentUri.trim() in uriSet) {
                        link.guideStepId?.let { affectedStepIds.add(it) }
                        link.guideId?.let { affectedGuideIds.add(it) }
                    }
                }

                if (affectedStepIds.isNotEmpty()) {
                    collectionDao.updateStepsComicTypeBatch(
                        stepIds = affectedStepIds.toList(),
                        comicType = comicType.name,
                        nowMs = nowMs
                    )
                }

                if (affectedGuideIds.isNotEmpty()) {
                    val allBooksByUri = libraryDao.getAllBooksOnce().associateBy { it.documentUri }
                    for (guideId in affectedGuideIds) {
                        val guideSteps = collectionDao.getStepsForGuideOnce(guideId)
                        val guideStepIds = guideSteps.mapTo(HashSet()) { it.id }
                        val guideLinkedUris = LinkedHashSet<String>()
                        for (s in guideSteps) {
                            s.linkedDocumentUri?.trim()?.takeIf { it.isNotEmpty() }?.let { guideLinkedUris.add(it) }
                        }
                        for (link in allLinks) {
                            if (link.guideId == guideId || (link.guideStepId != null && link.guideStepId in guideStepIds)) {
                                link.documentUri.trim().takeIf { it.isNotEmpty() }?.let { guideLinkedUris.add(it) }
                            }
                        }
                        val guideTypes = guideLinkedUris
                            .mapNotNull { allBooksByUri[it]?.comicTypeEnum() }
                            .toSet()
                        val resolvedGuideType = if (guideTypes.size == 1) guideTypes.first().name else null
                        collectionDao.updateGuideComicType(
                            guideId = guideId,
                            comicType = resolvedGuideType,
                            nowMs = nowMs
                        )
                    }
                }

                onBeforeCommit?.invoke()
                distinctUris.size
            }
        }
    }
}
