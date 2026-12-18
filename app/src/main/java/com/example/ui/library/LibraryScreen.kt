package com.example.ui.library

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.CollectionsBookmark
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.outlined.AutoStories
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Coffee
import androidx.compose.material.icons.outlined.CollectionsBookmark
import androidx.compose.material.icons.outlined.CreateNewFolder
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.DoneAll
import androidx.compose.material.icons.outlined.DriveFileMove
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.FilterList
import androidx.compose.material.icons.outlined.FitScreen
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.FolderOff
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.MenuBook
import androidx.compose.material.icons.outlined.MoreHoriz
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.RestartAlt
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.SwapVert
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.ViewCarousel
import com.example.ui.dialogs.CatalogMangaUpdatesApplyMode
import com.example.ui.dialogs.UnifiedCatalogIdentifyDialogs
import com.example.ui.i18n.LocalizedAlertDialog as AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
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
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.size.Precision
import androidx.annotation.StringRes
import com.example.R
import com.example.data.local.CollectionComicEntity
import com.example.data.local.ComicBookEntity
import com.example.data.opds.OpdsConnectionTestResult
import com.example.data.opds.OpdsServer
import com.example.model.AppLanguage
import com.example.model.AppThemeMode
import com.example.model.CollectionFormat
import com.example.model.CollectionStatus
import com.example.model.ComicType
import com.example.model.LibraryViewMode
import com.example.model.PageTurnAnimation
import com.example.model.PanelSwipeAction
import com.example.model.ReadingMode
import com.example.model.ScanPreset
import com.example.ui.collection.CollectionComicEditorSheet
import com.example.ui.collection.CollectionCoverThumbnail
import com.example.ui.collection.CollectionStatusBadge
import com.example.ui.dialogs.LinkMatchingPreviewDialog
import com.example.ui.dialogs.SingleComicLinkDialog
import com.example.ui.i18n.ProvideAppLocale
import kotlinx.coroutines.launch
import java.io.File
import kotlin.math.roundToInt

enum class LibraryTab(
    val label: String,
    @StringRes val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
) {
    READING("Reading", R.string.tab_reading, Icons.Filled.MenuBook, Icons.Outlined.MenuBook, "nav_tab_reading"),
    LIBRARY("Library", R.string.tab_library, Icons.Filled.GridView, Icons.Outlined.GridView, "nav_tab_library"),
    COLLECTION("Tracking", R.string.tab_collection, Icons.Filled.CollectionsBookmark, Icons.Outlined.CollectionsBookmark, "nav_tab_collection"),
    STATS("Stats", R.string.tab_stats, Icons.Filled.BarChart, Icons.Outlined.BarChart, "nav_tab_stats")
}

