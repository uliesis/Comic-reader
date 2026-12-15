package com.example

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.local.ComicBookEntity
import com.example.data.local.EncryptedApiKeyStore
import com.example.data.local.ReadingGuideEntity
import com.example.data.local.ReadingGuideStepEntity
import com.example.data.repository.CollectionRepository
import com.example.model.AppLanguage
import com.example.model.CollectionReadFilter
import com.example.model.ExploreSource
import com.example.model.GuideStepsFilter
import com.example.model.RemoteIssueItem
import com.example.model.RemoteSeriesSummary
import com.example.ui.collection.CollectionViewModel
import com.example.ui.explore.ExploreTabContent
import com.example.ui.explore.ExploreUiState
import com.example.ui.explore.GuideImportOption
import com.example.ui.explore.PendingGuideCreationPrompt
import com.example.ui.guides.ReadingGuideNode
import com.example.ui.guides.ReadingGuidePublisherNode
import com.example.ui.guides.ReadingGuidesScreen
import com.example.ui.guides.ReadingGuidesUiState
import com.example.ui.guides.ReadingGuidesViewModel
import com.example.ui.guides.RenamingPublisherTarget
import com.example.ui.i18n.ProvideAppLocale
import com.example.ui.library.LibraryDisplayItem
import com.example.ui.library.groupLibraryItemsByPublisherAndGuide
import com.example.ui.library.groupLibraryItemsByReadingGuides
import com.example.ui.theme.PanelFlowTheme
import kotlin.math.abs
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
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
class GuideImportAndRenameTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var context: Context
    private lateinit var db: AppDatabase
    private lateinit var keyStore: EncryptedApiKeyStore
    private lateinit var repository: CollectionRepository

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        keyStore = EncryptedApiKeyStore(context)
        keyStore.clearComicVineApiKey()
        repository = CollectionRepository(context, database = db, apiKeyStore = keyStore)
    }

    @After
    fun tearDown() {
        keyStore.clearComicVineApiKey()
        db.close()
    }

    private fun sampleSeries(id: String = "4050-100", title: String = "Batman"): RemoteSeriesSummary =
        RemoteSeriesSummary(
            source = ExploreSource.COMIC_VINE,
            externalId = id,
            title = title,
            publisher = "DC Comics",
            startYear = "2016",
            issueCount = 2,
            coverUrl = null,
            description = "Dark Knight adventures."
        )

    private fun sampleIssues(seriesId: String = "4050-100", seriesTitle: String = "Batman"): List<RemoteIssueItem> =
        listOf(
            RemoteIssueItem(
                source = ExploreSource.COMIC_VINE,
                externalSeriesId = seriesId,
                externalIssueId = "${seriesId}-1",
                seriesTitle = seriesTitle,
                publisher = "DC Comics",
                issueNumber = "1",
                title = "I Am Gotham Part 1",
                coverUrl = null,
                releaseDate = "2016-06-15",
                description = "Issue 1 synopsis"
            ),
            RemoteIssueItem(
                source = ExploreSource.COMIC_VINE,
                externalSeriesId = seriesId,
                externalIssueId = "${seriesId}-2",
                seriesTitle = seriesTitle,
                publisher = "DC Comics",
                issueNumber = "2",
                title = "I Am Gotham Part 2",
                coverUrl = null,
                releaseDate = "2016-07-06",
                description = "Issue 2 synopsis"
            )
        )

    @Test
    fun importRemoteIssues_noneOption_createsNoGuideAndTouchesNoExistingGuides() = runBlocking {
        val existingGuideId = repository.createManualGuide("Existing Event", "DC Comics", "Existing Event")
        repository.addStepToGuide(existingGuideId, "Prologue", "0", "DC Comics", "Existing Event")

        val series = sampleSeries()
        val issues = sampleIssues()
        val result = repository.importRemoteIssues(
            series = series,
            issues = issues,
            createGuide = false,
            matchesByIssueId = mapOf("${series.externalId}-1" to "content://book/batman1.cbz"),
            existingGuideId = null
        )

        assertEquals(2, result.importedCount)
        assertNull(result.createdGuideId)
        assertNull(result.updatedExistingGuideId)
        assertEquals(1, result.linkedCount)

        val allGuides = db.collectionDao().getAllGuidesOnce()
        assertEquals(1, allGuides.size)
        assertEquals(existingGuideId, allGuides.first().id)

        val existingSteps = db.collectionDao().getStepsForGuideOnce(existingGuideId)
        assertEquals(1, existingSteps.size)

        val link = db.collectionDao().getComicLinkByDocumentUri("content://book/batman1.cbz")
        assertNotNull(link)
        assertNull(link?.guideId)
        assertNull(link?.guideStepId)
    }

    @Test
    fun importRemoteIssues_existingGuideOption_appendsStepsAndLinksWithoutCreatingNewGuide() = runBlocking {
        val existingGuideId = repository.createManualGuide("DC Rebirth Order", "DC Comics", "Rebirth")
        repository.addStepToGuide(existingGuideId, "DC Universe Rebirth", "1", "DC Comics", "Rebirth")

        val series = sampleSeries()
        val issues = sampleIssues()
        val result = repository.importRemoteIssues(
            series = series,
            issues = issues,
            createGuide = false,
            matchesByIssueId = mapOf("${series.externalId}-1" to "content://book/batman1.cbz"),
            existingGuideId = existingGuideId
        )

        assertEquals(2, result.importedCount)
        assertNull(result.createdGuideId)
        assertEquals(existingGuideId, result.updatedExistingGuideId)
        assertEquals(1, result.linkedCount)

        val allGuides = db.collectionDao().getAllGuidesOnce()
        assertEquals(1, allGuides.size)
        assertEquals("DC Rebirth Order", allGuides.first().name)

        val steps = db.collectionDao().getStepsForGuideOnce(existingGuideId)
        assertEquals(3, steps.size)
        assertEquals(listOf(0, 1, 2), steps.map { it.sortOrder })
        assertEquals("DC Universe Rebirth", steps[0].title)
        assertEquals("1", steps[1].issueNumber)
        assertEquals("2", steps[2].issueNumber)

        val link = db.collectionDao().getComicLinkByDocumentUri("content://book/batman1.cbz")
        assertNotNull(link)
        assertEquals(existingGuideId, link?.guideId)
        assertEquals(steps[1].id, link?.guideStepId)
    }

    @Test
    fun importRemoteIssues_createNewGuideOption_createsNewGuideFromImportedSeries() = runBlocking {
        val series = sampleSeries()
        val issues = sampleIssues()
        val result = repository.importRemoteIssues(
            series = series,
            issues = issues,
            createGuide = true,
            matchesByIssueId = emptyMap(),
            existingGuideId = null
        )

        assertEquals(2, result.importedCount)
        assertNotNull(result.createdGuideId)
        assertNull(result.updatedExistingGuideId)

        val allGuides = db.collectionDao().getAllGuidesOnce()
        assertEquals(1, allGuides.size)
        assertEquals("Batman", allGuides.first().name)
        val steps = db.collectionDao().getStepsForGuideOnce(allGuides.first().id)
        assertEquals(2, steps.size)
    }

    @Test
    fun renameGuide_persistsAndReflectsAcrossGuidesCollectionAndLibraryWithoutLosingProgress() = runBlocking {
        val series = sampleSeries()
        val issues = sampleIssues()
        val docUri1 = "content://book/batman_01.cbz"
        val docUri2 = "content://book/batman_02.cbz"

        val importResult = repository.importRemoteIssues(
            series = series,
            issues = issues,
            createGuide = true,
            matchesByIssueId = mapOf(
                "${series.externalId}-1" to docUri1,
                "${series.externalId}-2" to docUri2
            )
        )
        val guideId = importResult.createdGuideId!!
        val initialSteps = db.collectionDao().getStepsForGuideOnce(guideId)
        assertEquals(2, initialSteps.size)

        // Mark step 1 as read and step 2 as currently reading with page progress
        repository.toggleStepRead(initialSteps[0].id, markAsRead = true)
        db.collectionDao().markStepReadingStarted(docUri2, currentPage = 9, pageCount = 24, nowMs = 1_000L)

        // Rename guide
        val renamed = repository.renameGuide(guideId, "Batman Rebirth Complete")
        assertTrue(renamed)

        // 1. Verify Reading Guides tree reflects new name and preserves steps & progress
        val guides = repository.allGuides.first()
        val steps = repository.allGuideSteps.first()
        val comics = repository.allComics.first()
        val links = repository.allComicLinks.first()

        val (guidesTree, _) = ReadingGuidesViewModel.buildGuidesTree(
            guides = guides,
            steps = steps,
            stepsFilter = GuideStepsFilter.ALL
        )
        val guideNode = guidesTree.single().guides.single()
        assertEquals("Batman Rebirth Complete", guideNode.guide.name)
        assertEquals(2, guideNode.totalSteps)
        assertEquals(1, guideNode.readStepsCount)
        assertTrue(guideNode.allSteps[0].isRead)
        assertTrue(guideNode.allSteps[1].isReading)
        assertEquals(9, guideNode.allSteps[1].currentPage)
        assertEquals(24, guideNode.allSteps[1].pageCount)

        // 2. Verify Collection / Reading Tracker tree reflects new guide name and keeps comics
        val collectionTree = CollectionViewModel.buildCollectionTree(
            comics = comics,
            guides = guides,
            steps = steps,
            readFilter = CollectionReadFilter.ALL
        )
        val collectionGuideNode = collectionTree.single().guideNodes.single()
        assertEquals("Batman Rebirth Complete", collectionGuideNode.groupName)
        assertEquals(2, collectionGuideNode.totalCount)
        assertEquals(1, collectionGuideNode.readCount)

        // 3. Verify Library guide sections reflect new guide name and preserve linked books
        val localBook = ComicBookEntity(
            documentUri = docUri2,
            folderUri = "content://folder/dc",
            fileName = "Batman 02.cbz",
            title = "Batman 02",
            format = "CBZ",
            fileSizeBytes = 1024L,
            pageCount = 24,
            currentPage = 9
        )
        val sections = groupLibraryItemsByReadingGuides(
            items = listOf(LibraryDisplayItem.BookItem(localBook)),
            guides = guides,
            steps = steps,
            links = links
        )
        assertEquals(1, sections.size)
        assertEquals("DC Comics - Batman Rebirth Complete", sections.first().title)
        assertEquals(1, sections.first().items.size)
    }

    @Test
    fun exploreGuideChoiceDialog_displaysThreeOptionsAndHandlesSelectionCorrectly() {
        val series = sampleSeries()
        val issues = sampleIssues()
        val existingGuides = listOf(
            ReadingGuideEntity(id = 10L, name = "Chronological Batman", publisher = "DC Comics"),
            ReadingGuideEntity(id = 20L, name = "Rebirth Event", publisher = "DC Comics")
        )
        var capturedOption: GuideImportOption? = null

        composeRule.setContent {
            ProvideAppLocale(language = AppLanguage.ENGLISH) {
                PanelFlowTheme {
                    ExploreTabContent(
                        state = ExploreUiState(
                            selectedSeries = series,
                            remainingIssues = issues,
                            pendingGuidePrompt = PendingGuideCreationPrompt(series, issues),
                            showGuideChoiceDialog = true,
                            existingGuides = existingGuides
                        ),
                        onSourceChange = {},
                        onQueryChange = {},
                        onSearch = {},
                        onOpenSeriesDetail = {},
                        onCloseSeriesDetail = {},
                        onToggleIssueChecked = {},
                        onSelectAll = {},
                        onDeselectAll = {},
                        onImportFullSeries = {},
                        onImportSelected = {},
                        onConfirmGuideOption = { capturedOption = it },
                        onDismissGuidePrompt = {},
                        onOpenSettings = {},
                        onOpenCollection = {},
                        onOpenGuides = {},
                        onClearStatusMessage = {}
                    )
                }
            }
        }

        // All 3 options visible and confirm disabled initially (no silent default creation)
        composeRule.onNodeWithTag("guide_choice_create_new").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("guide_choice_existing").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("guide_choice_none").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("guide_choice_confirm_button").assertIsNotEnabled()

        // Selecting existing guide option reveals list, keeps confirm disabled until a guide is picked
        composeRule.onNodeWithTag("guide_choice_existing").performScrollTo().performClick()
        composeRule.onNodeWithTag("guide_choice_existing_item_20").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("guide_choice_confirm_button").assertIsNotEnabled()

        // Picking guide 20 enables confirm and returns AddToExisting(20L)
        composeRule.onNodeWithTag("guide_choice_existing_item_20").performScrollTo().performClick()
        composeRule.onNodeWithTag("guide_choice_confirm_button").assertIsEnabled()
        composeRule.onNodeWithTag("guide_choice_confirm_button").performClick()
        assertEquals(GuideImportOption.AddToExisting(20L), capturedOption)

        // Picking "Do not create a guide" returns None
        composeRule.onNodeWithTag("guide_choice_none").performScrollTo().performClick()
        composeRule.onNodeWithTag("guide_choice_confirm_button").performClick()
        assertEquals(GuideImportOption.None, capturedOption)

        // Picking "Create a new guide" returns CreateNew
        composeRule.onNodeWithTag("guide_choice_create_new").performScrollTo().performClick()
        composeRule.onNodeWithTag("guide_choice_confirm_button").performClick()
        assertEquals(GuideImportOption.CreateNew, capturedOption)
    }

    @Test
    fun readingGuidesScreen_renameGuideButtonOpensDialogWithCurrentNameAndSaves() {
        val guide = ReadingGuideEntity(id = 42L, name = "Original Guide", publisher = "DC Comics")
        var uiState by mutableStateOf(
            ReadingGuidesUiState(
                publisherTree = listOf(
                    ReadingGuidePublisherNode(
                        publisherKey = "dc comics",
                        publisherName = "DC Comics",
                        guides = listOf(
                            ReadingGuideNode(
                                guide = guide,
                                allSteps = emptyList<ReadingGuideStepEntity>(),
                                visibleSteps = emptyList(),
                                totalSteps = 0,
                                readStepsCount = 0,
                                isCompleted = false,
                                isExpanded = false,
                                showingReadStepsForGuide = false
                            )
                        ),
                        isExpanded = true
                    )
                ),
                totalGuidesCount = 1
            )
        )
        var savedId: Long? = null
        var savedName: String? = null

        composeRule.setContent {
            ProvideAppLocale(language = AppLanguage.ENGLISH) {
                PanelFlowTheme {
                    ReadingGuidesScreen(
                        state = uiState,
                        onBack = {},
                        onOpenCollection = {},
                        onStepsFilterChange = {},
                        onTogglePublisherExpanded = {},
                        onToggleGuideExpanded = {},
                        onExpandAll = {},
                        onCollapseAll = {},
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
                        onOpenRenameGuideDialog = { g -> uiState = uiState.copy(renamingGuide = g) },
                        onCloseRenameGuideDialog = { uiState = uiState.copy(renamingGuide = null) },
                        onRenameGuide = { id, newName ->
                            savedId = id
                            savedName = newName
                            uiState = uiState.copy(renamingGuide = null)
                        },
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
        val renameBounds = composeRule.onNodeWithTag("guide_rename_button").getUnclippedBoundsInRoot()
        val expandBounds = composeRule.onNodeWithTag("guide_expand_toggle_button").getUnclippedBoundsInRoot()
        val addStepBounds = composeRule.onNodeWithTag("guide_add_step_button").getUnclippedBoundsInRoot()
        val deleteBounds = composeRule.onNodeWithTag("guide_delete_button").getUnclippedBoundsInRoot()
        // Guide rename pencil moved down to bottom action row with Add (+) and Delete (trash), below top expand toggle
        assertTrue(renameBounds.top >= expandBounds.bottom - 2.dp)
        assertTrue(abs((renameBounds.top - addStepBounds.top).value) < 4f)
        assertTrue(abs((renameBounds.top - deleteBounds.top).value) < 4f)

        composeRule.onNodeWithTag("guide_rename_button").assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("rename_guide_name_input")
            .assertIsDisplayed()
            .assertTextContains("Original Guide")

        // Empty name refuses to save and displays inline warning
        composeRule.onNodeWithTag("rename_guide_name_input").performTextClearance()
        composeRule.onNodeWithTag("confirm_rename_guide_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("rename_guide_empty_error").assertIsDisplayed()
        assertNull(savedName)

        // Cancel leaves guide unchanged
        composeRule.onNodeWithTag("cancel_rename_guide_button").performClick()
        composeRule.waitForIdle()
        assertTrue(composeRule.onAllNodesWithTag("rename_guide_name_input").fetchSemanticsNodes().isEmpty())
        assertNull(savedName)

        // Re-open, type valid name, and save
        composeRule.onNodeWithTag("guide_rename_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("rename_guide_name_input").performTextClearance()
        composeRule.onNodeWithTag("rename_guide_name_input").performTextInput("Renamed Guide Order")
        composeRule.onNodeWithTag("confirm_rename_guide_button").assertIsEnabled().performClick()
        composeRule.waitForIdle()

        assertEquals(42L, savedId)
        assertEquals("Renamed Guide Order", savedName)
    }

    @Test
    fun readingGuidesScreen_renamePublisherButton_leftOfArrow_validatesEmptyCancelsAndSaves() {
        val guide = ReadingGuideEntity(id = 42L, name = "Original Guide", publisher = "DC Comics")
        var uiState by mutableStateOf(
            ReadingGuidesUiState(
                publisherTree = listOf(
                    ReadingGuidePublisherNode(
                        publisherKey = "dc comics",
                        publisherName = "DC Comics",
                        guides = listOf(
                            ReadingGuideNode(
                                guide = guide,
                                allSteps = emptyList<ReadingGuideStepEntity>(),
                                visibleSteps = emptyList(),
                                totalSteps = 0,
                                readStepsCount = 0,
                                isCompleted = false,
                                isExpanded = false,
                                showingReadStepsForGuide = false
                            )
                        ),
                        isExpanded = false
                    )
                ),
                totalGuidesCount = 1
            )
        )
        var savedTarget: RenamingPublisherTarget? = null
        var savedPublisher: String? = null

        composeRule.setContent {
            ProvideAppLocale(language = AppLanguage.ENGLISH) {
                PanelFlowTheme {
                    ReadingGuidesScreen(
                        state = uiState,
                        onBack = {},
                        onOpenCollection = {},
                        onStepsFilterChange = {},
                        onTogglePublisherExpanded = {},
                        onToggleGuideExpanded = {},
                        onExpandAll = {},
                        onCollapseAll = {},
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
                        onOpenRenamePublisherDialog = { pub ->
                            uiState = uiState.copy(
                                renamingPublisher = RenamingPublisherTarget(
                                    publisherKey = pub.publisherKey,
                                    currentName = pub.publisherName,
                                    isNoPublisher = pub.isNoPublisher
                                )
                            )
                        },
                        onCloseRenamePublisherDialog = { uiState = uiState.copy(renamingPublisher = null) },
                        onRenamePublisher = { target, newName ->
                            savedTarget = target
                            savedPublisher = newName
                            uiState = uiState.copy(renamingPublisher = null)
                        },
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
        val pubRenameBounds = composeRule.onNodeWithTag("publisher_rename_button").getUnclippedBoundsInRoot()
        val pubToggleBounds = composeRule.onNodeWithTag("guides_publisher_toggle_button").getUnclippedBoundsInRoot()
        assertTrue(pubRenameBounds.right <= pubToggleBounds.left + 1.dp)
        assertTrue(abs((pubRenameBounds.top - pubToggleBounds.top).value) < 4f)

        composeRule.onNodeWithTag("publisher_rename_button").assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("rename_publisher_name_input")
            .assertIsDisplayed()
            .assertTextContains("DC Comics")

        // Spaces-only name refuses to save and shows inline error
        composeRule.onNodeWithTag("rename_publisher_name_input").performTextClearance()
        composeRule.onNodeWithTag("rename_publisher_name_input").performTextInput("   ")
        composeRule.onNodeWithTag("confirm_rename_publisher_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("rename_publisher_empty_error").assertIsDisplayed()
        assertNull(savedPublisher)

        // Cancel closes without saving
        composeRule.onNodeWithTag("cancel_rename_publisher_button").performClick()
        composeRule.waitForIdle()
        assertTrue(composeRule.onAllNodesWithTag("rename_publisher_name_input").fetchSemanticsNodes().isEmpty())
        assertNull(savedPublisher)

        // Re-open, type valid publisher name, and save
        composeRule.onNodeWithTag("publisher_rename_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("rename_publisher_name_input").performTextClearance()
        composeRule.onNodeWithTag("rename_publisher_name_input").performTextInput("DC Universe")
        composeRule.onNodeWithTag("confirm_rename_publisher_button").assertIsEnabled().performClick()
        composeRule.waitForIdle()

        assertEquals("dc comics", savedTarget?.publisherKey)
        assertEquals("DC Universe", savedPublisher)
    }

    @Test
    fun renamePublisher_updatesGuidesTrackingAndLibraryWithoutLosingGuidesStepsLinksOrProgress() = runBlocking {
        val series = sampleSeries()
        val issues = sampleIssues()
        val docUri1 = "content://book/batman_01.cbz"
        val docUri2 = "content://book/batman_02.cbz"

        val importResult = repository.importRemoteIssues(
            series = series,
            issues = issues,
            createGuide = true,
            matchesByIssueId = mapOf(
                "${series.externalId}-1" to docUri1,
                "${series.externalId}-2" to docUri2
            )
        )
        val guideId = importResult.createdGuideId!!
        val initialSteps = db.collectionDao().getStepsForGuideOnce(guideId)
        assertEquals(2, initialSteps.size)

        // Mark step 1 as read and step 2 as reading with progress, plus an unlinked comic of same publisher
        repository.toggleStepRead(initialSteps[0].id, markAsRead = true)
        db.collectionDao().markStepReadingStarted(docUri2, currentPage = 11, pageCount = 28, nowMs = 2_000L)
        repository.addManualComic(
            title = "Superman Special",
            issueNumber = "1",
            publisher = "DC Comics",
            seriesName = "Superman",
            format = com.example.model.CollectionFormat.DIGITAL,
            status = com.example.model.CollectionStatus.LO_QUIERO,
            customCoverUrl = null
        )

        val renamed = repository.renamePublisher(
            oldPublisher = "DC Comics",
            isNoPublisher = false,
            newPublisher = "DC Universe"
        )
        assertTrue(renamed)

        val guides = repository.allGuides.first()
        val steps = repository.allGuideSteps.first()
        val comics = repository.allComics.first()
        val links = repository.allComicLinks.first()

        // 1. Guides reflects new publisher and keeps guide, steps, links, and progress
        val (guidesTree, _) = ReadingGuidesViewModel.buildGuidesTree(
            guides = guides,
            steps = steps,
            stepsFilter = GuideStepsFilter.ALL
        )
        assertEquals(1, guidesTree.size)
        val pubNode = guidesTree.single()
        assertEquals("DC Universe", pubNode.publisherName)
        val guideNode = pubNode.guides.single()
        assertEquals(2, guideNode.totalSteps)
        assertEquals(1, guideNode.readStepsCount)
        assertTrue(guideNode.allSteps[0].isRead)
        assertTrue(guideNode.allSteps[1].isReading)
        assertEquals(11, guideNode.allSteps[1].currentPage)
        assertEquals(28, guideNode.allSteps[1].pageCount)

        // 2. Tracking / Collection updates both guide-linked and unlinked comics to new publisher
        val collectionTree = CollectionViewModel.buildCollectionTree(
            comics = comics,
            guides = guides,
            steps = steps,
            readFilter = CollectionReadFilter.ALL
        )
        assertEquals(1, collectionTree.size)
        assertEquals("DC Universe", collectionTree.single().publisherName)
        assertEquals(3, collectionTree.single().totalComicsCount)

        // 3. Library hierarchy & guide sections reflect new publisher name and preserve linked books
        val localBook = ComicBookEntity(
            documentUri = docUri2,
            folderUri = "content://folder/dc",
            fileName = "Batman 02.cbz",
            title = "Batman 02",
            format = "CBZ",
            fileSizeBytes = 1024L,
            pageCount = 28,
            currentPage = 11
        )
        val hierarchy = groupLibraryItemsByPublisherAndGuide(
            filteredBooks = listOf(localBook),
            guides = guides,
            steps = steps,
            links = links
        )
        assertEquals(1, hierarchy.publisherGroups.size)
        assertEquals("DC Universe", hierarchy.publisherGroups.single().publisherName)
        assertEquals(1, hierarchy.publisherGroups.single().totalBooksCount)

        val legacySections = groupLibraryItemsByReadingGuides(
            items = listOf(LibraryDisplayItem.BookItem(localBook)),
            guides = guides,
            steps = steps,
            links = links
        )
        assertEquals("DC Universe - Batman", legacySections.single().title)
    }
}
