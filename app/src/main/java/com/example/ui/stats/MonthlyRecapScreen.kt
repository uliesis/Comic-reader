package com.example.ui.stats

import android.graphics.BitmapFactory
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.CheckCircleOutline
import androidx.compose.material.icons.outlined.EmojiEvents
import androidx.compose.material.icons.outlined.LocalFireDepartment
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Today
import androidx.compose.material.icons.outlined.WorkspacePremium
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.library.MonthlyRecapData
import com.example.data.library.ReadingAchievementId
import com.example.data.library.YearlyRecapCalculator
import com.example.ui.i18n.LocalAppLanguage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.DateFormat
import java.util.Date

private data class MonthlyRecapCardModel(
    val index: Int,
    val icon: ImageVector,
    val headerLabel: String,
    val heroText: String,
    val shortDescription: String,
    val supportingLines: List<String> = emptyList(),
    val coverPath: String? = null,
    val achievementTags: List<String> = emptyList()
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MonthlyRecapScreen(
    state: ReadingStatsUiState,
    onBack: () -> Unit,
    onStepMonth: (Int) -> Unit,
    onShareCardOverride: ((RecapShareCardPayload) -> Unit)? = null
) {
    val colorScheme = MaterialTheme.colorScheme
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val appLanguage = LocalAppLanguage.current
    val eInk = state.eInkMode
    val isDarkSurface = colorScheme.background.luminance() < 0.5f
    val eInkInk = if (isDarkSurface) Color.White else Color.Black
    val eInkPaper = if (isDarkSurface) Color.Black else Color.White

    val recap = state.monthlyRecap
    val availableMonths = state.recapAvailableMonths
    val currentIdx = availableMonths.indexOf(state.selectedRecapYearMonth)
    val canGoPrev = currentIdx > 0
    val canGoNext = currentIdx >= 0 && currentIdx < availableMonths.lastIndex
    val formattedMonthYear = remember(state.selectedRecapYearMonth, appLanguage) {
        YearlyRecapCalculator.formatFullMonthYear(state.selectedRecapYearMonth, appLanguage)
    }
    val recapYear = remember(recap.yearMonth) {
        recap.yearMonth.substringBefore('-').toIntOrNull() ?: YearlyRecapCalculator.currentYear()
    }

    val dateFormatter = remember(appLanguage) {
        DateFormat.getDateInstance(DateFormat.MEDIUM, appLanguage.locale)
    }
    val chooserTitle = stringResource(R.string.monthly_recap_share_chooser_title)
    var isSharing by remember { mutableStateOf(false) }

    val cards = buildMonthlyRecapCards(
        recap = recap,
        formattedMonthYear = formattedMonthYear,
        dateFormatter = dateFormatter
    )

    val sharePalette = remember(colorScheme, eInk, eInkInk, eInkPaper) {
        if (eInk) {
            RecapSharePalette(
                bgTop = eInkPaper,
                bgBottom = eInkPaper,
                cardSurface = eInkPaper,
                accent = eInkInk,
                onBackground = eInkInk,
                mutedText = eInkInk,
                borderColor = eInkInk
            )
        } else {
            RecapSharePalette(
                bgTop = colorScheme.primaryContainer,
                bgBottom = colorScheme.background,
                cardSurface = colorScheme.surface,
                accent = colorScheme.primary,
                onBackground = colorScheme.onSurface,
                mutedText = colorScheme.onSurfaceVariant,
                borderColor = colorScheme.outlineVariant
            )
        }
    }

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        containerColor = if (eInk) eInkPaper else colorScheme.background,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = stringResource(R.string.monthly_recap_title),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("monthly_recap_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                            contentDescription = stringResource(R.string.cd_back)
                        )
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
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 640.dp)
                    .padding(bottom = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                MonthSelectorBar(
                    label = formattedMonthYear,
                    canGoPrev = canGoPrev,
                    canGoNext = canGoNext,
                    eInk = eInk,
                    eInkInk = eInkInk,
                    eInkPaper = eInkPaper,
                    onPrev = { onStepMonth(-1) },
                    onNext = { onStepMonth(1) }
                )

                if (!recap.hasData) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 24.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        MonthlyRecapEmptyCard(
                            eInk = eInk,
                            eInkInk = eInkInk,
                            eInkPaper = eInkPaper
                        )
                    }
                } else {
                    val pagerState = rememberPagerState(initialPage = 0, pageCount = { cards.size })

                    LaunchedEffect(recap.yearMonth) {
                        pagerState.scrollToPage(0)
                    }

                    HorizontalPager(
                        state = pagerState,
                        contentPadding = PaddingValues(horizontal = 24.dp),
                        pageSpacing = 12.dp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .testTag("monthly_recap_pager")
                    ) { page ->
                        val card = cards[page]
                        MonthlyRecapSlideCard(
                            card = card,
                            periodBadge = formattedMonthYear,
                            isSharing = isSharing,
                            eInk = eInk,
                            eInkInk = eInkInk,
                            eInkPaper = eInkPaper,
                            onShare = {
                                val payload = RecapShareCardPayload(
                                    cardIndex = card.index,
                                    year = recapYear,
                                    headerLabel = card.headerLabel,
                                    heroText = card.heroText,
                                    shortDescription = card.shortDescription,
                                    supportingLines = card.supportingLines,
                                    coverPath = card.coverPath,
                                    palette = sharePalette,
                                    eInkMode = eInk,
                                    periodBadgeText = formattedMonthYear,
                                    filePeriodTag = recap.yearMonth
                                )
                                if (onShareCardOverride != null) {
                                    onShareCardOverride(payload)
                                } else if (!isSharing) {
                                    isSharing = true
                                    scope.launch {
                                        try {
                                            YearlyRecapShareRenderer.shareRecapCard(
                                                context = context,
                                                payload = payload,
                                                chooserTitle = chooserTitle
                                            )
                                        } finally {
                                            isSharing = false
                                        }
                                    }
                                }
                            }
                        )
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    MonthlyRecapPageIndicators(
                        pageCount = cards.size,
                        currentPage = pagerState.currentPage,
                        eInk = eInk,
                        eInkInk = eInkInk
                    )

                    Spacer(modifier = Modifier.height(4.dp))

                    Text(
                        text = "${pagerState.currentPage + 1} / ${cards.size} · ${stringResource(R.string.recap_swipe_hint)}",
                        style = MaterialTheme.typography.labelMedium,
                        color = if (eInk) eInkInk else colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun MonthSelectorBar(
    label: String,
    canGoPrev: Boolean,
    canGoNext: Boolean,
    eInk: Boolean,
    eInkInk: Color,
    eInkPaper: Color,
    onPrev: () -> Unit,
    onNext: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = if (eInk) eInkPaper else colorScheme.surfaceVariant.copy(alpha = 0.55f),
        border = BorderStroke(1.dp, if (eInk) eInkInk else colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 10.dp)
            .testTag("monthly_recap_selector")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            IconButton(
                onClick = onPrev,
                enabled = canGoPrev,
                modifier = Modifier
                    .size(48.dp)
                    .testTag("monthly_recap_prev")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowLeft,
                    contentDescription = stringResource(R.string.monthly_recap_prev_cd),
                    tint = when {
                        eInk && canGoPrev -> eInkInk
                        eInk -> eInkInk.copy(alpha = 0.3f)
                        canGoPrev -> colorScheme.onSurface
                        else -> colorScheme.onSurface.copy(alpha = 0.3f)
                    }
                )
            }

            Text(
                text = label,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = if (eInk) eInkInk else colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.testTag("monthly_recap_selected_month")
            )

            IconButton(
                onClick = onNext,
                enabled = canGoNext,
                modifier = Modifier
                    .size(48.dp)
                    .testTag("monthly_recap_next")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                    contentDescription = stringResource(R.string.monthly_recap_next_cd),
                    tint = when {
                        eInk && canGoNext -> eInkInk
                        eInk -> eInkInk.copy(alpha = 0.3f)
                        canGoNext -> colorScheme.onSurface
                        else -> colorScheme.onSurface.copy(alpha = 0.3f)
                    }
                )
            }
        }
    }
}

