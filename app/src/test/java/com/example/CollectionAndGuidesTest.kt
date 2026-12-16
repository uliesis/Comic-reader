package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.local.ComicBookEntity
import com.example.data.local.EncryptedApiKeyStore
import com.example.data.local.ReadingGuideEntity
import com.example.data.remote.CatalogHttpExecutor
import com.example.data.remote.CatalogMetadataClient
import com.example.data.remote.HttpResponsePayload
import com.example.data.remote.MissingComicVineApiKeyException
import com.example.data.repository.CollectionRepository
import com.example.model.CollectionFormat
import com.example.model.CollectionReadFilter
import com.example.model.CollectionReadingFilter
import com.example.model.CollectionStatus
import com.example.model.ExploreSource
import com.example.model.GuideStepsFilter
import com.example.model.RemoteIssueItem
import com.example.model.RemoteSeriesSummary
import com.example.ui.collection.CollectionViewModel
import com.example.ui.guides.ReadingGuidesViewModel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class CollectionAndGuidesTest {

    private lateinit var context: Context
    private lateinit var db: AppDatabase
    private lateinit var keyStore: EncryptedApiKeyStore

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        keyStore = EncryptedApiKeyStore(context)
        keyStore.clearComicVineApiKey()
    }

    @After
    fun tearDown() {
        keyStore.clearComicVineApiKey()
        db.close()
    }

    @Test
    fun encryptedApiKeyStore_masksAndNeverStoresPlaintextInPrefs() {
        assertFalse(keyStore.hasComicVineApiKey())
        assertNull(keyStore.getMaskedComicVineApiKeyHint())

        val secret = "cv_super_secret_key_9876"
        assertTrue(keyStore.saveComicVineApiKey(secret))
        assertTrue(keyStore.hasComicVineApiKey())
        assertEquals("Saved (••••9876)", keyStore.getMaskedComicVineApiKeyHint())
        assertEquals(secret, keyStore.readComicVineApiKeyForRequest())

        val prefs = context.getSharedPreferences(EncryptedApiKeyStore.PREFS_NAME, Context.MODE_PRIVATE)
        val rawStored = prefs.all.values.joinToString("|")
        assertFalse(rawStored.contains(secret))
        assertFalse(rawStored.contains("9876"))

        keyStore.clearComicVineApiKey()
        assertFalse(keyStore.hasComicVineApiKey())
        assertNull(keyStore.readComicVineApiKeyForRequest())
    }

    @Test
    fun comicVineSearch_requiresStoredKey_andParsesResultsAndIssuesSorted() = runBlocking {
        val fakeHttp = FakeCatalogHttpExecutor()
        val client = CatalogMetadataClient(fakeHttp)

        var missingKeyMessage: String? = null
        try {
            client.searchSeries("Batman", ExploreSource.COMIC_VINE, null)
        } catch (e: MissingComicVineApiKeyException) {
            missingKeyMessage = e.message
        }
        assertEquals("Add your API key in Settings to search Comic Vine", missingKeyMessage)

        val results = client.searchSeries("Saga", ExploreSource.COMIC_VINE, "secret-key-123")
        assertEquals(1, results.size)
        assertEquals("Saga", results[0].title)
        assertEquals("Image Comics", results[0].publisher)
        assertEquals("2012", results[0].startYear)
        assertEquals(3, results[0].issueCount)

        val detail = client.fetchSeriesDetail(results[0], "secret-key-123")
        assertEquals(listOf("1", "1.5", "10"), detail.issues.map { it.issueNumber })
    }

    @Test
    fun mangaUpdatesSearchAndDetail_worksWithoutApiKey() = runBlocking {
        val fakeHttp = FakeCatalogHttpExecutor()
        val client = CatalogMetadataClient(fakeHttp)

        val results = client.searchSeries("Berserk", ExploreSource.MANGA_UPDATES, null)
        assertEquals(1, results.size)
        assertEquals("Berserk", results[0].title)
        assertEquals("Hakusensha", results[0].publisher)

        val detail = client.fetchSeriesDetail(results[0], null)
        assertEquals(3, detail.issues.size)
        assertEquals(listOf("1", "2", "3"), detail.issues.map { it.issueNumber })
        assertEquals("2024-01-10", detail.issues[0].releaseDate)
    }

    @Test
    fun localLibraryOperations_neverAutoCreateCollectionOrGuides() = runBlocking {
        db.libraryDao().upsertBooks(
            listOf(
                ComicBookEntity(
                    documentUri = "content://local/batman_01.cbz",
                    folderUri = "content://local/folder",
                    title = "Batman 01",
                    fileName = "Batman 01.cbz",
                    format = "CBZ",
                    fileSizeBytes = 1024L,
                    pageCount = 24
                )
            )
        )
        assertEquals(0, db.collectionDao().getAllComicsOnce().size)
        assertEquals(0, db.collectionDao().observeAllGuides().first().size)
    }

    @Test
    fun importHidesDuplicates_preservesExistingFormat_andOnlyCreatesGuideWhenRequested() = runBlocking {
        val fakeHttp = FakeCatalogHttpExecutor()
        val repo = CollectionRepository(context, db, keyStore, CatalogMetadataClient(fakeHttp))
        keyStore.saveComicVineApiKey("valid-key")

        val series = RemoteSeriesSummary(
            source = ExploreSource.COMIC_VINE,
            externalId = "4050",
            title = "Saga",
            publisher = "Image Comics",
            startYear = "2012",
            issueCount = 3,
            coverUrl = "https://img.example/saga.jpg"
        )

        val initialDiff = repo.fetchSeriesDetailFiltered(series)
        assertEquals(0, initialDiff.hiddenExistingCount)
        assertEquals(3, initialDiff.remainingIssues.size)

        // Import #1 and #1.5 WITHOUT creating a guide
        val firstBatch = initialDiff.remainingIssues.take(2)
        val firstResult = repo.importRemoteIssues(series, firstBatch, createGuide = false)
        assertEquals(2, firstResult.importedCount)
        assertNull(firstResult.createdGuideId)
        assertEquals(0, db.collectionDao().observeAllGuides().first().size)

        // Check default Digital & Lo quiero, then change #1 to Tomo
        val comicsAfterFirst = db.collectionDao().getAllComicsOnce()
        assertTrue(comicsAfterFirst.all { it.formatEnum() == CollectionFormat.DIGITAL })
        assertTrue(comicsAfterFirst.all { it.statusEnum() == CollectionStatus.LO_QUIERO })

        val issueOne = comicsAfterFirst.first { it.issueNumber == "1" }
        repo.updateComic(
            comicId = issueOne.id,
            title = issueOne.title,
            issueNumber = issueOne.issueNumber,
            publisher = issueOne.publisher,
            seriesName = issueOne.seriesName,
            format = CollectionFormat.TOMO,
            status = CollectionStatus.LO_QUIERO,
            coverUrl = issueOne.coverUrl,
            customCoverUrl = null
        )

        // Now series detail should hide 2 existing issues and show only #10
        val secondDiff = repo.fetchSeriesDetailFiltered(series)
        assertEquals(2, secondDiff.hiddenExistingCount)
        assertEquals(listOf("10"), secondDiff.remainingIssues.map { it.issueNumber })

        // Re-importing full list keeps #1 as TOMO and imports #10 as DIGITAL + creates guide when YES
        val secondResult = repo.importRemoteIssues(series, initialDiff.allRemoteIssues, createGuide = true)
        assertEquals(1, secondResult.importedCount)
        assertEquals(2, secondResult.skippedExistingCount)
        assertNotNull(secondResult.createdGuideId)

        val comicsAfterSecond = db.collectionDao().getAllComicsOnce()
        val preservedIssueOne = comicsAfterSecond.first { it.issueNumber == "1" }
        val newIssueTen = comicsAfterSecond.first { it.issueNumber == "10" }
        assertEquals(CollectionFormat.TOMO, preservedIssueOne.formatEnum())
        assertEquals(CollectionFormat.DIGITAL, newIssueTen.formatEnum())
    }

    @Test
    fun missingCover_checksComicVineFirst_otherwiseRemainsNull_neverFake() = runBlocking {
        val fakeHttp = FakeCatalogHttpExecutor()
        val repo = CollectionRepository(context, db, keyStore, CatalogMetadataClient(fakeHttp))
        keyStore.saveComicVineApiKey("valid-key")

        val series = RemoteSeriesSummary(
            source = ExploreSource.MANGA_UPDATES,
            externalId = "999",
            title = "Saga",
            publisher = "Image Comics",
            startYear = "2012",
            issueCount = 2,
            coverUrl = null
        )
        val noCoverIssues = listOf(
            RemoteIssueItem(
                source = ExploreSource.MANGA_UPDATES,
                externalSeriesId = "999",
                externalIssueId = "ch-1",
                seriesTitle = "Saga",
                publisher = "Image Comics",
                issueNumber = "1",
                title = "Saga #1",
                releaseDate = "",
                coverUrl = null
            ),
            RemoteIssueItem(
                source = ExploreSource.MANGA_UPDATES,
                externalSeriesId = "999",
                externalIssueId = "ch-99",
                seriesTitle = "Saga",
                publisher = "Image Comics",
                issueNumber = "99",
                title = "Saga #99",
                releaseDate = "",
                coverUrl = null
            )
        )

        repo.importRemoteIssues(series, noCoverIssues, createGuide = false)
        val saved = db.collectionDao().getAllComicsOnce()
        val ch1 = saved.first { it.issueNumber == "1" }
        val ch99 = saved.first { it.issueNumber == "99" }

        assertEquals("https://img.example/saga_1.jpg", ch1.effectiveCoverUrl)
        assertNull(ch99.effectiveCoverUrl)

        repo.updateComic(
            comicId = ch99.id,
            title = ch99.title,
            issueNumber = ch99.issueNumber,
            publisher = ch99.publisher,
            seriesName = ch99.seriesName,
            format = ch99.formatEnum(),
            status = ch99.statusEnum(),
            coverUrl = ch99.coverUrl,
            customCoverUrl = "https://custom.example/ch99.png"
        )
        assertEquals("https://custom.example/ch99.png", db.collectionDao().getComicById(ch99.id)!!.effectiveCoverUrl)
    }

    @Test
    fun guideBidirectionalSync_readingToggle_completionHide_andReorder() = runBlocking {
        val repo = CollectionRepository(context, db, keyStore, CatalogMetadataClient(FakeCatalogHttpExecutor()))
        val guideId = db.collectionDao().insertGuide(
            ReadingGuideEntity(
                name = "Guía Saga",
                publisher = "Image Comics",
                seriesName = "Saga"
            )
        )
        val step1Id = repo.addStepToGuide(
            guideId = guideId,
            title = "Saga #1",
            issueNumber = "1",
            publisher = "Image Comics",
            seriesName = "Saga"
        )
        val step2Id = repo.addStepToGuide(
            guideId = guideId,
            title = "Saga #2",
            issueNumber = "2",
            publisher = "Image Comics",
            seriesName = "Saga"
        )

        // 1. Both publishers and guides start collapsed by default; publisher expands when toggled
        val guides0 = db.collectionDao().observeAllGuides().first()
        val steps0 = db.collectionDao().observeAllGuideSteps().first()
        val (treeCollapsed, _) = ReadingGuidesViewModel.buildGuidesTree(
            guides = guides0,
            steps = steps0,
            stepsFilter = GuideStepsFilter.UNREAD,
            expandedPublisherKeys = emptySet(),
            expandedGuideIds = emptySet(),
            guidesShowingReadSteps = emptySet()
        )
        assertFalse(treeCollapsed.first().isExpanded)
        assertFalse(treeCollapsed.first().guides.first().isExpanded)

        val (pubExpandedTree, _) = ReadingGuidesViewModel.buildGuidesTree(
            guides = guides0,
            steps = steps0,
            stepsFilter = GuideStepsFilter.UNREAD,
            expandedPublisherKeys = setOf("image comics"),
            expandedGuideIds = emptySet(),
            guidesShowingReadSteps = emptySet()
        )
        assertTrue(pubExpandedTree.first().isExpanded)
        assertFalse(pubExpandedTree.first().guides.first().isExpanded)

        // 2. "Marcar como leyendo" on unlinked step creates comic in LEYENDO without touching isRead
        repo.toggleStepReading(step1Id, markAsReading = true)
        val step1AfterReading = db.collectionDao().getStepById(step1Id)!!
        assertTrue(step1AfterReading.isReading)
        assertFalse(step1AfterReading.isRead)
        assertNotNull(step1AfterReading.linkedComicId)
        val linked1 = db.collectionDao().getComicById(step1AfterReading.linkedComicId!!)!!
        assertEquals(CollectionStatus.LEYENDO, linked1.statusEnum())
        assertEquals(1, repo.readingNowComics.first().size)

        // "Dejar de leer" preserves isRead=false and restores LO_QUIERO
        repo.toggleStepReading(step1Id, markAsReading = false)
        assertFalse(db.collectionDao().getStepById(step1Id)!!.isReading)
        assertFalse(db.collectionDao().getStepById(step1Id)!!.isRead)
        assertEquals(CollectionStatus.LO_QUIERO, db.collectionDao().getComicById(linked1.id)!!.statusEnum())

        // 3. Reorder step 2 up -> becomes first step
        repo.moveStep(guideId, step2Id, moveUp = true)
        val reordered = db.collectionDao().getStepsForGuideOnce(guideId)
        assertEquals(listOf(step2Id, step1Id), reordered.map { it.id })

        // 4. Mark step 2 read -> creates/links comic in LEIDO; then mark step 1 comic LEIDO from Collection
        repo.toggleStepRead(step2Id, markAsRead = true)
        val step2ComicId = db.collectionDao().getStepById(step2Id)!!.linkedComicId!!
        assertEquals(CollectionStatus.LEIDO, db.collectionDao().getComicById(step2ComicId)!!.statusEnum())

        repo.updateComic(
            comicId = linked1.id,
            title = linked1.title,
            issueNumber = linked1.issueNumber,
            publisher = linked1.publisher,
            seriesName = linked1.seriesName,
            format = linked1.formatEnum(),
            status = CollectionStatus.LEIDO,
            coverUrl = linked1.coverUrl,
            customCoverUrl = null
        )
        assertTrue(db.collectionDao().getStepById(step1Id)!!.isRead)

        // 5. All steps read -> guide hidden in UNREAD ("Sin leer"), visible in READ & ALL with isCompleted = true
        val guidesDone = db.collectionDao().observeAllGuides().first()
        val stepsDone = db.collectionDao().observeAllGuideSteps().first()
        val (activeTree, completedCount) = ReadingGuidesViewModel.buildGuidesTree(
            guides = guidesDone,
            steps = stepsDone,
            stepsFilter = GuideStepsFilter.UNREAD,
            expandedGuideIds = emptySet(),
            guidesShowingReadSteps = emptySet()
        )
        assertEquals(0, activeTree.size)
        assertEquals(1, completedCount)

        val (readOnlyTree, _) = ReadingGuidesViewModel.buildGuidesTree(
            guides = guidesDone,
            steps = stepsDone,
            stepsFilter = GuideStepsFilter.READ,
            expandedGuideIds = setOf(guideId),
            guidesShowingReadSteps = emptySet()
        )
        assertEquals(1, readOnlyTree.size)
        assertTrue(readOnlyTree.first().guides.first().isCompleted)

        val (allTree, _) = ReadingGuidesViewModel.buildGuidesTree(
            guides = guidesDone,
            steps = stepsDone,
            stepsFilter = GuideStepsFilter.ALL,
            expandedGuideIds = setOf(guideId),
            guidesShowingReadSteps = emptySet()
        )
        assertEquals(1, allTree.size)
        assertTrue(allTree.first().guides.first().isCompleted)

        // 6. Collection default HIDE_READ hides both LEIDO comics; ONLY_READ & ALL show them
        val allCol = db.collectionDao().getAllComicsOnce()
        assertTrue(
            CollectionViewModel.buildCollectionTree(
                comics = allCol,
                guides = guidesDone,
                steps = stepsDone,
                readFilter = CollectionReadFilter.HIDE_READ
            ).isEmpty()
        )
        assertEquals(
            1,
            CollectionViewModel.buildCollectionTree(
                comics = allCol,
                guides = guidesDone,
                steps = stepsDone,
                readFilter = CollectionReadFilter.ONLY_READ
            ).size
        )
        assertEquals(
            2,
            CollectionViewModel.buildCollectionTree(
                comics = allCol,
                guides = guidesDone,
                steps = stepsDone,
                readFilter = CollectionReadFilter.ALL
            ).first().totalComicsCount
        )
    }

    @Test
    fun collectionTree_groupsEditorialGuideIssue_collapsedByDefault_andOnlyReadingFilter() = runBlocking {
        val repo = CollectionRepository(context, db, keyStore, CatalogMetadataClient(FakeCatalogHttpExecutor()))
        keyStore.saveComicVineApiKey("valid-key")

        val series = RemoteSeriesSummary(
            source = ExploreSource.COMIC_VINE,
            externalId = "4050",
            title = "Saga",
            publisher = "Image Comics",
            startYear = "2012",
            issueCount = 3,
            coverUrl = "https://img.example/saga.jpg"
        )
        val detail = repo.fetchSeriesDetailFiltered(series)
        val importRes = repo.importRemoteIssues(series, detail.allRemoteIssues, createGuide = true)
        val guideId = importRes.createdGuideId!!

        // Also add a manual unlinked comic in another publisher
        repo.addManualComic(
            title = "Watchmen #1",
            issueNumber = "1",
            publisher = "DC Comics",
            seriesName = "Watchmen",
            format = CollectionFormat.TOMO,
            status = CollectionStatus.LO_QUIERO,
            customCoverUrl = null
        )

        val comics0 = db.collectionDao().getAllComicsOnce()
        val guides0 = db.collectionDao().observeAllGuides().first()
        val steps0 = db.collectionDao().observeAllGuideSteps().first()

        // Default tree: all publishers and all guides are collapsed, issues ordered 1, 1.5, 10
        val defaultTree = CollectionViewModel.buildCollectionTree(
            comics = comics0,
            guides = guides0,
            steps = steps0,
            readFilter = CollectionReadFilter.HIDE_READ,
            readingFilter = CollectionReadingFilter.ALL
        )
        assertEquals(listOf("DC Comics", "Image Comics"), defaultTree.map { it.publisherName })
        assertTrue(defaultTree.none { it.isExpanded })
        assertTrue(defaultTree.flatMap { it.guideNodes }.none { it.isExpanded })

        val imageNode = defaultTree.first { it.publisherName == "Image Comics" }
        assertEquals(1, imageNode.guideNodes.size)
        val sagaGuideNode = imageNode.guideNodes.first()
        assertTrue(sagaGuideNode.isReadingGuide)
        assertEquals("Saga", sagaGuideNode.groupName)
        assertEquals(listOf("1", "1.5", "10"), sagaGuideNode.comics.map { it.issueNumber })

        // Mark issue #1.5 as LEYENDO via guide step
        val step15 = steps0.first { it.issueNumber == "1.5" }
        repo.toggleStepReading(step15.id, markAsReading = true)

        val comics1 = db.collectionDao().getAllComicsOnce()
        val steps1 = db.collectionDao().observeAllGuideSteps().first()

        // ONLY_READING shows only Image Comics -> Saga -> #1.5
        val onlyReadingTree = CollectionViewModel.buildCollectionTree(
            comics = comics1,
            guides = guides0,
            steps = steps1,
            readFilter = CollectionReadFilter.HIDE_READ,
            readingFilter = CollectionReadingFilter.ONLY_READING,
            expandedPublisherKeys = setOf("image comics"),
            expandedGroupKeys = setOf("guide:$guideId|image comics")
        )
        assertEquals(1, onlyReadingTree.size)
        assertEquals("Image Comics", onlyReadingTree.first().publisherName)
        assertTrue(onlyReadingTree.first().isExpanded)
        assertEquals(1, onlyReadingTree.first().guideNodes.size)
        assertTrue(onlyReadingTree.first().guideNodes.first().isExpanded)
        assertEquals(listOf("1.5"), onlyReadingTree.first().guideNodes.first().comics.map { it.issueNumber })

        // Switching back to ALL restores all comics across both publishers
        val restoredTree = CollectionViewModel.buildCollectionTree(
            comics = comics1,
            guides = guides0,
            steps = steps1,
            readFilter = CollectionReadFilter.HIDE_READ,
            readingFilter = CollectionReadingFilter.ALL
        )
        assertEquals(2, restoredTree.size)
        assertEquals(3, restoredTree.first { it.publisherName == "Image Comics" }.totalComicsCount)
    }

    private class FakeCatalogHttpExecutor : CatalogHttpExecutor {
        override fun get(url: String, headers: Map<String, String>): HttpResponsePayload {
            return when {
                url.contains("comicvine.gamespot.com/api/search") -> HttpResponsePayload(
                    code = 200,
                    body = """
                        {
                          "status_code": 1,
                          "number_of_total_results": 1,
                          "results": [
                            {
                              "id": 4050,
                              "name": "Saga",
                              "start_year": "2012",
                              "count_of_issues": 3,
                              "publisher": { "name": "Image Comics" },
                              "image": { "medium_url": "https://img.example/saga.jpg" }
                            }
                          ]
                        }
                    """.trimIndent()
                )
                url.contains("comicvine.gamespot.com/api/issues") -> HttpResponsePayload(
                    code = 200,
                    body = """
                        {
                          "status_code": 1,
                          "number_of_total_results": 3,
                          "results": [
                            {
                              "id": 103,
                              "issue_number": "10",
                              "name": "Chapter Ten",
                              "cover_date": "2013-02-01",
                              "image": { "small_url": "https://img.example/saga_10.jpg" }
                            },
                            {
                              "id": 101,
                              "issue_number": "1",
                              "name": "Chapter One",
                              "cover_date": "2012-03-14",
                              "image": { "small_url": "https://img.example/saga_1.jpg" }
                            },
                            {
                              "id": 102,
                              "issue_number": "1.5",
                              "name": "Interlude",
                              "cover_date": "2012-04-01",
                              "image": { "small_url": "https://img.example/saga_1_5.jpg" }
                            }
                          ]
                        }
                    """.trimIndent()
                )
                url.contains("api.mangaupdates.com/v1/series/777") -> HttpResponsePayload(
                    code = 200,
                    body = """
                        {
                          "series_id": 777,
                          "title": "Berserk",
                          "year": "1989",
                          "latest_chapter": 3,
                          "publishers": [{ "publisher_name": "Hakusensha" }],
                          "image": { "url": { "original": "https://img.example/berserk.jpg" } }
                        }
                    """.trimIndent()
                )
                else -> HttpResponsePayload(code = 404, body = "{}")
            }
        }

        override fun postJson(url: String, jsonBody: String, headers: Map<String, String>): HttpResponsePayload {
            return when {
                url.contains("api.mangaupdates.com/v1/series/search") -> HttpResponsePayload(
                    code = 200,
                    body = """
                        {
                          "results": [
                            {
                              "record": {
                                "series_id": 777,
                                "title": "Berserk",
                                "year": "1989",
                                "latest_chapter": 3,
                                "publishers": [{ "publisher_name": "Hakusensha" }],
                                "image": { "url": { "thumb": "https://img.example/berserk.jpg" } }
                              }
                            }
                          ]
                        }
                    """.trimIndent()
                )
                url.contains("api.mangaupdates.com/v1/releases/search") -> HttpResponsePayload(
                    code = 200,
                    body = """
                        {
                          "results": [
                            { "record": { "chapter": "1", "release_date": "2024-01-10" } },
                            { "record": { "chapter": "2", "release_date": "2024-01-17" } }
                          ]
                        }
                    """.trimIndent()
                )
                else -> HttpResponsePayload(code = 404, body = "{}")
            }
        }
    }
}
