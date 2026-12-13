package com.example

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import com.example.data.library.ReadingSessionTimeTracker
import com.example.data.library.ReadingStatsCalculator
import com.example.data.local.AppDatabase
import com.example.data.local.ComicBookEntity
import com.example.data.local.ReaderPreferencesStore
import com.example.data.local.ReadingDailyStatsEntity
import com.example.data.local.ReadingHistoryEntity
import com.example.data.repository.LibraryRepository
import com.example.model.ReadingMode
import com.example.ui.reader.ReaderViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.Calendar
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ReadingStatsTest {

    private lateinit var context: Context
    private lateinit var application: Application
    private lateinit var db: AppDatabase
    private lateinit var repo: LibraryRepository
    private lateinit var prefsStore: ReaderPreferencesStore

    @Before
    fun setUp() = runBlocking {
        context = ApplicationProvider.getApplicationContext()
        application = context as Application
        db = AppDatabase.getInstance(context)
        repo = LibraryRepository(context)
        prefsStore = ReaderPreferencesStore(context)

        withContext(Dispatchers.IO) {
            db.clearAllTables()
        }
        prefsStore.setStatsResetV2Completed(false)
    }

    private fun createTempCbz(fileName: String, pageCount: Int): File {
        val cbzFile = File(context.cacheDir, "${System.nanoTime()}_$fileName")
        val imageBytes = ByteArrayOutputStream().use { baos ->
            val bmp = Bitmap.createBitmap(16, 24, Bitmap.Config.ARGB_8888)
            bmp.compress(Bitmap.CompressFormat.PNG, 100, baos)
            bmp.recycle()
            baos.toByteArray()
        }
        ZipOutputStream(FileOutputStream(cbzFile)).use { zos ->
            for (i in 0 until pageCount) {
                zos.putNextEntry(ZipEntry(String.format("page_%03d.png", i + 1)))
                zos.write(imageBytes)
                zos.closeEntry()
            }
        }
        return cbzFile
    }

    private suspend fun awaitReaderCondition(
        vm: ReaderViewModel,
        timeoutMs: Long = 10_000L,
        predicate: () -> Boolean
    ) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            shadowOf(Looper.getMainLooper()).idle()
            if (predicate()) {
                vm.awaitStatsWritesForTest()
                return
            }
            delay(15L)
        }
        shadowOf(Looper.getMainLooper()).idle()
        vm.awaitStatsWritesForTest()
        assertTrue(
            "Timed out waiting for ReaderViewModel condition (page=${vm.uiState.value.currentPage}, loading=${vm.uiState.value.isLoading}, err=${vm.uiState.value.errorMessage})",
            predicate()
        )
    }

    @Test
    fun `first launch clears stale stats once without inventing stats from library and preserves library progress`() = runBlocking {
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
            readingMode = "PANEL_BY_PANEL",
            comicType = "MANGA",
            coverPath = "/tmp/cover_batman.jpg",
            hasCustomCover = true,
            lastReadAt = now,
            scanPreset = "CLEAN",
            scanContrast = 1.25f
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
        db.libraryDao().upsertBooks(listOf(finishedBook, readingBook))

        // Simulate stale invented stats left over from an older app version
        db.readingStatsDao().upsertHistory(
            ReadingHistoryEntity(
                documentUri = finishedBook.documentUri,
                title = "Batman 01",
                seriesName = "Batman",
                totalPages = 24,
                pagesRead = 24,
                readingTimeMs = 0L,
                lastReadAt = now,
                finishedAt = now,
                isFinished = true
            )
        )
        db.readingStatsDao().upsertDailyStats(
            ReadingDailyStatsEntity(
                dayKey = ReadingStatsCalculator.formatDayKey(now),
                yearMonth = ReadingStatsCalculator.formatYearMonth(now),
                pagesRead = 34,
                readingTimeMs = 0L
            )
        )

        // First launch of new version: wipes stats once, does NOT invent from comic_books
        repo.ensureCleanStatsResetOnce()
        assertTrue(repo.readingHistory.first().isEmpty())
        assertTrue(repo.readingDailyStats.first().isEmpty())
        assertTrue(prefsStore.preferences.first().statsResetV2Completed)

        // Library progress, covers, and per-comic settings MUST remain intact
        val storedBatman = db.libraryDao().getBookOnce(finishedBook.documentUri)!!
        val storedSaga = db.libraryDao().getBookOnce(readingBook.documentUri)!!
        assertEquals(23, storedBatman.currentPage)
        assertEquals("/tmp/cover_batman.jpg", storedBatman.coverPath)
        assertTrue(storedBatman.hasCustomCover)
        assertEquals("PANEL_BY_PANEL", storedBatman.readingMode)
        assertEquals("MANGA", storedBatman.comicType)
        assertEquals("CLEAN", storedBatman.scanPreset)
        assertEquals(1.25f, storedBatman.scanContrast, 0.001f)
        assertEquals(9, storedSaga.currentPage)

        // Subsequent reading records real stats and subsequent launches do NOT wipe them
        repo.recordReadingStatsEvent(
            documentUri = readingBook.documentUri,
            fallbackTitle = readingBook.title,
            totalPages = 50,
            deltaPagesRead = 1,
            deltaTimeMs = 15_000L,
            reachedLastPage = false,
            eventTimestampMs = now,
            countedPageIndex = 9
        )
        repo.ensureCleanStatsResetOnce()

        val historyAfterSecondLaunch = repo.readingHistory.first()
        val dailyAfterSecondLaunch = repo.readingDailyStats.first()
        assertEquals(1, historyAfterSecondLaunch.size)
        assertEquals(1, historyAfterSecondLaunch.single().pagesRead)
        assertEquals(1, dailyAfterSecondLaunch.sumOf { it.pagesRead })
    }

    @Test
    fun `reader counts 16 pages once per page per day across backtrack same-day reopen day-change and finished reread`() = runBlocking {
        prefsStore.setStatsResetV2Completed(true)
        prefsStore.setDefaultReadingMode(ReadingMode.FULL_PAGE)

        val cbzFile = createTempCbz("Spider-Man 01.cbz", pageCount = 16)
        try {
            val uri = Uri.fromFile(cbzFile).toString()
            db.libraryDao().upsertBook(
                ComicBookEntity(
                    documentUri = uri,
                    folderUri = "folder://1",
                    title = "Spider-Man 01",
                    fileName = "Spider-Man 01.cbz",
                    format = "CBZ",
                    fileSizeBytes = cbzFile.length(),
                    lastModifiedAt = cbzFile.lastModified(),
                    pageCount = 16,
                    currentPage = 0,
                    readingMode = ReadingMode.FULL_PAGE.name
                )
            )

            val day1Cal = Calendar.getInstance().apply {
                set(2026, Calendar.JUNE, 10, 14, 0, 0)
                set(Calendar.MILLISECOND, 0)
            }
            var fakeNowMs = day1Cal.timeInMillis

            val vm1 = ReaderViewModel(application).apply {
                currentTimeMsProvider = { fakeNowMs }
            }
            vm1.loadBook(uri)
            awaitReaderCondition(vm1) { !vm1.uiState.value.isLoading && vm1.uiState.value.bitmap != null && vm1.uiState.value.currentPage == 0 }

            // Read 16 pages in a row (0..15) -> must sum 16
            for (expectedPage in 1 until 16) {
                vm1.turnPageNext()
                awaitReaderCondition(vm1) { !vm1.uiState.value.isLoading && vm1.uiState.value.currentPage == expectedPage }
            }

            assertEquals(16, repo.readingHistory.first().single().pagesRead)
            assertEquals(16, repo.readingDailyStats.first().sumOf { it.pagesRead })

            // Go back 6 pages (15 -> 9) and advance 6 pages back (9 -> 15) -> still 16
            for (expectedBack in 14 downTo 9) {
                vm1.turnPagePrevious()
                awaitReaderCondition(vm1) { !vm1.uiState.value.isLoading && vm1.uiState.value.currentPage == expectedBack }
            }
            for (expectedForward in 10..15) {
                vm1.turnPageNext()
                awaitReaderCondition(vm1) { !vm1.uiState.value.isLoading && vm1.uiState.value.currentPage == expectedForward }
            }

            assertEquals(16, repo.readingHistory.first().single().pagesRead)
            assertEquals(16, repo.readingDailyStats.first().sumOf { it.pagesRead })

            // Save progress mid-comic (page 7) and exit reader, then reopen same comic same day -> must NOT add anything
            vm1.jumpToPage(7)
            awaitReaderCondition(vm1) { !vm1.uiState.value.isLoading && vm1.uiState.value.currentPage == 7 }

            val vm2 = ReaderViewModel(application).apply {
                currentTimeMsProvider = { fakeNowMs }
            }
            vm2.loadBook(uri)
            awaitReaderCondition(vm2) { !vm2.uiState.value.isLoading && vm2.uiState.value.bitmap != null && vm2.uiState.value.currentPage == 7 }

            // Navigate over already-counted pages (7 -> 8 -> 6 -> 7 -> 15) same day -> still 16
            vm2.turnPageNext()
            awaitReaderCondition(vm2) { !vm2.uiState.value.isLoading && vm2.uiState.value.currentPage == 8 }
            vm2.turnPagePrevious()
            awaitReaderCondition(vm2) { !vm2.uiState.value.isLoading && vm2.uiState.value.currentPage == 7 }
            vm2.jumpToPage(15)
            awaitReaderCondition(vm2) { !vm2.uiState.value.isLoading && vm2.uiState.value.currentPage == 15 }

            assertEquals(16, repo.readingHistory.first().single().pagesRead)
            assertEquals(16, repo.readingDailyStats.first().sumOf { it.pagesRead })

            // Same day, jump to page 0 on already-finished comic -> counts re-read once per page (32 total, still 1 finished comic)
            vm2.jumpToPage(0)
            awaitReaderCondition(vm2) { !vm2.uiState.value.isLoading && vm2.uiState.value.currentPage == 0 }
            assertEquals(17, repo.readingHistory.first().single().pagesRead)

            for (expectedPage in 1..4) {
                vm2.turnPageNext()
                awaitReaderCondition(vm2) { !vm2.uiState.value.isLoading && vm2.uiState.value.currentPage == expectedPage }
            }
            assertEquals(21, repo.readingHistory.first().single().pagesRead)
            assertEquals(21, repo.readingDailyStats.first().sumOf { it.pagesRead })

            // Advance to next day -> fresh daily registry allows counting again without losing total history
            fakeNowMs += 86_400_000L
            vm2.turnPageNext() // page 5 on Day 2
            awaitReaderCondition(vm2) { !vm2.uiState.value.isLoading && vm2.uiState.value.currentPage == 5 }

            val historyEnd = repo.readingHistory.first().single()
            val dailyEnd = repo.readingDailyStats.first()
            assertEquals(22, historyEnd.pagesRead)
            assertTrue(historyEnd.isFinished)
            assertEquals(2, dailyEnd.size)
            assertEquals(21, dailyEnd[0].pagesRead)
            assertEquals(1, dailyEnd[1].pagesRead)
            assertEquals(1, ReadingStatsCalculator.computeSummary(listOf(historyEnd), dailyEnd).totalFinishedComics)
        } finally {
            cbzFile.delete()
        }
    }

    @Test
    fun `deleting single or multiple comics preserves reading statistics`() = runBlocking {
        prefsStore.setStatsResetV2Completed(true)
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
        prefsStore.setStatsResetV2Completed(true)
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
