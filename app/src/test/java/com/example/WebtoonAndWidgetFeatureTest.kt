package com.example

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.view.View
import android.widget.FrameLayout
import android.widget.TextView
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.local.ComicBookEntity
import com.example.data.local.ReadingGuideEntity
import com.example.data.local.ReadingGuideStepEntity
import com.example.data.repository.LibraryRepository
import com.example.model.AppLanguage
import com.example.model.ComicType
import com.example.model.ReadingMode
import com.example.ui.i18n.ProvideAppLocale
import com.example.ui.library.SelectionActionTopBar
import com.example.ui.library.SeriesComicTypeState
import com.example.ui.library.SeriesSelectionActionTopBar
import com.example.ui.library.resolveBooksComicTypeState
import com.example.ui.library.resolveLinkedGuidesComicType
import com.example.ui.library.resolveSelectedBooksComicType
import com.example.ui.theme.PanelFlowTheme
import com.example.widget.ReadingProgressWidgetProvider
import com.example.widget.selectWidgetReadings
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.io.FileOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp")
class WebtoonAndWidgetFeatureTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun createBook(
        uri: String,
        title: String,
        comicType: ComicType = ComicType.COMIC,
        readingMode: ReadingMode = ReadingMode.FULL_PAGE,
        pageCount: Int = 21,
        currentPage: Int = 0,
        lastReadAt: Long = 0L,
        coverPath: String? = null
    ): ComicBookEntity = ComicBookEntity(
        documentUri = uri,
        folderUri = "content://folder/comics",
        title = title,
        fileName = "$title.cbz",
        format = "CBZ",
        fileSizeBytes = 1024L,
        pageCount = pageCount,
        currentPage = currentPage,
        readingMode = readingMode.name,
        comicType = comicType.name,
        coverPath = coverPath,
        lastReadAt = lastReadAt
    )

    @Test
    fun typeResolution_detectsWebtoonAndMixedStates() {
        val w1 = createBook("uri://w1", "Solo Leveling 1", comicType = ComicType.WEBTOON)
        val w2 = createBook("uri://w2", "Solo Leveling 2", comicType = ComicType.WEBTOON)
        val c1 = createBook("uri://c1", "Batman 1", comicType = ComicType.COMIC)

        assertEquals(SeriesComicTypeState.WEBTOON, resolveBooksComicTypeState(listOf(w1, w2)))
        assertEquals(SeriesComicTypeState.MIXED, resolveBooksComicTypeState(listOf(w1, c1)))

        val selWebtoon = resolveSelectedBooksComicType(listOf(w1, w2))
        assertEquals(SeriesComicTypeState.WEBTOON, selWebtoon.detectedState)
        assertFalse(selWebtoon.willChangeAnyBook(ComicType.WEBTOON))
        assertTrue(selWebtoon.willChangeAnyBook(ComicType.MANGA))

        val selMixed = resolveSelectedBooksComicType(listOf(w1, c1))
        assertEquals(SeriesComicTypeState.MIXED, selMixed.detectedState)
        assertTrue(selMixed.willChangeAnyBook(ComicType.WEBTOON))

        val steps = listOf(
            ReadingGuideStepEntity(
                id = 1L,
                guideId = 10L,
                sortOrder = 1,
                title = "Ep 1",
                linkedDocumentUri = w1.documentUri,
                comicType = ComicType.WEBTOON.name
            ),
            ReadingGuideStepEntity(
                id = 2L,
                guideId = 10L,
                sortOrder = 2,
                title = "Ep 2",
                linkedDocumentUri = w2.documentUri,
                comicType = ComicType.WEBTOON.name
            )
        )
        val guideRes = resolveLinkedGuidesComicType(
            guideIds = setOf(10L),
            allBooks = listOf(w1, w2, c1),
            allSteps = steps,
            allLinks = emptyList()
        )
        assertEquals(SeriesComicTypeState.WEBTOON, guideRes.detectedState)
        assertEquals(2, guideRes.webtoonCount)
        assertFalse(guideRes.willChangeAnyIssue(ComicType.WEBTOON))
        assertTrue(guideRes.willChangeAnyIssue(ComicType.COMIC))
    }

    @Test
    fun batchAssignWebtoon_persistsTypeAndVerticalScrollForSelectedBooksAndLinkedGuides() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val libraryDao = db.libraryDao()
            val collectionDao = db.collectionDao()

            val b1 = createBook("uri://b1", "Tower of God 1", ComicType.COMIC, ReadingMode.FULL_PAGE)
            val b2 = createBook("uri://b2", "Tower of God 2", ComicType.MANGA, ReadingMode.PANEL_BY_PANEL)
            val bUnselected = createBook("uri://b3", "Spider-Man 1", ComicType.COMIC, ReadingMode.FULL_PAGE)
            libraryDao.upsertBooks(listOf(b1, b2, bUnselected))

            val guideId = collectionDao.insertGuide(
                ReadingGuideEntity(name = "Tower of God", publisher = "Naver", comicType = ComicType.COMIC.name)
            )
            val s1 = collectionDao.insertStep(
                ReadingGuideStepEntity(
                    guideId = guideId,
                    sortOrder = 1,
                    title = "Ep 1",
                    linkedDocumentUri = b1.documentUri,
                    comicType = ComicType.COMIC.name
                )
            )
            val s2 = collectionDao.insertStep(
                ReadingGuideStepEntity(
                    guideId = guideId,
                    sortOrder = 2,
                    title = "Ep 2",
                    linkedDocumentUri = b2.documentUri,
                    comicType = ComicType.MANGA.name
                )
            )

            // 1. Multi-select books -> Webtoon
            val updatedCount = LibraryRepository.updateBooksComicTypeInTransaction(
                db = db,
                documentUris = listOf(b1.documentUri),
                comicType = ComicType.WEBTOON
            )
            assertEquals(1, updatedCount)
            val updatedB1 = libraryDao.getBookOnce(b1.documentUri)!!
            assertEquals(ComicType.WEBTOON, updatedB1.comicTypeEnum())
            assertEquals(ReadingMode.VERTICAL_SCROLL, updatedB1.readingModeEnum())
            // Unselected book untouched
            assertEquals(ComicType.COMIC, libraryDao.getBookOnce(bUnselected.documentUri)!!.comicTypeEnum())
            assertEquals(ReadingMode.FULL_PAGE, libraryDao.getBookOnce(bUnselected.documentUri)!!.readingModeEnum())

            // 2. Multi-select linked guide -> Webtoon
            val guideUpdated = LibraryRepository.updateLinkedGuidesComicTypeInTransaction(
                db = db,
                guideIds = listOf(guideId),
                comicType = ComicType.WEBTOON
            )
            assertEquals(2, guideUpdated)
            assertEquals(ComicType.WEBTOON, libraryDao.getBookOnce(b2.documentUri)!!.comicTypeEnum())
            assertEquals(ReadingMode.VERTICAL_SCROLL, libraryDao.getBookOnce(b2.documentUri)!!.readingModeEnum())
            assertEquals(
                ComicType.WEBTOON.name,
                collectionDao.getAllGuidesOnce().first { it.id == guideId }.comicType
            )
            val stepsAfter = collectionDao.getStepsForGuideOnce(guideId).associateBy { it.id }
            assertEquals(ComicType.WEBTOON.name, stepsAfter[s1]!!.comicType)
            assertEquals(ComicType.WEBTOON.name, stepsAfter[s2]!!.comicType)
        } finally {
            db.close()
        }
    }

    @Test
    fun selectionTopBars_displayAndSelectWebtoonOption() {
        var comicBarWebtoonClicked = false
        var seriesBarWebtoonClicked = false

        composeRule.setContent {
            PanelFlowTheme {
                ProvideAppLocale(language = AppLanguage.ENGLISH) {
                    androidx.compose.foundation.layout.Column {
                        SelectionActionTopBar(
                            selectedCount = 2,
                            allVisibleSelected = false,
                            currentTypeState = SeriesComicTypeState.WEBTOON,
                            onSelectAllVisible = {},
                            onAssignToSeries = {},
                            onLinkToGuide = {},
                            onMarkAsComic = {},
                            onMarkAsManga = {},
                            onMarkAsWebtoon = { comicBarWebtoonClicked = true },
                            onSearchOnComicVine = {},
                            onRemoveFromSeries = {},
                            onDeleteSelected = {},
                            onCancel = {}
                        )
                        SeriesSelectionActionTopBar(
                            selectedCount = 1,
                            allVisibleSelected = false,
                            currentTypeState = SeriesComicTypeState.WEBTOON,
                            onSelectAll = {},
                            onMarkAsComic = {},
                            onMarkAsManga = {},
                            onMarkAsWebtoon = { seriesBarWebtoonClicked = true },
                            onDeleteSelected = {},
                            onCancel = {}
                        )
                    }
                }
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("selection_mark_comic_button").assertIsDisplayed().assertIsNotSelected()
        composeRule.onNodeWithTag("selection_mark_manga_button").assertIsDisplayed().assertIsNotSelected()
        composeRule.onNodeWithTag("selection_mark_webtoon_button").assertIsDisplayed().assertIsSelected().performClick()

        composeRule.onNodeWithTag("series_selection_mark_comic_button").assertIsDisplayed().assertIsNotSelected()
        composeRule.onNodeWithTag("series_selection_mark_manga_button").assertIsDisplayed().assertIsNotSelected()
        composeRule.onNodeWithTag("series_selection_mark_webtoon_button").assertIsDisplayed().assertIsSelected().performClick()

        composeRule.waitForIdle()
        assertTrue(comicBarWebtoonClicked)
        assertTrue(seriesBarWebtoonClicked)
    }

    @Test
    fun selectWidgetReadings_selectsCurrentAndUpToTwoRecentOngoingExcludingFinishedAndUnread() {
        val unread = createBook("uri://unread", "Unread Comic", pageCount = 21, currentPage = 0, lastReadAt = 0L)
        val finished = createBook("uri://finished", "Finished Comic", pageCount = 21, currentPage = 20, lastReadAt = 9_000L)
        val oldest = createBook("uri://oldest", "Oldest Reading", pageCount = 21, currentPage = 2, lastReadAt = 1_000L)
        val recent2 = createBook("uri://recent2", "Second Recent", pageCount = 21, currentPage = 5, lastReadAt = 3_000L)
        val recent1 = createBook("uri://recent1", "First Recent", pageCount = 21, currentPage = 10, lastReadAt = 5_000L)
        val current = createBook("uri://current", "Current Reading", pageCount = 21, currentPage = 15, lastReadAt = 8_000L)

        // Empty case (only unread + finished)
        val emptySnapshot = selectWidgetReadings(listOf(unread, finished))
        assertTrue(emptySnapshot.isEmpty)
        assertNull(emptySnapshot.primary)
        assertTrue(emptySnapshot.secondary.isEmpty())

        // Single ongoing reading
        val singleSnapshot = selectWidgetReadings(listOf(unread, current))
        assertFalse(singleSnapshot.isEmpty)
        val singlePrimary = singleSnapshot.primary!!
        assertEquals("Current Reading", singlePrimary.title)
        assertEquals(75, singlePrimary.percent)
        assertTrue(singleSnapshot.secondary.isEmpty())

        // Full case: current + 2 next most recent ongoing (excludes oldest, finished, unread)
        val fullSnapshot = selectWidgetReadings(listOf(unread, finished, oldest, recent2, recent1, current))
        val fullPrimary = fullSnapshot.primary!!
        assertEquals("Current Reading", fullPrimary.title)
        assertEquals(75, fullPrimary.percent)
        assertEquals(2, fullSnapshot.secondary.size)
        assertEquals("First Recent", fullSnapshot.secondary[0].title)
        assertEquals(50, fullSnapshot.secondary[0].percent)
        assertEquals("Second Recent", fullSnapshot.secondary[1].title)
        assertEquals(25, fullSnapshot.secondary[1].percent)
    }

    @Test
    fun widgetRemoteViews_rendersEmptySingleAndThreeReadingsWithCoverBitmap() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val coverFile = File(context.cacheDir, "test_widget_cover.png")
        val sampleBmp = Bitmap.createBitmap(80, 120, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.BLUE)
        }
        FileOutputStream(coverFile).use { out ->
            sampleBmp.compress(Bitmap.CompressFormat.PNG, 90, out)
        }
        sampleBmp.recycle()

        try {
            val parent = FrameLayout(context)

            // 1. Empty state
            val emptyRv = ReadingProgressWidgetProvider.buildRemoteViews(
                context = context,
                appWidgetId = 1,
                snapshot = selectWidgetReadings(emptyList())
            )
            val emptyView = emptyRv.apply(context, parent)
            assertEquals(View.VISIBLE, emptyView.findViewById<View>(R.id.widget_empty_state).visibility)
            assertEquals(View.GONE, emptyView.findViewById<View>(R.id.widget_content_container).visibility)

            // 2. Ongoing reading hero card matching screenshot (Continue reading, Title, Page X of Y) + DARK theme
            val b1 = createBook(
                uri = "uri://b1",
                title = "Batman - White Knight #007",
                pageCount = 24,
                currentPage = 0,
                lastReadAt = 5_000L,
                coverPath = coverFile.absolutePath
            )
            val darkRv = ReadingProgressWidgetProvider.buildRemoteViews(
                context = context,
                appWidgetId = 2,
                snapshot = selectWidgetReadings(listOf(b1)),
                themeMode = com.example.model.AppThemeMode.DARK
            )
            val darkView = darkRv.apply(context, parent)
            assertEquals(View.GONE, darkView.findViewById<View>(R.id.widget_empty_state).visibility)
            assertEquals(View.VISIBLE, darkView.findViewById<View>(R.id.widget_content_container).visibility)
            assertEquals("Continue reading", darkView.findViewById<TextView>(R.id.widget_primary_eyebrow).text.toString())
            val darkTitleView = darkView.findViewById<TextView>(R.id.widget_primary_title)
            assertEquals("Batman - White Knight #007", darkTitleView.text.toString())
            assertEquals(Color.WHITE, darkTitleView.currentTextColor)
            assertEquals("Page 1 of 24", darkView.findViewById<TextView>(R.id.widget_primary_progress_text).text.toString())

            // 3. Light / White theme mode
            val lightRv = ReadingProgressWidgetProvider.buildRemoteViews(
                context = context,
                appWidgetId = 3,
                snapshot = selectWidgetReadings(listOf(b1)),
                themeMode = com.example.model.AppThemeMode.LIGHT
            )
            val lightView = lightRv.apply(context, parent)
            val lightTitleView = lightView.findViewById<TextView>(R.id.widget_primary_title)
            assertEquals(Color.parseColor("#FF12151C"), lightTitleView.currentTextColor)

            // 4. Automatic (System) theme mode resolves without error
            val autoRv = ReadingProgressWidgetProvider.buildRemoteViews(
                context = context,
                appWidgetId = 4,
                snapshot = selectWidgetReadings(listOf(b1)),
                themeMode = com.example.model.AppThemeMode.SYSTEM
            )
            val autoView = autoRv.apply(context, parent)
            assertEquals(View.VISIBLE, autoView.findViewById<View>(R.id.widget_content_container).visibility)

            val roundedCover = ReadingProgressWidgetProvider.decodeRoundedWidgetCoverBitmap(
                coverPath = coverFile.absolutePath,
                targetWidth = 280,
                targetHeight = 420,
                cornerRadius = 6f
            )
            assertNotNull(roundedCover)
            assertEquals(280, roundedCover!!.width)
            assertEquals(420, roundedCover.height)
            roundedCover.recycle()
        } finally {
            coverFile.delete()
        }
    }
}
