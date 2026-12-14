package com.example.data.library

import androidx.compose.runtime.Immutable
import com.example.data.local.ComicBookEntity
import com.example.data.local.ReadingDailyStatsEntity
import com.example.data.local.ReadingHistoryEntity
import com.example.model.AppLanguage
import java.text.DateFormatSymbols
import java.util.Calendar
import java.util.Locale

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
    val hasAnyData: Boolean = false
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

    fun computeSummary(
        history: List<ReadingHistoryEntity>,
        dailyStats: List<ReadingDailyStatsEntity>,
        nowMs: Long = System.currentTimeMillis()
    ): ReadingStatsSummary {
        val nowCal = Calendar.getInstance().apply { timeInMillis = nowMs }
        val currentYear = String.format(Locale.US, "%04d", nowCal.get(Calendar.YEAR))
        val currentYearMonth = formatYearMonth(nowMs)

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

        val pagesByYearMonth = HashMap<String, Int>()
        val activeDays = HashSet<String>()

        for (day in dailyStats) {
            pagesByYearMonth[day.yearMonth] = (pagesByYearMonth[day.yearMonth] ?: 0) + day.pagesRead
            if (day.yearMonth == currentYearMonth) {
                monthPages += day.pagesRead
                monthTimeMs += day.readingTimeMs
            }
            if (day.yearMonth.startsWith(currentYear)) {
                yearPages += day.pagesRead
                yearTimeMs += day.readingTimeMs
            }
            if (day.pagesRead > 0 || day.readingTimeMs > 0L) {
                activeDays.add(day.dayKey)
            }
        }

        var monthFinished = 0
        var yearFinished = 0
        val finishedByYearMonth = HashMap<String, Int>()

        for (item in history) {
            if (item.lastReadAt > 0L && (item.pagesRead > 0 || item.readingTimeMs > 0L)) {
                activeDays.add(formatDayKey(item.lastReadAt))
            }
            if (!item.isFinished) continue
            val finTs = item.finishedAt ?: continue
            val finYm = formatYearMonth(finTs)
            finishedByYearMonth[finYm] = (finishedByYearMonth[finYm] ?: 0) + 1
            if (finYm == currentYearMonth) {
                monthFinished++
            }
            if (finYm.startsWith(currentYear)) {
                yearFinished++
            }
        }

        val currentStreak = computeStreakDays(activeDays, nowMs)
        val topSeries = computeTopSeries(history)
        val sixMonths = buildLastSixMonths(
            nowMs = nowMs,
            pagesByYearMonth = pagesByYearMonth,
            finishedByYearMonth = finishedByYearMonth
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
            hasAnyData = history.isNotEmpty() || totalPagesRead > 0 || totalReadingTimeMs > 0L
        )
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
