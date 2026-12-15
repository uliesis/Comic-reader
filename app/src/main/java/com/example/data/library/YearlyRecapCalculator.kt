package com.example.data.library

import androidx.compose.runtime.Immutable
import com.example.data.local.ComicBookEntity
import com.example.data.local.ReadingDailyStatsEntity
import com.example.data.local.ReadingHistoryEntity
import com.example.model.AppLanguage
import java.io.File
import java.util.Calendar
import java.util.Locale

@Immutable
data class YearlyTopSeries(
    val seriesName: String,
    val totalPagesRead: Int,
    val totalReadingTimeMs: Long,
    val finishedCount: Int,
    val comicsCount: Int,
    val coverPath: String?
)

@Immutable
data class YearlyBestMonth(
    val monthNumber: Int, // 1..12
    val yearMonth: String,
    val pagesRead: Int
)

@Immutable
data class YearlyBestDay(
    val dayKey: String,
    val timestampMs: Long,
    val pagesRead: Int
)

@Immutable
data class YearlyRecapData(
    val year: Int,
    val hasData: Boolean = false,
    val finishedComics: Int = 0,
    val pagesRead: Int = 0,
    val minutesRead: Int = 0,
    val topSeries: YearlyTopSeries? = null,
    val bestMonth: YearlyBestMonth? = null,
    val bestDay: YearlyBestDay? = null,
    val longestStreakDays: Int = 0,
    val unlockedAchievements: List<ReadingAchievementId> = emptyList()
)

object YearlyRecapCalculator {

    private val englishFullMonths = arrayOf(
        "January", "February", "March", "April", "May", "June",
        "July", "August", "September", "October", "November", "December"
    )

    private val spanishFullMonths = arrayOf(
        "Enero", "Febrero", "Marzo", "Abril", "Mayo", "Junio",
        "Julio", "Agosto", "Septiembre", "Octubre", "Noviembre", "Diciembre"
    )

    fun currentYear(nowMs: Long = System.currentTimeMillis()): Int {
        return Calendar.getInstance().apply { timeInMillis = nowMs }.get(Calendar.YEAR)
    }

    fun formatFullMonthName(monthNumber: Int, language: AppLanguage): String {
        val idx = (monthNumber - 1).coerceIn(0, 11)
        return when (language) {
            AppLanguage.SPANISH -> spanishFullMonths[idx]
            AppLanguage.ENGLISH -> englishFullMonths[idx]
        }
    }

    fun computeSelectableYears(
        history: List<ReadingHistoryEntity>,
        dailyStats: List<ReadingDailyStatsEntity>,
        nowMs: Long = System.currentTimeMillis()
    ): List<Int> {
        val years = HashSet<Int>()
        for (day in dailyStats) {
            if (day.pagesRead > 0 || day.readingTimeMs > 0L) {
                parseYearFromPrefix(day.dayKey)?.let { years.add(it) }
                parseYearFromPrefix(day.yearMonth)?.let { years.add(it) }
            }
        }
        for (item in history) {
            val hasActivity = item.isFinished || item.pagesRead > 0 || item.readingTimeMs > 0L
            if (!hasActivity) continue
            if (item.lastReadAt > 0L) {
                years.add(yearOfTimestamp(item.lastReadAt))
            }
            val finTs = item.finishedAt
            if (item.isFinished && finTs != null && finTs > 0L) {
                years.add(yearOfTimestamp(finTs))
            }
        }
        years.add(currentYear(nowMs))
        return years.sorted()
    }

