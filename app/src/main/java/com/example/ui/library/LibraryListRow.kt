package com.example.ui.library

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.outlined.UnfoldLess
import androidx.compose.material.icons.outlined.UnfoldMore
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.size.Precision
import com.example.R
import com.example.data.library.SeriesNameParser
import com.example.data.local.ComicBookEntity
import com.example.model.LibraryDisplayLayout
import java.io.File

/**
 * Provides a lookup from local ComicBookEntity.documentUri to downloaded Comic Vine / MangaUpdates
 * cover URLs across Library and Reading UI components.
 */
internal val LocalLinkedCoverUrls = compositionLocalOf<Map<String, String>> { emptyMap() }

/**
 * Resolves whether a comic should display a downloaded metadata cover URL (Comic Vine / MangaUpdates)
 * or defer to the user's custom cover / auto-extracted local cover.
 * User custom covers (`hasCustomCover == true`) always take priority over downloaded metadata covers.
 */
fun resolveLinkedMetadataCoverUrl(
    book: ComicBookEntity,
    linkedCoverUrl: String?
): String? {
    if (book.hasCustomCover) return null
    return linkedCoverUrl?.trim()?.takeIf { it.isNotEmpty() }
}

/**
 * Loose Material 3 IconButtons for Grid/List layout and a single stateful Expand/Collapse all toggle.
 */
@Composable
fun LibraryExpandAndLayoutControls(
    displayLayout: LibraryDisplayLayout,
    eInkMode: Boolean,
    onExpandAll: () -> Unit,
    onCollapseAll: () -> Unit,
    onDisplayLayoutChange: (LibraryDisplayLayout) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    allExpanded: Boolean = false
) {
    val colorScheme = MaterialTheme.colorScheme
    val isDark = colorScheme.background.luminance() < 0.5f
    val eInkInk = if (isDark) Color.White else Color.Black
    val gridSelected = displayLayout == LibraryDisplayLayout.GRID
    val listSelected = displayLayout == LibraryDisplayLayout.LIST

    Row(
        modifier = modifier.alpha(if (enabled) 1f else 0.38f),
        horizontalArrangement = Arrangement.spacedBy(0.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(
            onClick = { onDisplayLayoutChange(LibraryDisplayLayout.GRID) },
            enabled = enabled,
            modifier = Modifier.testTag("library_view_grid_button")
        ) {
            Icon(
                imageVector = Icons.Outlined.GridView,
                contentDescription = stringResource(R.string.library_layout_grid),
                tint = when {
                    gridSelected && eInkMode -> eInkInk
                    gridSelected -> colorScheme.primary
                    eInkMode -> eInkInk.copy(alpha = 0.55f)
                    else -> colorScheme.onSurfaceVariant
                },
                modifier = Modifier.size(22.dp)
            )
        }

        IconButton(
            onClick = { onDisplayLayoutChange(LibraryDisplayLayout.LIST) },
            enabled = enabled,
            modifier = Modifier.testTag("library_view_list_button")
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Outlined.ViewList,
                contentDescription = stringResource(R.string.library_layout_list),
                tint = when {
                    listSelected && eInkMode -> eInkInk
                    listSelected -> colorScheme.primary
                    eInkMode -> eInkInk.copy(alpha = 0.55f)
                    else -> colorScheme.onSurfaceVariant
                },
                modifier = Modifier.size(22.dp)
            )
        }

        IconButton(
            onClick = { if (allExpanded) onCollapseAll() else onExpandAll() },
            enabled = enabled,
            modifier = Modifier.testTag("library_expand_collapse_toggle")
        ) {
            Icon(
                imageVector = if (allExpanded) Icons.Outlined.UnfoldLess else Icons.Outlined.UnfoldMore,
                contentDescription = stringResource(
                    if (allExpanded) R.string.action_collapse_all else R.string.action_expand_all
                ),
                tint = if (eInkMode) eInkInk else colorScheme.onSurfaceVariant,
                modifier = Modifier.size(22.dp)
            )
        }
    }
}

