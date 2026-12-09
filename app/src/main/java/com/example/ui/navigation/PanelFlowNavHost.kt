package com.example.ui.navigation

import android.net.Uri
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
import com.example.ui.library.LibraryScreen
import com.example.ui.library.LibraryViewModel
import com.example.ui.reader.ReaderScreen
import com.example.ui.reader.ReaderViewModel

object Routes {
    const val LIBRARY = "library"
    const val READER = "reader/{bookUri}"

    fun reader(bookUri: String): String {
        return "reader/${Uri.encode(bookUri)}"
    }
}

@Composable
fun PanelFlowNavHost(
    libraryViewModel: LibraryViewModel = viewModel()
) {
    val navController = rememberNavController()
    val libraryState by libraryViewModel.uiState.collectAsStateWithLifecycle()

    NavHost(
        navController = navController,
        startDestination = Routes.LIBRARY
    ) {
        composable(Routes.LIBRARY) {
            LibraryScreen(
                state = libraryState,
                onLinkFolder = libraryViewModel::linkFolder,
                onRescanFolders = libraryViewModel::rescanAllFolders,
                onUnlinkFolder = libraryViewModel::unlinkFolder,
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
                onDefaultModeChange = libraryViewModel::setDefaultReadingMode,
                onDefaultTypeChange = libraryViewModel::setDefaultComicType,
                onShowGuidesChange = libraryViewModel::setShowPanelGuides,
                onDimOutsideChange = libraryViewModel::setDimOutsidePanel,
                onDarkThemeChange = libraryViewModel::setUseDarkTheme,
                onClearStatus = libraryViewModel::clearStatusMessage
            )
        }

        composable(
            route = Routes.READER,
            arguments = listOf(navArgument("bookUri") { type = NavType.StringType })
        ) { backStackEntry ->
            val encodedUri = backStackEntry.arguments?.getString("bookUri").orEmpty()
            val decodedUri = Uri.decode(encodedUri)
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
                onJumpToPage = readerViewModel::jumpToPage,
                onSelectStep = readerViewModel::selectStep,
                onReadingModeChange = readerViewModel::setReadingMode,
                onComicTypeChange = readerViewModel::setComicType,
                onToggleFullPagePeek = readerViewModel::toggleFullPagePeek,
                onTogglePanelGuides = readerViewModel::togglePanelGuides,
                onToggleDimOutside = readerViewModel::toggleDimOutsidePanel,
                onClearDirectionToast = readerViewModel::clearDirectionToast
            )
        }
    }
}
