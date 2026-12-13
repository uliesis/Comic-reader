package com.example.ui.stats

import android.app.Application
import androidx.compose.runtime.Immutable
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.library.ReadingStatsCalculator
import com.example.data.library.ReadingStatsSummary
import com.example.data.repository.LibraryRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@Immutable
data class ReadingStatsUiState(
    val summary: ReadingStatsSummary = ReadingStatsSummary(),
    val libraryBookUris: Set<String> = emptySet(),
    val eInkMode: Boolean = false
)

class ReadingStatsViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = LibraryRepository(application)

    init {
        viewModelScope.launch {
            repository.ensureInitialReadingStatsMigrated()
        }
    }

    val uiState: StateFlow<ReadingStatsUiState> = combine(
        repository.readingHistory,
        repository.readingDailyStats,
        repository.books,
        repository.preferences
    ) { history, dailyStats, books, prefs ->
        val summary = ReadingStatsCalculator.computeSummary(
            history = history,
            dailyStats = dailyStats
        )
        val liveUris = books.asSequence().map { it.documentUri }.toHashSet()
        ReadingStatsUiState(
            summary = summary,
            libraryBookUris = liveUris,
            eInkMode = prefs.eInkMode
        )
    }
        .flowOn(Dispatchers.Default)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = ReadingStatsUiState()
        )

    fun clearAllStatistics() {
        viewModelScope.launch {
            repository.clearAllReadingStats()
        }
    }
}
