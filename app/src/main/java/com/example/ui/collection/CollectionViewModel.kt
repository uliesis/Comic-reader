package com.example.ui.collection

import android.app.Application
import androidx.annotation.StringRes
import androidx.compose.runtime.Immutable
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.R
import com.example.data.archive.NaturalOrderComparator
import com.example.data.local.CollectionComicEntity
import com.example.data.local.ReadingGuideEntity
import com.example.data.local.ReadingGuideStepEntity
import com.example.data.repository.CollectionRepository
import com.example.model.CollectionFormat
import com.example.model.CollectionReadFilter
import com.example.model.CollectionReadingFilter
import com.example.model.CollectionStatus
import com.example.model.IssueNumberUtils
import com.example.ui.i18n.AppLocaleManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

@Immutable
data class CollectionGuideNode(
    val groupKey: String,
    val guideId: Long?,
    val groupName: String,
    val publisher: String,
    val isReadingGuide: Boolean,
    val comics: List<CollectionComicEntity>,
    val totalCount: Int,
    val readCount: Int,
    val isExpanded: Boolean
)

@Immutable
data class CollectionPublisherNode(
    val publisherKey: String,
    val publisherName: String,
    val guideNodes: List<CollectionGuideNode>,
    val totalComicsCount: Int,
    val isExpanded: Boolean,
    val isNoPublisher: Boolean = false
)

@Immutable
data class CollectionUiState(
    val publisherTree: List<CollectionPublisherNode> = emptyList(),
    val readFilter: CollectionReadFilter = CollectionReadFilter.HIDE_READ,
    val readingFilter: CollectionReadingFilter = CollectionReadingFilter.ALL,
    val searchQuery: String = "",
    val totalComicsCount: Int = 0,
    val readComicsCount: Int = 0,
    val overallProgressFraction: Float = if (totalComicsCount > 0) {
        (readComicsCount.toFloat() / totalComicsCount.toFloat()).coerceIn(0f, 1f)
    } else 0f,
    val overallProgressPercent: Int = (overallProgressFraction * 100f).roundToInt().coerceIn(0, 100),
    val editingComic: CollectionComicEntity? = null,
    val showAddComicDialog: Boolean = false,
    val statusMessage: String? = null
)

