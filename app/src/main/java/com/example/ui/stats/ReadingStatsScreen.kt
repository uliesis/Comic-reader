package com.example.ui.stats

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.AutoStories
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.CheckCircleOutline
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.LocalFireDepartment
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.WorkspacePremium
import com.example.ui.i18n.LocalizedAlertDialog as AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.library.MonthlyReadingPoint
import com.example.data.library.PeriodReadingTotals
import com.example.data.library.ReadingAchievementId
import com.example.data.library.ReadingGoals
import com.example.data.library.ReadingStatsCalculator
import com.example.data.library.StatsPeriodTab
import com.example.data.library.TopSeriesStats
import com.example.data.local.ReadingHistoryEntity
import com.example.ui.i18n.LocalAppLanguage
import java.text.DateFormat
import java.util.Date

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReadingStatsScreen(
    state: ReadingStatsUiState,
    onBack: (() -> Unit)? = null,
    bottomContentPadding: Dp = 12.dp,
    onSelectPeriod: (StatsPeriodTab) -> Unit = {},
    onSaveGoals: (ReadingGoals) -> Unit = {},
    onOpenYearlyRecap: () -> Unit = {},
    onOpenMonthlyRecap: () -> Unit = {},
    onDismissAchievementDialog: (ReadingAchievementId) -> Unit = {},
    onOpenGuide: (Long) -> Unit = {},
    onOpenSettings: (() -> Unit)? = null,
    onClearStats: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val eInk = state.eInkMode
    val isDarkSurface = colorScheme.background.luminance() < 0.5f
    val eInkInk = if (isDarkSurface) Color.White else Color.Black
    val eInkPaper = if (isDarkSurface) Color.Black else Color.White

    var showClearConfirmDialog by remember { mutableStateOf(false) }
    var showGoalsDialog by remember { mutableStateOf(false) }

    val summary = state.summary
    val appLanguage = LocalAppLanguage.current
    val dateFormatter = remember(appLanguage) {
        DateFormat.getDateInstance(DateFormat.MEDIUM, appLanguage.locale)
    }

    Scaffold(
        contentWindowInsets = if (onBack != null) WindowInsets.safeDrawing else WindowInsets(0, 0, 0, 0),
        containerColor = if (eInk) eInkPaper else colorScheme.background,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = stringResource(R.string.stats_title),
                        style = if (onBack != null) MaterialTheme.typography.titleLarge else MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                navigationIcon = {
                    if (onBack != null) {
                        IconButton(
                            onClick = onBack,
                            modifier = Modifier.testTag("stats_back_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                                contentDescription = stringResource(R.string.cd_back)
                            )
                        }
                    }
                },
                actions = {
                    if (onOpenSettings != null) {
                        IconButton(
                            onClick = onOpenSettings,
                            modifier = Modifier.testTag("stats_settings_button")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Settings,
                                contentDescription = stringResource(R.string.cd_settings),
                                tint = if (eInk) eInkInk else colorScheme.onBackground
                            )
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = if (eInk) eInkPaper else colorScheme.background,
                    titleContentColor = if (eInk) eInkInk else colorScheme.onBackground,
                    navigationIconContentColor = if (eInk) eInkInk else colorScheme.onBackground
                )
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter
        ) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 720.dp)
                    .testTag("stats_lazy_column"),
                contentPadding = PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
                    top = 12.dp,
                    bottom = bottomContentPadding
                ),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                item(key = "period_selector") {
                    StatsPeriodSelector(
                        selectedPeriod = state.selectedPeriod,
                        onSelectPeriod = onSelectPeriod,
                        eInk = eInk,
                        eInkInk = eInkInk,
                        eInkPaper = eInkPaper
                    )
                }

                item(key = "yearly_recap_entry") {
                    OutlinedButton(
                        onClick = onOpenYearlyRecap,
                        border = BorderStroke(1.dp, if (eInk) eInkInk else colorScheme.primary),
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = if (eInk) eInkPaper else colorScheme.primaryContainer.copy(alpha = 0.4f),
                            contentColor = if (eInk) eInkInk else colorScheme.primary
                        ),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("stats_yearly_recap_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.AutoAwesome,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.stats_yearly_recap_button),
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                item(key = "monthly_recap_entry") {
                    OutlinedButton(
                        onClick = onOpenMonthlyRecap,
                        border = BorderStroke(1.dp, if (eInk) eInkInk else colorScheme.primary),
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = if (eInk) eInkPaper else colorScheme.primaryContainer.copy(alpha = 0.4f),
                            contentColor = if (eInk) eInkInk else colorScheme.primary
                        ),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("stats_monthly_recap_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.CalendarMonth,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.stats_monthly_recap_button),
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                if (state.selectedPeriod == StatsPeriodTab.RATINGS) {
                    item(key = "ratings_header") {
                        RatingsSectionHeader(
                            eInk = eInk,
                            eInkInk = eInkInk
                        )
                    }

                    item(key = "ratings_summary_card") {
                        MyRatingsCard(
                            summary = state.ratingsSummary,
                            onOpenGuide = onOpenGuide,
                            eInk = eInk,
                            eInkInk = eInkInk,
                            eInkPaper = eInkPaper
                        )
                    }

                    if (state.ratingsSummary.publisherAverages.isNotEmpty()) {
                        item(key = "ratings_by_publisher_card") {
                            AverageByPublisherCard(
                                publishers = state.ratingsSummary.publisherAverages,
                                eInk = eInk,
                                eInkInk = eInkInk,
                                eInkPaper = eInkPaper
                            )
                        }
                    }
                } else if (!summary.hasAnyData) {
                    item(key = "empty_stats") {
                        EmptyStatsCard(
                            eInk = eInk,
                            eInkInk = eInkInk,
                            eInkPaper = eInkPaper
                        )
                    }
                    item(key = "my_goals_section") {
                        MyGoalsSection(
                            today = summary.today,
                            thisMonth = summary.thisMonth,
                            goals = state.goals,
                            eInk = eInk,
                            eInkInk = eInkInk,
                            eInkPaper = eInkPaper,
                            onOpenConfigDialog = { showGoalsDialog = true }
                        )
                    }
                    if (state.achievements.isNotEmpty()) {
                        item(key = "achievements_section") {
                            AchievementsGridSection(
                                achievements = state.achievements,
                                dateFormatter = dateFormatter,
                                eInk = eInk,
                                eInkInk = eInkInk,
                                eInkPaper = eInkPaper
                            )
                        }
                    }
                } else {
                    when (state.selectedPeriod) {
                        StatsPeriodTab.DAY -> {
                            item(key = "today_summary") {
                                TodaySummaryCard(
                                    today = summary.today,
                                    eInk = eInk,
                                    eInkInk = eInkInk,
                                    eInkPaper = eInkPaper
                                )
                            }
                            item(key = "chart_7_days") {
                                DailySevenDaysChartCard(
                                    points = summary.lastSevenDays,
                                    eInk = eInk,
                                    eInkInk = eInkInk,
                                    eInkPaper = eInkPaper
                                )
                            }
                        }

                        StatsPeriodTab.WEEK -> {
                            item(key = "week_summary") {
                                WeekSummaryCard(
                                    thisWeek = summary.thisWeek,
                                    previousWeekPages = summary.previousWeekPages,
                                    eInk = eInk,
                                    eInkInk = eInkInk,
                                    eInkPaper = eInkPaper
                                )
                            }
                            item(key = "chart_4_weeks") {
                                WeeklyFourWeeksChartCard(
                                    points = summary.lastFourWeeks,
                                    eInk = eInk,
                                    eInkInk = eInkInk,
                                    eInkPaper = eInkPaper
                                )
                            }
                        }

                        StatsPeriodTab.MONTH -> {
                            item(key = "period_comparison") {
                                PeriodTotalsRow(
                                    thisMonth = summary.thisMonth,
                                    thisYear = summary.thisYear,
                                    eInk = eInk,
                                    eInkInk = eInkInk,
                                    eInkPaper = eInkPaper
                                )
                            }

                            item(key = "chart_pages") {
                                MonthlyBarChartCard(
                                    title = stringResource(R.string.stats_chart_pages_title),
                                    subtitle = stringResource(R.string.stats_section_last_6_months),
                                    points = summary.lastSixMonths,
                                    valueSelector = { it.pagesRead },
                                    barColor = if (eInk) eInkInk else colorScheme.primary,
                                    gridColor = if (eInk) eInkInk else colorScheme.outlineVariant,
                                    textColor = if (eInk) eInkInk else colorScheme.onSurface,
                                    mutedTextColor = if (eInk) eInkInk else colorScheme.onSurfaceVariant,
                                    eInk = eInk,
                                    eInkInk = eInkInk,
                                    eInkPaper = eInkPaper
                                )
                            }

                            item(key = "chart_finished") {
                                MonthlyBarChartCard(
                                    title = stringResource(R.string.stats_chart_comics_title),
                                    subtitle = stringResource(R.string.stats_section_last_6_months),
                                    points = summary.lastSixMonths,
                                    valueSelector = { it.finishedComics },
                                    barColor = if (eInk) eInkInk else colorScheme.secondary,
                                    gridColor = if (eInk) eInkInk else colorScheme.outlineVariant,
                                    textColor = if (eInk) eInkInk else colorScheme.onSurface,
                                    mutedTextColor = if (eInk) eInkInk else colorScheme.onSurfaceVariant,
                                    eInk = eInk,
                                    eInkInk = eInkInk,
                                    eInkPaper = eInkPaper
                                )
                            }
                        }

                        StatsPeriodTab.RATINGS -> Unit
                    }

                    item(key = "overview_grid") {
                        OverviewMetricsGrid(
                            finishedComics = summary.totalFinishedComics,
                            totalPages = summary.totalPagesRead,
                            totalTimeMs = summary.totalReadingTimeMs,
                            streakDays = summary.currentStreakDays,
                            eInk = eInk,
                            eInkInk = eInkInk,
                            eInkPaper = eInkPaper
                        )
                    }

                    summary.topSeries?.let { topSeries ->
                        item(key = "top_series") {
                            TopSeriesCard(
                                topSeries = topSeries,
                                eInk = eInk,
                                eInkInk = eInkInk,
                                eInkPaper = eInkPaper
                            )
                        }
                    }

                    item(key = "my_goals_section") {
                        MyGoalsSection(
                            today = summary.today,
                            thisMonth = summary.thisMonth,
                            goals = state.goals,
                            eInk = eInk,
                            eInkInk = eInkInk,
                            eInkPaper = eInkPaper,
                            onOpenConfigDialog = { showGoalsDialog = true }
                        )
                    }

                    if (state.achievements.isNotEmpty()) {
                        item(key = "achievements_section") {
                            AchievementsGridSection(
                                achievements = state.achievements,
                                dateFormatter = dateFormatter,
                                eInk = eInk,
                                eInkInk = eInkInk,
                                eInkPaper = eInkPaper
                            )
                        }
                    }

                    val recentHistory = summary.historyItems.take(5)
                    if (recentHistory.isNotEmpty()) {
                        item(key = "history_header") {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 4.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = stringResource(R.string.stats_section_history),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = if (eInk) eInkInk else colorScheme.onBackground,
                                    modifier = Modifier.testTag("stats_history_section_title")
                                )
                                Text(
                                    text = "${recentHistory.size}/5",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = if (eInk) eInkInk else colorScheme.onSurfaceVariant,
                                    modifier = Modifier.testTag("stats_history_section_count")
                                )
                            }
                        }

                        items(
                            items = recentHistory,
                            key = { "hist:${it.documentUri}" }
                        ) { entry ->
                            HistoryEntryCard(
                                entry = entry,
                                isDeletedFromLibrary = entry.documentUri !in state.libraryBookUris,
                                dateFormatter = dateFormatter,
                                eInk = eInk,
                                eInkInk = eInkInk,
                                eInkPaper = eInkPaper
                            )
                        }
                    }

                    item(key = "clear_stats_section") {
                        Spacer(modifier = Modifier.height(6.dp))
                        ClearStatsButtonSection(
                            eInk = eInk,
                            eInkInk = eInkInk,
                            eInkPaper = eInkPaper,
                            onClick = { showClearConfirmDialog = true }
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                    }
                }
            }
        }
    }

    if (showClearConfirmDialog) {
        AlertDialog(
            onDismissRequest = { showClearConfirmDialog = false },
            containerColor = if (eInk) eInkPaper else colorScheme.surface,
            titleContentColor = if (eInk) eInkInk else colorScheme.onSurface,
            textContentColor = if (eInk) eInkInk else colorScheme.onSurfaceVariant,
            title = {
                Text(
                    text = stringResource(R.string.stats_clear_dialog_title),
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Text(
                    text = stringResource(R.string.stats_clear_dialog_body_full)
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showClearConfirmDialog = false
                        onClearStats()
                    },
                    colors = if (eInk) {
                        ButtonDefaults.buttonColors(
                            containerColor = eInkInk,
                            contentColor = eInkPaper
                        )
                    } else {
                        ButtonDefaults.buttonColors(
                            containerColor = colorScheme.error,
                            contentColor = colorScheme.onError
                        )
                    },
                    modifier = Modifier.testTag("confirm_clear_stats_button")
                ) {
                    Text(stringResource(R.string.stats_clear_confirm))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showClearConfirmDialog = false },
                    modifier = Modifier.testTag("cancel_clear_stats_button")
                ) {
                    Text(
                        text = stringResource(R.string.action_cancel),
                        color = if (eInk) eInkInk else colorScheme.onSurface
                    )
                }
            }
        )
    } else if (showGoalsDialog) {
        MyGoalsConfigDialog(
            initialGoals = state.goals,
            eInk = eInk,
            eInkInk = eInkInk,
            eInkPaper = eInkPaper,
            onDismiss = { showGoalsDialog = false },
            onSave = { updatedGoals ->
                showGoalsDialog = false
                onSaveGoals(updatedGoals)
            }
        )
    } else {
        state.pendingAchievementDialog?.let { unlockedAchievement ->
            AchievementUnlockDialog(
                achievement = unlockedAchievement,
                eInk = eInk,
                eInkInk = eInkInk,
                eInkPaper = eInkPaper,
                onDismiss = { onDismissAchievementDialog(unlockedAchievement.id) }
            )
        }
    }
}

