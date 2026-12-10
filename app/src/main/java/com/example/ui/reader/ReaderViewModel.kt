package com.example.ui.reader

import android.app.Application
import android.graphics.Bitmap
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.archive.OpenedBookSession
import com.example.data.local.DEFAULT_DOUBLE_TAP_ZOOM_SCALE
import com.example.data.local.ReaderPreferences
import com.example.data.local.sanitizeDoubleTapZoomScale
import com.example.data.repository.LibraryRepository
import com.example.data.vision.BubbleDetector
import com.example.data.vision.PanelAndBubbleDetector
import com.example.model.ComicType
import com.example.model.DetectedBubble
import com.example.model.NormalizedRect
import com.example.model.PageAnalysisResult
import com.example.model.PageTurnAnimation
import com.example.model.ReadingDirection
import com.example.model.ReadingMode
import kotlinx.coroutines.CancellationException
import kotlin.math.max
import kotlin.math.min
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
    val readingMode: ReadingMode = ReadingMode.FULL_PAGE,
    val comicType: ComicType = ComicType.COMIC,
    val pageCount: Int = 0,
    val currentPage: Int = 0,
    val currentStepIndex: Int = 0,
    val totalStepsOnPage: Int = 1,
    val bitmap: Bitmap? = null,
    val adjacentPrevBitmap: Bitmap? = null,
    val adjacentNextBitmap: Bitmap? = null,
    val analysis: PageAnalysisResult? = null,
    val isLoading: Boolean = true,
    val isAnalyzing: Boolean = false,
    val errorMessage: String? = null,
    val showPanelGuides: Boolean = false,
    val dimOutsidePanel: Boolean = true,
    val autoRotateWidePanels: Boolean = false,
    val panelDragToPan: Boolean = false,
    val doubleTapZoomScale: Float = DEFAULT_DOUBLE_TAP_ZOOM_SCALE,
    val pageTurnAnimation: PageTurnAnimation = PageTurnAnimation.BOOK_FLIP,
    val panelTransitionAnimated: Boolean = true,
    val eInkMode: Boolean = false,
    val keepScreenOn: Boolean = true,
    val lightweightBubbleMode: Boolean = false,
    val isFullPagePeek: Boolean = false,
    val directionToastMessage: String? = null,
    val isEditingPanels: Boolean = false,
    val editablePanels: List<NormalizedRect> = emptyList(),
    val selectedEditPanelIndex: Int = -1,
    val hasPendingRedetectClear: Boolean = false,
    val isRedetectingPanels: Boolean = false,
    val hasCustomPanelsOnPage: Boolean = false
)

class ReaderViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = LibraryRepository(application)
    private val detector = PanelAndBubbleDetector(application)
    private val bubbleDetector = BubbleDetector(application)

    private val _uiState = MutableStateFlow(ReaderUiState())
    val uiState: StateFlow<ReaderUiState> = _uiState.asStateFlow()

    private var activeSession: OpenedBookSession? = null
    private var pageLoadJob: Job? = null
    private var bubbleDetectJob: Job? = null
    private var preloadJob: Job? = null
    private var persistJob: Job? = null
    private var pendingAnalysisStepDelta: Int = 0
    private var configuredGuidedMode: ReadingMode = ReadingMode.PANEL_BY_PANEL
    private var lastGuidedPage: Int = -1
    private var lastGuidedStepIndex: Int = 0

    init {
        viewModelScope.launch {
            repository.preferences.collect { prefs: ReaderPreferences ->
                _uiState.update {
                    it.copy(
                        showPanelGuides = prefs.showPanelGuides,
                        dimOutsidePanel = prefs.dimOutsidePanel,
                        autoRotateWidePanels = prefs.autoRotateWidePanels,
                        panelDragToPan = prefs.panelDragToPan,
                        doubleTapZoomScale = prefs.doubleTapZoomScale,
                        pageTurnAnimation = prefs.pageTurnAnimation,
                        panelTransitionAnimated = prefs.panelTransitionAnimated,
                        eInkMode = prefs.eInkMode,
                        keepScreenOn = prefs.keepScreenOn,
                        lightweightBubbleMode = prefs.lightweightBubbleMode
                    )
                }
            }
        }
    }

    fun loadBook(documentUri: String) {
        if ((activeSession?.documentUri == documentUri && _uiState.value.bitmap != null) ||
            (_uiState.value.documentUri == documentUri && pageLoadJob?.isActive == true)
        ) {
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
                configuredGuidedMode = if (initialMode == ReadingMode.BUBBLE_ZOOM) {
                    ReadingMode.BUBBLE_ZOOM
                } else {
                    ReadingMode.PANEL_BY_PANEL
                }
                lastGuidedPage = -1
                lastGuidedStepIndex = 0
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
                        panelDragToPan = prefs.panelDragToPan,
                        doubleTapZoomScale = prefs.doubleTapZoomScale,
                        pageTurnAnimation = prefs.pageTurnAnimation,
                        panelTransitionAnimated = prefs.panelTransitionAnimated,
                        eInkMode = prefs.eInkMode,
                        keepScreenOn = prefs.keepScreenOn,
                        lightweightBubbleMode = prefs.lightweightBubbleMode
                    )
                }

                loadPageInternal(
                    session = session,
                    pageIndex = initialPage,
                    targetStep = initialStep,
                    landOnLastStep = false
                )
            } catch (e: CancellationException) {
                throw e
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
        pendingAnalysisStepDelta = 0
        bubbleDetectJob?.cancel()
        _uiState.update {
            it.copy(
                currentPage = safePage,
                analysis = null,
                currentStepIndex = 0,
                totalStepsOnPage = 1,
                isLoading = true,
                isAnalyzing = false,
                isFullPagePeek = false,
                isEditingPanels = false,
                editablePanels = emptyList(),
                selectedEditPanelIndex = -1,
                hasPendingRedetectClear = false,
                isRedetectingPanels = false,
                hasCustomPanelsOnPage = false,
                errorMessage = null
            )
        }

        try {
            val bitmap = repository.decodePage(session, safePage)
            val cachedPrev = if (safePage > 0) repository.getCachedPageBitmap(session.documentUri, safePage - 1) else null
            val cachedNext = if (safePage + 1 < session.pageCount) repository.getCachedPageBitmap(session.documentUri, safePage + 1) else null
            _uiState.update {
                it.copy(
                    bitmap = bitmap,
                    adjacentPrevBitmap = cachedPrev,
                    adjacentNextBitmap = cachedNext,
                    isLoading = false,
                    isAnalyzing = true
                )
            }
            preloadAdjacentPages(session, safePage)

            val currentSnapshot = _uiState.value
            val comicType = currentSnapshot.comicType
            val customPanels = repository.getCustomPagePanels(session.documentUri, safePage)
            val baseAnalysis = detector.analyzePage(
                bitmap = bitmap,
                pageIndex = safePage,
                comicType = comicType,
                customPanels = customPanels
            )

            val mode = _uiState.value.readingMode
            val analysis = if (mode == ReadingMode.BUBBLE_ZOOM) {
                attachBubblesToAnalysis(
                    analysis = baseAnalysis,
                    documentUri = session.documentUri,
                    pageIndex = safePage,
                    bitmap = bitmap,
                    direction = _uiState.value.comicType.readingDirection,
                    lightweight = _uiState.value.lightweightBubbleMode
                )
            } else {
                baseAnalysis
            }

            val latestMode = _uiState.value.readingMode
            val totalSteps = countStepsForMode(analysis, latestMode)
            val baseStep = if (landOnLastStep) {
                (totalSteps - 1).coerceAtLeast(0)
            } else {
                targetStep.coerceIn(0, (totalSteps - 1).coerceAtLeast(0))
            }
            val resolvedStep = (baseStep + pendingAnalysisStepDelta)
                .coerceIn(0, (totalSteps - 1).coerceAtLeast(0))
            pendingAnalysisStepDelta = 0

            _uiState.update {
                it.copy(
                    analysis = analysis,
                    currentStepIndex = resolvedStep,
                    totalStepsOnPage = totalSteps,
                    hasCustomPanelsOnPage = !customPanels.isNullOrEmpty(),
                    isAnalyzing = false
                )
            }

            persistProgress(safePage, resolvedStep, session.pageCount)
        } catch (e: CancellationException) {
            throw e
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
                try {
                    val nextBmp = repository.decodePage(session, next)
                    if (_uiState.value.currentPage == currentPage) {
                        _uiState.update { it.copy(adjacentNextBitmap = nextBmp) }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Throwable) {
                }
            }
            val prev = currentPage - 1
            if (prev >= 0) {
                try {
                    val prevBmp = repository.decodePage(session, prev)
                    if (_uiState.value.currentPage == currentPage) {
                        _uiState.update { it.copy(adjacentPrevBitmap = prevBmp) }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Throwable) {
                }
            }
        }
    }

    fun stepNext() {
        val state = _uiState.value
        val session = activeSession ?: return

        if (state.isLoading) {
            return
        }
        if (state.isAnalyzing && state.readingMode != ReadingMode.FULL_PAGE) {
            if (pendingAnalysisStepDelta < 1) {
                pendingAnalysisStepDelta += 1
            }
            return
        }

        val total = state.totalStepsOnPage.coerceAtLeast(1)

        if (state.isFullPagePeek) {
            _uiState.update { it.copy(isFullPagePeek = false) }
            return
        }

        if (state.currentStepIndex + 1 < total) {
            val nextStep = state.currentStepIndex + 1
            _uiState.update { it.copy(currentStepIndex = nextStep) }
            schedulePersistProgress(state.currentPage, nextStep, state.pageCount)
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

        if (state.isLoading) {
            return
        }
        if (state.isAnalyzing && state.readingMode != ReadingMode.FULL_PAGE) {
            if (pendingAnalysisStepDelta > -1) {
                pendingAnalysisStepDelta -= 1
            }
            return
        }

        if (state.isFullPagePeek) {
            _uiState.update { it.copy(isFullPagePeek = false) }
            return
        }

        if (state.currentStepIndex > 0) {
            val prevStep = state.currentStepIndex - 1
            _uiState.update { it.copy(currentStepIndex = prevStep) }
            schedulePersistProgress(state.currentPage, prevStep, state.pageCount)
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

    fun setReadingMode(requestedMode: ReadingMode) {
        val state = _uiState.value
        val targetMode = if (state.readingMode == requestedMode && requestedMode != ReadingMode.FULL_PAGE) {
            ReadingMode.FULL_PAGE
        } else {
            requestedMode
        }
        if (state.readingMode == targetMode) return

        if (targetMode == ReadingMode.PANEL_BY_PANEL || targetMode == ReadingMode.BUBBLE_ZOOM) {
            configuredGuidedMode = targetMode
        }

        if (state.readingMode != ReadingMode.FULL_PAGE && targetMode == ReadingMode.FULL_PAGE) {
            lastGuidedPage = state.currentPage
            lastGuidedStepIndex = state.currentStepIndex
        }

        val analysis = state.analysis
        val mappedStep = if (analysis != null) {
            when (targetMode) {
                ReadingMode.FULL_PAGE -> 0
                ReadingMode.PANEL_BY_PANEL -> {
                    if (state.readingMode == ReadingMode.FULL_PAGE && lastGuidedPage == state.currentPage) {
                        lastGuidedStepIndex.coerceIn(0, (analysis.panelSteps.size - 1).coerceAtLeast(0))
                    } else {
                        0
                    }
                }
                // Activating Bubble Zoom starts at Full Page (step 0) -> Next moves to first bubble
                ReadingMode.BUBBLE_ZOOM -> 0
            }
        } else {
            0
        }
        val totalSteps = if (analysis != null) countStepsForMode(analysis, targetMode) else 1
        val needsBubbleAnalysis = targetMode == ReadingMode.BUBBLE_ZOOM &&
            analysis != null &&
            !analysis.bubblesAnalyzed &&
            state.bitmap != null &&
            !state.bitmap.isRecycled

        _uiState.update {
            it.copy(
                readingMode = targetMode,
                currentStepIndex = mappedStep,
                totalStepsOnPage = totalSteps,
                isFullPagePeek = false,
                isAnalyzing = needsBubbleAnalysis || it.isAnalyzing,
                isEditingPanels = if (targetMode == ReadingMode.PANEL_BY_PANEL) it.isEditingPanels else false
            )
        }
        viewModelScope.launch {
            if (state.documentUri.isNotBlank()) {
                repository.updateBookReadingSettings(state.documentUri, targetMode, state.comicType)
                persistProgress(state.currentPage, mappedStep, state.pageCount)
            }
        }
        if (needsBubbleAnalysis) {
            ensureBubblesForCurrentPage()
        }
    }

    fun toggleConfiguredGuidedMode() {
        val state = _uiState.value
        val targetMode = if (state.readingMode == ReadingMode.FULL_PAGE) {
            configuredGuidedMode
        } else {
            ReadingMode.FULL_PAGE
        }
        setReadingMode(targetMode)
        val banner = when (targetMode) {
            ReadingMode.FULL_PAGE -> "Full Page"
            ReadingMode.PANEL_BY_PANEL -> "Panel by Panel"
            ReadingMode.BUBBLE_ZOOM -> "Bubble Zoom"
        }
        _uiState.update { it.copy(directionToastMessage = banner) }
    }

    fun setComicType(type: ComicType) {
        val state = _uiState.value
        if (state.comicType == type) return

        val banner = "${type.label} • Ordered ${type.readingDirection.description} (${type.readingDirection.arrowLabel})"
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
                val customPanels = if (state.documentUri.isNotBlank()) {
                    repository.getCustomPagePanels(state.documentUri, state.currentPage)
                } else {
                    null
                }
                val baseReanalyzed = detector.analyzePage(
                    bitmap = bmp,
                    pageIndex = state.currentPage,
                    comicType = type,
                    customPanels = customPanels
                )
                val existingAnalysis = state.analysis
                val reanalyzed = when {
                    existingAnalysis != null && existingAnalysis.bubblesAnalyzed -> {
                        // Re-order cached/detected bubble boxes on the fly without re-running inference
                        buildBubbleSortedAnalysis(
                            base = baseReanalyzed,
                            rawBoxes = existingAnalysis.rawBubbleBoxes,
                            direction = type.readingDirection
                        )
                    }
                    _uiState.value.readingMode == ReadingMode.BUBBLE_ZOOM -> {
                        attachBubblesToAnalysis(
                            analysis = baseReanalyzed,
                            documentUri = state.documentUri,
                            pageIndex = state.currentPage,
                            bitmap = bmp,
                            direction = type.readingDirection,
                            lightweight = _uiState.value.lightweightBubbleMode
                        )
                    }
                    else -> baseReanalyzed
                }

                val totalSteps = countStepsForMode(reanalyzed, _uiState.value.readingMode)
                _uiState.update {
                    it.copy(
                        analysis = reanalyzed,
                        currentStepIndex = 0,
                        totalStepsOnPage = totalSteps,
                        hasCustomPanelsOnPage = !customPanels.isNullOrEmpty(),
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
        _uiState.update {
            it.copy(isFullPagePeek = !it.isFullPagePeek)
        }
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

    fun setDoubleTapZoomScale(scale: Float) {
        val sanitized = sanitizeDoubleTapZoomScale(scale)
        _uiState.update { it.copy(doubleTapZoomScale = sanitized) }
        viewModelScope.launch { repository.setDoubleTapZoomScale(sanitized) }
    }

    fun setPageTurnAnimation(animation: PageTurnAnimation) {
        _uiState.update { it.copy(pageTurnAnimation = animation) }
        viewModelScope.launch { repository.setPageTurnAnimation(animation) }
    }

    fun setPanelTransitionAnimated(animated: Boolean) {
        _uiState.update { it.copy(panelTransitionAnimated = animated) }
        viewModelScope.launch { repository.setPanelTransitionAnimated(animated) }
    }

    fun setEInkMode(enabled: Boolean) {
        _uiState.update { it.copy(eInkMode = enabled) }
        viewModelScope.launch { repository.setEInkMode(enabled) }
    }

    fun setKeepScreenOn(enabled: Boolean) {
        _uiState.update { it.copy(keepScreenOn = enabled) }
        viewModelScope.launch { repository.setKeepScreenOn(enabled) }
    }

    fun setLightweightBubbleMode(enabled: Boolean) {
        _uiState.update { it.copy(lightweightBubbleMode = enabled) }
        viewModelScope.launch { repository.setLightweightBubbleMode(enabled) }
    }

    fun getCachedPageThumbnail(pageIndex: Int): Bitmap? {
        val docUri = activeSession?.documentUri ?: _uiState.value.documentUri
        if (docUri.isBlank()) return null
        return repository.getCachedThumbnailBitmap(docUri, pageIndex)
    }

    suspend fun loadPageThumbnail(pageIndex: Int): Bitmap? {
        val session = activeSession ?: return null
        return repository.decodePageThumbnail(session, pageIndex)
    }

    fun clearDirectionToast() {
        _uiState.update { it.copy(directionToastMessage = null) }
    }

    fun enterPanelEditMode() {
        val state = _uiState.value
        if (state.readingMode != ReadingMode.PANEL_BY_PANEL || state.bitmap == null || state.isLoading) {
            return
        }
        val basePanels = state.analysis?.panels
            ?.map { it.bounds.clamped() }
            ?.takeIf { it.isNotEmpty() }
            ?: listOf(NormalizedRect(0.05f, 0.05f, 0.95f, 0.95f))

        val activePanelIndex = state.analysis?.panelSteps
            ?.getOrNull(state.currentStepIndex)
            ?.panelIndex
            ?.coerceIn(0, basePanels.lastIndex)
            ?: 0

        _uiState.update {
            it.copy(
                isEditingPanels = true,
                editablePanels = basePanels,
                selectedEditPanelIndex = activePanelIndex,
                hasPendingRedetectClear = false,
                isRedetectingPanels = false,
                isFullPagePeek = false
            )
        }
    }

    fun closePanelEditMode() {
        _uiState.update {
            it.copy(
                isEditingPanels = false,
                editablePanels = emptyList(),
                selectedEditPanelIndex = -1,
                hasPendingRedetectClear = false,
                isRedetectingPanels = false
            )
        }
    }

    fun selectEditPanel(index: Int) {
        _uiState.update { state ->
            if (index in state.editablePanels.indices) {
                state.copy(selectedEditPanelIndex = index)
            } else {
                state
            }
        }
    }

    fun updateEditPanel(index: Int, updated: NormalizedRect) {
        val clamped = clampPanelMinSize(updated, minSize = 0.04f)
        _uiState.update { state ->
            if (index !in state.editablePanels.indices) return@update state
            val mutable = state.editablePanels.toMutableList()
            mutable[index] = clamped
            state.copy(
                editablePanels = mutable,
                selectedEditPanelIndex = index,
                hasPendingRedetectClear = false
            )
        }
    }

    fun addEditPanel(newRect: NormalizedRect) {
        val clamped = newRect.clamped()
        if (clamped.width < 0.04f || clamped.height < 0.04f) return
        _uiState.update { state ->
            val combined = state.editablePanels + clamped
            val sorted = PanelAndBubbleDetector.sortNormalizedRectsHierarchical(
                combined,
                state.comicType.readingDirection
            )
            val newSelected = sorted.indexOfFirst {
                it == clamped
            }.let { if (it >= 0) it else sorted.lastIndex }
            state.copy(
                editablePanels = sorted,
                selectedEditPanelIndex = newSelected,
                hasPendingRedetectClear = false
            )
        }
    }

    fun nudgeSelectedPanel(dx: Float, dy: Float) {
        _uiState.update { state ->
            val idx = state.selectedEditPanelIndex
            val current = state.editablePanels.getOrNull(idx) ?: return@update state
            val w = current.width.coerceAtLeast(0.04f)
            val h = current.height.coerceAtLeast(0.04f)
            val newL = (current.left + dx).coerceIn(0f, (1f - w).coerceAtLeast(0f))
            val newT = (current.top + dy).coerceIn(0f, (1f - h).coerceAtLeast(0f))
            val moved = NormalizedRect(
                left = newL,
                top = newT,
                right = (newL + w).coerceAtMost(1f),
                bottom = (newT + h).coerceAtMost(1f)
            )
            val mutable = state.editablePanels.toMutableList()
            mutable[idx] = moved
            state.copy(
                editablePanels = mutable,
                hasPendingRedetectClear = false
            )
        }
    }

    fun scaleSelectedPanel(factor: Float) {
        _uiState.update { state ->
            val idx = state.selectedEditPanelIndex
            val current = state.editablePanels.getOrNull(idx) ?: return@update state
            val minDim = 0.05f
            val w = current.width.coerceAtLeast(minDim)
            val h = current.height.coerceAtLeast(minDim)
            val minFactor = max(minDim / w, minDim / h).coerceAtMost(1f)
            val maxFactor = min(1f / w, 1f / h).coerceAtLeast(1f)
            val safeFactor = if (factor < 1f) {
                factor.coerceAtLeast(minFactor)
            } else {
                factor.coerceAtMost(maxFactor)
            }
            val newW = (w * safeFactor).coerceIn(minDim, 1f)
            val newH = (h * safeFactor).coerceIn(minDim, 1f)
            val newL = (current.centerX - newW * 0.5f).coerceIn(0f, (1f - newW).coerceAtLeast(0f))
            val newT = (current.centerY - newH * 0.5f).coerceIn(0f, (1f - newH).coerceAtLeast(0f))
            val scaled = NormalizedRect(
                left = newL,
                top = newT,
                right = (newL + newW).coerceAtMost(1f),
                bottom = (newT + newH).coerceAtMost(1f)
            )
            val mutable = state.editablePanels.toMutableList()
            mutable[idx] = scaled
            state.copy(
                editablePanels = mutable,
                hasPendingRedetectClear = false
            )
        }
    }

    fun deleteSelectedPanel() {
        _uiState.update { state ->
            val idx = state.selectedEditPanelIndex
            if (idx !in state.editablePanels.indices) return@update state
            val mutable = state.editablePanels.toMutableList()
            mutable.removeAt(idx)
            val nextSelected = if (mutable.isEmpty()) -1 else idx.coerceAtMost(mutable.lastIndex)
            state.copy(
                editablePanels = mutable,
                selectedEditPanelIndex = nextSelected,
                hasPendingRedetectClear = false
            )
        }
    }

    fun moveSelectedPanelOrder(delta: Int) {
        _uiState.update { state ->
            val idx = state.selectedEditPanelIndex
            val targetIdx = idx + delta
            if (idx !in state.editablePanels.indices || targetIdx !in state.editablePanels.indices) {
                return@update state
            }
            val mutable = state.editablePanels.toMutableList()
            val item = mutable.removeAt(idx)
            mutable.add(targetIdx, item)
            state.copy(
                editablePanels = mutable,
                selectedEditPanelIndex = targetIdx,
                hasPendingRedetectClear = false
            )
        }
    }

    fun redetectPanelsInEditor() {
        val state = _uiState.value
        val bmp = state.bitmap
        if (!state.isEditingPanels || bmp == null || bmp.isRecycled || state.isRedetectingPanels) {
            return
        }
        _uiState.update { it.copy(isRedetectingPanels = true) }
        viewModelScope.launch {
            try {
                val fresh = detector.analyzePage(
                    bitmap = bmp,
                    pageIndex = state.currentPage,
                    comicType = state.comicType,
                    customPanels = null,
                    forceAutoDetect = true
                )
                val freshRects = fresh.panels.map { it.bounds.clamped() }
                _uiState.update {
                    it.copy(
                        editablePanels = freshRects,
                        selectedEditPanelIndex = if (freshRects.isNotEmpty()) 0 else -1,
                        hasPendingRedetectClear = true,
                        isRedetectingPanels = false
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                _uiState.update { it.copy(isRedetectingPanels = false) }
            }
        }
    }

    fun saveEditedPanels() {
        val state = _uiState.value
        val bmp = state.bitmap ?: return
        if (bmp.isRecycled || !state.isEditingPanels) return

        val cleanedPanels = state.editablePanels
            .map { clampPanelMinSize(it, minSize = 0.04f) }
            .filter { it.width >= 0.03f && it.height >= 0.03f }

        if (!state.hasPendingRedetectClear && cleanedPanels.isEmpty()) {
            _uiState.update {
                it.copy(directionToastMessage = "Add at least one panel or tap Redetect")
            }
            return
        }

        _uiState.update { it.copy(isRedetectingPanels = true) }
        viewModelScope.launch {
            try {
                val clearCustom = state.hasPendingRedetectClear
                if (state.documentUri.isNotBlank()) {
                    if (clearCustom) {
                        repository.clearCustomPagePanels(state.documentUri, state.currentPage)
                    } else {
                        repository.saveCustomPagePanels(state.documentUri, state.currentPage, cleanedPanels)
                    }
                }

                val rebuilt = detector.analyzePage(
                    bitmap = bmp,
                    pageIndex = state.currentPage,
                    comicType = state.comicType,
                    customPanels = if (clearCustom) null else cleanedPanels,
                    forceAutoDetect = clearCustom
                )
                val totalSteps = countStepsForMode(rebuilt, _uiState.value.readingMode)
                val selectedPanelIdx = state.selectedEditPanelIndex
                    .coerceIn(0, (rebuilt.panels.size - 1).coerceAtLeast(0))
                val targetStep = rebuilt.panelSteps
                    .indexOfFirst { !it.isFullPageOverview && it.panelIndex == selectedPanelIdx }
                    .let { if (it >= 0) it else 0 }
                    .coerceIn(0, (totalSteps - 1).coerceAtLeast(0))

                _uiState.update {
                    it.copy(
                        analysis = rebuilt,
                        currentStepIndex = targetStep,
                        totalStepsOnPage = totalSteps,
                        hasCustomPanelsOnPage = !clearCustom,
                        isEditingPanels = false,
                        editablePanels = emptyList(),
                        selectedEditPanelIndex = -1,
                        hasPendingRedetectClear = false,
                        isRedetectingPanels = false,
                        directionToastMessage = if (clearCustom) {
                            "Panels reset to auto-detect"
                        } else {
                            "Panels saved (${rebuilt.panels.size})"
                        }
                    )
                }
                persistProgress(state.currentPage, targetStep, state.pageCount)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isRedetectingPanels = false,
                        directionToastMessage = e.localizedMessage ?: "Failed to save panels"
                    )
                }
            }
        }
    }

    private fun clampPanelMinSize(rect: NormalizedRect, minSize: Float): NormalizedRect {
        var l = rect.left.coerceIn(0f, 1f - minSize)
        var t = rect.top.coerceIn(0f, 1f - minSize)
        var r = rect.right.coerceIn(l + minSize, 1f)
        var b = rect.bottom.coerceIn(t + minSize, 1f)
        if (r - l < minSize) {
            l = (r - minSize).coerceAtLeast(0f)
            r = (l + minSize).coerceAtMost(1f)
        }
        if (b - t < minSize) {
            t = (b - minSize).coerceAtLeast(0f)
            b = (t + minSize).coerceAtMost(1f)
        }
        return NormalizedRect(l, t, r, b)
    }

    private fun ensureBubblesForCurrentPage() {
        val snapshot = _uiState.value
        val bmp = snapshot.bitmap ?: return
        if (bmp.isRecycled) return
        val baseAnalysis = snapshot.analysis ?: return
        val docUri = snapshot.documentUri
        val pageIdx = snapshot.currentPage

        bubbleDetectJob?.cancel()
        bubbleDetectJob = viewModelScope.launch {
            try {
                val updated = attachBubblesToAnalysis(
                    analysis = baseAnalysis,
                    documentUri = docUri,
                    pageIndex = pageIdx,
                    bitmap = bmp,
                    direction = _uiState.value.comicType.readingDirection,
                    lightweight = _uiState.value.lightweightBubbleMode
                )
                val latest = _uiState.value
                if (latest.currentPage != pageIdx || latest.documentUri != docUri) return@launch
                val totalSteps = countStepsForMode(updated, latest.readingMode)
                val resolvedStep = (latest.currentStepIndex + pendingAnalysisStepDelta)
                    .coerceIn(0, (totalSteps - 1).coerceAtLeast(0))
                pendingAnalysisStepDelta = 0
                _uiState.update {
                    it.copy(
                        analysis = updated,
                        currentStepIndex = resolvedStep,
                        totalStepsOnPage = totalSteps,
                        isAnalyzing = false
                    )
                }
                if (resolvedStep != latest.currentStepIndex) {
                    schedulePersistProgress(pageIdx, resolvedStep, latest.pageCount)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                pendingAnalysisStepDelta = 0
                _uiState.update { it.copy(isAnalyzing = false) }
            }
        }
    }

    private suspend fun attachBubblesToAnalysis(
        analysis: PageAnalysisResult,
        documentUri: String,
        pageIndex: Int,
        bitmap: Bitmap,
        direction: ReadingDirection,
        lightweight: Boolean
    ): PageAnalysisResult {
        val cachedBoxes = if (documentUri.isNotBlank()) {
            runCatching { repository.getDetectedPageBubbles(documentUri, pageIndex) }.getOrNull()
        } else {
            null
        }
        val rawBoxes = if (cachedBoxes != null) {
            cachedBoxes
        } else {
            val result = runCatching {
                bubbleDetector.detectBubbles(bitmap, forceLightweight = lightweight)
            }.getOrNull()
            if (result != null && result.modelLoaded && documentUri.isNotBlank()) {
                runCatching {
                    repository.saveDetectedPageBubbles(
                        documentUri = documentUri,
                        pageIndex = pageIndex,
                        boxes = result.boxes,
                        resolutionUsed = result.resolutionUsed
                    )
                }
            }
            result?.boxes.orEmpty()
        }
        return buildBubbleSortedAnalysis(
            base = analysis,
            rawBoxes = rawBoxes,
            direction = direction
        )
    }

    private fun buildBubbleSortedAnalysis(
        base: PageAnalysisResult,
        rawBoxes: List<NormalizedRect>,
        direction: ReadingDirection
    ): PageAnalysisResult {
        val orderedBoxes = BubbleDetector.sortBubblesByReadingDirection(rawBoxes, direction)
        val detectedBubbles = orderedBoxes.mapIndexed { idx, rect ->
            DetectedBubble(index = idx, bounds = rect)
        }
        val steps = BubbleDetector.buildBubbleSteps(detectedBubbles)
        return base.copy(
            rawBubbleBoxes = rawBoxes,
            bubbles = detectedBubbles,
            bubbleSteps = steps,
            bubblesAnalyzed = true
        )
    }

    private fun countStepsForMode(analysis: PageAnalysisResult, mode: ReadingMode): Int {
        return when (mode) {
            ReadingMode.FULL_PAGE -> 1
            ReadingMode.PANEL_BY_PANEL -> analysis.panelSteps.size.coerceAtLeast(1)
            ReadingMode.BUBBLE_ZOOM -> analysis.bubbleSteps.size.coerceAtLeast(1)
        }
    }

    private fun schedulePersistProgress(page: Int, stepIndex: Int, pageCount: Int) {
        persistJob?.cancel()
        persistJob = viewModelScope.launch {
            persistProgress(page, stepIndex, pageCount)
        }
    }

    private suspend fun persistProgress(page: Int, stepIndex: Int, pageCount: Int) {
        val uri = _uiState.value.documentUri
        if (uri.isNotBlank() && pageCount > 0) {
            repository.updateReadingProgress(uri, page, stepIndex, pageCount)
        }
    }
}
