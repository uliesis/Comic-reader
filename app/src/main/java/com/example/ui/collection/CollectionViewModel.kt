package com.example.ui.collection

import android.app.Application
import androidx.compose.runtime.Immutable
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.archive.NaturalOrderComparator
import com.example.data.local.CollectionComicEntity
import com.example.data.repository.CollectionRepository
import com.example.model.CollectionFormat
import com.example.model.CollectionReadFilter
import com.example.model.CollectionStatus
import com.example.model.IssueNumberUtils
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

@Immutable
data class CollectionSeriesNode(
    val seriesName: String,
    val publisher: String,
    val comics: List<CollectionComicEntity>,
    val totalCount: Int,
    val readCount: Int
)

@Immutable
data class CollectionPublisherNode(
    val publisherName: String,
    val seriesNodes: List<CollectionSeriesNode>,
    val totalComicsCount: Int
)

@Immutable
data class CollectionUiState(
    val publisherTree: List<CollectionPublisherNode> = emptyList(),
    val readFilter: CollectionReadFilter = CollectionReadFilter.HIDE_READ,
    val searchQuery: String = "",
    val totalComicsCount: Int = 0,
    val readComicsCount: Int = 0,
    val editingComic: CollectionComicEntity? = null,
    val showAddComicDialog: Boolean = false,
    val statusMessage: String? = null
)

class CollectionViewModel(
    application: Application,
    private val repository: CollectionRepository
) : AndroidViewModel(application) {

    constructor(application: Application) : this(application, CollectionRepository(application))

    private val readFilter = MutableStateFlow(CollectionReadFilter.HIDE_READ)
    private val searchQuery = MutableStateFlow("")
    private val editingComicId = MutableStateFlow<Long?>(null)
    private val showAddComicDialog = MutableStateFlow(false)
    private val statusMessage = MutableStateFlow<String?>(null)

    private data class CollectionControls(
        val filter: CollectionReadFilter,
        val query: String,
        val editingId: Long?,
        val showAdd: Boolean,
        val message: String?
    )

    private val controlsFlow = combine(
        readFilter,
        searchQuery,
        editingComicId,
        showAddComicDialog,
        statusMessage
    ) { f, q, editId, add, msg ->
        CollectionControls(f, q, editId, add, msg)
    }

    val uiState: StateFlow<CollectionUiState> = combine(
        repository.allComics,
        controlsFlow
    ) { comics, controls ->
        val readCount = comics.count { it.statusEnum() == CollectionStatus.LEIDO }
        val tree = buildCollectionTree(
            comics = comics,
            readFilter = controls.filter,
            query = controls.query
        )
        val editing = controls.editingId?.let { id -> comics.firstOrNull { it.id == id } }
        CollectionUiState(
            publisherTree = tree,
            readFilter = controls.filter,
            searchQuery = controls.query,
            totalComicsCount = comics.size,
            readComicsCount = readCount,
            editingComic = editing,
            showAddComicDialog = controls.showAdd,
            statusMessage = controls.message
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = CollectionUiState()
    )

    fun setReadFilter(filter: CollectionReadFilter) {
        readFilter.value = filter
    }

    fun onSearchQueryChange(query: String) {
        searchQuery.value = query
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
            statusMessage.value = "Cómic añadido a la colección"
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
            statusMessage.value = "Cambios guardados"
        }
    }

    fun deleteComic(comicId: Long) {
        viewModelScope.launch {
            repository.deleteComic(comicId)
            editingComicId.value = null
            statusMessage.value = "Cómic eliminado de la colección"
        }
    }

    fun clearStatusMessage() {
        statusMessage.value = null
    }

    companion object {
        fun buildCollectionTree(
            comics: List<CollectionComicEntity>,
            readFilter: CollectionReadFilter,
            query: String
        ): List<CollectionPublisherNode> {
            val cleanQuery = query.trim()
            val filtered = comics.filter { comic ->
                val status = comic.statusEnum()
                val matchesRead = when (readFilter) {
                    CollectionReadFilter.HIDE_READ -> status != CollectionStatus.LEIDO
                    CollectionReadFilter.ONLY_READ -> status == CollectionStatus.LEIDO
                    CollectionReadFilter.ALL -> true
                }
                val matchesQuery = cleanQuery.isEmpty() ||
                    comic.title.contains(cleanQuery, ignoreCase = true) ||
                    comic.seriesName.contains(cleanQuery, ignoreCase = true) ||
                    comic.publisher.contains(cleanQuery, ignoreCase = true) ||
                    comic.issueNumber.contains(cleanQuery, ignoreCase = true)
                matchesRead && matchesQuery
            }

            if (filtered.isEmpty()) return emptyList()

            val byPublisher = LinkedHashMap<String, MutableList<CollectionComicEntity>>()
            for (comic in filtered) {
                val pub = comic.publisher.trim().ifBlank { "Sin editorial" }
                val canonicalKey = pub.lowercase()
                val bucket = byPublisher.entries.firstOrNull { it.key.lowercase() == canonicalKey }?.value
                if (bucket != null) {
                    bucket.add(comic)
                } else {
                    byPublisher[pub] = mutableListOf(comic)
                }
            }

            return byPublisher.entries
                .sortedWith { a, b -> NaturalOrderComparator.compare(a.key, b.key) }
                .map { (publisherName, pubComics) ->
                    val bySeries = LinkedHashMap<String, MutableList<CollectionComicEntity>>()
                    for (comic in pubComics) {
                        val seriesLabel = comic.seriesName.trim().ifBlank { comic.title }
                        val existingBucket = bySeries.entries
                            .firstOrNull { it.key.equals(seriesLabel, ignoreCase = true) }
                            ?.value
                        if (existingBucket != null) {
                            existingBucket.add(comic)
                        } else {
                            bySeries[seriesLabel] = mutableListOf(comic)
                        }
                    }

                    val seriesNodes = bySeries.entries
                        .sortedWith { a, b -> NaturalOrderComparator.compare(a.key, b.key) }
                        .map { (seriesLabel, seriesComics) ->
                            val sortedComics = seriesComics.sortedWith { a, b ->
                                IssueNumberUtils.compareIssues(
                                    numA = a.issueNumber,
                                    dateA = a.releaseDate,
                                    titleA = a.title,
                                    numB = b.issueNumber,
                                    dateB = b.releaseDate,
                                    titleB = b.title
                                )
                            }
                            CollectionSeriesNode(
                                seriesName = seriesLabel,
                                publisher = publisherName,
                                comics = sortedComics,
                                totalCount = sortedComics.size,
                                readCount = sortedComics.count { it.statusEnum() == CollectionStatus.LEIDO }
                            )
                        }

                    CollectionPublisherNode(
                        publisherName = publisherName,
                        seriesNodes = seriesNodes,
                        totalComicsCount = pubComics.size
                    )
                }
        }
    }
}
