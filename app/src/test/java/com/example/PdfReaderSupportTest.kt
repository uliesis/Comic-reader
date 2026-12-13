package com.example

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.archive.ComicArchiveReader
import com.example.data.archive.UnsupportedArchiveException
import com.example.data.library.SeriesNameParser
import com.example.data.local.AppDatabase
import com.example.data.local.ComicBookEntity
import com.example.data.vision.PanelAndBubbleDetector
import com.example.model.ArchiveFormat
import com.example.model.ComicType
import com.example.ui.library.LibraryDisplayItem
import com.example.ui.library.LibraryFilter
import com.example.ui.library.LibrarySortOrder
import com.example.ui.library.LibraryStatusFilter
import com.example.ui.library.buildLibrarySeriesResult
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.annotation.RealObject
import org.robolectric.shadow.api.Shadow
import java.io.File
import java.io.FileInputStream
import java.io.IOException

@Implements(PdfRenderer::class)
class ShadowTestPdfRenderer {
    @RealObject
    private lateinit var realRenderer: PdfRenderer

    private var pagesCount: Int = 0
    private var closed: Boolean = false

    @Implementation
    fun __constructor__(input: ParcelFileDescriptor) {
        val text = FileInputStream(input.fileDescriptor).bufferedReader().use { it.readText() }
        if (!text.startsWith("%PDF-") || !text.contains("%%EOF")) {
            throw IOException("Corrupt PDF structure")
        }
        val match = Regex("/Count\\s+(\\d+)").find(text)
        pagesCount = match?.groupValues?.get(1)?.toIntOrNull() ?: 0
        if (pagesCount <= 0) {
            throw IOException("PDF has no pages")
        }
    }

    @Implementation
    fun getPageCount(): Int {
        check(!closed) { "Already closed" }
        return pagesCount
    }

    @Implementation
    fun openPage(index: Int): PdfRenderer.Page {
        check(!closed) { "Already closed" }
        if (index < 0 || index >= pagesCount) {
            throw IllegalArgumentException("Invalid page index $index")
        }
        val page = Shadow.newInstanceOf(PdfRenderer.Page::class.java)
        val shadowPage = Shadow.extract<ShadowTestPdfRendererPage>(page)
        shadowPage.initPage(index, 600, 900)
        return page
    }

    @Implementation
    fun close() {
        closed = true
    }
}

@Implements(PdfRenderer.Page::class)
class ShadowTestPdfRendererPage {
    private var pageIndex: Int = 0
    private var pageWidth: Int = 600
    private var pageHeight: Int = 900
    private var closed: Boolean = false

    fun initPage(index: Int, width: Int, height: Int) {
        pageIndex = index
        pageWidth = width
        pageHeight = height
        closed = false
    }

    @Implementation
    fun getIndex(): Int = pageIndex

    @Implementation
    fun getWidth(): Int = pageWidth

    @Implementation
    fun getHeight(): Int = pageHeight

    @Implementation
    fun render(
        destination: Bitmap,
        destClip: Rect?,
        transform: Matrix?,
        renderMode: Int
    ) {
        check(!closed) { "Page already closed" }
        val color = when (pageIndex % 3) {
            0 -> Color.RED
            1 -> Color.GREEN
            else -> Color.BLUE
        }
        destination.setPixel(destination.width / 2, destination.height / 2, color)
    }

