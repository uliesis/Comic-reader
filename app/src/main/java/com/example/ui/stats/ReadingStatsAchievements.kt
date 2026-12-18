package com.example.ui.stats

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.AutoStories
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Book
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CollectionsBookmark
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material.icons.filled.LibraryBooks
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.TaskAlt
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material.icons.filled.Weekend
import androidx.compose.material.icons.filled.Whatshot
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.example.R
import com.example.data.library.AchievementProgress
import com.example.data.library.ReadingAchievementId
import com.example.ui.i18n.ProvideAppLocale
import java.text.DateFormat
import java.util.Date

private data class AchievementVisualMeta(
    val icon: ImageVector,
    val titleRes: Int,
    val descRes: Int,
    val accentColor: Color
)

private fun achievementMeta(id: ReadingAchievementId): AchievementVisualMeta {
    return when (id) {
        ReadingAchievementId.FIRST_COMIC -> AchievementVisualMeta(
            icon = Icons.Filled.CheckCircle,
            titleRes = R.string.stats_ach_first_comic_title,
            descRes = R.string.stats_ach_first_comic_desc,
            accentColor = Color(0xFF2E7D32)
        )
        ReadingAchievementId.STREAK_7_DAYS -> AchievementVisualMeta(
            icon = Icons.Filled.LocalFireDepartment,
            titleRes = R.string.stats_ach_streak_7_title,
            descRes = R.string.stats_ach_streak_7_desc,
            accentColor = Color(0xFFEF6C00)
        )
        ReadingAchievementId.PAGES_100 -> AchievementVisualMeta(
            icon = Icons.Filled.Book,
            titleRes = R.string.stats_ach_pages_100_title,
            descRes = R.string.stats_ach_pages_100_desc,
            accentColor = Color(0xFF1976D2)
        )
        ReadingAchievementId.MARATHON_50 -> AchievementVisualMeta(
            icon = Icons.Filled.Bolt,
            titleRes = R.string.stats_ach_marathon_50_title,
            descRes = R.string.stats_ach_marathon_50_desc,
            accentColor = Color(0xFFF9A825)
        )
        ReadingAchievementId.NIGHT_READER -> AchievementVisualMeta(
            icon = Icons.Filled.Bedtime,
            titleRes = R.string.stats_ach_night_reader_title,
            descRes = R.string.stats_ach_night_reader_desc,
            accentColor = Color(0xFF5E35B1)
        )
        ReadingAchievementId.EXPLORER_3_SERIES -> AchievementVisualMeta(
            icon = Icons.Filled.Explore,
            titleRes = R.string.stats_ach_explorer_3_title,
            descRes = R.string.stats_ach_explorer_3_desc,
            accentColor = Color(0xFF00838F)
        )
        ReadingAchievementId.COMICS_10 -> AchievementVisualMeta(
            icon = Icons.Filled.CollectionsBookmark,
            titleRes = R.string.stats_ach_comics_10_title,
            descRes = R.string.stats_ach_comics_10_desc,
            accentColor = Color(0xFF00796B)
        )
        ReadingAchievementId.COMICS_50 -> AchievementVisualMeta(
            icon = Icons.Filled.EmojiEvents,
            titleRes = R.string.stats_ach_comics_50_title,
            descRes = R.string.stats_ach_comics_50_desc,
            accentColor = Color(0xFFC62828)
        )
        ReadingAchievementId.PAGES_500 -> AchievementVisualMeta(
            icon = Icons.Filled.MenuBook,
            titleRes = R.string.stats_ach_pages_500_title,
            descRes = R.string.stats_ach_pages_500_desc,
            accentColor = Color(0xFF1565C0)
        )
        ReadingAchievementId.PAGES_1000 -> AchievementVisualMeta(
            icon = Icons.Filled.LibraryBooks,
            titleRes = R.string.stats_ach_pages_1000_title,
            descRes = R.string.stats_ach_pages_1000_desc,
            accentColor = Color(0xFF283593)
        )
        ReadingAchievementId.STREAK_30_DAYS -> AchievementVisualMeta(
            icon = Icons.Filled.Whatshot,
            titleRes = R.string.stats_ach_streak_30_title,
            descRes = R.string.stats_ach_streak_30_desc,
            accentColor = Color(0xFFD84315)
        )
        ReadingAchievementId.EARLY_BIRD -> AchievementVisualMeta(
            icon = Icons.Filled.WbSunny,
            titleRes = R.string.stats_ach_early_bird_title,
            descRes = R.string.stats_ach_early_bird_desc,
            accentColor = Color(0xFFF57F17)
        )
        ReadingAchievementId.WEEKEND_READER -> AchievementVisualMeta(
            icon = Icons.Filled.Weekend,
            titleRes = R.string.stats_ach_weekend_reader_title,
            descRes = R.string.stats_ach_weekend_reader_desc,
            accentColor = Color(0xFF6A1B9A)
        )
        ReadingAchievementId.SUPER_MARATHON_100 -> AchievementVisualMeta(
            icon = Icons.Filled.FlashOn,
            titleRes = R.string.stats_ach_super_marathon_100_title,
            descRes = R.string.stats_ach_super_marathon_100_desc,
            accentColor = Color(0xFFE65100)
        )
        ReadingAchievementId.MULTIVERSE_10_SERIES -> AchievementVisualMeta(
            icon = Icons.Filled.Public,
            titleRes = R.string.stats_ach_multiverse_10_title,
            descRes = R.string.stats_ach_multiverse_10_desc,
            accentColor = Color(0xFF00695C)
        )
        ReadingAchievementId.GUIDE_COMPLETED -> AchievementVisualMeta(
            icon = Icons.Filled.TaskAlt,
            titleRes = R.string.stats_ach_guide_completed_title,
            descRes = R.string.stats_ach_guide_completed_desc,
            accentColor = Color(0xFF2E7D32)
        )
        ReadingAchievementId.CRITIC_10_RATINGS -> AchievementVisualMeta(
            icon = Icons.Filled.Star,
            titleRes = R.string.stats_ach_critic_10_title,
            descRes = R.string.stats_ach_critic_10_desc,
            accentColor = Color(0xFFF9A825)
        )
        ReadingAchievementId.DUAL_FORMAT -> AchievementVisualMeta(
            icon = Icons.Filled.AutoStories,
            titleRes = R.string.stats_ach_dual_format_title,
            descRes = R.string.stats_ach_dual_format_desc,
            accentColor = Color(0xFFAD1457)
        )
    }
}

