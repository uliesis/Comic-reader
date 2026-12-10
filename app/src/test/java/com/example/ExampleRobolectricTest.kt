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
    fun `detector orders panels and speech bubbles L-to-R for Comic and R-to-L for Manga with full-page bookends`() = runBlocking {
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

        // Bubbles in top-left panel should be detected first in Comic L->R mode, bookended by full-page overview steps
        assertTrue(comicResult.bubbleSteps.first().isFullPageOverview)
        assertTrue(comicResult.bubbleSteps.last().isFullPageOverview)
        val nonFallbackBubbles = comicResult.bubbleSteps.filter { !it.isFullPageOverview && !it.isFallbackZone }
        assertTrue("Expected detected speech bubbles, got ${comicResult.bubbleSteps}", nonFallbackBubbles.isNotEmpty())
        assertTrue(nonFallbackBubbles.first().bubbleBounds.centerX < 0.5f)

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
        assertTrue(mangaResult.bubbleSteps.first().isFullPageOverview)
        assertTrue(mangaResult.bubbleSteps.last().isFullPageOverview)
        val mangaRealBubbles = mangaResult.bubbleSteps.filter { !it.isFullPageOverview && !it.isFallbackZone }
        assertTrue(mangaRealBubbles.first().bubbleBounds.centerX > 0.5f)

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
        assertEquals(false, defaults.autoZoomSmallBubblesInPanelMode)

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
    fun `buildEffectivePanelSteps expands only small speech balloons and respects setting toggle`() {
        val widePanel = com.example.model.DetectedPanel(
            index = 0,
            bounds = com.example.model.NormalizedRect(0.05f, 0.05f, 0.95f, 0.30f),
            bubbles = listOf(
                // Small genuine speech balloon -> should zoom (~12% of screen width at panel zoom ~1.02x)
                com.example.model.DetectedBubble(
                    index = 0,
                    panelIndex = 0,
                    bounds = com.example.model.NormalizedRect(0.10f, 0.08f, 0.22f, 0.16f),
                    isFallbackZone = false,
                    isSpeechBalloon = true
                ),
                // General non-balloon text (CLASS_TEXT / SFX) -> MUST be ignored
                com.example.model.DetectedBubble(
                    index = 1,
                    panelIndex = 0,
                    bounds = com.example.model.NormalizedRect(0.35f, 0.10f, 0.45f, 0.18f),
                    isFallbackZone = false,
                    isSpeechBalloon = false
                ),
                // Second small genuine speech balloon -> should zoom after the first
                com.example.model.DetectedBubble(
                    index = 2,
                    panelIndex = 0,
                    bounds = com.example.model.NormalizedRect(0.65f, 0.09f, 0.78f, 0.18f),
                    isFallbackZone = false,
                    isSpeechBalloon = true
                )
            )
        )
        val regularPanel = com.example.model.DetectedPanel(
            index = 1,
            bounds = com.example.model.NormalizedRect(0.05f, 0.35f, 0.50f, 0.75f),
            bubbles = listOf(
                // Already large speech balloon in zoomed panel (0.28 * ~2.04 = ~57% of screen width) -> NOT small
                com.example.model.DetectedBubble(
                    index = 0,
                    panelIndex = 1,
                    bounds = com.example.model.NormalizedRect(0.10f, 0.38f, 0.38f, 0.52f),
                    isFallbackZone = false,
                    isSpeechBalloon = true
                ),
                // Tiny speech balloon in regular panel (0.10 * ~2.04 = ~20% of screen width) -> SMALL, zooms even on non-rotated panels
                com.example.model.DetectedBubble(
                    index = 1,
                    panelIndex = 1,
                    bounds = com.example.model.NormalizedRect(0.36f, 0.55f, 0.46f, 0.63f),
                    isFallbackZone = false,
                    isSpeechBalloon = true
                )
            )
        )
        val fallbackPanel = com.example.model.DetectedPanel(
            index = 2,
            bounds = com.example.model.NormalizedRect(0.55f, 0.35f, 0.95f, 0.75f),
            bubbles = listOf(
                // Synthetic fallback zone -> MUST be ignored even if small
                com.example.model.DetectedBubble(
                    index = 0,
                    panelIndex = 2,
                    bounds = com.example.model.NormalizedRect(0.60f, 0.40f, 0.70f, 0.50f),
                    isFallbackZone = true,
                    isSpeechBalloon = false
                )
            )
        )

        val baseSteps = listOf(
            com.example.model.PanelFocusStep(0, null, com.example.model.NormalizedRect(0f, 0f, 1f, 1f), true),
            com.example.model.PanelFocusStep(1, 0, widePanel.bounds, false),
            com.example.model.PanelFocusStep(2, 1, regularPanel.bounds, false),
            com.example.model.PanelFocusStep(3, 2, fallbackPanel.bounds, false),
            com.example.model.PanelFocusStep(4, null, com.example.model.NormalizedRect(0f, 0f, 1f, 1f), true)
        )
        val analysis = com.example.model.PageAnalysisResult(
            pageIndex = 0,
            imageWidth = 1000,
            imageHeight = 1500,
            panels = listOf(widePanel, regularPanel, fallbackPanel),
            panelSteps = baseSteps,
            bubbleSteps = emptyList(),
            readingDirection = com.example.model.ReadingDirection.LEFT_TO_RIGHT
        )

        // Disabled by default: returns exact base steps
        val disabled = PanelAndBubbleDetector.buildEffectivePanelSteps(
            analysis = analysis,
            autoZoomSmallBubbles = false,
            autoRotateWidePanels = false,
            viewportWidthPx = 1080f,
            viewportHeightPx = 2200f
        )
        assertEquals(baseSteps, disabled)

        // Enabled with autoRotateWidePanels = false:
        // Overview -> Panel 0 -> P0 Bubble 1 -> P0 Bubble 2 -> Panel 1 -> P1 Tiny Bubble -> Panel 2 -> Overview
        val enabled = PanelAndBubbleDetector.buildEffectivePanelSteps(
            analysis = analysis,
            autoZoomSmallBubbles = true,
            autoRotateWidePanels = false,
            viewportWidthPx = 1080f,
            viewportHeightPx = 2200f
        )
        assertEquals(8, enabled.size)
        assertTrue(enabled[0].isFullPageOverview)
        assertEquals(0, enabled[1].panelIndex)
        assertEquals(null, enabled[1].bubbleBounds)
        assertEquals(widePanel.bubbles[0].bounds, enabled[2].bubbleBounds)
        assertEquals(1, enabled[2].bubbleNumberInPanel)
        assertEquals(widePanel.bubbles[2].bounds, enabled[3].bubbleBounds)
        assertEquals(2, enabled[3].bubbleNumberInPanel)
        assertEquals(1, enabled[4].panelIndex)
        assertEquals(null, enabled[4].bubbleBounds)
        assertEquals(regularPanel.bubbles[1].bounds, enabled[5].bubbleBounds)
        assertEquals(1, enabled[5].bubbleNumberInPanel)
        assertEquals(2, enabled[6].panelIndex)
        assertEquals(null, enabled[6].bubbleBounds)
        assertTrue(enabled[7].isFullPageOverview)

        // Works even when autoRotateWidePanels = true (uses rotated panel screen dimensions)
        val rotatedEnabled = PanelAndBubbleDetector.buildEffectivePanelSteps(
            analysis = analysis,
            autoZoomSmallBubbles = true,
            autoRotateWidePanels = true,
            viewportWidthPx = 1080f,
            viewportHeightPx = 2200f
        )
        assertTrue(rotatedEnabled.any { it.panelIndex == 0 && it.bubbleBounds == widePanel.bubbles[0].bounds })
        assertTrue(rotatedEnabled.any { it.panelIndex == 1 && it.bubbleBounds == regularPanel.bubbles[1].bounds })

        // Single splash page with tiny speech balloon still expands small speech balloon steps
        val splashPanel = com.example.model.DetectedPanel(
            index = 0,
            bounds = com.example.model.NormalizedRect(0f, 0f, 1f, 1f),
            bubbles = listOf(
                com.example.model.DetectedBubble(
                    index = 0,
                    panelIndex = 0,
                    bounds = com.example.model.NormalizedRect(0.20f, 0.20f, 0.34f, 0.28f),
                    isFallbackZone = false,
                    isSpeechBalloon = true
                )
            )
        )
        val splashAnalysis = analysis.copy(
            panels = listOf(splashPanel),
            panelSteps = listOf(
                com.example.model.PanelFocusStep(0, null, com.example.model.NormalizedRect(0f, 0f, 1f, 1f), true)
            )
        )
        val splashSteps = PanelAndBubbleDetector.buildEffectivePanelSteps(
            analysis = splashAnalysis,
            autoZoomSmallBubbles = true,
            autoRotateWidePanels = false,
            viewportWidthPx = 1080f,
            viewportHeightPx = 2200f
        )
        assertEquals(3, splashSteps.size)
        assertEquals(splashPanel.bubbles[0].bounds, splashSteps[1].bubbleBounds)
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
