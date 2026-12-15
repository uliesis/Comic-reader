package com.example

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.click
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import com.example.model.ComicType
import com.example.model.PageTurnAnimation
import com.example.model.PanelSwipeAction
import com.example.model.ReadingMode
import com.example.ui.reader.ReaderViewport
import com.example.ui.reader.ZoomState
import com.example.ui.reader.clampFullPageZoomOffset
import com.example.ui.reader.computeFullPageDoubleTapTarget
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class FullPageDoubleTapZoomTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `computeFullPageDoubleTapTarget always uses max of selectedZoomLevel and 1_5f regardless of aspect ratio`() {
        val viewport = Size(1080f, 1920f)
        val center = Offset(540f, 960f)

        listOf(1.5f, 2.0f, 2.5f, 3.0f).forEach { level ->
            val zoomed = computeFullPageDoubleTapTarget(
                currentScale = 1.0f,
                selectedZoomLevel = level,
                tapOffset = center,
                viewportSize = viewport
            )
            assertEquals(level, zoomed.scale, 0.001f)
            assertEquals(Offset.Zero, zoomed.offset)
        }

        // Guard: even if selectedZoomLevel is below 1.5f (e.g. 1.0f or 1.2f), targetScale is >= 1.5f
        val guarded = computeFullPageDoubleTapTarget(
            currentScale = 1.0f,
            selectedZoomLevel = 1.0f,
            tapOffset = Offset(100f, 200f),
            viewportSize = viewport
        )
        assertEquals(1.5f, guarded.scale, 0.001f)
        assertTrue(guarded.scale > 1.01f)

        // Second double-tap when zoomed (> 1.01f) resets cleanly to 1.0f and Offset.Zero
        val reset = computeFullPageDoubleTapTarget(
            currentScale = guarded.scale,
            selectedZoomLevel = 2.5f,
            tapOffset = Offset(100f, 200f),
            viewportSize = viewport
        )
        assertEquals(1.0f, reset.scale, 0.001f)
        assertEquals(Offset.Zero, reset.offset)
    }

    @Test
    fun `clampFullPageZoomOffset keeps zoomed translation inside viewport bounds`() {
        val viewport = Size(1000f, 1500f)
        val scale = 2.5f
        val maxX = (viewport.width * scale - viewport.width) * 0.5f
        val maxY = (viewport.height * scale - viewport.height) * 0.5f

        val clampedPos = clampFullPageZoomOffset(Offset(9999f, 9999f), scale, viewport)
        assertEquals(maxX, clampedPos.x, 0.01f)
        assertEquals(maxY, clampedPos.y, 0.01f)

        val clampedNeg = clampFullPageZoomOffset(Offset(-9999f, -9999f), scale, viewport)
        assertEquals(-maxX, clampedNeg.x, 0.01f)
        assertEquals(-maxY, clampedNeg.y, 0.01f)

        assertEquals(Offset.Zero, clampFullPageZoomOffset(Offset(200f, -300f), 1.0f, viewport))
    }

    @Test
    fun `first double-tap zooms cleanly without bounce, HUD toggle, page turn, or disk reload, and survives recomposition`() {
        val page0 = Bitmap.createBitmap(800, 1200, Bitmap.Config.ARGB_8888)
        val page0Updated = Bitmap.createBitmap(800, 1200, Bitmap.Config.ARGB_8888)
        var activeBitmap by mutableStateOf(page0)
        var zoomStates by mutableStateOf<Map<Int, ZoomState>>(emptyMap())
        var hudToggleCalls = 0
        var stepNextCalls = 0
        var stepPrevCalls = 0
        var highResRequests = 0

        composeRule.setContent {
            Box(modifier = Modifier.size(400.dp, 600.dp)) {
                ReaderViewport(
                    bitmap = activeBitmap,
                    comicId = "comic://zoom-first-try",
                    currentPage = 0,
                    pageCount = 3,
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
                    onPageZoomStateChange = { idx, state ->
                        zoomStates = zoomStates + (idx to state)
                    },
                    onRequestHighRes = { highResRequests++ },
                    onStepNext = { stepNextCalls++ },
                    onStepPrev = { stepPrevCalls++ },
                    onToggleGuidedMode = {},
                    onToggleHud = { hudToggleCalls++ }
                )
            }
        }
        composeRule.waitForIdle()

        // First double-tap on right side -> zooms directly to 2.5f, NEVER toggles HUD, NEVER turns page, NEVER reloads bitmap
        composeRule.onRoot().performTouchInput {
            doubleClick(position = Offset(width * 0.80f, height * 0.40f), delayMillis = 80L)
        }
        composeRule.mainClock.advanceTimeBy(400L)
        composeRule.waitForIdle()

        val afterFirst = zoomStates[0]
        assertTrue("Expected zoom state to persist after first double-tap", afterFirst != null)
        assertEquals(2.5f, afterFirst!!.scale, 0.01f)
        assertEquals(0, hudToggleCalls)
        assertEquals(0, stepNextCalls)
        assertEquals(0, stepPrevCalls)
        assertEquals(0, highResRequests)

        // Simulate same-page recomposition with a fresh bitmap instance -> zoom MUST stay at 2.5f (no bounce/reset!)
        composeRule.runOnUiThread {
            activeBitmap = page0Updated
        }
        composeRule.mainClock.advanceTimeBy(300L)
        composeRule.waitForIdle()
        assertEquals(2.5f, zoomStates[0]?.scale ?: 0f, 0.01f)

        // Single tap while zoomed toggles HUD only (does not turn page or reset zoom)
        composeRule.onRoot().performTouchInput {
            click(Offset(width * 0.90f, height * 0.50f))
        }
        composeRule.mainClock.advanceTimeBy(500L)
        composeRule.waitForIdle()
        assertEquals(1, hudToggleCalls)
        assertEquals(0, stepNextCalls)
        assertEquals(2.5f, zoomStates[0]?.scale ?: 0f, 0.01f)

        // Second double-tap returns smoothly to 1.0f without toggling HUD or turning page
        composeRule.onRoot().performTouchInput {
            doubleClick(position = Offset(width * 0.50f, height * 0.50f), delayMillis = 80L)
        }
        composeRule.mainClock.advanceTimeBy(400L)
        composeRule.waitForIdle()

        assertEquals(1.0f, zoomStates[0]?.scale ?: 0f, 0.01f)
        assertEquals(Offset.Zero, zoomStates[0]?.offset)
        assertEquals(1, hudToggleCalls)
        assertEquals(0, stepNextCalls)
        assertEquals(0, highResRequests)

        page0.recycle()
        page0Updated.recycle()
    }

    @Test
    fun `unusual aspect ratio and low resolution pages still zoom on first double-tap`() {
        val wideDoublePage = Bitmap.createBitmap(2400, 900, Bitmap.Config.ARGB_8888)
        val narrowTallPage = Bitmap.createBitmap(450, 1800, Bitmap.Config.ARGB_8888)
        val tinyLowResPage = Bitmap.createBitmap(300, 400, Bitmap.Config.ARGB_8888)

        val cases = listOf(
            wideDoublePage to 2.0f,
            narrowTallPage to 1.5f,
            tinyLowResPage to 3.0f
        )

        var activeBitmap by mutableStateOf(wideDoublePage)
        var currentPage by mutableIntStateOf(0)
        var zoomLevel by mutableStateOf(2.0f)
        var zoomStates by mutableStateOf<Map<Int, ZoomState>>(emptyMap())

        composeRule.setContent {
            Box(modifier = Modifier.size(400.dp, 600.dp)) {
                ReaderViewport(
                    bitmap = activeBitmap,
                    comicId = "comic://unusual-aspect",
                    currentPage = currentPage,
                    pageCount = 3,
                    analysis = null,
                    readingMode = ReadingMode.FULL_PAGE,
                    comicType = ComicType.COMIC,
                    currentStepIndex = 0,
                    showPanelGuides = false,
                    dimOutsidePanel = false,
                    autoRotateWidePanels = false,
                    panelSwipeAction = PanelSwipeAction.CHANGE_PANEL,
                    doubleTapZoomScale = zoomLevel,
                    pageTurnAnimation = PageTurnAnimation.BOOK_FLIP,
                    eInkMode = false,
                    isFullPagePeek = false,
                    accentColor = Color.Blue,
                    onAccentColor = Color.White,
                    secondaryAccentColor = Color.Cyan,
                    pageZoomStates = zoomStates,
                    onPageZoomStateChange = { idx, state ->
                        zoomStates = zoomStates + (idx to state)
                    },
                    onStepNext = {},
                    onStepPrev = {},
                    onToggleGuidedMode = {},
                    onToggleHud = {}
                )
            }
        }

        cases.forEachIndexed { pageIdx, (bmp, expectedZoom) ->
            composeRule.runOnUiThread {
                zoomStates = zoomStates + (pageIdx to ZoomState())
                activeBitmap = bmp
                zoomLevel = expectedZoom
                currentPage = pageIdx
            }
            composeRule.waitForIdle()

            composeRule.onRoot().performTouchInput {
                doubleClick(position = Offset(width * 0.35f, height * 0.65f), delayMillis = 80L)
            }
            composeRule.mainClock.advanceTimeBy(400L)
            composeRule.waitForIdle()

            val persisted = zoomStates[pageIdx]
            assertTrue("Expected non-null zoom for page $pageIdx", persisted != null)
            assertEquals(expectedZoom, persisted!!.scale, 0.01f)
            assertTrue(persisted.scale > 1.01f)
        }

        wideDoublePage.recycle()
        narrowTallPage.recycle()
        tinyLowResPage.recycle()
    }

    @Test
    fun `eInkMode applies double-tap zoom and reset instantaneously without waiting for tween`() {
        val page0 = Bitmap.createBitmap(600, 900, Bitmap.Config.ARGB_8888)
        var zoomStates by mutableStateOf<Map<Int, ZoomState>>(emptyMap())

        composeRule.mainClock.autoAdvance = false

        composeRule.setContent {
            Box(modifier = Modifier.size(400.dp, 600.dp)) {
                ReaderViewport(
                    bitmap = page0,
                    comicId = "comic://eink-zoom",
                    currentPage = 0,
                    pageCount = 2,
                    analysis = null,
                    readingMode = ReadingMode.FULL_PAGE,
                    comicType = ComicType.COMIC,
                    currentStepIndex = 0,
                    showPanelGuides = false,
                    dimOutsidePanel = false,
                    autoRotateWidePanels = false,
                    panelSwipeAction = PanelSwipeAction.CHANGE_PANEL,
                    doubleTapZoomScale = 2.0f,
                    pageTurnAnimation = PageTurnAnimation.BOOK_FLIP,
                    eInkMode = true,
                    isFullPagePeek = false,
                    accentColor = Color.Black,
                    onAccentColor = Color.White,
                    secondaryAccentColor = Color.Gray,
                    pageZoomStates = zoomStates,
                    onPageZoomStateChange = { idx, state ->
                        zoomStates = zoomStates + (idx to state)
                    },
                    onStepNext = {},
                    onStepPrev = {},
                    onToggleGuidedMode = {},
                    onToggleHud = {}
                )
            }
        }
        composeRule.mainClock.advanceTimeBy(16L)

        composeRule.onRoot().performTouchInput {
            doubleClick(position = Offset(width * 0.50f, height * 0.50f), delayMillis = 60L)
        }
        // Only 1 frame after double-tap (far less than 250ms tween) -> already zoomed in E-Ink mode
        composeRule.mainClock.advanceTimeBy(16L)
        assertEquals(2.0f, zoomStates[0]?.scale ?: 0f, 0.01f)

        composeRule.onRoot().performTouchInput {
            doubleClick(position = Offset(width * 0.50f, height * 0.50f), delayMillis = 60L)
        }
        composeRule.mainClock.advanceTimeBy(16L)
        assertEquals(1.0f, zoomStates[0]?.scale ?: 0f, 0.01f)

        page0.recycle()
    }

    @Test
    fun `changing page resets zoom on the newly active page and when returning to the previous page`() {
        val page0 = Bitmap.createBitmap(600, 900, Bitmap.Config.ARGB_8888)
        val page1 = Bitmap.createBitmap(600, 900, Bitmap.Config.ARGB_8888)
        var currentPage by mutableIntStateOf(0)
        var zoomStates by mutableStateOf<Map<Int, ZoomState>>(emptyMap())

        fun switchPage(nextPage: Int) {
            // Mirrors ReaderViewModel.onActivePageChangedForZoom: reset zoom for target page BEFORE emitting new currentPage
            zoomStates = zoomStates + (nextPage to ZoomState(1.0f, Offset.Zero))
            currentPage = nextPage
        }

        composeRule.setContent {
            Box(modifier = Modifier.size(400.dp, 600.dp)) {
                ReaderViewport(
                    bitmap = if (currentPage == 0) page0 else page1,
                    comicId = "comic://page-change-reset",
                    currentPage = currentPage,
                    pageCount = 2,
                    analysis = null,
                    readingMode = ReadingMode.FULL_PAGE,
                    comicType = ComicType.COMIC,
                    currentStepIndex = 0,
                    showPanelGuides = false,
                    dimOutsidePanel = false,
                    autoRotateWidePanels = false,
                    panelSwipeAction = PanelSwipeAction.CHANGE_PANEL,
                    doubleTapZoomScale = 2.5f,
                    pageTurnAnimation = PageTurnAnimation.NONE,
                    eInkMode = false,
                    isFullPagePeek = false,
                    accentColor = Color.Blue,
                    onAccentColor = Color.White,
                    secondaryAccentColor = Color.Cyan,
                    pageZoomStates = zoomStates,
                    onPageZoomStateChange = { idx, state ->
                        zoomStates = zoomStates + (idx to state)
                    },
                    onStepNext = {},
                    onStepPrev = {},
                    onToggleGuidedMode = {},
                    onToggleHud = {}
                )
            }
        }
        composeRule.waitForIdle()

        // Zoom page 0
        composeRule.onRoot().performTouchInput {
            doubleClick(position = Offset(width * 0.50f, height * 0.50f), delayMillis = 80L)
        }
        composeRule.mainClock.advanceTimeBy(400L)
        composeRule.waitForIdle()
        assertEquals(2.5f, zoomStates[0]?.scale ?: 0f, 0.01f)

        // Move to page 1 -> page 1 starts at 1.0f
        composeRule.runOnUiThread { switchPage(1) }
        composeRule.waitForIdle()
        assertEquals(1.0f, zoomStates[1]?.scale ?: 0f, 0.01f)

        // Return to page 0 -> page 0 starts reset at 1.0f, and first double-tap zooms it right back to 2.5f
        composeRule.runOnUiThread { switchPage(0) }
        composeRule.waitForIdle()
        assertEquals(1.0f, zoomStates[0]?.scale ?: 0f, 0.01f)

        composeRule.onRoot().performTouchInput {
            doubleClick(position = Offset(width * 0.50f, height * 0.50f), delayMillis = 80L)
        }
        composeRule.mainClock.advanceTimeBy(400L)
        composeRule.waitForIdle()
        assertEquals(2.5f, zoomStates[0]?.scale ?: 0f, 0.01f)

        page0.recycle()
        page1.recycle()
    }
}
