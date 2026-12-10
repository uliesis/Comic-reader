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
    val readingMode: String = ReadingMode.FULL_PAGE.name,
    val comicType: String = ComicType.COMIC.name,
    val coverPath: String? = null,
    val lastReadAt: Long = 0L,
    val addedAt: Long = System.currentTimeMillis()
) {
    fun readingModeEnum(): ReadingMode =
        runCatching { ReadingMode.valueOf(readingMode) }.getOrDefault(ReadingMode.FULL_PAGE)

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
    fun toNormalizedRects(): List<com.example.model.NormalizedRect> =
        decodeCustomPanelsJson(panelsJson)

    companion object {
        fun encodeCustomPanelsJson(rects: List<com.example.model.NormalizedRect>): String {
            val array = org.json.JSONArray()
            for (r in rects) {
                val c = r.clamped()
                if (c.width < 0.01f || c.height < 0.01f) continue
                val obj = org.json.JSONObject()
                obj.put("l", c.left.toDouble())
                obj.put("t", c.top.toDouble())
                obj.put("r", c.right.toDouble())
                obj.put("b", c.bottom.toDouble())
                array.put(obj)
            }
            return array.toString()
        }

        fun decodeCustomPanelsJson(json: String): List<com.example.model.NormalizedRect> {
            if (json.isBlank()) return emptyList()
            return runCatching {
                val array = org.json.JSONArray(json)
                buildList(array.length()) {
                    for (i in 0 until array.length()) {
                        val obj = array.optJSONObject(i) ?: continue
                        val rect = com.example.model.NormalizedRect(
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

@Entity(
    tableName = "detected_page_bubbles",
    primaryKeys = ["documentUri", "pageIndex"]
)
data class DetectedPageBubblesEntity(
    val documentUri: String,
    val pageIndex: Int,
    val boxesJson: String,
    val resolutionUsed: Int = 1024,
    val updatedAt: Long = System.currentTimeMillis()
) {
    fun toNormalizedRects(): List<com.example.model.NormalizedRect> =
        decodeBoxesJson(boxesJson)

    companion object {
        fun encodeBoxesJson(rects: List<com.example.model.NormalizedRect>): String {
            val array = org.json.JSONArray()
            for (r in rects) {
                val c = r.clamped()
                if (c.width < 0.01f || c.height < 0.01f) continue
                val obj = org.json.JSONObject()
                obj.put("l", c.left.toDouble())
                obj.put("t", c.top.toDouble())
                obj.put("r", c.right.toDouble())
                obj.put("b", c.bottom.toDouble())
                array.put(obj)
            }
            return array.toString()
        }

        fun decodeBoxesJson(json: String): List<com.example.model.NormalizedRect> {
            if (json.isBlank()) return emptyList()
            return runCatching {
                val array = org.json.JSONArray(json)
                buildList(array.length()) {
                    for (i in 0 until array.length()) {
                        val obj = array.optJSONObject(i) ?: continue
                        val rect = com.example.model.NormalizedRect(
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

