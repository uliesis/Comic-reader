package com.example

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.local.BookPageIndexEntity
import com.example.data.local.ComicBookEntity
import com.example.data.local.CustomPagePanelsEntity
import com.example.data.local.DetectedPagePanelsEntity
import com.example.data.repository.LibraryRepository
import com.example.model.ComicType
import com.example.model.NormalizedRect
import com.example.model.PageIndexEntry
import com.example.model.ReadingMode
import com.example.model.ScanEnhancementUtils
import com.example.model.ScanPreset
import com.example.ui.library.LibraryDisplayItem
import com.example.ui.library.LibraryFilter
import com.example.ui.library.LibrarySortOrder
import com.example.ui.library.LibraryStatusFilter
import com.example.ui.library.buildLibrarySeriesResult
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ScanEnhancementAndMultiDeleteTest {

    @Test
    fun `scan contrast sanitizes to 0_80 to 1_40 in 0_05 steps`() {
        assertEquals(1.00f, ScanEnhancementUtils.sanitizeContrast(Float.NaN), 0.0001f)
        assertEquals(0.80f, ScanEnhancementUtils.sanitizeContrast(0.20f), 0.0001f)
        assertEquals(1.40f, ScanEnhancementUtils.sanitizeContrast(2.50f), 0.0001f)
        assertEquals(1.15f, ScanEnhancementUtils.sanitizeContrast(1.14f), 0.0001f)
        assertEquals(0.95f, ScanEnhancementUtils.sanitizeContrast(0.96f), 0.0001f)
        assertTrue(ScanEnhancementUtils.isIdentity(ScanPreset.ORIGINAL, 1.00f))
        assertFalse(ScanEnhancementUtils.isIdentity(ScanPreset.ORIGINAL, 1.05f))
        assertFalse(ScanEnhancementUtils.isIdentity(ScanPreset.CLEAN, 1.00f))
        assertFalse(ScanEnhancementUtils.isIdentity(ScanPreset.OLD_PAPER, 1.00f))
    }

    @Test
    fun `scan enhancement color matrix is identity for Original 1_00 and configured for presets`() {
        val originalMatrix = ScanEnhancementUtils.createColorMatrix(ScanPreset.ORIGINAL, 1.00f)
        assertEquals(1.0f, originalMatrix.array[0], 0.001f)
        assertEquals(0.0f, originalMatrix.array[4], 0.001f)

        val customContrastMatrix = ScanEnhancementUtils.createColorMatrix(ScanPreset.ORIGINAL, 1.25f)
        assertEquals(1.25f, customContrastMatrix.array[0], 0.001f)
        assertEquals(1.25f, customContrastMatrix.array[6], 0.001f)
        assertEquals(1.25f, customContrastMatrix.array[12], 0.001f)

        val cleanMatrix = ScanEnhancementUtils.createColorMatrix(ScanPreset.CLEAN, 1.00f)
        assertTrue(cleanMatrix.array[0] > 1.0f)

        val oldPaperMatrix = ScanEnhancementUtils.createColorMatrix(ScanPreset.OLD_PAPER, 1.00f)
        val arr = oldPaperMatrix.array
        // Old paper boosts blue gain relative to red/green to neutralize yellow paper cast
        assertTrue(arr[12] > arr[0])
    }

    @Test
    fun `applySubtleSharpen preserves original bitmap and enhances edge contrast`() {
        val src = Bitmap.createBitmap(16, 16, Bitmap.Config.ARGB_8888)
        for (y in 0 until 16) {
            for (x in 0 until 16) {
                val gray = if (x < 8) 90 else 170
                src.setPixel(x, y, Color.rgb(gray, gray, gray))
            }
        }
        val sharpened = ScanEnhancementUtils.applySubtleSharpen(src, amount = 0.25f)
        assertNotNull(sharpened)
        assertFalse(src.isRecycled)
        assertFalse(sharpened!!.isRecycled)
        // Edge pixels on the darker side get darker and lighter side get brighter
        assertTrue(Color.red(sharpened.getPixel(7, 8)) < Color.red(src.getPixel(7, 8)))
        assertTrue(Color.red(sharpened.getPixel(8, 8)) > Color.red(src.getPixel(8, 8)))
        src.recycle()
        sharpened.recycle()
    }

    @Test
    fun `per-comic scan settings persist independently per book in Room`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val dao = db.libraryDao()

        val b1 = ComicBookEntity(
            documentUri = "file:///comic1.cbz",
            folderUri = "folder://1",
            title = "Comic 1",
            fileName = "comic1.cbz",
            format = "CBZ",
            fileSizeBytes = 100L,
            pageCount = 10
        )
        val b2 = b1.copy(documentUri = "file:///comic2.cbz", title = "Comic 2", fileName = "comic2.cbz")
        dao.upsertBooks(listOf(b1, b2))

        dao.updateBookSettings(
            documentUri = b1.documentUri,
            readingMode = ReadingMode.PANEL_BY_PANEL.name,
            comicType = ComicType.MANGA.name,
            scanPreset = ScanPreset.OLD_PAPER.name,
            scanContrast = 1.20f
        )

        val updated1 = dao.getBookOnce(b1.documentUri)!!
        val untouched2 = dao.getBookOnce(b2.documentUri)!!

        assertEquals(ScanPreset.OLD_PAPER, updated1.scanPresetEnum())
        assertEquals(1.20f, updated1.scanContrast, 0.001f)
        assertEquals(ScanPreset.ORIGINAL, untouched2.scanPresetEnum())
        assertEquals(1.00f, untouched2.scanContrast, 0.001f)

        db.close()
    }

    @Test
    fun `multi-delete removes files, progress, caches, and updates series counters without deleting remaining books`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = AppDatabase.getInstance(context)
        val dao = db.libraryDao()
        val repo = LibraryRepository(context)

        val tempDir = File(context.cacheDir, "multi_delete_test_${System.nanoTime()}").apply { mkdirs() }
        val file1 = File(tempDir, "Batman 01.cbz").apply { writeBytes(byteArrayOf(1, 2, 3)) }
        val file2 = File(tempDir, "Batman 02.cbz").apply { writeBytes(byteArrayOf(4, 5, 6)) }
        val file3 = File(tempDir, "Batman 03.cbz").apply { writeBytes(byteArrayOf(7, 8, 9)) }
        val cover1 = File(tempDir, "cover1.jpg").apply { writeBytes(byteArrayOf(10)) }
        val cover2 = File(tempDir, "cover2.jpg").apply { writeBytes(byteArrayOf(11)) }
        val cover3 = File(tempDir, "cover3.jpg").apply { writeBytes(byteArrayOf(12)) }

        try {
            val uri1 = Uri.fromFile(file1).toString()
            val uri2 = Uri.fromFile(file2).toString()
            val uri3 = Uri.fromFile(file3).toString()

            val b1 = ComicBookEntity(
                documentUri = uri1,
                folderUri = "folder://test",
                title = "Batman 01",
                fileName = "Batman 01.cbz",
                format = "CBZ",
                fileSizeBytes = 3L,
                pageCount = 20,
                currentPage = 10,
                lastReadAt = 1000L,
                coverPath = cover1.absolutePath
            )
            val b2 = b1.copy(
                documentUri = uri2,
                title = "Batman 02",
                fileName = "Batman 02.cbz",
                currentPage = 19,
                lastReadAt = 2000L,
                coverPath = cover2.absolutePath
            )
            val b3 = b1.copy(
                documentUri = uri3,
                title = "Batman 03",
                fileName = "Batman 03.cbz",
                currentPage = 5,
                lastReadAt = 3000L,
                coverPath = cover3.absolutePath
            )

            dao.upsertBooks(listOf(b1, b2, b3))
            dao.upsertBookPageIndex(
                BookPageIndexEntity(
                    documentUri = uri1,
                    fileSizeBytes = 3L,
                    lastModifiedAt = 0L,
                    format = "CBZ",
                    entriesJson = BookPageIndexEntity.encodeEntriesJson(
                        listOf(PageIndexEntry("01.jpg", 10L, 0))
                    ),
                    updatedAt = 1L
                )
            )
            dao.upsertCustomPagePanels(
                CustomPagePanelsEntity(
                    documentUri = uri1,
                    pageIndex = 0,
                    panelsJson = CustomPagePanelsEntity.encodeCustomPanelsJson(
                        listOf(NormalizedRect(0f, 0f, 1f, 1f))
                    )
                )
            )
            dao.upsertDetectedPagePanels(
                DetectedPagePanelsEntity(
                    documentUri = uri1,
                    pageIndex = 0,
                    fileSizeBytes = 3L,
                    lastModifiedAt = 0L,
                    panelsJson = CustomPagePanelsEntity.encodeCustomPanelsJson(
                        listOf(NormalizedRect(0f, 0f, 1f, 1f))
                    ),
                    updatedAt = 1L
                )
            )

            // Delete b1 from the 3-book Batman series
            val result = repo.deleteBooks(listOf(b1), deleteFromDevice = true)
            assertEquals(1, result.deletedCount)
            assertEquals(0, result.failedCount)

            assertFalse("Deleted comic file should be removed from device", file1.exists())
            assertFalse("Deleted comic cover cache should be removed", cover1.exists())
            assertNull(dao.getBookOnce(uri1))
            assertNull(dao.getBookPageIndex(uri1))
            assertNull(dao.getCustomPagePanels(uri1, 0))
            assertNull(dao.getDetectedPagePanels(uri1, 0))

            // Remaining 2 books in the series are untouched and keep their files & progress
            assertTrue(file2.exists())
            assertTrue(file3.exists())
            val remaining2 = dao.getBookOnce(uri2)
            val remaining3 = dao.getBookOnce(uri3)
            assertNotNull(remaining2)
            assertNotNull(remaining3)
            assertEquals(19, remaining2!!.currentPage)
            assertEquals(5, remaining3!!.currentPage)

            val grouping = buildLibrarySeriesResult(
                books = listOf(remaining2, remaining3),
                query = "",
                typeFilter = LibraryFilter.ALL,
                statusFilter = LibraryStatusFilter.ALL,
                sortOrder = LibrarySortOrder.TITLE,
                selectedSeriesKey = "batman"
            )
            val selected = grouping.selectedSeries
            assertNotNull(selected)
            assertEquals(2, selected!!.totalCount)
            assertEquals(1, selected.finishedCount)
            assertEquals(1, grouping.gridItems.filterIsInstance<LibraryDisplayItem.SeriesFolderItem>().size)

            // Clean up DB rows for test isolation
            dao.deleteBooksAndCachesBatch(listOf(uri2, uri3))
        } finally {
            tempDir.deleteRecursively()
        }
    }
}