/**
 * Compact rounded Publisher card (56dp height, 16dp corners, Material You surfaceVariant, text-only).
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
        shape = RoundedCornerShape(16.dp),
        color = if (eInkMode) eInkPaper else colorScheme.surfaceVariant,
        border = if (eInkMode) BorderStroke(1.dp, eInkInk) else null,
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .alpha(if (enabled) 1f else 0.38f)
            .testTag("library_publisher_header_$sectionKey")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = if (eInkMode) eInkInk else colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = "$count",
                style = MaterialTheme.typography.labelLarge,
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
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun LibraryGuideSubHeaderRow(
    title: String,
    count: Int,
    isExpanded: Boolean,
    eInkMode: Boolean,
    sectionKey: String,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    selectionMode: Boolean = false,
    isSelected: Boolean = false,
    onLongClick: (() -> Unit)? = null
) {
    val colorScheme = MaterialTheme.colorScheme
    val haptics = LocalHapticFeedback.current
    val isDark = colorScheme.background.luminance() < 0.5f
    val eInkPaper = if (isDark) Color.Black else Color.White
    val eInkInk = if (isDark) Color.White else Color.Black
    val rowShape = RoundedCornerShape(10.dp)

    val containerColor = when {
        isSelected && eInkMode -> eInkInk.copy(alpha = 0.14f)
        isSelected -> colorScheme.primaryContainer.copy(alpha = 0.55f)
        eInkMode -> eInkPaper
        else -> colorScheme.surfaceContainerLow
    }
    val borderStroke = BorderStroke(
        width = if (isSelected) 2.dp else 1.dp,
        color = when {
            isSelected && eInkMode -> eInkInk
            isSelected -> colorScheme.primary
            eInkMode -> eInkInk
            else -> colorScheme.outlineVariant.copy(alpha = 0.8f)
        }
    )

    Surface(
        shape = rowShape,
        color = containerColor,
        border = borderStroke,
        modifier = modifier
            .fillMaxWidth()
            .padding(start = 10.dp)
            .heightIn(min = 48.dp)
            .alpha(if (enabled) 1f else 0.38f)
            .clip(rowShape)
            .combinedClickable(
                enabled = enabled,
                onClick = onToggle,
                onLongClick = onLongClick?.let { handler ->
                    {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        handler()
                    }
                }
            )
            .testTag("library_guide_header_$sectionKey")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (selectionMode) {
                Surface(
                    shape = CircleShape,
                    color = when {
                        isSelected && eInkMode -> eInkInk
                        isSelected -> colorScheme.primary
                        else -> Color.Transparent
                    },
                    border = BorderStroke(
                        width = 1.5.dp,
                        color = if (eInkMode) eInkInk else colorScheme.primary
                    ),
                    modifier = Modifier.size(20.dp)
                ) {
                    if (isSelected) {
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Check,
                                contentDescription = stringResource(R.string.cd_selected),
                                tint = if (eInkMode) eInkPaper else colorScheme.onPrimary,
                                modifier = Modifier.size(13.dp)
                            )
                        }
                    }
                }
            } else {
                Icon(
                    imageVector = Icons.Outlined.MenuBook,
                    contentDescription = null,
                    tint = if (eInkMode) eInkInk else colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
            }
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
    enabled: Boolean = true,
    linkedCoverUrl: String? = null
) {
    val context = LocalContext.current
    val resolvedMetadataCoverUrl = resolveLinkedMetadataCoverUrl(
        book = book,
        linkedCoverUrl = linkedCoverUrl ?: LocalLinkedCoverUrls.current[book.documentUri]
    )
    var remoteLoadError by remember(resolvedMetadataCoverUrl) { mutableStateOf(false) }
    val showRemoteCover = resolvedMetadataCoverUrl != null && !remoteLoadError

    LaunchedEffect(book.documentUri, book.coverPath, showRemoteCover) {
        if (!showRemoteCover && (book.coverPath.isNullOrBlank() || !File(book.coverPath).exists())) {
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
                if (showRemoteCover && resolvedMetadataCoverUrl != null) {
                    val remoteRequest = remember(context, resolvedMetadataCoverUrl) {
                        ImageRequest.Builder(context)
                            .data(resolvedMetadataCoverUrl)
                            .precision(Precision.INEXACT)
                            .allowRgb565(true)
                            .crossfade(false)
                            .build()
                    }
                    AsyncImage(
                        model = remoteRequest,
                        contentDescription = stringResource(R.string.cd_cover_for, book.title),
                        contentScale = ContentScale.Crop,
                        onError = { remoteLoadError = true },
                        modifier = Modifier.fillMaxSize()
                    )
                } else if (coverFile != null && coverFile.exists()) {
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
    enabled: Boolean = true,
    linkedCoverUrl: String? = null
) {
    val context = LocalContext.current
    val resolvedMetadataCoverUrl = resolveLinkedMetadataCoverUrl(
        book = series.coverBook,
        linkedCoverUrl = linkedCoverUrl ?: LocalLinkedCoverUrls.current[series.coverBook.documentUri]
    )
    var remoteLoadError by remember(resolvedMetadataCoverUrl) { mutableStateOf(false) }
    val showRemoteCover = resolvedMetadataCoverUrl != null && !remoteLoadError

    LaunchedEffect(series.coverBook.documentUri, series.coverBook.coverPath, showRemoteCover) {
        if (!showRemoteCover && (series.coverBook.coverPath.isNullOrBlank() || !File(series.coverBook.coverPath).exists())) {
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
                if (showRemoteCover && resolvedMetadataCoverUrl != null) {
                    val remoteRequest = remember(context, resolvedMetadataCoverUrl) {
                        ImageRequest.Builder(context)
                            .data(resolvedMetadataCoverUrl)
                            .precision(Precision.INEXACT)
                            .allowRgb565(true)
                            .crossfade(false)
                            .build()
                    }
                    AsyncImage(
                        model = remoteRequest,
                        contentDescription = stringResource(R.string.cd_cover_for, series.displayName),
                        contentScale = ContentScale.Crop,
                        onError = { remoteLoadError = true },
                        modifier = Modifier.fillMaxSize()
                    )
                } else if (coverFile != null && coverFile.exists()) {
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
