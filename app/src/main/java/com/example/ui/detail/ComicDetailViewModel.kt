package com.example.ui.detail

import android.app.Application
import androidx.annotation.StringRes
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.R
import com.example.data.local.AppDatabase
import com.example.data.local.ComicBookEntity
import com.example.data.local.ComicLinkEntity
import com.example.data.local.ReadingGuideEntity
import com.example.data.local.ReadingGuideStepEntity
import com.example.data.repository.CollectionRepository
import com.example.data.repository.LibraryRepository
import com.example.ui.i18n.AppLocaleManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File

data class ComicDetailUiState(
    val isLoading: Boolean = true,
    val documentUri: String? = null,
    val fileName: String? = null,
    val localCoverPath: String? = null,
    val remoteCoverUrl: String? = null,
    val isLinked: Boolean = false,
    val title: String? = null,
    val issueNumber: String? = null,
    val seriesName: String? = null,
    val publisher: String? = null,
    val year: String? = null,
    val releaseDate: String? = null,
    val description: String? = null,
    val isFileMissing: Boolean = false,
    val canRead: Boolean = false,
    val guideStepId: Long? = null,
    val collectionComicId: Long? = null,
    val guideId: Long? = null,
    val linkSource: String? = null,
    val isFetchingRemoteSynopsis: Boolean = false,
    val eInkMode: Boolean = false,
    val statusMessage: String? = null,
    // Linking dialog state
    val showLinkDialog: Boolean = false,
    val availableGuides: List<ReadingGuideEntity> = emptyList(),
    val stepsForSelectedGuide: List<ReadingGuideStepEntity> = emptyList(),
    val selectedGuideIdForLink: Long? = null,
    // Relink missing dialog
    val showRelinkDialog: Boolean = false,
    val availableLibraryBooks: List<ComicBookEntity> = emptyList()
)

class ComicDetailViewModel(application: Application) : AndroidViewModel(application) {

    private val database = AppDatabase.getInstance(application)
    private val collectionDao = database.collectionDao()
    private val libraryDao = database.libraryDao()
    private val collectionRepository = CollectionRepository(application)
    private val libraryRepository = LibraryRepository(application)

    private fun str(@StringRes resId: Int, vararg args: Any): String =
        AppLocaleManager.getString(getApplication(), resId, *args)

    private val _uiState = MutableStateFlow(ComicDetailUiState())
    val uiState: StateFlow<ComicDetailUiState> = _uiState.asStateFlow()

    private var initialDocUri: String? = null
    private var initialColId: Long? = null
    private var initialStepId: Long? = null
    private val attemptedEnrichComicIds = mutableSetOf<Long>()

    init {
        viewModelScope.launch {
            libraryRepository.preferences.collect { prefs ->
                _uiState.update { it.copy(eInkMode = prefs.eInkMode) }
            }
        }
    }

    fun loadComic(docUri: String?, colId: Long?, stepId: Long?) {
        initialDocUri = docUri?.takeIf { it.isNotBlank() }
        initialColId = colId?.takeIf { it > 0 }
        initialStepId = stepId?.takeIf { it > 0 }

        viewModelScope.launch(Dispatchers.IO) {
            _uiState.update { it.copy(isLoading = true) }
            reloadDetailInternal()
        }
    }