@Composable
fun LibraryScreen(
    state: LibraryUiState,
    updateState: AppUpdateUiState = AppUpdateUiState(),
    onLinkFolder: (Uri) -> Unit,
    onRescanFolders: () -> Unit,
    onUnlinkFolder: (String) -> Unit,
    onDeleteBook: (ComicBookEntity, Boolean) -> Unit,
    onImportSingleFile: (Uri, (String) -> Unit) -> Unit,
    onOpenBook: (ComicBookEntity) -> Unit,
    onOpenBookSetup: (ComicBookEntity) -> Unit,
    onCloseBookSetup: () -> Unit,
    onUpdateBookSettings: (String, ReadingMode, ComicType, ScanPreset, Float) -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onFilterChange: (LibraryFilter) -> Unit,
    onStatusFilterChange: (LibraryStatusFilter) -> Unit,
    onSortOrderChange: (LibrarySortOrder) -> Unit,
    onLibraryViewModeChange: (LibraryViewMode) -> Unit = {},
    onOpenSeries: (String) -> Unit = {},
    onCloseSeries: () -> Unit = {},
    onMoveBookToSeries: (ComicBookEntity, String) -> Unit = { _, _ -> },
    onRemoveBookFromSeries: (ComicBookEntity) -> Unit = {},
    onRenameSeries: (LibraryDisplayItem.SeriesFolderItem, String) -> Unit = { _, _ -> },
    onResetSeriesGrouping: () -> Unit = {},
    onStartSelection: (ComicBookEntity) -> Unit = {},
    onToggleBookSelection: (ComicBookEntity) -> Unit = {},
    onSelectAllVisible: (List<ComicBookEntity>) -> Unit = {},
    onClearSelection: () -> Unit = {},
    onMoveSelectedToSeries: (List<ComicBookEntity>, String) -> Unit = { _, _ -> },
    onRemoveSelectedFromSeries: (List<ComicBookEntity>) -> Unit = {},
    onMarkSelectedBooksType: (List<ComicBookEntity>, ComicType) -> Unit = { _, _ -> },
    onDeleteSelectedBooks: (List<ComicBookEntity>) -> Unit = {},
    onDefaultModeChange: (ReadingMode) -> Unit,
    onDefaultTypeChange: (ComicType) -> Unit,
    onShowGuidesChange: (Boolean) -> Unit,
    onDimOutsideChange: (Boolean) -> Unit,
    onAutoRotateWidePanelsChange: (Boolean) -> Unit,
    onPanelSwipeActionChange: (PanelSwipeAction) -> Unit,
    onThemeModeChange: (AppThemeMode) -> Unit,
    onAppLanguageChange: (AppLanguage) -> Unit = {},
    onDoubleTapZoomChange: (Float) -> Unit,
    onPageTurnAnimationChange: (PageTurnAnimation) -> Unit,
    onPanelTransitionAnimatedChange: (Boolean) -> Unit,
    onAlwaysShowInPairsChange: (Boolean) -> Unit = {},
    onEInkModeChange: (Boolean) -> Unit = {},
    onKeepScreenOnChange: (Boolean) -> Unit = {},
    onAutoPageBackgroundColorChange: (Boolean) -> Unit = {},
    onAutoMarginCropChange: (Boolean) -> Unit = {},
    onAutoUpdateEnabledChange: (Boolean) -> Unit = {},
    onAutoUpdateWifiOnlyChange: (Boolean) -> Unit = {},
    onCheckForUpdatesNow: () -> Unit = {},
    onUpdateNow: () -> Unit = {},
    onDismissUpdateLater: () -> Unit = {},
    onSkipUpdateVersion: () -> Unit = {},
    onHideUpdateProgress: () -> Unit = {},
    onShowUpdateProgress: () -> Unit = {},
    onCancelUpdateDownload: () -> Unit = {},
    onInstallReadyUpdate: () -> Unit = {},
    onConsumePendingInstallerLaunch: () -> Unit = {},
    onDismissUnknownSourcesDialog: () -> Unit = {},
    onAppResumedForUpdateInstall: () -> Unit = {},
    onBuildApkInstallIntent: (String) -> Intent? = { null },
    onBuildUnknownSourcesSettingsIntent: () -> Intent? = { null },
    onRequestCover: (ComicBookEntity, Int, Int, Boolean) -> Unit = { _, _, _, _ -> },
    onCancelImport: () -> Unit = {},
    onOpenStats: () -> Unit = {},
    onOpenExplore: () -> Unit = {},
    onOpenGuides: () -> Unit = {},
    pendingTabSelection: LibraryTab? = null,
    onConsumePendingTabSelection: () -> Unit = {},
    onSaveComicVineApiKey: (String) -> Unit = {},
    onClearComicVineApiKey: () -> Unit = {},
    onUpdateCollectionComic: (CollectionComicEntity, String, String, String, String, CollectionFormat, CollectionStatus, String?) -> Unit = { _, _, _, _, _, _, _, _ -> },
    onDeleteCollectionComic: (Long) -> Unit = {},
    linkUiState: LibraryLinkUiState = LibraryLinkUiState(),
    onOpenLinkSeries: (LibraryDisplayItem.SeriesFolderItem) -> Unit = {},
    onSelectGuideForSeriesMatch: (com.example.data.local.ReadingGuideEntity) -> Unit = {},
    onConfirmSeriesGuideLinks: (Map<String, String>) -> Unit = {},
    onDismissSeriesLinkDialogs: () -> Unit = {},
    onOpenLinkSingleBook: (ComicBookEntity) -> Unit = {},
    onSelectGuideForSingleBook: (Long) -> Unit = {},
    onConfirmSingleBookLink: (Long, Long) -> Unit = { _, _ -> },
    onDismissSingleBookLinkDialog: () -> Unit = {},
    onSendBackupToOtherDevice: () -> Unit = {},
    onReceiveBackupFromOtherDevice: () -> Unit = {},
    onSendComicToOtherDevice: (ComicBookEntity) -> Unit = {},
    onStartSeriesSelection: (String) -> Unit = {},
    onToggleSeriesSelection: (String) -> Unit = {},
    onSelectAllSeries: (List<String>) -> Unit = {},
    onClearSeriesSelection: () -> Unit = {},
    onMarkSelectedSeriesType: (List<LibraryDisplayItem.SeriesFolderItem>, ComicType) -> Unit = { _, _ -> },
    onStartLinkedGuideSelection: (Long) -> Unit = {},
    onToggleLinkedGuideSelection: (Long) -> Unit = {},
    onSelectAllLinkedGuides: (List<Long>) -> Unit = {},
    onClearLinkedGuideSelection: () -> Unit = {},
    onMarkSelectedLinkedGuidesType: (Set<Long>, ComicType) -> Unit = { _, _ -> },
    onDissolveSelectedSeriesOnly: (List<LibraryDisplayItem.SeriesFolderItem>) -> Unit = {},
    onDeleteSelectedSeriesAndComics: (List<LibraryDisplayItem.SeriesFolderItem>) -> Unit = {},
    onStartReadingSelection: (ComicBookEntity) -> Unit = {},
    onToggleReadingSelection: (ComicBookEntity) -> Unit = {},
    onSelectAllReadingBooks: (List<ComicBookEntity>) -> Unit = {},
    onClearReadingSelection: () -> Unit = {},
    onResetSelectedReadingBooks: (List<ComicBookEntity>, Boolean) -> Unit = { _, _ -> },
    onMarkSelectedReadingBooksAsRead: (List<ComicBookEntity>) -> Unit = {},
    onToggleLibrarySection: (String) -> Unit = {},
    onExpandAllLibraryGroups: () -> Unit = {},
    onCollapseAllLibraryGroups: () -> Unit = {},
    onLibraryDisplayLayoutChange: (com.example.model.LibraryDisplayLayout) -> Unit = {},
    onOpenMultiSelectLinkGuide: (List<ComicBookEntity>) -> Unit = {},
    onDismissMultiSelectLinkGuide: () -> Unit = {},
    onLinkSelectedBooksToExistingGuide: (Long) -> Unit = {},
    onCreateGuideAndLinkSelectedBooks: (String, String) -> Unit = { _, _ -> },
    onConfirmPostGuideSeriesAssignment: (String) -> Unit = {},
    onDismissPostGuideSeriesAssignment: () -> Unit = {},
    onOpenLibraryComicVineSearch: (ComicBookEntity) -> Unit = {},
    onDismissLibraryMissingApiKeyDialog: () -> Unit = {},
    onLibraryComicVineTitleQueryChange: (String) -> Unit = {},
    onLibraryComicVineIssueQueryChange: (String) -> Unit = {},
    onSearchLibraryComicVine: () -> Unit = {},
    onSelectLibraryComicVineResult: (com.example.data.remote.ComicVineIssueSearchResult) -> Unit = {},
    onConfirmLibraryComicVineGuideOption: (com.example.ui.explore.GuideImportOption) -> Unit = {},
    onDismissLibraryComicVineDialogs: () -> Unit = {},
    onOpenLibraryCatalogIdentify: ((List<ComicBookEntity>) -> Unit)? = null,
    onIdentifySeriesCatalog: (LibraryDisplayItem.SeriesFolderItem) -> Unit = {},
    onCatalogSourceChange: (com.example.model.ExploreSource) -> Unit = {},
    onCatalogTitleQueryChange: (String) -> Unit = {},
    onCatalogIssueQueryChange: (String) -> Unit = {},
    onSearchCatalog: () -> Unit = {},
    onSelectCatalogCvIssue: (com.example.data.remote.ComicVineIssueSearchResult) -> Unit = {},
    onSelectCatalogSeries: (com.example.model.RemoteSeriesSummary) -> Unit = {},
    onChooseCatalogMangaUpdatesMode: (CatalogMangaUpdatesApplyMode) -> Unit = {},
    onCatalogChapterFilterChange: (String) -> Unit = {},
    onSelectCatalogMuChapter: (com.example.model.RemoteIssueItem) -> Unit = {},
    onConfirmCatalogMatches: (Map<String, String>) -> Unit = {},
    onConfirmCatalogGuideOption: (com.example.ui.explore.GuideImportOption) -> Unit = {},
    onBackCatalogIdentifyStep: () -> Unit = {},
    onDismissCatalogIdentify: () -> Unit = {},
    collectionContent: @Composable (onOpenSettings: () -> Unit, onShowMessage: (String) -> Unit) -> Unit = { _, _ -> },
    statsContent: @Composable (onOpenSettings: () -> Unit) -> Unit = {},
    opdsServers: List<OpdsServer> = emptyList(),
    onTestOpdsConnection: suspend (url: String, username: String, password: String) -> OpdsConnectionTestResult = { _, _, _ ->
        OpdsConnectionTestResult(success = false)
    },
    onSaveOpdsServer: (name: String, url: String, username: String, password: String) -> Unit = { _, _, _, _ -> },
    onDeleteOpdsServer: (String) -> Unit = {},
    onOpenOpdsServer: (OpdsServer) -> Unit = {},
    onClearStatus: () -> Unit
) {
    val snackbarHostState = remember { SnackbarHostState() }
    val coroutineScope = rememberCoroutineScope()
    var activeTab by rememberSaveable { mutableStateOf(LibraryTab.READING) }
    var showFoldersSheet by remember { mutableStateOf(false) }
    var showPrefsSheet by remember { mutableStateOf(false) }
    var bookToDelete by remember { mutableStateOf<ComicBookEntity?>(null) }
    var booksPendingMultiDelete by remember { mutableStateOf<List<ComicBookEntity>?>(null) }
    var seriesPendingDelete by remember { mutableStateOf<List<LibraryDisplayItem.SeriesFolderItem>?>(null) }
    var readingBooksPendingReset by remember { mutableStateOf<List<ComicBookEntity>?>(null) }
    var booksToMoveSeries by remember { mutableStateOf<List<ComicBookEntity>?>(null) }
    var seriesToRename by remember { mutableStateOf<LibraryDisplayItem.SeriesFolderItem?>(null) }
    var editingCollectionComic by remember { mutableStateOf<CollectionComicEntity?>(null) }
    var pendingLinkedGuidesTypeChange by remember { mutableStateOf<Pair<Set<Long>, ComicType>?>(null) }
    var pendingBooksTypeChange by remember { mutableStateOf<Pair<List<ComicBookEntity>, ComicType>?>(null) }

    val isSelectionMode = state.selectedBookUris.isNotEmpty()
    val isSeriesSelectionMode = state.selectedSeriesKeys.isNotEmpty()
    val isLinkedGuideSelectionMode = state.selectedLinkedGuideIds.isNotEmpty()
    val isReadingSelectionMode = state.selectedReadingBookUris.isNotEmpty()

    val selectedBooks = remember(state.books, state.selectedBookUris) {
        if (state.selectedBookUris.isEmpty()) {
            emptyList()
        } else {
            state.books.filter { it.documentUri in state.selectedBookUris }
        }
    }
    val effectiveSelectedBooksTypeResolution = remember(selectedBooks, state.selectedBooksTypeResolution) {
        if (selectedBooks.isEmpty()) {
            SelectedBooksTypeResolution()
        } else if (state.selectedBooksTypeResolution.selectedCount == selectedBooks.size) {
            state.selectedBooksTypeResolution
        } else {
            resolveSelectedBooksComicType(selectedBooks)
        }
    }
    val selectedSeriesItems = remember(state.seriesGridItems, state.selectedSeriesKeys) {
        if (state.selectedSeriesKeys.isEmpty()) {
            emptyList()
        } else {
            state.seriesGridItems
                .filterIsInstance<LibraryDisplayItem.SeriesFolderItem>()
                .filter { it.seriesKey in state.selectedSeriesKeys }
        }
    }
    val selectedLinkedGuideBooks = remember(state.books, state.selectedLinkedGuidesTypeResolution.linkedBookUris) {
        val uris = state.selectedLinkedGuidesTypeResolution.linkedBookUris
        if (uris.isEmpty()) {
            emptyList()
        } else {
            val uriSet = uris.toHashSet()
            state.books.filter { it.documentUri in uriSet }
        }
    }
    val selectedReadingBooks = remember(state.readingBooks, state.selectedReadingBookUris) {
        if (state.selectedReadingBookUris.isEmpty()) {
            emptyList()
        } else {
            state.readingBooks.filter { it.documentUri in state.selectedReadingBookUris }
        }
    }

    LaunchedEffect(pendingTabSelection) {
        if (pendingTabSelection != null) {
            activeTab = pendingTabSelection
            onConsumePendingTabSelection()
        }
    }

    LaunchedEffect(activeTab) {
        onClearSelection()
        onClearSeriesSelection()
        onClearLinkedGuideSelection()
        onClearReadingSelection()
    }

    val inSeriesDetail = activeTab == LibraryTab.LIBRARY && state.selectedSeries != null

    BackHandler(enabled = inSeriesDetail) {
        onCloseSeries()
    }

    BackHandler(enabled = !inSeriesDetail && activeTab != LibraryTab.READING) {
        activeTab = LibraryTab.READING
    }

    // Last BackHandler in composition wins: pressing Back exits multi-select first
    BackHandler(
        enabled = isSelectionMode || isSeriesSelectionMode || isLinkedGuideSelectionMode || isReadingSelectionMode
    ) {
        if (isSelectionMode) onClearSelection()
        if (isSeriesSelectionMode) onClearSeriesSelection()
        if (isLinkedGuideSelectionMode) onClearLinkedGuideSelection()
        if (isReadingSelectionMode) onClearReadingSelection()
    }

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

    LaunchedEffect(updateState.pendingInstallerLaunch, updateState.readyApkPath) {
        val path = updateState.readyApkPath
        if (updateState.pendingInstallerLaunch && !path.isNullOrBlank()) {
            onConsumePendingInstallerLaunch()
            onBuildApkInstallIntent(path)?.let { intent ->
                runCatching { context.startActivity(intent) }
            }
        }
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, updateState.showUnknownSourcesPermissionDialog) {
        if (!updateState.showUnknownSourcesPermissionDialog) {
            onDispose { }
        } else {
            val observer = LifecycleEventObserver { _, event ->
                if (event == Lifecycle.Event.ON_RESUME) {
                    onAppResumedForUpdateInstall()
                }
            }
            lifecycleOwner.lifecycle.addObserver(observer)
            onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
        }
    }

    CompositionLocalProvider(LocalLinkedCoverUrls provides state.linkedCoverUrlsByUri) {
    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = {
            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier
                    .navigationBarsPadding()
                    .padding(bottom = 84.dp)
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                if (state.isScanning || state.importProgress.isImporting) {
                    ImportProgressBanner(
                        progress = state.importProgress,
                        onCancel = onCancelImport,
                        modifier = Modifier
                            .fillMaxWidth()
                            .statusBarsPadding()
                    )
                }

                if (updateState.isDownloading && !updateState.showDownloadProgressDialog) {
                    UpdateBackgroundBanner(
                        versionTag = updateState.downloadingVersionTag ?: "",
                        progress = updateState.downloadProgress,
                        onOpenDialog = onShowUpdateProgress,
                        onCancel = onCancelUpdateDownload,
                        modifier = Modifier
                            .fillMaxWidth()
                            .then(
                                if (state.isScanning || state.importProgress.isImporting) Modifier
                                else Modifier.statusBarsPadding()
                            )
                    )
                }

                when (activeTab) {
                    LibraryTab.LIBRARY -> {
                        LibraryHomeContent(
                            state = state,
                            selectedBooks = selectedBooks,
                            selectedSeriesItems = selectedSeriesItems,
                            onRescanFolders = onRescanFolders,
                            onOpenFoldersSheet = { showFoldersSheet = true },
                            onOpenPrefsSheet = { showPrefsSheet = true },
                            onSearchQueryChange = onSearchQueryChange,
                            onFilterChange = onFilterChange,
                            onSortOrderChange = onSortOrderChange,
                            onOpenSeries = onOpenSeries,
                            onCloseSeries = onCloseSeries,
                            onRenameSeriesClick = { seriesToRename = it },
                            onLinkSeriesClick = onOpenLinkSeries,
                            onIdentifySeriesClick = onIdentifySeriesCatalog,
                            onStartSelection = onStartSelection,
                            onToggleBookSelection = onToggleBookSelection,
                            onSelectAllVisible = onSelectAllVisible,
                            onClearSelection = onClearSelection,
                            onAssignSelectedToSeries = {
                                if (selectedBooks.isNotEmpty()) {
                                    booksToMoveSeries = selectedBooks
                                }
                            },
                            onLinkSelectedToGuide = {
                                if (selectedBooks.isNotEmpty()) {
                                    onOpenMultiSelectLinkGuide(selectedBooks)
                                }
                            },
                            onSearchSelectedOnComicVine = {
                                if (onOpenLibraryCatalogIdentify != null) {
                                    if (selectedBooks.isNotEmpty()) {
                                        onOpenLibraryCatalogIdentify(selectedBooks)
                                    }
                                } else if (selectedBooks.size == 1) {
                                    onOpenLibraryComicVineSearch(selectedBooks.first())
                                }
                            },
                            onRemoveSelectedFromSeries = {
                                if (selectedBooks.isNotEmpty()) {
                                    onRemoveSelectedFromSeries(selectedBooks)
                                }
                            },
                            selectedBooksTypeState = effectiveSelectedBooksTypeResolution.detectedState,
                            onRequestMarkSelectedBooksType = { targetType ->
                                if (selectedBooks.isNotEmpty()) {
                                    if (effectiveSelectedBooksTypeResolution.willChangeAnyBook(targetType)) {
                                        pendingBooksTypeChange = selectedBooks to targetType
                                    } else {
                                        onMarkSelectedBooksType(selectedBooks, targetType)
                                    }
                                }
                            },
                            onDeleteSelected = {
                                if (selectedBooks.isNotEmpty()) {
                                    booksPendingMultiDelete = selectedBooks
                                }
                            },
                            onStartSeriesSelection = onStartSeriesSelection,
                            onToggleSeriesSelection = onToggleSeriesSelection,
                            onSelectAllSeries = onSelectAllSeries,
                            onClearSeriesSelection = onClearSeriesSelection,
                            onMarkSelectedSeriesType = { type ->
                                if (selectedSeriesItems.isNotEmpty()) {
                                    onMarkSelectedSeriesType(selectedSeriesItems, type)
                                }
                            },
                            onIdentifySelectedSeriesCatalog = if (selectedSeriesItems.size == 1) {
                                { onIdentifySeriesCatalog(selectedSeriesItems.first()) }
                            } else {
                                null
                            },
                            onRequestDeleteSelectedSeries = {
                                if (selectedSeriesItems.isNotEmpty()) {
                                    seriesPendingDelete = selectedSeriesItems
                                }
                            },
                            onStartLinkedGuideSelection = onStartLinkedGuideSelection,
                            onToggleLinkedGuideSelection = onToggleLinkedGuideSelection,
                            onSelectAllLinkedGuides = onSelectAllLinkedGuides,
                            onClearLinkedGuideSelection = onClearLinkedGuideSelection,
                            onRequestMarkSelectedLinkedGuidesType = { targetType ->
                                val targetIds = state.selectedLinkedGuideIds
                                if (targetIds.isNotEmpty()) {
                                    if (state.selectedLinkedGuidesTypeResolution.willChangeAnyIssue(targetType)) {
                                        pendingLinkedGuidesTypeChange = targetIds to targetType
                                    } else {
                                        onMarkSelectedLinkedGuidesType(targetIds, targetType)
                                    }
                                }
                            },
                            onRequestDeleteSelectedLinkedGuides = {
                                if (selectedLinkedGuideBooks.isNotEmpty()) {
                                    booksPendingMultiDelete = selectedLinkedGuideBooks
                                }
                            },
                            onToggleLibrarySection = onToggleLibrarySection,
                            onExpandAllLibraryGroups = onExpandAllLibraryGroups,
                            onCollapseAllLibraryGroups = onCollapseAllLibraryGroups,
                            onLibraryDisplayLayoutChange = onLibraryDisplayLayoutChange,
                            onDefaultModeChange = onDefaultModeChange,
                            onDefaultTypeChange = onDefaultTypeChange,
                            onLinkFolder = { folderPickerLauncher.launch(null) },
                            onOpenSingleFile = { singleFileLauncher.launch(arrayOf("*/*")) },
                            onOpenBook = onOpenBook,
                            onOpenBookSetup = onOpenBookSetup,
                            onRequestCover = onRequestCover
                        )
                    }

                    LibraryTab.READING -> {
                        ReadingTabContent(
                            state = state,
                            selectedReadingBooks = selectedReadingBooks,
                            onOpenPrefsSheet = { showPrefsSheet = true },
                            onOpenBook = onOpenBook,
                            onOpenBookSetup = onOpenBookSetup,
                            onRequestCover = onRequestCover,
                            onGoToLibrary = { activeTab = LibraryTab.LIBRARY },
                            onStartReadingSelection = onStartReadingSelection,
                            onToggleReadingSelection = onToggleReadingSelection,
                            onSelectAllReadingBooks = onSelectAllReadingBooks,
                            onClearReadingSelection = onClearReadingSelection,
                            onRequestResetSelected = {
                                if (selectedReadingBooks.isNotEmpty()) {
                                    readingBooksPendingReset = selectedReadingBooks
                                }
                            },
                            onMarkSelectedAsRead = {
                                if (selectedReadingBooks.isNotEmpty()) {
                                    onMarkSelectedReadingBooksAsRead(selectedReadingBooks)
                                }
                            }
                        )
                    }

                    LibraryTab.COLLECTION -> {
                        collectionContent(
                            { showPrefsSheet = true },
                            { msg -> coroutineScope.launch { snackbarHostState.showSnackbar(msg) } }
                        )
                    }

                    LibraryTab.STATS -> {
                        statsContent { showPrefsSheet = true }
                    }
                }
            }

            // Floating Pill Bottom Navigation (dimmed & disabled during Reading or Library selection mode)
            val isSelectionLockActive =
                (activeTab == LibraryTab.READING && isReadingSelectionMode) ||
                    (activeTab == LibraryTab.LIBRARY && (isSelectionMode || isSeriesSelectionMode || isLinkedGuideSelectionMode))
            FloatingBottomNavigationPill(
                activeTab = activeTab,
                enabled = !isSelectionLockActive,
                onSelectTab = { newTab ->
                    if (isSelectionMode && newTab != activeTab) {
                        onClearSelection()
                    }
                    if (isSeriesSelectionMode && newTab != activeTab) {
                        onClearSeriesSelection()
                    }
                    if (isLinkedGuideSelectionMode && newTab != activeTab) {
                        onClearLinkedGuideSelection()
                    }
                    if (isReadingSelectionMode && newTab != activeTab) {
                        onClearReadingSelection()
                    }
                    if (newTab == activeTab && newTab == LibraryTab.LIBRARY && state.selectedSeries != null) {
                        onCloseSeries()
                    } else if (newTab != LibraryTab.LIBRARY && state.selectedSeries != null) {
                        onCloseSeries()
                    }
                    activeTab = newTab
                },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 12.dp)
            )
        }
    }
    }

    state.bookForSetup?.let { book ->
        val currentSeries = state.bookSeriesLookup[book.documentUri]
        val canRemove = !book.seriesExcluded &&
            (currentSeries != null || !book.manualSeriesName.isNullOrBlank())
        BookSetupBottomSheet(
            book = book,
            currentSeriesName = currentSeries,
            canRemoveFromSeries = canRemove,
            onDismiss = onCloseBookSetup,
            onSaveOnly = { mode, type, preset, contrast ->
                onUpdateBookSettings(book.documentUri, mode, type, preset, contrast)
            },
            onSaveAndRead = { mode, type, preset, contrast ->
                onUpdateBookSettings(book.documentUri, mode, type, preset, contrast)
                onOpenBook(
                    book.copy(
                        readingMode = mode.name,
                        comicType = type.name,
                        scanPreset = preset.name,
                        scanContrast = contrast
                    )
                )
            },
            onRequestMoveToSeries = {
                onCloseBookSetup()
                booksToMoveSeries = listOf(book)
            },
            onRemoveFromSeries = {
                onRemoveBookFromSeries(book)
            },
            onRequestLinkToGuide = {
                onCloseBookSetup()
                onOpenLinkSingleBook(book)
            },
            onSendToOtherDevice = {
                onCloseBookSetup()
                onSendComicToOtherDevice(book)
            },
            onRequestDelete = {
                onCloseBookSetup()
                bookToDelete = book
            }
        )
    }

    booksToMoveSeries?.takeIf { it.isNotEmpty() }?.let { targets ->
        val distinctSeries = targets.map { state.bookSeriesLookup[it.documentUri] }.distinct()
        val sharedSeriesName = if (distinctSeries.size == 1) distinctSeries.first() else null
        MoveToSeriesDialog(
            targetBooks = targets,
            currentSeriesName = sharedSeriesName,
            availableSeries = state.availableSeries,
            onDismiss = { booksToMoveSeries = null },
            onConfirmMove = { seriesName ->
                if (targets.size == 1 && !isSelectionMode) {
                    onMoveBookToSeries(targets.first(), seriesName)
                } else {
                    onMoveSelectedToSeries(targets, seriesName)
                }
                booksToMoveSeries = null
            }
        )
    }

    seriesToRename?.let { targetSeries ->
        RenameSeriesDialog(
            series = targetSeries,
            onDismiss = { seriesToRename = null },
            onConfirmRename = { newName ->
                onRenameSeries(targetSeries, newName)
                seriesToRename = null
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

    booksPendingMultiDelete?.takeIf { it.isNotEmpty() }?.let { targets ->
        DeleteSelectedBooksDialog(
            books = targets,
            onDismiss = { booksPendingMultiDelete = null },
            onConfirmDelete = {
                onDeleteSelectedBooks(targets)
                booksPendingMultiDelete = null
            }
        )
    }

    seriesPendingDelete?.takeIf { it.isNotEmpty() }?.let { targets ->
        val totalBooks = remember(targets) {
            targets.flatMap { it.books }.distinctBy { it.documentUri }.size
        }
        DeleteSelectedSeriesDialog(
            seriesCount = targets.size,
            totalBooksCount = totalBooks,
            onDismiss = { seriesPendingDelete = null },
            onDissolveSeriesOnly = {
                onDissolveSelectedSeriesOnly(targets)
                seriesPendingDelete = null
            },
            onDeleteSeriesAndComics = {
                onDeleteSelectedSeriesAndComics(targets)
                seriesPendingDelete = null
            }
        )
    }

    pendingBooksTypeChange?.let { (targetBooks, targetType) ->
        val typeLabel = stringResource(targetType.labelRes)
        val count = targetBooks.size
        val titleText = if (count == 1) {
            stringResource(R.string.books_type_change_dialog_title_one, typeLabel)
        } else {
            stringResource(R.string.books_type_change_dialog_title_many, count, typeLabel)
        }
        val bodyText = if (count == 1) {
            stringResource(R.string.books_type_change_dialog_body_one, typeLabel)
        } else {
            stringResource(R.string.books_type_change_dialog_body_many, count, typeLabel)
        }
        AlertDialog(
            onDismissRequest = { pendingBooksTypeChange = null },
            title = {
                Text(
                    text = titleText,
                    modifier = Modifier.testTag("confirm_change_books_type_title")
                )
            },
            text = { Text(text = bodyText) },
            confirmButton = {
                Button(
                    onClick = {
                        pendingBooksTypeChange = null
                        onMarkSelectedBooksType(targetBooks, targetType)
                    },
                    modifier = Modifier.testTag("confirm_change_books_type_accept")
                ) {
                    Text(stringResource(R.string.action_accept))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { pendingBooksTypeChange = null },
                    modifier = Modifier.testTag("confirm_change_books_type_cancel")
                ) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
            modifier = Modifier.testTag("confirm_change_books_type_dialog")
        )
    }

    pendingLinkedGuidesTypeChange?.let { (targetGuideIds, targetType) ->
        val typeLabel = stringResource(targetType.labelRes)
        val titleText = if (targetGuideIds.size == 1) {
            stringResource(R.string.series_type_change_dialog_title, typeLabel)
        } else {
            stringResource(R.string.series_type_change_dialog_title_plural, targetGuideIds.size, typeLabel)
        }
        val affectedCount = state.selectedLinkedGuidesTypeResolution.totalLinkedCount
        AlertDialog(
            onDismissRequest = { pendingLinkedGuidesTypeChange = null },
            title = {
                Text(
                    text = titleText,
                    modifier = Modifier.testTag("confirm_change_series_type_title")
                )
            },
            text = {
                Text(
                    text = stringResource(R.string.series_type_change_dialog_body, affectedCount, typeLabel)
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        pendingLinkedGuidesTypeChange = null
                        onMarkSelectedLinkedGuidesType(targetGuideIds, targetType)
                    },
                    modifier = Modifier.testTag("confirm_change_series_type_accept")
                ) {
                    Text(stringResource(R.string.action_accept))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { pendingLinkedGuidesTypeChange = null },
                    modifier = Modifier.testTag("confirm_change_series_type_cancel")
                ) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
            modifier = Modifier.testTag("confirm_change_series_type_dialog")
        )
    }

    readingBooksPendingReset?.takeIf { it.isNotEmpty() }?.let { targets ->
        ResetReadingBooksDialog(
            count = targets.size,
            onDismiss = { readingBooksPendingReset = null },
            onConfirm = { alsoResetStats ->
                onResetSelectedReadingBooks(targets, alsoResetStats)
                readingBooksPendingReset = null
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
            onUnlinkFolder = onUnlinkFolder,
            opdsServers = opdsServers,
            onTestOpdsConnection = onTestOpdsConnection,
            onSaveOpdsServer = onSaveOpdsServer,
            onDeleteOpdsServer = onDeleteOpdsServer,
            onOpenOpdsServer = { server ->
                showFoldersSheet = false
                onOpenOpdsServer(server)
            }
        )
    }

    if (showPrefsSheet) {
        PreferencesBottomSheet(
            preferences = state.preferences,
            updateState = updateState,
            onDismiss = { showPrefsSheet = false },
            onDefaultModeChange = onDefaultModeChange,
            onDefaultTypeChange = onDefaultTypeChange,
            onShowGuidesChange = onShowGuidesChange,
            onDimOutsideChange = onDimOutsideChange,
            onAutoRotateWidePanelsChange = onAutoRotateWidePanelsChange,
            onPanelSwipeActionChange = onPanelSwipeActionChange,
            onThemeModeChange = onThemeModeChange,
            onAppLanguageChange = onAppLanguageChange,
            onDoubleTapZoomChange = onDoubleTapZoomChange,
            onPageTurnAnimationChange = onPageTurnAnimationChange,
            onPanelTransitionAnimatedChange = onPanelTransitionAnimatedChange,
            onAlwaysShowInPairsChange = onAlwaysShowInPairsChange,
            onEInkModeChange = onEInkModeChange,
            onKeepScreenOnChange = onKeepScreenOnChange,
            onAutoPageBackgroundColorChange = onAutoPageBackgroundColorChange,
            onAutoMarginCropChange = onAutoMarginCropChange,
            onAutoUpdateEnabledChange = onAutoUpdateEnabledChange,
            onAutoUpdateWifiOnlyChange = onAutoUpdateWifiOnlyChange,
            onCheckForUpdatesNow = onCheckForUpdatesNow,
            onInstallReadyUpdate = {
                showPrefsSheet = false
                onInstallReadyUpdate()
            },
            onResetSeriesGrouping = onResetSeriesGrouping,
            hasComicVineApiKey = state.hasComicVineApiKey,
            maskedComicVineApiKeyHint = state.maskedComicVineApiKeyHint,
            onSaveComicVineApiKey = onSaveComicVineApiKey,
            onClearComicVineApiKey = onClearComicVineApiKey,
            onSendBackupToOtherDevice = onSendBackupToOtherDevice,
            onReceiveBackupFromOtherDevice = onReceiveBackupFromOtherDevice
        )
    }

    editingCollectionComic?.let { colComic ->
        val fresh = state.collectionReadingNow.firstOrNull { it.id == colComic.id } ?: colComic
        CollectionComicEditorSheet(
            existingComic = fresh,
            onDismiss = { editingCollectionComic = null },
            onSave = { title, num, pub, series, fmt, status, customCover ->
                onUpdateCollectionComic(fresh, title, num, pub, series, fmt, status, customCover)
                editingCollectionComic = null
            },
            onDelete = { comicId ->
                onDeleteCollectionComic(comicId)
                editingCollectionComic = null
            }
        )
    }

    val availableRelease = updateState.availableRelease
    if (updateState.showAvailableDialog && availableRelease != null) {
        UpdateAvailableDialog(
            release = availableRelease,
            onUpdateNow = onUpdateNow,
            onLater = onDismissUpdateLater,
            onSkipVersion = onSkipUpdateVersion
        )
    }

    if (updateState.isDownloading && updateState.showDownloadProgressDialog) {
        UpdateDownloadProgressDialog(
            versionTag = updateState.downloadingVersionTag ?: availableRelease?.tagName ?: "",
            progress = updateState.downloadProgress,
            downloadedBytes = updateState.downloadedBytes,
            totalBytes = updateState.totalBytes,
            onHideInBackground = onHideUpdateProgress,
            onCancel = onCancelUpdateDownload
        )
    }

    if (updateState.showUnknownSourcesPermissionDialog) {
        InstallPermissionDialog(
            onOpenSettings = {
                onBuildUnknownSourcesSettingsIntent()?.let { intent ->
                    runCatching { context.startActivity(intent) }
                }
            },
            onDismiss = onDismissUnknownSourcesDialog
        )
    }

    if (linkUiState.showPickGuideForSeries && linkUiState.linkingSeries != null) {
        AlertDialog(
            onDismissRequest = onDismissSeriesLinkDialogs,
            title = { Text(stringResource(R.string.dialog_pick_guide_title)) },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 360.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = stringResource(R.string.dialog_pick_guide_series_label, linkUiState.linkingSeries.displayName),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    LazyColumn(
                        modifier = Modifier.fillMaxWidth().weight(1f, fill = false),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        items(
                            items = linkUiState.availableGuides,
                            key = { it.id }
                        ) { guide ->
                            Surface(
                                onClick = { onSelectGuideForSeriesMatch(guide) },
                                shape = RoundedCornerShape(8.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("pick_guide_for_series_${guide.id}")
                            ) {
                                Column(modifier = Modifier.padding(12.dp)) {
                                    Text(
                                        text = guide.name,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    val meta = listOf(guide.publisher, guide.seriesName)
                                        .filter { it.isNotBlank() }
                                        .joinToString(" • ")
                                    if (meta.isNotBlank()) {
                                        Text(
                                            text = meta,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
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
                TextButton(
                    onClick = onDismissSeriesLinkDialogs,
                    modifier = Modifier.testTag("pick_guide_cancel_button")
                ) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }

    if (linkUiState.showSeriesMatchingPreview) {
        LinkMatchingPreviewDialog(
            proposals = linkUiState.seriesMatchProposals,
            availableBooks = linkUiState.seriesMatchBooks,
            showCreateGuideOption = false,
            onDismiss = onDismissSeriesLinkDialogs,
            onConfirm = { matches, _ -> onConfirmSeriesGuideLinks(matches) }
        )
    }

    linkUiState.linkingSingleBook?.let { singleBook ->
        SingleComicLinkDialog(
            comicTitle = singleBook.fileName.ifBlank { singleBook.title },
            guides = linkUiState.availableGuides,
            stepsForSelectedGuide = linkUiState.stepsForSelectedGuide,
            selectedGuideId = linkUiState.selectedGuideIdForSingleBook,
            onSelectGuide = onSelectGuideForSingleBook,
            onDismiss = onDismissSingleBookLinkDialog,
            onConfirmLink = onConfirmSingleBookLink
        )
    }

    if (linkUiState.showMultiLinkGuideDialog && linkUiState.multiLinkBooks.isNotEmpty()) {
        MultiSelectLinkToGuideDialog(
            books = linkUiState.multiLinkBooks,
            availableGuides = linkUiState.availableGuides,
            eInkMode = state.preferences.eInkMode,
            onDismiss = onDismissMultiSelectLinkGuide,
            onLinkToExistingGuide = onLinkSelectedBooksToExistingGuide,
            onCreateAndLinkGuide = onCreateGuideAndLinkSelectedBooks
        )
    }

    linkUiState.pendingSeriesAssignment?.let { prompt ->
        AssignSeriesAfterGuideLinkDialog(
            prompt = prompt,
            availableSeries = state.availableSeries,
            eInkMode = state.preferences.eInkMode,
            onAssignToSeries = onConfirmPostGuideSeriesAssignment,
            onSkip = onDismissPostGuideSeriesAssignment
        )
    }

    if (linkUiState.showMissingApiKeyDialog) {
        com.example.ui.detail.ComicDetailMissingApiKeyDialog(
            onOpenSettings = { showPrefsSheet = true },
            onDismiss = onDismissLibraryMissingApiKeyDialog
        )
    }

    if (linkUiState.showComicVineSearchDialog) {
        com.example.ui.detail.ComicDetailComicVineSearchDialog(
            titleQuery = linkUiState.comicVineTitleQuery,
            issueQuery = linkUiState.comicVineIssueQuery,
            isSearching = linkUiState.isSearchingComicVine,
            hasSearched = linkUiState.hasSearchedComicVine,
            errorMessage = linkUiState.comicVineSearchError,
            results = linkUiState.comicVineSearchResults,
            eInkMode = state.preferences.eInkMode,
            onTitleQueryChange = onLibraryComicVineTitleQueryChange,
            onIssueQueryChange = onLibraryComicVineIssueQueryChange,
            onSearch = onSearchLibraryComicVine,
            onSelectResult = onSelectLibraryComicVineResult,
            onDismiss = onDismissLibraryComicVineDialogs
        )
    }

    val pendingLibraryCvResult = linkUiState.pendingComicVineResult
    if (linkUiState.showComicVineGuideChoiceDialog && pendingLibraryCvResult != null) {
        com.example.ui.detail.ComicDetailGuideChoiceDialog(
            result = pendingLibraryCvResult,
            existingGuides = linkUiState.availableGuides,
            eInkMode = state.preferences.eInkMode,
            onConfirm = onConfirmLibraryComicVineGuideOption,
            onDismiss = onDismissLibraryComicVineDialogs
        )
    }

    UnifiedCatalogIdentifyDialogs(
        state = linkUiState.catalogIdentifyState,
        eInkMode = state.preferences.eInkMode,
        onSourceChange = onCatalogSourceChange,
        onTitleQueryChange = onCatalogTitleQueryChange,
        onIssueQueryChange = onCatalogIssueQueryChange,
        onSearch = onSearchCatalog,
        onSelectCvIssue = onSelectCatalogCvIssue,
        onSelectSeries = onSelectCatalogSeries,
        onChooseMangaUpdatesMode = onChooseCatalogMangaUpdatesMode,
        onChapterFilterQueryChange = onCatalogChapterFilterChange,
        onSelectMuChapter = onSelectCatalogMuChapter,
        onConfirmMatches = onConfirmCatalogMatches,
        onConfirmGuideOption = onConfirmCatalogGuideOption,
        onBackStep = onBackCatalogIdentifyStep,
        onOpenSettings = {
            onDismissCatalogIdentify()
            showPrefsSheet = true
        },
        onDismiss = onDismissCatalogIdentify
    )
}

@Composable
private fun UpdateBackgroundBanner(
    versionTag: String,
    progress: Float?,
    onOpenDialog: () -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    Surface(
        color = colorScheme.surfaceVariant,
        tonalElevation = 2.dp,
        modifier = modifier.clickable(onClick = onOpenDialog)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 8.dp, top = 6.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = stringResource(R.string.update_banner_downloading, versionTag),
                    style = MaterialTheme.typography.labelMedium,
                    color = colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                TextButton(onClick = onCancel) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
            if (progress != null) {
                LinearProgressIndicator(
                    progress = { progress.coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth(),
                    color = colorScheme.primary
                )
            } else {
                LinearProgressIndicator(
                    modifier = Modifier.fillMaxWidth(),
                    color = colorScheme.primary
                )
            }
        }
    }
}

@Composable
private fun ImportProgressBanner(
    progress: com.example.data.repository.ImportProgressState,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    val defaultPhase = stringResource(R.string.library_import_default_phase)
    val foundSuffix = if (progress.totalCount <= 0 && progress.discoveredCount > 0) {
        stringResource(R.string.library_import_found_suffix, progress.discoveredCount)
    } else {
        ""
    }
    Surface(
        color = colorScheme.surfaceVariant,
        tonalElevation = 2.dp,
        modifier = modifier
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 8.dp, top = 6.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                val statusText = buildString {
                    if (progress.phaseLabel.isNotBlank()) {
                        append(progress.phaseLabel)
                    } else {
                        append(defaultPhase)
                    }
                    if (progress.folderName.isNotBlank()) {
                        append(" • ")
                        append(progress.folderName)
                    }
                    if (progress.totalCount > 0) {
                        append(" (${progress.processedCount}/${progress.totalCount})")
                    } else if (foundSuffix.isNotEmpty()) {
                        append(foundSuffix)
                    }
                }
                Text(
                    text = statusText,
                    style = MaterialTheme.typography.labelMedium,
                    color = colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                TextButton(
                    onClick = onCancel,
                    modifier = Modifier.testTag("cancel_import_button")
                ) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
            val fraction = progress.fraction
            if (fraction != null) {
                LinearProgressIndicator(
                    progress = { fraction },
                    modifier = Modifier.fillMaxWidth(),
                    color = colorScheme.primary
                )
            } else {
                LinearProgressIndicator(
                    modifier = Modifier.fillMaxWidth(),
                    color = colorScheme.primary
                )
            }
        }
    }
}

@Composable
private fun LibraryScreenHeader(
    title: String,
    showRescan: Boolean,
    isScanning: Boolean,
    onRescanFolders: () -> Unit,
    onOpenFoldersSheet: (() -> Unit)?,
    onOpenPrefsSheet: () -> Unit,
    enabled: Boolean = true
) {
    val colorScheme = MaterialTheme.colorScheme
    val context = LocalContext.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(start = 18.dp, end = 12.dp, top = 12.dp, bottom = 6.dp)
            .alpha(if (enabled) 1f else 0.38f),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.displaySmall,
            fontWeight = FontWeight.Bold,
            color = colorScheme.onBackground,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            if (showRescan) {
                IconButton(
                    onClick = onRescanFolders,
                    enabled = enabled && !isScanning,
                    modifier = Modifier.testTag("rescan_folders_button")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Refresh,
                        contentDescription = stringResource(R.string.cd_rescan_folders),
                        tint = colorScheme.onSurfaceVariant
                    )
                }
            }
            if (onOpenFoldersSheet != null) {
                IconButton(
                    onClick = onOpenFoldersSheet,
                    enabled = enabled,
                    modifier = Modifier.testTag("manage_folders_button")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.FolderOpen,
                        contentDescription = stringResource(R.string.action_manage_folders),
                        tint = colorScheme.onSurfaceVariant
                    )
                }
            }
            IconButton(
                onClick = {
                    val intent = Intent(
                        Intent.ACTION_VIEW,
                        Uri.parse("https://buymeacoffee.com/uliesis")
                    ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    runCatching { context.startActivity(intent) }
                },
                enabled = enabled,
                modifier = Modifier.testTag("reading_buy_me_a_coffee_button")
            ) {
                Icon(
                    imageVector = Icons.Outlined.Coffee,
                    contentDescription = stringResource(R.string.prefs_buy_me_a_coffee),
                    tint = colorScheme.onSurfaceVariant
                )
            }
            IconButton(
                onClick = onOpenPrefsSheet,
                enabled = enabled,
                modifier = Modifier.testTag("preferences_button")
            ) {
                Icon(
                    imageVector = Icons.Outlined.Tune,
                    contentDescription = stringResource(R.string.cd_settings),
                    tint = colorScheme.primary
                )
            }
        }
    }
}

@Composable
private fun CompactLibraryHeader(
    title: String,
    summaryText: String?,
    onOpenFoldersSheet: (() -> Unit)?,
    onOpenPrefsSheet: () -> Unit,
    enabled: Boolean = true
) {
    val colorScheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(start = 16.dp, end = 8.dp, top = 6.dp, bottom = 4.dp)
            .alpha(if (enabled) 1f else 0.38f),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .padding(end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.displaySmall,
                fontWeight = FontWeight.Bold,
                color = colorScheme.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (!summaryText.isNullOrBlank()) {
                Surface(
                    shape = CircleShape,
                    color = colorScheme.surfaceVariant,
                    border = BorderStroke(1.dp, colorScheme.outlineVariant),
                    modifier = Modifier.weight(1f, fill = false)
                ) {
                    Text(
                        text = summaryText,
                        style = MaterialTheme.typography.labelSmall,
                        color = colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                    )
                }
            }
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(0.dp)
        ) {
            if (onOpenFoldersSheet != null) {
                IconButton(
                    onClick = onOpenFoldersSheet,
                    enabled = enabled,
                    modifier = Modifier.testTag("manage_folders_button")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.FolderOpen,
                        contentDescription = stringResource(R.string.action_manage_folders),
                        tint = colorScheme.onSurfaceVariant
                    )
                }
            }
            IconButton(
                onClick = onOpenPrefsSheet,
                enabled = enabled,
                modifier = Modifier.testTag("preferences_button")
            ) {
                Icon(
                    imageVector = Icons.Outlined.Tune,
                    contentDescription = stringResource(R.string.cd_settings),
                    tint = colorScheme.primary
                )
            }
        }
    }
}

@Composable
private fun FloatingMultiSelectCard(
    countText: String,
    countTestTag: String,
    selectAllEnabled: Boolean,
    selectAllTestTag: String,
    cancelTestTag: String,
    cardTestTag: String,
    eInkMode: Boolean,
    onSelectAll: () -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
    actionsContent: @Composable () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val isDark = colorScheme.background.luminance() < 0.5f
    val eInkPaper = if (isDark) Color.Black else Color.White
    val eInkInk = if (isDark) Color.White else Color.Black

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = if (eInkMode) eInkPaper else colorScheme.surfaceContainerHigh,
        tonalElevation = if (eInkMode) 0.dp else 6.dp,
        shadowElevation = if (eInkMode) 0.dp else 12.dp,
        border = BorderStroke(
            width = if (eInkMode) 1.5.dp else 1.dp,
            color = if (eInkMode) eInkInk else colorScheme.outlineVariant
        ),
        modifier = modifier
            .widthIn(max = 560.dp)
            .fillMaxWidth()
            .pointerInput(Unit) { detectTapGestures {} }
            .testTag(cardTestTag)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 14.dp, end = 6.dp, top = 4.dp, bottom = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = countText,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = if (eInkMode) eInkInk else colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .weight(1f)
                        .testTag(countTestTag)
                )

                TextButton(
                    onClick = onSelectAll,
                    enabled = selectAllEnabled,
                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag(selectAllTestTag)
                ) {
                    Text(
                        text = stringResource(R.string.action_select_all),
                        style = MaterialTheme.typography.labelLarge,
                        maxLines = 1,
                        softWrap = false
                    )
                }

                TextButton(
                    onClick = onCancel,
                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag(cancelTestTag)
                ) {
                    Text(
                        text = stringResource(R.string.action_cancel),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }

            HorizontalDivider(
                color = if (eInkMode) eInkInk.copy(alpha = 0.25f) else colorScheme.outlineVariant.copy(alpha = 0.7f)
            )

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                actionsContent()
            }

            HorizontalDivider(
                color = if (eInkMode) eInkInk else colorScheme.outlineVariant,
                modifier = Modifier.padding(bottom = 6.dp)
            )
        }
    }
}

@Composable
internal fun SelectionActionTopBar(
    selectedCount: Int,
    allVisibleSelected: Boolean,
    eInkMode: Boolean = false,
    currentTypeState: SeriesComicTypeState = SeriesComicTypeState.NONE,
    onSelectAllVisible: () -> Unit,
    onAssignToSeries: () -> Unit,
    onLinkToGuide: () -> Unit,
    onMarkAsComic: () -> Unit = {},
    onMarkAsManga: () -> Unit = {},
    onMarkAsWebtoon: () -> Unit = {},
    onSearchOnComicVine: () -> Unit,
    onRemoveFromSeries: () -> Unit,
    onDeleteSelected: () -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    val isDark = colorScheme.background.luminance() < 0.5f
    val eInkPaper = if (isDark) Color.Black else Color.White
    val eInkInk = if (isDark) Color.White else Color.Black
    val isComicSelected = currentTypeState == SeriesComicTypeState.COMIC
    val isMangaSelected = currentTypeState == SeriesComicTypeState.MANGA
    val isWebtoonSelected = currentTypeState == SeriesComicTypeState.WEBTOON
    val countLabel = if (selectedCount == 1) {
        stringResource(R.string.reading_selected_one)
    } else {
        stringResource(R.string.library_selected_count, selectedCount)
    }

    FloatingMultiSelectCard(
        countText = countLabel,
        countTestTag = "selection_count_text",
        selectAllEnabled = !allVisibleSelected,
        selectAllTestTag = "selection_select_all_button",
        cancelTestTag = "selection_cancel_text_button",
        cardTestTag = "selection_action_bar",
        eInkMode = eInkMode,
        onSelectAll = onSelectAllVisible,
        onCancel = onCancel,
        modifier = modifier
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Button(
                onClick = onAssignToSeries,
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .testTag("selection_assign_series_button")
            ) {
                Icon(
                    imageVector = Icons.Outlined.DriveFileMove,
                    contentDescription = null,
                    modifier = Modifier.size(17.dp)
                )
                Spacer(modifier = Modifier.width(5.dp))
                Text(
                    text = stringResource(R.string.library_selection_assign_series),
                    style = MaterialTheme.typography.labelMedium,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            FilledTonalButton(
                onClick = onLinkToGuide,
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                modifier = Modifier
                    .weight(1.15f)
                    .heightIn(min = 48.dp)
                    .testTag("selection_link_guide_button")
            ) {
                Icon(
                    imageVector = Icons.Outlined.Link,
                    contentDescription = null,
                    modifier = Modifier.size(17.dp)
                )
                Spacer(modifier = Modifier.width(5.dp))
                Text(
                    text = stringResource(R.string.library_selection_link_guide),
                    style = MaterialTheme.typography.labelMedium,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = stringResource(R.string.library_selection_assign_type),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Medium,
                    color = if (eInkMode) eInkInk else colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.testTag("selection_assign_type_label")
                )
                if (currentTypeState == SeriesComicTypeState.MIXED) {
                    Text(
                        text = stringResource(R.string.series_type_mixed_label),
                        style = MaterialTheme.typography.labelSmall,
                        color = if (eInkMode) eInkInk else colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.testTag("selection_type_mixed_status")
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                OutlinedButton(
                    onClick = onMarkAsComic,
                    colors = if (isComicSelected) {
                        ButtonDefaults.outlinedButtonColors(
                            containerColor = if (eInkMode) eInkInk else colorScheme.primaryContainer,
                            contentColor = if (eInkMode) eInkPaper else colorScheme.onPrimaryContainer
                        )
                    } else {
                        ButtonDefaults.outlinedButtonColors()
                    },
                    border = if (isComicSelected) {
                        BorderStroke(
                            width = 1.5.dp,
                            color = if (eInkMode) eInkInk else colorScheme.primary
                        )
                    } else {
                        ButtonDefaults.outlinedButtonBorder(enabled = true)
                    },
                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 6.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .semantics { selected = isComicSelected }
                        .testTag("selection_mark_comic_button")
                ) {
                    Icon(
                        imageVector = if (isComicSelected) Icons.Outlined.Check else Icons.AutoMirrored.Outlined.MenuBook,
                        contentDescription = null,
                        modifier = Modifier.size(15.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = stringResource(R.string.type_comic_short),
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                OutlinedButton(
                    onClick = onMarkAsManga,
                    colors = if (isMangaSelected) {
                        ButtonDefaults.outlinedButtonColors(
                            containerColor = if (eInkMode) eInkInk else colorScheme.primaryContainer,
                            contentColor = if (eInkMode) eInkPaper else colorScheme.onPrimaryContainer
                        )
                    } else {
                        ButtonDefaults.outlinedButtonColors()
                    },
                    border = if (isMangaSelected) {
                        BorderStroke(
                            width = 1.5.dp,
                            color = if (eInkMode) eInkInk else colorScheme.primary
                        )
                    } else {
                        ButtonDefaults.outlinedButtonBorder(enabled = true)
                    },
                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 6.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .semantics { selected = isMangaSelected }
                        .testTag("selection_mark_manga_button")
                ) {
                    Icon(
                        imageVector = if (isMangaSelected) Icons.Outlined.Check else Icons.Outlined.AutoStories,
                        contentDescription = null,
                        modifier = Modifier.size(15.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = stringResource(R.string.type_manga_short),
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                OutlinedButton(
                    onClick = onMarkAsWebtoon,
                    colors = if (isWebtoonSelected) {
                        ButtonDefaults.outlinedButtonColors(
                            containerColor = if (eInkMode) eInkInk else colorScheme.primaryContainer,
                            contentColor = if (eInkMode) eInkPaper else colorScheme.onPrimaryContainer
                        )
                    } else {
                        ButtonDefaults.outlinedButtonColors()
                    },
                    border = if (isWebtoonSelected) {
                        BorderStroke(
                            width = 1.5.dp,
                            color = if (eInkMode) eInkInk else colorScheme.primary
                        )
                    } else {
                        ButtonDefaults.outlinedButtonBorder(enabled = true)
                    },
                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 6.dp),
                    modifier = Modifier
                        .weight(1.1f)
                        .heightIn(min = 48.dp)
                        .semantics { selected = isWebtoonSelected }
                        .testTag("selection_mark_webtoon_button")
                ) {
                    Icon(
                        imageVector = if (isWebtoonSelected) Icons.Outlined.Check else Icons.Outlined.SwapVert,
                        contentDescription = null,
                        modifier = Modifier.size(15.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = stringResource(R.string.type_webtoon_short),
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        OutlinedButton(
            onClick = onSearchOnComicVine,
            enabled = selectedCount >= 1,
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .testTag("selection_search_comic_vine_button")
        ) {
            Icon(
                imageVector = Icons.Outlined.Search,
                contentDescription = null,
                modifier = Modifier.size(17.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = stringResource(R.string.library_selection_identify_catalog),
                style = MaterialTheme.typography.labelMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedButton(
                onClick = onRemoveFromSeries,
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .testTag("selection_remove_series_button")
            ) {
                Icon(
                    imageVector = Icons.Outlined.FolderOff,
                    contentDescription = null,
                    modifier = Modifier.size(17.dp)
                )
                Spacer(modifier = Modifier.width(5.dp))
                Text(
                    text = stringResource(R.string.library_selection_remove_series),
                    style = MaterialTheme.typography.labelMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            FilledTonalButton(
                onClick = onDeleteSelected,
                colors = ButtonDefaults.filledTonalButtonColors(
                    containerColor = colorScheme.errorContainer,
                    contentColor = colorScheme.onErrorContainer
                ),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                modifier = Modifier
                    .weight(0.9f)
                    .heightIn(min = 48.dp)
                    .testTag("selection_delete_button")
            ) {
                Icon(
                    imageVector = Icons.Outlined.DeleteOutline,
                    contentDescription = null,
                    modifier = Modifier.size(17.dp)
                )
                Spacer(modifier = Modifier.width(5.dp))
                Text(
                    text = stringResource(R.string.library_selection_delete_count, selectedCount),
                    style = MaterialTheme.typography.labelMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
internal fun SeriesSelectionActionTopBar(
    selectedCount: Int,
    allVisibleSelected: Boolean,
    currentTypeState: SeriesComicTypeState = SeriesComicTypeState.NONE,
    deleteEnabled: Boolean = true,
    eInkMode: Boolean = false,
    onSelectAll: () -> Unit,
    onMarkAsManga: () -> Unit,
    onMarkAsComic: () -> Unit,
    onMarkAsWebtoon: () -> Unit = {},
    onIdentifySelectedSeries: (() -> Unit)? = null,
    showIdentifyAction: Boolean = false,
    onDeleteSelected: () -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    val isDark = colorScheme.background.luminance() < 0.5f
    val eInkPaper = if (isDark) Color.Black else Color.White
    val eInkInk = if (isDark) Color.White else Color.Black
    val isMangaSelected = currentTypeState == SeriesComicTypeState.MANGA
    val isComicSelected = currentTypeState == SeriesComicTypeState.COMIC
    val isWebtoonSelected = currentTypeState == SeriesComicTypeState.WEBTOON

    val countLabel = if (selectedCount == 1) {
        stringResource(R.string.library_series_selected_one)
    } else {
        stringResource(R.string.library_series_selected_many, selectedCount)
    }

    FloatingMultiSelectCard(
        countText = countLabel,
        countTestTag = "series_selection_count_text",
        selectAllEnabled = !allVisibleSelected,
        selectAllTestTag = "series_selection_select_all_button",
        cancelTestTag = "series_selection_cancel_button",
        cardTestTag = "series_selection_action_bar",
        eInkMode = eInkMode,
        onSelectAll = onSelectAll,
        onCancel = onCancel,
        modifier = modifier
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = stringResource(R.string.library_selection_assign_type),
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Medium,
                color = if (eInkMode) eInkInk else colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.testTag("series_selection_assign_type_label")
            )
            if (currentTypeState == SeriesComicTypeState.MIXED) {
                Text(
                    text = stringResource(R.string.series_type_mixed_label),
                    style = MaterialTheme.typography.labelSmall,
                    color = if (eInkMode) eInkInk else colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.testTag("series_selection_mixed_status")
                )
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            OutlinedButton(
                onClick = onMarkAsComic,
                colors = if (isComicSelected) {
                    ButtonDefaults.outlinedButtonColors(
                        containerColor = if (eInkMode) eInkInk else colorScheme.primaryContainer,
                        contentColor = if (eInkMode) eInkPaper else colorScheme.onPrimaryContainer
                    )
                } else {
                    ButtonDefaults.outlinedButtonColors()
                },
                border = if (isComicSelected) {
                    BorderStroke(
                        width = 1.5.dp,
                        color = if (eInkMode) eInkInk else colorScheme.primary
                    )
                } else {
                    ButtonDefaults.outlinedButtonBorder(enabled = true)
                },
                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 6.dp),
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .semantics { selected = isComicSelected }
                    .testTag("series_selection_mark_comic_button")
            ) {
                Icon(
                    imageVector = if (isComicSelected) Icons.Outlined.Check else Icons.AutoMirrored.Outlined.MenuBook,
                    contentDescription = null,
                    modifier = Modifier.size(15.dp)
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = stringResource(R.string.type_comic_short),
                    style = MaterialTheme.typography.labelMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            OutlinedButton(
                onClick = onMarkAsManga,
                colors = if (isMangaSelected) {
                    ButtonDefaults.outlinedButtonColors(
                        containerColor = if (eInkMode) eInkInk else colorScheme.primaryContainer,
                        contentColor = if (eInkMode) eInkPaper else colorScheme.onPrimaryContainer
                    )
                } else {
                    ButtonDefaults.outlinedButtonColors()
                },
                border = if (isMangaSelected) {
                    BorderStroke(
                        width = 1.5.dp,
                        color = if (eInkMode) eInkInk else colorScheme.primary
                    )
                } else {
                    ButtonDefaults.outlinedButtonBorder(enabled = true)
                },
                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 6.dp),
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .semantics { selected = isMangaSelected }
                    .testTag("series_selection_mark_manga_button")
            ) {
                Icon(
                    imageVector = if (isMangaSelected) Icons.Outlined.Check else Icons.Outlined.AutoStories,
                    contentDescription = null,
                    modifier = Modifier.size(15.dp)
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = stringResource(R.string.type_manga_short),
                    style = MaterialTheme.typography.labelMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            OutlinedButton(
                onClick = onMarkAsWebtoon,
                colors = if (isWebtoonSelected) {
                    ButtonDefaults.outlinedButtonColors(
                        containerColor = if (eInkMode) eInkInk else colorScheme.primaryContainer,
                        contentColor = if (eInkMode) eInkPaper else colorScheme.onPrimaryContainer
                    )
                } else {
                    ButtonDefaults.outlinedButtonColors()
                },
                border = if (isWebtoonSelected) {
                    BorderStroke(
                        width = 1.5.dp,
                        color = if (eInkMode) eInkInk else colorScheme.primary
                    )
                } else {
                    ButtonDefaults.outlinedButtonBorder(enabled = true)
                },
                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 6.dp),
                modifier = Modifier
                    .weight(1.1f)
                    .heightIn(min = 48.dp)
                    .semantics { selected = isWebtoonSelected }
                    .testTag("series_selection_mark_webtoon_button")
            ) {
                Icon(
                    imageVector = if (isWebtoonSelected) Icons.Outlined.Check else Icons.Outlined.SwapVert,
                    contentDescription = null,
                    modifier = Modifier.size(15.dp)
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = stringResource(R.string.type_webtoon_short),
                    style = MaterialTheme.typography.labelMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        if (showIdentifyAction) {
            OutlinedButton(
                onClick = { onIdentifySelectedSeries?.invoke() },
                enabled = selectedCount == 1 && onIdentifySelectedSeries != null,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("series_selection_identify_button")
            ) {
                Icon(
                    imageVector = Icons.Outlined.Search,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = stringResource(R.string.library_series_identify_action),
                    style = MaterialTheme.typography.labelMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        FilledTonalButton(
            onClick = onDeleteSelected,
            enabled = deleteEnabled,
            colors = ButtonDefaults.filledTonalButtonColors(
                containerColor = colorScheme.errorContainer,
                contentColor = colorScheme.onErrorContainer
            ),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .testTag("series_selection_delete_button")
        ) {
            Icon(
                imageVector = Icons.Outlined.DeleteOutline,
                contentDescription = null,
                modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = stringResource(R.string.action_delete),
                style = MaterialTheme.typography.labelMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
internal fun ReadingSelectionActionTopBar(
    selectedCount: Int,
    allSelected: Boolean,
    eInkMode: Boolean = false,
    onSelectAll: () -> Unit,
    onResetSelected: () -> Unit,
    onMarkAsRead: () -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier
) {
    val countLabel = if (selectedCount == 1) {
        stringResource(R.string.reading_selected_one)
    } else {
        stringResource(R.string.reading_selected_many, selectedCount)
    }

    FloatingMultiSelectCard(
        countText = countLabel,
        countTestTag = "reading_selection_count_text",
        selectAllEnabled = !allSelected,
        selectAllTestTag = "reading_selection_select_all_button",
        cancelTestTag = "reading_selection_cancel_button",
        cardTestTag = "reading_selection_action_bar",
        eInkMode = eInkMode,
        onSelectAll = onSelectAll,
        onCancel = onCancel,
        modifier = modifier
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            OutlinedButton(
                onClick = onResetSelected,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                modifier = Modifier
                    .weight(0.9f)
                    .heightIn(min = 48.dp)
                    .testTag("reading_selection_reset_button")
            ) {
                Icon(
                    imageVector = Icons.Outlined.RestartAlt,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = stringResource(R.string.library_action_reset_progress),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Button(
                onClick = onMarkAsRead,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                modifier = Modifier
                    .weight(1.2f)
                    .heightIn(min = 48.dp)
                    .testTag("reading_selection_mark_read_button")
            ) {
                Icon(
                    imageVector = Icons.Outlined.DoneAll,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = stringResource(R.string.library_action_mark_read),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LibraryHomeContent(
    state: LibraryUiState,
    selectedBooks: List<ComicBookEntity>,
    selectedSeriesItems: List<LibraryDisplayItem.SeriesFolderItem>,
    onRescanFolders: () -> Unit,
    onOpenFoldersSheet: () -> Unit,
    onOpenPrefsSheet: () -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onFilterChange: (LibraryFilter) -> Unit,
    onSortOrderChange: (LibrarySortOrder) -> Unit,
    onOpenSeries: (String) -> Unit,
    onCloseSeries: () -> Unit,
    onRenameSeriesClick: (LibraryDisplayItem.SeriesFolderItem) -> Unit,
    onLinkSeriesClick: (LibraryDisplayItem.SeriesFolderItem) -> Unit,
    onIdentifySeriesClick: (LibraryDisplayItem.SeriesFolderItem) -> Unit = {},
    onStartSelection: (ComicBookEntity) -> Unit,
    onToggleBookSelection: (ComicBookEntity) -> Unit,
    onSelectAllVisible: (List<ComicBookEntity>) -> Unit,
    onClearSelection: () -> Unit,
    onAssignSelectedToSeries: () -> Unit,
    onLinkSelectedToGuide: () -> Unit,
    onSearchSelectedOnComicVine: () -> Unit,
    onRemoveSelectedFromSeries: () -> Unit,
    selectedBooksTypeState: SeriesComicTypeState = SeriesComicTypeState.NONE,
    onRequestMarkSelectedBooksType: (ComicType) -> Unit = {},
    onDeleteSelected: () -> Unit,
    onStartSeriesSelection: (String) -> Unit,
    onToggleSeriesSelection: (String) -> Unit,
    onSelectAllSeries: (List<String>) -> Unit,
    onClearSeriesSelection: () -> Unit,
    onMarkSelectedSeriesType: (ComicType) -> Unit,
    onIdentifySelectedSeriesCatalog: (() -> Unit)? = null,
    onRequestDeleteSelectedSeries: () -> Unit,
    onStartLinkedGuideSelection: (Long) -> Unit = {},
    onToggleLinkedGuideSelection: (Long) -> Unit = {},
    onSelectAllLinkedGuides: (List<Long>) -> Unit = {},
    onClearLinkedGuideSelection: () -> Unit = {},
    onRequestMarkSelectedLinkedGuidesType: (ComicType) -> Unit = {},
    onRequestDeleteSelectedLinkedGuides: () -> Unit = {},
    onToggleLibrarySection: (String) -> Unit,
    onExpandAllLibraryGroups: () -> Unit,
    onCollapseAllLibraryGroups: () -> Unit,
    onLibraryDisplayLayoutChange: (com.example.model.LibraryDisplayLayout) -> Unit,
    onDefaultModeChange: (ReadingMode) -> Unit,
    onDefaultTypeChange: (ComicType) -> Unit,
    onLinkFolder: () -> Unit,
    onOpenSingleFile: () -> Unit,
    onOpenBook: (ComicBookEntity) -> Unit,
    onOpenBookSetup: (ComicBookEntity) -> Unit,
    onRequestCover: (ComicBookEntity, Int, Int, Boolean) -> Unit
) {
    val activeSeries = state.selectedSeries
    val isSelectionMode = state.selectedBookUris.isNotEmpty()
    val isSeriesSelectionMode = state.selectedSeriesKeys.isNotEmpty()
    val isLinkedGuideSelectionMode = state.selectedLinkedGuideIds.isNotEmpty()
    val anySelectionMode = ((isSelectionMode || isSeriesSelectionMode) && state.books.isNotEmpty()) ||
        isLinkedGuideSelectionMode
    if (activeSeries != null) {
        SeriesDetailContent(
            series = activeSeries,
            selectedBookUris = state.selectedBookUris,
            isSelectionMode = isSelectionMode,
            displayLayout = state.preferences.libraryDisplayLayout,
            eInkMode = state.preferences.eInkMode,
            selectedBooksTypeState = selectedBooksTypeState,
            onBack = onCloseSeries,
            onRenameClick = { onRenameSeriesClick(activeSeries) },
            onLinkToGuideClick = { onLinkSeriesClick(activeSeries) },
            onIdentifyCatalogClick = { onIdentifySeriesClick(activeSeries) },
            onStartSelection = onStartSelection,
            onToggleBookSelection = onToggleBookSelection,
            onSelectAllVisible = { onSelectAllVisible(activeSeries.books) },
            onClearSelection = onClearSelection,
            onAssignSelectedToSeries = onAssignSelectedToSeries,
            onLinkSelectedToGuide = onLinkSelectedToGuide,
            onRequestMarkSelectedBooksType = onRequestMarkSelectedBooksType,
            onSearchSelectedOnComicVine = onSearchSelectedOnComicVine,
            onRemoveSelectedFromSeries = onRemoveSelectedFromSeries,
            onDeleteSelected = onDeleteSelected,
            onOpenBook = onOpenBook,
            onOpenBookSetup = onOpenBookSetup,
            onRequestCover = onRequestCover
        )
        return
    }

    val visibleSelectableBooks = remember(state.libraryHierarchy) {
        buildList {
            state.libraryHierarchy.publisherGroups.forEach { pub ->
                if (pub.isExpanded) {
                    pub.guideGroups.forEach { guide ->
                        if (guide.isExpanded) {
                            guide.books.forEach { add(it.book) }
                        }
                    }
                }
            }
            val unassigned = state.libraryHierarchy.unassignedSection
            if (unassigned != null && unassigned.isExpanded) {
                unassigned.items.forEach { item ->
                    if (item is LibraryDisplayItem.BookItem) add(item.book)
                }
            }
        }
    }
    val allVisibleSelected = visibleSelectableBooks.isNotEmpty() &&
        visibleSelectableBooks.all { it.documentUri in state.selectedBookUris }

    val visibleSeriesKeys = remember(state.libraryHierarchy) {
        state.libraryHierarchy.unassignedSection
            ?.takeIf { it.isExpanded }
            ?.items
            ?.filterIsInstance<LibraryDisplayItem.SeriesFolderItem>()
            ?.map { it.seriesKey }
            ?: emptyList()
    }
    val allVisibleSeriesSelected = visibleSeriesKeys.isNotEmpty() &&
        visibleSeriesKeys.all { it in state.selectedSeriesKeys }

    val visibleLinkedGuideIds = remember(state.libraryHierarchy) {
        buildList {
            state.libraryHierarchy.publisherGroups.forEach { pub ->
                if (pub.isExpanded) {
                    pub.guideGroups.forEach { guide ->
                        add(guide.guideId)
                    }
                }
            }
        }
    }
    val allVisibleLinkedGuidesSelected = visibleLinkedGuideIds.isNotEmpty() &&
        visibleLinkedGuideIds.all { it in state.selectedLinkedGuideIds }

    Box(modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize()) {
            CompactLibraryHeader(
                title = stringResource(R.string.tab_library),
                summaryText = null,
                onOpenFoldersSheet = onOpenFoldersSheet,
                onOpenPrefsSheet = onOpenPrefsSheet,
                enabled = !anySelectionMode
            )

            if (state.books.isEmpty()) {
                EmptyLibraryState(
                    hasLinkedFolders = state.folders.isNotEmpty(),
                    defaultMode = state.preferences.defaultReadingMode,
                    defaultType = state.preferences.defaultComicType,
                    onDefaultModeChange = onDefaultModeChange,
                    onDefaultTypeChange = onDefaultTypeChange,
                    onLinkFolder = onLinkFolder,
                    onOpenSingleFile = onOpenSingleFile,
                    onRescanFolders = onRescanFolders
                )
            } else {
                val gridState = rememberLazyGridState()

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .alpha(if (anySelectionMode) 0.38f else 1f)
                ) {
                    Spacer(modifier = Modifier.height(4.dp))

                    // Local Library Search Bar (replaces Series / All view mode bar; never queries Comic Vine)
                    OutlinedTextField(
                        value = state.searchQuery,
                        onValueChange = onSearchQueryChange,
                        enabled = !anySelectionMode,
                        placeholder = {
                            Text(
                                text = stringResource(R.string.library_search_placeholder),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Outlined.Search,
                                contentDescription = null,
                                modifier = Modifier.size(20.dp)
                            )
                        },
                        trailingIcon = {
                            if (state.searchQuery.isNotEmpty()) {
                                IconButton(
                                    onClick = { onSearchQueryChange("") },
                                    enabled = !anySelectionMode,
                                    modifier = Modifier.testTag("library_search_clear_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Close,
                                        contentDescription = stringResource(R.string.cd_clear_search),
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp)
                            .testTag("library_search_input")
                    )

                    Spacer(modifier = Modifier.height(8.dp))

                    val allLibraryGroupsExpanded = remember(
                        state.libraryHierarchy,
                        state.preferences.libraryDefaultExpanded
                    ) {
                        val pubs = state.libraryHierarchy.publisherGroups
                        val unassigned = state.libraryHierarchy.unassignedSection
                        if (pubs.isEmpty() && unassigned == null) {
                            state.preferences.libraryDefaultExpanded
                        } else {
                            pubs.all { pub -> pub.isExpanded && pub.guideGroups.all { it.isExpanded } } &&
                                (unassigned?.isExpanded ?: true)
                        }
                    }

                    // Filter pill chips + loose Grid/List & single stateful Expand/Collapse toggle
                    FilterAndSortRow(
                        activeFilter = state.activeFilter,
                        sortOrder = state.sortOrder,
                        displayLayout = state.preferences.libraryDisplayLayout,
                        eInkMode = state.preferences.eInkMode,
                        allExpanded = allLibraryGroupsExpanded,
                        onFilterChange = onFilterChange,
                        onSortOrderChange = onSortOrderChange,
                        onExpandAll = onExpandAllLibraryGroups,
                        onCollapseAll = onCollapseAllLibraryGroups,
                        onDisplayLayoutChange = onLibraryDisplayLayoutChange,
                        enabled = !anySelectionMode,
                        modifier = Modifier.padding(start = 16.dp, end = 8.dp)
                    )

                    Spacer(modifier = Modifier.height(4.dp))
                }

                val navBarBottomPadding = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
                val libraryBottomPadding = 128.dp + navBarBottomPadding
                val listTopPadding = when {
                    isSelectionMode && state.books.isNotEmpty() -> 156.dp
                    isLinkedGuideSelectionMode ->
                        if (state.selectedLinkedGuidesTypeResolution.detectedState == SeriesComicTypeState.MIXED) 68.dp else 42.dp
                    isSeriesSelectionMode && state.books.isNotEmpty() -> 42.dp
                    else -> 4.dp
                }
                val hierarchy = state.libraryHierarchy
                val isEmptyHierarchy = hierarchy.publisherGroups.isEmpty() && hierarchy.unassignedSection == null
                val otherPublisherLabel = stringResource(R.string.collection_publisher_other)
                val unassignedSectionLabel = stringResource(R.string.library_unassigned_section_title)
                val listState = rememberLazyListState()

                PullToRefreshBox(
                    isRefreshing = state.isScanning,
                    onRefresh = { if (!anySelectionMode) onRescanFolders() },
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("library_pull_to_refresh")
                ) {
                    if (state.preferences.libraryDisplayLayout == com.example.model.LibraryDisplayLayout.LIST) {
                        LazyColumn(
                            state = listState,
                            contentPadding = PaddingValues(
                                start = 16.dp,
                                end = 16.dp,
                                top = listTopPadding,
                                bottom = libraryBottomPadding
                            ),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier
                                .fillMaxSize()
                                .testTag("library_list_container")
                        ) {
                            if (isEmptyHierarchy) {
                                item {
                                    EmptyFilterNotice(
                                        text = if (state.searchQuery.isBlank()) {
                                            stringResource(R.string.library_empty_filter_notice)
                                        } else {
                                            stringResource(R.string.library_empty_search_notice, state.searchQuery)
                                        }
                                    )
                                }
                            } else {
                                hierarchy.publisherGroups.forEach { pubGroup ->
                                    val pubTitle = pubGroup.publisherName.ifBlank { otherPublisherLabel }
                                    item(key = "list_pub:${pubGroup.sectionKey}") {
                                        LibraryPublisherHeaderRow(
                                            title = pubTitle,
                                            count = pubGroup.totalBooksCount,
                                            isExpanded = pubGroup.isExpanded,
                                            eInkMode = state.preferences.eInkMode,
                                            sectionKey = pubGroup.sectionKey,
                                            enabled = !anySelectionMode,
                                            onToggle = { onToggleLibrarySection(pubGroup.sectionKey) }
                                        )
                                    }
                                    if (pubGroup.isExpanded) {
                                        pubGroup.guideGroups.forEach { guideGroup ->
                                            val isGuideSelected = guideGroup.guideId in state.selectedLinkedGuideIds
                                            item(key = "list_guide:${guideGroup.sectionKey}") {
                                                LibraryGuideSubHeaderRow(
                                                    title = guideGroup.guideName,
                                                    count = guideGroup.books.size,
                                                    isExpanded = guideGroup.isExpanded,
                                                    eInkMode = state.preferences.eInkMode,
                                                    sectionKey = guideGroup.sectionKey,
                                                    enabled = !isSelectionMode && !isSeriesSelectionMode,
                                                    selectionMode = isLinkedGuideSelectionMode,
                                                    isSelected = isGuideSelected,
                                                    onToggle = {
                                                        if (isLinkedGuideSelectionMode) {
                                                            onToggleLinkedGuideSelection(guideGroup.guideId)
                                                        } else {
                                                            onToggleLibrarySection(guideGroup.sectionKey)
                                                        }
                                                    },
                                                    onLongClick = {
                                                        if (!isSelectionMode && !isSeriesSelectionMode) {
                                                            if (isLinkedGuideSelectionMode) {
                                                                onToggleLinkedGuideSelection(guideGroup.guideId)
                                                            } else {
                                                                onStartLinkedGuideSelection(guideGroup.guideId)
                                                            }
                                                        }
                                                    }
                                                )
                                            }
                                            if (guideGroup.isExpanded) {
                                                items(
                                                    items = guideGroup.books,
                                                    key = { "list_${guideGroup.sectionKey}|${it.stableKey}" }
                                                ) { bookItem ->
                                                    val book = bookItem.book
                                                    val isSelected = book.documentUri in state.selectedBookUris
                                                    val bookRowEnabled = !isSeriesSelectionMode && !isLinkedGuideSelectionMode
                                                    ComicBookListRow(
                                                        book = book,
                                                        guideOrSeriesLabel = guideGroup.guideName,
                                                        issueNumberLabel = guideGroup.issueNumbersByUri[book.documentUri],
                                                        eInkMode = state.preferences.eInkMode,
                                                        selectionMode = isSelectionMode,
                                                        isSelected = isSelected,
                                                        enabled = bookRowEnabled,
                                                        onRequestCover = { onRequestCover(book, 240, 340, false) },
                                                        onClick = {
                                                            if (isSelectionMode) {
                                                                onToggleBookSelection(book)
                                                            } else if (bookRowEnabled) {
                                                                onOpenBook(book)
                                                            }
                                                        },
                                                        onLongClick = {
                                                            if (bookRowEnabled) {
                                                                if (isSelectionMode) onToggleBookSelection(book)
                                                                else onStartSelection(book)
                                                            }
                                                        },
                                                        onOpenSetup = { onOpenBookSetup(book) },
                                                        modifier = Modifier.padding(start = 10.dp)
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }

                                hierarchy.unassignedSection?.let { unassigned ->
                                    item(key = "list_pub:${unassigned.sectionKey}") {
                                        LibraryPublisherHeaderRow(
                                            title = unassignedSectionLabel,
                                            count = unassigned.totalBooksCount,
                                            isExpanded = unassigned.isExpanded,
                                            eInkMode = state.preferences.eInkMode,
                                            sectionKey = unassigned.sectionKey,
                                            enabled = !anySelectionMode,
                                            onToggle = { onToggleLibrarySection(unassigned.sectionKey) }
                                        )
                                    }
                                    if (unassigned.isExpanded) {
                                        items(
                                            items = unassigned.items,
                                            key = { "list_unassigned|${it.stableKey}" }
                                        ) { item ->
                                            when (item) {
                                                is LibraryDisplayItem.SeriesFolderItem -> {
                                                    val isSeriesSelected = item.seriesKey in state.selectedSeriesKeys
                                                    val seriesRowEnabled = !isSelectionMode && !isLinkedGuideSelectionMode
                                                    SeriesFolderListRow(
                                                        series = item,
                                                        eInkMode = state.preferences.eInkMode,
                                                        selectionMode = isSeriesSelectionMode,
                                                        isSelected = isSeriesSelected,
                                                        enabled = seriesRowEnabled,
                                                        onRequestCover = { coverBook -> onRequestCover(coverBook, 240, 340, false) },
                                                        onClick = {
                                                            if (isSeriesSelectionMode) {
                                                                onToggleSeriesSelection(item.seriesKey)
                                                            } else if (seriesRowEnabled) {
                                                                onOpenSeries(item.seriesKey)
                                                            }
                                                        },
                                                        onLongClick = {
                                                            if (seriesRowEnabled) {
                                                                if (isSeriesSelectionMode) onToggleSeriesSelection(item.seriesKey)
                                                                else onStartSeriesSelection(item.seriesKey)
                                                            }
                                                        }
                                                    )
                                                }
                                                is LibraryDisplayItem.BookItem -> {
                                                    val book = item.book
                                                    val isSelected = book.documentUri in state.selectedBookUris
                                                    val bookRowEnabled = !isSeriesSelectionMode && !isLinkedGuideSelectionMode
                                                    ComicBookListRow(
                                                        book = book,
                                                        guideOrSeriesLabel = state.bookSeriesLookup[book.documentUri],
                                                        issueNumberLabel = null,
                                                        eInkMode = state.preferences.eInkMode,
                                                        selectionMode = isSelectionMode,
                                                        isSelected = isSelected,
                                                        enabled = bookRowEnabled,
                                                        onRequestCover = { onRequestCover(book, 240, 340, false) },
                                                        onClick = {
                                                            if (isSelectionMode) {
                                                                onToggleBookSelection(book)
                                                            } else if (bookRowEnabled) {
                                                                onOpenBook(book)
                                                            }
                                                        },
                                                        onLongClick = {
                                                            if (bookRowEnabled) {
                                                                if (isSelectionMode) onToggleBookSelection(book)
                                                                else onStartSelection(book)
                                                            }
                                                        },
                                                        onOpenSetup = { onOpenBookSetup(book) }
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    } else {
                        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                            val gridColumns = if (maxWidth < 600.dp) {
                                GridCells.Fixed(3)
                            } else {
                                GridCells.Adaptive(minSize = 128.dp)
                            }
                            LazyVerticalGrid(
                                state = gridState,
                                columns = gridColumns,
                                contentPadding = PaddingValues(
                                    start = 16.dp,
                                    end = 16.dp,
                                    top = listTopPadding,
                                    bottom = libraryBottomPadding
                                ),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier
                                    .fillMaxSize()
                                    .testTag("library_grid_container")
                            ) {
                                if (isEmptyHierarchy) {
                                    item(span = { GridItemSpan(maxLineSpan) }) {
                                        EmptyFilterNotice(
                                            text = if (state.searchQuery.isBlank()) {
                                                stringResource(R.string.library_empty_filter_notice)
                                            } else {
                                                stringResource(R.string.library_empty_search_notice, state.searchQuery)
                                            }
                                        )
                                    }
                                } else {
                                    hierarchy.publisherGroups.forEach { pubGroup ->
                                        val pubTitle = pubGroup.publisherName.ifBlank { otherPublisherLabel }
                                        item(
                                            key = "pub_header:${pubGroup.sectionKey}",
                                            span = { GridItemSpan(maxLineSpan) }
                                        ) {
                                            LibraryPublisherHeaderRow(
                                                title = pubTitle,
                                                count = pubGroup.totalBooksCount,
                                                isExpanded = pubGroup.isExpanded,
                                                eInkMode = state.preferences.eInkMode,
                                                sectionKey = pubGroup.sectionKey,
                                                enabled = !anySelectionMode,
                                                onToggle = { onToggleLibrarySection(pubGroup.sectionKey) }
                                            )
                                        }
                                        if (pubGroup.isExpanded) {
                                            pubGroup.guideGroups.forEach { guideGroup ->
                                                val isGuideSelected = guideGroup.guideId in state.selectedLinkedGuideIds
                                                item(
                                                    key = "guide_header:${guideGroup.sectionKey}",
                                                    span = { GridItemSpan(maxLineSpan) }
                                                ) {
                                                    LibraryGuideSubHeaderRow(
                                                        title = guideGroup.guideName,
                                                        count = guideGroup.books.size,
                                                        isExpanded = guideGroup.isExpanded,
                                                        eInkMode = state.preferences.eInkMode,
                                                        sectionKey = guideGroup.sectionKey,
                                                        enabled = !isSelectionMode && !isSeriesSelectionMode,
                                                        selectionMode = isLinkedGuideSelectionMode,
                                                        isSelected = isGuideSelected,
                                                        onToggle = {
                                                            if (isLinkedGuideSelectionMode) {
                                                                onToggleLinkedGuideSelection(guideGroup.guideId)
                                                            } else {
                                                                onToggleLibrarySection(guideGroup.sectionKey)
                                                            }
                                                        },
                                                        onLongClick = {
                                                            if (!isSelectionMode && !isSeriesSelectionMode) {
                                                                if (isLinkedGuideSelectionMode) {
                                                                    onToggleLinkedGuideSelection(guideGroup.guideId)
                                                                } else {
                                                                    onStartLinkedGuideSelection(guideGroup.guideId)
                                                                }
                                                            }
                                                        }
                                                    )
                                                }
                                                if (guideGroup.isExpanded) {
                                                    items(
                                                        items = guideGroup.books,
                                                        key = { "${guideGroup.sectionKey}|${it.stableKey}" }
                                                    ) { bookItem ->
                                                        val isSelected = bookItem.book.documentUri in state.selectedBookUris
                                                        ComicBookCoverTile(
                                                            book = bookItem.book,
                                                            onClick = { onOpenBook(bookItem.book) },
                                                            onOpenSetup = { onOpenBookSetup(bookItem.book) },
                                                            onRequestCover = onRequestCover,
                                                            selectionMode = isSelectionMode,
                                                            isSelected = isSelected,
                                                            enabled = !isSeriesSelectionMode && !isLinkedGuideSelectionMode,
                                                            onStartSelection = { onStartSelection(bookItem.book) },
                                                            onToggleSelection = { onToggleBookSelection(bookItem.book) }
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }

                                    hierarchy.unassignedSection?.let { unassigned ->
                                        item(
                                            key = "pub_header:${unassigned.sectionKey}",
                                            span = { GridItemSpan(maxLineSpan) }
                                        ) {
                                            LibraryPublisherHeaderRow(
                                                title = unassignedSectionLabel,
                                                count = unassigned.totalBooksCount,
                                                isExpanded = unassigned.isExpanded,
                                                eInkMode = state.preferences.eInkMode,
                                                sectionKey = unassigned.sectionKey,
                                                enabled = !anySelectionMode,
                                                onToggle = { onToggleLibrarySection(unassigned.sectionKey) }
                                            )
                                        }
                                        if (unassigned.isExpanded) {
                                            items(
                                                items = unassigned.items,
                                                key = { "${unassigned.sectionKey}|${it.stableKey}" }
                                            ) { item ->
                                                when (item) {
                                                    is LibraryDisplayItem.SeriesFolderItem -> {
                                                        val isSeriesSelected = item.seriesKey in state.selectedSeriesKeys
                                                        SeriesFolderCoverTile(
                                                            series = item,
                                                            onClick = { onOpenSeries(item.seriesKey) },
                                                            onRequestCover = onRequestCover,
                                                            selectionMode = isSeriesSelectionMode,
                                                            isSelected = isSeriesSelected,
                                                            enabled = !isSelectionMode && !isLinkedGuideSelectionMode,
                                                            onStartSelection = { onStartSeriesSelection(item.seriesKey) },
                                                            onToggleSelection = { onToggleSeriesSelection(item.seriesKey) }
                                                        )
                                                    }
                                                    is LibraryDisplayItem.BookItem -> {
                                                        val isSelected = item.book.documentUri in state.selectedBookUris
                                                        ComicBookCoverTile(
                                                            book = item.book,
                                                            onClick = { onOpenBook(item.book) },
                                                            onOpenSetup = { onOpenBookSetup(item.book) },
                                                            onRequestCover = onRequestCover,
                                                            selectionMode = isSelectionMode,
                                                            isSelected = isSelected,
                                                            enabled = !isSeriesSelectionMode && !isLinkedGuideSelectionMode,
                                                            onStartSelection = { onStartSelection(item.book) },
                                                            onToggleSelection = { onToggleBookSelection(item.book) }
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
            }
        }

        val floatingOverlayModifier = Modifier
            .align(Alignment.TopCenter)
            .zIndex(2f)
            .statusBarsPadding()
            .padding(horizontal = 12.dp, vertical = 8.dp)

        when {
            isLinkedGuideSelectionMode -> {
                SeriesSelectionActionTopBar(
                    selectedCount = state.selectedLinkedGuideIds.size,
                    allVisibleSelected = allVisibleLinkedGuidesSelected,
                    currentTypeState = state.selectedLinkedGuidesTypeResolution.detectedState,
                    deleteEnabled = state.selectedLinkedGuidesTypeResolution.linkedBookUris.isNotEmpty(),
                    eInkMode = state.preferences.eInkMode,
                    onSelectAll = { onSelectAllLinkedGuides(visibleLinkedGuideIds) },
                    onMarkAsManga = { onRequestMarkSelectedLinkedGuidesType(ComicType.MANGA) },
                    onMarkAsComic = { onRequestMarkSelectedLinkedGuidesType(ComicType.COMIC) },
                    onMarkAsWebtoon = { onRequestMarkSelectedLinkedGuidesType(ComicType.WEBTOON) },
                    onDeleteSelected = onRequestDeleteSelectedLinkedGuides,
                    onCancel = onClearLinkedGuideSelection,
                    modifier = floatingOverlayModifier
                )
            }
            isSeriesSelectionMode && state.books.isNotEmpty() -> {
                val unlinkedSeriesTypeState = remember(selectedSeriesItems) {
                    resolveBooksComicTypeState(selectedSeriesItems.flatMap { it.books })
                }
                SeriesSelectionActionTopBar(
                    selectedCount = selectedSeriesItems.size,
                    allVisibleSelected = allVisibleSeriesSelected,
                    currentTypeState = unlinkedSeriesTypeState,
                    eInkMode = state.preferences.eInkMode,
                    onSelectAll = { onSelectAllSeries(visibleSeriesKeys) },
                    onMarkAsManga = { onMarkSelectedSeriesType(ComicType.MANGA) },
                    onMarkAsComic = { onMarkSelectedSeriesType(ComicType.COMIC) },
                    onMarkAsWebtoon = { onMarkSelectedSeriesType(ComicType.WEBTOON) },
                    onIdentifySelectedSeries = onIdentifySelectedSeriesCatalog,
                    showIdentifyAction = true,
                    onDeleteSelected = onRequestDeleteSelectedSeries,
                    onCancel = onClearSeriesSelection,
                    modifier = floatingOverlayModifier
                )
            }
            isSelectionMode && state.books.isNotEmpty() -> {
                SelectionActionTopBar(
                    selectedCount = selectedBooks.size,
                    allVisibleSelected = allVisibleSelected,
                    eInkMode = state.preferences.eInkMode,
                    currentTypeState = selectedBooksTypeState,
                    onSelectAllVisible = { onSelectAllVisible(visibleSelectableBooks) },
                    onAssignToSeries = onAssignSelectedToSeries,
                    onLinkToGuide = onLinkSelectedToGuide,
                    onMarkAsComic = { onRequestMarkSelectedBooksType(ComicType.COMIC) },
                    onMarkAsManga = { onRequestMarkSelectedBooksType(ComicType.MANGA) },
                    onMarkAsWebtoon = { onRequestMarkSelectedBooksType(ComicType.WEBTOON) },
                    onSearchOnComicVine = onSearchSelectedOnComicVine,
                    onRemoveFromSeries = onRemoveSelectedFromSeries,
                    onDeleteSelected = onDeleteSelected,
                    onCancel = onClearSelection,
                    modifier = floatingOverlayModifier
                )
            }
        }
    }
}

@Composable
private fun LibraryGuideSectionHeader(
    section: LibraryGuideSection,
    onToggle: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val sectionTitle = if (section.isUnlinkedSection) {
        stringResource(R.string.library_unlinked_section_title)
    } else {
        section.title
    }
    Surface(
        onClick = onToggle,
        shape = RoundedCornerShape(12.dp),
        color = if (section.isUnlinkedSection) {
            colorScheme.surfaceVariant.copy(alpha = 0.55f)
        } else {
            colorScheme.primaryContainer.copy(alpha = 0.35f)
        },
        border = BorderStroke(1.dp, colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .testTag("library_section_header_${section.sectionKey}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = sectionTitle,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Surface(
                shape = CircleShape,
                color = colorScheme.surface
            ) {
                Text(
                    text = "${section.items.size}",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                )
            }
            Icon(
                imageVector = if (section.isExpanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                contentDescription = if (section.isExpanded) {
                    stringResource(R.string.cd_collapse_section, sectionTitle)
                } else {
                    stringResource(R.string.cd_expand_section, sectionTitle)
                },
                tint = colorScheme.primary,
                modifier = Modifier.size(22.dp)
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SeriesFolderCoverTile(
    series: LibraryDisplayItem.SeriesFolderItem,
    onClick: () -> Unit,
    onRequestCover: (ComicBookEntity, Int, Int, Boolean) -> Unit,
    selectionMode: Boolean = false,
    isSelected: Boolean = false,
    enabled: Boolean = true,
    onStartSelection: () -> Unit = {},
    onToggleSelection: () -> Unit = {}
) {
    val colorScheme = MaterialTheme.colorScheme
    val haptics = LocalHapticFeedback.current
    val pct = (series.progressFraction * 100f).roundToInt()
    val cardShape = RoundedCornerShape(10.dp)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .alpha(if (enabled) 1f else 0.38f)
            .testTag("series_folder_card")
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(0.68f)
                .combinedClickable(
                    enabled = enabled,
                    onClick = {
                        if (selectionMode) {
                            onToggleSelection()
                        } else {
                            onClick()
                        }
                    },
                    onLongClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        if (selectionMode) {
                            onToggleSelection()
                        } else {
                            onStartSelection()
                        }
                    }
                )
        ) {
            // Back stacked card peek to signify a virtual folder of multiple issues
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(start = 6.dp, bottom = 6.dp)
                    .clip(cardShape)
                    .background(colorScheme.surfaceVariant)
            )
            Surface(
                shape = cardShape,
                color = colorScheme.surfaceVariant,
                border = BorderStroke(
                    width = if (isSelected) 2.5.dp else 1.dp,
                    color = if (isSelected) colorScheme.primary else colorScheme.outlineVariant
                ),
                modifier = Modifier
                    .fillMaxSize()
                    .padding(top = 5.dp, end = 5.dp)
            ) {
                Box(modifier = Modifier.fillMaxSize()) {
                    BookCoverThumbnail(
                        book = series.coverBook,
                        onRequestCover = onRequestCover,
                        modifier = Modifier.fillMaxSize()
                    )

                    if (isSelected) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(colorScheme.primary.copy(alpha = 0.22f))
                        )
                    }

                    // Virtual folder count pill in top-left
                    Surface(
                        shape = CircleShape,
                        color = Color.Black.copy(alpha = 0.72f),
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Folder,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(13.dp)
                            )
                            Text(
                                text = "${series.totalCount}",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = Color.White
                            )
                        }
                    }

                    if (selectionMode) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(6.dp)
                                .size(24.dp)
                                .clip(CircleShape)
                                .background(
                                    if (isSelected) colorScheme.primary else Color.Black.copy(alpha = 0.45f)
                                )
                                .border(
                                    width = 1.5.dp,
                                    color = if (isSelected) colorScheme.onPrimary else Color.White,
                                    shape = CircleShape
                                )
                                .testTag(if (isSelected) "series_selected_badge" else "series_unselected_badge"),
                            contentAlignment = Alignment.Center
                        ) {
                            if (isSelected) {
                                Icon(
                                    imageVector = Icons.Outlined.Check,
                                    contentDescription = stringResource(R.string.cd_selected_item, series.displayName),
                                    tint = colorScheme.onPrimary,
                                    modifier = Modifier.size(15.dp)
                                )
                            }
                        }
                    }

                    if (series.progressFraction > 0f) {
                        LinearProgressIndicator(
                            progress = { series.progressFraction },
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .fillMaxWidth()
                                .height(4.dp),
                            color = colorScheme.primary,
                            trackColor = Color.Black.copy(alpha = 0.45f)
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        Text(
            text = series.displayName,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.SemiBold,
            color = colorScheme.onBackground,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )

        Text(
            text = when {
                series.finishedCount >= series.totalCount -> stringResource(R.string.library_series_issues_completed, series.totalCount)
                pct > 0 -> stringResource(R.string.library_series_issues_percent, series.totalCount, pct)
                else -> stringResource(R.string.library_series_issues_only, series.totalCount)
            },
            style = MaterialTheme.typography.labelSmall,
            color = colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun SeriesDetailContent(
    series: LibraryDisplayItem.SeriesFolderItem,
    selectedBookUris: Set<String>,
    isSelectionMode: Boolean,
    displayLayout: com.example.model.LibraryDisplayLayout,
    eInkMode: Boolean,
    selectedBooksTypeState: SeriesComicTypeState = SeriesComicTypeState.NONE,
    onBack: () -> Unit,
    onRenameClick: () -> Unit,
    onLinkToGuideClick: () -> Unit,
    onIdentifyCatalogClick: () -> Unit = {},
    onStartSelection: (ComicBookEntity) -> Unit,
    onToggleBookSelection: (ComicBookEntity) -> Unit,
    onSelectAllVisible: () -> Unit,
    onClearSelection: () -> Unit,
    onAssignSelectedToSeries: () -> Unit,
    onLinkSelectedToGuide: () -> Unit,
    onRequestMarkSelectedBooksType: (ComicType) -> Unit = {},
    onSearchSelectedOnComicVine: () -> Unit,
    onRemoveSelectedFromSeries: () -> Unit,
    onDeleteSelected: () -> Unit,
    onOpenBook: (ComicBookEntity) -> Unit,
    onOpenBookSetup: (ComicBookEntity) -> Unit,
    onRequestCover: (ComicBookEntity, Int, Int, Boolean) -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val pct = (series.progressFraction * 100f).roundToInt()
    val selectedInSeriesCount = series.books.count { it.documentUri in selectedBookUris }
    val allSeriesSelected = series.books.isNotEmpty() && selectedInSeriesCount == series.books.size

    Box(modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(start = 6.dp, end = 8.dp, top = 8.dp, bottom = 6.dp)
                    .alpha(if (isSelectionMode) 0.38f else 1f),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onBack,
                    enabled = !isSelectionMode,
                    modifier = Modifier.testTag("series_detail_back_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                        contentDescription = stringResource(R.string.cd_back),
                        tint = colorScheme.onBackground
                    )
                }

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = series.displayName,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = colorScheme.onBackground,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = stringResource(
                            R.string.library_series_detail_summary,
                            series.totalCount,
                            pct,
                            series.finishedCount,
                            series.totalCount
                        ),
                        style = MaterialTheme.typography.labelMedium,
                        color = colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                IconButton(
                    onClick = onIdentifyCatalogClick,
                    enabled = !isSelectionMode,
                    modifier = Modifier.testTag("series_identify_catalog_button")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Search,
                        contentDescription = stringResource(R.string.cd_identify_series_catalog),
                        tint = colorScheme.primary
                    )
                }

                IconButton(
                    onClick = onLinkToGuideClick,
                    enabled = !isSelectionMode,
                    modifier = Modifier.testTag("link_series_to_guide_button")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Link,
                        contentDescription = stringResource(R.string.cd_link_series_guide),
                        tint = colorScheme.primary
                    )
                }

                IconButton(
                    onClick = onRenameClick,
                    enabled = !isSelectionMode,
                    modifier = Modifier.testTag("rename_series_button")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Edit,
                        contentDescription = stringResource(R.string.cd_rename_series),
                        tint = colorScheme.primary
                    )
                }
            }

            LinearProgressIndicator(
                progress = { series.progressFraction },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp)
                    .height(4.dp)
                    .clip(CircleShape)
                    .alpha(if (isSelectionMode) 0.38f else 1f),
                color = colorScheme.primary,
                trackColor = colorScheme.surfaceVariant
            )

            val navBarBottomPadding = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
            val seriesBottomPadding = 128.dp + navBarBottomPadding
            val seriesTopPadding = if (isSelectionMode) 248.dp else 10.dp
            if (displayLayout == com.example.model.LibraryDisplayLayout.LIST) {
                LazyColumn(
                    contentPadding = PaddingValues(
                        start = 16.dp,
                        end = 16.dp,
                        top = seriesTopPadding,
                        bottom = seriesBottomPadding
                    ),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(series.books, key = { it.documentUri }) { book ->
                        val isSelected = book.documentUri in selectedBookUris
                        ComicBookListRow(
                            book = book,
                            guideOrSeriesLabel = series.displayName,
                            issueNumberLabel = null,
                            eInkMode = eInkMode,
                            selectionMode = isSelectionMode,
                            isSelected = isSelected,
                            onRequestCover = { onRequestCover(book, 240, 340, false) },
                            onClick = {
                                if (isSelectionMode) onToggleBookSelection(book)
                                else onOpenBook(book)
                            },
                            onLongClick = {
                                if (isSelectionMode) onToggleBookSelection(book)
                                else onStartSelection(book)
                            },
                            onOpenSetup = { onOpenBookSetup(book) }
                        )
                    }
                }
            } else {
                BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                    val gridColumns = if (maxWidth < 600.dp) {
                        GridCells.Fixed(3)
                    } else {
                        GridCells.Adaptive(minSize = 128.dp)
                    }
                    LazyVerticalGrid(
                        columns = gridColumns,
                        contentPadding = PaddingValues(
                            start = 16.dp,
                            end = 16.dp,
                            top = seriesTopPadding,
                            bottom = seriesBottomPadding
                        ),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        items(series.books, key = { it.documentUri }) { book ->
                            val isSelected = book.documentUri in selectedBookUris
                            ComicBookCoverTile(
                                book = book,
                                onClick = { onOpenBook(book) },
                                onOpenSetup = { onOpenBookSetup(book) },
                                onRequestCover = onRequestCover,
                                selectionMode = isSelectionMode,
                                isSelected = isSelected,
                                onStartSelection = { onStartSelection(book) },
                                onToggleSelection = { onToggleBookSelection(book) }
                            )
                        }
                    }
                }
            }
        }

        if (isSelectionMode) {
            SelectionActionTopBar(
                selectedCount = selectedBookUris.size,
                allVisibleSelected = allSeriesSelected,
                eInkMode = eInkMode,
                currentTypeState = selectedBooksTypeState,
                onSelectAllVisible = onSelectAllVisible,
                onAssignToSeries = onAssignSelectedToSeries,
                onLinkToGuide = onLinkSelectedToGuide,
                onMarkAsComic = { onRequestMarkSelectedBooksType(ComicType.COMIC) },
                onMarkAsManga = { onRequestMarkSelectedBooksType(ComicType.MANGA) },
                onMarkAsWebtoon = { onRequestMarkSelectedBooksType(ComicType.WEBTOON) },
                onSearchOnComicVine = onSearchSelectedOnComicVine,
                onRemoveFromSeries = onRemoveSelectedFromSeries,
                onDeleteSelected = onDeleteSelected,
                onCancel = onClearSelection,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .zIndex(2f)
                    .statusBarsPadding()
                    .padding(horizontal = 12.dp, vertical = 8.dp)
            )
        }
    }
}

@Composable
private fun FilterAndSortRow(
    activeFilter: LibraryFilter,
    sortOrder: LibrarySortOrder,
    displayLayout: com.example.model.LibraryDisplayLayout,
    eInkMode: Boolean,
    allExpanded: Boolean,
    onFilterChange: (LibraryFilter) -> Unit,
    onSortOrderChange: (LibrarySortOrder) -> Unit,
    onExpandAll: () -> Unit,
    onCollapseAll: () -> Unit,
    onDisplayLayoutChange: (com.example.model.LibraryDisplayLayout) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    val colorScheme = MaterialTheme.colorScheme
    val isDark = colorScheme.background.luminance() < 0.5f
    val eInkInk = if (isDark) Color.White else Color.Black
    var typeMenuExpanded by remember { mutableStateOf(false) }
    var sortMenuExpanded by remember { mutableStateOf(false) }
    val typeOptions = remember { listOf(LibraryFilter.ALL, LibraryFilter.MANGA, LibraryFilter.COMICS) }
    val activeTypeLabel = stringResource(activeFilter.labelRes)
    val typeFilterActive = activeFilter != LibraryFilter.ALL

    LaunchedEffect(enabled) {
        if (!enabled) {
            typeMenuExpanded = false
            sortMenuExpanded = false
        }
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .horizontalScroll(rememberScrollState()),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Outlined M3 pill chip: All - Manga - Comics
            Box {
                FilterChip(
                    selected = typeFilterActive,
                    onClick = { typeMenuExpanded = true },
                    enabled = enabled,
                    shape = CircleShape,
                    label = {
                        Text(
                            text = activeTypeLabel,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = if (typeFilterActive) FontWeight.SemiBold else FontWeight.Medium,
                            maxLines = 1,
                            softWrap = false
                        )
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Outlined.FilterList,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                    },
                    trailingIcon = {
                        Icon(
                            imageVector = Icons.Outlined.KeyboardArrowDown,
                            contentDescription = stringResource(R.string.cd_filter_comic_type),
                            modifier = Modifier.size(18.dp)
                        )
                    },
                    colors = FilterChipDefaults.filterChipColors(
                        containerColor = Color.Transparent,
                        selectedContainerColor = Color.Transparent,
                        labelColor = if (eInkMode) eInkInk else colorScheme.onSurface,
                        selectedLabelColor = if (eInkMode) eInkInk else colorScheme.primary,
                        iconColor = if (eInkMode) eInkInk else colorScheme.onSurfaceVariant,
                        selectedLeadingIconColor = if (eInkMode) eInkInk else colorScheme.primary,
                        selectedTrailingIconColor = if (eInkMode) eInkInk else colorScheme.primary
                    ),
                    border = FilterChipDefaults.filterChipBorder(
                        enabled = enabled,
                        selected = typeFilterActive,
                        borderColor = if (eInkMode) eInkInk else colorScheme.outlineVariant,
                        selectedBorderColor = if (eInkMode) eInkInk else colorScheme.primary,
                        borderWidth = 1.dp,
                        selectedBorderWidth = 1.dp
                    ),
                    modifier = Modifier.testTag("library_type_filter_dropdown")
                )

                DropdownMenu(
                    expanded = typeMenuExpanded,
                    onDismissRequest = { typeMenuExpanded = false }
                ) {
                    ProvideAppLocale {
                        typeOptions.forEach { option ->
                            val isSelected = option == activeFilter
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = stringResource(option.labelRes),
                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                        color = if (isSelected) colorScheme.primary else colorScheme.onSurface
                                    )
                                },
                                onClick = {
                                    onFilterChange(option)
                                    typeMenuExpanded = false
                                },
                                modifier = Modifier.testTag("filter_${option.name.lowercase()}")
                            )
                        }
                    }
                }
            }

            // Outlined M3 pill chip: Title / Recent
            Box {
                FilterChip(
                    selected = false,
                    onClick = { sortMenuExpanded = true },
                    enabled = enabled,
                    shape = CircleShape,
                    label = {
                        Text(
                            text = stringResource(sortOrder.labelRes),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            softWrap = false
                        )
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Outlined.SwapVert,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                    },
                    trailingIcon = {
                        Icon(
                            imageVector = Icons.Outlined.KeyboardArrowDown,
                            contentDescription = stringResource(R.string.cd_sort_order),
                            modifier = Modifier.size(18.dp)
                        )
                    },
                    colors = FilterChipDefaults.filterChipColors(
                        containerColor = Color.Transparent,
                        selectedContainerColor = Color.Transparent,
                        labelColor = if (eInkMode) eInkInk else colorScheme.onSurface,
                        iconColor = if (eInkMode) eInkInk else colorScheme.onSurfaceVariant
                    ),
                    border = FilterChipDefaults.filterChipBorder(
                        enabled = enabled,
                        selected = false,
                        borderColor = if (eInkMode) eInkInk else colorScheme.outlineVariant,
                        borderWidth = 1.dp
                    ),
                    modifier = Modifier.testTag("library_sort_button")
                )

                DropdownMenu(
                    expanded = sortMenuExpanded,
                    onDismissRequest = { sortMenuExpanded = false }
                ) {
                    ProvideAppLocale {
                        LibrarySortOrder.entries.forEach { order ->
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = stringResource(order.labelRes),
                                        fontWeight = if (order == sortOrder) FontWeight.Bold else FontWeight.Normal,
                                        color = if (order == sortOrder) colorScheme.primary else colorScheme.onSurface
                                    )
                                },
                                onClick = {
                                    onSortOrderChange(order)
                                    sortMenuExpanded = false
                                }
                            )
                        }
                    }
                }
            }
        }

        // Loose Grid/List icons + single stateful Expand/Collapse toggle pinned to right
        LibraryExpandAndLayoutControls(
            displayLayout = displayLayout,
            eInkMode = eInkMode,
            allExpanded = allExpanded,
            onExpandAll = onExpandAll,
            onCollapseAll = onCollapseAll,
            onDisplayLayoutChange = onDisplayLayoutChange,
            enabled = enabled
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ComicBookCoverTile(
    book: ComicBookEntity,
    onClick: () -> Unit,
    onOpenSetup: () -> Unit,
    onRequestCover: (ComicBookEntity, Int, Int, Boolean) -> Unit,
    selectionMode: Boolean = false,
    isSelected: Boolean = false,
    enabled: Boolean = true,
    onStartSelection: () -> Unit = onOpenSetup,
    onToggleSelection: () -> Unit = onClick
) {
    val colorScheme = MaterialTheme.colorScheme
    val haptics = LocalHapticFeedback.current
    val type = book.comicTypeEnum()
    val cardShape = RoundedCornerShape(10.dp)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .alpha(if (enabled) 1f else 0.38f)
            .testTag("comic_book_card")
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(0.68f)
                .clip(cardShape)
                .then(
                    if (isSelected) {
                        Modifier.border(2.5.dp, colorScheme.primary, cardShape)
                    } else {
                        Modifier
                    }
                )
                .background(colorScheme.surfaceVariant)
                .combinedClickable(
                    enabled = enabled,
                    onClick = {
                        if (selectionMode) {
                            onToggleSelection()
                        } else {
                            onClick()
                        }
                    },
                    onLongClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        if (selectionMode) {
                            onToggleSelection()
                        } else {
                            onStartSelection()
                        }
                    }
                )
        ) {
            BookCoverThumbnail(
                book = book,
                onRequestCover = onRequestCover,
                modifier = Modifier.fillMaxSize()
            )

            if (isSelected) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(colorScheme.primary.copy(alpha = 0.22f))
                )
            }

            if (selectionMode) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                        .size(24.dp)
                        .clip(CircleShape)
                        .background(
                            if (isSelected) colorScheme.primary else Color.Black.copy(alpha = 0.45f)
                        )
                        .border(
                            width = 1.5.dp,
                            color = if (isSelected) colorScheme.onPrimary else Color.White,
                            shape = CircleShape
                        )
                        .testTag(if (isSelected) "book_selected_badge" else "book_unselected_badge"),
                    contentAlignment = Alignment.Center
                ) {
                    if (isSelected) {
                        Icon(
                            imageVector = Icons.Outlined.Check,
                            contentDescription = stringResource(R.string.cd_selected_item, book.title),
                            tint = colorScheme.onPrimary,
                            modifier = Modifier.size(15.dp)
                        )
                    }
                }
            } else if (enabled) {
                // Discreet setup / actions button in top-right (keeps artwork clean while 48dp accessible)
                IconButton(
                    onClick = onOpenSetup,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .size(40.dp)
                        .testTag("book_setup_chip")
                ) {
                    Box(
                        modifier = Modifier
                            .size(24.dp)
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.48f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.MoreHoriz,
                            contentDescription = stringResource(R.string.cd_options_for, book.title),
                            tint = Color.White,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }

            if (book.currentPage > 0) {
                LinearProgressIndicator(
                    progress = { book.progressFraction },
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .height(3.5.dp),
                    color = colorScheme.primary,
                    trackColor = Color.Black.copy(alpha = 0.45f)
                )
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        Text(
            text = book.title,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.SemiBold,
            color = colorScheme.onBackground,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )

        if (book.pageCount > 0 || book.currentPage > 0) {
            val typeLabel = stringResource(type.labelRes)
            Text(
                text = if (book.pageCount > 0) {
                    "$typeLabel • ${book.currentPage + 1}/${book.pageCount}"
                } else {
                    typeLabel
                },
                style = MaterialTheme.typography.labelSmall,
                color = colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun ReadingTabContent(
    state: LibraryUiState,
    selectedReadingBooks: List<ComicBookEntity>,
    onOpenPrefsSheet: () -> Unit,
    onOpenBook: (ComicBookEntity) -> Unit,
    onOpenBookSetup: (ComicBookEntity) -> Unit,
    onRequestCover: (ComicBookEntity, Int, Int, Boolean) -> Unit,
    onGoToLibrary: () -> Unit,
    onStartReadingSelection: (ComicBookEntity) -> Unit,
    onToggleReadingSelection: (ComicBookEntity) -> Unit,
    onSelectAllReadingBooks: (List<ComicBookEntity>) -> Unit,
    onClearReadingSelection: () -> Unit,
    onRequestResetSelected: () -> Unit,
    onMarkSelectedAsRead: () -> Unit
) {
    val isReadingSelectionMode = state.selectedReadingBookUris.isNotEmpty()
    val allReadingSelected = state.readingBooks.isNotEmpty() &&
        state.readingBooks.all { it.documentUri in state.selectedReadingBookUris }

    Box(modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize()) {
            LibraryScreenHeader(
                title = stringResource(R.string.tab_reading),
                showRescan = false,
                isScanning = state.isScanning,
                onRescanFolders = {},
                onOpenFoldersSheet = null,
                onOpenPrefsSheet = onOpenPrefsSheet,
                enabled = !isReadingSelectionMode
            )

            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val gridColumns = if (maxWidth < 600.dp) {
                    GridCells.Fixed(3)
                } else {
                    GridCells.Adaptive(minSize = 128.dp)
                }
                LazyVerticalGrid(
                    columns = gridColumns,
                    contentPadding = PaddingValues(
                        start = 16.dp,
                        end = 16.dp,
                        top = if (isReadingSelectionMode) 78.dp else 6.dp,
                        bottom = 112.dp
                    ),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    if (state.readingBooks.isEmpty()) {
                        item(span = { GridItemSpan(maxLineSpan) }) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 8.dp, vertical = 20.dp)
                                    .alpha(if (isReadingSelectionMode) 0.38f else 1f),
                                contentAlignment = Alignment.Center
                            ) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.AutoStories,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(48.dp)
                                    )
                                    Text(
                                        text = stringResource(R.string.reading_empty_title),
                                        style = MaterialTheme.typography.titleMedium,
                                        textAlign = TextAlign.Center
                                    )
                                    Text(
                                        text = stringResource(R.string.reading_empty_body),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        textAlign = TextAlign.Center
                                    )
                                    Button(
                                        onClick = onGoToLibrary,
                                        enabled = !isReadingSelectionMode,
                                        modifier = Modifier.heightIn(min = 48.dp)
                                    ) {
                                        Text(stringResource(R.string.action_browse_library))
                                    }
                                }
                            }
                        }
                    } else {
                        item(span = { GridItemSpan(maxLineSpan) }) {
                            Text(
                                text = stringResource(R.string.reading_now_section),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onBackground,
                                modifier = Modifier
                                    .alpha(if (isReadingSelectionMode) 0.38f else 1f)
                                    .testTag("local_reading_now_section_title")
                            )
                        }

                        state.continueReadingBook?.let { resumeBook ->
                            item(span = { GridItemSpan(maxLineSpan) }) {
                                val isResumeSelected = resumeBook.documentUri in state.selectedReadingBookUris
                                ContinueReadingCard(
                                    book = resumeBook,
                                    selectionMode = isReadingSelectionMode,
                                    isSelected = isResumeSelected,
                                    onContinue = { onOpenBook(resumeBook) },
                                    onConfigure = { onOpenBookSetup(resumeBook) },
                                    onStartSelection = { onStartReadingSelection(resumeBook) },
                                    onToggleSelection = { onToggleReadingSelection(resumeBook) },
                                    onRequestCover = onRequestCover
                                )
                            }
                        }

                        item(span = { GridItemSpan(maxLineSpan) }) {
                            Text(
                                text = if (state.readingBooks.size == 1) {
                                    stringResource(R.string.reading_active_volume_one)
                                } else {
                                    stringResource(R.string.reading_active_volume_many, state.readingBooks.size)
                                },
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.alpha(if (isReadingSelectionMode) 0.38f else 1f)
                            )
                        }

                        items(state.readingBooks, key = { it.documentUri }) { book ->
                            val isSelected = book.documentUri in state.selectedReadingBookUris
                            ComicBookCoverTile(
                                book = book,
                                onClick = { onOpenBook(book) },
                                onOpenSetup = { onOpenBookSetup(book) },
                                onRequestCover = onRequestCover,
                                selectionMode = isReadingSelectionMode,
                                isSelected = isSelected,
                                onStartSelection = { onStartReadingSelection(book) },
                                onToggleSelection = { onToggleReadingSelection(book) }
                            )
                        }
                    }
                }
            }
        }

        if (isReadingSelectionMode) {
            ReadingSelectionActionTopBar(
                selectedCount = selectedReadingBooks.size,
                allSelected = allReadingSelected,
                eInkMode = state.preferences.eInkMode,
                onSelectAll = { onSelectAllReadingBooks(state.readingBooks) },
                onResetSelected = onRequestResetSelected,
                onMarkAsRead = onMarkSelectedAsRead,
                onCancel = onClearReadingSelection,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .zIndex(2f)
                    .statusBarsPadding()
                    .padding(horizontal = 12.dp, vertical = 8.dp)
            )
        }
    }
}

@Composable
private fun FloatingBottomNavigationPill(
    activeTab: LibraryTab,
    onSelectTab: (LibraryTab) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    val colorScheme = MaterialTheme.colorScheme
    Surface(
        shape = CircleShape,
        color = colorScheme.surface.copy(alpha = 0.96f),
        tonalElevation = 6.dp,
        shadowElevation = 10.dp,
        border = BorderStroke(1.dp, colorScheme.outlineVariant.copy(alpha = 0.65f)),
        modifier = modifier
            .widthIn(max = 560.dp)
            .fillMaxWidth()
            .alpha(if (enabled) 1f else 0.38f)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp, vertical = 5.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            LibraryTab.entries.forEach { tab ->
                val selected = tab == activeTab
                val tabLabel = stringResource(tab.labelRes)
                Surface(
                    onClick = { onSelectTab(tab) },
                    enabled = enabled,
                    shape = CircleShape,
                    color = if (selected) {
                        colorScheme.primaryContainer.copy(alpha = 0.55f)
                    } else {
                        Color.Transparent
                    },
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 52.dp)
                        .testTag(tab.testTag)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 6.dp, horizontal = 2.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Icon(
                            imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                            contentDescription = tabLabel,
                            tint = if (selected) colorScheme.primary else colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(21.dp)
                        )
                        Text(
                            text = tabLabel,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            color = if (selected) colorScheme.primary else colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptyFilterNotice(text: String) {
    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceVariant,
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(24.dp)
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
                text = stringResource(R.string.folders_default_reading_setup),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ModePillButton(
                    selected = defaultMode == ReadingMode.FULL_PAGE,
                    label = stringResource(ReadingMode.FULL_PAGE.shortLabelRes),
                    icon = Icons.Outlined.FitScreen,
                    onClick = { onModeChange(ReadingMode.FULL_PAGE) },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("quick_mode_full")
                )
                ModePillButton(
                    selected = defaultMode == ReadingMode.PANEL_BY_PANEL,
                    label = stringResource(ReadingMode.PANEL_BY_PANEL.shortLabelRes),
                    icon = Icons.Outlined.ViewCarousel,
                    onClick = { onModeChange(ReadingMode.PANEL_BY_PANEL) },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("quick_mode_panel")
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ModePillButton(
                    selected = defaultType == ComicType.COMIC,
                    label = stringResource(ComicType.COMIC.fullLabelRes),
                    icon = Icons.Outlined.MenuBook,
                    onClick = { onTypeChange(ComicType.COMIC) },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("quick_type_comic")
                )
                ModePillButton(
                    selected = defaultType == ComicType.MANGA,
                    label = stringResource(ComicType.MANGA.fullLabelRes),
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
    icon: ImageVector,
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

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ContinueReadingCard(
    book: ComicBookEntity,
    onContinue: () -> Unit,
    onConfigure: () -> Unit,
    onRequestCover: (ComicBookEntity, Int, Int, Boolean) -> Unit,
    selectionMode: Boolean = false,
    isSelected: Boolean = false,
    onStartSelection: () -> Unit = {},
    onToggleSelection: () -> Unit = {}
) {
    val colorScheme = MaterialTheme.colorScheme
    val haptics = LocalHapticFeedback.current
    val mode = book.readingModeEnum()
    val type = book.comicTypeEnum()
    Surface(
        shape = MaterialTheme.shapes.large,
        color = if (isSelected) colorScheme.primaryContainer.copy(alpha = 0.3f) else colorScheme.surface,
        border = BorderStroke(
            width = if (isSelected) 2.dp else 1.dp,
            color = if (isSelected) colorScheme.primary else colorScheme.outlineVariant
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.large)
            .combinedClickable(
                onClick = {
                    if (selectionMode) onToggleSelection() else onContinue()
                },
                onLongClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    if (selectionMode) onToggleSelection() else onStartSelection()
                }
            )
            .testTag("continue_reading_card")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box {
                BookCoverThumbnail(
                    book = book,
                    onRequestCover = onRequestCover,
                    modifier = Modifier
                        .width(76.dp)
                        .aspectRatio(0.68f)
                        .clip(MaterialTheme.shapes.small)
                )
                if (selectionMode) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(4.dp)
                            .size(22.dp)
                            .clip(CircleShape)
                            .background(
                                if (isSelected) colorScheme.primary else Color.Black.copy(alpha = 0.45f)
                            )
                            .border(
                                width = 1.5.dp,
                                color = if (isSelected) colorScheme.onPrimary else Color.White,
                                shape = CircleShape
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        if (isSelected) {
                            Icon(
                                imageVector = Icons.Outlined.Check,
                                contentDescription = stringResource(R.string.cd_selected_item, book.title),
                                tint = colorScheme.onPrimary,
                                modifier = Modifier.size(14.dp)
                            )
                        }
                    }
                }
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = stringResource(R.string.reading_continue_label_caps),
                    style = MaterialTheme.typography.labelSmall,
                    color = colorScheme.primary
                )
                Text(
                    text = book.title,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${stringResource(mode.labelRes)} • ${stringResource(type.labelRes)} (${type.readingDirection.arrowLabel})",
                    style = MaterialTheme.typography.bodySmall,
                    color = colorScheme.onSurfaceVariant
                )
                LinearProgressIndicator(
                    progress = { book.progressFraction },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(5.dp)
                        .clip(CircleShape),
                    color = colorScheme.primary,
                    trackColor = colorScheme.surfaceVariant
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(
                            R.string.library_page_progress,
                            book.currentPage + 1,
                            book.pageCount.coerceAtLeast(1)
                        ),
                        style = MaterialTheme.typography.labelMedium,
                        color = colorScheme.onSurfaceVariant
                    )
                    if (!selectionMode) {
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            IconButton(
                                onClick = onConfigure,
                                modifier = Modifier.size(48.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Tune,
                                    contentDescription = stringResource(R.string.cd_configure_item, book.title),
                                    tint = colorScheme.primary
                                )
                            }
                            Surface(
                                onClick = onContinue,
                                shape = CircleShape,
                                color = colorScheme.primary,
                                modifier = Modifier.height(40.dp)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 14.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.PlayArrow,
                                        contentDescription = null,
                                        tint = colorScheme.onPrimary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = stringResource(R.string.reading_resume_button),
                                        style = MaterialTheme.typography.labelLarge,
                                        color = colorScheme.onPrimary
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

@Composable
private fun BookCoverThumbnail(
    book: ComicBookEntity,
    onRequestCover: (ComicBookEntity, Int, Int, Boolean) -> Unit,
    modifier: Modifier = Modifier,
    linkedCoverUrl: String? = null
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val resolvedMetadataCoverUrl = resolveLinkedMetadataCoverUrl(
        book = book,
        linkedCoverUrl = linkedCoverUrl ?: LocalLinkedCoverUrls.current[book.documentUri]
    )
    BoxWithConstraints(modifier = modifier) {
        val widthPx = with(density) { maxWidth.toPx() }.roundToInt().coerceIn(120, 420)
        val heightPx = with(density) { maxHeight.toPx() }.roundToInt().coerceIn(160, 620)
        val coverPath = book.coverPath
        var remoteLoadError by remember(resolvedMetadataCoverUrl) { mutableStateOf(false) }
        val showRemoteCover = resolvedMetadataCoverUrl != null && !remoteLoadError
        val needsAutoPage1Cover = !showRemoteCover &&
            !book.hasCustomCover &&
            (coverPath == null || !coverPath.contains("page1_v2_"))
        var loadError by remember(coverPath) { mutableStateOf(false) }

        LaunchedEffect(
            book.documentUri,
            book.fileSizeBytes,
            book.lastModifiedAt,
            coverPath,
            book.hasCustomCover,
            showRemoteCover,
            widthPx,
            heightPx
        ) {
            if (needsAutoPage1Cover) {
                onRequestCover(book, widthPx, heightPx, false)
            }
        }

        LaunchedEffect(loadError, coverPath, showRemoteCover) {
            if (loadError && !showRemoteCover && !book.hasCustomCover) {
                onRequestCover(book, widthPx, heightPx, true)
            }
        }

        if (showRemoteCover && resolvedMetadataCoverUrl != null) {
            val remoteRequest = remember(context, resolvedMetadataCoverUrl, widthPx, heightPx) {
                ImageRequest.Builder(context)
                    .data(resolvedMetadataCoverUrl)
                    .size(widthPx, heightPx)
                    .precision(Precision.INEXACT)
                    .allowRgb565(true)
                    .crossfade(false)
                    .build()
            }
            AsyncImage(
                model = remoteRequest,
                contentDescription = stringResource(R.string.cd_book_cover),
                contentScale = ContentScale.Crop,
                onError = { remoteLoadError = true },
                modifier = Modifier.fillMaxSize()
            )
        } else if (coverPath != null && !loadError) {
            val imageRequest = remember(context, coverPath, widthPx, heightPx) {
                ImageRequest.Builder(context)
                    .data(File(coverPath))
                    .size(widthPx, heightPx)
                    .precision(Precision.INEXACT)
                    .allowRgb565(true)
                    .crossfade(false)
                    .build()
            }
            AsyncImage(
                model = imageRequest,
                contentDescription = stringResource(R.string.cd_book_cover),
                contentScale = ContentScale.Crop,
                onError = { loadError = true },
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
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
                        text = book.format,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = book.title,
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
            .padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 112.dp),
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
                text = if (hasLinkedFolders) stringResource(R.string.empty_library_linked_no_files) else stringResource(R.string.empty_library_title),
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
