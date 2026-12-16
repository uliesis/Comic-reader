package com.example.ui.guides

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ArrowDownward
import androidx.compose.material.icons.outlined.ArrowUpward
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.CollectionsBookmark
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.UnfoldLess
import androidx.compose.material.icons.outlined.UnfoldMore
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material.icons.outlined.WarningAmber
import com.example.ui.i18n.LocalizedAlertDialog as AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.CollectionComicEntity
import com.example.data.local.ReadingGuideEntity
import com.example.data.local.ReadingGuideStepEntity
import com.example.model.CollectionFormat
import com.example.model.CollectionStatus
import com.example.model.GuideStepsFilter
import com.example.ui.collection.CollectionComicEditorSheet
import com.example.ui.collection.CollectionCoverThumbnail
import com.example.ui.dialogs.RelinkMissingFileDialog
import com.example.ui.i18n.LocalAppLanguage
import com.example.ui.i18n.ProvideAppLocale
import java.text.DateFormat
import java.util.Date

@Composable
fun ReadingGuidesScreen(
    state: ReadingGuidesUiState,
    onBack: () -> Unit,
    onOpenCollection: () -> Unit,
    onStepsFilterChange: (GuideStepsFilter) -> Unit,
    onTogglePublisherExpanded: (String) -> Unit,
    onToggleGuideExpanded: (Long) -> Unit,
    onExpandAll: () -> Unit,
    onCollapseAll: () -> Unit,
    onToggleShowReadStepsForGuide: (Long) -> Unit,
    onToggleStepRead: (ReadingGuideStepEntity) -> Unit,
    onToggleStepReading: (ReadingGuideStepEntity) -> Unit,
    onMoveStepUp: (Long, Long) -> Unit,
    onMoveStepDown: (Long, Long) -> Unit,
    onOpenStepDetail: (ReadingGuideStepEntity) -> Unit = {},
    onOpenStepEditor: (ReadingGuideStepEntity) -> Unit,
    onCloseComicEditor: () -> Unit,
    onSaveEditedComic: (CollectionComicEntity, String, String, String, String, CollectionFormat, CollectionStatus, String?) -> Unit,
    onDeleteEditedComic: (Long) -> Unit,
    onOpenCreateGuideDialog: () -> Unit,
    onCloseCreateGuideDialog: () -> Unit,
    onCreateManualGuide: (String, String, String) -> Unit,
    onOpenRenameGuideDialog: (ReadingGuideEntity) -> Unit = {},
    onCloseRenameGuideDialog: () -> Unit = {},
    onRenameGuide: (Long, String) -> Unit = { _, _ -> },
    onOpenRenamePublisherDialog: (ReadingGuidePublisherNode) -> Unit = {},
    onCloseRenamePublisherDialog: () -> Unit = {},
    onRenamePublisher: (RenamingPublisherTarget, String) -> Unit = { _, _ -> },
    onOpenAddStepDialog: (ReadingGuideEntity) -> Unit,
    onCloseAddStepDialog: () -> Unit,
    onAddStepToGuide: (ReadingGuideEntity, String, String, CollectionComicEntity?) -> Unit,
    onOpenRelinkStepDialog: (ReadingGuideStepEntity) -> Unit = {},
    onCloseRelinkStepDialog: () -> Unit = {},
    onConfirmRelinkStep: (Long, String) -> Unit = { _, _ -> },
    onDeleteGuide: (Long) -> Unit,
    onDeleteStep: (Long) -> Unit,
    onClearStatus: () -> Unit
) {
    val snackbarHostState = remember { SnackbarHostState() }
    val colorScheme = MaterialTheme.colorScheme
    var guidePendingDelete by remember { mutableStateOf<ReadingGuideEntity?>(null) }

    LaunchedEffect(state.statusMessage) {
        val msg = state.statusMessage
        if (msg != null) {
            snackbarHostState.showSnackbar(msg)
            onClearStatus()
        }
    }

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
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(start = 6.dp, end = 8.dp, top = 8.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.testTag("guides_back_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                        contentDescription = stringResource(R.string.cd_back)
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.guides_screen_title),
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = stringResource(R.string.guides_header_summary, state.totalGuidesCount, state.completedGuidesCount),
                        style = MaterialTheme.typography.labelSmall,
                        color = colorScheme.onSurfaceVariant
                    )
                }
                IconButton(
                    onClick = onOpenCreateGuideDialog,
                    modifier = Modifier.testTag("guides_new_guide_button")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Add,
                        contentDescription = stringResource(R.string.guides_action_new_guide),
                        tint = colorScheme.primary
                    )
                }
            }

            var filterMenuExpanded by remember { mutableStateOf(false) }
            val filterEyeIcon = when (state.stepsFilter) {
                GuideStepsFilter.UNREAD -> Icons.Outlined.Visibility
                GuideStepsFilter.READ,
                GuideStepsFilter.ALL -> Icons.Outlined.VisibilityOff
            }
            val allExpanded = remember(state.publisherTree) {
                state.publisherTree.isNotEmpty() &&
                    state.publisherTree.all { pub -> pub.isExpanded && pub.guides.all { it.isExpanded } }
            }

            // Single filter pill chip dropdown + stateful expand/collapse toggle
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
                                text = stringResource(state.stepsFilter.labelRes),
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
                                contentDescription = stringResource(R.string.cd_guides_change_filter),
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
                        modifier = Modifier.testTag("guides_filter_dropdown")
                    )

                    DropdownMenu(
                        expanded = filterMenuExpanded,
                        onDismissRequest = { filterMenuExpanded = false }
                    ) {
                        ProvideAppLocale {
                            GuideStepsFilter.entries.forEach { sf ->
                                val selected = state.stepsFilter == sf
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            text = stringResource(sf.labelRes),
                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal
                                        )
                                    },
                                    trailingIcon = if (selected) {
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
                                        onStepsFilterChange(sf)
                                    },
                                    modifier = Modifier.testTag("guides_steps_filter_${sf.name.lowercase()}")
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.weight(1f))

                IconButton(
                    onClick = { if (allExpanded) onCollapseAll() else onExpandAll() },
                    modifier = Modifier.testTag("guides_expand_collapse_toggle")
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

            GuidesStepsProgressBar(
                completedSteps = state.completedStepsCount,
                totalSteps = state.totalStepsCount,
                progressFraction = state.stepsProgressFraction,
                progressPercent = state.stepsProgressPercent,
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
                            state.totalGuidesCount == 0 ->
                                stringResource(R.string.guides_empty_body_full)
                            state.stepsFilter == GuideStepsFilter.UNREAD && state.completedGuidesCount > 0 ->
                                stringResource(R.string.guides_empty_all_completed)
                            else -> stringResource(R.string.guides_empty_filtered)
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
                        bottom = 32.dp
                    ),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    state.publisherTree.forEach { pubNode ->
                        item(key = "gpub:${pubNode.publisherKey}") {
                            val displayPublisher = if (pubNode.isNoPublisher) {
                                stringResource(R.string.collection_no_publisher)
                            } else {
                                pubNode.publisherName
                            }
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("guides_publisher_card")
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 56.dp)
                                        .clickable { onTogglePublisherExpanded(pubNode.publisherKey) }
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
                                            text = if (pubNode.guides.size == 1) {
                                                stringResource(R.string.collection_guide_one)
                                            } else {
                                                stringResource(R.string.collection_guide_many, pubNode.guides.size)
                                            },
                                            style = MaterialTheme.typography.bodySmall,
                                            color = colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    IconButton(
                                        onClick = { onOpenRenamePublisherDialog(pubNode) },
                                        modifier = Modifier.testTag("publisher_rename_button")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.Edit,
                                            contentDescription = stringResource(R.string.cd_rename_publisher),
                                            tint = colorScheme.onSurfaceVariant
                                        )
                                    }
                                    IconButton(
                                        onClick = { onTogglePublisherExpanded(pubNode.publisherKey) },
                                        modifier = Modifier.testTag("guides_publisher_toggle_button")
                                    ) {
                                        Icon(
                                            imageVector = if (pubNode.isExpanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                                            contentDescription = if (pubNode.isExpanded) {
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

                        if (pubNode.isExpanded) {
                            pubNode.guides.forEach { guideNode ->
                            item(key = "guide:${guideNode.guide.id}") {
                                GuideHeaderCard(
                                    node = guideNode,
                                    onToggleExpand = { onToggleGuideExpanded(guideNode.guide.id) },
                                    onAddStep = { onOpenAddStepDialog(guideNode.guide) },
                                    onRenameGuide = { onOpenRenameGuideDialog(guideNode.guide) },
                                    onDeleteGuide = { guidePendingDelete = guideNode.guide }
                                )
                            }

                            if (guideNode.isExpanded) {
                                if (guideNode.readStepsCount > 0 && state.stepsFilter == GuideStepsFilter.UNREAD) {
                                    item(key = "guide_read_toggle:${guideNode.guide.id}") {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(start = 12.dp),
                                            horizontalArrangement = Arrangement.Start
                                        ) {
                                            TextButton(
                                                onClick = { onToggleShowReadStepsForGuide(guideNode.guide.id) },
                                                modifier = Modifier.testTag("guide_toggle_read_steps_button")
                                            ) {
                                                Text(
                                                    text = if (guideNode.showingReadStepsForGuide) {
                                                        stringResource(R.string.guides_hide_read_steps_count, guideNode.readStepsCount)
                                                    } else {
                                                        stringResource(R.string.guides_show_read_steps_count, guideNode.readStepsCount)
                                                    }
                                                )
                                            }
                                        }
                                    }
                                }

                                if (guideNode.visibleSteps.isEmpty()) {
                                    item(key = "guide_empty:${guideNode.guide.id}") {
                                        Text(
                                            text = stringResource(
                                                if (guideNode.totalSteps == 0) {
                                                    R.string.guides_empty_guide_steps
                                                } else {
                                                    R.string.guides_no_unread_steps
                                                }
                                            ),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = colorScheme.onSurfaceVariant,
                                            modifier = Modifier.padding(start = 16.dp, bottom = 4.dp)
                                        )
                                    }
                                } else {
                                    val canReorder = guideNode.allSteps.size > 1 &&
                                        guideNode.visibleSteps.size == guideNode.allSteps.size
                                    itemsIndexed(
                                        items = guideNode.visibleSteps,
                                        key = { _, step -> "step:${step.id}" }
                                    ) { index, step ->
                                        val isFirstInAll = guideNode.allSteps.firstOrNull()?.id == step.id
                                        val isLastInAll = guideNode.allSteps.lastOrNull()?.id == step.id
                                        GuideStepRow(
                                            step = step,
                                            canMoveUp = !isFirstInAll && (canReorder || guideNode.allSteps.size > 1),
                                            canMoveDown = !isLastInAll && (canReorder || guideNode.allSteps.size > 1),
                                            onToggleRead = { onToggleStepRead(step) },
                                            onToggleReading = { onToggleStepReading(step) },
                                            onMoveUp = { onMoveStepUp(guideNode.guide.id, step.id) },
                                            onMoveDown = { onMoveStepDown(guideNode.guide.id, step.id) },
                                            onOpenDetail = { onOpenStepDetail(step) },
                                            onOpenEditor = { onOpenStepEditor(step) },
                                            onOpenRelink = { onOpenRelinkStepDialog(step) },
                                            onDeleteStep = { onDeleteStep(step.id) }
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
    }

    state.editingComic?.let { comic ->
        CollectionComicEditorSheet(
            existingComic = comic,
            onDismiss = onCloseComicEditor,
            onSave = { title, num, pub, series, fmt, status, customCover ->
                onSaveEditedComic(comic, title, num, pub, series, fmt, status, customCover)
            },
            onDelete = onDeleteEditedComic
        )
    }

    if (state.showCreateGuideDialog) {
        CreateManualGuideDialog(
            onDismiss = onCloseCreateGuideDialog,
            onConfirm = onCreateManualGuide
        )
    }

    state.renamingGuide?.let { guide ->
        RenameGuideDialog(
            guide = guide,
            onDismiss = onCloseRenameGuideDialog,
            onConfirm = { newName -> onRenameGuide(guide.id, newName) }
        )
    }

    state.renamingPublisher?.let { target ->
        RenamePublisherDialog(
            target = target,
            onDismiss = onCloseRenamePublisherDialog,
            onConfirm = { newName -> onRenamePublisher(target, newName) }
        )
    }

    state.addStepForGuide?.let { guide ->
        AddGuideStepDialog(
            guide = guide,
            availableComics = state.collectionComics,
            onDismiss = onCloseAddStepDialog,
            onAdd = { title, num, linkedComic ->
                onAddStepToGuide(guide, title, num, linkedComic)
            }
        )
    }

    state.relinkingStep?.let { step ->
        RelinkMissingFileDialog(
            stepTitle = step.title,
            availableBooks = state.availableLibraryBooks,
            onDismiss = onCloseRelinkStepDialog,
            onConfirmRelink = { docUri -> onConfirmRelinkStep(step.id, docUri) }
        )
    }

    guidePendingDelete?.let { guide ->
        AlertDialog(
            onDismissRequest = { guidePendingDelete = null },
            title = { Text(stringResource(R.string.guides_delete_title_short)) },
            text = { Text(stringResource(R.string.guides_delete_body_short, guide.name)) },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteGuide(guide.id)
                        guidePendingDelete = null
                    },
                    modifier = Modifier.testTag("confirm_delete_guide_button")
                ) {
                    Text(stringResource(R.string.action_delete))
                }
            },
            dismissButton = {
                TextButton(onClick = { guidePendingDelete = null }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }
}

@Composable
private fun GuidesStepsProgressBar(
    completedSteps: Int,
    totalSteps: Int,
    progressFraction: Float,
    progressPercent: Int,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, colorScheme.outlineVariant.copy(alpha = 0.7f)),
        modifier = modifier.testTag("guides_steps_progress_card")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = stringResource(R.string.guides_steps_completed_summary, completedSteps, totalSteps),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    color = colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = "$progressPercent%",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = colorScheme.primary,
                    maxLines = 1
                )
            }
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
    }
}

@Composable
private fun GuideHeaderCard(
    node: ReadingGuideNode,
    onToggleExpand: () -> Unit,
    onAddStep: () -> Unit,
    onRenameGuide: () -> Unit,
    onDeleteGuide: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    Surface(
        onClick = onToggleExpand,
        shape = MaterialTheme.shapes.medium,
        color = colorScheme.surface,
        border = BorderStroke(1.dp, colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 6.dp)
            .testTag("guide_header_card")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 4.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = node.guide.name,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (node.isCompleted) {
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = colorScheme.secondaryContainer,
                            border = BorderStroke(1.dp, colorScheme.outlineVariant),
                            modifier = Modifier.testTag("guide_completed_badge")
                        ) {
                            Text(
                                text = stringResource(R.string.guides_completed_badge),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = colorScheme.onSecondaryContainer,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                            )
                        }
                    }
                }
                IconButton(
                    onClick = onToggleExpand,
                    modifier = Modifier.testTag("guide_expand_toggle_button")
                ) {
                    Icon(
                        imageVector = if (node.isExpanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                        contentDescription = stringResource(if (node.isExpanded) R.string.cd_collapse_guide else R.string.cd_expand_guide)
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.guides_steps_read_progress, node.readStepsCount, node.totalSteps),
                    style = MaterialTheme.typography.labelSmall,
                    color = colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f)
                )
                IconButton(
                    onClick = onAddStep,
                    modifier = Modifier.testTag("guide_add_step_button")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Add,
                        contentDescription = stringResource(R.string.cd_add_step),
                        tint = colorScheme.primary
                    )
                }
                IconButton(
                    onClick = onRenameGuide,
                    modifier = Modifier.testTag("guide_rename_button")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Edit,
                        contentDescription = stringResource(R.string.cd_rename_guide),
                        tint = colorScheme.onSurfaceVariant
                    )
                }
                IconButton(
                    onClick = onDeleteGuide,
                    modifier = Modifier.testTag("guide_delete_button")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.DeleteOutline,
                        contentDescription = stringResource(R.string.cd_delete_guide),
                        tint = colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun GuideStepRow(
    step: ReadingGuideStepEntity,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onToggleRead: () -> Unit,
    onToggleReading: () -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onOpenDetail: () -> Unit,
    onOpenEditor: () -> Unit,
    onOpenRelink: () -> Unit,
    onDeleteStep: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val appLanguage = LocalAppLanguage.current
    val dateFormatter = remember(appLanguage) { DateFormat.getDateInstance(DateFormat.MEDIUM, appLanguage.locale) }

    Surface(
        shape = MaterialTheme.shapes.small,
        color = colorScheme.surfaceVariant,
        border = BorderStroke(1.dp, colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 14.dp)
            .testTag("guide_step_row")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Checkbox(
                    checked = step.isRead,
                    onCheckedChange = { onToggleRead() },
                    modifier = Modifier.testTag("guide_step_read_checkbox")
                )
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(4.dp))
                        .clickable(onClick = onOpenDetail)
                ) {
                    CollectionCoverThumbnail(
                        coverUrl = step.coverUrl,
                        title = step.title,
                        modifier = Modifier.size(width = 40.dp, height = 58.dp)
                    )
                }
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(6.dp))
                        .clickable(onClick = onOpenDetail)
                        .padding(vertical = 4.dp)
                        .testTag("guide_step_title_button"),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (step.issueNumber.isNotBlank()) {
                            Text(
                                text = "#${step.issueNumber}",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = colorScheme.primary
                            )
                        }
                        if (step.isReading) {
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = colorScheme.primaryContainer,
                                border = BorderStroke(1.dp, colorScheme.primary),
                                modifier = Modifier.testTag("guide_step_reading_badge")
                            ) {
                                Text(
                                    text = stringResource(R.string.collection_status_reading),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = colorScheme.onPrimaryContainer,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }
                    Text(
                        text = step.title,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        textDecoration = if (step.isRead) TextDecoration.LineThrough else null,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (step.pageCount > 0) {
                        val shownPage = (step.currentPage + 1).coerceIn(1, step.pageCount)
                        val progress = (shownPage.toFloat() / step.pageCount.toFloat()).coerceIn(0f, 1f)
                        Text(
                            text = stringResource(R.string.guides_step_page_progress, shownPage, step.pageCount),
                            style = MaterialTheme.typography.labelSmall,
                            color = colorScheme.onSurfaceVariant,
                            modifier = Modifier.testTag("guide_step_page_progress")
                        )
                        LinearProgressIndicator(
                            progress = { progress },
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 2.dp)
                                .clip(CircleShape),
                            color = colorScheme.primary,
                            trackColor = colorScheme.surface
                        )
                    }
                    step.finishedAt?.let { ts ->
                        Text(
                            text = stringResource(R.string.guides_step_finished, dateFormatter.format(Date(ts))),
                            style = MaterialTheme.typography.labelSmall,
                            color = colorScheme.onSurfaceVariant,
                            modifier = Modifier.testTag("guide_step_finished_date")
                        )
                    }
                }
            }

            if (step.linkedFileMissing) {
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = colorScheme.errorContainer,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("guide_step_missing_file_banner")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.WarningAmber,
                                contentDescription = null,
                                tint = colorScheme.onErrorContainer,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = stringResource(R.string.guides_step_file_missing),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = colorScheme.onErrorContainer
                            )
                        }
                        TextButton(
                            onClick = onOpenRelink,
                            modifier = Modifier.testTag("guide_step_relink_button")
                        ) {
                            Text(
                                text = stringResource(R.string.guides_step_relink),
                                color = colorScheme.onErrorContainer,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(
                    onClick = onToggleReading,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("guide_step_reading_toggle_button")
                ) {
                    Text(
                        text = stringResource(
                            if (step.isReading) R.string.guides_step_stop_reading else R.string.guides_step_mark_reading
                        ),
                        style = MaterialTheme.typography.labelMedium
                    )
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = onOpenEditor,
                        modifier = Modifier.testTag("guide_step_edit_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Edit,
                            contentDescription = stringResource(R.string.cd_edit_step),
                            tint = colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(
                        onClick = onMoveUp,
                        enabled = canMoveUp,
                        modifier = Modifier.testTag("guide_step_move_up_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.ArrowUpward,
                            contentDescription = stringResource(R.string.cd_move_step_up)
                        )
                    }
                    IconButton(
                        onClick = onMoveDown,
                        enabled = canMoveDown,
                        modifier = Modifier.testTag("guide_step_move_down_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.ArrowDownward,
                            contentDescription = stringResource(R.string.cd_move_step_down)
                        )
                    }
                    IconButton(
                        onClick = onDeleteStep,
                        modifier = Modifier.testTag("guide_step_delete_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.DeleteOutline,
                            contentDescription = stringResource(R.string.cd_delete_step),
                            tint = colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CreateManualGuideDialog(
    onDismiss: () -> Unit,
    onConfirm: (name: String, publisher: String, seriesName: String) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var publisher by remember { mutableStateOf("") }
    var seriesName by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { ProvideAppLocale { Text(stringResource(R.string.guides_create_dialog_title)) } },
        text = {
            ProvideAppLocale {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text(stringResource(R.string.guides_create_name_plain)) },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("new_guide_name_input")
                    )
                    OutlinedTextField(
                        value = publisher,
                        onValueChange = { publisher = it },
                        label = { Text(stringResource(R.string.guides_create_publisher_label)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = seriesName,
                        onValueChange = { seriesName = it },
                        label = { Text(stringResource(R.string.guides_create_series_label)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        },
        confirmButton = {
            ProvideAppLocale {
                Button(
                    onClick = { onConfirm(name.trim(), publisher.trim(), seriesName.trim()) },
                    enabled = name.trim().isNotEmpty(),
                    modifier = Modifier.testTag("confirm_new_guide_button")
                ) {
                    Text(stringResource(R.string.action_create))
                }
            }
        },
        dismissButton = {
            ProvideAppLocale {
                TextButton(onClick = onDismiss) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        }
    )
}

@Composable
private fun RenameGuideDialog(
    guide: ReadingGuideEntity,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var name by remember(guide.id) { mutableStateOf(guide.name) }
    var showEmptyError by remember(guide.id) { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { ProvideAppLocale { Text(stringResource(R.string.guides_rename_dialog_title)) } },
        text = {
            ProvideAppLocale {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = {
                            name = it
                            if (it.trim().isNotEmpty()) {
                                showEmptyError = false
                            }
                        },
                        label = { Text(stringResource(R.string.guides_create_name_plain)) },
                        isError = showEmptyError,
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("rename_guide_name_input")
                    )
                    if (showEmptyError) {
                        Text(
                            text = stringResource(R.string.guides_rename_empty_error),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.testTag("rename_guide_empty_error")
                        )
                    }
                }
            }
        },
        confirmButton = {
            ProvideAppLocale {
                Button(
                    onClick = {
                        val trimmed = name.trim()
                        if (trimmed.isEmpty()) {
                            showEmptyError = true
                        } else {
                            onConfirm(trimmed)
                        }
                    },
                    modifier = Modifier.testTag("confirm_rename_guide_button")
                ) {
                    Text(stringResource(R.string.action_save))
                }
            }
        },
        dismissButton = {
            ProvideAppLocale {
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.testTag("cancel_rename_guide_button")
                ) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        }
    )
}

@Composable
private fun RenamePublisherDialog(
    target: RenamingPublisherTarget,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var name by remember(target.publisherKey, target.currentName) { mutableStateOf(target.currentName) }
    var showEmptyError by remember(target.publisherKey) { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { ProvideAppLocale { Text(stringResource(R.string.guides_rename_publisher_dialog_title)) } },
        text = {
            ProvideAppLocale {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = {
                            name = it
                            if (it.trim().isNotEmpty()) {
                                showEmptyError = false
                            }
                        },
                        label = { Text(stringResource(R.string.guides_rename_publisher_label)) },
                        placeholder = if (target.isNoPublisher) {
                            { Text(stringResource(R.string.collection_no_publisher)) }
                        } else {
                            null
                        },
                        isError = showEmptyError,
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("rename_publisher_name_input")
                    )
                    if (showEmptyError) {
                        Text(
                            text = stringResource(R.string.guides_rename_publisher_empty_error),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.testTag("rename_publisher_empty_error")
                        )
                    }
                }
            }
        },
        confirmButton = {
            ProvideAppLocale {
                Button(
                    onClick = {
                        val trimmed = name.trim()
                        if (trimmed.isEmpty()) {
                            showEmptyError = true
                        } else {
                            onConfirm(trimmed)
                        }
                    },
                    modifier = Modifier.testTag("confirm_rename_publisher_button")
                ) {
                    Text(stringResource(R.string.action_save))
                }
            }
        },
        dismissButton = {
            ProvideAppLocale {
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.testTag("cancel_rename_publisher_button")
                ) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        }
    )
}

@Composable
private fun AddGuideStepDialog(
    guide: ReadingGuideEntity,
    availableComics: List<CollectionComicEntity>,
    onDismiss: () -> Unit,
    onAdd: (title: String, issueNumber: String, linkedComic: CollectionComicEntity?) -> Unit
) {
    var title by remember { mutableStateOf("") }
    var issueNumber by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { ProvideAppLocale { Text(stringResource(R.string.guides_add_step_dialog_title, guide.name)) } },
        text = {
            ProvideAppLocale {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = title,
                        onValueChange = { title = it },
                        label = { Text(stringResource(R.string.guides_add_step_title_plain)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = issueNumber,
                        onValueChange = { issueNumber = it },
                        label = { Text(stringResource(R.string.guides_add_step_issue_label)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    if (availableComics.isNotEmpty()) {
                        HorizontalDivider()
                        Text(
                            text = stringResource(R.string.guides_add_step_pick_collection),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 180.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            itemsIndexed(availableComics.take(30), key = { _, c -> c.id }) { _, comic ->
                                Surface(
                                    onClick = { onAdd(comic.title, comic.issueNumber, comic) },
                                    shape = MaterialTheme.shapes.small,
                                    color = MaterialTheme.colorScheme.surfaceVariant,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = if (comic.issueNumber.isNotBlank()) {
                                            "${comic.seriesName} #${comic.issueNumber} — ${comic.title}"
                                        } else {
                                            comic.title
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            ProvideAppLocale {
                Button(
                    onClick = { onAdd(title.trim(), issueNumber.trim(), null) },
                    enabled = title.trim().isNotEmpty()
                ) {
                    Text(stringResource(R.string.action_add))
                }
            }
        },
        dismissButton = {
            ProvideAppLocale {
                TextButton(onClick = onDismiss) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        }
    )
}
