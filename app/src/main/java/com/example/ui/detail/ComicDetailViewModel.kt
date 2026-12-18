package com.example.ui.detail

import android.app.Application
import android.util.Log
import androidx.annotation.StringRes
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.R
import com.example.data.library.SeriesNameParser
import com.example.data.local.AppDatabase
import com.example.data.local.ComicBookEntity
import com.example.data.local.ComicLinkEntity
import com.example.data.local.PageBookmarkEntity
import com.example.data.local.ReadingGuideEntity
import com.example.data.local.ReadingGuideStepEntity
import com.example.data.remote.ComicVineIssueSearchResult
import com.example.data.repository.CollectionRepository
import com.example.data.repository.LibraryRepository
import com.example.model.ExploreSource
import com.example.model.RemoteIssueItem
import com.example.model.RemoteSeriesSummary
import com.example.ui.dialogs.CatalogIdentifyController
import com.example.ui.dialogs.CatalogIdentifyUiState
import com.example.ui.dialogs.CatalogMangaUpdatesApplyMode
import com.example.ui.explore.GuideImportOption
import com.example.ui.i18n.AppLocaleManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File
import java.util.Locale

data class ComicDetailUiState(
    val isLoading: Boolean = true,
    val documentUri: String? = null,
    val fileName: String? = null,
    val localCoverPath: String? = null,
    val remoteCoverUrl: String? = null,
    val hasCustomCover: Boolean = false,
    val isLinked: Boolean = false,
    val hasComicVineInfo: Boolean = false,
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
    val rating: Int = 0,
    val linkSource: String? = null,
    val isFetchingRemoteSynopsis: Boolean = false,
    val eInkMode: Boolean = false,
    val statusMessage: String? = null,
    val bookmarks: List<PageBookmarkEntity> = emptyList(),
    // Linking dialog state
    val showLinkDialog: Boolean = false,
    val availableGuides: List<ReadingGuideEntity> = emptyList(),
    val stepsForSelectedGuide: List<ReadingGuideStepEntity> = emptyList(),
    val selectedGuideIdForLink: Long? = null,
    // Relink missing dialog
    val showRelinkDialog: Boolean = false,
    val availableLibraryBooks: List<ComicBookEntity> = emptyList(),
    // Comic Vine search & link flow
    val showMissingApiKeyDialog: Boolean = false,
    val showComicVineSearchDialog: Boolean = false,
    val cvSearchTitleQuery: String = "",
    val cvSearchIssueQuery: String = "",
    val isSearchingComicVine: Boolean = false,
    val cvSearchError: String? = null,
    val cvHasSearched: Boolean = false,
    val cvSearchResults: List<ComicVineIssueSearchResult> = emptyList(),
    val pendingComicVineResult: ComicVineIssueSearchResult? = null,
    val showComicVineGuideChoiceDialog: Boolean = false,
    val isSavingComicVineLink: Boolean = false,
    val catalogIdentifyState: CatalogIdentifyUiState = CatalogIdentifyUiState()
)

