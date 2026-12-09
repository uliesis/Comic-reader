package com.example.ui.library

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoStories
import androidx.compose.material.icons.outlined.BubbleChart
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.CreateNewFolder
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.FitScreen
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.MenuBook
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.ViewCarousel
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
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
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.data.local.ComicBookEntity
import com.example.model.AppThemeMode
import com.example.model.ComicType
import com.example.model.ReadingMode
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryScreen(
    state: LibraryUiState,
    onLinkFolder: (Uri) -> Unit,
    onRescanFolders: () -> Unit,
    onUnlinkFolder: (String) -> Unit,
    onDeleteBook: (ComicBookEntity, Boolean) -> Unit,
    onImportSingleFile: (Uri, (String) -> Unit) -> Unit,
    onOpenBook: (ComicBookEntity) -> Unit,
    onOpenBookSetup: (ComicBookEntity) -> Unit,
    onCloseBookSetup: () -> Unit,
    onUpdateBookSettings: (String, ReadingMode, ComicType) -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onFilterChange: (LibraryFilter) -> Unit,
    onDefaultModeChange: (ReadingMode) -> Unit,
    onDefaultTypeChange: (ComicType) -> Unit,
    onShowGuidesChange: (Boolean) -> Unit,
    onDimOutsideChange: (Boolean) -> Unit,
    onAutoRotateWidePanelsChange: (Boolean) -> Unit,
    onPanelDragToPanChange: (Boolean) -> Unit,
    onThemeModeChange: (AppThemeMode) -> Unit,
    onClearStatus: () -> Unit
) {
    val snackbarHostState = remember { SnackbarHostState() }
    var showFoldersSheet by remember { mutableStateOf(false) }
    var showPrefsSheet by remember { mutableStateOf(false) }
    var bookToDelete by remember { mutableStateOf<ComicBookEntity?>(null) }

    val context = LocalContext.current
    fun takePersistableReadWrite(uri: Uri) {
        try {
            context.contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            )
        } catch (_: SecurityException) {
            try {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            } catch (_: SecurityException) {
            }
        }
    }

    val folderPickerLauncher = rememberLauncherForActivityResult(
        contract = PersistableOpenDocumentTreeContract()
    ) { uri ->
        if (uri != null) {
            takePersistableReadWrite(uri)
            onLinkFolder(uri)
        }
    }

    val singleFileLauncher = rememberLauncherForActivityResult(
        contract = PersistableOpenDocumentContract()
    ) { uri ->
        if (uri != null) {
            takePersistableReadWrite(uri)
            onImportSingleFile(uri) { docUri ->
                state.books.firstOrNull { it.documentUri == docUri }?.let(onOpenBook)
            }
        }
    }

    LaunchedEffect(state.statusMessage) {
        val msg = state.statusMessage
        if (msg != null) {
            snackbarHostState.showSnackbar(msg)
            onClearStatus()
        }
    }

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                ),
                title = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(12.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primary)
                        )
                        Column {
                            Text(
                                text = stringResource(R.string.library_title),
                                style = MaterialTheme.typography.titleLarge
                            )
                            Text(
                                text = "${state.books.size} volumes • ${state.folders.size} ${if (state.folders.size == 1) "folder" else "folders"}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                },
                actions = {
                    if (state.folders.isNotEmpty()) {
                        IconButton(
                            onClick = onRescanFolders,
                            enabled = !state.isScanning,
                            modifier = Modifier.testTag("rescan_folders_button")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Refresh,
                                contentDescription = stringResource(R.string.cd_rescan_folders)
                            )
                        }
                    }
                    IconButton(
                        onClick = { showFoldersSheet = true },
                        modifier = Modifier.testTag("manage_folders_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.FolderOpen,
                            contentDescription = stringResource(R.string.action_manage_folders)
                        )
                    }
                    IconButton(
                        onClick = { showPrefsSheet = true },
                        modifier = Modifier.testTag("preferences_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Tune,
                            contentDescription = stringResource(R.string.cd_settings)
                        )
                    }
                }
            )
        },
        floatingActionButton = {
            if (state.books.isNotEmpty() || state.folders.isNotEmpty()) {
                ExtendedFloatingActionButton(
                    onClick = { folderPickerLauncher.launch(null) },
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier
                        .navigationBarsPadding()
                        .testTag("link_folder_fab"),
                    icon = {
                        Icon(
                            imageVector = Icons.Outlined.CreateNewFolder,
                            contentDescription = null
                        )
                    },
                    text = { Text(stringResource(R.string.action_link_folder)) }
                )
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            if (state.isScanning) {
                LinearProgressIndicator(
                    modifier = Modifier.fillMaxWidth(),
                    color = MaterialTheme.colorScheme.primary
                )
            }

            if (state.books.isEmpty()) {
                EmptyLibraryState(
                    hasLinkedFolders = state.folders.isNotEmpty(),
                    defaultMode = state.preferences.defaultReadingMode,
                    defaultType = state.preferences.defaultComicType,
                    onDefaultModeChange = onDefaultModeChange,
                    onDefaultTypeChange = onDefaultTypeChange,
                    onLinkFolder = { folderPickerLauncher.launch(null) },
                    onOpenSingleFile = {
                        singleFileLauncher.launch(arrayOf("*/*"))
                    },
                    onRescanFolders = onRescanFolders
                )
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 158.dp),
                    contentPadding = PaddingValues(
                        start = 16.dp,
                        end = 16.dp,
                        top = 8.dp,
                        bottom = 96.dp
                    ),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    // Quick Mode & Type Defaults Strip
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        QuickDefaultsStrip(
                            defaultMode = state.preferences.defaultReadingMode,
                            defaultType = state.preferences.defaultComicType,
                            onModeChange = onDefaultModeChange,
                            onTypeChange = onDefaultTypeChange
                        )
                    }

                    // Continue Reading Hero Card
                    state.continueReadingBook?.let { resumeBook ->
                        item(span = { GridItemSpan(maxLineSpan) }) {
                            ContinueReadingCard(
                                book = resumeBook,
                                onContinue = { onOpenBook(resumeBook) },
                                onConfigure = { onOpenBookSetup(resumeBook) }
                            )
                        }
                    }

                    // Search & Filter Bar
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedTextField(
                                value = state.searchQuery,
                                onValueChange = onSearchQueryChange,
                                placeholder = { Text("Search CBZ or CBR titles...") },
                                leadingIcon = {
                                    Icon(Icons.Outlined.Search, contentDescription = null)
                                },
                                trailingIcon = {
                                    if (state.searchQuery.isNotEmpty()) {
                                        IconButton(onClick = { onSearchQueryChange("") }) {
                                            Icon(Icons.Outlined.Close, contentDescription = "Clear search")
                                        }
                                    }
                                },
                                singleLine = true,
                                shape = MaterialTheme.shapes.medium,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("library_search_input")
                            )

                            LazyRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                items(LibraryFilter.entries) { filter ->
                                    FilterChip(
                                        selected = state.activeFilter == filter,
                                        onClick = { onFilterChange(filter) },
                                        label = { Text(filter.label) },
                                        modifier = Modifier.testTag("filter_${filter.name.lowercase()}")
                                    )
                                }
                            }
                        }
                    }

                    if (state.filteredBooks.isEmpty()) {
                        item(span = { GridItemSpan(maxLineSpan) }) {
                            Surface(
                                shape = MaterialTheme.shapes.large,
                                color = MaterialTheme.colorScheme.surface,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = "No matching volumes for the current filter.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.padding(24.dp)
                                )
                            }
                        }
                    } else {
                        items(state.filteredBooks, key = { it.documentUri }) { book ->
                            ComicBookCard(
                                book = book,
                                onClick = { onOpenBook(book) },
                                onOpenSetup = { onOpenBookSetup(book) },
                                onRequestDelete = { bookToDelete = book }
                            )
                        }
                    }
                }
            }
        }
    }

    state.bookForSetup?.let { book ->
        BookSetupBottomSheet(
            book = book,
            onDismiss = onCloseBookSetup,
            onSaveOnly = { mode, type ->
                onUpdateBookSettings(book.documentUri, mode, type)
            },
            onSaveAndRead = { mode, type ->
                onUpdateBookSettings(book.documentUri, mode, type)
                onOpenBook(
                    book.copy(
                        readingMode = mode.name,
                        comicType = type.name
                    )
                )
            },
            onRequestDelete = {
                onCloseBookSetup()
                bookToDelete = book
            }
        )
    }

    bookToDelete?.let { target ->
        DeleteBookDialog(
            book = target,
            onDismiss = { bookToDelete = null },
            onRemoveFromLibrary = {
                onDeleteBook(target, false)
                bookToDelete = null
            },
            onDeleteFromDevice = {
                onDeleteBook(target, true)
                bookToDelete = null
            }
        )
    }

    if (showFoldersSheet) {
        FoldersManagerBottomSheet(
            folders = state.folders,
            isScanning = state.isScanning,
            onDismiss = { showFoldersSheet = false },
            onAddFolder = {
                showFoldersSheet = false
                folderPickerLauncher.launch(null)
            },
            onOpenSingleFile = {
                showFoldersSheet = false
                singleFileLauncher.launch(arrayOf("*/*"))
            },
            onRescanAll = onRescanFolders,
            onUnlinkFolder = onUnlinkFolder
        )
    }

    if (showPrefsSheet) {
        PreferencesBottomSheet(
            preferences = state.preferences,
            onDismiss = { showPrefsSheet = false },
            onDefaultModeChange = onDefaultModeChange,
            onDefaultTypeChange = onDefaultTypeChange,
            onShowGuidesChange = onShowGuidesChange,
            onDimOutsideChange = onDimOutsideChange,
            onAutoRotateWidePanelsChange = onAutoRotateWidePanelsChange,
            onPanelDragToPanChange = onPanelDragToPanChange,
            onThemeModeChange = onThemeModeChange
        )
    }
}

