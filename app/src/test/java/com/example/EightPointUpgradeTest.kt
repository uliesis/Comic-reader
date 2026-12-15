package com.example

import android.app.Application
import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.local.ComicBookEntity
import com.example.data.local.ComicLinkEntity
import com.example.data.local.ReaderPreferences
import com.example.data.local.ReaderPreferencesStore
import com.example.data.local.ReadingGuideEntity
import com.example.data.local.ReadingGuideStepEntity
import com.example.data.repository.CollectionRepository
import com.example.model.ComicType
import com.example.model.DetectedPanel
import com.example.model.FullPageFitMode
import com.example.model.LibraryDisplayLayout
import com.example.model.LibraryViewMode
import com.example.model.NormalizedRect
import com.example.model.PageAnalysisResult
import com.example.model.PanelFocusStep
import com.example.model.ReadingDirection
import com.example.ui.i18n.ProvideAppLocale
import com.example.ui.library.AssignSeriesAfterGuideLinkDialog
import com.example.ui.library.ComicBookListRow
import com.example.ui.library.LibraryDisplayItem
import com.example.ui.library.MultiSelectLinkToGuideDialog
import com.example.ui.library.PendingSeriesAssignmentAfterGuideLink
import com.example.ui.library.SeriesSummary
import com.example.ui.library.FullPageFitModeSelectorBlock
import com.example.ui.library.groupLibraryItemsByPublisherAndGuide
import com.example.ui.reader.EndOfComicCardState
import com.example.ui.reader.EndOfComicOverlayCard
import com.example.ui.reader.NextComicSuggestion
import com.example.ui.reader.SpreadLayoutCalculator
import com.example.ui.reader.resolveEndOfComicCardState
import com.example.ui.theme.PanelFlowTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class EightPointUpgradeTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var app: Application
    private lateinit var context: Context
    private lateinit var db: AppDatabase
    private lateinit var collectionRepo: CollectionRepository

    @Before
    fun setup() {
        app = ApplicationProvider.getApplicationContext()
        context = app
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        collectionRepo = CollectionRepository(context, database = db)
    }

    @After
    fun tearDown() {
        db.close()
    }

    private fun sampleBook(
        uri: String,
        title: String,
        fileName: String = "$title.cbz",
        manualSeries: String? = null,
        currentPage: Int = 0,
        pageCount: Int = 20
    ): ComicBookEntity = ComicBookEntity(
        documentUri = uri,
        folderUri = "content://folder/comics",
        title = title,
        fileName = fileName,
        format = "CBZ",
        fileSizeBytes = 1024L,
        pageCount = pageCount,
        currentPage = currentPage,
        manualSeriesName = manualSeries
    )

    // -------------------------------------------------------------------------
    // 1. Multi-select link to reading guide (issue order, dedup, create new, post-link series)
    // -------------------------------------------------------------------------

    @Test
    fun item1_linkMultipleBooksToNewGuide_ordersByIssueNumberAndPreventsDuplicates() = runBlocking {
        val b3 = sampleBook("content://b3", "Batman #3", "Batman 003.cbz")
        val b1 = sampleBook("content://b1", "Batman #1", "Batman 001.cbz")
        val b2 = sampleBook("content://b2", "Batman #2", "Batman 002.cbz")

        val firstRes = collectionRepo.createGuideAndLinkLocalBooksInOrder(
            guideName = "Batman Year One",
            publisher = "DC Comics",
            books = listOf(b3, b1, b2)
        )
        assertEquals(3, firstRes.addedCount)
        assertEquals(0, firstRes.alreadyInGuideCount)

        val steps = collectionRepo.getStepsForGuideSnapshot(firstRes.guideId)
        assertEquals(listOf("content://b1", "content://b2", "content://b3"), steps.map { it.linkedDocumentUri })
        assertEquals(listOf("1", "2", "3"), steps.map { it.issueNumber })

        // Re-linking b2 + new b4 should NOT duplicate b2 and should report alreadyInGuideCount = 1
        val b4 = sampleBook("content://b4", "Batman #4", "Batman 004.cbz")
        val secondRes = collectionRepo.linkLocalBooksToGuideInOrder(
            guideId = firstRes.guideId,
            books = listOf(b2, b4)
        )
        assertEquals(1, secondRes.addedCount)
        assertEquals(1, secondRes.alreadyInGuideCount)

        val updatedSteps = collectionRepo.getStepsForGuideSnapshot(firstRes.guideId)
        assertEquals(4, updatedSteps.size)
        assertEquals("content://b4", updatedSteps.last().linkedDocumentUri)
    }

    @Test
    fun item1_multiSelectLinkDialog_allowsCreatingGuideWhenZeroGuidesExist() {
        var createdName: String? = null
        val books = listOf(sampleBook("content://b1", "Saga #1"))

        composeRule.setContent {
            PanelFlowTheme {
                ProvideAppLocale {
                    MultiSelectLinkToGuideDialog(
                        books = books,
                        availableGuides = emptyList(),
                        eInkMode = false,
                        onDismiss = {},
                        onLinkToExistingGuide = {},
                        onCreateAndLinkGuide = { name, _ -> createdName = name }
                    )
                }
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("multi_link_new_guide_name_input").assertIsDisplayed()
        composeRule.onNodeWithTag("multi_link_new_guide_name_input").performTextInput("Saga Reading Order")
        composeRule.onNodeWithTag("multi_link_guide_confirm_button").performClick()
        composeRule.waitForIdle()
        assertEquals("Saga Reading Order", createdName)
    }

    @Test
    fun item1_postGuideLinkSeriesDialog_prefillsEditableGuideNameAndConfirms() {
        var assignedSeries: String? = null
        val prompt = PendingSeriesAssignmentAfterGuideLink(
            documentUris = listOf("content://b1", "content://b2"),
            suggestedGuideName = "Absolute Batman"
        )

        composeRule.setContent {
            PanelFlowTheme {
                ProvideAppLocale {
                    AssignSeriesAfterGuideLinkDialog(
                        prompt = prompt,
                        availableSeries = listOf(
                            SeriesSummary(
                                seriesKey = "batman",
                                displayName = "Batman",
                                count = 5
                            )
                        ),
                        eInkMode = false,
                        onAssignToSeries = { assignedSeries = it },
                        onSkip = {}
                    )
                }
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithText("Absolute Batman").assertIsDisplayed()
        composeRule.onNodeWithTag("post_guide_series_confirm_button").performClick()
        composeRule.waitForIdle()
        assertEquals("Absolute Batman", assignedSeries)
    }

    // -------------------------------------------------------------------------
    // 2 & 4 & 8. Persisted preferences defaults (collapsed default, layout, fit mode, 2-page)
    // -------------------------------------------------------------------------

    @Test
    fun items2_4_7_8_readerPreferencesStore_persistsNewDefaultsAndUpdates() = runBlocking {
        val store = ReaderPreferencesStore(context)
        // Verify default values on fresh ReaderPreferences model
        val defaults = ReaderPreferences()
        assertFalse(defaults.libraryDefaultExpanded)
        assertEquals(LibraryDisplayLayout.GRID, defaults.libraryDisplayLayout)
        assertEquals(FullPageFitMode.FIT_PAGE, defaults.fullPageFitMode)
        assertTrue(defaults.twoPageLandscapeEnabled)

        // Verify persistence round-trip
        store.setLibraryDefaultExpanded(true)
        store.setLibraryDisplayLayout(LibraryDisplayLayout.LIST)
        store.setFullPageFitMode(FullPageFitMode.FIT_WIDTH)
        store.setTwoPageLandscapeEnabled(false)

        val persisted = store.preferences.first()
        assertTrue(persisted.libraryDefaultExpanded)
        assertEquals(LibraryDisplayLayout.LIST, persisted.libraryDisplayLayout)
        assertEquals(FullPageFitMode.FIT_WIDTH, persisted.fullPageFitMode)
        assertFalse(persisted.twoPageLandscapeEnabled)

        // Restore defaults cleanly for other tests
        store.setLibraryDefaultExpanded(false)
        store.setLibraryDisplayLayout(LibraryDisplayLayout.GRID)
        store.setFullPageFitMode(FullPageFitMode.FIT_PAGE)
        store.setTwoPageLandscapeEnabled(true)
    }

    // -------------------------------------------------------------------------
    // 3. Publisher -> Reading Guide grouping, NO virtual series inside guides,
    //    no duplicates across 2 guides, Unassigned retains virtual series folders
    // -------------------------------------------------------------------------

    @Test
    fun item3_publisherThenGuideGrouping_flatGuideComics_noDuplicates_andUnassignedSeries() {
        val g1 = ReadingGuideEntity(id = 10L, name = "Knightfall", publisher = "DC Comics", seriesName = "Batman")
        val g2 = ReadingGuideEntity(id = 20L, name = "Bat-Family", publisher = "DC Comics", seriesName = "Batman")
        val g3 = ReadingGuideEntity(id = 30L, name = "Secret Wars", publisher = "Marvel", seriesName = "Avengers")

        val b1 = sampleBook("content://dc1", "Batman #491")
        val b2 = sampleBook("content://dc2", "Detective Comics #659")
        val b3 = sampleBook("content://marvel1", "Secret Wars #1")
        val u1 = sampleBook("content://un1", "Invincible #1")
        val u2 = sampleBook("content://un2", "Invincible #2")

        // Note: b1 is linked in BOTH g1 and g2; must appear ONLY in g1 (first guide)!
        val steps = listOf(
            ReadingGuideStepEntity(id = 1L, guideId = 10L, sortOrder = 0, title = "Batman #491", seriesName = "Batman", issueNumber = "491", linkedDocumentUri = "content://dc1"),
            ReadingGuideStepEntity(id = 2L, guideId = 10L, sortOrder = 1, title = "Detective Comics #659", seriesName = "Detective Comics", issueNumber = "659", linkedDocumentUri = "content://dc2"),
            ReadingGuideStepEntity(id = 3L, guideId = 20L, sortOrder = 0, title = "Batman #491", seriesName = "Batman", issueNumber = "491", linkedDocumentUri = "content://dc1"),
            ReadingGuideStepEntity(id = 4L, guideId = 30L, sortOrder = 0, title = "Secret Wars #1", seriesName = "Secret Wars", issueNumber = "1", linkedDocumentUri = "content://marvel1")
        )

        val hierarchy = groupLibraryItemsByPublisherAndGuide(
            filteredBooks = listOf(b1, b2, b3, u1, u2),
            guides = listOf(g1, g2, g3),
            steps = steps,
            links = emptyList(),
            libraryViewMode = LibraryViewMode.SERIES,
            defaultExpanded = false,
            toggledSectionKeys = emptySet()
        )

        // Publishers sorted alphabetically: DC Comics, Marvel
        assertEquals(listOf("DC Comics", "Marvel"), hierarchy.publisherGroups.map { it.publisherName })
        // Default collapsed when defaultExpanded = false
        assertTrue(hierarchy.publisherGroups.all { !it.isExpanded })

        val dcGroup = hierarchy.publisherGroups.first()
        // g2 had only b1 which was already assigned to g1 -> g2 must be empty & omitted (no duplicate!)
        assertEquals(1, dcGroup.guideGroups.size)
        val knightfall = dcGroup.guideGroups.first()
        assertEquals("Knightfall", knightfall.guideName)
        // Inside guide: ONLY flat BookItems in guide reading order, NO virtual series folders
        assertEquals(listOf("content://dc1", "content://dc2"), knightfall.books.map { it.book.documentUri })

        // Unassigned section preserves virtual SeriesFolderItem
        val unassigned = hierarchy.unassignedSection
        assertNotNull(unassigned)
        assertFalse(unassigned!!.isExpanded)
        assertEquals(1, unassigned.items.size)
        assertTrue(unassigned.items.first() is LibraryDisplayItem.SeriesFolderItem)
    }

    // -------------------------------------------------------------------------
    // 4. List view row displays guide/series name, title, issue #, and options menu
    // -------------------------------------------------------------------------

    @Test
    fun item4_comicBookListRow_displaysGuideTitleIssueAndOptionsButton() {
        var optionsClicked = false
        val book = sampleBook("content://list1", "Ultimate Spider-Man #1", "USM 01.cbz")

        composeRule.setContent {
            PanelFlowTheme {
                ProvideAppLocale {
                    ComicBookListRow(
                        book = book,
                        guideOrSeriesLabel = "Ultimate Universe",
                        issueNumberLabel = "1",
                        eInkMode = false,
                        selectionMode = false,
                        isSelected = false,
                        onRequestCover = {},
                        onClick = {},
                        onLongClick = {},
                        onOpenSetup = { optionsClicked = true }
                    )
                }
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithText("Ultimate Universe").assertIsDisplayed()
        composeRule.onNodeWithText("Ultimate Spider-Man #1").assertIsDisplayed()
        composeRule.onNodeWithText("#1").assertIsDisplayed()
        composeRule.onNodeWithTag("list_row_options_${book.documentUri.hashCode()}").performClick()
        composeRule.waitForIdle()
        assertTrue(optionsClicked)
    }

    // -------------------------------------------------------------------------
    // 6. End-of-comic next-issue card (guide cross-series, same series, missing next)
    // -------------------------------------------------------------------------

    @Test
    fun item6_resolveEndOfComicCard_followsReadingGuideAcrossDifferentSeries() {
        val b1 = sampleBook("content://ev1", "Batman #1")
        val b2 = sampleBook("content://ev2", "Nightwing #4")
        val guide = ReadingGuideEntity(id = 1L, name = "Gotham War", publisher = "DC", seriesName = "Gotham War")
        val steps = listOf(
            ReadingGuideStepEntity(id = 10L, guideId = 1L, sortOrder = 0, title = "Batman #1", seriesName = "Batman", issueNumber = "1", linkedDocumentUri = "content://ev1"),
            ReadingGuideStepEntity(id = 11L, guideId = 1L, sortOrder = 1, title = "Nightwing #4", seriesName = "Nightwing", issueNumber = "4", linkedDocumentUri = "content://ev2")
        )
        val links = listOf(
            ComicLinkEntity(documentUri = "content://ev1", guideStepId = 10L),
            ComicLinkEntity(documentUri = "content://ev2", guideStepId = 11L)
        )

        val res = resolveEndOfComicCardState(
            currentDocumentUri = "content://ev1",
            fallbackTitle = "Batman #1",
            libraryBooks = listOf(b1, b2),
            guides = listOf(guide),
            steps = steps,
            links = links
        )
        assertTrue(res.isVisible)
        assertEquals("Batman #1", res.finishedDisplayLabel)
        assertNotNull(res.nextComic)
        assertEquals("content://ev2", res.nextComic!!.documentUri)
        assertEquals("Nightwing #4", res.nextComic!!.displayLabel)
        assertTrue(res.nextComic!!.isFromReadingGuide)
    }

    @Test
    fun item6_resolveEndOfComicCard_fallsBackToSameSeriesAndHandlesMissingNext() {
        val b1 = sampleBook("content://s1", "Saga #1")
        val b2 = sampleBook("content://s2", "Saga #2")

        val hasNext = resolveEndOfComicCardState(
            currentDocumentUri = "content://s1",
            fallbackTitle = "Saga #1",
            libraryBooks = listOf(b1, b2),
            guides = emptyList(),
            steps = emptyList(),
            links = emptyList()
        )
        assertEquals("content://s2", hasNext.nextComic?.documentUri)
        assertEquals("#2", hasNext.nextComic?.displayLabel)
        assertFalse(hasNext.nextComic?.isFromReadingGuide ?: true)

        val noNext = resolveEndOfComicCardState(
            currentDocumentUri = "content://s2",
            fallbackTitle = "Saga #2",
            libraryBooks = listOf(b1, b2),
            guides = emptyList(),
            steps = emptyList(),
            links = emptyList()
        )
        assertNull(noNext.nextComic)
    }

    @Test
    fun item6_endOfComicOverlayCard_rendersActionsAndMissingState() {
        var readNextUri: String? = null
        composeRule.setContent {
            PanelFlowTheme {
                ProvideAppLocale {
                    EndOfComicOverlayCard(
                        cardState = EndOfComicCardState(
                            isVisible = true,
                            finishedDisplayLabel = "Saga #1",
                            nextComic = NextComicSuggestion(
                                documentUri = "content://s2",
                                title = "Saga #2",
                                displayLabel = "#2",
                                isFromReadingGuide = false
                            )
                        ),
                        eInkMode = false,
                        onReadNext = { readNextUri = it },
                        onBackToLibrary = {},
                        onDismiss = {}
                    )
                }
            }
        }
        composeRule.onNodeWithTag("reader_end_of_comic_card").assertIsDisplayed()
        composeRule.onNodeWithTag("reader_end_read_next_button").performClick()
        assertEquals("content://s2", readNextUri)
    }

    // -------------------------------------------------------------------------
    // 7. Landscape 2-page spread pairing, cover placement, wide double-page,
    //    and panel step order + orientation preservation
    // -------------------------------------------------------------------------

    @Test
    fun item7_spreadLayoutCalculator_coverPlacementPairingAndWideDoublePage() {
        // Western Comic (LTR): cover 0 solo on RIGHT; (1,2), (3,4); trailing 5 solo on LEFT
        val comicSpreads = SpreadLayoutCalculator.buildSpreads(6, ComicType.COMIC)
        assertEquals(4, comicSpreads.size)
        assertNull(comicSpreads[0].leftPageIndex)
        assertEquals(0, comicSpreads[0].rightPageIndex)
        assertEquals(1, comicSpreads[1].leftPageIndex)
        assertEquals(2, comicSpreads[1].rightPageIndex)
        assertEquals(3, comicSpreads[2].leftPageIndex)
        assertEquals(4, comicSpreads[2].rightPageIndex)
        assertEquals(5, comicSpreads[3].leftPageIndex)
        assertNull(comicSpreads[3].rightPageIndex)

        // Manga (RTL): cover 0 solo on LEFT; (2|1), (4|3); trailing 5 solo on RIGHT
        val mangaSpreads = SpreadLayoutCalculator.buildSpreads(6, ComicType.MANGA)
        assertEquals(4, mangaSpreads.size)
        assertEquals(0, mangaSpreads[0].leftPageIndex)
        assertNull(mangaSpreads[0].rightPageIndex)
        assertEquals(2, mangaSpreads[1].leftPageIndex)
        assertEquals(1, mangaSpreads[1].rightPageIndex)
        assertEquals(listOf(1, 2), mangaSpreads[1].readingOrderPages)
        assertNull(mangaSpreads[3].leftPageIndex)
        assertEquals(5, mangaSpreads[3].rightPageIndex)

        // Wide double-page at page 2 occupies its own spread solo without pairing with page 1 or 3
        assertTrue(SpreadLayoutCalculator.isWideSpreadDimensions(2400, 1200))
        val wideSpreads = SpreadLayoutCalculator.buildSpreads(5, ComicType.COMIC, widePageIndices = setOf(2))
        val wideSlot = wideSpreads.first { 2 in it.readingOrderPages }
        assertTrue(wideSlot.isWideSinglePage)
        assertEquals(listOf(2), wideSlot.readingOrderPages)
    }

    @Test
    fun item7_spreadPanelSteps_readsFirstPageThenSecondAndPreservesStepAcrossOrientation() {
        val spread = SpreadLayoutCalculator.buildSpreads(
            pageCount = 4,
            comicType = ComicType.COMIC
        )[1] // pages 1 (left) and 2 (right)

        val p1Analysis = PageAnalysisResult(
            pageIndex = 1,
            imageWidth = 800,
            imageHeight = 1200,
            panels = listOf(
                DetectedPanel(0, NormalizedRect(0.1f, 0.1f, 0.9f, 0.45f)),
                DetectedPanel(1, NormalizedRect(0.1f, 0.55f, 0.9f, 0.9f))
            ),
            panelSteps = listOf(
                PanelFocusStep(0, 0, NormalizedRect(0.1f, 0.1f, 0.9f, 0.45f), false),
                PanelFocusStep(1, 1, NormalizedRect(0.1f, 0.55f, 0.9f, 0.9f), false)
            ),
            readingDirection = ReadingDirection.LEFT_TO_RIGHT
        )
        val p2Analysis = PageAnalysisResult(
            pageIndex = 2,
            imageWidth = 800,
            imageHeight = 1200,
            panels = listOf(DetectedPanel(0, NormalizedRect(0.1f, 0.1f, 0.9f, 0.9f))),
            panelSteps = listOf(PanelFocusStep(0, 0, NormalizedRect(0.1f, 0.1f, 0.9f, 0.9f), false)),
            readingDirection = ReadingDirection.LEFT_TO_RIGHT
        )

        val steps = SpreadLayoutCalculator.buildSpreadPanelSteps(
            spread = spread,
            primaryAnalysis = p1Analysis,
            secondaryAnalysis = p2Analysis
        )
        // Step 0 is spread overview, steps 1..2 are page 1 panels (left half x in [0..0.5]), step 3 is page 2 panel (right half x in [0.5..1.0])
        assertEquals(4, steps.size)
        assertTrue(steps[0].isFullPageOverview)
        assertEquals(1, steps[1].sourcePageIndex)
        assertTrue(steps[1].spreadBounds.right <= 0.5f)
        assertEquals(1, steps[2].sourcePageIndex)
        assertEquals(2, steps[3].sourcePageIndex)
        assertTrue(steps[3].spreadBounds.left >= 0.5f)

        // Orientation preservation: locating (page=2, step=0) finds exact spread step index 3
        val restoredIdx = SpreadLayoutCalculator.findSpreadStepIndexForPageStep(steps, pageIndex = 2, stepIndexOnPage = 0)
        assertEquals(3, restoredIdx)
    }

    // -------------------------------------------------------------------------
    // 8. Full Page Fit Mode selector UI renders all 3 modes & updates selection
    // -------------------------------------------------------------------------

    @Test
    fun item8_fullPageFitModeSelector_switchesBetweenPageWidthAndHeight() {
        var selected = FullPageFitMode.FIT_PAGE

        composeRule.setContent {
            PanelFlowTheme {
                ProvideAppLocale {
                    FullPageFitModeSelectorBlock(
                        selectedMode = selected,
                        onSelectMode = { selected = it }
                    )
                }
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("reader_fit_mode_page").assertIsDisplayed()
        composeRule.onNodeWithTag("reader_fit_mode_width").performClick()
        composeRule.waitForIdle()
        assertEquals(FullPageFitMode.FIT_WIDTH, selected)

        composeRule.onNodeWithTag("reader_fit_mode_height").performClick()
        composeRule.waitForIdle()
        assertEquals(FullPageFitMode.FIT_HEIGHT, selected)
    }
}
