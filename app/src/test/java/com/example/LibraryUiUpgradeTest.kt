package com.example

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performTouchInput
import com.example.data.local.ComicBookEntity
import com.example.data.local.ReaderPreferences
import com.example.model.AppLanguage
import com.example.model.LibraryDisplayLayout
import com.example.model.LibraryViewMode
import com.example.ui.i18n.ProvideAppLocale
import com.example.ui.library.LibraryScreen
import com.example.ui.library.LibraryTab
import com.example.ui.library.LibraryUiState
import com.example.ui.library.ReadingSelectionActionTopBar
import com.example.ui.library.SelectionActionTopBar
import com.example.ui.library.LibraryExpandAndLayoutControls
import com.example.ui.library.groupLibraryItemsByPublisherAndGuide
import com.example.ui.theme.PanelFlowTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp")
class LibraryUiUpgradeTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun sampleBook(
        uri: String,
        title: String,
        currentPage: Int = 0,
        pageCount: Int = 24,
        lastReadAt: Long = 0L
    ): ComicBookEntity = ComicBookEntity(
        documentUri = uri,
        folderUri = "content://folder/comics",
        fileName = "$title.cbz",
        title = title,
        format = "CBZ",
        fileSizeBytes = 2048L,
        pageCount = pageCount,
        currentPage = currentPage,
        lastReadAt = lastReadAt
    )

    @Test
    fun libraryExpandCollapse_singleStatefulToggleSwitchesActionAndRespectsEnabledState() {
        var expandedCalls = 0
        var collapsedCalls = 0
        var allExpanded by mutableStateOf(false)
        var language by mutableStateOf(AppLanguage.ENGLISH)
        var controlsEnabled by mutableStateOf(true)

        composeRule.setContent {
            PanelFlowTheme {
                ProvideAppLocale(language = language) {
                    LibraryExpandAndLayoutControls(
                        displayLayout = LibraryDisplayLayout.GRID,
                        eInkMode = false,
                        allExpanded = allExpanded,
                        onExpandAll = {
                            expandedCalls++
                            allExpanded = true
                        },
                        onCollapseAll = {
                            collapsedCalls++
                            allExpanded = false
                        },
                        onDisplayLayoutChange = {},
                        enabled = controlsEnabled
                    )
                }
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithContentDescription("Expand all").assertIsDisplayed()
        composeRule.onNodeWithTag("library_expand_collapse_toggle").assertIsEnabled().performClick()
        composeRule.waitForIdle()
        assertEquals(1, expandedCalls)
        assertEquals(0, collapsedCalls)

        composeRule.onNodeWithContentDescription("Collapse all").assertIsDisplayed()
        composeRule.onNodeWithTag("library_expand_collapse_toggle").assertIsEnabled().performClick()
        composeRule.waitForIdle()
        assertEquals(1, expandedCalls)
        assertEquals(1, collapsedCalls)

        language = AppLanguage.SPANISH
        composeRule.waitForIdle()
        composeRule.onNodeWithContentDescription("Expandir todo").assertIsDisplayed()

        controlsEnabled = false
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("library_expand_collapse_toggle").assertIsNotEnabled()
        composeRule.onNodeWithTag("library_view_grid_button").assertIsNotEnabled()
        composeRule.onNodeWithTag("library_view_list_button").assertIsNotEnabled()
    }

    @Test
    fun libraryFloatingMultiSelectCard_formatsCountShowsAllActionsAndEnablesCatalogIdentifyForMultiSelection() {
        var selectedCount by mutableStateOf(1)
        var selectAllClicked = false
        var assignClicked = false
        var linkGuideClicked = false
        var searchVineClicked = false
        var removeSeriesClicked = false
        var deleteClicked = false
        var cancelClicked = false

        composeRule.setContent {
            PanelFlowTheme {
                ProvideAppLocale(language = AppLanguage.ENGLISH) {
                    SelectionActionTopBar(
                        selectedCount = selectedCount,
                        allVisibleSelected = selectedCount >= 2,
                        eInkMode = false,
                        onSelectAllVisible = { selectAllClicked = true },
                        onAssignToSeries = { assignClicked = true },
                        onLinkToGuide = { linkGuideClicked = true },
                        onSearchOnComicVine = { searchVineClicked = true },
                        onRemoveFromSeries = { removeSeriesClicked = true },
                        onDeleteSelected = { deleteClicked = true },
                        onCancel = { cancelClicked = true }
                    )
                }
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("selection_action_bar").assertIsDisplayed()
        composeRule.onNodeWithText("1 comic selected").assertIsDisplayed()
        composeRule.onNodeWithTag("selection_select_all_button").assertIsEnabled().performClick()
        composeRule.onNodeWithTag("selection_assign_series_button").assertIsEnabled().performClick()
        composeRule.onNodeWithTag("selection_link_guide_button").assertIsEnabled().performClick()
        composeRule.onNodeWithTag("selection_search_comic_vine_button").assertIsEnabled().performClick()
        composeRule.onNodeWithTag("selection_remove_series_button").assertIsEnabled().performClick()
        composeRule.onNodeWithTag("selection_delete_button").assertIsEnabled().performClick()
        composeRule.waitForIdle()

        assertTrue(selectAllClicked)
        assertTrue(assignClicked)
        assertTrue(linkGuideClicked)
        assertTrue(searchVineClicked)
        assertTrue(removeSeriesClicked)
        assertTrue(deleteClicked)

        selectedCount = 2
        composeRule.waitForIdle()
        composeRule.onNodeWithText("2 selected").assertIsDisplayed()
        composeRule.onNodeWithTag("selection_select_all_button").assertIsNotEnabled()
        composeRule.onNodeWithTag("selection_search_comic_vine_button").assertIsEnabled()
        composeRule.onNodeWithTag("selection_cancel_text_button").assertIsEnabled().performClick()
        composeRule.waitForIdle()
        assertTrue(cancelClicked)
    }

    @Test
    fun readingFloatingMultiSelectCard_displaysResetAndMarkReadActionsAndSelectAllCancel() {
        var selectedCount by mutableStateOf(1)
        var selectAllClicked = false
        var resetClicked = false
        var markReadClicked = false
        var cancelClicked = false

        composeRule.setContent {
            PanelFlowTheme {
                ProvideAppLocale(language = AppLanguage.ENGLISH) {
                    ReadingSelectionActionTopBar(
                        selectedCount = selectedCount,
                        allSelected = selectedCount >= 3,
                        eInkMode = false,
                        onSelectAll = { selectAllClicked = true },
                        onResetSelected = { resetClicked = true },
                        onMarkAsRead = { markReadClicked = true },
                        onCancel = { cancelClicked = true }
                    )
                }
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("reading_selection_action_bar").assertIsDisplayed()
        composeRule.onNodeWithText("1 comic selected").assertIsDisplayed()
        composeRule.onNodeWithTag("reading_selection_select_all_button").assertIsEnabled().performClick()
        composeRule.onNodeWithTag("reading_selection_reset_button").assertIsEnabled().performClick()
        composeRule.onNodeWithTag("reading_selection_mark_read_button").assertIsEnabled().performClick()
        composeRule.waitForIdle()
        assertTrue(selectAllClicked)
        assertTrue(resetClicked)
        assertTrue(markReadClicked)

        selectedCount = 3
        composeRule.waitForIdle()
        composeRule.onNodeWithText("3 comics selected").assertIsDisplayed()
        composeRule.onNodeWithTag("reading_selection_select_all_button").assertIsNotEnabled()
        composeRule.onNodeWithTag("reading_selection_cancel_button").performClick()
        composeRule.waitForIdle()
        assertTrue(cancelClicked)
    }

    @Test
    fun libraryScreen_selectionModeDisablesNonSelectionControlsAndAllowsTogglingBooksWithoutOpening() {
        val b1 = sampleBook("content://lib/1", "Batman #1")
        val b2 = sampleBook("content://lib/2", "Batman #2")
        var openedBookUri: String? = null

        val hierarchy = groupLibraryItemsByPublisherAndGuide(
            filteredBooks = listOf(b1, b2),
            guides = emptyList(),
            steps = emptyList(),
            links = emptyList(),
            libraryViewMode = LibraryViewMode.ALL,
            defaultExpanded = true,
            toggledSectionKeys = emptySet()
        )

        composeRule.setContent {
            PanelFlowTheme {
                ProvideAppLocale(language = AppLanguage.ENGLISH) {
                    var selectedUris by remember { mutableStateOf(emptySet<String>()) }
                    val uiState = remember(selectedUris) {
                        LibraryUiState(
                            books = listOf(b1, b2),
                            filteredBooks = listOf(b1, b2),
                            libraryHierarchy = hierarchy,
                            selectedBookUris = selectedUris,
                            preferences = ReaderPreferences(
                                appLanguage = AppLanguage.ENGLISH,
                                libraryDefaultExpanded = true,
                                libraryViewMode = LibraryViewMode.ALL
                            )
                        )
                    }
                    LibraryScreen(
                        state = uiState,
                        pendingTabSelection = LibraryTab.LIBRARY,
                        onLinkFolder = {},
                        onRescanFolders = {},
                        onUnlinkFolder = {},
                        onDeleteBook = { _, _ -> },
                        onImportSingleFile = { _, _ -> },
                        onOpenBook = { openedBookUri = it.documentUri },
                        onOpenBookSetup = {},
                        onCloseBookSetup = {},
                        onUpdateBookSettings = { _, _, _, _, _ -> },
                        onSearchQueryChange = {},
                        onFilterChange = {},
                        onStatusFilterChange = {},
                        onSortOrderChange = {},
                        onStartSelection = { book -> selectedUris = setOf(book.documentUri) },
                        onToggleBookSelection = { book ->
                            selectedUris = if (book.documentUri in selectedUris) {
                                selectedUris - book.documentUri
                            } else {
                                selectedUris + book.documentUri
                            }
                        },
                        onSelectAllVisible = { visible ->
                            selectedUris = visible.map { it.documentUri }.toSet()
                        },
                        onClearSelection = { selectedUris = emptySet() },
                        onDefaultModeChange = {},
                        onDefaultTypeChange = {},
                        onShowGuidesChange = {},
                        onDimOutsideChange = {},
                        onAutoRotateWidePanelsChange = {},
                        onPanelSwipeActionChange = {},
                        onThemeModeChange = {},
                        onDoubleTapZoomChange = {},
                        onPageTurnAnimationChange = {},
                        onPanelTransitionAnimatedChange = {},
                        onClearStatus = {}
                    )
                }
            }
        }

        composeRule.waitForIdle()
        // Single stateful expand/collapse toggle right inside the Library filter row
        composeRule.onNodeWithTag("library_expand_collapse_toggle").assertIsDisplayed().assertIsEnabled()

        // Long-press first comic card to activate floating multi-select window
        val bookCards = composeRule.onAllNodesWithTag("comic_book_card")
        bookCards[0].performTouchInput { longClick() }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("selection_action_bar").assertIsDisplayed()
        composeRule.onNodeWithText("1 comic selected").assertIsDisplayed()

        // Underlying controls must be disabled while selection is active
        composeRule.onNodeWithTag("preferences_button").assertIsNotEnabled()
        composeRule.onNodeWithTag("manage_folders_button").assertIsNotEnabled()
        composeRule.onNodeWithTag("library_search_input").assertIsNotEnabled()
        composeRule.onNodeWithTag("library_expand_collapse_toggle").assertIsNotEnabled()
        composeRule.onNodeWithTag("nav_tab_reading").assertIsNotEnabled()

        // Tapping second comic card toggles selection without opening it
        bookCards[1].performClick()
        composeRule.waitForIdle()
        assertEquals(null, openedBookUri)
        composeRule.onNodeWithTag("selection_count_text").assertIsDisplayed()
        composeRule.onNodeWithText("2 selected").assertIsDisplayed()
        composeRule.onNodeWithTag("selection_search_comic_vine_button").assertIsEnabled()

        // Cancel returns to normal interactive state
        composeRule.onNodeWithTag("selection_cancel_text_button").performClick()
        composeRule.waitForIdle()
        assertTrue(composeRule.onAllNodesWithTag("selection_action_bar").fetchSemanticsNodes().isEmpty())
        composeRule.onNodeWithTag("preferences_button").assertIsEnabled()
        composeRule.onNodeWithTag("library_expand_collapse_toggle").assertIsEnabled()
        composeRule.onNodeWithTag("nav_tab_reading").assertIsEnabled()
    }

    @Test
    fun readingTab_floatingSelectionModeDisablesOtherControlsAndSupportsSelectAllAndCancel() {
        val r1 = sampleBook("content://read/1", "Saga #1", currentPage = 4, lastReadAt = 2000L)
        val r2 = sampleBook("content://read/2", "Saga #2", currentPage = 2, lastReadAt = 1000L)
        var openedBookUri: String? = null

        composeRule.setContent {
            PanelFlowTheme {
                ProvideAppLocale(language = AppLanguage.ENGLISH) {
                    var selectedReadingUris by remember { mutableStateOf(emptySet<String>()) }
                    val uiState = remember(selectedReadingUris) {
                        LibraryUiState(
                            books = listOf(r1, r2),
                            readingBooks = listOf(r1, r2),
                            continueReadingBook = r1,
                            selectedReadingBookUris = selectedReadingUris,
                            preferences = ReaderPreferences(appLanguage = AppLanguage.ENGLISH)
                        )
                    }
                    LibraryScreen(
                        state = uiState,
                        pendingTabSelection = LibraryTab.READING,
                        onLinkFolder = {},
                        onRescanFolders = {},
                        onUnlinkFolder = {},
                        onDeleteBook = { _, _ -> },
                        onImportSingleFile = { _, _ -> },
                        onOpenBook = { openedBookUri = it.documentUri },
                        onOpenBookSetup = {},
                        onCloseBookSetup = {},
                        onUpdateBookSettings = { _, _, _, _, _ -> },
                        onSearchQueryChange = {},
                        onFilterChange = {},
                        onStatusFilterChange = {},
                        onSortOrderChange = {},
                        onStartReadingSelection = { book -> selectedReadingUris = setOf(book.documentUri) },
                        onToggleReadingSelection = { book ->
                            selectedReadingUris = if (book.documentUri in selectedReadingUris) {
                                selectedReadingUris - book.documentUri
                            } else {
                                selectedReadingUris + book.documentUri
                            }
                        },
                        onSelectAllReadingBooks = { books ->
                            selectedReadingUris = books.map { it.documentUri }.toSet()
                        },
                        onClearReadingSelection = { selectedReadingUris = emptySet() },
                        onDefaultModeChange = {},
                        onDefaultTypeChange = {},
                        onShowGuidesChange = {},
                        onDimOutsideChange = {},
                        onAutoRotateWidePanelsChange = {},
                        onPanelSwipeActionChange = {},
                        onThemeModeChange = {},
                        onDoubleTapZoomChange = {},
                        onPageTurnAnimationChange = {},
                        onPanelTransitionAnimatedChange = {},
                        onClearStatus = {}
                    )
                }
            }
        }

        composeRule.waitForIdle()
        // Long-press continue reading card to enter Reading multi-selection mode
        composeRule.onNodeWithTag("continue_reading_card").performTouchInput { longClick() }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("reading_selection_action_bar").assertIsDisplayed()
        composeRule.onNodeWithText("1 comic selected").assertIsDisplayed()
        composeRule.onNodeWithTag("preferences_button").assertIsNotEnabled()
        composeRule.onNodeWithTag("nav_tab_library").assertIsNotEnabled()

        // Tap Select all -> updates count to 2 comics selected and does not open any book
        composeRule.onNodeWithTag("reading_selection_select_all_button").performClick()
        composeRule.waitForIdle()
        assertEquals(null, openedBookUri)
        composeRule.onNodeWithText("2 comics selected").assertIsDisplayed()
        composeRule.onNodeWithTag("reading_selection_reset_button").assertIsEnabled()
        composeRule.onNodeWithTag("reading_selection_mark_read_button").assertIsEnabled()

        // Cancel exits selection mode cleanly
        composeRule.onNodeWithTag("reading_selection_cancel_button").performClick()
        composeRule.waitForIdle()
        assertFalse(composeRule.onAllNodesWithTag("reading_selection_action_bar").fetchSemanticsNodes().any())
        composeRule.onNodeWithTag("preferences_button").assertIsEnabled()
        composeRule.onNodeWithTag("nav_tab_library").assertIsEnabled()
    }

    @Test
    fun libraryControls_remainAlwaysVisibleWhenScrollingUpAndDown() {
        val books = (1..24).map { idx ->
            sampleBook("content://scroll/$idx", "Comic Issue #$idx")
        }
        val hierarchy = groupLibraryItemsByPublisherAndGuide(
            filteredBooks = books,
            guides = emptyList(),
            steps = emptyList(),
            links = emptyList(),
            libraryViewMode = LibraryViewMode.ALL,
            defaultExpanded = true,
            toggledSectionKeys = emptySet()
        )

        composeRule.setContent {
            PanelFlowTheme {
                ProvideAppLocale(language = AppLanguage.ENGLISH) {
                    val uiState = LibraryUiState(
                        books = books,
                        filteredBooks = books,
                        libraryHierarchy = hierarchy,
                        preferences = ReaderPreferences(
                            appLanguage = AppLanguage.ENGLISH,
                            libraryDefaultExpanded = true,
                            libraryViewMode = LibraryViewMode.ALL
                        )
                    )
                    LibraryScreen(
                        state = uiState,
                        pendingTabSelection = LibraryTab.LIBRARY,
                        onLinkFolder = {},
                        onRescanFolders = {},
                        onUnlinkFolder = {},
                        onDeleteBook = { _, _ -> },
                        onImportSingleFile = { _, _ -> },
                        onOpenBook = {},
                        onOpenBookSetup = {},
                        onCloseBookSetup = {},
                        onUpdateBookSettings = { _, _, _, _, _ -> },
                        onSearchQueryChange = {},
                        onFilterChange = {},
                        onStatusFilterChange = {},
                        onSortOrderChange = {},
                        onDefaultModeChange = {},
                        onDefaultTypeChange = {},
                        onShowGuidesChange = {},
                        onDimOutsideChange = {},
                        onAutoRotateWidePanelsChange = {},
                        onPanelSwipeActionChange = {},
                        onThemeModeChange = {},
                        onDoubleTapZoomChange = {},
                        onPageTurnAnimationChange = {},
                        onPanelTransitionAnimatedChange = {},
                        onClearStatus = {}
                    )
                }
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("library_search_input").assertIsDisplayed()
        composeRule.onNodeWithTag("library_type_filter_dropdown").assertIsDisplayed()
        composeRule.onNodeWithTag("library_sort_button").assertIsDisplayed()
        composeRule.onNodeWithTag("library_view_grid_button").assertIsDisplayed()
        composeRule.onNodeWithTag("library_view_list_button").assertIsDisplayed()
        composeRule.onNodeWithTag("library_expand_collapse_toggle").assertIsDisplayed()

        // Scroll down deeply in the grid -> all controls remain displayed
        composeRule.onNodeWithTag("library_grid_container").performScrollToIndex(20)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("library_search_input").assertIsDisplayed()
        composeRule.onNodeWithTag("library_type_filter_dropdown").assertIsDisplayed()
        composeRule.onNodeWithTag("library_sort_button").assertIsDisplayed()
        composeRule.onNodeWithTag("library_expand_collapse_toggle").assertIsDisplayed()

        // Scroll back up -> all controls remain displayed
        composeRule.onNodeWithTag("library_grid_container").performScrollToIndex(0)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("library_search_input").assertIsDisplayed()
        composeRule.onNodeWithTag("library_type_filter_dropdown").assertIsDisplayed()
        composeRule.onNodeWithTag("library_sort_button").assertIsDisplayed()
        composeRule.onNodeWithTag("library_expand_collapse_toggle").assertIsDisplayed()
    }
}