@Composable
private fun QuickDefaultsStrip(
    defaultMode: ReadingMode,
    defaultType: ComicType,
    onModeChange: (ReadingMode) -> Unit,
    onTypeChange: (ComicType) -> Unit
) {
    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "Default Reading Setup",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                ModePillButton(
                    selected = defaultMode == ReadingMode.FULL_PAGE,
                    label = "Normal",
                    icon = Icons.Outlined.FitScreen,
                    onClick = { onModeChange(ReadingMode.FULL_PAGE) },
                    modifier = Modifier
                        .weight(0.9f)
                        .testTag("quick_mode_full")
                )
                ModePillButton(
                    selected = defaultMode == ReadingMode.PANEL_BY_PANEL,
                    label = "Panel",
                    icon = Icons.Outlined.ViewCarousel,
                    onClick = { onModeChange(ReadingMode.PANEL_BY_PANEL) },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("quick_mode_panel")
                )
                ModePillButton(
                    selected = defaultMode == ReadingMode.BUBBLE_ZOOM,
                    label = "Bubble",
                    icon = Icons.Outlined.BubbleChart,
                    onClick = { onModeChange(ReadingMode.BUBBLE_ZOOM) },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("quick_mode_bubble")
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ModePillButton(
                    selected = defaultType == ComicType.COMIC,
                    label = "Comic (L→R)",
                    icon = Icons.Outlined.MenuBook,
                    onClick = { onTypeChange(ComicType.COMIC) },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("quick_type_comic")
                )
                ModePillButton(
                    selected = defaultType == ComicType.MANGA,
                    label = "Manga (R→L)",
                    icon = Icons.Outlined.AutoStories,
                    onClick = { onTypeChange(ComicType.MANGA) },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("quick_type_manga")
                )
            }
        }
    }
}

