package com.example.ui.explore

import android.app.Application
import androidx.annotation.StringRes
import androidx.compose.runtime.Immutable
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.R
import com.example.data.local.CollectionComicEntity
import com.example.data.local.ReadingGuideEntity
import com.example.data.repository.CollectionRepository
import com.example.model.ExploreSource
import com.example.model.IssueNumberUtils
import com.example.model.RemoteIssueItem
import com.example.model.RemoteSeriesSummary
import com.example.ui.i18n.AppLocaleManager
import com.example.ui.library.LibraryDisplayItem
import com.example.ui.library.LibraryFilter
import com.example.ui.library.LibrarySortOrder
import com.example.ui.library.LibraryStatusFilter
import com.example.ui.library.buildLibrarySeriesResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

@Immutable
sealed interface GuideImportOption {
    data object CreateNew : GuideImportOption
    data class AddToExisting(val guideId: Long) : GuideImportOption
    data object None : GuideImportOption
}

@Immutable
data class PendingGuideCreationPrompt(
    val series: RemoteSeriesSummary,
    val issuesToImport: List<RemoteIssueItem>
)

@Immutable
data class ExploreUiState(
    val selectedSource: ExploreSource = ExploreSource.COMIC_VINE,
    val searchQuery: String = "",
    val hasComicVineKey: Boolean = false,
    val isSearching: Boolean = false,
    val searchError: String? = null,
    val hasSearched: Boolean = false,
    val searchResults: List<RemoteSeriesSummary> = emptyList(),
    val selectedSeries: RemoteSeriesSummary? = null,
    val isLoadingDetail: Boolean = false,
    val detailError: String? = null,
    val remainingIssues: List<RemoteIssueItem> = emptyList(),
    val hiddenExistingCount: Int = 0,
    val selectedIssueIds: Set<String> = emptySet(),
    val isImporting: Boolean = false,
    val pendingGuidePrompt: PendingGuideCreationPrompt? = null,
    val showAskLinkPrompt: Boolean = false,
    val showPickSeriesPrompt: Boolean = false,
    val localLibrarySeries: List<String> = emptyList(),
    val localSeriesSuggestions: List<com.example.data.archive.LocalSeriesSuggestion> = emptyList(),
    val localSeriesBookCounts: Map<String, Int> = emptyMap(),
    val hasVisitedMatchingPreview: Boolean = false,
    val showMatchingPreview: Boolean = false,
    val matchingProposals: List<com.example.data.archive.ComicLinkProposal> = emptyList(),
    val matchingAvailableBooks: List<com.example.data.local.ComicBookEntity> = emptyList(),
    val pendingConfirmedMatches: Map<String, String> = emptyMap(),
    val showGuideChoiceDialog: Boolean = false,
    val existingGuides: List<ReadingGuideEntity> = emptyList(),
    val statusMessage: String? = null
)

