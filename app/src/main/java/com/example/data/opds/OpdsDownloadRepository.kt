package com.example.data.opds

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import com.example.data.local.AppDatabase
import com.example.data.local.ComicBookEntity
import com.example.data.local.LinkedFolderEntity
import com.example.data.local.ReaderPreferencesStore
import com.example.data.sync.SyncBackupSchema
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.util.UUID

sealed interface OpdsDownloadOutcome {
    data class ReadyToOpen(
        val documentUri: String,
        val fileName: String,
        val alreadyExistedLocally: Boolean
    ) : OpdsDownloadOutcome
}

class OpdsDownloadRepository(
    context: Context,
    private val database: AppDatabase = AppDatabase.getInstance(context),
    private val prefsStore: ReaderPreferencesStore = ReaderPreferencesStore(context),
    private val opdsClient: OpdsClient = OpdsClient()
) {
    private val appContext = context.applicationContext
    private val libraryDao = database.libraryDao()

    private val tempDownloadsDir: File
        get() = File(appContext.cacheDir, "opds_downloads").apply { mkdirs() }

    /**
     * Checks whether an OPDS entry already exists locally in the user's library (by exact fileName + fileSizeBytes)
     * or inside the chosen SAF destination folder so we skip downloading and open it directly.
     */
    suspend fun findExistingLocalBookUri(
        entry: OpdsEntry,
        destinationFolderTreeUri: Uri?
    ): String? = withContext(Dispatchers.IO) {
        val expectedSize = entry.fileSizeBytes ?: return@withContext null
        if (expectedSize <= 0L) return@withContext null

        val candidateNames = buildCandidateFileNames(entry)
        if (candidateNames.isEmpty()) return@withContext null

        val localBooks = libraryDao.getAllBooksOnce()
        for (candidateName in candidateNames) {
            val targetKey = SyncBackupSchema.bookMatchKey(candidateName, expectedSize)
            val matched = localBooks.firstOrNull {
                SyncBackupSchema.bookMatchKey(it.fileName, it.fileSizeBytes) == targetKey
            }
            if (matched != null) {
                return@withContext matched.documentUri
            }
        }

        if (destinationFolderTreeUri != null) {
            val treeDir = runCatching { DocumentFile.fromTreeUri(appContext, destinationFolderTreeUri) }.getOrNull()
            if (treeDir != null && treeDir.canRead()) {
                for (candidateName in candidateNames) {
                    val existingDoc = treeDir.findFile(candidateName)
                    if (existingDoc != null && existingDoc.isFile && existingDoc.length() == expectedSize) {
                        val format = OpdsClient.resolveComicFormat(candidateName, entry.acquisitionMimeType)
                        return@withContext registerLocalComicInLibrary(
                            docUri = existingDoc.uri,
                            folderTreeUri = destinationFolderTreeUri,
                            fileName = candidateName,
                            fileSizeBytes = expectedSize,
                            format = format,
                            fallbackTitle = entry.title
                        )
                    }
                }
            }
        }
        null
    }

    suspend fun downloadOrOpenEntry(
        entry: OpdsEntry,
        username: String,
        password: String,
        destinationFolderTreeUri: Uri,
        onProgress: (downloadedBytes: Long, totalBytes: Long) -> Unit
    ): OpdsDownloadOutcome = withContext(Dispatchers.IO) {
        // 1. Pre-download dedup by fileName + fileSizeBytes
        val existingBeforeDownload = findExistingLocalBookUri(entry, destinationFolderTreeUri)
        if (existingBeforeDownload != null) {
            return@withContext OpdsDownloadOutcome.ReadyToOpen(
                documentUri = existingBeforeDownload,
                fileName = entry.fileNameHint ?: entry.title,
                alreadyExistedLocally = true
            )
        }

        // 2. Download to cache temp file with live progress & cancellation
        val tempFile = File(tempDownloadsDir, "opds_${UUID.randomUUID()}.tmp")
        try {
            val downloaded = opdsClient.downloadToTempFile(
                entry = entry,
                username = username,
                password = password,
                destTempFile = tempFile,
                onProgress = onProgress
            )

            // 3. Post-download dedup once exact Content-Disposition filename & byte size are known
            val exactKey = SyncBackupSchema.bookMatchKey(downloaded.fileName, downloaded.fileSizeBytes)
            val existingMatch = libraryDao.getAllBooksOnce().firstOrNull {
                SyncBackupSchema.bookMatchKey(it.fileName, it.fileSizeBytes) == exactKey
            }
            if (existingMatch != null) {
                return@withContext OpdsDownloadOutcome.ReadyToOpen(
                    documentUri = existingMatch.documentUri,
                    fileName = existingMatch.fileName,
                    alreadyExistedLocally = true
                )
            }

            // 4. Copy into user-selected SAF folder preserving original filename
            val savedDocUri = copyTempFileIntoSafFolder(
                tempFile = downloaded.tempFile,
                folderTreeUri = destinationFolderTreeUri,
                fileName = downloaded.fileName,
                format = downloaded.format
            )

            // 5. Register in Room library so it opens & tracks identically to local comics
            val registeredUri = registerLocalComicInLibrary(
                docUri = savedDocUri,
                folderTreeUri = destinationFolderTreeUri,
                fileName = downloaded.fileName,
                fileSizeBytes = downloaded.fileSizeBytes,
                format = downloaded.format,
                fallbackTitle = entry.title
            )

            OpdsDownloadOutcome.ReadyToOpen(
                documentUri = registeredUri,
                fileName = downloaded.fileName,
                alreadyExistedLocally = false
            )
        } finally {
            runCatching { tempFile.delete() }
        }
    }

    private suspend fun registerLocalComicInLibrary(
        docUri: Uri,
        folderTreeUri: Uri,
        fileName: String,
        fileSizeBytes: Long,
        format: String,
        fallbackTitle: String
    ): String {
        val docUriStr = docUri.toString()
        val existingBook = libraryDao.getBookOnce(docUriStr)
        if (existingBook != null) {
            return existingBook.documentUri
        }

        val now = System.currentTimeMillis()
        val folderUriStr = folderTreeUri.toString()
        val existingFolder = libraryDao.getAllFoldersOnce().firstOrNull { it.treeUri == folderUriStr }
        val folderName = runCatching { DocumentFile.fromTreeUri(appContext, folderTreeUri)?.name }.getOrNull()
            ?: existingFolder?.displayName
            ?: "OPDS"
        val folderBooksCount = libraryDao.getBooksForFolderOnce(folderUriStr).size + 1

        libraryDao.upsertFolder(
            LinkedFolderEntity(
                treeUri = folderUriStr,
                displayName = existingFolder?.displayName ?: folderName,
                addedAt = existingFolder?.addedAt ?: now,
                lastScannedAt = now,
                fileCount = folderBooksCount
            )
        )

        val prefs = prefsStore.preferences.first()
        val cleanTitle = fileName.substringBeforeLast('.').ifBlank { fallbackTitle.ifBlank { fileName } }
        libraryDao.upsertBook(
            ComicBookEntity(
                documentUri = docUriStr,
                folderUri = folderUriStr,
                title = cleanTitle,
                fileName = fileName,
                format = format,
                fileSizeBytes = fileSizeBytes,
                lastModifiedAt = now,
                pageCount = 0,
                currentPage = 0,
                currentPanelIndex = 0,
                readingMode = prefs.defaultReadingMode.name,
                comicType = prefs.defaultComicType.name,
                coverPath = null,
                hasCustomCover = false,
                lastReadAt = 0L,
                addedAt = now
            )
        )
        return docUriStr
    }

    private fun copyTempFileIntoSafFolder(
        tempFile: File,
        folderTreeUri: Uri,
        fileName: String,
        format: String
    ): Uri {
        runCatching {
            appContext.contentResolver.takePersistableUriPermission(
                folderTreeUri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            )
        }
        val treeDir = DocumentFile.fromTreeUri(appContext, folderTreeUri)
            ?: throw IOException("Cannot access selected download folder")

        val existing = treeDir.findFile(fileName)
        if (existing != null && existing.isFile && existing.length() == tempFile.length()) {
            return existing.uri
        }

        val mimeType = when (format.uppercase()) {
            "PDF" -> "application/pdf"
            "CBR" -> "application/vnd.comicbook-rar"
            "EPUB" -> "application/epub+zip"
            else -> "application/vnd.comicbook+zip"
        }
        val created = treeDir.createFile(mimeType, fileName)
            ?: throw IOException("Could not create \"$fileName\" in the selected folder")

        try {
            appContext.contentResolver.openOutputStream(created.uri)?.use { out ->
                tempFile.inputStream().buffered(65_536).use { input ->
                    input.copyTo(out, 65_536)
                }
                out.flush()
            } ?: throw IOException("Could not write file to selected folder")
        } catch (t: Throwable) {
            runCatching { created.delete() }
            throw t
        }

        return created.uri
    }

    internal fun buildCandidateFileNames(entry: OpdsEntry): List<String> {
        val candidates = LinkedHashSet<String>()
        entry.fileNameHint?.trim()?.takeIf { it.isNotEmpty() }?.let { candidates.add(it) }
        val ext = OpdsClient.inferSupportedExtension(entry.acquisitionMimeType, entry.acquisitionUrl, entry.fileNameHint)
        val fromTitle = OpdsClient.sanitizeSupportedFileName(entry.title, ext)
        if (fromTitle.isNotBlank()) candidates.add(fromTitle)
        return candidates.toList()
    }
}
