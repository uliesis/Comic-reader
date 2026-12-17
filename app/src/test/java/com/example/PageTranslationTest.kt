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
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.local.ReaderPreferencesStore
import com.example.data.local.UserIdiomEntity
import com.example.data.translation.ComicTranslationTextUtils
import com.example.data.translation.DetectedPageOcrResult
import com.example.data.translation.ExtractedOcrBlock
import com.example.data.translation.IdiomEntry
import com.example.data.translation.OcrLineBox
import com.example.data.translation.OcrScript
import com.example.data.translation.PageContextTranslationHelper
import com.example.data.translation.PageTranslationBackend
import com.example.data.translation.PageTranslationUiState
import com.example.data.translation.TranslatedPageOverlay
import com.example.data.translation.TranslatedTextBlock
import com.example.data.translation.TranslationGlossaryManager
import com.example.data.translation.TranslationLanguage
import com.example.data.translation.TranslationProgressEvent
import com.example.data.translation.TranslationProtectionEngine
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
import kotlinx.coroutines.flow.first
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

    @Test
    fun preloadedGlossariesAndExceptions_loadMinimumCountsAndUserEntryOverridesPreloaded() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(application, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val dao = db.userIdiomDao()
            val manager = TranslationGlossaryManager(application, dao)

            val enEs = manager.getPreloadedIdioms("en", "es")
            val esEn = manager.getPreloadedIdioms("es", "en")
            val jaEs = manager.getPreloadedIdioms("ja", "es")
            val exceptions = manager.getExceptions()

            assertTrue("Expected >= 50 en->es idioms, got ${enEs.size}", enEs.size >= 50)
            assertTrue("Expected >= 30 es->en idioms, got ${esEn.size}", esEn.size >= 30)
            assertTrue("Expected >= 20 ja->es idioms, got ${jaEs.size}", jaEs.size >= 20)

            assertEquals("mucha suerte", enEs.first { it.source == "break a leg" }.target)
            assertEquals("pan comido", enEs.first { it.source == "piece of cake" }.target)
            assertEquals("está lloviendo a cántaros", enEs.first { it.source == "it is raining cats and dogs" }.target)
            assertEquals("sin esfuerzo no hay recompensa", enEs.first { it.source == "no pain no gain" }.target)

            assertTrue(exceptions.contains("Batman"))
            assertTrue(exceptions.contains("Spider-Man"))
            assertTrue(exceptions.contains("Ranma"))
            assertTrue(exceptions.contains("BOOM"))
            assertTrue(exceptions.contains("KRAK"))

            // User idiom overrides preloaded duplicate and adds new entry
            dao.insert(
                UserIdiomEntity(
                    sourceLanguage = "en",
                    targetLanguage = "es",
                    source = "break a leg",
                    target = "rompete una pierna no, suerte",
                    createdAt = 1_000L,
                    isUserAdded = 1
                )
            )
            dao.insert(
                UserIdiomEntity(
                    sourceLanguage = "en",
                    targetLanguage = "es",
                    source = "holy cow",
                    target = "madre mía",
                    createdAt = 2_000L,
                    isUserAdded = 1
                )
            )

            val merged = manager.getMergedGlossary("en", "es")
            assertEquals("rompete una pierna no, suerte", merged.first { it.source == "break a leg" }.target)
            assertEquals("madre mía", merged.first { it.source == "holy cow" }.target)
            // Longest source comes first
            assertTrue(merged.first().source.length >= merged.last().source.length)
        } finally {
            db.close()
        }
    }

    @Test
    fun protectionEngine_respectsWordBoundariesLongestMatchExceptionsAndFallbackOnLostToken() {
        val idioms = listOf(
            IdiomEntry("raining cats and dogs", "lloviendo a cántaros", "en", "es"),
            IdiomEntry("it is raining cats and dogs", "está lloviendo a cántaros", "en", "es"),
            IdiomEntry("break a leg", "mucha suerte", "en", "es")
        )
        val exceptions = listOf("Spider-Man", "BOOM")

        // Longest idiom wins + exceptions kept
        val protected = TranslationProtectionEngine.protectText(
            input = "Spider-Man said: It is raining cats and dogs! BOOM!",
            idioms = idioms,
            exceptions = exceptions
        )
        assertTrue(protected.protectedText.contains("__IDIOM_0__"))
        assertTrue(protected.protectedText.contains("__KEEP_0__"))
        assertTrue(protected.protectedText.contains("__KEEP_1__"))
        assertEquals("está lloviendo a cántaros", protected.tokenToReplacement["__IDIOM_0__"])
        assertEquals("Spider-Man", protected.tokenToReplacement["__KEEP_0__"])
        assertEquals("BOOM", protected.tokenToReplacement["__KEEP_1__"])

        val restored = TranslationProtectionEngine.restoreText(
            translatedText = "__KEEP_0__ dijo: __IDIOM_0__! __KEEP_1__!",
            expectedTokens = protected.tokenToReplacement,
            fallbackOriginal = "ORIGINAL"
        )
        assertEquals("Spider-Man dijo: está lloviendo a cántaros! BOOM!", restored)

        // Word boundary check: "break a legend" must NOT trigger "break a leg"
        val boundaryCheck = TranslationProtectionEngine.protectText(
            input = "You will break a legend today",
            idioms = idioms,
            exceptions = exceptions
        )
        assertEquals("You will break a legend today", boundaryCheck.protectedText)
        assertTrue(boundaryCheck.tokenToReplacement.isEmpty())

        // Lost token fallback: never leak token or partial corruption
        val lostFallback = TranslationProtectionEngine.restoreText(
            translatedText = "dijo algo sin el token",
            expectedTokens = protected.tokenToReplacement,
            fallbackOriginal = "ORIGINAL TEXT"
        )
        assertEquals("ORIGINAL TEXT", lostFallback)
        assertFalse(lostFallback.contains("__IDIOM_"))
        assertFalse(lostFallback.contains("__KEEP_"))
    }

    @Test
    fun pageContextTranslation_ordersByComicTypeTranslatesOnceAndFallsBackWhenMarkerMissing() = runBlocking {
        val leftTop = ExtractedOcrBlock(
            normBounds = NormalizedRect(0.05f, 0.10f, 0.40f, 0.25f),
            rawText = "PIECE OF CAKE!",
            normalizedText = "Piece of cake!",
            backgroundColorArgb = AndroidColor.WHITE,
            textColorArgb = AndroidColor.BLACK
        )
        val rightTop = ExtractedOcrBlock(
            normBounds = NormalizedRect(0.55f, 0.11f, 0.92f, 0.26f),
            rawText = "WATCH OUT, BATMAN!",
            normalizedText = "Watch out, Batman!",
            backgroundColorArgb = AndroidColor.WHITE,
            textColorArgb = AndroidColor.BLACK
        )
        val bottom = ExtractedOcrBlock(
            normBounds = NormalizedRect(0.20f, 0.65f, 0.70f, 0.80f),
            rawText = "BOOM!",
            normalizedText = "BOOM!",
            backgroundColorArgb = AndroidColor.WHITE,
            textColorArgb = AndroidColor.BLACK
        )

        // Check reading order LTR vs RTL
        val ltr = PageContextTranslationHelper.orderBlocksInReadingOrder(
            listOf(bottom, rightTop, leftTop),
            ComicType.COMIC
        )
        assertEquals(listOf(leftTop, rightTop, bottom), ltr)

        val rtl = PageContextTranslationHelper.orderBlocksInReadingOrder(
            listOf(bottom, leftTop, rightTop),
            ComicType.MANGA
        )
        assertEquals(listOf(rightTop, leftTop, bottom), rtl)

        val idioms = listOf(
            IdiomEntry("piece of cake", "pan comido", "en", "es"),
            IdiomEntry("watch out", "ten cuidado", "en", "es")
        )
        val exceptions = listOf("Batman", "BOOM")

        // Single combined call succeeds
        var singleCallCount = 0
        val combinedResult = PageContextTranslationHelper.translateBlocksWithContext(
            blocks = listOf(bottom, rightTop, leftTop),
            comicType = ComicType.COMIC,
            idioms = idioms,
            exceptions = exceptions,
            translateFn = { text ->
                singleCallCount++
                assertTrue(text.startsWith("[1]"))
                assertTrue(text.contains("[2]"))
                assertTrue(text.contains("[3]"))
                // Echo back with markers & tokens intact
                text
            }
        )
        assertEquals(1, singleCallCount)
        assertEquals(3, combinedResult.size)
        assertEquals("pan comido!", combinedResult[0].translatedText)
        assertEquals("ten cuidado, Batman!", combinedResult[1].translatedText)
        assertEquals("BOOM!", combinedResult[2].translatedText)

        // Missing marker triggers immediate block-by-block fallback with glossary protection
        var fallbackCalls = 0
        val fallbackResult = PageContextTranslationHelper.translateBlocksWithContext(
            blocks = listOf(leftTop, rightTop),
            comicType = ComicType.COMIC,
            idioms = idioms,
            exceptions = exceptions,
            translateFn = { text ->
                fallbackCalls++
                if (fallbackCalls == 1) {
                    // Simulate ML Kit dropping marker [2]
                    "[1] broken output without second marker"
                } else {
                    text
                }
            }
        )
        assertEquals(3, fallbackCalls) // 1 combined attempt + 2 block-by-block fallbacks
        assertEquals("pan comido!", fallbackResult[0].translatedText)
        assertEquals("ten cuidado, Batman!", fallbackResult[1].translatedText)
    }

    @Test
    fun autoTranslate_persistsPreferenceTranslatesOnPageTurnCancelsStaleAndPreloadsNext() = runBlocking {
        val prefsStore = ReaderPreferencesStore(application)
        prefsStore.setAutoTranslateEnabled(true)
        assertTrue(prefsStore.preferences.first().autoTranslateEnabled)

        val viewModel = ReaderViewModel(application)
        val translatedPagesLog = mutableListOf<Int>()
        val startedPages = mutableListOf<Int>()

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
                            rawText = "HELLO",
                            normalizedText = "Hello",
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
                startedPages.add(pageIndex)
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                    delay(40)
                }
                translatedPagesLog.add(pageIndex)
                return TranslatedPageOverlay(
                    documentUri = documentUri,
                    pageIndex = pageIndex,
                    sourceLanguage = sourceLanguage,
                    targetLanguage = targetLanguage,
                    detectedSourceLanguage = TranslationLanguage.ENGLISH,
                    blocks = listOf(
                        TranslatedTextBlock(
                            normBounds = NormalizedRect(0.1f, 0.1f, 0.6f, 0.25f),
                            originalText = "HELLO $pageIndex",
                            translatedText = "HOLA $pageIndex",
                            backgroundColorArgb = AndroidColor.WHITE,
                            textColorArgb = AndroidColor.BLACK
                        )
                    )
                )
            }
        }

        val bmp = Bitmap.createBitmap(120, 180, Bitmap.Config.ARGB_8888)
        val field = ReaderViewModel::class.java.getDeclaredField("_uiState")
        field.isAccessible = true
        @Suppress("UNCHECKED_CAST")
        val mutableState = field.get(viewModel) as kotlinx.coroutines.flow.MutableStateFlow<ReaderUiState>
        mutableState.value = ReaderUiState(
            documentUri = "file:///auto.cbz",
            title = "Auto Comic",
            currentPage = 0,
            pageCount = 5,
            bitmap = bmp,
            isLoading = false,
            translation = PageTranslationUiState(
                detectedSourceLanguage = TranslationLanguage.ENGLISH,
                targetLanguage = TranslationLanguage.SPANISH,
                autoTranslateEnabled = true
            )
        )

        // Rapid page turn: page 1 starts, then immediately jump to page 2 -> page 1 cancelled, page 2 completes
        mutableState.value = mutableState.value.copy(currentPage = 1)
        viewModel.onPageActiveForTranslation(1)
        org.robolectric.shadows.ShadowLooper.idleMainLooper()
        delay(10)
        mutableState.value = mutableState.value.copy(currentPage = 2)
        viewModel.onPageActiveForTranslation(2)
        val deadline = System.currentTimeMillis() + 1_500L
        while (2 !in translatedPagesLog && System.currentTimeMillis() < deadline) {
            org.robolectric.shadows.ShadowLooper.idleMainLooper()
            delay(20)
        }
        org.robolectric.shadows.ShadowLooper.idleMainLooper()

        assertTrue(2 in translatedPagesLog)
        assertFalse("Rapidly skipped page 1 should have been cancelled", 1 in translatedPagesLog)
        assertNotNull(viewModel.uiState.value.pageTranslations[2])
        assertTrue(viewModel.uiState.value.isTranslationVisibleOnCurrentPage)

        // Navigating back to already-translated page 2 reuses cached overlay without re-translating
        val callsBeforeRevisit = translatedPagesLog.size
        viewModel.onPageActiveForTranslation(2)
        org.robolectric.shadows.ShadowLooper.idleMainLooper()
        assertEquals(callsBeforeRevisit, translatedPagesLog.size)

        // Toggle visibility must NOT disable autoTranslateEnabled
        viewModel.togglePageTranslationVisibility()
        assertFalse(viewModel.uiState.value.isTranslationVisibleOnCurrentPage)
        assertTrue(viewModel.uiState.value.translation.autoTranslateEnabled)

        // Turning autoTranslate OFF keeps already-translated pages intact
        viewModel.setAutoTranslateEnabled(false)
        org.robolectric.shadows.ShadowLooper.idleMainLooper()
        delay(40)
        org.robolectric.shadows.ShadowLooper.idleMainLooper()
        assertFalse(viewModel.uiState.value.translation.autoTranslateEnabled)
        assertNotNull(viewModel.uiState.value.pageTranslations[2])
        assertFalse(prefsStore.preferences.first().autoTranslateEnabled)

        bmp.recycle()
    }

    @Test
    fun translationSheet_autoTranslateSwitchAndCustomIdiomDialogCrudFlow() {
        val bmp = Bitmap.createBitmap(300, 450, Bitmap.Config.ARGB_8888)
        val volumeController = VolumeKeyController()

        var autoEnabledFlag = false
        var addedPair: Pair<String, String>? = null
        var updatedTriple: Triple<Long, String, String>? = null
        var deletedId: Long? = null

        composeRule.setContent {
            var uiState by remember {
                mutableStateOf(
                    ReaderUiState(
                        documentUri = "file:///idiom_ui.cbz",
                        title = "Idiom Test",
                        pageCount = 5,
                        currentPage = 0,
                        bitmap = bmp,
                        isLoading = false,
                        translation = PageTranslationUiState(
                            isDialogVisible = true,
                            detectedSourceLanguage = TranslationLanguage.ENGLISH,
                            targetLanguage = TranslationLanguage.SPANISH,
                            autoTranslateEnabled = false
                        ),
                        userIdiomsForCurrentPair = listOf(
                            UserIdiomEntity(
                                id = 42L,
                                sourceLanguage = "en",
                                targetLanguage = "es",
                                source = "holy cow",
                                target = "madre mía"
                            )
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
                            onSetAutoTranslateEnabled = { enabled ->
                                autoEnabledFlag = enabled
                                uiState = uiState.copy(
                                    translation = uiState.translation.copy(autoTranslateEnabled = enabled)
                                )
                            },
                            onAddUserIdiom = { src, dst ->
                                addedPair = src to dst
                                val newIdiom = UserIdiomEntity(
                                    id = 43L,
                                    sourceLanguage = "en",
                                    targetLanguage = "es",
                                    source = src.lowercase(),
                                    target = dst
                                )
                                uiState = uiState.copy(
                                    userIdiomsForCurrentPair = uiState.userIdiomsForCurrentPair + newIdiom
                                )
                            },
                            onUpdateUserIdiom = { id, src, dst ->
                                updatedTriple = Triple(id, src, dst)
                                uiState = uiState.copy(
                                    userIdiomsForCurrentPair = uiState.userIdiomsForCurrentPair.map {
                                        if (it.id == id) it.copy(source = src.lowercase(), target = dst) else it
                                    }
                                )
                            },
                            onDeleteUserIdiom = { id ->
                                deletedId = id
                                uiState = uiState.copy(
                                    userIdiomsForCurrentPair = uiState.userIdiomsForCurrentPair.filterNot { it.id == id }
                                )
                            }
                        )
                    }
                }
            }
        }

        // Toggle auto-translate switch
        composeRule.onNodeWithTag("translate_auto_switch")
            .performScrollTo()
            .assertIsOff()
            .performClick()
        composeRule.waitForIdle()
        assertTrue(autoEnabledFlag)
        composeRule.onNodeWithTag("translate_auto_switch").assertIsOn()

        // Open Add Idiom dialog
        composeRule.onNodeWithTag("translate_add_idiom_button")
            .performScrollTo()
            .performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("idiom_glossary_dialog").assertIsDisplayed()
        composeRule.onNodeWithTag("idiom_language_pair_display").assertIsDisplayed()
        composeRule.onNodeWithText("Inglés → Español").assertIsDisplayed()

        // Add new custom idiom
        composeRule.onNodeWithTag("idiom_source_input").performTextInput("good grief")
        composeRule.onNodeWithTag("idiom_target_input").performTextInput("cielo santo")
        composeRule.onNodeWithTag("idiom_save_button").performClick()
        composeRule.waitForIdle()
        assertEquals("good grief" to "cielo santo", addedPair)

        // Edit existing user idiom
        composeRule.onNodeWithTag("idiom_edit_42").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("idiom_target_input").performTextClearance()
        composeRule.onNodeWithTag("idiom_target_input").performTextInput("vaya por Dios")
        composeRule.onNodeWithTag("idiom_save_button").performClick()
        composeRule.waitForIdle()
        assertEquals(Triple(42L, "holy cow", "vaya por Dios"), updatedTriple)

        // Delete user idiom
        composeRule.onNodeWithTag("idiom_delete_42").performScrollTo().performClick()
        composeRule.waitForIdle()
        assertEquals(42L, deletedId)

        bmp.recycle()
    }

    @Test
    fun `translation sheet shows stop translating button below retranslate and disables translation`() {
        val bmp = Bitmap.createBitmap(400, 600, Bitmap.Config.ARGB_8888)
        val volumeController = VolumeKeyController()
        var stopCalls = 0
        val overlay = TranslatedPageOverlay(
            documentUri = "file:///test.cbz",
            pageIndex = 0,
            sourceLanguage = TranslationLanguage.ENGLISH,
            targetLanguage = TranslationLanguage.SPANISH,
            detectedSourceLanguage = TranslationLanguage.ENGLISH,
            blocks = listOf(
                TranslatedTextBlock(
                    normBounds = NormalizedRect(0.1f, 0.1f, 0.5f, 0.25f),
                    originalText = "Hello",
                    translatedText = "Hola",
                    backgroundColorArgb = AndroidColor.WHITE,
                    textColorArgb = AndroidColor.BLACK
                )
            )
        )

        composeRule.setContent {
            var uiState by remember {
                mutableStateOf(
                    ReaderUiState(
                        documentUri = "file:///test.cbz",
                        title = "Batman",
                        readingMode = ReadingMode.FULL_PAGE,
                        comicType = ComicType.COMIC,
                        pageCount = 5,
                        currentPage = 0,
                        bitmap = bmp,
                        isLoading = false,
                        pageTranslations = mapOf(0 to overlay),
                        translation = PageTranslationUiState(
                            isDialogVisible = true,
                            detectedSourceLanguage = TranslationLanguage.ENGLISH,
                            targetLanguage = TranslationLanguage.SPANISH,
                            autoTranslateEnabled = true,
                            activeOverlay = overlay,
                            isOverlayVisible = true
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
                            onStopTranslating = {
                                stopCalls++
                                uiState = uiState.copy(
                                    pageTranslations = emptyMap(),
                                    hiddenTranslationPages = emptySet(),
                                    translation = uiState.translation.copy(
                                        isDialogVisible = false,
                                        autoTranslateEnabled = false,
                                        activeOverlay = null,
                                        isOverlayVisible = false
                                    )
                                )
                            }
                        )
                    }
                }
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("translate_confirm_button").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Aplicar y re-traducir").assertIsDisplayed()
        composeRule.onNodeWithTag("translate_stop_button").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Dejar de traducir").assertIsDisplayed()

        composeRule.onNodeWithTag("translate_stop_button").performClick()
        composeRule.waitForIdle()
        assertEquals(1, stopCalls)
        composeRule.onNodeWithTag("translate_stop_button").assertDoesNotExist()

        bmp.recycle()
    }
}
