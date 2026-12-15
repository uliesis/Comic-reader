package com.example

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.example.data.library.AchievementRecord
import com.example.data.library.ReadingAchievementId
import com.example.data.library.ReadingStatsCalculator
import com.example.data.library.YearlyRecapCalculator
import com.example.data.local.ComicBookEntity
import com.example.data.local.ReadingDailyStatsEntity
import com.example.data.local.ReadingHistoryEntity
import com.example.model.AppLanguage
import com.example.ui.i18n.AppLocaleManager
import com.example.ui.i18n.ProvideAppLocale
import com.example.ui.stats.ReadingStatsScreen
import com.example.ui.stats.ReadingStatsUiState
import com.example.ui.stats.RecapShareCardPayload
import com.example.ui.stats.RecapSharePalette
import com.example.ui.stats.YearlyRecapScreen
import com.example.ui.stats.YearlyRecapShareRenderer
import com.example.ui.theme.PanelFlowTheme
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
import java.io.FileOutputStream
import java.util.Calendar

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class YearlyRecapTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        AppLocaleManager.persistLanguageSync(context, AppLanguage.SPANISH)
    }

    @After
    fun tearDown() {
        AppLocaleManager.persistLanguageSync(context, AppLanguage.ENGLISH)
    }

    private fun calMs(year: Int, month: Int, day: Int, hour: Int = 14): Long {
        return Calendar.getInstance().apply {
            set(year, month, day, hour, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }

    private fun daily(ms: Long, pages: Int, minutes: Int): ReadingDailyStatsEntity {
        return ReadingDailyStatsEntity(
            dayKey = ReadingStatsCalculator.formatDayKey(ms),
            yearMonth = ReadingStatsCalculator.formatYearMonth(ms),
            pagesRead = pages,
            readingTimeMs = minutes * 60_000L
        )
    }

    private fun createTempCoverImage(): File {
        val file = File(context.cacheDir, "test_cover_${System.nanoTime()}.png")
        val bmp = Bitmap.createBitmap(120, 180, Bitmap.Config.ARGB_8888)
        bmp.eraseColor(android.graphics.Color.rgb(220, 50, 40))
        FileOutputStream(file).use { out ->
            bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
        }
        bmp.recycle()
        return file
    }

    @Test
    fun `yearly recap computes all 8 metrics selectable years and empty year accurately`() {
        val coverFile = createTempCoverImage()
        try {
            val now2026 = calMs(2026, Calendar.DECEMBER, 15)
            // Data in 2024 and 2026 (2025 has NO data)
            val d2024 = calMs(2024, Calendar.MARCH, 10)
            val feb1 = calMs(2026, Calendar.FEBRUARY, 1)
            val feb2 = calMs(2026, Calendar.FEBRUARY, 2)
            val feb3 = calMs(2026, Calendar.FEBRUARY, 3)
            val feb4 = calMs(2026, Calendar.FEBRUARY, 4)
            val jun10 = calMs(2026, Calendar.JUNE, 10)
            val jun11 = calMs(2026, Calendar.JUNE, 11)

            val dailyStats = listOf(
                daily(d2024, pages = 30, minutes = 40),
                daily(feb1, pages = 10, minutes = 15),
                daily(feb2, pages = 25, minutes = 30),
                daily(feb3, pages = 15, minutes = 20),
                daily(feb4, pages = 10, minutes = 15), // Feb total = 60, streak = 4 days
                daily(jun10, pages = 55, minutes = 60), // Best day = 55 pages
                daily(jun11, pages = 20, minutes = 25)  // Jun total = 75 -> Best month = June
            )
            val history = listOf(
                ReadingHistoryEntity(
                    documentUri = "file:///old.cbz",
                    title = "Old 01",
                    seriesName = "OldSeries",
                    totalPages = 30,
                    pagesRead = 30,
                    readingTimeMs = 40 * 60_000L,
                    lastReadAt = d2024,
                    finishedAt = d2024,
                    isFinished = true
                ),
                ReadingHistoryEntity(
                    documentUri = "file:///bat1.cbz",
                    title = "Batman 01",
                    seriesName = "Batman",
                    totalPages = 40,
                    pagesRead = 40,
                    readingTimeMs = 90 * 60_000L,
                    lastReadAt = jun10,
                    finishedAt = feb2,
                    isFinished = true
                ),
                ReadingHistoryEntity(
                    documentUri = "file:///bat2.cbz",
                    title = "Batman 02",
                    seriesName = "Batman",
                    totalPages = 45,
                    pagesRead = 45,
                    readingTimeMs = 50 * 60_000L,
                    lastReadAt = jun11,
                    finishedAt = jun11,
                    isFinished = true
                ),
                ReadingHistoryEntity(
                    documentUri = "file:///saga1.cbz",
                    title = "Saga 01",
                    seriesName = "Saga",
                    totalPages = 50,
                    pagesRead = 50,
                    readingTimeMs = 25 * 60_000L,
                    lastReadAt = feb4,
                    finishedAt = feb4,
                    isFinished = true
                )
            )
            val books = listOf(
                ComicBookEntity(
                    documentUri = "file:///bat1.cbz",
                    folderUri = "folder://1",
                    title = "Batman 01",
                    fileName = "Batman 01.cbz",
                    format = "CBZ",
                    fileSizeBytes = 100L,
                    pageCount = 40,
                    coverPath = coverFile.absolutePath
                )
            )
            val achievements = mapOf(
                ReadingAchievementId.FIRST_COMIC to AchievementRecord(unlockedAtMs = feb2, dialogShown = true),
                ReadingAchievementId.MARATHON_50 to AchievementRecord(unlockedAtMs = jun10, dialogShown = true),
                ReadingAchievementId.NIGHT_READER to AchievementRecord(unlockedAtMs = d2024, dialogShown = true)
            )

            // Selectable years should include only 2024 and 2026 (NOT 2025)
            val years = YearlyRecapCalculator.computeSelectableYears(history, dailyStats, nowMs = now2026)
            assertEquals(listOf(2024, 2026), years)

            // Recap for 2026
            val recap2026 = YearlyRecapCalculator.computeRecapForYear(
                year = 2026,
                history = history,
                dailyStats = dailyStats,
                books = books,
                persistedAchievements = achievements
            )
            assertTrue(recap2026.hasData)
            assertEquals(3, recap2026.finishedComics)
            assertEquals(135, recap2026.pagesRead)
            assertEquals(165, recap2026.minutesRead)
            assertNotNull(recap2026.topSeries)
            assertEquals("Batman", recap2026.topSeries!!.seriesName)
            assertEquals(coverFile.absolutePath, recap2026.topSeries!!.coverPath)
            assertEquals(6, recap2026.bestMonth!!.monthNumber)
            assertEquals(75, recap2026.bestMonth!!.pagesRead)
            assertEquals("2026-06-10", recap2026.bestDay!!.dayKey)
            assertEquals(55, recap2026.bestDay!!.pagesRead)
            assertEquals(4, recap2026.longestStreakDays)
            assertEquals(
                listOf(ReadingAchievementId.FIRST_COMIC, ReadingAchievementId.MARATHON_50),
                recap2026.unlockedAchievements
            )

            // Empty year 2025
            val recap2025 = YearlyRecapCalculator.computeRecapForYear(
                year = 2025,
                history = history,
                dailyStats = dailyStats,
                books = books,
                persistedAchievements = achievements
            )
            assertFalse(recap2025.hasData)
        } finally {
            coverFile.delete()
        }
    }

    @Test
    fun `share renderer creates 1080x1920 png via FileProvider and builds ACTION_SEND chooser intent`() {
        val coverFile = createTempCoverImage()
        try {
            val normalPayload = RecapShareCardPayload(
                cardIndex = 3,
                year = 2026,
                headerLabel = "Serie con más lectura",
                heroText = "Batman",
                shortDescription = "85 páginas",
                supportingLines = listOf("2/2 terminados"),
                coverPath = coverFile.absolutePath,
                palette = RecapSharePalette(
                    bgTop = Color(0xFFD6E4FF),
                    bgBottom = Color(0xFFFDFBFF),
                    cardSurface = Color.White,
                    accent = Color(0xFF1976D2),
                    onBackground = Color(0xFF1A1C1E),
                    mutedText = Color(0xFF5A5F66),
                    borderColor = Color(0xFFCBD5E1)
                ),
                eInkMode = false
            )

            val bitmap = YearlyRecapShareRenderer.renderCardBitmap(normalPayload)
            assertEquals(1080, bitmap.width)
            assertEquals(1920, bitmap.height)

            val contentUri = YearlyRecapShareRenderer.saveBitmapToCacheAndGetUri(
                context = context,
                bitmap = bitmap,
                year = 2026,
                cardIndex = 3
            )
            bitmap.recycle()

            assertEquals("content", contentUri.scheme)
            assertEquals("${context.packageName}.fileprovider", contentUri.authority)
            val savedFile = File(context.cacheDir, "recap_shares/panelflow_recap_2026_card_4.png")
            assertTrue(savedFile.exists())
            assertTrue(savedFile.length() > 1000L)

            val chooserIntent = YearlyRecapShareRenderer.buildShareChooserIntent(
                contentUri = contentUri,
                chooserTitle = "Compartir tu año en PanelFlow"
            )
            assertEquals(Intent.ACTION_CHOOSER, chooserIntent.action)
            val innerIntent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                chooserIntent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
            } else {
                @Suppress("DEPRECATION")
                chooserIntent.getParcelableExtra(Intent.EXTRA_INTENT)
            }
            assertNotNull(innerIntent)
            assertEquals(Intent.ACTION_SEND, innerIntent!!.action)
            assertEquals("image/png", innerIntent.type)
            assertTrue((innerIntent.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION) != 0)
            val streamUri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                innerIntent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
            } else {
                @Suppress("DEPRECATION")
                innerIntent.getParcelableExtra(Intent.EXTRA_STREAM)
            }
            assertEquals(contentUri, streamUri)

            // E-Ink mode generates strictly monochrome 1080x1920 bitmap
            val eInkPayload = normalPayload.copy(
                palette = RecapSharePalette(
                    bgTop = Color.White,
                    bgBottom = Color.White,
                    cardSurface = Color.White,
                    accent = Color.Black,
                    onBackground = Color.Black,
                    mutedText = Color.Black,
                    borderColor = Color.Black
                ),
                eInkMode = true
            )
            val eInkBmp = YearlyRecapShareRenderer.renderCardBitmap(eInkPayload)
            assertEquals(1080, eInkBmp.width)
            assertEquals(1920, eInkBmp.height)
            // Sample grid across image to confirm R == G == B (strict monochrome/grayscale)
            for (y in 0 until eInkBmp.height step 120) {
                for (x in 0 until eInkBmp.width step 120) {
                    val px = eInkBmp.getPixel(x, y)
                    val r = android.graphics.Color.red(px)
                    val g = android.graphics.Color.green(px)
                    val b = android.graphics.Color.blue(px)
                    assertEquals("Expected grayscale pixel at ($x,$y)", r, g)
                    assertEquals("Expected grayscale pixel at ($x,$y)", g, b)
                }
            }
            eInkBmp.recycle()
        } finally {
            coverFile.delete()
        }
    }

    @Test
    fun `stats screen exposes yearly recap button and recap screen switches years and shares`() {
        val recap2026 = YearlyRecapCalculator.computeRecapForYear(
            year = 2026,
            history = listOf(
                ReadingHistoryEntity(
                    documentUri = "file:///a.cbz",
                    title = "Batman 01",
                    seriesName = "Batman",
                    totalPages = 24,
                    pagesRead = 24,
                    readingTimeMs = 45 * 60_000L,
                    lastReadAt = calMs(2026, Calendar.MAY, 5),
                    finishedAt = calMs(2026, Calendar.MAY, 5),
                    isFinished = true
                )
            ),
            dailyStats = listOf(daily(calMs(2026, Calendar.MAY, 5), pages = 24, minutes = 45)),
            books = emptyList(),
            persistedAchievements = emptyMap()
        )
        val empty2025 = YearlyRecapCalculator.computeRecapForYear(
            year = 2025,
            history = emptyList(),
            dailyStats = emptyList(),
            books = emptyList(),
            persistedAchievements = emptyMap()
        )

        var openedRecap = false
        var sharedPayload: RecapShareCardPayload? = null
        val uiStateHolder = mutableStateOf(
            ReadingStatsUiState(
                recapAvailableYears = listOf(2025, 2026),
                selectedRecapYear = 2026,
                yearlyRecap = recap2026,
                eInkMode = false
            )
        )
        val showRecap = mutableStateOf(false)

        composeRule.setContent {
            PanelFlowTheme {
                ProvideAppLocale(language = AppLanguage.SPANISH) {
                    if (!showRecap.value) {
                        ReadingStatsScreen(
                            state = uiStateHolder.value,
                            onBack = null,
                            onOpenYearlyRecap = {
                                openedRecap = true
                                showRecap.value = true
                            },
                            onClearStats = {}
                        )
                    } else {
                        YearlyRecapScreen(
                            state = uiStateHolder.value,
                            onBack = { showRecap.value = false },
                            onStepYear = { delta ->
                                val nextYear = if (delta < 0) 2025 else 2026
                                uiStateHolder.value = uiStateHolder.value.copy(
                                    selectedRecapYear = nextYear,
                                    yearlyRecap = if (nextYear == 2025) empty2025 else recap2026
                                )
                            },
                            onShareCardOverride = { payload ->
                                sharedPayload = payload
                            }
                        )
                    }
                }
            }
        }

        // In Stats screen: "Tu año en PanelFlow" button is visible and opens recap screen
        composeRule.onNodeWithTag("stats_yearly_recap_button").assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        assertTrue(openedRecap)

        // Recap screen displays 2026 and first card with Share button
        composeRule.onNodeWithTag("recap_selected_year").assertIsDisplayed().assertTextEquals("2026")
        composeRule.onNodeWithTag("recap_card_0").assertIsDisplayed()
        composeRule.onNodeWithTag("recap_share_button_0").performClick()
        composeRule.waitForIdle()
        assertNotNull(sharedPayload)
        assertEquals(2026, sharedPayload!!.year)
        assertEquals("1", sharedPayload!!.heroText)

        // Step to previous year (2025 with no data) -> shows "Aún no hay datos de este año"
        composeRule.onNodeWithTag("recap_prev_year").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("recap_selected_year").assertIsDisplayed().assertTextEquals("2025")
        composeRule.onNodeWithText("Aún no hay datos de este año").assertIsDisplayed()
    }
}
