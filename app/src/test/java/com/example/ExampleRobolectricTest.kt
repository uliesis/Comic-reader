package com.example

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import androidx.test.core.app.ApplicationProvider
import com.example.data.vision.PanelAndBubbleDetector
import com.example.model.ComicType
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    @Test
    fun `read string from context`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val appName = context.getString(R.string.app_name)
        assertEquals("PanelFlow", appName)
    }

    @Test
    fun `detector orders panels L-to-R for Comic and R-to-L for Manga with full-page bookends`() = runBlocking {
        val bmp = createSyntheticFourPanelComicPage()
        val detector = PanelAndBubbleDetector()

        val comicResult = detector.analyzePage(bmp, pageIndex = 0, comicType = ComicType.COMIC)
        assertEquals("panels=${comicResult.panels}", 4, comicResult.panels.size)
        // Comic order: Top-Left -> Top-Right -> Bottom-Left -> Bottom-Right
        assertTrue(comicResult.panels[0].bounds.centerX < 0.5f && comicResult.panels[0].bounds.centerY < 0.5f)
        assertTrue(comicResult.panels[1].bounds.centerX > 0.5f && comicResult.panels[1].bounds.centerY < 0.5f)
        assertTrue(comicResult.panels[2].bounds.centerX < 0.5f && comicResult.panels[2].bounds.centerY > 0.5f)
        assertTrue(comicResult.panels[3].bounds.centerX > 0.5f && comicResult.panels[3].bounds.centerY > 0.5f)

        // Panel-by-panel steps: FullPage(0) -> Panel1..4 -> FullPage(5)
        assertEquals(6, comicResult.panelSteps.size)
        assertTrue(comicResult.panelSteps.first().isFullPageOverview)
        assertEquals(0, comicResult.panelSteps[1].panelIndex)
        assertEquals(3, comicResult.panelSteps[4].panelIndex)
        assertTrue(comicResult.panelSteps.last().isFullPageOverview)

        val mangaResult = detector.analyzePage(bmp, pageIndex = 0, comicType = ComicType.MANGA)
        assertEquals(4, mangaResult.panels.size)
        // Manga order: Top-Right -> Top-Left -> Bottom-Right -> Bottom-Left
        assertTrue(mangaResult.panels[0].bounds.centerX > 0.5f && mangaResult.panels[0].bounds.centerY < 0.5f)
        assertTrue(mangaResult.panels[1].bounds.centerX < 0.5f && mangaResult.panels[1].bounds.centerY < 0.5f)
        assertTrue(mangaResult.panels[2].bounds.centerX > 0.5f && mangaResult.panels[2].bounds.centerY > 0.5f)
        assertTrue(mangaResult.panels[3].bounds.centerX < 0.5f && mangaResult.panels[3].bounds.centerY > 0.5f)
        assertEquals(6, mangaResult.panelSteps.size)
        assertTrue(mangaResult.panelSteps.first().isFullPageOverview)
        assertTrue(mangaResult.panelSteps.last().isFullPageOverview)

        bmp.recycle()
    }

    @Test
    fun `slanted irregular panels order properly in both Comic and Manga directions`() {
        val topLeftSlanted = com.example.model.NormalizedRect(0.05f, 0.05f, 0.48f, 0.48f)
        val topRightSlanted = com.example.model.NormalizedRect(0.46f, 0.05f, 0.95f, 0.43f)
        val bottomLeftSlanted = com.example.model.NormalizedRect(0.05f, 0.45f, 0.50f, 0.95f)
        val bottomRightSlanted = com.example.model.NormalizedRect(0.48f, 0.44f, 0.95f, 0.95f)
        val scrambled = listOf(bottomRightSlanted, topLeftSlanted, bottomLeftSlanted, topRightSlanted)

        val comicSorted = PanelAndBubbleDetector.sortNormalizedRectsHierarchical(
            scrambled,
            com.example.model.ReadingDirection.LEFT_TO_RIGHT
        )
        assertEquals(listOf(topLeftSlanted, topRightSlanted, bottomLeftSlanted, bottomRightSlanted), comicSorted)

        val mangaSorted = PanelAndBubbleDetector.sortNormalizedRectsHierarchical(
            scrambled,
            com.example.model.ReadingDirection.RIGHT_TO_LEFT
        )
        assertEquals(listOf(topRightSlanted, topLeftSlanted, bottomRightSlanted, bottomLeftSlanted), mangaSorted)
    }

    @Test
    fun `navigation route encoding preserves SAF document URIs without double decoding`() {
        val safUri = "content://com.android.externalstorage.documents/tree/primary%3AComics/document/primary%3AComics%2FVol%201%2Fissue_01.cbz"
        val route = com.example.ui.navigation.Routes.reader(safUri)
        val token = route.removePrefix("reader/")
        assertEquals(safUri, com.example.ui.navigation.Routes.decodeBookUri(token))
    }

    @Test
    fun `double-tap zoom level setting accepts 1_5x, 2x, 2_5x, 3x and snaps other values`() {
        assertEquals(listOf(1.5f, 2.0f, 2.5f, 3.0f), com.example.data.local.DOUBLE_TAP_ZOOM_OPTIONS)
        assertEquals(2.5f, com.example.data.local.DEFAULT_DOUBLE_TAP_ZOOM_SCALE, 0.001f)
        assertEquals(1.5f, com.example.data.local.sanitizeDoubleTapZoomScale(1.5f), 0.001f)
        assertEquals(2.0f, com.example.data.local.sanitizeDoubleTapZoomScale(2.0f), 0.001f)
        assertEquals(2.5f, com.example.data.local.sanitizeDoubleTapZoomScale(2.5f), 0.001f)
        assertEquals(3.0f, com.example.data.local.sanitizeDoubleTapZoomScale(3.0f), 0.001f)
        assertEquals(3.0f, com.example.data.local.sanitizeDoubleTapZoomScale(4.2f), 0.001f)
        assertEquals(2.5f, com.example.data.local.sanitizeDoubleTapZoomScale(Float.NaN), 0.001f)
    }

    @Test
    fun `custom manual panels persist in Room and override detector cleanly`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = androidx.room.Room.inMemoryDatabaseBuilder(
            context,
            com.example.data.local.AppDatabase::class.java
        ).allowMainThreadQueries().build()
        val dao = db.libraryDao()

        val docUri = "content://comics/issue_01.cbz"
        val manualRects = listOf(
            com.example.model.NormalizedRect(0.05f, 0.05f, 0.95f, 0.45f),
            com.example.model.NormalizedRect(0.10f, 0.50f, 0.90f, 0.95f)
        )
        dao.upsertCustomPagePanels(
            com.example.data.local.CustomPagePanelsEntity(
                documentUri = docUri,
                pageIndex = 3,
                panelsJson = com.example.data.local.CustomPagePanelsEntity.encodeCustomPanelsJson(manualRects)
            )
        )

        val restored = dao.getCustomPagePanels(docUri, 3)?.toNormalizedRects().orEmpty()
        assertEquals(2, restored.size)
        assertEquals(0.05f, restored[0].left, 0.001f)
        assertEquals(0.45f, restored[0].bottom, 0.001f)
        assertEquals(0.50f, restored[1].top, 0.001f)

        val bmp = createSyntheticFourPanelComicPage()
        val detector = PanelAndBubbleDetector()
        val customResult = detector.analyzePage(
            bitmap = bmp,
            pageIndex = 3,
            comicType = ComicType.COMIC,
            customPanels = restored
        )
        assertEquals(2, customResult.panels.size)
        assertEquals(4, customResult.panelSteps.size) // Overview + 2 custom panels + Overview

        val redetected = detector.analyzePage(
            bitmap = bmp,
            pageIndex = 3,
            comicType = ComicType.COMIC,
            customPanels = restored,
            forceAutoDetect = true
        )
        assertEquals(4, redetected.panels.size)

        dao.deleteCustomPagePanels(docUri, 3)
        assertEquals(null, dao.getCustomPagePanels(docUri, 3))

        bmp.recycle()
        db.close()
    }

    @Test
    fun `detector splits dark-gutter and dark-framed panels accurately`() = runBlocking {
        val detector = PanelAndBubbleDetector()

        // Case 1: Black background / black gutters with dark-scene panels
        val darkGutterBmp = createSyntheticDarkGutterPage()
        val darkResult = detector.analyzePage(darkGutterBmp, pageIndex = 0, comicType = ComicType.MANGA)
        assertEquals("darkGutterPanels=${darkResult.panels}", 4, darkResult.panels.size)
        // Manga R->L: Top-Right first
        assertTrue(darkResult.panels[0].bounds.centerX > 0.5f && darkResult.panels[0].bounds.centerY < 0.5f)
        assertTrue(darkResult.panels[1].bounds.centerX < 0.5f && darkResult.panels[1].bounds.centerY < 0.5f)
        darkGutterBmp.recycle()

        // Case 2: Light page with thick outer black frame and solid black separating bars
        val blackBarBmp = createSyntheticDarkFramedPage()
        val barResult = detector.analyzePage(blackBarBmp, pageIndex = 0, comicType = ComicType.COMIC)
        assertEquals("darkFramedPanels=${barResult.panels}", 4, barResult.panels.size)
        assertTrue(barResult.panels[0].bounds.centerX < 0.5f && barResult.panels[0].bounds.centerY < 0.5f)
        assertTrue(barResult.panels[1].bounds.centerX > 0.5f && barResult.panels[1].bounds.centerY < 0.5f)
        blackBarBmp.recycle()
    }

    @Test
    fun `page turn animation and panel transition defaults are enabled and filterAndSortLibraryBooks works`() {
        val defaults = com.example.data.local.ReaderPreferences()
        assertEquals(com.example.model.ReadingMode.FULL_PAGE, defaults.defaultReadingMode)
        assertEquals(com.example.model.PageTurnAnimation.CURVED_PAGE, defaults.pageTurnAnimation)
        assertTrue(defaults.panelTransitionAnimated)
        assertTrue(defaults.showPanelGuides)
        assertEquals(false, defaults.eInkMode)
        assertTrue(defaults.keepScreenOn)

        val mangaUnread = com.example.data.local.ComicBookEntity(
            documentUri = "uri://1",
            folderUri = "f",
            title = "Zeta Manga",
            fileName = "zeta.cbz",
            format = "CBZ",
            fileSizeBytes = 1000,
            pageCount = 100,
            currentPage = 0,
            comicType = ComicType.MANGA.name,
            lastReadAt = 0L
        )
        assertEquals(com.example.model.ReadingMode.FULL_PAGE, mangaUnread.readingModeEnum())
        val comicReading = com.example.data.local.ComicBookEntity(
            documentUri = "uri://2",
            folderUri = "f",
            title = "Alpha Comic",
            fileName = "alpha.cbz",
            format = "CBZ",
            fileSizeBytes = 1000,
            pageCount = 50,
            currentPage = 12,
            comicType = ComicType.COMIC.name,
            lastReadAt = 5000L
        )
        val mangaReading = com.example.data.local.ComicBookEntity(
            documentUri = "uri://3",
            folderUri = "f",
            title = "Beta Manga",
            fileName = "beta.cbz",
            format = "CBZ",
            fileSizeBytes = 1000,
            pageCount = 80,
            currentPage = 5,
            comicType = ComicType.MANGA.name,
            lastReadAt = 9000L
        )
        val sample = listOf(mangaUnread, comicReading, mangaReading)

        val readingManga = com.example.ui.library.filterAndSortLibraryBooks(
            books = sample,
            query = "",
            typeFilter = com.example.ui.library.LibraryFilter.MANGA,
            statusFilter = com.example.ui.library.LibraryStatusFilter.READING,
            sortOrder = com.example.ui.library.LibrarySortOrder.TITLE
        )
        assertEquals(listOf("Beta Manga"), readingManga.map { it.title })

        val unreadAll = com.example.ui.library.filterAndSortLibraryBooks(
            books = sample,
            query = "",
            typeFilter = com.example.ui.library.LibraryFilter.ALL,
            statusFilter = com.example.ui.library.LibraryStatusFilter.UNREAD,
            sortOrder = com.example.ui.library.LibrarySortOrder.TITLE
        )
        assertEquals(listOf("Zeta Manga"), unreadAll.map { it.title })

        val sortedRecent = com.example.ui.library.filterAndSortLibraryBooks(
            books = sample,
            query = "",
            typeFilter = com.example.ui.library.LibraryFilter.ALL,
            statusFilter = com.example.ui.library.LibraryStatusFilter.ALL,
            sortOrder = com.example.ui.library.LibrarySortOrder.RECENT
        )
        assertEquals(listOf("Beta Manga", "Alpha Comic", "Zeta Manga"), sortedRecent.map { it.title })
    }

    @Test
    fun `showPanelGuides defaults to true when untouched and preserves explicit false`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val store = com.example.data.local.ReaderPreferencesStore(context)
        val initial = store.preferences.first()
        assertTrue(initial.showPanelGuides)

        store.setShowPanelGuides(false)
        val afterDisable = store.preferences.first()
        assertEquals(false, afterDisable.showPanelGuides)

        store.setShowPanelGuides(true)
        val afterEnable = store.preferences.first()
        assertTrue(afterEnable.showPanelGuides)
    }

    private fun createSyntheticDarkGutterPage(): Bitmap {
        val w = 400
        val h = 600
        val pixels = IntArray(w * h) { Color.BLACK }

        fun fillRect(l: Int, t: Int, r: Int, b: Int, color: Int) {
            for (y in t.coerceAtLeast(0)..b.coerceAtMost(h - 1)) {
                val off = y * w
                for (x in l.coerceAtLeast(0)..r.coerceAtMost(w - 1)) {
                    pixels[off + x] = color
                }
            }
        }

        val panels = listOf(
            intArrayOf(22, 22, 184, 282),
            intArrayOf(216, 22, 378, 282),
            intArrayOf(22, 318, 184, 578),
            intArrayOf(216, 318, 378, 578)
        )
        for (p in panels) {
            val (pl, pt, pr, pb) = p
            fillRect(pl, pt, pr, pb, Color.rgb(68, 72, 82))
            // Thin bright highlight inside dark panel
            fillRect(pl + 18, pt + 18, pr - 18, pt + 66, Color.rgb(210, 210, 215))
        }
        return Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply {
            setPixels(pixels, 0, w, 0, 0, w, h)
        }
    }

    private fun createSyntheticDarkFramedPage(): Bitmap {
        val w = 400
        val h = 600
        // Light outer margins, solid black enclosing frame + solid black inner gutters
        val pixels = IntArray(w * h) { Color.WHITE }

        fun fillRect(l: Int, t: Int, r: Int, b: Int, color: Int) {
            for (y in t.coerceAtLeast(0)..b.coerceAtMost(h - 1)) {
                val off = y * w
                for (x in l.coerceAtLeast(0)..r.coerceAtMost(w - 1)) {
                    pixels[off + x] = color
                }
            }
        }

        // Solid black frame enclosing the 4-panel grid
        fillRect(16, 16, 384, 584, Color.BLACK)
        // 4 lighter panels separated by 18px solid black bars
        fillRect(28, 28, 190, 290, Color.rgb(195, 195, 200))
        fillRect(210, 28, 372, 290, Color.rgb(185, 185, 195))
        fillRect(28, 310, 190, 572, Color.rgb(190, 195, 200))
        fillRect(210, 310, 372, 572, Color.rgb(195, 190, 190))

        return Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply {
            setPixels(pixels, 0, w, 0, 0, w, h)
        }
    }

    private fun createSyntheticFourPanelComicPage(): Bitmap {
        val w = 400
        val h = 600
        val pixels = IntArray(w * h) { Color.WHITE }

        fun fillRect(l: Int, t: Int, r: Int, b: Int, color: Int) {
            for (y in t.coerceAtLeast(0)..b.coerceAtMost(h - 1)) {
                val off = y * w
                for (x in l.coerceAtLeast(0)..r.coerceAtMost(w - 1)) {
                    pixels[off + x] = color
                }
            }
        }

        fun strokeRect(l: Int, t: Int, r: Int, b: Int, thickness: Int, color: Int) {
            fillRect(l, t, r, t + thickness - 1, color)
            fillRect(l, b - thickness + 1, r, b, color)
            fillRect(l, t, l + thickness - 1, b, color)
            fillRect(r - thickness + 1, t, r, b, color)
        }

        val panels = listOf(
            intArrayOf(24, 24, 186, 282),
            intArrayOf(214, 24, 376, 282),
            intArrayOf(24, 318, 186, 576),
            intArrayOf(214, 318, 376, 576)
        )

        for (p in panels) {
            val (pl, pt, pr, pb) = p
            fillRect(pl, pt, pr, pb, Color.DKGRAY)
            strokeRect(pl, pt, pr, pb, 4, Color.BLACK)

            // Enclosed white speech bubble with dark dialogue strokes inside each panel
            val bl = pl + 28
            val bt = pt + 24
            val br = bl + 96
            val bb = bt + 56
            fillRect(bl, bt, br, bb, Color.WHITE)
            strokeRect(bl, bt, br, bb, 3, Color.BLACK)
            fillRect(bl + 16, bt + 18, br - 16, bt + 22, Color.BLACK)
            fillRect(bl + 20, bt + 32, br - 20, bt + 36, Color.BLACK)
        }

        return Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply {
            setPixels(pixels, 0, w, 0, 0, w, h)
        }
    }

    @Test
    fun `panel swipe action enum and Room page index and detected panels cache round-trip cleanly`() = runBlocking {
        val prefs = com.example.data.local.ReaderPreferences()
        assertEquals(com.example.model.PanelSwipeAction.CHANGE_PANEL, prefs.panelSwipeAction)
        assertEquals(false, prefs.panelDragToPan)
        assertEquals(
            listOf(
                com.example.model.PanelSwipeAction.CHANGE_PAGE,
                com.example.model.PanelSwipeAction.CHANGE_PANEL,
                com.example.model.PanelSwipeAction.DRAG_TO_PAN
            ),
            com.example.model.PanelSwipeAction.entries
        )

        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = androidx.room.Room.inMemoryDatabaseBuilder(
            context,
            com.example.data.local.AppDatabase::class.java
        ).allowMainThreadQueries().build()
        val dao = db.libraryDao()

        val uri = "content://comics/heavy_500.cbz"
        val entries = (1..500).map { i ->
            com.example.model.PageIndexEntry(
                entryName = "page_${i.toString().padStart(4, '0')}.png",
                uncompressedSize = 1024L,
                entryIndex = i - 1
            )
        }
        dao.upsertBookPageIndex(
            com.example.data.local.BookPageIndexEntity(
                documentUri = uri,
                fileSizeBytes = 50_000_000L,
                lastModifiedAt = 123456789L,
                format = "CBZ",
                entriesJson = com.example.data.local.BookPageIndexEntity.encodeEntriesJson(entries),
                updatedAt = 1000L
            )
        )

        val cachedIndex = dao.getBookPageIndex(uri)
        assertEquals(500, cachedIndex?.toEntries()?.size)
        assertEquals("page_0001.png", cachedIndex?.toEntries()?.first()?.entryName)
        assertEquals("page_0500.png", cachedIndex?.toEntries()?.last()?.entryName)

        val panelRects = listOf(
            com.example.model.NormalizedRect(0.05f, 0.05f, 0.95f, 0.45f),
            com.example.model.NormalizedRect(0.05f, 0.50f, 0.95f, 0.95f)
        )
        dao.upsertDetectedPagePanels(
            com.example.data.local.DetectedPagePanelsEntity(
                documentUri = uri,
                pageIndex = 0,
                fileSizeBytes = 50_000_000L,
                lastModifiedAt = 123456789L,
                panelsJson = com.example.data.local.CustomPagePanelsEntity.encodeCustomPanelsJson(panelRects),
                updatedAt = 2000L
            )
        )
        val restoredPanels = dao.getDetectedPagePanels(uri, 0)
        assertEquals(2, restoredPanels?.toNormalizedRects()?.size)

        val detector = PanelAndBubbleDetector()
        val analysis = detector.buildAnalysisFromRects(
            pageIndex = 0,
            imageWidth = 400,
            imageHeight = 600,
            rawRects = restoredPanels!!.toNormalizedRects(),
            comicType = ComicType.MANGA,
            isCustom = true
        )
        assertTrue(analysis.panelSteps.first().isFullPageOverview)
        assertEquals(false, analysis.panelSteps[1].isFullPageOverview)
        assertTrue(analysis.panelSteps.last().isFullPageOverview)

        // Batch commit transaction inserts new books and deletes missing/stale ones cleanly
        val book1 = com.example.data.local.ComicBookEntity(
            documentUri = "uri://1",
            folderUri = "folder://a",
            title = "Issue 1",
            fileName = "01.cbz",
            format = "CBZ",
            fileSizeBytes = 100L,
            lastModifiedAt = 10L,
            pageCount = 0
        )
        val book2 = book1.copy(documentUri = "uri://2", title = "Issue 2", fileName = "02.cbz")
        dao.commitFolderScanBatch(
            folder = com.example.data.local.LinkedFolderEntity("folder://a", "Comics", 100L, 100L, 2),
            booksToUpsert = listOf(book1, book2),
            removedBookUris = emptyList(),
            staleCacheBookUris = emptyList()
        )
        assertEquals(2, dao.getBooksForFolderOnce("folder://a").size)

        dao.commitFolderScanBatch(
            folder = com.example.data.local.LinkedFolderEntity("folder://a", "Comics", 100L, 200L, 1),
            booksToUpsert = listOf(book1),
            removedBookUris = listOf("uri://2"),
            staleCacheBookUris = listOf("uri://1")
        )
        assertEquals(listOf("uri://1"), dao.getBooksForFolderOnce("folder://a").map { it.documentUri })

        db.close()
    }

    @Test
    fun `500-page CBZ archive opens via ZipFile index and decodes only requested pages and cover`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val archiveFile = java.io.File.createTempFile("heavy_500_test_", ".cbz", context.cacheDir)
        try {
            val tinyBmp = Bitmap.createBitmap(64, 96, Bitmap.Config.ARGB_8888).apply {
                eraseColor(Color.rgb(220, 40, 40))
            }
            val pngBytes = java.io.ByteArrayOutputStream().use { baos ->
                tinyBmp.compress(Bitmap.CompressFormat.PNG, 90, baos)
                baos.toByteArray()
            }
            tinyBmp.recycle()

            java.util.zip.ZipOutputStream(java.io.FileOutputStream(archiveFile)).use { zos ->
                // Write entries in reversed order to verify natural sorting of 500 entries
                for (i in 500 downTo 1) {
                    val name = "img_${i}.png"
                    zos.putNextEntry(java.util.zip.ZipEntry(name))
                    zos.write(pngBytes)
                    zos.closeEntry()
                }
            }

            val reader = com.example.data.archive.ComicArchiveReader(context)
            val uriString = android.net.Uri.fromFile(archiveFile).toString()
            val session = reader.openSession(
                documentUri = uriString,
                fileSizeBytes = archiveFile.length(),
                lastModifiedAt = archiveFile.lastModified()
            )
            assertEquals(500, session.pageCount)
            assertEquals("img_1.png", session.pageEntries.first().entryName)
            assertEquals("img_10.png", session.pageEntries[9].entryName)
            assertEquals("img_500.png", session.pageEntries.last().entryName)

            val (coverPath, format) = reader.extractCoverThumbnailOnly(
                documentUri = uriString,
                hintFormat = com.example.model.ArchiveFormat.CBZ,
                fileSizeBytes = archiveFile.length(),
                lastModifiedAt = archiveFile.lastModified(),
                targetWidthPx = 180,
                targetHeightPx = 260
            )
            assertEquals(com.example.model.ArchiveFormat.CBZ, format)
            assertTrue(coverPath != null && java.io.File(coverPath).exists())

            val p0 = reader.decodePage(session, 0, targetWidth = 400, targetHeight = 600, highRes = false)
            val p499 = reader.decodePage(session, 499, targetWidth = 400, targetHeight = 600, highRes = false)
            assertTrue(p0.width > 0 && p499.width > 0)
            assertEquals(
                1,
                com.example.data.archive.ComicArchiveReader.calculateInSampleSize(400, 600, 400, 600)
            )
            assertEquals(
                8,
                com.example.data.archive.ComicArchiveReader.calculateInSampleSize(3200, 4800, 400, 600)
            )
            session.close()
        } finally {
            archiveFile.delete()
        }
    }

    @Test
    fun `library cover always picks natural page 1 and custom page cover persists and restores`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val archiveFile = java.io.File.createTempFile("cover_order_test_", ".cbz", context.cacheDir)
        try {
            fun makeSolidPng(color: Int): ByteArray {
                val bmp = Bitmap.createBitmap(120, 180, Bitmap.Config.ARGB_8888).apply { eraseColor(color) }
                return java.io.ByteArrayOutputStream().use { out ->
                    bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
                    bmp.recycle()
                    out.toByteArray()
                }
            }
            val page1Red = makeSolidPng(Color.RED)
            val page2Blue = makeSolidPng(Color.BLUE)
            val page10Green = makeSolidPng(Color.GREEN)

            // Write pages intentionally out of order: page_10 first, page_2 second, page_1 last
            java.util.zip.ZipOutputStream(java.io.FileOutputStream(archiveFile)).use { zos ->
                zos.putNextEntry(java.util.zip.ZipEntry("page_10.png"))
                zos.write(page10Green)
                zos.closeEntry()
                zos.putNextEntry(java.util.zip.ZipEntry("page_2.png"))
                zos.write(page2Blue)
                zos.closeEntry()
                zos.putNextEntry(java.util.zip.ZipEntry("page_1.png"))
                zos.write(page1Red)
                zos.closeEntry()
            }

            val reader = com.example.data.archive.ComicArchiveReader(context)
            val uriString = android.net.Uri.fromFile(archiveFile).toString()
            val (coverPath, _) = reader.extractCoverThumbnailOnly(
                documentUri = uriString,
                hintFormat = com.example.model.ArchiveFormat.CBZ,
                fileSizeBytes = archiveFile.length(),
                lastModifiedAt = archiveFile.lastModified()
            )
            assertTrue(coverPath != null && java.io.File(coverPath).exists())
            assertTrue(coverPath!!.contains("page1_v2_"))
            val decodedCover = android.graphics.BitmapFactory.decodeFile(coverPath)
            val centerPixel = decodedCover.getPixel(decodedCover.width / 2, decodedCover.height / 2)
            assertTrue(Color.red(centerPixel) > 200 && Color.green(centerPixel) < 50 && Color.blue(centerPixel) < 50)
            decodedCover.recycle()

            // Verify custom cover saved from reading page does not recycle caller bitmap and persists
            val page2Bmp = Bitmap.createBitmap(120, 180, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.BLUE) }
            val customPath = reader.saveBitmapAsCustomCover(
                documentUri = uriString,
                sourceBitmap = page2Bmp,
                oldCoverPath = coverPath
            )
            assertTrue(!page2Bmp.isRecycled)
            assertTrue(customPath != null && java.io.File(customPath).exists())
            assertTrue(customPath!!.contains("custom_cover_"))
            val customDecoded = android.graphics.BitmapFactory.decodeFile(customPath)
            val customPixel = customDecoded.getPixel(customDecoded.width / 2, customDecoded.height / 2)
            assertTrue(Color.blue(customPixel) > 200 && Color.red(customPixel) < 50)
            customDecoded.recycle()
            page2Bmp.recycle()
            java.io.File(customPath).delete()
        } finally {
            archiveFile.delete()
        }
        Unit
    }
}
