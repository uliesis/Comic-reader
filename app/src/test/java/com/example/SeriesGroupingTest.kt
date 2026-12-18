package com.example

import android.content.Context
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.example.data.library.SeriesNameParser
import com.example.data.local.AppDatabase
import com.example.data.local.ComicBookEntity
import com.example.ui.library.LibraryDisplayItem
import com.example.ui.library.LibraryFilter
import com.example.ui.library.LibrarySortOrder
import com.example.ui.library.LibraryStatusFilter
import com.example.ui.library.buildLibrarySeriesResult
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SeriesGroupingTest {

    private fun book(
        uri: String,
        fileName: String,
        title: String = fileName.substringBeforeLast('.'),
        folderUri: String = "folder://1",
        pageCount: Int = 20,
        currentPage: Int = 0,
        lastReadAt: Long = 0L,
        manualSeriesName: String? = null,
        seriesExcluded: Boolean = false
    ): ComicBookEntity = ComicBookEntity(
        documentUri = uri,
        folderUri = folderUri,
        title = title,
        fileName = fileName,
        format = "CBZ",
        fileSizeBytes = 1024L,
        pageCount = pageCount,
        currentPage = currentPage,
        lastReadAt = lastReadAt,
        manualSeriesName = manualSeriesName,
        seriesExcluded = seriesExcluded
    )

    @Test
    fun `batman padded numbers group together in numeric order`() {
        val b2 = book("u2", "Batman 002.cbz")
        val b1 = book("u1", "Batman 001.cbz")

        val result = buildLibrarySeriesResult(
            books = listOf(b2, b1),
            query = "",
            typeFilter = LibraryFilter.ALL,
            statusFilter = LibraryStatusFilter.ALL,
            sortOrder = LibrarySortOrder.TITLE
        )

        assertEquals(1, result.gridItems.size)
        val folder = result.gridItems.first() as LibraryDisplayItem.SeriesFolderItem
        assertEquals("Batman", folder.displayName)
        assertEquals(listOf("u1", "u2"), folder.books.map { it.documentUri })
    }

    @Test
    fun `year in parentheses is never treated as issue number`() {
        val parsedWithIssue = SeriesNameParser.parse("Batman #1 (2020).cbz")
        assertEquals("batman", parsedWithIssue.seriesKey)
        assertEquals(1.0, parsedWithIssue.issueNumber!!, 0.0001)

        val parsedWithoutIssue = SeriesNameParser.parse("Batman (2020).cbz")
        assertEquals("batman", parsedWithoutIssue.seriesKey)
        assertNull(parsedWithoutIssue.issueNumber)

        val issue2 = SeriesNameParser.parse("Batman #2 (2020) [ScanGroup].cbr")
        assertEquals("batman", issue2.seriesKey)
        assertEquals(2.0, issue2.issueNumber!!, 0.0001)
    }

    @Test
    fun `naruto v01 and v02 group together in order`() {
        val v2 = book("n2", "Naruto v02 [Digital].cbz")
        val v1 = book("n1", "Naruto v01 [Digital].cbz")
        val v3 = book("n3", "Naruto Vol. 3.cbz")

        val result = buildLibrarySeriesResult(
            books = listOf(v3, v2, v1),
            query = "",
            typeFilter = LibraryFilter.ALL,
            statusFilter = LibraryStatusFilter.ALL,
            sortOrder = LibrarySortOrder.TITLE
        )

        assertEquals(1, result.gridItems.size)
        val folder = result.gridItems.first() as LibraryDisplayItem.SeriesFolderItem
        assertEquals(listOf("n1", "n2", "n3"), folder.books.map { it.documentUri })
    }

    @Test
    fun `one piece chapter 1050 and 1051 group together in order`() {
        val ch1051 = book("op2", "One Piece Chapter 1051.cbz")
        val ch1050 = book("op1", "One Piece Chapter 1050.cbz")

        val result = buildLibrarySeriesResult(
            books = listOf(ch1051, ch1050),
            query = "",
            typeFilter = LibraryFilter.ALL,
            statusFilter = LibraryStatusFilter.ALL,
            sortOrder = LibrarySortOrder.TITLE
        )

        assertEquals(1, result.gridItems.size)
        val folder = result.gridItems.first() as LibraryDisplayItem.SeriesFolderItem
        assertEquals("One Piece", folder.displayName)
        assertEquals(listOf("op1", "op2"), folder.books.map { it.documentUri })
    }

    @Test
    fun `decimal issue 12_5 sorts between 12 and 13`() {
        val i13 = book("s13", "Serie 13.cbz")
        val i12 = book("s12", "Serie 12.cbz")
        val i125 = book("s125", "Serie 12.5.cbz")

        val result = buildLibrarySeriesResult(
            books = listOf(i13, i12, i125),
            query = "",
            typeFilter = LibraryFilter.ALL,
            statusFilter = LibraryStatusFilter.ALL,
            sortOrder = LibrarySortOrder.TITLE
        )

        assertEquals(1, result.gridItems.size)
        val folder = result.gridItems.first() as LibraryDisplayItem.SeriesFolderItem
        assertEquals(listOf("s12", "s125", "s13"), folder.books.map { it.documentUri })
    }

    @Test
    fun `two distinct series do not merge and accents punctuation brackets normalize properly`() {
        val akira1 = book("a1", "Ákira #1 [Scan].cbz")
        val akira2 = book("a2", "Akira: #2 (1988).cbz")
        val monster1 = book("m1", "Monster Vol. 1.cbz")
        val monster2 = book("m2", "Monster Vol. 2.cbz")
        val standalone = book("s1", "Watchmen.cbz")

        val result = buildLibrarySeriesResult(
            books = listOf(akira2, monster2, standalone, akira1, monster1),
            query = "",
            typeFilter = LibraryFilter.ALL,
            statusFilter = LibraryStatusFilter.ALL,
            sortOrder = LibrarySortOrder.TITLE
        )

        // 2 SeriesFolderItems (Akira, Monster) + 1 BookItem (Watchmen)
        assertEquals(3, result.gridItems.size)
        val folders = result.gridItems.filterIsInstance<LibraryDisplayItem.SeriesFolderItem>()
        val books = result.gridItems.filterIsInstance<LibraryDisplayItem.BookItem>()
        assertEquals(2, folders.size)
        assertEquals(1, books.size)
        assertEquals(listOf("a1", "a2"), folders.first { it.seriesKey == "akira" }.books.map { it.documentUri })
        assertEquals(listOf("m1", "m2"), folders.first { it.seriesKey == "monster" }.books.map { it.documentUri })
        assertEquals("s1", books.first().book.documentUri)
    }

    @Test
    fun `same series across multiple folders groups together and picks first unfinished cover`() {
        val f1Finished = book("b1", "Batman 001.cbz", folderUri = "folder://a", pageCount = 20, currentPage = 19, lastReadAt = 100L)
        val f2InProgress = book("b2", "Batman 002.cbz", folderUri = "folder://b", pageCount = 20, currentPage = 5, lastReadAt = 200L)
        val f3Unread = book("b3", "Batman 003.cbz", folderUri = "folder://a", pageCount = 20, currentPage = 0, lastReadAt = 0L)

        val result = buildLibrarySeriesResult(
            books = listOf(f3Unread, f1Finished, f2InProgress),
            query = "",
            typeFilter = LibraryFilter.ALL,
            statusFilter = LibraryStatusFilter.ALL,
            sortOrder = LibrarySortOrder.TITLE
        )

        val folder = result.gridItems.single() as LibraryDisplayItem.SeriesFolderItem
        assertEquals(3, folder.totalCount)
        assertEquals(1, folder.finishedCount)
        assertEquals("b2", folder.coverBook.documentUri)
        assertTrue(folder.progressFraction > 0.35f && folder.progressFraction < 0.50f)

        // Search by an inner issue filename matches its series folder
        val issueSearch = buildLibrarySeriesResult(
            books = listOf(f3Unread, f1Finished, f2InProgress),
            query = "003",
            typeFilter = LibraryFilter.ALL,
            statusFilter = LibraryStatusFilter.ALL,
            sortOrder = LibrarySortOrder.TITLE
        )
        assertEquals(1, issueSearch.gridItems.size)
        assertEquals("batman", (issueSearch.gridItems.single() as LibraryDisplayItem.SeriesFolderItem).seriesKey)
    }

    @Test
    fun `manual series override and exclusion take precedence over auto detection and persist in Room`() = runBlocking {
        val b1 = book("u1", "Batman 001.cbz")
        val b2 = book("u2", "Batman 002.cbz")
        val b3 = book("u3", "Random Standalone.cbz")

        // Move u3 into Batman manually, exclude u1 from series
        val modified = listOf(
            b1.copy(seriesExcluded = true),
            b2,
            b3.copy(manualSeriesName = "Batman")
        )
        val grouped = buildLibrarySeriesResult(
            books = modified,
            query = "",
            typeFilter = LibraryFilter.ALL,
            statusFilter = LibraryStatusFilter.ALL,
            sortOrder = LibrarySortOrder.TITLE
        )

        assertEquals(2, grouped.gridItems.size)
        val folder = grouped.gridItems.filterIsInstance<LibraryDisplayItem.SeriesFolderItem>().single()
        val standalone = grouped.gridItems.filterIsInstance<LibraryDisplayItem.BookItem>().single()
        assertEquals("u1", standalone.book.documentUri)
        assertEquals(setOf("u2", "u3"), folder.books.map { it.documentUri }.toSet())

        // Verify Room persistence + reset
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val dao = db.libraryDao()
        dao.upsertBooks(listOf(b1, b2, b3))
        dao.updateBookManualSeries("u1", manualSeriesName = null, seriesExcluded = true)
        dao.updateBookManualSeries("u3", manualSeriesName = "Batman", seriesExcluded = false)

        val stored1 = dao.getBookOnce("u1")!!
        val stored3 = dao.getBookOnce("u3")!!
        assertTrue(stored1.seriesExcluded)
        assertNull(stored1.manualSeriesName)
        assertEquals("Batman", stored3.manualSeriesName)
        assertFalse(stored3.seriesExcluded)

        dao.resetAllManualSeriesOverrides()
        val reset1 = dao.getBookOnce("u1")!!
        val reset3 = dao.getBookOnce("u3")!!
        assertFalse(reset1.seriesExcluded)
        assertNull(reset3.manualSeriesName)
        db.close()
        Unit
    }

    @Test
    fun `room migration 4 to 5 preserves existing books and progress while adding series columns`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = "migration_test_4_5.db"
        context.deleteDatabase(dbName)

        // Create v4 schema manually
        val helper = FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(dbName)
                .callback(object : SupportSQLiteOpenHelper.Callback(4) {
                    override fun onCreate(db: SupportSQLiteDatabase) {
                        db.execSQL(
                            """
                            CREATE TABLE IF NOT EXISTS `linked_folders` (
                                `treeUri` TEXT NOT NULL PRIMARY KEY,
                                `displayName` TEXT NOT NULL,
                                `addedAt` INTEGER NOT NULL,
                                `lastScannedAt` INTEGER NOT NULL,
                                `fileCount` INTEGER NOT NULL
                            )
                            """.trimIndent()
                        )
                        db.execSQL(
                            """
                            CREATE TABLE IF NOT EXISTS `comic_books` (
                                `documentUri` TEXT NOT NULL PRIMARY KEY,
                                `folderUri` TEXT NOT NULL,
                                `title` TEXT NOT NULL,
                                `fileName` TEXT NOT NULL,
                                `format` TEXT NOT NULL,
                                `fileSizeBytes` INTEGER NOT NULL,
                                `lastModifiedAt` INTEGER NOT NULL,
                                `pageCount` INTEGER NOT NULL,
                                `currentPage` INTEGER NOT NULL,
                                `currentPanelIndex` INTEGER NOT NULL,
                                `readingMode` TEXT NOT NULL,
                                `comicType` TEXT NOT NULL,
                                `coverPath` TEXT,
                                `hasCustomCover` INTEGER NOT NULL,
                                `lastReadAt` INTEGER NOT NULL,
                                `addedAt` INTEGER NOT NULL
                            )
                            """.trimIndent()
                        )
                        db.execSQL(
                            """
                            CREATE TABLE IF NOT EXISTS `custom_page_panels` (
                                `documentUri` TEXT NOT NULL,
                                `pageIndex` INTEGER NOT NULL,
                                `panelsJson` TEXT NOT NULL,
                                `updatedAt` INTEGER NOT NULL,
                                PRIMARY KEY(`documentUri`, `pageIndex`)
                            )
                            """.trimIndent()
                        )
                        db.execSQL(
                            """
                            CREATE TABLE IF NOT EXISTS `book_page_index` (
                                `documentUri` TEXT NOT NULL PRIMARY KEY,
                                `fileSizeBytes` INTEGER NOT NULL,
                                `lastModifiedAt` INTEGER NOT NULL,
                                `format` TEXT NOT NULL,
                                `entriesJson` TEXT NOT NULL,
                                `updatedAt` INTEGER NOT NULL
                            )
                            """.trimIndent()
                        )
                        db.execSQL(
                            """
                            CREATE TABLE IF NOT EXISTS `detected_page_panels` (
                                `documentUri` TEXT NOT NULL,
                                `pageIndex` INTEGER NOT NULL,
                                `fileSizeBytes` INTEGER NOT NULL,
                                `lastModifiedAt` INTEGER NOT NULL,
                                `panelsJson` TEXT NOT NULL,
                                `updatedAt` INTEGER NOT NULL,
                                PRIMARY KEY(`documentUri`, `pageIndex`)
                            )
                            """.trimIndent()
                        )
                        db.execSQL(
                            """
                            INSERT INTO `comic_books` VALUES (
                                'uri://saved', 'folder://1', 'Saga 01', 'Saga 01.cbz', 'CBZ',
                                4096, 1000, 42, 15, 2, 'FULL_PAGE', 'COMIC',
                                NULL, 0, 99999, 1000
                            )
                            """.trimIndent()
                        )
                    }

                    override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) {}
                })
                .build()
        )
        helper.writableDatabase.close()

        val migratedDb = Room.databaseBuilder(context, AppDatabase::class.java, dbName)
            .addMigrations(
                AppDatabase.MIGRATION_1_2,
                AppDatabase.MIGRATION_2_3,
                AppDatabase.MIGRATION_3_4,
                AppDatabase.MIGRATION_4_5,
                AppDatabase.MIGRATION_5_6,
                AppDatabase.MIGRATION_6_7,
                AppDatabase.MIGRATION_7_8,
                AppDatabase.MIGRATION_8_9,
                AppDatabase.MIGRATION_9_10,
                AppDatabase.MIGRATION_10_11,
                AppDatabase.MIGRATION_11_12,
                AppDatabase.MIGRATION_12_13,
                AppDatabase.MIGRATION_13_14,
                AppDatabase.MIGRATION_14_15
            )
            .allowMainThreadQueries()
            .build()

        runBlocking {
            val saved = migratedDb.libraryDao().getBookOnce("uri://saved")!!
            assertEquals("Saga 01", saved.title)
            assertEquals(15, saved.currentPage)
            assertEquals(42, saved.pageCount)
            assertNull(saved.manualSeriesName)
            assertFalse(saved.seriesExcluded)
            assertEquals("ORIGINAL", saved.scanPreset)
            assertEquals(1.0f, saved.scanContrast, 0.001f)
        }
        migratedDb.close()
        context.deleteDatabase(dbName)
    }
}