    fun computeRecapForYear(
        year: Int,
        history: List<ReadingHistoryEntity>,
        dailyStats: List<ReadingDailyStatsEntity>,
        books: List<ComicBookEntity>,
        persistedAchievements: Map<ReadingAchievementId, AchievementRecord>
    ): YearlyRecapData {
        val yearPrefix = String.format(Locale.US, "%04d-", year)
        val dailyForYear = dailyStats.filter {
            (it.dayKey.startsWith(yearPrefix) || it.yearMonth.startsWith(yearPrefix)) &&
                (it.pagesRead > 0 || it.readingTimeMs > 0L)
        }

        val historyForYear = history.filter { item ->
            val finishedInYear = item.isFinished && item.finishedAt != null &&
                item.finishedAt > 0L && yearOfTimestamp(item.finishedAt) == year
            val readInYear = item.lastReadAt > 0L && yearOfTimestamp(item.lastReadAt) == year &&
                (item.pagesRead > 0 || item.readingTimeMs > 0L || item.isFinished)
            finishedInYear || readInYear
        }

        val unlockedInYear = ReadingAchievementId.entries.filter { id ->
            val ts = persistedAchievements[id]?.unlockedAtMs ?: 0L
            ts > 0L && yearOfTimestamp(ts) == year
        }

        val finishedComics = history.count { item ->
            item.isFinished && item.finishedAt != null &&
                item.finishedAt > 0L && yearOfTimestamp(item.finishedAt) == year
        }

        val dailyPagesSum = dailyForYear.sumOf { it.pagesRead }
        val dailyTimeSum = dailyForYear.sumOf { it.readingTimeMs }
        val historyPagesSum = historyForYear.sumOf { it.pagesRead }
        val historyTimeSum = historyForYear.sumOf { it.readingTimeMs }

        val pagesRead = if (dailyForYear.isNotEmpty() || dailyPagesSum > 0) dailyPagesSum else historyPagesSum
        val readingTimeMs = if (dailyForYear.isNotEmpty() || dailyTimeSum > 0L) dailyTimeSum else historyTimeSum
        val minutesRead = (readingTimeMs.coerceAtLeast(0L) / 60_000L).toInt()

        val hasData = dailyForYear.isNotEmpty() ||
            historyForYear.isNotEmpty() ||
            finishedComics > 0 ||
            pagesRead > 0 ||
            readingTimeMs > 0L

        if (!hasData) {
            return YearlyRecapData(
                year = year,
                hasData = false,
                unlockedAchievements = unlockedInYear
            )
        }

        val bestMonth = computeBestMonth(year, dailyForYear, historyForYear)
        val bestDay = computeBestDay(year, dailyForYear, historyForYear)
        val longestStreak = computeLongestStreakInYear(year, dailyForYear, historyForYear)
        val topSeries = computeTopSeriesForYear(historyForYear, books)

        return YearlyRecapData(
            year = year,
            hasData = true,
            finishedComics = finishedComics,
            pagesRead = pagesRead,
            minutesRead = minutesRead,
            topSeries = topSeries,
            bestMonth = bestMonth,
            bestDay = bestDay,
            longestStreakDays = longestStreak,
            unlockedAchievements = unlockedInYear
        )
    }

    private fun computeBestMonth(
        year: Int,
        dailyForYear: List<ReadingDailyStatsEntity>,
        historyForYear: List<ReadingHistoryEntity>
    ): YearlyBestMonth? {
        val pagesByMonth = HashMap<String, Int>()
        if (dailyForYear.isNotEmpty()) {
            for (day in dailyForYear) {
                val ym = day.yearMonth.takeIf { it.length >= 7 } ?: day.dayKey.take(7)
                pagesByMonth[ym] = (pagesByMonth[ym] ?: 0) + day.pagesRead
            }
        } else {
            val yearPrefix = String.format(Locale.US, "%04d-", year)
            for (item in historyForYear) {
                val ts = item.finishedAt?.takeIf { it > 0L && yearOfTimestamp(it) == year }
                    ?: item.lastReadAt.takeIf { it > 0L && yearOfTimestamp(it) == year }
                    ?: continue
                val ym = ReadingStatsCalculator.formatYearMonth(ts)
                if (ym.startsWith(yearPrefix)) {
                    pagesByMonth[ym] = (pagesByMonth[ym] ?: 0) + item.pagesRead
                }
            }
        }

        val best = pagesByMonth.entries
            .filter { it.value > 0 }
            .maxWithOrNull(compareBy<Map.Entry<String, Int>> { it.value }.thenBy { it.key })
            ?: return null
        val monthNum = best.key.substringAfter('-', "").toIntOrNull()?.coerceIn(1, 12) ?: return null
        return YearlyBestMonth(
            monthNumber = monthNum,
            yearMonth = best.key,
            pagesRead = best.value
        )
    }

    private fun computeBestDay(
        year: Int,
        dailyForYear: List<ReadingDailyStatsEntity>,
        historyForYear: List<ReadingHistoryEntity>
    ): YearlyBestDay? {
        val pagesByDay = HashMap<String, Int>()
        if (dailyForYear.isNotEmpty()) {
            for (day in dailyForYear) {
                if (day.pagesRead > 0) {
                    pagesByDay[day.dayKey] = (pagesByDay[day.dayKey] ?: 0) + day.pagesRead
                }
            }
        } else {
            val yearPrefix = String.format(Locale.US, "%04d-", year)
            for (item in historyForYear) {
                val ts = item.lastReadAt.takeIf { it > 0L && yearOfTimestamp(it) == year }
                    ?: item.finishedAt?.takeIf { it > 0L && yearOfTimestamp(it) == year }
                    ?: continue
                val dk = ReadingStatsCalculator.formatDayKey(ts)
                if (dk.startsWith(yearPrefix) && item.pagesRead > 0) {
                    pagesByDay[dk] = (pagesByDay[dk] ?: 0) + item.pagesRead
                }
            }
        }

        val best = pagesByDay.entries
            .filter { it.value > 0 }
            .maxWithOrNull(compareBy<Map.Entry<String, Int>> { it.value }.thenBy { it.key })
            ?: return null
        val ts = parseDayKeyToNoonMs(best.key) ?: return null
        return YearlyBestDay(
            dayKey = best.key,
            timestampMs = ts,
            pagesRead = best.value
        )
    }

