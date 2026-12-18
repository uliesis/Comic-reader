package com.example.data.library

import androidx.compose.runtime.Immutable
import com.example.data.local.ComicBookEntity
import com.example.data.local.ReadingDailyStatsEntity
import com.example.data.local.ReadingGuideEntity
import com.example.data.local.ReadingGuideStepEntity
import com.example.data.local.ReadingHistoryEntity
import com.example.model.AppLanguage
import java.text.DateFormatSymbols
import java.util.Calendar
import java.util.Locale

enum class StatsPeriodTab {
    DAY,
    WEEK,
    MONTH,
    RATINGS
}

@Immutable
data class RatedComicItem(
    val stepId: Long,
    val guideId: Long,
    val title: String,
    val issueNumber: String,
    val publisher: String,
    val rating: Int,
    val updatedAt: Long,
    val coverUrl: String?,
    val localCoverPath: String?,
    val linkedFileMissing: Boolean
)

@Immutable
data class PublisherRatingSummary(
    val publisher: String,
    val averageRating: Double,
    val ratedComicsCount: Int
)

@Immutable
data class RatingsStatsSummary(
    val ratedCount: Int = 0,
    val averageRating: Double = 0.0,
    val distribution: Map<Int, Int> = mapOf(5 to 0, 4 to 0, 3 to 0, 2 to 0, 1 to 0),
    val lastRated: List<RatedComicItem> = emptyList(),
    val publisherAverages: List<PublisherRatingSummary> = emptyList()
)

@Immutable
data class DailyReadingPoint(
    val dayKey: String,
    val weekday: Int,
    val pagesRead: Int,
    val isToday: Boolean
)

@Immutable
data class WeeklyReadingPoint(
    val weekStartMs: Long,
    val weekEndMs: Long,
    val startDayKey: String,
    val endDayKey: String,
    val pagesRead: Int,
    val isCurrentWeek: Boolean
)

@Immutable
data class AchievementProgress(
    val id: ReadingAchievementId,
    val isUnlocked: Boolean,
    val remainingCount: Int,
    val unlockedAtMs: Long?,
    val dialogShown: Boolean
)

@Immutable
data class PeriodReadingTotals(
    val finishedComics: Int = 0,
    val pagesRead: Int = 0,
    val readingTimeMs: Long = 0L
)

@Immutable
data class TopSeriesStats(
    val seriesName: String,
    val totalPagesRead: Int,
    val totalReadingTimeMs: Long,
    val comicsCount: Int,
    val finishedCount: Int
)

@Immutable
data class MonthlyReadingPoint(
    val yearMonth: String,
    val label: String,
    val pagesRead: Int,
    val finishedComics: Int
)

@Immutable
data class ReadingStatsSummary(
    val totalFinishedComics: Int = 0,
    val totalPagesRead: Int = 0,
    val totalReadingTimeMs: Long = 0L,
    val thisMonth: PeriodReadingTotals = PeriodReadingTotals(),
    val thisYear: PeriodReadingTotals = PeriodReadingTotals(),
    val currentStreakDays: Int = 0,
    val topSeries: TopSeriesStats? = null,
    val lastSixMonths: List<MonthlyReadingPoint> = emptyList(),
    val historyItems: List<ReadingHistoryEntity> = emptyList(),
    val hasAnyData: Boolean = false,
    val today: PeriodReadingTotals = PeriodReadingTotals(),
    val lastSevenDays: List<DailyReadingPoint> = emptyList(),
    val thisWeek: PeriodReadingTotals = PeriodReadingTotals(),
    val previousWeekPages: Int = 0,
    val lastFourWeeks: List<WeeklyReadingPoint> = emptyList(),
    val maxDailyPages: Int = 0,
    val hasNightReadingEvent: Boolean = false,
    val hasEarlyBirdReadingEvent: Boolean = false,
    val hasWeekendReadingCombo: Boolean = false,
    val distinctFinishedSeriesCount: Int = 0
)

@Immutable
data class AchievementExtraContext(
    val completedGuidesCount: Int = 0,
    val ratedComicsCount: Int = 0,
    val hasReadComic: Boolean = false,
    val hasReadManga: Boolean = false
)

object ReadingStatsCalculator {

    private val englishShortMonths = arrayOf(
        "Jan", "Feb", "Mar", "Apr", "May", "Jun",
        "Jul", "Aug", "Sep", "Oct", "Nov", "Dec"
    )

