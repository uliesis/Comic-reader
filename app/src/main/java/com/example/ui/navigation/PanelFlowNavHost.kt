package com.example.ui.navigation

import android.net.Uri
import android.util.Base64
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.ui.collection.CollectionScreen
import com.example.ui.collection.CollectionViewModel
import com.example.ui.detail.ComicDetailScreen
import com.example.ui.detail.ComicDetailViewModel
import com.example.ui.explore.ExploreTabContent
import com.example.ui.explore.ExploreViewModel
import com.example.ui.guides.ReadingGuidesScreen
import com.example.ui.guides.ReadingGuidesViewModel
import com.example.ui.library.LibraryScreen
import com.example.ui.library.LibraryTab
import com.example.ui.library.LibraryViewModel
import com.example.ui.library.PreferencesBottomSheet
import com.example.data.sync.NearbySyncPhase
import com.example.ui.opds.OpdsExplorerScreen
import com.example.ui.opds.OpdsViewModel
import com.example.ui.reader.ReaderScreen
import com.example.ui.reader.ReaderViewModel
import com.example.ui.stats.MonthlyRecapScreen
import com.example.ui.stats.ReadingStatsScreen
import com.example.ui.stats.ReadingStatsViewModel
import com.example.ui.stats.YearlyRecapScreen
import com.example.ui.sync.NearbySyncDialog
import com.example.ui.sync.NearbySyncViewModel

object Routes {
    const val LIBRARY = "library"
    const val STATS = "stats"
    const val YEARLY_RECAP = "yearly_recap"
    const val MONTHLY_RECAP = "monthly_recap"
    const val EXPLORE = "explore"
    const val GUIDES = "guides?focusGuideId={focusGuideId}"
    const val READER = "reader/{bookUriB64}?page={page}"
    const val COMIC_DETAIL = "comic_detail?docUriB64={docUriB64}&colId={colId}&stepId={stepId}"
    const val OPDS_BROWSER = "opds_browser/{serverId}"

    fun guides(focusGuideId: Long? = null): String {
        val gId = focusGuideId ?: -1L
        return "guides?focusGuideId=$gId"
    }

    fun opdsBrowser(serverId: String): String {
        return "opds_browser/${Uri.encode(serverId)}"
    }

    fun encodeBookUri(bookUri: String): String {
        if (bookUri.isBlank()) return ""
        return Base64.encodeToString(
            bookUri.toByteArray(Charsets.UTF_8),
            Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING
        )
    }

    fun reader(bookUri: String, pageIndex: Int? = null): String {
        val base = "reader/${encodeBookUri(bookUri)}"
        return if (pageIndex != null && pageIndex >= 0) "$base?page=$pageIndex" else base
    }

    fun comicDetail(
        docUri: String? = null,
        colId: Long? = null,
        stepId: Long? = null
    ): String {
        val token = encodeBookUri(docUri.orEmpty())
        val cId = colId ?: -1L
        val sId = stepId ?: -1L
        return "comic_detail?docUriB64=$token&colId=$cId&stepId=$sId"
    }

    fun decodeBookUri(token: String): String {
        if (token.isBlank()) return ""
        return runCatching {
            String(
                Base64.decode(token, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING),
                Charsets.UTF_8
            )
        }.getOrDefault("")
    }
}