@Composable
private fun achievementRemainingText(item: AchievementProgress): String {
    val rem = item.remainingCount.coerceAtLeast(1)
    return when (item.id) {
        ReadingAchievementId.FIRST_COMIC -> stringResource(R.string.stats_ach_first_comic_rem)
        ReadingAchievementId.STREAK_7_DAYS -> if (rem == 1) {
            stringResource(R.string.stats_ach_streak_7_rem_one)
        } else {
            stringResource(R.string.stats_ach_streak_7_rem_many, rem)
        }
        ReadingAchievementId.PAGES_100 -> if (rem == 1) {
            stringResource(R.string.stats_ach_pages_100_rem_one)
        } else {
            stringResource(R.string.stats_ach_pages_100_rem_many, rem)
        }
        ReadingAchievementId.MARATHON_50 -> if (rem == 1) {
            stringResource(R.string.stats_ach_marathon_50_rem_one)
        } else {
            stringResource(R.string.stats_ach_marathon_50_rem_many, rem)
        }
        ReadingAchievementId.NIGHT_READER -> stringResource(R.string.stats_ach_night_reader_rem)
        ReadingAchievementId.EXPLORER_3_SERIES -> if (rem == 1) {
            stringResource(R.string.stats_ach_explorer_3_rem_one)
        } else {
            stringResource(R.string.stats_ach_explorer_3_rem_many, rem)
        }
        ReadingAchievementId.COMICS_10 -> if (rem == 1) {
            stringResource(R.string.stats_ach_comics_10_rem_one)
        } else {
            stringResource(R.string.stats_ach_comics_10_rem_many, rem)
        }
        ReadingAchievementId.COMICS_50 -> if (rem == 1) {
            stringResource(R.string.stats_ach_comics_50_rem_one)
        } else {
            stringResource(R.string.stats_ach_comics_50_rem_many, rem)
        }
        ReadingAchievementId.PAGES_500 -> if (rem == 1) {
            stringResource(R.string.stats_ach_pages_500_rem_one)
        } else {
            stringResource(R.string.stats_ach_pages_500_rem_many, rem)
        }
        ReadingAchievementId.PAGES_1000 -> if (rem == 1) {
            stringResource(R.string.stats_ach_pages_1000_rem_one)
        } else {
            stringResource(R.string.stats_ach_pages_1000_rem_many, rem)
        }
        ReadingAchievementId.STREAK_30_DAYS -> if (rem == 1) {
            stringResource(R.string.stats_ach_streak_30_rem_one)
        } else {
            stringResource(R.string.stats_ach_streak_30_rem_many, rem)
        }
        ReadingAchievementId.EARLY_BIRD -> stringResource(R.string.stats_ach_early_bird_rem)
        ReadingAchievementId.WEEKEND_READER -> stringResource(R.string.stats_ach_weekend_reader_rem)
        ReadingAchievementId.SUPER_MARATHON_100 -> if (rem == 1) {
            stringResource(R.string.stats_ach_super_marathon_100_rem_one)
        } else {
            stringResource(R.string.stats_ach_super_marathon_100_rem_many, rem)
        }
        ReadingAchievementId.MULTIVERSE_10_SERIES -> if (rem == 1) {
            stringResource(R.string.stats_ach_multiverse_10_rem_one)
        } else {
            stringResource(R.string.stats_ach_multiverse_10_rem_many, rem)
        }
        ReadingAchievementId.GUIDE_COMPLETED -> stringResource(R.string.stats_ach_guide_completed_rem)
        ReadingAchievementId.CRITIC_10_RATINGS -> if (rem == 1) {
            stringResource(R.string.stats_ach_critic_10_rem_one)
        } else {
            stringResource(R.string.stats_ach_critic_10_rem_many, rem)
        }
        ReadingAchievementId.DUAL_FORMAT -> stringResource(R.string.stats_ach_dual_format_rem)
    }
}

