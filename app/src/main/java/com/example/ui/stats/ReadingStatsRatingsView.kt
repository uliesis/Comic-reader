package com.example.ui.stats

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.automirrored.rounded.StarHalf
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarOutline
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.R
import com.example.data.library.PublisherRatingSummary
import com.example.data.library.RatedComicItem
import com.example.data.library.RatingsStatsSummary
import java.io.File
import java.util.Locale

@Composable
fun RatingsSectionHeader(
    eInk: Boolean,
    eInkInk: Color
) {
    val colorScheme = MaterialTheme.colorScheme
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("stats_ratings_header"),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        HorizontalDivider(
            color = if (eInk) eInkInk else colorScheme.outlineVariant
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = stringResource(R.string.stats_tab_ratings),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = if (eInk) eInkInk else colorScheme.onBackground
            )
            Text(
                text = stringResource(R.string.stats_ratings_all_time),
                style = MaterialTheme.typography.bodyMedium,
                color = if (eInk) eInkInk else colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
fun MyRatingsCard(
    summary: RatingsStatsSummary,
    onOpenGuide: (Long) -> Unit,
    eInk: Boolean,
    eInkInk: Color,
    eInkPaper: Color
) {
    val colorScheme = MaterialTheme.colorScheme
    val isDark = colorScheme.background.luminance() < 0.5f
    val goldColor = if (eInk) eInkInk else if (isDark) Color(0xFFFFC107) else Color(0xFFF5A623)
    val emptyStarColor = if (eInk) eInkInk.copy(alpha = 0.45f) else colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
    val textColor = if (eInk) eInkInk else colorScheme.onSurface
    val mutedColor = if (eInk) eInkInk else colorScheme.onSurfaceVariant
    val dividerColor = if (eInk) eInkInk else colorScheme.outlineVariant
    val barBlue = if (eInk) eInkInk else if (isDark) Color(0xFF5C8EF2) else Color(0xFF2B6CE4)
    val trackColor = if (eInk) eInkInk.copy(alpha = 0.2f) else colorScheme.surfaceVariant

    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (eInk) eInkPaper else colorScheme.surface
        ),
        border = BorderStroke(1.dp, dividerColor),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("stats_ratings_summary_card")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = stringResource(R.string.stats_ratings_my_ratings),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = textColor
            )

            if (summary.ratedCount == 0) {
                Text(
                    text = stringResource(R.string.stats_ratings_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = mutedColor,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 8.dp)
                        .testTag("stats_ratings_empty")
                )
            } else {
                val maxBucket = (summary.distribution.values.maxOrNull() ?: 0).coerceAtLeast(1)

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Left: big average + "average" + 5 golden stars
                    Column(
                        modifier = Modifier.weight(0.95f),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Column(horizontalAlignment = Alignment.Start) {
                                Text(
                                    text = String.format(Locale.US, "%.1f", summary.averageRating),
                                    style = MaterialTheme.typography.headlineLarge,
                                    fontWeight = FontWeight.SemiBold,
                                    color = textColor,
                                    maxLines = 1,
                                    modifier = Modifier.testTag("stats_ratings_average_value")
                                )
                                Text(
                                    text = stringResource(R.string.stats_ratings_average_label),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = mutedColor,
                                    maxLines = 1
                                )
                            }
                            RatingStarsRow(
                                rating = summary.averageRating,
                                starSize = 14.dp,
                                filledColor = goldColor,
                                emptyColor = emptyStarColor
                            )
                        }
                    }

                    // Right: 5 -> 1 horizontal blue distribution bars with counts
                    Column(
                        modifier = Modifier.weight(1.05f),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        for (star in 5 downTo 1) {
                            val count = summary.distribution[star] ?: 0
                            val fraction = if (count > 0) {
                                (count.toFloat() / maxBucket.toFloat()).coerceIn(0.08f, 1f)
                            } else {
                                0f
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("stats_ratings_dist_$star"),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = star.toString(),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = mutedColor,
                                    textAlign = TextAlign.End,
                                    modifier = Modifier.width(10.dp)
                                )
                                Icon(
                                    imageVector = Icons.Rounded.Star,
                                    contentDescription = null,
                                    tint = mutedColor,
                                    modifier = Modifier.size(11.dp)
                                )
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(6.dp)
                                        .clip(RoundedCornerShape(3.dp))
                                        .background(trackColor)
                                ) {
                                    if (fraction > 0f) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth(fraction)
                                                .fillMaxHeight()
                                                .clip(RoundedCornerShape(3.dp))
                                                .background(barBlue)
                                        )
                                    }
                                }
                                Text(
                                    text = count.toString(),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = mutedColor,
                                    textAlign = TextAlign.End,
                                    modifier = Modifier.widthIn(min = 20.dp)
                                )
                            }
                        }
                    }
                }

                if (summary.lastRated.isNotEmpty()) {
                    HorizontalDivider(color = dividerColor.copy(alpha = 0.7f))

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("stats_last_rated_section"),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.stats_ratings_last_rated),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = mutedColor
                        )
                        summary.lastRated.forEach { item ->
                            LastRatedRow(
                                item = item,
                                onClick = { onOpenGuide(item.guideId) },
                                goldColor = goldColor,
                                emptyStarColor = emptyStarColor,
                                eInk = eInk,
                                eInkInk = eInkInk,
                                eInkPaper = eInkPaper
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LastRatedRow(
    item: RatedComicItem,
    onClick: () -> Unit,
    goldColor: Color,
    emptyStarColor: Color,
    eInk: Boolean,
    eInkInk: Color,
    eInkPaper: Color
) {
    val colorScheme = MaterialTheme.colorScheme
    val context = LocalContext.current
    val localFile = item.localCoverPath?.let { File(it) }?.takeIf { it.exists() }
    val imageModel: Any? = localFile ?: item.coverUrl?.takeIf { it.isNotBlank() }

    val displayTitle = if (
        item.issueNumber.isNotBlank() &&
        !item.title.contains("#${item.issueNumber}", ignoreCase = true) &&
        !item.title.endsWith(" ${item.issueNumber}")
    ) {
        "${item.title} #${item.issueNumber}"
    } else {
        item.title
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 6.dp)
            .testTag("stats_last_rated_item_${item.stepId}"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Surface(
            shape = RoundedCornerShape(6.dp),
            color = if (eInk) eInkPaper else colorScheme.primaryContainer.copy(alpha = 0.6f),
            border = BorderStroke(
                0.75.dp,
                if (eInk) eInkInk else colorScheme.outlineVariant
            ),
            modifier = Modifier.size(width = 30.dp, height = 36.dp)
        ) {
            if (imageModel != null) {
                AsyncImage(
                    model = ImageRequest.Builder(context)
                        .data(imageModel)
                        .crossfade(true)
                        .build(),
                    contentDescription = displayTitle,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.MenuBook,
                        contentDescription = null,
                        tint = if (eInk) eInkInk else colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }

        Text(
            text = displayTitle,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
            color = if (eInk) eInkInk else colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )

        RatingStarsRow(
            rating = item.rating.toDouble(),
            starSize = 14.dp,
            filledColor = goldColor,
            emptyColor = emptyStarColor
        )
    }
}

@Composable
fun AverageByPublisherCard(
    publishers: List<PublisherRatingSummary>,
    eInk: Boolean,
    eInkInk: Color,
    eInkPaper: Color
) {
    val colorScheme = MaterialTheme.colorScheme
    val isDark = colorScheme.background.luminance() < 0.5f
    val goldColor = if (eInk) eInkInk else if (isDark) Color(0xFFFFC107) else Color(0xFFF5A623)
    val emptyStarColor = if (eInk) eInkInk.copy(alpha = 0.45f) else colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
    val textColor = if (eInk) eInkInk else colorScheme.onSurface
    val mutedColor = if (eInk) eInkInk else colorScheme.onSurfaceVariant
    val dividerColor = if (eInk) eInkInk else colorScheme.outlineVariant

    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (eInk) eInkPaper else colorScheme.surface
        ),
        border = BorderStroke(1.dp, dividerColor),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("stats_ratings_by_publisher_card")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = stringResource(R.string.stats_ratings_by_publisher),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = textColor
            )

            publishers.forEachIndexed { index, pub ->
                if (index > 0) {
                    HorizontalDivider(color = dividerColor.copy(alpha = 0.6f))
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp)
                        .testTag("stats_publisher_rating_row_$index"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = pub.publisher,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                        color = textColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )

                    RatingStarsRow(
                        rating = pub.averageRating,
                        starSize = 15.dp,
                        filledColor = goldColor,
                        emptyColor = emptyStarColor
                    )

                    Column(
                        horizontalAlignment = Alignment.End,
                        modifier = Modifier.widthIn(min = 70.dp)
                    ) {
                        Text(
                            text = String.format(Locale.US, "%.1f", pub.averageRating),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = textColor,
                            maxLines = 1
                        )
                        Text(
                            text = if (pub.ratedComicsCount == 1) {
                                stringResource(R.string.stats_ratings_comic_count_one)
                            } else {
                                stringResource(R.string.stats_ratings_comic_count_many, pub.ratedComicsCount)
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = mutedColor,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun RatingStarsRow(
    rating: Double,
    starSize: Dp,
    filledColor: Color,
    emptyColor: Color,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(1.dp)
    ) {
        for (star in 1..5) {
            val icon = when {
                rating >= star - 0.25 -> Icons.Rounded.Star
                rating >= star - 0.75 -> Icons.AutoMirrored.Rounded.StarHalf
                else -> Icons.Rounded.StarOutline
            }
            val tint = if (rating >= star - 0.75) filledColor else emptyColor
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(starSize)
            )
        }
    }
}
