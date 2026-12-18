package com.example.ui.stats

import android.app.Application
import androidx.compose.runtime.Immutable
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.library.AchievementExtraContext
import com.example.data.library.AchievementProgress
import com.example.data.library.AchievementRecord
import com.example.data.library.MonthlyRecapData
import com.example.data.library.RatingsStatsSummary
import com.example.data.library.ReadingAchievementId
import com.example.data.library.ReadingGoals
import com.example.data.library.ReadingStatsCalculator
import com.example.data.library.ReadingStatsSummary
import com.example.data.library.StatsAchievementsStore
import com.example.data.library.StatsGoalsStore
import com.example.data.library.StatsPeriodTab
import com.example.data.library.YearlyRecapCalculator
import com.example.data.library.YearlyRecapData
import com.example.data.repository.CollectionRepository
import com.example.data.repository.LibraryRepository
import com.example.model.ComicType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@Immutable
data class ReadingStatsUiState(
    val selectedPeriod: StatsPeriodTab = StatsPeriodTab.DAY,
    val summary: ReadingStatsSummary = ReadingStatsSummary(),
    val goals: ReadingGoals = ReadingGoals(),
    val achievements: List<AchievementProgress> = emptyList(),
    val pendingAchievementDialog: AchievementProgress? = null,
    val libraryBookUris: Set<String> = emptySet(),
    val eInkMode: Boolean = false,
    val recapAvailableYears: List<Int> = listOf(YearlyRecapCalculator.currentYear()),
    val selectedRecapYear: Int = YearlyRecapCalculator.currentYear(),
    val yearlyRecap: YearlyRecapData = YearlyRecapData(year = YearlyRecapCalculator.currentYear()),
    val recapAvailableMonths: List<String> = listOf(YearlyRecapCalculator.currentYearMonth()),
    val selectedRecapYearMonth: String = YearlyRecapCalculator.currentYearMonth(),
    val monthlyRecap: MonthlyRecapData = MonthlyRecapData(yearMonth = YearlyRecapCalculator.currentYearMonth()),
    val ratingsSummary: RatingsStatsSummary = RatingsStatsSummary()
)

class ReadingStatsViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = LibraryRepository(application)
    private val collectionRepository = CollectionRepository(application)
    private val achievementsStore = StatsAchievementsStore(application)
    private val goalsStore = StatsGoalsStore(application)
    private val selectedPeriodFlow = MutableStateFlow(StatsPeriodTab.DAY)
    private val selectedRecapYearFlow = MutableStateFlow<Int?>(null)
    private val selectedRecapYearMonthFlow = MutableStateFlow<String?>(null)

    internal var currentTimeMsProvider: () -> Long = { System.currentTimeMillis() }

    init {
        viewModelScope.launch {
            repository.ensureCleanStatsResetOnce()
        }
    }

    private data class RatingsAndCollectionStats(
        val ratingsSummary: RatingsStatsSummary,
        val completedGuidesCount: Int,
        val hasReadGuideComic: Boolean,
        val hasReadGuideManga: Boolean
    )

    private val ratingsAndCollectionFlow = combine(
        collectionRepository.allGuideSteps,
        collectionRepository.allGuides,
        repository.books
    ) { steps, guides, books ->
        val ratingsSummary = ReadingStatsCalculator.computeRatingsSummary(
            steps = steps,
            guides = guides,
            books = books
        )
        val stepsByGuideId = steps.groupBy { it.guideId }
        val completedGuidesCount = guides.count { guide ->
            val guideSteps = stepsByGuideId[guide.id].orEmpty()
            guideSteps.isNotEmpty() && guideSteps.all { it.isRead }
        }
        val guideById = guides.associateBy { it.id }
        var hasGuideComic = false
        var hasGuideManga = false
        for (step in steps) {
            if (!step.isRead && !step.isReading) continue
            val rawType = step.comicType ?: guideById[step.guideId]?.comicType
            when (rawType?.let { runCatching { ComicType.valueOf(it) }.getOrNull() }) {
                ComicType.COMIC -> hasGuideComic = true
                ComicType.MANGA -> hasGuideManga = true
                else -> Unit
            }
        }
        RatingsAndCollectionStats(
            ratingsSummary = ratingsSummary,
            completedGuidesCount = completedGuidesCount,
            hasReadGuideComic = hasGuideComic,
            hasReadGuideManga = hasGuideManga
        )
    }

    val uiState: StateFlow<ReadingStatsUiState> = combine(
        repository.readingHistory,
        repository.readingDailyStats,
        repository.books,
        repository.preferences,
        selectedPeriodFlow,
        achievementsStore.recordsFlow,
        goalsStore.goalsFlow,
        selectedRecapYearFlow,
        selectedRecapYearMonthFlow,
        ratingsAndCollectionFlow
    ) { values ->
        @Suppress("UNCHECKED_CAST")
        val history = values[0] as List<com.example.data.local.ReadingHistoryEntity>
        @Suppress("UNCHECKED_CAST")
        val dailyStats = values[1] as List<com.example.data.local.ReadingDailyStatsEntity>
        @Suppress("UNCHECKED_CAST")
        val books = values[2] as List<com.example.data.local.ComicBookEntity>
        val prefs = values[3] as com.example.data.local.ReaderPreferences
        val selectedPeriod = values[4] as StatsPeriodTab
        @Suppress("UNCHECKED_CAST")
        val persistedAchievements = values[5] as Map<ReadingAchievementId, AchievementRecord>
        val goals = values[6] as ReadingGoals
        val requestedRecapYear = values[7] as Int?
        val requestedRecapMonth = values[8] as String?
        val collectionStats = values[9] as RatingsAndCollectionStats
        val ratingsSummary = collectionStats.ratingsSummary

        val nowMs = currentTimeMsProvider()
        val summary = ReadingStatsCalculator.computeSummary(
            history = history,
            dailyStats = dailyStats,
            nowMs = nowMs
        )
        val historyReadUris = history.asSequence()
            .filter { it.isFinished || it.pagesRead > 0 || it.readingTimeMs > 0L || it.lastReadAt > 0L }
            .map { it.documentUri }
            .toHashSet()
        var hasReadComic = collectionStats.hasReadGuideComic
        var hasReadManga = collectionStats.hasReadGuideManga
        for (book in books) {
            val wasRead = book.lastReadAt > 0L || book.currentPage > 0 || book.documentUri in historyReadUris
            if (!wasRead) continue
            when (book.comicTypeEnum()) {
                ComicType.COMIC -> hasReadComic = true
                ComicType.MANGA -> hasReadManga = true
                else -> Unit
            }
        }
        val extraContext = AchievementExtraContext(
            completedGuidesCount = collectionStats.completedGuidesCount,
            ratedComicsCount = ratingsSummary.ratedCount,
            hasReadComic = hasReadComic,
            hasReadManga = hasReadManga
        )
        val achievements = ReadingStatsCalculator.evaluateAchievements(
            summary = summary,
            persistedRecords = persistedAchievements,
            extraContext = extraContext
        )

        val newlyUnlocked = achievements.filter { it.isUnlocked && it.unlockedAtMs == null }
        if (newlyUnlocked.isNotEmpty()) {
            viewModelScope.launch {
                achievementsStore.unlockMissing(
                    ids = newlyUnlocked.map { it.id },
                    unlockedAtMs = nowMs
                )
            }
        }

        val pendingDialog = achievements.firstOrNull {
            it.isUnlocked && it.unlockedAtMs != null && !it.dialogShown
        }

        val currentYr = YearlyRecapCalculator.currentYear(nowMs)
        val availableYears = YearlyRecapCalculator.computeSelectableYears(
            history = history,
            dailyStats = dailyStats,
            nowMs = nowMs
        )
        val effectiveRecapYear = requestedRecapYear?.takeIf { it in availableYears } ?: currentYr
        val yearlyRecap = YearlyRecapCalculator.computeRecapForYear(
            year = effectiveRecapYear,
            history = history,
            dailyStats = dailyStats,
            books = books,
            persistedAchievements = persistedAchievements
        )

        val currentYm = YearlyRecapCalculator.currentYearMonth(nowMs)
        val availableMonths = YearlyRecapCalculator.computeSelectableMonths(
            history = history,
            dailyStats = dailyStats,
            nowMs = nowMs
        )
        val effectiveRecapMonth = requestedRecapMonth?.takeIf { it in availableMonths } ?: currentYm
        val monthlyRecap = YearlyRecapCalculator.computeRecapForMonth(
            yearMonth = effectiveRecapMonth,
            history = history,
            dailyStats = dailyStats,
            books = books,
            persistedAchievements = persistedAchievements
        )

        val liveUris = books.asSequence().map { it.documentUri }.toHashSet()
        ReadingStatsUiState(
            selectedPeriod = selectedPeriod,
            summary = summary,
            goals = goals,
            achievements = achievements,
            pendingAchievementDialog = pendingDialog,
            libraryBookUris = liveUris,
            eInkMode = prefs.eInkMode,
            recapAvailableYears = availableYears,
            selectedRecapYear = effectiveRecapYear,
            yearlyRecap = yearlyRecap,
            recapAvailableMonths = availableMonths,
            selectedRecapYearMonth = effectiveRecapMonth,
            monthlyRecap = monthlyRecap,
            ratingsSummary = ratingsSummary
        )
    }
        .flowOn(Dispatchers.Default)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = ReadingStatsUiState()
        )

    fun selectPeriod(period: StatsPeriodTab) {
        selectedPeriodFlow.value = period
    }

    fun selectRecapYear(year: Int) {
        selectedRecapYearFlow.value = year
    }

    fun stepRecapYear(delta: Int) {
        val current = uiState.value
        val years = current.recapAvailableYears
        val idx = years.indexOf(current.selectedRecapYear)
        if (idx >= 0) {
            val targetIdx = (idx + delta).coerceIn(0, years.lastIndex)
            selectedRecapYearFlow.value = years[targetIdx]
        }
    }

    fun selectRecapMonth(yearMonth: String) {
        selectedRecapYearMonthFlow.value = yearMonth
    }

    fun stepRecapMonth(delta: Int) {
        val current = uiState.value
        val months = current.recapAvailableMonths
        val idx = months.indexOf(current.selectedRecapYearMonth)
        if (idx >= 0) {
            val targetIdx = (idx + delta).coerceIn(0, months.lastIndex)
            selectedRecapYearMonthFlow.value = months[targetIdx]
        }
    }

    fun saveGoals(goals: ReadingGoals) {
        viewModelScope.launch {
            goalsStore.saveGoals(goals)
        }
    }

    fun dismissAchievementDialog(id: ReadingAchievementId) {
        viewModelScope.launch {
            achievementsStore.markDialogShown(id)
        }
    }

    fun clearAllStatistics() {
        viewModelScope.launch {
            repository.clearAllReadingStats()
            achievementsStore.clearAll()
        }
    }
}
