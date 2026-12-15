package com.example.ui.library

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ViewList
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.MenuBook
import androidx.compose.material.icons.outlined.MoreHoriz
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.data.library.SeriesNameParser
import com.example.data.local.ComicBookEntity
import com.example.model.LibraryDisplayLayout
import java.io.File

/**
 * Plain-text Expand/Collapse controls matching Reading Tracking + compact Grid/List segmented control.
 */
@Composable
fun LibraryExpandAndLayoutControls(
    displayLayout: LibraryDisplayLayout,
    eInkMode: Boolean,
    onExpandAll: () -> Unit,
    onCollapseAll: () -> Unit,
    onDisplayLayoutChange: (LibraryDisplayLayout) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    val colorScheme = MaterialTheme.colorScheme
    val isDark = colorScheme.background.luminance() < 0.5f
    val eInkPaper = if (isDark) Color.Black else Color.White
    val eInkInk = if (isDark) Color.White else Color.Black

    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        TextButton(
            onClick = onExpandAll,
            enabled = enabled,
            colors = ButtonDefaults.textButtonColors(
                contentColor = if (eInkMode) eInkInk else colorScheme.primary,
                disabledContentColor = (if (eInkMode) eInkInk else colorScheme.onSurface).copy(alpha = 0.38f)
            ),
            modifier = Modifier
                .heightIn(min = 48.dp)
                .testTag("library_expand_all_button")
        ) {
            Text(
                text = stringResource(R.string.action_expand),
                maxLines = 1,
                softWrap = false
            )
        }

        TextButton(
            onClick = onCollapseAll,
            enabled = enabled,
            colors = ButtonDefaults.textButtonColors(
                contentColor = if (eInkMode) eInkInk else colorScheme.primary,
                disabledContentColor = (if (eInkMode) eInkInk else colorScheme.onSurface).copy(alpha = 0.38f)
            ),
            modifier = Modifier
                .heightIn(min = 48.dp)
                .testTag("library_collapse_all_button")
        ) {
            Text(
                text = stringResource(R.string.action_collapse),
                maxLines = 1,
                softWrap = false
            )
        }

        // Grid / List segmented compact control (~48dp height)
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = if (eInkMode) eInkPaper else colorScheme.surfaceContainerLow,
            border = BorderStroke(
                width = 1.dp,
                color = if (eInkMode) eInkInk else colorScheme.outlineVariant
            ),
            modifier = Modifier
                .height(48.dp)
                .alpha(if (enabled) 1f else 0.38f)
        ) {
            Row(
                modifier = Modifier.padding(2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val gridSelected = displayLayout == LibraryDisplayLayout.GRID
                val listSelected = displayLayout == LibraryDisplayLayout.LIST

                Surface(
                    onClick = { onDisplayLayoutChange(LibraryDisplayLayout.GRID) },
                    enabled = enabled,
                    shape = RoundedCornerShape(10.dp),
                    color = when {
                        gridSelected && eInkMode -> eInkInk
                        gridSelected -> colorScheme.primaryContainer
                        else -> Color.Transparent
                    },
                    modifier = Modifier
                        .size(44.dp)
                        .testTag("library_view_grid_button")
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Outlined.GridView,
                            contentDescription = stringResource(R.string.library_layout_grid),
                            tint = when {
                                gridSelected && eInkMode -> eInkPaper
                                gridSelected -> colorScheme.onPrimaryContainer
                                eInkMode -> eInkInk
                                else -> colorScheme.onSurfaceVariant
                            },
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                Surface(
                    onClick = { onDisplayLayoutChange(LibraryDisplayLayout.LIST) },
                    enabled = enabled,
                    shape = RoundedCornerShape(10.dp),
                    color = when {
                        listSelected && eInkMode -> eInkInk
                        listSelected -> colorScheme.primaryContainer
                        else -> Color.Transparent
                    },
                    modifier = Modifier
                        .size(44.dp)
                        .testTag("library_view_list_button")
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.ViewList,
                            contentDescription = stringResource(R.string.library_layout_list),
                            tint = when {
                                listSelected && eInkMode -> eInkPaper
                                listSelected -> colorScheme.onPrimaryContainer
                                eInkMode -> eInkInk
                                else -> colorScheme.onSurfaceVariant
                            },
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        }
    }
}

/**
 * Clean Publisher group header matching Reading Guides expand/collapse aesthetic.
 */
@Composable
fun LibraryPublisherHeaderRow(
    title: String,
    count: Int,
    isExpanded: Boolean,
    eInkMode: Boolean,
    sectionKey: String,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    val colorScheme = MaterialTheme.colorScheme
    val isDark = colorScheme.background.luminance() < 0.5f
    val eInkPaper = if (isDark) Color.Black else Color.White
    val eInkInk = if (isDark) Color.White else Color.Black

    Surface(
        onClick = onToggle,
        enabled = enabled,
        shape = RoundedCornerShape(12.dp),
        color = if (eInkMode) eInkPaper else colorScheme.surfaceContainer,
        border = BorderStroke(
            width = 1.dp,
            color = if (eInkMode) eInkInk else colorScheme.outlineVariant
        ),
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .alpha(if (enabled) 1f else 0.38f)
            .testTag("library_publisher_header_$sectionKey")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = if (eInkMode) eInkInk else colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = "$count",
                style = MaterialTheme.typography.labelMedium,
                color = if (eInkMode) eInkInk else colorScheme.onSurfaceVariant
            )
            Icon(
                imageVector = if (isExpanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                contentDescription = if (isExpanded) {
                    stringResource(R.string.cd_collapse_section, title)
                } else {
                    stringResource(R.string.cd_expand_section, title)
                },
                tint = if (eInkMode) eInkInk else colorScheme.onSurfaceVariant
            )
        }
    }
}

/**
 * Nested Reading Guide header inside a Publisher group.
 */
@Composable
fun LibraryGuideSubHeaderRow(
    title: String,
    count: Int,
    isExpanded: Boolean,
    eInkMode: Boolean,
    sectionKey: String,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    val colorScheme = MaterialTheme.colorScheme
    val isDark = colorScheme.background.luminance() < 0.5f
    val eInkPaper = if (isDark) Color.Black else Color.White
    val eInkInk = if (isDark) Color.White else Color.Black

    Surface(
        onClick = onToggle,
        enabled = enabled,
        shape = RoundedCornerShape(10.dp),
        color = if (eInkMode) eInkPaper else colorScheme.surfaceContainerLow,
        border = BorderStroke(
            width = 1.dp,
            color = if (eInkMode) eInkInk else colorScheme.outlineVariant.copy(alpha = 0.8f)
        ),
        modifier = modifier
            .fillMaxWidth()
            .padding(start = 10.dp)
            .heightIn(min = 48.dp)
            .alpha(if (enabled) 1f else 0.38f)
            .testTag("library_guide_header_$sectionKey")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = Icons.Outlined.MenuBook,
                contentDescription = null,
                tint = if (eInkMode) eInkInk else colorScheme.primary,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = if (eInkMode) eInkInk else colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = "$count",
                style = MaterialTheme.typography.labelMedium,
                color = if (eInkMode) eInkInk else colorScheme.onSurfaceVariant
            )
            Icon(
                imageVector = if (isExpanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                contentDescription = if (isExpanded) {
                    stringResource(R.string.cd_collapse_section, title)
                } else {
                    stringResource(R.string.cd_expand_section, title)
                },
                tint = if (eInkMode) eInkInk else colorScheme.onSurfaceVariant
            )
        }
    }
}

