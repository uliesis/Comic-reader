package com.example.ui.dialogs

import android.content.Context
import androidx.annotation.StringRes
import androidx.compose.runtime.Immutable
import com.example.R
import com.example.data.archive.ComicLinkProposal
import com.example.data.archive.ComicMatchingUtils
import com.example.data.library.SeriesNameParser
import com.example.data.local.CollectionDao
import com.example.data.local.ComicBookEntity
import com.example.data.local.ImportBatchResult
import com.example.data.local.ReadingGuideEntity
import com.example.data.remote.ComicVineIssueSearchResult
import com.example.data.repository.CollectionRepository
import com.example.model.ComicType
import com.example.model.ExploreSource
import com.example.model.RemoteIssueItem
import com.example.model.RemoteSeriesSummary
import com.example.ui.explore.GuideImportOption
import com.example.ui.i18n.AppLocaleManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class CatalogIdentifyStep {
    SEARCH,
    MANGA_UPDATES_MODE,
    PICK_CHAPTER,
    MATCH_PREVIEW,
    GUIDE_CHOICE
}

enum class CatalogMangaUpdatesApplyMode {
    SERIES_AND_COVER,
    CHAPTER_LIST
}

@Immutable
data class CatalogIdentifyUiState(
    val isVisible: Boolean = false,
    val isSeriesContext: Boolean = false,
    val contextSeriesName: String? = null,
    val targetBooks: List<ComicBookEntity> = emptyList(),
    val selectedSource: ExploreSource = ExploreSource.COMIC_VINE,
    val hasComicVineKey: Boolean = false,
    val step: CatalogIdentifyStep = CatalogIdentifyStep.SEARCH,
    val previousStepBeforeGuideChoice: CatalogIdentifyStep = CatalogIdentifyStep.SEARCH,
    val titleQuery: String = "",
    val issueQuery: String = "",
    val isSearching: Boolean = false,
    val hasSearched: Boolean = false,
    val searchError: String? = null,
    val cvIssueResults: List<ComicVineIssueSearchResult> = emptyList(),
    val seriesResults: List<RemoteSeriesSummary> = emptyList(),
    val isLoadingSeriesDetail: Boolean = false,
    val selectedCvIssue: ComicVineIssueSearchResult? = null,
    val selectedSeries: RemoteSeriesSummary? = null,
    val loadedSeriesIssues: List<RemoteIssueItem> = emptyList(),
    val mangaUpdatesApplyMode: CatalogMangaUpdatesApplyMode? = null,
    val selectedMuChapter: RemoteIssueItem? = null,
    val chapterFilterQuery: String = "",
    val matchingProposals: List<ComicLinkProposal> = emptyList(),
    val confirmedMatches: Map<String, String> = emptyMap(),
    val existingGuides: List<ReadingGuideEntity> = emptyList(),
    val isSaving: Boolean = false
) {
    val isSingleBookIssueSearchMode: Boolean
        get() = selectedSource == ExploreSource.COMIC_VINE && targetBooks.size == 1 && !isSeriesContext
}

data class CatalogIdentifyAppliedInfo(
    val result: ImportBatchResult,
    val source: ExploreSource,
    val seriesTitle: String,
    val targetDocumentUris: List<String>,
    val guideOption: GuideImportOption,
    val message: String
)

