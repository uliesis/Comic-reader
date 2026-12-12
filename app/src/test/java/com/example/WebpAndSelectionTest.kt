package com.example

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.archive.ComicArchiveReader
import com.example.data.library.SeriesNameParser
import com.example.data.local.AppDatabase
import com.example.data.local.ComicBookEntity
import com.example.model.ArchiveFormat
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
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class WebpAndSelectionTest {

    @Test
    fun `isAnimatedWebP detects VP8X animation flag and ANIM chunk`() {
        val animatedVp8x = ByteArray(24).apply {
            "RIFF".toByteArray().copyInto(this, 0)
            "WEBP".toByteArray().copyInto(this, 8)
            "VP8X".toByteArray().copyInto(this, 12)
            this[20] = 0x02 // animation bit
        }
        assertTrue(ComicArchiveReader.isAnimatedWebP(animatedVp8x))

        val animatedAnimChunk = ByteArray(32).apply {
            "RIFF".toByteArray().copyInto(this, 0)
            "WEBP".toByteArray().copyInto(this, 8)
            "VP8X".toByteArray().copyInto(this, 12)
            "ANIM".toByteArray().copyInto(this, 24)
        }
        assertTrue(ComicArchiveReader.isAnimatedWebP(animatedAnimChunk))

        val staticVp8x = ByteArray(24).apply {
            "RIFF".toByteArray().copyInto(this, 0)
            "WEBP".toByteArray().copyInto(this, 8)
            "VP8X".toByteArray().copyInto(this, 12)
            this[20] = 0x10 // alpha bit only
        }
        assertFalse(ComicArchiveReader.isAnimatedWebP(staticVp8x))
        assertFalse(ComicArchiveReader.isAnimatedWebP(byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte())))
    }

    @Test
    fun `extractCoverThumbnailOnly decodes WEBP with dot-slash zip prefix and downscales to thumbnail`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val reader = ComicArchiveReader(context)
        val cbzFile = File(context.cacheDir, "test_webp_cover_${System.nanoTime()}.cbz")
        var extractedPath: String? = null

        try {
            val webpBytes = ByteArrayOutputStream().use { baos ->
                val bmp = Bitmap.createBitmap(800, 1200, Bitmap.Config.ARGB_8888)
                bmp.compress(Bitmap.CompressFormat.WEBP_LOSSY, 85, baos)
                bmp.recycle()
                baos.toByteArray()
            }

            ZipOutputStream(FileOutputStream(cbzFile)).use { zos ->
                zos.putNextEntry(ZipEntry("./001_cover.WEBP"))
                zos.write(webpBytes)
                zos.closeEntry()
            }

            val uri = Uri.fromFile(cbzFile).toString()
            val (coverPath, detectedFmt) = reader.extractCoverThumbnailOnly(
                documentUri = uri,
                hintFormat = ArchiveFormat.CBZ,
                fileSizeBytes = cbzFile.length(),
                lastModifiedAt = cbzFile.lastModified(),
                targetWidthPx = 260,
                targetHeightPx = 380
            )
            extractedPath = coverPath

            assertEquals(ArchiveFormat.CBZ, detectedFmt)
            assertNotNull("Expected WEBP cover to be extracted", extractedPath)
            assertTrue("Expected extracted cover file to be valid", reader.isValidCoverFile(extractedPath))

            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(extractedPath, bounds)
            assertTrue("Expected width <= 325px, got ${bounds.outWidth}", bounds.outWidth in 1..325)
            assertTrue("Expected height <= 475px, got ${bounds.outHeight}", bounds.outHeight in 1..475)
        } finally {
            cbzFile.delete()
            extractedPath?.let { File(it).delete() }
        }
    }

    @Test
    fun `extractCoverThumbnailOnly returns null gracefully on empty or truncated archives and detects missing cover files`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val reader = ComicArchiveReader(context)
        val emptyEntryCbz = File(context.cacheDir, "empty_webp_${System.nanoTime()}.cbz")
        val truncatedCbz = File(context.cacheDir, "truncated_${System.nanoTime()}.cbz")
        val emptyCover = File(context.cacheDir, "empty_cover_${System.nanoTime()}.jpg")

        try {
            ZipOutputStream(FileOutputStream(emptyEntryCbz)).use { zos ->
                zos.putNextEntry(ZipEntry("001.webp"))
                zos.closeEntry()
            }

            val (extractedEmpty, _) = reader.extractCoverThumbnailOnly(
                documentUri = Uri.fromFile(emptyEntryCbz).toString(),
                hintFormat = ArchiveFormat.CBZ,
                fileSizeBytes = emptyEntryCbz.length(),
                lastModifiedAt = emptyEntryCbz.lastModified(),
                targetWidthPx = 260,
                targetHeightPx = 380
            )
            assertNull("Empty webp entry should return null without throwing", extractedEmpty)

            truncatedCbz.writeText("PK\u0003\u0004TRUNCATED_CORRUPT_ARCHIVE")
            val (extractedTruncated, _) = reader.extractCoverThumbnailOnly(
                documentUri = Uri.fromFile(truncatedCbz).toString(),
                hintFormat = ArchiveFormat.CBZ,
                fileSizeBytes = truncatedCbz.length(),
                lastModifiedAt = truncatedCbz.lastModified(),
                targetWidthPx = 260,
                targetHeightPx = 380
            )
            assertNull("Truncated CBZ should return null without throwing", extractedTruncated)

            emptyCover.writeBytes(ByteArray(0))
            assertFalse(reader.isValidCoverFile(emptyCover.absolutePath))
            assertFalse(reader.isValidCoverFile(null))
            assertFalse(reader.isValidCoverFile(File(context.cacheDir, "nonexistent_cover.jpg").absolutePath))
        } finally {
            emptyEntryCbz.delete()
            truncatedCbz.delete()
            emptyCover.delete()
        }
    }

    @Test
    fun `normalizeForSearch filters series case-insensitively and accent-insensitively`() {
        val seriesTitles = listOf("Shingéki no Kyojin", "Crónica Cósmica", "Dragon Ball")
        val q1 = SeriesNameParser.normalizeForSearch("  SHINGEKI  ")
        val q2 = SeriesNameParser.normalizeForSearch("cronica cos")

        val match1 = seriesTitles.filter { SeriesNameParser.normalizeForSearch(it).contains(q1) }
        val match2 = seriesTitles.filter { SeriesNameParser.normalizeForSearch(it).contains(q2) }

        assertEquals(listOf("Shingéki no Kyojin"), match1)
        assertEquals(listOf("Crónica Cósmica"), match2)
    }

    @Test
    fun `batch DAO assignment and removal preserve progress, custom covers, and existing manual series`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val dao = db.libraryDao()

        val existingManual = ComicBookEntity(
            documentUri = "uri://existing",
            folderUri = "folder://1",
            title = "Existing Volume",
            fileName = "Other 01.cbz",
            format = "CBZ",
            fileSizeBytes = 1024L,
            pageCount = 20,
            manualSeriesName = "My Custom Series",
            currentPage = 7,
            lastReadAt = 500L
        )
        val b1 = ComicBookEntity(
            documentUri = "uri://1",
            folderUri = "folder://1",
            title = "One-Shot Alpha",
            fileName = "One-Shot Alpha.cbz",
            format = "CBZ",
            fileSizeBytes = 1024L,
            pageCount = 20,
            currentPage = 12,
            lastReadAt = 1234L,
            coverPath = "/tmp/custom_cover_1.jpg",
            hasCustomCover = true
        )
        val b2 = ComicBookEntity(
            documentUri = "uri://2",
            folderUri = "folder://1",
            title = "One-Shot Beta",
            fileName = "One-Shot Beta.cbz",
            format = "CBZ",
            fileSizeBytes = 1024L,
            pageCount = 20,
            currentPage = 3,
            lastReadAt = 999L
        )

        dao.upsertBooks(listOf(existingManual, b1, b2))

        // Batch assign b1 and b2 to a new series
        dao.updateBooksManualSeriesBatch(listOf("uri://1", "uri://2"), "Batch Saga")

        val afterAssign1 = dao.getBookOnce("uri://1")!!
        val afterAssign2 = dao.getBookOnce("uri://2")!!
        val untouched = dao.getBookOnce("uri://existing")!!

        assertEquals("Batch Saga", afterAssign1.manualSeriesName)
        assertFalse(afterAssign1.seriesExcluded)
        assertEquals(12, afterAssign1.currentPage)
        assertEquals(1234L, afterAssign1.lastReadAt)
        assertTrue(afterAssign1.hasCustomCover)
        assertEquals("/tmp/custom_cover_1.jpg", afterAssign1.coverPath)

        assertEquals("Batch Saga", afterAssign2.manualSeriesName)
        assertEquals(3, afterAssign2.currentPage)
        assertEquals("My Custom Series", untouched.manualSeriesName)

        val groupedAfterAssign = buildLibrarySeriesResult(
            books = listOf(untouched, afterAssign1, afterAssign2),
            query = "",
            typeFilter = LibraryFilter.ALL,
            statusFilter = LibraryStatusFilter.ALL,
            sortOrder = LibrarySortOrder.TITLE
        )
        val folders = groupedAfterAssign.gridItems.filterIsInstance<LibraryDisplayItem.SeriesFolderItem>()
        assertEquals(1, folders.size)
        assertEquals("Batch Saga", folders.single().displayName)
        assertEquals(2, folders.single().totalCount)

        // Batch remove b1 and b2 from their series
        dao.removeBooksFromSeriesBatch(listOf("uri://1", "uri://2"))
        val afterRemove1 = dao.getBookOnce("uri://1")!!
        val afterRemove2 = dao.getBookOnce("uri://2")!!
        val untouchedAfterRemove = dao.getBookOnce("uri://existing")!!

        assertNull(afterRemove1.manualSeriesName)
        assertTrue(afterRemove1.seriesExcluded)
        assertEquals(12, afterRemove1.currentPage)
        assertNull(afterRemove2.manualSeriesName)
        assertTrue(afterRemove2.seriesExcluded)
        assertEquals("My Custom Series", untouchedAfterRemove.manualSeriesName)

        val groupedAfterRemove = buildLibrarySeriesResult(
            books = listOf(untouchedAfterRemove, afterRemove1, afterRemove2),
            query = "",
            typeFilter = LibraryFilter.ALL,
            statusFilter = LibraryStatusFilter.ALL,
            sortOrder = LibrarySortOrder.TITLE
        )
        assertTrue(groupedAfterRemove.gridItems.all { it is LibraryDisplayItem.BookItem })
        assertEquals(3, groupedAfterRemove.gridItems.size)

        db.close()
    }
}
