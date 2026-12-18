package com.example

import android.app.Application
import android.content.Context
import android.os.Looper
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToKey
import androidx.test.core.app.ApplicationProvider
import com.example.data.library.AchievementProgress
import com.example.data.library.AchievementRecord
import com.example.data.library.ReadingAchievementId
import com.example.data.library.ReadingStatsCalculator
import com.example.data.library.StatsAchievementsStore
import com.example.data.library.StatsPeriodTab
import com.example.data.local.AppDatabase
import com.example.data.local.ReaderPreferencesStore
import com.example.data.local.ReadingDailyStatsEntity
import com.example.data.local.ReadingHistoryEntity
import com.example.model.AppLanguage
import com.example.ui.i18n.AppLocaleManager
import com.example.ui.i18n.ProvideAppLocale
import com.example.ui.stats.ReadingStatsScreen
import com.example.ui.stats.ReadingStatsUiState
import com.example.ui.stats.ReadingStatsViewModel
import com.example.ui.theme.PanelFlowTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.util.Calendar

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class StatsPeriodsAndAchievementsTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var context: Context
    private lateinit var application: Application
    private lateinit var db: AppDatabase
    private lateinit var store: StatsAchievementsStore
    private lateinit var prefsStore: ReaderPreferencesStore

    @Before
    fun setUp() = runBlocking {
        context = ApplicationProvider.getApplicationContext()
        application = context as Application
        db = AppDatabase.getInstance(context)
        store = StatsAchievementsStore(context)
        prefsStore = ReaderPreferencesStore(context)
        withContext(Dispatchers.IO) {
            db.clearAllTables()
        }
        store.clearAll()
        prefsStore.setStatsResetV2Completed(true)
        AppLocaleManager.persistLanguageSync(context, AppLanguage.SPANISH)
    }

    @After
    fun tearDown() = runBlocking {
        store.clearAll()
        AppLocaleManager.persistLanguageSync(context, AppLanguage.ENGLISH)
    }

    private fun calMs(year: Int, month: Int, day: Int, hour: Int = 14, minute: Int = 0): Long {
        return Calendar.getInstance().apply {
            set(year, month, day, hour, minute, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }

    private fun dailyEntity(ms: Long, pages: Int, timeMs: Long): ReadingDailyStatsEntity {
        return ReadingDailyStatsEntity(
            dayKey = ReadingStatsCalculator.formatDayKey(ms),
            yearMonth = ReadingStatsCalculator.formatYearMonth(ms),
            pagesRead = pages,
            readingTimeMs = timeMs
        )
    }

    @Test
    fun `daily and weekly calculations respect monday to sunday bounds and week comparison`() {
        // Sunday 2026-06-14 (end of week 2026-06-08 .. 2026-06-14)
        val sundayNow = calMs(2026, Calendar.JUNE, 14, 15, 0)
        val mondayThisWeek = calMs(2026, Calendar.JUNE, 8, 12, 0)
        val fridayThisWeek = calMs(2026, Calendar.JUNE, 12, 18, 0)
        val sundayPrevWeek = calMs(2026, Calendar.JUNE, 7, 19, 0) // belongs to previous week!
        val wednesdayPrevWeek = calMs(2026, Calendar.JUNE, 3, 12, 0)
        val twoWeeksAgo = calMs(2026, Calendar.MAY, 27, 12, 0)
        val threeWeeksAgo = calMs(2026, Calendar.MAY, 19, 12, 0)

        val dailyStats = listOf(
            dailyEntity(threeWeeksAgo, pages = 5, timeMs = 60_000L),
            dailyEntity(twoWeeksAgo, pages = 8, timeMs = 120_000L),
            dailyEntity(wednesdayPrevWeek, pages = 10, timeMs = 180_000L),
            dailyEntity(sundayPrevWeek, pages = 12, timeMs = 240_000L),
            dailyEntity(mondayThisWeek, pages = 15, timeMs = 300_000L),
            dailyEntity(fridayThisWeek, pages = 7, timeMs = 180_000L),
            dailyEntity(sundayNow, pages = 14, timeMs = 600_000L)
        )
        val history = listOf(
            ReadingHistoryEntity(
                documentUri = "file:///a.cbz",
                title = "Batman 01",
                seriesName = "Batman",
                totalPages = 20,
                pagesRead = 14,
                readingTimeMs = 600_000L,
                lastReadAt = sundayNow,
                finishedAt = sundayNow,
                isFinished = true
            ),
            ReadingHistoryEntity(
                documentUri = "file:///b.cbz",
                title = "Saga 01",
                seriesName = "Saga",
                totalPages = 22,
                pagesRead = 22,
                readingTimeMs = 480_000L,
                lastReadAt = mondayThisWeek,
                finishedAt = mondayThisWeek,
                isFinished = true
            )
        )

        val summary = ReadingStatsCalculator.computeSummary(
            history = history,
            dailyStats = dailyStats,
            nowMs = sundayNow
        )

        // Today (Sunday Jun 14)
        assertEquals(14, summary.today.pagesRead)
        assertEquals(600_000L, summary.today.readingTimeMs)
        assertEquals(1, summary.today.finishedComics)

        // 7-day chart: Jun 8 .. Jun 14
        assertEquals(7, summary.lastSevenDays.size)
        assertEquals("2026-06-08", summary.lastSevenDays.first().dayKey)
        assertEquals("2026-06-14", summary.lastSevenDays.last().dayKey)
        assertTrue(summary.lastSevenDays.last().isToday)
        assertFalse(summary.lastSevenDays.first().isToday)
        assertEquals(15, summary.lastSevenDays[0].pagesRead) // Mon
        assertEquals(7, summary.lastSevenDays[4].pagesRead)  // Fri
        assertEquals(14, summary.lastSevenDays[6].pagesRead) // Sun

        // This week (Mon Jun 8 .. Sun Jun 14): 15 + 7 + 14 = 36 pages, 2 finished
        assertEquals(36, summary.thisWeek.pagesRead)
        assertEquals(1_080_000L, summary.thisWeek.readingTimeMs)
        assertEquals(2, summary.thisWeek.finishedComics)
        // Previous week (Mon Jun 1 .. Sun Jun 7): 10 + 12 = 22 pages
        assertEquals(22, summary.previousWeekPages)

        // 4 weeks chart: May 18, May 25, Jun 1, Jun 8
        assertEquals(4, summary.lastFourWeeks.size)
        assertEquals(listOf(5, 8, 22, 36), summary.lastFourWeeks.map { it.pagesRead })
        assertTrue(summary.lastFourWeeks.last().isCurrentWeek)
    }

    @Test
    fun `all 6 achievement rules unlock accurately and preserve locked remaining counts`() {
        val now = calMs(2026, Calendar.JUNE, 20, 21, 0) // 21:00 -> not night
        // Build 6 consecutive days + 90 total pages + 2 distinct finished series + maxDailyPages 49
        val daily = (0 until 6).map { offset ->
            val dayMs = calMs(2026, Calendar.JUNE, 20 - offset, 14, 0)
            dailyEntity(dayMs, pages = if (offset == 0) 40 else 10, timeMs = 60_000L)
        }
        val history = listOf(
            ReadingHistoryEntity(
                documentUri = "file:///bat1.cbz",
                title = "Batman 01",
                seriesName = "Batman",
                totalPages = 30,
                pagesRead = 30,
                readingTimeMs = 100_000L,
                lastReadAt = now,
                finishedAt = now,
                isFinished = true
            ),
            ReadingHistoryEntity(
                documentUri = "file:///bat2.cbz",
                title = "Batman 02",
                seriesName = "batman", // same normalized series!
                totalPages = 30,
                pagesRead = 30,
                readingTimeMs = 100_000L,
                lastReadAt = now,
                finishedAt = now,
                isFinished = true
            ),
            ReadingHistoryEntity(
                documentUri = "file:///saga1.cbz",
                title = "Saga 01",
                seriesName = "Saga",
                totalPages = 30,
                pagesRead = 30,
                readingTimeMs = 100_000L,
                lastReadAt = now,
                finishedAt = now,
                isFinished = true
            )
        )

        val partialSummary = ReadingStatsCalculator.computeSummary(history, daily, nowMs = now)
        val partialAchievements = ReadingStatsCalculator.evaluateAchievements(partialSummary, emptyMap())
            .associateBy { it.id }

        assertTrue(partialAchievements[ReadingAchievementId.FIRST_COMIC]!!.isUnlocked)
        assertFalse(partialAchievements[ReadingAchievementId.STREAK_7_DAYS]!!.isUnlocked)
        assertEquals(1, partialAchievements[ReadingAchievementId.STREAK_7_DAYS]!!.remainingCount)
        assertFalse(partialAchievements[ReadingAchievementId.PAGES_100]!!.isUnlocked)
        assertEquals(10, partialAchievements[ReadingAchievementId.PAGES_100]!!.remainingCount)
        assertFalse(partialAchievements[ReadingAchievementId.MARATHON_50]!!.isUnlocked)
        assertEquals(10, partialAchievements[ReadingAchievementId.MARATHON_50]!!.remainingCount)
        assertFalse(partialAchievements[ReadingAchievementId.NIGHT_READER]!!.isUnlocked)
        assertFalse(partialAchievements[ReadingAchievementId.EXPLORER_3_SERIES]!!.isUnlocked)
        assertEquals(1, partialAchievements[ReadingAchievementId.EXPLORER_3_SERIES]!!.remainingCount)

        // Now add 7th streak day + 10 more pages today (today=50, total=100) + night timestamp (22:30) + 3rd distinct series
        val day7Ms = calMs(2026, Calendar.JUNE, 14, 12, 0)
        val nightMs = calMs(2026, Calendar.JUNE, 20, 22, 30)
        val fullDaily = daily.mapIndexed { idx, ent ->
            if (idx == 0) ent.copy(pagesRead = 50) else ent
        } + dailyEntity(day7Ms, pages = 10, timeMs = 60_000L)
        val fullHistory = history + ReadingHistoryEntity(
            documentUri = "file:///invincible1.cbz",
            title = "Invincible 01",
            seriesName = "Invincible",
            totalPages = 20,
            pagesRead = 20,
            readingTimeMs = 120_000L,
            lastReadAt = nightMs,
            finishedAt = nightMs,
            isFinished = true
        )

        val fullSummary = ReadingStatsCalculator.computeSummary(fullHistory, fullDaily, nowMs = nightMs)
        val fullAchievements = ReadingStatsCalculator.evaluateAchievements(fullSummary, emptyMap())
            .associateBy { it.id }
        val coreSix = listOf(
            ReadingAchievementId.FIRST_COMIC,
            ReadingAchievementId.STREAK_7_DAYS,
            ReadingAchievementId.PAGES_100,
            ReadingAchievementId.MARATHON_50,
            ReadingAchievementId.NIGHT_READER,
            ReadingAchievementId.EXPLORER_3_SERIES
        )
        assertTrue(coreSix.all { fullAchievements[it]?.isUnlocked == true })
    }

    @Test
    fun `achievements store persists unlock date once and shows dialog only once`() = runBlocking {
        val now = calMs(2026, Calendar.JUNE, 20, 22, 45)
        db.readingStatsDao().upsertHistory(
            ReadingHistoryEntity(
                documentUri = "file:///first.cbz",
                title = "Spawn 01",
                seriesName = "Spawn",
                totalPages = 25,
                pagesRead = 25,
                readingTimeMs = 300_000L,
                lastReadAt = now,
                finishedAt = now,
                isFinished = true
            )
        )
        db.readingStatsDao().upsertDailyStats(dailyEntity(now, pages = 25, timeMs = 300_000L))

        val vm = ReadingStatsViewModel(application).apply {
            currentTimeMsProvider = { now }
        }
        val collectJob = launch {
            vm.uiState.collect {}
        }

        // Wait until first unlocked dialog becomes pending while pumping main looper
        val deadline = System.currentTimeMillis() + 5_000L
        while (vm.uiState.value.pendingAchievementDialog == null && System.currentTimeMillis() < deadline) {
            shadowOf(Looper.getMainLooper()).idle()
            kotlinx.coroutines.delay(25L)
        }
        shadowOf(Looper.getMainLooper()).idle()
        val state = vm.uiState.value
        assertNotNull(state.pendingAchievementDialog)
        val firstPendingId = state.pendingAchievementDialog!!.id

        // Dismiss first dialog -> marks dialogShown in DataStore
        vm.dismissAchievementDialog(firstPendingId)
        val deadline2 = System.currentTimeMillis() + 5_000L
        while (System.currentTimeMillis() < deadline2) {
            shadowOf(Looper.getMainLooper()).idle()
            val recs = store.recordsFlow.first()
            if (recs[firstPendingId]?.dialogShown == true) break
            kotlinx.coroutines.delay(20L)
        }

        // Re-unlock with a newer timestamp -> original unlockedAtMs must NOT change and dialogShown stays true
        store.unlockMissing(listOf(firstPendingId), unlockedAtMs = now + 100_000L)
        val storedRecord = store.recordsFlow.first()[firstPendingId]!!
        assertEquals(now, storedRecord.unlockedAtMs)
        assertTrue(storedRecord.dialogShown)

        // Dismiss remaining unlocked achievement dialog (both FIRST_COMIC and NIGHT_READER unlocked at 22:45)
        val deadline3 = System.currentTimeMillis() + 5_000L
        while (System.currentTimeMillis() < deadline3) {
            shadowOf(Looper.getMainLooper()).idle()
            val pending = vm.uiState.value.pendingAchievementDialog ?: break
            vm.dismissAchievementDialog(pending.id)
            kotlinx.coroutines.delay(25L)
        }
        shadowOf(Looper.getMainLooper()).idle()
        assertNull(vm.uiState.value.pendingAchievementDialog)
        collectJob.cancel()
    }

    @Test
    fun `stats screen switches Day Week Month tabs displays comparison and achievement modal`() {
        val now = calMs(2026, Calendar.JUNE, 14, 15, 0)
        val summary = ReadingStatsCalculator.computeSummary(
            history = listOf(
                ReadingHistoryEntity(
                    documentUri = "file:///bat.cbz",
                    title = "Batman 01",
                    seriesName = "Batman",
                    totalPages = 24,
                    pagesRead = 24,
                    readingTimeMs = 900_000L,
                    lastReadAt = now,
                    finishedAt = now,
                    isFinished = true
                )
            ),
            dailyStats = listOf(
                dailyEntity(now, pages = 24, timeMs = 900_000L),
                dailyEntity(calMs(2026, Calendar.JUNE, 3, 12, 0), pages = 12, timeMs = 300_000L)
            ),
            nowMs = now
        )

        val achievements = ReadingAchievementId.entries.map { id ->
            AchievementProgress(
                id = id,
                isUnlocked = id == ReadingAchievementId.FIRST_COMIC,
                remainingCount = if (id == ReadingAchievementId.FIRST_COMIC) 0 else 10,
                unlockedAtMs = if (id == ReadingAchievementId.FIRST_COMIC) now else null,
                dialogShown = false
            )
        }
        var currentPeriod = StatsPeriodTab.DAY
        var dismissedModalId: ReadingAchievementId? = null

        val uiStateHolder = androidx.compose.runtime.mutableStateOf(
            ReadingStatsUiState(
                selectedPeriod = currentPeriod,
                summary = summary,
                achievements = achievements,
                pendingAchievementDialog = achievements.first(),
                eInkMode = false
            )
        )

        composeRule.setContent {
            PanelFlowTheme {
                ProvideAppLocale(language = AppLanguage.SPANISH) {
                    val state = uiStateHolder.value
                    ReadingStatsScreen(
                        state = state,
                        onBack = null,
                        onSelectPeriod = { tab ->
                            currentPeriod = tab
                            uiStateHolder.value = uiStateHolder.value.copy(selectedPeriod = tab)
                        },
                        onDismissAchievementDialog = { id ->
                            dismissedModalId = id
                            uiStateHolder.value = uiStateHolder.value.copy(pendingAchievementDialog = null)
                        },
                        onClearStats = {}
                    )
                }
            }
        }

        composeRule.waitForIdle()

        // Modal shows once and closes on "¡Genial!"
        composeRule.onNodeWithTag("achievement_unlock_dialog").assertExists()
        composeRule.onNodeWithText("¡Logro desbloqueado!").assertIsDisplayed()
        composeRule.onNodeWithTag("achievement_modal_ok_button").performClick()
        composeRule.waitForIdle()
        assertEquals(ReadingAchievementId.FIRST_COMIC, dismissedModalId)
        composeRule.onNodeWithTag("achievement_unlock_dialog").assertDoesNotExist()

        // Default tab is Day
        composeRule.onNodeWithTag("stats_today_card").assertIsDisplayed()
        composeRule.onNodeWithTag("stats_chart_7_days").assertIsDisplayed()

        // Switch to Week via dropdown -> comparison & 4-week chart appear
        composeRule.onNodeWithTag("stats_period_selector").performClick()
        composeRule.onNodeWithTag("stats_tab_week").performClick()
        assertEquals(StatsPeriodTab.WEEK, currentPeriod)
        composeRule.onNodeWithTag("stats_week_card").assertIsDisplayed()
        composeRule.onNodeWithText("12 páginas más que la semana pasada").assertIsDisplayed()
        composeRule.onNodeWithTag("stats_lazy_column").performScrollToKey("chart_4_weeks")
        composeRule.onNodeWithTag("stats_chart_4_weeks").assertIsDisplayed()

        // Switch to Month via dropdown -> monthly charts appear
        composeRule.onNodeWithTag("stats_lazy_column").performScrollToKey("period_selector")
        composeRule.onNodeWithTag("stats_period_selector").performClick()
        composeRule.onNodeWithTag("stats_tab_month").performClick()
        assertEquals(StatsPeriodTab.MONTH, currentPeriod)
        composeRule.onNodeWithText("Este mes").performScrollTo().assertIsDisplayed()

        // Scroll LazyColumn to Achievements and verify all 6 achievement cards exist
        composeRule.onNodeWithTag("stats_lazy_column").performScrollToKey("achievements_section")
        composeRule.onNodeWithText("Logros").assertIsDisplayed()
        for (id in ReadingAchievementId.entries) {
            composeRule.onNodeWithTag("achievement_card_${id.storageKey}").performScrollTo().assertIsDisplayed()
        }
    }

    @Test
    fun `stats screen renders cleanly in eink mode without crash`() {
        val now = calMs(2026, Calendar.JUNE, 14, 15, 0)
        val summary = ReadingStatsCalculator.computeSummary(
            history = emptyList(),
            dailyStats = listOf(dailyEntity(now, pages = 10, timeMs = 120_000L)),
            nowMs = now
        )
        val achievements = ReadingStatsCalculator.evaluateAchievements(
            summary = summary,
            persistedRecords = mapOf(
                ReadingAchievementId.FIRST_COMIC to AchievementRecord(unlockedAtMs = now, dialogShown = true)
            )
        )

        composeRule.setContent {
            PanelFlowTheme {
                ProvideAppLocale(language = AppLanguage.SPANISH) {
                    ReadingStatsScreen(
                        state = ReadingStatsUiState(
                            selectedPeriod = StatsPeriodTab.DAY,
                            summary = summary,
                            achievements = achievements,
                            pendingAchievementDialog = null,
                            eInkMode = true
                        ),
                        onBack = null,
                        onSelectPeriod = {},
                        onDismissAchievementDialog = {},
                        onClearStats = {}
                    )
                }
            }
        }

        composeRule.onNodeWithTag("stats_period_selector").assertIsDisplayed()
        composeRule.onNodeWithTag("stats_today_card").assertIsDisplayed()
        composeRule.onNodeWithTag("stats_chart_7_days").assertIsDisplayed()
    }
}
