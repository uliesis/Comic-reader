package com.example

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.local.CollectionComicEntity
import com.example.data.local.ComicLinkEntity
import com.example.data.local.ReadingGuideEntity
import com.example.data.local.ReadingGuideStepEntity
import com.example.model.CollectionStatus
import com.example.model.ComicType
import com.example.model.ReadingMode
import com.example.ui.i18n.AppLocaleManager
import com.example.ui.i18n.ProvideAppLocale
import com.example.ui.library.ReadingModeSelectorBlock
import com.example.ui.reader.LocalVolumeKeyController
import com.example.ui.reader.ReaderScreen
import com.example.ui.reader.ReaderUiState
import com.example.ui.reader.VolumeKeyController
import com.example.ui.reader.ZoomState
import com.example.ui.theme.PanelFlowTheme
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class VerticalScrollAndReadingStatusTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var context: Context
    private lateinit var db: AppDatabase

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext<Application>()
        AppLocaleManager.setLanguage(com.example.model.AppLanguage.ENGLISH)
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() {
        db.close()
    }

    private fun testPageBitmap(): Bitmap =
        Bitmap.createBitmap(400, 600, Bitmap.Config.ARGB_8888).apply {
            eraseColor(AndroidColor.LTGRAY)
        }

    @Test
    fun readingModeDropdown_displaysThreeExclusiveOptions_andUpdatesSelectionWithCheck() {
        var selected by mutableStateOf(ReadingMode.FULL_PAGE)

        composeRule.setContent {
            ProvideAppLocale {
                PanelFlowTheme(dynamicColor = false) {
                    ReadingModeSelectorBlock(
                        selectedMode = selected,
                        onSelectMode = { selected = it }
                    )
                }
            }
        }

        // Compact single-row dropdown shows current mode
        composeRule.onNodeWithTag("reading_mode_dropdown").assertIsDisplayed()
        composeRule.onNodeWithText("Full Page").assertIsDisplayed()

        // Open menu -> 3 options in order with check only on Full Page
        composeRule.onNodeWithTag("reading_mode_dropdown").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("mode_full_page_option").assertIsDisplayed()
        composeRule.onNodeWithTag("mode_panel_by_panel_option").assertIsDisplayed()
        composeRule.onNodeWithTag("mode_vertical_scroll_option").assertIsDisplayed()
        composeRule.onNodeWithTag("mode_full_page_option_check", useUnmergedTree = true).assertExists()
        composeRule.onNodeWithTag("mode_panel_by_panel_option_check", useUnmergedTree = true).assertDoesNotExist()
        composeRule.onNodeWithTag("mode_vertical_scroll_option_check", useUnmergedTree = true).assertDoesNotExist()

        // Choose Vertical Scroll
        composeRule.onNodeWithTag("mode_vertical_scroll_option").performClick()
        composeRule.waitForIdle()
        assertEquals(ReadingMode.VERTICAL_SCROLL, selected)
        composeRule.onNodeWithText("Vertical Scroll").assertIsDisplayed()

        // Re-open menu -> check moved exclusively to Vertical Scroll
        composeRule.onNodeWithTag("reading_mode_dropdown").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("mode_vertical_scroll_option_check", useUnmergedTree = true).assertExists()
        composeRule.onNodeWithTag("mode_full_page_option_check", useUnmergedTree = true).assertDoesNotExist()
    }

    @Test
    fun readerScreen_removesTopQuickPills_usesDropdownInVolumeOptions_andHandlesVerticalScrollZoomAndVolumeKeys() {
        val pageBmp = testPageBitmap()
        val volumeController = VolumeKeyController()
        var currentMode by mutableStateOf(ReadingMode.FULL_PAGE)
        var currentPage by mutableStateOf(2)
        var pageNextCalls = 0
        var pagePrevCalls = 0
        val zoomMap = mutableStateOf<Map<Int, ZoomState>>(emptyMap())

        composeRule.setContent {
            CompositionLocalProvider(LocalVolumeKeyController provides volumeController) {
                ProvideAppLocale {
                    PanelFlowTheme(dynamicColor = false) {
                        ReaderScreen(
                            state = ReaderUiState(
                                documentUri = "content://test/comic_vertical",
                                title = "pg79999-images-3",
                                readingMode = currentMode,
                                comicType = ComicType.COMIC,
                                pageCount = 6,
                                currentPage = currentPage,
                                bitmap = pageBmp,
                                isLoading = false
                            ),
                            pageZoomStates = zoomMap.value,
                            onPageZoomStateChange = { page, zoom ->
                                zoomMap.value = zoomMap.value + (page to zoom)
                            },
                            onBack = {},
                            onStepNext = { pageNextCalls++ },
                            onStepPrev = { pagePrevCalls++ },
                            onPageNext = { pageNextCalls++ },
                            onPagePrev = { pagePrevCalls++ },
                            onJumpToPage = { currentPage = it },
                            onReadingModeChange = { currentMode = it },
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
                            onGetCachedPageBitmap = { pageBmp },
                            onEnsurePageBitmapReady = { pageBmp },
                            onVerticalVisiblePageChanged = { currentPage = it },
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

        // Top quick-toggle pill row is completely removed
        composeRule.onNodeWithTag("reader_mode_full_button").assertDoesNotExist()
        composeRule.onNodeWithTag("reader_mode_panel_button").assertDoesNotExist()
        composeRule.onNodeWithTag("reader_type_comic_button").assertDoesNotExist()
        composeRule.onNodeWithTag("reader_type_manga_button").assertDoesNotExist()

        // Top bar keeps title + right icons (thumbnails, translate, bubble-zoom guided toggle, settings)
        composeRule.onNodeWithTag("reader_back_button").assertIsDisplayed()
        composeRule.onNodeWithTag("reader_thumbnail_selector_button").assertIsDisplayed()
        composeRule.onNodeWithTag("toggle_guides_button").assertDoesNotExist()
        composeRule.onNodeWithTag("toggle_bubble_zoom_guided_button").assertIsDisplayed()
        composeRule.onNodeWithTag("reader_settings_button").assertIsDisplayed()

        // Open Volume Reading Options -> switch to Vertical Scroll via dropdown
        composeRule.onNodeWithTag("reader_settings_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("reading_mode_dropdown").assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("mode_vertical_scroll_option").performClick()
        composeRule.waitForIdle()

        assertEquals(ReadingMode.VERTICAL_SCROLL, currentMode)
        assertEquals(2, currentPage)
        composeRule.onNodeWithTag("vertical_scroll_page_list").assertIsDisplayed()

        // Hardware Volume Down / Up in Vertical Scroll mode scroll without invoking page-turn callbacks
        val handledDown = volumeController.dispatchNext()
        composeRule.mainClock.advanceTimeBy(400L)
        composeRule.waitForIdle()
        val handledUp = volumeController.dispatchPrev()
        composeRule.mainClock.advanceTimeBy(400L)
        composeRule.waitForIdle()
        assertTrue(handledDown)
        assertTrue(handledUp)
        assertEquals(0, pageNextCalls)
        assertEquals(0, pagePrevCalls)

        // Switching back to Full Page via dropdown preserves current page
        val pageBeforeModeSwitch = currentPage
        composeRule.onNodeWithTag("reading_mode_dropdown").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("mode_full_page_option").performClick()
        composeRule.waitForIdle()
        assertEquals(ReadingMode.FULL_PAGE, currentMode)
        assertEquals(pageBeforeModeSwitch, currentPage)
    }

    @Test
    fun verticalScrollViewport_doubleTapZoomsPerPage_andSecondDoubleTapResets() {
        val pageBmp = testPageBitmap()
        var zoomStates by mutableStateOf<Map<Int, ZoomState>>(emptyMap())

        composeRule.setContent {
            ProvideAppLocale {
                PanelFlowTheme(dynamicColor = false) {
                    com.example.ui.reader.VerticalScrollReaderViewport(
                        comicId = "content://test/comic_vertical_zoom",
                        pageCount = 5,
                        currentPage = 2,
                        doubleTapZoomScale = 2.5f,
                        pageZoomStates = zoomStates,
                        onPageZoomStateChange = { page, zoom ->
                            zoomStates = zoomStates + (page to zoom)
                        },
                        onGetCachedPageBitmap = { pageBmp },
                        onEnsurePageBitmapReady = { pageBmp }
                    )
                }
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("vertical_scroll_page_2").performTouchInput {
            doubleClick(delayMillis = 80L)
        }
        composeRule.mainClock.advanceTimeBy(400L)
        composeRule.waitForIdle()
        assertEquals(2.5f, zoomStates[2]?.scale ?: 0f, 0.01f)

        composeRule.onNodeWithTag("vertical_scroll_page_2").performTouchInput {
            doubleClick(delayMillis = 80L)
        }
        composeRule.mainClock.advanceTimeBy(400L)
        composeRule.waitForIdle()
        assertEquals(1.0f, zoomStates[2]?.scale ?: 0f, 0.01f)
    }

    @Test
    fun autoSyncReadingProgress_marksLinkedAndUnlinkedReadingPastPageZero_withoutOverwritingLeido() = runBlocking {
        val dao = db.collectionDao()

        // 1. Linked comic (guide step + collection comic + comic_link)
        val linkedUri = "content://library/batman_001.cbz"
        val guideId = dao.insertGuide(
            ReadingGuideEntity(
                name = "Batman Rebirth",
                publisher = "DC",
                seriesName = "Batman",
                createdAt = 1L,
                updatedAt = 1L
            )
        )
        val linkedComicId = dao.insertComic(
            CollectionComicEntity(
                title = "Batman #1",
                seriesName = "Batman",
                issueNumber = "1",
                issueSortOrder = 1.0,
                publisher = "DC",
                status = CollectionStatus.LO_QUIERO.name,
                linkedDocumentUri = linkedUri,
                createdAt = 1L,
                updatedAt = 1L
            )
        )
        val stepId = dao.insertStep(
            ReadingGuideStepEntity(
                guideId = guideId,
                sortOrder = 0,
                title = "Batman #1",
                issueNumber = "1",
                linkedComicId = linkedComicId,
                linkedDocumentUri = linkedUri,
                isRead = false,
                isReading = false,
                createdAt = 1L,
                updatedAt = 1L
            )
        )
        dao.insertComicLink(
            ComicLinkEntity(
                documentUri = linkedUri,
                collectionComicId = linkedComicId,
                guideId = guideId,
                guideStepId = stepId,
                createdAt = 1L,
                updatedAt = 1L
            )
        )

        // 2. Unlinked comic (in collection_comics by linkedDocumentUri only, NO guide step, NO comic_link)
        val unlinkedColUri = "content://library/saga_001.cbz"
        val unlinkedColId = dao.insertComic(
            CollectionComicEntity(
                title = "Saga #1",
                seriesName = "Saga",
                issueNumber = "1",
                issueSortOrder = 1.0,
                publisher = "Image",
                status = CollectionStatus.LO_QUIERO.name,
                linkedDocumentUri = unlinkedColUri,
                createdAt = 1L,
                updatedAt = 1L
            )
        )

        // Page 0 -> does NOT mark as Leyendo
        dao.autoSyncLinkedReadingProgress(
            documentUri = linkedUri,
            page = 0,
            pageCount = 20,
            isReadingConfirmed = true,
            reachedLastPage = false,
            nowMs = 100L
        )
        assertFalse(dao.getStepById(stepId)!!.isReading)
        assertEquals(CollectionStatus.LO_QUIERO, dao.getComicById(linkedComicId)!!.statusEnum())

        // Passing to page 1 (safePage > 0) -> marks BOTH guide step (isReading=1, isRead=0) AND collection (LEYENDO)
        dao.autoSyncLinkedReadingProgress(
            documentUri = linkedUri,
            page = 1,
            pageCount = 20,
            isReadingConfirmed = true,
            reachedLastPage = false,
            nowMs = 200L
        )
        val stepAfterPage1 = dao.getStepById(stepId)!!
        assertTrue(stepAfterPage1.isReading)
        assertFalse(stepAfterPage1.isRead)
        assertEquals(CollectionStatus.LEYENDO, dao.getComicById(linkedComicId)!!.statusEnum())

        // Unlinked collection comic passing to page 1 -> ALSO marked LEYENDO in collection
        dao.autoSyncLinkedReadingProgress(
            documentUri = unlinkedColUri,
            page = 1,
            pageCount = 24,
            isReadingConfirmed = true,
            reachedLastPage = false,
            nowMs = 250L
        )
        assertEquals(CollectionStatus.LEYENDO, dao.getComicById(unlinkedColId)!!.statusEnum())

        // Reaching last page -> marks LEIDO (isRead=1, isReading=0) on both linked & unlinked
        dao.autoSyncLinkedReadingProgress(
            documentUri = linkedUri,
            page = 19,
            pageCount = 20,
            isReadingConfirmed = true,
            reachedLastPage = true,
            nowMs = 500L
        )
        dao.autoSyncLinkedReadingProgress(
            documentUri = unlinkedColUri,
            page = 23,
            pageCount = 24,
            isReadingConfirmed = true,
            reachedLastPage = true,
            nowMs = 550L
        )
        val finishedStep = dao.getStepById(stepId)!!
        assertTrue(finishedStep.isRead)
        assertFalse(finishedStep.isReading)
        assertEquals(CollectionStatus.LEIDO, dao.getComicById(linkedComicId)!!.statusEnum())
        assertEquals(CollectionStatus.LEIDO, dao.getComicById(unlinkedColId)!!.statusEnum())

        // Re-reading already LEIDO comics on page 1 -> NEVER overwrites LEIDO / isRead=1
        dao.autoSyncLinkedReadingProgress(
            documentUri = linkedUri,
            page = 1,
            pageCount = 20,
            isReadingConfirmed = true,
            reachedLastPage = false,
            nowMs = 900L
        )
        dao.autoSyncLinkedReadingProgress(
            documentUri = unlinkedColUri,
            page = 1,
            pageCount = 24,
            isReadingConfirmed = true,
            reachedLastPage = false,
            nowMs = 950L
        )
        val rereadStep = dao.getStepById(stepId)!!
        assertTrue(rereadStep.isRead)
        assertFalse(rereadStep.isReading)
        assertEquals(CollectionStatus.LEIDO, dao.getComicById(linkedComicId)!!.statusEnum())
        assertEquals(CollectionStatus.LEIDO, dao.getComicById(unlinkedColId)!!.statusEnum())
    }
}
