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
import com.example.ui.stats.MonthlyRecapScreen
import com.example.ui.stats.ReadingStatsScreen
import com.example.ui.stats.ReadingStatsUiState
import com.example.ui.stats.RecapShareCardPayload
import com.example.ui.stats.RecapSharePalette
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
class MonthlyRecapTest {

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
        val file = File(context.cacheDir, "test_monthly_cover_${System.nanoTime()}.png")
        val bmp = Bitmap.createBitmap(120, 180, Bitmap.Config.ARGB_8888)
        bmp.eraseColor(android.graphics.Color.rgb(40, 120, 220))
        FileOutputStream(file).use { out ->
            bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
        }
        bmp.recycle()
        return file
    }

    @Test
    fun `monthly recap computes all 7 metrics selectable months localization and empty month`() {
        val coverFile = createTempCoverImage()
        try {
            val nowDec2026 = calMs(2026, Calendar.DECEMBER, 15)
            val oct5 = calMs(2026, Calendar.OCTOBER, 5)
            val dec2 = calMs(2026, Calendar.DECEMBER, 2)
            val dec3 = calMs(2026, Calendar.DECEMBER, 3)
            val dec4 = calMs(2026, Calendar.DECEMBER, 4)
            val dec10 = calMs(2026, Calendar.DECEMBER, 10)

            // Data in 2026-10 and 2026-12 (2026-11 has NO data)
            val dailyStats = listOf(
                daily(oct5, pages = 40, minutes = 50),
                daily(dec2, pages = 12, minutes = 15),
                daily(dec3, pages = 48, minutes = 55), // Best day in Dec = 48 pages
                daily(dec4, pages = 15, minutes = 20), // Streak = 3 consecutive days (Dec 2-4)
                daily(dec10, pages = 25, minutes = 30)
            )
            // Comic finished originally in Oct and reread in Dec keeps finishedAt = oct5 -> NOT counted as finished in Dec
            val history = listOf(
                ReadingHistoryEntity(
                    documentUri = "file:///old_reread.cbz",
                    title = "Old Reread 01",
                    seriesName = "Classic",
                    totalPages = 40,
                    pagesRead = 40,
                    readingTimeMs = 50 * 60_000L,
                    lastReadAt = oct5,
                    finishedAt = oct5,
                    isFinished = true
                ),
                ReadingHistoryEntity(
                    documentUri = "file:///invincible1.cbz",
                    title = "Invincible 01",
                    seriesName = "Invincible",
                    totalPages = 50,
                    pagesRead = 50,
                    readingTimeMs = 70 * 60_000L,
                    lastReadAt = dec10,
                    finishedAt = dec3,
                    isFinished = true
                ),
                ReadingHistoryEntity(
                    documentUri = "file:///invincible2.cbz",
                    title = "Invincible 02",
                    seriesName = "Invincible",
                    totalPages = 50,
                    pagesRead = 50,
                    readingTimeMs = 50 * 60_000L,
                    lastReadAt = dec4,
                    finishedAt = dec4,
                    isFinished = true
                )
            )
            val books = listOf(
                ComicBookEntity(
                    documentUri = "file:///invincible1.cbz",
                    folderUri = "folder://1",
                    title = "Invincible 01",
                    fileName = "Invincible 01.cbz",
                    format = "CBZ",
                    fileSizeBytes = 100L,
                    pageCount = 50,
                    coverPath = coverFile.absolutePath
                )
            )
            val achievements = mapOf(
                ReadingAchievementId.FIRST_COMIC to AchievementRecord(unlockedAtMs = oct5, dialogShown = true),
                ReadingAchievementId.PAGES_100 to AchievementRecord(unlockedAtMs = dec10, dialogShown = true)
            )

            // Selectable months should only include 2026-10 and 2026-12 (NOT 2026-11)
            val months = YearlyRecapCalculator.computeSelectableMonths(history, dailyStats, nowMs = nowDec2026)
            assertEquals(listOf("2026-10", "2026-12"), months)

            // Formatted labels
            assertEquals("diciembre 2026", YearlyRecapCalculator.formatFullMonthYear("2026-12", AppLanguage.SPANISH))
            assertEquals("December 2026", YearlyRecapCalculator.formatFullMonthYear("2026-12", AppLanguage.ENGLISH))

            // Recap for 2026-12
            val recapDec = YearlyRecapCalculator.computeRecapForMonth(
                yearMonth = "2026-12",
                history = history,
                dailyStats = dailyStats,
                books = books,
                persistedAchievements = achievements
            )
            assertTrue(recapDec.hasData)
            assertEquals(2, recapDec.finishedComics)
            assertEquals(100, recapDec.pagesRead)
            assertEquals(120, recapDec.minutesRead)
            assertNotNull(recapDec.topSeries)
            assertEquals("Invincible", recapDec.topSeries?.seriesName)
            assertEquals(coverFile.absolutePath, recapDec.topSeries?.coverPath)
            assertEquals("2026-12-03", recapDec.bestDay?.dayKey)
            assertEquals(48, recapDec.bestDay?.pagesRead)
            assertEquals(3, recapDec.longestStreakDays)
            assertEquals(listOf(ReadingAchievementId.PAGES_100), recapDec.unlockedAchievements)

            // Empty month 2026-11
            val recapNov = YearlyRecapCalculator.computeRecapForMonth(
                yearMonth = "2026-11",
                history = history,
                dailyStats = dailyStats,
                books = books,
                persistedAchievements = achievements
            )
            assertFalse(recapNov.hasData)
        } finally {
            coverFile.delete()
        }
    }

    @Test
    fun `shared renderer builds 1080x1920 png for monthly badge and monochrome e-ink card`() {
        val normalPayload = RecapShareCardPayload(
            cardIndex = 1,
            year = 2026,
            headerLabel = "Páginas leídas",
            heroText = "100",
            shortDescription = "páginas leídas en diciembre 2026",
            palette = RecapSharePalette(
                bgTop = Color(0xFFD6E4FF),
                bgBottom = Color(0xFFFDFBFF),
                cardSurface = Color.White,
                accent = Color(0xFF1976D2),
                onBackground = Color(0xFF1A1C1E),
                mutedText = Color(0xFF5A5F66),
                borderColor = Color(0xFFCBD5E1)
            ),
            eInkMode = false,
            periodBadgeText = "diciembre 2026",
            filePeriodTag = "2026-12"
        )

        val bitmap = YearlyRecapShareRenderer.renderCardBitmap(normalPayload)
        assertEquals(1080, bitmap.width)
        assertEquals(1920, bitmap.height)

        val contentUri = YearlyRecapShareRenderer.saveBitmapToCacheAndGetUri(
            context = context,
            bitmap = bitmap,
            periodTag = "2026-12",
            cardIndex = 1
        )
        bitmap.recycle()

        assertEquals("content", contentUri.scheme)
        assertEquals("${context.packageName}.fileprovider", contentUri.authority)
        val savedFile = File(context.cacheDir, "recap_shares/panelflow_recap_2026-12_card_2.png")
        assertTrue(savedFile.exists())
        assertTrue(savedFile.length() > 1000L)

        val chooserIntent = YearlyRecapShareRenderer.buildShareChooserIntent(
            contentUri = contentUri,
            chooserTitle = "Compartir tu mes en PanelFlow"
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

        // E-Ink mode check
        val eInkBmp = YearlyRecapShareRenderer.renderCardBitmap(
            normalPayload.copy(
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
        )
        assertEquals(1080, eInkBmp.width)
        assertEquals(1920, eInkBmp.height)
        for (y in 0 until eInkBmp.height step 120) {
            for (x in 0 until eInkBmp.width step 120) {
                val px = eInkBmp.getPixel(x, y)
                val r = android.graphics.Color.red(px)
                val g = android.graphics.Color.green(px)
                val b = android.graphics.Color.blue(px)
                assertEquals(r, g)
                assertEquals(g, b)
            }
        }
        eInkBmp.recycle()
    }

    @Test
    fun `stats screen shows monthly recap button below yearly button and monthly screen switches months and shares`() {
        val recapDec = YearlyRecapCalculator.computeRecapForMonth(
            yearMonth = "2026-12",
            history = listOf(
                ReadingHistoryEntity(
                    documentUri = "file:///m1.cbz",
                    title = "Saga 01",
                    seriesName = "Saga",
                    totalPages = 32,
                    pagesRead = 32,
                    readingTimeMs = 40 * 60_000L,
                    lastReadAt = calMs(2026, Calendar.DECEMBER, 7),
                    finishedAt = calMs(2026, Calendar.DECEMBER, 7),
                    isFinished = true
                )
            ),
            dailyStats = listOf(daily(calMs(2026, Calendar.DECEMBER, 7), pages = 32, minutes = 40)),
            books = emptyList(),
            persistedAchievements = emptyMap()
        )
        val emptyNov = YearlyRecapCalculator.computeRecapForMonth(
            yearMonth = "2026-11",
            history = emptyList(),
            dailyStats = emptyList(),
            books = emptyList(),
            persistedAchievements = emptyMap()
        )

        var openedMonthly = false
        var sharedPayload: RecapShareCardPayload? = null
        val uiStateHolder = mutableStateOf(
            ReadingStatsUiState(
                recapAvailableMonths = listOf("2026-11", "2026-12"),
                selectedRecapYearMonth = "2026-12",
                monthlyRecap = recapDec,
                eInkMode = false
            )
        )
        val showMonthly = mutableStateOf(false)

        composeRule.setContent {
            PanelFlowTheme {
                ProvideAppLocale(language = AppLanguage.SPANISH) {
                    if (!showMonthly.value) {
                        ReadingStatsScreen(
                            state = uiStateHolder.value,
                            onBack = null,
                            onOpenMonthlyRecap = {
                                openedMonthly = true
                                showMonthly.value = true
                            },
                            onClearStats = {}
                        )
                    } else {
                        MonthlyRecapScreen(
                            state = uiStateHolder.value,
                            onBack = { showMonthly.value = false },
                            onStepMonth = { delta ->
                                val nextYm = if (delta < 0) "2026-11" else "2026-12"
                                uiStateHolder.value = uiStateHolder.value.copy(
                                    selectedRecapYearMonth = nextYm,
                                    monthlyRecap = if (nextYm == "2026-11") emptyNov else recapDec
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

        // Verify both entry buttons exist and "Tu mes en PanelFlow" opens monthly recap
        composeRule.onNodeWithTag("stats_yearly_recap_button").assertIsDisplayed()
        composeRule.onNodeWithTag("stats_monthly_recap_button").assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        assertTrue(openedMonthly)

        // Monthly recap screen shows "diciembre 2026", card 0, and triggers share with monthly badge
        composeRule.onNodeWithTag("monthly_recap_selected_month")
            .assertIsDisplayed()
            .assertTextEquals("diciembre 2026")
        composeRule.onNodeWithTag("monthly_recap_card_0").assertIsDisplayed()
        composeRule.onNodeWithTag("monthly_recap_share_button_0").performClick()
        composeRule.waitForIdle()
        assertNotNull(sharedPayload)
        assertEquals("diciembre 2026", sharedPayload?.periodBadgeText)
        assertEquals("2026-12", sharedPayload?.filePeriodTag)
        assertEquals("1", sharedPayload?.heroText)

        // Step to previous month (2026-11 empty) -> shows "Aún no hay datos de este mes"
        composeRule.onNodeWithTag("monthly_recap_prev").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("monthly_recap_selected_month")
            .assertIsDisplayed()
            .assertTextEquals("noviembre 2026")
        composeRule.onNodeWithText("Aún no hay datos de este mes").assertIsDisplayed()
    }
}
