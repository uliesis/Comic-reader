package com.example.ui.dialogs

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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.FormatListNumbered
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.archive.ComicMatchingUtils
import com.example.data.remote.ComicVineIssueSearchResult
import com.example.model.ExploreSource
import com.example.model.RemoteIssueItem
import com.example.model.RemoteSeriesSummary
import com.example.ui.collection.CollectionCoverThumbnail
import com.example.ui.explore.GuideImportOption
import com.example.ui.i18n.LocalizedAlertDialog as AlertDialog

@Composable
fun UnifiedCatalogIdentifyDialogs(
    state: CatalogIdentifyUiState,
    eInkMode: Boolean,
    onSourceChange: (ExploreSource) -> Unit,
    onTitleQueryChange: (String) -> Unit,
    onIssueQueryChange: (String) -> Unit,
    onSearch: () -> Unit,
    onSelectCvIssue: (ComicVineIssueSearchResult) -> Unit,
    onSelectSeries: (RemoteSeriesSummary) -> Unit,
    onChooseMangaUpdatesMode: (CatalogMangaUpdatesApplyMode) -> Unit,
    onChapterFilterQueryChange: (String) -> Unit,
    onSelectMuChapter: (RemoteIssueItem) -> Unit,
    onConfirmMatches: (Map<String, String>) -> Unit,
    onConfirmGuideOption: (GuideImportOption) -> Unit,
    onBackStep: () -> Unit,
    onOpenSettings: () -> Unit,
    onDismiss: () -> Unit
) {
    if (!state.isVisible) return

    when (state.step) {
        CatalogIdentifyStep.SEARCH -> {
            CatalogSearchStepDialog(
                state = state,
                eInkMode = eInkMode,
                onSourceChange = onSourceChange,
                onTitleQueryChange = onTitleQueryChange,
                onIssueQueryChange = onIssueQueryChange,
                onSearch = onSearch,
                onSelectCvIssue = onSelectCvIssue,
                onSelectSeries = onSelectSeries,
                onOpenSettings = onOpenSettings,
                onDismiss = onDismiss
            )
        }

        CatalogIdentifyStep.MANGA_UPDATES_MODE -> {
            val series = state.selectedSeries ?: return
            CatalogMangaUpdatesModeDialog(
                series = series,
                targetBookCount = state.targetBooks.size,
                isLoadingDetail = state.isLoadingSeriesDetail,
                eInkMode = eInkMode,
                onChooseMode = onChooseMangaUpdatesMode,
                onBack = onBackStep,
                onDismiss = onDismiss
            )
        }

        CatalogIdentifyStep.PICK_CHAPTER -> {
            val series = state.selectedSeries ?: return
            val bookLabel = state.targetBooks.firstOrNull()?.let { it.title.ifBlank { it.fileName } }.orEmpty()
            CatalogPickChapterDialog(
                series = series,
                bookLabel = bookLabel,
                chapters = state.loadedSeriesIssues,
                filterQuery = state.chapterFilterQuery,
                eInkMode = eInkMode,
                onFilterQueryChange = onChapterFilterQueryChange,
                onSelectChapter = onSelectMuChapter,
                onBack = onBackStep,
                onDismiss = onDismiss
            )
        }

        CatalogIdentifyStep.MATCH_PREVIEW -> {
            val headerNote = if (state.selectedSeries?.source == ExploreSource.MANGA_UPDATES) {
                stringResource(R.string.explore_mu_no_covers_note)
            } else {
                null
            }
            LinkMatchingPreviewDialog(
                proposals = state.matchingProposals,
                availableBooks = state.targetBooks,
                showCreateGuideOption = false,
                initialCreateGuide = false,
                confirmButtonLabel = stringResource(R.string.action_continue),
                headerNote = headerNote,
                onBack = onBackStep,
                onDismiss = onDismiss,
                onConfirm = { matches, _ -> onConfirmMatches(matches) }
            )
        }

        CatalogIdentifyStep.GUIDE_CHOICE -> {
            CatalogGuideChoiceDialog(
                state = state,
                eInkMode = eInkMode,
                onConfirm = onConfirmGuideOption,
                onBack = onBackStep,
                onDismiss = onDismiss
            )
        }
    }
}

