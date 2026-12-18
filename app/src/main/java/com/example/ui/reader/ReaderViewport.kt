package com.example.ui.reader

import android.graphics.Bitmap
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.rememberTextMeasurer
import com.example.R
import com.example.data.translation.TranslatedPageOverlay
import com.example.model.ComicType
import com.example.model.FullPageFitMode
import com.example.model.NormalizedRect
import com.example.model.PageAnalysisResult
import com.example.model.PageTurnAnimation
import com.example.model.PanelSwipeAction
import com.example.model.ReadingMode
import com.example.model.ScanEnhancementUtils
import com.example.model.ScanPreset
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

internal fun computeFullPageDoubleTapTarget(
    currentScale: Float,
    selectedZoomLevel: Float,
    tapOffset: Offset,
    viewportSize: Size
): ZoomState {
    if (currentScale > 1.01f) {
        return ZoomState(scale = 1.0f, offset = Offset.Zero)
    }
    val targetScale = max(selectedZoomLevel, 1.5f)
    if (targetScale <= 1.01f) {
        return ZoomState(scale = currentScale, offset = Offset.Zero)
    }
    val rawOffset = Offset(
        x = (viewportSize.width * 0.5f - tapOffset.x) * (targetScale - 1.0f),
        y = (viewportSize.height * 0.5f - tapOffset.y) * (targetScale - 1.0f)
    )
    return ZoomState(
        scale = targetScale,
        offset = clampFullPageZoomOffset(rawOffset, targetScale, viewportSize)
    )
}

internal fun clampFullPageZoomOffset(
    offset: Offset,
    scale: Float,
    viewportSize: Size,
    contentWidth: Float = viewportSize.width,
    contentHeight: Float = viewportSize.height
): Offset {
    if (scale <= 1.01f) return Offset.Zero
    val scaledW = max(viewportSize.width, contentWidth) * scale
    val scaledH = max(viewportSize.height, contentHeight) * scale
    val maxX = ((scaledW - viewportSize.width) * 0.5f).coerceAtLeast(0f)
    val maxY = ((scaledH - viewportSize.height) * 0.5f).coerceAtLeast(0f)
    return Offset(
        x = offset.x.coerceIn(-maxX, maxX),
        y = offset.y.coerceIn(-maxY, maxY)
    )
}

