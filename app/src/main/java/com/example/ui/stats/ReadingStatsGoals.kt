package com.example.ui.stats

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.outlined.TrackChanges
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.example.R
import com.example.data.library.PeriodReadingTotals
import com.example.data.library.ReadingGoals
import com.example.ui.i18n.ProvideAppLocale

@Composable
fun MyGoalsSection(
    today: PeriodReadingTotals,
    thisMonth: PeriodReadingTotals,
    goals: ReadingGoals,
    eInk: Boolean,
    eInkInk: Color,
    eInkPaper: Color,
    onOpenConfigDialog: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val todayMinutes = (today.readingTimeMs.coerceAtLeast(0L) / 60_000L).toInt()

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("stats_my_goals_section"),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        OutlinedButton(
            onClick = onOpenConfigDialog,
            border = BorderStroke(1.dp, if (eInk) eInkInk else colorScheme.primary),
            colors = ButtonDefaults.outlinedButtonColors(
                containerColor = if (eInk) eInkPaper else colorScheme.primaryContainer.copy(alpha = 0.35f),
                contentColor = if (eInk) eInkInk else colorScheme.primary
            ),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .testTag("stats_my_goals_button")
        ) {
            Icon(
                imageVector = Icons.Outlined.TrackChanges,
                contentDescription = null,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = stringResource(R.string.stats_my_goals_button),
                fontWeight = FontWeight.Bold
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            GoalProgressRingCard(
                title = stringResource(R.string.stats_goal_pages_today),
                currentValue = today.pagesRead.coerceAtLeast(0),
                targetValue = goals.pagesPerDay,
                keyTag = "pages",
                eInk = eInk,
                eInkInk = eInkInk,
                eInkPaper = eInkPaper,
                modifier = Modifier.weight(1f)
            )
            GoalProgressRingCard(
                title = stringResource(R.string.stats_goal_minutes_today),
                currentValue = todayMinutes,
                targetValue = goals.minutesPerDay,
                keyTag = "minutes",
                eInk = eInk,
                eInkInk = eInkInk,
                eInkPaper = eInkPaper,
                modifier = Modifier.weight(1f)
            )
            GoalProgressRingCard(
                title = stringResource(R.string.stats_goal_comics_month),
                currentValue = thisMonth.finishedComics.coerceAtLeast(0),
                targetValue = goals.comicsPerMonth,
                keyTag = "comics",
                eInk = eInk,
                eInkInk = eInkInk,
                eInkPaper = eInkPaper,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun GoalProgressRingCard(
    title: String,
    currentValue: Int,
    targetValue: Int,
    keyTag: String,
    eInk: Boolean,
    eInkInk: Color,
    eInkPaper: Color,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    val isDarkSurface = colorScheme.background.luminance() < 0.5f
    val safeTarget = targetValue.coerceAtLeast(1)
    val safeCurrent = currentValue.coerceAtLeast(0)
    val completed = safeCurrent >= safeTarget
    val fraction = (safeCurrent.toFloat() / safeTarget.toFloat()).coerceIn(0f, 1f)
    val percent = if (completed) {
        100
    } else {
        ((safeCurrent.toFloat() / safeTarget.toFloat()) * 100f).toInt().coerceIn(0, 99)
    }

    val completedGreen = if (isDarkSurface) Color(0xFF81C784) else Color(0xFF2E7D32)
    val ringColor = when {
        eInk -> eInkInk
        completed -> completedGreen
        else -> colorScheme.primary
    }
    val trackColor = when {
        eInk -> eInkInk.copy(alpha = 0.25f)
        completed -> completedGreen.copy(alpha = 0.22f)
        else -> colorScheme.outlineVariant
    }

    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (eInk) eInkPaper else colorScheme.surface
        ),
        border = BorderStroke(
            width = if (completed && !eInk) 1.5.dp else 1.dp,
            color = when {
                eInk -> eInkInk
                completed -> completedGreen.copy(alpha = 0.55f)
                else -> colorScheme.outlineVariant
            }
        ),
        modifier = modifier.testTag("stats_goal_card_$keyTag")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = if (eInk) eInkInk else colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center
            )

            Box(
                modifier = Modifier.size(64.dp),
                contentAlignment = Alignment.Center
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val strokeWidth = if (eInk) 5.dp.toPx() else 6.dp.toPx()
                    val trackWidth = if (eInk) 1.5.dp.toPx() else strokeWidth
                    val inset = strokeWidth / 2f
                    val arcSize = Size(
                        width = (size.width - strokeWidth).coerceAtLeast(1f),
                        height = (size.height - strokeWidth).coerceAtLeast(1f)
                    )
                    val topLeft = Offset(inset, inset)

                    drawArc(
                        color = trackColor,
                        startAngle = 0f,
                        sweepAngle = 360f,
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcSize,
                        style = Stroke(width = trackWidth)
                    )

                    if (fraction > 0f) {
                        drawArc(
                            color = ringColor,
                            startAngle = -90f,
                            sweepAngle = 360f * fraction,
                            useCenter = false,
                            topLeft = topLeft,
                            size = arcSize,
                            style = Stroke(
                                width = strokeWidth,
                                cap = if (eInk) StrokeCap.Butt else StrokeCap.Round
                            )
                        )
                    }
                }

                if (completed) {
                    Icon(
                        imageVector = Icons.Filled.Check,
                        contentDescription = stringResource(R.string.stats_goal_completed_cd),
                        tint = ringColor,
                        modifier = Modifier
                            .size(26.dp)
                            .testTag("stats_goal_check_$keyTag")
                    )
                } else {
                    Text(
                        text = "$percent%",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = if (eInk) eInkInk else colorScheme.onSurface,
                        maxLines = 1
                    )
                }
            }

            Text(
                text = "$safeCurrent / $safeTarget",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = when {
                    eInk -> eInkInk
                    completed -> completedGreen
                    else -> colorScheme.onSurface
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun MyGoalsConfigDialog(
    initialGoals: ReadingGoals,
    eInk: Boolean,
    eInkInk: Color,
    eInkPaper: Color,
    onDismiss: () -> Unit,
    onSave: (ReadingGoals) -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme

    var pagesText by remember(initialGoals) { mutableStateOf(initialGoals.pagesPerDay.toString()) }
    var minutesText by remember(initialGoals) { mutableStateOf(initialGoals.minutesPerDay.toString()) }
    var comicsText by remember(initialGoals) { mutableStateOf(initialGoals.comicsPerMonth.toString()) }

    var pagesError by remember { mutableStateOf<String?>(null) }
    var minutesError by remember { mutableStateOf<String?>(null) }
    var comicsError by remember { mutableStateOf<String?>(null) }

    val errorGtZeroText = stringResource(R.string.stats_goals_error_gt_zero)
    val pagesRangeErrorText = stringResource(
        R.string.stats_goals_error_range,
        ReadingGoals.MIN_PAGES_PER_DAY,
        ReadingGoals.MAX_PAGES_PER_DAY
    )
    val minutesRangeErrorText = stringResource(
        R.string.stats_goals_error_range,
        ReadingGoals.MIN_MINUTES_PER_DAY,
        ReadingGoals.MAX_MINUTES_PER_DAY
    )
    val comicsRangeErrorText = stringResource(
        R.string.stats_goals_error_range,
        ReadingGoals.MIN_COMICS_PER_MONTH,
        ReadingGoals.MAX_COMICS_PER_MONTH
    )

    Dialog(onDismissRequest = onDismiss) {
        ProvideAppLocale {
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = if (eInk) eInkPaper else colorScheme.surface,
                tonalElevation = if (eInk) 0.dp else 6.dp,
                shadowElevation = if (eInk) 0.dp else 12.dp,
                border = BorderStroke(
                    width = if (eInk) 1.5.dp else 1.dp,
                    color = if (eInk) eInkInk else colorScheme.outlineVariant
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 400.dp)
                    .testTag("stats_goals_dialog")
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = stringResource(R.string.stats_goals_dialog_title),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = if (eInk) eInkInk else colorScheme.onSurface
                    )

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f, fill = false)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        GoalNumericFieldRow(
                            label = stringResource(R.string.stats_goals_pages_label),
                            rangeHint = stringResource(
                                R.string.stats_goals_range_hint,
                                ReadingGoals.MIN_PAGES_PER_DAY,
                                ReadingGoals.MAX_PAGES_PER_DAY
                            ),
                            valueText = pagesText,
                            errorText = pagesError,
                            min = ReadingGoals.MIN_PAGES_PER_DAY,
                            max = ReadingGoals.MAX_PAGES_PER_DAY,
                            step = ReadingGoals.STEP_PAGES_PER_DAY,
                            keyTag = "pages",
                            eInk = eInk,
                            eInkInk = eInkInk,
                            onValueChange = { updated ->
                                pagesText = updated
                                pagesError = null
                            }
                        )

                        GoalNumericFieldRow(
                            label = stringResource(R.string.stats_goals_minutes_label),
                            rangeHint = stringResource(
                                R.string.stats_goals_range_hint,
                                ReadingGoals.MIN_MINUTES_PER_DAY,
                                ReadingGoals.MAX_MINUTES_PER_DAY
                            ),
                            valueText = minutesText,
                            errorText = minutesError,
                            min = ReadingGoals.MIN_MINUTES_PER_DAY,
                            max = ReadingGoals.MAX_MINUTES_PER_DAY,
                            step = ReadingGoals.STEP_MINUTES_PER_DAY,
                            keyTag = "minutes",
                            eInk = eInk,
                            eInkInk = eInkInk,
                            onValueChange = { updated ->
                                minutesText = updated
                                minutesError = null
                            }
                        )

                        GoalNumericFieldRow(
                            label = stringResource(R.string.stats_goals_comics_label),
                            rangeHint = stringResource(
                                R.string.stats_goals_range_hint,
                                ReadingGoals.MIN_COMICS_PER_MONTH,
                                ReadingGoals.MAX_COMICS_PER_MONTH
                            ),
                            valueText = comicsText,
                            errorText = comicsError,
                            min = ReadingGoals.MIN_COMICS_PER_MONTH,
                            max = ReadingGoals.MAX_COMICS_PER_MONTH,
                            step = ReadingGoals.STEP_COMICS_PER_MONTH,
                            keyTag = "comics",
                            eInk = eInk,
                            eInkInk = eInkInk,
                            onValueChange = { updated ->
                                comicsText = updated
                                comicsError = null
                            }
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TextButton(
                            onClick = onDismiss,
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("stats_goals_cancel_button")
                        ) {
                            Text(
                                text = stringResource(R.string.action_cancel),
                                color = if (eInk) eInkInk else colorScheme.onSurface
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Button(
                            onClick = {
                                val parsedPages = pagesText.trim().toIntOrNull()
                                val parsedMinutes = minutesText.trim().toIntOrNull()
                                val parsedComics = comicsText.trim().toIntOrNull()

                                val nextPagesErr = when {
                                    parsedPages == null || parsedPages <= 0 -> errorGtZeroText
                                    parsedPages < ReadingGoals.MIN_PAGES_PER_DAY ||
                                        parsedPages > ReadingGoals.MAX_PAGES_PER_DAY -> pagesRangeErrorText
                                    else -> null
                                }
                                val nextMinutesErr = when {
                                    parsedMinutes == null || parsedMinutes <= 0 -> errorGtZeroText
                                    parsedMinutes < ReadingGoals.MIN_MINUTES_PER_DAY ||
                                        parsedMinutes > ReadingGoals.MAX_MINUTES_PER_DAY -> minutesRangeErrorText
                                    else -> null
                                }
                                val nextComicsErr = when {
                                    parsedComics == null || parsedComics <= 0 -> errorGtZeroText
                                    parsedComics < ReadingGoals.MIN_COMICS_PER_MONTH ||
                                        parsedComics > ReadingGoals.MAX_COMICS_PER_MONTH -> comicsRangeErrorText
                                    else -> null
                                }

                                pagesError = nextPagesErr
                                minutesError = nextMinutesErr
                                comicsError = nextComicsErr

                                if (nextPagesErr == null && nextMinutesErr == null && nextComicsErr == null) {
                                    onSave(
                                        ReadingGoals(
                                            pagesPerDay = parsedPages!!,
                                            minutesPerDay = parsedMinutes!!,
                                            comicsPerMonth = parsedComics!!
                                        )
                                    )
                                }
                            },
                            colors = if (eInk) {
                                ButtonDefaults.buttonColors(
                                    containerColor = eInkInk,
                                    contentColor = eInkPaper
                                )
                            } else {
                                ButtonDefaults.buttonColors(
                                    containerColor = colorScheme.primary,
                                    contentColor = colorScheme.onPrimary
                                )
                            },
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("stats_goals_save_button")
                        ) {
                            Text(
                                text = stringResource(R.string.stats_goals_save),
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun GoalNumericFieldRow(
    label: String,
    rangeHint: String,
    valueText: String,
    errorText: String?,
    min: Int,
    max: Int,
    step: Int,
    keyTag: String,
    eInk: Boolean,
    eInkInk: Color,
    onValueChange: (String) -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme

    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = if (eInk) eInkInk else colorScheme.onSurface
            )
            Text(
                text = rangeHint,
                style = MaterialTheme.typography.labelSmall,
                color = if (eInk) eInkInk else colorScheme.onSurfaceVariant
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = if (eInk) Color.Transparent else colorScheme.surfaceVariant,
                border = BorderStroke(1.dp, if (eInk) eInkInk else colorScheme.outlineVariant)
            ) {
                IconButton(
                    onClick = {
                        val current = valueText.trim().toIntOrNull() ?: min
                        val next = (current - step).coerceIn(min, max)
                        onValueChange(next.toString())
                    },
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("stats_goal_minus_$keyTag")
                ) {
                    Icon(
                        imageVector = Icons.Filled.Remove,
                        contentDescription = stringResource(R.string.stats_goals_decrease_cd, label),
                        tint = if (eInk) eInkInk else colorScheme.onSurface
                    )
                }
            }

            OutlinedTextField(
                value = valueText,
                onValueChange = { raw ->
                    val filtered = raw.filter { it.isDigit() }.take(4)
                    onValueChange(filtered)
                },
                singleLine = true,
                isError = errorText != null,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier
                    .weight(1f)
                    .testTag("stats_goal_input_$keyTag")
            )

            Surface(
                shape = RoundedCornerShape(10.dp),
                color = if (eInk) Color.Transparent else colorScheme.surfaceVariant,
                border = BorderStroke(1.dp, if (eInk) eInkInk else colorScheme.outlineVariant)
            ) {
                IconButton(
                    onClick = {
                        val current = valueText.trim().toIntOrNull() ?: 0
                        val next = if (current < min) {
                            min
                        } else if (step > 1 && current < step) {
                            step.coerceAtMost(max)
                        } else {
                            (current + step).coerceAtMost(max)
                        }
                        onValueChange(next.toString())
                    },
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("stats_goal_plus_$keyTag")
                ) {
                    Icon(
                        imageVector = Icons.Filled.Add,
                        contentDescription = stringResource(R.string.stats_goals_increase_cd, label),
                        tint = if (eInk) eInkInk else colorScheme.onSurface
                    )
                }
            }
        }

        if (errorText != null) {
            Text(
                text = errorText,
                style = MaterialTheme.typography.bodySmall,
                color = if (eInk) eInkInk else colorScheme.error,
                modifier = Modifier.testTag("stats_goal_error_$keyTag")
            )
        }
    }
}