/**
 * List View row for an individual comic book in Library:
 * thumbnail cover on left, guide name (or series name), title, issue number, and three-dots options on right.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ComicBookListRow(
    book: ComicBookEntity,
    guideOrSeriesLabel: String?,
    issueNumberLabel: String?,
    eInkMode: Boolean,
    selectionMode: Boolean,
    isSelected: Boolean,
    onRequestCover: () -> Unit,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onOpenSetup: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    LaunchedEffect(book.documentUri, book.coverPath) {
        if (book.coverPath.isNullOrBlank() || !File(book.coverPath).exists()) {
            onRequestCover()
        }
    }

    val colorScheme = MaterialTheme.colorScheme
    val isDark = colorScheme.background.luminance() < 0.5f
    val eInkPaper = if (isDark) Color.Black else Color.White
    val eInkInk = if (isDark) Color.White else Color.Black

    val parsed = SeriesNameParser.parse(book.title.ifBlank { book.fileName })
    val resolvedIssue = issueNumberLabel?.takeIf { it.isNotBlank() }
        ?: parsed.issueNumber?.let { num ->
            if (num == num.toLong().toDouble()) "#${num.toLong()}" else "#$num"
        }

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = when {
            eInkMode -> eInkPaper
            isSelected -> colorScheme.primaryContainer.copy(alpha = 0.55f)
            else -> colorScheme.surfaceContainerLow
        },
        border = BorderStroke(
            width = if (isSelected) 2.dp else 1.dp,
            color = when {
                eInkMode -> eInkInk
                isSelected -> colorScheme.primary
                else -> colorScheme.outlineVariant.copy(alpha = 0.7f)
            }
        ),
        modifier = modifier
            .fillMaxWidth()
            .alpha(if (enabled) 1f else 0.38f)
            .clip(RoundedCornerShape(12.dp))
            .combinedClickable(
                enabled = enabled,
                onClick = onClick,
                onLongClick = onLongClick
            )
            .testTag("library_list_row_${book.documentUri.hashCode()}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Left thumbnail cover with selection indicator
            Box(
                modifier = Modifier
                    .width(48.dp)
                    .height(68.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (eInkMode) eInkPaper else colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center
            ) {
                val coverFile = book.coverPath?.let { File(it) }
                if (coverFile != null && coverFile.exists()) {
                    AsyncImage(
                        model = coverFile,
                        contentDescription = stringResource(R.string.cd_cover_for, book.title),
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Icon(
                        imageVector = Icons.Outlined.MenuBook,
                        contentDescription = null,
                        tint = if (eInkMode) eInkInk else colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(22.dp)
                    )
                }

                if (selectionMode) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(3.dp)
                            .size(20.dp)
                            .clip(CircleShape)
                            .background(
                                if (isSelected) {
                                    if (eInkMode) eInkInk else colorScheme.primary
                                } else {
                                    Color.Black.copy(alpha = 0.45f)
                                }
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        if (isSelected) {
                            Icon(
                                imageVector = Icons.Outlined.Check,
                                contentDescription = null,
                                tint = if (eInkMode) eInkPaper else colorScheme.onPrimary,
                                modifier = Modifier.size(13.dp)
                            )
                        }
                    }
                }
            }

            // Middle metadata: guide or series name, title, issue number
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                if (!guideOrSeriesLabel.isNullOrBlank()) {
                    Text(
                        text = guideOrSeriesLabel,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = if (eInkMode) eInkInk else colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Text(
                    text = book.title,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = if (eInkMode) eInkInk else colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (!resolvedIssue.isNullOrBlank()) {
                        Text(
                            text = if (resolvedIssue.startsWith("#")) resolvedIssue else "#$resolvedIssue",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = if (eInkMode) eInkInk else colorScheme.onSurfaceVariant
                        )
                    }
                    if (book.isFinished()) {
                        Text(
                            text = stringResource(R.string.badge_read),
                            style = MaterialTheme.typography.labelSmall,
                            color = if (eInkMode) eInkInk else colorScheme.tertiary
                        )
                    } else if (book.pageCount > 0 && book.currentPage > 0) {
                        val pct = ((book.currentPage + 1) * 100 / book.pageCount).coerceIn(1, 99)
                        Text(
                            text = "$pct%",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (eInkMode) eInkInk else colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // Right three-dots options button (same behavior as Grid tile)
            if (!selectionMode) {
                IconButton(
                    onClick = onOpenSetup,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("list_row_options_${book.documentUri.hashCode()}")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.MoreHoriz,
                        contentDescription = stringResource(R.string.cd_options_for, book.title),
                        tint = if (eInkMode) eInkInk else colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

/**
 * List View row for an Unassigned virtual Series folder in Library.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun SeriesFolderListRow(
    series: LibraryDisplayItem.SeriesFolderItem,
    eInkMode: Boolean,
    selectionMode: Boolean,
    isSelected: Boolean,
    onRequestCover: (ComicBookEntity) -> Unit,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    LaunchedEffect(series.coverBook.documentUri, series.coverBook.coverPath) {
        if (series.coverBook.coverPath.isNullOrBlank() || !File(series.coverBook.coverPath).exists()) {
            onRequestCover(series.coverBook)
        }
    }

    val colorScheme = MaterialTheme.colorScheme
    val isDark = colorScheme.background.luminance() < 0.5f
    val eInkPaper = if (isDark) Color.Black else Color.White
    val eInkInk = if (isDark) Color.White else Color.Black

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = when {
            eInkMode -> eInkPaper
            isSelected -> colorScheme.primaryContainer.copy(alpha = 0.55f)
            else -> colorScheme.surfaceContainerLow
        },
        border = BorderStroke(
            width = if (isSelected) 2.dp else 1.dp,
            color = when {
                eInkMode -> eInkInk
                isSelected -> colorScheme.primary
                else -> colorScheme.outlineVariant.copy(alpha = 0.7f)
            }
        ),
        modifier = modifier
            .fillMaxWidth()
            .alpha(if (enabled) 1f else 0.38f)
            .clip(RoundedCornerShape(12.dp))
            .combinedClickable(
                enabled = enabled,
                onClick = onClick,
                onLongClick = onLongClick
            )
            .testTag("library_series_list_row_${series.seriesKey}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .width(48.dp)
                    .height(68.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (eInkMode) eInkPaper else colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center
            ) {
                val coverFile = series.coverBook.coverPath?.let { File(it) }
                if (coverFile != null && coverFile.exists()) {
                    AsyncImage(
                        model = coverFile,
                        contentDescription = stringResource(R.string.cd_cover_for, series.displayName),
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Icon(
                        imageVector = Icons.Outlined.Folder,
                        contentDescription = null,
                        tint = if (eInkMode) eInkInk else colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(22.dp)
                    )
                }
                if (selectionMode) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(3.dp)
                            .size(20.dp)
                            .clip(CircleShape)
                            .background(
                                if (isSelected) {
                                    if (eInkMode) eInkInk else colorScheme.primary
                                } else {
                                    Color.Black.copy(alpha = 0.45f)
                                }
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        if (isSelected) {
                            Icon(
                                imageVector = Icons.Outlined.Check,
                                contentDescription = null,
                                tint = if (eInkMode) eInkPaper else colorScheme.onPrimary,
                                modifier = Modifier.size(13.dp)
                            )
                        }
                    }
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = series.displayName,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Bold,
                    color = if (eInkMode) eInkInk else colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = stringResource(R.string.series_count_read, series.totalCount, series.finishedCount),
                    style = MaterialTheme.typography.labelSmall,
                    color = if (eInkMode) eInkInk else colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