class ExploreViewModel(
    application: Application,
    private val repository: CollectionRepository
) : AndroidViewModel(application) {

    constructor(application: Application) : this(application, CollectionRepository(application))

    private fun str(@StringRes resId: Int, vararg args: Any): String =
        AppLocaleManager.getString(getApplication(), resId, *args)

    private val internalState = MutableStateFlow(ExploreUiState())
    private val rawSeriesDetailIssues = MutableStateFlow<List<RemoteIssueItem>>(emptyList())

    private var searchJob: Job? = null
    private var detailJob: Job? = null

    val uiState: StateFlow<ExploreUiState> = combine(
        internalState,
        repository.hasComicVineKeyFlow,
        repository.allComics,
        repository.allGuides,
        rawSeriesDetailIssues
    ) { state, hasKey, existingComics, existingGuides, rawDetailIssues ->
        val currentSeries = state.selectedSeries
        if (currentSeries != null && rawDetailIssues.isNotEmpty()) {
            val (remaining, hiddenCount) = filterOutExistingIssues(rawDetailIssues, existingComics)
            val remainingIds = remaining.asSequence().map { it.externalIssueId }.toHashSet()
            val cleanedSelection = state.selectedIssueIds.filterTo(LinkedHashSet()) { it in remainingIds }
            state.copy(
                hasComicVineKey = hasKey,
                remainingIssues = remaining,
                hiddenExistingCount = hiddenCount,
                selectedIssueIds = cleanedSelection,
                existingGuides = existingGuides
            )
        } else {
            state.copy(
                hasComicVineKey = hasKey,
                existingGuides = existingGuides
            )
        }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = ExploreUiState(hasComicVineKey = repository.hasComicVineApiKey())
    )

    fun setSource(source: ExploreSource) {
        internalState.update {
            it.copy(
                selectedSource = source,
                searchError = null,
                searchResults = emptyList(),
                hasSearched = false
            )
        }
    }

    fun onSearchQueryChange(query: String) {
        internalState.update { it.copy(searchQuery = query, searchError = null) }
    }

    fun search() {
        val current = internalState.value
        val query = current.searchQuery.trim()
        if (current.selectedSource == ExploreSource.COMIC_VINE && !repository.hasComicVineApiKey()) {
            internalState.update {
                it.copy(
                    searchError = str(R.string.comic_vine_missing_key_message),
                    searchResults = emptyList(),
                    hasSearched = false
                )
            }
            return
        }
        if (query.isEmpty()) return

        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            internalState.update {
                it.copy(
                    isSearching = true,
                    searchError = null,
                    hasSearched = true
                )
            }
            try {
                val results = repository.searchSeries(query, current.selectedSource)
                internalState.update {
                    it.copy(
                        isSearching = false,
                        searchResults = results,
                        searchError = null
                    )
                }
            } catch (e: Exception) {
                internalState.update {
                    it.copy(
                        isSearching = false,
                        searchResults = emptyList(),
                        searchError = e.localizedMessage ?: str(R.string.msg_explore_search_failed)
                    )
                }
            }
        }
    }

    fun openSeriesDetail(series: RemoteSeriesSummary) {
        detailJob?.cancel()
        rawSeriesDetailIssues.value = emptyList()
        internalState.update {
            it.copy(
                selectedSeries = series,
                isLoadingDetail = true,
                detailError = null,
                remainingIssues = emptyList(),
                hiddenExistingCount = 0,
                selectedIssueIds = emptySet(),
                pendingGuidePrompt = null,
                pendingConfirmedMatches = emptyMap(),
                showGuideChoiceDialog = false
            )
        }
        detailJob = viewModelScope.launch {
            try {
                val result = repository.fetchSeriesDetailFiltered(series)
                rawSeriesDetailIssues.value = result.allRemoteIssues
                val defaultChecked = result.remainingIssues.mapTo(LinkedHashSet()) { it.externalIssueId }
                internalState.update {
                    it.copy(
                        selectedSeries = result.series,
                        isLoadingDetail = false,
                        detailError = null,
                        remainingIssues = result.remainingIssues,
                        hiddenExistingCount = result.hiddenExistingCount,
                        selectedIssueIds = defaultChecked
                    )
                }
            } catch (e: Exception) {
                internalState.update {
                    it.copy(
                        isLoadingDetail = false,
                        detailError = e.localizedMessage ?: str(R.string.msg_explore_detail_failed)
                    )
                }
            }
        }
    }

    fun closeSeriesDetail() {
        detailJob?.cancel()
        rawSeriesDetailIssues.value = emptyList()
        internalState.update {
            it.copy(
                selectedSeries = null,
                isLoadingDetail = false,
                detailError = null,
                remainingIssues = emptyList(),
                hiddenExistingCount = 0,
                selectedIssueIds = emptySet(),
                pendingGuidePrompt = null,
                pendingConfirmedMatches = emptyMap(),
                showGuideChoiceDialog = false
            )
        }
    }

    fun toggleIssueChecked(externalIssueId: String) {
        internalState.update { state ->
            val updated = LinkedHashSet(state.selectedIssueIds)
            if (externalIssueId in updated) {
                updated.remove(externalIssueId)
            } else {
                updated.add(externalIssueId)
            }
            state.copy(selectedIssueIds = updated)
        }
    }

    fun selectAllRemainingIssues() {
        val current = uiState.value
        internalState.update {
            it.copy(selectedIssueIds = current.remainingIssues.mapTo(LinkedHashSet()) { item -> item.externalIssueId })
        }
    }

    fun deselectAllRemainingIssues() {
        internalState.update { it.copy(selectedIssueIds = emptySet()) }
    }

    private val libraryDao = com.example.data.local.AppDatabase.getInstance(application).libraryDao()
    private val collectionDao = com.example.data.local.AppDatabase.getInstance(application).collectionDao()

    fun requestImportFullSeries() {
        val current = uiState.value
        val series = current.selectedSeries ?: return
        if (current.remainingIssues.isEmpty()) return
        val allIds = current.remainingIssues.mapTo(LinkedHashSet()) { it.externalIssueId }
        internalState.update {
            it.copy(
                selectedIssueIds = allIds,
                pendingGuidePrompt = PendingGuideCreationPrompt(
                    series = series,
                    issuesToImport = current.remainingIssues
                ),
                pendingConfirmedMatches = emptyMap(),
                hasVisitedMatchingPreview = false,
                showGuideChoiceDialog = false,
                showAskLinkPrompt = false
            )
        }
        prepareLocalSeriesWizardStep(series.title)
    }

    fun requestImportSelectedIssues() {
        val current = uiState.value
        val series = current.selectedSeries ?: return
        val chosen = current.remainingIssues.filter { it.externalIssueId in current.selectedIssueIds }
        if (chosen.isEmpty()) return
        internalState.update {
            it.copy(
                pendingGuidePrompt = PendingGuideCreationPrompt(
                    series = series,
                    issuesToImport = chosen
                ),
                pendingConfirmedMatches = emptyMap(),
                hasVisitedMatchingPreview = false,
                showGuideChoiceDialog = false,
                showAskLinkPrompt = false
            )
        }
        prepareLocalSeriesWizardStep(series.title)
    }

    private var cachedSeriesBooksByName: Map<String, List<com.example.data.local.ComicBookEntity>> = emptyMap()

    private fun prepareLocalSeriesWizardStep(remoteSeriesTitle: String) {
        viewModelScope.launch(Dispatchers.IO) {
            val allBooks = libraryDao.getAllBooksOnce()
            val grouping = buildLibrarySeriesResult(
                books = allBooks,
                query = "",
                typeFilter = LibraryFilter.ALL,
                statusFilter = LibraryStatusFilter.ALL,
                sortOrder = LibrarySortOrder.TITLE
            )
            val seriesMap = LinkedHashMap<String, List<com.example.data.local.ComicBookEntity>>()
            grouping.gridItems.filterIsInstance<LibraryDisplayItem.SeriesFolderItem>()
                .sortedBy { it.displayName.lowercase() }
                .forEach { folder ->
                    seriesMap[folder.displayName] = folder.books
                }
            grouping.gridItems.filterIsInstance<LibraryDisplayItem.BookItem>()
                .forEach { item ->
                    val label = item.book.manualSeriesName?.takeIf { it.isNotBlank() }
                        ?: com.example.data.library.SeriesNameParser.parse(item.book.fileName.ifBlank { item.book.title }).displaySeriesName
                    if (label.isNotBlank() && label !in seriesMap) {
                        seriesMap[label] = listOf(item.book)
                    }
                }

            cachedSeriesBooksByName = seriesMap
            val seriesNames = seriesMap.keys.toList()
            val countsMap = seriesMap.mapValues { it.value.size }
            val suggestions = com.example.data.archive.ComicMatchingUtils.findBestLocalSeriesMatches(
                remoteSeriesTitle = remoteSeriesTitle,
                localSeriesNames = seriesNames
            )
            val rankedNames = if (suggestions.isNotEmpty()) {
                suggestions.map { it.seriesName }
            } else {
                seriesNames
            }

            if (rankedNames.isEmpty()) {
                internalState.update {
                    it.copy(
                        showAskLinkPrompt = false,
                        showPickSeriesPrompt = false,
                        localLibrarySeries = emptyList(),
                        localSeriesSuggestions = emptyList(),
                        localSeriesBookCounts = emptyMap(),
                        pendingConfirmedMatches = emptyMap(),
                        hasVisitedMatchingPreview = false,
                        showGuideChoiceDialog = true
                    )
                }
            } else {
                internalState.update {
                    it.copy(
                        showAskLinkPrompt = false,
                        showPickSeriesPrompt = true,
                        localLibrarySeries = rankedNames,
                        localSeriesSuggestions = suggestions,
                        localSeriesBookCounts = countsMap
                    )
                }
            }
        }
    }

    fun onAnswerLinkPrompt(wantsToLink: Boolean) {
        val prompt = internalState.value.pendingGuidePrompt ?: return
        if (!wantsToLink) {
            proceedWithoutLocalFiles()
            return
        }
        prepareLocalSeriesWizardStep(prompt.series.title)
    }

    fun proceedWithoutLocalFiles() {
        if (internalState.value.pendingGuidePrompt == null) return
        internalState.update {
            it.copy(
                showAskLinkPrompt = false,
                showPickSeriesPrompt = false,
                showMatchingPreview = false,
                pendingConfirmedMatches = emptyMap(),
                hasVisitedMatchingPreview = false,
                showGuideChoiceDialog = true
            )
        }
    }

    fun onSelectSeriesForMatching(chosenSeries: String) {
        val prompt = internalState.value.pendingGuidePrompt ?: return
        viewModelScope.launch(Dispatchers.IO) {
            val booksInSeries = cachedSeriesBooksByName[chosenSeries].orEmpty()
            val existingLinks = collectionDao.getAllComicLinksOnce()
            val proposals = com.example.data.archive.ComicMatchingUtils.matchRemoteIssuesToLocalBooks(
                remoteIssues = prompt.issuesToImport,
                localBooksInSeries = booksInSeries,
                existingLinks = existingLinks
            )
            internalState.update {
                it.copy(
                    showPickSeriesPrompt = false,
                    showMatchingPreview = true,
                    hasVisitedMatchingPreview = true,
                    matchingProposals = proposals,
                    matchingAvailableBooks = booksInSeries
                )
            }
        }
    }

    fun backFromMatchingPreview() {
        if (internalState.value.pendingGuidePrompt == null) return
        internalState.update {
            it.copy(
                showMatchingPreview = false,
                showPickSeriesPrompt = true
            )
        }
    }

    fun backFromGuideChoice() {
        val current = internalState.value
        if (current.pendingGuidePrompt == null) return
        when {
            current.hasVisitedMatchingPreview && current.matchingProposals.isNotEmpty() -> {
                internalState.update {
                    it.copy(
                        showGuideChoiceDialog = false,
                        showMatchingPreview = true
                    )
                }
            }
            current.localLibrarySeries.isNotEmpty() -> {
                internalState.update {
                    it.copy(
                        showGuideChoiceDialog = false,
                        showPickSeriesPrompt = true
                    )
                }
            }
            else -> dismissGuidePrompt()
        }
    }

    fun dismissAskLinkPrompt() {
        internalState.update {
            it.copy(
                showAskLinkPrompt = false,
                showPickSeriesPrompt = false,
                showGuideChoiceDialog = false,
                hasVisitedMatchingPreview = false,
                pendingConfirmedMatches = emptyMap(),
                pendingGuidePrompt = null
            )
        }
    }

    fun dismissPickSeriesPrompt() {
        internalState.update {
            it.copy(
                showPickSeriesPrompt = false,
                showGuideChoiceDialog = false,
                hasVisitedMatchingPreview = false,
                pendingConfirmedMatches = emptyMap(),
                pendingGuidePrompt = null
            )
        }
    }

    fun dismissMatchingPreview() {
        internalState.update {
            it.copy(
                showMatchingPreview = false,
                showGuideChoiceDialog = false,
                hasVisitedMatchingPreview = false,
                pendingConfirmedMatches = emptyMap(),
                pendingGuidePrompt = null
            )
        }
    }

    fun dismissGuidePrompt() {
        internalState.update {
            it.copy(
                pendingGuidePrompt = null,
                showAskLinkPrompt = false,
                showPickSeriesPrompt = false,
                showMatchingPreview = false,
                showGuideChoiceDialog = false,
                hasVisitedMatchingPreview = false,
                pendingConfirmedMatches = emptyMap()
            )
        }
    }

    fun onMatchesConfirmedProceedToGuideChoice(matchesByIssueId: Map<String, String>) {
        if (internalState.value.pendingGuidePrompt == null) return
        internalState.update {
            it.copy(
                showMatchingPreview = false,
                pendingConfirmedMatches = matchesByIssueId,
                hasVisitedMatchingPreview = true,
                showGuideChoiceDialog = true
            )
        }
    }

    fun confirmImportWithGuideOption(option: GuideImportOption) {
        val currentState = internalState.value
        val prompt = currentState.pendingGuidePrompt ?: return
        val matchesByIssueId = currentState.pendingConfirmedMatches
        val targetExistingGuideName = if (option is GuideImportOption.AddToExisting) {
            uiState.value.existingGuides.firstOrNull { it.id == option.guideId }?.name
        } else {
            null
        }

        internalState.update {
            it.copy(
                showMatchingPreview = false,
                showGuideChoiceDialog = false,
                pendingGuidePrompt = null,
                pendingConfirmedMatches = emptyMap(),
                isImporting = true
            )
        }

        executeImport(
            prompt = prompt,
            matchesByIssueId = matchesByIssueId,
            option = option,
            targetExistingGuideName = targetExistingGuideName
        )
    }

    fun confirmImportWithMatches(
        matchesByIssueId: Map<String, String>,
        createGuide: Boolean
    ) {
        val prompt = internalState.value.pendingGuidePrompt ?: return
        internalState.update {
            it.copy(
                showMatchingPreview = false,
                showGuideChoiceDialog = false,
                pendingGuidePrompt = null,
                pendingConfirmedMatches = emptyMap(),
                isImporting = true
            )
        }
        val option = if (createGuide) GuideImportOption.CreateNew else GuideImportOption.None
        executeImport(
            prompt = prompt,
            matchesByIssueId = matchesByIssueId,
            option = option,
            targetExistingGuideName = null
        )
    }

    fun confirmImport(createGuide: Boolean) {
        confirmImportWithGuideOption(
            if (createGuide) GuideImportOption.CreateNew else GuideImportOption.None
        )
    }

    private fun executeImport(
        prompt: PendingGuideCreationPrompt,
        matchesByIssueId: Map<String, String>,
        option: GuideImportOption,
        targetExistingGuideName: String?
    ) {
        val createNewGuide = option is GuideImportOption.CreateNew
        val existingGuideId = (option as? GuideImportOption.AddToExisting)?.guideId

        viewModelScope.launch {
            try {
                val result = repository.importRemoteIssues(
                    series = prompt.series,
                    issues = prompt.issuesToImport,
                    createGuide = createNewGuide,
                    matchesByIssueId = matchesByIssueId,
                    existingGuideId = existingGuideId
                )
                val msg = buildString {
                    append(
                        if (result.importedCount == 1) {
                            str(R.string.msg_explore_imported_single)
                        } else {
                            str(R.string.msg_explore_imported_plural, result.importedCount)
                        }
                    )
                    if (result.linkedCount > 0) {
                        append(str(R.string.msg_explore_imported_linked_suffix, result.linkedCount))
                    }
                    if (createNewGuide && result.createdGuideId != null) {
                        append(str(R.string.msg_explore_imported_guide_suffix))
                    } else if (existingGuideId != null && result.updatedExistingGuideId != null) {
                        if (!targetExistingGuideName.isNullOrBlank()) {
                            append(str(R.string.msg_explore_imported_existing_guide_named_suffix, targetExistingGuideName))
                        } else {
                            append(str(R.string.msg_explore_imported_existing_guide_suffix))
                        }
                    }
                }
                internalState.update {
                    it.copy(
                        isImporting = false,
                        statusMessage = msg
                    )
                }
            } catch (e: Exception) {
                internalState.update {
                    it.copy(
                        isImporting = false,
                        statusMessage = e.localizedMessage ?: str(R.string.msg_explore_import_failed)
                    )
                }
            }
        }
    }

    fun clearStatusMessage() {
        internalState.update { it.copy(statusMessage = null) }
    }

    private fun filterOutExistingIssues(
        issues: List<RemoteIssueItem>,
        existing: List<CollectionComicEntity>
    ): Pair<List<RemoteIssueItem>, Int> {
        val existingExternalKeys = HashSet<String>(existing.size)
        val existingNameNumKeys = HashSet<String>(existing.size)
        for (comic in existing) {
            if (comic.source.isNotBlank() && comic.externalSeriesId.isNotBlank() && comic.externalIssueId.isNotBlank()) {
                existingExternalKeys.add("${comic.source}|${comic.externalSeriesId}|${comic.externalIssueId}")
            }
            val normSeries = comic.seriesName.trim().lowercase()
            val normNum = IssueNumberUtils.normalizeIssueNumber(comic.issueNumber).lowercase()
            if (normSeries.isNotBlank() && normNum.isNotBlank()) {
                existingNameNumKeys.add("$normSeries|$normNum")
            }
        }

        var hiddenCount = 0
        val remaining = ArrayList<RemoteIssueItem>(issues.size)
        for (issue in issues) {
            val extKey = "${issue.source.name}|${issue.externalSeriesId}|${issue.externalIssueId}"
            val nameNumKey = "${issue.seriesTitle.trim().lowercase()}|${IssueNumberUtils.normalizeIssueNumber(issue.issueNumber).lowercase()}"
            if (extKey in existingExternalKeys || nameNumKey in existingNameNumKeys) {
                hiddenCount++
            } else {
                remaining.add(issue)
            }
        }
        return remaining to hiddenCount
    }
}
