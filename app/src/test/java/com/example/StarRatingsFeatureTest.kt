package com.example

import android.app.Application
import android.database.sqlite.SQLiteDatabase
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToKey
import androidx.room.Room
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.example.data.library.PublisherRatingSummary
import com.example.data.library.RatedComicItem
import com.example.data.library.RatingsStatsSummary
import com.example.data.library.ReadingStatsCalculator
import com.example.data.library.StatsPeriodTab
import com.example.data.local.AppDatabase
import com.example.data.local.CollectionComicEntity
import com.example.data.local.ComicBookEntity
import com.example.data.local.ReadingGuideEntity
import com.example.data.local.ReadingGuideStepEntity
import com.example.data.repository.CollectionRepository
import com.example.data.sync.BackupComicRecord
import com.example.data.sync.BackupSyncRepository
import com.example.data.sync.SingleComicSyncPayload
import com.example.data.sync.SyncBackupJsonCodec
import com.example.model.AppLanguage
import com.example.ui.detail.ComicDetailScreen
import com.example.ui.detail.ComicDetailUiState
import com.example.ui.i18n.LocalAppLanguage
import com.example.ui.stats.ReadingStatsScreen
import com.example.ui.stats.ReadingStatsUiState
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
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class StarRatingsFeatureTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var app: Application
    private lateinit var db: AppDatabase
    private lateinit var collectionRepository: CollectionRepository

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(app, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        collectionRepository = CollectionRepository(context = app, database = db)
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun `migration 11 to 12 adds rating column with default 0`() {
        val dbFile = File(app.cacheDir, "test_migration_11_12.db")
        if (dbFile.exists()) dbFile.delete()

        val rawDb = SQLiteDatabase.openOrCreateDatabase(dbFile, null)
        rawDb.execSQL(
            """
            CREATE TABLE reading_guide_steps (
                id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                guideId INTEGER NOT NULL,
                sortOrder INTEGER NOT NULL,
                title TEXT NOT NULL
            )
            """.trimIndent()
        )
        rawDb.execSQL("INSERT INTO reading_guide_steps (guideId, sortOrder, title) VALUES (1, 0, 'Batman #1')")
        rawDb.close()

        val config = androidx.sqlite.db.SupportSQLiteOpenHelper.Configuration.builder(app)
            .name(dbFile.absolutePath)
            .callback(object : androidx.sqlite.db.SupportSQLiteOpenHelper.Callback(12) {
                override fun onCreate(db: androidx.sqlite.db.SupportSQLiteDatabase) = Unit
                override fun onUpgrade(db: androidx.sqlite.db.SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
            })
            .build()
        val helper = FrameworkSQLiteOpenHelperFactory().create(config)
        val supportDb = helper.writableDatabase
        AppDatabase.MIGRATION_11_12.migrate(supportDb)

        supportDb.query("SELECT rating FROM reading_guide_steps WHERE title = 'Batman #1'").use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals(0, cursor.getInt(0))
        }
        helper.close()
        dbFile.delete()
    }

    @Test
    fun `rating unlinked comic creates guide step link and survives file and collection deletion`(): Unit = runBlocking {
        val docUri = "content://comics/batman_01.cbz"
        db.libraryDao().upsertBook(
            ComicBookEntity(
                documentUri = docUri,
                folderUri = "content://folder/comics",
                title = "Batman 01",
                fileName = "Batman 01.cbz",
                format = "CBZ",
                fileSizeBytes = 1024L,
                pageCount = 24,
                currentPage = 10,
                lastReadAt = 1000L
            )
        )

        // Rate unlinked comic -> creates guide ("Batman"), step, and comic_link
        val res1 = collectionRepository.setRatingForComic(
            stepId = null,
            documentUri = docUri,
            collectionComicId = null,
            fallbackTitle = "Batman 01",
            fallbackSeriesName = null,
            fallbackIssueNumber = null,
            fallbackPublisher = "DC Comics",
            fallbackCoverUrl = null,
            rating = 4,
            nowMs = 5000L
        )
        assertNotNull(res1.guideId)
        assertNotNull(res1.stepId)
        assertEquals(4, res1.rating)

        val guides = db.collectionDao().getAllGuidesOnce()
        assertEquals(1, guides.size)
        assertEquals("Batman", guides.first().name)

        val link = db.collectionDao().getComicLinkByDocumentUri(docUri)
        assertNotNull(link)
        assertEquals(res1.stepId, link?.guideStepId)

        // Subsequent tap updates same step (no duplicate steps created)
        val res2 = collectionRepository.setRatingForComic(
            stepId = res1.stepId,
            documentUri = docUri,
            collectionComicId = null,
            fallbackTitle = "Batman 01",
            fallbackSeriesName = null,
            fallbackIssueNumber = null,
            fallbackPublisher = "DC Comics",
            fallbackCoverUrl = null,
            rating = 5,
            nowMs = 6000L
        )
        assertEquals(res1.stepId, res2.stepId)
        assertEquals(1, db.collectionDao().getAllGuideStepsOnce().size)
        assertEquals(5, db.collectionDao().getStepById(res1.stepId!!)?.rating)

        // Link a collection comic and then delete both file and collection comic
        val colId = db.collectionDao().insertComic(
            CollectionComicEntity(
                title = "Batman",
                issueNumber = "1",
                publisher = "DC Comics",
                seriesName = "Batman",
                linkedDocumentUri = docUri
            )
        )
        val stepId = requireNotNull(res1.stepId)
        db.collectionDao().linkStepToComic(stepId, colId, 6500L)

        // File deleted
        db.libraryDao().deleteBook(docUri)
        db.collectionDao().handleFileDeletion(docUri, 7000L)
        val stepAfterFileDelete = db.collectionDao().getStepById(stepId)
        assertNotNull(stepAfterFileDelete)
        assertTrue(stepAfterFileDelete!!.linkedFileMissing)
        assertEquals(5, stepAfterFileDelete.rating)

        // Collection comic deleted -> step & rating still survive!
        db.collectionDao().deleteComicAndUnlinkSteps(colId)
        val stepAfterColDelete = db.collectionDao().getStepById(stepId)
        assertNotNull(stepAfterColDelete)
        assertEquals(5, stepAfterColDelete!!.rating)
        assertEquals("Batman 01", stepAfterColDelete.title)
    }

    @Test
    fun `single comic nearby payload serializes rating and merges by lastReadAt`(): Unit = runBlocking {
        val docUri = "content://comics/spiderman_01.cbz"
        val book = ComicBookEntity(
            documentUri = docUri,
            folderUri = "content://folder/comics",
            title = "Spider-Man #1",
            fileName = "Spider-Man 01.cbz",
            format = "CBZ",
            fileSizeBytes = 2048L,
            pageCount = 30,
            currentPage = 15,
            lastReadAt = 2000L
        )
        db.libraryDao().upsertBook(book)
        val guideId = db.collectionDao().insertGuide(
            ReadingGuideEntity(name = "Spider-Man", publisher = "Marvel", seriesName = "Spider-Man")
        )
        val stepId = db.collectionDao().insertStep(
            ReadingGuideStepEntity(
                guideId = guideId,
                sortOrder = 0,
                linkedDocumentUri = docUri,
                title = "Spider-Man #1",
                publisher = "Marvel",
                seriesName = "Spider-Man",
                rating = 3,
                updatedAt = 2000L
            )
        )
        db.collectionDao().saveComicLinkTransaction(
            documentUri = docUri,
            guideStepId = stepId,
            collectionComicId = null,
            guideId = guideId,
            source = "",
            externalSeriesId = "",
            externalIssueId = "",
            issueNumber = "1",
            year = "",
            normalizedTitle = "spider-man",
            nowMs = 2000L
        )

        // 1. JSON encode/decode preserves rating, and legacy JSON without rating defaults to 0
        val payloadNewer = SingleComicSyncPayload(
            sentAtMs = 5000L,
            isDeltaOnly = true,
            fileName = book.fileName,
            fileSizeBytes = book.fileSizeBytes,
            format = "CBZ",
            progressPercent = 80,
            isFinished = false,
            book = BackupComicRecord(
                fileName = book.fileName,
                fileSizeBytes = book.fileSizeBytes,
                title = book.title,
                format = book.format,
                pageCount = 30,
                currentPage = 24,
                currentPanelIndex = 0,
                readingMode = book.readingMode,
                comicType = book.comicType,
                lastReadAt = 5000L,
                addedAt = 1000L,
                manualSeriesName = null,
                seriesExcluded = false,
                scanPreset = book.scanPreset,
                scanContrast = book.scanContrast,
                customPanels = emptyList()
            ),
            collectionComic = null,
            guide = null,
            targetStepSortOrder = 0,
            comicLink = null,
            rating = 5
        )
        val encoded = SyncBackupJsonCodec.encodeSingleComic(payloadNewer)
        val decoded = SyncBackupJsonCodec.decodeSingleComic(encoded)
        assertEquals(5, decoded.rating)

        val legacyJson = encoded.replace("\"rating\":5", "\"legacyFlag\":true")
        assertEquals(0, SyncBackupJsonCodec.decodeSingleComic(legacyJson).rating)

        // 2. Older incoming lastReadAt does NOT overwrite local rating (3)
        val syncRepo = BackupSyncRepository(context = app, database = db)
        val olderPayload = payloadNewer.copy(
            book = payloadNewer.book.copy(lastReadAt = 1000L, currentPage = 5),
            rating = 1
        )
        val olderFile = File(app.cacheDir, "sync_older.json").apply {
            writeText(SyncBackupJsonCodec.encodeSingleComic(olderPayload))
        }
        syncRepo.importSingleComicPackage(olderFile, null, null, null, null)
        assertEquals(3, db.collectionDao().getStepById(stepId)?.rating)
        olderFile.delete()

        // 3. Newer incoming lastReadAt DOES update rating to 5
        val newerFile = File(app.cacheDir, "sync_newer.json").apply {
            writeText(encoded)
        }
        syncRepo.importSingleComicPackage(newerFile, null, null, null, null)
        assertEquals(5, db.collectionDao().getStepById(stepId)?.rating)
        newerFile.delete()
    }

    @Test
    fun `computeRatingsSummary excludes unrated, limits last rated to 5, and sorts publishers descending`() {
        val guides = listOf(
            ReadingGuideEntity(id = 1L, name = "Spider-Man", publisher = "Marvel"),
            ReadingGuideEntity(id = 2L, name = "Batman", publisher = "DC"),
            ReadingGuideEntity(id = 3L, name = "Saga", publisher = "Image")
        )
        val steps = listOf(
            // Unrated (rating = 0) -> MUST be excluded from everything!
            ReadingGuideStepEntity(id = 10L, guideId = 3L, sortOrder = 0, title = "Saga #1", publisher = "Image", rating = 0, updatedAt = 9999L),
            // 6 rated steps to test Last rated limit = 5 and publisher averages
            ReadingGuideStepEntity(id = 1L, guideId = 1L, sortOrder = 0, title = "Spider-Man #1", publisher = "Marvel", rating = 5, updatedAt = 100L),
            ReadingGuideStepEntity(id = 2L, guideId = 1L, sortOrder = 1, title = "Spider-Man #2", publisher = "Marvel", rating = 4, updatedAt = 200L),
            ReadingGuideStepEntity(id = 3L, guideId = 2L, sortOrder = 0, title = "Batman #1", publisher = "DC", rating = 4, updatedAt = 300L),
            ReadingGuideStepEntity(id = 4L, guideId = 2L, sortOrder = 1, title = "Batman #2", publisher = "DC", rating = 3, updatedAt = 400L),
            ReadingGuideStepEntity(id = 5L, guideId = 1L, sortOrder = 2, title = "Spider-Man #3", publisher = "Marvel", rating = 5, updatedAt = 500L),
            ReadingGuideStepEntity(id = 6L, guideId = 2L, sortOrder = 2, title = "Batman #3", publisher = "DC", rating = 5, updatedAt = 600L)
        )

        val summary = ReadingStatsCalculator.computeRatingsSummary(steps, guides, emptyList())
        assertEquals(6, summary.ratedCount)
        // Sum = 5+4+4+3+5+5 = 26 -> 26/6 = 4.333...
        assertEquals(26.0 / 6.0, summary.averageRating, 0.001)
        assertEquals(3, summary.distribution[5])
        assertEquals(2, summary.distribution[4])
        assertEquals(1, summary.distribution[3])
        assertEquals(0, summary.distribution[2])
        assertEquals(0, summary.distribution[1])

        // Last rated: top 5 by updatedAt desc -> IDs 6, 5, 4, 3, 2 (excludes ID 1 and unrated ID 10)
        assertEquals(listOf(6L, 5L, 4L, 3L, 2L), summary.lastRated.map { it.stepId })

        // Publisher averages: Marvel (14/3 = 4.666) > DC (12/3 = 4.0); Image has 0 rated so omitted!
        assertEquals(2, summary.publisherAverages.size)
        assertEquals("Marvel", summary.publisherAverages[0].publisher)
        assertEquals(14.0 / 3.0, summary.publisherAverages[0].averageRating, 0.001)
        assertEquals(3, summary.publisherAverages[0].ratedComicsCount)
        assertEquals("DC", summary.publisherAverages[1].publisher)
        assertEquals(4.0, summary.publisherAverages[1].averageRating, 0.001)
        assertEquals(3, summary.publisherAverages[1].ratedComicsCount)
    }

    @Test
    fun `comic detail screen renders 5 touchable stars and toggles rating to 0 on repeat tap`() {
        var rating by mutableIntStateOf(4)

        composeRule.setContent {
            CompositionLocalProvider(LocalAppLanguage provides AppLanguage.ENGLISH) {
                PanelFlowTheme {
                    ComicDetailScreen(
                        state = ComicDetailUiState(
                            isLoading = false,
                            documentUri = "content://comics/louis.epub",
                            fileName = "louis.epub",
                            canRead = true,
                            rating = rating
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
                        onRateComic = { tapped ->
                            rating = if (rating == tapped) 0 else tapped
                        }
                    )
                }
            }
        }

        composeRule.onNodeWithTag("comic_detail_rating_stars").assertIsDisplayed()
        composeRule.onNodeWithText("Your rating 4 of 5").assertIsDisplayed()

        // Tap star 4 again -> clears rating to 0
        composeRule.onNodeWithTag("comic_detail_star_4").performClick()
        assertEquals(0, rating)
        composeRule.onNodeWithText("Your rating 0 of 5").assertIsDisplayed()

        // Tap star 5 -> sets rating to 5
        composeRule.onNodeWithTag("comic_detail_star_5").performClick()
        assertEquals(5, rating)
        composeRule.onNodeWithText("Your rating 5 of 5").assertIsDisplayed()
    }

    @Test
    fun `stats dropdown has 4 options and Ratings view replaces reading stats with ratings cards`() {
        var selectedPeriod by mutableStateOf(StatsPeriodTab.DAY)
        var openedGuideId: Long? = null

        val ratingsSummary = RatingsStatsSummary(
            ratedCount = 24,
            averageRating = 4.2,
            distribution = mapOf(5 to 12, 4 to 8, 3 to 3, 2 to 1, 1 to 0),
            lastRated = listOf(
                RatedComicItem(
                    stepId = 101L,
                    guideId = 77L,
                    title = "Louis XIV",
                    issueNumber = "",
                    publisher = "Marvel",
                    rating = 5,
                    updatedAt = 2000L,
                    coverUrl = null,
                    localCoverPath = null,
                    linkedFileMissing = true
                ),
                RatedComicItem(
                    stepId = 102L,
                    guideId = 88L,
                    title = "Batman Year One",
                    issueNumber = "",
                    publisher = "DC",
                    rating = 5,
                    updatedAt = 1000L,
                    coverUrl = null,
                    localCoverPath = null,
                    linkedFileMissing = false
                )
            ),
            publisherAverages = listOf(
                PublisherRatingSummary("Marvel", 4.5, 18),
                PublisherRatingSummary("DC", 4.1, 14),
                PublisherRatingSummary("Image", 3.8, 6)
            )
        )

        composeRule.setContent {
            CompositionLocalProvider(LocalAppLanguage provides AppLanguage.ENGLISH) {
                PanelFlowTheme {
                    ReadingStatsScreen(
                        state = ReadingStatsUiState(
                            selectedPeriod = selectedPeriod,
                            ratingsSummary = ratingsSummary
                        ),
                        onSelectPeriod = { selectedPeriod = it },
                        onOpenGuide = { openedGuideId = it },
                        onClearStats = {}
                    )
                }
            }
        }

        // Day selected initially -> no Ratings cards shown, empty stats card shown
        composeRule.onNodeWithTag("stats_ratings_summary_card").assertDoesNotExist()
        composeRule.onNodeWithTag("stats_yearly_recap_button").assertIsDisplayed()
        composeRule.onNodeWithTag("stats_monthly_recap_button").assertIsDisplayed()

        // Open dropdown -> verify 4 options in order and pick Ratings
        composeRule.onNodeWithTag("stats_period_selector").performClick()
        composeRule.onNodeWithTag("stats_tab_day").assertIsDisplayed()
        composeRule.onNodeWithTag("stats_tab_week").assertIsDisplayed()
        composeRule.onNodeWithTag("stats_tab_month").assertIsDisplayed()
        composeRule.onNodeWithTag("stats_tab_ratings").assertIsDisplayed()
        composeRule.onNodeWithTag("stats_tab_ratings").performClick()

        assertEquals(StatsPeriodTab.RATINGS, selectedPeriod)

        // Ratings content replaces all reading stats content below recap buttons
        composeRule.onNodeWithTag("stats_yearly_recap_button").assertIsDisplayed()
        composeRule.onNodeWithTag("stats_monthly_recap_button").assertIsDisplayed()
        composeRule.onNodeWithTag("stats_today_card").assertDoesNotExist()
        composeRule.onNodeWithTag("stats_ratings_header").assertIsDisplayed()
        composeRule.onNodeWithText("All time").assertIsDisplayed()
        composeRule.onNodeWithTag("stats_ratings_summary_card").assertIsDisplayed()
        composeRule.onNodeWithText("My ratings").assertIsDisplayed()
        composeRule.onNodeWithText("4.2").assertIsDisplayed()
        composeRule.onNodeWithTag("stats_lazy_column").performScrollToKey("ratings_summary_card")
        composeRule.onNodeWithText("Last rated").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Louis XIV").performScrollTo().assertIsDisplayed()

        // Clicking a Last rated comic opens its guide even when linkedFileMissing == true
        composeRule.onNodeWithTag("stats_last_rated_item_101").performScrollTo().performClick()
        assertEquals(77L, openedGuideId)

        // Scroll to Average by publisher card
        composeRule.onNodeWithTag("stats_lazy_column").performScrollToKey("ratings_by_publisher_card")
        composeRule.onNodeWithTag("stats_ratings_by_publisher_card").assertIsDisplayed()
        composeRule.onNodeWithText("Average by publisher").assertIsDisplayed()
        composeRule.onNodeWithText("Marvel").assertIsDisplayed()
        composeRule.onNodeWithText("18 comics").assertIsDisplayed()
        composeRule.onNodeWithText("DC").assertIsDisplayed()
        composeRule.onNodeWithText("Image").assertIsDisplayed()
    }
}
