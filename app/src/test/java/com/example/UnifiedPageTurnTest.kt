package com.example

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import com.example.model.ComicType
import com.example.model.PageTurnAnimation
import com.example.model.PanelSwipeAction
import com.example.model.ReadingMode
import com.example.ui.library.PageTurnAnimationSelectorBlock
import com.example.ui.reader.LocalVolumeKeyController
import com.example.ui.reader.PageTurnHandle
import com.example.ui.reader.ReaderScreen
import com.example.ui.reader.ReaderUiState
import com.example.ui.reader.ReaderViewport
import com.example.ui.reader.VolumeKeyController
import kotlinx.coroutines.delay
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class UnifiedPageTurnTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `edge taps use unified turnPage in Comic LTR and Manga RTL without toggling HUD`() {
        val page0 = Bitmap.createBitmap(400, 600, Bitmap.Config.ARGB_8888)
        val page1 = Bitmap.createBitmap(400, 600, Bitmap.Config.ARGB_8888)
        val page2 = Bitmap.createBitmap(400, 600, Bitmap.Config.ARGB_8888)
        var stepNextCalls = 0
        var stepPrevCalls = 0
        var hudToggleCalls = 0

        composeRule.setContent {
            Box(modifier = Modifier.size(400.dp, 600.dp)) {
                ReaderViewport(
                    bitmap = page1,
                    comicId = "comic://test-ltr",
                    currentPage = 1,
                    pageCount = 3,
                    prevPageBitmap = page0,
                    nextPageBitmap = page2,
                    analysis = null,
                    readingMode = ReadingMode.FULL_PAGE,
                    comicType = ComicType.COMIC,
                    currentStepIndex = 0,
                    showPanelGuides = false,
                    dimOutsidePanel = false,
                    autoRotateWidePanels = false,
                    panelSwipeAction = PanelSwipeAction.CHANGE_PANEL,
                    pageTurnAnimation = PageTurnAnimation.BOOK_FLIP,
                    eInkMode = false,
                    isFullPagePeek = false,
                    accentColor = Color.Blue,
                    onAccentColor = Color.White,
                    secondaryAccentColor = Color.Cyan,
                    onStepNext = { stepNextCalls++ },
                    onStepPrev = { stepPrevCalls++ },
                    onToggleGuidedMode = {},
                    onToggleHud = { hudToggleCalls++ }
                )
            }
        }
        composeRule.waitForIdle()

        // Tap right edge in Comic (LTR) -> next page, never toggles HUD
        composeRule.onRoot().performTouchInput {
            click(Offset(width * 0.90f, height * 0.50f))
        }
        composeRule.mainClock.advanceTimeBy(800L)
        composeRule.waitForIdle()
        assertEquals(1, stepNextCalls)
        assertEquals(0, stepPrevCalls)
        assertEquals(0, hudToggleCalls)

        // Tap left edge in Comic (LTR) -> previous page, never toggles HUD
        composeRule.onRoot().performTouchInput {
            click(Offset(width * 0.10f, height * 0.50f))
        }
        composeRule.mainClock.advanceTimeBy(800L)
        composeRule.waitForIdle()
        assertEquals(1, stepNextCalls)
        assertEquals(1, stepPrevCalls)
        assertEquals(0, hudToggleCalls)

        // Tap center -> toggles HUD only
        composeRule.onRoot().performTouchInput {
            click(Offset(width * 0.50f, height * 0.50f))
        }
        composeRule.mainClock.advanceTimeBy(500L)
        composeRule.waitForIdle()
        assertEquals(1, hudToggleCalls)

        page0.recycle()
        page1.recycle()
        page2.recycle()
    }

    @Test
    fun `edge taps in Manga RTL advance on left edge and retreat on right edge without toggling HUD`() {
        val page0 = Bitmap.createBitmap(400, 600, Bitmap.Config.ARGB_8888)
        val page1 = Bitmap.createBitmap(400, 600, Bitmap.Config.ARGB_8888)
        val page2 = Bitmap.createBitmap(400, 600, Bitmap.Config.ARGB_8888)
        var stepNextCalls = 0
        var stepPrevCalls = 0
        var hudToggleCalls = 0

        composeRule.setContent {
            Box(modifier = Modifier.size(400.dp, 600.dp)) {
                ReaderViewport(
                    bitmap = page1,
                    comicId = "comic://test-rtl",
                    currentPage = 1,
                    pageCount = 3,
                    prevPageBitmap = page0,
                    nextPageBitmap = page2,
                    analysis = null,
                    readingMode = ReadingMode.FULL_PAGE,
                    comicType = ComicType.MANGA,
                    currentStepIndex = 0,
                    showPanelGuides = false,
                    dimOutsidePanel = false,
                    autoRotateWidePanels = false,
                    panelSwipeAction = PanelSwipeAction.CHANGE_PANEL,
                    pageTurnAnimation = PageTurnAnimation.BOOK_FLIP,
                    eInkMode = false,
                    isFullPagePeek = false,
                    accentColor = Color.Blue,
                    onAccentColor = Color.White,
                    secondaryAccentColor = Color.Cyan,
                    onStepNext = { stepNextCalls++ },
                    onStepPrev = { stepPrevCalls++ },
                    onToggleGuidedMode = {},
                    onToggleHud = { hudToggleCalls++ }
                )
            }
        }
        composeRule.waitForIdle()

        // Tap left edge in Manga (RTL) -> next page
        composeRule.onRoot().performTouchInput {
            click(Offset(width * 0.10f, height * 0.50f))
        }
        composeRule.mainClock.advanceTimeBy(800L)
        composeRule.waitForIdle()
        assertEquals(1, stepNextCalls)
        assertEquals(0, stepPrevCalls)
        assertEquals(0, hudToggleCalls)

        // Tap right edge in Manga (RTL) -> previous page
        composeRule.onRoot().performTouchInput {
            click(Offset(width * 0.90f, height * 0.50f))
        }
        composeRule.mainClock.advanceTimeBy(800L)
        composeRule.waitForIdle()
        assertEquals(1, stepNextCalls)
        assertEquals(1, stepPrevCalls)
        assertEquals(0, hudToggleCalls)

        page0.recycle()
        page1.recycle()
        page2.recycle()
    }

    @Test
    fun `double-buffered turnPage waits for uncached bitmap and commits only at end of flip`() {
        val page0 = Bitmap.createBitmap(400, 600, Bitmap.Config.ARGB_8888)
        val page1 = Bitmap.createBitmap(400, 600, Bitmap.Config.ARGB_8888)
        val handle = PageTurnHandle()
        var currentPage by mutableIntStateOf(0)
        var stepNextCalls = 0
        var decodeRequests = 0

        composeRule.mainClock.autoAdvance = false

        composeRule.setContent {
            Box(modifier = Modifier.size(400.dp, 600.dp)) {
                ReaderViewport(
                    bitmap = if (currentPage == 0) page0 else page1,
                    comicId = "comic://double-buffer",
                    currentPage = currentPage,
                    pageCount = 2,
                    prevPageBitmap = null,
                    nextPageBitmap = null,
                    analysis = null,
                    readingMode = ReadingMode.FULL_PAGE,
                    comicType = ComicType.COMIC,
                    currentStepIndex = 0,
                    showPanelGuides = false,
                    dimOutsidePanel = false,
                    autoRotateWidePanels = false,
                    panelSwipeAction = PanelSwipeAction.CHANGE_PANEL,
                    pageTurnAnimation = PageTurnAnimation.BOOK_FLIP,
                    eInkMode = false,
                    isFullPagePeek = false,
                    accentColor = Color.Blue,
                    onAccentColor = Color.White,
                    secondaryAccentColor = Color.Cyan,
                    pageTurnHandle = handle,
                    onEnsurePageBitmapReady = { idx ->
                        decodeRequests++
                        delay(100L)
                        if (idx == 1) page1 else page0
                    },
                    onStepNext = {
                        stepNextCalls++
                        currentPage = 1
                    },
                    onStepPrev = {},
                    onToggleGuidedMode = {},
                    onToggleHud = {}
                )
            }
        }
        composeRule.mainClock.advanceTimeBy(16L)

        // Trigger page turn while page 1 is still decoding (>16ms)
        composeRule.runOnUiThread {
            handle.turnPage(1)
        }

        // At +50ms (decoding still in progress): current page stays visible, commit has NOT happened
        composeRule.mainClock.advanceTimeBy(50L)
        assertEquals(0, stepNextCalls)
        assertEquals(0, currentPage)

        // At +180ms (bitmap ready, flip ~25% through 320ms): commit STILL has NOT happened
        composeRule.mainClock.advanceTimeBy(130L)
        assertEquals(0, stepNextCalls)
        assertEquals(0, currentPage)

        // Advance past full 320ms flip + handoff: commit happens cleanly at the end
        composeRule.mainClock.advanceTimeBy(450L)
        assertEquals(1, stepNextCalls)
        assertEquals(1, currentPage)
        assertTrue(decodeRequests >= 1)

        page0.recycle()
        page1.recycle()
    }

    @Test
    fun `eInkMode and PageTurnAnimation NONE turn pages instantaneously without animation delay`() {
        val page0 = Bitmap.createBitmap(400, 600, Bitmap.Config.ARGB_8888)
        val page1 = Bitmap.createBitmap(400, 600, Bitmap.Config.ARGB_8888)
        val handle = PageTurnHandle()
        var stepNextCalls = 0

        composeRule.mainClock.autoAdvance = false

        composeRule.setContent {
            Box(modifier = Modifier.size(400.dp, 600.dp)) {
                ReaderViewport(
                    bitmap = page0,
                    comicId = "comic://eink-instant",
                    currentPage = 0,
                    pageCount = 2,
                    nextPageBitmap = page1,
                    analysis = null,
                    readingMode = ReadingMode.FULL_PAGE,
                    comicType = ComicType.COMIC,
                    currentStepIndex = 0,
                    showPanelGuides = false,
                    dimOutsidePanel = false,
                    autoRotateWidePanels = false,
                    panelSwipeAction = PanelSwipeAction.CHANGE_PANEL,
                    pageTurnAnimation = PageTurnAnimation.BOOK_FLIP,
                    eInkMode = true,
                    isFullPagePeek = false,
                    accentColor = Color.Black,
                    onAccentColor = Color.White,
                    secondaryAccentColor = Color.Gray,
                    pageTurnHandle = handle,
                    onStepNext = { stepNextCalls++ },
                    onStepPrev = {},
                    onToggleGuidedMode = {},
                    onToggleHud = {}
                )
            }
        }
        composeRule.mainClock.advanceTimeBy(16L)

        composeRule.runOnUiThread {
            handle.turnPage(1)
        }
        // Instant commit within a single frame (no 320ms animation wait in E-Ink mode)
        composeRule.mainClock.advanceTimeBy(16L)
        assertEquals(1, stepNextCalls)

        page0.recycle()
        page1.recycle()
    }

    @Test
    fun `ReaderScreen volume buttons respect Comic LTR and Manga RTL directions via unified turnPage`() {
        val page0 = Bitmap.createBitmap(400, 600, Bitmap.Config.ARGB_8888)
        val page1 = Bitmap.createBitmap(400, 600, Bitmap.Config.ARGB_8888)
        val page2 = Bitmap.createBitmap(400, 600, Bitmap.Config.ARGB_8888)
        val controller = VolumeKeyController()
        var stepNextCalls = 0
        var stepPrevCalls = 0

        val mangaState = ReaderUiState(
            documentUri = "comic://manga-vol",
            title = "Test Manga",
            readingMode = ReadingMode.FULL_PAGE,
            comicType = ComicType.MANGA,
            pageCount = 3,
            currentPage = 1,
            bitmap = page1,
            adjacentPrevBitmap = page0,
            adjacentNextBitmap = page2,
            pageTurnAnimation = PageTurnAnimation.NONE,
            eInkMode = false,
            isLoading = false
        )

        composeRule.setContent {
            CompositionLocalProvider(LocalVolumeKeyController provides controller) {
                ReaderScreen(
                    state = mangaState,
                    onBack = {},
                    onStepNext = { stepNextCalls++ },
                    onStepPrev = { stepPrevCalls++ },
                    onJumpToPage = {},
                    onReadingModeChange = {},
                    onComicTypeChange = {},
                    onToggleFullPagePeek = {},
                    onTogglePanelGuides = {},
                    onToggleDimOutside = {},
                    onToggleAutoRotateWidePanels = {},
                    onPanelSwipeActionChange = {},
                    onDoubleTapZoomChange = {},
                    onPageTurnAnimationChange = {},
                    onPanelTransitionAnimatedChange = {},
                    onGetCachedPageThumbnail = { null },
                    onLoadPageThumbnail = { null },
                    onToggleGuidedMode = {},
                    onClearDirectionToast = {},
                    onEnterPanelEditMode = {},
                    onClosePanelEditMode = {},
                    onSelectEditPanel = {},
                    onUpdateEditPanel = { _, _ -> },
                    onAddEditPanel = {},
                    onNudgeEditPanel = { _, _ -> },
                    onScaleEditPanel = {},
                    onMoveEditPanelOrder = {},
                    onDeleteEditPanel = {},
                    onRedetectEditPanels = {},
                    onSaveEditedPanels = {}
                )
            }
        }
        composeRule.waitForIdle()

        // In Manga (RTL): Volume Down (dispatchNext) -> direction -1 (prev), Volume Up (dispatchPrev) -> direction +1 (next)
        composeRule.runOnUiThread {
            assertTrue(controller.dispatchNext())
        }
        composeRule.waitForIdle()
        assertEquals(0, stepNextCalls)
        assertEquals(1, stepPrevCalls)

        composeRule.runOnUiThread {
            assertTrue(controller.dispatchPrev())
        }
        composeRule.waitForIdle()
        assertEquals(1, stepNextCalls)
        assertEquals(1, stepPrevCalls)

        page0.recycle()
        page1.recycle()
        page2.recycle()
    }

    @Test
    fun `page turn animation dropdown displays all three options and updates selection`() {
        var selected by androidx.compose.runtime.mutableStateOf(PageTurnAnimation.CURVED_PAGE)

        composeRule.setContent {
            PageTurnAnimationSelectorBlock(
                selectedAnimation = selected,
                onSelectAnimation = { selected = it }
            )
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("page_turn_animation_dropdown").assertIsDisplayed()
        composeRule.onNodeWithText("Curved Page").assertIsDisplayed()

        composeRule.onNodeWithTag("page_turn_animation_dropdown").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("page_turn_curved_option").assertIsDisplayed()
        composeRule.onNodeWithTag("page_turn_book_flip_option").assertIsDisplayed()
        composeRule.onNodeWithTag("page_turn_none_option").assertIsDisplayed()

        composeRule.onNodeWithTag("page_turn_book_flip_option").performClick()
        composeRule.waitForIdle()
        assertEquals(PageTurnAnimation.BOOK_FLIP, selected)
    }
}
