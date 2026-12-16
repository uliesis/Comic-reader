package com.example.ui.guides

import android.app.Application
import androidx.annotation.StringRes
import androidx.compose.runtime.Immutable
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.R
import com.example.data.archive.NaturalOrderComparator
import com.example.data.local.AppDatabase
import com.example.data.local.CollectionComicEntity
import com.example.data.local.ComicBookEntity
import com.example.data.local.ReadingGuideEntity
import com.example.data.local.ReadingGuideStepEntity
import com.example.data.repository.CollectionRepository
import com.example.model.CollectionFormat
import com.example.model.CollectionStatus
import com.example.model.GuideStepsFilter
import com.example.ui.i18n.AppLocaleManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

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
    val publisherKey: String,
    val publisherName: String,
    val guides: List<ReadingGuideNode>,
    val isExpanded: Boolean,
    val isNoPublisher: Boolean = false
)

@Immutable
data class RenamingPublisherTarget(
    val publisherKey: String,
    val currentName: String,
    val isNoPublisher: Boolean = false
)

@Immutable
data class ReadingGuidesUiState(
    val publisherTree: List<ReadingGuidePublisherNode> = emptyList(),
    val stepsFilter: GuideStepsFilter = GuideStepsFilter.UNREAD,
    val totalGuidesCount: Int = 0,
    val completedGuidesCount: Int = 0,
    val totalStepsCount: Int = 0,
    val completedStepsCount: Int = 0,
    val stepsProgressFraction: Float = if (totalStepsCount > 0) {
        (completedStepsCount.toFloat() / totalStepsCount.toFloat()).coerceIn(0f, 1f)
    } else 0f,
    val stepsProgressPercent: Int = (stepsProgressFraction * 100f).roundToInt().coerceIn(0, 100),
    val collectionComics: List<CollectionComicEntity> = emptyList(),
    val editingComic: CollectionComicEntity? = null,
    val showCreateGuideDialog: Boolean = false,
    val renamingGuide: ReadingGuideEntity? = null,
    val renamingPublisher: RenamingPublisherTarget? = null,
    val addStepForGuide: ReadingGuideEntity? = null,
    val relinkingStep: ReadingGuideStepEntity? = null,
    val availableLibraryBooks: List<ComicBookEntity> = emptyList(),
    val statusMessage: String? = null
)