    private val spanishShortMonths = arrayOf(
        "Ene", "Feb", "Mar", "Abr", "May", "Jun",
        "Jul", "Ago", "Sep", "Oct", "Nov", "Dic"
    )

    private val englishShortWeekdays = mapOf(
        Calendar.MONDAY to "Mon",
        Calendar.TUESDAY to "Tue",
        Calendar.WEDNESDAY to "Wed",
        Calendar.THURSDAY to "Thu",
        Calendar.FRIDAY to "Fri",
        Calendar.SATURDAY to "Sat",
        Calendar.SUNDAY to "Sun"
    )

    private val spanishShortWeekdays = mapOf(
        Calendar.MONDAY to "Lun",
        Calendar.TUESDAY to "Mar",
        Calendar.WEDNESDAY to "Mié",
        Calendar.THURSDAY to "Jue",
        Calendar.FRIDAY to "Vie",
        Calendar.SATURDAY to "Sáb",
        Calendar.SUNDAY to "Dom"
    )

    fun formatMonthLabel(yearMonth: String, language: AppLanguage = AppLanguage.ENGLISH): String {
        val monthPart = yearMonth.substringAfter('-', "").toIntOrNull() ?: return yearMonth
        val idx = (monthPart - 1).coerceIn(0, 11)
        val table = when (language) {
            AppLanguage.SPANISH -> spanishShortMonths
            AppLanguage.ENGLISH -> englishShortMonths
        }
        return table.getOrElse(idx) {
            DateFormatSymbols(language.locale).shortMonths.getOrNull(idx).orEmpty()
        }
    }

    fun formatWeekdayShort(weekday: Int, language: AppLanguage = AppLanguage.ENGLISH): String {
        val table = when (language) {
            AppLanguage.SPANISH -> spanishShortWeekdays
            AppLanguage.ENGLISH -> englishShortWeekdays
        }
        return table[weekday] ?: ""
    }

    fun formatWeekStartLabel(weekStartMs: Long, language: AppLanguage = AppLanguage.ENGLISH): String {
        val cal = Calendar.getInstance().apply { timeInMillis = weekStartMs }
        val day = cal.get(Calendar.DAY_OF_MONTH)
        val monthIdx = cal.get(Calendar.MONTH).coerceIn(0, 11)
        return when (language) {
            AppLanguage.SPANISH -> "$day ${spanishShortMonths[monthIdx].lowercase(Locale.ROOT)}"
            AppLanguage.ENGLISH -> "${englishShortMonths[monthIdx]} $day"
        }
    }

    fun resolveSeriesName(book: ComicBookEntity): String? {
        if (book.seriesExcluded) return null
        val manual = book.manualSeriesName?.trim()?.takeIf { it.isNotEmpty() }
        if (manual != null) return manual
        val rawName = book.fileName.ifBlank { book.title }
        return SeriesNameParser.parse(rawName).displaySeriesName.trim().takeIf { it.isNotEmpty() }
    }

    fun formatDayKey(timestampMs: Long): String {
        val cal = Calendar.getInstance().apply { timeInMillis = timestampMs }
        return String.format(
            Locale.US,
            "%04d-%02d-%02d",
            cal.get(Calendar.YEAR),
            cal.get(Calendar.MONTH) + 1,
            cal.get(Calendar.DAY_OF_MONTH)
        )
    }

    fun formatYearMonth(timestampMs: Long): String {
        val cal = Calendar.getInstance().apply { timeInMillis = timestampMs }
        return String.format(
            Locale.US,
            "%04d-%02d",
            cal.get(Calendar.YEAR),
            cal.get(Calendar.MONTH) + 1
        )
    }

    fun formatDuration(ms: Long): String {
        val safeMs = ms.coerceAtLeast(0L)
        if (safeMs == 0L) return "0 min"
        val totalSeconds = safeMs / 1000L
        if (totalSeconds < 60L) return "< 1 min"
        val totalMinutes = totalSeconds / 60L
        val hours = totalMinutes / 60L
        val minutes = totalMinutes % 60L
        return when {
            hours > 0L && minutes > 0L -> "${hours}h ${minutes}m"
            hours > 0L -> "${hours}h"
            else -> "$minutes min"
        }
    }