@Composable
fun ReaderViewport(
    bitmap: Bitmap,
    comicId: String = "",
    currentPage: Int,
    pageCount: Int = 1,
    isLoading: Boolean = false,
    prevPageBitmap: Bitmap? = null,
    nextPageBitmap: Bitmap? = null,
    analysis: PageAnalysisResult?,
    readingMode: ReadingMode,
    comicType: ComicType,
    currentStepIndex: Int,
    showPanelGuides: Boolean,
    dimOutsidePanel: Boolean,
    autoRotateWidePanels: Boolean,
    panelSwipeAction: PanelSwipeAction,
    doubleTapZoomScale: Float = 2.5f,
    pageTurnAnimation: PageTurnAnimation = PageTurnAnimation.BOOK_FLIP,
    panelTransitionAnimated: Boolean = true,
    eInkMode: Boolean = false,
    scanPreset: ScanPreset = ScanPreset.ORIGINAL,
    scanContrast: Float = ScanEnhancementUtils.DEFAULT_CONTRAST,
    sharpenedBitmap: Bitmap? = null,
    isFullPagePeek: Boolean,
    fullPageFitMode: FullPageFitMode = FullPageFitMode.FIT_PAGE,
    isTwoPageSpreadActive: Boolean = false,
    alwaysShowInPairs: Boolean = true,
    activeSpread: SpreadSlot? = null,
    spreadSecondaryBitmap: Bitmap? = null,
    prevSpread: SpreadSlot? = null,
    prevSpreadPrimaryBitmap: Bitmap? = null,
    prevSpreadSecondaryBitmap: Bitmap? = null,
    nextSpread: SpreadSlot? = null,
    nextSpreadPrimaryBitmap: Bitmap? = null,
    nextSpreadSecondaryBitmap: Bitmap? = null,
    spreadPanelSteps: List<SpreadPanelStep> = emptyList(),
    currentSpreadStepIndex: Int = 0,
    accentColor: Color,
    onAccentColor: Color,
    secondaryAccentColor: Color,
    visiblePageTranslations: Map<Int, TranslatedPageOverlay> = emptyMap(),
    pageTurnHandle: PageTurnHandle? = null,
    pageZoomStates: Map<Int, ZoomState>? = null,
    onPageZoomStateChange: ((Int, ZoomState) -> Unit)? = null,
    onEnsurePageBitmapReady: (suspend (Int) -> Bitmap?)? = null,
    onStepNext: () -> Unit,
    onStepPrev: () -> Unit,
    onSelectBubbleStep: (Int, Boolean) -> Unit = { _, _ -> },
    onPageNext: () -> Unit = {},
    onPagePrev: () -> Unit = {},
    onViewportSizeChanged: (Int, Int) -> Unit = { _, _ -> },
    onRequestHighRes: () -> Unit = {},
    onToggleGuidedMode: () -> Unit,
    onToggleHud: () -> Unit,
    onUserActivity: () -> Unit = {},
    useAutoPageBackground: Boolean = false,
    autoMarginCrop: Boolean = false,
    bookmarkedPages: Set<Int> = emptySet(),
    onToggleBookmark: (Int) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val page = ViewportPageInput(
        bitmap = bitmap,
        comicId = comicId,
        currentPage = currentPage,
        pageCount = pageCount,
        isLoading = isLoading,
        prevPageBitmap = prevPageBitmap,
        nextPageBitmap = nextPageBitmap,
        analysis = analysis,
        sharpenedBitmap = sharpenedBitmap,
        isTwoPageSpreadActive = isTwoPageSpreadActive,
        alwaysShowInPairs = alwaysShowInPairs,
        activeSpread = activeSpread,
        spreadSecondaryBitmap = spreadSecondaryBitmap,
        prevSpread = prevSpread,
        prevSpreadPrimaryBitmap = prevSpreadPrimaryBitmap,
        prevSpreadSecondaryBitmap = prevSpreadSecondaryBitmap,
        nextSpread = nextSpread,
        nextSpreadPrimaryBitmap = nextSpreadPrimaryBitmap,
        nextSpreadSecondaryBitmap = nextSpreadSecondaryBitmap,
        spreadPanelSteps = spreadPanelSteps,
        currentSpreadStepIndex = currentSpreadStepIndex,
        visiblePageTranslations = visiblePageTranslations,
        bookmarkedPages = bookmarkedPages
    )
    val config = ViewportDisplayConfig(
        readingMode = readingMode,
        comicType = comicType,
        currentStepIndex = currentStepIndex,
        showPanelGuides = showPanelGuides,
        dimOutsidePanel = dimOutsidePanel,
        autoRotateWidePanels = autoRotateWidePanels,
        panelSwipeAction = panelSwipeAction,
        doubleTapZoomScale = doubleTapZoomScale,
        pageTurnAnimation = pageTurnAnimation,
        panelTransitionAnimated = panelTransitionAnimated,
        eInkMode = eInkMode,
        scanPreset = scanPreset,
        scanContrast = scanContrast,
        isFullPagePeek = isFullPagePeek,
        fullPageFitMode = fullPageFitMode,
        accentColor = accentColor,
        onAccentColor = onAccentColor,
        secondaryAccentColor = secondaryAccentColor,
        useAutoPageBackground = useAutoPageBackground,
        autoMarginCrop = autoMarginCrop
    )
    val callbacks = ViewportCallbacks(
        pageTurnHandle = pageTurnHandle,
        pageZoomStates = pageZoomStates,
        onPageZoomStateChange = onPageZoomStateChange,
        onEnsurePageBitmapReady = onEnsurePageBitmapReady,
        onStepNext = onStepNext,
        onStepPrev = onStepPrev,
        onSelectBubbleStep = onSelectBubbleStep,
        onPageNext = onPageNext,
        onPagePrev = onPagePrev,
        onViewportSizeChanged = onViewportSizeChanged,
        onRequestHighRes = onRequestHighRes,
        onToggleGuidedMode = onToggleGuidedMode,
        onToggleHud = onToggleHud,
        onUserActivity = onUserActivity,
        onToggleBookmark = onToggleBookmark
    )
    ReaderViewportContent(
        page = page,
        config = config,
        callbacks = callbacks,
        modifier = modifier
    )
}

