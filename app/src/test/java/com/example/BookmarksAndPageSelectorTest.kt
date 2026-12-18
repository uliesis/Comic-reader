package com.example

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.local.ComicBookEntity
import com.example.data.local.PageBookmarkEntity
import com.example.model.ComicType
import com.example.model.PanelSwipeAction
import com.example.model.ReadingMode
import com.example.ui.detail.ComicDetailScreen
import com.example.ui.detail.ComicDetailUiState
import com.example.ui.navigation.Routes
import com.example.ui.reader.FoldCorner
import com.example.ui.reader.ReaderScreen
import com.example.ui.reader.ReaderUiState
import com.example.ui.reader.ReaderViewport
import com.example.ui.reader.hitTestCornerFold
import com.example.ui.reader.mapViewportTapToCanvasSpace
import com.example.ui.theme.PanelFlowTheme
import kotlinx.coroutines.runBlocking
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
class BookmarksAndPageSelectorTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun makePageBitmap(width: Int = 200, height: Int = 300): Bitmap {
        return Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).apply {
            eraseColor(AndroidColor.rgb(245, 240, 230))
        }
    }

    @Test
    fun pageBookmarkDao_storesSortsDeletesAndCleansOnBookRemoval() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val dao = db.libraryDao()
            val docUri = "content://comics/test_book.cbz"
            dao.upsertBook(
                ComicBookEntity(
                    documentUri = docUri,
                    folderUri = "content://comics",
                    title = "Test Book",
                    fileName = "test_book.cbz",
                    format = "CBZ",
                    fileSizeBytes = 1024L,
                    lastModifiedAt = 100L,
                    pageCount = 40,
                    currentPage = 0,
                    readingMode = ReadingMode.FULL_PAGE.name,
                    comicType = ComicType.COMIC.name,
                    lastReadAt = 100L
                )
            )
            dao.upsertBookmark(PageBookmarkEntity(docUri, pageIndex = 14, thumbnailPath = "/tmp/p14.jpg", createdAt = 2L))
            dao.upsertBookmark(PageBookmarkEntity(docUri, pageIndex = 3, thumbnailPath = "/tmp/p3.jpg", createdAt = 1L))

            val stored = dao.getBookmarksForBookOnce(docUri)
            assertEquals(listOf(3, 14), stored.map { it.pageIndex })

            dao.deleteBookmark(docUri, 3)
            assertEquals(listOf(14), dao.getBookmarksForBookOnce(docUri).map { it.pageIndex })
            assertNull(dao.getBookmarkOnce(docUri, 3))

            dao.deleteBooksAndCachesBatch(listOf(docUri))
            assertTrue(dao.getBookmarksForBookOnce(docUri).isEmpty())
        } finally {
            db.close()
        }
    }

    @Test
    fun pageCornerFold_hitTestRespectsPageBoundsAndZoomTransform() {
        // Rendered portrait page centered inside a wider 1000x800 screen: X in [200..800], Y in [0..800]
        val singleRect = Rect(200f, 0f, 800f, 800f)
        val hitSize = 120f

        // Outside rendered page (in right letterbox) MUST NOT trigger bookmark
        assertFalse(hitTestCornerFold(Offset(960f, 20f), singleRect, FoldCorner.TOP_RIGHT, hitSize))
        // Center of page MUST NOT trigger bookmark
        assertFalse(hitTestCornerFold(Offset(500f, 400f), singleRect, FoldCorner.TOP_RIGHT, hitSize))
        // Top-right corner OF THE PAGE triggers bookmark
        assertTrue(hitTestCornerFold(Offset(760f, 40f), singleRect, FoldCorner.TOP_RIGHT, hitSize))
        // Top-left corner on single-page does NOT trigger TOP_RIGHT
        assertFalse(hitTestCornerFold(Offset(230f, 30f), singleRect, FoldCorner.TOP_RIGHT, hitSize))

        // Dual spread: left sheet TOP_LEFT, right sheet TOP_RIGHT
        val leftRect = Rect(100f, 50f, 500f, 650f)
        val rightRect = Rect(500f, 50f, 900f, 650f)
        assertTrue(hitTestCornerFold(Offset(130f, 80f), leftRect, FoldCorner.TOP_LEFT, hitSize))
        assertFalse(hitTestCornerFold(Offset(470f, 80f), leftRect, FoldCorner.TOP_LEFT, hitSize))
        assertTrue(hitTestCornerFold(Offset(870f, 80f), rightRect, FoldCorner.TOP_RIGHT, hitSize))
        assertFalse(hitTestCornerFold(Offset(530f, 80f), rightRect, FoldCorner.TOP_RIGHT, hitSize))

        // Zoom mapping: centered 2x zoom moves canvas point (760, 40) to screen (500 + (760-500)*2, 400 + (40-400)*2)
        val mapped = mapViewportTapToCanvasSpace(
            tapOffset = Offset(500f + (760f - 500f) * 2f, 400f + (40f - 400f) * 2f),
            viewportWidth = 1000f,
            viewportHeight = 800f,
            scale = 2f,
            offset = Offset.Zero
        )
        assertEquals(760f, mapped.x, 0.5f)
        assertEquals(40f, mapped.y, 0.5f)
    }

    @Test
    fun readerScreen_pageSelectorOpensAtCurrentPageAndDisplaysBookmarks() {
        val pageBmp = makePageBitmap()
        val thumbBmp = makePageBitmap(60, 90)
        var jumpedTo: Int? = null

        composeRule.setContent {
            PanelFlowTheme(eInkMode = false) {
                ReaderScreen(
                    state = ReaderUiState(
                        documentUri = "content://comics/long_issue.cbz",
                        title = "Long Issue",
                        bitmap = pageBmp,
                        currentPage = 28,
                        pageCount = 40,
                        isLoading = false,
                        bookmarks = listOf(
                            PageBookmarkEntity("content://comics/long_issue.cbz", pageIndex = 4, thumbnailPath = null, createdAt = 1L),
                            PageBookmarkEntity("content://comics/long_issue.cbz", pageIndex = 28, thumbnailPath = null, createdAt = 2L)
                        ),
                        bookmarkedPages = setOf(4, 28)
                    ),
                    onBack = {},
                    onStepNext = {},
                    onStepPrev = {},
                    onJumpToPage = { jumpedTo = it },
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
                    onGetCachedPageThumbnail = { thumbBmp },
                    onLoadPageThumbnail = { thumbBmp },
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

        composeRule.onNodeWithTag("reader_thumbnail_selector_button").performClick()
        composeRule.waitForIdle()

        // Current page 29 (index 28) MUST be scrolled into foreground immediately
        composeRule.onNodeWithTag("reader_selector_page_28").assertIsDisplayed()
        composeRule.onNodeWithTag("reader_selector_bookmarks_row").assertIsDisplayed()
        composeRule.onNodeWithTag("reader_selector_bookmark_4").assertIsDisplayed().performClick()
        composeRule.waitForIdle()

        assertEquals(4, jumpedTo)
    }

    @Test
    fun comicDetailScreen_hidesBookmarksWhenEmptyAndOpensPageWhenPresent() {
        var openedPage: Pair<String, Int>? = null
        val docUri = "content://comics/hero_1.cbz"

        composeRule.setContent {
            PanelFlowTheme(eInkMode = false) {
                ComicDetailScreen(
                    state = ComicDetailUiState(
                        isLoading = false,
                        documentUri = docUri,
                        fileName = "hero_1.cbz",
                        canRead = true,
                        bookmarks = emptyList()
                    ),
                    onBack = {},
                    onRead = {},
                    onOpenLinkDialog = {},
                    onCloseLinkDialog = {},
                    onSelectGuideForLink = {},
                    onConfirmSingleLink = { _, _ -> },
                    onUnlinkComic = {},
                    onOpenRelinkDialog = {},
                    onCloseRelinkDialog = {},
                    onConfirmRelink = {},
                    onClearStatus = {},
                    onOpenBookmark = { u, p -> openedPage = u to p }
                )
            }
        }

        assertTrue(
            composeRule.onAllNodesWithTag("comic_detail_bookmarks_section")
                .fetchSemanticsNodes()
                .isEmpty()
        )
        assertNull(openedPage)
    }

    @Test
    fun comicDetailScreen_showsBookmarkThumbnailsWithCenteredPageNumbersAndNavigates() {
        var openedPage: Pair<String, Int>? = null
        val docUri = "content://comics/hero_2.cbz"

        composeRule.setContent {
            PanelFlowTheme(eInkMode = false) {
                ComicDetailScreen(
                    state = ComicDetailUiState(
                        isLoading = false,
                        documentUri = docUri,
                        fileName = "hero_2.cbz",
                        canRead = true,
                        bookmarks = listOf(
                            PageBookmarkEntity(docUri, pageIndex = 2, thumbnailPath = null, createdAt = 1L),
                            PageBookmarkEntity(docUri, pageIndex = 14, thumbnailPath = null, createdAt = 2L)
                        )
                    ),
                    onBack = {},
                    onRead = {},
                    onOpenLinkDialog = {},
                    onCloseLinkDialog = {},
                    onSelectGuideForLink = {},
                    onConfirmSingleLink = { _, _ -> },
                    onUnlinkComic = {},
                    onOpenRelinkDialog = {},
                    onCloseRelinkDialog = {},
                    onConfirmRelink = {},
                    onClearStatus = {},
                    onOpenBookmark = { u, p -> openedPage = u to p }
                )
            }
        }

        composeRule.onNodeWithTag("comic_detail_bookmarks_section").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("comic_detail_bookmark_page_2", useUnmergedTree = true).assertTextEquals("3")
        composeRule.onNodeWithTag("comic_detail_bookmark_page_14", useUnmergedTree = true).assertTextEquals("15")
        composeRule.onNodeWithTag("comic_detail_bookmark_item_14").performClick()

        assertEquals(docUri to 14, openedPage)
    }

    @Test
    fun readerViewport_togglesBookmarkOnlyInFullPageModeAndBlocksInPanelAndBubbleZoom() {
        val pageBmp = makePageBitmap(300, 300)
        val toggledPages = mutableListOf<Int>()
        val modeState = androidx.compose.runtime.mutableStateOf(ReadingMode.FULL_PAGE)

        composeRule.setContent {
            PanelFlowTheme(eInkMode = false) {
                ReaderViewport(
                    bitmap = pageBmp,
                    comicId = "c1",
                    currentPage = 5,
                    pageCount = 10,
                    analysis = null,
                    readingMode = modeState.value,
                    comicType = ComicType.COMIC,
                    currentStepIndex = 0,
                    showPanelGuides = false,
                    dimOutsidePanel = false,
                    autoRotateWidePanels = false,
                    panelSwipeAction = PanelSwipeAction.CHANGE_PANEL,
                    isFullPagePeek = false,
                    accentColor = Color.Blue,
                    onAccentColor = Color.White,
                    secondaryAccentColor = Color.Cyan,
                    onStepNext = {},
                    onStepPrev = {},
                    onToggleGuidedMode = {},
                    onToggleHud = {},
                    onToggleBookmark = { toggledPages.add(it) },
                    modifier = Modifier.size(300.dp)
                )
            }
        }

        // 1) Full Page mode allows tapping the page's top-right corner
        composeRule.onNodeWithTag("reader_page_canvas").performTouchInput {
            click(Offset(width * 0.94f, height * 0.06f))
        }
        composeRule.mainClock.advanceTimeBy(500L)
        composeRule.waitForIdle()
        assertEquals(listOf(5), toggledPages)

        // 2) Bubble Zoom mode must block corner bookmarking even on top-right tap
        modeState.value = ReadingMode.BUBBLE_ZOOM
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("reader_page_canvas").performTouchInput {
            click(Offset(width * 0.94f, height * 0.06f))
        }
        composeRule.mainClock.advanceTimeBy(500L)
        composeRule.waitForIdle()
        assertEquals(listOf(5), toggledPages)

        // 3) Panel-by-Panel mode must also block corner bookmarking
        modeState.value = ReadingMode.PANEL_BY_PANEL
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("reader_page_canvas").performTouchInput {
            click(Offset(width * 0.94f, height * 0.06f))
        }
        composeRule.mainClock.advanceTimeBy(500L)
        composeRule.waitForIdle()
        assertEquals(listOf(5), toggledPages)
    }

    @Test
    fun routes_readerPreservesTokenWithoutPageAndAppendsOptionalPage() {
        val uri = "content://comics/book_01.cbz"
        val defaultRoute = Routes.reader(uri)
        assertFalse(defaultRoute.contains("?page="))
        assertEquals(uri, Routes.decodeBookUri(defaultRoute.removePrefix("reader/")))

        val pageRoute = Routes.reader(uri, 28)
        assertTrue(pageRoute.endsWith("?page=28"))
    }
}
