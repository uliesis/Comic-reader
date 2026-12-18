package com.example

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import com.example.data.vision.ComicBubbleOnnxDetector
import com.example.data.vision.PanelAndBubbleDetector
import com.example.model.AppLanguage
import com.example.model.ComicType
import com.example.model.DetectedPanel
import com.example.model.NormalizedRect
import com.example.model.PageAnalysisResult
import com.example.model.PanelFocusStep
import com.example.model.ReadingDirection
import com.example.model.ReadingMode
import com.example.ui.i18n.AppLocaleManager
import com.example.ui.i18n.LocalAppLanguage
import com.example.ui.i18n.ProvideAppLocale
import com.example.ui.library.ReadingModeSelectorBlock
import com.example.ui.reader.ReaderScreen
import com.example.ui.reader.ReaderUiState
import com.example.ui.reader.computeBubbleZoomScale
import com.example.ui.reader.findBubbleStepIndexAtNormalizedPoint
import com.example.ui.theme.PanelFlowTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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

    @After
    fun resetLocale() {
        AppLocaleManager.setLanguage(AppLanguage.ENGLISH)
    }

    @Test
    fun `onnx postProcessDetections prioritizes bubbles and suppresses nested duplicates`() {
        val labels = longArrayOf(
            ComicBubbleOnnxDetector.CLASS_BUBBLE.toLong(),
            ComicBubbleOnnxDetector.CLASS_TEXT_BUBBLE.toLong(), // nested inside bubble 0
            ComicBubbleOnnxDetector.CLASS_TEXT_FREE.toLong(),   // below text_free threshold
            ComicBubbleOnnxDetector.CLASS_BUBBLE.toLong()       // separate second bubble
        )
        val boxes = arrayOf(
            floatArrayOf(100f, 100f, 300f, 220f),
            floatArrayOf(120f, 120f, 280f, 200f),
            floatArrayOf(400f, 400f, 520f, 480f),
            floatArrayOf(600f, 500f, 820f, 650f)
        )
        val scores = floatArrayOf(0.88f, 0.85f, 0.45f, 0.79f)

        val result = ComicBubbleOnnxDetector.postProcessDetections(
            labels = labels,
            boxes = boxes,
            scores = scores,
            imageWidth = 1000,
            imageHeight = 1000
        )

        assertEquals(2, result.size)
        assertTrue(result[0].centerX < 0.35f)
        assertTrue(result[1].centerX > 0.60f)
    }

    @Test
    fun `onnx buildOrigTargetSizes orders width before height`() {
        val targetSizes = ComicBubbleOnnxDetector.buildOrigTargetSizes(
            origWidth = 800,
            origHeight = 1232
        )
        assertEquals(2, targetSizes.size)
        assertEquals(800L, targetSizes[0])
        assertEquals(1232L, targetSizes[1])
    }

    @Test
    fun `reading mode dropdown exposes Bubble Zoom option`() {
        AppLocaleManager.setLanguage(AppLanguage.ENGLISH)
        var selected by mutableStateOf(ReadingMode.FULL_PAGE)

        composeRule.setContent {
            PanelFlowTheme {
                CompositionLocalProvider(LocalAppLanguage provides AppLanguage.ENGLISH) {
                    ProvideAppLocale {
                        ReadingModeSelectorBlock(
                            selectedMode = selected,
                            onSelectMode = { selected = it }
                        )
                    }
                }
            }
        }

        composeRule.onNodeWithTag("reading_mode_dropdown").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("mode_bubble_zoom_option").assertIsDisplayed().performClick()
        composeRule.waitForIdle()

        assertEquals(ReadingMode.BUBBLE_ZOOM, selected)
    }

    @Test
    fun `bubble ordering honors panel sequence and starts and ends with full page overview`() {
        val leftPanel = DetectedPanel(0, NormalizedRect(0.05f, 0.05f, 0.48f, 0.90f))
        val rightPanel = DetectedPanel(1, NormalizedRect(0.52f, 0.05f, 0.95f, 0.90f))

        val bLeftBottom = NormalizedRect(0.12f, 0.60f, 0.36f, 0.74f)
        val bLeftTop = NormalizedRect(0.12f, 0.14f, 0.36f, 0.28f)
        val bRightTop = NormalizedRect(0.60f, 0.18f, 0.85f, 0.34f)

        val (orderedLtr, stepsLtr) = PanelAndBubbleDetector.buildBubbleStepsForPanels(
            panels = listOf(leftPanel, rightPanel),
            rawBubbles = listOf(bRightTop, bLeftBottom, bLeftTop),
            direction = ReadingDirection.LEFT_TO_RIGHT
        )

        // Bubbles sorted within leftPanel first (top -> bottom), then rightPanel
        assertEquals(3, orderedLtr.size)
        assertTrue(orderedLtr[0].bounds.centerY < 0.3f && orderedLtr[0].bounds.centerX < 0.5f)
        assertTrue(orderedLtr[1].bounds.centerY > 0.5f && orderedLtr[1].bounds.centerX < 0.5f)
        assertTrue(orderedLtr[2].bounds.centerX > 0.5f)

        // Steps: [Overview, Bubble 0, Bubble 1, Bubble 2, Overview]
        assertEquals(5, stepsLtr.size)
        assertTrue(stepsLtr.first().isFullPageOverview)
        assertFalse(stepsLtr[1].isFullPageOverview)
        assertEquals(0, stepsLtr[1].panelIndex)
        assertEquals(1, stepsLtr[2].panelIndex)
        assertEquals(2, stepsLtr[3].panelIndex)
        assertTrue(stepsLtr.last().isFullPageOverview)

        // Simulate Panel Editor reversing panel order (rightPanel first, leftPanel second):
        val (orderedEdited, _) = PanelAndBubbleDetector.buildBubbleStepsForPanels(
            panels = listOf(rightPanel.copy(index = 0), leftPanel.copy(index = 1)),
            rawBubbles = listOf(bRightTop, bLeftBottom, bLeftTop),
            direction = ReadingDirection.LEFT_TO_RIGHT
        )
        assertTrue(orderedEdited[0].bounds.centerX > 0.5f)
    }

    @Test
    @Config(qualifiers = "w400dp-h800dp-port")
    fun `bubble zoom shows floating overlay on bubble steps keeps overview clean and allows panel editing`() {
        AppLocaleManager.setLanguage(AppLanguage.ENGLISH)
        val bmp = Bitmap.createBitmap(600, 900, Bitmap.Config.ARGB_8888)
        val panel = DetectedPanel(0, NormalizedRect(0.05f, 0.05f, 0.95f, 0.95f))
        val bubble = NormalizedRect(0.20f, 0.15f, 0.55f, 0.30f)
        val (orderedBubbles, bubbleSteps) = PanelAndBubbleDetector.buildBubbleStepsForPanels(
            panels = listOf(panel),
            rawBubbles = listOf(bubble),
            direction = ReadingDirection.LEFT_TO_RIGHT
        )

        var stepIdx by mutableIntStateOf(0)
        var editing by mutableStateOf(false)
        var enterEditClicks = 0

        composeRule.setContent {
            val state = ReaderUiState(
                documentUri = "content://test/bubble.cbz",
                title = "Bubble Issue #1",
                readingMode = ReadingMode.BUBBLE_ZOOM,
                comicType = ComicType.COMIC,
                pageCount = 3,
                currentPage = 0,
                currentStepIndex = stepIdx,
                totalStepsOnPage = bubbleSteps.size,
                bitmap = bmp,
                isLoading = false,
                panelTransitionAnimated = false,
                isEditingPanels = editing,
                editablePanels = listOf(panel.bounds),
                selectedEditPanelIndex = 0,
                analysis = PageAnalysisResult(
                    pageIndex = 0,
                    imageWidth = 600,
                    imageHeight = 900,
                    panels = listOf(panel),
                    panelSteps = listOf(
                        PanelFocusStep(0, null, NormalizedRect(0f, 0f, 1f, 1f), true),
                        PanelFocusStep(1, 0, panel.bounds, false),
                        PanelFocusStep(2, null, NormalizedRect(0f, 0f, 1f, 1f), true)
                    ),
                    readingDirection = ReadingDirection.LEFT_TO_RIGHT,
                    bubbles = orderedBubbles,
                    bubbleSteps = bubbleSteps
                )
            )
            PanelFlowTheme {
                CompositionLocalProvider(LocalAppLanguage provides AppLanguage.ENGLISH) {
                    ProvideAppLocale {
                        Box(modifier = Modifier.fillMaxSize()) {
                            ReaderScreen(
                                state = state,
                                onBack = {},
                                onStepNext = { stepIdx = (stepIdx + 1).coerceAtMost(bubbleSteps.lastIndex) },
                                onStepPrev = { stepIdx = (stepIdx - 1).coerceAtLeast(0) },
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
                                onEnterPanelEditMode = {
                                    enterEditClicks++
                                    editing = true
                                },
                                onClosePanelEditMode = { editing = false },
                                onSelectEditPanel = {},
                                onUpdateEditPanel = { _, _ -> },
                                onAddEditPanel = {},
                                onNudgeEditPanel = { _, _ -> },
                                onScaleEditPanel = {},
                                onMoveEditPanelOrder = {},
                                onDeleteEditPanel = {},
                                onRedetectEditPanels = {},
                                onSaveEditedPanels = { editing = false }
                            )
                        }
                    }
                }
            }
        }

        // Step 0 = Full Page overview -> no floating bubble overlay
        composeRule.waitForIdle()
        composeRule.onAllNodesWithTag("reader_bubble_zoom_overlay").assertCountEquals(0)
        composeRule.onNodeWithTag("enter_panel_edit_button").assertIsDisplayed()

        // Step 1 = Bubble 1 -> floating bubble overlay appears & status shows bubble 1/1
        composeRule.runOnUiThread { stepIdx = 1 }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("reader_bubble_zoom_overlay").assertIsDisplayed()
        composeRule.onNodeWithText("1 / 3 • bubble 1/1").assertIsDisplayed()

        // Step 2 = Trailing Full Page overview -> floating bubble overlay hides again
        composeRule.runOnUiThread { stepIdx = 2 }
        composeRule.waitForIdle()
        composeRule.onAllNodesWithTag("reader_bubble_zoom_overlay").assertCountEquals(0)

        // Tap Edit Panels in Bubble Zoom -> opens PanelEditorView
        composeRule.onNodeWithTag("enter_panel_edit_button").performClick()
        composeRule.waitForIdle()
        assertEquals(1, enterEditClicks)
        composeRule.onNodeWithTag("panel_editor_save_button").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "w400dp-h800dp-port")
    fun `bubble zoom edge tap advances bubble steps before turning page`() {
        AppLocaleManager.setLanguage(AppLanguage.ENGLISH)
        val bmp = Bitmap.createBitmap(600, 900, Bitmap.Config.ARGB_8888)
        val panel = DetectedPanel(0, NormalizedRect(0.05f, 0.05f, 0.95f, 0.95f))
        val bubble1 = NormalizedRect(0.15f, 0.14f, 0.48f, 0.28f)
        val bubble2 = NormalizedRect(0.50f, 0.42f, 0.86f, 0.58f)
        val (orderedBubbles, bubbleSteps) = PanelAndBubbleDetector.buildBubbleStepsForPanels(
            panels = listOf(panel),
            rawBubbles = listOf(bubble1, bubble2),
            direction = ReadingDirection.LEFT_TO_RIGHT
        )

        var currentPage by mutableIntStateOf(0)
        var stepIdx by mutableIntStateOf(0)
        var pageNextCalls = 0
        var pagePrevCalls = 0

        composeRule.setContent {
            val state = ReaderUiState(
                documentUri = "content://test/bubble_nav.cbz",
                title = "Bubble Issue #2",
                readingMode = ReadingMode.BUBBLE_ZOOM,
                comicType = ComicType.COMIC,
                pageCount = 5,
                currentPage = currentPage,
                currentStepIndex = stepIdx,
                totalStepsOnPage = bubbleSteps.size,
                bitmap = bmp,
                adjacentNextBitmap = bmp,
                isLoading = false,
                panelTransitionAnimated = false,
                analysis = PageAnalysisResult(
                    pageIndex = 0,
                    imageWidth = 600,
                    imageHeight = 900,
                    panels = listOf(panel),
                    panelSteps = listOf(
                        PanelFocusStep(0, null, NormalizedRect(0f, 0f, 1f, 1f), true),
                        PanelFocusStep(1, 0, panel.bounds, false),
                        PanelFocusStep(2, null, NormalizedRect(0f, 0f, 1f, 1f), true)
                    ),
                    readingDirection = ReadingDirection.LEFT_TO_RIGHT,
                    bubbles = orderedBubbles,
                    bubbleSteps = bubbleSteps
                )
            )
            PanelFlowTheme {
                CompositionLocalProvider(LocalAppLanguage provides AppLanguage.ENGLISH) {
                    ProvideAppLocale {
                        Box(modifier = Modifier.fillMaxSize()) {
                            ReaderScreen(
                                state = state,
                                onBack = {},
                                onStepNext = {
                                    if (stepIdx + 1 < bubbleSteps.size) {
                                        stepIdx++
                                    } else {
                                        pageNextCalls++
                                        currentPage++
                                        stepIdx = 0
                                    }
                                },
                                onStepPrev = {
                                    if (stepIdx > 0) {
                                        stepIdx--
                                    } else {
                                        pagePrevCalls++
                                    }
                                },
                                onPageNext = { pageNextCalls++ },
                                onPagePrev = { pagePrevCalls++ },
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
                }
            }
        }

        composeRule.waitForIdle()
        assertEquals(4, bubbleSteps.size) // Overview -> Bubble 1 -> Bubble 2 -> Overview

        fun tapRightEdge() {
            composeRule.onNodeWithTag("reader_page_canvas").performTouchInput {
                click(Offset(width * 0.88f, height * 0.50f))
            }
            composeRule.mainClock.advanceTimeBy(300L)
            composeRule.waitForIdle()
        }

        // Overview (0) -> Bubble 1 (1), still on page 0
        tapRightEdge()
        assertEquals(0, currentPage)
        assertEquals(1, stepIdx)
        assertEquals(0, pageNextCalls)
        composeRule.onNodeWithTag("reader_bubble_zoom_overlay").assertIsDisplayed()

        // Bubble 1 (1) -> Bubble 2 (2), still on page 0
        tapRightEdge()
        assertEquals(0, currentPage)
        assertEquals(2, stepIdx)
        assertEquals(0, pageNextCalls)
        composeRule.onNodeWithTag("reader_bubble_zoom_overlay").assertIsDisplayed()

        // Bubble 2 (2) -> Trailing Overview (3), still on page 0
        tapRightEdge()
        assertEquals(0, currentPage)
        assertEquals(3, stepIdx)
        assertEquals(0, pageNextCalls)
        composeRule.onAllNodesWithTag("reader_bubble_zoom_overlay").assertCountEquals(0)
    }

    @Test
    @Config(qualifiers = "w400dp-h800dp-port")
    fun `top bar replaces guides button with bubble zoom toggle controlling full page guided alternate`() {
        AppLocaleManager.setLanguage(AppLanguage.ENGLISH)
        val bmp = Bitmap.createBitmap(600, 900, Bitmap.Config.ARGB_8888)
        var readingMode by mutableStateOf(ReadingMode.FULL_PAGE)
        var preferBubble by mutableStateOf(false)
        var togglePreferredClicks = 0

        composeRule.setContent {
            val state = ReaderUiState(
                documentUri = "content://test/guided_toggle.cbz",
                title = "Batman - White Knight",
                readingMode = readingMode,
                preferBubbleZoomGuidedMode = preferBubble,
                comicType = ComicType.COMIC,
                pageCount = 5,
                currentPage = 0,
                bitmap = bmp,
                isLoading = false
            )
            PanelFlowTheme {
                CompositionLocalProvider(LocalAppLanguage provides AppLanguage.ENGLISH) {
                    ProvideAppLocale {
                        Box(modifier = Modifier.fillMaxSize()) {
                            ReaderScreen(
                                state = state,
                                onBack = {},
                                onStepNext = {},
                                onStepPrev = {},
                                onJumpToPage = {},
                                onReadingModeChange = { readingMode = it },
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
                                onToggleGuidedMode = {
                                    readingMode = if (readingMode == ReadingMode.FULL_PAGE) {
                                        if (preferBubble) ReadingMode.BUBBLE_ZOOM else ReadingMode.PANEL_BY_PANEL
                                    } else {
                                        ReadingMode.FULL_PAGE
                                    }
                                },
                                onTogglePreferredGuidedMode = {
                                    togglePreferredClicks++
                                    preferBubble = !preferBubble
                                },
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
                }
            }
        }

        composeRule.waitForIdle()
        composeRule.onAllNodesWithTag("toggle_guides_button").assertCountEquals(0)
        composeRule.onNodeWithTag("toggle_bubble_zoom_guided_button").assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        assertEquals(1, togglePreferredClicks)
        assertTrue(preferBubble)
        assertEquals(ReadingMode.FULL_PAGE, readingMode)

        composeRule.onNodeWithTag("toggle_bubble_zoom_guided_button").performClick()
        composeRule.waitForIdle()
        assertEquals(2, togglePreferredClicks)
        assertFalse(preferBubble)
    }

    @Test
    fun `findBubbleStepIndexAtNormalizedPoint handles exact hits overlap tiebreak padding and misses`() {
        val steps = listOf(
            1 to NormalizedRect(0.10f, 0.10f, 0.50f, 0.40f), // larger bubble
            2 to NormalizedRect(0.20f, 0.15f, 0.35f, 0.25f), // smaller nested/overlapping bubble
            3 to NormalizedRect(0.60f, 0.60f, 0.85f, 0.78f)  // separate bubble
        )

        // Exact hit inside overlap picks smaller bubble (index 2)
        assertEquals(2, findBubbleStepIndexAtNormalizedPoint(0.25f, 0.20f, steps))

        // Exact hit only in larger bubble picks index 1
        assertEquals(1, findBubbleStepIndexAtNormalizedPoint(0.12f, 0.35f, steps))

        // Slightly outside bubble 3 within finger padding picks index 3
        assertEquals(3, findBubbleStepIndexAtNormalizedPoint(0.86f, 0.70f, steps))

        // Empty artwork far from any bubble returns null
        assertNull(findBubbleStepIndexAtNormalizedPoint(0.10f, 0.90f, steps))
    }

    @Test
    @Config(qualifiers = "w400dp-h800dp-port")
    fun `bubble zoom double tap opens tapped bubble and double tap anywhere closes it without toggling hud`() {
        AppLocaleManager.setLanguage(AppLanguage.ENGLISH)
        // Bitmap aspect ratio 400x800 matches w400dp-h800dp viewport cleanly (baseLeft=0, baseTop=0)
        val bmp = Bitmap.createBitmap(400, 800, Bitmap.Config.ARGB_8888)
        val panel = DetectedPanel(0, NormalizedRect(0.05f, 0.05f, 0.95f, 0.95f))
        val bubble1 = NormalizedRect(0.10f, 0.10f, 0.42f, 0.24f)
        val bubble2 = NormalizedRect(0.50f, 0.42f, 0.88f, 0.60f)
        val (orderedBubbles, bubbleSteps) = PanelAndBubbleDetector.buildBubbleStepsForPanels(
            panels = listOf(panel),
            rawBubbles = listOf(bubble1, bubble2),
            direction = ReadingDirection.LEFT_TO_RIGHT
        )

        var stepIdx by mutableIntStateOf(0)

        composeRule.setContent {
            val state = ReaderUiState(
                documentUri = "content://test/bubble_double_tap.cbz",
                title = "Bubble Double Tap",
                readingMode = ReadingMode.BUBBLE_ZOOM,
                comicType = ComicType.COMIC,
                pageCount = 3,
                currentPage = 0,
                currentStepIndex = stepIdx,
                totalStepsOnPage = bubbleSteps.size,
                bitmap = bmp,
                isLoading = false,
                panelTransitionAnimated = false,
                analysis = PageAnalysisResult(
                    pageIndex = 0,
                    imageWidth = 400,
                    imageHeight = 800,
                    panels = listOf(panel),
                    panelSteps = listOf(
                        PanelFocusStep(0, null, NormalizedRect(0f, 0f, 1f, 1f), true),
                        PanelFocusStep(1, 0, panel.bounds, false),
                        PanelFocusStep(2, null, NormalizedRect(0f, 0f, 1f, 1f), true)
                    ),
                    readingDirection = ReadingDirection.LEFT_TO_RIGHT,
                    bubbles = orderedBubbles,
                    bubbleSteps = bubbleSteps
                )
            )
            PanelFlowTheme {
                CompositionLocalProvider(LocalAppLanguage provides AppLanguage.ENGLISH) {
                    ProvideAppLocale {
                        Box(modifier = Modifier.fillMaxSize()) {
                            ReaderScreen(
                                state = state,
                                onBack = {},
                                onStepNext = { stepIdx = (stepIdx + 1).coerceAtMost(bubbleSteps.lastIndex) },
                                onStepPrev = { stepIdx = (stepIdx - 1).coerceAtLeast(0) },
                                onSelectBubbleStep = { target, _ ->
                                    stepIdx = target.coerceIn(0, bubbleSteps.lastIndex)
                                },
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
                }
            }
        }

        composeRule.waitForIdle()
        // Hide HUD first with a single center tap so we can assert double-tap never pops HUD back open
        composeRule.onNodeWithTag("enter_panel_edit_button").assertIsDisplayed()
        composeRule.onNodeWithTag("reader_page_canvas").performTouchInput {
            click(Offset(width * 0.50f, height * 0.80f))
        }
        composeRule.mainClock.advanceTimeBy(300L)
        composeRule.waitForIdle()
        composeRule.onAllNodesWithTag("enter_panel_edit_button").assertCountEquals(0)

        // 1. Double-tap directly over bubble 2 (center 0.69, 0.51) -> jumps straight to step 2 without showing HUD
        composeRule.onNodeWithTag("reader_page_canvas").performTouchInput {
            doubleClick(
                position = Offset(width * bubble2.centerX, height * bubble2.centerY),
                delayMillis = 80L
            )
        }
        composeRule.mainClock.advanceTimeBy(300L)
        composeRule.waitForIdle()
        assertEquals(2, stepIdx)
        composeRule.onNodeWithTag("reader_bubble_zoom_overlay").assertIsDisplayed()
        composeRule.onAllNodesWithTag("enter_panel_edit_button").assertCountEquals(0)

        // 2. Double-tap anywhere else on the screen (empty bottom-left) -> dismisses enlarged bubble back to overview (step 0) without showing HUD
        composeRule.onNodeWithTag("reader_page_canvas").performTouchInput {
            doubleClick(
                position = Offset(width * 0.15f, height * 0.85f),
                delayMillis = 80L
            )
        }
        composeRule.mainClock.advanceTimeBy(300L)
        composeRule.waitForIdle()
        assertEquals(0, stepIdx)
        composeRule.onAllNodesWithTag("reader_bubble_zoom_overlay").assertCountEquals(0)
        composeRule.onAllNodesWithTag("enter_panel_edit_button").assertCountEquals(0)

        // 3. Double-tap empty page area on overview -> stays on overview and does not toggle HUD
        composeRule.onNodeWithTag("reader_page_canvas").performTouchInput {
            doubleClick(
                position = Offset(width * 0.20f, height * 0.82f),
                delayMillis = 80L
            )
        }
        composeRule.mainClock.advanceTimeBy(300L)
        composeRule.waitForIdle()
        assertEquals(0, stepIdx)
        composeRule.onAllNodesWithTag("reader_bubble_zoom_overlay").assertCountEquals(0)
        composeRule.onAllNodesWithTag("enter_panel_edit_button").assertCountEquals(0)
    }

    @Test
    fun `computeBubbleZoomScale applies configured doubleTapZoomScale and clamps to viewport limits`() {
        // Small bubble (100x80) inside 368x464 max pop area -> fits all 4 settings exactly
        assertEquals(1.5f, computeBubbleZoomScale(1.5f, 100f, 80f, 368f, 464f), 0.001f)
        assertEquals(2.0f, computeBubbleZoomScale(2.0f, 100f, 80f, 368f, 464f), 0.001f)
        assertEquals(2.5f, computeBubbleZoomScale(2.5f, 100f, 80f, 368f, 464f), 0.001f)
        assertEquals(3.0f, computeBubbleZoomScale(3.0f, 100f, 80f, 368f, 464f), 0.001f)

        // Large bubble (220x150) inside 368x464 -> 1.5x fits, 3.0x clamps to 368/220 = 1.6727f
        assertEquals(1.5f, computeBubbleZoomScale(1.5f, 220f, 150f, 368f, 464f), 0.001f)
        assertEquals(368f / 220f, computeBubbleZoomScale(3.0f, 220f, 150f, 368f, 464f), 0.001f)
    }

    @Test
    @Config(qualifiers = "w400dp-h800dp-port")
    fun `analyzing state shows loading pill in bubble zoom and panel mode without false bubble popout`() {
        AppLocaleManager.setLanguage(AppLanguage.SPANISH)
        val bmp = Bitmap.createBitmap(400, 800, Bitmap.Config.ARGB_8888)
        var mode by mutableStateOf(ReadingMode.BUBBLE_ZOOM)
        var analyzing by mutableStateOf(true)

        composeRule.setContent {
            val state = ReaderUiState(
                documentUri = "content://test/analyzing.cbz",
                title = "Analyzing Issue",
                readingMode = mode,
                comicType = ComicType.COMIC,
                pageCount = 4,
                currentPage = 0,
                currentStepIndex = 0,
                totalStepsOnPage = 1,
                bitmap = bmp,
                analysis = null,
                isLoading = false,
                isAnalyzing = analyzing,
                panelTransitionAnimated = false
            )
            PanelFlowTheme {
                CompositionLocalProvider(LocalAppLanguage provides AppLanguage.SPANISH) {
                    ProvideAppLocale {
                        Box(modifier = Modifier.fillMaxSize()) {
                            ReaderScreen(
                                state = state,
                                onBack = {},
                                onStepNext = {},
                                onStepPrev = {},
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
                }
            }
        }

        // In Bubble Zoom with analysis == null & isAnalyzing == true:
        // Loading pill is shown AND NO false full-page bubble overlay pops out!
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("reader_analyzing_pill").assertIsDisplayed()
        composeRule.onNodeWithText("Cargando…").assertIsDisplayed()
        composeRule.onAllNodesWithTag("reader_bubble_zoom_overlay").assertCountEquals(0)

        // In Panel by Panel with isAnalyzing == true: loading pill is also shown
        composeRule.runOnUiThread { mode = ReadingMode.PANEL_BY_PANEL }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("reader_analyzing_pill").assertIsDisplayed()

        // Once analysis completes (isAnalyzing == false): loading pill disappears
        composeRule.runOnUiThread { analyzing = false }
        composeRule.waitForIdle()
        composeRule.onAllNodesWithTag("reader_analyzing_pill").assertCountEquals(0)
    }

    @Test
    fun `custom bubble order is preserved and empty custom bubble list produces overview only`() {
        val leftPanel = DetectedPanel(0, NormalizedRect(0.05f, 0.05f, 0.48f, 0.90f))
        val rightPanel = DetectedPanel(1, NormalizedRect(0.52f, 0.05f, 0.95f, 0.90f))

        val bRightBottom = NormalizedRect(0.60f, 0.65f, 0.86f, 0.80f)
        val bLeftTop = NormalizedRect(0.12f, 0.14f, 0.36f, 0.28f)
        val bLeftBottom = NormalizedRect(0.12f, 0.60f, 0.36f, 0.74f)

        val customOrder = listOf(bRightBottom, bLeftBottom, bLeftTop)
        val (orderedCustom, stepsCustom) = PanelAndBubbleDetector.buildBubbleStepsForPanels(
            panels = listOf(leftPanel, rightPanel),
            rawBubbles = customOrder,
            direction = ReadingDirection.LEFT_TO_RIGHT,
            preserveOrder = true
        )

        // Exact user-defined order is preserved without re-sorting
        assertEquals(3, orderedCustom.size)
        assertEquals(bRightBottom, orderedCustom[0].bounds)
        assertEquals(bLeftBottom, orderedCustom[1].bounds)
        assertEquals(bLeftTop, orderedCustom[2].bounds)
        assertEquals(5, stepsCustom.size)
        assertTrue(stepsCustom.first().isFullPageOverview)
        assertEquals(0, stepsCustom[1].panelIndex)
        assertEquals(1, stepsCustom[2].panelIndex)
        assertEquals(2, stepsCustom[3].panelIndex)
        assertTrue(stepsCustom.last().isFullPageOverview)

        // Saving 0 custom bubbles keeps only the clean full-page overview step
        val (emptyBubbles, emptySteps) = PanelAndBubbleDetector.buildBubbleStepsForPanels(
            panels = listOf(leftPanel, rightPanel),
            rawBubbles = emptyList(),
            direction = ReadingDirection.LEFT_TO_RIGHT,
            preserveOrder = true
        )
        assertTrue(emptyBubbles.isEmpty())
        assertEquals(1, emptySteps.size)
        assertTrue(emptySteps.first().isFullPageOverview)

        // CustomPageBubblesEntity round-trip serialization
        val encoded = com.example.data.local.CustomPagePanelsEntity.encodeCustomPanelsJson(customOrder)
        val entity = com.example.data.local.CustomPageBubblesEntity(
            documentUri = "content://test/comic.cbz",
            pageIndex = 2,
            bubblesJson = encoded,
            updatedAt = 1234L
        )
        assertEquals(customOrder, entity.toNormalizedRects())
        val emptyEntity = entity.copy(bubblesJson = com.example.data.local.CustomPagePanelsEntity.encodeCustomPanelsJson(emptyList()))
        assertTrue(emptyEntity.toNormalizedRects().isEmpty())
    }

    @Test
    @Config(qualifiers = "w400dp-h800dp-port")
    fun `pencil icon opens bubble editor in bubble zoom mode and panel editor in panel mode`() {
        AppLocaleManager.setLanguage(AppLanguage.ENGLISH)
        val bmp = Bitmap.createBitmap(400, 800, Bitmap.Config.ARGB_8888)
        val panel = DetectedPanel(0, NormalizedRect(0.05f, 0.05f, 0.95f, 0.95f))
        val bubble = NormalizedRect(0.18f, 0.16f, 0.52f, 0.30f)
        val (orderedBubbles, bubbleSteps) = PanelAndBubbleDetector.buildBubbleStepsForPanels(
            panels = listOf(panel),
            rawBubbles = listOf(bubble),
            direction = ReadingDirection.LEFT_TO_RIGHT
        )

        var mode by mutableStateOf(ReadingMode.BUBBLE_ZOOM)
        var editing by mutableStateOf(false)
        var editingBubbles by mutableStateOf(false)
        var editableRects by mutableStateOf<List<NormalizedRect>>(emptyList())

        composeRule.setContent {
            val state = ReaderUiState(
                documentUri = "content://test/editor_switch.cbz",
                title = "Editor Switch Issue",
                readingMode = mode,
                comicType = ComicType.COMIC,
                pageCount = 3,
                currentPage = 0,
                currentStepIndex = 0,
                totalStepsOnPage = bubbleSteps.size,
                bitmap = bmp,
                isLoading = false,
                panelTransitionAnimated = false,
                isEditingPanels = editing,
                isEditingBubbles = editingBubbles,
                editablePanels = editableRects,
                selectedEditPanelIndex = if (editableRects.isNotEmpty()) 0 else -1,
                analysis = PageAnalysisResult(
                    pageIndex = 0,
                    imageWidth = 400,
                    imageHeight = 800,
                    panels = listOf(panel),
                    panelSteps = listOf(
                        PanelFocusStep(0, null, NormalizedRect(0f, 0f, 1f, 1f), true),
                        PanelFocusStep(1, 0, panel.bounds, false),
                        PanelFocusStep(2, null, NormalizedRect(0f, 0f, 1f, 1f), true)
                    ),
                    readingDirection = ReadingDirection.LEFT_TO_RIGHT,
                    bubbles = orderedBubbles,
                    bubbleSteps = bubbleSteps
                )
            )
            PanelFlowTheme {
                CompositionLocalProvider(LocalAppLanguage provides AppLanguage.ENGLISH) {
                    ProvideAppLocale {
                        Box(modifier = Modifier.fillMaxSize()) {
                            ReaderScreen(
                                state = state,
                                onBack = {},
                                onStepNext = {},
                                onStepPrev = {},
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
                                onEnterPanelEditMode = {
                                    editing = true
                                    editingBubbles = mode == ReadingMode.BUBBLE_ZOOM
                                    editableRects = if (editingBubbles) listOf(bubble) else listOf(panel.bounds)
                                },
                                onClosePanelEditMode = {
                                    editing = false
                                    editingBubbles = false
                                    editableRects = emptyList()
                                },
                                onSelectEditPanel = {},
                                onUpdateEditPanel = { _, _ -> },
                                onAddEditPanel = {},
                                onNudgeEditPanel = { _, _ -> },
                                onScaleEditPanel = {},
                                onMoveEditPanelOrder = {},
                                onDeleteEditPanel = {},
                                onRedetectEditPanels = {},
                                onSaveEditedPanels = { editing = false }
                            )
                        }
                    }
                }
            }
        }

        // 1. In BUBBLE_ZOOM mode -> same pencil button opens Bubble Editor
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("enter_panel_edit_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Save bubbles").assertIsDisplayed()

        // Close Bubble Editor (closing hides HUD automatically to resume reading)
        composeRule.onNodeWithTag("panel_editor_close_button").performClick()
        composeRule.waitForIdle()

        // 2. Switch to PANEL_BY_PANEL mode, tap center to show HUD, and verify same pencil button opens Panel Editor
        composeRule.runOnUiThread { mode = ReadingMode.PANEL_BY_PANEL }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("reader_page_canvas").performTouchInput {
            click(Offset(width * 0.50f, height * 0.50f))
        }
        composeRule.mainClock.advanceTimeBy(300L)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("enter_panel_edit_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Save panels").assertIsDisplayed()
    }
}
