package com.example.ui.collection

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.UnfoldLess
import androidx.compose.material.icons.outlined.UnfoldMore
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.CollectionComicEntity
import com.example.model.CollectionFormat
import com.example.model.CollectionReadFilter
import com.example.model.CollectionReadingFilter
import com.example.model.CollectionStatus
import com.example.ui.i18n.ProvideAppLocale

@Composable
fun CollectionScreen(
    state: CollectionUiState,
    onBack: (() -> Unit)? = null,
    onOpenExplore: () -> Unit = {},
    onOpenGuides: () -> Unit,
    onOpenSettings: (() -> Unit)? = null,
    onSearchQueryChange: (String) -> Unit,
    onReadFilterChange: (CollectionReadFilter) -> Unit,
    onReadingFilterChange: (CollectionReadingFilter) -> Unit,
    onTogglePublisherExpanded: (String) -> Unit,
    onToggleGroupExpanded: (String) -> Unit,
    onExpandAll: () -> Unit,
    onCollapseAll: () -> Unit,
    onOpenComicDetail: (CollectionComicEntity) -> Unit = {},
    onOpenComicEditor: (CollectionComicEntity) -> Unit,
    onCloseComicEditor: () -> Unit,
    onOpenAddDialog: () -> Unit,
    onCloseAddDialog: () -> Unit,
    onAddManualComic: (String, String, String, String, CollectionFormat, CollectionStatus, String?) -> Unit,
    onUpdateComic: (CollectionComicEntity, String, String, String, String, CollectionFormat, CollectionStatus, String?) -> Unit,
    onDeleteComic: (Long) -> Unit,
    onShowSnackbarMessage: ((String) -> Unit)? = null,
    bottomContentPadding: Dp = 112.dp,
    onClearStatus: () -> Unit
) {
    val snackbarHostState = remember { SnackbarHostState() }
    val colorScheme = MaterialTheme.colorScheme

    LaunchedEffect(state.statusMessage) {
        val msg = state.statusMessage
        if (msg != null) {
            if (onShowSnackbarMessage != null) {
                onShowSnackbarMessage(msg)
            } else {
                snackbarHostState.showSnackbar(msg)
            }
            onClearStatus()
        }
    }

    val bodyContent: @Composable (Modifier) -> Unit = { containerModifier ->
        Column(modifier = containerModifier.fillMaxSize()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(
                        start = if (onBack != null) 6.dp else 18.dp,
                        end = 8.dp,
                        top = 10.dp,
                        bottom = 6.dp
                    ),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (onBack != null) {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("collection_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                            contentDescription = stringResource(R.string.cd_back)
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.collection_tracking_title),
                        style = if (onBack != null) {
                            MaterialTheme.typography.titleLarge
                        } else {
                            MaterialTheme.typography.headlineSmall
                        },
                        fontWeight = FontWeight.Bold,
                        color = colorScheme.onBackground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = stringResource(R.string.collection_stats_summary, state.totalComicsCount, state.readComicsCount),
                        style = MaterialTheme.typography.labelSmall,
                        color = colorScheme.onSurfaceVariant
                    )
                }

                IconButton(
                    onClick = onOpenExplore,
                    modifier = Modifier.testTag("collection_open_explore_button")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Explore,
                        contentDescription = stringResource(R.string.tab_explore),
                        tint = colorScheme.onSurfaceVariant
                    )
                }
                IconButton(
                    onClick = onOpenGuides,
                    modifier = Modifier.testTag("collection_open_guides_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.MenuBook,
                        contentDescription = stringResource(R.string.cd_collection_open_guides),
                        tint = colorScheme.onSurfaceVariant
                    )
                }
                IconButton(
                    onClick = onOpenAddDialog,
                    modifier = Modifier.testTag("collection_add_comic_button")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Add,
                        contentDescription = stringResource(R.string.cd_collection_add_comic),
                        tint = colorScheme.primary
                    )
                }
                if (onOpenSettings != null) {
                    IconButton(
                        onClick = onOpenSettings,
                        modifier = Modifier.testTag("collection_open_settings_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Tune,
                            contentDescription = stringResource(R.string.cd_settings),
                            tint = colorScheme.primary
                        )
                    }
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp, vertical = 4.dp),
                contentAlignment = Alignment.Center
            ) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = colorScheme.surfaceVariant.copy(alpha = 0.55f),
                    border = BorderStroke(1.dp, colorScheme.outlineVariant),
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 420.dp)
                        .height(48.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(start = 12.dp, end = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Search,
                            contentDescription = null,
                            tint = colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                        Box(
                            modifier = Modifier.weight(1f),
                            contentAlignment = Alignment.CenterStart
                        ) {
                            if (state.searchQuery.isEmpty()) {
                                Text(
                                    text = stringResource(R.string.collection_search_placeholder_full),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            BasicTextField(
                                value = state.searchQuery,
                                onValueChange = onSearchQueryChange,
                                singleLine = true,
                                textStyle = MaterialTheme.typography.bodyMedium.copy(
                                    color = colorScheme.onSurface
                                ),
                                cursorBrush = SolidColor(colorScheme.primary),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("collection_search_input")
                            )
                        }
                        if (state.searchQuery.isNotEmpty()) {
                            IconButton(
                                onClick = { onSearchQueryChange("") },
                                modifier = Modifier.size(40.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Close,
                                    contentDescription = stringResource(R.string.cd_clear_search),
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }

            var filterMenuExpanded by remember { mutableStateOf(false) }
            val activeFilter = if (state.readingFilter == CollectionReadingFilter.ONLY_READING) {
                CollectionReadFilter.ONLY_READING
            } else {
                state.readFilter
            }
            val filterEyeIcon = when (activeFilter) {
                CollectionReadFilter.HIDE_READ,
                CollectionReadFilter.ONLY_READING -> Icons.Outlined.Visibility
                CollectionReadFilter.ONLY_READ,
                CollectionReadFilter.ALL -> Icons.Outlined.VisibilityOff
            }
            val allExpanded = remember(state.publisherTree) {
                state.publisherTree.isNotEmpty() &&
                    state.publisherTree.all { pub -> pub.isExpanded && pub.guideNodes.all { it.isExpanded } }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 8.dp, top = 4.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box {
                    FilterChip(
                        selected = false,
                        onClick = { filterMenuExpanded = true },
                        shape = CircleShape,
                        label = {
                            Text(
                                text = stringResource(activeFilter.labelRes),
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        leadingIcon = {
                            Icon(
                                imageVector = filterEyeIcon,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                        },
                        trailingIcon = {
                            Icon(
                                imageVector = Icons.Outlined.KeyboardArrowDown,
                                contentDescription = stringResource(R.string.cd_collection_change_filter),
                                modifier = Modifier.size(18.dp)
                            )
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            containerColor = Color.Transparent,
                            selectedContainerColor = Color.Transparent,
                            labelColor = colorScheme.onSurface,
                            iconColor = colorScheme.onSurfaceVariant
                        ),
                        border = FilterChipDefaults.filterChipBorder(
                            enabled = true,
                            selected = false,
                            borderColor = colorScheme.outlineVariant,
                            borderWidth = 1.dp
                        ),
                        modifier = Modifier.testTag("collection_filter_dropdown")
                    )
                    DropdownMenu(
                        expanded = filterMenuExpanded,
                        onDismissRequest = { filterMenuExpanded = false }
                    ) {
                        ProvideAppLocale {
                            CollectionReadFilter.entries.forEach { filter ->
                                val isSelected = activeFilter == filter
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            text = stringResource(filter.labelRes),
                                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal
                                        )
                                    },
                                    trailingIcon = if (isSelected) {
                                        {
                                            Icon(
                                                imageVector = Icons.Outlined.Check,
                                                contentDescription = null,
                                                tint = colorScheme.primary,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    } else null,
                                    onClick = {
                                        filterMenuExpanded = false
                                        onReadFilterChange(filter)
                                    },
                                    modifier = Modifier.testTag("collection_filter_${filter.name.lowercase()}")
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.weight(1f))

                IconButton(
                    onClick = { if (allExpanded) onCollapseAll() else onExpandAll() },
                    modifier = Modifier.testTag("collection_expand_collapse_toggle")
                ) {
                    Icon(
                        imageVector = if (allExpanded) Icons.Outlined.UnfoldLess else Icons.Outlined.UnfoldMore,
                        contentDescription = stringResource(
                            if (allExpanded) R.string.action_collapse_all else R.string.action_expand_all
                        ),
                        tint = colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }

            CollectionOverallProgressCard(
                readCount = state.readComicsCount,
                totalCount = state.totalComicsCount,
                progressFraction = state.overallProgressFraction,
                progressPercent = state.overallProgressPercent,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp)
            )

            if (state.publisherTree.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = when {
                            state.totalComicsCount == 0 ->
                                stringResource(R.string.collection_empty_tracker)
                            activeFilter == CollectionReadFilter.ONLY_READING && state.searchQuery.isBlank() ->
                                stringResource(R.string.collection_empty_only_reading)
                            activeFilter == CollectionReadFilter.HIDE_READ && state.readComicsCount == state.totalComicsCount ->
                                stringResource(R.string.collection_empty_all_read)
                            else -> stringResource(R.string.collection_empty_no_match)
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = colorScheme.onSurfaceVariant
                    )
                }
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(
                        start = 16.dp,
                        end = 16.dp,
                        top = 4.dp,
                        bottom = bottomContentPadding
                    ),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    state.publisherTree.forEach { publisherNode ->
                        item(key = "pub:${publisherNode.publisherKey}") {
                            CollectionPublisherHeaderCard(
                                publisherNode = publisherNode,
                                onToggleExpand = { onTogglePublisherExpanded(publisherNode.publisherKey) }
                            )
                        }

                        if (publisherNode.isExpanded) {
                            publisherNode.guideNodes.forEach { guideNode ->
                                item(key = "group:${guideNode.groupKey}") {
                                    CollectionGuideHeaderCard(
                                        guideNode = guideNode,
                                        onToggleExpand = { onToggleGroupExpanded(guideNode.groupKey) }
                                    )
                                }

                                if (guideNode.isExpanded) {
                                    items(
                                        items = guideNode.comics,
                                        key = { comic -> "comic:${guideNode.groupKey}:${comic.id}" }
                                    ) { comic ->
                                        CollectionComicRow(
                                            comic = comic,
                                            onClick = { onOpenComicDetail(comic) },
                                            onEditClick = { onOpenComicEditor(comic) }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (onShowSnackbarMessage == null) {
        Scaffold(
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            containerColor = colorScheme.background,
            snackbarHost = {
                SnackbarHost(
                    hostState = snackbarHostState,
                    modifier = Modifier.navigationBarsPadding()
                )
            }
        ) { innerPadding ->
            bodyContent(Modifier.padding(innerPadding))
        }
    } else {
        bodyContent(Modifier)
    }

    state.editingComic?.let { comic ->
        CollectionComicEditorSheet(
            existingComic = comic,
            onDismiss = onCloseComicEditor,
            onSave = { title, num, pub, series, fmt, status, customCover ->
                onUpdateComic(comic, title, num, pub, series, fmt, status, customCover)
            },
            onDelete = onDeleteComic
        )
    }

    if (state.showAddComicDialog) {
        CollectionComicEditorSheet(
            existingComic = null,
            onDismiss = onCloseAddDialog,
            onSave = { title, num, pub, series, fmt, status, customCover ->
                onAddManualComic(title, num, pub, series, fmt, status, customCover)
            }
        )
    }
}

@Composable
private fun CollectionOverallProgressCard(
    readCount: Int,
    totalCount: Int,
    progressFraction: Float,
    progressPercent: Int,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, colorScheme.outlineVariant.copy(alpha = 0.7f)),
        modifier = modifier.testTag("collection_overall_progress_card")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = stringResource(R.string.collection_overall_progress_title),
                    style = MaterialTheme.typography.labelLarge,
                    color = colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = stringResource(R.string.collection_overall_progress_read_pct, progressPercent),
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = stringResource(R.string.collection_overall_progress_chapters, readCount, totalCount),
                    style = MaterialTheme.typography.bodySmall,
                    color = colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(4.dp))
                LinearProgressIndicator(
                    progress = { progressFraction.coerceIn(0f, 1f) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(CircleShape),
                    color = colorScheme.primary,
                    trackColor = colorScheme.surfaceVariant,
                    drawStopIndicator = {},
                    gapSize = 0.dp
                )
            }

            Box(
                modifier = Modifier.size(84.dp),
                contentAlignment = Alignment.Center
            ) {
                val trackColor = colorScheme.surfaceVariant
                val arcColor = colorScheme.primary
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val strokePx = 7.dp.toPx()
                    val inset = strokePx / 2f
                    val arcSize = Size(size.width - strokePx, size.height - strokePx)
                    drawArc(
                        color = trackColor,
                        startAngle = 0f,
                        sweepAngle = 360f,
                        useCenter = false,
                        topLeft = Offset(inset, inset),
                        size = arcSize,
                        style = Stroke(width = strokePx, cap = StrokeCap.Round)
                    )
                    val sweep = 360f * progressFraction.coerceIn(0f, 1f)
                    if (sweep > 0f) {
                        drawArc(
                            color = arcColor,
                            startAngle = -90f,
                            sweepAngle = sweep,
                            useCenter = false,
                            topLeft = Offset(inset, inset),
                            size = arcSize,
                            style = Stroke(width = strokePx, cap = StrokeCap.Round)
                        )
                    }
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = "$progressPercent%",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = colorScheme.onSurface,
                        maxLines = 1
                    )
                    Text(
                        text = stringResource(R.string.collection_overall_progress_completed_short),
                        style = MaterialTheme.typography.labelSmall,
                        color = colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun CollectionPublisherHeaderCard(
    publisherNode: CollectionPublisherNode,
    onToggleExpand: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val displayPublisher = if (publisherNode.isNoPublisher) {
        stringResource(R.string.collection_no_publisher)
    } else {
        publisherNode.publisherName
    }
    val guideCount = publisherNode.guideNodes.size
    val guidesLabel = if (guideCount == 1) {
        stringResource(R.string.collection_guide_one)
    } else {
        stringResource(R.string.collection_guide_many, guideCount)
    }
    val issuesLabel = if (publisherNode.totalComicsCount == 1) {
        stringResource(R.string.collection_issue_one)
    } else {
        stringResource(R.string.collection_issue_many, publisherNode.totalComicsCount)
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("collection_publisher_card")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 64.dp)
                .clickable(onClick = onToggleExpand)
                .padding(start = 4.dp, end = 0.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = displayPublisher,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = stringResource(R.string.collection_publisher_summary_compact, guidesLabel, issuesLabel),
                    style = MaterialTheme.typography.bodySmall,
                    color = colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            IconButton(
                onClick = onToggleExpand,
                modifier = Modifier.testTag("collection_publisher_toggle_button")
            ) {
                Icon(
                    imageVector = if (publisherNode.isExpanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                    contentDescription = if (publisherNode.isExpanded) {
                        stringResource(R.string.cd_collapse_publisher, displayPublisher)
                    } else {
                        stringResource(R.string.cd_expand_publisher, displayPublisher)
                    },
                    tint = colorScheme.onSurfaceVariant
                )
            }
        }
        HorizontalDivider(
            thickness = 0.5.dp,
            color = colorScheme.outlineVariant.copy(alpha = 0.7f)
        )
    }
}

@Composable
private fun CollectionGuideHeaderCard(
    guideNode: CollectionGuideNode,
    onToggleExpand: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    Surface(
        onClick = onToggleExpand,
        shape = MaterialTheme.shapes.small,
        color = colorScheme.surface,
        border = BorderStroke(1.dp, colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 10.dp)
            .testTag("collection_guide_card")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = guideNode.groupName,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = colorScheme.primary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                val prefix = if (guideNode.isReadingGuide) {
                    stringResource(R.string.collection_reading_guide_label)
                } else {
                    stringResource(R.string.collection_no_guide_label)
                }
                val issuesLabel = if (guideNode.totalCount == 1) {
                    stringResource(R.string.collection_issue_one)
                } else {
                    stringResource(R.string.collection_issue_many, guideNode.totalCount)
                }
                Text(
                    text = stringResource(R.string.collection_publisher_summary, prefix, issuesLabel),
                    style = MaterialTheme.typography.labelSmall,
                    color = colorScheme.onSurfaceVariant
                )
            }
            IconButton(
                onClick = onToggleExpand,
                modifier = Modifier.testTag("collection_guide_toggle_button")
            ) {
                Icon(
                    imageVector = if (guideNode.isExpanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                    contentDescription = if (guideNode.isExpanded) {
                        stringResource(R.string.cd_collapse_guide_named, guideNode.groupName)
                    } else {
                        stringResource(R.string.cd_expand_guide_named, guideNode.groupName)
                    },
                    tint = colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun CollectionComicRow(
    comic: CollectionComicEntity,
    onClick: () -> Unit,
    onEditClick: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        shape = MaterialTheme.shapes.small,
        color = colorScheme.surface,
        border = BorderStroke(1.dp, colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 20.dp)
            .testTag("collection_comic_row")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 10.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            CollectionCoverThumbnail(
                coverUrl = comic.effectiveCoverUrl,
                title = comic.title,
                modifier = Modifier.size(width = 44.dp, height = 64.dp)
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (comic.issueNumber.isNotBlank()) {
                        Text(
                            text = "#${comic.issueNumber}",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = colorScheme.primary
                        )
                    }
                    Text(
                        text = stringResource(comic.formatEnum().labelRes),
                        style = MaterialTheme.typography.labelSmall,
                        color = colorScheme.onSurfaceVariant
                    )
                }
                Text(
                    text = comic.title,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            CollectionStatusBadge(status = comic.statusEnum())
            IconButton(
                onClick = onEditClick,
                modifier = Modifier.testTag("collection_comic_edit_button")
            ) {
                Icon(
                    imageVector = Icons.Outlined.Edit,
                    contentDescription = stringResource(R.string.cd_edit_item, comic.title),
                    tint = colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
