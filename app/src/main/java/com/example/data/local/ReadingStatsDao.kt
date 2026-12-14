package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface ReadingStatsDao {

    @Query("SELECT * FROM reading_history ORDER BY lastReadAt DESC, title COLLATE NOCASE ASC")
    fun observeAllHistory(): Flow<List<ReadingHistoryEntity>>

    @Query("SELECT * FROM reading_history")
    suspend fun getAllHistoryOnce(): List<ReadingHistoryEntity>

    @Query("SELECT * FROM reading_history WHERE documentUri = :documentUri LIMIT 1")
    suspend fun getHistoryForBook(documentUri: String): ReadingHistoryEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertHistory(entity: ReadingHistoryEntity)

    @Query("SELECT * FROM reading_daily_stats ORDER BY dayKey ASC")
    fun observeAllDailyStats(): Flow<List<ReadingDailyStatsEntity>>

    @Query("SELECT * FROM reading_daily_stats ORDER BY dayKey ASC")
    suspend fun getAllDailyStatsOnce(): List<ReadingDailyStatsEntity>

    @Query("SELECT * FROM reading_daily_stats WHERE dayKey = :dayKey LIMIT 1")
    suspend fun getDailyStats(dayKey: String): ReadingDailyStatsEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertDailyStats(entity: ReadingDailyStatsEntity)

    @Query("SELECT pageIndex FROM reading_counted_pages WHERE documentUri = :documentUri AND dayKey = :dayKey")
    suspend fun getCountedPagesForBookOnDay(documentUri: String, dayKey: String): List<Int>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertCountedPage(entity: ReadingCountedPageEntity): Long

    @Query("DELETE FROM reading_counted_pages WHERE documentUri = :documentUri AND dayKey = :dayKey")
    suspend fun clearCountedPagesForBookOnDay(documentUri: String, dayKey: String)

    @Query("DELETE FROM reading_counted_pages WHERE dayKey != :currentDayKey")
    suspend fun pruneCountedPagesExceptDay(currentDayKey: String)

    @Query("DELETE FROM reading_counted_pages")
    suspend fun clearAllCountedPages()

    @Query("DELETE FROM reading_history")
    suspend fun clearAllHistory()

    @Query("DELETE FROM reading_daily_stats")
    suspend fun clearAllDailyStats()

    @Query("DELETE FROM reading_history WHERE documentUri IN (:uris)")
    suspend fun deleteHistoryByUris(uris: List<String>)

    @Query("DELETE FROM reading_counted_pages WHERE documentUri IN (:uris)")
    suspend fun deleteCountedPagesByUris(uris: List<String>)

    @Transaction
    suspend fun deleteStatsForBooksBatch(uris: List<String>) {
        if (uris.isEmpty()) return
        uris.chunked(400).forEach { chunk ->
            deleteHistoryByUris(chunk)
            deleteCountedPagesByUris(chunk)
        }
    }

    @Transaction
    suspend fun clearAllStats() {
        clearAllHistory()
        clearAllDailyStats()
        clearAllCountedPages()
    }

    @Transaction
    suspend fun incrementDailyStats(
        dayKey: String,
        yearMonth: String,
        deltaPagesRead: Int,
        deltaTimeMs: Long
    ) {
        if (deltaPagesRead <= 0 && deltaTimeMs <= 0L) return
        val existing = getDailyStats(dayKey)
        val updated = ReadingDailyStatsEntity(
            dayKey = dayKey,
            yearMonth = yearMonth,
            pagesRead = (existing?.pagesRead ?: 0) + deltaPagesRead.coerceAtLeast(0),
            readingTimeMs = (existing?.readingTimeMs ?: 0L) + deltaTimeMs.coerceAtLeast(0L)
        )
        upsertDailyStats(updated)
    }

    @Transaction
    suspend fun recordReadingActivity(
        documentUri: String,
        title: String,
        seriesName: String?,
        totalPages: Int,
        deltaPagesRead: Int,
        deltaTimeMs: Long,
        reachedLastPage: Boolean,
        eventTimestampMs: Long,
        dayKey: String,
        yearMonth: String,
        countedPageIndex: Int? = null
    ) {
        var effectiveDeltaPages = deltaPagesRead.coerceAtLeast(0)
        if (effectiveDeltaPages > 0 && countedPageIndex != null) {
            val insertedId = insertCountedPage(
                ReadingCountedPageEntity(
                    documentUri = documentUri,
                    dayKey = dayKey,
                    pageIndex = countedPageIndex
                )
            )
            if (insertedId == -1L) {
                effectiveDeltaPages = 0
            } else {
                pruneCountedPagesExceptDay(dayKey)
            }
        }

        val existing = getHistoryForBook(documentUri)
        val resolvedTitle = title.ifBlank { existing?.title ?: "Comic Volume" }
        val resolvedSeries = seriesName?.trim()?.takeIf { it.isNotEmpty() } ?: existing?.seriesName
        val resolvedTotalPages = maxOf(totalPages.coerceAtLeast(0), existing?.totalPages ?: 0)
        val alreadyFinished = existing?.isFinished == true
        val nowFinished = alreadyFinished || reachedLastPage
        val resolvedFinishedAt = when {
            alreadyFinished -> existing.finishedAt ?: eventTimestampMs
            reachedLastPage -> eventTimestampMs
            else -> null
        }

        upsertHistory(
            ReadingHistoryEntity(
                documentUri = documentUri,
                title = resolvedTitle,
                seriesName = resolvedSeries,
                totalPages = resolvedTotalPages,
                pagesRead = (existing?.pagesRead ?: 0) + effectiveDeltaPages,
                readingTimeMs = (existing?.readingTimeMs ?: 0L) + deltaTimeMs.coerceAtLeast(0L),
                lastReadAt = maxOf(existing?.lastReadAt ?: 0L, eventTimestampMs),
                finishedAt = resolvedFinishedAt,
                isFinished = nowFinished,
                updatedAt = eventTimestampMs
            )
        )

        if (effectiveDeltaPages > 0 || deltaTimeMs > 0L) {
            incrementDailyStats(
                dayKey = dayKey,
                yearMonth = yearMonth,
                deltaPagesRead = effectiveDeltaPages,
                deltaTimeMs = deltaTimeMs
            )
        }
    }
}
