package com.example.ui.explore

import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.outlined.CollectionsBookmark
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Tune
import com.example.ui.i18n.LocalizedAlertDialog as AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.ReadingGuideEntity
import com.example.model.ExploreSource
import com.example.model.RemoteIssueItem
import com.example.model.RemoteSeriesSummary
import com.example.ui.collection.CollectionCoverThumbnail
import com.example.ui.dialogs.LinkMatchingPreviewDialog

@Composable
fun ExploreTabContent(
    state: ExploreUiState,
    onBack: (() -> Unit)? = null,
    onSourceChange: (ExploreSource) -> Unit,
    onQueryChange: (String) -> Unit,
    onSearch: () -> Unit,
    onOpenSeriesDetail: (RemoteSeriesSummary) -> Unit,
    onCloseSeriesDetail: () -> Unit,
    onToggleIssueChecked: (String) -> Unit,
    onSelectAll: () -> Unit,
    onDeselectAll: () -> Unit,
    onImportFullSeries: () -> Unit,
    onImportSelected: () -> Unit,
    onAnswerLinkPrompt: (Boolean) -> Unit = {},
    onSelectSeriesForMatching: (String) -> Unit = {},
    onConfirmImportWithMatches: (Map<String, String>, Boolean) -> Unit = { _, _ -> },
    onProceedToGuideChoice: (Map<String, String>) -> Unit = {},
    onDismissAskLinkPrompt: () -> Unit = {},
    onDismissPickSeriesPrompt: () -> Unit = {},
    onDismissMatchingPreview: () -> Unit = {},
    onConfirmCreateGuide: (Boolean) -> Unit = {},
    onConfirmGuideOption: (GuideImportOption) -> Unit = { opt ->
        when (opt) {
            GuideImportOption.CreateNew -> onConfirmCreateGuide(true)
            GuideImportOption.None -> onConfirmCreateGuide(false)
            is GuideImportOption.AddToExisting -> {}
        }
    },
    onDismissGuidePrompt: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenCollection: () -> Unit,
    onOpenGuides: () -> Unit,
    onShowSnackbarMessage: ((String) -> Unit)? = null,
    onClearStatusMessage: () -> Unit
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
            onClearStatusMessage()
        }
    }

    val content: @Composable (Modifier) -> Unit = { containerModifier ->
        val selectedSeries = state.selectedSeries
        if (selectedSeries != null) {
            BackHandler {
                onCloseSeriesDetail()
            }
            Box(modifier = containerModifier.fillMaxSize()) {
                ExploreSeriesDetailContent(
                    series = selectedSeries,
                    state = state,
                    onBack = onCloseSeriesDetail,
                    onToggleIssueChecked = onToggleIssueChecked,
                    onSelectAll = onSelectAll,
                    onDeselectAll = onDeselectAll,
                    onImportFullSeries = onImportFullSeries,
                    onImportSelected = onImportSelected,
                    onAnswerLinkPrompt = onAnswerLinkPrompt,
                    onSelectSeriesForMatching = onSelectSeriesForMatching,
                    onProceedToGuideChoice = onProceedToGuideChoice,
                    onDismissAskLinkPrompt = onDismissAskLinkPrompt,
                    onDismissPickSeriesPrompt = onDismissPickSeriesPrompt,
                    onDismissMatchingPreview = onDismissMatchingPreview,
                    onConfirmGuideOption = onConfirmGuideOption,
                    onDismissGuidePrompt = onDismissGuidePrompt
                )
            }
        } else {
            val isComicVineBlocked = state.selectedSource == ExploreSource.COMIC_VINE && !state.hasComicVineKey

            Column(modifier = containerModifier.fillMaxSize()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(
                            start = if (onBack != null) 6.dp else 18.dp,
                            end = 12.dp,
                            top = 10.dp,
                            bottom = 6.dp
                        ),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (onBack != null) {
                            IconButton(
                                onClick = onBack,
                                modifier = Modifier.testTag("explore_back_button")
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                                    contentDescription = stringResource(R.string.cd_back)
                                )
                            }
                        }
                        Text(
                            text = stringResource(R.string.explore_title),
                            style = if (onBack != null) {
                                MaterialTheme.typography.headlineSmall
                            } else {
                                MaterialTheme.typography.displaySmall
                            },
                            fontWeight = FontWeight.Bold,
                            color = colorScheme.onBackground,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        IconButton(
                            onClick = onOpenSettings,
                            modifier = Modifier.testTag("explore_open_settings_button")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Tune,
                                contentDescription = stringResource(R.string.cd_settings),
                                tint = colorScheme.primary
                            )
                        }
                    }
                }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = stringResource(R.string.explore_what_looking_for),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = colorScheme.onSurface
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ExploreSource.entries.forEach { src ->
                    val selected = state.selectedSource == src
                    Surface(
                        onClick = { onSourceChange(src) },
                        shape = RoundedCornerShape(12.dp),
                        color = if (selected) colorScheme.primaryContainer else colorScheme.surfaceVariant,
                        border = BorderStroke(
                            width = if (selected) 1.5.dp else 1.dp,
                            color = if (selected) colorScheme.primary else colorScheme.outlineVariant
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("explore_source_${src.name.lowercase()}")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = stringResource(src.labelRes),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                color = if (selected) colorScheme.onPrimaryContainer else colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            if (isComicVineBlocked) {
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = colorScheme.surfaceVariant,
                    border = BorderStroke(1.dp, colorScheme.outlineVariant),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("comic_vine_missing_key_banner")
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Key,
                                contentDescription = null,
                                tint = colorScheme.primary,
                                modifier = Modifier.size(20.dp)
                            )
                            Text(
                                text = stringResource(R.string.comic_vine_missing_key_message),
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                                color = colorScheme.onSurface
                            )
                        }
                        OutlinedButton(
                            onClick = onOpenSettings,
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("explore_go_to_settings_button")
                        ) {
                            Text(stringResource(R.string.update_permission_go_settings))
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = state.searchQuery,
                    onValueChange = onQueryChange,
                    enabled = !isComicVineBlocked,
                    placeholder = {
                        Text(
                            stringResource(
                                if (state.selectedSource == ExploreSource.COMIC_VINE) {
                                    R.string.explore_search_comic_vine_placeholder
                                } else {
                                    R.string.explore_search_manga_updates_placeholder
                                }
                            )
                        )
                    },
                    leadingIcon = {
                        Icon(Icons.Outlined.Search, contentDescription = null)
                    },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { onSearch() }),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("explore_search_input")
                )
                Button(
                    onClick = onSearch,
                    enabled = !isComicVineBlocked && state.searchQuery.trim().isNotEmpty() && !state.isSearching,
                    modifier = Modifier
                        .heightIn(min = 52.dp)
                        .testTag("explore_search_button")
                ) {
                    Text(stringResource(R.string.action_search))
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        when {
            state.isSearching -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator()
                }
            }
            !state.searchError.isNullOrBlank() -> {
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = colorScheme.errorContainer,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                ) {
                    Text(
                        text = state.searchError,
                        style = MaterialTheme.typography.bodyMedium,
                        color = colorScheme.onErrorContainer,
                        modifier = Modifier.padding(16.dp)
                    )
                }
            }
            state.hasSearched && state.searchResults.isEmpty() -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = stringResource(R.string.explore_no_results, state.searchQuery.trim()),
                        style = MaterialTheme.typography.bodyMedium,
                        color = colorScheme.onSurfaceVariant
                    )
                }
            }
            else -> {
                LazyColumn(
                    contentPadding = PaddingValues(
                        start = 16.dp,
                        end = 16.dp,
                        top = 4.dp,
                        bottom = 32.dp
                    ),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(
                        items = state.searchResults,
                        key = { "${it.source.name}:${it.externalId}" }
                    ) { series ->
                        ExploreSeriesResultCard(
                            series = series,
                            onClick = { onOpenSeriesDetail(series) }
                        )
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
            content(Modifier.padding(innerPadding))
        }
    } else {
        content(Modifier)
    }
}