class CatalogIdentifyController(
    private val context: Context,
    private val scope: CoroutineScope,
    private val collectionRepository: CollectionRepository,
    private val collectionDao: CollectionDao,
    private val stateFlow: MutableStateFlow<CatalogIdentifyUiState>,
    private val onStatusMessage: (String) -> Unit,
    private val onApplied: (CatalogIdentifyAppliedInfo) -> Unit
) {
    private var activeJob: Job? = null

    private fun str(@StringRes resId: Int, vararg args: Any): String =
        AppLocaleManager.getString(context, resId, *args)

    fun openForBooks(
        books: List<ComicBookEntity>,
        isSeriesContext: Boolean = false,
        seriesName: String? = null,
        preferredSource: ExploreSource? = null,
        prefillTitle: String? = null,
        prefillIssue: String? = null
    ) {
        if (books.isEmpty()) return
        activeJob?.cancel()

        val defaultSource = preferredSource ?: inferPreferredSource(books)
        val firstBook = books.first()
        val parsed = SeriesNameParser.parse(firstBook.fileName.ifBlank { firstBook.title })
        val resolvedTitle = prefillTitle?.takeIf { it.isNotBlank() }
            ?: seriesName?.takeIf { it.isNotBlank() }
            ?: firstBook.manualSeriesName?.takeIf { it.isNotBlank() }
            ?: parsed.displaySeriesName.takeIf { it.isNotBlank() }
            ?: firstBook.title.takeIf { it.isNotBlank() }
            ?: ""
        val resolvedIssue = if (books.size == 1 && !isSeriesContext) {
            prefillIssue?.takeIf { it.isNotBlank() }
                ?: parsed.issueNumber?.let { formatIssueNum(it) }
                ?: ""
        } else {
            ""
        }

        stateFlow.value = CatalogIdentifyUiState(
            isVisible = true,
            isSeriesContext = isSeriesContext,
            contextSeriesName = seriesName,
            targetBooks = books,
            selectedSource = defaultSource,
            hasComicVineKey = collectionRepository.hasComicVineApiKey(),
            step = CatalogIdentifyStep.SEARCH,
            titleQuery = resolvedTitle,
            issueQuery = resolvedIssue
        )
    }

    fun setSource(source: ExploreSource) {
        activeJob?.cancel()
        stateFlow.update {
            it.copy(
                selectedSource = source,
                hasComicVineKey = collectionRepository.hasComicVineApiKey(),
                isSearching = false,
                hasSearched = false,
                searchError = null,
                cvIssueResults = emptyList(),
                seriesResults = emptyList()
            )
        }
    }

    fun onTitleQueryChange(query: String) {
        stateFlow.update { it.copy(titleQuery = query, searchError = null) }
    }

    fun onIssueQueryChange(query: String) {
        stateFlow.update { it.copy(issueQuery = query, searchError = null) }
    }

    fun onChapterFilterQueryChange(query: String) {
        stateFlow.update { it.copy(chapterFilterQuery = query) }
    }

    fun search() {
        val current = stateFlow.value
        val title = current.titleQuery.trim()
        val issue = current.issueQuery.trim()
        val hasKey = collectionRepository.hasComicVineApiKey()

        if (current.selectedSource == ExploreSource.COMIC_VINE && !hasKey) {
            stateFlow.update {
                it.copy(
                    hasComicVineKey = false,
                    searchError = str(R.string.catalog_cv_key_banner)
                )
            }
            return
        }
        if (title.isEmpty()) {
            stateFlow.update {
                it.copy(searchError = str(R.string.detail_cv_search_enter_title))
            }
            return
        }

        activeJob?.cancel()
        activeJob = scope.launch(Dispatchers.IO) {
            stateFlow.update {
                it.copy(
                    hasComicVineKey = hasKey,
                    isSearching = true,
                    hasSearched = false,
                    searchError = null
                )
            }
            try {
                if (current.isSingleBookIssueSearchMode) {
                    val issues = collectionRepository.searchComicVineIssues(
                        titleQuery = title,
                        issueNumberQuery = issue
                    )
                    stateFlow.update {
                        it.copy(
                            isSearching = false,
                            hasSearched = true,
                            cvIssueResults = issues,
                            seriesResults = emptyList(),
                            searchError = null
                        )
                    }
                } else {
                    val series = collectionRepository.searchSeries(title, current.selectedSource)
                    stateFlow.update {
                        it.copy(
                            isSearching = false,
                            hasSearched = true,
                            cvIssueResults = emptyList(),
                            seriesResults = series,
                            searchError = null
                        )
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                val sourceLabel = str(current.selectedSource.labelRes)
                val msg = e.message?.takeIf { m -> m.isNotBlank() } ?: ""
                stateFlow.update {
                    it.copy(
                        isSearching = false,
                        hasSearched = true,
                        cvIssueResults = emptyList(),
                        seriesResults = emptyList(),
                        searchError = if (msg.isNotBlank()) msg else str(R.string.catalog_search_error_source, sourceLabel, "")
                    )
                }
            }
        }
    }

    fun selectCvIssue(issue: ComicVineIssueSearchResult) {
        activeJob?.cancel()
        activeJob = scope.launch(Dispatchers.IO) {
            val guides = collectionDao.getAllGuidesOnce()
            stateFlow.update {
                it.copy(
                    selectedCvIssue = issue,
                    selectedSeries = null,
                    selectedMuChapter = null,
                    existingGuides = guides,
                    previousStepBeforeGuideChoice = CatalogIdentifyStep.SEARCH,
                    step = CatalogIdentifyStep.GUIDE_CHOICE
                )
            }
        }
    }

    fun selectSeries(series: RemoteSeriesSummary) {
        activeJob?.cancel()
        activeJob = scope.launch(Dispatchers.IO) {
            stateFlow.update { it.copy(isLoadingSeriesDetail = true, searchError = null) }
            try {
                if (series.source == ExploreSource.MANGA_UPDATES) {
                    val guides = collectionDao.getAllGuidesOnce()
                    stateFlow.update {
                        it.copy(
                            isLoadingSeriesDetail = false,
                            selectedSeries = series,
                            selectedCvIssue = null,
                            loadedSeriesIssues = emptyList(),
                            mangaUpdatesApplyMode = null,
                            selectedMuChapter = null,
                            existingGuides = guides,
                            step = CatalogIdentifyStep.MANGA_UPDATES_MODE
                        )
                    }
                } else {
                    val current = stateFlow.value
                    val detail = collectionRepository.fetchSeriesDetailRaw(series)
                    val existingLinks = collectionDao.getAllComicLinksOnce()
                    val guides = collectionDao.getAllGuidesOnce()
                    val proposals = ComicMatchingUtils.matchRemoteIssuesToLocalBooks(
                        remoteIssues = detail.issues,
                        localBooksInSeries = current.targetBooks,
                        existingLinks = existingLinks
                    )
                    stateFlow.update {
                        it.copy(
                            isLoadingSeriesDetail = false,
                            selectedSeries = detail.series,
                            selectedCvIssue = null,
                            loadedSeriesIssues = detail.issues,
                            matchingProposals = proposals,
                            confirmedMatches = emptyMap(),
                            existingGuides = guides,
                            step = CatalogIdentifyStep.MATCH_PREVIEW
                        )
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                stateFlow.update {
                    it.copy(
                        isLoadingSeriesDetail = false,
                        searchError = e.message?.takeIf { m -> m.isNotBlank() }
                            ?: str(R.string.msg_explore_detail_failed)
                    )
                }
            }
        }
    }

    fun chooseMangaUpdatesMode(mode: CatalogMangaUpdatesApplyMode) {
        val current = stateFlow.value
        val series = current.selectedSeries ?: return
        activeJob?.cancel()
        activeJob = scope.launch(Dispatchers.IO) {
            stateFlow.update { it.copy(isLoadingSeriesDetail = true, searchError = null) }
            try {
                val detail = collectionRepository.fetchSeriesDetailRaw(series)
                val guides = collectionDao.getAllGuidesOnce()
                when (mode) {
                    CatalogMangaUpdatesApplyMode.SERIES_AND_COVER -> {
                        stateFlow.update {
                            it.copy(
                                isLoadingSeriesDetail = false,
                                selectedSeries = detail.series,
                                loadedSeriesIssues = detail.issues,
                                mangaUpdatesApplyMode = mode,
                                selectedMuChapter = null,
                                existingGuides = guides,
                                previousStepBeforeGuideChoice = CatalogIdentifyStep.MANGA_UPDATES_MODE,
                                step = CatalogIdentifyStep.GUIDE_CHOICE
                            )
                        }
                    }

                    CatalogMangaUpdatesApplyMode.CHAPTER_LIST -> {
                        if (current.targetBooks.size == 1 && !current.isSeriesContext) {
                            stateFlow.update {
                                it.copy(
                                    isLoadingSeriesDetail = false,
                                    selectedSeries = detail.series,
                                    loadedSeriesIssues = detail.issues,
                                    mangaUpdatesApplyMode = mode,
                                    chapterFilterQuery = "",
                                    selectedMuChapter = null,
                                    existingGuides = guides,
                                    step = CatalogIdentifyStep.PICK_CHAPTER
                                )
                            }
                        } else {
                            val existingLinks = collectionDao.getAllComicLinksOnce()
                            val proposals = ComicMatchingUtils.matchRemoteIssuesToLocalBooks(
                                remoteIssues = detail.issues,
                                localBooksInSeries = current.targetBooks,
                                existingLinks = existingLinks
                            )
                            stateFlow.update {
                                it.copy(
                                    isLoadingSeriesDetail = false,
                                    selectedSeries = detail.series,
                                    loadedSeriesIssues = detail.issues,
                                    mangaUpdatesApplyMode = mode,
                                    matchingProposals = proposals,
                                    confirmedMatches = emptyMap(),
                                    existingGuides = guides,
                                    step = CatalogIdentifyStep.MATCH_PREVIEW
                                )
                            }
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                stateFlow.update {
                    it.copy(
                        isLoadingSeriesDetail = false,
                        searchError = e.message?.takeIf { m -> m.isNotBlank() }
                            ?: str(R.string.msg_explore_detail_failed)
                    )
                }
            }
        }
    }

    fun selectMangaUpdatesChapter(chapter: RemoteIssueItem) {
        activeJob?.cancel()
        activeJob = scope.launch(Dispatchers.IO) {
            val guides = collectionDao.getAllGuidesOnce()
            stateFlow.update {
                it.copy(
                    selectedMuChapter = chapter,
                    existingGuides = guides,
                    previousStepBeforeGuideChoice = CatalogIdentifyStep.PICK_CHAPTER,
                    step = CatalogIdentifyStep.GUIDE_CHOICE
                )
            }
        }
    }

    fun confirmMatches(matchesByIssueId: Map<String, String>) {
        activeJob?.cancel()
        activeJob = scope.launch(Dispatchers.IO) {
            val guides = collectionDao.getAllGuidesOnce()
            stateFlow.update {
                it.copy(
                    confirmedMatches = matchesByIssueId,
                    existingGuides = guides,
                    previousStepBeforeGuideChoice = CatalogIdentifyStep.MATCH_PREVIEW,
                    step = CatalogIdentifyStep.GUIDE_CHOICE
                )
            }
        }
    }

    fun backStep() {
        val current = stateFlow.value
        val previous = when (current.step) {
            CatalogIdentifyStep.GUIDE_CHOICE -> current.previousStepBeforeGuideChoice
            CatalogIdentifyStep.MATCH_PREVIEW -> {
                if (current.selectedSeries?.source == ExploreSource.MANGA_UPDATES) {
                    CatalogIdentifyStep.MANGA_UPDATES_MODE
                } else {
                    CatalogIdentifyStep.SEARCH
                }
            }
            CatalogIdentifyStep.PICK_CHAPTER -> CatalogIdentifyStep.MANGA_UPDATES_MODE
            CatalogIdentifyStep.MANGA_UPDATES_MODE -> CatalogIdentifyStep.SEARCH
            CatalogIdentifyStep.SEARCH -> {
                dismiss()
                return
            }
        }
        stateFlow.update { it.copy(step = previous, searchError = null) }
    }

    fun confirmGuideOption(option: GuideImportOption) {
        val current = stateFlow.value
        if (current.targetBooks.isEmpty()) return

        activeJob?.cancel()
        activeJob = scope.launch(Dispatchers.IO) {
            stateFlow.update { it.copy(isSaving = true) }
            try {
                val createNewGuide = option is GuideImportOption.CreateNew
                val existingGuideId = (option as? GuideImportOption.AddToExisting)?.guideId

                val batchResult: ImportBatchResult
                val appliedSource: ExploreSource
                val appliedSeriesTitle: String
                val affectedUris: List<String>

                when {
                    current.selectedCvIssue != null && current.targetBooks.size == 1 -> {
                        val issueRes = current.selectedCvIssue
                        val book = current.targetBooks.first()
                        val resolvedSeriesId = issueRes.externalSeriesId.ifBlank { "cv-issue-${issueRes.externalIssueId}" }
                        val series = RemoteSeriesSummary(
                            source = ExploreSource.COMIC_VINE,
                            externalId = resolvedSeriesId,
                            title = issueRes.seriesTitle.ifBlank { book.title },
                            publisher = issueRes.publisher,
                            startYear = issueRes.seriesStartYear,
                            issueCount = 1,
                            coverUrl = issueRes.coverUrl,
                            description = issueRes.description
                        )
                        val issue = RemoteIssueItem(
                            source = ExploreSource.COMIC_VINE,
                            externalSeriesId = resolvedSeriesId,
                            externalIssueId = issueRes.externalIssueId,
                            seriesTitle = series.title,
                            publisher = issueRes.publisher,
                            issueNumber = issueRes.issueNumber,
                            title = issueRes.issueTitle,
                            releaseDate = issueRes.releaseDate,
                            coverUrl = issueRes.coverUrl,
                            description = issueRes.description
                        )
                        batchResult = collectionRepository.identifySingleLocalBook(
                            book = book,
                            series = series,
                            issue = issue,
                            createNewGuide = createNewGuide,
                            existingGuideId = existingGuideId,
                            preserveExistingGuide = true
                        )
                        appliedSource = ExploreSource.COMIC_VINE
                        appliedSeriesTitle = series.title
                        affectedUris = listOf(book.documentUri)
                    }

                    current.selectedSeries != null &&
                        current.selectedMuChapter != null &&
                        current.targetBooks.size == 1 -> {
                        val series = current.selectedSeries
                        val chapter = current.selectedMuChapter
                        val book = current.targetBooks.first()
                        batchResult = collectionRepository.identifySingleLocalBook(
                            book = book,
                            series = series,
                            issue = chapter,
                            createNewGuide = createNewGuide,
                            existingGuideId = existingGuideId,
                            preserveExistingGuide = true
                        )
                        appliedSource = series.source
                        appliedSeriesTitle = series.title
                        affectedUris = listOf(book.documentUri)
                    }

                    current.selectedSeries != null &&
                        current.mangaUpdatesApplyMode == CatalogMangaUpdatesApplyMode.SERIES_AND_COVER -> {
                        val series = current.selectedSeries
                        batchResult = collectionRepository.applySeriesMetadataToLocalBooks(
                            series = series,
                            books = current.targetBooks,
                            createNewGuide = createNewGuide,
                            existingGuideId = existingGuideId,
                            preserveExistingGuides = true
                        )
                        appliedSource = series.source
                        appliedSeriesTitle = series.title
                        affectedUris = current.targetBooks.map { it.documentUri }
                    }

                    current.selectedSeries != null -> {
                        val series = current.selectedSeries
                        val booksByUri = current.targetBooks.associateBy { it.documentUri }
                        batchResult = collectionRepository.identifyLocalBooksWithMatchedIssues(
                            series = series,
                            issues = current.loadedSeriesIssues,
                            booksByUri = booksByUri,
                            matchesByIssueId = current.confirmedMatches,
                            createNewGuide = createNewGuide,
                            existingGuideId = existingGuideId,
                            preserveExistingGuides = true
                        )
                        appliedSource = series.source
                        appliedSeriesTitle = series.title
                        affectedUris = current.confirmedMatches.values.distinct()
                    }

                    else -> {
                        stateFlow.update { it.copy(isSaving = false) }
                        return@launch
                    }
                }

                val sourceName = str(appliedSource.labelRes)
                val baseMsg = if (affectedUris.size <= 1) {
                    str(R.string.catalog_result_applied_single, sourceName)
                } else {
                    str(R.string.catalog_result_applied_multi, affectedUris.size, sourceName)
                }
                val guideSuffix = when (option) {
                    GuideImportOption.CreateNew -> str(R.string.catalog_result_applied_guide_new, appliedSeriesTitle)
                    is GuideImportOption.AddToExisting -> {
                        val guideName = current.existingGuides.firstOrNull { it.id == option.guideId }?.name
                            ?: collectionRepository.getGuideByIdSnapshot(option.guideId)?.name
                            ?: ""
                        if (guideName.isNotBlank()) {
                            str(R.string.catalog_result_applied_guide_existing, guideName)
                        } else {
                            ""
                        }
                    }
                    GuideImportOption.None -> ""
                }
                val fullMessage = baseMsg + guideSuffix

                stateFlow.value = CatalogIdentifyUiState()
                onStatusMessage(fullMessage)
                onApplied(
                    CatalogIdentifyAppliedInfo(
                        result = batchResult,
                        source = appliedSource,
                        seriesTitle = appliedSeriesTitle,
                        targetDocumentUris = affectedUris,
                        guideOption = option,
                        message = fullMessage
                    )
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                stateFlow.update { it.copy(isSaving = false) }
                onStatusMessage(str(R.string.msg_detail_cv_link_failed, e.message ?: ""))
            }
        }
    }

    fun dismiss() {
        activeJob?.cancel()
        stateFlow.value = CatalogIdentifyUiState()
    }

    private fun inferPreferredSource(books: List<ComicBookEntity>): ExploreSource {
        val mangaLikeCount = books.count {
            val type = it.comicTypeEnum()
            type == ComicType.MANGA || type == ComicType.WEBTOON
        }
        return if (mangaLikeCount * 2 >= books.size) {
            ExploreSource.MANGA_UPDATES
        } else {
            ExploreSource.COMIC_VINE
        }
    }

    private fun formatIssueNum(value: Double): String {
        val longVal = value.toLong()
        return if (value == longVal.toDouble()) {
            longVal.toString()
        } else {
            value.toString().trimEnd('0').trimEnd('.')
        }
    }
}
