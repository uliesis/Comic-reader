package com.example

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.archive.ComicLinkProposal
import com.example.data.archive.ComicMatchingUtils
import com.example.data.archive.LocalSeriesSuggestion
import com.example.data.archive.MatchStatus
import com.example.data.local.AppDatabase
import com.example.data.local.ComicBookEntity
import com.example.data.local.EncryptedApiKeyStore
import com.example.data.local.ReadingGuideEntity
import com.example.data.remote.CatalogHttpExecutor
import com.example.data.remote.CatalogMetadataClient
import com.example.data.remote.HttpResponsePayload
import com.example.data.repository.CollectionRepository
import com.example.model.AppLanguage
import com.example.model.ExploreSource
import com.example.model.RemoteIssueItem
import com.example.model.RemoteSeriesSummary
import com.example.ui.dialogs.CatalogIdentifyStep
import com.example.ui.dialogs.CatalogIdentifyUiState
import com.example.ui.dialogs.CatalogMangaUpdatesApplyMode
import com.example.ui.dialogs.LinkMatchingPreviewDialog
import com.example.ui.dialogs.UnifiedCatalogIdentifyDialogs
import com.example.ui.explore.ExploreTabContent
import com.example.ui.explore.ExploreUiState
import com.example.ui.i18n.ProvideAppLocale
import com.example.ui.library.SeriesSelectionActionTopBar
import com.example.ui.theme.PanelFlowTheme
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
class UnifiedCatalogLinkingTest {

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

    private fun book(uri: String, title: String, manualSeries: String? = null): ComicBookEntity =
        ComicBookEntity(
            documentUri = uri,
            folderUri = "content://comics",
            fileName = "$title.cbz",
            title = title,
            format = "CBZ",
            fileSizeBytes = 1024L,
            pageCount = 24,
            manualSeriesName = manualSeries
        )

    @Test
    fun findBestLocalSeriesMatches_ranksExactAndFuzzyMatchesAndSupportsTomoSyntax() {
        val books = listOf(
            book("content://1", "Berserk Tomo 01", "Berserk"),
            book("content://2", "Berserk t02", "Berserk"),
            book("content://3", "Invincible #1", "Invincible"),
            book("content://4", "Spider-Man #1", "Spider-Man")
        )

        val suggestions = ComicMatchingUtils.findBestLocalSeriesMatches(
            remoteSeriesTitle = "Berserk",
            localSeriesNames = listOf("Invincible", "Berserk", "Spider-Man")
        )
        assertEquals("Berserk", suggestions.first().seriesName)
        assertTrue(suggestions.first().isStrongMatch)

        val remoteIssues = listOf(
            RemoteIssueItem(
                source = ExploreSource.MANGA_UPDATES,
                externalSeriesId = "mu-1",
                externalIssueId = "mu-1-ch-1",
                seriesTitle = "Berserk",
                publisher = "Hakusensha",
                issueNumber = "1",
                title = "Chapter 1",
                releaseDate = "1989",
                coverUrl = null
            ),
            RemoteIssueItem(
                source = ExploreSource.MANGA_UPDATES,
                externalSeriesId = "mu-1",
                externalIssueId = "mu-1-ch-2",
                seriesTitle = "Berserk",
                publisher = "Hakusensha",
                issueNumber = "2",
                title = "Chapter 2",
                releaseDate = "1989",
                coverUrl = null
            )
        )
        val proposals = ComicMatchingUtils.matchRemoteIssuesToLocalBooks(
            remoteIssues = remoteIssues,
            localBooksInSeries = books.subList(0, 2)
        )
        assertEquals("content://1", proposals[0].matchedBookUri)
        assertEquals("content://2", proposals[1].matchedBookUri)
    }

