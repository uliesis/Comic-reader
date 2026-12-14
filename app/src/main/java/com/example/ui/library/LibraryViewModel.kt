package com.example.ui.library

import android.app.Application
import android.net.Uri
import androidx.compose.runtime.Immutable
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.BuildConfig
import com.example.data.archive.NaturalOrderComparator
import com.example.data.library.ParsedSeriesInfo
import com.example.data.library.SeriesNameParser
import com.example.data.local.CollectionComicEntity
import com.example.data.local.ComicBookEntity
import com.example.data.local.ComicLinkEntity
import com.example.data.local.LinkedFolderEntity
import com.example.data.local.ReaderPreferences
import com.example.data.local.ReadingGuideEntity
import com.example.data.local.ReadingGuideStepEntity
import com.example.data.repository.CollectionRepository
import com.example.data.repository.ImportProgressState
import com.example.data.repository.LibraryRepository
import com.example.data.update.AppUpdater
import com.example.data.update.GitHubReleaseInfo
import com.example.data.update.UpdateCheckOutcome
import androidx.annotation.StringRes
import com.example.R
import com.example.model.AppLanguage
import com.example.model.AppThemeMode
import com.example.model.CollectionFormat
import com.example.model.CollectionStatus
import com.example.model.ComicType
import com.example.model.LibraryViewMode
import com.example.model.PageTurnAnimation
import com.example.model.PanelSwipeAction
import com.example.model.ReadingMode
import com.example.model.ScanEnhancementUtils
import com.example.model.ScanPreset
import com.example.ui.i18n.AppLocaleManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File

enum class LibraryFilter(
    val label: String,
    @StringRes val labelRes: Int
) {
    ALL("All", R.string.filter_all),
    COMICS("Comics", R.string.filter_comics),
    MANGA("Manga", R.string.filter_manga)
}

enum class LibraryStatusFilter(
    val label: String,
    @StringRes val labelRes: Int
) {
    ALL("All", R.string.filter_all),
    READING("Reading", R.string.filter_reading),
    UNREAD("Unread", R.string.filter_unread)
}

enum class LibrarySortOrder(
    val label: String,
    @StringRes val labelRes: Int
) {
    TITLE("Title", R.string.sort_title),
    RECENT("Recent", R.string.sort_recent)
}

@Immutable
sealed interface LibraryDisplayItem {
    val stableKey: String
    val sortTitle: String
    val lastReadAt: Long
    val addedAt: Long

    @Immutable
    data class BookItem(
        val book: ComicBookEntity
    ) : LibraryDisplayItem {
        override val stableKey: String get() = "book:${book.documentUri}"
        override val sortTitle: String get() = book.title
        override val lastReadAt: Long get() = book.lastReadAt
        override val addedAt: Long get() = book.addedAt
    }

    @Immutable
    data class SeriesFolderItem(
        val seriesKey: String,
        val displayName: String,
        val books: List<ComicBookEntity>,
        val coverBook: ComicBookEntity,
        val totalCount: Int,
        val finishedCount: Int,
        val progressFraction: Float,
        val isManual: Boolean
    ) : LibraryDisplayItem {
        override val stableKey: String get() = "series:$seriesKey"
        override val sortTitle: String get() = displayName
        override val lastReadAt: Long get() = books.maxOfOrNull { it.lastReadAt } ?: 0L
        override val addedAt: Long get() = books.maxOfOrNull { it.addedAt } ?: 0L
    }
}

@Immutable
data class SeriesSummary(
    val seriesKey: String,
    val displayName: String,
    val count: Int
)

data class SeriesGroupingResult(
    val gridItems: List<LibraryDisplayItem>,
    val totalMatchedVolumes: Int,
    val selectedSeries: LibraryDisplayItem.SeriesFolderItem?,
    val availableSeries: List<SeriesSummary>,
    val bookSeriesLookup: Map<String, String?>
)

private fun ComicBookEntity.matchesFilters(
    query: String,
    typeFilter: LibraryFilter,
    statusFilter: LibraryStatusFilter
): Boolean {
    val matchesQuery = query.isBlank() ||
        title.contains(query, ignoreCase = true) ||
        fileName.contains(query, ignoreCase = true)
    val matchesType = when (typeFilter) {
        LibraryFilter.ALL -> true
        LibraryFilter.COMICS -> comicTypeEnum() == ComicType.COMIC
        LibraryFilter.MANGA -> comicTypeEnum() == ComicType.MANGA
    }
    val matchesStatus = when (statusFilter) {
        LibraryStatusFilter.ALL -> true
        LibraryStatusFilter.READING -> currentPage > 0 || lastReadAt > 0L
        LibraryStatusFilter.UNREAD -> currentPage == 0 && lastReadAt == 0L
    }
    return matchesQuery && matchesType && matchesStatus
}

fun filterAndSortLibraryBooks(
    books: List<ComicBookEntity>,
    query: String,
    typeFilter: LibraryFilter,
    statusFilter: LibraryStatusFilter,
    sortOrder: LibrarySortOrder
): List<ComicBookEntity> {
    val filtered = books.filter { it.matchesFilters(query, typeFilter, statusFilter) }
    return when (sortOrder) {
        LibrarySortOrder.TITLE -> filtered.sortedWith { a, b ->
            NaturalOrderComparator.compare(a.title, b.title)
        }
        LibrarySortOrder.RECENT -> filtered.sortedWith(
            compareByDescending<ComicBookEntity> { it.lastReadAt }
                .thenByDescending { it.addedAt }
                .thenBy { it.title.lowercase() }
        )
    }
}

