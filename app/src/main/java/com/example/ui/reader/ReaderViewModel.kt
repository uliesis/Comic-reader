package com.example.ui.reader

import android.app.Application
import android.graphics.Bitmap
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.archive.OpenedBookSession
import com.example.data.local.ReaderPreferences
import com.example.data.repository.LibraryRepository
import com.example.data.vision.PanelAndBubbleDetector
import com.example.model.ComicType
import com.example.model.PageAnalysisResult
import com.example.model.ReadingMode
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class ReaderUiState(
    val documentUri: String = "",
    val title: String = "",
    val format: String = "CBZ",
    val readingMode: ReadingMode = ReadingMode.PANEL_BY_PANEL,
    val comicType: ComicType = ComicType.COMIC,
    val pageCount: Int = 0,
    val currentPage: Int = 0,
    val currentStepIndex: Int = 0,
    val totalStepsOnPage: Int = 1,
    val bitmap: Bitmap? = null,
    val analysis: PageAnalysisResult? = null,
    val isLoading: Boolean = true,
    val isAnalyzing: Boolean = false,
    val errorMessage: String? = null,
    val showPanelGuides: Boolean = false,
    val dimOutsidePanel: Boolean = true,
    val autoRotateWidePanels: Boolean = false,
    val panelDragToPan: Boolean = false,
    val isFullPagePeek: Boolean = false,
    val directionToastMessage: String? = null
)

class ReaderViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = LibraryRepository(application)
    private val detector = PanelAndBubbleDetector(application)

    private val _uiState = MutableStateFlow(ReaderUiState())
    val uiState: StateFlow<ReaderUiState> = _uiState.asStateFlow()

    private var activeSession: OpenedBookSession? = null
    private var pageLoadJob: Job? = null
    private var preloadJob: Job? = null

    init {
        viewModelScope.launch {
            repository.preferences.collect { prefs: ReaderPreferences ->
                _uiState.update {
                    it.copy(
                        showPanelGuides = prefs.showPanelGuides,
                        dimOutsidePanel = prefs.dimOutsidePanel,
                        autoRotateWidePanels = prefs.autoRotateWidePanels,
                        panelDragToPan = prefs.panelDragToPan
                    )
                }
            }
        }
    }

    fun loadBook(documentUri: String) {
        if (activeSession?.documentUri == documentUri && _uiState.value.bitmap != null) {
            return
        }
        pageLoadJob?.cancel()
        pageLoadJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    documentUri = documentUri,
                    isLoading = true,
                    errorMessage = null
                )
            }
            try {
                val book = repository.observeBook(documentUri).first()
                val prefs = repository.preferences.first()
                val session = repository.openBookSession(documentUri)
                activeSession = session

                val initialMode = book?.readingModeEnum() ?: prefs.defaultReadingMode
                val initialType = book?.comicTypeEnum() ?: prefs.defaultComicType
                val initialPage = (book?.currentPage ?: 0).coerceIn(0, (session.pageCount - 1).coerceAtLeast(0))
                val initialStep = (book?.currentPanelIndex ?: 0).coerceAtLeast(0)

                _uiState.update {
                    it.copy(
                        title = book?.title ?: "Comic Volume",
                        format = session.detectedFormat.name,
                        readingMode = initialMode,
                        comicType = initialType,
                        pageCount = session.pageCount,
                        currentPage = initialPage,
                        currentStepIndex = initialStep,
                        showPanelGuides = prefs.showPanelGuides,
                        dimOutsidePanel = prefs.dimOutsidePanel,
                        autoRotateWidePanels = prefs.autoRotateWidePanels,
                        panelDragToPan = prefs.panelDragToPan
                    )
                }

                loadPageInternal(
                    session = session,
                    pageIndex = initialPage,
                    targetStep = initialStep,
                    landOnLastStep = false
                )
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        errorMessage = e.localizedMessage ?: "Failed to open archive."
                    )
                }
            }
        }
    }

    private suspend fun loadPageInternal(
        session: OpenedBookSession,
        pageIndex: Int,
        targetStep: Int = 0,
        landOnLastStep: Boolean = false
    ) {
        val safePage = pageIndex.coerceIn(0, (session.pageCount - 1).coerceAtLeast(0))
        _uiState.update {
            it.copy(
                currentPage = safePage,
                isLoading = true,
                isFullPagePeek = false,
                errorMessage = null
            )
        }

        try {
            val bitmap = repository.decodePage(session, safePage)
            _uiState.update {
                it.copy(
                    bitmap = bitmap,
                    isLoading = false,
                    isAnalyzing = true
                )
            }

            val comicType = _uiState.value.comicType
            val analysis = detector.analyzePage(bitmap, safePage, comicType)
            val mode = _uiState.value.readingMode
            val totalSteps = countStepsForMode(analysis, mode)
            val resolvedStep = if (landOnLastStep) {
                (totalSteps - 1).coerceAtLeast(0)
            } else {
                targetStep.coerceIn(0, (totalSteps - 1).coerceAtLeast(0))
            }

            _uiState.update {
                it.copy(
                    analysis = analysis,
                    currentStepIndex = resolvedStep,
                    totalStepsOnPage = totalSteps,
                    isAnalyzing = false
                )
            }

            persistProgress(safePage, resolvedStep, session.pageCount)
            preloadAdjacentPages(session, safePage)
        } catch (e: Exception) {
            _uiState.update {
                it.copy(
                    isLoading = false,
                    isAnalyzing = false,
                    errorMessage = e.localizedMessage ?: "Failed to render page ${safePage + 1}."
                )
            }
        }
    }

    private fun preloadAdjacentPages(session: OpenedBookSession, currentPage: Int) {
        preloadJob?.cancel()
        preloadJob = viewModelScope.launch {
            val next = currentPage + 1
            if (next < session.pageCount) {
                runCatching { repository.decodePage(session, next) }
            }
            val prev = currentPage - 1
            if (prev >= 0) {
                runCatching { repository.decodePage(session, prev) }
            }
        }
    }

    fun stepNext() {
        val state = _uiState.value
        val session = activeSession ?: return
        val total = state.totalStepsOnPage.coerceAtLeast(1)

        if (state.isFullPagePeek) {
            _uiState.update { it.copy(isFullPagePeek = false) }
            return
        }

        if (state.currentStepIndex + 1 < total) {
            val nextStep = state.currentStepIndex + 1
            _uiState.update { it.copy(currentStepIndex = nextStep) }
            viewModelScope.launch {
                persistProgress(state.currentPage, nextStep, state.pageCount)
            }
        } else if (state.currentPage + 1 < state.pageCount) {
            pageLoadJob?.cancel()
            pageLoadJob = viewModelScope.launch {
                loadPageInternal(session, state.currentPage + 1, targetStep = 0)
            }
        }
    }

    fun stepPrevious() {
        val state = _uiState.value
        val session = activeSession ?: return

        if (state.isFullPagePeek) {
            _uiState.update { it.copy(isFullPagePeek = false) }
            return
        }

        if (state.currentStepIndex > 0) {
            val prevStep = state.currentStepIndex - 1
            _uiState.update { it.copy(currentStepIndex = prevStep) }
            viewModelScope.launch {
                persistProgress(state.currentPage, prevStep, state.pageCount)
            }
        } else if (state.currentPage > 0) {
            pageLoadJob?.cancel()
            pageLoadJob = viewModelScope.launch {
                loadPageInternal(session, state.currentPage - 1, landOnLastStep = true)
            }
        }
    }

    fun jumpToPage(pageIndex: Int) {
        val session = activeSession ?: return
        if (pageIndex == _uiState.value.currentPage) return
        pageLoadJob?.cancel()
        pageLoadJob = viewModelScope.launch {
            loadPageInternal(session, pageIndex, targetStep = 0)
        }
    }

    fun selectStep(stepIndex: Int) {
        val state = _uiState.value
        val total = state.totalStepsOnPage.coerceAtLeast(1)
        val clamped = stepIndex.coerceIn(0, total - 1)
        _uiState.update { it.copy(currentStepIndex = clamped, isFullPagePeek = false) }
        viewModelScope.launch {
            persistProgress(state.currentPage, clamped, state.pageCount)
        }
    }

    fun setReadingMode(requestedMode: ReadingMode) {
        val state = _uiState.value
        // Tapping an active guided mode (Panel by Panel or Bubble Zoom) toggles it off to Full Page
        val targetMode = if (state.readingMode == requestedMode && requestedMode != ReadingMode.FULL_PAGE) {
            ReadingMode.FULL_PAGE
        } else {
            requestedMode
        }
        if (state.readingMode == targetMode) return

        val analysis = state.analysis
        val mappedStep = if (analysis != null) {
            when (targetMode) {
                ReadingMode.FULL_PAGE -> 0
                ReadingMode.PANEL_BY_PANEL -> {
                    val bubble = analysis.bubbleSteps.getOrNull(state.currentStepIndex)
                    val targetPanelIdx = bubble?.panelIndex
                    when {
                        bubble?.isFullPageOverview == true && state.currentStepIndex > 0 ->
                            (analysis.panelSteps.size - 1).coerceAtLeast(0)
                        targetPanelIdx == null -> 0
                        else -> analysis.panelSteps.indexOfFirst { it.panelIndex == targetPanelIdx }.coerceAtLeast(0)
                    }
                }
                ReadingMode.BUBBLE_ZOOM -> {
                    val currentPanelStep = analysis.panelSteps.getOrNull(state.currentStepIndex)
                    val panelIdx = currentPanelStep?.panelIndex
                    when {
                        currentPanelStep?.isFullPageOverview == true && state.currentStepIndex > 0 ->
                            (analysis.bubbleSteps.size - 1).coerceAtLeast(0)
                        panelIdx == null -> 0
                        else -> analysis.bubbleSteps.indexOfFirst { !it.isFullPageOverview && it.panelIndex == panelIdx }.coerceAtLeast(0)
                    }
                }
            }
        } else {
            0
        }
        val totalSteps = if (analysis != null) countStepsForMode(analysis, targetMode) else 1

        _uiState.update {
            it.copy(
                readingMode = targetMode,
                currentStepIndex = mappedStep,
                totalStepsOnPage = totalSteps,
                isFullPagePeek = false
            )
        }
        viewModelScope.launch {
            if (state.documentUri.isNotBlank()) {
                repository.updateBookReadingSettings(state.documentUri, targetMode, state.comicType)
                persistProgress(state.currentPage, mappedStep, state.pageCount)
            }
        }
    }

    fun setComicType(type: ComicType) {
        val state = _uiState.value
        if (state.comicType == type) return

        val banner = "${type.label} • Panels ordered ${type.readingDirection.description} (${type.readingDirection.arrowLabel})"
        _uiState.update {
            it.copy(
                comicType = type,
                isAnalyzing = true,
                isFullPagePeek = false,
                directionToastMessage = banner
            )
        }

        viewModelScope.launch {
            if (state.documentUri.isNotBlank()) {
                repository.updateBookReadingSettings(state.documentUri, state.readingMode, type)
            }
            val bmp = state.bitmap
            if (bmp != null && !bmp.isRecycled) {
                val reanalyzed = detector.analyzePage(bmp, state.currentPage, type)
                val totalSteps = countStepsForMode(reanalyzed, state.readingMode)
                _uiState.update {
                    it.copy(
                        analysis = reanalyzed,
                        currentStepIndex = 0,
                        totalStepsOnPage = totalSteps,
                        isAnalyzing = false
                    )
                }
                persistProgress(state.currentPage, 0, state.pageCount)
            } else {
                _uiState.update { it.copy(isAnalyzing = false) }
            }
        }
    }

    fun toggleFullPagePeek() {
        _uiState.update { it.copy(isFullPagePeek = !it.isFullPagePeek) }
    }

    fun togglePanelGuides() {
        val next = !_uiState.value.showPanelGuides
        _uiState.update { it.copy(showPanelGuides = next) }
        viewModelScope.launch { repository.setShowPanelGuides(next) }
    }

    fun toggleDimOutsidePanel() {
        val next = !_uiState.value.dimOutsidePanel
        _uiState.update { it.copy(dimOutsidePanel = next) }
        viewModelScope.launch { repository.setDimOutsidePanel(next) }
    }

    fun toggleAutoRotateWidePanels() {
        val next = !_uiState.value.autoRotateWidePanels
        _uiState.update { it.copy(autoRotateWidePanels = next) }
        viewModelScope.launch { repository.setAutoRotateWidePanels(next) }
    }

    fun togglePanelDragToPan() {
        val next = !_uiState.value.panelDragToPan
        _uiState.update { it.copy(panelDragToPan = next) }
        viewModelScope.launch { repository.setPanelDragToPan(next) }
    }

    fun clearDirectionToast() {
        _uiState.update { it.copy(directionToastMessage = null) }
    }

    private fun countStepsForMode(analysis: PageAnalysisResult, mode: ReadingMode): Int {
        return when (mode) {
            ReadingMode.FULL_PAGE -> 1
            ReadingMode.PANEL_BY_PANEL -> analysis.panelSteps.size.coerceAtLeast(1)
            ReadingMode.BUBBLE_ZOOM -> analysis.bubbleSteps.size.coerceAtLeast(1)
        }
    }

    private suspend fun persistProgress(page: Int, stepIndex: Int, pageCount: Int) {
        val uri = _uiState.value.documentUri
        if (uri.isNotBlank() && pageCount > 0) {
            repository.updateReadingProgress(uri, page, stepIndex, pageCount)
        }
    }
}
