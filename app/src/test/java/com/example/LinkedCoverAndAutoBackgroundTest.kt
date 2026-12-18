package com.example

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color as AndroidColor
import android.graphics.Paint
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.example.data.local.CollectionComicEntity
import com.example.data.local.ComicBookEntity
import com.example.data.local.ComicLinkEntity
import com.example.data.local.ReaderPreferences
import com.example.data.local.ReadingGuideStepEntity
import com.example.model.ReadingMode
import com.example.ui.library.PreferencesBottomSheet
import com.example.ui.library.buildLinkedMetadataCoverUrlMap
import com.example.ui.library.resolveLinkedMetadataCoverUrl
import com.example.ui.reader.PageDominantColorExtractor
import com.example.ui.reader.ReaderScreen
import com.example.ui.reader.ReaderUiState
import com.example.ui.theme.PanelFlowTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class LinkedCoverAndAutoBackgroundTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun makeBook(
        uri: String = "content://comics/issue1.cbz",
        coverPath: String? = "/cache/page1_v2_abc.jpg",
        hasCustomCover: Boolean = false
    ) = ComicBookEntity(
        documentUri = uri,
        folderUri = "content://folders/comics",
        fileName = "issue1.cbz",
        title = "Amazing Spider-Man #1",
        format = "CBZ",
        pageCount = 24,
        fileSizeBytes = 1024L,
        lastModifiedAt = 1000L,
        coverPath = coverPath,
        hasCustomCover = hasCustomCover
    )

    private fun makeSolidBitmap(width: Int, height: Int, color: Int): Bitmap {
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        bmp.eraseColor(color)
        return bmp
    }

    @Test
    fun buildLinkedMetadataCoverUrlMap_resolvesComicVineAndMangaUpdatesCovers() {
        val comicVineComic = CollectionComicEntity(
            id = 10L,
            title = "Spider-Man #1",
            seriesName = "Spider-Man",
            source = "COMIC_VINE",
            coverUrl = "https://comicvine.gamespot.com/covers/sm1.jpg",
            linkedDocumentUri = "content://comics/sm1.cbz"
        )
        val mangaUpdatesComic = CollectionComicEntity(
            id = 11L,
            title = "One Piece Vol. 1",
            seriesName = "One Piece",
            source = "MANGA_UPDATES",
            coverUrl = "https://cdn.mangaupdates.com/covers/op1.jpg",
            customCoverUrl = "https://cdn.mangaupdates.com/covers/op1_hd.jpg"
        )
        val guideStep = ReadingGuideStepEntity(
            id = 20L,
            guideId = 1L,
            sortOrder = 1,
            title = "Civil War #1",
            coverUrl = "https://comicvine.gamespot.com/covers/cw1.jpg",
            linkedDocumentUri = "content://comics/cw1.cbz"
        )
        val linkToManga = ComicLinkEntity(
            id = 30L,
            documentUri = "content://comics/op1.cbz",
            collectionComicId = 11L,
            guideStepId = null,
            updatedAt = 5000L
        )

        val map = buildLinkedMetadataCoverUrlMap(
            comics = listOf(comicVineComic, mangaUpdatesComic),
            steps = listOf(guideStep),
            links = listOf(linkToManga)
        )

        assertEquals("https://comicvine.gamespot.com/covers/sm1.jpg", map["content://comics/sm1.cbz"])
        assertEquals("https://cdn.mangaupdates.com/covers/op1_hd.jpg", map["content://comics/op1.cbz"])
        assertEquals("https://comicvine.gamespot.com/covers/cw1.jpg", map["content://comics/cw1.cbz"])
    }

    @Test
    fun resolveLinkedMetadataCoverUrl_respectsUserCustomCoverPriority() {
        val downloadedUrl = "https://comicvine.gamespot.com/covers/batman1.jpg"
        val defaultCoverBook = makeBook(hasCustomCover = false)
        val customCoverBook = makeBook(hasCustomCover = true)

        assertEquals(downloadedUrl, resolveLinkedMetadataCoverUrl(defaultCoverBook, downloadedUrl))
        assertNull(resolveLinkedMetadataCoverUrl(customCoverBook, downloadedUrl))
        assertNull(resolveLinkedMetadataCoverUrl(defaultCoverBook, "   "))
    }

    @Test
    fun predominantColorExtractor_matchesYellowAndBluePagesAccurately() {
        // Predominantly yellow page with a small black panel border in the center
        val yellowBmp = makeSolidBitmap(240, 360, AndroidColor.rgb(245, 215, 45))
        val yellowCanvas = Canvas(yellowBmp)
        val paint = Paint().apply { color = AndroidColor.rgb(20, 20, 20) }
        yellowCanvas.drawRect(80f, 120f, 160f, 220f, paint)

        val yellowResult = PageDominantColorExtractor.extractPredominantColor(yellowBmp)
        assertNotNull(yellowResult)
        assertTrue("Expected high red for yellow: $yellowResult", yellowResult!!.red > 0.85f)
        assertTrue("Expected high green for yellow: $yellowResult", yellowResult.green > 0.75f)
        assertTrue("Expected low blue for yellow: $yellowResult", yellowResult.blue < 0.30f)

        // Next page: predominantly blue
        val blueBmp = makeSolidBitmap(240, 360, AndroidColor.rgb(35, 110, 230))
        val blueResult = PageDominantColorExtractor.extractPredominantColor(blueBmp)
        assertNotNull(blueResult)
        assertTrue("Expected low red for blue: $blueResult", blueResult!!.red < 0.25f)
        assertTrue("Expected high blue for blue: $blueResult", blueResult.blue > 0.80f)

        // Null / recycled bitmaps return null safely
        assertNull(PageDominantColorExtractor.extractPredominantColor(null))
        yellowBmp.recycle()
        assertNull(PageDominantColorExtractor.extractPredominantColor(yellowBmp))
        blueBmp.recycle()
    }

    @Test
    fun preferencesDefaultAutoPageBackgroundIsEnabledAndToggleableInSheet() {
        assertTrue(ReaderPreferences().autoPageBackgroundColor)

        composeRule.setContent {
            var prefs by remember { mutableStateOf(ReaderPreferences()) }
            PanelFlowTheme {
                PreferencesBottomSheet(
                    preferences = prefs,
                    onDismiss = {},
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
                    onAutoPageBackgroundColorChange = { enabled ->
                        prefs = prefs.copy(autoPageBackgroundColor = enabled)
                    }
                )
            }
        }

        val toggle = composeRule.onNodeWithTag("prefs_auto_page_background_switch")
        toggle.performScrollTo()
        toggle.assertIsDisplayed()
        toggle.assertIsOn()
        toggle.performClick()
        composeRule.waitForIdle()
        toggle.assertIsOff()
    }

    @Test
    fun readerQuickSettingsExposesAutoPageBackgroundToggle() {
        val pageBitmap = makeSolidBitmap(200, 300, AndroidColor.rgb(250, 220, 40))
        var latestEnabled = true

        composeRule.setContent {
            var enabled by remember { mutableStateOf(true) }
            PanelFlowTheme {
                ReaderScreen(
                    state = ReaderUiState(
                        documentUri = "content://comics/test.cbz",
                        title = "Test Comic",
                        readingMode = ReadingMode.FULL_PAGE,
                        pageCount = 2,
                        currentPage = 0,
                        bitmap = pageBitmap,
                        isLoading = false,
                        autoPageBackgroundColor = enabled
                    ),
                    onBack = {},
                    onStepNext = {},
                    onStepPrev = {},
                    onJumpToPage = {},
                    onReadingModeChange = {},
                    onComicTypeChange = {},
                    onToggleFullPagePeek = {},
                    onTogglePanelGuides = {},
                    onToggleDimOutside = {},
                    onToggleAutoRotateWidePanels = {},
                    onPanelSwipeActionChange = {},
                    onDoubleTapZoomChange = {},
                    onPageTurnAnimationChange = {},
                    onPanelTransitionAnimatedChange = {},
                    onAutoPageBackgroundColorChange = {
                        enabled = it
                        latestEnabled = it
                    },
                    onGetCachedPageThumbnail = { null },
                    onLoadPageThumbnail = { null },
                    onToggleGuidedMode = {},
                    onClearDirectionToast = {},
                    onEnterPanelEditMode = {},
                    onClosePanelEditMode = {},
                    onSelectEditPanel = {},
                    onUpdateEditPanel = { _, _ -> },
                    onAddEditPanel = {},
                    onNudgeEditPanel = { _, _ -> },
                    onScaleEditPanel = {},
                    onMoveEditPanelOrder = {},
                    onDeleteEditPanel = {},
                    onRedetectEditPanels = {},
                    onSaveEditedPanels = {}
                )
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("reader_settings_button").performClick()
        composeRule.waitForIdle()

        val readerSwitch = composeRule.onNodeWithTag("setting_auto_page_background")
        readerSwitch.performScrollTo()
        readerSwitch.assertIsDisplayed()
        readerSwitch.assertIsOn()
        readerSwitch.performClick()
        composeRule.waitForIdle()
        readerSwitch.assertIsOff()
        assertEquals(false, latestEnabled)

        pageBitmap.recycle()
    }
}
