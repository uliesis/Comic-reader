package com.example.ui.library

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.local.ComicBookEntity
import com.example.data.local.LinkedFolderEntity
import com.example.data.local.ReaderPreferences
import com.example.data.repository.LibraryRepository
import com.example.model.AppThemeMode
import com.example.model.ComicType
import com.example.model.ReadingMode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class LibraryFilter(val label: String) {
    ALL("All"),
    COMICS("Comics (L→R)"),
    MANGA("Manga (R→L)")
}

data class LibraryUiState(
    val folders: List<LinkedFolderEntity> = emptyList(),
    val books: List<ComicBookEntity> = emptyList(),
    val filteredBooks: List<ComicBookEntity> = emptyList(),
    val continueReadingBook: ComicBookEntity? = null,
    val preferences: ReaderPreferences = ReaderPreferences(),
    val searchQuery: String = "",
    val activeFilter: LibraryFilter = LibraryFilter.ALL,
    val isScanning: Boolean = false,
    val statusMessage: String? = null,
    val bookForSetup: ComicBookEntity? = null
)

class LibraryViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = LibraryRepository(application)

    private val searchQuery = MutableStateFlow("")
    private val activeFilter = MutableStateFlow(LibraryFilter.ALL)
    private val isScanning = MutableStateFlow(false)
    private val statusMessage = MutableStateFlow<String?>(null)
    private val bookForSetup = MutableStateFlow<ComicBookEntity?>(null)

    private data class FilterState(
        val query: String,
        val filter: LibraryFilter,
        val scanning: Boolean,
        val status: String?,
        val setupBook: ComicBookEntity?
    )

    private val filterFlow = combine(
        searchQuery,
        activeFilter,
        isScanning,
        statusMessage,
        bookForSetup
    ) { q, f, s, m, b ->
        FilterState(q, f, s, m, b)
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
        filterFlow
    ) { folders, books, prefs, filterState ->
        val filtered = books.filter { book ->
            val matchesQuery = filterState.query.isBlank() ||
                book.title.contains(filterState.query, ignoreCase = true) ||
                book.fileName.contains(filterState.query, ignoreCase = true)
            val matchesFilter = when (filterState.filter) {
                LibraryFilter.ALL -> true
                LibraryFilter.COMICS -> book.comicTypeEnum() == ComicType.COMIC
                LibraryFilter.MANGA -> book.comicTypeEnum() == ComicType.MANGA
            }
            matchesQuery && matchesFilter
        }
        val continueBook = books
            .filter { it.lastReadAt > 0L }
            .maxByOrNull { it.lastReadAt }

        LibraryUiState(
            folders = folders,
            books = books,
            filteredBooks = filtered,
            continueReadingBook = continueBook,
            preferences = prefs,
            searchQuery = filterState.query,
            activeFilter = filterState.filter,
            isScanning = filterState.scanning,
            statusMessage = filterState.status,
            bookForSetup = filterState.setupBook
        )
    }.stateIn(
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

    fun clearStatusMessage() {
        statusMessage.value = null
    }

    fun openBookSetup(book: ComicBookEntity) {
        bookForSetup.value = book
    }

    fun closeBookSetup() {
        bookForSetup.value = null
    }

    fun linkFolder(treeUri: Uri) {
        viewModelScope.launch {
            isScanning.update { true }
            try {
                val count = repository.linkAndScanFolder(treeUri)
                statusMessage.value = if (count == 0) {
                    "Folder linked, but no CBZ or CBR files were found inside."
                } else {
                    "Linked folder and found $count ${if (count == 1) "volume" else "volumes"}."
                }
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
        viewModelScope.launch {
            isScanning.update { true }
            try {
                val count = repository.rescanAllFolders()
                statusMessage.value = "Library synced: $count ${if (count == 1) "volume" else "volumes"} ready."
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
        viewModelScope.launch {
            isScanning.update { true }
            try {
                val imported = repository.importSingleFile(uri)
                if (imported != null) {
                    onReady(imported.documentUri)
                } else {
                    statusMessage.value = "Could not open the selected CBZ/CBR file."
                }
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

    fun setPanelDragToPan(enabled: Boolean) {
        viewModelScope.launch { repository.setPanelDragToPan(enabled) }
    }

    fun setThemeMode(mode: AppThemeMode) {
        viewModelScope.launch { repository.setThemeMode(mode) }
    }
}