    fun formatMinutes(ms: Long): String {
        val safeMs = ms.coerceAtLeast(0L)
        if (safeMs == 0L) return "0 min"
        val totalSeconds = safeMs / 1000L
        if (totalSeconds < 60L) return "< 1 min"
        val totalMinutes = totalSeconds / 60L
        return "$totalMinutes min"
    }

    fun isNightReadingTimestamp(timestampMs: Long?): Boolean {
        if (timestampMs == null || timestampMs <= 0L) return false
        val cal = Calendar.getInstance().apply { timeInMillis = timestampMs }
        val hour = cal.get(Calendar.HOUR_OF_DAY)
        return hour >= 22 || hour < 4
    }

    fun isEarlyBirdTimestamp(timestampMs: Long?): Boolean {
        if (timestampMs == null || timestampMs <= 0L) return false
        val cal = Calendar.getInstance().apply { timeInMillis = timestampMs }
        val hour = cal.get(Calendar.HOUR_OF_DAY)
        return hour in 4..7
    }

    fun hasSaturdaySundayCombo(activeDays: Set<String>): Boolean {
        if (activeDays.size < 2) return false
        val cal = Calendar.getInstance()
        for (dayKey in activeDays) {
            val parts = dayKey.split('-')
            if (parts.size != 3) continue
            val year = parts[0].toIntOrNull() ?: continue
            val month = parts[1].toIntOrNull() ?: continue
            val day = parts[2].toIntOrNull() ?: continue
            cal.clear()
            cal.set(year, month - 1, day, 12, 0, 0)
            if (cal.get(Calendar.DAY_OF_WEEK) == Calendar.SATURDAY) {
                cal.add(Calendar.DAY_OF_MONTH, 1)
                if (formatDayKey(cal.timeInMillis) in activeDays) {
                    return true
                }
            }
        }
        return false
    }

