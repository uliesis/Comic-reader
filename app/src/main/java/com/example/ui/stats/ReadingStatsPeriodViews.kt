package com.example.ui.stats

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.library.DailyReadingPoint
import com.example.data.library.PeriodReadingTotals
import com.example.data.library.ReadingStatsCalculator
import com.example.data.library.StatsPeriodTab
import com.example.data.library.WeeklyReadingPoint
import com.example.ui.i18n.LocalAppLanguage
import com.example.ui.i18n.ProvideAppLocale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StatsPeriodSelector(
    selectedPeriod: StatsPeriodTab,
    onSelectPeriod: (StatsPeriodTab) -> Unit,
    eInk: Boolean,
    eInkInk: Color,
    eInkPaper: Color,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    var expanded by remember { mutableStateOf(false) }

    val options = remember {
        listOf(
            StatsPeriodTab.DAY to R.string.stats_tab_day,
            StatsPeriodTab.WEEK to R.string.stats_tab_week,
            StatsPeriodTab.MONTH to R.string.stats_tab_month,
            StatsPeriodTab.RATINGS to R.string.stats_tab_ratings
        )
    }

    val selectedLabelRes = when (selectedPeriod) {
        StatsPeriodTab.DAY -> R.string.stats_tab_day
        StatsPeriodTab.WEEK -> R.string.stats_tab_week
        StatsPeriodTab.MONTH -> R.string.stats_tab_month
        StatsPeriodTab.RATINGS -> R.string.stats_tab_ratings
    }

    val containerColor = if (eInk) eInkPaper else colorScheme.primaryContainer.copy(alpha = 0.5f)
    val borderColor = if (eInk) eInkInk else colorScheme.primary
    val contentColor = if (eInk) eInkInk else colorScheme.onPrimaryContainer

    ExposedDropdownMenuBox(
        expanded = expanded,
        onExpandedChange = { expanded = it },
        modifier = modifier.fillMaxWidth()
    ) {
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = containerColor,
            border = BorderStroke(1.5.dp, borderColor),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .menuAnchor(MenuAnchorType.PrimaryNotEditable)
                .testTag("stats_period_selector")
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(selectedLabelRes),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Medium,
                    color = contentColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Icon(
                    imageVector = if (expanded) {
                        Icons.Outlined.KeyboardArrowUp
                    } else {
                        Icons.Outlined.KeyboardArrowDown
                    },
                    contentDescription = null,
                    tint = contentColor,
                    modifier = Modifier.size(22.dp)
                )
            }
        }

        ExposedDropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false }
        ) {
            ProvideAppLocale {
                options.forEach { (tab, labelRes) ->
                    val isSelected = tab == selectedPeriod
                    val optionTag = when (tab) {
                        StatsPeriodTab.DAY -> "stats_tab_day"
                        StatsPeriodTab.WEEK -> "stats_tab_week"
                        StatsPeriodTab.MONTH -> "stats_tab_month"
                        StatsPeriodTab.RATINGS -> "stats_tab_ratings"
                    }
                    DropdownMenuItem(
                        text = {
                            Text(
                                text = stringResource(labelRes),
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                color = if (isSelected) {
                                    if (eInk) eInkInk else colorScheme.primary
                                } else {
                                    if (eInk) eInkInk else colorScheme.onSurface
                                }
                            )
                        },
                        trailingIcon = if (isSelected) {
                            {
                                Icon(
                                    imageVector = Icons.Outlined.Check,
                                    contentDescription = null,
                                    tint = if (eInk) eInkInk else colorScheme.primary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        } else {
                            null
                        },
                        onClick = {
                            expanded = false
                            onSelectPeriod(tab)
                        },
                        modifier = Modifier.testTag(optionTag)
                    )
                }
            }
        }
    }
}

