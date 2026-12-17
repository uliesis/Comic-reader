package com.example

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Color as AndroidColor
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import com.example.data.translation.ComicTranslationTextUtils
import com.example.data.translation.DetectedPageOcrResult
import com.example.data.translation.ExtractedOcrBlock
import com.example.data.translation.OcrLineBox
import com.example.data.translation.OcrScript
import com.example.data.translation.PageTranslationBackend
import com.example.data.translation.PageTranslationUiState
import com.example.data.translation.TranslatedPageOverlay
import com.example.data.translation.TranslatedTextBlock
import com.example.data.translation.TranslationLanguage
import com.example.data.translation.TranslationProgressEvent
import com.example.model.AppLanguage
import com.example.model.ComicType
import com.example.model.NormalizedRect
import com.example.model.ReadingMode
import com.example.ui.i18n.AppLocaleManager
import com.example.ui.i18n.ProvideAppLocale
import com.example.ui.reader.LocalVolumeKeyController
import com.example.ui.reader.ReaderScreen
import com.example.ui.reader.ReaderUiState
import com.example.ui.reader.ReaderViewModel
import com.example.ui.reader.VolumeKeyController
import com.example.ui.theme.PanelFlowTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PageTranslationTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var application: Application

    @Before
    fun setup() {
        application = ApplicationProvider.getApplicationContext()
        AppLocaleManager.setLanguage(AppLanguage.SPANISH)
    }

    @After
    fun tearDown() {
        AppLocaleManager.setLanguage(AppLanguage.ENGLISH)
    }

    @Test
    fun samplePredominantBackgroundColor_filtersDarkInkInsideSpeechBubble() {
        val bmp = Bitmap.createBitmap(240, 120, Bitmap.Config.ARGB_8888)
        val balloonColor = AndroidColor.rgb(250, 246, 232) // Cream comic paper
        bmp.eraseColor(balloonColor)

        // Write dark comic lettering bars directly into pixels inside the text box
        for (y in 35..85 step 12) {
            for (dy in 0..4) {
                for (x in 36..204) {
                    bmp.setPixel(x, y + dy, AndroidColor.BLACK)
                }
            }
        }

        val (sampledBg, contrastInk) = ComicTranslationTextUtils.samplePredominantBackgroundColor(
            bitmap = bmp,
            rect = Rect(32, 28, 208, 92)
        )

        assertTrue(AndroidColor.red(sampledBg) >= 240)
        assertTrue(AndroidColor.green(sampledBg) >= 235)
        assertTrue(AndroidColor.blue(sampledBg) >= 220)
        assertEquals(0xFF141518.toInt(), contrastInk)
        bmp.recycle()
    }

    @Test
    fun samplePredominantBackgroundColor_picksWhiteTextOnDarkCaptionBox() {
        val bmp = Bitmap.createBitmap(200, 100, Bitmap.Config.ARGB_8888)
        val darkBox = AndroidColor.rgb(28, 30, 38)
        bmp.eraseColor(darkBox)

        for (y in 30..70 step 12) {
            for (dy in 0..4) {
                for (x in 30..170) {
                    bmp.setPixel(x, y + dy, AndroidColor.WHITE)
                }
            }
        }

        val (sampledBg, contrastInk) = ComicTranslationTextUtils.samplePredominantBackgroundColor(
            bitmap = bmp,
            rect = Rect(24, 24, 176, 76)
        )

        assertTrue(AndroidColor.red(sampledBg) <= 40)
        assertTrue(AndroidColor.green(sampledBg) <= 40)
        assertEquals(AndroidColor.WHITE, contrastInk)
        bmp.recycle()
    }

    @Test
    fun normalizeAndGroupComicText_convertsAllCapsAndPreservesBubbleGrouping() {
        val normalized = ComicTranslationTextUtils.normalizeComicTextForTranslation(
            "I'M GOING TO\nSAVE THE CITY! STAY-\nBACK!"
        )
        assertEquals("I'm going to save the city! Stayback!", normalized)

        val lines = listOf(
            OcrLineBox(Rect(40, 40, 180, 70), "HELLO THERE,"),
            OcrLineBox(Rect(42, 74, 178, 104), "MY FRIEND!"),
            // Distinct bubble much further down
            OcrLineBox(Rect(50, 220, 190, 250), "WATCH OUT!")
        )
        val grouped = ComicTranslationTextUtils.groupOcrLinesIntoTranslationRects(lines)
        assertEquals(2, grouped.size)
        assertEquals("HELLO THERE, MY FRIEND!", grouped[0].text)
        assertEquals("WATCH OUT!", grouped[1].text)
    }

    @Test
    fun readerTopBar_showsTranslateIconInReplacedSlotAndOpensLanguageSelector() {
        val bmp = Bitmap.createBitmap(400, 600, Bitmap.Config.ARGB_8888)
        val volumeController = VolumeKeyController()

        var openCalls = 0
        var lastManualSource: TranslationLanguage? = TranslationLanguage.SPANISH
        var lastTarget: TranslationLanguage? = null
        var confirmCalls = 0
        var toggleCalls = 0

        composeRule.setContent {
            var uiState by remember {
                mutableStateOf(
                    ReaderUiState(
                        documentUri = "file:///test.cbz",
                        title = "Spider-Man",
                        readingMode = ReadingMode.PANEL_BY_PANEL,
                        comicType = ComicType.COMIC,
                        pageCount = 10,
                        currentPage = 2,
                        bitmap = bmp,
                        isLoading = false,
                        translation = PageTranslationUiState(
                            detectedSourceLanguage = TranslationLanguage.ENGLISH,
                            targetLanguage = TranslationLanguage.SPANISH
                        )
                    )
                )
            }

            PanelFlowTheme {
                ProvideAppLocale(AppLanguage.SPANISH) {
                    CompositionLocalProvider(LocalVolumeKeyController provides volumeController) {
                        ReaderScreen(
                            state = uiState,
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
                            onSaveEditedPanels = {},
                            onOpenTranslateSheet = {
                                openCalls++
                                uiState = uiState.copy(
                                    translation = uiState.translation.copy(isDialogVisible = true)
                                )
                            },
                            onDismissTranslateSheet = {
                                uiState = uiState.copy(
                                    translation = uiState.translation.copy(isDialogVisible = false)
                                )
                            },
                            onSelectManualSourceLanguage = { lang ->
                                lastManualSource = lang
                                uiState = uiState.copy(
                                    translation = uiState.translation.copy(manualSourceLanguage = lang)
                                )
                            },
                            onSelectTargetTranslationLanguage = { lang ->
                                lastTarget = lang
                                uiState = uiState.copy(
                                    translation = uiState.translation.copy(targetLanguage = lang)
                                )
                            },
                            onConfirmTranslatePage = {
                                confirmCalls++
                                val overlay = TranslatedPageOverlay(
                                    documentUri = uiState.documentUri,
                                    pageIndex = uiState.currentPage,
                                    sourceLanguage = uiState.translation.effectiveSourceLanguage,
                                    targetLanguage = uiState.translation.targetLanguage,
                                    detectedSourceLanguage = uiState.translation.detectedSourceLanguage,
                                    blocks = listOf(
                                        TranslatedTextBlock(
                                            normBounds = NormalizedRect(0.2f, 0.2f, 0.7f, 0.35f),
                                            originalText = "HELLO",
                                            translatedText = "HOLA",
                                            backgroundColorArgb = AndroidColor.WHITE,
                                            textColorArgb = AndroidColor.BLACK
                                        )
                                    )
                                )
                                uiState = uiState.copy(
                                    pageTranslations = mapOf(2 to overlay),
                                    translation = uiState.translation.copy(
                                        isDialogVisible = false,
                                        activeOverlay = overlay,
                                        isOverlayVisible = true
                                    )
                                )
                            },
                            onTogglePageTranslationVisibility = {
                                toggleCalls++
                                val nextHidden = if (2 in uiState.hiddenTranslationPages) {
                                    uiState.hiddenTranslationPages - 2
                                } else {
                                    uiState.hiddenTranslationPages + 2
                                }
                                uiState = uiState.copy(hiddenTranslationPages = nextHidden)
                            }
                        )
                    }
                }
            }
        }

        // Old Fullscreen top-bar button was replaced by Translate button
        composeRule.onNodeWithTag("full_page_peek_button").assertDoesNotExist()
        composeRule.onNodeWithTag("reader_translate_button").assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        assertEquals(1, openCalls)

        // Language selector sheet appears with auto-detected source language
        composeRule.onNodeWithTag("reader_translate_sheet").assertIsDisplayed()
        composeRule.onNodeWithText("Detectado automáticamente: Inglés").assertIsDisplayed()

        // User can manually change source language
        composeRule.onNodeWithTag("translate_source_selector").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("translate_source_option_ja").performClick()
        composeRule.waitForIdle()
        assertEquals(TranslationLanguage.JAPANESE, lastManualSource)
        composeRule.onNodeWithTag("translate_source_selector")
            .assert(hasText("Japonés"))

        // User picks target language & confirms translation
        composeRule.onNodeWithTag("translate_target_chip_fr").performScrollTo().performClick()
        composeRule.waitForIdle()
        assertEquals(TranslationLanguage.FRENCH, lastTarget)

        composeRule.onNodeWithTag("translate_confirm_button").performScrollTo().performClick()
        composeRule.waitForIdle()
        assertEquals(1, confirmCalls)

        // Quick-toggle pill allows switching back to Original cleanly
        composeRule.onNodeWithTag("reader_translate_toggle_pill").assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        assertEquals(1, toggleCalls)
        composeRule.onNodeWithText("Original").assertIsDisplayed()
        bmp.recycle()
    }

    @Test
    fun readerViewModel_detectsLanguageAllowsManualSourceOverrideAndCachesOverlay() = runBlocking {
        val viewModel = ReaderViewModel(application)
        var capturedSourceOnTranslate: TranslationLanguage? = null
        var capturedTargetOnTranslate: TranslationLanguage? = null
        var translateInvocations = 0

        viewModel.translationBackend = object : PageTranslationBackend {
            override suspend fun detectLanguageAndBlocks(
                bitmap: Bitmap,
                comicType: ComicType,
                preferredSource: TranslationLanguage?
            ): DetectedPageOcrResult {
                return DetectedPageOcrResult(
                    detectedLanguage = TranslationLanguage.ENGLISH,
                    ocrScript = OcrScript.LATIN,
                    blocks = listOf(
                        ExtractedOcrBlock(
                            normBounds = NormalizedRect(0.1f, 0.1f, 0.6f, 0.25f),
                            rawText = "LOOK OUT!",
                            normalizedText = "Look out!",
                            backgroundColorArgb = AndroidColor.WHITE,
                            textColorArgb = AndroidColor.BLACK
                        )
                    )
                )
            }

            override suspend fun translatePage(
                bitmap: Bitmap,
                documentUri: String,
                pageIndex: Int,
                comicType: ComicType,
                ocrResult: DetectedPageOcrResult?,
                sourceLanguage: TranslationLanguage,
                targetLanguage: TranslationLanguage,
                onProgress: (TranslationProgressEvent) -> Unit
            ): TranslatedPageOverlay {
                translateInvocations++
                capturedSourceOnTranslate = sourceLanguage
                capturedTargetOnTranslate = targetLanguage
                onProgress(TranslationProgressEvent.TranslatingBlocks)
                return TranslatedPageOverlay(
                    documentUri = documentUri,
                    pageIndex = pageIndex,
                    sourceLanguage = sourceLanguage,
                    targetLanguage = targetLanguage,
                    detectedSourceLanguage = ocrResult?.detectedLanguage,
                    blocks = listOf(
                        TranslatedTextBlock(
                            normBounds = NormalizedRect(0.1f, 0.1f, 0.6f, 0.25f),
                            originalText = "LOOK OUT!",
                            translatedText = "¡Cuidado!",
                            backgroundColorArgb = AndroidColor.WHITE,
                            textColorArgb = AndroidColor.BLACK
                        )
                    )
                )
            }
        }

        // Inject synthetic active bitmap into uiState for detection & translation check via open/manual flow
        val bmp = Bitmap.createBitmap(200, 300, Bitmap.Config.ARGB_8888)
        val field = ReaderViewModel::class.java.getDeclaredField("_uiState")
        field.isAccessible = true
        @Suppress("UNCHECKED_CAST")
        val mutableState = field.get(viewModel) as kotlinx.coroutines.flow.MutableStateFlow<ReaderUiState>
        mutableState.value = ReaderUiState(
            documentUri = "file:///sample.cbz",
            title = "Sample",
            currentPage = 0,
            pageCount = 5,
            bitmap = bmp,
            isLoading = false
        )

        viewModel.openTranslateSheet()
        delay(80)

        assertTrue(viewModel.uiState.value.translation.isDialogVisible)
        assertEquals(TranslationLanguage.ENGLISH, viewModel.uiState.value.translation.detectedSourceLanguage)
        assertEquals(TranslationLanguage.SPANISH, viewModel.uiState.value.translation.targetLanguage)

        // Override source manually and choose Portuguese target
        viewModel.setManualSourceLanguage(TranslationLanguage.FRENCH)
        viewModel.setTargetTranslationLanguage(TranslationLanguage.PORTUGUESE)
        viewModel.confirmTranslatePage()
        delay(80)

        assertEquals(1, translateInvocations)
        assertEquals(TranslationLanguage.FRENCH, capturedSourceOnTranslate)
        assertEquals(TranslationLanguage.PORTUGUESE, capturedTargetOnTranslate)
        assertFalse(viewModel.uiState.value.translation.isDialogVisible)
        assertTrue(viewModel.uiState.value.isTranslationVisibleOnCurrentPage)
        assertNotNull(viewModel.uiState.value.activePageOverlay)

        // Calling translate again with same languages uses cached overlay (no backend re-call)
        viewModel.togglePageTranslationVisibility()
        assertFalse(viewModel.uiState.value.isTranslationVisibleOnCurrentPage)
        viewModel.confirmTranslatePage()
        delay(80)
        assertEquals(1, translateInvocations)
        assertTrue(viewModel.uiState.value.isTranslationVisibleOnCurrentPage)
        bmp.recycle()
    }
}
