package com.example.data.local

import androidx.compose.runtime.Immutable
import androidx.room.Entity
import androidx.room.PrimaryKey

@Immutable
@Entity(tableName = "reading_history")
data class ReadingHistoryEntity(
    @PrimaryKey val documentUri: String,
    val title: String,
    val seriesName: String? = null,
    val totalPages: Int = 0,
    val pagesRead: Int = 0,
    val readingTimeMs: Long = 0L,
    val lastReadAt: Long = 0L,
    val finishedAt: Long? = null,
    val isFinished: Boolean = false,
    val updatedAt: Long = 0L
)

@Immutable
@Entity(tableName = "reading_daily_stats")
data class ReadingDailyStatsEntity(
    @PrimaryKey val dayKey: String,
    val yearMonth: String,
    val pagesRead: Int = 0,
    val readingTimeMs: Long = 0L
)

@Immutable
@Entity(
    tableName = "reading_counted_pages",
    primaryKeys = ["documentUri", "dayKey", "pageIndex"]
)
data class ReadingCountedPageEntity(
    val documentUri: String,
    val dayKey: String,
    val pageIndex: Int
)
