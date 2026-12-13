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
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Tune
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
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.data.local.CollectionComicEntity
import com.example.model.CollectionFormat
import com.example.model.CollectionReadFilter
import com.example.model.CollectionReadingFilter
import com.example.model.CollectionStatus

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
                            contentDescription = "Volver"
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Colección",
                        style = if (onBack != null) {
                            MaterialTheme.typography.headlineSmall
                        } else {
                            MaterialTheme.typography.headlineMedium
                        },
                        fontWeight = FontWeight.Bold,
                        color = colorScheme.onBackground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${state.totalComicsCount} cómics • ${state.readComicsCount} leídos",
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
                        contentDescription = "Explorar",
                        tint = colorScheme.onSurfaceVariant
                    )
                }
                IconButton(
                    onClick = onOpenGuides,
                    modifier = Modifier.testTag("collection_open_guides_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.MenuBook,
                        contentDescription = "Guías de lectura",
                        tint = colorScheme.onSurfaceVariant
                    )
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
                if (onOpenSettings != null) {
                    IconButton(
                        onClick = onOpenSettings,
                        modifier = Modifier.testTag("collection_open_settings_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Tune,
                            contentDescription = "Ajustes",
                            tint = colorScheme.primary
                        )
                    }
                }
            }

            OutlinedTextField(
                value = state.searchQuery,
                onValueChange = onSearchQueryChange,
                placeholder = { Text("Buscar por título, guía, serie o editorial...") },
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
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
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

                TextButton(
                    onClick = onExpandAll,
                    modifier = Modifier.testTag("collection_expand_all_button")
                ) {
                    Text("Expandir")
                }
                TextButton(
                    onClick = onCollapseAll,
                    modifier = Modifier.testTag("collection_collapse_all_button")
                ) {
                    Text("Colapsar")
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Mostrar:",
                    style = MaterialTheme.typography.labelMedium,
                    color = colorScheme.onSurfaceVariant
                )
                CollectionReadingFilter.entries.forEach { filter ->
                    val selected = state.readingFilter == filter
                    Surface(
                        shape = CircleShape,
                        color = if (selected) colorScheme.secondaryContainer else colorScheme.surface,
                        border = BorderStroke(
                            1.dp,
                            if (selected) colorScheme.secondary else colorScheme.outlineVariant
                        ),
                        modifier = Modifier
                            .heightIn(min = 34.dp)
                            .clip(CircleShape)
                            .clickable { onReadingFilterChange(filter) }
                            .testTag("collection_reading_filter_${filter.name.lowercase()}")
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                        ) {
                            Text(
                                text = filter.label,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                color = if (selected) colorScheme.onSecondaryContainer else colorScheme.onSurfaceVariant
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
                            state.readingFilter == CollectionReadingFilter.ONLY_READING && state.searchQuery.isBlank() ->
                                "No tienes guías ni cómics en estado \"Leyendo\". Marca algún número como \"Leyendo\" o cambia a \"Todas\"."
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
                        bottom = bottomContentPadding
                    ),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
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
private fun CollectionPublisherHeaderCard(
    publisherNode: CollectionPublisherNode,
    onToggleExpand: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    Surface(
        onClick = onToggleExpand,
        shape = MaterialTheme.shapes.small,
        color = colorScheme.surfaceVariant,
        border = BorderStroke(1.dp, colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("collection_publisher_card")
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
                    text = publisherNode.publisherName,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val guideCount = publisherNode.guideNodes.size
                Text(
                    text = "$guideCount ${if (guideCount == 1) "guía" else "guías"} • ${publisherNode.totalComicsCount} ${if (publisherNode.totalComicsCount == 1) "número" else "números"}",
                    style = MaterialTheme.typography.labelSmall,
                    color = colorScheme.onSurfaceVariant
                )
            }
            IconButton(
                onClick = onToggleExpand,
                modifier = Modifier.testTag("collection_publisher_toggle_button")
            ) {
                Icon(
                    imageVector = if (publisherNode.isExpanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                    contentDescription = if (publisherNode.isExpanded) {
                        "Colapsar editorial ${publisherNode.publisherName}"
                    } else {
                        "Expandir editorial ${publisherNode.publisherName}"
                    },
                    tint = colorScheme.primary
                )
            }
        }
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
                val prefix = if (guideNode.isReadingGuide) "Guía de lectura" else "Sin guía"
                Text(
                    text = "$prefix • ${guideNode.totalCount} ${if (guideNode.totalCount == 1) "número" else "números"}",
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
                        "Colapsar guía ${guideNode.groupName}"
                    } else {
                        "Expandir guía ${guideNode.groupName}"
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
            IconButton(
                onClick = onEditClick,
                modifier = Modifier.testTag("collection_comic_edit_button")
            ) {
                Icon(
                    imageVector = Icons.Outlined.Edit,
                    contentDescription = "Editar ${comic.title}",
                    tint = colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
