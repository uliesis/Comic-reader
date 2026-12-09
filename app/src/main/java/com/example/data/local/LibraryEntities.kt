package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.example.model.ArchiveFormat
import com.example.model.ComicType
import com.example.model.ReadingMode

@Entity(tableName = "linked_folders")
data class LinkedFolderEntity(
    @PrimaryKey val treeUri: String,
    val displayName: String,
    val addedAt: Long,
    val lastScannedAt: Long,
    val fileCount: Int = 0
)

@Entity(tableName = "comic_books")
data class ComicBookEntity(
    @PrimaryKey val documentUri: String,
    val folderUri: String,
    val title: String,
    val fileName: String,
    val format: String,
    val fileSizeBytes: Long,
    val pageCount: Int,
    val currentPage: Int = 0,
    val currentPanelIndex: Int = 0,
    val readingMode: String = ReadingMode.PANEL_BY_PANEL.name,
    val comicType: String = ComicType.COMIC.name,
    val coverPath: String? = null,
    val lastReadAt: Long = 0L,
    val addedAt: Long = System.currentTimeMillis()
) {
    fun readingModeEnum(): ReadingMode =
        runCatching { ReadingMode.valueOf(readingMode) }.getOrDefault(ReadingMode.PANEL_BY_PANEL)

    fun comicTypeEnum(): ComicType =
        runCatching { ComicType.valueOf(comicType) }.getOrDefault(ComicType.COMIC)

    fun archiveFormatEnum(): ArchiveFormat =
        runCatching { ArchiveFormat.valueOf(format) }.getOrDefault(ArchiveFormat.CBZ)

    val progressFraction: Float
        get() = if (pageCount <= 1) {
            if (currentPage > 0) 1f else 0f
        } else {
            (currentPage.toFloat() / (pageCount - 1).toFloat()).coerceIn(0f, 1f)
        }
}