    fun computeSummary(
        history: List<ReadingHistoryEntity>,
        dailyStats: List<ReadingDailyStatsEntity>,
        nowMs: Long = System.currentTimeMillis()
    ): ReadingStatsSummary {
        val nowCal = Calendar.getInstance().apply { timeInMillis = nowMs }
        val currentYear = String.format(Locale.US, "%04d", nowCal.get(Calendar.YEAR))
        val currentYearMonth = formatYearMonth(nowMs)
        val todayKey = formatDayKey(nowMs)

        val currentWeekStartCal = Calendar.getInstance().apply {
            timeInMillis = nowMs
            set(Calendar.HOUR_OF_DAY, 12)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            val daysFromMonday = (get(Calendar.DAY_OF_WEEK) - Calendar.MONDAY + 7) % 7
            add(Calendar.DAY_OF_MONTH, -daysFromMonday)
        }
        val currentWeekDayKeys = HashSet<String>(7)
        val prevWeekDayKeys = HashSet<String>(7)
        run {
            val c = currentWeekStartCal.clone() as Calendar
            repeat(7) {
                currentWeekDayKeys.add(formatDayKey(c.timeInMillis))
                c.add(Calendar.DAY_OF_MONTH, 1)
            }
            val p = currentWeekStartCal.clone() as Calendar
            p.add(Calendar.DAY_OF_MONTH, -7)
            repeat(7) {
                prevWeekDayKeys.add(formatDayKey(p.timeInMillis))
                p.add(Calendar.DAY_OF_MONTH, 1)
            }
        }

        val totalFinishedComics = history.count { it.isFinished }
        val totalPagesRead = maxOf(
            history.sumOf { it.pagesRead },
            dailyStats.sumOf { it.pagesRead }
        )
        val totalReadingTimeMs = maxOf(
            history.sumOf { it.readingTimeMs },
            dailyStats.sumOf { it.readingTimeMs }
        )

        var monthPages = 0
        var monthTimeMs = 0L
        var yearPages = 0
        var yearTimeMs = 0L
        var todayPages = 0
        var todayTimeMs = 0L
        var weekPages = 0
        var weekTimeMs = 0L
        var previousWeekPages = 0
        var maxDailyPages = 0

        val pagesByYearMonth = HashMap<String, Int>()
        val pagesByDayKey = HashMap<String, Int>()
        val activeDays = HashSet<String>()

        for (day in dailyStats) {
            pagesByYearMonth[day.yearMonth] = (pagesByYearMonth[day.yearMonth] ?: 0) + day.pagesRead
            pagesByDayKey[day.dayKey] = (pagesByDayKey[day.dayKey] ?: 0) + day.pagesRead
            if (day.pagesRead > maxDailyPages) {
                maxDailyPages = day.pagesRead
            }
            if (day.yearMonth == currentYearMonth) {
                monthPages += day.pagesRead
                monthTimeMs += day.readingTimeMs
            }
            if (day.yearMonth.startsWith(currentYear)) {
                yearPages += day.pagesRead
                yearTimeMs += day.readingTimeMs
            }
            if (day.dayKey == todayKey) {
                todayPages += day.pagesRead
                todayTimeMs += day.readingTimeMs
            }
            if (day.dayKey in currentWeekDayKeys) {
                weekPages += day.pagesRead
                weekTimeMs += day.readingTimeMs
            } else if (day.dayKey in prevWeekDayKeys) {
                previousWeekPages += day.pagesRead
            }
            if (day.pagesRead > 0 || day.readingTimeMs > 0L) {
                activeDays.add(day.dayKey)
            }
        }

        var monthFinished = 0
        var yearFinished = 0
        var todayFinished = 0
        var weekFinished = 0
        var hasNightReadingEvent = false
        var hasEarlyBirdReadingEvent = false
        val finishedByYearMonth = HashMap<String, Int>()
        val finishedSeriesKeys = HashSet<String>()

        for (item in history) {
            if (item.lastReadAt > 0L && (item.pagesRead > 0 || item.readingTimeMs > 0L)) {
                activeDays.add(formatDayKey(item.lastReadAt))
                if (!hasNightReadingEvent && isNightReadingTimestamp(item.lastReadAt)) {
                    hasNightReadingEvent = true
                }
                if (!hasEarlyBirdReadingEvent && isEarlyBirdTimestamp(item.lastReadAt)) {
                    hasEarlyBirdReadingEvent = true
                }
            }
            if (!item.isFinished) continue
            item.seriesName?.trim()?.takeIf { it.isNotEmpty() }?.let { series ->
                val key = SeriesNameParser.normalizeSeriesKey(series).ifBlank { series.lowercase(Locale.ROOT) }
                finishedSeriesKeys.add(key)
            }
            val finTs = item.finishedAt ?: continue
            if (!hasNightReadingEvent && isNightReadingTimestamp(finTs)) {
                hasNightReadingEvent = true
            }
            if (!hasEarlyBirdReadingEvent && isEarlyBirdTimestamp(finTs)) {
                hasEarlyBirdReadingEvent = true
            }
            val finYm = formatYearMonth(finTs)
            val finDay = formatDayKey(finTs)
            finishedByYearMonth[finYm] = (finishedByYearMonth[finYm] ?: 0) + 1
            if (finYm == currentYearMonth) {
                monthFinished++
            }
            if (finYm.startsWith(currentYear)) {
                yearFinished++
            }
            if (finDay == todayKey) {
                todayFinished++
            }
            if (finDay in currentWeekDayKeys) {
                weekFinished++
            }
        }

        val currentStreak = computeStreakDays(activeDays, nowMs)
        val topSeries = computeTopSeries(history)
        val sixMonths = buildLastSixMonths(
            nowMs = nowMs,
            pagesByYearMonth = pagesByYearMonth,
            finishedByYearMonth = finishedByYearMonth
        )
        val sevenDays = buildLastSevenDays(
            nowMs = nowMs,
            todayKey = todayKey,
            pagesByDayKey = pagesByDayKey
        )
        val fourWeeks = buildLastFourWeeks(
            currentWeekStartMs = currentWeekStartCal.timeInMillis,
            pagesByDayKey = pagesByDayKey
        )

        val sortedHistory = history.sortedWith(
            compareByDescending<ReadingHistoryEntity> { it.lastReadAt }
                .thenBy { it.title.lowercase(Locale.getDefault()) }
        )

        return ReadingStatsSummary(
            totalFinishedComics = totalFinishedComics,
            totalPagesRead = totalPagesRead,
            totalReadingTimeMs = totalReadingTimeMs,
            thisMonth = PeriodReadingTotals(
                finishedComics = monthFinished,
                pagesRead = monthPages,
                readingTimeMs = monthTimeMs
            ),
            thisYear = PeriodReadingTotals(
                finishedComics = yearFinished,
                pagesRead = yearPages,
                readingTimeMs = yearTimeMs
            ),
            currentStreakDays = currentStreak,
            topSeries = topSeries,
            lastSixMonths = sixMonths,
            historyItems = sortedHistory,
            hasAnyData = history.isNotEmpty() || totalPagesRead > 0 || totalReadingTimeMs > 0L,
            today = PeriodReadingTotals(
                finishedComics = todayFinished,
                pagesRead = todayPages,
                readingTimeMs = todayTimeMs
            ),
            lastSevenDays = sevenDays,
            thisWeek = PeriodReadingTotals(
                finishedComics = weekFinished,
                pagesRead = weekPages,
                readingTimeMs = weekTimeMs
            ),
            previousWeekPages = previousWeekPages,
            lastFourWeeks = fourWeeks,
            maxDailyPages = maxDailyPages,
            hasNightReadingEvent = hasNightReadingEvent,
            hasEarlyBirdReadingEvent = hasEarlyBirdReadingEvent,
            hasWeekendReadingCombo = hasSaturdaySundayCombo(activeDays),
            distinctFinishedSeriesCount = finishedSeriesKeys.size
        )
    }