@Composable
private fun ReaderViewportContent(
    page: ViewportPageInput,
    config: ViewportDisplayConfig,
    callbacks: ViewportCallbacks,
    modifier: Modifier
) {
    val activeBitmap = if (!config.eInkMode &&
        config.scanPreset == ScanPreset.CLEAN &&
        page.sharpenedBitmap != null &&
        !page.sharpenedBitmap.isRecycled
    ) {
        page.sharpenedBitmap
    } else {
        page.bitmap
    }
    val imageBitmap = remember(activeBitmap) { activeBitmap.asImageBitmap() }
    val validSecondaryBitmap = page.spreadSecondaryBitmap?.takeIf { !it.isRecycled }
    val secondaryImageBitmap = remember(validSecondaryBitmap) { validSecondaryBitmap?.asImageBitmap() }
    val activeColorFilter = remember(config.eInkMode, config.scanPreset, config.scanContrast) {
        if (config.eInkMode || ScanEnhancementUtils.isIdentity(config.scanPreset, config.scanContrast)) {
            null
        } else {
            val androidMatrix = ScanEnhancementUtils.createColorMatrix(config.scanPreset, config.scanContrast)
            ColorFilter.colorMatrix(ColorMatrix(androidMatrix.array))
        }
    }

    val textMeasurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    val coroutineScope = rememberCoroutineScope()
    val translatedOverlayPainter = remember { TranslatedOverlayPainter() }
    val fillerStoryContinuesText = stringResource(R.string.reader_filler_story_continues)

    val state = remember(page.comicId) { ReaderViewportRuntimeState() }
    val controller = remember(page.comicId, coroutineScope) {
        ReaderViewportController(state, coroutineScope, density, haptic)
    }

    if (callbacks.pageZoomStates == null && state.lastFallbackZoomPage != page.currentPage) {
        state.lastFallbackZoomPage = page.currentPage
        state.fallbackZoomStates[page.currentPage] = ZoomState()
    }
    val currentPageZoomState: ZoomState = if (callbacks.pageZoomStates != null) {
        callbacks.pageZoomStates[page.currentPage] ?: ZoomState()
    } else {
        state.fallbackZoomStates[page.currentPage] ?: ZoomState()
    }
    val persistFullPageZoomState: (Int, ZoomState) -> Unit = { pageIdx, nextZoom ->
        if (callbacks.onPageZoomStateChange != null) {
            callbacks.onPageZoomStateChange.invoke(pageIdx, nextZoom)
        } else {
            state.fallbackZoomStates[pageIdx] = nextZoom
        }
    }

    val fullPageZoomScaleAnim = remember(page.currentPage) {
        Animatable(currentPageZoomState.scale)
    }
    val fullPageZoomOffsetAnim = remember(page.currentPage) {
        Animatable(currentPageZoomState.offset, Offset.VectorConverter)
    }

    if (state.lastFitScrollPage != page.currentPage || state.lastFitScrollMode != config.fullPageFitMode) {
        state.lastFitScrollPage = page.currentPage
        state.lastFitScrollMode = config.fullPageFitMode
        state.fitScrollTx = 0f
        state.fitScrollTy = 0f
    }

    val isNormalFullPageMode = config.readingMode == ReadingMode.FULL_PAGE || config.isFullPagePeek

    controller.syncBase(
        page = page,
        config = config,
        callbacks = callbacks,
        activeBitmap = activeBitmap,
        validSecondaryBitmap = validSecondaryBitmap,
        currentPageZoomState = currentPageZoomState,
        persistFullPageZoomState = persistFullPageZoomState,
        fullPageZoomScaleAnim = fullPageZoomScaleAnim,
        fullPageZoomOffsetAnim = fullPageZoomOffsetAnim,
        isNormalFullPageMode = isNormalFullPageMode,
        density = density,
        haptic = haptic
    )

    state.seedPageCache(page, validSecondaryBitmap)

    ReaderViewportSideEffects(
        page = page,
        config = config,
        callbacks = callbacks,
        state = state,
        controller = controller,
        validSecondaryBitmap = validSecondaryBitmap,
        currentPageZoomState = currentPageZoomState,
        fullPageZoomScaleAnim = fullPageZoomScaleAnim,
        fullPageZoomOffsetAnim = fullPageZoomOffsetAnim
    )

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val boxW = with(density) { maxWidth.toPx() }.coerceAtLeast(1f)
        val boxH = with(density) { maxHeight.toPx() }.coerceAtLeast(1f)

        LaunchedEffect(boxW, boxH) {
            callbacks.onViewportSizeChanged(boxW.roundToInt(), boxH.roundToInt())
        }

        val currentBitmapIsWide = SpreadLayoutCalculator.isWideSpreadDimensions(page.bitmap.width, page.bitmap.height)
        val showTwoPageSlots = page.isTwoPageSpreadActive && page.activeSpread != null
        val isWideSpread = page.isTwoPageSpreadActive && (page.activeSpread?.isWideSinglePage == true || currentBitmapIsWide)
        val isCenteredSoloPreDouble = showTwoPageSlots &&
            !isWideSpread &&
            config.readingMode == ReadingMode.FULL_PAGE &&
            page.activeSpread?.isPrecedingWideDoublePage == true &&
            !page.alwaysShowInPairs
        val isDualBitmapSpread = showTwoPageSlots && !isWideSpread && !isCenteredSoloPreDouble

        val crops = rememberMarginCropRects(
            autoMarginCrop = config.autoMarginCrop,
            activeBitmap = activeBitmap,
            isDualBitmapSpread = isDualBitmapSpread,
            spreadSlot = page.activeSpread,
            currentPage = page.currentPage,
            validSecondaryBitmap = validSecondaryBitmap
        )

        val layout = computeViewportLayout(
            page = page,
            config = config,
            activeBitmap = activeBitmap,
            imageBitmap = imageBitmap,
            validSecondaryBitmap = validSecondaryBitmap,
            secondaryImageBitmap = secondaryImageBitmap,
            crops = crops,
            boxW = boxW,
            boxH = boxH,
            fitScrollTx = state.fitScrollTx,
            fitScrollTy = state.fitScrollTy,
            isNormalFullPageMode = isNormalFullPageMode
        )

        LaunchedEffect(
            page.currentPage,
            config.fullPageFitMode,
            config.comicType,
            page.isTwoPageSpreadActive,
            page.alwaysShowInPairs,
            config.autoMarginCrop
        ) {
            state.fitScrollTx = layout.defaultManualTx
            state.fitScrollTy = layout.defaultManualTy
        }

        val folds = rememberCornerFoldState(
            currentPage = page.currentPage,
            isDualBitmapSpread = layout.isDualBitmapSpread,
            isNormalFullPageMode = isNormalFullPageMode,
            spreadSlot = page.activeSpread,
            bookmarkedPages = page.bookmarkedPages,
            eInkMode = config.eInkMode
        )

        val basePose = computeBaseCameraPose(
            readingMode = config.readingMode,
            isNormalFullPageMode = isNormalFullPageMode,
            activeStepIsOverview = layout.activeStepIsOverview,
            activeFocusRect = layout.activeFocusRect,
            autoRotateWidePanels = config.autoRotateWidePanels,
            layout = layout
        )
        val targetPose = computeTargetCameraPose(
            readingMode = config.readingMode,
            isNormalFullPageMode = isNormalFullPageMode,
            basePose = basePose,
            state = state
        )

        val currentStepKey = "${page.currentPage}#${config.currentStepIndex}#${page.currentSpreadStepIndex}"
        val isStepTransition = remember(page.currentPage, config.currentStepIndex, page.currentSpreadStepIndex) {
            val prev = state.prevStepKey
            state.prevStepKey = currentStepKey
            prev != null && prev != currentStepKey
        }
        val useInstantPanelSnap = config.eInkMode || (!config.panelTransitionAnimated &&
            isStepTransition &&
            !isNormalFullPageMode &&
            config.readingMode != ReadingMode.FULL_PAGE &&
            state.panelExtraScale <= 1.03f &&
            !state.panelHasManualPan)
        val cameraSpec = if (useInstantPanelSnap || config.eInkMode) {
            snap<Float>()
        } else {
            spring<Float>(dampingRatio = 0.90f, stiffness = 750f)
        }

        val animScale by animateFloatAsState(targetPose.scale, cameraSpec, label = "panelScale")
        val animTx by animateFloatAsState(targetPose.tx, cameraSpec, label = "panelTx")
        val animTy by animateFloatAsState(targetPose.ty, cameraSpec, label = "panelTy")
        val animRotation by animateFloatAsState(targetPose.rotation, cameraSpec, label = "panelRotation")

        controller.syncLayout(
            layout = layout,
            basePose = basePose
        )

        LaunchedEffect(page.currentPage, activeBitmap, state.cacheReadyTick, state.pendingDoubleTapZoom) {
            val pending = state.pendingDoubleTapZoom ?: return@LaunchedEffect
            if (pending.first != page.currentPage) return@LaunchedEffect
            val readyBmp = controller.resolveCachedPageBitmap(page.currentPage)
            if (readyBmp != null && !readyBmp.isRecycled) {
                state.pendingDoubleTapZoom = null
                controller.runFullPageZoomToggle(pending.second)
            }
        }

        val outerGestureModifier = if (isNormalFullPageMode) {
            Modifier
                .fillMaxSize()
                .pointerInput(isNormalFullPageMode) {
                    controller.handleFullPagePointerEvents(this)
                }
        } else {
            Modifier
                .fillMaxSize()
                .pointerInput(layout.boxW, layout.boxH, layout.fittedW, layout.fittedH, layout.baseLeft, layout.baseTop) {
                    controller.handlePanelTapGestures(this)
                }
                .pointerInput(config.readingMode, layout.boxW, layout.boxH, layout.fittedW, layout.fittedH) {
                    controller.handlePanelPointerEvents(this)
                }
        }

        val fullPageTapModifier = if (isNormalFullPageMode) {
            Modifier
                .fillMaxSize()
                .pointerInput(page.currentPage) {
                    detectTapGestures(
                        onDoubleTap = { offset -> controller.toggleFullPageZoom(offset) },
                        onTap = { offset -> controller.handleFullPageSingleTap(offset) },
                        onLongPress = { _ ->
                            controller.haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            controller.callbacks.onToggleGuidedMode()
                        }
                    )
                }
        } else {
            Modifier.fillMaxSize()
        }

        val appliedFullPageScale = if (isNormalFullPageMode) {
            if (config.eInkMode) currentPageZoomState.scale else fullPageZoomScaleAnim.value
        } else 1f
        val appliedFullPageOffset = if (isNormalFullPageMode) {
            if (config.eInkMode) currentPageZoomState.offset else fullPageZoomOffsetAnim.value
        } else Offset.Zero

        Box(modifier = outerGestureModifier) {
            Box(modifier = fullPageTapModifier) {
                ReaderMainPageCanvas(
                    page = page,
                    config = config,
                    layout = layout,
                    crops = crops,
                    folds = folds,
                    imageBitmap = imageBitmap,
                    activeColorFilter = activeColorFilter,
                    translatedOverlayPainter = translatedOverlayPainter,
                    textMeasurer = textMeasurer,
                    fillerStoryContinuesText = fillerStoryContinuesText,
                    isNormalFullPageMode = isNormalFullPageMode,
                    appliedFullPageScale = appliedFullPageScale,
                    appliedFullPageOffset = appliedFullPageOffset,
                    fitScrollTx = state.fitScrollTx,
                    fitScrollTy = state.fitScrollTy,
                    animScale = animScale,
                    animTx = animTx,
                    animTy = animTy,
                    animRotation = animRotation
                )

                BubbleZoomOverlayCard(
                    page = page,
                    config = config,
                    layout = layout,
                    imageBitmap = imageBitmap,
                    activeColorFilter = activeColorFilter,
                    translatedOverlayPainter = translatedOverlayPainter,
                    isNormalFullPageMode = isNormalFullPageMode,
                    curlActive = state.curlActive
                )
            }

            PageTurnAndEInkOverlay(
                page = page,
                config = config,
                state = state,
                validSecondaryBitmap = validSecondaryBitmap,
                boxW = boxW,
                boxH = boxH,
                fillerStoryContinuesText = fillerStoryContinuesText
            )
        }
    }
}

