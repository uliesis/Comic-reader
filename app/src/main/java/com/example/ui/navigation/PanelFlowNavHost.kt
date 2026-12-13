package com.example.ui.navigation

import android.util.Base64
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.ui.collection.CollectionScreen
import com.example.ui.collection.CollectionViewModel
import com.example.ui.explore.ExploreTabContent
import com.example.ui.explore.ExploreViewModel
import com.example.ui.guides.ReadingGuidesScreen
import com.example.ui.guides.ReadingGuidesViewModel
import com.example.ui.library.LibraryScreen
import com.example.ui.library.LibraryViewModel
import com.example.ui.reader.ReaderScreen
import com.example.ui.reader.ReaderViewModel
import com.example.ui.stats.ReadingStatsScreen
import com.example.ui.stats.ReadingStatsViewModel

object Routes {
    const val LIBRARY = "library"
    const val STATS = "stats"
    const val COLLECTION = "collection"
    const val GUIDES = "guides"
    const val READER = "reader/{bookUriB64}"

    fun reader(bookUri: String): String {
        val token = Base64.encodeToString(
            bookUri.toByteArray(Charsets.UTF_8),
            Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING
        )
        return "reader/$token"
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
    libraryViewModel: LibraryViewModel = viewModel()
) {
    val navController = rememberNavController()
    val libraryState by libraryViewModel.uiState.collectAsStateWithLifecycle()
    val updateState by libraryViewModel.updateState.collectAsStateWithLifecycle()

    NavHost(
        navController = navController,
        startDestination = Routes.LIBRARY
    ) {
        composable(Routes.LIBRARY) {
            val exploreViewModel: ExploreViewModel = viewModel()
            val exploreState by exploreViewModel.uiState.collectAsStateWithLifecycle()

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
                    navController.navigate(Routes.reader(book.documentUri))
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
                onEInkModeChange = libraryViewModel::setEInkMode,
                onKeepScreenOnChange = libraryViewModel::setKeepScreenOn,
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
                onOpenCollection = { navController.navigate(Routes.COLLECTION) },
                onOpenGuides = { navController.navigate(Routes.GUIDES) },
                onSaveComicVineApiKey = libraryViewModel::saveComicVineApiKey,
                onClearComicVineApiKey = libraryViewModel::clearComicVineApiKey,
                onUpdateCollectionComic = libraryViewModel::updateCollectionComic,
                onDeleteCollectionComic = libraryViewModel::deleteCollectionComic,
                exploreContent = { openSettings, showMessage ->
                    ExploreTabContent(
                        state = exploreState,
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
                        onConfirmCreateGuide = exploreViewModel::confirmImport,
                        onDismissGuidePrompt = exploreViewModel::dismissGuidePrompt,
                        onOpenSettings = openSettings,
                        onOpenCollection = { navController.navigate(Routes.COLLECTION) },
                        onOpenGuides = { navController.navigate(Routes.GUIDES) },
                        onShowSnackbarMessage = showMessage,
                        onClearStatusMessage = exploreViewModel::clearStatusMessage
                    )
                },
                onClearStatus = libraryViewModel::clearStatusMessage
            )
        }

        composable(Routes.STATS) {
            val statsViewModel: ReadingStatsViewModel = viewModel()
            val statsState by statsViewModel.uiState.collectAsStateWithLifecycle()

            ReadingStatsScreen(
                state = statsState,
                onBack = { navController.popBackStack() },
                onClearStats = statsViewModel::clearAllStatistics
            )
        }

        composable(Routes.COLLECTION) {
            val collectionViewModel: CollectionViewModel = viewModel()
            val collectionState by collectionViewModel.uiState.collectAsStateWithLifecycle()

            CollectionScreen(
                state = collectionState,
                onBack = { navController.popBackStack() },
                onOpenGuides = { navController.navigate(Routes.GUIDES) },
                onSearchQueryChange = collectionViewModel::onSearchQueryChange,
                onReadFilterChange = collectionViewModel::setReadFilter,
                onOpenComicEditor = collectionViewModel::openComicEditor,
                onCloseComicEditor = collectionViewModel::closeComicEditor,
                onOpenAddDialog = collectionViewModel::openAddComicDialog,
                onCloseAddDialog = collectionViewModel::closeAddComicDialog,
                onAddManualComic = collectionViewModel::addManualComic,
                onUpdateComic = collectionViewModel::updateComic,
                onDeleteComic = collectionViewModel::deleteComic,
                onClearStatus = collectionViewModel::clearStatusMessage
            )
        }

        composable(Routes.GUIDES) {
            val guidesViewModel: ReadingGuidesViewModel = viewModel()
            val guidesState by guidesViewModel.uiState.collectAsStateWithLifecycle()

            ReadingGuidesScreen(
                state = guidesState,
                onBack = { navController.popBackStack() },
                onOpenCollection = { navController.navigate(Routes.COLLECTION) },
                onGuideFilterChange = guidesViewModel::setGuideFilter,
                onStepsFilterChange = guidesViewModel::setStepsFilter,
                onToggleGuideExpanded = guidesViewModel::toggleGuideExpanded,
                onExpandAll = guidesViewModel::expandAllGuides,
                onCollapseAll = guidesViewModel::collapseAllGuides,
                onToggleShowReadStepsForGuide = guidesViewModel::toggleShowReadStepsForGuide,
                onToggleStepRead = guidesViewModel::toggleStepRead,
                onToggleStepReading = guidesViewModel::toggleStepReading,
                onMoveStepUp = guidesViewModel::moveStepUp,
                onMoveStepDown = guidesViewModel::moveStepDown,
                onOpenStepEditor = guidesViewModel::openStepComicEditor,
                onCloseComicEditor = guidesViewModel::closeComicEditor,
                onSaveEditedComic = guidesViewModel::saveEditedComic,
                onDeleteEditedComic = guidesViewModel::deleteEditedComic,
                onOpenCreateGuideDialog = guidesViewModel::openCreateGuideDialog,
                onCloseCreateGuideDialog = guidesViewModel::closeCreateGuideDialog,
                onCreateManualGuide = guidesViewModel::createManualGuide,
                onOpenAddStepDialog = guidesViewModel::openAddStepDialog,
                onCloseAddStepDialog = guidesViewModel::closeAddStepDialog,
                onAddStepToGuide = guidesViewModel::addStepToGuide,
                onDeleteGuide = guidesViewModel::deleteGuide,
                onDeleteStep = guidesViewModel::deleteStep,
                onClearStatus = guidesViewModel::clearStatusMessage
            )
        }

        composable(
            route = Routes.READER,
            arguments = listOf(navArgument("bookUriB64") { type = NavType.StringType })
        ) { backStackEntry ->
            val token = backStackEntry.arguments?.getString("bookUriB64").orEmpty()
            val decodedUri = Routes.decodeBookUri(token)
            val readerViewModel: ReaderViewModel = viewModel()
            val readerState by readerViewModel.uiState.collectAsStateWithLifecycle()

            LaunchedEffect(decodedUri) {
                if (decodedUri.isNotBlank()) {
                    readerViewModel.loadBook(decodedUri)
                }
            }

            ReaderScreen(
                state = readerState,
                onBack = { navController.popBackStack() },
                onStepNext = readerViewModel::stepNext,
                onStepPrev = readerViewModel::stepPrevious,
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
                onScanEnhancementChange = readerViewModel::setScanEnhancement,
                onViewportSizeChanged = readerViewModel::updateViewportSize,
                onRequestHighRes = { readerViewModel.requestHighResForZoom(readerState.currentPage) },
                onSetCurrentPageAsCover = readerViewModel::setCurrentPageAsCover,
                onResetCoverToFirstPage = readerViewModel::resetCoverToFirstPage,
                onGetCachedPageThumbnail = readerViewModel::getCachedPageThumbnail,
                onLoadPageThumbnail = readerViewModel::loadPageThumbnail,
                onToggleGuidedMode = readerViewModel::toggleConfiguredGuidedMode,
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
                onReadingActivity = readerViewModel::noteReadingActivity
            )
        }
    }
}