@Composable
private fun EmptyStatsCard(
    eInk: Boolean,
    eInkInk: Color,
    eInkPaper: Color
) {
    val colorScheme = MaterialTheme.colorScheme
    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (eInk) eInkPaper else colorScheme.surfaceVariant.copy(alpha = 0.55f)
        ),
        border = if (eInk) BorderStroke(1.dp, eInkInk) else BorderStroke(1.dp, colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = Icons.Outlined.BarChart,
                contentDescription = null,
                tint = if (eInk) eInkInk else colorScheme.primary,
                modifier = Modifier.size(44.dp)
            )
            Text(
                text = stringResource(R.string.stats_empty_title),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = if (eInk) eInkInk else colorScheme.onSurface
            )
            Text(
                text = stringResource(R.string.stats_empty_body),
                style = MaterialTheme.typography.bodyMedium,
                color = if (eInk) eInkInk else colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
private fun OverviewMetricsGrid(
    finishedComics: Int,
    totalPages: Int,
    totalTimeMs: Long,
    streakDays: Int,
    eInk: Boolean,
    eInkInk: Color,
    eInkPaper: Color
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            MetricTile(
                icon = Icons.Outlined.CheckCircleOutline,
                label = stringResource(R.string.stats_card_finished_comics),
                value = finishedComics.toString(),
                eInk = eInk,
                eInkInk = eInkInk,
                eInkPaper = eInkPaper,
                modifier = Modifier.weight(1f)
            )
            MetricTile(
                icon = Icons.AutoMirrored.Outlined.MenuBook,
                label = stringResource(R.string.stats_card_pages),
                value = totalPages.toString(),
                eInk = eInk,
                eInkInk = eInkInk,
                eInkPaper = eInkPaper,
                modifier = Modifier.weight(1f)
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            MetricTile(
                icon = Icons.Outlined.Schedule,
                label = stringResource(R.string.stats_card_time_read),
                value = ReadingStatsCalculator.formatDuration(totalTimeMs),
                eInk = eInk,
                eInkInk = eInkInk,
                eInkPaper = eInkPaper,
                modifier = Modifier.weight(1f)
            )
            MetricTile(
                icon = Icons.Outlined.LocalFireDepartment,
                label = stringResource(R.string.stats_card_streak_reading),
                value = if (streakDays == 1) {
                    stringResource(R.string.stats_streak_days_one)
                } else {
                    stringResource(R.string.stats_streak_days_many, streakDays)
                },
                eInk = eInk,
                eInkInk = eInkInk,
                eInkPaper = eInkPaper,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun MetricTile(
    icon: ImageVector,
    label: String,
    value: String,
    eInk: Boolean,
    eInkInk: Color,
    eInkPaper: Color,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (eInk) eInkPaper else colorScheme.surface
        ),
        border = BorderStroke(1.dp, if (eInk) eInkInk else colorScheme.outlineVariant),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (eInk) eInkInk else colorScheme.primary,
                modifier = Modifier.size(20.dp)
            )
            Text(
                text = value,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = if (eInk) eInkInk else colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = label,
                style = MaterialTheme.typography.bodySmall,
                color = if (eInk) eInkInk else colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun PeriodTotalsRow(
    thisMonth: PeriodReadingTotals,
    thisYear: PeriodReadingTotals,
    eInk: Boolean,
    eInkInk: Color,
    eInkPaper: Color
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        PeriodCard(
            title = stringResource(R.string.stats_this_month),
            totals = thisMonth,
            eInk = eInk,
            eInkInk = eInkInk,
            eInkPaper = eInkPaper,
            modifier = Modifier.weight(1f)
        )
        PeriodCard(
            title = stringResource(R.string.stats_this_year),
            totals = thisYear,
            eInk = eInk,
            eInkInk = eInkInk,
            eInkPaper = eInkPaper,
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun PeriodCard(
    title: String,
    totals: PeriodReadingTotals,
    eInk: Boolean,
    eInkInk: Color,
    eInkPaper: Color,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (eInk) eInkPaper else colorScheme.surfaceVariant.copy(alpha = 0.45f)
        ),
        border = BorderStroke(1.dp, if (eInk) eInkInk else colorScheme.outlineVariant),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = if (eInk) eInkInk else colorScheme.primary
            )
            HorizontalDivider(
                color = if (eInk) eInkInk else colorScheme.outlineVariant
            )
            PeriodStatLine(
                label = stringResource(R.string.stats_period_finished),
                value = totals.finishedComics.toString(),
                eInk = eInk,
                eInkInk = eInkInk
            )
            PeriodStatLine(
                label = stringResource(R.string.stats_period_pages),
                value = totals.pagesRead.toString(),
                eInk = eInk,
                eInkInk = eInkInk
            )
            PeriodStatLine(
                label = stringResource(R.string.stats_period_time),
                value = ReadingStatsCalculator.formatDuration(totals.readingTimeMs),
                eInk = eInk,
                eInkInk = eInkInk
            )
        }
    }
}

@Composable
private fun PeriodStatLine(
    label: String,
    value: String,
    eInk: Boolean,
    eInkInk: Color
) {
    val colorScheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = if (eInk) eInkInk else colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            color = if (eInk) eInkInk else colorScheme.onSurface
        )
    }
}

