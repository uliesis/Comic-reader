package com.example.ui.guides

import android.app.Application
import androidx.compose.runtime.Immutable
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.archive.NaturalOrderComparator
import com.example.data.local.CollectionComicEntity
import com.example.data.local.ReadingGuideEntity
import com.example.data.local.ReadingGuideStepEntity
import com.example.data.repository.CollectionRepository
import com.example.model.CollectionFormat
import com.example.model.CollectionStatus
import com.example.model.GuideStepsFilter
import com.example.model.GuideVisibilityFilter
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

@Immutable
data class ReadingGuideNode(
    val guide: ReadingGuideEntity,
    val allSteps: List<ReadingGuideStepEntity>,
    val visibleSteps: List<ReadingGuideStepEntity>,
    val totalSteps: Int,
    val readStepsCount: Int,
    val isCompleted: Boolean,
    val isExpanded: Boolean,
    val showingReadStepsForGuide: Boolean
)

@Immutable
data class ReadingGuidePublisherNode(
    val publisherName: String,
    val guides: List<ReadingGuideNode>
)

@Immutable
data class ReadingGuidesUiState(
    val publisherTree: List<ReadingGuidePublisherNode> = emptyList(),
    val guideFilter: GuideVisibilityFilter = GuideVisibilityFilter.UNREAD_ONLY,
    val stepsFilter: GuideStepsFilter = GuideStepsFilter.UNREAD,
    val totalGuidesCount: Int = 0,
    val completedGuidesCount: Int = 0,
    val collectionComics: List<CollectionComicEntity> = emptyList(),
    val editingComic: CollectionComicEntity? = null,
    val showCreateGuideDialog: Boolean = false,
    val addStepForGuide: ReadingGuideEntity? = null,
    val statusMessage: String? = null
)

