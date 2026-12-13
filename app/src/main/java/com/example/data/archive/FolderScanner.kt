package com.example.data.archive

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import androidx.documentfile.provider.DocumentFile
import com.example.model.ArchiveFormat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

data class DiscoveredComicFile(
    val documentUri: String,
    val fileName: String,
    val title: String,
    val format: ArchiveFormat,
    val fileSizeBytes: Long,
    val lastModifiedAt: Long
)

data class FolderScanResult(
    val folderDisplayName: String,
    val files: List<DiscoveredComicFile>
)

class FolderScanner(private val context: Context) {

    suspend fun scanTreeFolder(
        treeUri: Uri,
        onProgress: ((discoveredCount: Int) -> Unit)? = null
    ): FolderScanResult {
        val (displayName, rawDiscovered) = withContext(Dispatchers.IO) {
            val rootDocId = DocumentsContract.getTreeDocumentId(treeUri)
            val resolvedName = queryFolderDisplayName(treeUri, rootDocId)
                ?: treeUri.lastPathSegment?.substringAfterLast(':')?.substringAfterLast('/')
                ?: "Linked Folder"

            val discovered = Collections.synchronizedList(mutableListOf<DiscoveredComicFile>())
            val visited = ConcurrentHashMap.newKeySet<String>()
            val seenDocUris = ConcurrentHashMap.newKeySet<String>()
            val scanSemaphore = Semaphore(SCAN_CONCURRENCY)
            val discoveredCounter = AtomicInteger(0)
            var usedFastQuery = false

            val projection = arrayOf(
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                DocumentsContract.Document.COLUMN_MIME_TYPE,
                DocumentsContract.Document.COLUMN_SIZE,
                DocumentsContract.Document.COLUMN_LAST_MODIFIED
            )

            suspend fun scanDirectoryLevel(dirIds: List<String>) {
                var currentLevel = dirIds.filter { visited.add(it) }
                while (currentLevel.isNotEmpty()) {
                    coroutineContext.ensureActive()
                    val nextLevel = Collections.synchronizedList(mutableListOf<String>())
                    coroutineScope {
                        currentLevel.map { dirId ->
                            async(Dispatchers.IO) {
                                scanSemaphore.withPermit {
                                    ensureActive()
                                    val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, dirId)
                                    try {
                                        context.contentResolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
                                            usedFastQuery = true
                                            val idCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                                            val nameCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                                            val mimeCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
                                            val sizeCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE)
                                            val modCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_LAST_MODIFIED)

                                            while (cursor.moveToNext()) {
                                                ensureActive()
                                                val docId = if (idCol >= 0) cursor.getString(idCol) else continue
                                                val name = if (nameCol >= 0) cursor.getString(nameCol) ?: "" else ""
                                                val mime = if (mimeCol >= 0) cursor.getString(mimeCol) ?: "" else ""
                                                val size = if (sizeCol >= 0 && !cursor.isNull(sizeCol)) cursor.getLong(sizeCol) else 0L
                                                val lastModified = if (modCol >= 0 && !cursor.isNull(modCol)) cursor.getLong(modCol) else 0L

                                                if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                                                    if (!name.startsWith(".")) {
                                                        nextLevel.add(docId)
                                                    }
                                                } else {
                                                    val format = detectComicFormat(name, mime)
                                                    if (format != null) {
                                                        val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId).toString()
                                                        if (seenDocUris.add(docUri)) {
                                                            discovered.add(
                                                                DiscoveredComicFile(
                                                                    documentUri = docUri,
                                                                    fileName = name,
                                                                    title = cleanTitle(name),
                                                                    format = format,
                                                                    fileSizeBytes = size,
                                                                    lastModifiedAt = lastModified
                                                                )
                                                            )
                                                            onProgress?.invoke(discoveredCounter.incrementAndGet())
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    } catch (e: CancellationException) {
                                        throw e
                                    } catch (e: SecurityException) {
                                        throw e
                                    } catch (_: Exception) {
                                        // Ignore single unreadable subfolder; keep scanning sibling folders
                                    }
                                }
                            }
                        }.awaitAll()
                    }
                    currentLevel = nextLevel.filter { visited.add(it) }
                }
            }

            scanDirectoryLevel(listOf(rootDocId))

            if (!usedFastQuery) {
                val rootDoc = DocumentFile.fromTreeUri(context, treeUri)
                if (rootDoc != null) {
                    scanWithDocumentFile(rootDoc, discovered, seenDocUris, onProgress, discoveredCounter)
                }
            }

            resolvedName to discovered.toList()
        }

        val sorted = withContext(Dispatchers.Default) {
            rawDiscovered.sortedWith(compareBy(NaturalOrderComparator) { it.title })
        }