@Composable
fun TodaySummaryCard(
    today: PeriodReadingTotals,
    eInk: Boolean,
    eInkInk: Color,
    eInkPaper: Color
) {
    val colorScheme = MaterialTheme.colorScheme
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (eInk) eInkPaper else colorScheme.surface
        ),
        border = BorderStroke(1.dp, if (eInk) eInkInk else colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("stats_today_card")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = stringResource(R.string.stats_today_title),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = if (eInk) eInkInk else colorScheme.primary
            )
            HorizontalDivider(
                color = if (eInk) eInkInk else colorScheme.outlineVariant
            )
            ThreeMetricsRow(
                pagesRead = today.pagesRead,
                readingTimeMs = today.readingTimeMs,
                finishedComics = today.finishedComics,
                eInk = eInk,
                eInkInk = eInkInk
            )
        }
    }
}

@Composable
fun WeekSummaryCard(
    thisWeek: PeriodReadingTotals,
    previousWeekPages: Int,
    eInk: Boolean,
    eInkInk: Color,
    eInkPaper: Color
) {
    val colorScheme = MaterialTheme.colorScheme
    val isDarkSurface = colorScheme.background.luminance() < 0.5f
    val deltaPages = thisWeek.pagesRead - previousWeekPages

    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (eInk) eInkPaper else colorScheme.surface
        ),
        border = BorderStroke(1.dp, if (eInk) eInkInk else colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("stats_week_card")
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
                    text = stringResource(R.string.stats_this_week_title),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = if (eInk) eInkInk else colorScheme.primary
                )
                Text(
                    text = stringResource(R.string.stats_this_week_subtitle),
                    style = MaterialTheme.typography.labelSmall,
                    color = if (eInk) eInkInk else colorScheme.onSurfaceVariant
                )
            }

            HorizontalDivider(
                color = if (eInk) eInkInk else colorScheme.outlineVariant
            )

            ThreeMetricsRow(
                pagesRead = thisWeek.pagesRead,
                readingTimeMs = thisWeek.readingTimeMs,
                finishedComics = thisWeek.finishedComics,
                eInk = eInk,
                eInkInk = eInkInk
            )

            val positiveColor = if (eInk) eInkInk else if (isDarkSurface) Color(0xFF81C784) else Color(0xFF2E7D32)
            val negativeColor = if (eInk) eInkInk else if (isDarkSurface) Color(0xFFE57373) else Color(0xFFC62828)
            val neutralColor = if (eInk) eInkInk else colorScheme.onSurfaceVariant

            val compareColor = when {
                deltaPages > 0 -> positiveColor
                deltaPages < 0 -> negativeColor
                else -> neutralColor
            }
            val compareText = when {
                deltaPages == 1 -> stringResource(R.string.stats_week_compare_more_one)
                deltaPages > 1 -> stringResource(R.string.stats_week_compare_more_many, deltaPages)
                deltaPages == -1 -> stringResource(R.string.stats_week_compare_less_one)
                deltaPages < -1 -> stringResource(R.string.stats_week_compare_less_many, -deltaPages)
                else -> stringResource(R.string.stats_week_compare_equal)
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("stats_week_comparison"),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (deltaPages != 0) {
                    Icon(
                        imageVector = if (deltaPages > 0) Icons.Filled.ArrowUpward else Icons.Filled.ArrowDownward,
                        contentDescription = null,
                        tint = compareColor,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                }
                Text(
                    text = compareText,
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.SemiBold,
                    color = compareColor
                )
            }
        }
    }
}