class ComicDetailViewModel(
    application: Application,
    private val database: AppDatabase,
    private val collectionRepository: CollectionRepository,
    private val libraryRepository: LibraryRepository
) : AndroidViewModel(application) {

    constructor(application: Application) : this(
        application = application,
        database = AppDatabase.getInstance(application),
        collectionRepository = CollectionRepository(application),
        libraryRepository = LibraryRepository(application)
    )

    private val collectionDao = database.collectionDao()
    private val libraryDao = database.libraryDao()

    private fun str(@StringRes resId: Int, vararg args: Any): String =
        AppLocaleManager.getString(getApplication(), resId, *args)

    private val _uiState = MutableStateFlow(ComicDetailUiState())
    val uiState: StateFlow<ComicDetailUiState> = _uiState.asStateFlow()

    private val _catalogIdentifyState = MutableStateFlow(CatalogIdentifyUiState())
    private val catalogIdentifyController = CatalogIdentifyController(
        context = application,
        scope = viewModelScope,
        collectionRepository = collectionRepository,
        collectionDao = collectionDao,
        stateFlow = _catalogIdentifyState,
        onStatusMessage = { msg -> _uiState.update { it.copy(statusMessage = msg) } },
        onApplied = { info ->
            val targetUri = info.targetDocumentUris.firstOrNull() ?: _uiState.value.documentUri
            if (!targetUri.isNullOrBlank()) {
                initialDocUri = targetUri
                initialColId = null
                initialStepId = null
            }
            viewModelScope.launch(Dispatchers.IO) {
                reloadDetailInternal()
            }
        }
    )

    private var initialDocUri: String? = null
    private var initialColId: Long? = null
    private var initialStepId: Long? = null
    private val attemptedEnrichComicIds = mutableSetOf<Long>()
    private var comicVineSearchJob: Job? = null
    private var bookmarksObserveJob: Job? = null
    private val ratingMutex = Mutex()

    init {
        viewModelScope.launch {
            libraryRepository.preferences.collect { prefs ->
                _uiState.update { it.copy(eInkMode = prefs.eInkMode) }
            }
        }
        viewModelScope.launch {
            _catalogIdentifyState.collect { identifyState ->
                _uiState.update { it.copy(catalogIdentifyState = identifyState) }
            }
        }
    }

    fun loadComic(docUri: String?, colId: Long?, stepId: Long?) {
        initialDocUri = docUri?.takeIf { it.isNotBlank() }
        initialColId = colId?.takeIf { it > 0 }
        initialStepId = stepId?.takeIf { it > 0 }

        viewModelScope.launch(Dispatchers.IO) {
            _uiState.update { it.copy(isLoading = true) }
            try {
                reloadDetailInternal()
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                Log.e("PanelFlowDetail", "Failed to load comic detail", t)
                _uiState.update { it.copy(isLoading = false) }
            }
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
            if (stepEntity == null) {
                stepEntity = collectionDao.getStepByDocumentUri(resolvedDocUri)
                if (stepEntity != null && resolvedStepId == null) {
                    resolvedStepId = stepEntity.id
                }
            }
        }
        if (stepEntity == null && resolvedColId != null) {
            stepEntity = collectionDao.getStepsByLinkedComicId(resolvedColId).firstOrNull()
            if (stepEntity != null && resolvedStepId == null) {
                resolvedStepId = stepEntity.id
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
        val isComicVineLinked = hasRemoteMetadata &&
            resolvedSource.equals(ExploreSource.COMIC_VINE.name, ignoreCase = true)

        _uiState.update {
            it.copy(
                isLoading = false,
                documentUri = resolvedDocUri,
                fileName = resolvedFileName,
                localCoverPath = resolvedLocalCover,
                remoteCoverUrl = resolvedRemoteCover,
                hasCustomCover = bookEntity?.hasCustomCover ?: false,
                isLinked = hasRemoteMetadata,
                hasComicVineInfo = isComicVineLinked,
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
                rating = stepEntity?.rating?.coerceIn(0, 5) ?: 0,
                linkSource = resolvedSource,
                bookmarks = if (resolvedDocUri.isNullOrBlank()) emptyList() else it.bookmarks
            )
        }

        bookmarksObserveJob?.cancel()
        if (!resolvedDocUri.isNullOrBlank()) {
            bookmarksObserveJob = viewModelScope.launch {
                try {
                    var backfilledMissing = false
                    libraryRepository.observeBookmarks(resolvedDocUri).collect { list ->
                        _uiState.update { it.copy(bookmarks = list) }
                        if (!backfilledMissing && list.any { bm ->
                                bm.thumbnailPath.isNullOrBlank() || !File(bm.thumbnailPath).exists()
                            }
                        ) {
                            backfilledMissing = true
                            libraryRepository.ensureBookmarkThumbnails(resolvedDocUri)
                        }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (t: Throwable) {
                    android.util.Log.e("PanelFlowBookmarks", "Failed to observe bookmarks in ComicDetail for $resolvedDocUri", t)
                    _uiState.update { it.copy(bookmarks = emptyList()) }
                }
            }
        }

        // If this comic is already explicitly linked to Comic Vine and has no cached synopsis yet
        // (for instance, imported before synopsis storage existed), fetch it once on-demand and cache it.
        val targetCol = colEntity
        val extIssueId = targetCol?.externalIssueId?.takeIf { it.isNotBlank() }
            ?: comicLink?.externalIssueId.orEmpty()
        val extSeriesId = targetCol?.externalSeriesId?.takeIf { it.isNotBlank() }
            ?: comicLink?.externalSeriesId.orEmpty()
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
                } catch (e: CancellationException) {
                    throw e
                } catch (t: Throwable) {
                    Log.e("PanelFlowDetail", "Failed to enrich Comic Vine synopsis for comic ${targetCol.id}", t)
                    false
                } finally {
                    _uiState.update { it.copy(isFetchingRemoteSynopsis = false) }
                }
                if (updated) {
                    try {
                        reloadDetailInternal()
                    } catch (e: CancellationException) {
                        throw e
                    } catch (t: Throwable) {
                        Log.e("PanelFlowDetail", "Failed to reload detail after synopsis enrichment", t)
                    }
                }
            }
        }
    }

    fun setRating(stars: Int) {
        val tapped = stars.coerceIn(1, 5)
        val currentState = _uiState.value
        val nextRating = if (currentState.rating == tapped) 0 else tapped
        _uiState.update { it.copy(rating = nextRating) }

        viewModelScope.launch(Dispatchers.IO) {
            ratingMutex.withLock {
                val latest = _uiState.value
                val result = collectionRepository.setRatingForComic(
                    stepId = initialStepId ?: latest.guideStepId,
                    documentUri = latest.documentUri ?: initialDocUri,
                    collectionComicId = latest.collectionComicId ?: initialColId,
                    fallbackTitle = latest.title ?: latest.fileName?.substringBeforeLast('.'),
                    fallbackSeriesName = latest.seriesName,
                    fallbackIssueNumber = latest.issueNumber,
                    fallbackPublisher = latest.publisher,
                    fallbackCoverUrl = latest.remoteCoverUrl,
                    rating = nextRating
                )
                if (result.stepId != null) {
                    initialStepId = result.stepId
                }
                _uiState.update {
                    it.copy(
                        rating = result.rating,
                        guideStepId = result.stepId ?: it.guideStepId,
                        guideId = result.guideId ?: it.guideId
                    )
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

    fun openComicVineSearch() {
        viewModelScope.launch(Dispatchers.IO) {
            if (!collectionRepository.hasComicVineApiKey()) {
                _uiState.update {
                    it.copy(
                        showMissingApiKeyDialog = true,
                        showComicVineSearchDialog = false
                    )
                }
                return@launch
            }

            val current = _uiState.value
            val parsed = current.fileName
                ?.takeIf { it.isNotBlank() }
                ?.let { SeriesNameParser.parse(it) }
            val prefillTitle = current.seriesName?.takeIf { it.isNotBlank() }
                ?: parsed?.displaySeriesName?.takeIf { it.isNotBlank() }
                ?: current.title?.takeIf { it.isNotBlank() }
                ?: ""
            val prefillIssue = current.issueNumber?.takeIf { it.isNotBlank() }
                ?: parsed?.issueNumber?.let { formatParsedIssueNumber(it) }
                ?: ""

            _uiState.update {
                it.copy(
                    showMissingApiKeyDialog = false,
                    showComicVineSearchDialog = true,
                    cvSearchTitleQuery = prefillTitle,
                    cvSearchIssueQuery = prefillIssue,
                    cvSearchError = null,
                    cvHasSearched = false,
                    cvSearchResults = emptyList(),
                    isSearchingComicVine = false
                )
            }
        }
    }

    fun dismissMissingApiKeyDialog() {
        _uiState.update { it.copy(showMissingApiKeyDialog = false) }
    }

    fun onComicVineTitleQueryChange(query: String) {
        _uiState.update { it.copy(cvSearchTitleQuery = query, cvSearchError = null) }
    }

    fun onComicVineIssueQueryChange(query: String) {
        _uiState.update { it.copy(cvSearchIssueQuery = query, cvSearchError = null) }
    }

    fun searchComicVineIssues() {
        val current = _uiState.value
        val title = current.cvSearchTitleQuery.trim()
        val issue = current.cvSearchIssueQuery.trim()
        if (title.isBlank()) {
            _uiState.update {
                it.copy(cvSearchError = str(R.string.detail_cv_search_title_required))
            }
            return
        }

        comicVineSearchJob?.cancel()
        comicVineSearchJob = viewModelScope.launch(Dispatchers.IO) {
            if (!collectionRepository.hasComicVineApiKey()) {
                _uiState.update {
                    it.copy(
                        showComicVineSearchDialog = false,
                        showMissingApiKeyDialog = true,
                        isSearchingComicVine = false
                    )
                }
                return@launch
            }

            _uiState.update {
                it.copy(
                    isSearchingComicVine = true,
                    cvSearchError = null,
                    cvHasSearched = false
                )
            }

            runCatching {
                collectionRepository.searchComicVineIssues(
                    titleQuery = title,
                    issueNumberQuery = issue
                )
            }.onSuccess { results ->
                _uiState.update {
                    it.copy(
                        isSearchingComicVine = false,
                        cvHasSearched = true,
                        cvSearchResults = results,
                        cvSearchError = null
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isSearchingComicVine = false,
                        cvHasSearched = true,
                        cvSearchResults = emptyList(),
                        cvSearchError = err.message?.takeIf { m -> m.isNotBlank() }
                            ?: str(R.string.detail_cv_search_error_generic)
                    )
                }
            }
        }
    }

    fun closeComicVineSearchDialog() {
        comicVineSearchJob?.cancel()
        _uiState.update {
            it.copy(
                showComicVineSearchDialog = false,
                isSearchingComicVine = false
            )
        }
    }

    fun selectComicVineSearchResult(result: ComicVineIssueSearchResult) {
        comicVineSearchJob?.cancel()
        viewModelScope.launch(Dispatchers.IO) {
            val guides = collectionDao.getAllGuidesOnce()
            _uiState.update {
                it.copy(
                    showComicVineSearchDialog = false,
                    isSearchingComicVine = false,
                    availableGuides = guides,
                    pendingComicVineResult = result,
                    showComicVineGuideChoiceDialog = true
                )
            }
        }
    }

    fun dismissComicVineGuideChoiceDialog() {
        _uiState.update {
            it.copy(
                showComicVineGuideChoiceDialog = false,
                pendingComicVineResult = null
            )
        }
    }

    fun confirmComicVineGuideOption(option: GuideImportOption) {
        val state = _uiState.value
        val result = state.pendingComicVineResult ?: return
        val docUri = state.documentUri ?: return

        viewModelScope.launch(Dispatchers.IO) {
            _uiState.update {
                it.copy(
                    isSavingComicVineLink = true,
                    showComicVineGuideChoiceDialog = false
                )
            }

            runCatching {
                val resolvedSeriesId = result.externalSeriesId.ifBlank { "cv-issue-${result.externalIssueId}" }
                val seriesSummary = RemoteSeriesSummary(
                    source = ExploreSource.COMIC_VINE,
                    externalId = resolvedSeriesId,
                    title = result.seriesTitle,
                    publisher = result.publisher,
                    startYear = result.seriesStartYear,
                    issueCount = 1,
                    coverUrl = result.coverUrl,
                    description = result.description
                )
                val remoteIssue = RemoteIssueItem(
                    source = ExploreSource.COMIC_VINE,
                    externalSeriesId = resolvedSeriesId,
                    externalIssueId = result.externalIssueId,
                    seriesTitle = result.seriesTitle,
                    publisher = result.publisher,
                    issueNumber = result.issueNumber,
                    title = result.issueTitle,
                    releaseDate = result.releaseDate,
                    coverUrl = result.coverUrl,
                    description = result.description
                )

                val book = libraryDao.getBookOnce(docUri) ?: ComicBookEntity(
                    documentUri = docUri,
                    folderUri = "",
                    title = result.seriesTitle.ifBlank { state.fileName ?: "Comic" },
                    fileName = state.fileName ?: "Comic.cbz",
                    format = "CBZ",
                    fileSizeBytes = 0L,
                    pageCount = 0
                )

                val createGuide = option is GuideImportOption.CreateNew
                val existingGuideId = (option as? GuideImportOption.AddToExisting)?.guideId

                collectionRepository.identifySingleLocalBook(
                    book = book,
                    series = seriesSummary,
                    issue = remoteIssue,
                    createNewGuide = createGuide,
                    existingGuideId = existingGuideId,
                    preserveExistingGuide = true
                )
            }.onSuccess { batch ->
                val message = when (option) {
                    GuideImportOption.CreateNew -> str(R.string.msg_detail_cv_linked_new_guide)
                    is GuideImportOption.AddToExisting -> {
                        val guideName = state.availableGuides.firstOrNull { it.id == option.guideId }?.name
                        if (!guideName.isNullOrBlank()) {
                            str(R.string.msg_detail_cv_linked_existing_guide, guideName)
                        } else {
                            str(R.string.msg_detail_cv_linked_info_only)
                        }
                    }
                    GuideImportOption.None -> str(R.string.msg_detail_cv_linked_info_only)
                }

                // Reload detail strictly from this documentUri so the new Comic Vine link & metadata load cleanly
                initialDocUri = docUri
                initialColId = null
                initialStepId = null

                _uiState.update {
                    it.copy(
                        isSavingComicVineLink = false,
                        pendingComicVineResult = null,
                        statusMessage = message
                    )
                }
                reloadDetailInternal()
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isSavingComicVineLink = false,
                        pendingComicVineResult = null,
                        statusMessage = str(
                            R.string.msg_detail_cv_link_failed,
                            err.message ?: ""
                        )
                    )
                }
            }
        }
    }

    fun openCatalogIdentify() {
        val current = _uiState.value
        val docUri = current.documentUri ?: return
        viewModelScope.launch(Dispatchers.IO) {
            val book = libraryDao.getBookOnce(docUri) ?: return@launch
            val parsed = SeriesNameParser.parse(book.fileName.ifBlank { book.title })
            val prefillTitle = current.seriesName?.takeIf { it.isNotBlank() }
                ?: parsed.displaySeriesName.takeIf { it.isNotBlank() }
                ?: current.title?.takeIf { it.isNotBlank() }
                ?: book.title
            val prefillIssue = current.issueNumber?.takeIf { it.isNotBlank() }
                ?: parsed.issueNumber?.let { formatParsedIssueNumber(it) }
                ?: ""
            val preferredSource = when {
                current.linkSource.equals(ExploreSource.MANGA_UPDATES.name, ignoreCase = true) ->
                    ExploreSource.MANGA_UPDATES
                current.linkSource.equals(ExploreSource.COMIC_VINE.name, ignoreCase = true) ->
                    ExploreSource.COMIC_VINE
                else -> null
            }
            catalogIdentifyController.openForBooks(
                books = listOf(book),
                isSeriesContext = false,
                seriesName = null,
                preferredSource = preferredSource,
                prefillTitle = prefillTitle,
                prefillIssue = prefillIssue
            )
        }
    }

    fun setCatalogSource(source: ExploreSource) = catalogIdentifyController.setSource(source)

    fun onCatalogTitleQueryChange(query: String) = catalogIdentifyController.onTitleQueryChange(query)

    fun onCatalogIssueQueryChange(query: String) = catalogIdentifyController.onIssueQueryChange(query)

    fun searchCatalog() = catalogIdentifyController.search()

    fun selectCatalogCvIssue(issue: ComicVineIssueSearchResult) =
        catalogIdentifyController.selectCvIssue(issue)

    fun selectCatalogSeries(series: RemoteSeriesSummary) =
        catalogIdentifyController.selectSeries(series)

    fun chooseCatalogMangaUpdatesMode(mode: CatalogMangaUpdatesApplyMode) =
        catalogIdentifyController.chooseMangaUpdatesMode(mode)

    fun onCatalogChapterFilterChange(query: String) =
        catalogIdentifyController.onChapterFilterQueryChange(query)

    fun selectCatalogMuChapter(chapter: RemoteIssueItem) =
        catalogIdentifyController.selectMangaUpdatesChapter(chapter)

    fun confirmCatalogMatches(matches: Map<String, String>) =
        catalogIdentifyController.confirmMatches(matches)

    fun confirmCatalogGuideOption(option: GuideImportOption) =
        catalogIdentifyController.confirmGuideOption(option)

    fun backCatalogIdentifyStep() = catalogIdentifyController.backStep()

    fun dismissCatalogIdentify() = catalogIdentifyController.dismiss()

    private fun formatParsedIssueNumber(value: Double): String {
        val longVal = value.toLong()
        return if (value == longVal.toDouble()) {
            longVal.toString()
        } else {
            String.format(Locale.US, "%s", value).trimEnd('0').trimEnd('.')
        }
    }

    fun clearStatusMessage() {
        _uiState.update { it.copy(statusMessage = null) }
    }
}