    @Test
    fun catalogMetadataClient_extractsMangaUpdatesVolumeCount() {
        val client = CatalogMetadataClient(
            object : CatalogHttpExecutor {
                override fun get(url: String, headers: Map<String, String>): HttpResponsePayload {
                    return HttpResponsePayload(
                        code = 200,
                        body = """
                            {
                              "series_id": 51234,
                              "title": "Dorohedoro",
                              "year": "2000",
                              "latest_chapter": 167,
                              "status": "23 Volumes (Complete)",
                              "description": "Caiman searches for his face.",
                              "publishers": [{"publisher_name": "Shogakukan"}],
                              "image": {"url": {"original": "https://cdn.example/dorohedoro.jpg"}}
                            }
                        """.trimIndent()
                    )
                }

                override fun postJson(url: String, jsonBody: String, headers: Map<String, String>): HttpResponsePayload {
                    return HttpResponsePayload(
                        code = 200,
                        body = """
                            {
                              "results": [
                                {
                                  "record": {
                                    "series_id": 51234,
                                    "title": "Dorohedoro",
                                    "year": "2000",
                                    "latest_chapter": 167,
                                    "status": "23 Volumes (Complete)",
                                    "publishers": [{"publisher_name": "Shogakukan"}],
                                    "image": {"url": {"original": "https://cdn.example/dorohedoro.jpg"}}
                                  }
                                }
                              ]
                            }
                        """.trimIndent()
                    )
                }
            }
        )

        val searchResults = client.searchMangaUpdates("Dorohedoro")
        assertEquals(1, searchResults.size)
        assertEquals(23, searchResults.first().volumeCount)
        assertEquals(167, searchResults.first().issueCount)

        val detail = client.fetchMangaUpdatesSeriesDetail(searchResults.first())
        assertEquals(23, detail.series.volumeCount)
        assertEquals(167, detail.issues.size)
    }

    @Test
    fun repository_applySeriesMetadataToLocalBooks_appliesCoverWithoutPhantomChapters() = runBlocking {
        val b1 = book("content://manga/1", "Vinland Saga Tomo 01")
        val b2 = book("content://manga/2", "Vinland Saga Tomo 02")
        val muSeries = RemoteSeriesSummary(
            source = ExploreSource.MANGA_UPDATES,
            externalId = "mu-99",
            title = "Vinland Saga",
            publisher = "Kodansha",
            startYear = "2005",
            issueCount = 210,
            volumeCount = 27,
            coverUrl = "https://cdn.example/vinland.jpg",
            description = "Thorfinn's journey."
        )

        val result = repository.applySeriesMetadataToLocalBooks(
            series = muSeries,
            books = listOf(b1, b2),
            createNewGuide = false,
            existingGuideId = null
        )
        assertEquals(2, result.importedCount)
        assertEquals(2, result.linkedCount)

        val dao = db.collectionDao()
        val storedComics = dao.getAllComicsOnce()
        assertEquals(2, storedComics.size)
        assertTrue(storedComics.all { it.coverUrl == "https://cdn.example/vinland.jpg" })
        assertTrue(storedComics.all { it.source == ExploreSource.MANGA_UPDATES.name })
        assertEquals("1", storedComics[0].issueNumber)
        assertEquals("2", storedComics[1].issueNumber)

        val storedLinks = dao.getAllComicLinksOnce()
        assertEquals(2, storedLinks.size)
        assertTrue(storedLinks.all { it.source == ExploreSource.MANGA_UPDATES.name })
        assertTrue(dao.getAllGuidesOnce().isEmpty())
    }

    @Test
    fun repository_identifySingleLocalBook_reidentifiesWithoutDroppingExistingGuideStep() = runBlocking {
        val dao = db.collectionDao()
        val guideId = dao.insertGuide(ReadingGuideEntity(name = "My Batman Guide", publisher = "DC"))
        val initialSeries = RemoteSeriesSummary(
            source = ExploreSource.COMIC_VINE,
            externalId = "cv-s1",
            title = "Old Series",
            publisher = "DC Comics",
            startYear = "2011",
            issueCount = 1,
            coverUrl = "https://cdn.example/old.jpg"
        )
        val initialIssue = RemoteIssueItem(
            source = ExploreSource.COMIC_VINE,
            externalSeriesId = "cv-s1",
            externalIssueId = "cv-old-1",
            seriesTitle = "Old Series",
            publisher = "DC Comics",
            issueNumber = "1",
            title = "Old Issue",
            releaseDate = "2011-01-01",
            coverUrl = "https://cdn.example/old.jpg"
        )
        val b = book("content://batman/1", "Batman #1")

        // First identification creating/linking into guide step
        repository.identifySingleLocalBook(
            book = b,
            series = initialSeries,
            issue = initialIssue,
            createNewGuide = false,
            existingGuideId = guideId,
            preserveExistingGuide = true
        )
        val stepBefore = dao.getStepsForGuideOnce(guideId).single()
        assertEquals("https://cdn.example/old.jpg", stepBefore.coverUrl)

        // Second identification: user switches to MangaUpdates/new cover and picks "Save metadata only"
        val newSeries = RemoteSeriesSummary(
            source = ExploreSource.MANGA_UPDATES,
            externalId = "mu-s2",
            title = "Batman Manga",
            publisher = "Kodansha",
            startYear = "2020",
            issueCount = 1,
            coverUrl = "https://cdn.example/new.jpg",
            description = "New synopsis"
        )
        val newIssue = RemoteIssueItem(
            source = ExploreSource.MANGA_UPDATES,
            externalSeriesId = "mu-s2",
            externalIssueId = "mu-new-1",
            seriesTitle = "Batman Manga",
            publisher = "Kodansha",
            issueNumber = "1",
            title = "Chapter 1",
            releaseDate = "2020-01-01",
            coverUrl = "https://cdn.example/new.jpg",
            description = "Updated"
        )
        repository.identifySingleLocalBook(
            book = b,
            series = newSeries,
            issue = newIssue,
            createNewGuide = false,
            existingGuideId = null,
            preserveExistingGuide = true
        )

        // Guide step is still intact and updated with the new metadata & cover
        val stepsAfter = dao.getStepsForGuideOnce(guideId)
        assertEquals(1, stepsAfter.size)
        assertEquals(stepBefore.id, stepsAfter.single().id)
        assertEquals("https://cdn.example/new.jpg", stepsAfter.single().coverUrl)
        assertEquals("Batman Manga", stepsAfter.single().seriesName)

        // Old collection comic row no longer holds stale link
        val oldComic = dao.findComicByExternalId(ExploreSource.COMIC_VINE.name, "cv-s1", "cv-old-1")
        assertNull(oldComic?.linkedDocumentUri)

        val link = dao.getComicLinkByDocumentUri("content://batman/1")
        assertNotNull(link)
        assertEquals(ExploreSource.MANGA_UPDATES.name, link?.source)
        assertEquals(guideId, link?.guideId)
    }

