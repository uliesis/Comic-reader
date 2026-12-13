package com.example

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.click
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import com.example.model.ComicType
import com.example.model.NormalizedRect
import com.example.model.PageAnalysisResult
import com.example.model.PanelFocusStep
import com.example.model.ReadingDirection
import com.example.model.ReadingMode
import com.example.ui.reader.LocalVolumeKeyController
import com.example.ui.reader.ReaderViewport
import com.example.ui.reader.VolumeKeyController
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
class VolumeKeyPanelZoomTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun sampleAnalysis(direction: ReadingDirection = ReadingDirection.LEFT_TO_RIGHT): PageAnalysisResult {
        val p1 = NormalizedRect(0.05f, 0.05f, 0.45f, 0.45f)
        val p2 = NormalizedRect(0.50f, 0.05f, 0.95f, 0.45f)
        return PageAnalysisResult(
            pageIndex = 0,
            imageWidth = 400,
            imageHeight = 600,
            panels = emptyList(),
            panelSteps = listOf(
                PanelFocusStep(stepIndex = 0, panelIndex = 0, bounds = p1, isFullPageOverview = false),
                PanelFocusStep(stepIndex = 1, panelIndex = 1, bounds = p2, isFullPageOverview = false)
            ),
            readingDirection = direction
        )
    }

    @Test
    fun `volume key controller checks zoom reset interceptor before stepping`() {
        val controller = VolumeKeyController()
        var nextCalls = 0
        var prevCalls = 0
        var zoomed = true

        assertFalse(controller.dispatchNext())
        assertFalse(controller.dispatchPrev())

        controller.register(
            onNextPage = { nextCalls++ },
            onPrevPage = { prevCalls++ }
        )
        controller.registerZoomResetInterceptor {
            if (zoomed) {
                zoomed = false
                true
            } else {
                false
            }
        }

        // First Volume Down unzooms without calling onNextPage
        assertTrue(controller.dispatchNext())
        assertFalse(zoomed)
        assertEquals(0, nextCalls)
        assertEquals(0, prevCalls)

        // Second Volume Down advances panel/page
        assertTrue(controller.dispatchNext())
        assertEquals(1, nextCalls)

        // Re-zoom, then first Volume Up unzooms without calling onPrevPage
        zoomed = true
        assertTrue(controller.dispatchPrev())
        assertFalse(zoomed)
        assertEquals(0, prevCalls)

        // Second Volume Up steps back
        assertTrue(controller.dispatchPrev())
        assertEquals(1, prevCalls)
    }

    @Test
    fun `panel mode volume down resets zoom first without changing panel or HUD, then next press steps panel`() {
        val controller = VolumeKeyController()
        val bmp = Bitmap.createBitmap(400, 600, Bitmap.Config.ARGB_8888)
        var stepNextCalls = 0
        var stepPrevCalls = 0
        var hudToggleCalls = 0

        controller.register(
            onNextPage = { stepNextCalls++ },
            onPrevPage = { stepPrevCalls++ }
        )

        composeRule.setContent {
            CompositionLocalProvider(LocalVolumeKeyController provides controller) {
                Box(modifier = Modifier.size(400.dp, 600.dp)) {
                    ReaderViewport(
                        bitmap = bmp,
                        currentPage = 0,
                        pageCount = 5,
                        analysis = sampleAnalysis(),
                        readingMode = ReadingMode.PANEL_BY_PANEL,
                        comicType = ComicType.COMIC,
                        currentStepIndex = 0,
                        showPanelGuides = false,
                        dimOutsidePanel = false,
                        autoRotateWidePanels = false,
                        panelSwipeAction = com.example.model.PanelSwipeAction.CHANGE_PANEL,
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
        }
        composeRule.waitForIdle()

        // Double-tap center to zoom inside the current panel
        composeRule.onRoot().performTouchInput {
            doubleClick(Offset(width * 0.5f, height * 0.5f))
        }
        composeRule.waitForIdle()

        // First Volume Down resets zoom ONLY (no panel advance, no HUD toggle)
        composeRule.runOnUiThread {
            assertTrue(controller.dispatchNext())
        }
        composeRule.waitForIdle()
        assertEquals(0, stepNextCalls)
        assertEquals(0, stepPrevCalls)
        assertEquals(0, hudToggleCalls)

        // Second Volume Down (now unzoomed) advances to next panel
        composeRule.runOnUiThread {
            assertTrue(controller.dispatchNext())
        }
        composeRule.waitForIdle()
        assertEquals(1, stepNextCalls)
        assertEquals(0, hudToggleCalls)

        bmp.recycle()
    }

    @Test
    fun `panel mode volume up in eink mode resets zoom first without changing panel or HUD`() {
        val controller = VolumeKeyController()
        val bmp = Bitmap.createBitmap(400, 600, Bitmap.Config.ARGB_8888)
        var stepNextCalls = 0
        var stepPrevCalls = 0
        var hudToggleCalls = 0

        controller.register(
            onNextPage = { stepNextCalls++ },
            onPrevPage = { stepPrevCalls++ }
        )

        composeRule.setContent {
            CompositionLocalProvider(LocalVolumeKeyController provides controller) {
                Box(modifier = Modifier.size(400.dp, 600.dp)) {
                    ReaderViewport(
                        bitmap = bmp,
                        currentPage = 0,
                        pageCount = 5,
                        analysis = sampleAnalysis(),
                        readingMode = ReadingMode.PANEL_BY_PANEL,
                        comicType = ComicType.MANGA,
                        currentStepIndex = 1,
                        showPanelGuides = false,
                        dimOutsidePanel = false,
                        autoRotateWidePanels = false,
                        panelSwipeAction = com.example.model.PanelSwipeAction.CHANGE_PANEL,
                        eInkMode = true,
                        isFullPagePeek = false,
                        accentColor = Color.Black,
                        onAccentColor = Color.White,
                        secondaryAccentColor = Color.Gray,
                        onStepNext = { stepNextCalls++ },
                        onStepPrev = { stepPrevCalls++ },
                        onToggleGuidedMode = {},
                        onToggleHud = { hudToggleCalls++ }
                    )
                }
            }
        }
        composeRule.waitForIdle()

        // Double-tap center to zoom inside panel in E-Ink mode
        composeRule.onRoot().performTouchInput {
            doubleClick(Offset(width * 0.5f, height * 0.5f))
        }
        composeRule.waitForIdle()

        // First Volume Up resets zoom instantly without reversing panel or toggling HUD
        composeRule.runOnUiThread {
            assertTrue(controller.dispatchPrev())
        }
        composeRule.waitForIdle()
        assertEquals(0, stepPrevCalls)
        assertEquals(0, stepNextCalls)
        assertEquals(0, hudToggleCalls)

        // Second Volume Up steps back to previous panel
        composeRule.runOnUiThread {
            assertTrue(controller.dispatchPrev())
        }
        composeRule.waitForIdle()
        assertEquals(1, stepPrevCalls)

        bmp.recycle()
    }

    @Test
    fun `full page mode volume buttons continue changing page even when zoomed`() {
        val controller = VolumeKeyController()
        val bmp = Bitmap.createBitmap(400, 600, Bitmap.Config.ARGB_8888)
        var stepNextCalls = 0
        var stepPrevCalls = 0
        var mode by mutableStateOf(ReadingMode.FULL_PAGE)

        controller.register(
            onNextPage = { stepNextCalls++ },
            onPrevPage = { stepPrevCalls++ }
        )

        composeRule.setContent {
            CompositionLocalProvider(LocalVolumeKeyController provides controller) {
                Box(modifier = Modifier.size(400.dp, 600.dp)) {
                    ReaderViewport(
                        bitmap = bmp,
                        currentPage = 0,
                        pageCount = 5,
                        analysis = sampleAnalysis(),
                        readingMode = mode,
                        comicType = ComicType.COMIC,
                        currentStepIndex = 0,
                        showPanelGuides = false,
                        dimOutsidePanel = false,
                        autoRotateWidePanels = false,
                        panelSwipeAction = com.example.model.PanelSwipeAction.CHANGE_PANEL,
                        eInkMode = false,
                        isFullPagePeek = false,
                        accentColor = Color.Blue,
                        onAccentColor = Color.White,
                        secondaryAccentColor = Color.Cyan,
                        onStepNext = { stepNextCalls++ },
                        onStepPrev = { stepPrevCalls++ },
                        onToggleGuidedMode = {},
                        onToggleHud = {}
                    )
                }
            }
        }
        composeRule.waitForIdle()

        // Double-tap to zoom in Full Page mode
        composeRule.onRoot().performTouchInput {
            doubleClick(Offset(width * 0.5f, height * 0.5f))
        }
        composeRule.waitForIdle()

        // Volume Down in Full Page mode changes page immediately
        composeRule.runOnUiThread {
            assertTrue(controller.dispatchNext())
        }
        composeRule.waitForIdle()
        assertEquals(1, stepNextCalls)

        bmp.recycle()
    }
}
