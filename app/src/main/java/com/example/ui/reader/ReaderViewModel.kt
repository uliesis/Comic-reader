package com.example.ui.reader

import android.app.Application
import android.graphics.Bitmap
import android.os.SystemClock
import android.util.Log
import androidx.annotation.StringRes
import androidx.compose.runtime.Immutable
import androidx.compose.ui.geometry.Offset
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.R
import com.example.data.archive.OpenedBookSession
import com.example.data.library.ReadingSessionTimeTracker
import com.example.data.library.ReadingStatsCalculator
import com.example.data.local.DEFAULT_DOUBLE_TAP_ZOOM_SCALE
import com.example.data.local.PageBookmarkEntity
import com.example.data.local.ReaderPreferences
import com.example.data.local.sanitizeDoubleTapZoomScale
import com.example.data.local.UserIdiomEntity
import com.example.data.repository.LibraryRepository
import com.example.data.translation.DetectedPageOcrResult
import com.example.data.translation.MlKitPageTranslationBackend
import com.example.data.translation.OfflineModelMissingException
import com.example.data.translation.PageTranslationBackend
import com.example.data.translation.PageTranslationUiState
import com.example.data.translation.TranslatedPageOverlay
import com.example.data.translation.TranslationGlossaryManager
import com.example.data.translation.TranslationLanguage
import com.example.data.translation.TranslationProgressEvent
import com.example.data.vision.PanelAndBubbleDetector
import java.util.Locale
import com.example.model.ArchiveFormat
import com.example.model.ComicType
import com.example.model.FullPageFitMode
import com.example.model.NormalizedRect
import com.example.model.PageAnalysisResult
import com.example.model.PageTurnAnimation
import com.example.model.PanelSwipeAction
import com.example.model.ReadingMode
import com.example.model.ScanEnhancementUtils
import com.example.model.ScanPreset
import com.example.ui.i18n.AppLocaleManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.max
import kotlin.math.min

@Immutable
data class ZoomState(
    val scale: Float = 1.0f,
    val offset: Offset = Offset.Zero
)

@Immutable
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
    val showPanelGuides: Boolean = true,
    val dimOutsidePanel: Boolean = true,
    val autoRotateWidePanels: Boolean = false,
    val panelSwipeAction: PanelSwipeAction = PanelSwipeAction.CHANGE_PANEL,
    val doubleTapZoomScale: Float = DEFAULT_DOUBLE_TAP_ZOOM_SCALE,
    val pageTurnAnimation: PageTurnAnimation = PageTurnAnimation.BOOK_FLIP,
    val panelTransitionAnimated: Boolean = true,
    val preferBubbleZoomGuidedMode: Boolean = false,
    val eInkMode: Boolean = false,
    val keepScreenOn: Boolean = true,
    val autoPageBackgroundColor: Boolean = true,
    val autoMarginCrop: Boolean = false,
    val isFullPagePeek: Boolean = false,
    val directionToastMessage: String? = null,
    val isEditingPanels: Boolean = false,
    val isEditingBubbles: Boolean = false,
    val editablePanels: List<NormalizedRect> = emptyList(),
    val selectedEditPanelIndex: Int = -1,
    val hasPendingRedetectClear: Boolean = false,
    val isRedetectingPanels: Boolean = false,
    val hasCustomPanelsOnPage: Boolean = false,
    val hasCustomBubblesOnPage: Boolean = false,
    val hasCustomCover: Boolean = false,
    val scanPreset: ScanPreset = ScanPreset.ORIGINAL,
    val scanContrast: Float = ScanEnhancementUtils.DEFAULT_CONTRAST,
    val sharpenedBitmap: Bitmap? = null,
    val fullPageFitMode: FullPageFitMode = FullPageFitMode.FIT_PAGE,
    val twoPageLandscapeEnabled: Boolean = true,
    val alwaysShowInPairs: Boolean = true,
    val isTwoPageSpreadActive: Boolean = false,
    val activeSpread: SpreadSlot? = null,
    val spreadSecondaryBitmap: Bitmap? = null,
    val adjacentPrevSpread: SpreadSlot? = null,
    val adjacentPrevSpreadPrimaryBitmap: Bitmap? = null,
    val adjacentPrevSpreadSecondaryBitmap: Bitmap? = null,
    val adjacentNextSpread: SpreadSlot? = null,
    val adjacentNextSpreadPrimaryBitmap: Bitmap? = null,
    val adjacentNextSpreadSecondaryBitmap: Bitmap? = null,
    val spreadPanelSteps: List<SpreadPanelStep> = emptyList(),
    val currentSpreadStepIndex: Int = 0,
    val endOfComicCard: EndOfComicCardState = EndOfComicCardState(),
    val translation: PageTranslationUiState = PageTranslationUiState(),
    val pageTranslations: Map<Int, TranslatedPageOverlay> = emptyMap(),
    val hiddenTranslationPages: Set<Int> = emptySet(),
    val userIdiomsForCurrentPair: List<UserIdiomEntity> = emptyList(),
    val bookmarks: List<PageBookmarkEntity> = emptyList(),
    val bookmarkedPages: Set<Int> = emptySet()
) {
    val activePageOverlay: TranslatedPageOverlay?
        get() = pageTranslations[currentPage]

    val isTranslationVisibleOnCurrentPage: Boolean
        get() = activePageOverlay != null && currentPage !in hiddenTranslationPages
}

class ReaderViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = LibraryRepository(application)
    private val detector = PanelAndBubbleDetector(application)
    private val database = com.example.data.local.AppDatabase.getInstance(application)
    private val collectionDao = database.collectionDao()
    private val userIdiomDao = database.userIdiomDao()
    private val glossaryManager = TranslationGlossaryManager(application, userIdiomDao)

    private fun str(@StringRes resId: Int, vararg args: Any): String =
        AppLocaleManager.getString(getApplication(), resId, *args)

    private val _uiState = MutableStateFlow(ReaderUiState())
    val uiState: StateFlow<ReaderUiState> = _uiState.asStateFlow()

    private val _pageZoomStates = MutableStateFlow<Map<Int, ZoomState>>(emptyMap())
    val pageZoomStates: StateFlow<Map<Int, ZoomState>> = _pageZoomStates.asStateFlow()
    private var lastZoomPageIndex: Int = -1

    private var activeSession: OpenedBookSession? = null
    private var pageLoadJob: Job? = null
    private var preloadJob: Job? = null
    private var analysisJob: Job? = null
    private var highResJob: Job? = null
    private var sharpenJob: Job? = null
    private var persistJob: Job? = null
    private var statsTickerJob: Job? = null
    private var linkedReadingConfirmJob: Job? = null
    private var pendingAnalysisStepDelta: Int = 0
    private var configuredGuidedMode: ReadingMode = ReadingMode.PANEL_BY_PANEL
    private var lastGuidedPage: Int = -1
    private var lastGuidedStepIndex: Int = 0

    private val statsIoExceptionHandler = CoroutineExceptionHandler { _, throwable ->
        Log.e("PanelFlowStats", "Uncaught error in statsIoScope", throwable)
    }
    private val statsIoScope = CoroutineScope(SupervisorJob() + Dispatchers.IO + statsIoExceptionHandler)
    private val statsJobLock = Any()
    private var lastStatsJob: Job? = null
    private val timeTracker = ReadingSessionTimeTracker()
    private var trackedBookUri: String? = null
    private var trackedDayKey: String? = null
    private val countedPagesToday = HashSet<Int>()
    private var trackedBookKnownFinished: Boolean = false
    private var lastTrackedPageIndex: Int = -1
    @Volatile
    private var isReaderInForeground: Boolean = true
    internal var currentTimeMsProvider: () -> Long = { System.currentTimeMillis() }
    internal var linkedReadingConfirmDelayMs: Long = 3_000L

    @Volatile
    private var viewportWidthPx: Int = 1440
    @Volatile
    private var viewportHeightPx: Int = 2160
    private val widePageIndices = mutableSetOf<Int>()
    private val spreadAnalysisCache = mutableMapOf<Int, PageAnalysisResult>()
    private val rawBubbleCache = mutableMapOf<Int, List<NormalizedRect>>()
    private val customBubblePages = mutableSetOf<Int>()
    private var spreadSyncJob: Job? = null
    private var endOfComicJob: Job? = null

    private fun ReadingMode.isGuidedStepMode(): Boolean =
        this == ReadingMode.PANEL_BY_PANEL || this == ReadingMode.BUBBLE_ZOOM

    internal var translationBackend: PageTranslationBackend = MlKitPageTranslationBackend(glossaryManager)
    private val pageOcrCache = mutableMapOf<String, DetectedPageOcrResult>()
    private val translatedOverlayCache = mutableMapOf<String, TranslatedPageOverlay>()
    private var translationDetectJob: Job? = null
    private var translationRunJob: Job? = null
    private var translationPreloadJob: Job? = null
    private var userIdiomsObserveJob: Job? = null
    private var bookmarksObserveJob: Job? = null
    private var observedIdiomsPairKey: String? = null
    private var hasUserPickedTargetLanguage: Boolean = false

    init {
        refreshUserIdiomsObserver()
        viewModelScope.launch {
            repository.preferences.collect { prefs: ReaderPreferences ->
                val wasLandscapeTwoPage = _uiState.value.twoPageLandscapeEnabled
                configuredGuidedMode = if (prefs.preferBubbleZoomGuidedMode) {
                    ReadingMode.BUBBLE_ZOOM
                } else {
                    ReadingMode.PANEL_BY_PANEL
                }
                _uiState.update {
                    it.copy(
                        showPanelGuides = prefs.showPanelGuides,
                        dimOutsidePanel = prefs.dimOutsidePanel,
                        autoRotateWidePanels = prefs.autoRotateWidePanels,
                        panelSwipeAction = prefs.panelSwipeAction,
                        doubleTapZoomScale = prefs.doubleTapZoomScale,
                        pageTurnAnimation = prefs.pageTurnAnimation,
                        panelTransitionAnimated = prefs.panelTransitionAnimated,
                        preferBubbleZoomGuidedMode = prefs.preferBubbleZoomGuidedMode,
                        eInkMode = prefs.eInkMode,
                        keepScreenOn = prefs.keepScreenOn,
                        autoPageBackgroundColor = prefs.autoPageBackgroundColor,
                        autoMarginCrop = prefs.autoMarginCrop,
                        fullPageFitMode = prefs.fullPageFitMode,
                        twoPageLandscapeEnabled = prefs.twoPageLandscapeEnabled,
                        alwaysShowInPairs = prefs.alwaysShowInPairs,
                        translation = it.translation.copy(
                            autoTranslateEnabled = prefs.autoTranslateEnabled
                        )
                    )
                }
                if (wasLandscapeTwoPage != prefs.twoPageLandscapeEnabled && activeSession != null) {
                    refreshSpreadStateForCurrentContext()
                }
            }
        }
    }

    override fun onCleared() {
        flushActiveReadingTime(SystemClock.elapsedRealtime(), pauseForeground = true)
        statsTickerJob?.cancel()
        linkedReadingConfirmJob?.cancel()
        pageLoadJob?.cancel()
        preloadJob?.cancel()
        analysisJob?.cancel()
        highResJob?.cancel()
        sharpenJob?.cancel()
        persistJob?.cancel()
        translationDetectJob?.cancel()
        translationRunJob?.cancel()
        translationPreloadJob?.cancel()
        userIdiomsObserveJob?.cancel()
        bookmarksObserveJob?.cancel()
        activeSession?.close()
        activeSession = null
        super.onCleared()
    }

    fun onReaderForegroundChanged(inForeground: Boolean) {
        isReaderInForeground = inForeground
        val nowElapsed = SystemClock.elapsedRealtime()
        if (inForeground) {
            timeTracker.onForegroundChanged(true, nowElapsed)
            startStatsTicker()
        } else {
            linkedReadingConfirmJob?.cancel()
            linkedReadingConfirmJob = null
            statsTickerJob?.cancel()
            statsTickerJob = null
            flushActiveReadingTime(nowElapsed, pauseForeground = true)
        }
    }

    fun noteReadingActivity() {
        timeTracker.noteActivity(SystemClock.elapsedRealtime())
    }

    private fun startStatsTicker() {
        if (statsTickerJob?.isActive == true) return
        statsTickerJob = viewModelScope.launch {
            while (isActive) {
                delay(5_000L)
                val nowElapsed = SystemClock.elapsedRealtime()
                val pending = timeTracker.settlePending(nowElapsed)
                if (pending >= 10_000L) {
                    val delta = timeTracker.drainPending(nowElapsed)
                    dispatchReadingTimeRecord(delta)
                }
            }
        }
    }

    private fun flushActiveReadingTime(nowElapsed: Long, pauseForeground: Boolean) {
        val delta = if (pauseForeground) {
            timeTracker.onForegroundChanged(false, nowElapsed)
        } else {
            timeTracker.drainPending(nowElapsed)
        }
        dispatchReadingTimeRecord(delta)
    }

    private fun enqueueStatsIo(block: suspend () -> Unit): Job {
        synchronized(statsJobLock) {
            val prev = lastStatsJob
            val next = statsIoScope.launch {
                try {
                    prev?.join()
                } catch (_: Throwable) {
                }
                try {
                    block()
                } catch (e: CancellationException) {
                    throw e
                } catch (t: Throwable) {
                    Log.e("PanelFlowStats", "Stats IO write failed", t)
                }
            }
            lastStatsJob = next
            return next
        }
    }

    internal suspend fun awaitStatsWritesForTest() {
        while (true) {
            val current = synchronized(statsJobLock) { lastStatsJob } ?: return
            current.join()
            val latest = synchronized(statsJobLock) { lastStatsJob }
            if (latest === current || latest == null) return
        }
    }

    private fun dispatchReadingTimeRecord(deltaTimeMs: Long) {
        if (deltaTimeMs <= 0L) return
        val snapshot = _uiState.value
        val uri = activeSession?.documentUri ?: snapshot.documentUri
        if (uri.isBlank() || snapshot.errorMessage != null) return
        val title = snapshot.title
        val pageCount = (activeSession?.pageCount ?: snapshot.pageCount).coerceAtLeast(0)
        val eventTimeMs = currentTimeMsProvider()
        enqueueStatsIo {
            repository.recordReadingStatsEvent(
                documentUri = uri,
                fallbackTitle = title,
                totalPages = pageCount,
                deltaPagesRead = 0,
                deltaTimeMs = deltaTimeMs,
                reachedLastPage = false,
                eventTimestampMs = eventTimeMs
            )
        }
    }

    fun updateViewportSize(widthPx: Int, heightPx: Int) {
        if (widthPx > 0 && heightPx > 0) {
            val prevLandscape = viewportWidthPx > viewportHeightPx
            val nextLandscape = widthPx > heightPx
            viewportWidthPx = widthPx
            viewportHeightPx = heightPx
            if (prevLandscape != nextLandscape && activeSession != null) {
                refreshSpreadStateForCurrentContext()
            }
        }
    }

    private fun isLandscapeTwoPageActiveNow(twoPageEnabled: Boolean = _uiState.value.twoPageLandscapeEnabled): Boolean {
        return twoPageEnabled &&
            _uiState.value.readingMode != ReadingMode.VERTICAL_SCROLL &&
            viewportWidthPx > viewportHeightPx &&
            _uiState.value.pageCount > 0
    }

    private fun refreshSpreadStateForCurrentContext() {
        val session = activeSession ?: return
        val snapshot = _uiState.value
        val activeNow = isLandscapeTwoPageActiveNow(snapshot.twoPageLandscapeEnabled)
        if (!activeNow) {
            val prevSpreadStep = snapshot.spreadPanelSteps.getOrNull(snapshot.currentSpreadStepIndex)
            val targetPage = prevSpreadStep?.sourcePageIndex ?: snapshot.currentPage
            val targetStep = prevSpreadStep?.sourceStepIndex ?: snapshot.currentStepIndex
            val safeTargetPage = targetPage.coerceIn(0, (session.pageCount - 1).coerceAtLeast(0))
            onActivePageChangedForZoom(safeTargetPage)
            _uiState.update {
                it.copy(
                    isTwoPageSpreadActive = false,
                    activeSpread = null,
                    spreadSecondaryBitmap = null,
                    adjacentPrevSpread = null,
                    adjacentPrevSpreadPrimaryBitmap = null,
                    adjacentPrevSpreadSecondaryBitmap = null,
                    adjacentNextSpread = null,
                    adjacentNextSpreadPrimaryBitmap = null,
                    adjacentNextSpreadSecondaryBitmap = null,
                    spreadPanelSteps = emptyList(),
                    currentSpreadStepIndex = 0,
                    currentPage = safeTargetPage,
                    currentStepIndex = targetStep
                )
            }
            if (targetPage != snapshot.currentPage) {
                pageLoadJob?.cancel()
                pageLoadJob = viewModelScope.launch {
                    loadPageInternal(session, targetPage, targetStep = targetStep)
                }
            } else {
                preloadAdjacentPages(session, targetPage)
            }
            return
        }

        spreadSyncJob?.cancel()
        spreadSyncJob = viewModelScope.launch {
            syncSpreadForCurrentPage(
                session = session,
                primaryPage = snapshot.currentPage,
                primaryAnalysis = snapshot.analysis,
                targetPageStepIndex = snapshot.currentStepIndex
            )
        }
    }

    private suspend fun syncSpreadForCurrentPage(
        session: OpenedBookSession,
        primaryPage: Int,
        primaryAnalysis: PageAnalysisResult?,
        targetPageStepIndex: Int,
        landOnLastStep: Boolean = false
    ) {
        val snapshot = _uiState.value
        if (!isLandscapeTwoPageActiveNow(snapshot.twoPageLandscapeEnabled)) {
            _uiState.update {
                it.copy(
                    isTwoPageSpreadActive = false,
                    activeSpread = null,
                    spreadSecondaryBitmap = null,
                    adjacentPrevSpread = null,
                    adjacentPrevSpreadPrimaryBitmap = null,
                    adjacentPrevSpreadSecondaryBitmap = null,
                    adjacentNextSpread = null,
                    adjacentNextSpreadPrimaryBitmap = null,
                    adjacentNextSpreadSecondaryBitmap = null,
                    spreadPanelSteps = emptyList(),
                    currentSpreadStepIndex = 0
                )
            }
            return
        }

        val spread = SpreadLayoutCalculator.findSpreadForPage(
            pageIndex = primaryPage,
            pageCount = session.pageCount,
            comicType = snapshot.comicType,
            widePageIndices = widePageIndices
        )
        if (spread == null) return

        val secPage = if (spread.primaryPageIndex == primaryPage) {
            spread.secondaryPageIndex
        } else {
            spread.primaryPageIndex
        }?.takeIf { it != primaryPage && it in 0 until session.pageCount }

        val needHighRes = snapshot.readingMode.isGuidedStepMode() &&
            session.detectedFormat != ArchiveFormat.PDF
        val secBmp = if (secPage != null) {
            val cachedSec = repository.getCachedPageBitmap(session, secPage)?.takeIf { !it.isRecycled }
            if (cachedSec != null && !needHighRes) {
                cachedSec
            } else {
                try {
                    repository.decodePage(
                        session = session,
                        pageIndex = secPage,
                        targetWidth = viewportWidthPx,
                        targetHeight = viewportHeightPx,
                        highRes = needHighRes
                    )
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Throwable) {
                    null
                }
            }
        } else {
            null
        }

        if (secPage != null && secBmp != null && !secBmp.isRecycled &&
            SpreadLayoutCalculator.isWideSpreadDimensions(secBmp.width, secBmp.height)
        ) {
            // Recompute spread if secondary page turned out to be a wide double-page image
            widePageIndices.add(secPage)
            val recomputed = SpreadLayoutCalculator.findSpreadForPage(
                pageIndex = primaryPage,
                pageCount = session.pageCount,
                comicType = snapshot.comicType,
                widePageIndices = widePageIndices
            )
            if (recomputed != null && recomputed != spread) {
                syncSpreadForCurrentPage(session, primaryPage, primaryAnalysis, targetPageStepIndex, landOnLastStep)
                return
            }
        }

        val spreadSteps: List<SpreadPanelStep> = if (snapshot.readingMode.isGuidedStepMode()) {
            val wantBubbles = snapshot.readingMode == ReadingMode.BUBBLE_ZOOM
            val primaryPageIdx = spread.primaryPageIndex
            val secondaryPageIdx = spread.secondaryPageIndex
            val priAnalysis = when {
                primaryPageIdx == primaryPage && primaryAnalysis != null -> primaryAnalysis
                else -> getOrAnalyzePageForSpread(session, primaryPageIdx, snapshot.comicType, wantBubbles = wantBubbles)
            }
            val secAnalysis = when {
                secondaryPageIdx == null -> null
                secondaryPageIdx == primaryPage && primaryAnalysis != null -> primaryAnalysis
                else -> getOrAnalyzePageForSpread(session, secondaryPageIdx, snapshot.comicType, secBmp, wantBubbles = wantBubbles)
            }
            if (wantBubbles) {
                SpreadLayoutCalculator.buildSpreadPanelSteps(
                    spread = spread,
                    primaryAnalysis = priAnalysis,
                    secondaryAnalysis = secAnalysis,
                    stepsSelector = { it.bubbleSteps },
                    includeTrailingOverview = true
                )
            } else {
                SpreadLayoutCalculator.buildSpreadPanelSteps(spread, priAnalysis, secAnalysis)
            }
        } else {
            emptyList()
        }

        val spreadStepIdx = when {
            spreadSteps.isEmpty() -> 0
            landOnLastStep -> spreadSteps.lastIndex
            else -> SpreadLayoutCalculator.findSpreadStepIndexForPageStep(
                spreadSteps = spreadSteps,
                pageIndex = primaryPage,
                stepIndexOnPage = targetPageStepIndex
            )
        }

        // Check any already-cached neighbor pages so adjacent spreads already reflect wide double pages
        for (probeIdx in (primaryPage - 2)..(primaryPage + 2)) {
            if (probeIdx in 0 until session.pageCount) {
                val cachedProbe = repository.getCachedPageBitmap(session, probeIdx)
                if (cachedProbe != null && !cachedProbe.isRecycled) {
                    if (SpreadLayoutCalculator.isWideSpreadDimensions(cachedProbe.width, cachedProbe.height)) {
                        widePageIndices.add(probeIdx)
                    } else {
                        widePageIndices.remove(probeIdx)
                    }
                }
            }
        }

        val allSpreads = SpreadLayoutCalculator.buildSpreads(
            pageCount = session.pageCount,
            comicType = snapshot.comicType,
            widePageIndices = widePageIndices
        )
        val resolvedSpread = allSpreads.firstOrNull { primaryPage in it.readingOrderPages } ?: spread
        val prevSpread = allSpreads.getOrNull(resolvedSpread.spreadIndex - 1)
        val nextSpread = allSpreads.getOrNull(resolvedSpread.spreadIndex + 1)
        val prevSpreadPriBmp = prevSpread?.primaryPageIndex?.let { repository.getCachedPageBitmap(session, it) }
        val prevSpreadSecBmp = prevSpread?.secondaryPageIndex?.let { repository.getCachedPageBitmap(session, it) }
        val nextSpreadPriBmp = nextSpread?.primaryPageIndex?.let { repository.getCachedPageBitmap(session, it) }
        val nextSpreadSecBmp = nextSpread?.secondaryPageIndex?.let { repository.getCachedPageBitmap(session, it) }

        _uiState.update { cur ->
            val keepPrevPri = if (cur.adjacentPrevSpread == prevSpread) cur.adjacentPrevSpreadPrimaryBitmap?.takeIf { !it.isRecycled } else null
            val keepPrevSec = if (cur.adjacentPrevSpread == prevSpread) cur.adjacentPrevSpreadSecondaryBitmap?.takeIf { !it.isRecycled } else null
            val keepNextPri = if (cur.adjacentNextSpread == nextSpread) cur.adjacentNextSpreadPrimaryBitmap?.takeIf { !it.isRecycled } else null
            val keepNextSec = if (cur.adjacentNextSpread == nextSpread) cur.adjacentNextSpreadSecondaryBitmap?.takeIf { !it.isRecycled } else null
            cur.copy(
                isTwoPageSpreadActive = true,
                activeSpread = resolvedSpread,
                spreadSecondaryBitmap = if (resolvedSpread.isPaired) secBmp else null,
                adjacentPrevSpread = prevSpread,
                adjacentPrevSpreadPrimaryBitmap = prevSpreadPriBmp ?: keepPrevPri,
                adjacentPrevSpreadSecondaryBitmap = prevSpreadSecBmp ?: keepPrevSec,
                adjacentNextSpread = nextSpread,
                adjacentNextSpreadPrimaryBitmap = nextSpreadPriBmp ?: keepNextPri,
                adjacentNextSpreadSecondaryBitmap = nextSpreadSecBmp ?: keepNextSec,
                spreadPanelSteps = spreadSteps,
                currentSpreadStepIndex = spreadStepIdx
            )
        }
        preloadAdjacentPages(session, primaryPage)
    }

    private suspend fun getOrAnalyzePageForSpread(
        session: OpenedBookSession,
        pageIndex: Int,
        comicType: ComicType,
        predecodedBitmap: Bitmap? = null,
        wantBubbles: Boolean = false
    ): PageAnalysisResult? {
        val cachedAnalysis = spreadAnalysisCache[pageIndex]?.takeIf { it.readingDirection == comicType.readingDirection }
        val bmp = predecodedBitmap ?: if (cachedAnalysis == null || (wantBubbles && !rawBubbleCache.containsKey(pageIndex))) {
            try {
                repository.decodePage(
                    session = session,
                    pageIndex = pageIndex,
                    targetWidth = viewportWidthPx,
                    targetHeight = viewportHeightPx,
                    highRes = session.detectedFormat != ArchiveFormat.PDF
                )
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                null
            }
        } else {
            null
        }

        if (cachedAnalysis != null) {
            if (wantBubbles && !rawBubbleCache.containsKey(pageIndex) && bmp != null && !bmp.isRecycled) {
                val (bubbles, isCustomBubbles) = resolveBubblesForPage(session.documentUri, pageIndex, bmp, wantBubbles = true)
                val updated = detector.applyBubblesToAnalysis(cachedAnalysis, bubbles, isCustomBubbles = isCustomBubbles)
                spreadAnalysisCache[pageIndex] = updated
                return updated
            }
            return cachedAnalysis
        }

        if (bmp == null) return null

        val custom = repository.getCustomPagePanels(session.documentUri, pageIndex)
        val (resolvedBubbles, isCustomBubbles) = resolveBubblesForPage(session.documentUri, pageIndex, bmp, wantBubbles = wantBubbles)
        val result = if (!custom.isNullOrEmpty()) {
            withContext(Dispatchers.Default) {
                detector.buildAnalysisFromRects(
                    pageIndex,
                    bmp.width,
                    bmp.height,
                    custom,
                    comicType,
                    isCustom = true,
                    predetectedBubbles = resolvedBubbles,
                    isCustomBubbles = isCustomBubbles
                )
            }
        } else {
            val cached = repository.getCachedDetectedPanels(
                session.documentUri,
                session.fileSizeBytes,
                session.lastModifiedAt,
                pageIndex
            )
            if (!cached.isNullOrEmpty()) {
                withContext(Dispatchers.Default) {
                    detector.buildAnalysisFromRects(
                        pageIndex,
                        bmp.width,
                        bmp.height,
                        cached,
                        comicType,
                        isCustom = false,
                        predetectedBubbles = resolvedBubbles,
                        isCustomBubbles = isCustomBubbles
                    )
                }
            } else {
                try {
                    detector.analyzePage(
                        bitmap = bmp,
                        pageIndex = pageIndex,
                        comicType = comicType,
                        customPanels = null,
                        detectBubbles = false,
                        predetectedBubbles = resolvedBubbles,
                        isCustomBubbles = isCustomBubbles
                    ).also { detected ->
                        repository.saveCachedDetectedPanels(
                            session.documentUri,
                            session.fileSizeBytes,
                            session.lastModifiedAt,
                            pageIndex,
                            detected.panels.map { it.bounds }
                        )
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Throwable) {
                    detector.buildAnalysisFromRects(
                        pageIndex,
                        bmp.width,
                        bmp.height,
                        emptyList(),
                        comicType,
                        isCustom = false,
                        predetectedBubbles = resolvedBubbles,
                        isCustomBubbles = isCustomBubbles
                    )
                }
            }
        }
        spreadAnalysisCache[pageIndex] = result
        return result
    }

    private suspend fun resolveBubblesForPage(
        documentUri: String,
        pageIndex: Int,
        bitmap: Bitmap,
        wantBubbles: Boolean
    ): Pair<List<NormalizedRect>, Boolean> {
        rawBubbleCache[pageIndex]?.let { cached ->
            return cached to (pageIndex in customBubblePages)
        }
        if (documentUri.isNotBlank()) {
            val customBubbles = try {
                repository.getCustomPageBubbles(documentUri, pageIndex)
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                android.util.Log.e("PanelFlowBookmarks", "Failed to get custom page bubbles for $documentUri page $pageIndex", t)
                null
            }
            if (customBubbles != null) {
                rawBubbleCache[pageIndex] = customBubbles
                customBubblePages.add(pageIndex)
                return customBubbles to true
            }
        }
        if (!wantBubbles) {
            return emptyList<NormalizedRect>() to false
        }
        val detected = runCatching { detector.detectBubbles(bitmap) }.getOrDefault(emptyList())
        rawBubbleCache[pageIndex] = detected
        customBubblePages.remove(pageIndex)
        return detected to false
    }

    fun requestHighResForZoom(pageIndex: Int) {
        val session = activeSession ?: return
        if (pageIndex != _uiState.value.currentPage || _uiState.value.isLoading) return
        if (highResJob?.isActive == true) return
        highResJob = viewModelScope.launch {
            try {
                val hiBmp = repository.decodePage(
                    session = session,
                    pageIndex = pageIndex,
                    targetWidth = viewportWidthPx,
                    targetHeight = viewportHeightPx,
                    highRes = true
                )
                if (_uiState.value.currentPage == pageIndex && !hiBmp.isRecycled) {
                    _uiState.update { it.copy(bitmap = hiBmp, sharpenedBitmap = null) }
                    scheduleSharpenCurrentPage(pageIndex, hiBmp)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
            }
        }
    }

    fun loadBook(documentUri: String, initialPageOverride: Int? = null) {
        val validOverride = initialPageOverride?.takeIf { it >= 0 }
        if (activeSession?.documentUri == documentUri && _uiState.value.bitmap != null) {
            if (validOverride != null) {
                jumpToPage(validOverride)
            }
            return
        }
        if (_uiState.value.documentUri == documentUri && pageLoadJob?.isActive == true) {
            return
        }
        val previousUri = trackedBookUri
        if (previousUri != null && previousUri != documentUri) {
            val nowElapsed = SystemClock.elapsedRealtime()
            flushActiveReadingTime(nowElapsed, pauseForeground = false)
            timeTracker.reset(nowElapsed)
            trackedBookUri = null
            trackedDayKey = null
            countedPagesToday.clear()
            trackedBookKnownFinished = false
            lastTrackedPageIndex = -1
        }
        cancelActivePageWork()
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
                if (activeSession?.documentUri != documentUri) {
                    activeSession?.close()
                    activeSession = null
                }
                val session = repository.openBookSession(documentUri)
                activeSession = session

                val initialMode = book?.readingModeEnum() ?: prefs.defaultReadingMode
                val initialPreferBubbleZoom = when (initialMode) {
                    ReadingMode.BUBBLE_ZOOM -> true
                    ReadingMode.PANEL_BY_PANEL -> false
                    else -> prefs.preferBubbleZoomGuidedMode
                }
                configuredGuidedMode = if (initialPreferBubbleZoom) {
                    ReadingMode.BUBBLE_ZOOM
                } else {
                    ReadingMode.PANEL_BY_PANEL
                }
                lastGuidedPage = -1
                lastGuidedStepIndex = 0
                val initialType = book?.comicTypeEnum() ?: prefs.defaultComicType
                val requestedStartPage = validOverride ?: (book?.currentPage ?: 0)
                val initialPage = requestedStartPage.coerceIn(0, (session.pageCount - 1).coerceAtLeast(0))
                val initialStep = if (validOverride != null) 0 else (book?.currentPanelIndex ?: 0).coerceAtLeast(0)
                val initialScanPreset = book?.scanPresetEnum() ?: ScanPreset.ORIGINAL
                val initialScanContrast = ScanEnhancementUtils.sanitizeContrast(
                    book?.scanContrast ?: ScanEnhancementUtils.DEFAULT_CONTRAST
                )

                widePageIndices.clear()
                spreadAnalysisCache.clear()
                rawBubbleCache.clear()
                customBubblePages.clear()
                pageOcrCache.clear()
                translatedOverlayCache.clear()
                translationDetectJob?.cancel()
                translationRunJob?.cancel()
                translationPreloadJob?.cancel()
                _pageZoomStates.value = emptyMap()
                lastZoomPageIndex = -1
                onActivePageChangedForZoom(initialPage)
                _uiState.update {
                    it.copy(
                        title = book?.title ?: str(R.string.reader_default_title),
                        format = session.detectedFormat.name,
                        readingMode = initialMode,
                        comicType = initialType,
                        pageCount = session.pageCount,
                        currentPage = initialPage,
                        currentStepIndex = initialStep,
                        showPanelGuides = prefs.showPanelGuides,
                        dimOutsidePanel = prefs.dimOutsidePanel,
                        autoRotateWidePanels = prefs.autoRotateWidePanels,
                        panelSwipeAction = prefs.panelSwipeAction,
                        doubleTapZoomScale = prefs.doubleTapZoomScale,
                        pageTurnAnimation = prefs.pageTurnAnimation,
                        panelTransitionAnimated = prefs.panelTransitionAnimated,
                        preferBubbleZoomGuidedMode = initialPreferBubbleZoom,
                        eInkMode = prefs.eInkMode,
                        keepScreenOn = prefs.keepScreenOn,
                        autoPageBackgroundColor = prefs.autoPageBackgroundColor,
                        autoMarginCrop = prefs.autoMarginCrop,
                        hasCustomCover = book?.hasCustomCover ?: false,
                        scanPreset = initialScanPreset,
                        scanContrast = initialScanContrast,
                        sharpenedBitmap = null,
                        fullPageFitMode = prefs.fullPageFitMode,
                        twoPageLandscapeEnabled = prefs.twoPageLandscapeEnabled,
                        alwaysShowInPairs = prefs.alwaysShowInPairs,
                        endOfComicCard = EndOfComicCardState(),
                        translation = PageTranslationUiState(
                            targetLanguage = if (hasUserPickedTargetLanguage) {
                                it.translation.targetLanguage
                            } else {
                                TranslationLanguage.defaultTargetFor()
                            },
                            autoTranslateEnabled = prefs.autoTranslateEnabled
                        ),
                        pageTranslations = emptyMap(),
                        hiddenTranslationPages = emptySet(),
                        bookmarks = emptyList(),
                        bookmarkedPages = emptySet()
                    )
                }
                refreshUserIdiomsObserver()
                bookmarksObserveJob?.cancel()
                bookmarksObserveJob = viewModelScope.launch {
                    try {
                        repository.observeBookmarks(documentUri).collect { bookmarkList ->
                            val pageSet = bookmarkList.mapTo(LinkedHashSet()) { it.pageIndex }
                            _uiState.update { cur ->
                                if (cur.documentUri == documentUri) {
                                    cur.copy(bookmarks = bookmarkList, bookmarkedPages = pageSet)
                                } else {
                                    cur
                                }
                            }
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (t: Throwable) {
                        android.util.Log.e("PanelFlowBookmarks", "Failed to observe bookmarks for $documentUri", t)
                        _uiState.update { cur ->
                            if (cur.documentUri == documentUri) {
                                cur.copy(bookmarks = emptyList(), bookmarkedPages = emptySet())
                            } else {
                                cur
                            }
                        }
                    }
                }

                repository.ensureCleanStatsResetOnce()
                awaitStatsWritesForTest()
                val todayKey = ReadingStatsCalculator.formatDayKey(currentTimeMsProvider())
                val persistedPagesToday = repository.getCountedPagesForBookOnDay(documentUri, todayKey)
                val alreadyFinishedInHistory = repository.isBookFinishedInHistory(documentUri)
                trackedBookUri = documentUri
                trackedDayKey = todayKey
                countedPagesToday.clear()
                countedPagesToday.addAll(persistedPagesToday)
                trackedBookKnownFinished = alreadyFinishedInHistory
                lastTrackedPageIndex = -1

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
                        errorMessage = e.localizedMessage ?: str(R.string.reader_err_open_archive)
                    )
                }
            }
        }
    }

    private fun cancelActivePageWork() {
        pageLoadJob?.cancel()
        preloadJob?.cancel()
        analysisJob?.cancel()
        highResJob?.cancel()
        sharpenJob?.cancel()
        spreadSyncJob?.cancel()
        endOfComicJob?.cancel()
    }

    /**
     * Ensures the bitmap for [pageIndex] is decoded and present in the in-memory cache
     * without mutating [uiState] or showing a loading spinner, so double-buffered page turns
     * can keep the current page visible until the destination bitmap is ready.
     */
    suspend fun ensurePageBitmapReady(pageIndex: Int): Bitmap? {
        val session = activeSession ?: return null
        if (pageIndex !in 0 until session.pageCount) return null
        val cached = repository.getCachedPageBitmap(session, pageIndex)?.takeIf { !it.isRecycled }
        if (cached != null) {
            if (SpreadLayoutCalculator.isWideSpreadDimensions(cached.width, cached.height)) {
                widePageIndices.add(pageIndex)
            } else {
                widePageIndices.remove(pageIndex)
            }
            return cached
        }
        val needHighRes = _uiState.value.readingMode.isGuidedStepMode() &&
            session.detectedFormat != ArchiveFormat.PDF
        return try {
            val decoded = repository.decodePage(
                session = session,
                pageIndex = pageIndex,
                targetWidth = viewportWidthPx,
                targetHeight = viewportHeightPx,
                highRes = needHighRes
            )
            if (!decoded.isRecycled) {
                if (SpreadLayoutCalculator.isWideSpreadDimensions(decoded.width, decoded.height)) {
                    widePageIndices.add(pageIndex)
                } else {
                    widePageIndices.remove(pageIndex)
                }
                decoded
            } else {
                null
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            null
        }
    }

    private suspend fun loadPageInternal(
        session: OpenedBookSession,
        pageIndex: Int,
        targetStep: Int = 0,
        landOnLastStep: Boolean = false,
        isExplicitJumpToZero: Boolean = false
    ) {
        val safePage = pageIndex.coerceIn(0, (session.pageCount - 1).coerceAtLeast(0))
        pendingAnalysisStepDelta = 0
        preloadJob?.cancel()
        analysisJob?.cancel()
        highResJob?.cancel()
        sharpenJob?.cancel()

        try {
            val beforeSnapshot = _uiState.value
            val needHighRes = beforeSnapshot.readingMode.isGuidedStepMode() &&
                session.detectedFormat != ArchiveFormat.PDF
            val cachedPrimary = repository.getCachedPageBitmap(session, safePage)?.takeIf { !it.isRecycled }
            val bitmap = if (cachedPrimary != null && !needHighRes) {
                cachedPrimary
            } else {
                repository.decodePage(
                    session = session,
                    pageIndex = safePage,
                    targetWidth = viewportWidthPx,
                    targetHeight = viewportHeightPx,
                    highRes = needHighRes
                )
            }
            if (SpreadLayoutCalculator.isWideSpreadDimensions(bitmap.width, bitmap.height)) {
                widePageIndices.add(safePage)
            } else {
                widePageIndices.remove(safePage)
            }

            val refreshedPrev = if (safePage > 0) repository.getCachedPageBitmap(session, safePage - 1) else null
            val refreshedNext = if (safePage + 1 < session.pageCount) repository.getCachedPageBitmap(session, safePage + 1) else null
            val currentSnapshot = _uiState.value

            if (currentSnapshot.readingMode == ReadingMode.VERTICAL_SCROLL) {
                onActivePageChangedForZoom(safePage)
                _uiState.update {
                    it.copy(
                        currentPage = safePage,
                        bitmap = bitmap,
                        sharpenedBitmap = null,
                        adjacentPrevBitmap = refreshedPrev,
                        adjacentNextBitmap = refreshedNext,
                        analysis = null,
                        currentStepIndex = 0,
                        totalStepsOnPage = 1,
                        isLoading = false,
                        isAnalyzing = false,
                        isFullPagePeek = false,
                        isEditingPanels = false,
                        isEditingBubbles = false,
                        editablePanels = emptyList(),
                        selectedEditPanelIndex = -1,
                        hasPendingRedetectClear = false,
                        isRedetectingPanels = false,
                        hasCustomPanelsOnPage = false,
                        hasCustomBubblesOnPage = false,
                        errorMessage = null,
                        endOfComicCard = EndOfComicCardState(),
                        isTwoPageSpreadActive = false,
                        activeSpread = null,
                        spreadSecondaryBitmap = null,
                        adjacentPrevSpread = null,
                        adjacentPrevSpreadPrimaryBitmap = null,
                        adjacentPrevSpreadSecondaryBitmap = null,
                        adjacentNextSpread = null,
                        adjacentNextSpreadPrimaryBitmap = null,
                        adjacentNextSpreadSecondaryBitmap = null,
                        spreadPanelSteps = emptyList(),
                        currentSpreadStepIndex = 0
                    )
                }

                trackPageStatsIfNeeded(session, safePage, isExplicitJumpToZero)
                onPageActiveForTranslation(safePage)
                preloadAdjacentPages(session, safePage)
                persistProgress(safePage, 0, session.pageCount)
            } else if (currentSnapshot.readingMode == ReadingMode.FULL_PAGE) {
                val twoPageActive = isLandscapeTwoPageActiveNow(currentSnapshot.twoPageLandscapeEnabled)
                if (twoPageActive) {
                    // Probe cached neighbors so spread layout reflects known wide double-pages
                    for (probeIdx in (safePage - 2)..(safePage + 2)) {
                        if (probeIdx in 0 until session.pageCount) {
                            val cachedProbe = repository.getCachedPageBitmap(session, probeIdx)
                            if (cachedProbe != null && !cachedProbe.isRecycled) {
                                if (SpreadLayoutCalculator.isWideSpreadDimensions(cachedProbe.width, cachedProbe.height)) {
                                    widePageIndices.add(probeIdx)
                                } else {
                                    widePageIndices.remove(probeIdx)
                                }
                            }
                        }
                    }

                    var spread = SpreadLayoutCalculator.findSpreadForPage(
                        pageIndex = safePage,
                        pageCount = session.pageCount,
                        comicType = currentSnapshot.comicType,
                        widePageIndices = widePageIndices
                    )
                    val secPage = spread?.let {
                        if (it.primaryPageIndex == safePage) it.secondaryPageIndex else it.primaryPageIndex
                    }?.takeIf { it != safePage && it in 0 until session.pageCount }

                    var secBmp = if (secPage != null) {
                        val cachedSec = repository.getCachedPageBitmap(session, secPage)?.takeIf { !it.isRecycled }
                        cachedSec ?: try {
                            repository.decodePage(
                                session = session,
                                pageIndex = secPage,
                                targetWidth = viewportWidthPx,
                                targetHeight = viewportHeightPx,
                                highRes = false
                            )
                        } catch (e: CancellationException) {
                            throw e
                        } catch (_: Throwable) {
                            null
                        }
                    } else {
                        null
                    }

                    if (secPage != null && secBmp != null && !secBmp.isRecycled &&
                        SpreadLayoutCalculator.isWideSpreadDimensions(secBmp.width, secBmp.height)
                    ) {
                        widePageIndices.add(secPage)
                        spread = SpreadLayoutCalculator.findSpreadForPage(
                            pageIndex = safePage,
                            pageCount = session.pageCount,
                            comicType = currentSnapshot.comicType,
                            widePageIndices = widePageIndices
                        )
                        if (spread?.isPaired != true) {
                            secBmp = null
                        }
                    }

                    val allSpreads = SpreadLayoutCalculator.buildSpreads(
                        pageCount = session.pageCount,
                        comicType = currentSnapshot.comicType,
                        widePageIndices = widePageIndices
                    )
                    val resolvedSpread = allSpreads.firstOrNull { safePage in it.readingOrderPages } ?: spread
                    val prevSpread = resolvedSpread?.let { allSpreads.getOrNull(it.spreadIndex - 1) }
                    val nextSpread = resolvedSpread?.let { allSpreads.getOrNull(it.spreadIndex + 1) }
                    val prevSpreadPriBmp = prevSpread?.primaryPageIndex?.let { repository.getCachedPageBitmap(session, it) }
                    val prevSpreadSecBmp = prevSpread?.secondaryPageIndex?.let { repository.getCachedPageBitmap(session, it) }
                    val nextSpreadPriBmp = nextSpread?.primaryPageIndex?.let { repository.getCachedPageBitmap(session, it) }
                    val nextSpreadSecBmp = nextSpread?.secondaryPageIndex?.let { repository.getCachedPageBitmap(session, it) }

                    onActivePageChangedForZoom(safePage)
                    _uiState.update { cur ->
                        val keepPrevPri = if (cur.adjacentPrevSpread == prevSpread) cur.adjacentPrevSpreadPrimaryBitmap?.takeIf { !it.isRecycled } else null
                        val keepPrevSec = if (cur.adjacentPrevSpread == prevSpread) cur.adjacentPrevSpreadSecondaryBitmap?.takeIf { !it.isRecycled } else null
                        val keepNextPri = if (cur.adjacentNextSpread == nextSpread) cur.adjacentNextSpreadPrimaryBitmap?.takeIf { !it.isRecycled } else null
                        val keepNextSec = if (cur.adjacentNextSpread == nextSpread) cur.adjacentNextSpreadSecondaryBitmap?.takeIf { !it.isRecycled } else null
                        cur.copy(
                            currentPage = safePage,
                            bitmap = bitmap,
                            sharpenedBitmap = null,
                            adjacentPrevBitmap = refreshedPrev,
                            adjacentNextBitmap = refreshedNext,
                            analysis = null,
                            currentStepIndex = 0,
                            totalStepsOnPage = 1,
                            isLoading = false,
                            isAnalyzing = false,
                            isFullPagePeek = false,
                            isEditingPanels = false,
                            isEditingBubbles = false,
                            editablePanels = emptyList(),
                            selectedEditPanelIndex = -1,
                            hasPendingRedetectClear = false,
                            isRedetectingPanels = false,
                            hasCustomPanelsOnPage = false,
                            hasCustomBubblesOnPage = false,
                            errorMessage = null,
                            endOfComicCard = EndOfComicCardState(),
                            isTwoPageSpreadActive = true,
                            activeSpread = resolvedSpread,
                            spreadSecondaryBitmap = if (resolvedSpread?.isPaired == true) secBmp else null,
                            adjacentPrevSpread = prevSpread,
                            adjacentPrevSpreadPrimaryBitmap = prevSpreadPriBmp ?: keepPrevPri,
                            adjacentPrevSpreadSecondaryBitmap = prevSpreadSecBmp ?: keepPrevSec,
                            adjacentNextSpread = nextSpread,
                            adjacentNextSpreadPrimaryBitmap = nextSpreadPriBmp ?: keepNextPri,
                            adjacentNextSpreadSecondaryBitmap = nextSpreadSecBmp ?: keepNextSec,
                            spreadPanelSteps = emptyList(),
                            currentSpreadStepIndex = 0
                        )
                    }
                } else {
                    onActivePageChangedForZoom(safePage)
                    _uiState.update {
                        it.copy(
                            currentPage = safePage,
                            bitmap = bitmap,
                            sharpenedBitmap = null,
                            adjacentPrevBitmap = refreshedPrev,
                            adjacentNextBitmap = refreshedNext,
                            analysis = null,
                            currentStepIndex = 0,
                            totalStepsOnPage = 1,
                            isLoading = false,
                            isAnalyzing = false,
                            isFullPagePeek = false,
                            isEditingPanels = false,
                            isEditingBubbles = false,
                            editablePanels = emptyList(),
                            selectedEditPanelIndex = -1,
                            hasPendingRedetectClear = false,
                            isRedetectingPanels = false,
                            hasCustomPanelsOnPage = false,
                            hasCustomBubblesOnPage = false,
                            errorMessage = null,
                            endOfComicCard = EndOfComicCardState(),
                            isTwoPageSpreadActive = false,
                            activeSpread = null,
                            spreadSecondaryBitmap = null,
                            adjacentPrevSpread = null,
                            adjacentPrevSpreadPrimaryBitmap = null,
                            adjacentPrevSpreadSecondaryBitmap = null,
                            adjacentNextSpread = null,
                            adjacentNextSpreadPrimaryBitmap = null,
                            adjacentNextSpreadSecondaryBitmap = null,
                            spreadPanelSteps = emptyList(),
                            currentSpreadStepIndex = 0
                        )
                    }
                }

                trackPageStatsIfNeeded(session, safePage, isExplicitJumpToZero)
                onPageActiveForTranslation(safePage)
                scheduleSharpenCurrentPage(safePage, bitmap)
                preloadAdjacentPages(session, safePage)
                persistProgress(safePage, 0, session.pageCount)
            } else {
                onActivePageChangedForZoom(safePage)
                _uiState.update {
                    it.copy(
                        currentPage = safePage,
                        bitmap = bitmap,
                        sharpenedBitmap = null,
                        adjacentPrevBitmap = refreshedPrev,
                        adjacentNextBitmap = refreshedNext,
                        analysis = null,
                        currentStepIndex = 0,
                        totalStepsOnPage = 1,
                        isLoading = false,
                        isAnalyzing = true,
                        isFullPagePeek = false,
                        isEditingPanels = false,
                        isEditingBubbles = false,
                        editablePanels = emptyList(),
                        selectedEditPanelIndex = -1,
                        hasPendingRedetectClear = false,
                        isRedetectingPanels = false,
                        hasCustomPanelsOnPage = false,
                        hasCustomBubblesOnPage = false,
                        errorMessage = null,
                        endOfComicCard = EndOfComicCardState()
                    )
                }

                trackPageStatsIfNeeded(session, safePage, isExplicitJumpToZero)
                onPageActiveForTranslation(safePage)
                scheduleSharpenCurrentPage(safePage, bitmap)
                preloadAdjacentPages(session, safePage)
                runPanelAnalysisForPage(
                    session = session,
                    bitmap = bitmap,
                    pageIndex = safePage,
                    comicType = currentSnapshot.comicType,
                    targetStep = targetStep,
                    landOnLastStep = landOnLastStep
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            _uiState.update {
                it.copy(
                    isLoading = false,
                    isAnalyzing = false,
                    errorMessage = e.localizedMessage ?: str(R.string.reader_err_render_page, safePage + 1)
                )
            }
        }
    }

    private suspend fun runPanelAnalysisForPage(
        session: OpenedBookSession,
        bitmap: Bitmap,
        pageIndex: Int,
        comicType: ComicType,
        targetStep: Int = 0,
        landOnLastStep: Boolean = false
    ) {
        _uiState.update { it.copy(isAnalyzing = true) }

        val wantBubbles = _uiState.value.readingMode == ReadingMode.BUBBLE_ZOOM
        val (resolvedBubbles, isCustomBubbles) = resolveBubblesForPage(
            documentUri = session.documentUri,
            pageIndex = pageIndex,
            bitmap = bitmap,
            wantBubbles = wantBubbles
        )
        val customPanels = repository.getCustomPagePanels(session.documentUri, pageIndex)
        val analysis = if (!customPanels.isNullOrEmpty()) {
            withContext(Dispatchers.Default) {
                detector.buildAnalysisFromRects(
                    pageIndex = pageIndex,
                    imageWidth = bitmap.width,
                    imageHeight = bitmap.height,
                    rawRects = customPanels,
                    comicType = comicType,
                    isCustom = true,
                    predetectedBubbles = resolvedBubbles,
                    isCustomBubbles = isCustomBubbles
                )
            }
        } else {
            val cachedDetected = repository.getCachedDetectedPanels(
                documentUri = session.documentUri,
                fileSizeBytes = session.fileSizeBytes,
                lastModifiedAt = session.lastModifiedAt,
                pageIndex = pageIndex
            )
            if (!cachedDetected.isNullOrEmpty()) {
                withContext(Dispatchers.Default) {
                    detector.buildAnalysisFromRects(
                        pageIndex = pageIndex,
                        imageWidth = bitmap.width,
                        imageHeight = bitmap.height,
                        rawRects = cachedDetected,
                        comicType = comicType,
                        isCustom = false,
                        predetectedBubbles = resolvedBubbles,
                        isCustomBubbles = isCustomBubbles
                    )
                }
            } else {
                val detected = try {
                    detector.analyzePage(
                        bitmap = bitmap,
                        pageIndex = pageIndex,
                        comicType = comicType,
                        customPanels = null,
                        detectBubbles = false,
                        predetectedBubbles = resolvedBubbles,
                        isCustomBubbles = isCustomBubbles
                    )
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Throwable) {
                    detector.buildAnalysisFromRects(
                        pageIndex = pageIndex,
                        imageWidth = bitmap.width,
                        imageHeight = bitmap.height,
                        rawRects = emptyList(),
                        comicType = comicType,
                        isCustom = false,
                        predetectedBubbles = resolvedBubbles,
                        isCustomBubbles = isCustomBubbles
                    )
                }
                repository.saveCachedDetectedPanels(
                    documentUri = session.documentUri,
                    fileSizeBytes = session.fileSizeBytes,
                    lastModifiedAt = session.lastModifiedAt,
                    pageIndex = pageIndex,
                    panels = detected.panels.map { it.bounds }
                )
                detected
            }
        }

        if (_uiState.value.currentPage != pageIndex) return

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

        spreadAnalysisCache[pageIndex] = analysis
        _uiState.update {
            it.copy(
                analysis = analysis,
                currentStepIndex = resolvedStep,
                totalStepsOnPage = totalSteps,
                hasCustomPanelsOnPage = !customPanels.isNullOrEmpty(),
                hasCustomBubblesOnPage = isCustomBubbles,
                isAnalyzing = false
            )
        }

        syncSpreadForCurrentPage(
            session = session,
            primaryPage = pageIndex,
            primaryAnalysis = analysis,
            targetPageStepIndex = resolvedStep,
            landOnLastStep = landOnLastStep
        )
        persistProgress(pageIndex, resolvedStep, session.pageCount)
    }

    /**
     * Preloads immediate next and previous pages/spreads in both reading directions so the
     * Play Books 3D flip backside is already available from the very first page turn.
     * Cancels cleanly if user flips pages rapidly.
     */
    private fun preloadAdjacentPages(session: OpenedBookSession, currentPage: Int) {
        preloadJob?.cancel()
        val snapshot = _uiState.value
        val isRar5 = session.rar5Handle() != null
        // On low-RAM e-ink devices in E-Ink mode (where page turns are instant with no flip),
        // avoid extra RAR5 decompression.
        if (isRar5 && snapshot.eInkMode) return

        val targetW = viewportWidthPx
        val targetH = viewportHeightPx
        val isPdf = session.detectedFormat == ArchiveFormat.PDF
        val useHighRes = !isPdf && !isRar5 &&
            snapshot.readingMode.isGuidedStepMode()
        val twoPageActive = isLandscapeTwoPageActiveNow(snapshot.twoPageLandscapeEnabled)
        val allSpreads = if (twoPageActive) {
            SpreadLayoutCalculator.buildSpreads(
                pageCount = session.pageCount,
                comicType = snapshot.comicType,
                widePageIndices = widePageIndices
            )
        } else {
            emptyList()
        }
        val curSpread = allSpreads.firstOrNull { currentPage in it.readingOrderPages }
        val prevSpread = curSpread?.let { allSpreads.getOrNull(it.spreadIndex - 1) }
        val nextSpread = curSpread?.let { allSpreads.getOrNull(it.spreadIndex + 1) }

        // Hydrate any already-cached neighbors synchronously so UI state has them immediately
        val cachedNextSingle = (currentPage + 1).takeIf { it < session.pageCount }?.let { repository.getCachedPageBitmap(session, it) }
        val cachedPrevSingle = (currentPage - 1).takeIf { it >= 0 }?.let { repository.getCachedPageBitmap(session, it) }
        val cachedPrevSpreadPri = prevSpread?.primaryPageIndex?.let { repository.getCachedPageBitmap(session, it) }
        val cachedPrevSpreadSec = prevSpread?.secondaryPageIndex?.let { repository.getCachedPageBitmap(session, it) }
        val cachedNextSpreadPri = nextSpread?.primaryPageIndex?.let { repository.getCachedPageBitmap(session, it) }
        val cachedNextSpreadSec = nextSpread?.secondaryPageIndex?.let { repository.getCachedPageBitmap(session, it) }
        if (cachedNextSingle != null || cachedPrevSingle != null ||
            cachedPrevSpreadPri != null || cachedPrevSpreadSec != null ||
            cachedNextSpreadPri != null || cachedNextSpreadSec != null
        ) {
            _uiState.update { cur ->
                if (cur.currentPage != currentPage) cur
                else cur.copy(
                    adjacentNextBitmap = cachedNextSingle ?: cur.adjacentNextBitmap,
                    adjacentPrevBitmap = cachedPrevSingle ?: cur.adjacentPrevBitmap,
                    adjacentPrevSpreadPrimaryBitmap = cachedPrevSpreadPri ?: cur.adjacentPrevSpreadPrimaryBitmap,
                    adjacentPrevSpreadSecondaryBitmap = cachedPrevSpreadSec ?: cur.adjacentPrevSpreadSecondaryBitmap,
                    adjacentNextSpreadPrimaryBitmap = cachedNextSpreadPri ?: cur.adjacentNextSpreadPrimaryBitmap,
                    adjacentNextSpreadSecondaryBitmap = cachedNextSpreadSec ?: cur.adjacentNextSpreadSecondaryBitmap
                )
            }
        }

        preloadJob = viewModelScope.launch {
            val rawTargets = buildList {
                if (twoPageActive) {
                    nextSpread?.readingOrderPages?.let { addAll(it) }
                    prevSpread?.readingOrderPages?.let { addAll(it) }
                }
                add(currentPage + 1)
                add(currentPage - 1)
                if (!isPdf && !isRar5) {
                    add(currentPage + 2)
                }
            }
            val targets = rawTargets
                .distinct()
                .filter { it in 0 until session.pageCount && it != currentPage }

            for (targetPage in targets) {
                ensureActive()
                if (_uiState.value.currentPage != currentPage) return@launch
                try {
                    val cachedTarget = repository.getCachedPageBitmap(session, targetPage)?.takeIf { !it.isRecycled }
                    val decoded = if (cachedTarget != null && !useHighRes) {
                        cachedTarget
                    } else {
                        repository.decodePage(
                            session = session,
                            pageIndex = targetPage,
                            targetWidth = targetW,
                            targetHeight = targetH,
                            highRes = useHighRes
                        )
                    }
                    if (_uiState.value.currentPage == currentPage) {
                        val isTargetWide = SpreadLayoutCalculator.isWideSpreadDimensions(decoded.width, decoded.height)
                        val wideChanged = if (isTargetWide) {
                            widePageIndices.add(targetPage)
                        } else {
                            widePageIndices.remove(targetPage)
                        }

                        val latestTwoPage = isLandscapeTwoPageActiveNow(_uiState.value.twoPageLandscapeEnabled)
                        val refreshedSpreads = if (latestTwoPage && wideChanged) {
                            SpreadLayoutCalculator.buildSpreads(
                                pageCount = session.pageCount,
                                comicType = _uiState.value.comicType,
                                widePageIndices = widePageIndices
                            )
                        } else {
                            allSpreads
                        }
                        val resolvedCurSpread = if (latestTwoPage) {
                            refreshedSpreads.firstOrNull { currentPage in it.readingOrderPages }
                        } else {
                            null
                        }
                        val resolvedPrevSpread = resolvedCurSpread?.let { refreshedSpreads.getOrNull(it.spreadIndex - 1) }
                        val resolvedNextSpread = resolvedCurSpread?.let { refreshedSpreads.getOrNull(it.spreadIndex + 1) }

                        _uiState.update { cur ->
                            val nextPrevPri = if (wideChanged) {
                                resolvedPrevSpread?.primaryPageIndex?.let { repository.getCachedPageBitmap(session, it) }
                            } else if (targetPage == resolvedPrevSpread?.primaryPageIndex) {
                                decoded
                            } else {
                                cur.adjacentPrevSpreadPrimaryBitmap
                            }
                            val nextPrevSec = if (wideChanged) {
                                resolvedPrevSpread?.secondaryPageIndex?.let { repository.getCachedPageBitmap(session, it) }
                            } else if (targetPage == resolvedPrevSpread?.secondaryPageIndex) {
                                decoded
                            } else {
                                cur.adjacentPrevSpreadSecondaryBitmap
                            }
                            val nextNextPri = if (wideChanged) {
                                resolvedNextSpread?.primaryPageIndex?.let { repository.getCachedPageBitmap(session, it) }
                            } else if (targetPage == resolvedNextSpread?.primaryPageIndex) {
                                decoded
                            } else {
                                cur.adjacentNextSpreadPrimaryBitmap
                            }
                            val nextNextSec = if (wideChanged) {
                                resolvedNextSpread?.secondaryPageIndex?.let { repository.getCachedPageBitmap(session, it) }
                            } else if (targetPage == resolvedNextSpread?.secondaryPageIndex) {
                                decoded
                            } else {
                                cur.adjacentNextSpreadSecondaryBitmap
                            }

                            cur.copy(
                                activeSpread = if (latestTwoPage && wideChanged && resolvedCurSpread != null) resolvedCurSpread else cur.activeSpread,
                                spreadSecondaryBitmap = if (latestTwoPage && wideChanged && resolvedCurSpread != null && !resolvedCurSpread.isPaired) null else cur.spreadSecondaryBitmap,
                                adjacentNextBitmap = if (targetPage == currentPage + 1) decoded else cur.adjacentNextBitmap,
                                adjacentPrevBitmap = if (targetPage == currentPage - 1) decoded else cur.adjacentPrevBitmap,
                                adjacentPrevSpread = if (latestTwoPage) resolvedPrevSpread else cur.adjacentPrevSpread,
                                adjacentPrevSpreadPrimaryBitmap = if (latestTwoPage) nextPrevPri else cur.adjacentPrevSpreadPrimaryBitmap,
                                adjacentPrevSpreadSecondaryBitmap = if (latestTwoPage) nextPrevSec else cur.adjacentPrevSpreadSecondaryBitmap,
                                adjacentNextSpread = if (latestTwoPage) resolvedNextSpread else cur.adjacentNextSpread,
                                adjacentNextSpreadPrimaryBitmap = if (latestTwoPage) nextNextPri else cur.adjacentNextSpreadPrimaryBitmap,
                                adjacentNextSpreadSecondaryBitmap = if (latestTwoPage) nextNextSec else cur.adjacentNextSpreadSecondaryBitmap
                            )
                        }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Throwable) {
                }
            }
        }
    }

    fun stepNext() {
        noteReadingActivity()
        val state = _uiState.value
        val session = activeSession ?: return

        if (state.isLoading) return
        if (state.isAnalyzing && state.readingMode.isGuidedStepMode()) {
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

        if (state.isTwoPageSpreadActive && state.activeSpread != null) {
            if (state.readingMode.isGuidedStepMode() && state.spreadPanelSteps.isNotEmpty()) {
                if (state.currentSpreadStepIndex + 1 < state.spreadPanelSteps.size) {
                    val nextSpreadIdx = state.currentSpreadStepIndex + 1
                    val nextStep = state.spreadPanelSteps[nextSpreadIdx]
                    _uiState.update {
                        it.copy(
                            currentSpreadStepIndex = nextSpreadIdx,
                            currentStepIndex = nextStep.sourceStepIndex
                        )
                    }
                    schedulePersistProgress(nextStep.sourcePageIndex, nextStep.sourceStepIndex, state.pageCount)
                    return
                }
            }
            val spreads = SpreadLayoutCalculator.buildSpreads(state.pageCount, state.comicType, widePageIndices)
            val nextSpread = spreads.getOrNull(state.activeSpread.spreadIndex + 1)
            if (nextSpread != null) {
                pageLoadJob?.cancel()
                pageLoadJob = viewModelScope.launch {
                    loadPageInternal(session, nextSpread.primaryPageIndex, targetStep = 0)
                }
            } else {
                showEndOfComicCard()
            }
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
        } else {
            showEndOfComicCard()
        }
    }

    fun stepPrevious() {
        noteReadingActivity()
        val state = _uiState.value
        val session = activeSession ?: return

        if (state.isLoading) return
        if (state.isAnalyzing && state.readingMode.isGuidedStepMode()) {
            if (pendingAnalysisStepDelta > -1) {
                pendingAnalysisStepDelta -= 1
            }
            return
        }

        if (state.isFullPagePeek) {
            _uiState.update { it.copy(isFullPagePeek = false) }
            return
        }

        if (state.isTwoPageSpreadActive && state.activeSpread != null) {
            if (state.readingMode.isGuidedStepMode() && state.spreadPanelSteps.isNotEmpty()) {
                if (state.currentSpreadStepIndex > 0) {
                    val prevSpreadIdx = state.currentSpreadStepIndex - 1
                    val prevStep = state.spreadPanelSteps[prevSpreadIdx]
                    _uiState.update {
                        it.copy(
                            currentSpreadStepIndex = prevSpreadIdx,
                            currentStepIndex = prevStep.sourceStepIndex
                        )
                    }
                    schedulePersistProgress(prevStep.sourcePageIndex, prevStep.sourceStepIndex, state.pageCount)
                    return
                }
            }
            val spreads = SpreadLayoutCalculator.buildSpreads(state.pageCount, state.comicType, widePageIndices)
            val prevSpread = spreads.getOrNull(state.activeSpread.spreadIndex - 1)
            if (prevSpread != null) {
                pageLoadJob?.cancel()
                pageLoadJob = viewModelScope.launch {
                    loadPageInternal(session, prevSpread.primaryPageIndex, landOnLastStep = true)
                }
            }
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

    fun selectGuidedStep(stepIndex: Int, isSpreadStep: Boolean = false) {
        noteReadingActivity()
        val state = _uiState.value
        if (state.isLoading || state.isAnalyzing) return
        if (!state.readingMode.isGuidedStepMode()) return

        if (isSpreadStep && state.isTwoPageSpreadActive && state.spreadPanelSteps.isNotEmpty()) {
            val clampedSpreadIdx = stepIndex.coerceIn(0, state.spreadPanelSteps.lastIndex)
            val targetStep = state.spreadPanelSteps[clampedSpreadIdx]
            _uiState.update {
                it.copy(
                    currentSpreadStepIndex = clampedSpreadIdx,
                    currentStepIndex = targetStep.sourceStepIndex,
                    isFullPagePeek = false
                )
            }
            schedulePersistProgress(targetStep.sourcePageIndex, targetStep.sourceStepIndex, state.pageCount)
            return
        }

        val total = state.totalStepsOnPage.coerceAtLeast(1)
        val clampedStep = stepIndex.coerceIn(0, total - 1)
        _uiState.update {
            it.copy(
                currentStepIndex = clampedStep,
                isFullPagePeek = false
            )
        }
        schedulePersistProgress(state.currentPage, clampedStep, state.pageCount)
    }

    fun turnPageNext() {
        noteReadingActivity()
        val state = _uiState.value
        val session = activeSession ?: return
        if (state.isLoading) return
        if (state.isTwoPageSpreadActive && state.activeSpread != null) {
            val spreads = SpreadLayoutCalculator.buildSpreads(state.pageCount, state.comicType, widePageIndices)
            val nextSpread = spreads.getOrNull(state.activeSpread.spreadIndex + 1)
            if (nextSpread == null) {
                showEndOfComicCard()
                return
            }
            pageLoadJob?.cancel()
            pageLoadJob = viewModelScope.launch {
                loadPageInternal(session, nextSpread.primaryPageIndex, targetStep = 0)
            }
            return
        }
        if (state.currentPage + 1 >= state.pageCount) {
            showEndOfComicCard()
            return
        }
        pageLoadJob?.cancel()
        pageLoadJob = viewModelScope.launch {
            loadPageInternal(session, state.currentPage + 1, targetStep = 0)
        }
    }

    fun turnPagePrevious() {
        noteReadingActivity()
        val state = _uiState.value
        val session = activeSession ?: return
        if (state.isLoading) return
        if (state.isTwoPageSpreadActive && state.activeSpread != null) {
            val spreads = SpreadLayoutCalculator.buildSpreads(state.pageCount, state.comicType, widePageIndices)
            val prevSpread = spreads.getOrNull(state.activeSpread.spreadIndex - 1) ?: return
            pageLoadJob?.cancel()
            pageLoadJob = viewModelScope.launch {
                loadPageInternal(session, prevSpread.primaryPageIndex, targetStep = 0)
            }
            return
        }
        if (state.currentPage <= 0) return
        pageLoadJob?.cancel()
        pageLoadJob = viewModelScope.launch {
            loadPageInternal(session, state.currentPage - 1, targetStep = 0)
        }
    }

    fun jumpToPage(pageIndex: Int) {
        noteReadingActivity()
        val session = activeSession ?: return
        val clamped = pageIndex.coerceIn(0, (session.pageCount - 1).coerceAtLeast(0))
        if (clamped == _uiState.value.currentPage) return
        pageLoadJob?.cancel()
        pageLoadJob = viewModelScope.launch {
            loadPageInternal(
                session = session,
                pageIndex = clamped,
                targetStep = 0,
                isExplicitJumpToZero = (clamped == 0)
            )
        }
    }

    fun setReadingMode(requestedMode: ReadingMode) {
        val state = _uiState.value
        val previousMode = state.readingMode
        val targetMode = requestedMode
        if (previousMode == targetMode) return

        if (targetMode.isGuidedStepMode()) {
            val nextPreferBubble = (targetMode == ReadingMode.BUBBLE_ZOOM)
            configuredGuidedMode = targetMode
            viewModelScope.launch {
                repository.setPreferBubbleZoomGuidedMode(nextPreferBubble)
            }
        }

        if (previousMode.isGuidedStepMode() && !targetMode.isGuidedStepMode()) {
            lastGuidedPage = state.currentPage
            lastGuidedStepIndex = state.currentStepIndex
        }

        val analysis = state.analysis
        val mappedStep = if (analysis != null) {
            when (targetMode) {
                ReadingMode.FULL_PAGE, ReadingMode.VERTICAL_SCROLL -> 0
                ReadingMode.PANEL_BY_PANEL -> {
                    if (previousMode != ReadingMode.PANEL_BY_PANEL && lastGuidedPage == state.currentPage) {
                        lastGuidedStepIndex.coerceIn(0, (analysis.panelSteps.size - 1).coerceAtLeast(0))
                    } else {
                        0
                    }
                }
                ReadingMode.BUBBLE_ZOOM -> {
                    if (!previousMode.isGuidedStepMode() && lastGuidedPage == state.currentPage) {
                        lastGuidedStepIndex.coerceIn(0, (analysis.bubbleSteps.size - 1).coerceAtLeast(0))
                    } else {
                        0
                    }
                }
            }
        } else {
            0
        }
        val totalSteps = if (analysis != null) countStepsForMode(analysis, targetMode) else 1

        if (targetMode == ReadingMode.VERTICAL_SCROLL) {
            analysisJob?.cancel()
            spreadSyncJob?.cancel()
        }

        val session = activeSession
        val bmp = state.bitmap
        val willRunAnalysisNow = previousMode != ReadingMode.VERTICAL_SCROLL &&
            targetMode.isGuidedStepMode() &&
            session != null &&
            bmp != null &&
            !bmp.isRecycled &&
            (analysis == null || (targetMode == ReadingMode.BUBBLE_ZOOM && !rawBubbleCache.containsKey(state.currentPage)))

        _uiState.update {
            it.copy(
                readingMode = targetMode,
                preferBubbleZoomGuidedMode = if (targetMode.isGuidedStepMode()) {
                    targetMode == ReadingMode.BUBBLE_ZOOM
                } else {
                    it.preferBubbleZoomGuidedMode
                },
                currentStepIndex = mappedStep,
                totalStepsOnPage = totalSteps,
                isAnalyzing = willRunAnalysisNow,
                isFullPagePeek = false,
                isEditingPanels = if (targetMode == previousMode) it.isEditingPanels else false,
                isEditingBubbles = if (targetMode == previousMode) it.isEditingBubbles else false,
                isTwoPageSpreadActive = if (targetMode == ReadingMode.VERTICAL_SCROLL) false else it.isTwoPageSpreadActive,
                activeSpread = if (targetMode == ReadingMode.VERTICAL_SCROLL) null else it.activeSpread,
                spreadSecondaryBitmap = if (targetMode == ReadingMode.VERTICAL_SCROLL) null else it.spreadSecondaryBitmap,
                adjacentPrevSpread = if (targetMode == ReadingMode.VERTICAL_SCROLL) null else it.adjacentPrevSpread,
                adjacentPrevSpreadPrimaryBitmap = if (targetMode == ReadingMode.VERTICAL_SCROLL) null else it.adjacentPrevSpreadPrimaryBitmap,
                adjacentPrevSpreadSecondaryBitmap = if (targetMode == ReadingMode.VERTICAL_SCROLL) null else it.adjacentPrevSpreadSecondaryBitmap,
                adjacentNextSpread = if (targetMode == ReadingMode.VERTICAL_SCROLL) null else it.adjacentNextSpread,
                adjacentNextSpreadPrimaryBitmap = if (targetMode == ReadingMode.VERTICAL_SCROLL) null else it.adjacentNextSpreadPrimaryBitmap,
                adjacentNextSpreadSecondaryBitmap = if (targetMode == ReadingMode.VERTICAL_SCROLL) null else it.adjacentNextSpreadSecondaryBitmap,
                spreadPanelSteps = if (targetMode.isGuidedStepMode()) it.spreadPanelSteps else emptyList(),
                currentSpreadStepIndex = if (targetMode.isGuidedStepMode()) it.currentSpreadStepIndex else 0
            )
        }
        if (previousMode == ReadingMode.VERTICAL_SCROLL && session != null) {
            pageLoadJob?.cancel()
            pageLoadJob = viewModelScope.launch {
                loadPageInternal(session, state.currentPage, targetStep = mappedStep)
            }
        } else if (targetMode.isGuidedStepMode() && session != null && bmp != null && !bmp.isRecycled) {
            requestHighResForZoom(state.currentPage)
            if (analysis == null) {
                analysisJob?.cancel()
                val desiredStep = if (lastGuidedPage == state.currentPage) lastGuidedStepIndex else 0
                analysisJob = viewModelScope.launch {
                    runPanelAnalysisForPage(
                        session = session,
                        bitmap = bmp,
                        pageIndex = state.currentPage,
                        comicType = state.comicType,
                        targetStep = desiredStep
                    )
                }
            } else if (targetMode == ReadingMode.BUBBLE_ZOOM && !rawBubbleCache.containsKey(state.currentPage)) {
                analysisJob?.cancel()
                val pageIdx = state.currentPage
                analysisJob = viewModelScope.launch {
                    _uiState.update { it.copy(isAnalyzing = true) }
                    val (rawBubbles, isCustomBubbles) = resolveBubblesForPage(
                        documentUri = session.documentUri,
                        pageIndex = pageIdx,
                        bitmap = bmp,
                        wantBubbles = true
                    )
                    if (_uiState.value.currentPage != pageIdx) return@launch
                    val enriched = detector.applyBubblesToAnalysis(analysis, rawBubbles, isCustomBubbles = isCustomBubbles)
                    spreadAnalysisCache[pageIdx] = enriched
                    val updatedTotal = countStepsForMode(enriched, ReadingMode.BUBBLE_ZOOM)
                    val desiredStep = if (!previousMode.isGuidedStepMode() && lastGuidedPage == pageIdx) {
                        lastGuidedStepIndex.coerceIn(0, (updatedTotal - 1).coerceAtLeast(0))
                    } else {
                        0
                    }
                    _uiState.update {
                        it.copy(
                            analysis = enriched,
                            currentStepIndex = desiredStep,
                            totalStepsOnPage = updatedTotal,
                            hasCustomBubblesOnPage = isCustomBubbles,
                            isAnalyzing = false
                        )
                    }
                    syncSpreadForCurrentPage(session, pageIdx, enriched, desiredStep, landOnLastStep = false)
                }
            } else {
                if (targetMode == ReadingMode.BUBBLE_ZOOM) {
                    _uiState.update {
                        it.copy(hasCustomBubblesOnPage = state.currentPage in customBubblePages)
                    }
                }
                refreshSpreadStateForCurrentContext()
            }
        } else if (targetMode == ReadingMode.FULL_PAGE && previousMode.isGuidedStepMode() && session != null) {
            refreshSpreadStateForCurrentContext()
        }

        viewModelScope.launch {
            if (state.documentUri.isNotBlank()) {
                repository.updateBookReadingSettings(
                    documentUri = state.documentUri,
                    readingMode = targetMode,
                    comicType = state.comicType,
                    scanPreset = state.scanPreset,
                    scanContrast = state.scanContrast
                )
                persistProgress(state.currentPage, mappedStep, state.pageCount)
            }
        }
    }

    fun togglePreferredGuidedMode() {
        val state = _uiState.value
        val nextPreferBubble = !state.preferBubbleZoomGuidedMode
        val nextGuidedMode = if (nextPreferBubble) ReadingMode.BUBBLE_ZOOM else ReadingMode.PANEL_BY_PANEL
        configuredGuidedMode = nextGuidedMode
        viewModelScope.launch {
            repository.setPreferBubbleZoomGuidedMode(nextPreferBubble)
        }
        if (state.readingMode.isGuidedStepMode()) {
            setReadingMode(nextGuidedMode)
            val banner = if (nextPreferBubble) {
                str(R.string.mode_bubble_zoom)
            } else {
                str(R.string.mode_panel_by_panel)
            }
            _uiState.update {
                it.copy(
                    preferBubbleZoomGuidedMode = nextPreferBubble,
                    directionToastMessage = banner
                )
            }
        } else {
            val banner = if (nextPreferBubble) {
                str(R.string.reader_toast_guided_toggle_bubble)
            } else {
                str(R.string.reader_toast_guided_toggle_panel)
            }
            _uiState.update {
                it.copy(
                    preferBubbleZoomGuidedMode = nextPreferBubble,
                    directionToastMessage = banner
                )
            }
        }
    }

    fun toggleConfiguredGuidedMode() {
        val state = _uiState.value
        val guidedTarget = if (state.preferBubbleZoomGuidedMode) {
            ReadingMode.BUBBLE_ZOOM
        } else {
            ReadingMode.PANEL_BY_PANEL
        }
        configuredGuidedMode = guidedTarget
        val targetMode = if (state.readingMode == ReadingMode.FULL_PAGE) {
            guidedTarget
        } else {
            ReadingMode.FULL_PAGE
        }
        setReadingMode(targetMode)
        val banner = when (targetMode) {
            ReadingMode.FULL_PAGE -> str(R.string.mode_full_page)
            ReadingMode.PANEL_BY_PANEL -> str(R.string.mode_panel_by_panel)
            ReadingMode.BUBBLE_ZOOM -> str(R.string.mode_bubble_zoom)
            ReadingMode.VERTICAL_SCROLL -> str(R.string.mode_vertical_scroll)
        }
        _uiState.update { it.copy(directionToastMessage = banner) }
    }

    fun setComicType(type: ComicType) {
        val state = _uiState.value
        if (state.comicType == type) return

        val banner = str(
            R.string.reader_banner_direction,
            str(type.labelRes),
            str(type.readingDirection.descriptionRes),
            type.readingDirection.arrowLabel
        )
        _uiState.update {
            it.copy(
                comicType = type,
                isFullPagePeek = false,
                directionToastMessage = banner
            )
        }

        viewModelScope.launch {
            if (state.documentUri.isNotBlank()) {
                repository.updateBookReadingSettings(
                    documentUri = state.documentUri,
                    readingMode = state.readingMode,
                    comicType = type,
                    scanPreset = state.scanPreset,
                    scanContrast = state.scanContrast
                )
            }
            val session = activeSession
            val bmp = state.bitmap
            if (state.readingMode.isGuidedStepMode() && session != null && bmp != null && !bmp.isRecycled) {
                analysisJob?.cancel()
                analysisJob = viewModelScope.launch {
                    runPanelAnalysisForPage(
                        session = session,
                        bitmap = bmp,
                        pageIndex = state.currentPage,
                        comicType = type,
                        targetStep = 0
                    )
                }
            } else if (session != null) {
                refreshSpreadStateForCurrentContext()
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

    fun setPanelSwipeAction(action: PanelSwipeAction) {
        _uiState.update { it.copy(panelSwipeAction = action) }
        viewModelScope.launch { repository.setPanelSwipeAction(action) }
    }

    fun updatePageZoomState(pageIndex: Int, zoomState: ZoomState) {
        val sanitizedScale = if (zoomState.scale.isFinite()) zoomState.scale.coerceIn(1.0f, 4.5f) else 1.0f
        val sanitizedOffset = if (sanitizedScale <= 1.01f) {
            Offset.Zero
        } else {
            Offset(
                x = if (zoomState.offset.x.isFinite()) zoomState.offset.x else 0f,
                y = if (zoomState.offset.y.isFinite()) zoomState.offset.y else 0f
            )
        }
        _pageZoomStates.update { current ->
            val next = ZoomState(sanitizedScale, sanitizedOffset)
            if (current[pageIndex] == next) current else current + (pageIndex to next)
        }
    }

    fun resetZoomForPage(pageIndex: Int) {
        _pageZoomStates.update { current ->
            val reset = ZoomState(scale = 1.0f, offset = Offset.Zero)
            if (current[pageIndex] == reset) current else current + (pageIndex to reset)
        }
    }

    private fun onActivePageChangedForZoom(newPageIndex: Int) {
        if (newPageIndex != lastZoomPageIndex) {
            lastZoomPageIndex = newPageIndex
            resetZoomForPage(newPageIndex)
        }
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
        _uiState.update {
            it.copy(
                eInkMode = enabled,
                sharpenedBitmap = if (enabled) null else it.sharpenedBitmap
            )
        }
        viewModelScope.launch { repository.setEInkMode(enabled) }
        if (!enabled) {
            val cur = _uiState.value
            val bmp = cur.bitmap
            if (bmp != null && !bmp.isRecycled) {
                scheduleSharpenCurrentPage(cur.currentPage, bmp)
            }
        }
    }

    fun setScanEnhancement(preset: ScanPreset, contrast: Float) {
        val sanitized = ScanEnhancementUtils.sanitizeContrast(contrast)
        val cur = _uiState.value
        if (cur.scanPreset == preset && kotlin.math.abs(cur.scanContrast - sanitized) < 0.005f) return

        _uiState.update {
            it.copy(
                scanPreset = preset,
                scanContrast = sanitized,
                sharpenedBitmap = if (preset == ScanPreset.CLEAN) it.sharpenedBitmap else null
            )
        }
        val bmp = cur.bitmap
        if (preset == ScanPreset.CLEAN && !cur.eInkMode && bmp != null && !bmp.isRecycled) {
            scheduleSharpenCurrentPage(cur.currentPage, bmp)
        } else {
            sharpenJob?.cancel()
        }
        viewModelScope.launch {
            if (cur.documentUri.isNotBlank()) {
                repository.updateBookReadingSettings(
                    documentUri = cur.documentUri,
                    readingMode = cur.readingMode,
                    comicType = cur.comicType,
                    scanPreset = preset,
                    scanContrast = sanitized
                )
            }
        }
    }

    private fun scheduleSharpenCurrentPage(pageIndex: Int, sourceBitmap: Bitmap) {
        sharpenJob?.cancel()
        val snapshot = _uiState.value
        if (snapshot.eInkMode || snapshot.scanPreset != ScanPreset.CLEAN || sourceBitmap.isRecycled) {
            return
        }
        sharpenJob = viewModelScope.launch {
            val sharpened = withContext(Dispatchers.Default) {
                ScanEnhancementUtils.applySubtleSharpen(sourceBitmap, ScanEnhancementUtils.CLEAN_SHARPNESS)
            }
            if (sharpened != null &&
                _uiState.value.currentPage == pageIndex &&
                !_uiState.value.eInkMode &&
                _uiState.value.scanPreset == ScanPreset.CLEAN
            ) {
                _uiState.update { it.copy(sharpenedBitmap = sharpened) }
            }
        }
    }

    fun setKeepScreenOn(enabled: Boolean) {
        _uiState.update { it.copy(keepScreenOn = enabled) }
        viewModelScope.launch { repository.setKeepScreenOn(enabled) }
    }

    fun setAutoPageBackgroundColor(enabled: Boolean) {
        _uiState.update { it.copy(autoPageBackgroundColor = enabled) }
        viewModelScope.launch { repository.setAutoPageBackgroundColor(enabled) }
    }

    fun setAutoMarginCrop(enabled: Boolean) {
        _uiState.update { it.copy(autoMarginCrop = enabled) }
        viewModelScope.launch { repository.setAutoMarginCrop(enabled) }
    }

    fun setFullPageFitMode(mode: FullPageFitMode) {
        _uiState.update { it.copy(fullPageFitMode = mode) }
        viewModelScope.launch { repository.setFullPageFitMode(mode) }
    }

    fun setTwoPageLandscapeEnabled(enabled: Boolean) {
        _uiState.update { it.copy(twoPageLandscapeEnabled = enabled) }
        viewModelScope.launch { repository.setTwoPageLandscapeEnabled(enabled) }
        refreshSpreadStateForCurrentContext()
    }

    fun dismissEndOfComicCard() {
        endOfComicJob?.cancel()
        _uiState.update { it.copy(endOfComicCard = EndOfComicCardState()) }
    }

    private fun showEndOfComicCard() {
        val snapshot = _uiState.value
        val uri = snapshot.documentUri
        if (uri.isBlank() || snapshot.endOfComicCard.isVisible) return
        endOfComicJob?.cancel()
        endOfComicJob = viewModelScope.launch {
            val books = withContext(Dispatchers.IO) { repository.books.first() }
            val guides = withContext(Dispatchers.IO) { collectionDao.getAllGuidesOnce() }
            val steps = withContext(Dispatchers.IO) { collectionDao.getAllGuideStepsOnce() }
            val links = withContext(Dispatchers.IO) { collectionDao.getAllComicLinksOnce() }
            val resolved = resolveEndOfComicCardState(
                currentDocumentUri = uri,
                fallbackTitle = snapshot.title,
                libraryBooks = books,
                guides = guides,
                steps = steps,
                links = links
            )
            _uiState.update { it.copy(endOfComicCard = resolved) }
        }
    }

    fun getCachedPageThumbnail(pageIndex: Int): Bitmap? {
        val session = activeSession ?: return null
        return repository.getCachedThumbnailBitmap(session, pageIndex)
    }

    fun getCachedPageBitmap(pageIndex: Int): Bitmap? {
        val session = activeSession ?: return null
        if (pageIndex !in 0 until session.pageCount) return null
        return repository.getCachedPageBitmap(session, pageIndex)?.takeIf { !it.isRecycled }
    }

    fun onVerticalScrollPageChanged(pageIndex: Int) {
        val session = activeSession ?: return
        val state = _uiState.value
        if (state.readingMode != ReadingMode.VERTICAL_SCROLL || session.pageCount <= 0) return
        val safePage = pageIndex.coerceIn(0, session.pageCount - 1)
        if (safePage == state.currentPage) return
        noteReadingActivity()
        val cachedBmp = repository.getCachedPageBitmap(session, safePage)?.takeIf { !it.isRecycled }
        _uiState.update { cur ->
            cur.copy(
                currentPage = safePage,
                bitmap = cachedBmp ?: cur.bitmap,
                sharpenedBitmap = null,
                analysis = null,
                currentStepIndex = 0,
                totalStepsOnPage = 1,
                isLoading = false,
                isAnalyzing = false,
                isFullPagePeek = false,
                isTwoPageSpreadActive = false,
                activeSpread = null,
                spreadSecondaryBitmap = null,
                endOfComicCard = EndOfComicCardState()
            )
        }
        trackPageStatsIfNeeded(session, safePage, isExplicitJumpToZero = false)
        onPageActiveForTranslation(safePage)
        preloadAdjacentPages(session, safePage)
        schedulePersistProgress(safePage, 0, session.pageCount)
    }

    suspend fun loadPageThumbnail(pageIndex: Int): Bitmap? {
        val session = activeSession ?: return null
        return repository.decodePageThumbnail(session, pageIndex)
    }

    fun togglePageBookmark(pageIndex: Int) {
        val state = _uiState.value
        val uri = state.documentUri
        if (uri.isBlank() || state.pageCount <= 0 || pageIndex !in 0 until state.pageCount) return
        if (state.readingMode == ReadingMode.PANEL_BY_PANEL || state.readingMode == ReadingMode.BUBBLE_ZOOM) {
            return
        }
        noteReadingActivity()
        viewModelScope.launch {
            try {
                val resolvedBitmap = when {
                    pageIndex == state.currentPage -> state.bitmap?.takeIf { !it.isRecycled }
                    state.isTwoPageSpreadActive && state.activeSpread?.secondaryPageIndex == pageIndex ->
                        state.spreadSecondaryBitmap?.takeIf { !it.isRecycled }
                    else -> null
                } ?: getCachedPageBitmap(pageIndex) ?: loadPageThumbnail(pageIndex)
                val isNowBookmarked = repository.togglePageBookmark(
                    documentUri = uri,
                    pageIndex = pageIndex,
                    pageBitmap = resolvedBitmap
                )
                _uiState.update { cur ->
                    cur.copy(
                        directionToastMessage = str(
                            if (isNowBookmarked) R.string.reader_toast_bookmark_added
                            else R.string.reader_toast_bookmark_removed,
                            pageIndex + 1
                        )
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                android.util.Log.e("PanelFlowBookmarks", "Failed to toggle page bookmark for $uri at $pageIndex", t)
            }
        }
    }

    fun clearDirectionToast() {
        _uiState.update { it.copy(directionToastMessage = null) }
    }

    fun setCurrentPageAsCover() {
        val state = _uiState.value
        val uri = state.documentUri
        val bmp = state.bitmap
        if (uri.isBlank() || bmp == null || bmp.isRecycled || state.isLoading) return

        val pageNum = state.currentPage + 1
        viewModelScope.launch {
            val saved = repository.setCustomCoverFromBitmap(uri, bmp)
            _uiState.update {
                if (saved) {
                    it.copy(
                        hasCustomCover = true,
                        directionToastMessage = str(R.string.reader_toast_cover_set, pageNum)
                    )
                } else {
                    it.copy(directionToastMessage = str(R.string.reader_toast_cover_failed))
                }
            }
        }
    }

    fun resetCoverToFirstPage() {
        val state = _uiState.value
        val uri = state.documentUri
        if (uri.isBlank() || state.isLoading) return

        viewModelScope.launch {
            repository.resetCoverToFirstPage(uri)
            _uiState.update {
                it.copy(
                    hasCustomCover = false,
                    directionToastMessage = str(R.string.reader_toast_cover_reset)
                )
            }
        }
    }

    fun enterPanelEditMode() {
        val state = _uiState.value
        if (!state.readingMode.isGuidedStepMode() || state.bitmap == null || state.isLoading) {
            return
        }
        val editBubbles = state.readingMode == ReadingMode.BUBBLE_ZOOM
        if (viewportWidthPx > 0 && viewportHeightPx > 0 && viewportWidthPx > viewportHeightPx) {
            _uiState.update {
                it.copy(
                    directionToastMessage = str(
                        if (editBubbles) R.string.reader_edit_bubbles_portrait_only
                        else R.string.reader_edit_panels_portrait_only
                    )
                )
            }
            return
        }

        if (editBubbles) {
            val baseBubbles = state.analysis?.bubbles
                ?.map { it.bounds.clamped() }
                .orEmpty()
            val activeBubbleIndex = if (baseBubbles.isEmpty()) {
                -1
            } else {
                state.analysis?.bubbleSteps
                    ?.getOrNull(state.currentStepIndex)
                    ?.panelIndex
                    ?.coerceIn(0, baseBubbles.lastIndex)
                    ?: 0
            }
            _uiState.update {
                it.copy(
                    isEditingPanels = true,
                    isEditingBubbles = true,
                    editablePanels = baseBubbles,
                    selectedEditPanelIndex = activeBubbleIndex,
                    hasPendingRedetectClear = false,
                    isRedetectingPanels = false,
                    isFullPagePeek = false
                )
            }
        } else {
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
                    isEditingBubbles = false,
                    editablePanels = basePanels,
                    selectedEditPanelIndex = activePanelIndex,
                    hasPendingRedetectClear = false,
                    isRedetectingPanels = false,
                    isFullPagePeek = false
                )
            }
        }
    }

    fun closePanelEditMode() {
        _uiState.update {
            it.copy(
                isEditingPanels = false,
                isEditingBubbles = false,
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
        _uiState.update { state ->
            if (index !in state.editablePanels.indices) return@update state
            val minSize = if (state.isEditingBubbles) 0.025f else 0.04f
            val clamped = clampPanelMinSize(updated, minSize = minSize)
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
        _uiState.update { state ->
            val minSize = if (state.isEditingBubbles) 0.025f else 0.04f
            if (clamped.width < minSize || clamped.height < minSize) return@update state
            val combined = state.editablePanels + clamped
            if (state.isEditingBubbles) {
                state.copy(
                    editablePanels = combined,
                    selectedEditPanelIndex = combined.lastIndex,
                    hasPendingRedetectClear = false
                )
            } else {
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
    }

    fun nudgeSelectedPanel(dx: Float, dy: Float) {
        _uiState.update { state ->
            val idx = state.selectedEditPanelIndex
            val current = state.editablePanels.getOrNull(idx) ?: return@update state
            val minSize = if (state.isEditingBubbles) 0.025f else 0.04f
            val w = current.width.coerceAtLeast(minSize)
            val h = current.height.coerceAtLeast(minSize)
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
            val minDim = if (state.isEditingBubbles) 0.025f else 0.05f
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
                if (state.isEditingBubbles) {
                    val freshRaw = runCatching { detector.detectBubbles(bmp) }.getOrDefault(emptyList())
                    val orderedRects = withContext(Dispatchers.Default) {
                        PanelAndBubbleDetector.buildBubbleStepsForPanels(
                            panels = state.analysis?.panels.orEmpty(),
                            rawBubbles = freshRaw,
                            direction = state.comicType.readingDirection,
                            preserveOrder = false
                        ).first.map { it.bounds.clamped() }
                    }
                    _uiState.update {
                        it.copy(
                            editablePanels = orderedRects,
                            selectedEditPanelIndex = if (orderedRects.isNotEmpty()) 0 else -1,
                            hasPendingRedetectClear = true,
                            isRedetectingPanels = false
                        )
                    }
                } else {
                    val fresh = detector.analyzePage(
                        bitmap = bmp,
                        pageIndex = state.currentPage,
                        comicType = state.comicType,
                        customPanels = null,
                        forceAutoDetect = true
                    )
                    val freshRects = fresh.panels.map { it.bounds.clamped() }
                    activeSession?.let { sess ->
                        repository.saveCachedDetectedPanels(
                            documentUri = sess.documentUri,
                            fileSizeBytes = sess.fileSizeBytes,
                            lastModifiedAt = sess.lastModifiedAt,
                            pageIndex = state.currentPage,
                            panels = freshRects
                        )
                    }
                    _uiState.update {
                        it.copy(
                            editablePanels = freshRects,
                            selectedEditPanelIndex = if (freshRects.isNotEmpty()) 0 else -1,
                            hasPendingRedetectClear = true,
                            isRedetectingPanels = false
                        )
                    }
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

        if (state.isEditingBubbles) {
            val cleanedBubbles = state.editablePanels
                .map { clampPanelMinSize(it, minSize = 0.025f) }
                .filter { it.width >= 0.02f && it.height >= 0.015f }

            _uiState.update { it.copy(isRedetectingPanels = true) }
            viewModelScope.launch {
                try {
                    val clearCustom = state.hasPendingRedetectClear
                    if (state.documentUri.isNotBlank()) {
                        if (clearCustom) {
                            repository.clearCustomPageBubbles(state.documentUri, state.currentPage)
                        } else {
                            repository.saveCustomPageBubbles(state.documentUri, state.currentPage, cleanedBubbles)
                        }
                    }
                    rawBubbleCache[state.currentPage] = cleanedBubbles
                    if (clearCustom) {
                        customBubblePages.remove(state.currentPage)
                    } else {
                        customBubblePages.add(state.currentPage)
                    }

                    val baseAnalysis = state.analysis ?: detector.buildAnalysisFromRects(
                        pageIndex = state.currentPage,
                        imageWidth = bmp.width,
                        imageHeight = bmp.height,
                        rawRects = emptyList(),
                        comicType = state.comicType,
                        isCustom = false
                    )
                    val rebuilt = withContext(Dispatchers.Default) {
                        detector.applyBubblesToAnalysis(
                            analysis = baseAnalysis,
                            rawBubbles = cleanedBubbles,
                            isCustomBubbles = !clearCustom
                        )
                    }
                    spreadAnalysisCache[state.currentPage] = rebuilt
                    val totalSteps = countStepsForMode(rebuilt, ReadingMode.BUBBLE_ZOOM)
                    val targetStep = if (rebuilt.bubbles.isNotEmpty() && state.selectedEditPanelIndex in rebuilt.bubbles.indices) {
                        rebuilt.bubbleSteps
                            .indexOfFirst { !it.isFullPageOverview && it.panelIndex == state.selectedEditPanelIndex }
                            .let { if (it >= 0) it else 0 }
                            .coerceIn(0, (totalSteps - 1).coerceAtLeast(0))
                    } else {
                        0
                    }

                    _uiState.update {
                        it.copy(
                            analysis = rebuilt,
                            currentStepIndex = targetStep,
                            totalStepsOnPage = totalSteps,
                            hasCustomBubblesOnPage = !clearCustom,
                            isEditingPanels = false,
                            isEditingBubbles = false,
                            editablePanels = emptyList(),
                            selectedEditPanelIndex = -1,
                            hasPendingRedetectClear = false,
                            isRedetectingPanels = false,
                            directionToastMessage = if (clearCustom) {
                                str(R.string.reader_toast_bubbles_reset)
                            } else {
                                str(R.string.reader_toast_bubbles_saved, rebuilt.bubbles.size)
                            }
                        )
                    }
                    activeSession?.let { sess ->
                        syncSpreadForCurrentPage(sess, state.currentPage, rebuilt, targetStep, landOnLastStep = false)
                    }
                    persistProgress(state.currentPage, targetStep, state.pageCount)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    _uiState.update {
                        it.copy(
                            isRedetectingPanels = false,
                            directionToastMessage = e.localizedMessage ?: str(R.string.reader_toast_bubbles_save_failed)
                        )
                    }
                }
            }
            return
        }

        val cleanedPanels = state.editablePanels
            .map { clampPanelMinSize(it, minSize = 0.04f) }
            .filter { it.width >= 0.03f && it.height >= 0.03f }

        if (!state.hasPendingRedetectClear && cleanedPanels.isEmpty()) {
            _uiState.update {
                it.copy(directionToastMessage = str(R.string.reader_toast_need_panel))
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

                val currentMode = _uiState.value.readingMode
                val (predetectedBubbles, isCustomBubbles) = resolveBubblesForPage(
                    documentUri = state.documentUri,
                    pageIndex = state.currentPage,
                    bitmap = bmp,
                    wantBubbles = currentMode == ReadingMode.BUBBLE_ZOOM
                )
                val rebuilt = detector.analyzePage(
                    bitmap = bmp,
                    pageIndex = state.currentPage,
                    comicType = state.comicType,
                    customPanels = if (clearCustom) null else cleanedPanels,
                    forceAutoDetect = clearCustom,
                    detectBubbles = false,
                    predetectedBubbles = predetectedBubbles,
                    isCustomBubbles = isCustomBubbles
                )
                if (clearCustom) {
                    activeSession?.let { sess ->
                        repository.saveCachedDetectedPanels(
                            documentUri = sess.documentUri,
                            fileSizeBytes = sess.fileSizeBytes,
                            lastModifiedAt = sess.lastModifiedAt,
                            pageIndex = state.currentPage,
                            panels = rebuilt.panels.map { it.bounds }
                        )
                    }
                }
                spreadAnalysisCache[state.currentPage] = rebuilt
                val totalSteps = countStepsForMode(rebuilt, currentMode)
                val selectedPanelIdx = state.selectedEditPanelIndex
                    .coerceIn(0, (rebuilt.panels.size - 1).coerceAtLeast(0))
                val targetStep = if (currentMode == ReadingMode.BUBBLE_ZOOM) {
                    val matchingBubbleIdx = rebuilt.bubbles
                        .firstOrNull { it.panelIndex == selectedPanelIdx }
                        ?.index
                    rebuilt.bubbleSteps
                        .indexOfFirst { !it.isFullPageOverview && (matchingBubbleIdx == null || it.panelIndex == matchingBubbleIdx) }
                        .let { if (it >= 0) it else 0 }
                        .coerceIn(0, (totalSteps - 1).coerceAtLeast(0))
                } else {
                    rebuilt.panelSteps
                        .indexOfFirst { !it.isFullPageOverview && it.panelIndex == selectedPanelIdx }
                        .let { if (it >= 0) it else 0 }
                        .coerceIn(0, (totalSteps - 1).coerceAtLeast(0))
                }

                _uiState.update {
                    it.copy(
                        analysis = rebuilt,
                        currentStepIndex = targetStep,
                        totalStepsOnPage = totalSteps,
                        hasCustomPanelsOnPage = !clearCustom,
                        hasCustomBubblesOnPage = isCustomBubbles,
                        isEditingPanels = false,
                        isEditingBubbles = false,
                        editablePanels = emptyList(),
                        selectedEditPanelIndex = -1,
                        hasPendingRedetectClear = false,
                        isRedetectingPanels = false,
                        directionToastMessage = if (clearCustom) {
                            str(R.string.reader_toast_panels_reset)
                        } else {
                            str(R.string.reader_toast_panels_saved, rebuilt.panels.size)
                        }
                    )
                }
                activeSession?.let { sess ->
                    syncSpreadForCurrentPage(sess, state.currentPage, rebuilt, targetStep, landOnLastStep = false)
                }
                persistProgress(state.currentPage, targetStep, state.pageCount)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isRedetectingPanels = false,
                        directionToastMessage = e.localizedMessage ?: str(R.string.reader_toast_panels_save_failed)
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

    private fun countStepsForMode(analysis: PageAnalysisResult, mode: ReadingMode): Int {
        return when (mode) {
            ReadingMode.FULL_PAGE, ReadingMode.VERTICAL_SCROLL -> 1
            ReadingMode.PANEL_BY_PANEL -> analysis.panelSteps.size.coerceAtLeast(1)
            ReadingMode.BUBBLE_ZOOM -> analysis.bubbleSteps.size.coerceAtLeast(1)
        }
    }

    private fun trackPageStatsIfNeeded(
        session: OpenedBookSession,
        safePage: Int,
        isExplicitJumpToZero: Boolean = false
    ) {
        if (session.pageCount <= 0) return
        val uri = session.documentUri
        val eventTimeMs = currentTimeMsProvider()
        val todayKey = ReadingStatsCalculator.formatDayKey(eventTimeMs)
        val lastPageIndex = session.pageCount - 1
        val reachedLastPage = safePage >= lastPageIndex

        val switchedComic = trackedBookUri != uri
        val switchedDay = trackedDayKey != todayKey
        if (switchedComic || switchedDay) {
            trackedBookUri = uri
            trackedDayKey = todayKey
            countedPagesToday.clear()
            lastTrackedPageIndex = -1
            if (switchedComic) {
                trackedBookKnownFinished = false
            }
        }

        if (safePage == 0 &&
            session.pageCount > 1 &&
            isExplicitJumpToZero &&
            trackedBookKnownFinished &&
            lastPageIndex in countedPagesToday &&
            0 in countedPagesToday
        ) {
            countedPagesToday.clear()
            enqueueStatsIo {
                repository.resetCountedPagesForBookOnDay(uri, todayKey)
            }
        }

        val isNewPageToday = countedPagesToday.add(safePage)
        val deltaPages = if (isNewPageToday) 1 else 0
        val shouldMarkFinishedNow = reachedLastPage && !trackedBookKnownFinished

        if (lastTrackedPageIndex != -1 && safePage != lastTrackedPageIndex) {
            noteReadingActivity()
        }
        lastTrackedPageIndex = safePage

        if (shouldMarkFinishedNow) {
            trackedBookKnownFinished = true
        }

        if (deltaPages > 0 || shouldMarkFinishedNow) {
            val title = _uiState.value.title
            enqueueStatsIo {
                repository.recordReadingStatsEvent(
                    documentUri = uri,
                    fallbackTitle = title,
                    totalPages = session.pageCount,
                    deltaPagesRead = deltaPages,
                    deltaTimeMs = 0L,
                    reachedLastPage = reachedLastPage,
                    eventTimestampMs = eventTimeMs,
                    countedPageIndex = if (deltaPages > 0) safePage else null
                )
            }
        }

        trackLinkedReadingProgressIfNeeded(
            uri = uri,
            safePage = safePage,
            pageCount = session.pageCount,
            eventTimeMs = eventTimeMs
        )
    }

    private fun trackLinkedReadingProgressIfNeeded(
        uri: String,
        safePage: Int,
        pageCount: Int,
        eventTimeMs: Long
    ) {
        if (uri.isBlank() || pageCount <= 0) return
        val reachedLastPage = safePage >= pageCount - 1
        linkedReadingConfirmJob?.cancel()
        linkedReadingConfirmJob = null

        if (reachedLastPage) {
            enqueueStatsIo {
                collectionDao.autoSyncLinkedReadingProgress(
                    documentUri = uri,
                    page = safePage,
                    pageCount = pageCount,
                    isReadingConfirmed = true,
                    reachedLastPage = true,
                    nowMs = eventTimeMs
                )
            }
        } else if (safePage > 0) {
            enqueueStatsIo {
                collectionDao.autoSyncLinkedReadingProgress(
                    documentUri = uri,
                    page = safePage,
                    pageCount = pageCount,
                    isReadingConfirmed = true,
                    reachedLastPage = false,
                    nowMs = eventTimeMs
                )
            }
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

    fun openTranslateSheet() {
        val state = _uiState.value
        val pageIndex = state.currentPage
        val docUri = state.documentUri
        val targetBitmap = resolveBestBitmapForPage(pageIndex, state.bitmap)

        translationDetectJob?.cancel()
        _uiState.update { cur ->
            val currentOverlay = cur.pageTranslations[pageIndex]
            cur.copy(
                translation = cur.translation.copy(
                    isDialogVisible = true,
                    isDetectingLanguage = targetBitmap != null,
                    manualSourceLanguage = null,
                    detectedSourceLanguage = currentOverlay?.detectedSourceLanguage ?: cur.translation.detectedSourceLanguage,
                    activeOverlay = currentOverlay,
                    isOverlayVisible = currentOverlay != null && pageIndex !in cur.hiddenTranslationPages,
                    errorMessage = null
                )
            )
        }
        refreshUserIdiomsObserver()

        if (targetBitmap == null || targetBitmap.isRecycled) return

        translationDetectJob = viewModelScope.launch {
            try {
                val cachedAutoOcr = pageOcrCache["$docUri#$pageIndex#AUTO"]
                val detected = cachedAutoOcr ?: translationBackend.detectLanguageAndBlocks(
                    bitmap = targetBitmap,
                    comicType = state.comicType,
                    preferredSource = null
                ).also { res ->
                    pageOcrCache["$docUri#$pageIndex#AUTO"] = res
                    pageOcrCache["$docUri#$pageIndex#${res.ocrScript.name}"] = res
                }

                _uiState.update { cur ->
                    val detectedLang = detected.detectedLanguage
                    val smartTarget = if (!hasUserPickedTargetLanguage &&
                        detectedLang != null &&
                        detectedLang == cur.translation.targetLanguage
                    ) {
                        if (detectedLang == TranslationLanguage.SPANISH) {
                            TranslationLanguage.ENGLISH
                        } else {
                            TranslationLanguage.SPANISH
                        }
                    } else {
                        cur.translation.targetLanguage
                    }
                    cur.copy(
                        translation = cur.translation.copy(
                            isDetectingLanguage = false,
                            detectedSourceLanguage = detectedLang,
                            targetLanguage = smartTarget
                        )
                    )
                }
                refreshUserIdiomsObserver()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                _uiState.update { cur ->
                    cur.copy(
                        translation = cur.translation.copy(
                            isDetectingLanguage = false
                        )
                    )
                }
            }
        }
    }

    fun dismissTranslateSheet() {
        translationDetectJob?.cancel()
        _uiState.update { cur ->
            cur.copy(
                translation = cur.translation.copy(
                    isDialogVisible = false,
                    isDetectingLanguage = false,
                    errorMessage = null
                )
            )
        }
    }

    fun setManualSourceLanguage(language: TranslationLanguage?) {
        _uiState.update { cur ->
            cur.copy(
                translation = cur.translation.copy(
                    manualSourceLanguage = language,
                    errorMessage = null
                )
            )
        }
        refreshUserIdiomsObserver()
    }

    fun setTargetTranslationLanguage(language: TranslationLanguage) {
        hasUserPickedTargetLanguage = true
        _uiState.update { cur ->
            cur.copy(
                translation = cur.translation.copy(
                    targetLanguage = language,
                    errorMessage = null
                )
            )
        }
        refreshUserIdiomsObserver()
    }

    fun setAutoTranslateEnabled(enabled: Boolean) {
        _uiState.update { cur ->
            cur.copy(
                translation = cur.translation.copy(
                    autoTranslateEnabled = enabled
                )
            )
        }
        if (!enabled) {
            translationPreloadJob?.cancel()
        }
        viewModelScope.launch {
            repository.setAutoTranslateEnabled(enabled)
        }
    }

    fun addUserIdiom(source: String, target: String) {
        val normSource = source.trim().lowercase(Locale.ROOT)
        val cleanTarget = target.trim()
        if (normSource.isEmpty() || cleanTarget.isEmpty()) return
        val translationState = _uiState.value.translation
        val srcLang = translationState.effectiveSourceLanguage
        val dstLang = translationState.targetLanguage

        viewModelScope.launch(Dispatchers.IO) {
            userIdiomDao.insert(
                UserIdiomEntity(
                    sourceLanguage = srcLang.mlKitCode,
                    targetLanguage = dstLang.mlKitCode,
                    source = normSource,
                    target = cleanTarget,
                    createdAt = System.currentTimeMillis(),
                    isUserAdded = 1
                )
            )
            invalidateOverlayCacheForPair(srcLang, dstLang)
        }
    }

    fun updateUserIdiom(id: Long, source: String, target: String) {
        val normSource = source.trim().lowercase(Locale.ROOT)
        val cleanTarget = target.trim()
        if (normSource.isEmpty() || cleanTarget.isEmpty()) return
        val translationState = _uiState.value.translation
        val srcLang = translationState.effectiveSourceLanguage
        val dstLang = translationState.targetLanguage

        viewModelScope.launch(Dispatchers.IO) {
            val conflicting = userIdiomDao.findBySource(srcLang.mlKitCode, dstLang.mlKitCode, normSource)
            if (conflicting != null && conflicting.id != id) {
                userIdiomDao.deleteById(conflicting.id)
            }
            userIdiomDao.update(
                UserIdiomEntity(
                    id = id,
                    sourceLanguage = srcLang.mlKitCode,
                    targetLanguage = dstLang.mlKitCode,
                    source = normSource,
                    target = cleanTarget,
                    createdAt = System.currentTimeMillis(),
                    isUserAdded = 1
                )
            )
            invalidateOverlayCacheForPair(srcLang, dstLang)
        }
    }

    fun deleteUserIdiom(id: Long) {
        val translationState = _uiState.value.translation
        val srcLang = translationState.effectiveSourceLanguage
        val dstLang = translationState.targetLanguage

        viewModelScope.launch(Dispatchers.IO) {
            userIdiomDao.deleteById(id)
            invalidateOverlayCacheForPair(srcLang, dstLang)
        }
    }

    private fun invalidateOverlayCacheForPair(
        sourceLang: TranslationLanguage,
        targetLang: TranslationLanguage
    ) {
        val pairSuffix = "#${sourceLang.name}->${targetLang.name}"
        synchronized(translatedOverlayCache) {
            val keysToRemove = translatedOverlayCache.keys.filter { it.endsWith(pairSuffix) }
            for (key in keysToRemove) {
                translatedOverlayCache.remove(key)
            }
        }
    }

    private fun refreshUserIdiomsObserver() {
        val translationState = _uiState.value.translation
        val srcCode = translationState.effectiveSourceLanguage.mlKitCode
        val dstCode = translationState.targetLanguage.mlKitCode
        val pairKey = "${srcCode}_${dstCode}"
        if (pairKey == observedIdiomsPairKey && userIdiomsObserveJob?.isActive == true) return

        observedIdiomsPairKey = pairKey
        userIdiomsObserveJob?.cancel()
        userIdiomsObserveJob = viewModelScope.launch {
            try {
                userIdiomDao.observeByLanguagePair(srcCode, dstCode).collect { list ->
                    _uiState.update { it.copy(userIdiomsForCurrentPair = list) }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                Log.e("PanelFlowReader", "Failed to observe user idioms for pair $pairKey", t)
                _uiState.update { it.copy(userIdiomsForCurrentPair = emptyList()) }
            }
        }
    }

    fun confirmTranslatePage() {
        val state = _uiState.value
        val pageIndex = state.currentPage
        val sourceLang = state.translation.effectiveSourceLanguage
        val targetLang = state.translation.targetLanguage

        val targetPages = buildList {
            if (state.isTwoPageSpreadActive && state.activeSpread != null) {
                addAll(state.activeSpread.readingOrderPages.distinct())
            } else {
                add(pageIndex)
            }
        }

        translationDetectJob?.cancel()
        translationRunJob?.cancel()
        translationPreloadJob?.cancel()

        _uiState.update { cur ->
            cur.copy(
                translation = cur.translation.copy(
                    isDialogVisible = false,
                    isDetectingLanguage = false,
                    isTranslating = true,
                    isDownloadingModel = false,
                    errorMessage = null
                )
            )
        }

        translationRunJob = viewModelScope.launch {
            var anyBlocksTranslated = false
            var hadError = false
            try {
                for (pIdx in targetPages) {
                    val result = translatePageInternal(
                        pageIndex = pIdx,
                        sourceLang = sourceLang,
                        targetLang = targetLang,
                        showProgressInUi = true,
                        applyToUi = true,
                        showNoTextToast = false
                    )
                    if (result == null) {
                        if (!_uiState.value.translation.errorMessage.isNullOrBlank()) {
                            hadError = true
                            break
                        }
                    } else if (result.blocks.isNotEmpty()) {
                        anyBlocksTranslated = true
                    }
                }
                if (!hadError) {
                    _uiState.update { cur ->
                        val currentOverlay = cur.pageTranslations[cur.currentPage]
                        cur.copy(
                            translation = cur.translation.copy(
                                isTranslating = false,
                                isDownloadingModel = false,
                                activeOverlay = currentOverlay,
                                isOverlayVisible = currentOverlay != null && cur.currentPage !in cur.hiddenTranslationPages,
                                errorMessage = null
                            ),
                            directionToastMessage = if (!anyBlocksTranslated) {
                                str(R.string.reader_translate_no_text_found)
                            } else {
                                cur.directionToastMessage
                            }
                        )
                    }
                    if (_uiState.value.translation.autoTranslateEnabled) {
                        schedulePreloadNextPageTranslation(pageIndex + 1)
                    }
                }
            } catch (e: CancellationException) {
                _uiState.update { cur ->
                    cur.copy(
                        translation = cur.translation.copy(
                            isTranslating = false,
                            isDownloadingModel = false
                        )
                    )
                }
                throw e
            } catch (t: Throwable) {
                Log.e("PanelFlowReader", "Page translation failed unexpectedly", t)
                _uiState.update { cur ->
                    cur.copy(
                        translation = cur.translation.copy(
                            isTranslating = false,
                            isDownloadingModel = false
                        )
                    )
                }
            }
        }
    }

    internal suspend fun translatePageInternal(
        pageIndex: Int,
        sourceLang: TranslationLanguage,
        targetLang: TranslationLanguage,
        showProgressInUi: Boolean = true,
        applyToUi: Boolean = true,
        showNoTextToast: Boolean = false
    ): TranslatedPageOverlay? {
        val state = _uiState.value
        val docUri = state.documentUri
        if (docUri.isBlank()) return null

        val cacheKey = "$docUri#$pageIndex#${sourceLang.name}->${targetLang.name}"
        val cachedOverlay = synchronized(translatedOverlayCache) {
            translatedOverlayCache[cacheKey]
        }
        if (cachedOverlay != null) {
            if (applyToUi && cachedOverlay.blocks.isNotEmpty()) {
                _uiState.update { cur ->
                    val updatedPages = cur.pageTranslations + (pageIndex to cachedOverlay)
                    val updatedHidden = cur.hiddenTranslationPages - pageIndex
                    val currentOverlay = updatedPages[cur.currentPage]
                    cur.copy(
                        pageTranslations = updatedPages,
                        hiddenTranslationPages = updatedHidden,
                        translation = cur.translation.copy(
                            isTranslating = if (showProgressInUi) false else cur.translation.isTranslating,
                            isDownloadingModel = if (showProgressInUi) false else cur.translation.isDownloadingModel,
                            activeOverlay = currentOverlay,
                            isOverlayVisible = currentOverlay != null && cur.currentPage !in updatedHidden,
                            errorMessage = if (showProgressInUi) null else cur.translation.errorMessage
                        )
                    )
                }
            }
            return cachedOverlay
        }

        val bmp = resolveOrDecodeBitmapForTranslation(
            pageIndex = pageIndex,
            fallback = if (pageIndex == state.currentPage) state.bitmap else null
        ) ?: return null

        if (showProgressInUi) {
            _uiState.update { cur ->
                cur.copy(
                    translation = cur.translation.copy(
                        isTranslating = true,
                        isDownloadingModel = false,
                        errorMessage = null
                    )
                )
            }
        }

        return try {
            val ocrKey = "$docUri#$pageIndex#${sourceLang.ocrScript.name}"
            val cachedOcr = synchronized(pageOcrCache) { pageOcrCache[ocrKey] }
            val result = translationBackend.translatePage(
                bitmap = bmp,
                documentUri = docUri,
                pageIndex = pageIndex,
                comicType = state.comicType,
                ocrResult = cachedOcr,
                sourceLanguage = sourceLang,
                targetLanguage = targetLang,
                onProgress = { event ->
                    if (showProgressInUi) {
                        _uiState.update { cur ->
                            cur.copy(
                                translation = cur.translation.copy(
                                    isDownloadingModel = event is TranslationProgressEvent.DownloadingModels
                                )
                            )
                        }
                    }
                }
            )
            synchronized(translatedOverlayCache) {
                translatedOverlayCache[cacheKey] = result
            }

            if (applyToUi) {
                _uiState.update { cur ->
                    val updatedPages = if (result.blocks.isNotEmpty()) {
                        cur.pageTranslations + (pageIndex to result)
                    } else {
                        cur.pageTranslations
                    }
                    val updatedHidden = if (result.blocks.isNotEmpty()) {
                        cur.hiddenTranslationPages - pageIndex
                    } else {
                        cur.hiddenTranslationPages
                    }
                    val currentOverlay = updatedPages[cur.currentPage]
                    cur.copy(
                        pageTranslations = updatedPages,
                        hiddenTranslationPages = updatedHidden,
                        translation = cur.translation.copy(
                            isTranslating = if (showProgressInUi) false else cur.translation.isTranslating,
                            isDownloadingModel = if (showProgressInUi) false else cur.translation.isDownloadingModel,
                            activeOverlay = currentOverlay,
                            isOverlayVisible = currentOverlay != null && cur.currentPage !in updatedHidden,
                            errorMessage = if (showProgressInUi) null else cur.translation.errorMessage
                        ),
                        directionToastMessage = if (showNoTextToast && result.blocks.isEmpty()) {
                            str(R.string.reader_translate_no_text_found)
                        } else {
                            cur.directionToastMessage
                        }
                    )
                }
            }
            result
        } catch (e: CancellationException) {
            if (showProgressInUi) {
                _uiState.update { cur ->
                    cur.copy(
                        translation = cur.translation.copy(
                            isTranslating = false,
                            isDownloadingModel = false
                        )
                    )
                }
            }
            throw e
        } catch (e: OfflineModelMissingException) {
            if (showProgressInUi) {
                val msg = str(
                    R.string.reader_translate_model_offline_error,
                    str(e.sourceLanguage.labelRes),
                    str(e.targetLanguage.labelRes)
                )
                _uiState.update { cur ->
                    cur.copy(
                        translation = cur.translation.copy(
                            isTranslating = false,
                            isDownloadingModel = false,
                            errorMessage = msg
                        ),
                        directionToastMessage = msg
                    )
                }
            }
            null
        } catch (_: Throwable) {
            if (showProgressInUi) {
                val msg = str(R.string.reader_translate_failed)
                _uiState.update { cur ->
                    cur.copy(
                        translation = cur.translation.copy(
                            isTranslating = false,
                            isDownloadingModel = false,
                            errorMessage = msg
                        ),
                        directionToastMessage = msg
                    )
                }
            }
            null
        }
    }

    internal fun onPageActiveForTranslation(safePage: Int) {
        translationDetectJob?.cancel()
        translationRunJob?.cancel()
        translationPreloadJob?.cancel()

        val state = _uiState.value
        val docUri = state.documentUri
        val autoEnabled = state.translation.autoTranslateEnabled
        val knownSource = state.translation.manualSourceLanguage ?: state.translation.detectedSourceLanguage
        val targetLang = state.translation.targetLanguage

        // Promote already-cached overlay for this page immediately if available
        var promotedOverlay: TranslatedPageOverlay? = state.pageTranslations[safePage]
        if (promotedOverlay == null && autoEnabled && knownSource != null && knownSource != targetLang && docUri.isNotBlank()) {
            val cacheKey = "$docUri#$safePage#${knownSource.name}->${targetLang.name}"
            val cached = synchronized(translatedOverlayCache) { translatedOverlayCache[cacheKey] }
            if (cached != null && cached.blocks.isNotEmpty()) {
                promotedOverlay = cached
            }
        }

        _uiState.update { cur ->
            val updatedPages = if (promotedOverlay != null && cur.pageTranslations[safePage] == null) {
                cur.pageTranslations + (safePage to promotedOverlay)
            } else {
                cur.pageTranslations
            }
            val currentOverlay = updatedPages[safePage]
            cur.copy(
                pageTranslations = updatedPages,
                translation = cur.translation.copy(
                    isTranslating = false,
                    isDownloadingModel = false,
                    activeOverlay = currentOverlay,
                    isOverlayVisible = currentOverlay != null && safePage !in cur.hiddenTranslationPages,
                    errorMessage = null
                )
            )
        }

        if (!autoEnabled || docUri.isBlank()) return

        val latestState = _uiState.value
        val targetPages = buildList {
            if (latestState.isTwoPageSpreadActive && latestState.activeSpread != null) {
                addAll(latestState.activeSpread.readingOrderPages.distinct())
            } else {
                add(safePage)
            }
        }

        val pagesNeedingTranslation = targetPages.filter { pIdx ->
            latestState.pageTranslations[pIdx] == null
        }

        if (pagesNeedingTranslation.isEmpty()) {
            schedulePreloadNextPageTranslation(safePage + 1)
            return
        }

        translationRunJob = viewModelScope.launch {
            try {
                var resolvedSource = _uiState.value.translation.manualSourceLanguage
                    ?: _uiState.value.translation.detectedSourceLanguage

                if (resolvedSource == null) {
                    val bmp = resolveOrDecodeBitmapForTranslation(
                        pageIndex = safePage,
                        fallback = _uiState.value.bitmap
                    )
                    if (bmp != null && !bmp.isRecycled) {
                        val detected = synchronized(pageOcrCache) { pageOcrCache["$docUri#$safePage#AUTO"] }
                            ?: translationBackend.detectLanguageAndBlocks(
                                bitmap = bmp,
                                comicType = _uiState.value.comicType,
                                preferredSource = null
                            ).also { res ->
                                synchronized(pageOcrCache) {
                                    pageOcrCache["$docUri#$safePage#AUTO"] = res
                                    pageOcrCache["$docUri#$safePage#${res.ocrScript.name}"] = res
                                }
                            }
                        resolvedSource = detected.detectedLanguage
                        if (resolvedSource != null) {
                            _uiState.update { cur ->
                                cur.copy(
                                    translation = cur.translation.copy(
                                        detectedSourceLanguage = resolvedSource
                                    )
                                )
                            }
                            refreshUserIdiomsObserver()
                        }
                    }
                }

                val finalSource = resolvedSource ?: _uiState.value.translation.effectiveSourceLanguage
                val finalTarget = _uiState.value.translation.targetLanguage
                if (finalSource == finalTarget) {
                    return@launch
                }

                for (pIdx in pagesNeedingTranslation) {
                    ensureActive()
                    translatePageInternal(
                        pageIndex = pIdx,
                        sourceLang = finalSource,
                        targetLang = finalTarget,
                        showProgressInUi = true,
                        applyToUi = true,
                        showNoTextToast = false
                    )
                }

                if (_uiState.value.translation.autoTranslateEnabled && _uiState.value.currentPage == safePage) {
                    schedulePreloadNextPageTranslation(safePage + 1)
                }
            } catch (e: CancellationException) {
                _uiState.update { cur ->
                    cur.copy(
                        translation = cur.translation.copy(
                            isTranslating = false,
                            isDownloadingModel = false
                        )
                    )
                }
                throw e
            } catch (t: Throwable) {
                Log.e("PanelFlowReader", "Auto translation failed for page $safePage", t)
                _uiState.update { cur ->
                    cur.copy(
                        translation = cur.translation.copy(
                            isTranslating = false,
                            isDownloadingModel = false
                        )
                    )
                }
            }
        }
    }

    private fun schedulePreloadNextPageTranslation(nextPageIndex: Int) {
        val state = _uiState.value
        if (!state.translation.autoTranslateEnabled) return
        val docUri = state.documentUri
        if (docUri.isBlank() || nextPageIndex !in 0 until state.pageCount) return
        if (state.pageTranslations.containsKey(nextPageIndex)) return

        val sourceLang = state.translation.manualSourceLanguage
            ?: state.translation.detectedSourceLanguage
            ?: return
        val targetLang = state.translation.targetLanguage
        if (sourceLang == targetLang) return

        val cacheKey = "$docUri#$nextPageIndex#${sourceLang.name}->${targetLang.name}"
        val alreadyCached = synchronized(translatedOverlayCache) {
            translatedOverlayCache.containsKey(cacheKey)
        }
        if (alreadyCached) return

        translationPreloadJob?.cancel()
        translationPreloadJob = viewModelScope.launch(Dispatchers.Default) {
            try {
                translatePageInternal(
                    pageIndex = nextPageIndex,
                    sourceLang = sourceLang,
                    targetLang = targetLang,
                    showProgressInUi = false,
                    applyToUi = false,
                    showNoTextToast = false
                )
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                // Silent background preload: never disturb active page UI
            }
        }
    }

    fun stopTranslating() {
        translationDetectJob?.cancel()
        translationRunJob?.cancel()
        translationPreloadJob?.cancel()
        _uiState.update { cur ->
            cur.copy(
                pageTranslations = emptyMap(),
                hiddenTranslationPages = emptySet(),
                translation = cur.translation.copy(
                    isDialogVisible = false,
                    isDetectingLanguage = false,
                    isTranslating = false,
                    isDownloadingModel = false,
                    autoTranslateEnabled = false,
                    activeOverlay = null,
                    isOverlayVisible = false,
                    errorMessage = null
                )
            )
        }
        viewModelScope.launch {
            repository.setAutoTranslateEnabled(false)
        }
    }

    fun togglePageTranslationVisibility() {
        val state = _uiState.value
        val pageIndex = state.currentPage
        if (!state.pageTranslations.containsKey(pageIndex)) return
        val targetPages = if (state.isTwoPageSpreadActive && state.activeSpread != null) {
            state.activeSpread.readingOrderPages.filter { it in state.pageTranslations }
        } else {
            listOf(pageIndex)
        }
        val currentlyVisible = pageIndex !in state.hiddenTranslationPages
        val nextHidden = state.hiddenTranslationPages.toMutableSet()
        if (currentlyVisible) {
            nextHidden.addAll(targetPages)
        } else {
            nextHidden.removeAll(targetPages.toSet())
        }
        _uiState.update { cur ->
            val currentOverlay = cur.pageTranslations[cur.currentPage]
            cur.copy(
                hiddenTranslationPages = nextHidden,
                translation = cur.translation.copy(
                    isDialogVisible = false,
                    activeOverlay = currentOverlay,
                    isOverlayVisible = currentOverlay != null && cur.currentPage !in nextHidden
                )
            )
        }
    }

    private suspend fun resolveOrDecodeBitmapForTranslation(
        pageIndex: Int,
        fallback: Bitmap?
    ): Bitmap? {
        resolveBestBitmapForPage(pageIndex, fallback)?.let { return it }
        val session = activeSession ?: return null
        if (pageIndex !in 0 until session.pageCount) return null
        return try {
            repository.decodePage(
                session = session,
                pageIndex = pageIndex,
                targetWidth = viewportWidthPx,
                targetHeight = viewportHeightPx,
                highRes = false
            ).takeIf { !it.isRecycled }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            null
        }
    }

    private fun resolveBestBitmapForPage(pageIndex: Int, fallback: Bitmap?): Bitmap? {
        val session = activeSession
        val fromCache = if (session != null && pageIndex in 0 until session.pageCount) {
            repository.getCachedPageBitmap(session, pageIndex)?.takeIf { !it.isRecycled }
        } else {
            null
        }
        val candidate = fromCache ?: fallback?.takeIf { !it.isRecycled }
        if (candidate != null) return candidate
        val currentState = _uiState.value
        if (currentState.isTwoPageSpreadActive &&
            currentState.activeSpread?.secondaryPageIndex == pageIndex
        ) {
            return currentState.spreadSecondaryBitmap?.takeIf { !it.isRecycled }
        }
        return null
    }
}