class ReadingGuidesViewModel(
    application: Application,
    private val repository: CollectionRepository
) : AndroidViewModel(application) {

    constructor(application: Application) : this(application, CollectionRepository(application))

    private fun str(@StringRes resId: Int, vararg args: Any): String =
        AppLocaleManager.getString(getApplication(), resId, *args)

    private val libraryDao = AppDatabase.getInstance(application).libraryDao()
    private val stepsFilter = MutableStateFlow(GuideStepsFilter.UNREAD)
    // All publishers and reading guides start collapsed by default
    private val expandedPublisherKeys = MutableStateFlow<Set<String>>(emptySet())
    private val expandedGuideIds = MutableStateFlow<Set<Long>>(emptySet())
    private val guidesShowingReadSteps = MutableStateFlow<Set<Long>>(emptySet())
    private val editingComicId = MutableStateFlow<Long?>(null)
    private val showCreateGuideDialog = MutableStateFlow(false)
    private val renamingGuideId = MutableStateFlow<Long?>(null)
    private val renamingPublisherTarget = MutableStateFlow<RenamingPublisherTarget?>(null)
    private val addStepGuideId = MutableStateFlow<Long?>(null)
    private val relinkingStepState = MutableStateFlow<ReadingGuideStepEntity?>(null)
    private val availableBooksForRelink = MutableStateFlow<List<ComicBookEntity>>(emptyList())
    private val statusMessage = MutableStateFlow<String?>(null)

    private data class GuideControls(
        val stepsFilter: GuideStepsFilter,
        val expandedPublishers: Set<String>,
        val expandedIds: Set<Long>,
        val perGuideShowRead: Set<Long>
    )

    private val filterControlsFlow = combine(
        stepsFilter,
        expandedPublisherKeys,
        expandedGuideIds,
        guidesShowingReadSteps
    ) { sf, expandedPubs, exp, showRead ->
        GuideControls(
            stepsFilter = sf,
            expandedPublishers = expandedPubs,
            expandedIds = exp,
            perGuideShowRead = showRead
        )
    }

    private data class GuideModalIds(
        val editId: Long?,
        val showCreate: Boolean,
        val renameGuideId: Long?,
        val addGuideId: Long?
    )

    private data class GuideDialogState(
        val editId: Long?,
        val showCreate: Boolean,
        val renameGuideId: Long?,
        val renamePublisher: RenamingPublisherTarget?,
        val addGuideId: Long?,
        val relinkingStep: ReadingGuideStepEntity?,
        val availableBooks: List<ComicBookEntity>,
        val msg: String?
    )

    private val dialogControlsFlow = combine(
        combine(editingComicId, showCreateGuideDialog, renamingGuideId, addStepGuideId) { a, b, c, d ->
            GuideModalIds(editId = a, showCreate = b, renameGuideId = c, addGuideId = d)
        },
        renamingPublisherTarget,
        relinkingStepState,
        availableBooksForRelink,
        statusMessage
    ) { modals, renamePub, relinkStep, books, msg ->
        GuideDialogState(
            editId = modals.editId,
            showCreate = modals.showCreate,
            renameGuideId = modals.renameGuideId,
            renamePublisher = renamePub,
            addGuideId = modals.addGuideId,
            relinkingStep = relinkStep,
            availableBooks = books,
            msg = msg
        )
    }

    val uiState: StateFlow<ReadingGuidesUiState> = combine(
        repository.allGuides,
        repository.allGuideSteps,
        repository.allComics,
        filterControlsFlow,
        dialogControlsFlow
    ) { guides, steps, comics, controls, dialogs ->
        val treeResult = buildGuidesTree(
            guides = guides,
            steps = steps,
            stepsFilter = controls.stepsFilter,
            expandedPublisherKeys = controls.expandedPublishers,
            expandedGuideIds = controls.expandedIds,
            guidesShowingReadSteps = controls.perGuideShowRead
        )

        val validGuideIds = guides.mapTo(HashSet()) { it.id }
        val validSteps = steps.filter { it.guideId in validGuideIds }
        val totalStepsCount = validSteps.size
        val completedStepsCount = validSteps.count { it.isRead }
        val stepsProgressFraction = if (totalStepsCount > 0) {
            (completedStepsCount.toFloat() / totalStepsCount.toFloat()).coerceIn(0f, 1f)
        } else 0f
        val stepsProgressPercent = (stepsProgressFraction * 100f).roundToInt().coerceIn(0, 100)

        val editingComic = dialogs.editId?.let { id -> comics.firstOrNull { it.id == id } }
        val renamingGuide = dialogs.renameGuideId?.let { id -> guides.firstOrNull { it.id == id } }
        val addStepGuide = dialogs.addGuideId?.let { id -> guides.firstOrNull { it.id == id } }

        ReadingGuidesUiState(
            publisherTree = treeResult.first,
            stepsFilter = controls.stepsFilter,
            totalGuidesCount = guides.size,
            completedGuidesCount = treeResult.second,
            totalStepsCount = totalStepsCount,
            completedStepsCount = completedStepsCount,
            stepsProgressFraction = stepsProgressFraction,
            stepsProgressPercent = stepsProgressPercent,
            collectionComics = comics,
            editingComic = editingComic,
            showCreateGuideDialog = dialogs.showCreate,
            renamingGuide = renamingGuide,
            renamingPublisher = dialogs.renamePublisher,
            addStepForGuide = addStepGuide,
            relinkingStep = dialogs.relinkingStep,
            availableLibraryBooks = dialogs.availableBooks,
            statusMessage = dialogs.msg
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = ReadingGuidesUiState()
    )

    fun setStepsFilter(filter: GuideStepsFilter) {
        stepsFilter.value = filter
    }

    fun togglePublisherExpanded(publisherKey: String) {
        expandedPublisherKeys.update { current ->
            if (publisherKey in current) current - publisherKey else current + publisherKey
        }
    }

    fun toggleGuideExpanded(guideId: Long) {
        expandedGuideIds.update { current ->
            if (guideId in current) current - guideId else current + guideId
        }
    }

    fun expandAllGuides() {
        val tree = uiState.value.publisherTree
        expandedPublisherKeys.value = tree.mapTo(LinkedHashSet()) { it.publisherKey }
        expandedGuideIds.value = tree
            .flatMap { it.guides }
            .mapTo(LinkedHashSet()) { it.guide.id }
    }

    fun collapseAllGuides() {
        expandedPublisherKeys.value = emptySet()
        expandedGuideIds.value = emptySet()
    }

    fun toggleShowReadStepsForGuide(guideId: Long) {
        guidesShowingReadSteps.update { current ->
            if (guideId in current) current - guideId else current + guideId
        }
    }

    fun focusGuide(guideId: Long) {
        if (guideId <= 0L) return
        viewModelScope.launch(Dispatchers.IO) {
            val guide = repository.getGuideByIdSnapshot(guideId) ?: return@launch
            val rawPub = guide.publisher.trim()
            val pubKey = if (rawPub.isBlank()) NO_PUBLISHER_KEY else rawPub.lowercase()
            stepsFilter.value = GuideStepsFilter.ALL
            expandedPublisherKeys.update { it + pubKey }
            expandedGuideIds.update { it + guideId }
            guidesShowingReadSteps.update { it + guideId }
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
            statusMessage.value = str(R.string.msg_collection_updated)
        }
    }

    fun deleteEditedComic(comicId: Long) {
        viewModelScope.launch {
            repository.deleteComic(comicId)
            editingComicId.value = null
            statusMessage.value = str(R.string.msg_collection_deleted)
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
            val trimmedPub = publisher.trim()
            val pubKey = if (trimmedPub.isBlank()) NO_PUBLISHER_KEY else trimmedPub.lowercase()
            expandedPublisherKeys.update { it + pubKey }
            showCreateGuideDialog.value = false
            expandedGuideIds.update { it + id }
            statusMessage.value = str(R.string.msg_guide_created)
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
            statusMessage.value = str(R.string.msg_guide_step_added)
        }
    }

    fun openRenameGuideDialog(guide: ReadingGuideEntity) {
        renamingGuideId.value = guide.id
    }

    fun closeRenameGuideDialog() {
        renamingGuideId.value = null
    }

    fun renameGuide(guideId: Long, newName: String) {
        val cleanName = newName.trim()
        if (cleanName.isEmpty()) return
        viewModelScope.launch {
            if (repository.renameGuide(guideId, cleanName)) {
                renamingGuideId.value = null
                statusMessage.value = str(R.string.msg_guide_renamed, cleanName)
            }
        }
    }

    fun openRenamePublisherDialog(publisherNode: ReadingGuidePublisherNode) {
        renamingPublisherTarget.value = RenamingPublisherTarget(
            publisherKey = publisherNode.publisherKey,
            currentName = if (publisherNode.isNoPublisher) "" else publisherNode.publisherName,
            isNoPublisher = publisherNode.isNoPublisher
        )
    }

    fun closeRenamePublisherDialog() {
        renamingPublisherTarget.value = null
    }

    fun renamePublisher(target: RenamingPublisherTarget, newName: String) {
        val cleanNew = newName.trim()
        if (cleanNew.isEmpty()) return
        viewModelScope.launch {
            val updated = repository.renamePublisher(
                oldPublisher = target.currentName,
                isNoPublisher = target.isNoPublisher,
                newPublisher = cleanNew
            )
            if (updated) {
                val newKey = cleanNew.lowercase()
                expandedPublisherKeys.update { current ->
                    val next = current.toMutableSet()
                    val wasExpanded = next.remove(target.publisherKey)
                    if (wasExpanded) next.add(newKey)
                    next
                }
                renamingPublisherTarget.value = null
                statusMessage.value = str(R.string.msg_publisher_renamed, cleanNew)
            }
        }
    }

    fun deleteGuide(guideId: Long) {
        viewModelScope.launch {
            repository.deleteGuide(guideId)
            statusMessage.value = str(R.string.msg_guide_deleted)
        }
    }

    fun deleteStep(stepId: Long) {
        viewModelScope.launch {
            repository.deleteStep(stepId)
        }
    }

    fun openRelinkStepDialog(step: ReadingGuideStepEntity) {
        viewModelScope.launch(Dispatchers.IO) {
            val allBooks = libraryDao.getAllBooksOnce()
            availableBooksForRelink.value = allBooks
            relinkingStepState.value = step
        }
    }

    fun closeRelinkStepDialog() {
        relinkingStepState.value = null
    }

    fun confirmRelinkStep(stepId: Long, documentUri: String) {
        viewModelScope.launch(Dispatchers.IO) {
            repository.relinkStep(stepId, documentUri)
            relinkingStepState.value = null
            statusMessage.value = str(R.string.msg_file_relinked)
        }
    }

    fun clearStatusMessage() {
        statusMessage.value = null
    }

    companion object {
        private const val NO_PUBLISHER_KEY = "__no_publisher__"
        fun buildGuidesTree(
            guides: List<ReadingGuideEntity>,
            steps: List<ReadingGuideStepEntity>,
            stepsFilter: GuideStepsFilter,
            expandedPublisherKeys: Set<String> = emptySet(),
            expandedGuideIds: Set<Long> = emptySet(),
            guidesShowingReadSteps: Set<Long> = emptySet()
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

                val matchesFilter = when (stepsFilter) {
                    GuideStepsFilter.UNREAD -> !isCompleted
                    GuideStepsFilter.READ -> isCompleted || readCount > 0
                    GuideStepsFilter.ALL -> true
                }
                if (!matchesFilter) continue

                val perGuideShowRead = guide.id in guidesShowingReadSteps
                val visibleSteps = when (stepsFilter) {
                    GuideStepsFilter.ALL -> guideSteps
                    GuideStepsFilter.READ -> guideSteps.filter { it.isRead }
                    GuideStepsFilter.UNREAD -> if (perGuideShowRead) guideSteps else guideSteps.filter { !it.isRead }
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

            val byPublisher = LinkedHashMap<String, Pair<String, MutableList<ReadingGuideNode>>>()
            for (node in matchedNodes) {
                val rawPub = node.guide.publisher.trim()
                val isMissing = rawPub.isBlank()
                val pubKey = if (isMissing) NO_PUBLISHER_KEY else rawPub.lowercase()
                val display = if (isMissing) "No publisher" else rawPub
                val bucket = byPublisher.getOrPut(pubKey) { display to mutableListOf() }
                bucket.second.add(node)
            }

            val tree = byPublisher.entries
                .sortedWith { a, b -> NaturalOrderComparator.compare(a.value.first, b.value.first) }
                .map { (pubKey, pair) ->
                    val (pubDisplay, list) = pair
                    ReadingGuidePublisherNode(
                        publisherKey = pubKey,
                        publisherName = pubDisplay,
                        guides = list.sortedWith { a, b ->
                            NaturalOrderComparator.compare(a.guide.name, b.guide.name)
                        },
                        isExpanded = pubKey in expandedPublisherKeys,
                        isNoPublisher = pubKey == NO_PUBLISHER_KEY
                    )
                }
            return tree to completedCount
        }
    }
}