    private suspend fun reloadDetailInternal() {
        var resolvedDocUri = initialDocUri
        var resolvedColId = initialColId
        var resolvedStepId = initialStepId

        var stepEntity: ReadingGuideStepEntity? = null
        if (resolvedStepId != null) {
            stepEntity = collectionDao.getStepById(resolvedStepId)
            if (stepEntity != null) {
                if (resolvedDocUri.isNullOrBlank() && !stepEntity.linkedDocumentUri.isNullOrBlank()) {
                    resolvedDocUri = stepEntity.linkedDocumentUri
                }
                if (resolvedColId == null && stepEntity.linkedComicId != null) {
                    resolvedColId = stepEntity.linkedComicId
                }
            }
        }

        var colEntity = if (resolvedColId != null) collectionDao.getComicById(resolvedColId) else null
        if (colEntity != null && resolvedDocUri.isNullOrBlank() && !colEntity.linkedDocumentUri.isNullOrBlank()) {
            resolvedDocUri = colEntity.linkedDocumentUri
        }

        var bookEntity: ComicBookEntity? = null
        var comicLink: ComicLinkEntity? = null

        if (!resolvedDocUri.isNullOrBlank()) {
            bookEntity = libraryDao.getBookOnce(resolvedDocUri)
            comicLink = collectionDao.getComicLinkByDocumentUri(resolvedDocUri)
            if (comicLink != null) {
                if (resolvedStepId == null && comicLink.guideStepId != null) {
                    resolvedStepId = comicLink.guideStepId
                    if (stepEntity == null) {
                        stepEntity = collectionDao.getStepById(comicLink.guideStepId)
                    }
                }
                if (resolvedColId == null && comicLink.collectionComicId != null) {
                    resolvedColId = comicLink.collectionComicId
                    if (colEntity == null) {
                        colEntity = collectionDao.getComicById(comicLink.collectionComicId)
                    }
                }
            }
        }

        val hasRemoteMetadata = comicLink != null ||
            (colEntity != null && (colEntity.source.isNotBlank() || colEntity.title.isNotBlank())) ||
            stepEntity != null

        val resolvedFileName = bookEntity?.fileName ?: resolvedDocUri?.substringAfterLast('/')?.takeIf { it.isNotBlank() }
        val resolvedLocalCover = bookEntity?.coverPath?.takeIf { File(it).exists() }
        val resolvedRemoteCover = if (hasRemoteMetadata) {
            colEntity?.effectiveCoverUrl?.takeIf { it.isNotBlank() }
                ?: stepEntity?.coverUrl?.takeIf { it.isNotBlank() }
        } else {
            null
        }

        val isMissing = (stepEntity?.linkedFileMissing == true) || (bookEntity == null && !resolvedDocUri.isNullOrBlank())
        val canRead = bookEntity != null && !isMissing

        val releaseDate = colEntity?.releaseDate?.takeIf { it.isNotBlank() }
            ?: stepEntity?.releaseDate?.takeIf { it.isNotBlank() }
        val resolvedYear = colEntity?.startYear?.takeIf { it.isNotBlank() }
            ?: comicLink?.year?.takeIf { it.isNotBlank() }
            ?: com.example.data.archive.ComicMatchingUtils.extractYear(null, releaseDate)

        val title = if (hasRemoteMetadata) {
            colEntity?.title?.takeIf { it.isNotBlank() }
                ?: stepEntity?.title?.takeIf { it.isNotBlank() }
        } else null
        val issueNumber = if (hasRemoteMetadata) {
            colEntity?.issueNumber?.takeIf { it.isNotBlank() }
                ?: stepEntity?.issueNumber?.takeIf { it.isNotBlank() }
                ?: comicLink?.issueNumber?.takeIf { it.isNotBlank() }
        } else null
        val seriesName = if (hasRemoteMetadata) {
            colEntity?.seriesName?.takeIf { it.isNotBlank() }
                ?: stepEntity?.seriesName?.takeIf { it.isNotBlank() }
        } else null
        val publisher = if (hasRemoteMetadata) {
            colEntity?.publisher?.takeIf { it.isNotBlank() }
                ?: stepEntity?.publisher?.takeIf { it.isNotBlank() }
        } else null
        val description = if (hasRemoteMetadata) {
            colEntity?.description?.takeIf { it.isNotBlank() }
        } else null

        val resolvedSource = colEntity?.source?.takeIf { it.isNotBlank() }
            ?: comicLink?.source?.takeIf { it.isNotBlank() }

        _uiState.update {
            it.copy(
                isLoading = false,
                documentUri = resolvedDocUri,
                fileName = resolvedFileName,
                localCoverPath = resolvedLocalCover,
                remoteCoverUrl = resolvedRemoteCover,
                isLinked = hasRemoteMetadata,
                title = title,
                issueNumber = issueNumber,
                seriesName = seriesName,
                publisher = publisher,
                year = if (hasRemoteMetadata) resolvedYear else null,
                releaseDate = if (hasRemoteMetadata) releaseDate else null,
                description = description,
                isFileMissing = isMissing,
                canRead = canRead,
                guideStepId = resolvedStepId,
                collectionComicId = resolvedColId,
                guideId = stepEntity?.guideId ?: comicLink?.guideId,
                linkSource = resolvedSource
            )
        }

        // If this comic is already explicitly linked to Comic Vine and has no cached synopsis yet
        // (for instance, imported before synopsis storage existed), fetch it once on-demand and cache it.
        val targetCol = colEntity
        val extIssueId = targetCol?.externalIssueId?.takeIf { it.isNotBlank() }
            ?: comicLink?.externalIssueId.orEmpty()
        val extSeriesId = targetCol?.externalSeriesId?.takeIf { it.isNotBlank() }
            ?: comicLink?.externalSeriesId.orEmpty()
        val isComicVineLinked = hasRemoteMetadata &&
            resolvedSource.equals(com.example.model.ExploreSource.COMIC_VINE.name, ignoreCase = true)
        if (
            isComicVineLinked &&
            description.isNullOrBlank() &&
            targetCol != null &&
            (extIssueId.isNotBlank() || extSeriesId.isNotBlank()) &&
            targetCol.id !in attemptedEnrichComicIds &&
            collectionRepository.hasComicVineApiKey()
        ) {
            attemptedEnrichComicIds.add(targetCol.id)
            viewModelScope.launch(Dispatchers.IO) {
                _uiState.update { it.copy(isFetchingRemoteSynopsis = true) }
                val updated = try {
                    collectionRepository.enrichComicVineMetadataIfMissing(
                        comicId = targetCol.id,
                        externalIssueId = extIssueId,
                        externalSeriesId = extSeriesId
                    )
                } finally {
                    _uiState.update { it.copy(isFetchingRemoteSynopsis = false) }
                }
                if (updated) {
                    reloadDetailInternal()
                }
            }
        }
    }

