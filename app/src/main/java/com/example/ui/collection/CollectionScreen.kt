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
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.graphics.SolidColor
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
                        text = "Seguimiento de lectura",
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
                                    text = "Buscar título, guía o editorial...",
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
                                    contentDescription = "Limpiar búsqueda",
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

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box {
                    Surface(
                        onClick = { filterMenuExpanded = true },
                        shape = RoundedCornerShape(12.dp),
                        color = colorScheme.primaryContainer,
                        border = BorderStroke(1.dp, colorScheme.primary),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("collection_filter_dropdown")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = activeFilter.label,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = colorScheme.onPrimaryContainer,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Icon(
                                imageVector = Icons.Outlined.KeyboardArrowDown,
                                contentDescription = "Cambiar filtro",
                                tint = colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                    DropdownMenu(
                        expanded = filterMenuExpanded,
                        onDismissRequest = { filterMenuExpanded = false }
                    ) {
                        CollectionReadFilter.entries.forEach { filter ->
                            val isSelected = activeFilter == filter
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = filter.label,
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

                FilledTonalButton(
                    onClick = onExpandAll,
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("collection_expand_all_button")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.ExpandMore,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Expandir", maxLines = 1)
                }

                OutlinedButton(
                    onClick = onCollapseAll,
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("collection_collapse_all_button")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.ExpandLess,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Colapsar", maxLines = 1)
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
                                "Tu seguimiento de lectura está vacío. Importa series desde Explorar o añade cómics manualmente con +."
                            activeFilter == CollectionReadFilter.ONLY_READING && state.searchQuery.isBlank() ->
                                "No tienes guías ni cómics en estado \"Leyendo\". Marca algún número como \"Leyendo\" o cambia el filtro."
                            activeFilter == CollectionReadFilter.HIDE_READ && state.readComicsCount == state.totalComicsCount ->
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
