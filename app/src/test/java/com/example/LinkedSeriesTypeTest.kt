package com.example

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.local.ComicBookEntity
import com.example.data.local.ComicLinkEntity
import com.example.data.local.ReaderPreferences
import com.example.data.local.ReadingGuideEntity
import com.example.data.local.ReadingGuideStepEntity
import com.example.data.repository.LibraryRepository
import com.example.model.AppLanguage
import com.example.model.ComicType
import com.example.model.LibraryDisplayLayout
import com.example.model.LibraryViewMode
import com.example.ui.i18n.ProvideAppLocale
import com.example.ui.library.LibraryFilter
import com.example.ui.library.LibraryScreen
import com.example.ui.library.LibrarySortOrder
import com.example.ui.library.LibraryStatusFilter
import com.example.ui.library.LibraryTab
import com.example.ui.library.LibraryUiState
import com.example.ui.library.SeriesComicTypeState
import com.example.ui.library.buildLibrarySeriesResult
import com.example.ui.library.groupLibraryItemsByPublisherAndGuide
import com.example.ui.library.resolveLinkedGuidesComicType
import com.example.ui.theme.PanelFlowTheme
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp")
class LinkedSeriesTypeTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun createBook(
        uri: String,
        title: String,
        fileName: String = "$title.cbz",
        comicType: ComicType = ComicType.COMIC
    ): ComicBookEntity = ComicBookEntity(
        documentUri = uri,
        folderUri = "content://folder/root",
        fileName = fileName,
        title = title,
        format = "CBZ",
        fileSizeBytes = 2048L,
        pageCount = 24,
        comicType = comicType.name
    )

    @Test
    fun detection_neverGuessesFromTitlePublisherFilenameOrGuideSource() {
        val books = listOf(
            createBook(
                uri = "content://lib/naruto1",
                title = "Naruto Vol. 1",
                fileName = "Shueisha - Naruto Manga #01.cbz",
                comicType = ComicType.COMIC
            ),
            createBook(
                uri = "content://lib/naruto2",
                title = "Naruto Vol. 2",
                fileName = "Shueisha - Naruto Manga #02.cbz",
                comicType = ComicType.COMIC
            )
        )
        val steps = listOf(
            ReadingGuideStepEntity(
                id = 10L,
                guideId = 1L,
                sortOrder = 1,
                linkedDocumentUri = "content://lib/naruto1",
                title = "Naruto #1",
                publisher = "Shueisha",
                seriesName = "Naruto",
                comicType = null
            ),
            ReadingGuideStepEntity(
                id = 11L,
                guideId = 1L,
                sortOrder = 2,
                linkedDocumentUri = "content://lib/naruto2",
                title = "Naruto #2",
                publisher = "Shueisha",
                seriesName = "Naruto",
                comicType = null
            )
        )

        val resolution = resolveLinkedGuidesComicType(
            guideIds = setOf(1L),
            allBooks = books,
            allSteps = steps,
            allLinks = emptyList()
        )
        assertEquals(SeriesComicTypeState.COMIC, resolution.detectedState)
        assertEquals(2, resolution.comicCount)
        assertEquals(0, resolution.mangaCount)
        assertTrue(resolution.willChangeAnyIssue(ComicType.MANGA))
        assertFalse(resolution.willChangeAnyIssue(ComicType.COMIC))
    }

    @Test
    fun detection_handlesAllMangaMixedAndZeroLinkedIssues() {
        val allMangaBooks = listOf(
            createBook("content://lib/m1", "Batman #1", comicType = ComicType.MANGA),
            createBook("content://lib/m2", "Batman #2", comicType = ComicType.MANGA)
        )
        val mangaSteps = listOf(
            ReadingGuideStepEntity(id = 1L, guideId = 5L, sortOrder = 1, linkedDocumentUri = "content://lib/m1", title = "Batman #1"),
            ReadingGuideStepEntity(id = 2L, guideId = 5L, sortOrder = 2, linkedDocumentUri = "content://lib/m2", title = "Batman #2")
        )
        val mangaRes = resolveLinkedGuidesComicType(setOf(5L), allMangaBooks, mangaSteps, emptyList())
        assertEquals(SeriesComicTypeState.MANGA, mangaRes.detectedState)
        assertTrue(mangaRes.willChangeAnyIssue(ComicType.COMIC))
        assertFalse(mangaRes.willChangeAnyIssue(ComicType.MANGA))

        val mixedBooks = listOf(
            createBook("content://lib/x1", "Saga #1", comicType = ComicType.COMIC),
            createBook("content://lib/x2", "Saga #2", comicType = ComicType.MANGA)
        )
        val mixedLinks = listOf(
            ComicLinkEntity(id = 1L, documentUri = "content://lib/x1", guideId = 6L, guideStepId = 20L),
            ComicLinkEntity(id = 2L, documentUri = "content://lib/x2", guideId = 6L, guideStepId = 21L)
        )
        val mixedSteps = listOf(
            ReadingGuideStepEntity(id = 20L, guideId = 6L, sortOrder = 1, linkedDocumentUri = "content://lib/x1", title = "Saga #1"),
            ReadingGuideStepEntity(id = 21L, guideId = 6L, sortOrder = 2, linkedDocumentUri = "content://lib/x2", title = "Saga #2")
        )
        val mixedRes = resolveLinkedGuidesComicType(setOf(6L), mixedBooks, mixedSteps, mixedLinks)
        assertEquals(SeriesComicTypeState.MIXED, mixedRes.detectedState)
        assertTrue(mixedRes.willChangeAnyIssue(ComicType.COMIC))
        assertTrue(mixedRes.willChangeAnyIssue(ComicType.MANGA))

        val emptyGuideSteps = listOf(
            ReadingGuideStepEntity(id = 30L, guideId = 7L, sortOrder = 1, linkedDocumentUri = null, title = "Unlinked Issue #1")
        )
        val emptyRes = resolveLinkedGuidesComicType(setOf(7L), mixedBooks, emptyGuideSteps, emptyList())
        assertEquals(SeriesComicTypeState.NONE, emptyRes.detectedState)
        assertEquals(0, emptyRes.totalLinkedCount)
        assertFalse(emptyRes.willChangeAnyIssue(ComicType.MANGA))
        assertFalse(emptyRes.willChangeAnyIssue(ComicType.COMIC))
    }

    @Test
    fun atomicTransaction_updatesAllLinkedBooksGuideAndSteps_andRollsBackCompletelyOnFailure() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()

        runBlocking {
            val libraryDao = db.libraryDao()
            val collectionDao = db.collectionDao()

            val book1 = createBook("content://lib/spidey1", "Spider-Man #1", comicType = ComicType.COMIC)
            val book2 = createBook("content://lib/spidey2", "Spider-Man #2", comicType = ComicType.MANGA)
            val otherBook = createBook("content://lib/other1", "Other #1", comicType = ComicType.COMIC)
            libraryDao.upsertBooks(listOf(book1, book2, otherBook))

            val guideId = collectionDao.insertGuide(
                ReadingGuideEntity(
                    name = "Spider-Man Reading Guide",
                    publisher = "Marvel",
                    seriesName = "Spider-Man",
                    comicType = ComicType.COMIC.name
                )
            )
            val step1Id = collectionDao.insertStep(
                ReadingGuideStepEntity(
                    guideId = guideId,
                    sortOrder = 1,
                    linkedDocumentUri = book1.documentUri,
                    title = "Spider-Man #1",
                    comicType = ComicType.COMIC.name
                )
            )
            val step2Id = collectionDao.insertStep(
                ReadingGuideStepEntity(
                    guideId = guideId,
                    sortOrder = 2,
                    linkedDocumentUri = book2.documentUri,
                    title = "Spider-Man #2",
                    comicType = ComicType.MANGA.name
                )
            )
            collectionDao.insertComicLink(
                ComicLinkEntity(documentUri = book1.documentUri, guideId = guideId, guideStepId = step1Id)
            )
            collectionDao.insertComicLink(
                ComicLinkEntity(documentUri = book2.documentUri, guideId = guideId, guideStepId = step2Id)
            )

            // 1) Failure before commit must roll back ALL writes (books, guide, steps)
            try {
                LibraryRepository.updateLinkedGuidesComicTypeInTransaction(
                    db = db,
                    guideIds = listOf(guideId),
                    comicType = ComicType.MANGA,
                    onBeforeCommit = { throw IllegalStateException("Simulated disk/SQLite error") }
                )
                fail("Expected simulated failure to be thrown")
            } catch (_: IllegalStateException) {
                // Expected
            }

            assertEquals(ComicType.COMIC.name, libraryDao.getBookOnce(book1.documentUri)?.comicType)
            assertEquals(ComicType.MANGA.name, libraryDao.getBookOnce(book2.documentUri)?.comicType)
            assertEquals(ComicType.COMIC.name, collectionDao.getGuideById(guideId)?.comicType)
            val stepsAfterRollback = collectionDao.getStepsForGuideOnce(guideId).associateBy { it.id }
            assertEquals(ComicType.COMIC.name, stepsAfterRollback[step1Id]?.comicType)
            assertEquals(ComicType.MANGA.name, stepsAfterRollback[step2Id]?.comicType)

            // 2) Successful commit updates all linked books, guide, and linked steps atomically
            val updatedCount = LibraryRepository.updateLinkedGuidesComicTypeInTransaction(
                db = db,
                guideIds = listOf(guideId),
                comicType = ComicType.MANGA
            )
            assertEquals(2, updatedCount)
            assertEquals(ComicType.MANGA.name, libraryDao.getBookOnce(book1.documentUri)?.comicType)
            assertEquals(ComicType.MANGA.name, libraryDao.getBookOnce(book2.documentUri)?.comicType)
            assertEquals(ComicType.COMIC.name, libraryDao.getBookOnce(otherBook.documentUri)?.comicType)
            assertEquals(ComicType.MANGA.name, collectionDao.getGuideById(guideId)?.comicType)
            val stepsAfterCommit = collectionDao.getStepsForGuideOnce(guideId).associateBy { it.id }
            assertEquals(ComicType.MANGA.name, stepsAfterCommit[step1Id]?.comicType)
            assertEquals(ComicType.MANGA.name, stepsAfterCommit[step2Id]?.comicType)

            // 3) Re-detecting now returns MANGA by default
            val redetected = resolveLinkedGuidesComicType(
                guideIds = setOf(guideId),
                allBooks = libraryDao.getAllBooksOnce(),
                allSteps = collectionDao.getStepsForGuideOnce(guideId),
                allLinks = collectionDao.getAllComicLinksOnce()
            )
            assertEquals(SeriesComicTypeState.MANGA, redetected.detectedState)

            // 4) Switching back to COMIC updates everything atomically
            LibraryRepository.updateLinkedGuidesComicTypeInTransaction(
                db = db,
                guideIds = listOf(guideId),
                comicType = ComicType.COMIC
            )
            assertEquals(ComicType.COMIC.name, libraryDao.getBookOnce(book1.documentUri)?.comicType)
            assertEquals(ComicType.COMIC.name, libraryDao.getBookOnce(book2.documentUri)?.comicType)
            assertEquals(ComicType.COMIC.name, collectionDao.getGuideById(guideId)?.comicType)
            val stepsBackToComic = collectionDao.getStepsForGuideOnce(guideId).associateBy { it.id }
            assertEquals(ComicType.COMIC.name, stepsBackToComic[step1Id]?.comicType)
            assertEquals(ComicType.COMIC.name, stepsBackToComic[step2Id]?.comicType)
        }
        db.close()
    }

    @Test
    fun ui_linkedSeriesLongPress_preselectsDefault_confirmsSwitch_cancelsSafely_andSkipsDialogForSameType() {
        val guide = ReadingGuideEntity(id = 42L, name = "Invincible", publisher = "Image", seriesName = "Invincible")
        val initialBooks = listOf(
            createBook("content://lib/inv1", "Invincible #1", comicType = ComicType.COMIC),
            createBook("content://lib/inv2", "Invincible #2", comicType = ComicType.COMIC)
        )
        val initialSteps = listOf(
            ReadingGuideStepEntity(id = 1L, guideId = 42L, sortOrder = 1, linkedDocumentUri = "content://lib/inv1", title = "Invincible #1", comicType = ComicType.COMIC.name),
            ReadingGuideStepEntity(id = 2L, guideId = 42L, sortOrder = 2, linkedDocumentUri = "content://lib/inv2", title = "Invincible #2", comicType = ComicType.COMIC.name)
        )
        var markCalls = 0
        var lastAppliedType: ComicType? = null

        composeRule.setContent {
            PanelFlowTheme {
                ProvideAppLocale(language = AppLanguage.SPANISH) {
                    var books by remember { mutableStateOf(initialBooks) }
                    var steps by remember { mutableStateOf(initialSteps) }
                    var selectedGuideIds by remember { mutableStateOf<Set<Long>>(emptySet()) }

                    val hierarchy = remember(books, steps) {
                        groupLibraryItemsByPublisherAndGuide(
                            filteredBooks = books,
                            guides = listOf(guide),
                            steps = steps,
                            links = emptyList(),
                            libraryViewMode = LibraryViewMode.ALL,
                            defaultExpanded = true,
                            toggledSectionKeys = emptySet()
                        )
                    }
                    val resolution = remember(selectedGuideIds, books, steps) {
                        resolveLinkedGuidesComicType(
                            guideIds = selectedGuideIds,
                            allBooks = books,
                            allSteps = steps,
                            allLinks = emptyList()
                        )
                    }

                    LibraryScreen(
                        state = LibraryUiState(
                            books = books,
                            filteredBooks = books,
                            libraryHierarchy = hierarchy,
                            selectedLinkedGuideIds = selectedGuideIds,
                            selectedLinkedGuidesTypeResolution = resolution,
                            preferences = ReaderPreferences(
                                appLanguage = AppLanguage.SPANISH,
                                libraryDefaultExpanded = true,
                                libraryDisplayLayout = LibraryDisplayLayout.LIST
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
                        onFilterChange = {},
                        onStatusFilterChange = {},
                        onSortOrderChange = {},
                        onStartLinkedGuideSelection = { id -> selectedGuideIds = setOf(id) },
                        onToggleLinkedGuideSelection = { id ->
                            selectedGuideIds = if (id in selectedGuideIds) selectedGuideIds - id else selectedGuideIds + id
                        },
                        onClearLinkedGuideSelection = { selectedGuideIds = emptySet() },
                        onMarkSelectedLinkedGuidesType = { _, type ->
                            markCalls++
                            lastAppliedType = type
                            books = books.map { it.copy(comicType = type.name) }
                            steps = steps.map { it.copy(comicType = type.name) }
                            selectedGuideIds = emptySet()
                        },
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

        // 1) Long-press linked series header -> opens menu with Comic preselected
        composeRule.onNodeWithTag("library_guide_header_guide:42")
            .performTouchInput { longClick() }

        composeRule.onNodeWithTag("series_selection_action_bar").assertIsDisplayed()
        composeRule.onNodeWithTag("series_selection_mark_comic_button").assertIsSelected()
        composeRule.onNodeWithTag("series_selection_mark_manga_button").assertIsNotSelected()
        composeRule.onNodeWithTag("series_selection_mixed_status").assertDoesNotExist()

        // 2) Tapping SAME type (Comic) does NOT show confirmation dialog and saves directly
        composeRule.onNodeWithTag("series_selection_mark_comic_button").performClick()
        composeRule.onNodeWithTag("confirm_change_series_type_dialog").assertDoesNotExist()
        assertEquals(1, markCalls)
        assertEquals(ComicType.COMIC, lastAppliedType)

        // 3) Long-press again -> tap Manga -> confirmation dialog appears -> Cancel changes nothing
        composeRule.onNodeWithTag("library_guide_header_guide:42")
            .performTouchInput { longClick() }
        composeRule.onNodeWithTag("series_selection_mark_manga_button").performClick()
        composeRule.onNodeWithTag("confirm_change_series_type_dialog").assertIsDisplayed()
        composeRule.onNodeWithText("Cambiar toda la serie a Manga").assertIsDisplayed()
        composeRule.onNodeWithTag("confirm_change_series_type_cancel").performClick()
        composeRule.onNodeWithTag("confirm_change_series_type_dialog").assertDoesNotExist()
        assertEquals(1, markCalls) // No mutation on cancel!

        // 4) Tap Manga again -> Accept -> updates all issues -> re-long-pressing shows Manga preselected!
        composeRule.onNodeWithTag("series_selection_mark_manga_button").performClick()
        composeRule.onNodeWithTag("confirm_change_series_type_accept").performClick()
        assertEquals(2, markCalls)
        assertEquals(ComicType.MANGA, lastAppliedType)

        composeRule.onNodeWithTag("library_guide_header_guide:42")
            .performTouchInput { longClick() }
        composeRule.onNodeWithTag("series_selection_mark_manga_button").assertIsSelected()
        composeRule.onNodeWithTag("series_selection_mark_comic_button").assertIsNotSelected()

        // 5) From Manga -> tap Comic -> confirmation dialog shows "Cambiar toda la serie a Cómic"
        composeRule.onNodeWithTag("series_selection_mark_comic_button").performClick()
        composeRule.onNodeWithText("Cambiar toda la serie a Cómic").assertIsDisplayed()
        composeRule.onNodeWithTag("confirm_change_series_type_accept").performClick()
        assertEquals(3, markCalls)
        assertEquals(ComicType.COMIC, lastAppliedType)
    }

    @Test
    fun ui_linkedSeriesMixed_showsMixedStatusAndPreselectsNeither_andConfirmsUnification() {
        val guide = ReadingGuideEntity(id = 99L, name = "Mixed Saga", publisher = "Indie", seriesName = "Mixed Saga")
        val initialBooks = listOf(
            createBook("content://lib/mix1", "Mixed Saga #1", comicType = ComicType.COMIC),
            createBook("content://lib/mix2", "Mixed Saga #2", comicType = ComicType.MANGA)
        )
        val initialSteps = listOf(
            ReadingGuideStepEntity(id = 1L, guideId = 99L, sortOrder = 1, linkedDocumentUri = "content://lib/mix1", title = "Mixed Saga #1"),
            ReadingGuideStepEntity(id = 2L, guideId = 99L, sortOrder = 2, linkedDocumentUri = "content://lib/mix2", title = "Mixed Saga #2")
        )
        var appliedType: ComicType? = null

        composeRule.setContent {
            PanelFlowTheme {
                ProvideAppLocale(language = AppLanguage.SPANISH) {
                    var books by remember { mutableStateOf(initialBooks) }
                    var selectedGuideIds by remember { mutableStateOf<Set<Long>>(emptySet()) }
                    val hierarchy = remember(books) {
                        groupLibraryItemsByPublisherAndGuide(
                            filteredBooks = books,
                            guides = listOf(guide),
                            steps = initialSteps,
                            links = emptyList(),
                            libraryViewMode = LibraryViewMode.ALL,
                            defaultExpanded = true,
                            toggledSectionKeys = emptySet()
                        )
                    }
                    val resolution = remember(selectedGuideIds, books) {
                        resolveLinkedGuidesComicType(
                            guideIds = selectedGuideIds,
                            allBooks = books,
                            allSteps = initialSteps,
                            allLinks = emptyList()
                        )
                    }

                    LibraryScreen(
                        state = LibraryUiState(
                            books = books,
                            filteredBooks = books,
                            libraryHierarchy = hierarchy,
                            selectedLinkedGuideIds = selectedGuideIds,
                            selectedLinkedGuidesTypeResolution = resolution,
                            preferences = ReaderPreferences(
                                appLanguage = AppLanguage.SPANISH,
                                libraryDefaultExpanded = true,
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
                        onFilterChange = {},
                        onStatusFilterChange = {},
                        onSortOrderChange = {},
                        onStartLinkedGuideSelection = { id -> selectedGuideIds = setOf(id) },
                        onClearLinkedGuideSelection = { selectedGuideIds = emptySet() },
                        onMarkSelectedLinkedGuidesType = { _, type ->
                            appliedType = type
                            books = books.map { it.copy(comicType = type.name) }
                            selectedGuideIds = emptySet()
                        },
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

        // Long-press in GRID view works too!
        composeRule.onNodeWithTag("library_guide_header_guide:99")
            .performTouchInput { longClick() }

        composeRule.onNodeWithTag("series_selection_mixed_status").assertIsDisplayed()
        composeRule.onNodeWithText("Tipos mixtos").assertIsDisplayed()
        composeRule.onNodeWithTag("series_selection_mark_comic_button").assertIsNotSelected()
        composeRule.onNodeWithTag("series_selection_mark_manga_button").assertIsNotSelected()
        composeRule.onNodeWithTag("series_selection_mark_webtoon_button").assertIsNotSelected()

        // Selecting Manga on a mixed series requires confirmation and unifies all issues
        composeRule.onNodeWithTag("series_selection_mark_manga_button").performClick()
        composeRule.onNodeWithTag("confirm_change_series_type_dialog").assertIsDisplayed()
        composeRule.onNodeWithTag("confirm_change_series_type_accept").performClick()
        assertEquals(ComicType.MANGA, appliedType)
    }

    @Test
    fun ui_unlinkedSeriesLongPress_keepsExistingImmediateBehavior() {
        val unlinkedBooks = listOf(
            createBook("content://lib/solo1", "Solo Leveling #1", comicType = ComicType.MANGA),
            createBook("content://lib/solo2", "Solo Leveling #2", comicType = ComicType.MANGA)
        )
        var unlinkedMarkedType: ComicType? = null

        composeRule.setContent {
            PanelFlowTheme {
                ProvideAppLocale(language = AppLanguage.SPANISH) {
                    var selectedSeriesKeys by remember { mutableStateOf<Set<String>>(emptySet()) }
                    val grouping = remember {
                        buildLibrarySeriesResult(
                            books = unlinkedBooks,
                            query = "",
                            typeFilter = LibraryFilter.ALL,
                            statusFilter = LibraryStatusFilter.ALL,
                            sortOrder = LibrarySortOrder.TITLE
                        )
                    }
                    val hierarchy = remember {
                        groupLibraryItemsByPublisherAndGuide(
                            filteredBooks = unlinkedBooks,
                            guides = emptyList(),
                            steps = emptyList(),
                            links = emptyList(),
                            libraryViewMode = LibraryViewMode.SERIES,
                            defaultExpanded = true,
                            toggledSectionKeys = emptySet()
                        )
                    }
                    LibraryScreen(
                        state = LibraryUiState(
                            books = unlinkedBooks,
                            filteredBooks = unlinkedBooks,
                            seriesGridItems = grouping.gridItems,
                            libraryHierarchy = hierarchy,
                            selectedSeriesKeys = selectedSeriesKeys,
                            preferences = ReaderPreferences(
                                appLanguage = AppLanguage.SPANISH,
                                libraryDefaultExpanded = true,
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
                        onFilterChange = {},
                        onStatusFilterChange = {},
                        onSortOrderChange = {},
                        onStartSeriesSelection = { key -> selectedSeriesKeys = setOf(key) },
                        onClearSeriesSelection = { selectedSeriesKeys = emptySet() },
                        onMarkSelectedSeriesType = { _, type ->
                            unlinkedMarkedType = type
                            selectedSeriesKeys = emptySet()
                        },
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

        composeRule.onNodeWithTag("series_folder_card")
            .performTouchInput { longClick() }
        composeRule.onNodeWithTag("series_selection_action_bar").assertIsDisplayed()
        composeRule.onNodeWithTag("series_selection_mark_manga_button").assertIsSelected()
        composeRule.onNodeWithTag("series_selection_mark_comic_button").assertIsNotSelected()

        // Unlinked series switches immediately without breaking existing flow
        composeRule.onNodeWithTag("series_selection_mark_comic_button").performClick()
        assertNull(composeRule.onAllNodes(androidx.compose.ui.test.hasTestTag("confirm_change_series_type_dialog")).fetchSemanticsNodes().firstOrNull())
        assertEquals(ComicType.COMIC, unlinkedMarkedType)
    }

    @Test
    fun multiSelectBooks_atomicTransaction_updatesOnlySelectedAndLinkedGuideSteps_andRollsBackOnFailure() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()

        runBlocking {
            val libraryDao = db.libraryDao()
            val collectionDao = db.collectionDao()

            val book1 = createBook("content://lib/ms1", "Saga #1", comicType = ComicType.COMIC)
            val book2 = createBook("content://lib/ms2", "Saga #2", comicType = ComicType.COMIC)
            val book3 = createBook("content://lib/ms3", "Saga #3", comicType = ComicType.COMIC)
            val book4 = createBook("content://lib/ms4", "Other #1", comicType = ComicType.COMIC)
            libraryDao.upsertBooks(listOf(book1, book2, book3, book4))

            val guideId = collectionDao.insertGuide(
                ReadingGuideEntity(
                    name = "Saga Guide",
                    publisher = "Image",
                    seriesName = "Saga",
                    comicType = ComicType.COMIC.name
                )
            )
            val step1Id = collectionDao.insertStep(
                ReadingGuideStepEntity(guideId = guideId, sortOrder = 1, linkedDocumentUri = book1.documentUri, title = "Saga #1", comicType = ComicType.COMIC.name)
            )
            val step2Id = collectionDao.insertStep(
                ReadingGuideStepEntity(guideId = guideId, sortOrder = 2, linkedDocumentUri = book2.documentUri, title = "Saga #2", comicType = ComicType.COMIC.name)
            )
            val step3Id = collectionDao.insertStep(
                ReadingGuideStepEntity(guideId = guideId, sortOrder = 3, linkedDocumentUri = book3.documentUri, title = "Saga #3", comicType = ComicType.COMIC.name)
            )
            collectionDao.insertComicLink(ComicLinkEntity(documentUri = book1.documentUri, guideId = guideId, guideStepId = step1Id))
            collectionDao.insertComicLink(ComicLinkEntity(documentUri = book2.documentUri, guideId = guideId, guideStepId = step2Id))
            collectionDao.insertComicLink(ComicLinkEntity(documentUri = book3.documentUri, guideId = guideId, guideStepId = step3Id))

            // 1) Failure before commit rolls back EVERY write
            try {
                LibraryRepository.updateBooksComicTypeInTransaction(
                    db = db,
                    documentUris = listOf(book1.documentUri, book2.documentUri),
                    comicType = ComicType.MANGA,
                    onBeforeCommit = { throw IllegalStateException("Simulated atomic error") }
                )
                fail("Expected simulated error")
            } catch (_: IllegalStateException) {
                // Expected
            }
            assertEquals(ComicType.COMIC.name, libraryDao.getBookOnce(book1.documentUri)?.comicType)
            assertEquals(ComicType.COMIC.name, libraryDao.getBookOnce(book2.documentUri)?.comicType)
            assertEquals(ComicType.COMIC.name, collectionDao.getGuideById(guideId)?.comicType)
            val stepsAfterRollback = collectionDao.getStepsForGuideOnce(guideId).associateBy { it.id }
            assertEquals(ComicType.COMIC.name, stepsAfterRollback[step1Id]?.comicType)
            assertEquals(ComicType.COMIC.name, stepsAfterRollback[step2Id]?.comicType)

            // 2) Updating ONLY book1 and book2 leaves book3 (same guide!) and book4 untouched
            val updated = LibraryRepository.updateBooksComicTypeInTransaction(
                db = db,
                documentUris = listOf(book1.documentUri, book2.documentUri),
                comicType = ComicType.MANGA
            )
            assertEquals(2, updated)
            assertEquals(ComicType.MANGA.name, libraryDao.getBookOnce(book1.documentUri)?.comicType)
            assertEquals(ComicType.MANGA.name, libraryDao.getBookOnce(book2.documentUri)?.comicType)
            assertEquals(ComicType.COMIC.name, libraryDao.getBookOnce(book3.documentUri)?.comicType)
            assertEquals(ComicType.COMIC.name, libraryDao.getBookOnce(book4.documentUri)?.comicType)
            val stepsPartial = collectionDao.getStepsForGuideOnce(guideId).associateBy { it.id }
            assertEquals(ComicType.MANGA.name, stepsPartial[step1Id]?.comicType)
            assertEquals(ComicType.MANGA.name, stepsPartial[step2Id]?.comicType)
            assertEquals(ComicType.COMIC.name, stepsPartial[step3Id]?.comicType)
            // Guide is now mixed (2 MANGA + 1 COMIC), so reading_guides.comicType is cleared to null
            assertNull(collectionDao.getGuideById(guideId)?.comicType)

            // 3) Updating the remaining linked book (book3) makes guide uniformly MANGA again
            LibraryRepository.updateBooksComicTypeInTransaction(
                db = db,
                documentUris = listOf(book3.documentUri),
                comicType = ComicType.MANGA
            )
            assertEquals(ComicType.MANGA.name, libraryDao.getBookOnce(book3.documentUri)?.comicType)
            assertEquals(ComicType.COMIC.name, libraryDao.getBookOnce(book4.documentUri)?.comicType)
            assertEquals(ComicType.MANGA.name, collectionDao.getGuideById(guideId)?.comicType)
        }
        db.close()
    }

    @Test
    fun ui_multiSelectBooks_assignType_handlesMixedConfirmationCancelSameTypeAndKeepsBottomNav() {
        val initialBooks = listOf(
            createBook("content://lib/b1", "Alpha #1", comicType = ComicType.COMIC),
            createBook("content://lib/b2", "Beta #1", comicType = ComicType.MANGA),
            createBook("content://lib/b3", "Gamma #1", comicType = ComicType.COMIC)
        )
        var markCalls = 0
        var lastMarkedUris: List<String> = emptyList()
        var lastMarkedType: ComicType? = null

        var selectedUris by mutableStateOf<Set<String>>(emptySet())

        composeRule.setContent {
            PanelFlowTheme {
                ProvideAppLocale(language = AppLanguage.SPANISH) {
                    var books by remember { mutableStateOf(initialBooks) }
                    val hierarchy = remember(books) {
                        groupLibraryItemsByPublisherAndGuide(
                            filteredBooks = books,
                            guides = emptyList(),
                            steps = emptyList(),
                            links = emptyList(),
                            libraryViewMode = LibraryViewMode.ALL,
                            defaultExpanded = true,
                            toggledSectionKeys = emptySet()
                        )
                    }

                    LibraryScreen(
                        state = LibraryUiState(
                            books = books,
                            filteredBooks = books,
                            libraryHierarchy = hierarchy,
                            selectedBookUris = selectedUris,
                            preferences = ReaderPreferences(
                                appLanguage = AppLanguage.SPANISH,
                                libraryDefaultExpanded = true,
                                libraryDisplayLayout = LibraryDisplayLayout.LIST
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
                        onFilterChange = {},
                        onStatusFilterChange = {},
                        onSortOrderChange = {},
                        onClearSelection = { selectedUris = emptySet() },
                        onMarkSelectedBooksType = { targetBooks, type ->
                            markCalls++
                            lastMarkedUris = targetBooks.map { it.documentUri }
                            lastMarkedType = type
                            val targetSet = lastMarkedUris.toHashSet()
                            books = books.map { b ->
                                if (b.documentUri in targetSet) b.copy(comicType = type.name) else b
                            }
                            selectedUris = emptySet()
                        },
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

        // Wait for pendingTabSelection to switch to LIBRARY before starting multi-select
        composeRule.waitForIdle()
        selectedUris = setOf("content://lib/b1", "content://lib/b2")
        composeRule.waitForIdle()

        // 1) Mixed selection shows "Asignar tipo" + "Tipos mixtos" with none preselected
        composeRule.onNodeWithTag("selection_action_bar").assertIsDisplayed()
        composeRule.onNodeWithTag("selection_assign_type_label").assertIsDisplayed()
        composeRule.onNodeWithText("Asignar tipo").assertIsDisplayed()
        composeRule.onNodeWithTag("selection_type_mixed_status").assertIsDisplayed()
        composeRule.onNodeWithText("Tipos mixtos").assertIsDisplayed()
        composeRule.onNodeWithTag("selection_mark_comic_button").assertIsNotSelected()
        composeRule.onNodeWithTag("selection_mark_manga_button").assertIsNotSelected()
        composeRule.onNodeWithTag("selection_mark_webtoon_button").assertIsNotSelected()

        // Bottom nav untouched
        composeRule.onNodeWithTag("nav_tab_reading").assertIsDisplayed()
        composeRule.onNodeWithTag("nav_tab_library").assertIsDisplayed()
        composeRule.onNodeWithTag("nav_tab_collection").assertIsDisplayed()
        composeRule.onNodeWithTag("nav_tab_stats").assertIsDisplayed()

        // 2) Tap Manga on mixed selection -> confirmation dialog -> Cancel changes nothing
        composeRule.onNodeWithTag("selection_mark_manga_button").performClick()
        composeRule.onNodeWithTag("confirm_change_books_type_dialog").assertIsDisplayed()
        composeRule.onNodeWithText("Cambiar 2 cómics a Manga").assertIsDisplayed()
        composeRule.onNodeWithTag("confirm_change_books_type_cancel").performClick()
        composeRule.onNodeWithTag("confirm_change_books_type_dialog").assertDoesNotExist()
        assertEquals(0, markCalls)

        // 3) Tap Manga again -> Accept -> updates ONLY selected 2 books, clears selection
        composeRule.onNodeWithTag("selection_mark_manga_button").performClick()
        composeRule.onNodeWithTag("confirm_change_books_type_accept").performClick()
        assertEquals(1, markCalls)
        assertEquals(listOf("content://lib/b1", "content://lib/b2"), lastMarkedUris)
        assertEquals(ComicType.MANGA, lastMarkedType)
        composeRule.onNodeWithTag("selection_action_bar").assertDoesNotExist()

        // 4) Re-select those 2 MANGA books -> Manga is preselected, no mixed status, tapping Manga skips dialog
        selectedUris = setOf("content://lib/b1", "content://lib/b2")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("selection_mark_manga_button").assertIsSelected()
        composeRule.onNodeWithTag("selection_mark_comic_button").assertIsNotSelected()
        composeRule.onNodeWithTag("selection_type_mixed_status").assertDoesNotExist()

        composeRule.onNodeWithTag("selection_mark_manga_button").performClick()
        composeRule.onNodeWithTag("confirm_change_books_type_dialog").assertDoesNotExist()
        assertEquals(2, markCalls)
        assertEquals(ComicType.MANGA, lastMarkedType)
    }
}
