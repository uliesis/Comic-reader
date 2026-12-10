package com.example

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import androidx.test.core.app.ApplicationProvider
import com.example.data.vision.PanelAndBubbleDetector
import com.example.model.ComicType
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
        assertEquals(com.example.model.PageTurnAnimation.BOOK_FLIP, defaults.pageTurnAnimation)
        assertTrue(defaults.panelTransitionAnimated)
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
    fun `bubble reading order clusters rows by vertical overlap for LTR and RTL`() {
        val tallLeft = com.example.model.NormalizedRect(0.05f, 0.08f, 0.30f, 0.34f)
        val topRight = com.example.model.NormalizedRect(0.55f, 0.09f, 0.85f, 0.24f)
        val lowerRowLeft = com.example.model.NormalizedRect(0.10f, 0.55f, 0.38f, 0.72f)
        val lowerRowRight = com.example.model.NormalizedRect(0.60f, 0.56f, 0.90f, 0.74f)
        val raw = listOf(lowerRowRight, topRight, lowerRowLeft, tallLeft)

        val ltr = com.example.data.vision.BubbleDetector.sortBubblesByReadingDirection(
            boxes = raw,
            direction = com.example.model.ReadingDirection.LEFT_TO_RIGHT
        )
        assertEquals(listOf(tallLeft, topRight, lowerRowLeft, lowerRowRight), ltr)

        val rtl = com.example.data.vision.BubbleDetector.sortBubblesByReadingDirection(
            boxes = raw,
            direction = com.example.model.ReadingDirection.RIGHT_TO_LEFT
        )
        assertEquals(listOf(topRight, tallLeft, lowerRowRight, lowerRowLeft), rtl)
    }

    @Test
    fun `buildBubbleSteps creates full-page bookends and graceful empty fallback`() {
        val emptySteps = com.example.data.vision.BubbleDetector.buildBubbleSteps(emptyList())
        assertEquals(1, emptySteps.size)
        assertTrue(emptySteps.first().isFullPageOverview)

        val bubbles = listOf(
            com.example.model.DetectedBubble(0, com.example.model.NormalizedRect(0.1f, 0.1f, 0.3f, 0.25f)),
            com.example.model.DetectedBubble(1, com.example.model.NormalizedRect(0.6f, 0.4f, 0.85f, 0.6f))
        )
        val steps = com.example.data.vision.BubbleDetector.buildBubbleSteps(bubbles)
        assertEquals(4, steps.size)
        assertTrue(steps.first().isFullPageOverview)
        assertEquals(0, steps[1].bubbleIndex)
        assertEquals(1, steps[2].bubbleIndex)
        assertTrue(steps.last().isFullPageOverview)
    }

    @Test
    fun `bubble postprocessOutput filters confidence applies NMS and unmaps letterbox coordinates`() {
        // 800x1200 portrait comic letterboxed into 1024x1024 -> contentW=683, padX=170.5
        val letterbox = com.example.data.vision.BubbleDetector.computeLetterboxSpec(
            srcWidth = 800,
            srcHeight = 1200,
            dstWidth = 1024,
            dstHeight = 1024
        )
        assertEquals(1024, letterbox.contentH)
        assertTrue(letterbox.padX > 150f)

        // [1, 5, 8] channel-first Ultralytics head:
        // Box 0: high conf overlapping with Box 1 (duplicate) -> center at page (0.5, 0.25)
        // Box 1: lower conf overlapping with Box 0 -> suppressed by NMS (IoU > 0.45)
        // Box 2: conf 0.15 < 0.25 -> filtered out; Boxes 3..7: zero conf
        val cx0 = letterbox.padX + letterbox.contentW * 0.50f
        val cy0 = letterbox.padY + letterbox.contentH * 0.25f
        val bw0 = letterbox.contentW * 0.20f
        val bh0 = letterbox.contentH * 0.10f

        val n = 8
        val flatChannelFirst = FloatArray(5 * n)
        // Box 0
        flatChannelFirst[0 * n + 0] = cx0
        flatChannelFirst[1 * n + 0] = cy0
        flatChannelFirst[2 * n + 0] = bw0
        flatChannelFirst[3 * n + 0] = bh0
        flatChannelFirst[4 * n + 0] = 0.90f
        // Box 1 (duplicate overlapping Box 0)
        flatChannelFirst[0 * n + 1] = cx0 + 4f
        flatChannelFirst[1 * n + 1] = cy0 + 2f
        flatChannelFirst[2 * n + 1] = bw0
        flatChannelFirst[3 * n + 1] = bh0
        flatChannelFirst[4 * n + 1] = 0.60f
        // Box 2 (below confidence threshold)
        flatChannelFirst[0 * n + 2] = letterbox.padX + letterbox.contentW * 0.80f
        flatChannelFirst[1 * n + 2] = letterbox.padY + letterbox.contentH * 0.80f
        flatChannelFirst[2 * n + 2] = letterbox.contentW * 0.20f
        flatChannelFirst[3 * n + 2] = letterbox.contentH * 0.10f
        flatChannelFirst[4 * n + 2] = 0.15f

        val kept = com.example.data.vision.BubbleDetector.postprocessOutput(
            flatOutput = flatChannelFirst,
            outputShape = intArrayOf(1, 5, n),
            letterbox = letterbox
        )
        assertEquals(1, kept.size)
        assertEquals(0.50f, kept[0].centerX, 0.01f)
        assertEquals(0.25f, kept[0].centerY, 0.01f)
        assertEquals(0.20f, kept[0].width, 0.01f)
        assertEquals(0.10f, kept[0].height, 0.01f)

        // [1, 2, 6] NMS=True normalized format
        val nmsSix = floatArrayOf(
            0.1f, 0.1f, 0.3f, 0.2f, 0.82f, 0f,
            0.6f, 0.6f, 0.8f, 0.7f, 0.18f, 0f
        )
        val squareSpec = com.example.data.vision.BubbleDetector.computeLetterboxSpec(1024, 1024, 1024, 1024)
        val nmsKept = com.example.data.vision.BubbleDetector.postprocessOutput(
            flatOutput = nmsSix,
            outputShape = intArrayOf(1, 2, 6),
            letterbox = squareSpec
        )
        assertEquals(1, nmsKept.size)
        assertEquals(0.20f, nmsKept[0].centerX, 0.005f)
        assertEquals(0.15f, nmsKept[0].centerY, 0.005f)
    }

    @Test
    fun `bubble detector adaptive resolution honors lightweight override and Room cache re-sorts on direction switch`() = runBlocking {
        assertEquals(1024, com.example.data.vision.BubbleDetector.resolveTargetResolution(null, forceLightweight = false))
        assertEquals(640, com.example.data.vision.BubbleDetector.resolveTargetResolution(null, forceLightweight = true))

        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = androidx.room.Room.inMemoryDatabaseBuilder(
            context,
            com.example.data.local.AppDatabase::class.java
        ).allowMainThreadQueries().build()
        val dao = db.libraryDao()

        val docUri = "content://comics/bubble_test.cbz"
        val rawBoxes = listOf(
            com.example.model.NormalizedRect(0.10f, 0.10f, 0.35f, 0.25f),
            com.example.model.NormalizedRect(0.65f, 0.10f, 0.90f, 0.25f)
        )
        dao.upsertDetectedPageBubbles(
            com.example.data.local.DetectedPageBubblesEntity(
                documentUri = docUri,
                pageIndex = 2,
                boxesJson = com.example.data.local.DetectedPageBubblesEntity.encodeBoxesJson(rawBoxes),
                resolutionUsed = 1024
            )
        )

        val restored = dao.getDetectedPageBubbles(docUri, 2)?.toNormalizedRects().orEmpty()
        assertEquals(2, restored.size)

        // Switching reading direction re-orders cached boxes without re-detecting
        val comicOrder = com.example.data.vision.BubbleDetector.sortBubblesByReadingDirection(
            restored,
            com.example.model.ReadingDirection.LEFT_TO_RIGHT
        )
        val mangaOrder = com.example.data.vision.BubbleDetector.sortBubblesByReadingDirection(
            restored,
            com.example.model.ReadingDirection.RIGHT_TO_LEFT
        )
        assertTrue(comicOrder[0].centerX < comicOrder[1].centerX)
        assertTrue(mangaOrder[0].centerX > mangaOrder[1].centerX)

        dao.deleteAllDetectedBubblesForBook(docUri)
        assertEquals(null, dao.getDetectedPageBubbles(docUri, 2))
        db.close()

        val prefs = com.example.data.local.ReaderPreferences()
        assertEquals(false, prefs.lightweightBubbleMode)
        val bubbleBook = com.example.data.local.ComicBookEntity(
            documentUri = docUri,
            folderUri = "f",
            title = "Bubble Test",
            fileName = "bubble.cbz",
            format = "CBZ",
            fileSizeBytes = 1024L,
            pageCount = 10,
            readingMode = com.example.model.ReadingMode.BUBBLE_ZOOM.name
        )
        assertEquals(com.example.model.ReadingMode.BUBBLE_ZOOM, bubbleBook.readingModeEnum())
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
}
