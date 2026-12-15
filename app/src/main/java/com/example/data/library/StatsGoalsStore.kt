package com.example.data.library

import android.content.Context
import androidx.compose.runtime.Immutable
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.statsGoalsDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "stats_reading_goals"
)

@Immutable
data class ReadingGoals(
    val pagesPerDay: Int = DEFAULT_PAGES_PER_DAY,
    val minutesPerDay: Int = DEFAULT_MINUTES_PER_DAY,
    val comicsPerMonth: Int = DEFAULT_COMICS_PER_MONTH
) {
    companion object {
        const val DEFAULT_PAGES_PER_DAY = 20
        const val MIN_PAGES_PER_DAY = 1
        const val MAX_PAGES_PER_DAY = 200
        const val STEP_PAGES_PER_DAY = 5

        const val DEFAULT_MINUTES_PER_DAY = 30
        const val MIN_MINUTES_PER_DAY = 5
        const val MAX_MINUTES_PER_DAY = 180
        const val STEP_MINUTES_PER_DAY = 5

        const val DEFAULT_COMICS_PER_MONTH = 4
        const val MIN_COMICS_PER_MONTH = 1
        const val MAX_COMICS_PER_MONTH = 20
        const val STEP_COMICS_PER_MONTH = 1
    }
}

class StatsGoalsStore(private val context: Context) {

    private val pagesPerDayKey = intPreferencesKey("goal_pages_per_day")
    private val minutesPerDayKey = intPreferencesKey("goal_minutes_per_day")
    private val comicsPerMonthKey = intPreferencesKey("goal_comics_per_month")

    val goalsFlow: Flow<ReadingGoals> =
        context.applicationContext.statsGoalsDataStore.data.map { prefs ->
            ReadingGoals(
                pagesPerDay = (prefs[pagesPerDayKey] ?: ReadingGoals.DEFAULT_PAGES_PER_DAY)
                    .coerceIn(ReadingGoals.MIN_PAGES_PER_DAY, ReadingGoals.MAX_PAGES_PER_DAY),
                minutesPerDay = (prefs[minutesPerDayKey] ?: ReadingGoals.DEFAULT_MINUTES_PER_DAY)
                    .coerceIn(ReadingGoals.MIN_MINUTES_PER_DAY, ReadingGoals.MAX_MINUTES_PER_DAY),
                comicsPerMonth = (prefs[comicsPerMonthKey] ?: ReadingGoals.DEFAULT_COMICS_PER_MONTH)
                    .coerceIn(ReadingGoals.MIN_COMICS_PER_MONTH, ReadingGoals.MAX_COMICS_PER_MONTH)
            )
        }

    suspend fun saveGoals(goals: ReadingGoals) {
        val sanitized = ReadingGoals(
            pagesPerDay = goals.pagesPerDay.coerceIn(
                ReadingGoals.MIN_PAGES_PER_DAY,
                ReadingGoals.MAX_PAGES_PER_DAY
            ),
            minutesPerDay = goals.minutesPerDay.coerceIn(
                ReadingGoals.MIN_MINUTES_PER_DAY,
                ReadingGoals.MAX_MINUTES_PER_DAY
            ),
            comicsPerMonth = goals.comicsPerMonth.coerceIn(
                ReadingGoals.MIN_COMICS_PER_MONTH,
                ReadingGoals.MAX_COMICS_PER_MONTH
            )
        )
        context.applicationContext.statsGoalsDataStore.edit { prefs ->
            prefs[pagesPerDayKey] = sanitized.pagesPerDay
            prefs[minutesPerDayKey] = sanitized.minutesPerDay
            prefs[comicsPerMonthKey] = sanitized.comicsPerMonth
        }
    }

    suspend fun resetToDefaults() {
        context.applicationContext.statsGoalsDataStore.edit { prefs ->
            prefs.clear()
        }
    }
}