        return FolderScanResult(
            folderDisplayName = displayName,
            files = sorted
        )
    }

    private fun queryFolderDisplayName(treeUri: Uri, rootDocId: String): String? {
        return try {
            val rootUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, rootDocId)
            val projection = arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
            context.contentResolver.query(rootUri, projection, null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val col = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                    if (col >= 0) cursor.getString(col)?.takeIf { it.isNotBlank() } else null
                } else {
                    null
                }
            }
        } catch (_: Throwable) {
            null
        }
    }

    fun inspectSingleFile(uri: Uri): DiscoveredComicFile? {
        if (uri.scheme == "file") {
            val file = uri.path?.let { File(it) } ?: return null
            val name = file.name
            val format = detectComicFormat(name, "") ?: ArchiveFormat.CBZ
            return DiscoveredComicFile(
                documentUri = uri.toString(),
                fileName = name,
                title = cleanTitle(name),
                format = format,
                fileSizeBytes = file.length(),
                lastModifiedAt = file.lastModified()
            )
        }

        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_SIZE,
            DocumentsContract.Document.COLUMN_LAST_MODIFIED
        )
        try {
            context.contentResolver.query(uri, projection, null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                    val mimeCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
                    val sizeCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE)
                    val modCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_LAST_MODIFIED)

                    val name = (if (nameCol >= 0) cursor.getString(nameCol) else null)
                        ?: uri.lastPathSegment?.substringAfterLast('/')
                        ?: "comic.cbz"
                    val mime = (if (mimeCol >= 0) cursor.getString(mimeCol) else null)
                        ?: context.contentResolver.getType(uri)
                        ?: ""
                    val size = if (sizeCol >= 0 && !cursor.isNull(sizeCol)) cursor.getLong(sizeCol) else 0L
                    val lastMod = if (modCol >= 0 && !cursor.isNull(modCol)) cursor.getLong(modCol) else 0L
                    val format = detectComicFormat(name, mime) ?: ArchiveFormat.CBZ
                    return DiscoveredComicFile(
                        documentUri = uri.toString(),
                        fileName = name,
                        title = cleanTitle(name),
                        format = format,
                        fileSizeBytes = size,
                        lastModifiedAt = lastMod
                    )
                }
            }
        } catch (_: Throwable) {
        }

        val doc = DocumentFile.fromSingleUri(context, uri)
        val name = doc?.name ?: uri.lastPathSegment?.substringAfterLast('/') ?: "comic.cbz"
        val mime = doc?.type ?: context.contentResolver.getType(uri) ?: ""
        val format = detectComicFormat(name, mime) ?: ArchiveFormat.CBZ
        return DiscoveredComicFile(
            documentUri = uri.toString(),
            fileName = name,
            title = cleanTitle(name),
            format = format,
            fileSizeBytes = doc?.length() ?: 0L,
            lastModifiedAt = doc?.lastModified() ?: 0L
        )
    }

    private fun scanWithDocumentFile(
        dir: DocumentFile,
        out: MutableList<DiscoveredComicFile>,
        seenDocUris: MutableSet<String>,
        onProgress: ((Int) -> Unit)?,
        counter: AtomicInteger
    ) {
        for (child in dir.listFiles()) {
            val name = child.name ?: continue
            if (name.startsWith(".")) continue
            if (child.isDirectory) {
                scanWithDocumentFile(child, out, seenDocUris, onProgress, counter)
            } else if (child.isFile) {
                val format = detectComicFormat(name, child.type ?: "")
                if (format != null) {
                    val uriStr = child.uri.toString()
                    if (seenDocUris.add(uriStr)) {
                        out.add(
                            DiscoveredComicFile(
                                documentUri = uriStr,
                                fileName = name,
                                title = cleanTitle(name),
                                format = format,
                                fileSizeBytes = child.length(),
                                lastModifiedAt = child.lastModified()
                            )
                        )
                        onProgress?.invoke(counter.incrementAndGet())
                    }
                }
            }
        }
    }

    private fun detectComicFormat(fileName: String, mimeType: String): ArchiveFormat? {
        val lower = fileName.lowercase()
        return when {
            lower.endsWith(".cbz") -> ArchiveFormat.CBZ
            lower.endsWith(".cbr") -> ArchiveFormat.CBR
            lower.endsWith(".pdf") -> ArchiveFormat.PDF
            mimeType.equals("application/vnd.comicbook+zip", ignoreCase = true) ||
                mimeType.equals("application/x-cbz", ignoreCase = true) -> ArchiveFormat.CBZ
            mimeType.equals("application/vnd.comicbook-rar", ignoreCase = true) ||
                mimeType.equals("application/x-cbr", ignoreCase = true) -> ArchiveFormat.CBR
            mimeType.equals("application/pdf", ignoreCase = true) -> ArchiveFormat.PDF
            else -> null
        }
    }

    private fun cleanTitle(fileName: String): String {
        return fileName
            .substringBeforeLast('.', fileName)
            .replace('_', ' ')
            .trim()
            .ifEmpty { fileName }
    }

    companion object {
        private const val SCAN_CONCURRENCY = 3
    }
}
