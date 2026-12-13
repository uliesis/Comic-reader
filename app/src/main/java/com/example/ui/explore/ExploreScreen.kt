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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.outlined.CollectionsBookmark
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.remote.MissingComicVineApiKeyException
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
    onDismissAskLinkPrompt: () -> Unit = {},
    onDismissPickSeriesPrompt: () -> Unit = {},
    onDismissMatchingPreview: () -> Unit = {},
    onConfirmCreateGuide: (Boolean) -> Unit,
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
                    onConfirmImportWithMatches = onConfirmImportWithMatches,
                    onDismissAskLinkPrompt = onDismissAskLinkPrompt,
                    onDismissPickSeriesPrompt = onDismissPickSeriesPrompt,
                    onDismissMatchingPreview = onDismissMatchingPreview,
                    onConfirmCreateGuide = onConfirmCreateGuide,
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
                                    contentDescription = "Volver"
                                )
                            }
                        }
                        Text(
                            text = "Explorar",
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
                    onClick = onOpenCollection,
                    modifier = Modifier.testTag("explore_open_collection_button")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.CollectionsBookmark,
                        contentDescription = "Colección",
                        tint = colorScheme.onSurfaceVariant
                    )
                }
                IconButton(
                    onClick = onOpenGuides,
                    modifier = Modifier.testTag("explore_open_guides_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.MenuBook,
                        contentDescription = "Guías de lectura",
                        tint = colorScheme.onSurfaceVariant
                    )
                }
                IconButton(
                    onClick = onOpenSettings,
                    modifier = Modifier.testTag("explore_open_settings_button")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Tune,
                        contentDescription = "Ajustes",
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
                text = "¿Qué estás buscando?",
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
                                text = src.label,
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
                                text = MissingComicVineApiKeyException.MESSAGE,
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
                            Text("Ir a Ajustes")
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
                            if (state.selectedSource == ExploreSource.COMIC_VINE) {
                                "Buscar serie en Comic Vine..."
                            } else {
                                "Buscar manga en MangaUpdates..."
                            }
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
                    Text("Buscar")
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
                        text = "No se encontraron series para \"${state.searchQuery.trim()}\".",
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
                    "${series.issueCount} números"
                } else {
                    series.source.label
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
    onConfirmImportWithMatches: (Map<String, String>, Boolean) -> Unit,
    onDismissAskLinkPrompt: () -> Unit,
    onDismissPickSeriesPrompt: () -> Unit,
    onDismissMatchingPreview: () -> Unit,
    onConfirmCreateGuide: (Boolean) -> Unit,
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
                    contentDescription = "Volver"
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
                val subtitle = listOfNotNull(
                    series.publisher.takeIf { it.isNotBlank() },
                    series.startYear.takeIf { it.isNotBlank() },
                    if (series.issueCount > 0) "${series.issueCount} números" else null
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
                                        text = "${state.hiddenExistingCount} ${if (state.hiddenExistingCount == 1) "número oculto porque ya está" else "números ocultos porque ya están"} en tu colección.",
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
                                            text = "Importar serie completa",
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
                                            text = "Importar seleccionados ($selectedCount)",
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
                                            Text("Marcar todos")
                                        }
                                        TextButton(
                                            onClick = onDeselectAll,
                                            modifier = Modifier.testTag("explore_deselect_all_button")
                                        ) {
                                            Text("Desmarcar todos")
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
                                        text = if (state.hiddenExistingCount > 0) {
                                            "Todos los números disponibles de esta serie ya están en tu colección."
                                        } else {
                                            "No se encontraron números publicados para esta serie."
                                        },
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
            title = { Text("¿Quieres linkear esto a una serie que ya tienes en la biblioteca?") },
            text = {
                Text("Si eliges Sí, buscaremos coincidencias entre los números de la serie web y los archivos locales de esa serie para registrar automáticamente tu lectura.")
            },
            confirmButton = {
                Button(
                    onClick = { onAnswerLinkPrompt(true) },
                    modifier = Modifier.testTag("ask_link_yes_button")
                ) {
                    Text("Sí")
                }
            },
            dismissButton = {
                OutlinedButton(
                    onClick = { onAnswerLinkPrompt(false) },
                    modifier = Modifier.testTag("ask_link_no_button")
                ) {
                    Text("No")
                }
            }
        )
    }

    if (state.showPickSeriesPrompt) {
        AlertDialog(
            onDismissRequest = onDismissPickSeriesPrompt,
            title = { Text("Selecciona la serie de tu biblioteca") },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 360.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "Elige a qué serie local corresponden estos números:",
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
                    Text("Cancelar")
                }
            }
        )
    }

    if (state.showMatchingPreview) {
        LinkMatchingPreviewDialog(
            proposals = state.matchingProposals,
            availableBooks = state.matchingAvailableBooks,
            showCreateGuideOption = true,
            initialCreateGuide = true,
            onDismiss = onDismissMatchingPreview,
            onConfirm = onConfirmImportWithMatches
        )
    }

    if (state.pendingGuidePrompt != null && !state.showAskLinkPrompt && !state.showPickSeriesPrompt && !state.showMatchingPreview) {
        AlertDialog(
            onDismissRequest = onDismissGuidePrompt,
            title = { Text("¿Crear guía de lectura con estos números?") },
            text = {
                Text(
                    text = "Se añadirán ${state.pendingGuidePrompt.issuesToImport.size} números a tu Colección en formato Digital y estado \"Lo quiero\". ¿Quieres crear también una guía de lectura con ellos?"
                )
            },
            confirmButton = {
                Button(
                    onClick = { onConfirmCreateGuide(true) },
                    modifier = Modifier.testTag("confirm_create_guide_yes_button")
                ) {
                    Text("Sí")
                }
            },
            dismissButton = {
                OutlinedButton(
                    onClick = { onConfirmCreateGuide(false) },
                    modifier = Modifier.testTag("confirm_create_guide_no_button")
                ) {
                    Text("No")
                }
            }
        )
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