    fun computeRatingsSummary(
        steps: List<ReadingGuideStepEntity>,
        guides: List<ReadingGuideEntity>,
        books: List<ComicBookEntity>
    ): RatingsStatsSummary {
        val ratedSteps = steps.filter { it.rating in 1..5 }
        if (ratedSteps.isEmpty()) {
            return RatingsStatsSummary()
        }

        val guideById = guides.associateBy { it.id }
        val bookByUri = books.associateBy { it.documentUri }

        val counts = mutableMapOf(5 to 0, 4 to 0, 3 to 0, 2 to 0, 1 to 0)
        var ratingSum = 0
        for (step in ratedSteps) {
            val r = step.rating.coerceIn(1, 5)
            counts[r] = (counts[r] ?: 0) + 1
            ratingSum += r
        }
        val avg = ratingSum.toDouble() / ratedSteps.size.toDouble()

        val lastRated = ratedSteps
            .sortedWith(
                compareByDescending<ReadingGuideStepEntity> { it.updatedAt }
                    .thenByDescending { it.id }
            )
            .take(5)
            .map { step ->
                val resolvedPublisher = step.publisher.trim()
                    .ifBlank { guideById[step.guideId]?.publisher?.trim().orEmpty() }
                val resolvedTitle = step.title.trim()
                    .ifBlank { step.seriesName.trim().ifBlank { "Comic" } }
                val localCover = if (!step.linkedFileMissing) {
                    step.linkedDocumentUri?.let { uri -> bookByUri[uri]?.coverPath }
                } else {
                    null
                }
                RatedComicItem(
                    stepId = step.id,
                    guideId = step.guideId,
                    title = resolvedTitle,
                    issueNumber = step.issueNumber.trim(),
                    publisher = resolvedPublisher,
                    rating = step.rating.coerceIn(1, 5),
                    updatedAt = step.updatedAt,
                    coverUrl = step.coverUrl?.takeIf { it.isNotBlank() },
                    localCoverPath = localCover?.takeIf { it.isNotBlank() },
                    linkedFileMissing = step.linkedFileMissing
                )
            }

        data class PubAcc(
            val displayName: String,
            var ratingSum: Int = 0,
            var count: Int = 0
        )

        val byPublisher = LinkedHashMap<String, PubAcc>()
        for (step in ratedSteps) {
            val pub = step.publisher.trim()
                .ifBlank { guideById[step.guideId]?.publisher?.trim().orEmpty() }
            if (pub.isBlank()) continue
            val key = pub.lowercase(Locale.ROOT)
            val acc = byPublisher.getOrPut(key) { PubAcc(displayName = pub) }
            acc.ratingSum += step.rating.coerceIn(1, 5)
            acc.count += 1
        }

        val publisherAverages = byPublisher.values
            .map { acc ->
                PublisherRatingSummary(
                    publisher = acc.displayName,
                    averageRating = acc.ratingSum.toDouble() / acc.count.toDouble(),
                    ratedComicsCount = acc.count
                )
            }
            .sortedWith(
                compareByDescending<PublisherRatingSummary> { it.averageRating }
                    .thenByDescending { it.ratedComicsCount }
                    .thenBy { it.publisher.lowercase(Locale.ROOT) }
            )

        return RatingsStatsSummary(
            ratedCount = ratedSteps.size,
            averageRating = avg,
            distribution = counts,
            lastRated = lastRated,
            publisherAverages = publisherAverages
        )
    }

