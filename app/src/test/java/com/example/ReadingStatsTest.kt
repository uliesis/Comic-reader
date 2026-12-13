package com.example

import android.content.Context
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.example.data.library.ReadingSessionTimeTracker
import com.example.data.library.ReadingStatsCalculator
import com.example.data.local.AppDatabase
import com.example.data.local.ComicBookEntity
import com.example.data.local.ReaderPreferencesStore
import com.example.data.local.ReadingDailyStatsEntity
import com.example.data.local.ReadingHistoryEntity
import com.example.data.repository.LibraryRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.util.Calendar

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ReadingStatsTest {

    private lateinit var context: Context
    private lateinit var db: AppDatabase
    private lateinit var repo: LibraryRepository
    private lateinit var prefsStore: ReaderPreferencesStore

    @Before
    fun setUp() = runBlocking {
        context = ApplicationProvider.getApplicationContext()
        db = AppDatabase.getInstance(context)
        repo = LibraryRepository(context)
        prefsStore = ReaderPreferencesStore(context)

        withContext(Dispatchers.IO) {
            db.clearAllTables()
        }
        prefsStore.setStatsMigrationCompleted(false)
    }

    @Test
    fun `initial migration runs once without duplication and does not resurrect after clear`() = runBlocking {
        val now = System.currentTimeMillis()
        val finishedBook = ComicBookEntity(
            documentUri = "file:///batman_01.cbz",
            folderUri = "folder://1",
            title = "Batman 01",
            fileName = "Batman 01.cbz",
            format = "CBZ",
            fileSizeBytes = 100L,
            pageCount = 24,
            currentPage = 23,
            lastReadAt = now
        )
        val readingBook = ComicBookEntity(
            documentUri = "file:///saga_02.pdf",
            folderUri = "folder://1",
            title = "Saga 02",
            fileName = "Saga 02.pdf",
            format = "PDF",
            fileSizeBytes = 200L,
            pageCount = 50,
            currentPage = 9,
            lastReadAt = now
        )
        val unreadBook = ComicBookEntity(
            documentUri = "file:///unread_03.cbz",
            folderUri = "folder://1",
            title = "Unread 03",
            fileName = "Unread 03.cbz",
            format = "CBZ",
            fileSizeBytes = 300L,
            pageCount = 20,
            currentPage = 0,
            lastReadAt = 0L
        )
        db.libraryDao().upsertBooks(listOf(finishedBook, readingBook, unreadBook))

        repo.ensureInitialReadingStatsMigrated()
        // Calling a second time must be a complete no-op
        repo.ensureInitialReadingStatsMigrated()

        val history = repo.readingHistory.first()
        val daily = repo.readingDailyStats.first()
        assertEquals(2, history.size)

        val migratedBatman = history.first { it.documentUri == finishedBook.documentUri }
        assertTrue(migratedBatman.isFinished)
        assertEquals(24, migratedBatman.pagesRead)
        assertEquals(24, migratedBatman.totalPages)
        assertEquals("Batman", migratedBatman.seriesName)

        val migratedSaga = history.first { it.documentUri == readingBook.documentUri }
        assertFalse(migratedSaga.isFinished)
        assertEquals(10, migratedSaga.pagesRead)
        assertEquals("Saga", migratedSaga.seriesName)

        assertEquals(34, daily.sumOf { it.pagesRead })

        // Clearing stats must wipe both tables and never re-migrate those books on next launch
        repo.clearAllReadingStats()
        assertTrue(repo.readingHistory.first().isEmpty())
        assertTrue(repo.readingDailyStats.first().isEmpty())

        repo.ensureInitialReadingStatsMigrated()
        assertTrue(repo.readingHistory.first().isEmpty())
        assertTrue(repo.readingDailyStats.first().isEmpty())
    }

    @Test
    fun `deleting single or multiple comics preserves reading statistics`() = runBlocking {
        prefsStore.setStatsMigrationCompleted(true)
        val tempDir = File(context.cacheDir, "stats_delete_${System.nanoTime()}").apply { mkdirs() }
        val file1 = File(tempDir, "Spider-Man 01.cbz").apply { writeBytes(byteArrayOf(1, 2, 3)) }
        val file2 = File(tempDir, "Spider-Man 02.cbr").apply { writeBytes(byteArrayOf(4, 5, 6)) }
        val file3 = File(tempDir, "Akira 01.pdf").apply { writeBytes(byteArrayOf(7, 8, 9)) }

        try {
            val uri1 = Uri.fromFile(file1).toString()
            val uri2 = Uri.fromFile(file2).toString()
            val uri3 = Uri.fromFile(file3).toString()

            val b1 = ComicBookEntity(uri1, "folder://1", "Spider-Man 01", "Spider-Man 01.cbz", "CBZ", 3L, pageCount = 12)
            val b2 = ComicBookEntity(uri2, "folder://1", "Spider-Man 02", "Spider-Man 02.cbr", "CBR", 3L, pageCount = 15)
            val b3 = ComicBookEntity(uri3, "folder://1", "Akira 01", "Akira 01.pdf", "PDF", 3L, pageCount = 30)
            db.libraryDao().upsertBooks(listOf(b1, b2, b3))

            repo.recordReadingStatsEvent(uri1, b1.title, 12, deltaPagesRead = 12, deltaTimeMs = 120_000L, reachedLastPage = true)
            repo.recordReadingStatsEvent(uri2, b2.title, 15, deltaPagesRead = 15, deltaTimeMs = 180_000L, reachedLastPage = true)
            repo.recordReadingStatsEvent(uri3, b3.title, 30, deltaPagesRead = 10, deltaTimeMs = 90_000L, reachedLastPage = false)

            // Single delete
            assertTrue(repo.deleteBook(b1, deleteFromDevice = true))
            assertNull(db.libraryDao().getBookOnce(uri1))
            assertFalse(file1.exists())

            // Batch multi-delete
            val batch = repo.deleteBooks(listOf(b2, b3), deleteFromDevice = true)
            assertEquals(2, batch.deletedCount)
            assertTrue(db.libraryDao().getAllBooksOnce().isEmpty())

            // Reading history & daily stats MUST still exist!
            val history = repo.readingHistory.first()
            assertEquals(3, history.size)
            val summary = ReadingStatsCalculator.computeSummary(history, repo.readingDailyStats.first())
            assertEquals(2, summary.totalFinishedComics)
            assertEquals(37, summary.totalPagesRead)
            assertEquals(390_000L, summary.totalReadingTimeMs)
            val topSeries = summary.topSeries!!
            assertEquals("Spider-Man", topSeries.seriesName)
            assertEquals(27, topSeries.totalPagesRead)
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun `rereading finished comic adds pages and time without double counting finished comics`() = runBlocking {
        prefsStore.setStatsMigrationCompleted(true)
        val uri = "file:///invincible_01.cbz"
        val book = ComicBookEntity(uri, "folder://1", "Invincible 01", "Invincible 01.cbz", "CBZ", 50L, pageCount = 20)
        db.libraryDao().upsertBook(book)

        // First read through to finish
        repo.recordReadingStatsEvent(uri, book.title, 20, deltaPagesRead = 19, deltaTimeMs = 300_000L, reachedLastPage = true, eventTimestampMs = 1_700_000_000_000L)
        // Re-read and finish again later
        repo.recordReadingStatsEvent(uri, book.title, 20, deltaPagesRead = 20, deltaTimeMs = 250_000L, reachedLastPage = true, eventTimestampMs = 1_700_100_000_000L)

        val history = repo.readingHistory.first()
        val summary = ReadingStatsCalculator.computeSummary(history, repo.readingDailyStats.first())
        assertEquals(1, summary.totalFinishedComics)
        assertEquals(39, summary.totalPagesRead)
        assertEquals(550_000L, summary.totalReadingTimeMs)
        assertEquals(1_700_000_000_000L, history.single().finishedAt)
    }

    @Test
    fun `summary computes streak, month, year, and last six months charts`() {
        val baseCal = Calendar.getInstance().apply {
            set(2026, Calendar.MAY, 18, 15, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val nowMs = baseCal.timeInMillis

        val todayKey = ReadingStatsCalculator.formatDayKey(nowMs)
        val yesterdayMs = nowMs - 86_400_000L
        val twoDaysAgoMs = nowMs - 2 * 86_400_000L
        val fourDaysAgoMs = nowMs - 4 * 86_400_000L // gap on day -3 breaks streak at 3

        val janCal = Calendar.getInstance().apply {
            set(2026, Calendar.JANUARY, 10, 12, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val decPrevCal = Calendar.getInstance().apply {
            set(2025, Calendar.DECEMBER, 20, 12, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }

        val daily = listOf(
            ReadingDailyStatsEntity(todayKey, ReadingStatsCalculator.formatYearMonth(nowMs), pagesRead = 15, readingTimeMs = 120_000L),
            ReadingDailyStatsEntity(ReadingStatsCalculator.formatDayKey(yesterdayMs), ReadingStatsCalculator.formatYearMonth(yesterdayMs), pagesRead = 10, readingTimeMs = 60_000L),
            ReadingDailyStatsEntity(ReadingStatsCalculator.formatDayKey(twoDaysAgoMs), ReadingStatsCalculator.formatYearMonth(twoDaysAgoMs), pagesRead = 8, readingTimeMs = 60_000L),
            ReadingDailyStatsEntity(ReadingStatsCalculator.formatDayKey(fourDaysAgoMs), ReadingStatsCalculator.formatYearMonth(fourDaysAgoMs), pagesRead = 20, readingTimeMs = 60_000L),
            ReadingDailyStatsEntity("2026-01-10", "2026-01", pagesRead = 40, readingTimeMs = 240_000L),
            ReadingDailyStatsEntity("2025-12-20", "2025-12", pagesRead = 30, readingTimeMs = 180_000L)
        )

        val history = listOf(
            ReadingHistoryEntity("u1", "Saga 1", "Saga", 40, 53, 300_000L, nowMs, nowMs, isFinished = true),
            ReadingHistoryEntity("u2", "Saga 2", "Saga", 40, 40, 240_000L, janCal.timeInMillis, janCal.timeInMillis, isFinished = true),
            ReadingHistoryEntity("u3", "Watchmen", null, 30, 30, 180_000L, decPrevCal.timeInMillis, decPrevCal.timeInMillis, isFinished = true)
        )

        val summary = ReadingStatsCalculator.computeSummary(history, daily, nowMs = nowMs)

        assertEquals(3, summary.totalFinishedComics)
        assertEquals(123, summary.totalPagesRead)
        assertEquals(720_000L, summary.totalReadingTimeMs)
        assertEquals(3, summary.currentStreakDays)

        // May 2026
        assertEquals(1, summary.thisMonth.finishedComics)
        assertEquals(53, summary.thisMonth.pagesRead)
        assertEquals(300_000L, summary.thisMonth.readingTimeMs)

        // Year 2026
        assertEquals(2, summary.thisYear.finishedComics)
        assertEquals(93, summary.thisYear.pagesRead)
        assertEquals(540_000L, summary.thisYear.readingTimeMs)

        // 6 months ending 2026-05 -> Dec, Jan, Feb, Mar, Apr, May
        assertEquals(6, summary.lastSixMonths.size)
        assertEquals("2025-12", summary.lastSixMonths[0].yearMonth)
        assertEquals("Dic", summary.lastSixMonths[0].label)
        assertEquals(30, summary.lastSixMonths[0].pagesRead)
        assertEquals(1, summary.lastSixMonths[0].finishedComics)

        assertEquals("2026-01", summary.lastSixMonths[1].yearMonth)
        assertEquals(40, summary.lastSixMonths[1].pagesRead)
        assertEquals(1, summary.lastSixMonths[1].finishedComics)

        assertEquals("2026-05", summary.lastSixMonths[5].yearMonth)
        assertEquals("May", summary.lastSixMonths[5].label)
        assertEquals(53, summary.lastSixMonths[5].pagesRead)
        assertEquals(1, summary.lastSixMonths[5].finishedComics)
    }

    @Test
    fun `session time tracker pauses in background and ignores idle time past timeout`() {
        val tracker = ReadingSessionTimeTracker(inactivityTimeoutMs = 60_000L)

        // Enter foreground at t=0
        assertEquals(0L, tracker.onForegroundChanged(true, 0L))

        // Active reading until t=45s, then user turns a page at t=45s
        tracker.noteActivity(45_000L)
        assertEquals(45_000L, tracker.settlePending(45_000L))

        // User goes idle for 5 minutes (up to t=345s): only 60s after t=45s (t=105s) counts!
        assertEquals(105_000L, tracker.settlePending(345_000L))

        // App goes to background at t=345s -> flushes 105s total
        assertEquals(105_000L, tracker.onForegroundChanged(false, 345_000L))

        // Time passes in background (t=345s to t=900s): 0ms added
        assertEquals(0L, tracker.settlePending(900_000L))
        assertEquals(0L, tracker.onForegroundChanged(true, 900_000L))

        // Read 20s in foreground -> t=920s, pause -> 20s
        assertEquals(20_000L, tracker.onForegroundChanged(false, 920_000L))
    }
}
