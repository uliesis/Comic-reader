package com.example

import android.app.Application
import android.content.Context
import android.os.Looper
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToKey
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.test.core.app.ApplicationProvider
import com.example.data.library.ReadingGoals
import com.example.data.library.ReadingStatsCalculator
import com.example.data.library.StatsGoalsStore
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
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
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
class StatsGoalsTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var context: Context
    private lateinit var application: Application
    private lateinit var db: AppDatabase
    private lateinit var goalsStore: StatsGoalsStore
    private lateinit var prefsStore: ReaderPreferencesStore

    @Before
    fun setUp() = runBlocking {
        context = ApplicationProvider.getApplicationContext()
        application = context as Application
        db = AppDatabase.getInstance(context)
        goalsStore = StatsGoalsStore(context)
        prefsStore = ReaderPreferencesStore(context)
        withContext(Dispatchers.IO) {
            db.clearAllTables()
        }
        goalsStore.resetToDefaults()
        prefsStore.setStatsResetV2Completed(true)
        AppLocaleManager.persistLanguageSync(context, AppLanguage.SPANISH)
    }

    @After
    fun tearDown() = runBlocking {
        goalsStore.resetToDefaults()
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
    fun `goals store defaults to 20 30 4 and updates ViewModel state immediately on save`() = runBlocking {
        val defaultGoals = goalsStore.goalsFlow.first()
        assertEquals(ReadingGoals(pagesPerDay = 20, minutesPerDay = 30, comicsPerMonth = 4), defaultGoals)

        val vmStore = ViewModelStore()
        try {
            val vm = ViewModelProvider(
                vmStore,
                ViewModelProvider.AndroidViewModelFactory.getInstance(application)
            )[ReadingStatsViewModel::class.java]
            val job = launch { vm.uiState.collect {} }

            val updated = ReadingGoals(pagesPerDay = 45, minutesPerDay = 60, comicsPerMonth = 8)
            vm.saveGoals(updated)

            val deadline = System.currentTimeMillis() + 5_000L
            while (vm.uiState.value.goals != updated && System.currentTimeMillis() < deadline) {
                shadowOf(Looper.getMainLooper()).idle()
                delay(20L)
            }
            shadowOf(Looper.getMainLooper()).idle()
            assertEquals(updated, vm.uiState.value.goals)
            assertEquals(updated, goalsStore.goalsFlow.first())
            job.cancel()
        } finally {
            vmStore.clear()
        }
    }

    @Test
    fun `daily goals reset next day and monthly goal resets next month automatically`() {
        val day1 = calMs(2026, Calendar.JUNE, 30, 15, 0)
        val nextDayNextMonth = calMs(2026, Calendar.JULY, 1, 10, 0)
        val sameMonthNextDay = calMs(2026, Calendar.JUNE, 29, 10, 0)

        val daily = listOf(
            dailyEntity(calMs(2026, Calendar.JUNE, 28, 12, 0), pages = 12, timeMs = 18 * 60_000L)
        )
        val history = listOf(
            ReadingHistoryEntity(
                documentUri = "file:///c1.cbz",
                title = "Batman 01",
                seriesName = "Batman",
                totalPages = 24,
                pagesRead = 24,
                readingTimeMs = 18 * 60_000L,
                lastReadAt = calMs(2026, Calendar.JUNE, 28, 12, 0),
                finishedAt = calMs(2026, Calendar.JUNE, 28, 12, 0),
                isFinished = true
            ),
            ReadingHistoryEntity(
                documentUri = "file:///c2.cbz",
                title = "Saga 01",
                seriesName = "Saga",
                totalPages = 20,
                pagesRead = 20,
                readingTimeMs = 10 * 60_000L,
                lastReadAt = day1,
                finishedAt = day1,
                isFinished = true
            )
        )

        // On June 28: 12 pages, 18 minutes, 2 finished comics in June
        val summaryJune28 = ReadingStatsCalculator.computeSummary(history, daily, nowMs = calMs(2026, Calendar.JUNE, 28, 18, 0))
        assertEquals(12, summaryJune28.today.pagesRead)
        assertEquals(18, (summaryJune28.today.readingTimeMs / 60_000L).toInt())
        assertEquals(2, summaryJune28.thisMonth.finishedComics)

        // Next day (June 29): pages and minutes today reset to 0, monthly comics still 2
        val summaryJune29 = ReadingStatsCalculator.computeSummary(history, daily, nowMs = sameMonthNextDay)
        assertEquals(0, summaryJune29.today.pagesRead)
        assertEquals(0, (summaryJune29.today.readingTimeMs / 60_000L).toInt())
        assertEquals(2, summaryJune29.thisMonth.finishedComics)

        // Next month (July 1): monthly comics also reset to 0
        val summaryJuly1 = ReadingStatsCalculator.computeSummary(history, daily, nowMs = nextDayNextMonth)
        assertEquals(0, summaryJuly1.today.pagesRead)
        assertEquals(0, (summaryJuly1.today.readingTimeMs / 60_000L).toInt())
        assertEquals(0, summaryJuly1.thisMonth.finishedComics)
    }

    @Test
    fun `my goals cards display progress validate empty or zero cancel without saving and complete with check`() {
        val now = calMs(2026, Calendar.JUNE, 14, 15, 0)
        val summary = ReadingStatsCalculator.computeSummary(
            history = listOf(
                ReadingHistoryEntity(
                    documentUri = "file:///c1.cbz",
                    title = "Batman 01",
                    seriesName = "Batman",
                    totalPages = 20,
                    pagesRead = 20,
                    readingTimeMs = 9 * 60_000L,
                    lastReadAt = now,
                    finishedAt = now,
                    isFinished = true
                ),
                ReadingHistoryEntity(
                    documentUri = "file:///c2.cbz",
                    title = "Saga 01",
                    seriesName = "Saga",
                    totalPages = 20,
                    pagesRead = 20,
                    readingTimeMs = 9 * 60_000L,
                    lastReadAt = now,
                    finishedAt = now,
                    isFinished = true
                )
            ),
            dailyStats = listOf(
                dailyEntity(now, pages = 12, timeMs = 18 * 60_000L)
            ),
            nowMs = now
        )

        var lastSavedGoals: ReadingGoals? = null
        val uiStateHolder = mutableStateOf(
            ReadingStatsUiState(
                selectedPeriod = StatsPeriodTab.DAY,
                summary = summary,
                goals = ReadingGoals(pagesPerDay = 20, minutesPerDay = 30, comicsPerMonth = 4),
                achievements = emptyList(),
                pendingAchievementDialog = null,
                eInkMode = false
            )
        )

        composeRule.setContent {
            PanelFlowTheme {
                ProvideAppLocale(language = AppLanguage.SPANISH) {
                    ReadingStatsScreen(
                        state = uiStateHolder.value,
                        onBack = null,
                        onSaveGoals = { newGoals ->
                            lastSavedGoals = newGoals
                            uiStateHolder.value = uiStateHolder.value.copy(goals = newGoals)
                        },
                        onClearStats = {}
                    )
                }
            }
        }

        // Scroll to My Goals section and verify button + 3 cards
        composeRule.onNodeWithTag("stats_lazy_column").performScrollToKey("my_goals_section")
        composeRule.onNodeWithTag("stats_my_goals_button").assertIsDisplayed()
        composeRule.onNodeWithText("Mis objetivos").assertIsDisplayed()
        composeRule.onNodeWithText("12 / 20").assertIsDisplayed()
        composeRule.onNodeWithText("18 / 30").assertIsDisplayed()
        composeRule.onNodeWithText("2 / 4").assertIsDisplayed()
        composeRule.onNodeWithTag("stats_goal_check_pages").assertDoesNotExist()

        // Open modal -> test empty / 0 validation -> must show "Debe ser mayor a 0" and not save
        composeRule.onNodeWithTag("stats_my_goals_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("stats_goals_dialog").assertExists()

        composeRule.onNodeWithTag("stats_goal_input_pages").performTextClearance()
        composeRule.onNodeWithTag("stats_goal_input_minutes").performTextClearance()
        composeRule.onNodeWithTag("stats_goal_input_minutes").performTextInput("0")
        composeRule.onNodeWithTag("stats_goals_save_button").performClick()
        composeRule.waitForIdle()

        assertNull(lastSavedGoals)
        composeRule.onNodeWithTag("stats_goal_error_pages").assertIsDisplayed()
        composeRule.onNodeWithTag("stats_goal_error_minutes").assertIsDisplayed()
        composeRule.onNodeWithTag("stats_goals_dialog").assertExists()

        // Cancel -> closes without changing anything
        composeRule.onNodeWithTag("stats_goals_cancel_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("stats_goals_dialog").assertDoesNotExist()
        composeRule.onNodeWithText("12 / 20").assertIsDisplayed()

        // Reopen modal, lower pages target via stepper (20 -> 15 -> 10) and lower comics (4 -> 2), then Save
        composeRule.onNodeWithTag("stats_my_goals_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("stats_goal_minus_pages").performScrollTo().performClick() // 15
        composeRule.onNodeWithTag("stats_goal_minus_pages").performScrollTo().performClick() // 10
        composeRule.onNodeWithTag("stats_goal_minus_comics").performScrollTo().performClick() // 3
        composeRule.onNodeWithTag("stats_goal_minus_comics").performScrollTo().performClick() // 2
        composeRule.onNodeWithTag("stats_goals_save_button").performClick()
        composeRule.waitForIdle()

        assertEquals(ReadingGoals(pagesPerDay = 10, minutesPerDay = 30, comicsPerMonth = 2), lastSavedGoals)
        composeRule.onNodeWithTag("stats_goals_dialog").assertDoesNotExist()

        // Cards update immediately and completed goals show check icons
        composeRule.onNodeWithText("12 / 10").assertIsDisplayed()
        composeRule.onNodeWithText("2 / 2").assertIsDisplayed()
        composeRule.onNodeWithTag("stats_goal_check_pages").assertIsDisplayed()
        composeRule.onNodeWithTag("stats_goal_check_comics").assertIsDisplayed()
        composeRule.onNodeWithTag("stats_goal_check_minutes").assertDoesNotExist()
    }

    @Test
    fun `my goals section and dialog render cleanly in eink mode`() {
        val now = calMs(2026, Calendar.JUNE, 14, 15, 0)
        val summary = ReadingStatsCalculator.computeSummary(
            history = emptyList(),
            dailyStats = listOf(dailyEntity(now, pages = 20, timeMs = 30 * 60_000L)),
            nowMs = now
        )

        composeRule.setContent {
            PanelFlowTheme {
                ProvideAppLocale(language = AppLanguage.SPANISH) {
                    ReadingStatsScreen(
                        state = ReadingStatsUiState(
                            selectedPeriod = StatsPeriodTab.DAY,
                            summary = summary,
                            goals = ReadingGoals(),
                            eInkMode = true
                        ),
                        onBack = null,
                        onClearStats = {}
                    )
                }
            }
        }

        composeRule.onNodeWithTag("stats_lazy_column").performScrollToKey("my_goals_section")
        composeRule.onNodeWithTag("stats_goal_check_pages").assertIsDisplayed()
        composeRule.onNodeWithTag("stats_goal_check_minutes").assertIsDisplayed()
        composeRule.onNodeWithTag("stats_my_goals_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("stats_goals_dialog").assertExists()
    }
}