class ReadingGuidesViewModel(
    application: Application,
    private val repository: CollectionRepository
) : AndroidViewModel(application) {

    constructor(application: Application) : this(application, CollectionRepository(application))

    private val guideFilter = MutableStateFlow(GuideVisibilityFilter.UNREAD_ONLY)
    private val stepsFilter = MutableStateFlow(GuideStepsFilter.UNREAD)
    // Guides are collapsed by default
    private val expandedGuideIds = MutableStateFlow<Set<Long>>(emptySet())
    private val guidesShowingReadSteps = MutableStateFlow<Set<Long>>(emptySet())
    private val editingComicId = MutableStateFlow<Long?>(null)
    private val showCreateGuideDialog = MutableStateFlow(false)
    private val addStepGuideId = MutableStateFlow<Long?>(null)
    private val statusMessage = MutableStateFlow<String?>(null)

    private data class GuideControls(
        val guideFilter: GuideVisibilityFilter,
        val stepsFilter: GuideStepsFilter,
        val expandedIds: Set<Long>,
        val perGuideShowRead: Set<Long>,
        val editingComicId: Long?,
        val showCreateGuide: Boolean,
        val addStepGuideId: Long?,
        val message: String?
    )

    private val filterControlsFlow = combine(
        guideFilter,
        stepsFilter,
        expandedGuideIds,
        guidesShowingReadSteps
    ) { gf, sf, exp, showRead ->
        GuideControls(
            guideFilter = gf,
            stepsFilter = sf,
            expandedIds = exp,
            perGuideShowRead = showRead,
            editingComicId = null,
            showCreateGuide = false,
            addStepGuideId = null,
            message = null
        )
    }

    private val dialogControlsFlow = combine(
        editingComicId,
        showCreateGuideDialog,
        addStepGuideId,
        statusMessage
    ) { editId, showCreate, addGuideId, msg ->
        listOf(editId, showCreate, addGuideId, msg)
    }

    val uiState: StateFlow<ReadingGuidesUiState> = combine(
        repository.allGuides,
        repository.allGuideSteps,
        repository.allComics,
        filterControlsFlow,
        dialogControlsFlow
    ) { guides, steps, comics, controls, dialogs ->
        val editId = dialogs[0] as Long?
        val showCreate = dialogs[1] as Boolean
        val addGuideId = dialogs[2] as Long?
        val msg = dialogs[3] as String?

        val treeResult = buildGuidesTree(
            guides = guides,
            steps = steps,
            guideFilter = controls.guideFilter,
            stepsFilter = controls.stepsFilter,
            expandedGuideIds = controls.expandedIds,
            guidesShowingReadSteps = controls.perGuideShowRead
        )

        val editingComic = editId?.let { id -> comics.firstOrNull { it.id == id } }
        val addStepGuide = addGuideId?.let { id -> guides.firstOrNull { it.id == id } }

        ReadingGuidesUiState(
            publisherTree = treeResult.first,
            guideFilter = controls.guideFilter,
            stepsFilter = controls.stepsFilter,
            totalGuidesCount = guides.size,
            completedGuidesCount = treeResult.second,
            collectionComics = comics,
            editingComic = editingComic,
            showCreateGuideDialog = showCreate,
            addStepForGuide = addStepGuide,
            statusMessage = msg
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = ReadingGuidesUiState()
    )

    fun setGuideFilter(filter: GuideVisibilityFilter) {
        guideFilter.value = filter
    }

    fun setStepsFilter(filter: GuideStepsFilter) {
        stepsFilter.value = filter
    }

    fun toggleGuideExpanded(guideId: Long) {
        expandedGuideIds.update { current ->
            if (guideId in current) current - guideId else current + guideId
        }
    }

    fun expandAllGuides() {
        val visibleIds = uiState.value.publisherTree
            .flatMap { it.guides }
            .mapTo(LinkedHashSet()) { it.guide.id }
        expandedGuideIds.value = visibleIds
    }

    fun collapseAllGuides() {
        expandedGuideIds.value = emptySet()
    }

    fun toggleShowReadStepsForGuide(guideId: Long) {
        guidesShowingReadSteps.update { current ->
            if (guideId in current) current - guideId else current + guideId
        }
    }

    fun toggleStepRead(step: ReadingGuideStepEntity) {
        viewModelScope.launch {
            repository.toggleStepRead(step.id, markAsRead = !step.isRead)
        }
    }

    fun toggleStepReading(step: ReadingGuideStepEntity) {
        viewModelScope.launch {
            repository.toggleStepReading(step.id, markAsReading = !step.isReading)
        }
    }

    fun moveStepUp(guideId: Long, stepId: Long) {
        viewModelScope.launch {
            repository.moveStep(guideId = guideId, stepId = stepId, moveUp = true)
        }
    }

    fun moveStepDown(guideId: Long, stepId: Long) {
        viewModelScope.launch {
            repository.moveStep(guideId = guideId, stepId = stepId, moveUp = false)
        }
    }

    fun openStepComicEditor(step: ReadingGuideStepEntity) {
        viewModelScope.launch {
            val comic = repository.ensureComicForStepEdit(step.id)
            if (comic != null) {
                editingComicId.value = comic.id
            }
        }
    }

    fun closeComicEditor() {
        editingComicId.value = null
    }

    fun saveEditedComic(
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
            statusMessage.value = "Cómic actualizado"
        }
    }

    fun deleteEditedComic(comicId: Long) {
        viewModelScope.launch {
            repository.deleteComic(comicId)
            editingComicId.value = null
            statusMessage.value = "Cómic eliminado de la colección"
        }
    }

    fun openCreateGuideDialog() {
        showCreateGuideDialog.value = true
    }

    fun closeCreateGuideDialog() {
        showCreateGuideDialog.value = false
    }

    fun createManualGuide(name: String, publisher: String, seriesName: String) {
        viewModelScope.launch {
            val id = repository.createManualGuide(name = name, publisher = publisher, seriesName = seriesName)
            showCreateGuideDialog.value = false
            expandedGuideIds.update { it + id }
            statusMessage.value = "Guía creada"
        }
    }

    fun openAddStepDialog(guide: ReadingGuideEntity) {
        addStepGuideId.value = guide.id
    }

    fun closeAddStepDialog() {
        addStepGuideId.value = null
    }

    fun addStepToGuide(
        guide: ReadingGuideEntity,
        title: String,
        issueNumber: String,
        linkedComic: CollectionComicEntity?
    ) {
        viewModelScope.launch {
            repository.addStepToGuide(
                guideId = guide.id,
                title = linkedComic?.title ?: title,
                issueNumber = linkedComic?.issueNumber ?: issueNumber,
                publisher = linkedComic?.publisher ?: guide.publisher,
                seriesName = linkedComic?.seriesName ?: guide.seriesName,
                coverUrl = linkedComic?.effectiveCoverUrl,
                linkedComicId = linkedComic?.id
            )
            addStepGuideId.value = null
            expandedGuideIds.update { it + guide.id }
            statusMessage.value = "Paso añadido a la guía"
        }
    }

    fun deleteGuide(guideId: Long) {
        viewModelScope.launch {
            repository.deleteGuide(guideId)
            statusMessage.value = "Guía eliminada"
        }
    }

    fun deleteStep(stepId: Long) {
        viewModelScope.launch {
            repository.deleteStep(stepId)
        }
    }

    fun clearStatusMessage() {
        statusMessage.value = null
    }

    companion object {
        fun buildGuidesTree(
            guides: List<ReadingGuideEntity>,
            steps: List<ReadingGuideStepEntity>,
            guideFilter: GuideVisibilityFilter,
            stepsFilter: GuideStepsFilter,
            expandedGuideIds: Set<Long>,
            guidesShowingReadSteps: Set<Long>
        ): Pair<List<ReadingGuidePublisherNode>, Int> {
            val stepsByGuide = steps.groupBy { it.guideId }
            var completedCount = 0
            val matchedNodes = ArrayList<ReadingGuideNode>(guides.size)

            for (guide in guides) {
                val guideSteps = (stepsByGuide[guide.id] ?: emptyList())
                    .sortedWith(compareBy<ReadingGuideStepEntity> { it.sortOrder }.thenBy { it.id })
                val totalSteps = guideSteps.size
                val readCount = guideSteps.count { it.isRead }
                val isCompleted = totalSteps > 0 && readCount >= totalSteps
                if (isCompleted) completedCount++

                val matchesGuideVisibility = when (guideFilter) {
                    GuideVisibilityFilter.UNREAD_ONLY -> !isCompleted
                    GuideVisibilityFilter.READ_ONLY -> isCompleted
                    GuideVisibilityFilter.ALL -> true
                }
                if (!matchesGuideVisibility) continue

                val perGuideShowRead = guide.id in guidesShowingReadSteps
                val visibleSteps = when {
                    stepsFilter == GuideStepsFilter.ALL -> guideSteps
                    stepsFilter == GuideStepsFilter.READ -> guideSteps.filter { it.isRead }
                    perGuideShowRead -> guideSteps
                    else -> guideSteps.filter { !it.isRead }
                }

                matchedNodes.add(
                    ReadingGuideNode(
                        guide = guide,
                        allSteps = guideSteps,
                        visibleSteps = visibleSteps,
                        totalSteps = totalSteps,
                        readStepsCount = readCount,
                        isCompleted = isCompleted,
                        isExpanded = guide.id in expandedGuideIds,
                        showingReadStepsForGuide = perGuideShowRead || stepsFilter != GuideStepsFilter.UNREAD
                    )
                )
            }

            if (matchedNodes.isEmpty()) return emptyList<ReadingGuidePublisherNode>() to completedCount

            val byPublisher = LinkedHashMap<String, MutableList<ReadingGuideNode>>()
            for (node in matchedNodes) {
                val pub = node.guide.publisher.trim().ifBlank { "Sin editorial" }
                val existingBucket = byPublisher.entries
                    .firstOrNull { it.key.equals(pub, ignoreCase = true) }
                    ?.value
                if (existingBucket != null) {
                    existingBucket.add(node)
                } else {
                    byPublisher[pub] = mutableListOf(node)
                }
            }

            val tree = byPublisher.entries
                .sortedWith { a, b -> NaturalOrderComparator.compare(a.key, b.key) }
                .map { (pub, list) ->
                    ReadingGuidePublisherNode(
                        publisherName = pub,
                        guides = list.sortedWith { a, b ->
                            NaturalOrderComparator.compare(a.guide.name, b.guide.name)
                        }
                    )
                }
            return tree to completedCount
        }
    }
}
