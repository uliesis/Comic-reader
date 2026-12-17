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
import com.example.ui.theme.PanelFlowTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
}
