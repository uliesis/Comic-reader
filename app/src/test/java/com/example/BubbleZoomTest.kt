package com.example

import android.graphics.Bitmap
import android.graphics.RectF
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import com.example.data.vision.BubbleCornerStyle
import com.example.data.vision.BubbleTextBlockProvider
import com.example.data.vision.BubbleZoomDetector
import com.example.data.vision.DetectedBubble
import com.example.model.ComicType
import com.example.model.NormalizedRect
import com.example.model.PageTurnAnimation
import com.example.model.PanelSwipeAction
import com.example.model.ReadingMode
import com.example.ui.library.ReadingModeSelectorBlock
import com.example.ui.reader.DisplayedPageSlot
import com.example.ui.reader.ReaderViewport
import com.example.ui.reader.SpreadSlot
import com.example.ui.reader.ZoomState
import com.example.ui.reader.computeBubbleOriginRect
import com.example.ui.reader.computeBubblePopupTargetRect
import com.example.ui.reader.findDisplayedSlotForTap
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class BubbleZoomTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `detector expands rounded speech bubble and rectangular caption box over artwork and merges overlapping text`() = runBlocking {
        val width = 400
        val height = 600
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val pixels = IntArray(width * height) { android.graphics.Color.rgb(28, 34, 48) }

        // White rounded/oval speech bubble centered around (122, 135), rx=74, ry=51 + 6px black outline + dark lettering
        val cxOval = 122f
        val cyOval = 135f
        val rxOuter = 76f
        val ryOuter = 53f
        val rxInner = 69f
        val ryInner = 46f
        for (y in 75..195) {
            for (x in 40..204) {
                val nxOut = (x - cxOval) / rxOuter
                val nyOut = (y - cyOval) / ryOuter
                val nxIn = (x - cxOval) / rxInner
                val nyIn = (y - cyOval) / ryInner
                if (nxIn * nxIn + nyIn * nyIn <= 1f) {
                    pixels[y * width + x] = android.graphics.Color.WHITE
                } else if (nxOut * nxOut + nyOut * nyOut <= 1f) {
                    pixels[y * width + x] = android.graphics.Color.BLACK
                }
            }
        }
        // Dark lettering stripes inside speech bubble to ensure dominant color estimator skips ink strokes
        for (y in 120..124) {
            for (x in 92..148) {
                if ((x % 7) < 3) pixels[y * width + x] = android.graphics.Color.BLACK
            }
        }

        // Yellow rectangular narration box x: 204..364, y: 360..480 with 5px black outline
        for (y in 360..480) {
            for (x in 204..364) {
                val isBorder = x < 209 || x > 359 || y < 365 || y > 475
                pixels[y * width + x] = if (isBorder) {
                    android.graphics.Color.BLACK
                } else {
                    android.graphics.Color.rgb(245, 224, 96)
                }
            }
        }
        bmp.setPixels(pixels, 0, width, 0, 0, width, height)

        // Simulated OCR split into two nearby text boxes inside the same oval + one text box inside yellow caption
        val fakeProvider = object : BubbleTextBlockProvider {
            override suspend fun detectTextBlocks(bitmap: Bitmap): List<NormalizedRect> = listOf(
                NormalizedRect(0.22f, 0.19f, 0.39f, 0.23f),
                NormalizedRect(0.24f, 0.21f, 0.38f, 0.25f),
                NormalizedRect(0.56f, 0.63f, 0.86f, 0.75f)
            )
        }

        val detector = BubbleZoomDetector(fakeProvider)
        val bubbles = detector.detectBubbles(bitmap = bmp, pageIndex = 0, cacheKey = "test-page-0")

        assertEquals("Bubbles: $bubbles", 2, bubbles.size)

        val speechBubble = bubbles.first { it.bounds.centerY < 0.5f }
        assertTrue("Expected speechBubble boxed: $speechBubble | all=$bubbles", speechBubble.isBoxedOrBalloon)
        assertEquals(BubbleCornerStyle.ROUNDED, speechBubble.cornerStyle)
        // Expanded well beyond tight text bounds to enclose the drawn oval
        assertTrue("Expected speechBubble width > 0.30: $speechBubble", speechBubble.bounds.width > 0.30f)
        assertTrue("Expected speechBubble height > 0.14: $speechBubble", speechBubble.bounds.height > 0.14f)

        val captionBubble = bubbles.first { it.bounds.centerY > 0.5f }
        assertTrue("Expected captionBubble boxed: $captionBubble", captionBubble.isBoxedOrBalloon)
        assertEquals(BubbleCornerStyle.RECTANGULAR, captionBubble.cornerStyle)
        assertTrue("Expected caption left in 0.48..0.54: $captionBubble", captionBubble.bounds.left in 0.48f..0.54f)
        assertTrue("Expected caption right in 0.88..0.94: $captionBubble", captionBubble.bounds.right in 0.88f..0.94f)

        // Hit testing checks
        val hitSpeech = BubbleZoomDetector.findBubbleAt(bubbles, 0.30f, 0.22f)
        assertNotNull(hitSpeech)
        assertEquals(speechBubble.bounds, hitSpeech!!.bounds)

        val hitSlopCaption = BubbleZoomDetector.findBubbleAt(bubbles, 0.945f, 0.70f, touchSlop = 0.03f)
        assertNotNull(hitSlopCaption)
        assertEquals(captionBubble.bounds, hitSlopCaption!!.bounds)

        val miss = BubbleZoomDetector.findBubbleAt(bubbles, 0.10f, 0.90f)
        assertNull(miss)

        bmp.recycle()
    }

    @Test
    fun `overlay math maps two-page spread slots and keeps enlarged target inside viewport`() {
        val leftBmp = Bitmap.createBitmap(400, 600, Bitmap.Config.ARGB_8888)
        val rightBmp = Bitmap.createBitmap(400, 600, Bitmap.Config.ARGB_8888)
        val slots = listOf(
            DisplayedPageSlot(
                pageIndex = 1,
                bitmap = leftBmp,
                imageBitmap = leftBmp.asImageBitmap(),
                screenRect = RectF(100f, 40f, 500f, 640f)
            ),
            DisplayedPageSlot(
                pageIndex = 2,
                bitmap = rightBmp,
                imageBitmap = rightBmp.asImageBitmap(),
                screenRect = RectF(500f, 40f, 900f, 640f)
            )
        )

        val leftHit = findDisplayedSlotForTap(Offset(220f, 160f), slots)
        assertNotNull(leftHit)
        assertEquals(1, leftHit!!.slot.pageIndex)
        assertEquals(0.30f, leftHit.normX, 0.01f)
        assertEquals(0.20f, leftHit.normY, 0.01f)

        val rightHit = findDisplayedSlotForTap(Offset(700f, 400f), slots)
        assertNotNull(rightHit)
        assertEquals(2, rightHit!!.slot.pageIndex)
        assertEquals(0.50f, rightHit.normX, 0.01f)
        assertEquals(0.60f, rightHit.normY, 0.01f)

        // Small bubble near top-right corner expands while remaining clamped inside [margin..viewport-margin]
        val origin = computeBubbleOriginRect(
            slotRect = slots[1].screenRect,
            bubbleBounds = NormalizedRect(0.75f, 0.02f, 0.98f, 0.16f)
        )
        val target = computeBubblePopupTargetRect(
            originRect = origin,
            viewportW = 1000f,
            viewportH = 680f,
            marginPx = 16f,
            preferredZoom = 2.4f
        )
        assertTrue(target.width() > origin.width() * 2f)
        assertTrue(target.left >= 16f)
        assertTrue(target.top >= 16f)
        assertTrue(target.right <= 1000f - 16f)
        assertTrue(target.bottom <= 680f - 16f)

        leftBmp.recycle()
        rightBmp.recycle()
    }

    @Test
    fun `single page Bubble Zoom opens popup on bubble double-tap, closes on single-tap, and falls back on empty art`() {
        val page0 = Bitmap.createBitmap(800, 1200, Bitmap.Config.ARGB_8888)
        val bubble = DetectedBubble(
            pageIndex = 0,
            bounds = NormalizedRect(0.20f, 0.20f, 0.60f, 0.36f),
            textBounds = NormalizedRect(0.24f, 0.23f, 0.56f, 0.33f),
            isBoxedOrBalloon = true,
            cornerStyle = BubbleCornerStyle.ROUNDED
        )
        var zoomStates by mutableStateOf<Map<Int, ZoomState>>(emptyMap())
        var hudToggles = 0
        var stepNextCalls = 0

        composeRule.setContent {
            Box(modifier = Modifier.size(400.dp, 600.dp)) {
                ReaderViewport(
                    bitmap = page0,
                    comicId = "comic://bubble-single",
                    currentPage = 0,
                    pageCount = 2,
                    analysis = null,
                    readingMode = ReadingMode.BUBBLE_ZOOM,
                    comicType = ComicType.COMIC,
                    currentStepIndex = 0,
                    showPanelGuides = true,
                    dimOutsidePanel = false,
                    autoRotateWidePanels = false,
                    panelSwipeAction = PanelSwipeAction.CHANGE_PANEL,
                    doubleTapZoomScale = 2.5f,
                    pageTurnAnimation = PageTurnAnimation.BOOK_FLIP,
                    eInkMode = false,
                    isFullPagePeek = false,
                    accentColor = Color.Blue,
                    onAccentColor = Color.White,
                    secondaryAccentColor = Color.Cyan,
                    pageZoomStates = zoomStates,
                    onPageZoomStateChange = { idx, state -> zoomStates = zoomStates + (idx to state) },
                    pageBubbles = mapOf(0 to listOf(bubble)),
                    onStepNext = { stepNextCalls++ },
                    onStepPrev = {},
                    onToggleGuidedMode = {},
                    onToggleHud = { hudToggles++ }
                )
            }
        }
        composeRule.waitForIdle()

        // Double-tap inside bubble -> opens bubble popup, does NOT zoom whole page or toggle HUD
        composeRule.onRoot().performTouchInput {
            doubleClick(position = Offset(width * 0.40f, height * 0.28f), delayMillis = 80L)
        }
        composeRule.mainClock.advanceTimeBy(400L)
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("bubble_zoom_popup_card").assertIsDisplayed()
        assertNull(zoomStates[0])
        assertEquals(0, hudToggles)
        assertEquals(0, stepNextCalls)

        // Single-tap anywhere while bubble is open -> dismisses popup without turning page or toggling HUD
        composeRule.onRoot().performTouchInput {
            click(position = Offset(width * 0.85f, height * 0.50f))
        }
        composeRule.mainClock.advanceTimeBy(400L)
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("bubble_zoom_popup_card").assertDoesNotExist()
        assertEquals(0, hudToggles)
        assertEquals(0, stepNextCalls)

        // Double-tap empty artwork outside bubble -> falls back to normal Full Page zoom (2.5f)
        composeRule.onRoot().performTouchInput {
            doubleClick(position = Offset(width * 0.50f, height * 0.82f), delayMillis = 80L)
        }
        composeRule.mainClock.advanceTimeBy(400L)
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("bubble_zoom_popup_card").assertDoesNotExist()
        assertEquals(2.5f, zoomStates[0]?.scale ?: 0f, 0.01f)

        page0.recycle()
    }

    @Test
    fun `two-page spread Bubble Zoom works on both left and right pages`() {
        val leftBmp = Bitmap.createBitmap(600, 900, Bitmap.Config.ARGB_8888)
        val rightBmp = Bitmap.createBitmap(600, 900, Bitmap.Config.ARGB_8888)
        val spread = SpreadSlot(
            spreadIndex = 1,
            readingOrderPages = listOf(1, 2),
            leftPageIndex = 1,
            rightPageIndex = 2
        )
        val leftBubble = DetectedBubble(
            pageIndex = 1,
            bounds = NormalizedRect(0.20f, 0.20f, 0.70f, 0.40f),
            textBounds = NormalizedRect(0.25f, 0.24f, 0.65f, 0.36f),
            isBoxedOrBalloon = true,
            cornerStyle = BubbleCornerStyle.ROUNDED
        )
        val rightBubble = DetectedBubble(
            pageIndex = 2,
            bounds = NormalizedRect(0.25f, 0.55f, 0.75f, 0.75f),
            textBounds = NormalizedRect(0.30f, 0.59f, 0.70f, 0.71f),
            isBoxedOrBalloon = true,
            cornerStyle = BubbleCornerStyle.RECTANGULAR
        )

        composeRule.setContent {
            // Exact 4:3 spread container fitting within default Robolectric viewport: left half = page 1, right half = page 2
            Box(modifier = Modifier.size(320.dp, 240.dp)) {
                ReaderViewport(
                    bitmap = leftBmp,
                    comicId = "comic://bubble-spread",
                    currentPage = 1,
                    pageCount = 4,
                    analysis = null,
                    readingMode = ReadingMode.BUBBLE_ZOOM,
                    comicType = ComicType.COMIC,
                    currentStepIndex = 0,
                    showPanelGuides = false,
                    dimOutsidePanel = false,
                    autoRotateWidePanels = false,
                    panelSwipeAction = PanelSwipeAction.CHANGE_PANEL,
                    doubleTapZoomScale = 2.5f,
                    pageTurnAnimation = PageTurnAnimation.BOOK_FLIP,
                    eInkMode = false,
                    isFullPagePeek = false,
                    isTwoPageSpreadActive = true,
                    activeSpread = spread,
                    spreadSecondaryBitmap = rightBmp,
                    accentColor = Color.Blue,
                    onAccentColor = Color.White,
                    secondaryAccentColor = Color.Cyan,
                    pageBubbles = mapOf(
                        1 to listOf(leftBubble),
                        2 to listOf(rightBubble)
                    ),
                    onStepNext = {},
                    onStepPrev = {},
                    onToggleGuidedMode = {},
                    onToggleHud = {}
                )
            }
        }
        composeRule.waitForIdle()

        // Double-tap left page bubble (~x=22% of spread width, y=30% of spread height)
        composeRule.onRoot().performTouchInput {
            doubleClick(position = Offset(width * 0.22f, height * 0.30f), delayMillis = 80L)
        }
        composeRule.mainClock.advanceTimeBy(400L)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("bubble_zoom_popup_card").assertIsDisplayed()

        // Single-tap dismisses left bubble
        composeRule.onRoot().performTouchInput {
            click(position = Offset(width * 0.10f, height * 0.85f))
        }
        composeRule.mainClock.advanceTimeBy(400L)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("bubble_zoom_popup_card").assertDoesNotExist()

        // Double-tap right page bubble (~x=75% of spread width, y=65% of spread height)
        var rootSizeInfo = ""
        composeRule.onRoot().performTouchInput {
            rootSizeInfo = "w=$width h=$height"
            doubleClick(position = Offset(width * 0.75f, height * 0.65f), delayMillis = 80L)
        }
        composeRule.mainClock.advanceTimeBy(400L)
        composeRule.waitForIdle()
        val popupNodes = composeRule.onAllNodes(androidx.compose.ui.test.hasTestTag("bubble_zoom_popup_card")).fetchSemanticsNodes()
        assertTrue("Popup not displayed on right spread tap ($rootSizeInfo), nodes=${popupNodes.size}", popupNodes.isNotEmpty())
        composeRule.onNodeWithTag("bubble_zoom_popup_card").assertIsDisplayed()

        leftBmp.recycle()
        rightBmp.recycle()
    }

    @Test
    fun `Full Page mode never triggers Bubble Zoom even when page bubbles are cached`() {
        val page0 = Bitmap.createBitmap(800, 1200, Bitmap.Config.ARGB_8888)
        val bubble = DetectedBubble(
            pageIndex = 0,
            bounds = NormalizedRect(0.20f, 0.20f, 0.60f, 0.36f),
            textBounds = NormalizedRect(0.24f, 0.23f, 0.56f, 0.33f),
            isBoxedOrBalloon = true
        )
        var zoomStates by mutableStateOf<Map<Int, ZoomState>>(emptyMap())

        composeRule.setContent {
            Box(modifier = Modifier.size(400.dp, 600.dp)) {
                ReaderViewport(
                    bitmap = page0,
                    comicId = "comic://full-page-isolation",
                    currentPage = 0,
                    pageCount = 1,
                    analysis = null,
                    readingMode = ReadingMode.FULL_PAGE,
                    comicType = ComicType.COMIC,
                    currentStepIndex = 0,
                    showPanelGuides = false,
                    dimOutsidePanel = false,
                    autoRotateWidePanels = false,
                    panelSwipeAction = PanelSwipeAction.CHANGE_PANEL,
                    doubleTapZoomScale = 2.5f,
                    pageTurnAnimation = PageTurnAnimation.BOOK_FLIP,
                    eInkMode = false,
                    isFullPagePeek = false,
                    accentColor = Color.Blue,
                    onAccentColor = Color.White,
                    secondaryAccentColor = Color.Cyan,
                    pageZoomStates = zoomStates,
                    onPageZoomStateChange = { idx, state -> zoomStates = zoomStates + (idx to state) },
                    pageBubbles = mapOf(0 to listOf(bubble)),
                    onStepNext = {},
                    onStepPrev = {},
                    onToggleGuidedMode = {},
                    onToggleHud = {}
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onRoot().performTouchInput {
            doubleClick(position = Offset(width * 0.40f, height * 0.28f), delayMillis = 80L)
        }
        composeRule.mainClock.advanceTimeBy(400L)
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("bubble_zoom_popup_card").assertDoesNotExist()
        assertEquals(2.5f, zoomStates[0]?.scale ?: 0f, 0.01f)
        assertFalse(ReadingMode.FULL_PAGE == ReadingMode.BUBBLE_ZOOM)

        page0.recycle()
    }

    @Test
    fun `ReadingModeSelectorBlock renders all three modes and selects Bubble Zoom`() {
        var selectedMode by mutableStateOf(ReadingMode.FULL_PAGE)

        composeRule.setContent {
            MaterialTheme {
                ReadingModeSelectorBlock(
                    selectedMode = selectedMode,
                    onSelectMode = { selectedMode = it }
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("mode_full_page_option").assertIsDisplayed()
        composeRule.onNodeWithTag("mode_bubble_zoom_option").assertIsDisplayed()
        composeRule.onNodeWithTag("mode_panel_by_panel_option").assertIsDisplayed()

        composeRule.onNodeWithTag("mode_bubble_zoom_option").performClick()
        composeRule.waitForIdle()
        assertEquals(ReadingMode.BUBBLE_ZOOM, selectedMode)
    }
}