@Composable
private fun CatalogSearchStepDialog(
    state: CatalogIdentifyUiState,
    eInkMode: Boolean,
    onSourceChange: (ExploreSource) -> Unit,
    onTitleQueryChange: (String) -> Unit,
    onIssueQueryChange: (String) -> Unit,
    onSearch: () -> Unit,
    onSelectCvIssue: (ComicVineIssueSearchResult) -> Unit,
    onSelectSeries: (RemoteSeriesSummary) -> Unit,
    onOpenSettings: () -> Unit,
    onDismiss: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val isDark = colorScheme.background.luminance() < 0.5f
    val eInkPaper = if (isDark) Color.Black else Color.White
    val eInkInk = if (isDark) Color.White else Color.Black

    val dialogTitle = when {
        state.isSeriesContext -> stringResource(R.string.catalog_identify_title_series)
        state.targetBooks.size > 1 -> stringResource(R.string.catalog_identify_title_multi, state.targetBooks.size)
        else -> stringResource(R.string.catalog_identify_title_single)
    }

    val isComicVineBlocked = state.selectedSource == ExploreSource.COMIC_VINE && !state.hasComicVineKey

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(dialogTitle)
                if (!state.contextSeriesName.isNullOrBlank()) {
                    Text(
                        text = state.contextSeriesName,
                        style = MaterialTheme.typography.labelMedium,
                        color = if (eInkMode) eInkInk else colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 480.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Source switcher: Comic Vine / MangaUpdates
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ExploreSource.entries.forEach { source ->
                        val selected = state.selectedSource == source
                        Surface(
                            onClick = { onSourceChange(source) },
                            shape = RoundedCornerShape(10.dp),
                            color = when {
                                eInkMode -> eInkPaper
                                selected -> colorScheme.primaryContainer
                                else -> colorScheme.surfaceVariant
                            },
                            border = BorderStroke(
                                width = if (selected) 2.dp else 1.dp,
                                color = when {
                                    eInkMode -> eInkInk
                                    selected -> colorScheme.primary
                                    else -> colorScheme.outlineVariant
                                }
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("catalog_source_${source.name.lowercase()}")
                        ) {
                            Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 8.dp)) {
                                Text(
                                    text = stringResource(source.labelRes),
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    color = when {
                                        eInkMode -> eInkInk
                                        selected -> colorScheme.onPrimaryContainer
                                        else -> colorScheme.onSurfaceVariant
                                    },
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }

                if (isComicVineBlocked) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = if (eInkMode) eInkPaper else colorScheme.surfaceVariant,
                        border = BorderStroke(1.dp, if (eInkMode) eInkInk else colorScheme.outlineVariant),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("catalog_cv_key_banner")
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Key,
                                    contentDescription = null,
                                    tint = if (eInkMode) eInkInk else colorScheme.primary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = stringResource(R.string.catalog_cv_key_banner),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (eInkMode) eInkInk else colorScheme.onSurface
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedButton(
                                    onClick = {
                                        onDismiss()
                                        onOpenSettings()
                                    },
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                        .testTag("catalog_go_settings_button")
                                ) {
                                    Text(
                                        text = stringResource(R.string.detail_cv_go_to_settings),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                TextButton(
                                    onClick = { onSourceChange(ExploreSource.MANGA_UPDATES) },
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                        .testTag("catalog_switch_to_mu_button")
                                ) {
                                    Text(
                                        text = stringResource(R.string.catalog_source_manga_updates),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }

                OutlinedTextField(
                    value = state.titleQuery,
                    onValueChange = onTitleQueryChange,
                    enabled = !isComicVineBlocked,
                    label = { Text(stringResource(R.string.catalog_search_series_label)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { onSearch() }),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("catalog_search_title_input")
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (state.isSingleBookIssueSearchMode) {
                        OutlinedTextField(
                            value = state.issueQuery,
                            onValueChange = onIssueQueryChange,
                            enabled = !isComicVineBlocked,
                            label = { Text(stringResource(R.string.catalog_search_issue_optional)) },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            keyboardActions = KeyboardActions(onSearch = { onSearch() }),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("catalog_search_issue_input")
                        )
                    }

                    Button(
                        onClick = onSearch,
                        enabled = !isComicVineBlocked && !state.isSearching && !state.isLoadingSeriesDetail,
                        modifier = Modifier
                            .let { mod -> if (state.isSingleBookIssueSearchMode) mod else mod.fillMaxWidth() }
                            .heightIn(min = 52.dp)
                            .testTag("catalog_search_submit_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Search,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.action_search),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                when {
                    state.isSearching || state.isLoadingSeriesDetail -> {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 24.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.testTag("catalog_search_loading")
                            )
                        }
                    }

                    !state.searchError.isNullOrBlank() -> {
                        Text(
                            text = state.searchError,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (eInkMode) eInkInk else colorScheme.error,
                            modifier = Modifier.testTag("catalog_search_error")
                        )
                    }

                    !state.hasSearched -> {
                        Text(
                            text = if (state.targetBooks.size > 1 || state.isSeriesContext) {
                                stringResource(R.string.catalog_search_hint_multi, state.targetBooks.size)
                            } else {
                                stringResource(R.string.catalog_search_hint_single)
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = if (eInkMode) eInkInk else colorScheme.onSurfaceVariant
                        )
                    }

                    state.cvIssueResults.isEmpty() && state.seriesResults.isEmpty() -> {
                        Text(
                            text = stringResource(
                                R.string.catalog_search_empty_source,
                                stringResource(state.selectedSource.labelRes)
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = if (eInkMode) eInkInk else colorScheme.onSurfaceVariant,
                            modifier = Modifier.testTag("catalog_search_empty")
                        )
                    }

                    state.cvIssueResults.isNotEmpty() -> {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 140.dp, max = 260.dp)
                                .testTag("catalog_cv_results_list"),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            items(
                                items = state.cvIssueResults,
                                key = { it.externalIssueId }
                            ) { item ->
                                CatalogCvIssueRow(
                                    item = item,
                                    eInkMode = eInkMode,
                                    eInkPaper = eInkPaper,
                                    eInkInk = eInkInk,
                                    onClick = { onSelectCvIssue(item) }
                                )
                            }
                        }
                    }

                    else -> {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 140.dp, max = 260.dp)
                                .testTag("catalog_series_results_list"),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            items(
                                items = state.seriesResults,
                                key = { "${it.source.name}:${it.externalId}" }
                            ) { series ->
                                CatalogSeriesRow(
                                    series = series,
                                    eInkMode = eInkMode,
                                    eInkPaper = eInkPaper,
                                    eInkInk = eInkInk,
                                    onClick = { onSelectSeries(series) }
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("catalog_search_cancel_button")
            ) {
                Text(stringResource(R.string.action_cancel))
            }
        }
    )
}

@Composable
private fun CatalogCvIssueRow(
    item: ComicVineIssueSearchResult,
    eInkMode: Boolean,
    eInkPaper: Color,
    eInkInk: Color,
    onClick: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val resolvedYear = item.seriesStartYear.ifBlank {
        ComicMatchingUtils.extractYear(null, item.releaseDate).orEmpty()
    }

    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(10.dp),
        color = if (eInkMode) eInkPaper else colorScheme.surfaceVariant.copy(alpha = 0.55f),
        border = BorderStroke(1.dp, if (eInkMode) eInkInk else colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .testTag("catalog_cv_result_${item.externalIssueId}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(10.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            CollectionCoverThumbnail(
                coverUrl = item.coverUrl,
                title = item.seriesTitle,
                modifier = Modifier
                    .width(46.dp)
                    .height(68.dp)
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = item.seriesTitle,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = if (eInkMode) eInkInk else colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (item.issueNumber.isNotBlank()) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = if (eInkMode) eInkPaper else colorScheme.primaryContainer,
                            border = BorderStroke(1.dp, if (eInkMode) eInkInk else colorScheme.primary)
                        ) {
                            Text(
                                text = "#${item.issueNumber}",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = if (eInkMode) eInkInk else colorScheme.onPrimaryContainer,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                    if (resolvedYear.isNotBlank()) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = if (eInkMode) eInkPaper else colorScheme.secondaryContainer,
                            border = BorderStroke(1.dp, if (eInkMode) eInkInk else colorScheme.secondary.copy(alpha = 0.5f))
                        ) {
                            Text(
                                text = stringResource(R.string.detail_cv_year_label, resolvedYear),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = if (eInkMode) eInkInk else colorScheme.onSecondaryContainer,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                }
                val meta = buildList {
                    if (item.publisher.isNotBlank()) add(item.publisher)
                    if (item.issueTitle.isNotBlank() && !item.issueTitle.equals(item.seriesTitle, ignoreCase = true)) {
                        add(item.issueTitle)
                    }
                }.joinToString(" • ")
                if (meta.isNotBlank()) {
                    Text(
                        text = meta,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (eInkMode) eInkInk.copy(alpha = 0.8f) else colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun CatalogSeriesRow(
    series: RemoteSeriesSummary,
    eInkMode: Boolean,
    eInkPaper: Color,
    eInkInk: Color,
    onClick: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(10.dp),
        color = if (eInkMode) eInkPaper else colorScheme.surfaceVariant.copy(alpha = 0.55f),
        border = BorderStroke(1.dp, if (eInkMode) eInkInk else colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 68.dp)
            .testTag("catalog_series_result_${series.externalId}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(10.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            CollectionCoverThumbnail(
                coverUrl = series.coverUrl,
                title = series.title,
                modifier = Modifier
                    .width(48.dp)
                    .height(70.dp)
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = series.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = if (eInkMode) eInkInk else colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                val meta = buildList {
                    if (series.publisher.isNotBlank()) add(series.publisher)
                    if (series.startYear.isNotBlank()) add(series.startYear)
                }.joinToString(" • ")
                if (meta.isNotBlank()) {
                    Text(
                        text = meta,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (eInkMode) eInkInk.copy(alpha = 0.8f) else colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (series.volumeCount > 0) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = if (eInkMode) eInkPaper else colorScheme.primaryContainer,
                            border = BorderStroke(1.dp, if (eInkMode) eInkInk else colorScheme.primary)
                        ) {
                            Text(
                                text = stringResource(R.string.catalog_mu_volumes_count, series.volumeCount),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = if (eInkMode) eInkInk else colorScheme.onPrimaryContainer,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                    if (series.issueCount > 0) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = if (eInkMode) eInkPaper else colorScheme.secondaryContainer,
                            border = BorderStroke(1.dp, if (eInkMode) eInkInk else colorScheme.secondary.copy(alpha = 0.5f))
                        ) {
                            val label = if (series.source == ExploreSource.MANGA_UPDATES) {
                                stringResource(R.string.catalog_mu_chapters_count, series.issueCount)
                            } else {
                                stringResource(R.string.explore_issues_count, series.issueCount)
                            }
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = if (eInkMode) eInkInk else colorScheme.onSecondaryContainer,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CatalogMangaUpdatesModeDialog(
    series: RemoteSeriesSummary,
    targetBookCount: Int,
    isLoadingDetail: Boolean,
    eInkMode: Boolean,
    onChooseMode: (CatalogMangaUpdatesApplyMode) -> Unit,
    onBack: () -> Unit,
    onDismiss: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val isDark = colorScheme.background.luminance() < 0.5f
    val eInkPaper = if (isDark) Color.Black else Color.White
    val eInkInk = if (isDark) Color.White else Color.Black

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(stringResource(R.string.catalog_mu_mode_title))
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = if (eInkMode) eInkPaper else colorScheme.surfaceVariant.copy(alpha = 0.55f),
                    border = BorderStroke(1.dp, if (eInkMode) eInkInk else colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(10.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CollectionCoverThumbnail(
                            coverUrl = series.coverUrl,
                            title = series.title,
                            modifier = Modifier
                                .width(44.dp)
                                .height(64.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = series.title,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            val sub = buildList {
                                if (series.publisher.isNotBlank()) add(series.publisher)
                                if (series.startYear.isNotBlank()) add(series.startYear)
                                if (series.volumeCount > 0) add(stringResource(R.string.catalog_mu_volumes_count, series.volumeCount))
                                if (series.issueCount > 0) add(stringResource(R.string.catalog_mu_chapters_count, series.issueCount))
                            }.joinToString(" • ")
                            if (sub.isNotBlank()) {
                                Text(
                                    text = sub,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (eInkMode) eInkInk else colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }

                if (isLoadingDetail) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 18.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator()
                    }
                } else {
                    Surface(
                        onClick = { onChooseMode(CatalogMangaUpdatesApplyMode.SERIES_AND_COVER) },
                        shape = RoundedCornerShape(10.dp),
                        color = if (eInkMode) eInkPaper else colorScheme.primaryContainer.copy(alpha = 0.5f),
                        border = BorderStroke(1.5.dp, if (eInkMode) eInkInk else colorScheme.primary),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 64.dp)
                            .testTag("catalog_mu_mode_series_card")
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.AutoAwesome,
                                contentDescription = null,
                                tint = if (eInkMode) eInkInk else colorScheme.primary
                            )
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Text(
                                    text = if (targetBookCount <= 1) {
                                        stringResource(R.string.catalog_mu_mode_series_single)
                                    } else {
                                        stringResource(R.string.catalog_mu_mode_series_title, targetBookCount)
                                    },
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = stringResource(R.string.catalog_mu_mode_series_sub),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (eInkMode) eInkInk else colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }

                    val chapterCount = series.issueCount.coerceAtLeast(1)
                    Surface(
                        onClick = { onChooseMode(CatalogMangaUpdatesApplyMode.CHAPTER_LIST) },
                        shape = RoundedCornerShape(10.dp),
                        color = if (eInkMode) eInkPaper else colorScheme.surfaceVariant.copy(alpha = 0.55f),
                        border = BorderStroke(1.dp, if (eInkMode) eInkInk else colorScheme.outlineVariant),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 64.dp)
                            .testTag("catalog_mu_mode_chapters_card")
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.FormatListNumbered,
                                contentDescription = null,
                                tint = if (eInkMode) eInkInk else colorScheme.secondary
                            )
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Text(
                                    text = stringResource(R.string.catalog_mu_mode_chapters_title, chapterCount),
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = stringResource(R.string.catalog_mu_mode_chapters_sub),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (eInkMode) eInkInk else colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(
                    onClick = onBack,
                    enabled = !isLoadingDetail,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("catalog_identify_back_button")
                ) {
                    Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(stringResource(R.string.action_back))
                }
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        }
    )
}

@Composable
private fun CatalogPickChapterDialog(
    series: RemoteSeriesSummary,
    bookLabel: String,
    chapters: List<RemoteIssueItem>,
    filterQuery: String,
    eInkMode: Boolean,
    onFilterQueryChange: (String) -> Unit,
    onSelectChapter: (RemoteIssueItem) -> Unit,
    onBack: () -> Unit,
    onDismiss: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val isDark = colorScheme.background.luminance() < 0.5f
    val eInkPaper = if (isDark) Color.Black else Color.White
    val eInkInk = if (isDark) Color.White else Color.Black

    val filtered = remember(chapters, filterQuery) {
        val clean = filterQuery.trim().lowercase()
        if (clean.isEmpty()) chapters
        else chapters.filter {
            it.issueNumber.lowercase().contains(clean) || it.displayTitle.lowercase().contains(clean)
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(stringResource(R.string.catalog_mu_pick_chapter_title, bookLabel.ifBlank { series.title }))
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 420.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = filterQuery,
                    onValueChange = onFilterQueryChange,
                    placeholder = { Text(stringResource(R.string.catalog_mu_filter_chapter_hint)) },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("catalog_mu_chapter_filter_input")
                )

                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(
                        items = filtered,
                        key = { it.externalIssueId }
                    ) { chapter ->
                        Surface(
                            onClick = { onSelectChapter(chapter) },
                            shape = RoundedCornerShape(8.dp),
                            color = if (eInkMode) eInkPaper else colorScheme.surfaceVariant.copy(alpha = 0.55f),
                            border = BorderStroke(1.dp, if (eInkMode) eInkInk else colorScheme.outlineVariant),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("catalog_mu_chapter_${chapter.externalIssueId}")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = chapter.displayTitle,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                if (chapter.releaseDate.isNotBlank()) {
                                    Text(
                                        text = chapter.releaseDate,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (eInkMode) eInkInk else colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(
                    onClick = onBack,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("catalog_identify_back_button")
                ) {
                    Text(stringResource(R.string.action_back))
                }
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        }
    )
}

private enum class CatalogGuideChoiceMode {
    NONE,
    ADD_TO_EXISTING,
    CREATE_NEW
}

@Composable
private fun CatalogGuideChoiceDialog(
    state: CatalogIdentifyUiState,
    eInkMode: Boolean,
    onConfirm: (GuideImportOption) -> Unit,
    onBack: () -> Unit,
    onDismiss: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val isDark = colorScheme.background.luminance() < 0.5f
    val eInkPaper = if (isDark) Color.Black else Color.White
    val eInkInk = if (isDark) Color.White else Color.Black

    var selectedMode by remember(state.selectedCvIssue, state.selectedSeries, state.selectedMuChapter) {
        mutableStateOf<CatalogGuideChoiceMode?>(null)
    }
    var selectedExistingGuideId by remember(state.selectedCvIssue, state.selectedSeries) {
        mutableStateOf<Long?>(null)
    }

    val existingGuides = state.existingGuides
    val canConfirm = !state.isSaving && when (selectedMode) {
        CatalogGuideChoiceMode.NONE -> true
        CatalogGuideChoiceMode.CREATE_NEW -> true
        CatalogGuideChoiceMode.ADD_TO_EXISTING -> selectedExistingGuideId != null &&
            existingGuides.any { it.id == selectedExistingGuideId }
        null -> false
    }

    val seriesName = state.selectedCvIssue?.seriesTitle
        ?: state.selectedSeries?.title
        ?: state.titleQuery
    val publisher = state.selectedCvIssue?.publisher
        ?: state.selectedSeries?.publisher.orEmpty()
    val headerSummary = buildString {
        append(seriesName)
        val issueNum = state.selectedCvIssue?.issueNumber
            ?: state.selectedMuChapter?.issueNumber
        if (!issueNum.isNullOrBlank()) append(" #$issueNum")
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(stringResource(R.string.detail_cv_guide_choice_title))
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 440.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = if (eInkMode) eInkPaper else colorScheme.surfaceVariant.copy(alpha = 0.6f),
                    border = BorderStroke(1.dp, if (eInkMode) eInkInk else colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = headerSummary,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        val sourceLabel = stringResource(
                            (state.selectedSeries?.source ?: ExploreSource.COMIC_VINE).labelRes
                        )
                        val sub = listOfNotNull(
                            sourceLabel,
                            publisher.takeIf { it.isNotBlank() }
                        ).joinToString(" • ")
                        Text(
                            text = sub,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (eInkMode) eInkInk else colorScheme.onSurfaceVariant
                        )
                    }
                }

                // Option 1: Save metadata & cover only (keeps existing guides intact)
                CatalogGuideChoiceOptionCard(
                    selected = selectedMode == CatalogGuideChoiceMode.NONE,
                    title = stringResource(R.string.catalog_guide_keep_existing_note),
                    subtitle = stringResource(R.string.catalog_guide_keep_existing_sub),
                    eInkMode = eInkMode,
                    eInkPaper = eInkPaper,
                    eInkInk = eInkInk,
                    testTag = "catalog_guide_choice_none",
                    onClick = { selectedMode = CatalogGuideChoiceMode.NONE }
                )

                // Option 2: Add to existing reading guide
                CatalogGuideChoiceOptionCard(
                    selected = selectedMode == CatalogGuideChoiceMode.ADD_TO_EXISTING,
                    title = stringResource(R.string.detail_cv_guide_option_existing),
                    subtitle = if (existingGuides.isEmpty()) {
                        stringResource(R.string.explore_guide_option_existing_empty)
                    } else {
                        stringResource(R.string.detail_cv_guide_option_existing_sub)
                    },
                    eInkMode = eInkMode,
                    eInkPaper = eInkPaper,
                    eInkInk = eInkInk,
                    testTag = "catalog_guide_choice_existing",
                    onClick = { selectedMode = CatalogGuideChoiceMode.ADD_TO_EXISTING }
                )

                if (selectedMode == CatalogGuideChoiceMode.ADD_TO_EXISTING) {
                    if (existingGuides.isEmpty()) {
                        Text(
                            text = stringResource(R.string.explore_guide_option_no_guides_hint),
                            style = MaterialTheme.typography.labelSmall,
                            color = if (eInkMode) eInkInk else colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(start = 12.dp, end = 4.dp)
                        )
                    } else {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            existingGuides.forEach { guide ->
                                val isPicked = selectedExistingGuideId == guide.id
                                Surface(
                                    onClick = { selectedExistingGuideId = guide.id },
                                    shape = RoundedCornerShape(8.dp),
                                    color = when {
                                        eInkMode -> eInkPaper
                                        isPicked -> colorScheme.primaryContainer
                                        else -> colorScheme.surfaceVariant.copy(alpha = 0.6f)
                                    },
                                    border = BorderStroke(
                                        width = if (isPicked) 2.dp else 1.dp,
                                        color = when {
                                            eInkMode -> eInkInk
                                            isPicked -> colorScheme.primary
                                            else -> colorScheme.outlineVariant
                                        }
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp)
                                        .testTag("catalog_guide_choice_existing_item_${guide.id}")
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = guide.name,
                                                style = MaterialTheme.typography.bodyMedium,
                                                fontWeight = if (isPicked) FontWeight.Bold else FontWeight.Medium,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            if (guide.publisher.isNotBlank()) {
                                                Text(
                                                    text = guide.publisher,
                                                    style = MaterialTheme.typography.labelSmall,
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

                // Option 3: Create a new reading guide
                CatalogGuideChoiceOptionCard(
                    selected = selectedMode == CatalogGuideChoiceMode.CREATE_NEW,
                    title = stringResource(R.string.detail_cv_guide_option_create_new),
                    subtitle = stringResource(R.string.explore_guide_option_create_new_sub, seriesName),
                    eInkMode = eInkMode,
                    eInkPaper = eInkPaper,
                    eInkInk = eInkInk,
                    testTag = "catalog_guide_choice_create_new",
                    onClick = { selectedMode = CatalogGuideChoiceMode.CREATE_NEW }
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val option = when (selectedMode) {
                        CatalogGuideChoiceMode.CREATE_NEW -> GuideImportOption.CreateNew
                        CatalogGuideChoiceMode.ADD_TO_EXISTING -> {
                            val id = selectedExistingGuideId ?: return@Button
                            GuideImportOption.AddToExisting(id)
                        }
                        CatalogGuideChoiceMode.NONE -> GuideImportOption.None
                        null -> return@Button
                    }
                    onConfirm(option)
                },
                enabled = canConfirm,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("catalog_guide_choice_confirm_button")
            ) {
                if (state.isSaving) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                } else {
                    Text(stringResource(R.string.detail_cv_guide_confirm))
                }
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(
                    onClick = onBack,
                    enabled = !state.isSaving,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("catalog_guide_choice_back_button")
                ) {
                    Text(stringResource(R.string.action_back))
                }
                TextButton(
                    onClick = onDismiss,
                    enabled = !state.isSaving,
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        }
    )
}

@Composable
private fun CatalogGuideChoiceOptionCard(
    selected: Boolean,
    title: String,
    subtitle: String,
    eInkMode: Boolean,
    eInkPaper: Color,
    eInkInk: Color,
    testTag: String,
    onClick: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(10.dp),
        color = when {
            eInkMode -> eInkPaper
            selected -> colorScheme.primaryContainer.copy(alpha = 0.65f)
            else -> colorScheme.surfaceVariant.copy(alpha = 0.45f)
        },
        border = BorderStroke(
            width = if (selected) 2.dp else 1.dp,
            color = when {
                eInkMode -> eInkInk
                selected -> colorScheme.primary
                else -> colorScheme.outlineVariant
            }
        ),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .testTag(testTag)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            RadioButton(selected = selected, onClick = onClick)
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = if (eInkMode) eInkInk else colorScheme.onSurface
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (eInkMode) eInkInk.copy(alpha = 0.8f) else colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