    @Implementation
    fun close() {
        closed = true
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(
    sdk = [36],
    shadows = [ShadowTestPdfRenderer::class, ShadowTestPdfRendererPage::class]
)
class PdfReaderSupportTest {

    private fun createSamplePdf(file: File, pageCount: Int = 3) {
        val out = StringBuilder()
        val offsets = mutableListOf<Int>()
        out.append("%PDF-1.4\n")

        fun beginObj(id: Int) {
            offsets.add(out.length)
            out.append("$id 0 obj\n")
        }

        beginObj(1)
        out.append("<< /Type /Catalog /Pages 2 0 R >>\nendobj\n")

        val kidsRefs = (0 until pageCount).joinToString(" ") { "${3 + it} 0 R" }
        beginObj(2)
        out.append("<< /Type /Pages /Kids [$kidsRefs] /Count $pageCount >>\nendobj\n")

        for (i in 0 until pageCount) {
            beginObj(3 + i)
            out.append("<< /Type /Page /Parent 2 0 R /MediaBox [0 0 600 900] >>\nendobj\n")
        }

        val xrefOffset = out.length
        out.append("xref\n0 ${3 + pageCount}\n")
        out.append("0000000000 65535 f \n")
        offsets.forEach { offset ->
            out.append(String.format(java.util.Locale.US, "%010d 00000 n \n", offset))
        }
        out.append("trailer\n<< /Size ${3 + pageCount} /Root 1 0 R >>\n")
        out.append("startxref\n$xrefOffset\n%%EOF\n")

        file.writeText(out.toString(), Charsets.US_ASCII)
    }

    @Test
    fun `series parser detects pdf files and groups them with issues`() {
        val p1 = SeriesNameParser.parse("Saga 001 [Digital].pdf")
        val p2 = SeriesNameParser.parse("Saga 002 (2024).pdf")
        assertEquals("saga", p1.seriesKey)
        assertEquals(1.0, p1.issueNumber!!, 0.0001)
        assertEquals("saga", p2.seriesKey)
        assertEquals(2.0, p2.issueNumber!!, 0.0001)

        val b1 = ComicBookEntity(
            documentUri = "file:///saga_001.pdf",
            folderUri = "folder://1",
            title = "Saga 001",
            fileName = "Saga 001 [Digital].pdf",
            format = "PDF",
            fileSizeBytes = 1024L,
            pageCount = 12
        )
        val b2 = ComicBookEntity(
            documentUri = "file:///saga_002.pdf",
            folderUri = "folder://1",
            title = "Saga 002",
            fileName = "Saga 002 (2024).pdf",
            format = "PDF",
            fileSizeBytes = 1024L,
            pageCount = 12
        )
        val grouped = buildLibrarySeriesResult(
            books = listOf(b2, b1),
            query = "",
            typeFilter = LibraryFilter.ALL,
            statusFilter = LibraryStatusFilter.ALL,
            sortOrder = LibrarySortOrder.TITLE
        )
        assertEquals(1, grouped.gridItems.size)
        val folder = grouped.gridItems.first() as LibraryDisplayItem.SeriesFolderItem
        assertEquals(listOf("file:///saga_001.pdf", "file:///saga_002.pdf"), folder.books.map { it.documentUri })
    }

    @Test
    fun `pdf archive reader opens session turns pages lazily and extracts page 1 cover`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val reader = ComicArchiveReader(context)
        val pdfFile = File(context.cacheDir, "sample_comic_${System.nanoTime()}.pdf")
        var coverPath: String? = null

        try {
            createSamplePdf(pdfFile, 3)
            val uri = Uri.fromFile(pdfFile).toString()

            val (extractedCover, detectedFormat) = reader.extractCoverThumbnailOnly(
                documentUri = uri,
                hintFormat = ArchiveFormat.PDF,
                fileSizeBytes = pdfFile.length(),
                lastModifiedAt = pdfFile.lastModified(),
                targetWidthPx = 260,
                targetHeightPx = 380
            )
            coverPath = extractedCover
            assertEquals(ArchiveFormat.PDF, detectedFormat)
            assertNotNull("Expected Page 1 cover thumbnail for PDF", coverPath)
            assertTrue("Expected valid cover image file", reader.isValidCoverFile(coverPath))

            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(coverPath, bounds)
            assertTrue("Cover width should be thumbnail-sized: ${bounds.outWidth}", bounds.outWidth in 1..325)
            assertTrue("Cover height should be thumbnail-sized: ${bounds.outHeight}", bounds.outHeight in 1..475)

            val session = reader.openSession(
                documentUri = uri,
                hintFormat = ArchiveFormat.PDF,
                fileSizeBytes = pdfFile.length(),
                lastModifiedAt = pdfFile.lastModified()
            )
            try {
                assertEquals(ArchiveFormat.PDF, session.detectedFormat)
                assertEquals(3, session.pageCount)

                val page0 = reader.decodePage(session, 0, targetWidth = 720, targetHeight = 1080, highRes = false)
                assertTrue(page0.width > 0 && page0.height > 0)
                // Border outside drawn content must be opaque white background
                assertEquals(Color.WHITE, page0.getPixel(5, 5))
                assertEquals(Color.RED, page0.getPixel(page0.width / 2, page0.height / 2))

                val page1 = reader.decodePage(session, 1, targetWidth = 720, targetHeight = 1080, highRes = false)
                assertEquals(Color.GREEN, page1.getPixel(page1.width / 2, page1.height / 2))

                val page2 = reader.decodePage(session, 2, targetWidth = 720, targetHeight = 1080, highRes = true)
                assertEquals(Color.BLUE, page2.getPixel(page2.width / 2, page2.height / 2))
            } finally {
                session.close()
            }
        } finally {
            pdfFile.delete()
            coverPath?.let { File(it).delete() }
        }
    }

    @Test
    fun `corrupt pdf fails gracefully without crashing`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val reader = ComicArchiveReader(context)
        val corruptPdf = File(context.cacheDir, "corrupt_${System.nanoTime()}.pdf")
        try {
            corruptPdf.writeText("%PDF-1.4\nnot valid pdf content")
            val uri = Uri.fromFile(corruptPdf).toString()

            val (coverPath, _) = reader.extractCoverThumbnailOnly(
                documentUri = uri,
                hintFormat = ArchiveFormat.PDF,
                fileSizeBytes = corruptPdf.length(),
                lastModifiedAt = corruptPdf.lastModified()
            )
            assertNull(coverPath)

            var threwUnsupported = false
            try {
                reader.openSession(
                    documentUri = uri,
                    hintFormat = ArchiveFormat.PDF,
                    fileSizeBytes = corruptPdf.length(),
                    lastModifiedAt = corruptPdf.lastModified()
                )
            } catch (_: UnsupportedArchiveException) {
                threwUnsupported = true
            }
            assertTrue("Expected UnsupportedArchiveException for corrupt PDF", threwUnsupported)
        } finally {
            corruptPdf.delete()
        }
    }

