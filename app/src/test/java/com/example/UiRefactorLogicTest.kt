package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.local.CollectionComicEntity
import com.example.data.local.ComicBookEntity
import com.example.data.local.ComicLinkEntity
import com.example.data.local.ReadingCountedPageEntity
import com.example.data.local.ReadingGuideEntity
import com.example.data.local.ReadingGuideStepEntity
import com.example.data.local.ReadingHistoryEntity
import com.example.model.ArchiveFormat
import com.example.model.CollectionFormat
import com.example.model.CollectionReadFilter
import com.example.model.CollectionReadingFilter
import com.example.model.CollectionStatus
import com.example.model.ComicType
import com.example.ui.collection.CollectionViewModel
import com.example.ui.library.LibraryDisplayItem
import com.example.ui.library.groupLibraryItemsByReadingGuides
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
class UiRefactorLogicTest {

    private lateinit var context: Context
    private lateinit var db: AppDatabase

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() {
        db.close()
    }

    private fun sampleBook(
        uri: String,
        title: String,
        pageCount: Int = 24,
        currentPage: Int = 0,
        lastReadAt: Long = 0L,
        comicType: ComicType = ComicType.COMIC
    ) = ComicBookEntity(
        documentUri = uri,
        folderUri = "content://folder/root",
        fileName = "$title.cbz",
        title = title,
        format = ArchiveFormat.CBZ.name,
        fileSizeBytes = 2048L,
        comicType = comicType.name,
        pageCount = pageCount,
        currentPage = currentPage,
        lastReadAt = lastReadAt
    )

    @Test
    fun groupLibraryItemsByReadingGuides_groupsOrderedSectionsAndUnlinkedAtBottom() {
        val bookA = sampleBook("content://doc/a", "Spider-Man #2")
        val bookB = sampleBook("content://doc/b", "Spider-Man #1")
        val seriesBook1 = sampleBook("content://doc/s1", "Venom #1")
        val seriesBook2 = sampleBook("content://doc/s2", "Venom #2")
        val unlinkedBook = sampleBook("content://doc/u1", "Indie One-Shot")

        val seriesItem = LibraryDisplayItem.SeriesFolderItem(
            seriesKey = "venom",
            displayName = "Venom",
            books = listOf(seriesBook1, seriesBook2),
            coverBook = seriesBook1,
            totalCount = 2,
            finishedCount = 0,
            progressFraction = 0f,
            isManual = false
        )

        val guide = ReadingGuideEntity(
            id = 10L,
            name = "Maximum Carnage",
            publisher = "Marvel"
        )
        val steps = listOf(
            ReadingGuideStepEntity(id = 101L, guideId = 10L, sortOrder = 0, title = "Spider-Man #1", linkedDocumentUri = bookB.documentUri),
            ReadingGuideStepEntity(id = 102L, guideId = 10L, sortOrder = 1, title = "Venom #1", linkedDocumentUri = seriesBook1.documentUri),
            ReadingGuideStepEntity(id = 103L, guideId = 10L, sortOrder = 2, title = "Spider-Man #2", linkedDocumentUri = bookA.documentUri)
        )
        val links = listOf(
            ComicLinkEntity(documentUri = bookB.documentUri, guideId = 10L, guideStepId = 101L),
            ComicLinkEntity(documentUri = seriesBook1.documentUri, guideId = 10L, guideStepId = 102L),
            ComicLinkEntity(documentUri = bookA.documentUri, guideId = 10L, guideStepId = 103L)
        )

        val sections = groupLibraryItemsByReadingGuides(
            items = listOf(
                LibraryDisplayItem.BookItem(unlinkedBook),
                LibraryDisplayItem.BookItem(bookA),
                seriesItem,
                LibraryDisplayItem.BookItem(bookB)
            ),
            guides = listOf(guide),
            steps = steps,
            links = links,
            collapsedSectionKeys = setOf("unlinked")
        )

        assertEquals(2, sections.size)

        val marvelSection = sections[0]
        assertEquals("Marvel - Maximum Carnage", marvelSection.title)
        assertFalse(marvelSection.isUnlinkedSection)
        assertTrue(marvelSection.isExpanded)
        assertEquals(
            listOf(
                LibraryDisplayItem.BookItem(bookB).stableKey,
                seriesItem.stableKey,
                LibraryDisplayItem.BookItem(bookA).stableKey
            ),
            marvelSection.items.map { it.stableKey }
        )

        val unlinkedSection = sections[1]
        assertEquals("Sin guía de lectura", unlinkedSection.title)
        assertTrue(unlinkedSection.isUnlinkedSection)
        assertFalse(unlinkedSection.isExpanded)
        assertEquals(1, unlinkedSection.items.size)
        assertEquals(unlinkedBook.documentUri, (unlinkedSection.items[0] as LibraryDisplayItem.BookItem).book.documentUri)
    }

