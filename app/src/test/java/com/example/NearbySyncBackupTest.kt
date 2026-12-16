package com.example

import android.content.Context
import android.os.Build
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.library.ReadingStatsCalculator
import com.example.data.local.AppDatabase
import com.example.data.local.CollectionComicEntity
import com.example.data.local.ComicBookEntity
import com.example.data.local.CustomPagePanelsEntity
import com.example.data.local.EncryptedApiKeyStore
import com.example.data.local.ReaderPreferencesStore
import com.example.data.local.ReadingDailyStatsEntity
import com.example.data.local.ReadingGuideEntity
import com.example.data.local.ReadingGuideStepEntity
import com.example.data.local.ReadingHistoryEntity
import com.example.data.sync.BackupSyncRepository
import com.example.data.sync.NearbyPermissionUtils
import com.example.data.sync.PendingBackupRestoreStore
import com.example.data.sync.SyncBackupJsonCodec
import com.example.model.CollectionStatus
import com.example.model.ComicType
import com.example.model.ReadingMode
import com.example.model.ScanPreset
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.io.IOException

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class NearbySyncBackupTest {

    private lateinit var context: Context
    private lateinit var senderDb: AppDatabase
    private lateinit var receiverDb: AppDatabase
    private lateinit var prefsStore: ReaderPreferencesStore
    private lateinit var pendingStore: PendingBackupRestoreStore
    private lateinit var keyStore: EncryptedApiKeyStore

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        senderDb = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        receiverDb = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        prefsStore = ReaderPreferencesStore(context)
        pendingStore = PendingBackupRestoreStore(context)
        pendingStore.clear()
        keyStore = EncryptedApiKeyStore(context)
        keyStore.clearComicVineApiKey()
    }

    @After
    fun tearDown() {
        keyStore.clearComicVineApiKey()
        pendingStore.clear()
        senderDb.close()
        receiverDb.close()
    }

    @Test
    fun fullBackupExportIncludesAllMetadataAndExcludesCoversPathsAndApiKey() = runBlocking {
        // Save a secret Comic Vine API key that MUST NEVER appear in any backup
        val secretKey = "SUPER_SECRET_COMIC_VINE_KEY_999"
        keyStore.saveComicVineApiKey(secretKey)
        prefsStore.setEInkMode(true)
        prefsStore.setDefaultReadingMode(ReadingMode.PANEL_BY_PANEL)

        val book = ComicBookEntity(
            documentUri = "content://com.android.externalstorage.documents/tree/phoneA/Batman_001.cbz",
            folderUri = "content://com.android.externalstorage.documents/tree/phoneA",
            title = "Batman #1",
            fileName = "Batman_001.cbz",
            format = "CBZ",
            fileSizeBytes = 12_345_678L,
            lastModifiedAt = 1000L,
            pageCount = 24,
            currentPage = 10,
            currentPanelIndex = 3,
            readingMode = ReadingMode.PANEL_BY_PANEL.name,
            comicType = ComicType.COMIC.name,
            coverPath = "/data/user/0/com.example/files/covers/page1_v2_secret_cover.jpg",
            hasCustomCover = true,
            lastReadAt = 5_000_000L,
            addedAt = 1_000_000L,
            manualSeriesName = "Batman (2016)",
            seriesExcluded = false,
            scanPreset = ScanPreset.CLEAN.name,
            scanContrast = 1.15f
        )
        senderDb.libraryDao().upsertBook(book)
        senderDb.libraryDao().upsertCustomPagePanels(
            CustomPagePanelsEntity(
                documentUri = book.documentUri,
                pageIndex = 2,
                panelsJson = "[{\"l\":0.1,\"t\":0.1,\"r\":0.9,\"b\":0.5}]",
                updatedAt = 5_000_100L
            )
        )
        senderDb.readingStatsDao().upsertDailyStats(
            ReadingDailyStatsEntity(
                dayKey = "2026-12-10",
                yearMonth = "2026-12",
                pagesRead = 15,
                readingTimeMs = 600_000L
            )
        )
        senderDb.readingStatsDao().upsertHistory(
            ReadingHistoryEntity(
                documentUri = book.documentUri,
                title = "Batman #1",
                seriesName = "Batman (2016)",
                totalPages = 24,
                pagesRead = 11,
                readingTimeMs = 600_000L,
                lastReadAt = 5_000_000L,
                finishedAt = null,
                isFinished = false,
                updatedAt = 5_000_000L
            )
        )

        val senderRepo = BackupSyncRepository(context, senderDb, prefsStore, pendingStore)
        val exported = senderRepo.exportFullBackupToTempFile()
        try {
            val rawJson = exported.file.readText(Charsets.UTF_8)

            // Must NEVER contain Comic Vine API key, cover paths, or device-specific SAF paths
            assertFalse("Backup must NOT include Comic Vine API key", rawJson.contains(secretKey))
            assertFalse("Backup must NOT include cover paths", rawJson.contains("page1_v2_secret_cover.jpg"))
            assertFalse("Backup must NOT include device SAF URI paths", rawJson.contains("tree/phoneA"))

            // Must include backup date, preferences, book progress/settings, edited panels, and stats
            val decoded = SyncBackupJsonCodec.decodeFullBackup(rawJson)
            assertTrue(decoded.backupTimestampMs > 0L)
            assertTrue(decoded.preferences.eInkMode)
            assertEquals(1, decoded.books.size)
            assertEquals("Batman_001.cbz", decoded.books[0].fileName)
            assertEquals(12_345_678L, decoded.books[0].fileSizeBytes)
            assertEquals(10, decoded.books[0].currentPage)
            assertEquals("Batman (2016)", decoded.books[0].manualSeriesName)
            assertEquals(ScanPreset.CLEAN.name, decoded.books[0].scanPreset)
            assertEquals(1, decoded.books[0].customPanels.size)
            assertEquals(1, decoded.readingDailyStats.size)
            assertEquals(15, decoded.readingDailyStats[0].pagesRead)
            assertEquals(1, decoded.readingHistory.size)
        } finally {
            exported.file.delete()
        }
    }

    @Test
    fun corruptBackupIsRejectedWithoutTouchingReceiverDatabase() = runBlocking {
        val existingBook = ComicBookEntity(
            documentUri = "content://phoneB/Existing.cbz",
            folderUri = "content://phoneB",
            title = "Existing Comic",
            fileName = "Existing.cbz",
            format = "CBZ",
            fileSizeBytes = 5000L,
            lastModifiedAt = 100L,
            pageCount = 20,
            currentPage = 7,
            lastReadAt = 2_000L
        )
        receiverDb.libraryDao().upsertBook(existingBook)

        val badFile = File(context.cacheDir, "corrupt_backup_test.json")
        badFile.writeText("{ this is truncated json...", Charsets.UTF_8)

        val receiverRepo = BackupSyncRepository(context, receiverDb, prefsStore, pendingStore)
        var failed = false
        try {
            receiverRepo.importFullBackupFromFile(
                file = badFile,
                expectedSha256 = "0000000000000000",
                expectedSizeBytes = badFile.length()
            )
        } catch (_: IOException) {
            failed = true
        } finally {
            badFile.delete()
        }

        assertTrue("Corrupt backup must fail verification", failed)
        val after = receiverDb.libraryDao().getBookOnce(existingBook.documentUri)
        assertNotNull(after)
        assertEquals(7, after!!.currentPage)
    }

    @Test
    fun fullBackupMergeKeepsMostRecentProgressAndRestoresUnmatchedBooksByNameAndSizeOnFolderRelink() = runBlocking {
        // Sender has two books:
        // 1) SharedComic.cbz (OLDER progress: page 3 at t=1000) -> Receiver already has NEWER progress (page 18 at t=9000)
        // 2) RelinkComic.cbz (page 14, custom panel, linked to guide) -> Receiver does NOT have this folder linked yet!
        val senderShared = ComicBookEntity(
            documentUri = "content://phoneA/SharedComic.cbz",
            folderUri = "content://phoneA",
            title = "Shared Comic",
            fileName = "SharedComic.cbz",
            format = "CBZ",
            fileSizeBytes = 888_000L,
            lastModifiedAt = 100L,
            pageCount = 30,
            currentPage = 3,
            lastReadAt = 1_000L
        )
        val senderRelink = ComicBookEntity(
            documentUri = "content://phoneA/folder1/RelinkComic.cbz",
            folderUri = "content://phoneA/folder1",
            title = "Saga #1",
            fileName = "RelinkComic.cbz",
            format = "CBZ",
            fileSizeBytes = 4_500_000L,
            lastModifiedAt = 200L,
            pageCount = 44,
            currentPage = 14,
            currentPanelIndex = 2,
            readingMode = ReadingMode.PANEL_BY_PANEL.name,
            comicType = ComicType.COMIC.name,
            lastReadAt = 8_000L,
            manualSeriesName = "Saga",
            scanPreset = ScanPreset.OLD_PAPER.name,
            scanContrast = 1.25f
        )
        senderDb.libraryDao().upsertBook(senderShared)
        senderDb.libraryDao().upsertBook(senderRelink)
        senderDb.libraryDao().upsertCustomPagePanels(
            CustomPagePanelsEntity(
                documentUri = senderRelink.documentUri,
                pageIndex = 5,
                panelsJson = "[{\"l\":0.0,\"t\":0.0,\"r\":1.0,\"b\":1.0}]",
                updatedAt = 8_100L
            )
        )

        val guideId = senderDb.collectionDao().insertGuide(
            ReadingGuideEntity(
                name = "Saga",
                publisher = "Image Comics",
                seriesName = "Saga",
                source = "COMIC_VINE",
                externalSeriesId = "cv-saga-1"
            )
        )
        val colId = senderDb.collectionDao().insertComic(
            CollectionComicEntity(
                title = "Saga #1",
                issueNumber = "1",
                issueSortOrder = 1.0,
                publisher = "Image Comics",
                seriesName = "Saga",
                status = CollectionStatus.LEYENDO.name,
                source = "COMIC_VINE",
                externalSeriesId = "cv-saga-1",
                externalIssueId = "cv-issue-1",
                description = "Alana and Marko escape Cleave.",
                startYear = "2012",
                linkedDocumentUri = senderRelink.documentUri
            )
        )
        val stepId = senderDb.collectionDao().insertStep(
            ReadingGuideStepEntity(
                guideId = guideId,
                sortOrder = 0,
                linkedComicId = colId,
                linkedDocumentUri = senderRelink.documentUri,
                title = "Saga #1",
                issueNumber = "1",
                publisher = "Image Comics",
                seriesName = "Saga",
                isReading = true
            )
        )
        senderDb.collectionDao().saveComicLinkTransaction(
            documentUri = senderRelink.documentUri,
            guideStepId = stepId,
            collectionComicId = colId,
            guideId = guideId,
            source = "COMIC_VINE",
            externalSeriesId = "cv-saga-1",
            externalIssueId = "cv-issue-1",
            issueNumber = "1",
            year = "2012",
            normalizedTitle = "saga",
            nowMs = 8_200L
        )

        // Receiver already has SharedComic.cbz with NEWER progress (page 18 at t=9000) under a DIFFERENT URI
        val receiverShared = ComicBookEntity(
            documentUri = "content://phoneB/different/dir/SharedComic.cbz",
            folderUri = "content://phoneB/different/dir",
            title = "Shared Comic",
            fileName = "SharedComic.cbz",
            format = "CBZ",
            fileSizeBytes = 888_000L,
            lastModifiedAt = 100L,
            pageCount = 30,
            currentPage = 18,
            lastReadAt = 9_000L
        )
        receiverDb.libraryDao().upsertBook(receiverShared)

        // Export from Sender & Import on Receiver
        val senderRepo = BackupSyncRepository(context, senderDb, prefsStore, pendingStore)
        val exported = senderRepo.exportFullBackupToTempFile()
        val receiverRepo = BackupSyncRepository(context, receiverDb, prefsStore, pendingStore)
        val summary = try {
            receiverRepo.importFullBackupFromFile(
                file = exported.file,
                expectedSha256 = exported.sha256,
                expectedSizeBytes = exported.sizeBytes
            )
        } finally {
            exported.file.delete()
        }

        // Verify local safety backup was created before import
        assertTrue("Safety backup must exist before import", summary.safetyBackupFile.exists())
        assertEquals(1, summary.mergedLocalBooksCount)
        assertEquals(1, summary.pendingBooksForRelinkCount)

        // Receiver's NEWER progress on SharedComic.cbz must be preserved (NOT overwritten by older page 3)
        val mergedShared = receiverDb.libraryDao().getBookOnce(receiverShared.documentUri)!!
        assertEquals(18, mergedShared.currentPage)
        assertEquals(9_000L, mergedShared.lastReadAt)

        // Now user re-links folder on Receiver phone -> RelinkComic.cbz scanned under a completely different path
        val newlyScannedBook = ComicBookEntity(
            documentUri = "content://phoneB/SDCard/Comics/RelinkComic.cbz",
            folderUri = "content://phoneB/SDCard/Comics",
            title = "RelinkComic",
            fileName = "RelinkComic.cbz",
            format = "CBZ",
            fileSizeBytes = 4_500_000L,
            lastModifiedAt = 999L,
            pageCount = 0,
            currentPage = 0,
            lastReadAt = 0L
        )
        receiverDb.libraryDao().upsertBook(newlyScannedBook)

        val restoredCount = receiverRepo.applyPendingBackupToScannedBooks(listOf(newlyScannedBook))
        assertEquals(1, restoredCount)

        val restoredBook = receiverDb.libraryDao().getBookOnce(newlyScannedBook.documentUri)!!
        assertEquals(14, restoredBook.currentPage)
        assertEquals(2, restoredBook.currentPanelIndex)
        assertEquals("Saga", restoredBook.manualSeriesName)
        assertEquals(ScanPreset.OLD_PAPER.name, restoredBook.scanPreset)
        assertEquals(1.25f, restoredBook.scanContrast, 0.001f)

        val restoredPanels = receiverDb.libraryDao().getCustomPagePanelsForBook(newlyScannedBook.documentUri)
        assertEquals(1, restoredPanels.size)
        assertEquals(5, restoredPanels[0].pageIndex)

        val restoredLink = receiverDb.collectionDao().getComicLinkByDocumentUri(newlyScannedBook.documentUri)
        assertNotNull("Guide link must be restored when file matches by name + size", restoredLink)
        assertEquals("cv-issue-1", restoredLink!!.externalIssueId)
    }

    @Test
    fun singleComicDedupSkipsBinaryWhenAlreadyPresentAndSendsDeltaOnlyWhenMetadataExists() = runBlocking {
        // Setup sender book with guide + synopsis + updated progress
        val senderBook = ComicBookEntity(
            documentUri = "content://phoneA/Invincible_01.cbz",
            folderUri = "content://phoneA",
            title = "Invincible #1",
            fileName = "Invincible_01.cbz",
            format = "CBZ",
            fileSizeBytes = 9_000_000L,
            lastModifiedAt = 100L,
            pageCount = 28,
            currentPage = 21,
            lastReadAt = 20_000L
        )
        senderDb.libraryDao().upsertBook(senderBook)
        val sGuideId = senderDb.collectionDao().insertGuide(
            ReadingGuideEntity(name = "Invincible", publisher = "Image", seriesName = "Invincible", source = "COMIC_VINE", externalSeriesId = "cv-inv")
        )
        val sColId = senderDb.collectionDao().insertComic(
            CollectionComicEntity(
                title = "Invincible #1",
                issueNumber = "1",
                publisher = "Image",
                seriesName = "Invincible",
                status = CollectionStatus.LEYENDO.name,
                source = "COMIC_VINE",
                externalSeriesId = "cv-inv",
                externalIssueId = "cv-inv-1",
                description = "Updated synopsis from Comic Vine",
                startYear = "2003",
                linkedDocumentUri = senderBook.documentUri,
                updatedAt = 20_000L
            )
        )
        val sStepId = senderDb.collectionDao().insertStep(
            ReadingGuideStepEntity(
                guideId = sGuideId,
                sortOrder = 0,
                linkedComicId = sColId,
                linkedDocumentUri = senderBook.documentUri,
                title = "Invincible #1",
                issueNumber = "1",
                publisher = "Image",
                seriesName = "Invincible",
                isReading = true
            )
        )
        senderDb.collectionDao().saveComicLinkTransaction(
            documentUri = senderBook.documentUri,
            guideStepId = sStepId,
            collectionComicId = sColId,
            guideId = sGuideId,
            source = "COMIC_VINE",
            externalSeriesId = "cv-inv",
            externalIssueId = "cv-inv-1",
            issueNumber = "1",
            year = "2003",
            normalizedTitle = "invincible",
            nowMs = 20_000L
        )

        // Receiver ALREADY has Invincible_01.cbz (same name + size) AND already linked metadata (older progress & empty synopsis)
        val receiverBook = ComicBookEntity(
            documentUri = "content://phoneB/Comics/Invincible_01.cbz",
            folderUri = "content://phoneB/Comics",
            title = "Invincible #1",
            fileName = "Invincible_01.cbz",
            format = "CBZ",
            fileSizeBytes = 9_000_000L,
            lastModifiedAt = 100L,
            pageCount = 28,
            currentPage = 4,
            lastReadAt = 5_000L
        )
        receiverDb.libraryDao().upsertBook(receiverBook)
        val rGuideId = receiverDb.collectionDao().insertGuide(
            ReadingGuideEntity(name = "Invincible", publisher = "Image", seriesName = "Invincible", source = "COMIC_VINE", externalSeriesId = "cv-inv")
        )
        val rColId = receiverDb.collectionDao().insertComic(
            CollectionComicEntity(
                title = "Invincible #1",
                issueNumber = "1",
                publisher = "Image",
                seriesName = "Invincible",
                status = CollectionStatus.LO_QUIERO.name,
                source = "COMIC_VINE",
                externalSeriesId = "cv-inv",
                externalIssueId = "cv-inv-1",
                description = null,
                startYear = "2003",
                linkedDocumentUri = receiverBook.documentUri,
                updatedAt = 5_000L
            )
        )
        val rStepId = receiverDb.collectionDao().insertStep(
            ReadingGuideStepEntity(
                guideId = rGuideId,
                sortOrder = 0,
                linkedComicId = rColId,
                linkedDocumentUri = receiverBook.documentUri,
                title = "Invincible #1",
                issueNumber = "1",
                publisher = "Image",
                seriesName = "Invincible"
            )
        )
        receiverDb.collectionDao().saveComicLinkTransaction(
            documentUri = receiverBook.documentUri,
            guideStepId = rStepId,
            collectionComicId = rColId,
            guideId = rGuideId,
            source = "COMIC_VINE",
            externalSeriesId = "cv-inv",
            externalIssueId = "cv-inv-1",
            issueNumber = "1",
            year = "2003",
            normalizedTitle = "invincible",
            nowMs = 5_000L
        )

        val receiverRepo = BackupSyncRepository(context, receiverDb, prefsStore, pendingStore)
        val check = receiverRepo.checkLocalComicForIncomingOffer("Invincible_01.cbz", 9_000_000L)
        assertTrue("Receiver should detect existing file by name+size", check.alreadyHasFile)
        assertTrue("Receiver should detect existing linked metadata", check.alreadyHasMetadata)

        // Sender generates DELTA-ONLY JSON (no guide dump, no binary file)
        val senderRepo = BackupSyncRepository(context, senderDb, prefsStore, pendingStore)
        val deltaJson = senderRepo.exportSingleComicJsonToTempFile(senderBook, deltaOnly = true)
        try {
            val decoded = SyncBackupJsonCodec.decodeSingleComic(deltaJson.file.readText(Charsets.UTF_8))
            assertTrue(decoded.isDeltaOnly)
            assertEquals(null, decoded.guide) // Delta skips full series guide payload

            val result = receiverRepo.importSingleComicPackage(
                jsonFile = deltaJson.file,
                expectedJsonSha256 = deltaJson.sha256,
                receivedComicTempFile = null,
                expectedComicSha256 = null,
                destinationFolderTreeUri = null
            )

            assertFalse(result.fileWasTransferred)
            assertTrue(result.isDeltaOnly)
            assertEquals(receiverBook.documentUri, result.documentUri)

            val updatedBook = receiverDb.libraryDao().getBookOnce(receiverBook.documentUri)!!
            assertEquals(21, updatedBook.currentPage)

            val updatedCol = receiverDb.collectionDao().getComicById(rColId)!!
            assertEquals(CollectionStatus.LEYENDO.name, updatedCol.status)
            assertEquals("Updated synopsis from Comic Vine", updatedCol.description)
        } finally {
            deltaJson.file.delete()
        }
    }

    @Test
    fun permissionUtilsReturnsExactDeniedMessageAndAdvertisingNameWithPanelFlow() {
        assertEquals(
            "Turn on Bluetooth and Wi-Fi and grant Nearby Devices permission to send or receive.",
            NearbyPermissionUtils.PERMISSION_DENIED_MESSAGE
        )
        val name = NearbyPermissionUtils.buildAdvertisingDeviceName()
        assertTrue("Advertising name must contain PanelFlow", name.contains("PanelFlow"))
        val permsApi33 = NearbyPermissionUtils.requiredPermissions(Build.VERSION_CODES.TIRAMISU)
        assertTrue(permsApi33.contains(android.Manifest.permission.NEARBY_WIFI_DEVICES))
        assertTrue(permsApi33.contains(android.Manifest.permission.BLUETOOTH_ADVERTISE))
        assertTrue(permsApi33.contains(android.Manifest.permission.BLUETOOTH_CONNECT))
        assertTrue(permsApi33.contains(android.Manifest.permission.BLUETOOTH_SCAN))
    }

    @Test
    fun singleComicSyncIncludesReadingHistoryAndCountedPagesTodayWithoutDuplicatingOnResend() = runBlocking {
        val now = System.currentTimeMillis()
        val todayKey = ReadingStatsCalculator.formatDayKey(now)
        val todayYearMonth = ReadingStatsCalculator.formatYearMonth(now)

        val senderBook = ComicBookEntity(
            documentUri = "content://phoneA/comics/SpiderMan_01.cbz",
            folderUri = "content://phoneA/comics",
            title = "Spider-Man #1",
            fileName = "SpiderMan_01.cbz",
            format = "CBZ",
            fileSizeBytes = 15_000_000L,
            lastModifiedAt = now - 10_000L,
            pageCount = 200,
            currentPage = 150,
            lastReadAt = now
        )
        senderDb.libraryDao().upsertBook(senderBook)

        val receiverBook = ComicBookEntity(
            documentUri = "content://phoneB/library/SpiderMan_01.cbz",
            folderUri = "content://phoneB/library",
            title = "Spider-Man #1",
            fileName = "SpiderMan_01.cbz",
            format = "CBZ",
            fileSizeBytes = 15_000_000L,
            lastModifiedAt = now - 20_000L,
            pageCount = 200,
            currentPage = 2,
            lastReadAt = now - 100_000L
        )
        receiverDb.libraryDao().upsertBook(receiverBook)

        // Phone A records 10 pages today with 300_000L ms reading time
        for (pageIdx in 140..149) {
            senderDb.readingStatsDao().recordReadingActivity(
                documentUri = senderBook.documentUri,
                title = senderBook.title,
                seriesName = "Spider-Man",
                totalPages = 200,
                deltaPagesRead = 1,
                deltaTimeMs = if (pageIdx == 140) 300_000L else 0L,
                reachedLastPage = false,
                eventTimestampMs = now,
                dayKey = todayKey,
                yearMonth = todayYearMonth,
                countedPageIndex = pageIdx
            )
        }

        val senderRepo = BackupSyncRepository(context, senderDb, prefsStore, pendingStore)
        val receiverRepo = BackupSyncRepository(context, receiverDb, prefsStore, pendingStore)

        // First send (deltaOnly = true, file already on Phone B -> no binary file)
        val firstExport = senderRepo.exportSingleComicJsonToTempFile(senderBook, deltaOnly = true)
        try {
            val decoded = SyncBackupJsonCodec.decodeSingleComic(firstExport.file.readText(Charsets.UTF_8))
            assertTrue(decoded.isDeltaOnly)
            assertNotNull(decoded.readingHistory)
            assertEquals(10, decoded.countedPagesToday.size)

            val importResult = receiverRepo.importSingleComicPackage(
                jsonFile = firstExport.file,
                expectedJsonSha256 = firstExport.sha256,
                receivedComicTempFile = null,
                expectedComicSha256 = null,
                destinationFolderTreeUri = null
            )
            assertFalse(importResult.fileWasTransferred)
            assertEquals(receiverBook.documentUri, importResult.documentUri)
        } finally {
            firstExport.file.delete()
        }

        val todayStatsAfterFirst = receiverDb.readingStatsDao().getDailyStats(todayKey)
        assertNotNull(todayStatsAfterFirst)
        assertEquals(10, todayStatsAfterFirst!!.pagesRead)
        assertEquals(300_000L, todayStatsAfterFirst.readingTimeMs)

        val receiverHistoryAfterFirst = receiverDb.readingStatsDao().getHistoryForBook(receiverBook.documentUri)
        assertNotNull(receiverHistoryAfterFirst)
        assertEquals(10, receiverHistoryAfterFirst!!.pagesRead)
        assertEquals(300_000L, receiverHistoryAfterFirst.readingTimeMs)
        assertEquals(null, receiverDb.readingStatsDao().getHistoryForBook(senderBook.documentUri))
        assertEquals(150, receiverDb.libraryDao().getBookOnce(receiverBook.documentUri)!!.currentPage)

        // Second send same day without changes (deltaOnly = false) -> MUST NOT duplicate pages or reading time
        val secondExport = senderRepo.exportSingleComicJsonToTempFile(senderBook, deltaOnly = false)
        try {
            receiverRepo.importSingleComicPackage(
                jsonFile = secondExport.file,
                expectedJsonSha256 = secondExport.sha256,
                receivedComicTempFile = null,
                expectedComicSha256 = null,
                destinationFolderTreeUri = null
            )
        } finally {
            secondExport.file.delete()
        }

        val todayStatsAfterSecond = receiverDb.readingStatsDao().getDailyStats(todayKey)!!
        assertEquals(10, todayStatsAfterSecond.pagesRead)
        assertEquals(300_000L, todayStatsAfterSecond.readingTimeMs)
        val receiverHistoryAfterSecond = receiverDb.readingStatsDao().getHistoryForBook(receiverBook.documentUri)!!
        assertEquals(10, receiverHistoryAfterSecond.pagesRead)
        assertEquals(300_000L, receiverHistoryAfterSecond.readingTimeMs)

        // Phone A reads 2 more new pages and finishes the comic, then sends again
        val finishedAtMs = now + 5_000L
        val updatedSenderBook = senderBook.copy(currentPage = 199, lastReadAt = finishedAtMs)
        senderDb.libraryDao().upsertBook(updatedSenderBook)
        for (pageIdx in 150..151) {
            senderDb.readingStatsDao().recordReadingActivity(
                documentUri = senderBook.documentUri,
                title = senderBook.title,
                seriesName = "Spider-Man",
                totalPages = 200,
                deltaPagesRead = 1,
                deltaTimeMs = 60_000L,
                reachedLastPage = (pageIdx == 151),
                eventTimestampMs = finishedAtMs,
                dayKey = todayKey,
                yearMonth = todayYearMonth,
                countedPageIndex = pageIdx
            )
        }

        val thirdExport = senderRepo.exportSingleComicJsonToTempFile(updatedSenderBook, deltaOnly = true)
        try {
            receiverRepo.importSingleComicPackage(
                jsonFile = thirdExport.file,
                expectedJsonSha256 = thirdExport.sha256,
                receivedComicTempFile = null,
                expectedComicSha256 = null,
                destinationFolderTreeUri = null
            )
        } finally {
            thirdExport.file.delete()
        }

        // Only 2 new pages added to dailyStats (10 + 2 = 12), time is NOT double-added because localHistory existed
        val todayStatsAfterThird = receiverDb.readingStatsDao().getDailyStats(todayKey)!!
        assertEquals(12, todayStatsAfterThird.pagesRead)
        assertEquals(300_000L, todayStatsAfterThird.readingTimeMs)

        val receiverHistoryAfterThird = receiverDb.readingStatsDao().getHistoryForBook(receiverBook.documentUri)!!
        assertEquals(12, receiverHistoryAfterThird.pagesRead)
        assertEquals(420_000L, receiverHistoryAfterThird.readingTimeMs)
        assertTrue(receiverHistoryAfterThird.isFinished)
        assertEquals(finishedAtMs, receiverHistoryAfterThird.finishedAt)

        val summary = ReadingStatsCalculator.computeSummary(
            history = receiverDb.readingStatsDao().getAllHistoryOnce(),
            dailyStats = receiverDb.readingStatsDao().getAllDailyStatsOnce(),
            nowMs = finishedAtMs
        )
        assertEquals(1, summary.thisMonth.finishedComics)
        assertEquals(12, summary.today.pagesRead)
    }

    @Test
    fun singleComicMergeKeepsEarliestNonNullFinishedAtAndMaxTotals() = runBlocking {
        val now = System.currentTimeMillis()
        val earlierFinish = now - 86_400_000L
        val laterFinish = now

        val senderBook = ComicBookEntity(
            documentUri = "content://phoneA/XMen_01.cbz",
            folderUri = "content://phoneA",
            title = "X-Men #1",
            fileName = "XMen_01.cbz",
            format = "CBZ",
            fileSizeBytes = 7_500_000L,
            lastModifiedAt = now,
            pageCount = 30,
            currentPage = 29,
            lastReadAt = now
        )
        senderDb.libraryDao().upsertBook(senderBook)
        senderDb.readingStatsDao().upsertHistory(
            ReadingHistoryEntity(
                documentUri = senderBook.documentUri,
                title = "X-Men #1",
                seriesName = "X-Men",
                totalPages = 30,
                pagesRead = 15,
                readingTimeMs = 400_000L,
                lastReadAt = laterFinish,
                finishedAt = laterFinish,
                isFinished = true,
                updatedAt = laterFinish
            )
        )

        val receiverBook = ComicBookEntity(
            documentUri = "content://phoneB/XMen_01.cbz",
            folderUri = "content://phoneB",
            title = "X-Men #1",
            fileName = "XMen_01.cbz",
            format = "CBZ",
            fileSizeBytes = 7_500_000L,
            lastModifiedAt = earlierFinish,
            pageCount = 30,
            currentPage = 29,
            lastReadAt = earlierFinish
        )
        receiverDb.libraryDao().upsertBook(receiverBook)
        receiverDb.readingStatsDao().upsertHistory(
            ReadingHistoryEntity(
                documentUri = receiverBook.documentUri,
                title = "X-Men #1",
                seriesName = "X-Men",
                totalPages = 30,
                pagesRead = 25,
                readingTimeMs = 200_000L,
                lastReadAt = earlierFinish,
                finishedAt = earlierFinish,
                isFinished = true,
                updatedAt = earlierFinish
            )
        )

        val senderRepo = BackupSyncRepository(context, senderDb, prefsStore, pendingStore)
        val receiverRepo = BackupSyncRepository(context, receiverDb, prefsStore, pendingStore)
        val exported = senderRepo.exportSingleComicJsonToTempFile(senderBook, deltaOnly = true)
        try {
            receiverRepo.importSingleComicPackage(
                jsonFile = exported.file,
                expectedJsonSha256 = exported.sha256,
                receivedComicTempFile = null,
                expectedComicSha256 = null,
                destinationFolderTreeUri = null
            )
        } finally {
            exported.file.delete()
        }

        val mergedHistory = receiverDb.readingStatsDao().getHistoryForBook(receiverBook.documentUri)!!
        assertEquals(25, mergedHistory.pagesRead)
        assertEquals(400_000L, mergedHistory.readingTimeMs)
        assertEquals(laterFinish, mergedHistory.lastReadAt)
        assertTrue(mergedHistory.isFinished)
        assertEquals(earlierFinish, mergedHistory.finishedAt)
    }
}
