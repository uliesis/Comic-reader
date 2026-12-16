package com.example

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.example.data.local.CollectionComicEntity
import com.example.data.local.ComicBookEntity
import com.example.data.local.ReaderPreferences
import com.example.data.local.ReadingGuideEntity
import com.example.data.local.ReadingGuideStepEntity
import com.example.model.AppLanguage
import com.example.model.CollectionReadFilter
import com.example.model.GuideStepsFilter
import com.example.model.LibraryDisplayLayout
import com.example.model.LibraryViewMode
import com.example.ui.collection.CollectionGuideNode
import com.example.ui.collection.CollectionPublisherNode
import com.example.ui.collection.CollectionScreen
import com.example.ui.collection.CollectionUiState
import com.example.ui.guides.ReadingGuideNode
import com.example.ui.guides.ReadingGuidePublisherNode
import com.example.ui.guides.ReadingGuidesScreen
import com.example.ui.guides.ReadingGuidesUiState
import com.example.ui.i18n.ProvideAppLocale
import com.example.ui.library.LibraryFilter
import com.example.ui.library.LibraryScreen
import com.example.ui.library.LibrarySortOrder
import com.example.ui.library.LibraryTab
import com.example.ui.library.LibraryUiState
import com.example.ui.library.groupLibraryItemsByPublisherAndGuide
import com.example.ui.theme.PanelFlowTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp")
class ThreeScreensUiRefreshTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun libraryScreen_pillChipsDropdownsToggleAndUntouchedBottomNav() {
        val books = listOf(
            ComicBookEntity(
                documentUri = "content://lib/1",
                folderUri = "content://folder/1",
                fileName = "Batman 1.cbz",
                title = "Batman #1",
                format = "CBZ",
                fileSizeBytes = 1024L,
                pageCount = 24
            )
        )