    fun evaluateAchievements(
        summary: ReadingStatsSummary,
        persistedRecords: Map<ReadingAchievementId, AchievementRecord>,
        extraContext: AchievementExtraContext = AchievementExtraContext()
    ): List<AchievementProgress> {
        val dualFormatCount = (if (extraContext.hasReadComic) 1 else 0) + (if (extraContext.hasReadManga) 1 else 0)
        return ReadingAchievementId.entries.map { id ->
            val record = persistedRecords[id] ?: AchievementRecord()
            val conditionMet = when (id) {
                ReadingAchievementId.FIRST_COMIC -> summary.totalFinishedComics >= 1
                ReadingAchievementId.STREAK_7_DAYS -> summary.currentStreakDays >= 7
                ReadingAchievementId.PAGES_100 -> summary.totalPagesRead >= 100
                ReadingAchievementId.MARATHON_50 -> summary.maxDailyPages >= 50
                ReadingAchievementId.NIGHT_READER -> summary.hasNightReadingEvent
                ReadingAchievementId.EXPLORER_3_SERIES -> summary.distinctFinishedSeriesCount >= 3
                ReadingAchievementId.COMICS_10 -> summary.totalFinishedComics >= 10
                ReadingAchievementId.COMICS_50 -> summary.totalFinishedComics >= 50
                ReadingAchievementId.PAGES_500 -> summary.totalPagesRead >= 500
                ReadingAchievementId.PAGES_1000 -> summary.totalPagesRead >= 1000
                ReadingAchievementId.STREAK_30_DAYS -> summary.currentStreakDays >= 30
                ReadingAchievementId.EARLY_BIRD -> summary.hasEarlyBirdReadingEvent
                ReadingAchievementId.WEEKEND_READER -> summary.hasWeekendReadingCombo
                ReadingAchievementId.SUPER_MARATHON_100 -> summary.maxDailyPages >= 100
                ReadingAchievementId.MULTIVERSE_10_SERIES -> summary.distinctFinishedSeriesCount >= 10
                ReadingAchievementId.GUIDE_COMPLETED -> extraContext.completedGuidesCount >= 1
                ReadingAchievementId.CRITIC_10_RATINGS -> extraContext.ratedComicsCount >= 10
                ReadingAchievementId.DUAL_FORMAT -> extraContext.hasReadComic && extraContext.hasReadManga
            }
            val isUnlocked = record.isUnlocked || conditionMet
            val remaining = if (isUnlocked) {
                0
            } else {
                when (id) {
                    ReadingAchievementId.FIRST_COMIC -> (1 - summary.totalFinishedComics).coerceAtLeast(1)
                    ReadingAchievementId.STREAK_7_DAYS -> (7 - summary.currentStreakDays).coerceAtLeast(1)
                    ReadingAchievementId.PAGES_100 -> (100 - summary.totalPagesRead).coerceAtLeast(1)
                    ReadingAchievementId.MARATHON_50 -> (50 - summary.today.pagesRead).coerceAtLeast(1)
                    ReadingAchievementId.NIGHT_READER -> 1
                    ReadingAchievementId.EXPLORER_3_SERIES -> (3 - summary.distinctFinishedSeriesCount).coerceAtLeast(1)
                    ReadingAchievementId.COMICS_10 -> (10 - summary.totalFinishedComics).coerceAtLeast(1)
                    ReadingAchievementId.COMICS_50 -> (50 - summary.totalFinishedComics).coerceAtLeast(1)
                    ReadingAchievementId.PAGES_500 -> (500 - summary.totalPagesRead).coerceAtLeast(1)
                    ReadingAchievementId.PAGES_1000 -> (1000 - summary.totalPagesRead).coerceAtLeast(1)
                    ReadingAchievementId.STREAK_30_DAYS -> (30 - summary.currentStreakDays).coerceAtLeast(1)
                    ReadingAchievementId.EARLY_BIRD -> 1
                    ReadingAchievementId.WEEKEND_READER -> 1
                    ReadingAchievementId.SUPER_MARATHON_100 -> (100 - summary.today.pagesRead).coerceAtLeast(1)
                    ReadingAchievementId.MULTIVERSE_10_SERIES -> (10 - summary.distinctFinishedSeriesCount).coerceAtLeast(1)
                    ReadingAchievementId.GUIDE_COMPLETED -> 1
                    ReadingAchievementId.CRITIC_10_RATINGS -> (10 - extraContext.ratedComicsCount).coerceAtLeast(1)
                    ReadingAchievementId.DUAL_FORMAT -> (2 - dualFormatCount).coerceAtLeast(1)
                }
            }
            AchievementProgress(
                id = id,
                isUnlocked = isUnlocked,
                remainingCount = remaining,
                unlockedAtMs = record.unlockedAtMs.takeIf { it > 0L },
                dialogShown = record.dialogShown
            )
        }
    }

