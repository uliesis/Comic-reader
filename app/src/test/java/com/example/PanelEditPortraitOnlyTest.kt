package com.example

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import com.example.model.AppLanguage
import com.example.model.ComicType
import com.example.model.NormalizedRect
import com.example.model.PageAnalysisResult
import com.example.model.PanelFocusStep
import com.example.model.ReadingDirection
import com.example.model.ReadingMode
import com.example.ui.i18n.AppLocaleManager
import com.example.ui.i18n.LocalAppLanguage
import com.example.ui.i18n.ProvideAppLocale
import com.example.ui.reader.ReaderScreen
import com.example.ui.reader.ReaderUiState
import com.example.ui.theme.PanelFlowTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PanelEditPortraitOnlyTest {

    @get:Rule
    val composeRule = createComposeRule()

    @After
    fun resetLocale() {
        AppLocaleManager.setLanguage(AppLanguage.ENGLISH)
    }

    private fun sampleState(eInkMode: Boolean = false): ReaderUiState {
        val bmp = Bitmap.createBitmap(400, 600, Bitmap.Config.ARGB_8888)
        val panel = NormalizedRect(0.1f, 0.1f, 0.9f, 0.9f)
        return ReaderUiState(
            documentUri = "content://test/comic.cbz",
            title = "Test Issue #1",
            readingMode = ReadingMode.PANEL_BY_PANEL,
            comicType = ComicType.COMIC,
            pageCount = 5,
            currentPage = 0,
            currentStepIndex = 0,
            totalStepsOnPage = 1,
            bitmap = bmp,
            isLoading = false,
            eInkMode = eInkMode,
            analysis = PageAnalysisResult(
                pageIndex = 0,
                imageWidth = 400,
                imageHeight = 600,
                panels = emptyList(),
                panelSteps = listOf(
                    PanelFocusStep(
                        stepIndex = 0,
                        panelIndex = 0,
                        bounds = panel,
                        isFullPageOverview = false
                    )
                ),
                readingDirection = ReadingDirection.LEFT_TO_RIGHT
            )
        )
    }

    private fun renderReader(
        language: AppLanguage,
        eInkMode: Boolean = false,
        onEnterEdit: () -> Unit
    ) {
        AppLocaleManager.setLanguage(language)
        composeRule.setContent {
            PanelFlowTheme {
                CompositionLocalProvider(LocalAppLanguage provides language) {
                    ProvideAppLocale {
                        Box(modifier = Modifier.fillMaxSize()) {
                            ReaderScreen(
                                state = sampleState(eInkMode = eInkMode),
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
                                onEnterPanelEditMode = onEnterEdit,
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
    }

    @Test
    @Config(qualifiers = "w800dp-h400dp-land")
    fun `edit panels button in landscape blocks opening editor and shows English notice`() {
        var enterCalls = 0
        renderReader(language = AppLanguage.ENGLISH) {
            enterCalls++
        }

        composeRule.onNodeWithTag("enter_panel_edit_button").performClick()
        composeRule.waitForIdle()

        assertEquals(0, enterCalls)
        composeRule.onNodeWithTag("reader_portrait_only_notice")
            .assertIsDisplayed()
            .assertTextEquals("Rotate device to portrait to edit panels.")
    }

    @Test
    @Config(qualifiers = "w800dp-h400dp-land")
    fun `edit panels button in landscape with eInk shows Spanish notice without opening editor`() {
        var enterCalls = 0
        renderReader(
            language = AppLanguage.SPANISH,
            eInkMode = true
        ) {
            enterCalls++
        }

        composeRule.onNodeWithTag("enter_panel_edit_button").performClick()
        composeRule.waitForIdle()

        assertEquals(0, enterCalls)
        composeRule.onNodeWithTag("reader_portrait_only_notice")
            .assertIsDisplayed()
            .assertTextEquals("Gira el dispositivo a vertical para editar las viñetas.")
    }

    @Test
    @Config(qualifiers = "w400dp-h800dp-port")
    fun `edit panels button in portrait opens editor directly without notice`() {
        var enterCalls = 0
        renderReader(language = AppLanguage.SPANISH) {
            enterCalls++
        }

        composeRule.onNodeWithTag("enter_panel_edit_button").performClick()
        composeRule.waitForIdle()

        assertEquals(1, enterCalls)
        assertEquals(
            0,
            composeRule.onAllNodesWithTag("reader_portrait_only_notice").fetchSemanticsNodes().size
        )
    }
}