fun buildLibrarySeriesResult(
    books: List<ComicBookEntity>,
    query: String,
    typeFilter: LibraryFilter,
    statusFilter: LibraryStatusFilter,
    sortOrder: LibrarySortOrder,
    selectedSeriesKey: String? = null
): SeriesGroupingResult {
    if (books.isEmpty()) {
        return SeriesGroupingResult(
            gridItems = emptyList(),
            totalMatchedVolumes = 0,
            selectedSeries = null,
            availableSeries = emptyList(),
            bookSeriesLookup = emptyMap()
        )
    }

    data class BookWithSeriesParse(
        val book: ComicBookEntity,
        val parsed: ParsedSeriesInfo,
        val effectiveSeriesKey: String?,
        val effectiveDisplayName: String?,
        val isManual: Boolean
    )

    val parsedEntries = books.map { book ->
        val rawName = book.fileName.ifBlank { book.title }
        val parsed = SeriesNameParser.parse(rawName)
        when {
            book.seriesExcluded -> BookWithSeriesParse(
                book = book,
                parsed = parsed,
                effectiveSeriesKey = null,
                effectiveDisplayName = null,
                isManual = false
            )
            !book.manualSeriesName.isNullOrBlank() -> {
                val manualName = book.manualSeriesName.trim()
                val manualKey = SeriesNameParser.normalizeSeriesKey(manualName)
                    .ifBlank { manualName.lowercase() }
                BookWithSeriesParse(
                    book = book,
                    parsed = parsed,
                    effectiveSeriesKey = manualKey,
                    effectiveDisplayName = manualName,
                    isManual = true
                )
            }
            else -> BookWithSeriesParse(
                book = book,
                parsed = parsed,
                effectiveSeriesKey = parsed.seriesKey,
                effectiveDisplayName = parsed.displaySeriesName,
                isManual = false
            )
        }
    }

    val groupedBySeries = LinkedHashMap<String, MutableList<BookWithSeriesParse>>()
    val standaloneEntries = mutableListOf<BookWithSeriesParse>()

    for (entry in parsedEntries) {
        val key = entry.effectiveSeriesKey
        if (key == null) {
            standaloneEntries.add(entry)
        } else {
            groupedBySeries.getOrPut(key) { mutableListOf() }.add(entry)
        }
    }

    val seriesFoldersByKey = LinkedHashMap<String, LibraryDisplayItem.SeriesFolderItem>()
    val singletonEntries = mutableListOf<BookWithSeriesParse>()
    val bookSeriesLookup = HashMap<String, String?>(books.size)
    val availableSeries = mutableListOf<SeriesSummary>()

    for ((seriesKey, group) in groupedBySeries) {
        val isManualGroup = group.any { it.isManual }
        val preferredDisplayName = group
            .filter { it.isManual && !it.effectiveDisplayName.isNullOrBlank() }
            .groupingBy { it.effectiveDisplayName!! }
            .eachCount()
            .maxByOrNull { it.value }
            ?.key
            ?: group
                .mapNotNull { it.effectiveDisplayName?.takeIf(String::isNotBlank) }
                .groupingBy { it }
                .eachCount()
                .entries
                .sortedWith(
                    compareByDescending<Map.Entry<String, Int>> { it.value }
                        .thenByDescending { entry -> entry.key.any { it.isUpperCase() } }
                        .thenBy { it.key.length }
                )
                .firstOrNull()
                ?.key
            ?: seriesKey

        availableSeries.add(
            SeriesSummary(
                seriesKey = seriesKey,
                displayName = preferredDisplayName,
                count = group.size
            )
        )

        if (group.size >= 2) {
            val sortedGroup = group.sortedWith { a, b ->
                SeriesNameParser.compareIssues(
                    aInfo = a.parsed,
                    aFileName = a.book.fileName.ifBlank { a.book.title },
                    bInfo = b.parsed,
                    bFileName = b.book.fileName.ifBlank { b.book.title }
                )
            }
            val orderedBooks = sortedGroup.map { it.book }
            val coverBook = orderedBooks.firstOrNull { !it.isFinished() } ?: orderedBooks.first()
            val finishedCount = orderedBooks.count { it.isFinished() }
            val combinedProgress = if (orderedBooks.isEmpty()) {
                0f
            } else {
                (orderedBooks.sumOf { it.progressFraction.toDouble() } / orderedBooks.size.toDouble())
                    .toFloat()
                    .coerceIn(0f, 1f)
            }
            val folderItem = LibraryDisplayItem.SeriesFolderItem(
                seriesKey = seriesKey,
                displayName = preferredDisplayName,
                books = orderedBooks,
                coverBook = coverBook,
                totalCount = orderedBooks.size,
                finishedCount = finishedCount,
                progressFraction = combinedProgress,
                isManual = isManualGroup
            )
            seriesFoldersByKey[seriesKey] = folderItem
            for (item in orderedBooks) {
                bookSeriesLookup[item.documentUri] = preferredDisplayName
            }
        } else {
            val single = group.first()
            singletonEntries.add(single)
            bookSeriesLookup[single.book.documentUri] = if (single.isManual) preferredDisplayName else null
        }
    }

    for (entry in standaloneEntries) {
        bookSeriesLookup[entry.book.documentUri] = null
    }

    val matchedItems = mutableListOf<LibraryDisplayItem>()
    var totalVolumes = 0

    for (folder in seriesFoldersByKey.values) {
        val matchesType = folder.books.any { it.matchesFilters("", typeFilter, LibraryStatusFilter.ALL) }
        val matchesStatus = folder.books.any { it.matchesFilters("", LibraryFilter.ALL, statusFilter) }
        val matchesQuery = query.isBlank() ||
            folder.displayName.contains(query, ignoreCase = true) ||
            folder.books.any {
                it.title.contains(query, ignoreCase = true) ||
                    it.fileName.contains(query, ignoreCase = true)
            }

        if (matchesType && matchesStatus && matchesQuery) {
            matchedItems.add(folder)
            totalVolumes += folder.totalCount
        }
    }

    for (entry in standaloneEntries + singletonEntries) {
        if (entry.book.matchesFilters(query, typeFilter, statusFilter)) {
            matchedItems.add(LibraryDisplayItem.BookItem(entry.book))
            totalVolumes += 1
        }
    }

    val sortedItems = when (sortOrder) {
        LibrarySortOrder.TITLE -> matchedItems.sortedWith { a, b ->
            NaturalOrderComparator.compare(a.sortTitle, b.sortTitle)
        }
        LibrarySortOrder.RECENT -> matchedItems.sortedWith(
            compareByDescending<LibraryDisplayItem> { it.lastReadAt }
                .thenByDescending { it.addedAt }
                .thenComparator { a, b -> NaturalOrderComparator.compare(a.sortTitle, b.sortTitle) }
        )
    }

    val sortedAvailableSeries = availableSeries.sortedWith(
        compareByDescending<SeriesSummary> { it.count >= 2 }
            .thenComparator { a, b -> NaturalOrderComparator.compare(a.displayName, b.displayName) }
    )

    val selectedSeries = selectedSeriesKey?.let { seriesFoldersByKey[it] }

    return SeriesGroupingResult(
        gridItems = sortedItems,
        totalMatchedVolumes = totalVolumes,
        selectedSeries = selectedSeries,
        availableSeries = sortedAvailableSeries,
        bookSeriesLookup = bookSeriesLookup
    )
}

@Immutable
data class LibraryGuideSection(
    val sectionKey: String,
    val title: String,
    val items: List<LibraryDisplayItem>,
    val isUnlinkedSection: Boolean,
    val isExpanded: Boolean
)