    @Test
    fun unifiedCatalogDialog_showsMissingKeyFallbackToMangaUpdates_andModeChoice() {
        var switchedSource: ExploreSource? = null
        var chosenMode: CatalogMangaUpdatesApplyMode? = null

        val series = RemoteSeriesSummary(
            source = ExploreSource.MANGA_UPDATES,
            externalId = "mu-1",
            title = "Akira",
            publisher = "Kodansha",
            startYear = "1982",
            issueCount = 120,
            coverUrl = null,
            volumeCount = 6
        )

        var currentStep by mutableStateOf(CatalogIdentifyStep.SEARCH)
        composeRule.setContent {
            PanelFlowTheme {
                ProvideAppLocale(language = AppLanguage.ENGLISH) {
                    UnifiedCatalogIdentifyDialogs(
                        state = CatalogIdentifyUiState(
                            isVisible = true,
                            targetBooks = listOf(book("content://1", "Akira v01")),
                            selectedSource = ExploreSource.COMIC_VINE,
                            hasComicVineKey = false,
                            step = currentStep,
                            selectedSeries = series
                        ),
                        eInkMode = false,
                        onSourceChange = { switchedSource = it },
                        onTitleQueryChange = {},
                        onIssueQueryChange = {},
                        onSearch = {},
                        onSelectCvIssue = {},
                        onSelectSeries = {},
                        onChooseMangaUpdatesMode = { chosenMode = it },
                        onChapterFilterQueryChange = {},
                        onSelectMuChapter = {},
                        onConfirmMatches = {},
                        onConfirmGuideOption = {},
                        onBackStep = {},
                        onOpenSettings = {},
                        onDismiss = {}
                    )
                }
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("catalog_switch_to_mu_button").performScrollTo().assertIsDisplayed().performClick()
        assertEquals(ExploreSource.MANGA_UPDATES, switchedSource)

        currentStep = CatalogIdentifyStep.MANGA_UPDATES_MODE
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("catalog_mu_mode_series_card").performScrollTo().assertIsDisplayed().performClick()
        assertEquals(CatalogMangaUpdatesApplyMode.SERIES_AND_COVER, chosenMode)
    }

    @Test
    fun linkMatchingPreviewDialog_filtersMatchedAndPending_andSupportsBack() {
        val b1 = book("content://1", "Batman #1")
        val b2 = book("content://2", "Batman #2")
        val i1 = RemoteIssueItem(ExploreSource.COMIC_VINE, "s1", "i1", "Batman", "DC", "1", "Issue 1", "", null)
        val i2 = RemoteIssueItem(ExploreSource.COMIC_VINE, "s1", "i2", "Batman", "DC", "2", "Issue 2", "", null)
        var confirmed: Map<String, String>? = null
        var backCalled = false

        composeRule.setContent {
            PanelFlowTheme {
                ProvideAppLocale(language = AppLanguage.ENGLISH) {
                    LinkMatchingPreviewDialog(
                        proposals = listOf(
                            ComicLinkProposal(
                                remoteIssue = i1,
                                status = MatchStatus.MATCHED,
                                matchedBookUri = b1.documentUri,
                                candidateBookUris = listOf(b1.documentUri),
                                matchLevel = 1
                            ),
                            ComicLinkProposal(
                                remoteIssue = i2,
                                status = MatchStatus.UNMATCHED,
                                matchedBookUri = null,
                                candidateBookUris = emptyList(),
                                matchLevel = 0
                            )
                        ),
                        availableBooks = listOf(b1, b2),
                        showCreateGuideOption = false,
                        confirmButtonLabel = "Continue",
                        onBack = { backCalled = true },
                        onDismiss = {},
                        onConfirm = { matches, _ -> confirmed = matches }
                    )
                }
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("proposal_checkbox_i1").assertIsDisplayed()
        composeRule.onNodeWithTag("proposal_checkbox_i2").assertIsDisplayed()

        // Filter to Pending -> only i2 visible
        composeRule.onNodeWithTag("link_preview_filter_attention").performClick()
        composeRule.waitForIdle()
        assertTrue(composeRule.onAllNodesWithTag("proposal_checkbox_i1").fetchSemanticsNodes().isEmpty())
        composeRule.onNodeWithTag("proposal_checkbox_i2").assertIsDisplayed()

        // Filter to Matched -> only i1 visible
        composeRule.onNodeWithTag("link_preview_filter_matched").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("proposal_checkbox_i1").assertIsDisplayed()
        assertTrue(composeRule.onAllNodesWithTag("proposal_checkbox_i2").fetchSemanticsNodes().isEmpty())

        composeRule.onNodeWithTag("link_preview_back_button").performClick()
        assertTrue(backCalled)

        composeRule.onNodeWithTag("link_preview_confirm_button").performClick()
        assertEquals(mapOf("i1" to "content://1"), confirmed)
    }

    @Test
    fun exploreWizardLocalSeriesDialog_showsAutoMatchAndFilterAndSkip() {
        var selectedSeries: String? = null
        var skipped = false

        composeRule.setContent {
            PanelFlowTheme {
                ProvideAppLocale(language = AppLanguage.ENGLISH) {
                    ExploreTabContent(
                        state = ExploreUiState(
                            showPickSeriesPrompt = true,
                            selectedSeries = RemoteSeriesSummary(
                                source = ExploreSource.MANGA_UPDATES,
                                externalId = "mu-7",
                                title = "Akira",
                                publisher = "Kodansha",
                                startYear = "1982",
                                issueCount = 120,
                                coverUrl = null
                            ),
                            localSeriesSuggestions = listOf(
                                LocalSeriesSuggestion("Akira (Tomo)", 95, true),
                                LocalSeriesSuggestion("Batman", 10, false),
                                LocalSeriesSuggestion("Berserk", 5, false),
                                LocalSeriesSuggestion("Dorohedoro", 5, false),
                                LocalSeriesSuggestion("Watchmen", 5, false)
                            ),
                            localSeriesBookCounts = mapOf(
                                "Akira (Tomo)" to 6,
                                "Batman" to 4,
                                "Berserk" to 3,
                                "Dorohedoro" to 2,
                                "Watchmen" to 1
                            ),
                            localLibrarySeries = listOf("Akira (Tomo)", "Batman", "Berserk", "Dorohedoro", "Watchmen")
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
                        onSelectSeriesForMatching = { selectedSeries = it },
                        onContinueWithoutFiles = { skipped = true },
                        onDismissGuidePrompt = {},
                        onOpenSettings = {},
                        onOpenCollection = {},
                        onOpenGuides = {},
                        onClearStatusMessage = {}
                    )
                }
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("explore_best_match_card").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("explore_local_series_filter_input").performScrollTo().performTextInput("Bat")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("pick_series_Batman").performScrollTo().assertIsDisplayed().performClick()
        assertEquals("Batman", selectedSeries)

        composeRule.onNodeWithTag("explore_skip_local_files_button").performScrollTo().performClick()
        assertTrue(skipped)
    }

    @Test
    fun seriesSelectionActionBar_gatesIdentifyActionToSingleSeries() {
        var identifyClicked = false
        composeRule.setContent {
            PanelFlowTheme {
                ProvideAppLocale(language = AppLanguage.ENGLISH) {
                    SeriesSelectionActionTopBar(
                        selectedCount = 1,
                        allVisibleSelected = false,
                        showIdentifyAction = true,
                        onIdentifySelectedSeries = { identifyClicked = true },
                        onSelectAll = {},
                        onMarkAsManga = {},
                        onMarkAsComic = {},
                        onDeleteSelected = {},
                        onCancel = {}
                    )
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("series_selection_identify_button").assertIsEnabled().performClick()
        assertTrue(identifyClicked)
    }
}