    private fun buildLastSevenDays(
        nowMs: Long,
        todayKey: String,
        pagesByDayKey: Map<String, Int>
    ): List<DailyReadingPoint> {
        val result = ArrayList<DailyReadingPoint>(7)
        val cal = Calendar.getInstance().apply {
            timeInMillis = nowMs
            set(Calendar.HOUR_OF_DAY, 12)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            add(Calendar.DAY_OF_MONTH, -6)
        }
        repeat(7) {
            val key = formatDayKey(cal.timeInMillis)
            result.add(
                DailyReadingPoint(
                    dayKey = key,
                    weekday = cal.get(Calendar.DAY_OF_WEEK),
                    pagesRead = pagesByDayKey[key] ?: 0,
                    isToday = (key == todayKey)
                )
            )
            cal.add(Calendar.DAY_OF_MONTH, 1)
        }
        return result
    }

    private fun buildLastFourWeeks(
        currentWeekStartMs: Long,
        pagesByDayKey: Map<String, Int>
    ): List<WeeklyReadingPoint> {
        val result = ArrayList<WeeklyReadingPoint>(4)
        val cal = Calendar.getInstance().apply {
            timeInMillis = currentWeekStartMs
            add(Calendar.DAY_OF_MONTH, -21)
        }
        repeat(4) { idx ->
            val weekStartMs = cal.timeInMillis
            val startDayKey = formatDayKey(weekStartMs)
            var weekPages = 0
            var endMs = weekStartMs
            repeat(7) { dayOffset ->
                val dayKey = formatDayKey(cal.timeInMillis)
                weekPages += pagesByDayKey[dayKey] ?: 0
                endMs = cal.timeInMillis
                if (dayOffset < 6) {
                    cal.add(Calendar.DAY_OF_MONTH, 1)
                }
            }
            val endDayKey = formatDayKey(endMs)
            result.add(
                WeeklyReadingPoint(
                    weekStartMs = weekStartMs,
                    weekEndMs = endMs,
                    startDayKey = startDayKey,
                    endDayKey = endDayKey,
                    pagesRead = weekPages,
                    isCurrentWeek = (idx == 3)
                )
            )
            cal.add(Calendar.DAY_OF_MONTH, 1)
        }
        return result
    }