@Composable
private fun ReaderViewportSideEffects(
    page: ViewportPageInput,
    config: ViewportDisplayConfig,
    callbacks: ViewportCallbacks,
    state: ReaderViewportRuntimeState,
    controller: ReaderViewportController,
    validSecondaryBitmap: Bitmap?,
    currentPageZoomState: ZoomState,
    fullPageZoomScaleAnim: Animatable<Float, androidx.compose.animation.core.AnimationVector1D>,
    fullPageZoomOffsetAnim: Animatable<Offset, androidx.compose.animation.core.AnimationVector2D>
) {
    LaunchedEffect(page.currentPage) {
        state.fullPageZoomAnimJob?.cancel()
        state.fullPageZoomAnimJob = null
        state.pendingDoubleTapZoom = null
    }

    LaunchedEffect(page.comicId, page.currentPage, page.pageCount, page.activeSpread, page.isTwoPageSpreadActive) {
        val loader = controller.callbacks.onEnsurePageBitmapReady ?: return@LaunchedEffect
        val preloadTargets = buildList {
            if (page.isTwoPageSpreadActive) {
                page.nextSpread?.readingOrderPages?.let { addAll(it) }
                page.prevSpread?.readingOrderPages?.let { addAll(it) }
            }
            if (page.currentPage + 1 < page.pageCount) add(page.currentPage + 1)
            if (page.currentPage - 1 >= 0) add(page.currentPage - 1)
        }.distinct().filter { it in 0 until page.pageCount && it != page.currentPage }
        for (idx in preloadTargets) {
            val cacheKey = pageCacheKey(page.comicId, idx)
            val existing = state.pageBitmapCache[cacheKey]
            if (existing == null || existing.isRecycled) {
                val loaded = loader(idx)
                if (loaded != null && !loaded.isRecycled) {
                    state.pageBitmapCache[cacheKey] = loaded
                }
            }
        }
    }

    LaunchedEffect(page.currentPage, config.currentStepIndex, config.eInkMode) {
        if (state.isInitialPageOrStep) {
            state.isInitialPageOrStep = false
            return@LaunchedEffect
        }
        if (config.eInkMode) {
            state.eInkFlashPhase = 1
            delay(40L)
            state.eInkFlashPhase = 2
            delay(40L)
            state.eInkFlashPhase = 0
        } else {
            state.eInkFlashPhase = 0
        }
    }

    LaunchedEffect(
        page.bitmap,
        page.currentPage,
        page.activeSpread,
        validSecondaryBitmap,
        page.isTwoPageSpreadActive,
        page.isLoading,
        config.eInkMode
    ) {
        if (page.isLoading || page.bitmap.isRecycled) return@LaunchedEffect
        if (page.isTwoPageSpreadActive && (page.activeSpread == null || page.currentPage !in page.activeSpread.readingOrderPages)) {
            return@LaunchedEffect
        }
        if (state.awaitingCommittedPage != null && state.awaitingCommittedPage == page.currentPage) {
            state.resetCurlVisuals(clearInteractive = false, clearAwaiting = true)
            state.pageTurnProgress.snapTo(1f)
        } else if (config.eInkMode && state.curlActive) {
            state.resetCurlVisuals(clearInteractive = true, clearAwaiting = true)
            state.pageTurnProgress.snapTo(1f)
        }
    }

    LaunchedEffect(page.bitmap, config.readingMode, config.currentStepIndex, page.currentSpreadStepIndex, config.isFullPagePeek) {
        state.clearPanelManualTransform()
    }

    val isGuidedModeActive = (config.readingMode == ReadingMode.PANEL_BY_PANEL || config.readingMode == ReadingMode.BUBBLE_ZOOM) &&
        !config.isFullPagePeek
    LaunchedEffect(page.currentPage, isGuidedModeActive) {
        if (isGuidedModeActive) {
            callbacks.onRequestHighRes()
        }
    }

    LaunchedEffect(page.currentPage, currentPageZoomState, config.eInkMode) {
        if (state.fullPageZoomAnimJob?.isActive != true) {
            if (abs(fullPageZoomScaleAnim.value - currentPageZoomState.scale) > 0.001f) {
                fullPageZoomScaleAnim.snapTo(currentPageZoomState.scale)
            }
            if ((fullPageZoomOffsetAnim.value - currentPageZoomState.offset).getDistance() > 0.5f) {
                fullPageZoomOffsetAnim.snapTo(currentPageZoomState.offset)
            }
        }
    }

    DisposableEffect(callbacks.pageTurnHandle) {
        callbacks.pageTurnHandle?.onTurnPage = { dir ->
            controller.turnPage(dir, 0f, null)
        }
        onDispose {
            callbacks.pageTurnHandle?.onTurnPage = null
        }
    }

    val volumeController = LocalVolumeKeyController.current
    DisposableEffect(volumeController) {
        volumeController.registerZoomResetInterceptor {
            val isPanelMode = controller.config.readingMode == ReadingMode.PANEL_BY_PANEL && !controller.config.isFullPagePeek
            val isPanelZoomed = isPanelMode && (state.panelExtraScale > 1.03f || state.panelHasManualPan)
            if (isPanelZoomed) {
                state.clearPanelManualTransform()
                controller.callbacks.onUserActivity()
                true
            } else {
                false
            }
        }
        onDispose {
            volumeController.unregisterZoomResetInterceptor()
        }
    }
}