@Composable
private fun ThreeMetricsRow(
    pagesRead: Int,
    readingTimeMs: Long,
    finishedComics: Int,
    eInk: Boolean,
    eInkInk: Color
) {
    val colorScheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        CompactPeriodStatColumn(
            value = pagesRead.toString(),
            label = stringResource(R.string.stats_period_pages),
            eInk = eInk,
            eInkInk = eInkInk,
            colorScheme = colorScheme,
            modifier = Modifier.weight(1f)
        )
        CompactPeriodStatColumn(
            value = ReadingStatsCalculator.formatMinutes(readingTimeMs),
            label = stringResource(R.string.stats_period_minutes),
            eInk = eInk,
            eInkInk = eInkInk,
            colorScheme = colorScheme,
            modifier = Modifier.weight(1f)
        )
        CompactPeriodStatColumn(
            value = finishedComics.toString(),
            label = stringResource(R.string.stats_period_finished),
            eInk = eInk,
            eInkInk = eInkInk,
            colorScheme = colorScheme,
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun CompactPeriodStatColumn(
    value: String,
    label: String,
    eInk: Boolean,
    eInkInk: Color,
    colorScheme: androidx.compose.material3.ColorScheme,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.Start,
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Text(
            text = value,
            style = MaterialTheme.typography.titleLarge,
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

@Composable
fun DailySevenDaysChartCard(
    points: List<DailyReadingPoint>,
    eInk: Boolean,
    eInkInk: Color,
    eInkPaper: Color
) {
    val colorScheme = MaterialTheme.colorScheme
    val isDarkSurface = colorScheme.background.luminance() < 0.5f
    val todayBlue = if (isDarkSurface) Color(0xFF64B5F6) else Color(0xFF1976D2)
    val regularBarColor = if (eInk) eInkInk else colorScheme.primary.copy(alpha = 0.45f)
    val todayBarColor = if (eInk) eInkInk else todayBlue
    val gridColor = if (eInk) eInkInk else colorScheme.outlineVariant
    val textColor = if (eInk) eInkInk else colorScheme.onSurface
    val mutedTextColor = if (eInk) eInkInk else colorScheme.onSurfaceVariant

    val maxVal = remember(points) {
        points.maxOfOrNull { it.pagesRead }?.coerceAtLeast(1) ?: 1
    }
    val currentLanguage = LocalAppLanguage.current

    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (eInk) eInkPaper else colorScheme.surface
        ),
        border = BorderStroke(1.dp, if (eInk) eInkInk else colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("stats_chart_7_days")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = stringResource(R.string.stats_chart_last_7_days),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = textColor
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                for (pt in points) {
                    val v = pt.pagesRead
                    Text(
                        text = v.toString(),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = if (pt.isToday || v > 0) FontWeight.Bold else FontWeight.Normal,
                        color = when {
                            pt.isToday && !eInk -> todayBlue
                            pt.isToday || v > 0 -> textColor
                            else -> mutedTextColor
                        },
                        textAlign = TextAlign.Center,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            val animatedFractions = points.map { pt ->
                val raw = (pt.pagesRead.toFloat() / maxVal.toFloat()).coerceIn(0f, 1f)
                if (eInk) {
                    raw
                } else {
                    val anim by animateFloatAsState(
                        targetValue = raw,
                        animationSpec = tween(durationMillis = 360),
                        label = "day_bar_${pt.dayKey}"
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
                val barWidth = (slotWidth * 0.46f).coerceIn(14.dp.toPx(), 32.dp.toPx())
                val baselineY = size.height - 2.dp.toPx()
                val maxBarHeight = (baselineY - 6.dp.toPx()).coerceAtLeast(1f)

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
                    val pt = points[i]
                    val fraction = animatedFractions[i]
                    val value = pt.pagesRead
                    val barH = if (value > 0) {
                        (maxBarHeight * fraction).coerceAtLeast(4.dp.toPx())
                    } else {
                        2.dp.toPx()
                    }
                    val left = i * slotWidth + (slotWidth - barWidth) * 0.5f
                    val top = baselineY - barH

                    if (eInk && value > 0 && !pt.isToday) {
                        drawRect(
                            color = eInkInk,
                            topLeft = Offset(left, top),
                            size = Size(barWidth, barH),
                            style = Stroke(width = 1.8.dp.toPx())
                        )
                    } else {
                        val color = when {
                            value == 0 && pt.isToday -> todayBarColor
                            value == 0 -> gridColor.copy(alpha = if (eInk) 0.5f else 0.45f)
                            pt.isToday -> todayBarColor
                            else -> regularBarColor
                        }
                        drawRoundRect(
                            color = color,
                            topLeft = Offset(left, top),
                            size = Size(barWidth, barH),
                            cornerRadius = corner
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                for (pt in points) {
                    Text(
                        text = ReadingStatsCalculator.formatWeekdayShort(pt.weekday, currentLanguage),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = if (pt.isToday) FontWeight.Bold else FontWeight.Normal,
                        color = if (pt.isToday) (if (eInk) eInkInk else todayBlue) else mutedTextColor,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

@Composable
fun WeeklyFourWeeksChartCard(
    points: List<WeeklyReadingPoint>,
    eInk: Boolean,
    eInkInk: Color,
    eInkPaper: Color
) {
    val colorScheme = MaterialTheme.colorScheme
    val isDarkSurface = colorScheme.background.luminance() < 0.5f
    val currentWeekBlue = if (isDarkSurface) Color(0xFF64B5F6) else Color(0xFF1976D2)
    val regularBarColor = if (eInk) eInkInk else colorScheme.primary.copy(alpha = 0.45f)
    val currentBarColor = if (eInk) eInkInk else currentWeekBlue
    val gridColor = if (eInk) eInkInk else colorScheme.outlineVariant
    val textColor = if (eInk) eInkInk else colorScheme.onSurface
    val mutedTextColor = if (eInk) eInkInk else colorScheme.onSurfaceVariant

    val maxVal = remember(points) {
        points.maxOfOrNull { it.pagesRead }?.coerceAtLeast(1) ?: 1
    }
    val currentLanguage = LocalAppLanguage.current

    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (eInk) eInkPaper else colorScheme.surface
        ),
        border = BorderStroke(1.dp, if (eInk) eInkInk else colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("stats_chart_4_weeks")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = stringResource(R.string.stats_chart_last_4_weeks),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = textColor
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                for (pt in points) {
                    val v = pt.pagesRead
                    Text(
                        text = v.toString(),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = if (pt.isCurrentWeek || v > 0) FontWeight.Bold else FontWeight.Normal,
                        color = when {
                            pt.isCurrentWeek && !eInk -> currentWeekBlue
                            pt.isCurrentWeek || v > 0 -> textColor
                            else -> mutedTextColor
                        },
                        textAlign = TextAlign.Center,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            val animatedFractions = points.map { pt ->
                val raw = (pt.pagesRead.toFloat() / maxVal.toFloat()).coerceIn(0f, 1f)
                if (eInk) {
                    raw
                } else {
                    val anim by animateFloatAsState(
                        targetValue = raw,
                        animationSpec = tween(durationMillis = 360),
                        label = "week_bar_${pt.startDayKey}"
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
                val barWidth = (slotWidth * 0.42f).coerceIn(18.dp.toPx(), 42.dp.toPx())
                val baselineY = size.height - 2.dp.toPx()
                val maxBarHeight = (baselineY - 6.dp.toPx()).coerceAtLeast(1f)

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
                    val pt = points[i]
                    val fraction = animatedFractions[i]
                    val value = pt.pagesRead
                    val barH = if (value > 0) {
                        (maxBarHeight * fraction).coerceAtLeast(4.dp.toPx())
                    } else {
                        2.dp.toPx()
                    }
                    val left = i * slotWidth + (slotWidth - barWidth) * 0.5f
                    val top = baselineY - barH

                    if (eInk && value > 0 && !pt.isCurrentWeek) {
                        drawRect(
                            color = eInkInk,
                            topLeft = Offset(left, top),
                            size = Size(barWidth, barH),
                            style = Stroke(width = 1.8.dp.toPx())
                        )
                    } else {
                        val color = when {
                            value == 0 && pt.isCurrentWeek -> currentBarColor
                            value == 0 -> gridColor.copy(alpha = if (eInk) 0.5f else 0.45f)
                            pt.isCurrentWeek -> currentBarColor
                            else -> regularBarColor
                        }
                        drawRoundRect(
                            color = color,
                            topLeft = Offset(left, top),
                            size = Size(barWidth, barH),
                            cornerRadius = corner
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                for (pt in points) {
                    Text(
                        text = ReadingStatsCalculator.formatWeekStartLabel(pt.weekStartMs, currentLanguage),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = if (pt.isCurrentWeek) FontWeight.Bold else FontWeight.Normal,
                        color = if (pt.isCurrentWeek) (if (eInk) eInkInk else currentWeekBlue) else mutedTextColor,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}
