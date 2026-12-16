package com.example.data.local

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.example.model.CollectionFormat
import com.example.model.CollectionStatus

@Entity(
    tableName = "collection_comics",
    indices = [
        Index(value = ["source", "externalSeriesId", "externalIssueId"]),
        Index(value = ["publisher", "seriesName"]),
        Index(value = ["linkedDocumentUri"])
    ]
)
data class CollectionComicEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val title: String,
    val issueNumber: String = "",
    val issueSortOrder: Double = 0.0,
    val publisher: String = "",
    val seriesName: String,
    val format: String = CollectionFormat.DIGITAL.name,
    val status: String = CollectionStatus.LO_QUIERO.name,
    val coverUrl: String? = null,
    val customCoverUrl: String? = null,
    val releaseDate: String = "",
    val source: String = "",
    val externalSeriesId: String = "",
    val externalIssueId: String = "",
    val description: String? = null,
    val startYear: String = "",
    val linkedDocumentUri: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
) {
    fun formatEnum(): CollectionFormat = CollectionFormat.fromRaw(format)
    fun statusEnum(): CollectionStatus = CollectionStatus.fromRaw(status)

    val effectiveCoverUrl: String?
        get() = customCoverUrl?.trim()?.takeIf { it.isNotEmpty() }
            ?: coverUrl?.trim()?.takeIf { it.isNotEmpty() }
}

@Entity(tableName = "reading_guides")
data class ReadingGuideEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val name: String,
    val publisher: String = "",
    val seriesName: String = "",
    val source: String = "",
    val externalSeriesId: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val comicType: String? = null
)

@Entity(
    tableName = "reading_guide_steps",
    foreignKeys = [
        ForeignKey(
            entity = ReadingGuideEntity::class,
            parentColumns = ["id"],
            childColumns = ["guideId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["guideId", "sortOrder"]),
        Index(value = ["linkedComicId"]),
        Index(value = ["linkedDocumentUri"])
    ]
)
data class ReadingGuideStepEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val guideId: Long,
    val sortOrder: Int,
    val linkedComicId: Long? = null,
    val linkedDocumentUri: String? = null,
    val linkedFileMissing: Boolean = false,
    val currentPage: Int = 0,
    val pageCount: Int = 0,
    val title: String,
    val issueNumber: String = "",
    val publisher: String = "",
    val seriesName: String = "",
    val coverUrl: String? = null,
    val releaseDate: String = "",
    val isRead: Boolean = false,
    val isReading: Boolean = false,
    val finishedAt: Long? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val comicType: String? = null,
    val rating: Int = 0
)

@Entity(
    tableName = "comic_links",
    indices = [
        Index(value = ["documentUri"], unique = true),
        Index(value = ["guideStepId"]),
        Index(value = ["collectionComicId"]),
        Index(value = ["guideId"])
    ]
)
data class ComicLinkEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val documentUri: String,
    val guideStepId: Long? = null,
    val collectionComicId: Long? = null,
    val guideId: Long? = null,
    val source: String = "",
    val externalSeriesId: String = "",
    val externalIssueId: String = "",
    val issueNumber: String = "",
    val year: String = "",
    val normalizedTitle: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)