@Composable
fun PanelFlowNavHost(
    libraryViewModel: LibraryViewModel = viewModel(),
    pendingOpenBookUri: String? = null,
    onConsumePendingOpenBookUri: () -> Unit = {}
) {
    val navController = rememberNavController()
    val libraryState by libraryViewModel.uiState.collectAsStateWithLifecycle()
    val libraryLinkState by libraryViewModel.linkUiState.collectAsStateWithLifecycle()
    val updateState by libraryViewModel.updateState.collectAsStateWithLifecycle()
    val nearbySyncViewModel: NearbySyncViewModel = viewModel()
    val nearbySyncState by nearbySyncViewModel.syncState.collectAsStateWithLifecycle()
    val nearbyLinkedFolders by nearbySyncViewModel.linkedFolders.collectAsStateWithLifecycle()
    val opdsViewModel: OpdsViewModel = viewModel()
    val opdsServers by opdsViewModel.servers.collectAsStateWithLifecycle()
    val opdsBrowserState by opdsViewModel.browserState.collectAsStateWithLifecycle()
    var pendingLibraryTab by remember { mutableStateOf<LibraryTab?>(null) }
    var lastAutoOpenedSyncUri by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(pendingOpenBookUri) {
        val targetUri = pendingOpenBookUri?.trim()?.takeIf { it.isNotEmpty() } ?: return@LaunchedEffect
        onConsumePendingOpenBookUri()
        navController.navigate(Routes.reader(targetUri)) {
            launchSingleTop = true
        }
    }

    val completedSyncUri = (nearbySyncState.phase as? NearbySyncPhase.Completed)?.receivedComicDocumentUri
    LaunchedEffect(completedSyncUri) {
        if (!completedSyncUri.isNullOrBlank() && completedSyncUri != lastAutoOpenedSyncUri) {
            lastAutoOpenedSyncUri = completedSyncUri
            navController.navigate(Routes.comicDetail(docUri = completedSyncUri))
        } else if (completedSyncUri == null) {
            lastAutoOpenedSyncUri = null
        }
    }

    NavHost(
        navController = navController,
        startDestination = Routes.LIBRARY
    ) {
        composable(Routes.LIBRARY) {
            val collectionViewModel: CollectionViewModel = viewModel()
            val collectionState by collectionViewModel.uiState.collectAsStateWithLifecycle()

            LibraryScreen(
                state = libraryState,
                updateState = updateState,
                onLinkFolder = libraryViewModel::linkFolder,
                onRescanFolders = libraryViewModel::rescanAllFolders,
                onUnlinkFolder = libraryViewModel::unlinkFolder,
                onDeleteBook = libraryViewModel::deleteBook,
                onImportSingleFile = { uri, _ ->
                    libraryViewModel.importSingleFile(uri) { docUri ->
                        navController.navigate(Routes.reader(docUri))
                    }
                },
                onOpenBook = { book ->
                    navController.navigate(Routes.comicDetail(docUri = book.documentUri))
                },
                onOpenBookSetup = libraryViewModel::openBookSetup,
                onCloseBookSetup = libraryViewModel::closeBookSetup,
                onUpdateBookSettings = libraryViewModel::updateBookSettings,
                onSearchQueryChange = libraryViewModel::onSearchQueryChange,
                onFilterChange = libraryViewModel::onFilterChange,
                onStatusFilterChange = libraryViewModel::onStatusFilterChange,
                onSortOrderChange = libraryViewModel::onSortOrderChange,
                onLibraryViewModeChange = libraryViewModel::setLibraryViewMode,
                onOpenSeries = libraryViewModel::openSeries,
                onCloseSeries = libraryViewModel::closeSeries,
                onMoveBookToSeries = libraryViewModel::moveBookToSeries,
                onRemoveBookFromSeries = libraryViewModel::removeBookFromSeries,
                onRenameSeries = libraryViewModel::renameSeries,
                onResetSeriesGrouping = libraryViewModel::resetAllSeriesGrouping,
                onStartSelection = libraryViewModel::startSelection,
                onToggleBookSelection = libraryViewModel::toggleBookSelection,
                onSelectAllVisible = libraryViewModel::selectAllVisibleBooks,
                onClearSelection = libraryViewModel::clearSelection,
                onMoveSelectedToSeries = libraryViewModel::moveSelectedBooksToSeries,
                onRemoveSelectedFromSeries = libraryViewModel::removeSelectedBooksFromSeries,
                onMarkSelectedBooksType = libraryViewModel::markSelectedBooksType,
                onDeleteSelectedBooks = libraryViewModel::deleteSelectedBooks,
                onDefaultModeChange = libraryViewModel::setDefaultReadingMode,
                onDefaultTypeChange = libraryViewModel::setDefaultComicType,
                onShowGuidesChange = libraryViewModel::setShowPanelGuides,
                onDimOutsideChange = libraryViewModel::setDimOutsidePanel,
                onAutoRotateWidePanelsChange = libraryViewModel::setAutoRotateWidePanels,
                onPanelSwipeActionChange = libraryViewModel::setPanelSwipeAction,
                onThemeModeChange = libraryViewModel::setThemeMode,
                onDoubleTapZoomChange = libraryViewModel::setDoubleTapZoomScale,
                onPageTurnAnimationChange = libraryViewModel::setPageTurnAnimation,
                onPanelTransitionAnimatedChange = libraryViewModel::setPanelTransitionAnimated,
                onAlwaysShowInPairsChange = libraryViewModel::setAlwaysShowInPairs,
                onEInkModeChange = libraryViewModel::setEInkMode,
                onKeepScreenOnChange = libraryViewModel::setKeepScreenOn,
                onAutoPageBackgroundColorChange = libraryViewModel::setAutoPageBackgroundColor,
                onAutoMarginCropChange = libraryViewModel::setAutoMarginCrop,
                onAppLanguageChange = libraryViewModel::setAppLanguage,
                onAutoUpdateEnabledChange = libraryViewModel::setAutoUpdateEnabled,
                onAutoUpdateWifiOnlyChange = libraryViewModel::setAutoUpdateWifiOnly,
                onCheckForUpdatesNow = libraryViewModel::checkForUpdatesManually,
                onUpdateNow = libraryViewModel::startUpdateDownloadAndInstall,
                onDismissUpdateLater = libraryViewModel::dismissUpdateDialogLater,
                onSkipUpdateVersion = libraryViewModel::skipCurrentUpdateVersion,
                onHideUpdateProgress = libraryViewModel::hideDownloadProgressDialog,
                onShowUpdateProgress = libraryViewModel::showDownloadProgressDialog,
                onCancelUpdateDownload = libraryViewModel::cancelUpdateDownload,
                onInstallReadyUpdate = libraryViewModel::installDownloadedUpdateIfReady,
                onConsumePendingInstallerLaunch = libraryViewModel::consumePendingInstallerLaunch,
                onDismissUnknownSourcesDialog = libraryViewModel::dismissUnknownSourcesPermissionDialog,
                onAppResumedForUpdateInstall = libraryViewModel::onAppResumedForUpdateInstall,
                onBuildApkInstallIntent = libraryViewModel::buildApkInstallIntent,
                onBuildUnknownSourcesSettingsIntent = libraryViewModel::buildUnknownSourcesSettingsIntent,
                onRequestCover = libraryViewModel::requestBookCover,
                onCancelImport = libraryViewModel::cancelImport,
                onOpenStats = { navController.navigate(Routes.STATS) },
                onOpenExplore = { navController.navigate(Routes.EXPLORE) },
                onOpenGuides = { navController.navigate(Routes.guides()) },
                pendingTabSelection = pendingLibraryTab,
                onConsumePendingTabSelection = { pendingLibraryTab = null },
                onSaveComicVineApiKey = libraryViewModel::saveComicVineApiKey,
                onClearComicVineApiKey = libraryViewModel::clearComicVineApiKey,
                onUpdateCollectionComic = libraryViewModel::updateCollectionComic,
                onDeleteCollectionComic = libraryViewModel::deleteCollectionComic,
                linkUiState = libraryLinkState,
                onOpenLinkSeries = libraryViewModel::openLinkSeriesDialog,
                onSelectGuideForSeriesMatch = libraryViewModel::onSelectGuideForSeriesMatch,
                onConfirmSeriesGuideLinks = libraryViewModel::confirmSeriesGuideLinks,
                onDismissSeriesLinkDialogs = libraryViewModel::dismissSeriesLinkDialogs,
                onOpenLinkSingleBook = libraryViewModel::openLinkSingleBookDialog,
                onSelectGuideForSingleBook = libraryViewModel::onSelectGuideForSingleBook,
                onConfirmSingleBookLink = libraryViewModel::confirmSingleBookLink,
                onDismissSingleBookLinkDialog = libraryViewModel::dismissSingleBookLinkDialog,
                onSendBackupToOtherDevice = nearbySyncViewModel::startSendFullBackup,
                onReceiveBackupFromOtherDevice = nearbySyncViewModel::startReceive,
                onSendComicToOtherDevice = nearbySyncViewModel::startSendSingleComic,
                onStartSeriesSelection = libraryViewModel::startSeriesSelection,
                onToggleSeriesSelection = libraryViewModel::toggleSeriesSelection,
                onSelectAllSeries = libraryViewModel::selectAllSeries,
                onClearSeriesSelection = libraryViewModel::clearSeriesSelection,
                onMarkSelectedSeriesType = libraryViewModel::markSelectedSeriesType,
                onStartLinkedGuideSelection = libraryViewModel::startLinkedGuideSelection,
                onToggleLinkedGuideSelection = libraryViewModel::toggleLinkedGuideSelection,
                onSelectAllLinkedGuides = libraryViewModel::selectAllLinkedGuides,
                onClearLinkedGuideSelection = libraryViewModel::clearLinkedGuideSelection,
                onMarkSelectedLinkedGuidesType = libraryViewModel::markSelectedLinkedGuidesType,
                onDissolveSelectedSeriesOnly = libraryViewModel::dissolveSelectedSeriesOnly,
                onDeleteSelectedSeriesAndComics = libraryViewModel::deleteSelectedSeriesAndComics,
                onStartReadingSelection = libraryViewModel::startReadingSelection,
                onToggleReadingSelection = libraryViewModel::toggleReadingSelection,
                onSelectAllReadingBooks = libraryViewModel::selectAllReadingBooks,
                onClearReadingSelection = libraryViewModel::clearReadingSelection,
                onResetSelectedReadingBooks = libraryViewModel::resetSelectedReadingBooks,
                onMarkSelectedReadingBooksAsRead = libraryViewModel::markSelectedReadingBooksAsRead,
                onToggleLibrarySection = libraryViewModel::toggleLibrarySectionExpanded,
                onExpandAllLibraryGroups = libraryViewModel::expandAllLibraryGroups,
                onCollapseAllLibraryGroups = libraryViewModel::collapseAllLibraryGroups,
                onLibraryDisplayLayoutChange = libraryViewModel::setLibraryDisplayLayout,
                onOpenMultiSelectLinkGuide = libraryViewModel::openMultiSelectLinkGuideDialog,
                onDismissMultiSelectLinkGuide = libraryViewModel::dismissMultiSelectLinkGuideDialog,
                onLinkSelectedBooksToExistingGuide = libraryViewModel::linkSelectedBooksToExistingGuide,
                onCreateGuideAndLinkSelectedBooks = libraryViewModel::createGuideAndLinkSelectedBooks,
                onConfirmPostGuideSeriesAssignment = libraryViewModel::confirmPostGuideSeriesAssignment,
                onDismissPostGuideSeriesAssignment = libraryViewModel::dismissPostGuideSeriesAssignment,
                onOpenLibraryComicVineSearch = libraryViewModel::openLibraryComicVineSearch,
                onDismissLibraryMissingApiKeyDialog = libraryViewModel::dismissLibraryMissingApiKeyDialog,
                onLibraryComicVineTitleQueryChange = libraryViewModel::onLibraryComicVineTitleQueryChange,
                onLibraryComicVineIssueQueryChange = libraryViewModel::onLibraryComicVineIssueQueryChange,
                onSearchLibraryComicVine = libraryViewModel::searchLibraryComicVineIssues,
                onSelectLibraryComicVineResult = libraryViewModel::selectLibraryComicVineResult,
                onConfirmLibraryComicVineGuideOption = libraryViewModel::confirmLibraryComicVineGuideOption,
                onDismissLibraryComicVineDialogs = libraryViewModel::dismissLibraryComicVineDialogs,
                onOpenLibraryCatalogIdentify = libraryViewModel::openLibraryCatalogIdentifyForBooks,
                onIdentifySeriesCatalog = libraryViewModel::openLibraryCatalogIdentifyForSeries,
                onCatalogSourceChange = libraryViewModel::setCatalogSource,
                onCatalogTitleQueryChange = libraryViewModel::onCatalogTitleQueryChange,
                onCatalogIssueQueryChange = libraryViewModel::onCatalogIssueQueryChange,
                onSearchCatalog = libraryViewModel::searchCatalog,
                onSelectCatalogCvIssue = libraryViewModel::selectCatalogCvIssue,
                onSelectCatalogSeries = libraryViewModel::selectCatalogSeries,
                onChooseCatalogMangaUpdatesMode = libraryViewModel::chooseCatalogMangaUpdatesMode,
                onCatalogChapterFilterChange = libraryViewModel::onCatalogChapterFilterChange,
                onSelectCatalogMuChapter = libraryViewModel::selectCatalogMuChapter,
                onConfirmCatalogMatches = libraryViewModel::confirmCatalogMatches,
                onConfirmCatalogGuideOption = libraryViewModel::confirmCatalogGuideOption,
                onBackCatalogIdentifyStep = libraryViewModel::backCatalogIdentifyStep,
                onDismissCatalogIdentify = libraryViewModel::dismissCatalogIdentify,
                collectionContent = { openSettings, showMessage ->
                    CollectionScreen(
                        state = collectionState,
                        onBack = null,
                        onOpenExplore = { navController.navigate(Routes.EXPLORE) },
                        onOpenGuides = { navController.navigate(Routes.guides()) },
                        onOpenSettings = openSettings,
                        onSearchQueryChange = collectionViewModel::onSearchQueryChange,
                        onReadFilterChange = collectionViewModel::setReadFilter,
                        onReadingFilterChange = collectionViewModel::setReadingFilter,
                        onTogglePublisherExpanded = collectionViewModel::togglePublisherExpanded,
                        onToggleGroupExpanded = collectionViewModel::toggleGroupExpanded,
                        onExpandAll = collectionViewModel::expandAll,
                        onCollapseAll = collectionViewModel::collapseAll,
                        onOpenComicDetail = { comic ->
                            navController.navigate(
                                Routes.comicDetail(
                                    docUri = comic.linkedDocumentUri,
                                    colId = comic.id
                                )
                            )
                        },
                        onOpenComicEditor = collectionViewModel::openComicEditor,
                        onCloseComicEditor = collectionViewModel::closeComicEditor,
                        onOpenAddDialog = collectionViewModel::openAddComicDialog,
                        onCloseAddDialog = collectionViewModel::closeAddComicDialog,
                        onAddManualComic = collectionViewModel::addManualComic,
                        onUpdateComic = collectionViewModel::updateComic,
                        onDeleteComic = collectionViewModel::deleteComic,
                        onShowSnackbarMessage = showMessage,
                        onClearStatus = collectionViewModel::clearStatusMessage
                    )
                },
                statsContent = { onOpenSettings ->
                    val statsViewModel: ReadingStatsViewModel = viewModel()
                    val statsState by statsViewModel.uiState.collectAsStateWithLifecycle()
                    ReadingStatsScreen(
                        state = statsState,
                        onBack = null,
                        onOpenSettings = onOpenSettings,
                        bottomContentPadding = 112.dp,
                        onSelectPeriod = statsViewModel::selectPeriod,
                        onSaveGoals = statsViewModel::saveGoals,
                        onOpenYearlyRecap = { navController.navigate(Routes.YEARLY_RECAP) },
                        onOpenMonthlyRecap = { navController.navigate(Routes.MONTHLY_RECAP) },
                        onDismissAchievementDialog = statsViewModel::dismissAchievementDialog,
                        onOpenGuide = { guideId -> navController.navigate(Routes.guides(guideId)) },
                        onClearStats = statsViewModel::clearAllStatistics
                    )
                },
                opdsServers = opdsServers,
                onTestOpdsConnection = opdsViewModel::testConnection,
                onSaveOpdsServer = opdsViewModel::addServer,
                onDeleteOpdsServer = opdsViewModel::deleteServer,
                onOpenOpdsServer = { server ->
                    opdsViewModel.openServer(server.id)
                    navController.navigate(Routes.opdsBrowser(server.id))
                },
                onClearStatus = libraryViewModel::clearStatusMessage
            )
        }

        composable(
            route = Routes.OPDS_BROWSER,
            arguments = listOf(navArgument("serverId") { type = NavType.StringType })
        ) { backStackEntry ->
            val serverId = backStackEntry.arguments?.getString("serverId").orEmpty()
            LaunchedEffect(serverId) {
                if (serverId.isNotBlank() && opdsBrowserState.server?.id != serverId) {
                    opdsViewModel.openServer(serverId)
                }
            }

            OpdsExplorerScreen(
                state = opdsBrowserState,
                onBackToLibrary = { navController.popBackStack() },
                onNavigateUpInCatalog = opdsViewModel::navigateUpInCatalog,
                onRetry = opdsViewModel::retryCurrentFeed,
                onEntryClick = opdsViewModel::onEntryClicked,
                onLoadNextPage = opdsViewModel::loadNextPage,
                onDownloadFolderSelected = opdsViewModel::onDownloadFolderSelected,
                onDismissFolderPickerPrompt = opdsViewModel::dismissFolderPickerPrompt,
                onCancelDownload = opdsViewModel::cancelActiveDownload,
                onDismissDownloadError = opdsViewModel::dismissDownloadError,
                onOpenDownloadedComic = { docUri ->
                    navController.navigate(Routes.reader(docUri))
                },
                onConsumeReadyToOpenUri = opdsViewModel::consumeReadyToOpenUri,
                resolveAuthHeaderForThumbnail = opdsViewModel::authHeaderForThumbnail
            )
        }

        composable(Routes.STATS) {
            val statsViewModel: ReadingStatsViewModel = viewModel()
            val statsState by statsViewModel.uiState.collectAsStateWithLifecycle()
            var showStatsPrefsSheet by remember { mutableStateOf(false) }

            ReadingStatsScreen(
                state = statsState,
                onBack = { navController.popBackStack() },
                onOpenSettings = { showStatsPrefsSheet = true },
                onSelectPeriod = statsViewModel::selectPeriod,
                onSaveGoals = statsViewModel::saveGoals,
                onOpenYearlyRecap = { navController.navigate(Routes.YEARLY_RECAP) },
                onOpenMonthlyRecap = { navController.navigate(Routes.MONTHLY_RECAP) },
                onDismissAchievementDialog = statsViewModel::dismissAchievementDialog,
                onOpenGuide = { guideId -> navController.navigate(Routes.guides(guideId)) },
                onClearStats = statsViewModel::clearAllStatistics
            )

            if (showStatsPrefsSheet) {
                PreferencesBottomSheet(
                    preferences = libraryState.preferences,
                    updateState = updateState,
                    onDismiss = { showStatsPrefsSheet = false },
                    onDefaultModeChange = libraryViewModel::setDefaultReadingMode,
                    onDefaultTypeChange = libraryViewModel::setDefaultComicType,
                    onShowGuidesChange = libraryViewModel::setShowPanelGuides,
                    onDimOutsideChange = libraryViewModel::setDimOutsidePanel,
                    onAutoRotateWidePanelsChange = libraryViewModel::setAutoRotateWidePanels,
                    onPanelSwipeActionChange = libraryViewModel::setPanelSwipeAction,
                    onThemeModeChange = libraryViewModel::setThemeMode,
                    onDoubleTapZoomChange = libraryViewModel::setDoubleTapZoomScale,
                    onPageTurnAnimationChange = libraryViewModel::setPageTurnAnimation,
                    onPanelTransitionAnimatedChange = libraryViewModel::setPanelTransitionAnimated,
                    onAlwaysShowInPairsChange = libraryViewModel::setAlwaysShowInPairs,
                    onEInkModeChange = libraryViewModel::setEInkMode,
                    onKeepScreenOnChange = libraryViewModel::setKeepScreenOn,
                    onAutoPageBackgroundColorChange = libraryViewModel::setAutoPageBackgroundColor,
                    onAutoMarginCropChange = libraryViewModel::setAutoMarginCrop,
                    onAppLanguageChange = libraryViewModel::setAppLanguage,
                    onAutoUpdateEnabledChange = libraryViewModel::setAutoUpdateEnabled,
                    onAutoUpdateWifiOnlyChange = libraryViewModel::setAutoUpdateWifiOnly,
                    onCheckForUpdatesNow = libraryViewModel::checkForUpdatesManually,
                    onInstallReadyUpdate = {
                        showStatsPrefsSheet = false
                        libraryViewModel.installDownloadedUpdateIfReady()
                    },
                    onResetSeriesGrouping = libraryViewModel::resetAllSeriesGrouping,
                    hasComicVineApiKey = libraryState.hasComicVineApiKey,
                    maskedComicVineApiKeyHint = libraryState.maskedComicVineApiKeyHint,
                    onSaveComicVineApiKey = libraryViewModel::saveComicVineApiKey,
                    onClearComicVineApiKey = libraryViewModel::clearComicVineApiKey,
                    onSendBackupToOtherDevice = nearbySyncViewModel::startSendFullBackup,
                    onReceiveBackupFromOtherDevice = nearbySyncViewModel::startReceive
                )
            }
        }

        composable(Routes.YEARLY_RECAP) {
            val statsViewModel: ReadingStatsViewModel = viewModel()
            val statsState by statsViewModel.uiState.collectAsStateWithLifecycle()

            YearlyRecapScreen(
                state = statsState,
                onBack = { navController.popBackStack() },
                onStepYear = statsViewModel::stepRecapYear
            )
        }

        composable(Routes.MONTHLY_RECAP) {
            val statsViewModel: ReadingStatsViewModel = viewModel()
            val statsState by statsViewModel.uiState.collectAsStateWithLifecycle()

            MonthlyRecapScreen(
                state = statsState,
                onBack = { navController.popBackStack() },
                onStepMonth = statsViewModel::stepRecapMonth
            )
        }

        composable(Routes.EXPLORE) {
            val exploreViewModel: ExploreViewModel = viewModel()
            val exploreState by exploreViewModel.uiState.collectAsStateWithLifecycle()
            var showExplorePrefsSheet by remember { mutableStateOf(false) }

            ExploreTabContent(
                state = exploreState,
                onBack = { navController.popBackStack() },
                onSourceChange = exploreViewModel::setSource,
                onQueryChange = exploreViewModel::onSearchQueryChange,
                onSearch = exploreViewModel::search,
                onOpenSeriesDetail = exploreViewModel::openSeriesDetail,
                onCloseSeriesDetail = exploreViewModel::closeSeriesDetail,
                onToggleIssueChecked = exploreViewModel::toggleIssueChecked,
                onSelectAll = exploreViewModel::selectAllRemainingIssues,
                onDeselectAll = exploreViewModel::deselectAllRemainingIssues,
                onImportFullSeries = exploreViewModel::requestImportFullSeries,
                onImportSelected = exploreViewModel::requestImportSelectedIssues,
                onAnswerLinkPrompt = exploreViewModel::onAnswerLinkPrompt,
                onSelectSeriesForMatching = exploreViewModel::onSelectSeriesForMatching,
                onConfirmImportWithMatches = exploreViewModel::confirmImportWithMatches,
                onProceedToGuideChoice = exploreViewModel::onMatchesConfirmedProceedToGuideChoice,
                onDismissAskLinkPrompt = exploreViewModel::dismissAskLinkPrompt,
                onDismissPickSeriesPrompt = exploreViewModel::dismissPickSeriesPrompt,
                onDismissMatchingPreview = exploreViewModel::dismissMatchingPreview,
                onContinueWithoutFiles = exploreViewModel::proceedWithoutLocalFiles,
                onBackFromMatchingPreview = exploreViewModel::backFromMatchingPreview,
                onBackFromGuideChoice = exploreViewModel::backFromGuideChoice,
                onConfirmCreateGuide = exploreViewModel::confirmImport,
                onConfirmGuideOption = exploreViewModel::confirmImportWithGuideOption,
                onDismissGuidePrompt = exploreViewModel::dismissGuidePrompt,
                onOpenSettings = { showExplorePrefsSheet = true },
                onOpenCollection = {
                    pendingLibraryTab = LibraryTab.COLLECTION
                    navController.popBackStack(Routes.LIBRARY, inclusive = false)
                },
                onOpenGuides = { navController.navigate(Routes.guides()) },
                onShowSnackbarMessage = null,
                onClearStatusMessage = exploreViewModel::clearStatusMessage
            )

            if (showExplorePrefsSheet) {
                PreferencesBottomSheet(
                    preferences = libraryState.preferences,
                    updateState = updateState,
                    onDismiss = { showExplorePrefsSheet = false },
                    onDefaultModeChange = libraryViewModel::setDefaultReadingMode,
                    onDefaultTypeChange = libraryViewModel::setDefaultComicType,
                    onShowGuidesChange = libraryViewModel::setShowPanelGuides,
                    onDimOutsideChange = libraryViewModel::setDimOutsidePanel,
                    onAutoRotateWidePanelsChange = libraryViewModel::setAutoRotateWidePanels,
                    onPanelSwipeActionChange = libraryViewModel::setPanelSwipeAction,
                    onThemeModeChange = libraryViewModel::setThemeMode,
                    onDoubleTapZoomChange = libraryViewModel::setDoubleTapZoomScale,
                    onPageTurnAnimationChange = libraryViewModel::setPageTurnAnimation,
                    onPanelTransitionAnimatedChange = libraryViewModel::setPanelTransitionAnimated,
                    onAlwaysShowInPairsChange = libraryViewModel::setAlwaysShowInPairs,
                    onEInkModeChange = libraryViewModel::setEInkMode,
                    onKeepScreenOnChange = libraryViewModel::setKeepScreenOn,
                    onAutoPageBackgroundColorChange = libraryViewModel::setAutoPageBackgroundColor,
                    onAutoMarginCropChange = libraryViewModel::setAutoMarginCrop,
                    onAppLanguageChange = libraryViewModel::setAppLanguage,
                    onAutoUpdateEnabledChange = libraryViewModel::setAutoUpdateEnabled,
                    onAutoUpdateWifiOnlyChange = libraryViewModel::setAutoUpdateWifiOnly,
                    onCheckForUpdatesNow = libraryViewModel::checkForUpdatesManually,
                    onInstallReadyUpdate = {
                        showExplorePrefsSheet = false
                        libraryViewModel.installDownloadedUpdateIfReady()
                    },
                    onResetSeriesGrouping = libraryViewModel::resetAllSeriesGrouping,
                    hasComicVineApiKey = libraryState.hasComicVineApiKey,
                    maskedComicVineApiKeyHint = libraryState.maskedComicVineApiKeyHint,
                    onSaveComicVineApiKey = libraryViewModel::saveComicVineApiKey,
                    onClearComicVineApiKey = libraryViewModel::clearComicVineApiKey,
                    onSendBackupToOtherDevice = nearbySyncViewModel::startSendFullBackup,
                    onReceiveBackupFromOtherDevice = nearbySyncViewModel::startReceive
                )
            }
        }

        composable(
            route = Routes.GUIDES,
            arguments = listOf(
                navArgument("focusGuideId") {
                    type = NavType.LongType
                    defaultValue = -1L
                }
            )
        ) { backStackEntry ->
            val focusGuideId = backStackEntry.arguments?.getLong("focusGuideId")?.takeIf { it > 0L }
            val guidesViewModel: ReadingGuidesViewModel = viewModel()
            val guidesState by guidesViewModel.uiState.collectAsStateWithLifecycle()

            LaunchedEffect(focusGuideId) {
                if (focusGuideId != null) {
                    guidesViewModel.focusGuide(focusGuideId)
                }
            }

            ReadingGuidesScreen(
                state = guidesState,
                onBack = { navController.popBackStack() },
                onOpenCollection = {
                    pendingLibraryTab = LibraryTab.COLLECTION
                    navController.popBackStack(Routes.LIBRARY, inclusive = false)
                },
                onStepsFilterChange = guidesViewModel::setStepsFilter,
                onTogglePublisherExpanded = guidesViewModel::togglePublisherExpanded,
                onToggleGuideExpanded = guidesViewModel::toggleGuideExpanded,
                onExpandAll = guidesViewModel::expandAllGuides,
                onCollapseAll = guidesViewModel::collapseAllGuides,
                onToggleShowReadStepsForGuide = guidesViewModel::toggleShowReadStepsForGuide,
                onToggleStepRead = guidesViewModel::toggleStepRead,
                onToggleStepReading = guidesViewModel::toggleStepReading,
                onMoveStepUp = guidesViewModel::moveStepUp,
                onMoveStepDown = guidesViewModel::moveStepDown,
                onOpenStepDetail = { step ->
                    navController.navigate(
                        Routes.comicDetail(
                            docUri = step.linkedDocumentUri,
                            colId = step.linkedComicId,
                            stepId = step.id
                        )
                    )
                },
                onOpenStepEditor = guidesViewModel::openStepComicEditor,
                onCloseComicEditor = guidesViewModel::closeComicEditor,
                onSaveEditedComic = guidesViewModel::saveEditedComic,
                onDeleteEditedComic = guidesViewModel::deleteEditedComic,
                onOpenCreateGuideDialog = guidesViewModel::openCreateGuideDialog,
                onCloseCreateGuideDialog = guidesViewModel::closeCreateGuideDialog,
                onCreateManualGuide = guidesViewModel::createManualGuide,
                onOpenRenameGuideDialog = guidesViewModel::openRenameGuideDialog,
                onCloseRenameGuideDialog = guidesViewModel::closeRenameGuideDialog,
                onRenameGuide = guidesViewModel::renameGuide,
                onOpenRenamePublisherDialog = guidesViewModel::openRenamePublisherDialog,
                onCloseRenamePublisherDialog = guidesViewModel::closeRenamePublisherDialog,
                onRenamePublisher = guidesViewModel::renamePublisher,
                onOpenAddStepDialog = guidesViewModel::openAddStepDialog,
                onCloseAddStepDialog = guidesViewModel::closeAddStepDialog,
                onAddStepToGuide = guidesViewModel::addStepToGuide,
                onOpenRelinkStepDialog = guidesViewModel::openRelinkStepDialog,
                onCloseRelinkStepDialog = guidesViewModel::closeRelinkStepDialog,
                onConfirmRelinkStep = guidesViewModel::confirmRelinkStep,
                onDeleteGuide = guidesViewModel::deleteGuide,
                onDeleteStep = guidesViewModel::deleteStep,
                onClearStatus = guidesViewModel::clearStatusMessage
            )
        }

        composable(
            route = Routes.COMIC_DETAIL,
            arguments = listOf(
                navArgument("docUriB64") {
                    type = NavType.StringType
                    defaultValue = ""
                },
                navArgument("colId") {
                    type = NavType.LongType
                    defaultValue = -1L
                },
                navArgument("stepId") {
                    type = NavType.LongType
                    defaultValue = -1L
                }
            )
        ) { backStackEntry ->
            val docUriToken = backStackEntry.arguments?.getString("docUriB64").orEmpty()
            val decodedUri = Routes.decodeBookUri(docUriToken).takeIf { it.isNotBlank() }
            val colId = backStackEntry.arguments?.getLong("colId")?.takeIf { it > 0L }
            val stepId = backStackEntry.arguments?.getLong("stepId")?.takeIf { it > 0L }
            val detailViewModel: ComicDetailViewModel = viewModel()
            val detailState by detailViewModel.uiState.collectAsStateWithLifecycle()
            var showDetailPrefsSheet by remember { mutableStateOf(false) }

            LaunchedEffect(decodedUri, colId, stepId) {
                detailViewModel.loadComic(decodedUri, colId, stepId)
            }

            ComicDetailScreen(
                state = detailState,
                onBack = { navController.popBackStack() },
                onRead = { docUri -> navController.navigate(Routes.reader(docUri)) },
                onOpenLinkDialog = detailViewModel::openLinkDialog,
                onCloseLinkDialog = detailViewModel::closeLinkDialog,
                onSelectGuideForLink = detailViewModel::selectGuideForLink,
                onConfirmSingleLink = detailViewModel::confirmSingleLink,
                onUnlinkComic = detailViewModel::unlinkCurrentComic,
                onOpenRelinkDialog = detailViewModel::openRelinkDialog,
                onCloseRelinkDialog = detailViewModel::closeRelinkDialog,
                onConfirmRelink = detailViewModel::confirmRelink,
                onClearStatus = detailViewModel::clearStatusMessage,
                onSendToOtherDevice = detailState.documentUri?.let { uri ->
                    { nearbySyncViewModel.startSendSingleComicByUri(uri) }
                },
                onOpenComicVineSearch = detailViewModel::openComicVineSearch,
                onDismissMissingApiKeyDialog = detailViewModel::dismissMissingApiKeyDialog,
                onOpenSettings = { showDetailPrefsSheet = true },
                onComicVineTitleQueryChange = detailViewModel::onComicVineTitleQueryChange,
                onComicVineIssueQueryChange = detailViewModel::onComicVineIssueQueryChange,
                onSearchComicVine = detailViewModel::searchComicVineIssues,
                onCloseComicVineSearchDialog = detailViewModel::closeComicVineSearchDialog,
                onSelectComicVineResult = detailViewModel::selectComicVineSearchResult,
                onConfirmComicVineGuideOption = detailViewModel::confirmComicVineGuideOption,
                onDismissComicVineGuideChoiceDialog = detailViewModel::dismissComicVineGuideChoiceDialog,
                onOpenCatalogIdentify = detailViewModel::openCatalogIdentify,
                onCatalogSourceChange = detailViewModel::setCatalogSource,
                onCatalogTitleQueryChange = detailViewModel::onCatalogTitleQueryChange,
                onCatalogIssueQueryChange = detailViewModel::onCatalogIssueQueryChange,
                onCatalogSearch = detailViewModel::searchCatalog,
                onCatalogSelectCvIssue = detailViewModel::selectCatalogCvIssue,
                onCatalogSelectSeries = detailViewModel::selectCatalogSeries,
                onCatalogChooseMuMode = detailViewModel::chooseCatalogMangaUpdatesMode,
                onCatalogChapterFilterChange = detailViewModel::onCatalogChapterFilterChange,
                onCatalogSelectMuChapter = detailViewModel::selectCatalogMuChapter,
                onCatalogConfirmMatches = detailViewModel::confirmCatalogMatches,
                onCatalogConfirmGuideOption = detailViewModel::confirmCatalogGuideOption,
                onCatalogBackStep = detailViewModel::backCatalogIdentifyStep,
                onDismissCatalogIdentify = detailViewModel::dismissCatalogIdentify,
                onRateComic = detailViewModel::setRating,
                onOpenBookmark = { docUri, pageIndex ->
                    navController.navigate(Routes.reader(docUri, pageIndex))
                }
            )

            if (showDetailPrefsSheet) {
                PreferencesBottomSheet(
                    preferences = libraryState.preferences,
                    updateState = updateState,
                    onDismiss = { showDetailPrefsSheet = false },
                    onDefaultModeChange = libraryViewModel::setDefaultReadingMode,
                    onDefaultTypeChange = libraryViewModel::setDefaultComicType,
                    onShowGuidesChange = libraryViewModel::setShowPanelGuides,
                    onDimOutsideChange = libraryViewModel::setDimOutsidePanel,
                    onAutoRotateWidePanelsChange = libraryViewModel::setAutoRotateWidePanels,
                    onPanelSwipeActionChange = libraryViewModel::setPanelSwipeAction,
                    onThemeModeChange = libraryViewModel::setThemeMode,
                    onDoubleTapZoomChange = libraryViewModel::setDoubleTapZoomScale,
                    onPageTurnAnimationChange = libraryViewModel::setPageTurnAnimation,
                    onPanelTransitionAnimatedChange = libraryViewModel::setPanelTransitionAnimated,
                    onAlwaysShowInPairsChange = libraryViewModel::setAlwaysShowInPairs,
                    onEInkModeChange = libraryViewModel::setEInkMode,
                    onKeepScreenOnChange = libraryViewModel::setKeepScreenOn,
                    onAutoPageBackgroundColorChange = libraryViewModel::setAutoPageBackgroundColor,
                    onAutoMarginCropChange = libraryViewModel::setAutoMarginCrop,
                    onAppLanguageChange = libraryViewModel::setAppLanguage,
                    onAutoUpdateEnabledChange = libraryViewModel::setAutoUpdateEnabled,
                    onAutoUpdateWifiOnlyChange = libraryViewModel::setAutoUpdateWifiOnly,
                    onCheckForUpdatesNow = libraryViewModel::checkForUpdatesManually,
                    onInstallReadyUpdate = {
                        showDetailPrefsSheet = false
                        libraryViewModel.installDownloadedUpdateIfReady()
                    },
                    onResetSeriesGrouping = libraryViewModel::resetAllSeriesGrouping,
                    hasComicVineApiKey = libraryState.hasComicVineApiKey,
                    maskedComicVineApiKeyHint = libraryState.maskedComicVineApiKeyHint,
                    onSaveComicVineApiKey = libraryViewModel::saveComicVineApiKey,
                    onClearComicVineApiKey = libraryViewModel::clearComicVineApiKey,
                    onSendBackupToOtherDevice = nearbySyncViewModel::startSendFullBackup,
                    onReceiveBackupFromOtherDevice = nearbySyncViewModel::startReceive
                )
            }
        }

        composable(
            route = Routes.READER,
            arguments = listOf(
                navArgument("bookUriB64") { type = NavType.StringType },
                navArgument("page") {
                    type = NavType.IntType
                    defaultValue = -1
                }
            )
        ) { backStackEntry ->
            val token = backStackEntry.arguments?.getString("bookUriB64").orEmpty()
            val decodedUri = Routes.decodeBookUri(token)
            val initialPageOverride = backStackEntry.arguments?.getInt("page")?.takeIf { it >= 0 }
            val readerViewModel: ReaderViewModel = viewModel()
            val readerState by readerViewModel.uiState.collectAsStateWithLifecycle()
            val pageZoomStates by readerViewModel.pageZoomStates.collectAsStateWithLifecycle()

            LaunchedEffect(decodedUri, initialPageOverride) {
                if (decodedUri.isNotBlank()) {
                    readerViewModel.loadBook(decodedUri, initialPageOverride)
                }
            }

            ReaderScreen(
                state = readerState,
                pageZoomStates = pageZoomStates,
                onPageZoomStateChange = readerViewModel::updatePageZoomState,
                onBack = { navController.popBackStack() },
                onStepNext = readerViewModel::stepNext,
                onStepPrev = readerViewModel::stepPrevious,
                onSelectBubbleStep = readerViewModel::selectGuidedStep,
                onPageNext = readerViewModel::turnPageNext,
                onPagePrev = readerViewModel::turnPagePrevious,
                onJumpToPage = readerViewModel::jumpToPage,
                onReadingModeChange = readerViewModel::setReadingMode,
                onComicTypeChange = readerViewModel::setComicType,
                onToggleFullPagePeek = readerViewModel::toggleFullPagePeek,
                onTogglePanelGuides = readerViewModel::togglePanelGuides,
                onToggleDimOutside = readerViewModel::toggleDimOutsidePanel,
                onToggleAutoRotateWidePanels = readerViewModel::toggleAutoRotateWidePanels,
                onPanelSwipeActionChange = readerViewModel::setPanelSwipeAction,
                onDoubleTapZoomChange = readerViewModel::setDoubleTapZoomScale,
                onPageTurnAnimationChange = readerViewModel::setPageTurnAnimation,
                onPanelTransitionAnimatedChange = readerViewModel::setPanelTransitionAnimated,
                onEInkModeChange = readerViewModel::setEInkMode,
                onKeepScreenOnChange = readerViewModel::setKeepScreenOn,
                onAutoPageBackgroundColorChange = readerViewModel::setAutoPageBackgroundColor,
                onAutoMarginCropChange = readerViewModel::setAutoMarginCrop,
                onScanEnhancementChange = readerViewModel::setScanEnhancement,
                onViewportSizeChanged = readerViewModel::updateViewportSize,
                onRequestHighRes = { readerViewModel.requestHighResForZoom(readerState.currentPage) },
                onSetCurrentPageAsCover = readerViewModel::setCurrentPageAsCover,
                onResetCoverToFirstPage = readerViewModel::resetCoverToFirstPage,
                onGetCachedPageThumbnail = readerViewModel::getCachedPageThumbnail,
                onLoadPageThumbnail = readerViewModel::loadPageThumbnail,
                onGetCachedPageBitmap = readerViewModel::getCachedPageBitmap,
                onEnsurePageBitmapReady = readerViewModel::ensurePageBitmapReady,
                onVerticalVisiblePageChanged = readerViewModel::onVerticalScrollPageChanged,
                onToggleGuidedMode = readerViewModel::toggleConfiguredGuidedMode,
                onTogglePreferredGuidedMode = readerViewModel::togglePreferredGuidedMode,
                onClearDirectionToast = readerViewModel::clearDirectionToast,
                onEnterPanelEditMode = readerViewModel::enterPanelEditMode,
                onClosePanelEditMode = readerViewModel::closePanelEditMode,
                onSelectEditPanel = readerViewModel::selectEditPanel,
                onUpdateEditPanel = readerViewModel::updateEditPanel,
                onAddEditPanel = readerViewModel::addEditPanel,
                onNudgeEditPanel = readerViewModel::nudgeSelectedPanel,
                onScaleEditPanel = readerViewModel::scaleSelectedPanel,
                onMoveEditPanelOrder = readerViewModel::moveSelectedPanelOrder,
                onDeleteEditPanel = readerViewModel::deleteSelectedPanel,
                onRedetectEditPanels = readerViewModel::redetectPanelsInEditor,
                onSaveEditedPanels = readerViewModel::saveEditedPanels,
                onReaderForegroundChanged = readerViewModel::onReaderForegroundChanged,
                onReadingActivity = readerViewModel::noteReadingActivity,
                onFullPageFitModeChange = readerViewModel::setFullPageFitMode,
                onTwoPageLandscapeEnabledChange = readerViewModel::setTwoPageLandscapeEnabled,
                onDismissEndOfComicCard = readerViewModel::dismissEndOfComicCard,
                onOpenNextComic = { nextUri ->
                    readerViewModel.dismissEndOfComicCard()
                    navController.navigate(Routes.reader(nextUri)) {
                        popUpTo(Routes.READER) { inclusive = true }
                    }
                },
                onBackToLibrary = {
                    readerViewModel.dismissEndOfComicCard()
                    val popped = navController.popBackStack(Routes.LIBRARY, inclusive = false)
                    if (!popped) {
                        navController.popBackStack()
                    }
                },
                onOpenTranslateSheet = readerViewModel::openTranslateSheet,
                onDismissTranslateSheet = readerViewModel::dismissTranslateSheet,
                onSelectManualSourceLanguage = readerViewModel::setManualSourceLanguage,
                onSelectTargetTranslationLanguage = readerViewModel::setTargetTranslationLanguage,
                onSetAutoTranslateEnabled = readerViewModel::setAutoTranslateEnabled,
                onAddUserIdiom = readerViewModel::addUserIdiom,
                onUpdateUserIdiom = readerViewModel::updateUserIdiom,
                onDeleteUserIdiom = readerViewModel::deleteUserIdiom,
                onConfirmTranslatePage = readerViewModel::confirmTranslatePage,
                onStopTranslating = readerViewModel::stopTranslating,
                onTogglePageTranslationVisibility = readerViewModel::togglePageTranslationVisibility,
                onToggleBookmark = readerViewModel::togglePageBookmark
            )
        }
    }

    NearbySyncDialog(
        state = nearbySyncState,
        linkedFolders = nearbyLinkedFolders,
        eInkMode = libraryState.preferences.eInkMode,
        onPermissionsResult = nearbySyncViewModel::onPermissionsResult,
        onSelectDevice = nearbySyncViewModel::selectDiscoveredDevice,
        onConfirmCode = nearbySyncViewModel::confirmAuthCode,
        onRejectCode = nearbySyncViewModel::rejectAuthCode,
        onSelectDestinationFolder = nearbySyncViewModel::selectDestinationFolder,
        onCancelDestinationFolder = nearbySyncViewModel::cancelDestinationFolderSelection,
        onCancelTransfer = nearbySyncViewModel::cancelTransfer,
        onRetry = nearbySyncViewModel::retry,
        onOpenReceivedComic = { docUri ->
            nearbySyncViewModel.dismiss()
            if (lastAutoOpenedSyncUri != docUri) {
                lastAutoOpenedSyncUri = docUri
                navController.navigate(Routes.comicDetail(docUri = docUri))
            }
        },
        onDismiss = nearbySyncViewModel::dismiss
    )
}