@Composable
private fun MonthlyRecapEmptyCard(
    eInk: Boolean,
    eInkInk: Color,
    eInkPaper: Color
) {
    val colorScheme = MaterialTheme.colorScheme
    Card(
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (eInk) eInkPaper else colorScheme.surfaceVariant.copy(alpha = 0.55f)
        ),
        border = BorderStroke(1.dp, if (eInk) eInkInk else colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("monthly_recap_empty_state")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                imageVector = Icons.Outlined.CalendarMonth,
                contentDescription = null,
                tint = if (eInk) eInkInk else colorScheme.primary,
                modifier = Modifier.size(44.dp)
            )
            Text(
                text = stringResource(R.string.monthly_recap_empty),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = if (eInk) eInkInk else colorScheme.onSurface,
                textAlign = TextAlign.Center
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MonthlyRecapSlideCard(
    card: MonthlyRecapCardModel,
    periodBadge: String,
    isSharing: Boolean,
    eInk: Boolean,
    eInkInk: Color,
    eInkPaper: Color,
    onShare: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val coverBitmap by produceState<ImageBitmap?>(initialValue = null, key1 = card.coverPath) {
        value = if (card.coverPath.isNullOrBlank()) {
            null
        } else {
            withContext(Dispatchers.IO) {
                val file = File(card.coverPath)
                if (!file.exists()) {
                    null
                } else {
                    runCatching {
                        val opts = BitmapFactory.Options().apply { inSampleSize = 2 }
                        BitmapFactory.decodeFile(card.coverPath, opts)?.asImageBitmap()
                    }.getOrNull()
                }
            }
        }
    }

    Card(
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (eInk) eInkPaper else colorScheme.surface
        ),
        border = BorderStroke(
            width = if (eInk) 1.5.dp else 1.dp,
            color = if (eInk) eInkInk else colorScheme.primary.copy(alpha = 0.35f)
        ),
        modifier = Modifier
            .fillMaxSize()
            .padding(vertical = 6.dp)
            .testTag("monthly_recap_card_${card.index}")
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = CircleShape,
                    color = if (eInk) eInkInk else colorScheme.primaryContainer,
                    modifier = Modifier.size(40.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = card.icon,
                            contentDescription = null,
                            tint = if (eInk) eInkPaper else colorScheme.primary,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }

                Surface(
                    shape = RoundedCornerShape(50),
                    color = if (eInk) eInkInk else colorScheme.primaryContainer
                ) {
                    Text(
                        text = periodBadge,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = if (eInk) eInkPaper else colorScheme.onPrimaryContainer,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Text(
                    text = card.headerLabel.uppercase(),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = if (eInk) eInkInk else colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )

                Spacer(modifier = Modifier.height(14.dp))

                if (coverBitmap != null) {
                    val grayscaleFilter = remember {
                        ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(0f) })
                    }
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, if (eInk) eInkInk else colorScheme.outlineVariant),
                        modifier = Modifier
                            .height(164.dp)
                            .aspectRatio(0.68f)
                            .testTag("monthly_recap_top_series_cover")
                    ) {
                        Image(
                            bitmap = coverBitmap!!,
                            contentDescription = card.heroText,
                            contentScale = ContentScale.Crop,
                            colorFilter = if (eInk) grayscaleFilter else null,
                            modifier = Modifier
                                .fillMaxSize()
                                .clip(RoundedCornerShape(14.dp))
                        )
                    }
                    Spacer(modifier = Modifier.height(14.dp))
                }

                Text(
                    text = card.heroText,
                    style = if (card.heroText.length <= 7) {
                        MaterialTheme.typography.displayLarge
                    } else {
                        MaterialTheme.typography.headlineMedium
                    },
                    fontWeight = FontWeight.Bold,
                    color = if (eInk) eInkInk else colorScheme.primary,
                    textAlign = TextAlign.Center,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis
                )

                Spacer(modifier = Modifier.height(10.dp))

                Text(
                    text = card.shortDescription,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = if (eInk) eInkInk else colorScheme.onSurface,
                    textAlign = TextAlign.Center
                )

                if (card.achievementTags.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(14.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        for (tag in card.achievementTags) {
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = if (eInk) eInkPaper else colorScheme.primaryContainer.copy(alpha = 0.65f),
                                border = BorderStroke(1.dp, if (eInk) eInkInk else colorScheme.primary.copy(alpha = 0.4f))
                            ) {
                                Text(
                                    text = tag,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (eInk) eInkInk else colorScheme.onPrimaryContainer,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                )
                            }
                        }
                    }
                } else if (card.supportingLines.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(8.dp))
                    for (line in card.supportingLines) {
                        Text(
                            text = line,
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (eInk) eInkInk else colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }

            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                HorizontalDivider(
                    color = if (eInk) eInkInk else colorScheme.outlineVariant
                )
                Text(
                    text = stringResource(R.string.app_name),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = if (eInk) eInkInk else colorScheme.onSurfaceVariant
                )
                Button(
                    onClick = onShare,
                    enabled = !isSharing,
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
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("monthly_recap_share_button_${card.index}")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Share,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.recap_share_button),
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

@Composable
private fun MonthlyRecapPageIndicators(
    pageCount: Int,
    currentPage: Int,
    eInk: Boolean,
    eInkInk: Color
) {
    val colorScheme = MaterialTheme.colorScheme
    Row(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        for (i in 0 until pageCount) {
            val active = i == currentPage
            val dotColor = when {
                eInk && active -> eInkInk
                eInk -> eInkInk.copy(alpha = 0.28f)
                active -> colorScheme.primary
                else -> colorScheme.outlineVariant
            }
            Box(
                modifier = Modifier
                    .size(if (active) 9.dp else 7.dp)
                    .clip(CircleShape)
                    .background(dotColor)
            )
        }
    }
}

@Composable
private fun monthlyAchievementDisplayName(id: ReadingAchievementId): String {
    return when (id) {
        ReadingAchievementId.FIRST_COMIC -> stringResource(R.string.stats_ach_first_comic_title)
        ReadingAchievementId.STREAK_7_DAYS -> stringResource(R.string.stats_ach_streak_7_title)
        ReadingAchievementId.PAGES_100 -> stringResource(R.string.stats_ach_pages_100_title)
        ReadingAchievementId.MARATHON_50 -> stringResource(R.string.stats_ach_marathon_50_title)
        ReadingAchievementId.NIGHT_READER -> stringResource(R.string.stats_ach_night_reader_title)
        ReadingAchievementId.EXPLORER_3_SERIES -> stringResource(R.string.stats_ach_explorer_3_title)
        ReadingAchievementId.COMICS_10 -> stringResource(R.string.stats_ach_comics_10_title)
        ReadingAchievementId.COMICS_50 -> stringResource(R.string.stats_ach_comics_50_title)
        ReadingAchievementId.PAGES_500 -> stringResource(R.string.stats_ach_pages_500_title)
        ReadingAchievementId.PAGES_1000 -> stringResource(R.string.stats_ach_pages_1000_title)
        ReadingAchievementId.STREAK_30_DAYS -> stringResource(R.string.stats_ach_streak_30_title)
        ReadingAchievementId.EARLY_BIRD -> stringResource(R.string.stats_ach_early_bird_title)
        ReadingAchievementId.WEEKEND_READER -> stringResource(R.string.stats_ach_weekend_reader_title)
        ReadingAchievementId.SUPER_MARATHON_100 -> stringResource(R.string.stats_ach_super_marathon_100_title)
        ReadingAchievementId.MULTIVERSE_10_SERIES -> stringResource(R.string.stats_ach_multiverse_10_title)
        ReadingAchievementId.GUIDE_COMPLETED -> stringResource(R.string.stats_ach_guide_completed_title)
        ReadingAchievementId.CRITIC_10_RATINGS -> stringResource(R.string.stats_ach_critic_10_title)
        ReadingAchievementId.DUAL_FORMAT -> stringResource(R.string.stats_ach_dual_format_title)
    }
}

@Composable
private fun buildMonthlyRecapCards(
    recap: MonthlyRecapData,
    formattedMonthYear: String,
    dateFormatter: DateFormat
): List<MonthlyRecapCardModel> {
    val dash = stringResource(R.string.recap_no_value)

    val topSeries = recap.topSeries
    val topSeriesHero = topSeries?.seriesName ?: dash
    val topSeriesDesc = if (topSeries != null) {
        stringResource(R.string.stats_top_series_pages_only, topSeries.totalPagesRead)
    } else {
        stringResource(R.string.recap_card_top_series_none)
    }
    val topSeriesSupport = if (topSeries != null) {
        listOf(
            stringResource(
                R.string.stats_top_series_finished_pair,
                topSeries.finishedCount,
                topSeries.comicsCount
            )
        )
    } else {
        emptyList()
    }

    val bestDay = recap.bestDay
    val bestDayHero = bestDay?.let { dateFormatter.format(Date(it.timestampMs)) } ?: dash
    val bestDayDesc = if (bestDay != null) {
        stringResource(R.string.recap_card_best_day_pages, bestDay.pagesRead)
    } else {
        stringResource(R.string.recap_card_best_day_label)
    }

    val streakDesc = if (recap.longestStreakDays == 1) {
        stringResource(R.string.monthly_recap_card_streak_desc_one, formattedMonthYear)
    } else {
        stringResource(R.string.monthly_recap_card_streak_desc_many, formattedMonthYear)
    }

    val unlockedNames = recap.unlockedAchievements.map { monthlyAchievementDisplayName(it) }
    val achCount = unlockedNames.size
    val achDesc = if (achCount == 1) {
        stringResource(R.string.monthly_recap_card_achievements_desc_one, formattedMonthYear)
    } else {
        stringResource(R.string.monthly_recap_card_achievements_desc_many, formattedMonthYear)
    }
    val achSupport = if (unlockedNames.isEmpty()) {
        listOf(stringResource(R.string.monthly_recap_card_achievements_none))
    } else {
        listOf(unlockedNames.joinToString(" · "))
    }

    return listOf(
        MonthlyRecapCardModel(
            index = 0,
            icon = Icons.Outlined.CheckCircleOutline,
            headerLabel = stringResource(R.string.recap_card_finished_label),
            heroText = recap.finishedComics.toString(),
            shortDescription = stringResource(R.string.monthly_recap_card_finished_desc, formattedMonthYear)
        ),
        MonthlyRecapCardModel(
            index = 1,
            icon = Icons.AutoMirrored.Outlined.MenuBook,
            headerLabel = stringResource(R.string.recap_card_pages_label),
            heroText = recap.pagesRead.toString(),
            shortDescription = stringResource(R.string.monthly_recap_card_pages_desc, formattedMonthYear)
        ),
        MonthlyRecapCardModel(
            index = 2,
            icon = Icons.Outlined.Schedule,
            headerLabel = stringResource(R.string.recap_card_minutes_label),
            heroText = recap.minutesRead.toString(),
            shortDescription = stringResource(R.string.monthly_recap_card_minutes_desc, formattedMonthYear)
        ),
        MonthlyRecapCardModel(
            index = 3,
            icon = Icons.Outlined.WorkspacePremium,
            headerLabel = stringResource(R.string.recap_card_top_series_label),
            heroText = topSeriesHero,
            shortDescription = topSeriesDesc,
            supportingLines = topSeriesSupport,
            coverPath = topSeries?.coverPath
        ),
        MonthlyRecapCardModel(
            index = 4,
            icon = Icons.Outlined.Today,
            headerLabel = stringResource(R.string.recap_card_best_day_label),
            heroText = bestDayHero,
            shortDescription = bestDayDesc
        ),
        MonthlyRecapCardModel(
            index = 5,
            icon = Icons.Outlined.LocalFireDepartment,
            headerLabel = stringResource(R.string.recap_card_streak_label),
            heroText = recap.longestStreakDays.toString(),
            shortDescription = streakDesc
        ),
        MonthlyRecapCardModel(
            index = 6,
            icon = Icons.Outlined.EmojiEvents,
            headerLabel = stringResource(R.string.recap_card_achievements_label),
            heroText = achCount.toString(),
            shortDescription = achDesc,
            supportingLines = achSupport,
            achievementTags = unlockedNames
        )
    )
}