@Composable
private fun TopSeriesCard(
    topSeries: TopSeriesStats,
    eInk: Boolean,
    eInkInk: Color,
    eInkPaper: Color
) {
    val colorScheme = MaterialTheme.colorScheme
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (eInk) eInkPaper else colorScheme.primaryContainer.copy(alpha = 0.45f)
        ),
        border = BorderStroke(1.dp, if (eInk) eInkInk else colorScheme.primary.copy(alpha = 0.35f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = if (eInk) eInkInk else colorScheme.primary,
                modifier = Modifier.size(44.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Outlined.WorkspacePremium,
                        contentDescription = null,
                        tint = if (eInk) eInkPaper else colorScheme.onPrimary,
                        modifier = Modifier.size(24.dp)
                    )
                }
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = stringResource(R.string.stats_top_series_title),
                    style = MaterialTheme.typography.labelMedium,
                    color = if (eInk) eInkInk else colorScheme.primary
                )
                Text(
                    text = topSeries.seriesName,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = if (eInk) eInkInk else colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val pagesPart = stringResource(R.string.stats_top_series_pages_only, topSeries.totalPagesRead)
                val finishedPart = stringResource(
                    R.string.stats_top_series_finished_pair,
                    topSeries.finishedCount,
                    topSeries.comicsCount
                )
                val details = buildString {
                    append(pagesPart)
                    if (topSeries.totalReadingTimeMs > 0L) {
                        append(" • ${ReadingStatsCalculator.formatDuration(topSeries.totalReadingTimeMs)}")
                    }
                    append(" • $finishedPart")
                }
                Text(
                    text = details,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (eInk) eInkInk else colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun MonthlyBarChartCard(
    title: String,
    subtitle: String,
    points: List<MonthlyReadingPoint>,
    valueSelector: (MonthlyReadingPoint) -> Int,
    barColor: Color,
    gridColor: Color,
    textColor: Color,
    mutedTextColor: Color,
    eInk: Boolean,
    eInkInk: Color,
    eInkPaper: Color
) {
    val colorScheme = MaterialTheme.colorScheme
    val maxVal = remember(points) {
        points.maxOfOrNull { valueSelector(it) }?.coerceAtLeast(1) ?: 1
    }

    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (eInk) eInkPaper else colorScheme.surface
        ),
        border = BorderStroke(1.dp, if (eInk) eInkInk else colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = textColor
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = mutedTextColor
                )
            }

            // Values row aligned above bars
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                for (pt in points) {
                    val v = valueSelector(pt)
                    Text(
                        text = v.toString(),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = if (v > 0) FontWeight.Bold else FontWeight.Normal,
                        color = if (v > 0) textColor else mutedTextColor,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            // Bar fractions (static in E-Ink mode, smoothly animated in normal mode)
            val animatedFractions = points.map { pt ->
                val raw = (valueSelector(pt).toFloat() / maxVal.toFloat()).coerceIn(0f, 1f)
                if (eInk) {
                    raw
                } else {
                    val anim by animateFloatAsState(
                        targetValue = raw,
                        animationSpec = tween(durationMillis = 380),
                        label = "bar_${pt.yearMonth}"
                    )
                    anim
                }
            }

            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(112.dp)
            ) {
                val count = points.size.coerceAtLeast(1)
                val slotWidth = size.width / count.toFloat()
                val barWidth = (slotWidth * 0.44f).coerceIn(14.dp.toPx(), 34.dp.toPx())
                val baselineY = size.height - 2.dp.toPx()
                val maxBarHeight = (baselineY - 6.dp.toPx()).coerceAtLeast(1f)

                // Midline guide & baseline
                drawLine(
                    color = gridColor.copy(alpha = if (eInk) 0.4f else 0.5f),
                    start = Offset(0f, baselineY - maxBarHeight * 0.5f),
                    end = Offset(size.width, baselineY - maxBarHeight * 0.5f),
                    strokeWidth = 1.dp.toPx()
                )
                drawLine(
                    color = gridColor,
                    start = Offset(0f, baselineY),
                    end = Offset(size.width, baselineY),
                    strokeWidth = 1.5.dp.toPx()
                )

                val corner = if (eInk) CornerRadius.Zero else CornerRadius(6.dp.toPx(), 6.dp.toPx())
                for (i in points.indices) {
                    val fraction = animatedFractions[i]
                    val value = valueSelector(points[i])
                    val barH = if (value > 0) {
                        (maxBarHeight * fraction).coerceAtLeast(4.dp.toPx())
                    } else {
                        2.dp.toPx()
                    }
                    val left = i * slotWidth + (slotWidth - barWidth) * 0.5f
                    val top = baselineY - barH
                    val color = if (value > 0) barColor else gridColor.copy(alpha = if (eInk) 0.5f else 0.45f)
                    drawRoundRect(
                        color = color,
                        topLeft = Offset(left, top),
                        size = Size(barWidth, barH),
                        cornerRadius = corner
                    )
                }
            }

            // Month labels row below baseline
            val currentLanguage = LocalAppLanguage.current
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                for (pt in points) {
                    Text(
                        text = ReadingStatsCalculator.formatMonthLabel(pt.yearMonth, currentLanguage),
                        style = MaterialTheme.typography.labelSmall,
                        color = mutedTextColor,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

@Composable
private fun HistoryEntryCard(
    entry: ReadingHistoryEntity,
    isDeletedFromLibrary: Boolean,
    dateFormatter: DateFormat,
    eInk: Boolean,
    eInkInk: Color,
    eInkPaper: Color
) {
    val colorScheme = MaterialTheme.colorScheme
    Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (eInk) eInkPaper else colorScheme.surface
        ),
        border = BorderStroke(1.dp, if (eInk) eInkInk else colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = if (entry.isFinished) Icons.Outlined.CheckCircleOutline else Icons.Outlined.AutoStories,
                        contentDescription = null,
                        tint = if (eInk) eInkInk else if (entry.isFinished) colorScheme.primary else colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = entry.title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = if (eInk) eInkInk else colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (isDeletedFromLibrary) {
                    Spacer(modifier = Modifier.width(8.dp))
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = if (eInk) eInkPaper else colorScheme.surfaceVariant,
                        border = BorderStroke(1.dp, if (eInk) eInkInk else colorScheme.outlineVariant)
                    ) {
                        Text(
                            text = stringResource(R.string.stats_history_deleted_badge),
                            style = MaterialTheme.typography.labelSmall,
                            color = if (eInk) eInkInk else colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
            }

            if (!entry.seriesName.isNullOrBlank()) {
                Text(
                    text = stringResource(R.string.stats_history_series_label, entry.seriesName),
                    style = MaterialTheme.typography.bodySmall,
                    color = if (eInk) eInkInk else colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            val pagesText = if (entry.totalPages > 0) {
                stringResource(R.string.stats_history_pages_total, entry.pagesRead, entry.totalPages)
            } else {
                stringResource(R.string.stats_history_pages_only, entry.pagesRead)
            }
            val metricsLine = buildString {
                append(pagesText)
                if (entry.readingTimeMs > 0L) {
                    append(" • ${ReadingStatsCalculator.formatDuration(entry.readingTimeMs)}")
                }
            }
            Text(
                text = metricsLine,
                style = MaterialTheme.typography.bodySmall,
                color = if (eInk) eInkInk else colorScheme.onSurfaceVariant
            )

            val finishedTs = entry.finishedAt
            if (entry.isFinished && finishedTs != null && finishedTs > 0L) {
                Text(
                    text = stringResource(R.string.stats_history_finished_on, dateFormatter.format(Date(finishedTs))),
                    style = MaterialTheme.typography.labelSmall,
                    color = if (eInk) eInkInk else colorScheme.primary
                )
            }
        }
    }
}

@Composable
private fun ClearStatsButtonSection(
    eInk: Boolean,
    eInkInk: Color,
    eInkPaper: Color,
    onClick: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    OutlinedButton(
        onClick = onClick,
        border = BorderStroke(1.dp, if (eInk) eInkInk else colorScheme.error),
        colors = ButtonDefaults.outlinedButtonColors(
            containerColor = if (eInk) eInkPaper else Color.Transparent,
            contentColor = if (eInk) eInkInk else colorScheme.error
        ),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .testTag("clear_stats_button")
    ) {
        Icon(
            imageVector = Icons.Outlined.DeleteOutline,
            contentDescription = null,
            modifier = Modifier.size(18.dp)
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = stringResource(R.string.stats_clear_button),
            fontWeight = FontWeight.SemiBold
        )
    }
}