    fun openLinkDialog() {
        viewModelScope.launch(Dispatchers.IO) {
            val guides = collectionDao.getAllGuidesOnce()
            _uiState.update {
                it.copy(
                    showLinkDialog = true,
                    availableGuides = guides,
                    selectedGuideIdForLink = null,
                    stepsForSelectedGuide = emptyList()
                )
            }
        }
    }

    fun selectGuideForLink(guideId: Long) {
        if (guideId <= 0) {
            _uiState.update { it.copy(selectedGuideIdForLink = null, stepsForSelectedGuide = emptyList()) }
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            val steps = collectionDao.getStepsForGuideOnce(guideId)
            _uiState.update {
                it.copy(
                    selectedGuideIdForLink = guideId,
                    stepsForSelectedGuide = steps
                )
            }
        }
    }

    fun closeLinkDialog() {
        _uiState.update { it.copy(showLinkDialog = false) }
    }

    fun confirmSingleLink(guideId: Long, stepId: Long) {
        val docUri = _uiState.value.documentUri ?: return
        viewModelScope.launch(Dispatchers.IO) {
            collectionRepository.linkBookToStep(
                documentUri = docUri,
                guideId = guideId,
                stepId = stepId
            )
            _uiState.update { it.copy(showLinkDialog = false, statusMessage = str(R.string.msg_comic_linked)) }
            reloadDetailInternal()
        }
    }

    fun unlinkCurrentComic() {
        val docUri = _uiState.value.documentUri ?: return
        viewModelScope.launch(Dispatchers.IO) {
            collectionRepository.unlinkBook(docUri)
            _uiState.update { it.copy(statusMessage = str(R.string.msg_comic_unlinked)) }
            reloadDetailInternal()
        }
    }

    fun openRelinkDialog() {
        viewModelScope.launch(Dispatchers.IO) {
            val allBooks = libraryDao.getAllBooksOnce()
            _uiState.update {
                it.copy(
                    showRelinkDialog = true,
                    availableLibraryBooks = allBooks
                )
            }
        }
    }

    fun closeRelinkDialog() {
        _uiState.update { it.copy(showRelinkDialog = false) }
    }

    fun confirmRelink(newDocUri: String) {
        val state = _uiState.value
        val stepId = state.guideStepId
        val colId = state.collectionComicId
        viewModelScope.launch(Dispatchers.IO) {
            when {
                stepId != null -> collectionRepository.relinkStep(stepId, newDocUri)
                colId != null -> collectionRepository.linkBookToCollectionComic(newDocUri, colId)
                else -> return@launch
            }
            initialDocUri = newDocUri
            _uiState.update { it.copy(showRelinkDialog = false, statusMessage = str(R.string.msg_file_linked)) }
            reloadDetailInternal()
        }
    }

    fun clearStatusMessage() {
        _uiState.update { it.copy(statusMessage = null) }
    }
}
