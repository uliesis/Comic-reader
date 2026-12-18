package com.example

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToKey
import androidx.test.core.app.ApplicationProvider
import com.example.data.library.AchievementExtraContext
import com.example.data.library.ReadingAchievementId
import com.example.data.library.ReadingStatsCalculator
import com.example.data.library.ReadingStatsSummary
import com.example.data.local.AppDatabase
import com.example.data.local.ReaderPreferences
import com.example.data.local.ReadingDailyStatsEntity
import com.example.data.local.ReadingHistoryEntity
import com.example.data.translation.TranslationGlossaryManager
import com.example.model.ReadingMode
import com.example.ui.detail.ComicDetailScreen
import com.example.ui.detail.ComicDetailUiState
import com.example.ui.library.PreferencesBottomSheet
import com.example.ui.reader.PageMarginCropDetector
import com.example.ui.reader.ReaderScreen
import com.example.ui.reader.ReaderUiState
import com.example.ui.stats.ReadingStatsScreen
import com.example.ui.stats.ReadingStatsUiState
import com.example.ui.theme.PanelFlowTheme
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Calendar

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SixUpgradesVerificationTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun makeBorderedBitmap(
        width: Int,
        height: Int,
        marginX: Int,
        marginY: Int,
        borderColor: Int,
        artColor: Int
    ): Bitmap {
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val pixels = IntArray(width * height) { idx ->
            val x = idx % width
            val y = idx / width
            if (x in marginX until (width - marginX) && y in marginY until (height - marginY)) {
                artColor
            } else {
                borderColor
            }
        }
        bmp.setPixels(pixels, 0, width, 0, 0, width, height)
        return bmp
    }

    @Test
    fun pageMarginCropDetector_trimsWhiteAndBlackMarginsAndPreservesFullBleedAndSpine() {
        // 1) White 10% margins on all sides
        val whiteBorderBmp = makeBorderedBitmap(
            width = 200,
            height = 300,
            marginX = 20,
            marginY = 30,
            borderColor = AndroidColor.WHITE,
            artColor = AndroidColor.rgb(40, 110, 210)
        )
        val whiteBounds = PageMarginCropDetector.detectContentBounds(whiteBorderBmp)
        assertTrue(PageMarginCropDetector.isEffectivelyCropped(whiteBounds))
        assertTrue("Expected left margin trimmed (~0.092), got ${whiteBounds.left}", whiteBounds.left in 0.06f..0.11f)
        assertTrue("Expected right margin trimmed (~0.908), got ${whiteBounds.right}", whiteBounds.right in 0.89f..0.94f)
        assertTrue("Expected top margin trimmed (~0.092), got ${whiteBounds.top}", whiteBounds.top in 0.06f..0.11f)
        assertTrue("Expected bottom margin trimmed (~0.908), got ${whiteBounds.bottom}", whiteBounds.bottom in 0.89f..0.94f)

        // 2) Black margins with spine edge preservation (left page keeps right edge = 1.0f)
        val blackBorderBmp = makeBorderedBitmap(
            width = 200,
            height = 300,
            marginX = 24,
            marginY = 30,
            borderColor = AndroidColor.BLACK,
            artColor = AndroidColor.rgb(230, 180, 40)
        )
        val leftSpreadBounds = PageMarginCropDetector.detectContentBounds(
            bitmap = blackBorderBmp,
            preserveRightEdge = true
        )
        assertEquals(1f, leftSpreadBounds.right, 0.0001f)
        assertTrue(leftSpreadBounds.left > 0.07f)

        val rightSpreadBounds = PageMarginCropDetector.detectContentBounds(
            bitmap = blackBorderBmp,
            preserveLeftEdge = true
        )
        assertEquals(0f, rightSpreadBounds.left, 0.0001f)
        assertTrue(rightSpreadBounds.right < 0.93f)

        // 3) Full-bleed page with varied edge art stays untouched (0, 0, 1, 1)
        val fullBleed = Bitmap.createBitmap(200, 300, Bitmap.Config.ARGB_8888)
        val fbPixels = IntArray(200 * 300) { idx ->
            val x = idx % 200
            val y = idx / 200
            if (((x / 10) + (y / 10)) % 2 == 0) AndroidColor.RED else AndroidColor.BLUE
        }
        fullBleed.setPixels(fbPixels, 0, 200, 0, 0, 200, 300)
        val fbBounds = PageMarginCropDetector.detectContentBounds(fullBleed)
        assertFalse("Expected full-bleed uncropped, got $fbBounds", PageMarginCropDetector.isEffectivelyCropped(fbBounds))
        assertEquals(PageMarginCropDetector.FULL_PAGE_BOUNDS, fbBounds)
    }

    @Test
    fun preferencesAndReaderQuickSettings_exposeAutoMarginCropSwitch() {
        var latestPrefCrop = false
        composeRule.setContent {
            PanelFlowTheme {
                var prefs by remember { mutableStateOf(ReaderPreferences(autoMarginCrop = false)) }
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
                    onAutoMarginCropChange = { enabled ->
                        latestPrefCrop = enabled
                        prefs = prefs.copy(autoMarginCrop = enabled)
                    }
                )
            }
        }

        composeRule.onNodeWithTag("prefs_auto_margin_crop_switch")
            .performScrollTo()
            .assertIsDisplayed()
            .assertIsOff()
            .performClick()

        composeRule.waitForIdle()
        assertTrue(latestPrefCrop)
        composeRule.onNodeWithTag("prefs_auto_margin_crop_switch").assertIsOn()
    }

    @Test
    fun readerQuickSettings_togglesAutoMarginCrop() {
        val sampleBmp = Bitmap.createBitmap(100, 150, Bitmap.Config.ARGB_8888)
        var readerCrop = false
        composeRule.setContent {
            PanelFlowTheme {
                var state by remember {
                    mutableStateOf(
                        ReaderUiState(
                            documentUri = "content://comics/test.cbz",
                            title = "Test Comic",
                            readingMode = ReadingMode.FULL_PAGE,
                            pageCount = 1,
                            currentPage = 0,
                            bitmap = sampleBmp,
                            isLoading = false,
                            autoMarginCrop = false
                        )
                    )
                }
                ReaderScreen(
                    state = state,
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
                    onAutoMarginCropChange = { enabled ->
                        readerCrop = enabled
                        state = state.copy(autoMarginCrop = enabled)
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

        composeRule.onNodeWithTag("reader_settings_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("setting_auto_margin_crop")
            .performScrollTo()
            .assertIsDisplayed()
            .assertIsOff()
            .performClick()

        composeRule.waitForIdle()
        assertTrue(readerCrop)
        composeRule.onNodeWithTag("setting_auto_margin_crop").assertIsOn()
    }

    @Test
    fun statsScreen_showsSettingsButtonAndCapsHistoryToLast5Comics() {
        val eightHistoryItems = (1..8).map { i ->
            ReadingHistoryEntity(
                documentUri = "content://comics/book_$i.cbz",
                title = "Comic Issue #$i",
                seriesName = "Series $i",
                pagesRead = 20,
                totalPages = 20,
                isFinished = true,
                readingTimeMs = 600_000L,
                lastReadAt = 1_700_000_000_000L + i * 1000L
            )
        }
        var settingsClicked = false
        composeRule.setContent {
            PanelFlowTheme {
                ReadingStatsScreen(
                    state = ReadingStatsUiState(
                        summary = ReadingStatsSummary(
                            totalFinishedComics = 8,
                            totalPagesRead = 160,
                            historyItems = eightHistoryItems,
                            hasAnyData = true
                        )
                    ),
                    onBack = null,
                    onOpenSettings = { settingsClicked = true },
                    onSelectPeriod = {},
                    onSaveGoals = {},
                    onOpenYearlyRecap = {},
                    onOpenMonthlyRecap = {},
                    onDismissAchievementDialog = {},
                    onOpenGuide = {},
                    onClearStats = {}
                )
            }
        }

        composeRule.onNodeWithTag("stats_settings_button")
            .assertIsDisplayed()
            .performClick()
        assertTrue(settingsClicked)

        composeRule.onNodeWithTag("stats_lazy_column")
            .performScrollToKey("history_header")
        composeRule.onNodeWithTag("stats_history_section_count")
            .assertIsDisplayed()
            .assertTextEquals("5/5")
    }

    @Test
    fun readingStatsCalculator_evaluatesAll18AchievementsIncluding12NewOnes() {
        assertEquals(18, ReadingAchievementId.entries.size)

        // Build 30 consecutive daily stats ending on a Sunday so 30-day streak & Saturday+Sunday weekend combo unlock,
        // with one day at 105 pages (Super Marathon) and total >= 1000 pages.
        val cal = Calendar.getInstance().apply {
            set(2026, Calendar.JUNE, 14, 6, 30, 0) // Sunday 06:30 AM (Early Bird!)
            set(Calendar.MILLISECOND, 0)
        }
        val earlyMorningSundayMs = cal.timeInMillis
        val dailyStats = (0 until 30).map { offset ->
            val dayCal = Calendar.getInstance().apply {
                timeInMillis = earlyMorningSundayMs
                add(Calendar.DAY_OF_YEAR, -offset)
            }
            val ms = dayCal.timeInMillis
            ReadingDailyStatsEntity(
                dayKey = ReadingStatsCalculator.formatDayKey(ms),
                yearMonth = ReadingStatsCalculator.formatYearMonth(ms),
                pagesRead = if (offset == 0) 105 else 35,
                readingTimeMs = 900_000L
            )
        }
        val history = (1..50).map { idx ->
            ReadingHistoryEntity(
                documentUri = "content://comics/item_$idx.cbz",
                title = "Issue #$idx",
                seriesName = "Series ${(idx - 1) % 12 + 1}",
                pagesRead = 22,
                totalPages = 22,
                isFinished = true,
                readingTimeMs = 600_000L,
                lastReadAt = if (idx == 1) earlyMorningSundayMs else earlyMorningSundayMs - idx * 3_600_000L,
                finishedAt = if (idx == 1) earlyMorningSundayMs else earlyMorningSundayMs - idx * 3_600_000L
            )
        }
        val summary = ReadingStatsCalculator.computeSummary(
            history = history,
            dailyStats = dailyStats,
            nowMs = earlyMorningSundayMs
        )
        val extra = AchievementExtraContext(
            completedGuidesCount = 1,
            ratedComicsCount = 10,
            hasReadComic = true,
            hasReadManga = true
        )
        val results = ReadingStatsCalculator.evaluateAchievements(
            summary = summary,
            persistedRecords = emptyMap(),
            extraContext = extra
        )

        assertEquals(18, results.size)
        val unlockedIds = results.filter { it.isUnlocked }.map { it.id }.toSet()
        assertTrue(ReadingAchievementId.COMICS_10 in unlockedIds)
        assertTrue(ReadingAchievementId.COMICS_50 in unlockedIds)
        assertTrue(ReadingAchievementId.PAGES_500 in unlockedIds)
        assertTrue(ReadingAchievementId.PAGES_1000 in unlockedIds)
        assertTrue(ReadingAchievementId.STREAK_30_DAYS in unlockedIds)
        assertTrue(ReadingAchievementId.EARLY_BIRD in unlockedIds)
        assertTrue(ReadingAchievementId.WEEKEND_READER in unlockedIds)
        assertTrue(ReadingAchievementId.SUPER_MARATHON_100 in unlockedIds)
        assertTrue(ReadingAchievementId.MULTIVERSE_10_SERIES in unlockedIds)
        assertTrue(ReadingAchievementId.GUIDE_COMPLETED in unlockedIds)
        assertTrue(ReadingAchievementId.CRITIC_10_RATINGS in unlockedIds)
        assertTrue(ReadingAchievementId.DUAL_FORMAT in unlockedIds)
    }

    @Test
    fun comicDetailScreen_rendersDownloadedCoverWhenNoCustomCoverSet() {
        composeRule.setContent {
            PanelFlowTheme {
                ComicDetailScreen(
                    state = ComicDetailUiState(
                        isLoading = false,
                        documentUri = "content://comics/batman1.cbz",
                        title = "Batman #1",
                        seriesName = "Batman",
                        remoteCoverUrl = "https://comicvine.gamespot.com/covers/batman1.jpg",
                        localCoverPath = "/nonexistent/local.jpg",
                        hasCustomCover = false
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

        composeRule.onNodeWithTag("comic_detail_cover").assertIsDisplayed()
    }

    @Test
    fun expandedIdiomGlossaries_loadCleanlyWithOver100EnEsEntries() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val dao = AppDatabase.getInstance(app).userIdiomDao()
        val manager = TranslationGlossaryManager(app, dao)

        val enEs = manager.getPreloadedIdioms("en", "es")
        val jaEs = manager.getPreloadedIdioms("ja", "es")
        val esEn = manager.getPreloadedIdioms("es", "en")

        assertTrue("Expected >= 120 en->es idioms, got ${enEs.size}", enEs.size >= 120)
        assertTrue("Expected >= 60 ja->es idioms, got ${jaEs.size}", jaEs.size >= 60)
        assertTrue("Expected >= 60 es->en idioms, got ${esEn.size}", esEn.size >= 60)

        assertTrue(enEs.all { it.source.isNotBlank() && it.target.isNotBlank() })
        assertTrue(jaEs.all { it.source.isNotBlank() && it.target.isNotBlank() })
        assertTrue(esEn.all { it.source.isNotBlank() && it.target.isNotBlank() })
        assertTrue(enEs.any { it.source == "not on my watch" && it.target.isNotBlank() })
        assertTrue(jaEs.any { it.source == "油断するな" && it.target.isNotBlank() })
        assertTrue(esEn.any { it.source == "sobre mi cadáver" && it.target.isNotBlank() })
    }
}