fun groupLibraryItemsByReadingGuides(
    items: List<LibraryDisplayItem>,
    guides: List<ReadingGuideEntity>,
    steps: List<ReadingGuideStepEntity>,
    links: List<ComicLinkEntity>,
    collapsedSectionKeys: Set<String> = emptySet()
): List<LibraryGuideSection> {
    if (items.isEmpty()) return emptyList()

    val guidesById = guides.associateBy { it.id }
    val stepsById = steps.associateBy { it.id }
    val linksByUri = links.associateBy { it.documentUri }
    val stepByUri = HashMap<String, ReadingGuideStepEntity>()
    for (step in steps) {
        val uri = step.linkedDocumentUri
        if (!uri.isNullOrBlank() && uri !in stepByUri) {
            stepByUri[uri] = step
        }
    }

    fun resolveBookGuideAndOrder(documentUri: String): Pair<ReadingGuideEntity, Int>? {
        val link = linksByUri[documentUri]
        val step = link?.guideStepId?.let { stepsById[it] } ?: stepByUri[documentUri]
        val guideId = link?.guideId ?: step?.guideId ?: return null
        val guide = guidesById[guideId] ?: return null
        val order = step?.sortOrder ?: Int.MAX_VALUE
        return guide to order
    }

    val buckets = LinkedHashMap<Long, MutableList<Pair<Int, LibraryDisplayItem>>>()
    val unlinkedItems = mutableListOf<LibraryDisplayItem>()

    for (item in items) {
        when (item) {
            is LibraryDisplayItem.BookItem -> {
                val resolved = resolveBookGuideAndOrder(item.book.documentUri)
                if (resolved != null) {
                    buckets.getOrPut(resolved.first.id) { mutableListOf() }
                        .add(resolved.second to item)
                } else {
                    unlinkedItems.add(item)
                }
            }
            is LibraryDisplayItem.SeriesFolderItem -> {
                // Find linked books inside the virtual series and group under their reading guide
                val perGuideOrders = LinkedHashMap<Long, MutableList<Int>>()
                for (book in item.books) {
                    val resolved = resolveBookGuideAndOrder(book.documentUri)
                    if (resolved != null) {
                        perGuideOrders.getOrPut(resolved.first.id) { mutableListOf() }
                            .add(resolved.second)
                    }
                }
                if (perGuideOrders.isEmpty()) {
                    unlinkedItems.add(item)
                } else {
                    val bestEntry = perGuideOrders.entries
                        .sortedWith(
                            compareByDescending<Map.Entry<Long, MutableList<Int>>> { it.value.size }
                                .thenBy { it.value.minOrNull() ?: Int.MAX_VALUE }
                                .thenComparator { a, b ->
                                    val gA = guidesById[a.key]?.name.orEmpty()
                                    val gB = guidesById[b.key]?.name.orEmpty()
                                    NaturalOrderComparator.compare(gA, gB)
                                }
                        )
                        .first()
                    val minOrder = bestEntry.value.minOrNull() ?: Int.MAX_VALUE
                    buckets.getOrPut(bestEntry.key) { mutableListOf() }
                        .add(minOrder to item)
                }
            }
        }
    }

    val guideSections = buckets.entries
        .mapNotNull { (guideId, entries) ->
            val guide = guidesById[guideId] ?: return@mapNotNull null
            val publisher = guide.publisher.trim()
            val guideName = guide.name.trim().ifBlank { "Reading Guide" }
            val sectionTitle = if (publisher.isNotEmpty()) "$publisher - $guideName" else guideName
            val sectionKey = "guide:$guideId"
            val orderedItems = entries
                .sortedWith(
                    compareBy<Pair<Int, LibraryDisplayItem>> { it.first }
                        .thenComparator { a, b ->
                            NaturalOrderComparator.compare(a.second.sortTitle, b.second.sortTitle)
                        }
                )
                .map { it.second }
            LibraryGuideSection(
                sectionKey = sectionKey,
                title = sectionTitle,
                items = orderedItems,
                isUnlinkedSection = false,
                isExpanded = sectionKey !in collapsedSectionKeys
            )
        }
        .sortedWith { a, b -> NaturalOrderComparator.compare(a.title, b.title) }

    val result = ArrayList<LibraryGuideSection>(guideSections.size + 1)
    result.addAll(guideSections)
    if (unlinkedItems.isNotEmpty()) {
        val unlinkedKey = "unlinked"
        result.add(
            LibraryGuideSection(
                sectionKey = unlinkedKey,
                title = "No reading guide",
                items = unlinkedItems,
                isUnlinkedSection = true,
                isExpanded = unlinkedKey !in collapsedSectionKeys
            )
        )
    }
    return result
}

@Immutable
data class LibraryUiState(
    val folders: List<LinkedFolderEntity> = emptyList(),
    val books: List<ComicBookEntity> = emptyList(),
    val filteredBooks: List<ComicBookEntity> = emptyList(),
    val seriesGridItems: List<LibraryDisplayItem> = emptyList(),
    val libraryGuideSections: List<LibraryGuideSection> = emptyList(),
    val totalSeriesMatchedVolumes: Int = 0,
    val selectedSeries: LibraryDisplayItem.SeriesFolderItem? = null,
    val availableSeries: List<SeriesSummary> = emptyList(),
    val bookSeriesLookup: Map<String, String?> = emptyMap(),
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
    val bookForSetup: ComicBookEntity? = null,
    val selectedBookUris: Set<String> = emptySet(),
    val selectedSeriesKeys: Set<String> = emptySet(),
    val selectedReadingBookUris: Set<String> = emptySet(),
    val collectionReadingNow: List<CollectionComicEntity> = emptyList(),
    val hasComicVineApiKey: Boolean = false,
    val maskedComicVineApiKeyHint: String? = null
)

@Immutable
data class AppUpdateUiState(
    val isReleaseBuild: Boolean = !BuildConfig.DEBUG,
    val isChecking: Boolean = false,
    val availableRelease: GitHubReleaseInfo? = null,
    val showAvailableDialog: Boolean = false,
    val isDownloading: Boolean = false,
    val downloadProgress: Float? = null,
    val downloadedBytes: Long = 0L,
    val totalBytes: Long = 0L,
    val showDownloadProgressDialog: Boolean = false,
    val downloadingVersionTag: String? = null,
    val readyApkPath: String? = null,
    val readyVersionTag: String? = null,
    val pendingInstallerLaunch: Boolean = false,
    val showUnknownSourcesPermissionDialog: Boolean = false,
    val lastCheckMessage: String? = null
)

@Immutable
data class LibraryLinkUiState(
    val linkingSeries: LibraryDisplayItem.SeriesFolderItem? = null,
    val showPickGuideForSeries: Boolean = false,
    val availableGuides: List<com.example.data.local.ReadingGuideEntity> = emptyList(),
    val showSeriesMatchingPreview: Boolean = false,
    val seriesMatchProposals: List<com.example.data.archive.ComicLinkProposal> = emptyList(),
    val seriesMatchBooks: List<ComicBookEntity> = emptyList(),
    val linkingSingleBook: ComicBookEntity? = null,
    val selectedGuideIdForSingleBook: Long? = null,
    val stepsForSelectedGuide: List<com.example.data.local.ReadingGuideStepEntity> = emptyList()
)

class LibraryViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = LibraryRepository(application)
    private val collectionRepository = CollectionRepository(application)
    private val collectionDao = com.example.data.local.AppDatabase.getInstance(application).collectionDao()
    private val appUpdater = AppUpdater(application)
    private val _linkUiState = MutableStateFlow(LibraryLinkUiState())
    val linkUiState: StateFlow<LibraryLinkUiState> = _linkUiState.asStateFlow()

    private val searchQuery = MutableStateFlow("")
    private val activeFilter = MutableStateFlow(LibraryFilter.ALL)
    private val activeStatusFilter = MutableStateFlow(LibraryStatusFilter.ALL)
    private val sortOrder = MutableStateFlow(LibrarySortOrder.TITLE)
    private val selectedSeriesKey = MutableStateFlow<String?>(null)
    private val isScanning = MutableStateFlow(false)
    private val statusMessage = MutableStateFlow<String?>(null)
    private val bookForSetup = MutableStateFlow<ComicBookEntity?>(null)
    private val selectedBookUris = MutableStateFlow<Set<String>>(emptySet())
    private val selectedSeriesKeys = MutableStateFlow<Set<String>>(emptySet())
    private val selectedReadingBookUris = MutableStateFlow<Set<String>>(emptySet())
    private val collapsedLibrarySectionKeys = MutableStateFlow<Set<String>>(emptySet())
    private val _updateState = MutableStateFlow(AppUpdateUiState(isReleaseBuild = appUpdater.isReleaseBuild()))
    val updateState: StateFlow<AppUpdateUiState> = _updateState.asStateFlow()

    private var activeImportJob: Job? = null
    private var updateCheckJob: Job? = null
    private var apkDownloadJob: Job? = null

    private data class QuerySortState(
        val query: String,
        val filter: LibraryFilter,
        val statusFilter: LibraryStatusFilter,
        val sort: LibrarySortOrder,
        val selectedSeriesKey: String?
    )

    private data class ActionState(
        val scanning: Boolean,
        val progress: ImportProgressState,
        val status: String?,
        val setupBook: ComicBookEntity?,
        val selectedBookUris: Set<String>
    )

    private val querySortFlow = combine(
        searchQuery,
        activeFilter,
        activeStatusFilter,
        sortOrder,
        selectedSeriesKey
    ) { q, f, sf, sort, seriesKey ->
        QuerySortState(q, f, sf, sort, seriesKey)
    }

    private val actionFlow = combine(
        isScanning,
        repository.importProgress,
        statusMessage,
        bookForSetup,
        selectedBookUris
    ) { s, p, m, b, sel ->
        ActionState(s, p, m, b, sel)
    }

    private fun str(@StringRes resId: Int, vararg args: Any): String {
        return AppLocaleManager.getString(getApplication(), resId, *args)
    }

    init {
        viewModelScope.launch(Dispatchers.IO) {
            appUpdater.cleanupStaleApks()
        }
        viewModelScope.launch {
            repository.ensureCleanStatsResetOnce()
            val pruned = repository.pruneUnpermittedEntries()
            if (pruned > 0) {
                statusMessage.value = str(R.string.msg_folder_permissions_reset)
            }
            maybeRunAutomaticUpdateCheck()
        }
    }

    private data class CollectionUiInfo(
        val readingNow: List<CollectionComicEntity>,
        val hasApiKey: Boolean,
        val maskedHint: String?
    )

    private val collectionUiInfoFlow = combine(
        collectionRepository.readingNowComics,
        collectionRepository.hasComicVineKeyFlow,
        collectionRepository.maskedComicVineKeyHintFlow
    ) { readingNow, hasKey, hint ->
        CollectionUiInfo(readingNow = readingNow, hasApiKey = hasKey, maskedHint = hint)
    }

    private data class CoreLibraryData(
        val folders: List<LinkedFolderEntity>,
        val books: List<ComicBookEntity>,
        val prefs: ReaderPreferences,
        val qs: QuerySortState,
        val action: ActionState
    )

    private data class GuideLinkData(
        val guides: List<ReadingGuideEntity>,
        val steps: List<ReadingGuideStepEntity>,
        val links: List<ComicLinkEntity>
    )

    private data class ExtraSelectionData(
        val selectedSeriesKeys: Set<String>,
        val selectedReadingBookUris: Set<String>,
        val collapsedLibrarySectionKeys: Set<String>
    )

    private val guideLinkFlow = combine(
        collectionDao.observeAllGuides(),
        collectionDao.observeAllGuideSteps(),
        collectionDao.observeAllComicLinks()
    ) { guides, steps, links ->
        GuideLinkData(guides, steps, links)
    }

    private val extraSelectionFlow = combine(
        selectedSeriesKeys,
        selectedReadingBookUris,
        collapsedLibrarySectionKeys
    ) { seriesSel, readingSel, collapsedSections ->
        ExtraSelectionData(seriesSel, readingSel, collapsedSections)
    }

    private val coreLibraryFlow = combine(
        repository.folders,
        repository.books,
        repository.preferences,
        querySortFlow,
        actionFlow
    ) { folders, books, prefs, qs, action ->
        CoreLibraryData(folders, books, prefs, qs, action)
    }

    val uiState: StateFlow<LibraryUiState> = combine(
        coreLibraryFlow,
        collectionUiInfoFlow,
        guideLinkFlow,
        extraSelectionFlow
    ) { core, colInfo, guideData, extraSel ->
        val folders = core.folders
        val books = core.books
        val prefs = core.prefs
        val qs = core.qs
        val action = core.action
        val filtered = filterAndSortLibraryBooks(
            books = books,
            query = qs.query,
            typeFilter = qs.filter,
            statusFilter = LibraryStatusFilter.ALL,
            sortOrder = qs.sort
        )
        val seriesGrouping = buildLibrarySeriesResult(
            books = books,
            query = qs.query,
            typeFilter = qs.filter,
            statusFilter = LibraryStatusFilter.ALL,
            sortOrder = qs.sort,
            selectedSeriesKey = qs.selectedSeriesKey
        )
        val guideSections = groupLibraryItemsByReadingGuides(
            items = seriesGrouping.gridItems,
            guides = guideData.guides,
            steps = guideData.steps,
            links = guideData.links,
            collapsedSectionKeys = extraSel.collapsedLibrarySectionKeys
        )
        val inProgress = books
            .filter { it.lastReadAt > 0L || it.currentPage > 0 }
            .sortedWith(
                compareByDescending<ComicBookEntity> { it.lastReadAt }
                    .thenByDescending { it.currentPage }
            )
        val continueBook = inProgress.firstOrNull()

        val refreshedSetupBook = action.setupBook?.let { current ->
            books.firstOrNull { it.documentUri == current.documentUri } ?: current
        }
        val validBookUris = books.asSequence().map { it.documentUri }.toHashSet()
        val activeSelection = action.selectedBookUris.filterTo(LinkedHashSet()) { it in validBookUris }
        val validSeriesKeys = seriesGrouping.gridItems
            .filterIsInstance<LibraryDisplayItem.SeriesFolderItem>()
            .mapTo(HashSet()) { it.seriesKey }
        val activeSeriesSelection = extraSel.selectedSeriesKeys.filterTo(LinkedHashSet()) { it in validSeriesKeys }
        val validReadingUris = inProgress.mapTo(HashSet()) { it.documentUri }
        val activeReadingSelection = extraSel.selectedReadingBookUris.filterTo(LinkedHashSet()) { it in validReadingUris }

        LibraryUiState(
            folders = folders,
            books = books,
            filteredBooks = filtered,
            seriesGridItems = seriesGrouping.gridItems,
            libraryGuideSections = guideSections,
            totalSeriesMatchedVolumes = seriesGrouping.totalMatchedVolumes,
            selectedSeries = seriesGrouping.selectedSeries,
            availableSeries = seriesGrouping.availableSeries,
            bookSeriesLookup = seriesGrouping.bookSeriesLookup,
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
            bookForSetup = refreshedSetupBook,
            selectedBookUris = activeSelection,
            selectedSeriesKeys = activeSeriesSelection,
            selectedReadingBookUris = activeReadingSelection,
            collectionReadingNow = colInfo.readingNow,
            hasComicVineApiKey = colInfo.hasApiKey,
            maskedComicVineApiKeyHint = colInfo.maskedHint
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

    fun setLibraryViewMode(mode: LibraryViewMode) {
        if (mode == LibraryViewMode.ALL) {
            selectedSeriesKey.value = null
        }
        selectedBookUris.value = emptySet()
        viewModelScope.launch { repository.setLibraryViewMode(mode) }
    }

    fun openSeries(seriesKey: String) {
        selectedBookUris.value = emptySet()
        selectedSeriesKeys.value = emptySet()
        selectedSeriesKey.value = seriesKey
    }

    fun closeSeries() {
        selectedBookUris.value = emptySet()
        selectedSeriesKey.value = null
    }

    fun startSelection(book: ComicBookEntity) {
        selectedSeriesKeys.value = emptySet()
        selectedBookUris.update { it + book.documentUri }
    }

    fun toggleBookSelection(book: ComicBookEntity) {
        selectedBookUris.update { current ->
            if (book.documentUri in current) current - book.documentUri else current + book.documentUri
        }
    }

    fun selectAllVisibleBooks(books: List<ComicBookEntity>) {
        if (books.isEmpty()) return
        selectedBookUris.update { it + books.map { b -> b.documentUri } }
    }

    fun clearSelection() {
        selectedBookUris.value = emptySet()
    }

    fun startSeriesSelection(seriesKey: String) {
        selectedBookUris.value = emptySet()
        selectedSeriesKeys.update { it + seriesKey }
    }

    fun toggleSeriesSelection(seriesKey: String) {
        selectedSeriesKeys.update { current ->
            if (seriesKey in current) current - seriesKey else current + seriesKey
        }
    }

    fun clearSeriesSelection() {
        selectedSeriesKeys.value = emptySet()
    }

    fun markSelectedSeriesType(
        selectedSeriesList: List<LibraryDisplayItem.SeriesFolderItem>,
        comicType: ComicType
    ) {
        val uris = selectedSeriesList.flatMap { it.books }.map { it.documentUri }.distinct()
        if (uris.isEmpty()) return
        viewModelScope.launch {
            repository.updateBooksComicType(uris, comicType)
            selectedSeriesKeys.value = emptySet()
            val label = str(comicType.labelRes)
            val count = selectedSeriesList.size
            statusMessage.value = if (count == 1) {
                str(R.string.msg_series_marked_single, label, uris.size)
            } else {
                str(R.string.msg_series_marked_plural, count, label, uris.size)
            }
        }
    }

    fun dissolveSelectedSeriesOnly(selectedSeriesList: List<LibraryDisplayItem.SeriesFolderItem>) {
        val uris = selectedSeriesList.flatMap { it.books }.map { it.documentUri }.distinct()
        if (uris.isEmpty()) return
        viewModelScope.launch {
            repository.removeBooksFromSeries(uris)
            selectedSeriesKeys.value = emptySet()
            val count = selectedSeriesList.size
            statusMessage.value = if (count == 1) {
                str(R.string.msg_series_dissolved_single)
            } else {
                str(R.string.msg_series_dissolved_plural, count)
            }
        }
    }

    fun deleteSelectedSeriesAndComics(selectedSeriesList: List<LibraryDisplayItem.SeriesFolderItem>) {
        val booksToDelete = selectedSeriesList.flatMap { it.books }.distinctBy { it.documentUri }
        if (booksToDelete.isEmpty()) return
        viewModelScope.launch {
            val result = repository.deleteBooks(booksToDelete, deleteFromDevice = true)
            selectedSeriesKeys.value = emptySet()
            if (bookForSetup.value?.documentUri in result.deletedUris) {
                bookForSetup.value = null
            }
            statusMessage.value = when {
                result.failedCount == 0 && result.deletedCount > 0 ->
                    if (result.deletedCount == 1) {
                        str(R.string.msg_deleted_books_single)
                    } else {
                        str(R.string.msg_deleted_books_plural, result.deletedCount)
                    }
                result.deletedCount > 0 && result.failedCount > 0 ->
                    str(R.string.msg_deleted_books_partial, result.deletedCount, result.failedCount)
                else ->
                    str(R.string.msg_deleted_books_failed)
            }
        }
    }

    fun startReadingSelection(book: ComicBookEntity) {
        selectedReadingBookUris.update { it + book.documentUri }
    }

    fun toggleReadingSelection(book: ComicBookEntity) {
        selectedReadingBookUris.update { current ->
            if (book.documentUri in current) current - book.documentUri else current + book.documentUri
        }
    }

    fun clearReadingSelection() {
        selectedReadingBookUris.value = emptySet()
    }

    fun resetSelectedReadingBooks(books: List<ComicBookEntity>, alsoResetStats: Boolean) {
        if (books.isEmpty()) return
        viewModelScope.launch {
            repository.resetReadingBooks(books, alsoResetStats = alsoResetStats)
            selectedReadingBookUris.value = emptySet()
            statusMessage.value = if (books.size == 1) {
                if (alsoResetStats) str(R.string.msg_reading_reset_single_stats)
                else str(R.string.msg_reading_reset_single)
            } else {
                if (alsoResetStats) str(R.string.msg_reading_reset_plural_stats, books.size)
                else str(R.string.msg_reading_reset_plural, books.size)
            }
        }
    }

    fun markSelectedReadingBooksAsRead(books: List<ComicBookEntity>) {
        if (books.isEmpty()) return
        viewModelScope.launch {
            repository.markBooksAsRead(books)
            selectedReadingBookUris.value = emptySet()
            statusMessage.value = if (books.size == 1) {
                str(R.string.msg_reading_marked_read_single)
            } else {
                str(R.string.msg_reading_marked_read_plural, books.size)
            }
        }
    }

    fun toggleLibrarySectionExpanded(sectionKey: String) {
        collapsedLibrarySectionKeys.update { current ->
            if (sectionKey in current) current - sectionKey else current + sectionKey
        }
    }

    fun moveBookToSeries(book: ComicBookEntity, targetSeriesName: String) {
        val trimmed = targetSeriesName.trim()
        if (trimmed.isEmpty()) return
        viewModelScope.launch {
            repository.moveBookToSeries(book.documentUri, trimmed)
            bookForSetup.value = null
            statusMessage.value = str(R.string.msg_moved_book_to_series, book.title, trimmed)
        }
    }

    fun moveSelectedBooksToSeries(books: List<ComicBookEntity>, targetSeriesName: String) {
        val trimmed = targetSeriesName.trim()
        if (trimmed.isEmpty() || books.isEmpty()) return
        val uris = books.map { it.documentUri }
        viewModelScope.launch {
            repository.moveBooksToSeries(uris, trimmed)
            selectedBookUris.value = emptySet()
            statusMessage.value = if (uris.size == 1) {
                str(R.string.msg_assigned_volumes_single, trimmed)
            } else {
                str(R.string.msg_assigned_volumes_plural, uris.size, trimmed)
            }
        }
    }

    fun removeBookFromSeries(book: ComicBookEntity) {
        viewModelScope.launch {
            repository.removeBookFromSeries(book.documentUri)
            bookForSetup.value = null
            statusMessage.value = str(R.string.msg_book_standalone, book.title)
        }
    }

    fun removeSelectedBooksFromSeries(books: List<ComicBookEntity>) {
        if (books.isEmpty()) return
        val uris = books.map { it.documentUri }
        viewModelScope.launch {
            repository.removeBooksFromSeries(uris)
            selectedBookUris.value = emptySet()
            statusMessage.value = if (uris.size == 1) {
                str(R.string.msg_removed_from_series_single)
            } else {
                str(R.string.msg_removed_from_series_plural, uris.size)
            }
        }
    }

    fun renameSeries(series: LibraryDisplayItem.SeriesFolderItem, newName: String) {
        val trimmed = newName.trim()
        if (trimmed.isEmpty()) return
        val newKey = SeriesNameParser.normalizeSeriesKey(trimmed).ifBlank { trimmed.lowercase() }
        viewModelScope.launch {
            repository.renameSeriesBooks(series.books.map { it.documentUri }, trimmed)
            if (selectedSeriesKey.value == series.seriesKey) {
                selectedSeriesKey.value = newKey
            }
            statusMessage.value = str(R.string.msg_renamed_series, trimmed)
        }
    }

    fun resetAllSeriesGrouping() {
        viewModelScope.launch {
            repository.resetAllSeriesGrouping()
            selectedSeriesKey.value = null
            selectedBookUris.value = emptySet()
            statusMessage.value = str(R.string.msg_series_grouping_reset)
        }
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

    fun requestBookCover(
        book: ComicBookEntity,
        targetWidthPx: Int = 260,
        targetHeightPx: Int = 380,
        forceRetry: Boolean = false
    ) {
        if (!forceRetry && book.coverPath != null) return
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
                statusMessage.value = when (count) {
                    0 -> str(R.string.msg_folder_linked_empty)
                    1 -> str(R.string.msg_folder_linked_single)
                    else -> str(R.string.msg_folder_linked_plural, count)
                }
            } catch (_: CancellationException) {
                statusMessage.value = str(R.string.msg_folder_import_cancelled)
            } catch (_: SecurityException) {
                statusMessage.value = str(R.string.msg_folder_storage_denied)
            } catch (e: Exception) {
                statusMessage.value = e.localizedMessage ?: str(R.string.msg_folder_scan_failed)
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
                statusMessage.value = if (count == 1) {
                    str(R.string.msg_library_synced_single)
                } else {
                    str(R.string.msg_library_synced_plural, count)
                }
            } catch (_: CancellationException) {
                statusMessage.value = str(R.string.msg_rescan_cancelled)
            } catch (e: Exception) {
                statusMessage.value = e.localizedMessage ?: str(R.string.msg_rescan_failed)
            } finally {
                isScanning.update { false }
            }
        }
    }

    fun unlinkFolder(treeUri: String) {
        viewModelScope.launch {
            repository.unlinkFolder(treeUri)
            statusMessage.value = str(R.string.msg_folder_unlinked)
        }
    }

    fun deleteBook(book: ComicBookEntity, deleteFromDevice: Boolean) {
        viewModelScope.launch {
            val ok = repository.deleteBook(book, deleteFromDevice)
            if (bookForSetup.value?.documentUri == book.documentUri) {
                bookForSetup.value = null
            }
            statusMessage.value = when {
                deleteFromDevice && ok -> str(R.string.msg_book_deleted_device, book.title)
                deleteFromDevice && !ok -> str(R.string.msg_book_delete_readonly)
                else -> str(R.string.msg_book_removed_library, book.title)
            }
        }
    }

    fun deleteSelectedBooks(books: List<ComicBookEntity>) {
        if (books.isEmpty()) return
        viewModelScope.launch {
            val result = repository.deleteBooks(books, deleteFromDevice = true)
            selectedBookUris.value = emptySet()
            if (bookForSetup.value?.documentUri in result.deletedUris) {
                bookForSetup.value = null
            }
            statusMessage.value = when {
                result.failedCount == 0 && result.deletedCount > 0 ->
                    if (result.deletedCount == 1) {
                        str(R.string.msg_deleted_books_single)
                    } else {
                        str(R.string.msg_deleted_books_plural, result.deletedCount)
                    }
                result.deletedCount > 0 && result.failedCount > 0 ->
                    str(R.string.msg_deleted_books_partial, result.deletedCount, result.failedCount)
                else ->
                    str(R.string.msg_deleted_books_failed)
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
                    statusMessage.value = str(R.string.msg_file_open_failed)
                }
            } catch (_: CancellationException) {
                statusMessage.value = str(R.string.msg_file_import_cancelled)
            } catch (e: Exception) {
                statusMessage.value = e.localizedMessage ?: str(R.string.msg_file_import_failed)
            } finally {
                isScanning.update { false }
            }
        }
    }

    fun updateBookSettings(
        documentUri: String,
        readingMode: ReadingMode,
        comicType: ComicType,
        scanPreset: ScanPreset,
        scanContrast: Float
    ) {
        val sanitizedContrast = ScanEnhancementUtils.sanitizeContrast(scanContrast)
        viewModelScope.launch {
            repository.updateBookReadingSettings(documentUri, readingMode, comicType, scanPreset, sanitizedContrast)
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

    fun setAutoUpdateEnabled(enabled: Boolean) {
        viewModelScope.launch { repository.setAutoUpdateEnabled(enabled) }
    }

    fun setAutoUpdateWifiOnly(wifiOnly: Boolean) {
        viewModelScope.launch { repository.setAutoUpdateWifiOnly(wifiOnly) }
    }

    fun setAppLanguage(language: AppLanguage) {
        AppLocaleManager.setLanguage(language)
        viewModelScope.launch { repository.setAppLanguage(language) }
    }

    fun saveComicVineApiKey(rawKey: String) {
        val ok = collectionRepository.saveComicVineApiKey(rawKey)
        statusMessage.value = if (ok) {
            str(R.string.msg_api_key_saved)
        } else {
            str(R.string.msg_api_key_invalid)
        }
    }

    fun clearComicVineApiKey() {
        collectionRepository.clearComicVineApiKey()
        statusMessage.value = str(R.string.msg_api_key_cleared)
    }

    fun updateCollectionComic(
        comic: CollectionComicEntity,
        title: String,
        issueNumber: String,
        publisher: String,
        seriesName: String,
        format: CollectionFormat,
        status: CollectionStatus,
        customCoverUrl: String?
    ) {
        viewModelScope.launch {
            collectionRepository.updateComic(
                comicId = comic.id,
                title = title,
                issueNumber = issueNumber,
                publisher = publisher,
                seriesName = seriesName,
                format = format,
                status = status,
                coverUrl = comic.coverUrl,
                customCoverUrl = customCoverUrl
            )
            statusMessage.value = str(R.string.msg_collection_updated)
        }
    }

    fun deleteCollectionComic(comicId: Long) {
        viewModelScope.launch {
            collectionRepository.deleteComic(comicId)
            statusMessage.value = str(R.string.msg_collection_deleted)
        }
    }

    private suspend fun maybeRunAutomaticUpdateCheck() {
        if (!appUpdater.isReleaseBuild()) return
        val prefs = repository.preferences.first()
        val nowMs = System.currentTimeMillis()
        val shouldCheck = AppUpdater.shouldRunAutomaticUpdateCheck(
            isDebugBuild = !appUpdater.isReleaseBuild(),
            autoUpdateEnabled = prefs.autoUpdateEnabled,
            autoUpdateWifiOnly = prefs.autoUpdateWifiOnly,
            isWifiConnected = appUpdater.isWifiConnected(),
            lastCheckAtMs = prefs.lastUpdateCheckAtMs,
            nowMs = nowMs
        )
        if (!shouldCheck) return
        if (updateCheckJob?.isActive == true) return

        updateCheckJob = viewModelScope.launch {
            val outcome = appUpdater.checkForUpdate(
                forceManual = false,
                skippedTag = prefs.skippedUpdateTag
            )
            when (outcome) {
                is UpdateCheckOutcome.UpdateAvailable -> {
                    repository.setLastUpdateCheckAtMs(System.currentTimeMillis())
                    _updateState.update {
                        it.copy(
                            availableRelease = outcome.release,
                            showAvailableDialog = true
                        )
                    }
                }
                is UpdateCheckOutcome.SkippedVersion,
                UpdateCheckOutcome.UpToDate -> {
                    repository.setLastUpdateCheckAtMs(System.currentTimeMillis())
                }
                UpdateCheckOutcome.DisabledInDebug,
                UpdateCheckOutcome.Error -> Unit
            }
        }
    }

    fun checkForUpdatesManually() {
        if (!appUpdater.isReleaseBuild()) {
            val msg = str(R.string.msg_update_debug_only, BuildConfig.VERSION_NAME)
            _updateState.update { it.copy(lastCheckMessage = msg) }
            statusMessage.value = msg
            return
        }
        val current = _updateState.value
        if (current.isDownloading) {
            _updateState.update { it.copy(showDownloadProgressDialog = true) }
            return
        }
        if (updateCheckJob?.isActive == true) return

        updateCheckJob = viewModelScope.launch {
            _updateState.update { it.copy(isChecking = true, lastCheckMessage = null) }
            try {
                val prefs = repository.preferences.first()
                val outcome = appUpdater.checkForUpdate(
                    forceManual = true,
                    skippedTag = prefs.skippedUpdateTag
                )
                when (outcome) {
                    is UpdateCheckOutcome.UpdateAvailable -> {
                        repository.setLastUpdateCheckAtMs(System.currentTimeMillis())
                        _updateState.update {
                            it.copy(
                                isChecking = false,
                                availableRelease = outcome.release,
                                showAvailableDialog = true,
                                lastCheckMessage = str(R.string.msg_update_available, outcome.release.tagName, BuildConfig.VERSION_NAME)
                            )
                        }
                    }
                    is UpdateCheckOutcome.SkippedVersion -> {
                        repository.setLastUpdateCheckAtMs(System.currentTimeMillis())
                        _updateState.update {
                            it.copy(
                                isChecking = false,
                                availableRelease = outcome.release,
                                showAvailableDialog = true,
                                lastCheckMessage = str(R.string.msg_update_available, outcome.release.tagName, BuildConfig.VERSION_NAME)
                            )
                        }
                    }
                    UpdateCheckOutcome.UpToDate -> {
                        repository.setLastUpdateCheckAtMs(System.currentTimeMillis())
                        val msg = str(R.string.msg_update_up_to_date, BuildConfig.VERSION_NAME)
                        _updateState.update { it.copy(isChecking = false, lastCheckMessage = msg) }
                        statusMessage.value = msg
                    }
                    UpdateCheckOutcome.DisabledInDebug -> {
                        val msg = str(R.string.msg_update_debug_only, BuildConfig.VERSION_NAME)
                        _updateState.update { it.copy(isChecking = false, lastCheckMessage = msg) }
                        statusMessage.value = msg
                    }
                    UpdateCheckOutcome.Error -> {
                        val msg = str(R.string.msg_update_check_failed, BuildConfig.VERSION_NAME)
                        _updateState.update { it.copy(isChecking = false, lastCheckMessage = msg) }
                        statusMessage.value = msg
                    }
                }
            } catch (e: CancellationException) {
                _updateState.update { it.copy(isChecking = false) }
                throw e
            }
        }
    }

    fun startUpdateDownloadAndInstall() {
        val state = _updateState.value
        val release = state.availableRelease ?: return
        if (!appUpdater.isReleaseBuild()) return

        _updateState.update { it.copy(showAvailableDialog = false) }

        if (apkDownloadJob?.isActive == true && state.downloadingVersionTag == release.tagName) {
            _updateState.update { it.copy(showDownloadProgressDialog = true) }
            return
        }

        val existingApk = appUpdater.getDownloadedApkIfReady(release)
        if (existingApk != null) {
            requestInstallForApk(existingApk, release.tagName)
            return
        }

        apkDownloadJob?.cancel()
        apkDownloadJob = viewModelScope.launch {
            _updateState.update {
                it.copy(
                    isDownloading = true,
                    showDownloadProgressDialog = true,
                    downloadingVersionTag = release.tagName,
                    downloadProgress = 0f,
                    downloadedBytes = 0L,
                    totalBytes = release.apkSizeBytes
                )
            }
            val result = appUpdater.downloadApk(release) { fraction, downloaded, total ->
                _updateState.update {
                    it.copy(
                        downloadProgress = fraction,
                        downloadedBytes = downloaded,
                        totalBytes = total
                    )
                }
            }
            result.fold(
                onSuccess = { apkFile ->
                    _updateState.update {
                        it.copy(
                            isDownloading = false,
                            showDownloadProgressDialog = false,
                            downloadingVersionTag = null
                        )
                    }
                    requestInstallForApk(apkFile, release.tagName)
                },
                onFailure = {
                    _updateState.update {
                        it.copy(
                            isDownloading = false,
                            showDownloadProgressDialog = false,
                            downloadingVersionTag = null
                        )
                    }
                    statusMessage.value = str(R.string.msg_update_download_failed)
                }
            )
        }
    }

    private fun requestInstallForApk(apkFile: File, versionTag: String) {
        if (!apkFile.exists() || apkFile.length() <= 0L) return
        if (appUpdater.canInstallPackages()) {
            _updateState.update {
                it.copy(
                    readyApkPath = apkFile.absolutePath,
                    readyVersionTag = versionTag,
                    pendingInstallerLaunch = true,
                    showUnknownSourcesPermissionDialog = false
                )
            }
        } else {
            _updateState.update {
                it.copy(
                    readyApkPath = apkFile.absolutePath,
                    readyVersionTag = versionTag,
                    pendingInstallerLaunch = false,
                    showUnknownSourcesPermissionDialog = true
                )
            }
        }
    }

    fun installDownloadedUpdateIfReady() {
        val path = _updateState.value.readyApkPath ?: return
        val tag = _updateState.value.readyVersionTag ?: ""
        requestInstallForApk(File(path), tag)
    }

    fun onAppResumedForUpdateInstall() {
        val state = _updateState.value
        val path = state.readyApkPath ?: return
        if (state.showUnknownSourcesPermissionDialog && appUpdater.canInstallPackages()) {
            requestInstallForApk(File(path), state.readyVersionTag ?: "")
        }
    }

    fun consumePendingInstallerLaunch() {
        _updateState.update { it.copy(pendingInstallerLaunch = false) }
    }

    fun dismissUnknownSourcesPermissionDialog() {
        _updateState.update { it.copy(showUnknownSourcesPermissionDialog = false) }
    }

    fun hideDownloadProgressDialog() {
        _updateState.update { it.copy(showDownloadProgressDialog = false) }
    }

    fun showDownloadProgressDialog() {
        if (_updateState.value.isDownloading) {
            _updateState.update { it.copy(showDownloadProgressDialog = true) }
        }
    }

    fun cancelUpdateDownload() {
        apkDownloadJob?.cancel()
        apkDownloadJob = null
        _updateState.update {
            it.copy(
                isDownloading = false,
                showDownloadProgressDialog = false,
                downloadingVersionTag = null,
                downloadProgress = null,
                downloadedBytes = 0L,
                totalBytes = 0L
            )
        }
    }

    fun dismissUpdateDialogLater() {
        _updateState.update { it.copy(showAvailableDialog = false) }
    }

    fun skipCurrentUpdateVersion() {
        val tag = _updateState.value.availableRelease?.tagName.orEmpty()
        _updateState.update {
            it.copy(
                showAvailableDialog = false,
                availableRelease = null
            )
        }
        if (tag.isNotBlank()) {
            viewModelScope.launch { repository.setSkippedUpdateTag(tag) }
        }
    }

    fun openLinkSeriesDialog(series: LibraryDisplayItem.SeriesFolderItem) {
        viewModelScope.launch(Dispatchers.IO) {
            val guides = collectionDao.getAllGuidesOnce()
            if (guides.isEmpty()) {
                statusMessage.value = str(R.string.msg_no_guides_created)
            } else {
                _linkUiState.update {
                    it.copy(
                        linkingSeries = series,
                        showPickGuideForSeries = true,
                        availableGuides = guides,
                        showSeriesMatchingPreview = false,
                        seriesMatchProposals = emptyList(),
                        seriesMatchBooks = series.books
                    )
                }
            }
        }
    }

    fun onSelectGuideForSeriesMatch(guide: com.example.data.local.ReadingGuideEntity) {
        val series = _linkUiState.value.linkingSeries ?: return
        viewModelScope.launch(Dispatchers.IO) {
            val steps = collectionDao.getStepsForGuideOnce(guide.id)
            val existingLinks = collectionDao.getAllComicLinksOnce()
            val comicsById = collectionDao.getAllComicsOnce().associateBy { it.id }
            val proposals = com.example.data.archive.ComicMatchingUtils.matchGuideStepsToLocalBooks(
                guide = guide,
                steps = steps,
                localBooksInSeries = series.books,
                existingLinks = existingLinks,
                comicsById = comicsById
            )
            _linkUiState.update {
                it.copy(
                    showPickGuideForSeries = false,
                    showSeriesMatchingPreview = true,
                    seriesMatchProposals = proposals,
                    seriesMatchBooks = series.books
                )
            }
        }
    }

    fun confirmSeriesGuideLinks(matchesByIssueId: Map<String, String>) {
        val proposals = _linkUiState.value.seriesMatchProposals
        val matchesByStepId = HashMap<Long, String>()
        for (proposal in proposals) {
            val stepId = proposal.guideStepId ?: continue
            val docUri = matchesByIssueId[proposal.remoteIssue.externalIssueId] ?: continue
            matchesByStepId[stepId] = docUri
        }
        _linkUiState.update {
            it.copy(
                linkingSeries = null,
                showPickGuideForSeries = false,
                showSeriesMatchingPreview = false,
                seriesMatchProposals = emptyList(),
                seriesMatchBooks = emptyList()
            )
        }
        viewModelScope.launch(Dispatchers.IO) {
            val count = collectionRepository.linkBatchStepsToBooks(matchesByStepId)
            statusMessage.value = if (count == 1) {
                str(R.string.msg_linked_issues_single)
            } else {
                str(R.string.msg_linked_issues_plural, count)
            }
        }
    }

    fun dismissSeriesLinkDialogs() {
        _linkUiState.update {
            it.copy(
                linkingSeries = null,
                showPickGuideForSeries = false,
                showSeriesMatchingPreview = false,
                seriesMatchProposals = emptyList(),
                seriesMatchBooks = emptyList()
            )
        }
    }

    fun openLinkSingleBookDialog(book: ComicBookEntity) {
        viewModelScope.launch(Dispatchers.IO) {
            val guides = collectionDao.getAllGuidesOnce()
            _linkUiState.update {
                it.copy(
                    linkingSingleBook = book,
                    availableGuides = guides,
                    selectedGuideIdForSingleBook = null,
                    stepsForSelectedGuide = emptyList()
                )
            }
        }
    }

    fun onSelectGuideForSingleBook(guideId: Long) {
        if (guideId <= 0L) {
            _linkUiState.update {
                it.copy(selectedGuideIdForSingleBook = null, stepsForSelectedGuide = emptyList())
            }
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            val steps = collectionDao.getStepsForGuideOnce(guideId)
            _linkUiState.update {
                it.copy(
                    selectedGuideIdForSingleBook = guideId,
                    stepsForSelectedGuide = steps
                )
            }
        }
    }

    fun confirmSingleBookLink(guideId: Long, stepId: Long) {
        val book = _linkUiState.value.linkingSingleBook ?: return
        _linkUiState.update {
            it.copy(
                linkingSingleBook = null,
                selectedGuideIdForSingleBook = null,
                stepsForSelectedGuide = emptyList()
            )
        }
        viewModelScope.launch(Dispatchers.IO) {
            collectionRepository.linkBookToStep(
                documentUri = book.documentUri,
                guideId = guideId,
                stepId = stepId
            )
            statusMessage.value = str(R.string.msg_comic_linked)
        }
    }

    fun dismissSingleBookLinkDialog() {
        _linkUiState.update {
            it.copy(
                linkingSingleBook = null,
                selectedGuideIdForSingleBook = null,
                stepsForSelectedGuide = emptyList()
            )
        }
    }

    fun buildApkInstallIntent(apkPath: String) = appUpdater.createInstallIntent(File(apkPath))

    fun buildUnknownSourcesSettingsIntent() = appUpdater.createUnknownSourcesSettingsIntent()
}
