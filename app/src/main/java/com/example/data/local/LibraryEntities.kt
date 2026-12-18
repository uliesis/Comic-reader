package com.example.data.local

import androidx.compose.runtime.Immutable
import androidx.room.Entity
import androidx.room.PrimaryKey
import com.example.model.ArchiveFormat
import com.example.model.ComicType
import com.example.model.NormalizedRect
import com.example.model.PageIndexEntry
import com.example.model.ReadingMode
import com.example.model.ScanPreset
import org.json.JSONArray
import org.json.JSONObject

@Immutable
@Entity(tableName = "linked_folders")
data class LinkedFolderEntity(
    @PrimaryKey val treeUri: String,
    val displayName: String,
    val addedAt: Long,
    val lastScannedAt: Long,
    val fileCount: Int = 0
)

@Immutable
@Entity(tableName = "comic_books")
data class ComicBookEntity(
    @PrimaryKey val documentUri: String,
    val folderUri: String,
    val title: String,
    val fileName: String,
    val format: String,
    val fileSizeBytes: Long,
    val lastModifiedAt: Long = 0L,
    val pageCount: Int,
    val currentPage: Int = 0,
    val currentPanelIndex: Int = 0,
    val readingMode: String = ReadingMode.FULL_PAGE.name,
    val comicType: String = ComicType.COMIC.name,
    val coverPath: String? = null,
    val hasCustomCover: Boolean = false,
    val lastReadAt: Long = 0L,
    val addedAt: Long = System.currentTimeMillis(),
    val manualSeriesName: String? = null,
    val seriesExcluded: Boolean = false,
    val scanPreset: String = "ORIGINAL",
    val scanContrast: Float = 1.0f
) {
    fun readingModeEnum(): ReadingMode =
        runCatching { ReadingMode.valueOf(readingMode) }.getOrDefault(ReadingMode.FULL_PAGE)

    fun comicTypeEnum(): ComicType =
        runCatching { ComicType.valueOf(comicType) }.getOrDefault(ComicType.COMIC)

    fun archiveFormatEnum(): ArchiveFormat =
        runCatching { ArchiveFormat.valueOf(format) }.getOrDefault(ArchiveFormat.CBZ)

    fun scanPresetEnum(): ScanPreset =
        runCatching { ScanPreset.valueOf(scanPreset) }.getOrDefault(ScanPreset.ORIGINAL)

    val progressFraction: Float
        get() = if (pageCount <= 1) {
            if (currentPage > 0) 1f else 0f
        } else {
            (currentPage.toFloat() / (pageCount - 1).toFloat()).coerceIn(0f, 1f)
        }

    fun isFinished(): Boolean = if (pageCount <= 1) {
        currentPage > 0 && lastReadAt > 0L
    } else {
        currentPage >= pageCount - 1
    }
}

@Entity(
    tableName = "custom_page_panels",
    primaryKeys = ["documentUri", "pageIndex"]
)
data class CustomPagePanelsEntity(
    val documentUri: String,
    val pageIndex: Int,
    val panelsJson: String,
    val updatedAt: Long = System.currentTimeMillis()
) {
    fun toNormalizedRects(): List<NormalizedRect> =
        decodeCustomPanelsJson(panelsJson)

    companion object {
        fun encodeCustomPanelsJson(rects: List<NormalizedRect>): String {
            val array = JSONArray()
            for (r in rects) {
                val c = r.clamped()
                if (c.width < 0.01f || c.height < 0.01f) continue
                val obj = JSONObject()
                obj.put("l", c.left.toDouble())
                obj.put("t", c.top.toDouble())
                obj.put("r", c.right.toDouble())
                obj.put("b", c.bottom.toDouble())
                array.put(obj)
            }
            return array.toString()
        }

        fun decodeCustomPanelsJson(json: String): List<NormalizedRect> {
            if (json.isBlank()) return emptyList()
            return runCatching {
                val array = JSONArray(json)
                buildList(array.length()) {
                    for (i in 0 until array.length()) {
                        val obj = array.optJSONObject(i) ?: continue
                        val rect = NormalizedRect(
                            left = obj.optDouble("l", 0.0).toFloat(),
                            top = obj.optDouble("t", 0.0).toFloat(),
                            right = obj.optDouble("r", 1.0).toFloat(),
                            bottom = obj.optDouble("b", 1.0).toFloat()
                        ).clamped()
                        if (rect.width >= 0.01f && rect.height >= 0.01f) {
                            add(rect)
                        }
                    }
                }
            }.getOrDefault(emptyList())
        }
    }
}

@Entity(tableName = "book_page_index")
data class BookPageIndexEntity(
    @PrimaryKey val documentUri: String,
    val fileSizeBytes: Long,
    val lastModifiedAt: Long,
    val format: String,
    val entriesJson: String,
    val updatedAt: Long = System.currentTimeMillis()
) {
    fun toEntries(): List<PageIndexEntry> = decodeEntriesJson(entriesJson)

    companion object {
        fun encodeEntriesJson(entries: List<PageIndexEntry>): String {
            val array = JSONArray()
            for (e in entries) {
                val obj = JSONObject()
                obj.put("n", e.entryName)
                if (e.uncompressedSize >= 0L) obj.put("s", e.uncompressedSize)
                if (e.entryIndex >= 0) obj.put("i", e.entryIndex)
                array.put(obj)
            }
            return array.toString()
        }

        fun decodeEntriesJson(json: String): List<PageIndexEntry> {
            if (json.isBlank()) return emptyList()
            return runCatching {
                val array = JSONArray(json)
                buildList(array.length()) {
                    for (i in 0 until array.length()) {
                        val obj = array.optJSONObject(i) ?: continue
                        val name = obj.optString("n", "")
                        if (name.isEmpty()) continue
                        add(
                            PageIndexEntry(
                                entryName = name,
                                uncompressedSize = obj.optLong("s", -1L),
                                entryIndex = obj.optInt("i", i)
                            )
                        )
                    }
                }
            }.getOrDefault(emptyList())
        }
    }
}

@Entity(
    tableName = "detected_page_panels",
    primaryKeys = ["documentUri", "pageIndex"]
)
data class DetectedPagePanelsEntity(
    val documentUri: String,
    val pageIndex: Int,
    val fileSizeBytes: Long,
    val lastModifiedAt: Long,
    val panelsJson: String,
    val updatedAt: Long = System.currentTimeMillis()
) {
    fun toNormalizedRects(): List<NormalizedRect> =
        CustomPagePanelsEntity.decodeCustomPanelsJson(panelsJson)
}

@Entity(
    tableName = "custom_page_bubbles",
    primaryKeys = ["documentUri", "pageIndex"]
)
data class CustomPageBubblesEntity(
    val documentUri: String,
    val pageIndex: Int,
    val bubblesJson: String,
    val updatedAt: Long = System.currentTimeMillis()
) {
    fun toNormalizedRects(): List<NormalizedRect> =
        CustomPagePanelsEntity.decodeCustomPanelsJson(bubblesJson)
}

@Immutable
@Entity(
    tableName = "page_bookmarks",
    primaryKeys = ["documentUri", "pageIndex"]
)
data class PageBookmarkEntity(
    val documentUri: String,
    val pageIndex: Int,
    val thumbnailPath: String? = null,
    val createdAt: Long = System.currentTimeMillis()
)
