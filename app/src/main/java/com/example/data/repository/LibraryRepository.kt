package com.example.data.repository

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.provider.DocumentsContract
import androidx.documentfile.provider.DocumentFile
import com.example.data.archive.ComicArchiveReader
import com.example.data.archive.FolderScanner
import com.example.data.archive.OpenedBookSession
import com.example.data.local.AppDatabase
import com.example.data.local.ComicBookEntity
import com.example.data.local.CustomPagePanelsEntity
import com.example.data.local.DetectedPageBubblesEntity
import com.example.data.local.LinkedFolderEntity
import com.example.data.local.ReaderPreferences
import com.example.data.local.ReaderPreferencesStore
import com.example.model.AppThemeMode
import com.example.model.ComicType
import com.example.model.NormalizedRect
import com.example.model.ReadingMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest

class LibraryRepository(context: Context) {

    private val appContext = context.applicationContext
    private val dao = AppDatabase.getInstance(appContext).libraryDao()
    private val prefsStore = ReaderPreferencesStore(appContext)
    private val scanner = FolderScanner(appContext)
    private val archiveReader = ComicArchiveReader(appContext)

    val folders: Flow<List<LinkedFolderEntity>> = dao.observeFolders()
    val books: Flow<List<ComicBookEntity>> = dao.observeAllBooks()
    val preferences: Flow<ReaderPreferences> = prefsStore.preferences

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
                    dao.deleteBook(book.documentUri)
                    removed++
                }
            } else if (book.documentUri !in persistedReadUris) {
                dao.deleteBook(book.documentUri)
                removed++
            }
        }
        removed
    }

    suspend fun rescanAllFolders(): Int = withContext(Dispatchers.IO) {
        pruneUnpermittedEntries()
        val currentFolders = dao.getAllFoldersOnce()
        var totalFound = 0
        for (folder in currentFolders) {
            try {
                totalFound += scanFolder(Uri.parse(folder.treeUri))
            } catch (_: SecurityException) {
                dao.deleteBooksForFolder(folder.treeUri)
                dao.deleteFolder(folder.treeUri)
            }
        }
        totalFound
    }

    suspend fun scanFolder(treeUri: Uri): Int = withContext(Dispatchers.IO) {
        val treeUriString = treeUri.toString()
        val now = System.currentTimeMillis()
        val scanResult = scanner.scanTreeFolder(treeUri)
        val existingBooks = dao.getBooksForFolderOnce(treeUriString).associateBy { it.documentUri }
        val prefs = prefsStore.preferences.first()

        val updatedBooks = scanResult.files.map { file ->
            val prev = existingBooks[file.documentUri]
            val needsCoverOrCount = prev == null ||
                prev.pageCount <= 0 ||
                prev.coverPath == null ||
                !File(prev.coverPath).exists()

            val metadata = if (needsCoverOrCount) {
                archiveReader.extractScanMetadata(file.documentUri, file.format)
            } else {
                null
            }

            ComicBookEntity(
                documentUri = file.documentUri,
                folderUri = treeUriString,
                title = prev?.title ?: file.title,
                fileName = file.fileName,
                format = (metadata?.format ?: file.format).name,
                fileSizeBytes = file.fileSizeBytes,
                pageCount = metadata?.pageCount ?: prev?.pageCount ?: 0,
                currentPage = prev?.currentPage ?: 0,
                currentPanelIndex = prev?.currentPanelIndex ?: 0,
                readingMode = prev?.readingMode ?: prefs.defaultReadingMode.name,
                comicType = prev?.comicType ?: prefs.defaultComicType.name,
                coverPath = metadata?.coverPath ?: prev?.coverPath,
                lastReadAt = prev?.lastReadAt ?: 0L,
                addedAt = prev?.addedAt ?: now
            )
        }

        val existingFolder = dao.getAllFoldersOnce().firstOrNull { it.treeUri == treeUriString }
        dao.upsertFolder(
            LinkedFolderEntity(
                treeUri = treeUriString,
                displayName = scanResult.folderDisplayName,
                addedAt = existingFolder?.addedAt ?: now,
                lastScannedAt = now,
                fileCount = updatedBooks.size
            )
        )

        if (updatedBooks.isEmpty()) {
            dao.deleteBooksForFolder(treeUriString)
        } else {
            dao.upsertBooks(updatedBooks)
            dao.deleteMissingBooksInFolder(treeUriString, updatedBooks.map { it.documentUri })
        }

        updatedBooks.size
    }

    suspend fun importSingleFile(uri: Uri): ComicBookEntity? = withContext(Dispatchers.IO) {
        takePersistablePermissionSafe(uri)
        val inspected = scanner.inspectSingleFile(uri) ?: return@withContext null

        val isPersisted = appContext.contentResolver.persistedUriPermissions
            .any { it.isReadPermission && it.uri == uri }

        val finalUriString = if (isPersisted) {
            uri.toString()
        } else {
            // Provider gave a temporary grant; copy into app storage so it never expires
            val importedDir = File(appContext.filesDir, "imported_books").apply { mkdirs() }
            val ext = inspected.format.extension.lowercase()
            val hash = sha256(uri.toString())
            val destFile = File(importedDir, "$hash.$ext")
            appContext.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(destFile).use { output ->
                    input.copyTo(output, bufferSize = 32 * 1024)
                }
            } ?: return@withContext null
            Uri.fromFile(destFile).toString()
        }

        val existing = dao.getBookOnce(finalUriString)
        if (existing != null) return@withContext existing

        val metadata = archiveReader.extractScanMetadata(finalUriString, inspected.format)
        val prefs = prefsStore.preferences.first()

        val entity = ComicBookEntity(
            documentUri = finalUriString,
            folderUri = SINGLE_FILES_FOLDER_URI,
            title = inspected.title,
            fileName = inspected.fileName,
            format = metadata.format.name,
            fileSizeBytes = inspected.fileSizeBytes,
            pageCount = metadata.pageCount,
            currentPage = 0,
            currentPanelIndex = 0,
            readingMode = prefs.defaultReadingMode.name,
            comicType = prefs.defaultComicType.name,
            coverPath = metadata.coverPath,
            lastReadAt = 0L,
            addedAt = System.currentTimeMillis()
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
        dao.deleteBooksForFolder(treeUri)
        dao.deleteFolder(treeUri)
    }

    suspend fun deleteBook(
        book: ComicBookEntity,
        deleteFromDevice: Boolean
    ): Boolean = withContext(Dispatchers.IO) {
        var deletedPhysical = true
        if (deleteFromDevice) {
            deletedPhysical = deletePhysicalFile(book.documentUri)
        }
        if (!deleteFromDevice || deletedPhysical) {
            book.coverPath?.let { path ->
                runCatching { File(path).delete() }
            }
            dao.deleteBook(book.documentUri)
            dao.deleteAllCustomPanelsForBook(book.documentUri)
            dao.deleteAllDetectedBubblesForBook(book.documentUri)
        }
        deletedPhysical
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
                DocumentFile.fromSingleUri(appContext, uri)?.delete() == true
            }
        } catch (_: Exception) {
            try {
                DocumentFile.fromSingleUri(appContext, uri)?.delete() == true
            } catch (_: Exception) {
                false
            }
        }
    }

    private fun sha256(value: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(value.toByteArray())
        return digest.joinToString("") { "%02x".format(it) }.take(24)
    }

    suspend fun removeBook(documentUri: String) {
        dao.deleteBook(documentUri)
        dao.deleteAllCustomPanelsForBook(documentUri)
        dao.deleteAllDetectedBubblesForBook(documentUri)
    }

    suspend fun updateBookReadingSettings(
        documentUri: String,
        readingMode: ReadingMode,
        comicType: ComicType
    ) {
        dao.updateBookSettings(
            documentUri = documentUri,
            readingMode = readingMode.name,
            comicType = comicType.name
        )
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
    }

    suspend fun openBookSession(documentUri: String): OpenedBookSession {
        val book = dao.getBookOnce(documentUri)
        return archiveReader.openSession(documentUri, book?.archiveFormatEnum())
    }

    suspend fun decodePage(session: OpenedBookSession, pageIndex: Int): Bitmap {
        return archiveReader.decodePage(session, pageIndex)
    }

    suspend fun decodePageThumbnail(session: OpenedBookSession, pageIndex: Int): Bitmap? {
        return archiveReader.decodePageThumbnail(session, pageIndex)
    }

    fun getCachedPageBitmap(documentUri: String, pageIndex: Int): Bitmap? {
        return archiveReader.getCachedPageBitmap(documentUri, pageIndex)
    }

    fun getCachedThumbnailBitmap(documentUri: String, pageIndex: Int): Bitmap? {
        return archiveReader.getCachedThumbnailBitmap(documentUri, pageIndex)
    }

    suspend fun getCustomPagePanels(documentUri: String, pageIndex: Int): List<NormalizedRect>? {
        val entity = dao.getCustomPagePanels(documentUri, pageIndex) ?: return null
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
        dao.upsertCustomPagePanels(
            CustomPagePanelsEntity(
                documentUri = documentUri,
                pageIndex = pageIndex,
                panelsJson = json,
                updatedAt = System.currentTimeMillis()
            )
        )
    }

    suspend fun clearCustomPagePanels(documentUri: String, pageIndex: Int) {
        if (documentUri.isBlank()) return
        dao.deleteCustomPagePanels(documentUri, pageIndex)
    }

    suspend fun getDetectedPageBubbles(documentUri: String, pageIndex: Int): List<NormalizedRect>? {
        if (documentUri.isBlank()) return null
        val entity = dao.getDetectedPageBubbles(documentUri, pageIndex) ?: return null
        return entity.toNormalizedRects()
    }

    suspend fun saveDetectedPageBubbles(
        documentUri: String,
        pageIndex: Int,
        boxes: List<NormalizedRect>,
        resolutionUsed: Int
    ) {
        if (documentUri.isBlank()) return
        val json = DetectedPageBubblesEntity.encodeBoxesJson(boxes)
        dao.upsertDetectedPageBubbles(
            DetectedPageBubblesEntity(
                documentUri = documentUri,
                pageIndex = pageIndex,
                boxesJson = json,
                resolutionUsed = resolutionUsed,
                updatedAt = System.currentTimeMillis()
            )
        )
    }

    suspend fun setDefaultReadingMode(mode: ReadingMode) = prefsStore.setDefaultReadingMode(mode)
    suspend fun setDefaultComicType(type: ComicType) = prefsStore.setDefaultComicType(type)
    suspend fun setShowPanelGuides(enabled: Boolean) = prefsStore.setShowPanelGuides(enabled)
    suspend fun setDimOutsidePanel(enabled: Boolean) = prefsStore.setDimOutsidePanel(enabled)
    suspend fun setAutoRotateWidePanels(enabled: Boolean) = prefsStore.setAutoRotateWidePanels(enabled)
    suspend fun setPanelDragToPan(enabled: Boolean) = prefsStore.setPanelDragToPan(enabled)
    suspend fun setThemeMode(mode: AppThemeMode) = prefsStore.setThemeMode(mode)
    suspend fun setVolumeKeysNavigate(enabled: Boolean) = prefsStore.setVolumeKeysNavigate(enabled)
    suspend fun setDoubleTapZoomScale(scale: Float) = prefsStore.setDoubleTapZoomScale(scale)
    suspend fun setPageTurnAnimation(animation: com.example.model.PageTurnAnimation) = prefsStore.setPageTurnAnimation(animation)
    suspend fun setPanelTransitionAnimated(animated: Boolean) = prefsStore.setPanelTransitionAnimated(animated)
    suspend fun setEInkMode(enabled: Boolean) = prefsStore.setEInkMode(enabled)
    suspend fun setKeepScreenOn(enabled: Boolean) = prefsStore.setKeepScreenOn(enabled)
    suspend fun setLightweightBubbleMode(enabled: Boolean) = prefsStore.setLightweightBubbleMode(enabled)

    companion object {
        const val SINGLE_FILES_FOLDER_URI = "single_files"
    }
}