@Composable
private fun ExploreSeriesResultCard(
    series: RemoteSeriesSummary,
    onClick: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        shape = MaterialTheme.shapes.medium,
        color = colorScheme.surfaceVariant,
        border = BorderStroke(1.dp, colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("explore_series_card")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            CollectionCoverThumbnail(
                coverUrl = series.coverUrl,
                title = series.title,
                modifier = Modifier.size(width = 60.dp, height = 88.dp)
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = series.title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                val metaParts = buildList {
                    if (series.publisher.isNotBlank()) add(series.publisher)
                    if (series.startYear.isNotBlank()) add(series.startYear)
                }
                if (metaParts.isNotEmpty()) {
                    Text(
                        text = metaParts.joinToString(" • "),
                        style = MaterialTheme.typography.bodySmall,
                        color = colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                val countText = if (series.issueCount > 0) {
                    stringResource(R.string.explore_issues_count, series.issueCount)
                } else {
                    stringResource(series.source.labelRes)
                }
                Text(
                    text = countText,
                    style = MaterialTheme.typography.labelMedium,
                    color = colorScheme.primary
                )
            }
        }
    }
}

@Composable
private fun ExploreSeriesDetailContent(
    series: RemoteSeriesSummary,
    state: ExploreUiState,
    onBack: () -> Unit,
    onToggleIssueChecked: (String) -> Unit,
    onSelectAll: () -> Unit,
    onDeselectAll: () -> Unit,
    onImportFullSeries: () -> Unit,
    onImportSelected: () -> Unit,
    onAnswerLinkPrompt: (Boolean) -> Unit,
    onSelectSeriesForMatching: (String) -> Unit,
    onProceedToGuideChoice: (Map<String, String>) -> Unit,
    onDismissAskLinkPrompt: () -> Unit,
    onDismissPickSeriesPrompt: () -> Unit,
    onDismissMatchingPreview: () -> Unit,
    onConfirmGuideOption: (GuideImportOption) -> Unit,
    onDismissGuidePrompt: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val selectedCount = state.selectedIssueIds.size

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(start = 6.dp, end = 14.dp, top = 8.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = onBack,
                modifier = Modifier.testTag("explore_detail_back_button")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                    contentDescription = stringResource(R.string.cd_back)
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = series.title,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                val issueCountLabel = if (series.issueCount > 0) {
                    stringResource(R.string.explore_issues_count, series.issueCount)
                } else null
                val subtitle = listOfNotNull(
                    series.publisher.takeIf { it.isNotBlank() },
                    series.startYear.takeIf { it.isNotBlank() },
                    issueCountLabel
                ).joinToString(" • ")
                if (subtitle.isNotBlank()) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.labelMedium,
                        color = colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        when {
            state.isLoadingDetail -> {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator()
                }
            }
            !state.detailError.isNullOrBlank() -> {
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = colorScheme.errorContainer,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp)
                ) {
                    Text(
                        text = state.detailError,
                        color = colorScheme.onErrorContainer,
                        modifier = Modifier.padding(16.dp)
                    )
                }
            }
            else -> {
                LazyColumn(
                    contentPadding = PaddingValues(
                        start = 16.dp,
                        end = 16.dp,
                        top = 6.dp,
                        bottom = 32.dp
                    ),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    item {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (state.hiddenExistingCount > 0) {
                                Surface(
                                    shape = MaterialTheme.shapes.small,
                                    color = colorScheme.secondaryContainer,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("hidden_existing_issues_notice")
                                ) {
                                    Text(
                                        text = if (state.hiddenExistingCount == 1) {
                                            stringResource(R.string.explore_hidden_existing_one)
                                        } else {
                                            stringResource(R.string.explore_hidden_existing_many, state.hiddenExistingCount)
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = colorScheme.onSecondaryContainer,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                                    )
                                }
                            }

                            if (state.remainingIssues.isNotEmpty()) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Button(
                                        onClick = onImportFullSeries,
                                        enabled = !state.isImporting,
                                        modifier = Modifier
                                            .weight(1f)
                                            .heightIn(min = 48.dp)
                                            .testTag("import_full_series_button")
                                    ) {
                                        Text(
                                            text = stringResource(R.string.explore_import_full_series_plain),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    OutlinedButton(
                                        onClick = onImportSelected,
                                        enabled = selectedCount > 0 && !state.isImporting,
                                        modifier = Modifier
                                            .weight(1f)
                                            .heightIn(min = 48.dp)
                                            .testTag("import_selected_issues_button")
                                    ) {
                                        Text(
                                            text = stringResource(R.string.explore_import_selected, selectedCount),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        TextButton(
                                            onClick = onSelectAll,
                                            modifier = Modifier.testTag("explore_select_all_button")
                                        ) {
                                            Text(stringResource(R.string.action_select_all))
                                        }
                                        TextButton(
                                            onClick = onDeselectAll,
                                            modifier = Modifier.testTag("explore_deselect_all_button")
                                        ) {
                                            Text(stringResource(R.string.action_deselect_all))
                                        }
                                    }
                                    Surface(
                                        shape = CircleShape,
                                        color = colorScheme.surfaceVariant
                                    ) {
                                        Text(
                                            text = "$selectedCount/${state.remainingIssues.size}",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = colorScheme.onSurfaceVariant,
                                            modifier = Modifier
                                                .padding(horizontal = 10.dp, vertical = 4.dp)
                                                .testTag("explore_selected_count_badge")
                                        )
                                    }
                                }
                            } else {
                                Surface(
                                    shape = MaterialTheme.shapes.medium,
                                    color = colorScheme.surfaceVariant,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = stringResource(
                                            if (state.hiddenExistingCount > 0) {
                                                R.string.explore_all_in_collection
                                            } else {
                                                R.string.explore_no_published_issues
                                            }
                                        ),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(16.dp)
                                    )
                                }
                            }
                        }
                    }

                    items(
                        items = state.remainingIssues,
                        key = { "${it.externalSeriesId}:${it.externalIssueId}" }
                    ) { issue ->
                        ExploreIssueRow(
                            issue = issue,
                            checked = issue.externalIssueId in state.selectedIssueIds,
                            onToggle = { onToggleIssueChecked(issue.externalIssueId) }
                        )
                    }
                }
            }
        }
    }

    if (state.showAskLinkPrompt) {
        AlertDialog(
            onDismissRequest = onDismissAskLinkPrompt,
            title = { Text(stringResource(R.string.explore_ask_link_title_full)) },
            text = {
                Text(stringResource(R.string.explore_ask_link_body_full))
            },
            confirmButton = {
                Button(
                    onClick = { onAnswerLinkPrompt(true) },
                    modifier = Modifier.testTag("ask_link_yes_button")
                ) {
                    Text(stringResource(R.string.action_yes))
                }
            },
            dismissButton = {
                OutlinedButton(
                    onClick = { onAnswerLinkPrompt(false) },
                    modifier = Modifier.testTag("ask_link_no_button")
                ) {
                    Text(stringResource(R.string.action_no))
                }
            }
        )
    }

    if (state.showPickSeriesPrompt) {
        AlertDialog(
            onDismissRequest = onDismissPickSeriesPrompt,
            title = { Text(stringResource(R.string.explore_pick_series_title)) },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 360.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = stringResource(R.string.explore_pick_series_body_short),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    LazyColumn(
                        modifier = Modifier.fillMaxWidth().weight(1f, fill = false),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        items(state.localLibrarySeries) { seriesName ->
                            Surface(
                                onClick = { onSelectSeriesForMatching(seriesName) },
                                shape = RoundedCornerShape(8.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                modifier = Modifier.fillMaxWidth().testTag("pick_series_$seriesName")
                            ) {
                                Text(
                                    text = seriesName,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.padding(12.dp)
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(
                    onClick = onDismissPickSeriesPrompt,
                    modifier = Modifier.testTag("pick_series_cancel_button")
                ) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }

    if (state.showMatchingPreview) {
        LinkMatchingPreviewDialog(
            proposals = state.matchingProposals,
            availableBooks = state.matchingAvailableBooks,
            showCreateGuideOption = false,
            initialCreateGuide = false,
            onDismiss = onDismissMatchingPreview,
            onConfirm = { matches, _ -> onProceedToGuideChoice(matches) }
        )
    }

    val pendingPrompt = state.pendingGuidePrompt
    if (pendingPrompt != null && state.showGuideChoiceDialog && !state.showAskLinkPrompt && !state.showPickSeriesPrompt && !state.showMatchingPreview) {
        ImportGuideChoiceDialog(
            prompt = pendingPrompt,
            existingGuides = state.existingGuides,
            onConfirm = onConfirmGuideOption,
            onDismiss = onDismissGuidePrompt
        )
    }
}

private enum class GuideChoiceRadio {
    CREATE_NEW,
    ADD_TO_EXISTING,
    NONE
}

@Composable
private fun ImportGuideChoiceDialog(
    prompt: PendingGuideCreationPrompt,
    existingGuides: List<ReadingGuideEntity>,
    onConfirm: (GuideImportOption) -> Unit,
    onDismiss: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    var selectedMode by remember(prompt) { mutableStateOf<GuideChoiceRadio?>(null) }
    var selectedExistingGuideId by remember(prompt) { mutableStateOf<Long?>(null) }

    val canConfirm = when (selectedMode) {
        GuideChoiceRadio.CREATE_NEW -> true
        GuideChoiceRadio.NONE -> true
        GuideChoiceRadio.ADD_TO_EXISTING -> selectedExistingGuideId != null &&
            existingGuides.any { it.id == selectedExistingGuideId }
        null -> false
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(stringResource(R.string.explore_guide_choice_title))
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 440.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = stringResource(
                        R.string.explore_guide_choice_body,
                        prompt.issuesToImport.size
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = colorScheme.onSurfaceVariant
                )

                // Option 1: Create new guide from imported info
                GuideChoiceOptionCard(
                    selected = selectedMode == GuideChoiceRadio.CREATE_NEW,
                    title = stringResource(R.string.explore_guide_option_create_new),
                    subtitle = stringResource(
                        R.string.explore_guide_option_create_new_sub,
                        prompt.series.title
                    ),
                    testTag = "guide_choice_create_new",
                    onClick = { selectedMode = GuideChoiceRadio.CREATE_NEW }
                )

                // Option 2: Import into an existing guide
                GuideChoiceOptionCard(
                    selected = selectedMode == GuideChoiceRadio.ADD_TO_EXISTING,
                    title = stringResource(R.string.explore_guide_option_existing),
                    subtitle = if (existingGuides.isEmpty()) {
                        stringResource(R.string.explore_guide_option_existing_empty)
                    } else {
                        stringResource(R.string.explore_guide_option_existing_sub)
                    },
                    testTag = "guide_choice_existing",
                    onClick = { selectedMode = GuideChoiceRadio.ADD_TO_EXISTING }
                )

                if (selectedMode == GuideChoiceRadio.ADD_TO_EXISTING) {
                    if (existingGuides.isEmpty()) {
                        Text(
                            text = stringResource(R.string.explore_guide_option_no_guides_hint),
                            style = MaterialTheme.typography.labelSmall,
                            color = colorScheme.onSurfaceVariant,
                            modifier = Modifier
                                .padding(start = 12.dp, end = 4.dp)
                                .testTag("guide_choice_existing_empty_notice")
                        )
                    } else {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 12.dp)
                                .testTag("guide_choice_existing_list"),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            existingGuides.forEach { guide ->
                                val isPicked = selectedExistingGuideId == guide.id
                                Surface(
                                    onClick = { selectedExistingGuideId = guide.id },
                                    shape = RoundedCornerShape(8.dp),
                                    color = if (isPicked) {
                                        colorScheme.primaryContainer
                                    } else {
                                        colorScheme.surfaceVariant.copy(alpha = 0.6f)
                                    },
                                    border = BorderStroke(
                                        width = if (isPicked) 1.5.dp else 1.dp,
                                        color = if (isPicked) colorScheme.primary else colorScheme.outlineVariant
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp)
                                        .testTag("guide_choice_existing_item_${guide.id}")
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = guide.name,
                                                style = MaterialTheme.typography.bodyMedium,
                                                fontWeight = if (isPicked) FontWeight.Bold else FontWeight.Medium,
                                                color = if (isPicked) colorScheme.onPrimaryContainer else colorScheme.onSurface,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            if (guide.publisher.isNotBlank()) {
                                                Text(
                                                    text = guide.publisher,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = if (isPicked) {
                                                        colorScheme.onPrimaryContainer.copy(alpha = 0.85f)
                                                    } else {
                                                        colorScheme.onSurfaceVariant
                                                    },
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Option 3: Do not create any guide
                GuideChoiceOptionCard(
                    selected = selectedMode == GuideChoiceRadio.NONE,
                    title = stringResource(R.string.explore_guide_option_none),
                    subtitle = stringResource(R.string.explore_guide_option_none_sub),
                    testTag = "guide_choice_none",
                    onClick = { selectedMode = GuideChoiceRadio.NONE }
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val option = when (selectedMode) {
                        GuideChoiceRadio.CREATE_NEW -> GuideImportOption.CreateNew
                        GuideChoiceRadio.ADD_TO_EXISTING -> {
                            val id = selectedExistingGuideId ?: return@Button
                            GuideImportOption.AddToExisting(id)
                        }
                        GuideChoiceRadio.NONE -> GuideImportOption.None
                        null -> return@Button
                    }
                    onConfirm(option)
                },
                enabled = canConfirm,
                modifier = Modifier.testTag("guide_choice_confirm_button")
            ) {
                Text(stringResource(R.string.explore_guide_confirm_import))
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("guide_choice_cancel_button")
            ) {
                Text(stringResource(R.string.action_cancel))
            }
        }
    )
}

@Composable
private fun GuideChoiceOptionCard(
    selected: Boolean,
    title: String,
    subtitle: String,
    testTag: String,
    onClick: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(10.dp),
        color = if (selected) colorScheme.primaryContainer.copy(alpha = 0.55f) else colorScheme.surfaceVariant.copy(alpha = 0.45f),
        border = BorderStroke(
            width = if (selected) 1.5.dp else 1.dp,
            color = if (selected) colorScheme.primary else colorScheme.outlineVariant
        ),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .testTag(testTag)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            RadioButton(
                selected = selected,
                onClick = onClick
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                    color = colorScheme.onSurface
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun ExploreIssueRow(
    issue: RemoteIssueItem,
    checked: Boolean,
    onToggle: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    Surface(
        shape = MaterialTheme.shapes.small,
        color = colorScheme.surfaceVariant,
        border = BorderStroke(1.dp, colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.small)
            .clickable(onClick = onToggle)
            .testTag("explore_issue_row")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Checkbox(
                checked = checked,
                onCheckedChange = { onToggle() }
            )
            CollectionCoverThumbnail(
                coverUrl = issue.coverUrl,
                title = issue.displayTitle,
                modifier = Modifier.size(width = 44.dp, height = 64.dp)
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                val numberLabel = issue.issueNumber.trim()
                if (numberLabel.isNotEmpty()) {
                    Text(
                        text = "#$numberLabel",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = colorScheme.primary
                    )
                }
                Text(
                    text = issue.displayTitle,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                if (issue.releaseDate.isNotBlank()) {
                    Text(
                        text = issue.releaseDate,
                        style = MaterialTheme.typography.labelSmall,
                        color = colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}