@Composable
private fun ModePillButton(
    selected: Boolean,
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        modifier = modifier.height(48.dp),
        shape = MaterialTheme.shapes.small,
        color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
        border = BorderStroke(
            width = if (selected) 1.5.dp else 1.dp,
            color = if (selected) MaterialTheme.colorScheme.primary else Color.Transparent
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun ContinueReadingCard(
    book: ComicBookEntity,
    onContinue: () -> Unit,
    onConfigure: () -> Unit
) {
    val mode = book.readingModeEnum()
    val type = book.comicTypeEnum()
    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onContinue)
            .testTag("continue_reading_card")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            BookCoverThumbnail(
                coverPath = book.coverPath,
                title = book.title,
                format = book.format,
                modifier = Modifier
                    .width(76.dp)
                    .aspectRatio(0.68f)
                    .clip(MaterialTheme.shapes.small)
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = "CONTINUE READING",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = book.title,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${mode.label} • ${type.label} (${type.readingDirection.arrowLabel})",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                LinearProgressIndicator(
                    progress = { book.progressFraction },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(5.dp)
                        .clip(CircleShape),
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.surfaceVariant
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Page ${book.currentPage + 1} / ${book.pageCount.coerceAtLeast(1)}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        IconButton(
                            onClick = onConfigure,
                            modifier = Modifier.size(48.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Tune,
                                contentDescription = "Configure ${book.title}"
                            )
                        }
                        Surface(
                            onClick = onContinue,
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.height(40.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.PlayArrow,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onPrimary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = "Resume",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onPrimary
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ComicBookCard(
    book: ComicBookEntity,
    onClick: () -> Unit,
    onOpenSetup: () -> Unit,
    onRequestDelete: () -> Unit
) {
    val mode = book.readingModeEnum()
    val type = book.comicTypeEnum()
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .testTag("comic_book_card")
    ) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(0.70f)
            ) {
                BookCoverThumbnail(
                    coverPath = book.coverPath,
                    title = book.title,
                    format = book.format,
                    modifier = Modifier.fillMaxSize()
                )

                // Top gradient overlay for crisp badges
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .background(
                            Brush.verticalGradient(
                                listOf(Color.Black.copy(alpha = 0.65f), Color.Transparent)
                            )
                        )
                )

                // Format badge
                Surface(
                    color = MaterialTheme.colorScheme.background.copy(alpha = 0.85f),
                    shape = MaterialTheme.shapes.extraSmall,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(8.dp)
                ) {
                    Text(
                        text = book.format,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onBackground,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
                    )
                }

                // Quick mode/type setup button
                Surface(
                    onClick = onOpenSetup,
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.94f),
                    shape = MaterialTheme.shapes.extraSmall,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                        .testTag("book_setup_chip")
                ) {
                    Text(
                        text = "${type.label} ${type.readingDirection.arrowLabel}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp)
                    )
                }

                if (book.currentPage > 0) {
                    LinearProgressIndicator(
                        progress = { book.progressFraction },
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .height(4.dp),
                        color = MaterialTheme.colorScheme.primary,
                        trackColor = Color.Black.copy(alpha = 0.45f)
                    )
                }
            }

            Column(
                modifier = Modifier.padding(start = 10.dp, end = 4.dp, top = 8.dp, bottom = 6.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = book.title,
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(
                        onClick = onRequestDelete,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("delete_book_card_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.DeleteOutline,
                            contentDescription = "Delete ${book.title}",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(end = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = mode.shortLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = if (book.pageCount > 0) "${book.currentPage + 1}/${book.pageCount}" else "—",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun BookCoverThumbnail(
    coverPath: String?,
    title: String,
    format: String,
    modifier: Modifier = Modifier
) {
    val file = coverPath?.let { File(it) }?.takeIf { it.exists() }
    if (file != null) {
        AsyncImage(
            model = file,
            contentDescription = stringResource(R.string.cd_book_cover),
            contentScale = ContentScale.Crop,
            modifier = modifier
        )
    } else {
        Box(
            modifier = modifier.background(
                Brush.linearGradient(
                    listOf(
                        MaterialTheme.colorScheme.surfaceVariant,
                        MaterialTheme.colorScheme.primaryContainer
                    )
                )
            ),
            contentAlignment = Alignment.Center
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.padding(12.dp)
            ) {
                Text(
                    text = format,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}

@Composable
private fun EmptyLibraryState(
    hasLinkedFolders: Boolean,
    defaultMode: ReadingMode,
    defaultType: ComicType,
    onDefaultModeChange: (ReadingMode) -> Unit,
    onDefaultTypeChange: (ComicType) -> Unit,
    onLinkFolder: () -> Unit,
    onOpenSingleFile: () -> Unit,
    onRescanFolders: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Column(
            modifier = Modifier.widthIn(max = 540.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Image(
                painter = painterResource(id = R.drawable.img_empty_library),
                contentDescription = stringResource(R.string.cd_empty_illustration),
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(4f / 3f)
                    .clip(MaterialTheme.shapes.large)
            )

            Text(
                text = if (hasLinkedFolders) "No CBZ or CBR Files Found" else stringResource(R.string.empty_library_title),
                style = MaterialTheme.typography.headlineSmall,
                textAlign = TextAlign.Center
            )

            Text(
                text = stringResource(R.string.empty_library_body),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )

            QuickDefaultsStrip(
                defaultMode = defaultMode,
                defaultType = defaultType,
                onModeChange = onDefaultModeChange,
                onTypeChange = onDefaultTypeChange
            )

            Button(
                onClick = onLinkFolder,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .testTag("empty_link_folder_button")
            ) {
                Icon(
                    imageVector = Icons.Outlined.CreateNewFolder,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(stringResource(R.string.action_link_folder))
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = onOpenSingleFile,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("empty_open_file_button")
                ) {
                    Text(stringResource(R.string.action_open_file))
                }
                if (hasLinkedFolders) {
                    OutlinedButton(
                        onClick = onRescanFolders,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("empty_rescan_button")
                    ) {
                        Text(stringResource(R.string.action_rescan))
                    }
                }
            }
        }
    }
}

private class PersistableOpenDocumentTreeContract : ActivityResultContract<Uri?, Uri?>() {
    override fun createIntent(context: Context, input: Uri?): Intent {
        return Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).apply {
            addFlags(
                Intent.FLAG_GRANT_READ_URI_PERMISSION or
                    Intent.FLAG_GRANT_WRITE_URI_PERMISSION or
                    Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION or
                    Intent.FLAG_GRANT_PREFIX_URI_PERMISSION
            )
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && input != null) {
                putExtra(DocumentsContract.EXTRA_INITIAL_URI, input)
            }
        }
    }

    override fun parseResult(resultCode: Int, intent: Intent?): Uri? {
        return if (resultCode == android.app.Activity.RESULT_OK) intent?.data else null
    }
}

private class PersistableOpenDocumentContract : ActivityResultContract<Array<String>, Uri?>() {
    override fun createIntent(context: Context, input: Array<String>): Intent {
        return Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
            if (input.isNotEmpty()) {
                putExtra(Intent.EXTRA_MIME_TYPES, input)
            }
            addFlags(
                Intent.FLAG_GRANT_READ_URI_PERMISSION or
                    Intent.FLAG_GRANT_WRITE_URI_PERMISSION or
                    Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION
            )
        }
    }

    override fun parseResult(resultCode: Int, intent: Intent?): Uri? {
        return if (resultCode == android.app.Activity.RESULT_OK) intent?.data else null
    }
}

