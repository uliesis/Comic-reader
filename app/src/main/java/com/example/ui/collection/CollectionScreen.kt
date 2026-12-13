package com.example.ui.collection

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.local.CollectionComicEntity
import com.example.model.CollectionFormat
import com.example.model.CollectionReadFilter
import com.example.model.CollectionStatus

@Composable
fun CollectionScreen(
    state: CollectionUiState,
    onBack: () -> Unit,
    onOpenGuides: () -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onReadFilterChange: (CollectionReadFilter) -> Unit,
    onOpenComicEditor: (CollectionComicEntity) -> Unit,
    onCloseComicEditor: () -> Unit,
    onOpenAddDialog: () -> Unit,
    onCloseAddDialog: () -> Unit,
    onAddManualComic: (String, String, String, String, CollectionFormat, CollectionStatus, String?) -> Unit,
    onUpdateComic: (CollectionComicEntity, String, String, String, String, CollectionFormat, CollectionStatus, String?) -> Unit,
    onDeleteComic: (Long) -> Unit,
    onClearStatus: () -> Unit
) {
    val snackbarHostState = remember { SnackbarHostState() }
    val colorScheme = MaterialTheme.colorScheme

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
                    modifier = Modifier.testTag("collection_back_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                        contentDescription = "Volver"
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Colección",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${state.totalComicsCount} cómics • ${state.readComicsCount} leídos",
                        style = MaterialTheme.typography.labelSmall,
                        color = colorScheme.onSurfaceVariant
                    )
                }
                TextButton(
                    onClick = onOpenGuides,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("collection_open_guides_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.MenuBook,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Guías")
                }
                IconButton(
                    onClick = onOpenAddDialog,
                    modifier = Modifier.testTag("collection_add_comic_button")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Add,
                        contentDescription = "Añadir cómic",
                        tint = colorScheme.primary
                    )
                }
            }

            OutlinedTextField(
                value = state.searchQuery,
                onValueChange = onSearchQueryChange,
                placeholder = { Text("Buscar por título, serie o editorial...") },
                leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                trailingIcon = {
                    if (state.searchQuery.isNotEmpty()) {
                        IconButton(onClick = { onSearchQueryChange("") }) {
                            Icon(Icons.Outlined.Close, contentDescription = "Limpiar búsqueda")
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp)
                    .testTag("collection_search_input")
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                CollectionReadFilter.entries.forEach { filter ->
                    val selected = state.readFilter == filter
                    Surface(
                        shape = CircleShape,
                        color = if (selected) colorScheme.primaryContainer else colorScheme.surfaceVariant,
                        border = BorderStroke(
                            1.dp,
                            if (selected) colorScheme.primary else colorScheme.outlineVariant
                        ),
                        modifier = Modifier
                            .heightIn(min = 38.dp)
                            .clip(CircleShape)
                            .clickable { onReadFilterChange(filter) }
                            .testTag("collection_filter_${filter.name.lowercase()}")
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                        ) {
                            Text(
                                text = filter.label,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                color = if (selected) colorScheme.onPrimaryContainer else colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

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
                                "Tu colección está vacía. Importa series desde Explorar o añade cómics manualmente con +."
                            state.readFilter == CollectionReadFilter.HIDE_READ && state.readComicsCount == state.totalComicsCount ->
                                "Todos tus cómics están marcados como leídos. Cambia el filtro a \"Ver los leídos\" o \"Ver todos\" para verlos."
                            else -> "No hay cómics que coincidan con los filtros."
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
                        top = 6.dp,
                        bottom = 32.dp
                    ),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    state.publisherTree.forEach { publisherNode ->
                        item(key = "pub:${publisherNode.publisherName}") {
                            Surface(
                                shape = MaterialTheme.shapes.small,
                                color = colorScheme.surfaceVariant,
                                border = BorderStroke(1.dp, colorScheme.outlineVariant),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 8.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = publisherNode.publisherName,
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = colorScheme.onSurface
                                    )
                                    Text(
                                        text = "${publisherNode.totalComicsCount}",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = colorScheme.primary,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }

                        publisherNode.seriesNodes.forEach { seriesNode ->
                            item(key = "series:${publisherNode.publisherName}|${seriesNode.seriesName}") {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(start = 8.dp, top = 4.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = seriesNode.seriesName,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = colorScheme.primary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Text(
                                        text = "${seriesNode.totalCount} números",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = colorScheme.onSurfaceVariant
                                    )
                                }
                            }

                            items(
                                items = seriesNode.comics,
                                key = { "comic:${it.id}" }
                            ) { comic ->
                                CollectionComicRow(
                                    comic = comic,
                                    onClick = { onOpenComicEditor(comic) }
                                )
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
private fun CollectionComicRow(
    comic: CollectionComicEntity,
    onClick: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        shape = MaterialTheme.shapes.small,
        color = colorScheme.surface,
        border = BorderStroke(1.dp, colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 12.dp)
            .testTag("collection_comic_row")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(10.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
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
                        text = comic.formatEnum().label,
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
        }
    }
}