        composeRule.setContent {
            PanelFlowTheme {
                ProvideAppLocale(language = AppLanguage.SPANISH) {
                    var activeFilter by remember { mutableStateOf(LibraryFilter.ALL) }
                    var sortOrder by remember { mutableStateOf(LibrarySortOrder.TITLE) }
                    var defaultExpanded by remember { mutableStateOf(false) }
                    val hierarchy = remember(defaultExpanded) {
                        groupLibraryItemsByPublisherAndGuide(
                            filteredBooks = books,
                            guides = emptyList(),
                            steps = emptyList(),
                            links = emptyList(),
                            libraryViewMode = LibraryViewMode.ALL,
                            defaultExpanded = defaultExpanded,
                            toggledSectionKeys = emptySet()
                        )
                    }
                    LibraryScreen(
                        state = LibraryUiState(
                            books = books,
                            filteredBooks = books,
                            activeFilter = activeFilter,
                            sortOrder = sortOrder,
                            libraryHierarchy = hierarchy,
                            preferences = ReaderPreferences(
                                appLanguage = AppLanguage.SPANISH,
                                libraryDefaultExpanded = defaultExpanded,
                                libraryDisplayLayout = LibraryDisplayLayout.GRID
                            )
                        ),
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
                        onFilterChange = { activeFilter = it },
                        onStatusFilterChange = {},
                        onSortOrderChange = { sortOrder = it },
                        onExpandAllLibraryGroups = { defaultExpanded = true },
                        onCollapseAllLibraryGroups = { defaultExpanded = false },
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
        // Bottom nav bar untouched with all 4 tabs
        composeRule.onNodeWithTag("nav_tab_reading").assertIsDisplayed()
        composeRule.onNodeWithTag("nav_tab_library").assertIsDisplayed()
        composeRule.onNodeWithTag("nav_tab_collection").assertIsDisplayed()
        composeRule.onNodeWithTag("nav_tab_stats").assertIsDisplayed()

        // Filter chip opens dropdown with Todos, Manga, Cómics and updates text
        composeRule.onNodeWithTag("library_type_filter_dropdown").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("filter_all").assertIsDisplayed()
        composeRule.onNodeWithTag("filter_manga").assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Manga").assertIsDisplayed()

        // Sort chip opens dropdown with Título, Recientes
        composeRule.onNodeWithTag("library_sort_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Recientes").assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Recientes").assertIsDisplayed()

        // Single stateful expand/collapse toggle flips icon and state
        composeRule.onNodeWithContentDescription("Expandir todo").assertIsDisplayed()
        composeRule.onNodeWithTag("library_expand_collapse_toggle").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithContentDescription("Contraer todo").assertIsDisplayed()
        composeRule.onNodeWithTag("library_expand_collapse_toggle").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithContentDescription("Expandir todo").assertIsDisplayed()
    }

    @Test
    fun collectionScreen_showsOverallProgressCardEyeFilterAndSingleToggle() {
        val sampleComic = CollectionComicEntity(
            id = 1L,
            title = "Batman #1",
            issueNumber = "1",
            publisher = "DC Comics",
            seriesName = "Batman"
        )
        var readCount by mutableStateOf(142)
        var totalCount by mutableStateOf(208)

        composeRule.setContent {
            PanelFlowTheme {
                ProvideAppLocale(language = AppLanguage.SPANISH) {
                    var activeFilter by remember { mutableStateOf(CollectionReadFilter.HIDE_READ) }
                    var expanded by remember { mutableStateOf(false) }
                    val publisherTree = remember(expanded) {
                        listOf(
                            CollectionPublisherNode(
                                publisherKey = "dc comics",
                                publisherName = "DC Comics",
                                guideNodes = listOf(
                                    CollectionGuideNode(
                                        groupKey = "guide:1|dc comics",
                                        guideId = 1L,
                                        groupName = "Batman Rebirth",
                                        publisher = "DC Comics",
                                        isReadingGuide = true,
                                        comics = listOf(sampleComic),
                                        totalCount = 32,
                                        readCount = 10,
                                        isExpanded = expanded
                                    )
                                ),
                                totalComicsCount = 32,
                                isExpanded = expanded
                            )
                        )
                    }
                    CollectionScreen(
                        state = CollectionUiState(
                            publisherTree = publisherTree,
                            readFilter = activeFilter,
                            totalComicsCount = totalCount,
                            readComicsCount = readCount
                        ),
                        onOpenGuides = {},
                        onSearchQueryChange = {},
                        onReadFilterChange = { activeFilter = it },
                        onReadingFilterChange = {},
                        onTogglePublisherExpanded = { expanded = !expanded },
                        onToggleGroupExpanded = { expanded = !expanded },
                        onExpandAll = { expanded = true },
                        onCollapseAll = { expanded = false },
                        onOpenComicEditor = {},
                        onCloseComicEditor = {},
                        onOpenAddDialog = {},
                        onCloseAddDialog = {},
                        onAddManualComic = { _, _, _, _, _, _, _ -> },
                        onUpdateComic = { _, _, _, _, _, _, _, _ -> },
                        onDeleteComic = {},
                        onClearStatus = {}
                    )
                }
            }
        }

        composeRule.waitForIdle()
        // Overall progress card displays calculated real progress
        composeRule.onNodeWithTag("collection_overall_progress_card").assertIsDisplayed()
        composeRule.onNodeWithText("Progreso general").assertIsDisplayed()
        composeRule.onNodeWithText("68% leído").assertIsDisplayed()
        composeRule.onNodeWithText("142 de 208 capítulos").assertIsDisplayed()
        composeRule.onNodeWithText("68%").assertIsDisplayed()
        composeRule.onNodeWithText("completado").assertIsDisplayed()

        // Compact publisher row subtitle
        composeRule.onNodeWithText("DC Comics").assertIsDisplayed()
        composeRule.onNodeWithText("1 guía, 32 números").assertIsDisplayed()

        // Filter dropdown shows all 4 options
        composeRule.onNodeWithTag("collection_filter_dropdown").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("collection_filter_hide_read").assertIsDisplayed()
        composeRule.onNodeWithTag("collection_filter_only_read").assertIsDisplayed()
        composeRule.onNodeWithTag("collection_filter_all").assertIsDisplayed()
        composeRule.onNodeWithTag("collection_filter_only_reading").assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Solo leyendo").assertIsDisplayed()

        // Single expand/collapse toggle expands and collapses all
        composeRule.onNodeWithContentDescription("Expandir todo").assertIsDisplayed()
        composeRule.onNodeWithTag("collection_expand_collapse_toggle").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithContentDescription("Contraer todo").assertIsDisplayed()
        composeRule.onNodeWithText("Batman Rebirth").assertIsDisplayed()

        // Empty state shows 0%
        readCount = 0
        totalCount = 0
        composeRule.waitForIdle()
        composeRule.onNodeWithText("0% leído").assertIsDisplayed()
        composeRule.onNodeWithText("0 de 0 capítulos").assertIsDisplayed()
    }

    @Test
    fun readingGuidesScreen_startsCollapsedShowsStepsProgressBarEyeDropdownAndSingleToggle() {
        val guide = ReadingGuideEntity(id = 1L, name = "Invincible Reading Order", publisher = "Image Comics")
        val step1 = ReadingGuideStepEntity(id = 10L, guideId = 1L, title = "Invincible #1", sortOrder = 0, isRead = true)
        val step2 = ReadingGuideStepEntity(id = 11L, guideId = 1L, title = "Invincible #2", sortOrder = 1, isRead = false)
        var completedSteps by mutableStateOf(2)
        var totalSteps by mutableStateOf(12)

        composeRule.setContent {
            PanelFlowTheme {
                ProvideAppLocale(language = AppLanguage.SPANISH) {
                    var stepsFilter by remember { mutableStateOf(GuideStepsFilter.UNREAD) }
                    var expanded by remember { mutableStateOf(false) }
                    val tree = remember(expanded) {
                        listOf(
                            ReadingGuidePublisherNode(
                                publisherKey = "image comics",
                                publisherName = "Image Comics",
                                guides = listOf(
                                    ReadingGuideNode(
                                        guide = guide,
                                        allSteps = listOf(step1, step2),
                                        visibleSteps = listOf(step2),
                                        totalSteps = 2,
                                        readStepsCount = 1,
                                        isCompleted = false,
                                        isExpanded = expanded,
                                        showingReadStepsForGuide = false
                                    )
                                ),
                                isExpanded = expanded
                            )
                        )
                    }
                    ReadingGuidesScreen(
                        state = ReadingGuidesUiState(
                            publisherTree = tree,
                            stepsFilter = stepsFilter,
                            totalGuidesCount = 1,
                            completedGuidesCount = 0,
                            totalStepsCount = totalSteps,
                            completedStepsCount = completedSteps
                        ),
                        onBack = {},
                        onOpenCollection = {},
                        onStepsFilterChange = { stepsFilter = it },
                        onTogglePublisherExpanded = { expanded = !expanded },
                        onToggleGuideExpanded = { expanded = !expanded },
                        onExpandAll = { expanded = true },
                        onCollapseAll = { expanded = false },
                        onToggleShowReadStepsForGuide = {},
                        onToggleStepRead = {},
                        onToggleStepReading = {},
                        onMoveStepUp = { _, _ -> },
                        onMoveStepDown = { _, _ -> },
                        onOpenStepEditor = {},
                        onCloseComicEditor = {},
                        onSaveEditedComic = { _, _, _, _, _, _, _, _ -> },
                        onDeleteEditedComic = {},
                        onOpenCreateGuideDialog = {},
                        onCloseCreateGuideDialog = {},
                        onCreateManualGuide = { _, _, _ -> },
                        onOpenAddStepDialog = {},
                        onCloseAddStepDialog = {},
                        onAddStepToGuide = { _, _, _, _ -> },
                        onDeleteGuide = {},
                        onDeleteStep = {},
                        onClearStatus = {}
                    )
                }
            }
        }

        composeRule.waitForIdle()
        // Steps completed progress bar shows real data
        composeRule.onNodeWithTag("guides_steps_progress_card").assertIsDisplayed()
        composeRule.onNodeWithText("2 de 12 pasos completados").assertIsDisplayed()
        composeRule.onNodeWithText("17%").assertIsDisplayed()

        // Publisher starts collapsed so guide title is not yet visible
        composeRule.onNodeWithText("Image Comics").assertIsDisplayed()
        composeRule.onNodeWithText("Invincible Reading Order").assertDoesNotExist()

        // Filter dropdown shows all 3 options
        composeRule.onNodeWithTag("guides_filter_dropdown").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("guides_steps_filter_unread").assertIsDisplayed()
        composeRule.onNodeWithTag("guides_steps_filter_read").assertIsDisplayed()
        composeRule.onNodeWithTag("guides_steps_filter_all").assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Ver todos").assertIsDisplayed()

        // Single stateful expand/collapse toggle expands publisher & guide
        composeRule.onNodeWithContentDescription("Expandir todo").assertIsDisplayed()
        composeRule.onNodeWithTag("guides_expand_collapse_toggle").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithContentDescription("Contraer todo").assertIsDisplayed()
        composeRule.onNodeWithText("Invincible Reading Order").assertIsDisplayed()

        // Empty state shows 0 de 0 and 0%
        completedSteps = 0
        totalSteps = 0
        composeRule.waitForIdle()
        composeRule.onNodeWithText("0 de 0 pasos completados").assertIsDisplayed()
        composeRule.onNodeWithText("0%").assertIsDisplayed()
        assertEquals(0, totalSteps)
    }
}