class CollectionViewModel(
    application: Application,
    private val repository: CollectionRepository
) : AndroidViewModel(application) {

    constructor(application: Application) : this(application, CollectionRepository(application))

    private fun str(@StringRes resId: Int, vararg args: Any): String =
        AppLocaleManager.getString(getApplication(), resId, *args)

    private val readFilter = MutableStateFlow(CollectionReadFilter.HIDE_READ)
    private val readingFilter = MutableStateFlow(CollectionReadingFilter.ALL)
    private val searchQuery = MutableStateFlow("")
    // All publishers and reading guides start collapsed by default
    private val expandedPublisherKeys = MutableStateFlow<Set<String>>(emptySet())
    private val expandedGroupKeys = MutableStateFlow<Set<String>>(emptySet())
    private val editingComicId = MutableStateFlow<Long?>(null)
    private val showAddComicDialog = MutableStateFlow(false)
    private val statusMessage = MutableStateFlow<String?>(null)

    private data class CollectionFilterControls(
        val readFilter: CollectionReadFilter,
        val readingFilter: CollectionReadingFilter,
        val query: String,
        val expandedPublishers: Set<String>,
        val expandedGroups: Set<String>
    )

    private data class CollectionDialogControls(
        val editingId: Long?,
        val showAdd: Boolean,
        val message: String?
    )

    private val filterControlsFlow = combine(
        readFilter,
        readingFilter,
        searchQuery,
        expandedPublisherKeys,
        expandedGroupKeys
    ) { rf, readingF, q, expPubs, expGroups ->
        CollectionFilterControls(
            readFilter = rf,
            readingFilter = readingF,
            query = q,
            expandedPublishers = expPubs,
            expandedGroups = expGroups
        )
    }

    private val dialogControlsFlow = combine(
        editingComicId,
        showAddComicDialog,
        statusMessage
    ) { editId, add, msg ->
        CollectionDialogControls(editId, add, msg)
    }

    private val catalogDataFlow = combine(
        repository.allComics,
        repository.allGuides,
        repository.allGuideSteps
    ) { comics, guides, steps ->
        Triple(comics, guides, steps)
    }

    val uiState: StateFlow<CollectionUiState> = combine(
        catalogDataFlow,
        filterControlsFlow,
        dialogControlsFlow
    ) { (comics, guides, steps), filters, dialogs ->
        val readCount = comics.count { it.statusEnum() == CollectionStatus.LEIDO }
        val tree = buildCollectionTree(
            comics = comics,
            guides = guides,
            steps = steps,
            readFilter = filters.readFilter,
            readingFilter = filters.readingFilter,
            query = filters.query,
            expandedPublisherKeys = filters.expandedPublishers,
            expandedGroupKeys = filters.expandedGroups
        )
        val editing = dialogs.editingId?.let { id -> comics.firstOrNull { it.id == id } }
        val progressFraction = if (comics.isNotEmpty()) {
            (readCount.toFloat() / comics.size.toFloat()).coerceIn(0f, 1f)
        } else 0f
        val progressPercent = (progressFraction * 100f).roundToInt().coerceIn(0, 100)
        CollectionUiState(
            publisherTree = tree,
            readFilter = filters.readFilter,
            readingFilter = filters.readingFilter,
            searchQuery = filters.query,
            totalComicsCount = comics.size,
            readComicsCount = readCount,
            overallProgressFraction = progressFraction,
            overallProgressPercent = progressPercent,
            editingComic = editing,
            showAddComicDialog = dialogs.showAdd,
            statusMessage = dialogs.message
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = CollectionUiState()
    )

    fun setReadFilter(filter: CollectionReadFilter) {
        readFilter.value = filter
        readingFilter.value = CollectionReadingFilter.ALL
    }

    fun setReadingFilter(filter: CollectionReadingFilter) {
        readingFilter.value = filter
        if (filter == CollectionReadingFilter.ONLY_READING && readFilter.value == CollectionReadFilter.ONLY_READ) {
            readFilter.value = CollectionReadFilter.HIDE_READ
        }
    }

    fun onSearchQueryChange(query: String) {
        searchQuery.value = query
    }

    fun togglePublisherExpanded(publisherKey: String) {
        expandedPublisherKeys.update { current ->
            if (publisherKey in current) current - publisherKey else current + publisherKey
        }
    }

    fun toggleGroupExpanded(groupKey: String) {
        expandedGroupKeys.update { current ->
            if (groupKey in current) current - groupKey else current + groupKey
        }
    }

    fun expandAll() {
        val tree = uiState.value.publisherTree
        expandedPublisherKeys.value = tree.mapTo(LinkedHashSet()) { it.publisherKey }
        expandedGroupKeys.value = tree.flatMap { it.guideNodes }.mapTo(LinkedHashSet()) { it.groupKey }
    }

    fun collapseAll() {
        expandedPublisherKeys.value = emptySet()
        expandedGroupKeys.value = emptySet()
    }

    fun openComicEditor(comic: CollectionComicEntity) {
        editingComicId.value = comic.id
    }

    fun closeComicEditor() {
        editingComicId.value = null
    }

    fun openAddComicDialog() {
        showAddComicDialog.value = true
    }

    fun closeAddComicDialog() {
        showAddComicDialog.value = false
    }

    fun addManualComic(
        title: String,
        issueNumber: String,
        publisher: String,
        seriesName: String,
        format: CollectionFormat,
        status: CollectionStatus,
        customCoverUrl: String?
    ) {
        viewModelScope.launch {
            repository.addManualComic(
                title = title,
                issueNumber = issueNumber,
                publisher = publisher,
                seriesName = seriesName,
                format = format,
                status = status,
                customCoverUrl = customCoverUrl
            )
            showAddComicDialog.value = false
            statusMessage.value = str(R.string.msg_collection_added)
        }
    }

    fun updateComic(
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
            repository.updateComic(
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
            editingComicId.value = null
            statusMessage.value = str(R.string.msg_collection_saved)
        }
    }

    fun deleteComic(comicId: Long) {
        viewModelScope.launch {
            repository.deleteComic(comicId)
            editingComicId.value = null
            statusMessage.value = str(R.string.msg_collection_deleted)
        }
    }

    fun clearStatusMessage() {
        statusMessage.value = null
    }

    companion object {
        private const val NO_PUBLISHER_KEY = "__no_publisher__"

        private data class PublisherAccumulator(
            var displayName: String,
            val isNoPublisher: Boolean = false,
            val guideNodes: MutableList<CollectionGuideNode> = mutableListOf()
        )

        private fun matchesStatusFilters(
            comic: CollectionComicEntity,
            readFilter: CollectionReadFilter,
            readingFilter: CollectionReadingFilter
        ): Boolean {
            val status = comic.statusEnum()
            val matchesRead = when (readFilter) {
                CollectionReadFilter.HIDE_READ -> status != CollectionStatus.LEIDO
                CollectionReadFilter.ONLY_READ -> status == CollectionStatus.LEIDO
                CollectionReadFilter.ALL -> true
                CollectionReadFilter.ONLY_READING -> status == CollectionStatus.LEYENDO
            }
            val matchesReading = when (readingFilter) {
                CollectionReadingFilter.ALL -> true
                CollectionReadingFilter.ONLY_READING -> status == CollectionStatus.LEYENDO
            }
            return matchesRead && matchesReading
        }

        private fun matchesQuery(comic: CollectionComicEntity, cleanQuery: String): Boolean {
            if (cleanQuery.isEmpty()) return true
            return comic.title.contains(cleanQuery, ignoreCase = true) ||
                comic.seriesName.contains(cleanQuery, ignoreCase = true) ||
                comic.publisher.contains(cleanQuery, ignoreCase = true) ||
                comic.issueNumber.contains(cleanQuery, ignoreCase = true)
        }

        fun buildCollectionTree(
            comics: List<CollectionComicEntity>,
            guides: List<ReadingGuideEntity> = emptyList(),
            steps: List<ReadingGuideStepEntity> = emptyList(),
            readFilter: CollectionReadFilter,
            readingFilter: CollectionReadingFilter = CollectionReadingFilter.ALL,
            query: String = "",
            expandedPublisherKeys: Set<String> = emptySet(),
            expandedGroupKeys: Set<String> = emptySet()
        ): List<CollectionPublisherNode> {
            if (comics.isEmpty()) return emptyList()

            val cleanQuery = query.trim()
            val comicsById = comics.associateBy { it.id }
            val allLinkedComicIds = steps.mapNotNullTo(HashSet()) { it.linkedComicId }
            val stepsByGuide = steps.groupBy { it.guideId }
            val byPublisher = LinkedHashMap<String, PublisherAccumulator>()

            fun getPublisherAccumulator(rawPublisher: String): Pair<String, PublisherAccumulator> {
                val trimmed = rawPublisher.trim()
                val isMissing = trimmed.isBlank()
                val display = if (isMissing) "No publisher" else trimmed
                val key = if (isMissing) NO_PUBLISHER_KEY else trimmed.lowercase()
                val acc = byPublisher.getOrPut(key) {
                    PublisherAccumulator(displayName = display, isNoPublisher = isMissing)
                }
                return key to acc
            }

            // 1. Group guide-linked comics under Editorial -> Reading Guide -> reading order
            for (guide in guides) {
                val guideSteps = (stepsByGuide[guide.id] ?: emptyList())
                    .sortedWith(compareBy<ReadingGuideStepEntity> { it.sortOrder }.thenBy { it.id })
                if (guideSteps.isEmpty()) continue

                val guideMatchesQuery = cleanQuery.isNotEmpty() && (
                    guide.name.contains(cleanQuery, ignoreCase = true) ||
                        guide.publisher.contains(cleanQuery, ignoreCase = true) ||
                        guide.seriesName.contains(cleanQuery, ignoreCase = true)
                    )

                val seenComicIds = HashSet<Long>()
                val guideComics = ArrayList<Pair<Int, CollectionComicEntity>>()
                for (step in guideSteps) {
                    val comicId = step.linkedComicId ?: continue
                    if (!seenComicIds.add(comicId)) continue
                    val comic = comicsById[comicId] ?: continue
                    if (!matchesStatusFilters(comic, readFilter, readingFilter)) continue
                    if (!guideMatchesQuery && !matchesQuery(comic, cleanQuery)) continue
                    guideComics.add(step.sortOrder to comic)
                }

                if (guideComics.isEmpty()) continue

                val orderedComics = guideComics
                    .sortedWith { (orderA, comicA), (orderB, comicB) ->
                        val orderCmp = orderA.compareTo(orderB)
                        if (orderCmp != 0) orderCmp
                        else IssueNumberUtils.compareIssues(
                            numA = comicA.issueNumber,
                            dateA = comicA.releaseDate,
                            titleA = comicA.title,
                            numB = comicB.issueNumber,
                            dateB = comicB.releaseDate,
                            titleB = comicB.title
                        )
                    }
                    .map { it.second }

                val rawPub = guide.publisher.trim().ifBlank { orderedComics.first().publisher.trim() }
                val (pubKey, pubAcc) = getPublisherAccumulator(rawPub)
                val groupKey = "guide:${guide.id}|$pubKey"
                pubAcc.guideNodes.add(
                    CollectionGuideNode(
                        groupKey = groupKey,
                        guideId = guide.id,
                        groupName = guide.name,
                        publisher = pubAcc.displayName,
                        isReadingGuide = true,
                        comics = orderedComics,
                        totalCount = orderedComics.size,
                        readCount = orderedComics.count { it.statusEnum() == CollectionStatus.LEIDO },
                        isExpanded = groupKey in expandedGroupKeys
                    )
                )
            }

            // 2. Fallback for comics in Collection not linked to any reading guide
            val unlinkedFiltered = comics.filter { comic ->
                comic.id !in allLinkedComicIds &&
                    matchesStatusFilters(comic, readFilter, readingFilter) &&
                    matchesQuery(comic, cleanQuery)
            }

            if (unlinkedFiltered.isNotEmpty()) {
                val unlinkedBuckets = LinkedHashMap<String, MutableList<CollectionComicEntity>>()
                val unlinkedDisplayNames = HashMap<String, Pair<String, String>>()
                for (comic in unlinkedFiltered) {
                    val pubRaw = comic.publisher.trim()
                    val pubKeyPart = if (pubRaw.isBlank()) NO_PUBLISHER_KEY else pubRaw.lowercase()
                    val seriesDisplay = comic.seriesName.trim().ifBlank { comic.title }
                    val bucketKey = "$pubKeyPart|${seriesDisplay.lowercase()}"
                    unlinkedBuckets.getOrPut(bucketKey) { mutableListOf() }.add(comic)
                    unlinkedDisplayNames.putIfAbsent(bucketKey, pubRaw to seriesDisplay)
                }

                for ((bucketKey, bucketComics) in unlinkedBuckets) {
                    val (rawPub, seriesDisplay) = unlinkedDisplayNames.getValue(bucketKey)
                    val (pubKey, pubAcc) = getPublisherAccumulator(rawPub)
                    val sortedComics = bucketComics.sortedWith { a, b ->
                        IssueNumberUtils.compareIssues(
                            numA = a.issueNumber,
                            dateA = a.releaseDate,
                            titleA = a.title,
                            numB = b.issueNumber,
                            dateB = b.releaseDate,
                            titleB = b.title
                        )
                    }
                    val groupKey = "series:$pubKey|${seriesDisplay.lowercase()}"
                    pubAcc.guideNodes.add(
                        CollectionGuideNode(
                            groupKey = groupKey,
                            guideId = null,
                            groupName = seriesDisplay,
                            publisher = pubAcc.displayName,
                            isReadingGuide = false,
                            comics = sortedComics,
                            totalCount = sortedComics.size,
                            readCount = sortedComics.count { it.statusEnum() == CollectionStatus.LEIDO },
                            isExpanded = groupKey in expandedGroupKeys
                        )
                    )
                }
            }

            if (byPublisher.isEmpty()) return emptyList()

            return byPublisher.entries
                .sortedWith { a, b -> NaturalOrderComparator.compare(a.value.displayName, b.value.displayName) }
                .map { (pubKey, acc) ->
                    val sortedGuides = acc.guideNodes.sortedWith { a, b ->
                        NaturalOrderComparator.compare(a.groupName, b.groupName)
                    }
                    CollectionPublisherNode(
                        publisherKey = pubKey,
                        publisherName = acc.displayName,
                        guideNodes = sortedGuides,
                        totalComicsCount = sortedGuides.sumOf { it.totalCount },
                        isExpanded = pubKey in expandedPublisherKeys,
                        isNoPublisher = acc.isNoPublisher
                    )
                }
        }
    }
}