    private fun computeLongestStreakInYear(
        year: Int,
        dailyForYear: List<ReadingDailyStatsEntity>,
        historyForYear: List<ReadingHistoryEntity>
    ): Int {
        val yearPrefix = String.format(Locale.US, "%04d-", year)
        val activeDays = HashSet<String>()
        for (day in dailyForYear) {
            if ((day.pagesRead > 0 || day.readingTimeMs > 0L) && day.dayKey.startsWith(yearPrefix)) {
                activeDays.add(day.dayKey)
            }
        }
        for (item in historyForYear) {
            if (item.lastReadAt > 0L && yearOfTimestamp(item.lastReadAt) == year) {
                activeDays.add(ReadingStatsCalculator.formatDayKey(item.lastReadAt))
            }
            val finTs = item.finishedAt
            if (item.isFinished && finTs != null && finTs > 0L && yearOfTimestamp(finTs) == year) {
                activeDays.add(ReadingStatsCalculator.formatDayKey(finTs))
            }
        }
        if (activeDays.isEmpty()) return 0

        val sorted = activeDays.sorted()
        var bestStreak = 1
        var currentStreak = 1
        val cal = Calendar.getInstance()

        for (i in 1 until sorted.size) {
            val prevNoon = parseDayKeyToNoonMs(sorted[i - 1])
            if (prevNoon != null) {
                cal.timeInMillis = prevNoon
                cal.add(Calendar.DAY_OF_MONTH, 1)
                val expectedNext = ReadingStatsCalculator.formatDayKey(cal.timeInMillis)
                if (expectedNext == sorted[i]) {
                    currentStreak++
                    if (currentStreak > bestStreak) {
                        bestStreak = currentStreak
                    }
                } else {
                    currentStreak = 1
                }
            } else {
                currentStreak = 1
            }
        }
        return bestStreak
    }

    private fun computeTopSeriesForYear(
        historyForYear: List<ReadingHistoryEntity>,
        books: List<ComicBookEntity>
    ): YearlyTopSeries? {
        data class Acc(
            val normalizedKey: String,
            val displayName: String,
            var totalPages: Int = 0,
            var totalTimeMs: Long = 0L,
            var comicsCount: Int = 0,
            var finishedCount: Int = 0,
            val docUris: MutableList<String> = mutableListOf()
        )

        val grouped = LinkedHashMap<String, Acc>()
        for (item in historyForYear) {
            val series = item.seriesName?.trim()?.takeIf { it.isNotEmpty() } ?: continue
            val key = SeriesNameParser.normalizeSeriesKey(series).ifBlank { series.lowercase(Locale.ROOT) }
            val acc = grouped.getOrPut(key) { Acc(normalizedKey = key, displayName = series) }
            acc.totalPages += item.pagesRead
            acc.totalTimeMs += item.readingTimeMs
            acc.comicsCount += 1
            if (item.isFinished) acc.finishedCount += 1
            acc.docUris.add(item.documentUri)
        }

        val best = grouped.values.maxWithOrNull(
            compareBy<Acc> { it.totalTimeMs }
                .thenBy { it.totalPages }
                .thenBy { it.finishedCount }
                .thenBy { it.comicsCount }
        ) ?: return null

        val booksByUri = books.associateBy { it.documentUri }
        val directCover = best.docUris
            .asSequence()
            .mapNotNull { booksByUri[it]?.coverPath }
            .firstOrNull { isValidCoverPath(it) }

        val fallbackCover = directCover ?: books
            .asSequence()
            .filter { book ->
                val resolved = ReadingStatsCalculator.resolveSeriesName(book) ?: return@filter false
                val key = SeriesNameParser.normalizeSeriesKey(resolved).ifBlank { resolved.lowercase(Locale.ROOT) }
                key == best.normalizedKey
            }
            .mapNotNull { it.coverPath }
            .firstOrNull { isValidCoverPath(it) }

        return YearlyTopSeries(
            seriesName = best.displayName,
            totalPagesRead = best.totalPages,
            totalReadingTimeMs = best.totalTimeMs,
            finishedCount = best.finishedCount,
            comicsCount = best.comicsCount,
            coverPath = fallbackCover
        )
    }

    private fun isValidCoverPath(path: String?): Boolean {
        if (path.isNullOrBlank()) return false
        return runCatching { File(path).exists() }.getOrDefault(false)
    }

    private fun yearOfTimestamp(tsMs: Long): Int {
        return Calendar.getInstance().apply { timeInMillis = tsMs }.get(Calendar.YEAR)
    }

    private fun parseYearFromPrefix(key: String): Int? {
        if (key.length < 4) return null
        return key.substring(0, 4).toIntOrNull()?.takeIf { it in 1970..2200 }
    }

    private fun parseDayKeyToNoonMs(dayKey: String): Long? {
        val parts = dayKey.split('-')
        if (parts.size != 3) return null
        val y = parts[0].toIntOrNull() ?: return null
        val m = parts[1].toIntOrNull() ?: return null
        val d = parts[2].toIntOrNull() ?: return null
        return Calendar.getInstance().apply {
            set(y, (m - 1).coerceIn(0, 11), d.coerceIn(1, 31), 12, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }
}