    fun computeStreakDays(activeDayKeys: Set<String>, nowMs: Long = System.currentTimeMillis()): Int {
        if (activeDayKeys.isEmpty()) return 0
        val cursor = Calendar.getInstance().apply {
            timeInMillis = nowMs
            set(Calendar.HOUR_OF_DAY, 12)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val todayKey = formatDayKey(cursor.timeInMillis)
        if (todayKey !in activeDayKeys) {
            cursor.add(Calendar.DAY_OF_MONTH, -1)
            val yesterdayKey = formatDayKey(cursor.timeInMillis)
            if (yesterdayKey !in activeDayKeys) {
                return 0
            }
        }
        var streak = 0
        while (true) {
            val key = formatDayKey(cursor.timeInMillis)
            if (key in activeDayKeys) {
                streak++
                cursor.add(Calendar.DAY_OF_MONTH, -1)
            } else {
                break
            }
        }
        return streak
    }

    private fun computeTopSeries(history: List<ReadingHistoryEntity>): TopSeriesStats? {
        data class SeriesAccumulator(
            var bestDisplayName: String,
            var totalPages: Int = 0,
            var totalTimeMs: Long = 0L,
            var comicsCount: Int = 0,
            var finishedCount: Int = 0
        )

        val grouped = LinkedHashMap<String, SeriesAccumulator>()
        for (item in history) {
            val series = item.seriesName?.trim()?.takeIf { it.isNotEmpty() } ?: continue
            val key = SeriesNameParser.normalizeSeriesKey(series).ifBlank { series.lowercase(Locale.ROOT) }
            val acc = grouped.getOrPut(key) { SeriesAccumulator(bestDisplayName = series) }
            acc.totalPages += item.pagesRead
            acc.totalTimeMs += item.readingTimeMs
            acc.comicsCount += 1
            if (item.isFinished) acc.finishedCount += 1
        }

        val best = grouped.values.maxWithOrNull(
            compareBy<SeriesAccumulator> { it.totalTimeMs }
                .thenBy { it.totalPages }
                .thenBy { it.finishedCount }
                .thenBy { it.comicsCount }
        ) ?: return null

        return TopSeriesStats(
            seriesName = best.bestDisplayName,
            totalPagesRead = best.totalPages,
            totalReadingTimeMs = best.totalTimeMs,
            comicsCount = best.comicsCount,
            finishedCount = best.finishedCount
        )
    }

    private fun buildLastSixMonths(
        nowMs: Long,
        pagesByYearMonth: Map<String, Int>,
        finishedByYearMonth: Map<String, Int>
    ): List<MonthlyReadingPoint> {
        val result = ArrayList<MonthlyReadingPoint>(6)
        val cal = Calendar.getInstance().apply {
            timeInMillis = nowMs
            set(Calendar.DAY_OF_MONTH, 1)
            set(Calendar.HOUR_OF_DAY, 12)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            add(Calendar.MONTH, -5)
        }

        repeat(6) {
            val year = cal.get(Calendar.YEAR)
            val monthIdx = cal.get(Calendar.MONTH).coerceIn(0, 11)
            val ym = String.format(Locale.US, "%04d-%02d", year, monthIdx + 1)
            val label = englishShortMonths.getOrElse(monthIdx) {
                DateFormatSymbols(Locale.US).shortMonths.getOrNull(monthIdx).orEmpty()
            }
            result.add(
                MonthlyReadingPoint(
                    yearMonth = ym,
                    label = label,
                    pagesRead = pagesByYearMonth[ym] ?: 0,
                    finishedComics = finishedByYearMonth[ym] ?: 0
                )
            )
            cal.add(Calendar.MONTH, 1)
        }
        return result
    }
}

/**
 * Accumulates real active reading time in foreground only and stops counting
 * after [inactivityTimeoutMs] without user interaction.
 */
class ReadingSessionTimeTracker(
    private val inactivityTimeoutMs: Long = DEFAULT_INACTIVITY_TIMEOUT_MS
) {
    private var isForeground: Boolean = false
    private var lastTickElapsedMs: Long = 0L
    private var lastActivityElapsedMs: Long = 0L
    private var pendingMs: Long = 0L

    fun onForegroundChanged(inForeground: Boolean, nowElapsedMs: Long): Long {
        if (inForeground == isForeground) {
            return if (inForeground) settlePending(nowElapsedMs) else 0L
        }
        return if (inForeground) {
            isForeground = true
            lastTickElapsedMs = nowElapsedMs
            lastActivityElapsedMs = nowElapsedMs
            0L
        } else {
            val delta = settleAndDrain(nowElapsedMs)
            isForeground = false
            delta
        }
    }

    fun noteActivity(nowElapsedMs: Long) {
        if (!isForeground) return
        settlePending(nowElapsedMs)
        lastActivityElapsedMs = maxOf(lastActivityElapsedMs, nowElapsedMs)
    }

    fun settlePending(nowElapsedMs: Long): Long {
        if (!isForeground) return pendingMs
        if (nowElapsedMs > lastTickElapsedMs) {
            val activeCapMs = lastActivityElapsedMs + inactivityTimeoutMs
            val effectiveEndMs = minOf(nowElapsedMs, activeCapMs)
            if (effectiveEndMs > lastTickElapsedMs) {
                pendingMs += (effectiveEndMs - lastTickElapsedMs)
            }
            lastTickElapsedMs = nowElapsedMs
        }
        return pendingMs
    }

    fun drainPending(nowElapsedMs: Long): Long {
        settlePending(nowElapsedMs)
        val out = pendingMs
        pendingMs = 0L
        return out
    }

    private fun settleAndDrain(nowElapsedMs: Long): Long = drainPending(nowElapsedMs)

    fun reset(nowElapsedMs: Long) {
        lastTickElapsedMs = nowElapsedMs
        lastActivityElapsedMs = nowElapsedMs
        pendingMs = 0L
    }

    companion object {
        const val DEFAULT_INACTIVITY_TIMEOUT_MS = 60_000L
    }
}
