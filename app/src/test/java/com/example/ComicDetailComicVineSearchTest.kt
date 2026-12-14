package com.example

import android.app.Application
import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.local.ComicBookEntity
import com.example.data.local.EncryptedApiKeyStore
import com.example.data.local.ReadingGuideEntity
import com.example.data.remote.CatalogHttpExecutor
import com.example.data.remote.CatalogMetadataClient
import com.example.data.remote.ComicVineIssueSearchResult
import com.example.data.remote.HttpResponsePayload
import com.example.data.repository.CollectionRepository
import com.example.data.repository.LibraryRepository
import com.example.model.AppLanguage
import com.example.ui.detail.ComicDetailScreen
import com.example.ui.detail.ComicDetailUiState
import com.example.ui.detail.ComicDetailViewModel
import com.example.ui.explore.GuideImportOption
import com.example.ui.i18n.ProvideAppLocale
import com.example.ui.theme.PanelFlowTheme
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
class ComicDetailComicVineSearchTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var app: Application
    private lateinit var context: Context
    private lateinit var db: AppDatabase
    private lateinit var keyStore: EncryptedApiKeyStore
    private lateinit var libraryRepository: LibraryRepository

    @Before
    fun setup() {
        app = ApplicationProvider.getApplicationContext()
        context = app
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        keyStore = EncryptedApiKeyStore(context)
        keyStore.clearComicVineApiKey()
        libraryRepository = LibraryRepository(context)
    }

    @After
    fun tearDown() {
        keyStore.clearComicVineApiKey()
        db.close()
    }

    private fun fakeComicVineExecutor(): CatalogHttpExecutor = object : CatalogHttpExecutor {
        override fun get(url: String, headers: Map<String, String>): HttpResponsePayload {
            return when {
                url.contains("/search/") && url.contains("resources=volume") -> {
                    HttpResponsePayload(
                        code = 200,
                        body = """
                            {
                              "status_code": 1,
                              "error": "OK",
                              "results": [
                                {
                                  "id": 42721,
                                  "name": "Batman",
                                  "start_year": "2011",
                                  "count_of_issues": 52,
                                  "publisher": { "name": "DC Comics" },
                                  "deck": "The New 52 Batman series.",
                                  "image": { "medium_url": "https://img.example/batman2011.jpg" }
                                },
                                {
                                  "id": 91273,
                                  "name": "Batman",
                                  "start_year": "2016",
                                  "count_of_issues": 150,
                                  "publisher": { "name": "DC Comics" },
                                  "deck": "DC Rebirth Batman series.",
                                  "image": { "medium_url": "https://img.example/batman2016.jpg" }
                                }
                              ]
                            }
                        """.trimIndent()
                    )
                }

                url.contains("/issues/") -> {
                    HttpResponsePayload(
                        code = 200,
                        body = """
                            {
                              "status_code": 1,
                              "error": "OK",
                              "results": [
                                {
                                  "id": 293152,
                                  "issue_number": "1",
                                  "name": "Knife Trick",
                                  "cover_date": "2011-11-01",
                                  "deck": "Bruce Wayne faces the Court of Owls.",
                                  "volume": { "id": 42721, "name": "Batman" },
                                  "image": { "medium_url": "https://img.example/batman2011_1.jpg" }
                                },
                                {
                                  "id": 532578,
                                  "issue_number": "1",
                                  "name": "I Am Gotham, Part One",
                                  "cover_date": "2016-08-01",
                                  "deck": "Gotham and Gotham Girl arrive in Gotham City.",
                                  "volume": { "id": 91273, "name": "Batman" },
                                  "image": { "medium_url": "https://img.example/batman2016_1.jpg" }
                                }
                              ]
                            }
                        """.trimIndent()
                    )
                }

                else -> HttpResponsePayload(code = 404, body = "{}")
            }
        }

        override fun postJson(
            url: String,
            jsonBody: String,
            headers: Map<String, String>
        ): HttpResponsePayload = HttpResponsePayload(code = 404, body = "{}")
    }

    private fun localBook(uri: String, fileName: String): ComicBookEntity = ComicBookEntity(
        documentUri = uri,
        folderUri = "content://local/folder",
        title = fileName.substringBeforeLast('.'),
        fileName = fileName,
        format = "CBZ",
        fileSizeBytes = 4096L,
        pageCount = 24
    )

    private fun waitUntil(timeoutMs: Long = 3_000L, condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            if (condition()) return
            Thread.sleep(25)
        }
        assertTrue("Condition was not satisfied within ${timeoutMs}ms", condition())
    }

    @Test
    fun searchComicVineIssues_returnsDistinctYearsForSameNamedSeries() = runBlocking {
        val client = CatalogMetadataClient(fakeComicVineExecutor())
        val results = client.searchComicVineIssues(
            titleQuery = "Batman",
            issueNumberQuery = "1",
            comicVineApiKey = "test-api-key-1234"
        )

        assertEquals(2, results.size)
        // Newest year (2016) sorted first, then 2011
        assertEquals("Batman", results[0].seriesTitle)
        assertEquals("2016", results[0].seriesStartYear)
        assertEquals("1", results[0].issueNumber)
        assertEquals("I Am Gotham, Part One", results[0].issueTitle)
        assertEquals("DC Comics", results[0].publisher)
        assertTrue(results[0].description.orEmpty().contains("Gotham Girl"))

        assertEquals("Batman", results[1].seriesTitle)
        assertEquals("2011", results[1].seriesStartYear)
        assertEquals("1", results[1].issueNumber)
        assertEquals("Knife Trick", results[1].issueTitle)
    }

    @Test
    fun openComicVineSearch_checksApiKeyAndPrefillsTitleAndIssueNumber() = runBlocking {
        val docUri = "content://local/batman_001.cbz"
        db.libraryDao().upsertBooks(listOf(localBook(docUri, "Batman #001 (2016).cbz")))

        val collectionRepo = CollectionRepository(
            context,
            database = db,
            apiKeyStore = keyStore,
            metadataClient = CatalogMetadataClient(fakeComicVineExecutor())
        )
        val vm = ComicDetailViewModel(app, db, collectionRepo, libraryRepository)
        vm.loadComic(docUri, null, null)
        waitUntil { !vm.uiState.value.isLoading }

        assertFalse(vm.uiState.value.hasComicVineInfo)

        // Without API key -> shows missing key dialog
        vm.openComicVineSearch()
        waitUntil { vm.uiState.value.showMissingApiKeyDialog }
        assertFalse(vm.uiState.value.showComicVineSearchDialog)

        // Save API key -> opens search dialog pre-filled with parsed title & issue
        vm.dismissMissingApiKeyDialog()
        keyStore.saveComicVineApiKey("valid-key-9999")
        vm.openComicVineSearch()
        waitUntil { vm.uiState.value.showComicVineSearchDialog }
        assertFalse(vm.uiState.value.showMissingApiKeyDialog)
        assertEquals("Batman", vm.uiState.value.cvSearchTitleQuery)
        assertEquals("1", vm.uiState.value.cvSearchIssueQuery)
    }

    @Test
    fun confirmComicVineGuideOption_onlyInfo_linksMetadataWithoutCreatingOrModifyingGuides() = runBlocking {
        val docUri = "content://local/batman_2016_1.cbz"
        db.libraryDao().upsertBooks(listOf(localBook(docUri, "Batman 001.cbz")))
        val existingGuideId = db.collectionDao().insertGuide(
            ReadingGuideEntity(name = "My Existing Guide", publisher = "DC Comics", seriesName = "DC")
        )
        keyStore.saveComicVineApiKey("valid-key-9999")

        val collectionRepo = CollectionRepository(
            context,
            database = db,
            apiKeyStore = keyStore,
            metadataClient = CatalogMetadataClient(fakeComicVineExecutor())
        )
        val vm = ComicDetailViewModel(app, db, collectionRepo, libraryRepository)
        vm.loadComic(docUri, null, null)
        waitUntil { !vm.uiState.value.isLoading }

        vm.openComicVineSearch()
        waitUntil { vm.uiState.value.showComicVineSearchDialog }
        vm.searchComicVineIssues()
        waitUntil { vm.uiState.value.cvHasSearched && vm.uiState.value.cvSearchResults.size == 2 }

        val chosen = vm.uiState.value.cvSearchResults.first { it.seriesStartYear == "2016" }
        vm.selectComicVineSearchResult(chosen)
        waitUntil { vm.uiState.value.showComicVineGuideChoiceDialog }

        vm.confirmComicVineGuideOption(GuideImportOption.None)
        waitUntil { vm.uiState.value.hasComicVineInfo }

        // Detail screen now shows Comic Vine info & synopsis and hides the search button
        val state = vm.uiState.value
        assertTrue(state.isLinked)
        assertTrue(state.hasComicVineInfo)
        assertEquals("Batman", state.seriesName)
        assertEquals("1", state.issueNumber)
        assertEquals("2016", state.year)
        assertEquals("DC Comics", state.publisher)
        assertTrue(state.description.orEmpty().contains("Gotham Girl"))

        // Existing guide untouched, no new guide created
        val guides = db.collectionDao().getAllGuidesOnce()
        assertEquals(1, guides.size)
        assertEquals(existingGuideId, guides.first().id)
        assertTrue(db.collectionDao().getStepsForGuideOnce(existingGuideId).isEmpty())
    }

    @Test
    fun confirmComicVineGuideOption_addToExisting_and_createNew_workIndependentlyAcrossSameNamedSeries() = runBlocking {
        val doc2011 = "content://local/batman_2011_1.cbz"
        val doc2016 = "content://local/batman_2016_1.cbz"
        db.libraryDao().upsertBooks(
            listOf(
                localBook(doc2011, "Batman 2011 #1.cbz"),
                localBook(doc2016, "Batman 2016 #1.cbz")
            )
        )
        val existingGuideId = db.collectionDao().insertGuide(
            ReadingGuideEntity(name = "Gotham Reading Order", publisher = "DC Comics", seriesName = "Gotham")
        )
        keyStore.saveComicVineApiKey("valid-key-9999")

        val collectionRepo = CollectionRepository(
            context,
            database = db,
            apiKeyStore = keyStore,
            metadataClient = CatalogMetadataClient(fakeComicVineExecutor())
        )

        // 1. Link doc2011 to Batman (2011) #1 and ADD TO EXISTING guide
        val vm1 = ComicDetailViewModel(app, db, collectionRepo, libraryRepository)
        vm1.loadComic(doc2011, null, null)
        waitUntil { !vm1.uiState.value.isLoading }
        vm1.openComicVineSearch()
        waitUntil { vm1.uiState.value.showComicVineSearchDialog }
        vm1.onComicVineTitleQueryChange("Batman")
        vm1.onComicVineIssueQueryChange("1")
        vm1.searchComicVineIssues()
        waitUntil { vm1.uiState.value.cvHasSearched && vm1.uiState.value.cvSearchResults.size == 2 }

        val res2011 = vm1.uiState.value.cvSearchResults.first { it.seriesStartYear == "2011" }
        vm1.selectComicVineSearchResult(res2011)
        waitUntil { vm1.uiState.value.showComicVineGuideChoiceDialog }
        vm1.confirmComicVineGuideOption(GuideImportOption.AddToExisting(existingGuideId))
        waitUntil { vm1.uiState.value.hasComicVineInfo }

        assertEquals("2011", vm1.uiState.value.year)
        assertEquals(1, db.collectionDao().getAllGuidesOnce().size)
        val existingSteps = db.collectionDao().getStepsForGuideOnce(existingGuideId)
        assertEquals(1, existingSteps.size)
        assertEquals(doc2011, existingSteps.first().linkedDocumentUri)

        // 2. Link doc2016 to Batman (2016) #1 and CREATE NEW guide
        val vm2 = ComicDetailViewModel(app, db, collectionRepo, libraryRepository)
        vm2.loadComic(doc2016, null, null)
        waitUntil { !vm2.uiState.value.isLoading }
        vm2.openComicVineSearch()
        waitUntil { vm2.uiState.value.showComicVineSearchDialog }
        vm2.onComicVineTitleQueryChange("Batman")
        vm2.onComicVineIssueQueryChange("1")
        vm2.searchComicVineIssues()
        waitUntil { vm2.uiState.value.cvHasSearched && vm2.uiState.value.cvSearchResults.size == 2 }

        val res2016 = vm2.uiState.value.cvSearchResults.first { it.seriesStartYear == "2016" }
        vm2.selectComicVineSearchResult(res2016)
        waitUntil { vm2.uiState.value.showComicVineGuideChoiceDialog }
        vm2.confirmComicVineGuideOption(GuideImportOption.CreateNew)
        waitUntil { vm2.uiState.value.hasComicVineInfo }

        assertEquals("2016", vm2.uiState.value.year)
        val allGuides = db.collectionDao().getAllGuidesOnce()
        assertEquals(2, allGuides.size)
        val createdGuide = allGuides.firstOrNull { it.id != existingGuideId }
        assertNotNull(createdGuide)
        assertEquals("Batman", createdGuide!!.name)
        val newGuideSteps = db.collectionDao().getStepsForGuideOnce(createdGuide.id)
        assertEquals(1, newGuideSteps.size)
        assertEquals(doc2016, newGuideSteps.first().linkedDocumentUri)
    }

    @Test
    fun ui_showsSearchButtonOnlyWhenNoComicVineInfo() {
        var searchClicked = false
        composeRule.setContent {
            ProvideAppLocale(AppLanguage.ENGLISH) {
                PanelFlowTheme {
                    ComicDetailScreen(
                        state = ComicDetailUiState(
                            isLoading = false,
                            documentUri = "content://local/test.cbz",
                            fileName = "Batman #1.cbz",
                            canRead = true,
                            isLinked = false,
                            hasComicVineInfo = false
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
                        onOpenComicVineSearch = { searchClicked = true }
                    )
                }
            }
        }

        composeRule.onNodeWithTag("comic_detail_link_prompt_button")
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithTag("comic_detail_search_comic_vine_button")
            .performScrollTo()
            .assertIsDisplayed()
            .performClick()
        assertTrue(searchClicked)
    }

    @Test
    fun ui_hidesSearchButtonWhenComicVineInfoAlreadyPresent() {
        composeRule.setContent {
            ProvideAppLocale(AppLanguage.ENGLISH) {
                PanelFlowTheme {
                    ComicDetailScreen(
                        state = ComicDetailUiState(
                            isLoading = false,
                            documentUri = "content://local/test.cbz",
                            fileName = "Batman #1.cbz",
                            canRead = true,
                            isLinked = true,
                            hasComicVineInfo = true,
                            title = "I Am Gotham, Part One",
                            seriesName = "Batman",
                            issueNumber = "1",
                            year = "2016",
                            description = "Bruce Wayne meets Gotham and Gotham Girl."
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
                        onClearStatus = {}
                    )
                }
            }
        }

        composeRule.onNodeWithTag("comic_detail_synopsis").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("comic_detail_search_comic_vine_button").assertDoesNotExist()
    }

    @Test
    fun ui_missingApiKeyDialog_triggersOpenSettings() {
        var openedSettings = false
        var dismissed = false
        composeRule.setContent {
            ProvideAppLocale(AppLanguage.ENGLISH) {
                PanelFlowTheme {
                    ComicDetailScreen(
                        state = ComicDetailUiState(
                            isLoading = false,
                            documentUri = "content://local/test.cbz",
                            fileName = "Batman #1.cbz",
                            canRead = true,
                            showMissingApiKeyDialog = true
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
                        onOpenSettings = { openedSettings = true },
                        onDismissMissingApiKeyDialog = { dismissed = true }
                    )
                }
            }
        }

        composeRule.onNodeWithTag("comic_detail_go_settings_button")
            .assertIsDisplayed()
            .performClick()
        assertTrue(dismissed)
        assertTrue(openedSettings)
    }

    @Test
    fun ui_searchDialogDisplaysSeriesYearAndNumber_andEmitsSelectedResult() {
        val sampleResults = listOf(
            ComicVineIssueSearchResult(
                externalSeriesId = "91273",
                externalIssueId = "532578",
                seriesTitle = "Batman",
                seriesStartYear = "2016",
                publisher = "DC Comics",
                issueNumber = "1",
                issueTitle = "I Am Gotham, Part One",
                releaseDate = "2016-08-01",
                coverUrl = null,
                description = "Rebirth era."
            ),
            ComicVineIssueSearchResult(
                externalSeriesId = "42721",
                externalIssueId = "293152",
                seriesTitle = "Batman",
                seriesStartYear = "2011",
                publisher = "DC Comics",
                issueNumber = "1",
                issueTitle = "Knife Trick",
                releaseDate = "2011-11-01",
                coverUrl = null,
                description = "New 52 era."
            )
        )
        var pickedResult: ComicVineIssueSearchResult? = null

        composeRule.setContent {
            ProvideAppLocale(AppLanguage.ENGLISH) {
                PanelFlowTheme {
                    ComicDetailScreen(
                        state = ComicDetailUiState(
                            isLoading = false,
                            documentUri = "content://local/test.cbz",
                            fileName = "Batman #1.cbz",
                            canRead = true,
                            showComicVineSearchDialog = true,
                            cvSearchTitleQuery = "Batman",
                            cvSearchIssueQuery = "1",
                            cvHasSearched = true,
                            cvSearchResults = sampleResults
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
                        onSelectComicVineResult = { pickedResult = it }
                    )
                }
            }
        }

        composeRule.onNodeWithText("Year 2016").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Year 2011").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("cv_search_result_532578").performScrollTo().performClick()
        assertEquals("532578", pickedResult?.externalIssueId)
    }

    @Test
    fun ui_guideChoiceDialog_requiresExplicitSelectionAndExistingGuidePick() {
        val chosenIssue = ComicVineIssueSearchResult(
            externalSeriesId = "91273",
            externalIssueId = "532578",
            seriesTitle = "Batman",
            seriesStartYear = "2016",
            publisher = "DC Comics",
            issueNumber = "1",
            issueTitle = "I Am Gotham, Part One",
            releaseDate = "2016-08-01",
            coverUrl = null,
            description = "Rebirth era."
        )
        val guideA = ReadingGuideEntity(id = 7L, name = "DC Rebirth Guide", publisher = "DC Comics")
        var confirmedOption: GuideImportOption? = null

        composeRule.setContent {
            ProvideAppLocale(AppLanguage.ENGLISH) {
                PanelFlowTheme {
                    ComicDetailScreen(
                        state = ComicDetailUiState(
                            isLoading = false,
                            documentUri = "content://local/test.cbz",
                            fileName = "Batman #1.cbz",
                            canRead = true,
                            availableGuides = listOf(guideA),
                            pendingComicVineResult = chosenIssue,
                            showComicVineGuideChoiceDialog = true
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
                        onConfirmComicVineGuideOption = { confirmedOption = it }
                    )
                }
            }
        }

        // Initially disabled until user picks an option
        composeRule.onNodeWithTag("detail_guide_choice_confirm_button").assertIsNotEnabled()

        // Selecting "Add to existing" still keeps Confirm disabled until a guide is selected
        composeRule.onNodeWithTag("detail_guide_choice_existing").performClick()
        composeRule.onNodeWithTag("detail_guide_choice_confirm_button").assertIsNotEnabled()

        // Picking the guide enables Confirm
        composeRule.onNodeWithTag("detail_guide_choice_existing_item_7")
            .performScrollTo()
            .performClick()
        composeRule.onNodeWithTag("detail_guide_choice_confirm_button")
            .assertIsEnabled()
            .performClick()

        assertEquals(GuideImportOption.AddToExisting(7L), confirmedOption)
    }
}
