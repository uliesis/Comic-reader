package com.example.data.archive

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import androidx.documentfile.provider.DocumentFile
import com.example.model.ArchiveFormat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class DiscoveredComicFile(
    val documentUri: String,
    val fileName: String,
    val title: String,
    val format: ArchiveFormat,
    val fileSizeBytes: Long
)

data class FolderScanResult(
    val folderDisplayName: String,
    val files: List<DiscoveredComicFile>
)

class FolderScanner(private val context: Context) {

    suspend fun scanTreeFolder(treeUri: Uri): FolderScanResult = withContext(Dispatchers.IO) {
        val rootDoc = DocumentFile.fromTreeUri(context, treeUri)
        val displayName = rootDoc?.name?.takeIf { it.isNotBlank() }
            ?: treeUri.lastPathSegment?.substringAfterLast(':')?.substringAfterLast('/')
            ?: "Linked Folder"

        val discovered = mutableListOf<DiscoveredComicFile>()
        val rootDocId = DocumentsContract.getTreeDocumentId(treeUri)

        // Fast recursive query using DocumentsContract
        val visited = HashSet<String>()
        val queue = ArrayDeque<String>()
        queue.add(rootDocId)

        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_SIZE
        )

        var usedFastQuery = false
        while (queue.isNotEmpty()) {
            val currentDocId = queue.removeFirst()
            if (!visited.add(currentDocId)) continue
            val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, currentDocId)
            try {
                context.contentResolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
                    usedFastQuery = true
                    val idCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                    val nameCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                    val mimeCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
                    val sizeCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE)

                    while (cursor.moveToNext()) {
                        val docId = if (idCol >= 0) cursor.getString(idCol) else continue
                        val name = if (nameCol >= 0) cursor.getString(nameCol) ?: "" else ""
                        val mime = if (mimeCol >= 0) cursor.getString(mimeCol) ?: "" else ""
                        val size = if (sizeCol >= 0 && !cursor.isNull(sizeCol)) cursor.getLong(sizeCol) else 0L

                        if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                            if (!name.startsWith(".")) {
                                queue.addLast(docId)
                            }
                        } else {
                            val format = detectComicFormat(name, mime)
                            if (format != null) {
                                val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
                                discovered.add(
                                    DiscoveredComicFile(
                                        documentUri = docUri.toString(),
                                        fileName = name,
                                        title = cleanTitle(name),
                                        format = format,
                                        fileSizeBytes = size
                                    )
                                )
                            }
                        }
                    }
                }
            } catch (e: SecurityException) {
                throw e
            } catch (_: Exception) {
                // Fall back to DocumentFile below if provider throws on query
            }
        }

        if (!usedFastQuery && rootDoc != null) {
            scanWithDocumentFile(rootDoc, discovered)
        }

        FolderScanResult(
            folderDisplayName = displayName,
            files = discovered.sortedWith(compareBy(NaturalOrderComparator) { it.title })
        )
    }

    fun inspectSingleFile(uri: Uri): DiscoveredComicFile? {
        val doc = DocumentFile.fromSingleUri(context, uri)
        val name = doc?.name ?: uri.lastPathSegment?.substringAfterLast('/') ?: "comic.cbz"
        val mime = doc?.type ?: context.contentResolver.getType(uri) ?: ""
        val format = detectComicFormat(name, mime) ?: ArchiveFormat.CBZ
        val size = doc?.length() ?: 0L
        return DiscoveredComicFile(
            documentUri = uri.toString(),
            fileName = name,
            title = cleanTitle(name),
            format = format,
            fileSizeBytes = size
        )
    }

    private fun scanWithDocumentFile(dir: DocumentFile, out: MutableList<DiscoveredComicFile>) {
        for (child in dir.listFiles()) {
            val name = child.name ?: continue
            if (name.startsWith(".")) continue
            if (child.isDirectory) {
                scanWithDocumentFile(child, out)
            } else if (child.isFile) {
                val format = detectComicFormat(name, child.type ?: "")
                if (format != null) {
                    out.add(
                        DiscoveredComicFile(
                            documentUri = child.uri.toString(),
                            fileName = name,
                            title = cleanTitle(name),
                            format = format,
                            fileSizeBytes = child.length()
                        )
                    )
                }
            }
        }
    }

    private fun detectComicFormat(fileName: String, mimeType: String): ArchiveFormat? {
        val lower = fileName.lowercase()
        return when {
            lower.endsWith(".cbz") -> ArchiveFormat.CBZ
            lower.endsWith(".cbr") -> ArchiveFormat.CBR
            mimeType.equals("application/vnd.comicbook+zip", ignoreCase = true) ||
                mimeType.equals("application/x-cbz", ignoreCase = true) -> ArchiveFormat.CBZ
            mimeType.equals("application/vnd.comicbook-rar", ignoreCase = true) ||
                mimeType.equals("application/x-cbr", ignoreCase = true) -> ArchiveFormat.CBR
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
}