internal fun findBubbleStepIndexAtNormalizedPoint(
    normX: Float,
    normY: Float,
    steps: List<Pair<Int, NormalizedRect>>
): Int? {
    if (steps.isEmpty()) return null

    fun distSqToCenter(rect: NormalizedRect): Float {
        val dx = normX - rect.centerX
        val dy = normY - rect.centerY
        return dx * dx + dy * dy
    }

    val exactMatches = steps.filter { (_, rect) -> rect.contains(normX, normY) }
    if (exactMatches.isNotEmpty()) {
        return exactMatches
            .minWith(compareBy<Pair<Int, NormalizedRect>> { it.second.area }.thenBy { distSqToCenter(it.second) })
            .first
    }

    val paddedMatches = steps.filter { (_, rect) -> rect.padded(0.018f, 0.015f).contains(normX, normY) }
    if (paddedMatches.isNotEmpty()) {
        return paddedMatches
            .minByOrNull { distSqToCenter(it.second) }
            ?.first
    }

    return null
}

internal fun computeBubbleZoomScale(
    configuredZoomScale: Float,
    origScreenW: Float,
    origScreenH: Float,
    maxPopW: Float,
    maxPopH: Float
): Float {
    val safeW = origScreenW.coerceAtLeast(1f)
    val safeH = origScreenH.coerceAtLeast(1f)
    val fitCapScale = min(maxPopW / safeW, maxPopH / safeH).coerceAtLeast(1.0f)
    val requestedScale = configuredZoomScale.coerceIn(1.5f, 3.0f)
    return requestedScale.coerceAtMost(fitCapScale)
}