    @Test
    fun `pdf reading progress and full-page panel fallback persist cleanly`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val dao = db.libraryDao()
            val book = ComicBookEntity(
                documentUri = "file:///book_sample.pdf",
                folderUri = "folder://1",
                title = "Book Sample",
                fileName = "Book Sample.pdf",
                format = "PDF",
                fileSizeBytes = 2048L,
                pageCount = 12,
                coverPath = "/tmp/cover.jpg"
            )
            dao.upsertBook(book)
            dao.updateReadingProgress(
                documentUri = book.documentUri,
                page = 4,
                panelIndex = 0,
                pageCount = 12,
                lastReadAt = 1_700_000_000_000L
            )

            val saved = dao.getBookOnce(book.documentUri)!!
            assertEquals("PDF", saved.format)
            assertEquals(4, saved.currentPage)
            assertEquals(12, saved.pageCount)
            assertEquals(1_700_000_000_000L, saved.lastReadAt)
            assertEquals(1, dao.observeAllBooks().first().size)

            val detector = PanelAndBubbleDetector(context)
            val fallback = detector.buildAnalysisFromRects(
                pageIndex = 0,
                imageWidth = 1000,
                imageHeight = 1400,
                rawRects = emptyList(),
                comicType = ComicType.COMIC,
                isCustom = false
            )
            assertEquals(1, fallback.panelSteps.size)
            assertTrue(fallback.panelSteps.first().isFullPageOverview)
        } finally {
            db.close()
        }
    }
}
