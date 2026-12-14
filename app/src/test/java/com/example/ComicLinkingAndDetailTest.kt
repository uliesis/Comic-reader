package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.archive.ComicMatchingUtils
import com.example.data.archive.MatchStatus
import com.example.data.local.AppDatabase
import com.example.data.local.ComicBookEntity
import com.example.data.local.ComicLinkEntity
import com.example.data.local.EncryptedApiKeyStore
import com.example.data.remote.CatalogHttpExecutor
import com.example.data.remote.CatalogMetadataClient
import com.example.data.remote.HttpResponsePayload
import com.example.data.repository.CollectionRepository
import com.example.model.CollectionStatus
import com.example.model.ExploreSource
import com.example.model.RemoteIssueItem
import com.example.model.RemoteSeriesSummary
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
class ComicLinkingAndDetailTest {

    private lateinit var context: Context
    private lateinit var db: AppDatabase
    private lateinit var keyStore: EncryptedApiKeyStore
    private lateinit var repo: CollectionRepository

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        keyStore = EncryptedApiKeyStore(context)
        keyStore.clearComicVineApiKey()
        repo = CollectionRepository(
            context,
            db,
            keyStore,
            CatalogMetadataClient(NoopHttpExecutor())
        )
    }

    @After
    fun tearDown() {
        keyStore.clearComicVineApiKey()
        db.close()
    }

    private fun localBook(
        uri: String,
        fileName: String,
        title: String = fileName.substringBeforeLast('.'),
        manualSeriesName: String? = null
    ): ComicBookEntity = ComicBookEntity(
        documentUri = uri,
        folderUri = "content://local/folder",
        title = title,
        fileName = fileName,
        format = "CBZ",
        fileSizeBytes = 2048L,
        pageCount = 22,
        manualSeriesName = manualSeriesName
    )

    private fun smallBatmanSeries(): Pair<RemoteSeriesSummary, List<RemoteIssueItem>> {
        val summary = RemoteSeriesSummary(
            source = ExploreSource.COMIC_VINE,
            externalId = "91273",
            title = "Batman",
            publisher = "DC Comics",
            startYear = "2016",
            issueCount = 3,
            coverUrl = "https://img.example/batman_series.jpg",
            description = "I Am Gotham story arc."
        )
        val issues = listOf(
            RemoteIssueItem(
                source = ExploreSource.COMIC_VINE,
                externalSeriesId = "91273",
                externalIssueId = "536001",
                seriesTitle = "Batman",
                publisher = "DC Comics",
                issueNumber = "1",
                title = "I Am Gotham, Part One",
                releaseDate = "2016-06-15",
                coverUrl = "https://img.example/batman_1.jpg",
                description = "Gotham meets a new hero."
            ),
            RemoteIssueItem(
                source = ExploreSource.COMIC_VINE,
                externalSeriesId = "91273",
                externalIssueId = "536002",
                seriesTitle = "Batman",
                publisher = "DC Comics",
                issueNumber = "2",
                title = "I Am Gotham, Part Two",
                releaseDate = "2016-07-06",
                coverUrl = "https://img.example/batman_2.jpg",
                description = "Batman investigates Gotham and Gotham Girl."
            ),
            RemoteIssueItem(
                source = ExploreSource.COMIC_VINE,
                externalSeriesId = "91273",
                externalIssueId = "536003",
                seriesTitle = "Batman",
                publisher = "DC Comics",
                issueNumber = "3",
                title = "I Am Gotham, Part Three",
                releaseDate = "2016-07-20",
                coverUrl = "https://img.example/batman_3.jpg",
                description = "The truth behind their powers."
            )
        )
        return summary to issues
    }

    @Test
    fun threeLevelMatching_smallSeries_handlesLevel1Level2Level3AmbiguousAndUnmatched() {
        val (_, issues) = smallBatmanSeries()

        val b1 = localBook("content://batman/01", "Batman_Custom_File.cbz", title = "Batman Custom")
        val b2 = localBook("content://batman/02", "Batman 002 (2016).cbz")
        val b3a = localBook("content://batman/03a", "Issue #3.cbz")
        val b3b = localBook("content://batman/03b", "Batman #003 Variant.cbz")

        // Pre-existing link for b1 gives Level 1 match
        val existingLink = ComicLinkEntity(
            documentUri = b1.documentUri,
            source = ExploreSource.COMIC_VINE.name,
            externalSeriesId = "91273",
            externalIssueId = "536001",
            issueNumber = "1",
            year = "2016",
            normalizedTitle = "batman"
        )

        val proposals = ComicMatchingUtils.matchRemoteIssuesToLocalBooks(
            remoteIssues = issues,
            localBooksInSeries = listOf(b1, b2, b3a, b3b),
            existingLinks = listOf(existingLink)
        )

        assertEquals(3, proposals.size)

        // Issue #1: Level 1 (Comic Vine ID + issue number)
        assertEquals(MatchStatus.MATCHED, proposals[0].status)
        assertEquals(1, proposals[0].matchLevel)
        assertEquals(b1.documentUri, proposals[0].matchedBookUri)

        // Issue #2: Level 2 (Normalized series name + issue number + year)
        assertEquals(MatchStatus.MATCHED, proposals[1].status)
        assertEquals(2, proposals[1].matchLevel)
        assertEquals(b2.documentUri, proposals[1].matchedBookUri)

        // Issue #3: Level 3 (Issue number only, ambiguous between 2 files -> user chooses)
        assertEquals(MatchStatus.AMBIGUOUS, proposals[2].status)
        assertEquals(3, proposals[2].matchLevel)
        assertNull(proposals[2].matchedBookUri)
        assertEquals(setOf(b3a.documentUri, b3b.documentUri), proposals[2].candidateBookUris.toSet())
    }

    @Test
    fun multiIssueFile_warnsAndLinksFirstStepOnly_leavingOthersUnmatched() {
        val (_, issues) = smallBatmanSeries()
        val multiFile = localBook("content://batman/1-3", "Batman #1-3 (2016).cbz")

        assertTrue(ComicMatchingUtils.hasMultipleNumbers(multiFile.fileName, multiFile.title))
        assertFalse(ComicMatchingUtils.hasMultipleNumbers("Batman (2016-2020) #1.cbz", "Batman"))

        val proposals = ComicMatchingUtils.matchRemoteIssuesToLocalBooks(
            remoteIssues = issues,
            localBooksInSeries = listOf(multiFile)
        )

        // First step matches multi-issue file with explicit warning
        assertEquals(MatchStatus.MATCHED, proposals[0].status)
        assertEquals(multiFile.documentUri, proposals[0].matchedBookUri)
        assertNotNull(proposals[0].multiNumberWarning)
        assertTrue(proposals[0].multiNumberWarning!!.contains("multiple issues"))

        // Remaining steps left unmatched for manual marking
        assertEquals(MatchStatus.UNMATCHED, proposals[1].status)
        assertNull(proposals[1].matchedBookUri)
        assertEquals(MatchStatus.UNMATCHED, proposals[2].status)
        assertNull(proposals[2].matchedBookUri)
    }

    @Test
    fun importSmallSeriesWithLinks_persistsMetadata_andTracksAutoReadingOnlyForLinked() = runBlocking {
        val (summary, issues) = smallBatmanSeries()

        val b1 = localBook("content://batman/01", "Batman 001 (2016).cbz")
        val b2 = localBook("content://batman/02", "Batman 002 (2016).cbz")
        val unlinkedBook = localBook("content://other/unlinked", "Random Indie 01.cbz")
        db.libraryDao().upsertBooks(listOf(b1, b2, unlinkedBook))

        val matchesByIssueId = mapOf(
            "536001" to b1.documentUri,
            "536002" to b2.documentUri
        )

        val result = repo.importRemoteIssues(
            series = summary,
            issues = issues,
            createGuide = true,
            matchesByIssueId = matchesByIssueId
        )

        assertEquals(3, result.importedCount)
        assertNotNull(result.createdGuideId)
        val guideId = result.createdGuideId!!

        // Verify saved comic_links metadata (ID, issueNumber, year, normalizedTitle)
        val link1 = db.collectionDao().getComicLinkByDocumentUri(b1.documentUri)
        assertNotNull(link1)
        assertEquals(ExploreSource.COMIC_VINE.name, link1!!.source)
        assertEquals("91273", link1.externalSeriesId)
        assertEquals("536001", link1.externalIssueId)
        assertEquals("1", link1.issueNumber)
        assertEquals("2016", link1.year)
        assertEquals("batman", link1.normalizedTitle)
        assertEquals(guideId, link1.guideId)

        // Verify description & startYear saved on collection comic
        val col1 = db.collectionDao().getComicById(link1.collectionComicId!!)!!
        assertEquals("Gotham meets a new hero.", col1.description)
        assertEquals("2016", col1.startYear)
        assertEquals(b1.documentUri, col1.linkedDocumentUri)

        // 1. Unlinked comic reading does NOTHING to guide or collection
        db.collectionDao().autoSyncLinkedReadingProgress(
            documentUri = unlinkedBook.documentUri,
            page = 10,
            pageCount = 22,
            isReadingConfirmed = true,
            reachedLastPage = false,
            nowMs = 1000L
        )
        val stepsInitial = db.collectionDao().getStepsForGuideOnce(guideId)
        assertTrue(stepsInitial.none { it.isReading || it.isRead })

        // 2. Linked comic on page 0 (cover only, not confirmed) does NOT mark Leyendo
        db.collectionDao().autoSyncLinkedReadingProgress(
            documentUri = b1.documentUri,
            page = 0,
            pageCount = 22,
            isReadingConfirmed = false,
            reachedLastPage = false,
            nowMs = 2000L
        )
        val step1AfterCover = db.collectionDao().getStepById(link1.guideStepId!!)!!
        assertFalse(step1AfterCover.isReading)
        assertFalse(step1AfterCover.isRead)

        // 3. Linked comic passes cover & stays reading -> marks Leyendo + page progress
        db.collectionDao().autoSyncLinkedReadingProgress(
            documentUri = b1.documentUri,
            page = 4,
            pageCount = 22,
            isReadingConfirmed = true,
            reachedLastPage = false,
            nowMs = 5000L
        )
        val step1Reading = db.collectionDao().getStepById(link1.guideStepId)!!
        assertTrue(step1Reading.isReading)
        assertFalse(step1Reading.isRead)
        assertEquals(4, step1Reading.currentPage)
        assertEquals(22, step1Reading.pageCount)
        assertEquals(CollectionStatus.LEYENDO, db.collectionDao().getComicById(col1.id)!!.statusEnum())

        // 4. Linked comic reaches last page -> marks Leído + finishedAt
        db.collectionDao().autoSyncLinkedReadingProgress(
            documentUri = b1.documentUri,
            page = 21,
            pageCount = 22,
            isReadingConfirmed = true,
            reachedLastPage = true,
            nowMs = 9000L
        )
        val step1Finished = db.collectionDao().getStepById(link1.guideStepId)!!
        assertTrue(step1Finished.isRead)
        assertFalse(step1Finished.isReading)
        assertEquals(9000L, step1Finished.finishedAt)
        assertEquals(CollectionStatus.LEIDO, db.collectionDao().getComicById(col1.id)!!.statusEnum())

        // 5. Re-reading finished comic preserves isRead=true, LEIDO, and original finishedAt
        db.collectionDao().autoSyncLinkedReadingProgress(
            documentUri = b1.documentUri,
            page = 3,
            pageCount = 22,
            isReadingConfirmed = true,
            reachedLastPage = false,
            nowMs = 15000L
        )
        val step1Reread = db.collectionDao().getStepById(link1.guideStepId)!!
        assertTrue(step1Reread.isRead)
        assertEquals(9000L, step1Reread.finishedAt)
        assertEquals(CollectionStatus.LEIDO, db.collectionDao().getComicById(col1.id)!!.statusEnum())
    }

    @Test
    fun deleteOrRenameLinkedFile_keepsGuideStep_marksMissing_andSupportsRelink() = runBlocking {
        val (summary, issues) = smallBatmanSeries()
        val b1 = localBook("content://batman/01", "Batman 001 (2016).cbz")
        val b1Renamed = localBook("content://batman/01_renamed", "Batman #001 (2016) [Fixed].cbz")
        db.libraryDao().upsertBooks(listOf(b1, b1Renamed))

        val res = repo.importRemoteIssues(
            series = summary,
            issues = issues.take(1),
            createGuide = true,
            matchesByIssueId = mapOf("536001" to b1.documentUri)
        )
        val guideId = res.createdGuideId!!
        val step = db.collectionDao().getStepsForGuideOnce(guideId).single()
        assertEquals(b1.documentUri, step.linkedDocumentUri)
        assertFalse(step.linkedFileMissing)

        // Simulate deleting/renaming file in library
        db.collectionDao().handleFileDeletion(b1.documentUri, nowMs = 20000L)

        // Step is preserved and marked as missing ("Archivo no encontrado")
        val stepMissing = db.collectionDao().getStepById(step.id)!!
        assertTrue(stepMissing.linkedFileMissing)

        // User chooses "Volver a linkear" with renamed file
        repo.relinkStep(step.id, b1Renamed.documentUri)

        val stepRelinked = db.collectionDao().getStepById(step.id)!!
        assertFalse(stepRelinked.linkedFileMissing)
        assertEquals(b1Renamed.documentUri, stepRelinked.linkedDocumentUri)
        assertNull(db.collectionDao().getComicLinkByDocumentUri(b1.documentUri))
        val newLink = db.collectionDao().getComicLinkByDocumentUri(b1Renamed.documentUri)
        assertNotNull(newLink)
        assertEquals(step.id, newLink!!.guideStepId)
    }

    @Test
    fun libraryToGuideLinking_batchAndSingleLink_worksCleanly() = runBlocking {
        val (summary, issues) = smallBatmanSeries()
        val b1 = localBook("content://batman/01", "Batman 001 (2016).cbz")
        val b2 = localBook("content://batman/02", "Batman 002 (2016).cbz")
        val b3 = localBook("content://batman/03", "Batman 003 (2016).cbz")
        db.libraryDao().upsertBooks(listOf(b1, b2, b3))

        // First import guide WITHOUT linking
        val res = repo.importRemoteIssues(
            series = summary,
            issues = issues,
            createGuide = true,
            matchesByIssueId = emptyMap()
        )
        val guideId = res.createdGuideId!!
        assertEquals(0, db.collectionDao().getAllComicLinksOnce().size)

        // Match from Library series -> Guide
        val guide = db.collectionDao().observeAllGuides().first().first { it.id == guideId }
        val steps = db.collectionDao().getStepsForGuideOnce(guideId)
        val comicsById = db.collectionDao().getAllComicsOnce().associateBy { it.id }

        val proposals = ComicMatchingUtils.matchGuideStepsToLocalBooks(
            guide = guide,
            steps = steps,
            localBooksInSeries = listOf(b1, b2),
            comicsById = comicsById
        )
        assertEquals(MatchStatus.MATCHED, proposals[0].status)
        assertEquals(b1.documentUri, proposals[0].matchedBookUri)
        assertEquals(MatchStatus.MATCHED, proposals[1].status)
        assertEquals(b2.documentUri, proposals[1].matchedBookUri)
        assertEquals(MatchStatus.UNMATCHED, proposals[2].status)

        // Batch link #1 and #2
        repo.linkBatchStepsToBooks(
            matchesByStepId = mapOf(
                steps[0].id to b1.documentUri,
                steps[1].id to b2.documentUri
            )
        )
        assertEquals(2, db.collectionDao().getAllComicLinksOnce().size)

        // Single-issue link #3 directly from Library
        repo.linkBookToStep(
            documentUri = b3.documentUri,
            guideId = guideId,
            stepId = steps[2].id
        )
        assertEquals(3, db.collectionDao().getAllComicLinksOnce().size)
        val step3 = db.collectionDao().getStepById(steps[2].id)!!
        assertEquals(b3.documentUri, step3.linkedDocumentUri)
        assertFalse(step3.linkedFileMissing)
    }

    @Test
    fun comicVineSynopsisEnrichment_combinesDeckAndDescription_andBackfillsExistingComic() = runBlocking {
        keyStore.saveComicVineApiKey("test-cv-key")
        val cvHttp = object : CatalogHttpExecutor {
            override fun get(url: String, headers: Map<String, String>): HttpResponsePayload = when {
                url.contains("/issue/4000-536001/") -> HttpResponsePayload(
                    code = 200,
                    body = """
                        {
                          "status_code": 1,
                          "results": {
                            "id": 536001,
                            "name": "I Am Gotham, Part One",
                            "issue_number": "1",
                            "cover_date": "2016-06-15",
                            "deck": "A new duo of heroes arrives in Gotham.",
                            "description": "<p>Batman must save a falling plane when Gotham and Gotham Girl intervene.</p>",
                            "volume": { "id": 91273, "name": "Batman" }
                          }
                        }
                    """.trimIndent()
                )
                url.contains("/volume/4050-91273/") -> HttpResponsePayload(
                    code = 200,
                    body = """
                        {
                          "status_code": 1,
                          "results": {
                            "id": 91273,
                            "name": "Batman",
                            "start_year": "2016",
                            "publisher": { "name": "DC Comics" },
                            "deck": "Rebirth era Batman."
                          }
                        }
                    """.trimIndent()
                )
                else -> HttpResponsePayload(code = 404, body = "{}")
            }

            override fun postJson(url: String, jsonBody: String, headers: Map<String, String>): HttpResponsePayload =
                HttpResponsePayload(code = 404, body = "{}")
        }
        val cvRepo = CollectionRepository(context, db, keyStore, CatalogMetadataClient(cvHttp))

        // Insert a previously-imported comic that had no description or startYear yet
        val comicId = db.collectionDao().insertComic(
            com.example.data.local.CollectionComicEntity(
                title = "I Am Gotham, Part One",
                issueNumber = "1",
                publisher = "",
                seriesName = "Batman",
                source = ExploreSource.COMIC_VINE.name,
                externalSeriesId = "91273",
                externalIssueId = "536001",
                description = null,
                startYear = ""
            )
        )

        val updated = cvRepo.enrichComicVineMetadataIfMissing(
            comicId = comicId,
            externalIssueId = "536001",
            externalSeriesId = "91273"
        )
        assertTrue(updated)

        val refreshed = db.collectionDao().getComicById(comicId)!!
        assertEquals("2016", refreshed.startYear)
        assertEquals("2016-06-15", refreshed.releaseDate)
        assertEquals("DC Comics", refreshed.publisher)
        assertNotNull(refreshed.description)
        assertTrue(refreshed.description!!.contains("A new duo of heroes arrives in Gotham."))
        assertTrue(refreshed.description!!.contains("Batman must save a falling plane"))
    }

    private class NoopHttpExecutor : CatalogHttpExecutor {
        override fun get(url: String, headers: Map<String, String>): HttpResponsePayload =
            HttpResponsePayload(code = 404, body = "{}")

        override fun postJson(url: String, jsonBody: String, headers: Map<String, String>): HttpResponsePayload =
            HttpResponsePayload(code = 404, body = "{}")
    }
}
