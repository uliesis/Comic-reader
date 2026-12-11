package com.example.ui.library

import android.app.Application
import android.net.Uri
import androidx.compose.runtime.Immutable
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.local.ComicBookEntity
import com.example.data.local.LinkedFolderEntity
import com.example.data.local.ReaderPreferences
import com.example.data.repository.ImportProgressState
import com.example.data.repository.LibraryRepository
import com.example.model.AppThemeMode
import com.example.model.ComicType
import com.example.model.PageTurnAnimation
import com.example.model.PanelSwipeAction
import com.example.model.ReadingMode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class LibraryFilter(val label: String) {
    ALL("All"),
    COMICS("Comics"),
    MANGA("Manga")
}

enum class LibraryStatusFilter(val label: String) {
    ALL("All"),
    READING("Reading"),
    UNREAD("Unread")
}

enum class LibrarySortOrder(val label: String) {
    TITLE("Title"),
    RECENT("Recent")
}

fun filterAndSortLibraryBooks(
    books: List<ComicBookEntity>,
    query: String,
    typeFilter: LibraryFilter,
    statusFilter: LibraryStatusFilter,
    sortOrder: LibrarySortOrder
): List<ComicBookEntity> {
    val filtered = books.filter { book ->
        val matchesQuery = query.isBlank() ||
            book.title.contains(query, ignoreCase = true) ||
            book.fileName.contains(query, ignoreCase = true)
        val matchesType = when (typeFilter) {
            LibraryFilter.ALL -> true
            LibraryFilter.COMICS -> book.comicTypeEnum() == ComicType.COMIC
            LibraryFilter.MANGA -> book.comicTypeEnum() == ComicType.MANGA
        }
        val matchesStatus = when (statusFilter) {
            LibraryStatusFilter.ALL -> true
            LibraryStatusFilter.READING -> book.currentPage > 0 || book.lastReadAt > 0L
            LibraryStatusFilter.UNREAD -> book.currentPage == 0 && book.lastReadAt == 0L
        }
        matchesQuery && matchesType && matchesStatus
    }
    return when (sortOrder) {
        LibrarySortOrder.TITLE -> filtered.sortedBy { it.title.lowercase() }
        LibrarySortOrder.RECENT -> filtered.sortedWith(
            compareByDescending<ComicBookEntity> { it.lastReadAt }
                .thenByDescending { it.addedAt }
                .thenBy { it.title.lowercase() }
        )
    }
}

@Immutable
data class LibraryUiState(
    val folders: List<LinkedFolderEntity> = emptyList(),
    val books: List<ComicBookEntity> = emptyList(),
    val filteredBooks: List<ComicBookEntity> = emptyList(),
    val readingBooks: List<ComicBookEntity> = emptyList(),
    val continueReadingBook: ComicBookEntity? = null,
    val preferences: ReaderPreferences = ReaderPreferences(),
    val searchQuery: String = "",
    val activeFilter: LibraryFilter = LibraryFilter.ALL,
    val activeStatusFilter: LibraryStatusFilter = LibraryStatusFilter.ALL,
    val sortOrder: LibrarySortOrder = LibrarySortOrder.TITLE,
    val isScanning: Boolean = false,
    val importProgress: ImportProgressState = ImportProgressState(),
    val statusMessage: String? = null,
    val bookForSetup: ComicBookEntity? = null
)

class LibraryViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = LibraryRepository(application)

    private val searchQuery = MutableStateFlow("")
    private val activeFilter = MutableStateFlow(LibraryFilter.ALL)
    private val activeStatusFilter = MutableStateFlow(LibraryStatusFilter.ALL)
    private val sortOrder = MutableStateFlow(LibrarySortOrder.TITLE)
    private val isScanning = MutableStateFlow(false)
    private val statusMessage = MutableStateFlow<String?>(null)
    private val bookForSetup = MutableStateFlow<ComicBookEntity?>(null)

    private var activeImportJob: Job? = null

    private data class QuerySortState(
        val query: String,
        val filter: LibraryFilter,
        val statusFilter: LibraryStatusFilter,
        val sort: LibrarySortOrder
    )

    private data class ActionState(
        val scanning: Boolean,
        val progress: ImportProgressState,
        val status: String?,
        val setupBook: ComicBookEntity?
    )

    private val querySortFlow = combine(
        searchQuery,
        activeFilter,
        activeStatusFilter,
        sortOrder
    ) { q, f, sf, sort ->
        QuerySortState(q, f, sf, sort)
    }

    private val actionFlow = combine(
        isScanning,
        repository.importProgress,
        statusMessage,
        bookForSetup
    ) { s, p, m, b ->
        ActionState(s, p, m, b)
    }

    init {
        viewModelScope.launch {
            val pruned = repository.pruneUnpermittedEntries()
            if (pruned > 0) {
                statusMessage.value = "Folder permissions reset after reinstall. Please link your comic folder again."
            }
        }
    }

    val uiState: StateFlow<LibraryUiState> = combine(
        repository.folders,
        repository.books,
        repository.preferences,
        querySortFlow,
        actionFlow
    ) { folders, books, prefs, qs, action ->
        val filtered = filterAndSortLibraryBooks(
            books = books,
            query = qs.query,
            typeFilter = qs.filter,
            statusFilter = qs.statusFilter,
            sortOrder = qs.sort
        )
        val inProgress = books
            .filter { it.lastReadAt > 0L || it.currentPage > 0 }
            .sortedWith(
                compareByDescending<ComicBookEntity> { it.lastReadAt }
                    .thenByDescending { it.currentPage }
            )
        val continueBook = inProgress.firstOrNull()

        LibraryUiState(
            folders = folders,
            books = books,
            filteredBooks = filtered,
            readingBooks = inProgress,
            continueReadingBook = continueBook,
            preferences = prefs,
            searchQuery = qs.query,
            activeFilter = qs.filter,
            activeStatusFilter = qs.statusFilter,
            sortOrder = qs.sort,
            isScanning = action.scanning,
            importProgress = action.progress,
            statusMessage = action.status,
            bookForSetup = action.setupBook
        )
    }
        .flowOn(Dispatchers.Default)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = LibraryUiState()
        )

    fun onSearchQueryChange(query: String) {
        searchQuery.value = query
    }

    fun onFilterChange(filter: LibraryFilter) {
        activeFilter.value = filter
    }

    fun onStatusFilterChange(filter: LibraryStatusFilter) {
        activeStatusFilter.value = filter
    }

    fun onSortOrderChange(order: LibrarySortOrder) {
        sortOrder.value = order
    }

    fun clearStatusMessage() {
        statusMessage.value = null
    }

    fun openBookSetup(book: ComicBookEntity) {
        bookForSetup.value = book
    }

    fun closeBookSetup() {
        bookForSetup.value = null
    }

    fun requestBookCover(book: ComicBookEntity, targetWidthPx: Int = 260, targetHeightPx: Int = 380) {
        if (book.coverPath != null) return
        viewModelScope.launch {
            repository.ensureCoverThumbnail(book, targetWidthPx, targetHeightPx)
        }
    }

    fun cancelImport() {
        activeImportJob?.cancel()
    }

    fun linkFolder(treeUri: Uri) {
        activeImportJob?.cancel()
        activeImportJob = viewModelScope.launch {
            isScanning.update { true }
            try {
                val count = repository.linkAndScanFolder(treeUri)
                statusMessage.value = if (count == 0) {
                    "Folder linked, but no CBZ or CBR files were found inside."
                } else {
                    "Linked folder and found $count ${if (count == 1) "volume" else "volumes"}."
                }
            } catch (_: CancellationException) {
                statusMessage.value = "Folder import cancelled."
            } catch (_: SecurityException) {
                statusMessage.value = "Storage access was denied for this folder. Please re-select the folder using Link Folder."
            } catch (e: Exception) {
                statusMessage.value = e.localizedMessage ?: "Failed to scan selected folder."
            } finally {
                isScanning.update { false }
            }
        }
    }

    fun rescanAllFolders() {
        activeImportJob?.cancel()
        activeImportJob = viewModelScope.launch {
            isScanning.update { true }
            try {
                val count = repository.rescanAllFolders()
                statusMessage.value = "Library synced: $count ${if (count == 1) "volume" else "volumes"} ready."
            } catch (_: CancellationException) {
                statusMessage.value = "Library rescan cancelled."
            } catch (e: Exception) {
                statusMessage.value = e.localizedMessage ?: "Could not rescan linked folders."
            } finally {
                isScanning.update { false }
            }
        }
    }

    fun unlinkFolder(treeUri: String) {
        viewModelScope.launch {
            repository.unlinkFolder(treeUri)
            statusMessage.value = "Folder unlinked from library."
        }
    }

    fun deleteBook(book: ComicBookEntity, deleteFromDevice: Boolean) {
        viewModelScope.launch {
            val ok = repository.deleteBook(book, deleteFromDevice)
            if (bookForSetup.value?.documentUri == book.documentUri) {
                bookForSetup.value = null
            }
            statusMessage.value = when {
                deleteFromDevice && ok -> "Deleted \"${book.title}\" from device and library."
                deleteFromDevice && !ok -> "Could not delete the file from storage (read-only permission). You can remove it from the library instead."
                else -> "Removed \"${book.title}\" from library."
            }
        }
    }

    fun importSingleFile(uri: Uri, onReady: (String) -> Unit) {
        activeImportJob?.cancel()
        activeImportJob = viewModelScope.launch {
            isScanning.update { true }
            try {
                val imported = repository.importSingleFile(uri)
                if (imported != null) {
                    onReady(imported.documentUri)
                } else {
                    statusMessage.value = "Could not open the selected CBZ/CBR file."
                }
            } catch (_: CancellationException) {
                statusMessage.value = "File import cancelled."
            } catch (e: Exception) {
                statusMessage.value = e.localizedMessage ?: "Failed to import file."
            } finally {
                isScanning.update { false }
            }
        }
    }

    fun updateBookSettings(
        documentUri: String,
        readingMode: ReadingMode,
        comicType: ComicType
    ) {
        viewModelScope.launch {
            repository.updateBookReadingSettings(documentUri, readingMode, comicType)
            bookForSetup.value = null
        }
    }

    fun setDefaultReadingMode(mode: ReadingMode) {
        viewModelScope.launch { repository.setDefaultReadingMode(mode) }
    }

    fun setDefaultComicType(type: ComicType) {
        viewModelScope.launch { repository.setDefaultComicType(type) }
    }

    fun setShowPanelGuides(enabled: Boolean) {
        viewModelScope.launch { repository.setShowPanelGuides(enabled) }
    }

    fun setDimOutsidePanel(enabled: Boolean) {
        viewModelScope.launch { repository.setDimOutsidePanel(enabled) }
    }

    fun setAutoRotateWidePanels(enabled: Boolean) {
        viewModelScope.launch { repository.setAutoRotateWidePanels(enabled) }
    }

    fun setPanelSwipeAction(action: PanelSwipeAction) {
        viewModelScope.launch { repository.setPanelSwipeAction(action) }
    }

    fun setThemeMode(mode: AppThemeMode) {
        viewModelScope.launch { repository.setThemeMode(mode) }
    }

    fun setDoubleTapZoomScale(scale: Float) {
        viewModelScope.launch { repository.setDoubleTapZoomScale(scale) }
    }

    fun setPageTurnAnimation(animation: PageTurnAnimation) {
        viewModelScope.launch { repository.setPageTurnAnimation(animation) }
    }

    fun setPanelTransitionAnimated(animated: Boolean) {
        viewModelScope.launch { repository.setPanelTransitionAnimated(animated) }
    }

    fun setEInkMode(enabled: Boolean) {
        viewModelScope.launch { repository.setEInkMode(enabled) }
    }

    fun setKeepScreenOn(enabled: Boolean) {
        viewModelScope.launch { repository.setKeepScreenOn(enabled) }
    }
}