    @Test
    fun collectionFilterDropdown_handlesAllFourExclusiveOptions() {
        val comics = listOf(
            CollectionComicEntity(
                id = 1L,
                title = "Batman #1",
                issueNumber = "1",
                seriesName = "Batman",
                publisher = "DC",
                format = CollectionFormat.DIGITAL.name,
                status = CollectionStatus.LO_QUIERO.name
            ),
            CollectionComicEntity(
                id = 2L,
                title = "Batman #2",
                issueNumber = "2",
                seriesName = "Batman",
                publisher = "DC",
                format = CollectionFormat.DIGITAL.name,
                status = CollectionStatus.LEYENDO.name
            ),
            CollectionComicEntity(
                id = 3L,
                title = "Batman #3",
                issueNumber = "3",
                seriesName = "Batman",
                publisher = "DC",
                format = CollectionFormat.DIGITAL.name,
                status = CollectionStatus.LEIDO.name
            )
        )

        fun flattenIds(readFilter: CollectionReadFilter): List<Long> =
            CollectionViewModel.buildCollectionTree(
                comics = comics,
                guides = emptyList(),
                steps = emptyList(),
                readFilter = readFilter,
                readingFilter = CollectionReadingFilter.ALL,
                query = "",
                expandedPublisherKeys = setOf("dc"),
                expandedGroupKeys = setOf("dc||series:batman")
            ).flatMap { p -> p.guideNodes.flatMap { g -> g.comics.map { it.id } } }

        assertEquals(listOf(1L, 2L), flattenIds(CollectionReadFilter.HIDE_READ))
        assertEquals(listOf(3L), flattenIds(CollectionReadFilter.ONLY_READ))
        assertEquals(listOf(1L, 2L, 3L), flattenIds(CollectionReadFilter.ALL))
        assertEquals(listOf(2L), flattenIds(CollectionReadFilter.ONLY_READING))
    }

    @Test
    fun readingSelection_resetAndMarkAsReadAndSeriesTypeUpdatesWorkCorrectly() = runBlocking {
        val book1 = sampleBook("content://doc/r1", "Invincible #1", pageCount = 30, currentPage = 12, lastReadAt = 1000L)
        val book2 = sampleBook("content://doc/r2", "Invincible #2", pageCount = 28, currentPage = 5, lastReadAt = 2000L)
        db.libraryDao().upsertBooks(listOf(book1, book2))

        val guideId = db.collectionDao().insertGuide(ReadingGuideEntity(name = "Invincible", publisher = "Image"))
        val col1Id = db.collectionDao().insertComic(
            CollectionComicEntity(
                title = "Invincible #1",
                issueNumber = "1",
                seriesName = "Invincible",
                publisher = "Image",
                status = CollectionStatus.LEYENDO.name,
                linkedDocumentUri = book1.documentUri
            )
        )
        val step1Id = db.collectionDao().insertStep(
            ReadingGuideStepEntity(
                guideId = guideId,
                sortOrder = 0,
                title = "Invincible #1",
                linkedComicId = col1Id,
                linkedDocumentUri = book1.documentUri,
                isRead = false,
                isReading = true
            )
        )

        db.readingStatsDao().upsertHistory(
            ReadingHistoryEntity(
                documentUri = book1.documentUri,
                title = book1.title,
                seriesName = "Invincible",
                totalPages = 30,
                pagesRead = 12,
                readingTimeMs = 120_000L
            )
        )
        db.readingStatsDao().upsertHistory(
            ReadingHistoryEntity(
                documentUri = book2.documentUri,
                title = book2.title,
                seriesName = "Invincible",
                totalPages = 28,
                pagesRead = 5,
                readingTimeMs = 60_000L
            )
        )
        db.readingStatsDao().insertCountedPage(
            ReadingCountedPageEntity(documentUri = book1.documentUri, dayKey = "2026-12-14", pageIndex = 1)
        )

        // 1. Reset book1 WITHOUT resetting stats
        db.libraryDao().resetBooksProgressBatch(listOf(book1.documentUri))
        db.collectionDao().resetReadingStateForDocumentUri(book1.documentUri, 3000L)

        val resetBook1 = db.libraryDao().getBookOnce(book1.documentUri)!!
        assertEquals(0, resetBook1.currentPage)
        assertEquals(0L, resetBook1.lastReadAt)
        assertEquals(CollectionStatus.LO_QUIERO.name, db.collectionDao().getComicById(col1Id)!!.status)
        val resetStep1 = db.collectionDao().getStepById(step1Id)!!
        assertFalse(resetStep1.isReading)
        assertFalse(resetStep1.isRead)
        // Stats must still exist
        assertNotNull(db.readingStatsDao().getHistoryForBook(book1.documentUri))

        // 2. Reset stats for book1 specifically (preserve book2 stats)
        db.readingStatsDao().deleteStatsForBooksBatch(listOf(book1.documentUri))
        assertNull(db.readingStatsDao().getHistoryForBook(book1.documentUri))
        assertNotNull(db.readingStatsDao().getHistoryForBook(book2.documentUri))

        // 3. Mark book1 as read -> progress at last page & synced status LEIDO
        db.libraryDao().updateReadingProgress(book1.documentUri, book1.pageCount - 1, 0, book1.pageCount, 4000L)
        db.collectionDao().markFinishedForDocumentUri(book1.documentUri, book1.pageCount, 4000L)
        val finishedBook1 = db.libraryDao().getBookOnce(book1.documentUri)!!
        assertEquals(29, finishedBook1.currentPage)
        assertEquals(CollectionStatus.LEIDO.name, db.collectionDao().getComicById(col1Id)!!.status)
        val finishedStep1 = db.collectionDao().getStepById(step1Id)!!
        assertTrue(finishedStep1.isRead)
        assertFalse(finishedStep1.isReading)

        // 4. Bulk series type update to MANGA
        db.libraryDao().updateBooksComicTypeBatch(listOf(book1.documentUri, book2.documentUri), ComicType.MANGA.name)
        val allBooks = db.libraryDao().observeAllBooks().first()
        assertTrue(allBooks.all { it.comicType == ComicType.MANGA.name })
    }
}
