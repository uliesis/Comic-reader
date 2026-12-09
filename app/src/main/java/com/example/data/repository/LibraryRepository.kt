package com.example.data.repository

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import com.example.data.archive.ComicArchiveReader
import com.example.data.archive.FolderScanner
import com.example.data.archive.OpenedBookSession
import com.example.data.local.AppDatabase
import com.example.data.local.ComicBookEntity
import com.example.data.local.LinkedFolderEntity
import com.example.data.local.ReaderPreferences
import com.example.data.local.ReaderPreferencesStore
import com.example.model.ComicType
import com.example.model.ReadingMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.io.File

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
        try {
            appContext.contentResolver.takePersistableUriPermission(
                treeUri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
        } catch (_: SecurityException) {
            // Some document providers may not support persistable grants; continue scanning
        }
        scanFolder(treeUri)
    }

    suspend fun rescanAllFolders(): Int = withContext(Dispatchers.IO) {
        val currentFolders = dao.getAllFoldersOnce()
        var totalFound = 0
        for (folder in currentFolders) {
            totalFound += scanFolder(Uri.parse(folder.treeUri))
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
        try {
            appContext.contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
        } catch (_: SecurityException) {
        }
        val docUriString = uri.toString()
        val existing = dao.getBookOnce(docUriString)
        if (existing != null) return@withContext existing

        val inspected = scanner.inspectSingleFile(uri) ?: return@withContext null
        val metadata = archiveReader.extractScanMetadata(docUriString, inspected.format)
        val prefs = prefsStore.preferences.first()

        val entity = ComicBookEntity(
            documentUri = docUriString,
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

    suspend fun removeBook(documentUri: String) {
        dao.deleteBook(documentUri)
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

    fun getCachedPageBitmap(documentUri: String, pageIndex: Int): Bitmap? {
        return archiveReader.getCachedPageBitmap(documentUri, pageIndex)
    }

    suspend fun setDefaultReadingMode(mode: ReadingMode) = prefsStore.setDefaultReadingMode(mode)
    suspend fun setDefaultComicType(type: ComicType) = prefsStore.setDefaultComicType(type)
    suspend fun setShowPanelGuides(enabled: Boolean) = prefsStore.setShowPanelGuides(enabled)
    suspend fun setDimOutsidePanel(enabled: Boolean) = prefsStore.setDimOutsidePanel(enabled)
    suspend fun setUseDarkTheme(enabled: Boolean) = prefsStore.setUseDarkTheme(enabled)

    companion object {
        const val SINGLE_FILES_FOLDER_URI = "single_files"
    }
}