@Composable
fun AchievementsGridSection(
    achievements: List<AchievementProgress>,
    dateFormatter: DateFormat,
    eInk: Boolean,
    eInkInk: Color,
    eInkPaper: Color
) {
    if (achievements.isEmpty()) return
    val colorScheme = MaterialTheme.colorScheme
    val unlockedCount = achievements.count { it.isUnlocked }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("stats_achievements_section"),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = stringResource(R.string.stats_achievements_title),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = if (eInk) eInkInk else colorScheme.onBackground
            )
            Text(
                text = "$unlockedCount/${achievements.size}",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = if (eInk) eInkInk else colorScheme.primary
            )
        }

        achievements.chunked(2).forEach { pair ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                for (item in pair) {
                    AchievementGridCard(
                        item = item,
                        dateFormatter = dateFormatter,
                        eInk = eInk,
                        eInkInk = eInkInk,
                        eInkPaper = eInkPaper,
                        modifier = Modifier.weight(1f)
                    )
                }
                if (pair.size == 1) {
                    Spacer(modifier = Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun AchievementGridCard(
    item: AchievementProgress,
    dateFormatter: DateFormat,
    eInk: Boolean,
    eInkInk: Color,
    eInkPaper: Color,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    val meta = achievementMeta(item.id)
    val unlocked = item.isUnlocked

    val containerColor = when {
        eInk -> eInkPaper
        unlocked -> meta.accentColor.copy(alpha = 0.12f)
        else -> colorScheme.surfaceVariant.copy(alpha = 0.4f)
    }
    val borderColor = when {
        eInk -> eInkInk
        unlocked -> meta.accentColor.copy(alpha = 0.55f)
        else -> colorScheme.outlineVariant
    }
    val badgeBgColor = when {
        eInk && unlocked -> eInkInk
        eInk -> eInkPaper
        unlocked -> meta.accentColor
        else -> colorScheme.surfaceVariant
    }
    val badgeIconColor = when {
        eInk && unlocked -> eInkPaper
        eInk -> eInkInk
        unlocked -> Color.White
        else -> colorScheme.onSurfaceVariant.copy(alpha = 0.65f)
    }
    val badgeBorder = if (eInk && !unlocked) BorderStroke(1.dp, eInkInk) else null

    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = containerColor),
        border = BorderStroke(if (unlocked) 1.5.dp else 1.dp, borderColor),
        modifier = modifier.testTag("achievement_card_${item.id.storageKey}")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Surface(
                shape = CircleShape,
                color = badgeBgColor,
                border = badgeBorder,
                modifier = Modifier.size(36.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = meta.icon,
                        contentDescription = null,
                        tint = badgeIconColor,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            Text(
                text = stringResource(meta.titleRes),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = when {
                    eInk -> eInkInk
                    unlocked -> colorScheme.onSurface
                    else -> colorScheme.onSurface.copy(alpha = 0.72f)
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            Text(
                text = stringResource(meta.descRes),
                style = MaterialTheme.typography.bodySmall,
                color = if (eInk) eInkInk else colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )

            if (unlocked) {
                val unlockDate = item.unlockedAtMs?.let { dateFormatter.format(Date(it)) } ?: ""
                if (unlockDate.isNotEmpty()) {
                    Text(
                        text = stringResource(R.string.stats_achievement_unlocked_on, unlockDate),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = if (eInk) eInkInk else meta.accentColor,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            } else {
                Text(
                    text = achievementRemainingText(item),
                    style = MaterialTheme.typography.labelSmall,
                    color = if (eInk) eInkInk else colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
fun AchievementUnlockDialog(
    achievement: AchievementProgress,
    eInk: Boolean,
    eInkInk: Color,
    eInkPaper: Color,
    onDismiss: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val meta = achievementMeta(achievement.id)

    Dialog(onDismissRequest = onDismiss) {
        ProvideAppLocale {
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = if (eInk) eInkPaper else colorScheme.surface,
                tonalElevation = if (eInk) 0.dp else 6.dp,
                shadowElevation = if (eInk) 0.dp else 12.dp,
                border = BorderStroke(
                    width = if (eInk) 1.5.dp else 1.dp,
                    color = if (eInk) eInkInk else meta.accentColor.copy(alpha = 0.45f)
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 360.dp)
                    .testTag("achievement_unlock_dialog")
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp, vertical = 22.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Surface(
                        shape = CircleShape,
                        color = if (eInk) eInkInk else meta.accentColor,
                        modifier = Modifier.size(64.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = meta.icon,
                                contentDescription = null,
                                tint = if (eInk) eInkPaper else Color.White,
                                modifier = Modifier.size(34.dp)
                            )
                        }
                    }

                    Text(
                        text = stringResource(R.string.stats_achievement_modal_title),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = if (eInk) eInkInk else meta.accentColor,
                        textAlign = TextAlign.Center
                    )

                    Text(
                        text = stringResource(meta.titleRes),
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        color = if (eInk) eInkInk else colorScheme.onSurface,
                        textAlign = TextAlign.Center
                    )

                    Text(
                        text = stringResource(meta.descRes),
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (eInk) eInkInk else colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )

                    Spacer(modifier = Modifier.height(4.dp))

                    Button(
                        onClick = onDismiss,
                        colors = if (eInk) {
                            ButtonDefaults.buttonColors(
                                containerColor = eInkInk,
                                contentColor = eInkPaper
                            )
                        } else {
                            ButtonDefaults.buttonColors(
                                containerColor = meta.accentColor,
                                contentColor = Color.White
                            )
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("achievement_modal_ok_button")
                    ) {
                        Text(
                            text = stringResource(R.string.stats_achievement_modal_button),
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }
}
