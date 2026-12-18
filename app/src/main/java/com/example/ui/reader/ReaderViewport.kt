package com.example.ui.reader

import android.graphics.Bitmap
import android.util.Log
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import kotlinx.coroutines.delay
import kotlinx.coroutines.joinAll
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.translation.TranslatedPageOverlay
import com.example.model.ComicType
import com.example.model.FullPageFitMode
import com.example.model.NormalizedRect
import com.example.model.PageAnalysisResult
import com.example.model.PageTurnAnimation
import com.example.model.PanelSwipeAction
import com.example.model.ReadingDirection
import com.example.model.ReadingMode
import com.example.model.ScanEnhancementUtils
import com.example.model.ScanPreset
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

private const val TAG_FULL_PAGE_ZOOM = "PanelFlowFullPageZoom"
private const val FULL_PAGE_ZOOM_ANIM_MS = 250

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

private fun pageCacheKey(comicId: String, pageIndex: Int): String = "$comicId#$pageIndex"

private data class CameraPose(
    val scale: Float,
    val tx: Float,
    val ty: Float,
    val rotation: Float = 0f
)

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
    val activeBitmap = if (!eInkMode &&
        scanPreset == ScanPreset.CLEAN &&
        sharpenedBitmap != null &&
        !sharpenedBitmap.isRecycled
    ) {
        sharpenedBitmap
    } else {
        bitmap
    }
    val imageBitmap = remember(activeBitmap) { activeBitmap.asImageBitmap() }
    val validSecondaryBitmap = spreadSecondaryBitmap?.takeIf { !it.isRecycled }
    val secondaryImageBitmap = remember(validSecondaryBitmap) { validSecondaryBitmap?.asImageBitmap() }
    val activeColorFilter = remember(eInkMode, scanPreset, scanContrast) {
        if (eInkMode || ScanEnhancementUtils.isIdentity(scanPreset, scanContrast)) {
            null
        } else {
            val androidMatrix = ScanEnhancementUtils.createColorMatrix(scanPreset, scanContrast)
            ColorFilter.colorMatrix(ColorMatrix(androidMatrix.array))
        }
    }
    val textMeasurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    val coroutineScope = rememberCoroutineScope()
    val translatedOverlayPainter = remember { TranslatedOverlayPainter() }
    val fillerStoryContinuesText = stringResource(R.string.reader_filler_story_continues)

    // Full Page zoom state lives in ReaderViewModel (pageZoomStates Map<Int, ZoomState>).
    // Fallback map is used only when ReaderViewport is rendered standalone without a ViewModel.
    val fallbackZoomStates = remember(comicId) { mutableStateMapOf<Int, ZoomState>() }
    var lastFallbackZoomPage by remember(comicId) { mutableIntStateOf(-1) }
    if (pageZoomStates == null && lastFallbackZoomPage != currentPage) {
        lastFallbackZoomPage = currentPage
        fallbackZoomStates[currentPage] = ZoomState()
    }
    val currentPageZoomState: ZoomState = if (pageZoomStates != null) {
        pageZoomStates[currentPage] ?: ZoomState()
    } else {
        fallbackZoomStates[currentPage] ?: ZoomState()
    }
    val persistFullPageZoomState: (Int, ZoomState) -> Unit = { pageIdx, nextZoom ->
        if (onPageZoomStateChange != null) {
            onPageZoomStateChange(pageIdx, nextZoom)
        } else {
            fallbackZoomStates[pageIdx] = nextZoom
        }
    }

    // Animatables keyed strictly by currentPage (final state lives in ViewModel; never reset on recomposition)
    val fullPageZoomScaleAnim = remember(currentPage) {
        Animatable(currentPageZoomState.scale)
    }
    val fullPageZoomOffsetAnim = remember(currentPage) {
        Animatable(currentPageZoomState.offset, Offset.VectorConverter)
    }
    var fullPageZoomAnimJob by remember { mutableStateOf<Job?>(null) }
    var pendingDoubleTapZoom by remember(currentPage) { mutableStateOf<Pair<Int, Offset>?>(null) }
    var cacheReadyTick by remember { mutableIntStateOf(0) }

    LaunchedEffect(currentPage) {
        fullPageZoomAnimJob?.cancel()
        fullPageZoomAnimJob = null
    }

    // Scroll offset at 1.0x for Fit Width / Fit Height modes (independent of double-tap zoom)
    var fitScrollTx by remember(currentPage, fullPageFitMode) { mutableFloatStateOf(0f) }
    var fitScrollTy by remember(currentPage, fullPageFitMode) { mutableFloatStateOf(0f) }

    // Extra double-tap / pinch / drag-pan state inside Panel-by-Panel mode (untouched)
    var panelExtraScale by remember { mutableFloatStateOf(1f) }
    var panelExtraTx by remember { mutableFloatStateOf(0f) }
    var panelExtraTy by remember { mutableFloatStateOf(0f) }
    var panelHasManualPan by remember { mutableStateOf(false) }

    // In-memory double-buffer page bitmap cache keyed by comicId + pageIndex
    val pageBitmapCache = remember(comicId) {
        object : LinkedHashMap<String, Bitmap>(16, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Bitmap>?): Boolean {
                return size > 12
            }
        }
    }
    if (!bitmap.isRecycled) {
        pageBitmapCache[pageCacheKey(comicId, currentPage)] = bitmap
    }
    prevPageBitmap?.takeIf { !it.isRecycled }?.let {
        if (currentPage > 0) pageBitmapCache[pageCacheKey(comicId, currentPage - 1)] = it
    }
    nextPageBitmap?.takeIf { !it.isRecycled }?.let {
        if (currentPage + 1 < pageCount) pageBitmapCache[pageCacheKey(comicId, currentPage + 1)] = it
    }
    activeSpread?.let { spread ->
        val secIdx = if (spread.primaryPageIndex == currentPage) spread.secondaryPageIndex else spread.primaryPageIndex
        if (secIdx != null && validSecondaryBitmap != null) {
            pageBitmapCache[pageCacheKey(comicId, secIdx)] = validSecondaryBitmap
        }
    }
    prevSpread?.let { spread ->
        prevSpreadPrimaryBitmap?.takeIf { !it.isRecycled }?.let {
            pageBitmapCache[pageCacheKey(comicId, spread.primaryPageIndex)] = it
        }
        spread.secondaryPageIndex?.let { secIdx ->
            prevSpreadSecondaryBitmap?.takeIf { !it.isRecycled }?.let {
                pageBitmapCache[pageCacheKey(comicId, secIdx)] = it
            }
        }
    }
    nextSpread?.let { spread ->
        nextSpreadPrimaryBitmap?.takeIf { !it.isRecycled }?.let {
            pageBitmapCache[pageCacheKey(comicId, spread.primaryPageIndex)] = it
        }
        spread.secondaryPageIndex?.let { secIdx ->
            nextSpreadSecondaryBitmap?.takeIf { !it.isRecycled }?.let {
                pageBitmapCache[pageCacheKey(comicId, secIdx)] = it
            }
        }
    }

    val latestOnEnsurePageBitmapReady by rememberUpdatedState(onEnsurePageBitmapReady)
    LaunchedEffect(comicId, currentPage, pageCount, activeSpread, isTwoPageSpreadActive) {
        val loader = latestOnEnsurePageBitmapReady ?: return@LaunchedEffect
        val preloadTargets = buildList {
            if (isTwoPageSpreadActive) {
                nextSpread?.readingOrderPages?.let { addAll(it) }
                prevSpread?.readingOrderPages?.let { addAll(it) }
            }
            if (currentPage + 1 < pageCount) add(currentPage + 1)
            if (currentPage - 1 >= 0) add(currentPage - 1)
        }.distinct().filter { it in 0 until pageCount && it != currentPage }
        for (idx in preloadTargets) {
            val cacheKey = pageCacheKey(comicId, idx)
            val existing = pageBitmapCache[cacheKey]
            if (existing == null || existing.isRecycled) {
                val loaded = loader(idx)
                if (loaded != null && !loaded.isRecycled) {
                    pageBitmapCache[cacheKey] = loaded
                }
            }
        }
    }

    // Book page-turn double-buffer state (unified across finger swipe, edge taps, and volume buttons)
    var curlActive by remember { mutableStateOf(false) }
    var curlIsSpreadMode by remember { mutableStateOf(false) }
    var curlTurningBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var curlUnderneathBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var curlTurningSpreadVisual by remember { mutableStateOf<SpreadFlipVisual?>(null) }
    var curlUnderneathSpreadVisual by remember { mutableStateOf<SpreadFlipVisual?>(null) }
    var curlMovingRightToLeft by remember { mutableStateOf(true) }
    var curlTurningOnLeftSide by remember { mutableStateOf(true) }
    var awaitingCommittedPage by remember { mutableStateOf<Int?>(null) }
    var isTurningPage by remember { mutableStateOf(false) }
    var activeTurnToken by remember { mutableIntStateOf(0) }
    var interactiveDragProgress by remember { mutableStateOf<Float?>(null) }
    var curlAnimationJob by remember { mutableStateOf<Job?>(null) }
    val pageTurnProgress = remember { Animatable(1f) }

    // E-ink anti-ghosting refresh waveform state
    var eInkFlashPhase by remember { mutableIntStateOf(0) }
    var isInitialPageOrStep by remember { mutableStateOf(true) }

    LaunchedEffect(currentPage, currentStepIndex, eInkMode) {
        if (isInitialPageOrStep) {
            isInitialPageOrStep = false
            return@LaunchedEffect
        }
        if (eInkMode) {
            // E-ink refresh cycle: brief inverted flash (40ms) + clearing flash (40ms) to reset e-ink particles
            eInkFlashPhase = 1
            delay(40L)
            eInkFlashPhase = 2
            delay(40L)
            eInkFlashPhase = 0
        } else {
            eInkFlashPhase = 0
        }
    }

    // Seamless double-buffer handoff: once the committed page arrives on the base canvas,
    // drop the settled flip overlay on the exact same frame with zero flash or reload.
    LaunchedEffect(
        bitmap,
        currentPage,
        activeSpread,
        validSecondaryBitmap,
        isTwoPageSpreadActive,
        isLoading,
        eInkMode
    ) {
        if (isLoading || bitmap.isRecycled) return@LaunchedEffect
        if (isTwoPageSpreadActive && (activeSpread == null || currentPage !in activeSpread.readingOrderPages)) {
            return@LaunchedEffect
        }
        if (awaitingCommittedPage != null && awaitingCommittedPage == currentPage) {
            awaitingCommittedPage = null
            curlAnimationJob?.cancel()
            curlAnimationJob = null
            curlActive = false
            curlIsSpreadMode = false
            curlTurningBitmap = null
            curlUnderneathBitmap = null
            curlTurningSpreadVisual = null
            curlUnderneathSpreadVisual = null
            isTurningPage = false
            pageTurnProgress.snapTo(1f)
        } else if (eInkMode && curlActive) {
            awaitingCommittedPage = null
            interactiveDragProgress = null
            curlAnimationJob?.cancel()
            curlAnimationJob = null
            curlActive = false
            curlIsSpreadMode = false
            curlTurningBitmap = null
            curlUnderneathBitmap = null
            curlTurningSpreadVisual = null
            curlUnderneathSpreadVisual = null
            isTurningPage = false
            pageTurnProgress.snapTo(1f)
        }
    }

    LaunchedEffect(bitmap, readingMode, currentStepIndex, currentSpreadStepIndex, isFullPagePeek) {
        panelExtraScale = 1f
        panelExtraTx = 0f
        panelExtraTy = 0f
        panelHasManualPan = false
    }

    val isNormalFullPageMode = readingMode == ReadingMode.FULL_PAGE || isFullPagePeek

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val boxW = with(density) { maxWidth.toPx() }.coerceAtLeast(1f)
        val boxH = with(density) { maxHeight.toPx() }.coerceAtLeast(1f)

        LaunchedEffect(boxW, boxH) {
            onViewportSizeChanged(boxW.roundToInt(), boxH.roundToInt())
        }

        // High-res decode is requested for Panel-by-Panel and Bubble Zoom guided modes.
        // In Full Page mode, zoom reuses the already-cached page bitmap without reloading from disk.
        val isGuidedModeActive = (readingMode == ReadingMode.PANEL_BY_PANEL || readingMode == ReadingMode.BUBBLE_ZOOM) && !isFullPagePeek
        LaunchedEffect(currentPage, isGuidedModeActive) {
            if (isGuidedModeActive) {
                onRequestHighRes()
            }
        }

        // Keep Animatables aligned with ViewModel's ZoomState on page switch / E-Ink toggle without interrupting active tween
        LaunchedEffect(currentPage, currentPageZoomState, eInkMode) {
            if (fullPageZoomAnimJob?.isActive != true) {
                if (abs(fullPageZoomScaleAnim.value - currentPageZoomState.scale) > 0.001f) {
                    fullPageZoomScaleAnim.snapTo(currentPageZoomState.scale)
                }
                if ((fullPageZoomOffsetAnim.value - currentPageZoomState.offset).getDistance() > 0.5f) {
                    fullPageZoomOffsetAnim.snapTo(currentPageZoomState.offset)
                }
            }
        }

        val bmpW = imageBitmap.width.toFloat().coerceAtLeast(1f)
        val bmpH = imageBitmap.height.toFloat().coerceAtLeast(1f)

        // Landscape 2-page spread geometry (cover solo on right for Comic / left for Manga; wide double-page solo unsplit;
        // solo normal page preceding a wide double-page shows paper filler + speech bubble if alwaysShowInPairs=true,
        // or centers solo on paper background if alwaysShowInPairs=false — strictly in Full Page horizontal 2-page mode)
        val currentBitmapIsWide = SpreadLayoutCalculator.isWideSpreadDimensions(bitmap.width, bitmap.height)
        val spreadSlot = activeSpread
        val showTwoPageSlots = isTwoPageSpreadActive && spreadSlot != null
        val isWideSpread = isTwoPageSpreadActive && (spreadSlot?.isWideSinglePage == true || currentBitmapIsWide)
        val applyPreDoublePairRule = showTwoPageSlots &&
            !isWideSpread &&
            readingMode == ReadingMode.FULL_PAGE &&
            spreadSlot?.isPrecedingWideDoublePage == true
        val showFillerOnLeft = applyPreDoublePairRule && alwaysShowInPairs && spreadSlot?.hasFillerOnLeft == true
        val showFillerOnRight = applyPreDoublePairRule && alwaysShowInPairs && spreadSlot?.hasFillerOnRight == true
        val isCenteredSoloPreDouble = applyPreDoublePairRule && !alwaysShowInPairs
        val isDualBitmapSpread = showTwoPageSlots && !isWideSpread && !isCenteredSoloPreDouble

        val leftSpreadImage = if (isDualBitmapSpread && spreadSlot != null) {
            when {
                spreadSlot.leftPageIndex == currentPage -> imageBitmap
                spreadSlot.leftPageIndex != null -> secondaryImageBitmap
                else -> null
            }
        } else {
            null
        }
        val rightSpreadImage = if (isDualBitmapSpread && spreadSlot != null) {
            when {
                spreadSlot.rightPageIndex == currentPage -> imageBitmap
                spreadSlot.rightPageIndex != null -> secondaryImageBitmap
                else -> null
            }
        } else {
            null
        }

        val pageCropRect by produceState(
            initialValue = PageMarginCropDetector.FULL_PAGE_BOUNDS,
            key1 = autoMarginCrop,
            key2 = activeBitmap
        ) {
            value = if (!autoMarginCrop) {
                PageMarginCropDetector.FULL_PAGE_BOUNDS
            } else {
                withContext(Dispatchers.Default) {
                    PageMarginCropDetector.detectContentBounds(activeBitmap)
                }
            }
        }
        val leftSpreadBitmap = if (isDualBitmapSpread && spreadSlot != null) {
            when {
                spreadSlot.leftPageIndex == currentPage -> activeBitmap
                spreadSlot.leftPageIndex != null -> validSecondaryBitmap
                else -> null
            }
        } else {
            null
        }
        val rightSpreadBitmap = if (isDualBitmapSpread && spreadSlot != null) {
            when {
                spreadSlot.rightPageIndex == currentPage -> activeBitmap
                spreadSlot.rightPageIndex != null -> validSecondaryBitmap
                else -> null
            }
        } else {
            null
        }
        val leftSpreadCropRect by produceState(
            initialValue = PageMarginCropDetector.FULL_PAGE_BOUNDS,
            key1 = autoMarginCrop,
            key2 = leftSpreadBitmap
        ) {
            value = if (!autoMarginCrop || leftSpreadBitmap == null) {
                PageMarginCropDetector.FULL_PAGE_BOUNDS
            } else {
                withContext(Dispatchers.Default) {
                    PageMarginCropDetector.detectContentBounds(
                        bitmap = leftSpreadBitmap,
                        preserveRightEdge = true
                    )
                }
            }
        }
        val rightSpreadCropRect by produceState(
            initialValue = PageMarginCropDetector.FULL_PAGE_BOUNDS,
            key1 = autoMarginCrop,
            key2 = rightSpreadBitmap
        ) {
            value = if (!autoMarginCrop || rightSpreadBitmap == null) {
                PageMarginCropDetector.FULL_PAGE_BOUNDS
            } else {
                withContext(Dispatchers.Default) {
                    PageMarginCropDetector.detectContentBounds(
                        bitmap = rightSpreadBitmap,
                        preserveLeftEdge = true
                    )
                }
            }
        }

        val effectiveSingleCrop = if (!isDualBitmapSpread && autoMarginCrop) {
            pageCropRect
        } else {
            PageMarginCropDetector.FULL_PAGE_BOUNDS
        }

        val contentW: Float
        val contentH: Float
        val framingW: Float
        val framingH: Float
        if (isDualBitmapSpread) {
            val slotPageW = max(leftSpreadImage?.width ?: 0, rightSpreadImage?.width ?: 0)
                .toFloat()
                .coerceAtLeast(bmpW)
            val slotPageH = max(leftSpreadImage?.height ?: 0, rightSpreadImage?.height ?: 0)
                .toFloat()
                .coerceAtLeast(bmpH)
            contentW = slotPageW * 2f
            contentH = slotPageH
            framingW = contentW
            framingH = contentH
        } else {
            contentW = bmpW
            contentH = bmpH
            framingW = (bmpW * effectiveSingleCrop.width).coerceAtLeast(1f)
            framingH = (bmpH * effectiveSingleCrop.height).coerceAtLeast(1f)
        }

        val baseScale = if (isWideSpread || isCenteredSoloPreDouble) {
            // Double-page spreads and solo pre-double pages (when alwaysShowInPairs=false) always center with ContentScale.Fit
            min(boxW / framingW, boxH / framingH)
        } else if (isNormalFullPageMode) {
            when (fullPageFitMode) {
                FullPageFitMode.FIT_PAGE -> min(boxW / framingW, boxH / framingH)
                FullPageFitMode.FIT_WIDTH -> boxW / framingW
                FullPageFitMode.FIT_HEIGHT -> boxH / framingH
            }
        } else {
            min(boxW / framingW, boxH / framingH)
        }
        val fittedW = contentW * baseScale
        val fittedH = contentH * baseScale
        val visibleFittedW = framingW * baseScale
        val visibleFittedH = framingH * baseScale
        val baseLeft = if (!isDualBitmapSpread && PageMarginCropDetector.isEffectivelyCropped(effectiveSingleCrop)) {
            boxW * 0.5f - effectiveSingleCrop.centerX * fittedW
        } else {
            (boxW - fittedW) * 0.5f
        }
        val baseTop = if (!isDualBitmapSpread && PageMarginCropDetector.isEffectivelyCropped(effectiveSingleCrop)) {
            boxH * 0.5f - effectiveSingleCrop.centerY * fittedH
        } else {
            (boxH - fittedH) * 0.5f
        }

        val defaultManualTx = if (isNormalFullPageMode && fullPageFitMode == FullPageFitMode.FIT_HEIGHT && visibleFittedW > boxW) {
            val maxX = (visibleFittedW - boxW) * 0.5f
            if (comicType == ComicType.MANGA) -maxX else maxX
        } else {
            0f
        }
        val defaultManualTy = if (isNormalFullPageMode && fullPageFitMode == FullPageFitMode.FIT_WIDTH && visibleFittedH > boxH) {
            (visibleFittedH - boxH) * 0.5f
        } else {
            0f
        }

        // Reset Fit-Width / Fit-Height baseline scroll only when page or fit mode changes (never resets double-tap zoom!)
        LaunchedEffect(currentPage, fullPageFitMode, comicType, isTwoPageSpreadActive, alwaysShowInPairs, autoMarginCrop) {
            fitScrollTx = defaultManualTx
            fitScrollTy = defaultManualTy
        }

        val isStepGuidedMode = readingMode == ReadingMode.PANEL_BY_PANEL || readingMode == ReadingMode.BUBBLE_ZOOM
        val useSpreadPanelSteps = showTwoPageSlots &&
            isStepGuidedMode &&
            spreadPanelSteps.isNotEmpty()
        val activeSpreadStep = if (useSpreadPanelSteps) {
            spreadPanelSteps.getOrNull(currentSpreadStepIndex)
        } else {
            null
        }
        val activePanelStep = when (readingMode) {
            ReadingMode.PANEL_BY_PANEL -> analysis?.panelSteps?.getOrNull(currentStepIndex)
            ReadingMode.BUBBLE_ZOOM -> analysis?.bubbleSteps?.getOrNull(currentStepIndex)
            else -> null
        }
        val activeStepIsOverview = when (readingMode) {
            ReadingMode.PANEL_BY_PANEL, ReadingMode.BUBBLE_ZOOM -> if (useSpreadPanelSteps) {
                activeSpreadStep?.isFullPageOverview != false
            } else {
                activePanelStep?.isFullPageOverview != false
            }
            ReadingMode.FULL_PAGE, ReadingMode.VERTICAL_SCROLL -> true
        }

        val activeFocusRect: NormalizedRect = when {
            isNormalFullPageMode -> NormalizedRect(0f, 0f, 1f, 1f)
            useSpreadPanelSteps -> activeSpreadStep?.spreadBounds ?: NormalizedRect(0f, 0f, 1f, 1f)
            analysis == null -> NormalizedRect(0f, 0f, 1f, 1f)
            isStepGuidedMode -> {
                activePanelStep?.bounds ?: NormalizedRect(0f, 0f, 1f, 1f)
            }
            else -> NormalizedRect(0f, 0f, 1f, 1f)
        }

        // Compute exact rendered sheet bounds for normal Full Page mode so tap hit-testing and Canvas dog-ear drawing stay 1:1 aligned
        val clipSingleMarginsInFullPage = !isDualBitmapSpread &&
            PageMarginCropDetector.isEffectivelyCropped(effectiveSingleCrop) &&
            (readingMode != ReadingMode.PANEL_BY_PANEL || activeStepIsOverview)

        val singleSheetRect: Rect? = if (!isDualBitmapSpread) {
            val sLeft = baseLeft + fitScrollTx
            val sTop = baseTop + fitScrollTy
            if (clipSingleMarginsInFullPage) {
                val cLeft = sLeft + effectiveSingleCrop.left * fittedW
                val cTop = sTop + effectiveSingleCrop.top * fittedH
                val cW = effectiveSingleCrop.width * fittedW
                val cH = effectiveSingleCrop.height * fittedH
                Rect(cLeft, cTop, cLeft + cW, cTop + cH)
            } else {
                Rect(sLeft, sTop, sLeft + fittedW, sTop + fittedH)
            }
        } else {
            null
        }

        val applySpreadCropInFullPage = isDualBitmapSpread &&
            autoMarginCrop &&
            (!useSpreadPanelSteps || activeStepIsOverview)

        val leftSheetRect: Rect? = if (isDualBitmapSpread && leftSpreadImage != null) {
            val sLeft = baseLeft + fitScrollTx
            val sTop = baseTop + fitScrollTy
            val halfW = fittedW * 0.5f
            val spineX = sLeft + halfW
            val lCrop = if (applySpreadCropInFullPage) leftSpreadCropRect else PageMarginCropDetector.FULL_PAGE_BOUNDS
            val lSrcX = (lCrop.left * leftSpreadImage.width).roundToInt().coerceIn(0, (leftSpreadImage.width - 1).coerceAtLeast(0))
            val lSrcY = (lCrop.top * leftSpreadImage.height).roundToInt().coerceIn(0, (leftSpreadImage.height - 1).coerceAtLeast(0))
            val lSrcW = (lCrop.width * leftSpreadImage.width).roundToInt().coerceIn(1, (leftSpreadImage.width - lSrcX).coerceAtLeast(1))
            val lSrcH = (lCrop.height * leftSpreadImage.height).roundToInt().coerceIn(1, (leftSpreadImage.height - lSrcY).coerceAtLeast(1))
            val scaleL = min(halfW / lSrcW.toFloat().coerceAtLeast(1f), fittedH / lSrcH.toFloat().coerceAtLeast(1f))
            val drawW = lSrcW * scaleL
            val drawH = lSrcH * scaleL
            val drawLeft = spineX - drawW
            val drawTop = sTop + (fittedH - drawH) * 0.5f
            Rect(drawLeft, drawTop, drawLeft + drawW, drawTop + drawH)
        } else {
            null
        }

        val rightSheetRect: Rect? = if (isDualBitmapSpread && rightSpreadImage != null) {
            val sLeft = baseLeft + fitScrollTx
            val sTop = baseTop + fitScrollTy
            val halfW = fittedW * 0.5f
            val spineX = sLeft + halfW
            val rCrop = if (applySpreadCropInFullPage) rightSpreadCropRect else PageMarginCropDetector.FULL_PAGE_BOUNDS
            val rSrcX = (rCrop.left * rightSpreadImage.width).roundToInt().coerceIn(0, (rightSpreadImage.width - 1).coerceAtLeast(0))
            val rSrcY = (rCrop.top * rightSpreadImage.height).roundToInt().coerceIn(0, (rightSpreadImage.height - 1).coerceAtLeast(0))
            val rSrcW = (rCrop.width * rightSpreadImage.width).roundToInt().coerceIn(1, (rightSpreadImage.width - rSrcX).coerceAtLeast(1))
            val rSrcH = (rCrop.height * rightSpreadImage.height).roundToInt().coerceIn(1, (rightSpreadImage.height - rSrcY).coerceAtLeast(1))
            val scaleR = min(halfW / rSrcW.toFloat().coerceAtLeast(1f), fittedH / rSrcH.toFloat().coerceAtLeast(1f))
            val drawW = rSrcW * scaleR
            val drawH = rSrcH * scaleR
            val drawLeft = spineX
            val drawTop = sTop + (fittedH - drawH) * 0.5f
            Rect(drawLeft, drawTop, drawLeft + drawW, drawTop + drawH)
        } else {
            null
        }

        val latestSingleSheetRect by rememberUpdatedState(singleSheetRect)
        val latestLeftSheetRect by rememberUpdatedState(leftSheetRect)
        val latestRightSheetRect by rememberUpdatedState(rightSheetRect)

        val isSingleBookmarkedTarget = !isDualBitmapSpread && isNormalFullPageMode && (currentPage in bookmarkedPages)
        val leftSpreadPageIdx = spreadSlot?.leftPageIndex
        val rightSpreadPageIdx = spreadSlot?.rightPageIndex
        val isLeftSpreadBookmarkedTarget = isDualBitmapSpread && isNormalFullPageMode && (leftSpreadPageIdx != null && leftSpreadPageIdx in bookmarkedPages)
        val isRightSpreadBookmarkedTarget = isDualBitmapSpread && isNormalFullPageMode && (rightSpreadPageIdx != null && rightSpreadPageIdx in bookmarkedPages)

        val singleFoldAnim = remember(currentPage, isDualBitmapSpread) {
            Animatable(if (isSingleBookmarkedTarget) 1f else 0f)
        }
        LaunchedEffect(currentPage, isDualBitmapSpread, isSingleBookmarkedTarget, eInkMode) {
            val target = if (isSingleBookmarkedTarget) 1f else 0f
            if (eInkMode) {
                singleFoldAnim.snapTo(target)
            } else {
                singleFoldAnim.animateTo(target, spring(dampingRatio = 0.78f, stiffness = 420f))
            }
        }

        val leftSpreadFoldAnim = remember(leftSpreadPageIdx, isDualBitmapSpread) {
            Animatable(if (isLeftSpreadBookmarkedTarget) 1f else 0f)
        }
        LaunchedEffect(leftSpreadPageIdx, isDualBitmapSpread, isLeftSpreadBookmarkedTarget, eInkMode) {
            val target = if (isLeftSpreadBookmarkedTarget) 1f else 0f
            if (eInkMode) {
                leftSpreadFoldAnim.snapTo(target)
            } else {
                leftSpreadFoldAnim.animateTo(target, spring(dampingRatio = 0.78f, stiffness = 420f))
            }
        }

        val rightSpreadFoldAnim = remember(rightSpreadPageIdx, isDualBitmapSpread) {
            Animatable(if (isRightSpreadBookmarkedTarget) 1f else 0f)
        }
        LaunchedEffect(rightSpreadPageIdx, isDualBitmapSpread, isRightSpreadBookmarkedTarget, eInkMode) {
            val target = if (isRightSpreadBookmarkedTarget) 1f else 0f
            if (eInkMode) {
                rightSpreadFoldAnim.snapTo(target)
            } else {
                rightSpreadFoldAnim.animateTo(target, spring(dampingRatio = 0.78f, stiffness = 420f))
            }
        }

        fun clampOffset(
            tx: Float,
            ty: Float,
            scale: Float,
            isRotated: Boolean = false,
            anchorTx: Float = 0f,
            anchorTy: Float = 0f
        ): Pair<Float, Float> {
            val visibleW = if (isRotated) boxH else boxW
            val visibleH = if (isRotated) boxW else boxH
            val maxTx = max(abs(anchorTx), ((fittedW * scale - visibleW) * 0.5f).coerceAtLeast(0f))
            val maxTy = max(abs(anchorTy), ((fittedH * scale - visibleH) * 0.5f).coerceAtLeast(0f))
            return Pair(tx.coerceIn(-maxTx, maxTx), ty.coerceIn(-maxTy, maxTy))
        }

        fun screenPointToPreRotation(p: Offset, rotated: Boolean): Offset {
            if (!rotated) return p
            val cx = boxW * 0.5f
            val cy = boxH * 0.5f
            return Offset(cx + (p.y - cy), cy - (p.x - cx))
        }

        fun screenPanToPreRotation(pan: Offset, rotated: Boolean): Offset {
            return if (rotated) Offset(pan.y, -pan.x) else pan
        }

        // Base Guided View framing (Panel-by-Panel pans/zooms camera; Bubble Zoom keeps base page completely stationary)
        val basePose = remember(
            readingMode,
            isNormalFullPageMode,
            activeStepIsOverview,
            activeFocusRect,
            autoRotateWidePanels,
            boxW,
            boxH,
            fittedW,
            fittedH,
            baseLeft,
            baseTop
        ) {
            if (!isNormalFullPageMode && readingMode == ReadingMode.PANEL_BY_PANEL && !activeStepIsOverview) {
                val targetW = (activeFocusRect.width * fittedW).coerceAtLeast(32f)
                val targetH = (activeFocusRect.height * fittedH).coerceAtLeast(32f)
                val uprightZoom = min((boxW * 0.92f) / targetW, (boxH * 0.86f) / targetH).coerceIn(1f, 4.5f)
                val rotatedZoom = min((boxH * 0.92f) / targetW, (boxW * 0.88f) / targetH).coerceIn(1f, 4.5f)
                val shouldRotate = autoRotateWidePanels &&
                    boxH > boxW * 1.05f &&
                    targetW > targetH * 1.15f &&
                    rotatedZoom > uprightZoom * 1.16f

                val stepZoom = if (shouldRotate) rotatedZoom else uprightZoom
                val rotation = if (shouldRotate) 90f else 0f

                val focusCenterX = baseLeft + activeFocusRect.centerX * fittedW
                val focusCenterY = baseTop + activeFocusRect.centerY * fittedH
                val dx = (boxW * 0.5f - focusCenterX) * stepZoom
                val dy = (boxH * 0.5f - focusCenterY) * stepZoom
                CameraPose(stepZoom, dx, dy, rotation)
            } else {
                CameraPose(1f, 0f, 0f, 0f)
            }
        }
        val isPanelRotated = basePose.rotation > 45f

        // Final target camera transform (used by Panel-by-Panel mode; Bubble Zoom keeps base page stationary; Full Page uses graphicsLayer + Animatable)
        val targetPose = remember(
            readingMode,
            isNormalFullPageMode,
            basePose,
            panelExtraScale,
            panelExtraTx,
            panelExtraTy,
            panelHasManualPan
        ) {
            when {
                isNormalFullPageMode -> CameraPose(1f, 0f, 0f, 0f)
                readingMode == ReadingMode.PANEL_BY_PANEL -> {
                    if (panelExtraScale > 1.03f || panelHasManualPan) {
                        CameraPose(
                            scale = (basePose.scale * panelExtraScale).coerceIn(1f, 9.0f),
                            tx = panelExtraTx,
                            ty = panelExtraTy,
                            rotation = basePose.rotation
                        )
                    } else {
                        basePose
                    }
                }
                else -> CameraPose(1f, 0f, 0f, 0f)
            }
        }

        var prevStepKey by remember { mutableStateOf("$currentPage#$currentStepIndex#$currentSpreadStepIndex") }
        val currentStepKey = "$currentPage#$currentStepIndex#$currentSpreadStepIndex"
        val isStepTransition = remember(currentPage, currentStepIndex, currentSpreadStepIndex) {
            val changed = (currentStepKey != prevStepKey)
            prevStepKey = currentStepKey
            changed
        }

        val useInstantPanelSnap = eInkMode || (!panelTransitionAnimated &&
            isStepTransition &&
            !isNormalFullPageMode &&
            readingMode != ReadingMode.FULL_PAGE &&
            panelExtraScale <= 1.03f &&
            !panelHasManualPan)

        val cameraSpec = if (useInstantPanelSnap || eInkMode) {
            snap<Float>()
        } else {
            spring<Float>(
                dampingRatio = 0.90f,
                stiffness = 750f
            )
        }

        val animScale by animateFloatAsState(
            targetValue = targetPose.scale,
            animationSpec = cameraSpec,
            label = "panelScale"
        )
        val animTx by animateFloatAsState(
            targetValue = targetPose.tx,
            animationSpec = cameraSpec,
            label = "panelTx"
        )
        val animTy by animateFloatAsState(
            targetValue = targetPose.ty,
            animationSpec = cameraSpec,
            label = "panelTy"
        )
        val animRotation by animateFloatAsState(
            targetValue = targetPose.rotation,
            animationSpec = cameraSpec,
            label = "panelRotation"
        )

        val latestComicId by rememberUpdatedState(comicId)
        val latestBitmap by rememberUpdatedState(bitmap)
        val latestActiveBitmap by rememberUpdatedState(activeBitmap)
        val latestCurrentPage by rememberUpdatedState(currentPage)
        val latestPageCount by rememberUpdatedState(pageCount)
        val latestBoxW by rememberUpdatedState(boxW)
        val latestBoxH by rememberUpdatedState(boxH)
        val latestFittedW by rememberUpdatedState(fittedW)
        val latestFittedH by rememberUpdatedState(fittedH)
        val latestVisibleFittedW by rememberUpdatedState(visibleFittedW)
        val latestVisibleFittedH by rememberUpdatedState(visibleFittedH)
        val latestBaseLeft by rememberUpdatedState(baseLeft)
        val latestBaseTop by rememberUpdatedState(baseTop)
        val latestCurrentPageZoomState by rememberUpdatedState(currentPageZoomState)
        val latestPersistFullPageZoomState by rememberUpdatedState(persistFullPageZoomState)
        val latestFullPageZoomScaleAnim by rememberUpdatedState(fullPageZoomScaleAnim)
        val latestFullPageZoomOffsetAnim by rememberUpdatedState(fullPageZoomOffsetAnim)
        val latestPrevPageBitmap by rememberUpdatedState(prevPageBitmap)
        val latestNextPageBitmap by rememberUpdatedState(nextPageBitmap)
        val latestIsTwoPageSpreadActive by rememberUpdatedState(isTwoPageSpreadActive)
        val latestAlwaysShowInPairs by rememberUpdatedState(alwaysShowInPairs)
        val latestActiveSpread by rememberUpdatedState(activeSpread)
        val latestSpreadSecondaryBitmap by rememberUpdatedState(validSecondaryBitmap)
        val latestPrevSpread by rememberUpdatedState(prevSpread)
        val latestPrevSpreadPrimaryBitmap by rememberUpdatedState(prevSpreadPrimaryBitmap)
        val latestPrevSpreadSecondaryBitmap by rememberUpdatedState(prevSpreadSecondaryBitmap)
        val latestNextSpread by rememberUpdatedState(nextSpread)
        val latestNextSpreadPrimaryBitmap by rememberUpdatedState(nextSpreadPrimaryBitmap)
        val latestNextSpreadSecondaryBitmap by rememberUpdatedState(nextSpreadSecondaryBitmap)
        val latestPageTurnAnimation by rememberUpdatedState(pageTurnAnimation)
        val latestEInkMode by rememberUpdatedState(eInkMode)
        val latestReadingMode by rememberUpdatedState(readingMode)
        val latestAnalysis by rememberUpdatedState(analysis)
        val latestCurrentStepIndex by rememberUpdatedState(currentStepIndex)
        val latestSpreadPanelSteps by rememberUpdatedState(spreadPanelSteps)
        val latestCurrentSpreadStepIndex by rememberUpdatedState(currentSpreadStepIndex)
        val latestUseSpreadPanelSteps by rememberUpdatedState(useSpreadPanelSteps)
        val latestActiveStepIsOverview by rememberUpdatedState(activeStepIsOverview)
        val latestIsNormalFullPageMode by rememberUpdatedState(isNormalFullPageMode)
        val latestIsFullPagePeek by rememberUpdatedState(isFullPagePeek)
        val latestComicType by rememberUpdatedState(comicType)
        val latestBasePose by rememberUpdatedState(basePose)
        val latestIsPanelRotated by rememberUpdatedState(isPanelRotated)
        val latestPanelSwipeAction by rememberUpdatedState(panelSwipeAction)
        val latestDoubleTapZoomScale by rememberUpdatedState(doubleTapZoomScale)
        val latestOnStepNext by rememberUpdatedState(onStepNext)
        val latestOnStepPrev by rememberUpdatedState(onStepPrev)
        val latestOnSelectBubbleStep by rememberUpdatedState(onSelectBubbleStep)
        val latestOnPageNext by rememberUpdatedState(onPageNext)
        val latestOnPagePrev by rememberUpdatedState(onPagePrev)
        val latestOnToggleGuidedMode by rememberUpdatedState(onToggleGuidedMode)
        val latestOnToggleHud by rememberUpdatedState(onToggleHud)
        val latestOnUserActivity by rememberUpdatedState(onUserActivity)
        val latestOnToggleBookmark by rememberUpdatedState(onToggleBookmark)
        val latestIsDualBitmapSpread by rememberUpdatedState(isDualBitmapSpread)

        fun resolveCachedPageBitmap(pageIdx: Int): Bitmap? {
            pageBitmapCache[pageCacheKey(latestComicId, pageIdx)]?.takeIf { !it.isRecycled }?.let { return it }
            if (pageIdx == latestCurrentPage && !latestActiveBitmap.isRecycled) return latestActiveBitmap
            if (pageIdx == latestCurrentPage && !latestBitmap.isRecycled) return latestBitmap
            if (pageIdx == latestCurrentPage + 1) latestNextPageBitmap?.takeIf { !it.isRecycled }?.let { return it }
            if (pageIdx == latestCurrentPage - 1) latestPrevPageBitmap?.takeIf { !it.isRecycled }?.let { return it }
            if (latestActiveSpread?.secondaryPageIndex == pageIdx) latestSpreadSecondaryBitmap?.takeIf { !it.isRecycled }?.let { return it }
            if (latestNextSpread?.primaryPageIndex == pageIdx) latestNextSpreadPrimaryBitmap?.takeIf { !it.isRecycled }?.let { return it }
            if (latestNextSpread?.secondaryPageIndex == pageIdx) latestNextSpreadSecondaryBitmap?.takeIf { !it.isRecycled }?.let { return it }
            if (latestPrevSpread?.primaryPageIndex == pageIdx) latestPrevSpreadPrimaryBitmap?.takeIf { !it.isRecycled }?.let { return it }
            if (latestPrevSpread?.secondaryPageIndex == pageIdx) latestPrevSpreadSecondaryBitmap?.takeIf { !it.isRecycled }?.let { return it }
            return null
        }

        fun runFullPageZoomToggle(tapOffset: Offset) {
            val pageSnapshot = latestCurrentPage
            val scaleAnim = latestFullPageZoomScaleAnim
            val offsetAnim = latestFullPageZoomOffsetAnim
            val curScale = if (latestEInkMode) {
                latestCurrentPageZoomState.scale
            } else {
                scaleAnim.value
            }
            val viewportSize = Size(latestBoxW, latestBoxH)
            val target = computeFullPageDoubleTapTarget(
                currentScale = curScale,
                selectedZoomLevel = latestDoubleTapZoomScale,
                tapOffset = tapOffset,
                viewportSize = viewportSize
            )
            if (curScale <= 1.01f) {
                Log.d(
                    TAG_FULL_PAGE_ZOOM,
                    "toggleZoom page=$pageSnapshot currentScale=$curScale targetScale=${target.scale} tap=$tapOffset viewport=${viewportSize.width}x${viewportSize.height}"
                )
                if (target.scale <= 1.01f) {
                    // Guard: never animate or reset if computed targetScale is not strictly > 1.01f
                    return
                }
            } else {
                Log.d(
                    TAG_FULL_PAGE_ZOOM,
                    "toggleZoom reset page=$pageSnapshot currentScale=$curScale targetScale=1.0 tap=$tapOffset"
                )
            }

            fullPageZoomAnimJob?.cancel()
            if (latestEInkMode) {
                // E-Ink mode: apply directly without Animatable animation
                latestPersistFullPageZoomState(pageSnapshot, target)
                fullPageZoomAnimJob = coroutineScope.launch {
                    scaleAnim.snapTo(target.scale)
                    offsetAnim.snapTo(target.offset)
                }
            } else {
                val tweenSpecFloat = tween<Float>(
                    durationMillis = FULL_PAGE_ZOOM_ANIM_MS,
                    easing = FastOutSlowInEasing
                )
                val tweenSpecOffset = tween<Offset>(
                    durationMillis = FULL_PAGE_ZOOM_ANIM_MS,
                    easing = FastOutSlowInEasing
                )
                fullPageZoomAnimJob = coroutineScope.launch {
                    val scaleJob = launch {
                        scaleAnim.animateTo(target.scale, tweenSpecFloat)
                    }
                    val offsetJob = launch {
                        offsetAnim.animateTo(target.offset, tweenSpecOffset)
                    }
                    joinAll(scaleJob, offsetJob)
                    latestPersistFullPageZoomState(pageSnapshot, target)
                }
            }
        }

        fun toggleFullPageZoom(tapOffset: Offset) {
            val pageSnapshot = latestCurrentPage
            val cachedBmp = resolveCachedPageBitmap(pageSnapshot)
            if (cachedBmp == null || cachedBmp.isRecycled) {
                pendingDoubleTapZoom = pageSnapshot to tapOffset
                val loader = latestOnEnsurePageBitmapReady
                if (loader != null) {
                    coroutineScope.launch {
                        val loaded = loader(pageSnapshot)
                        if (loaded != null && !loaded.isRecycled) {
                            pageBitmapCache[pageCacheKey(latestComicId, pageSnapshot)] = loaded
                            cacheReadyTick++
                        }
                    }
                }
                return
            }
            runFullPageZoomToggle(tapOffset)
        }

        // If double-tap arrived before bitmap entered cache, animate only once bitmap != null
        LaunchedEffect(currentPage, activeBitmap, cacheReadyTick, pendingDoubleTapZoom) {
            val pending = pendingDoubleTapZoom ?: return@LaunchedEffect
            if (pending.first != currentPage) return@LaunchedEffect
            val readyBmp = resolveCachedPageBitmap(currentPage)
            if (readyBmp != null && !readyBmp.isRecycled) {
                pendingDoubleTapZoom = null
                runFullPageZoomToggle(pending.second)
            }
        }

        // Single unified page-turn path shared by finger swipe, edge taps, and volume buttons
        val turnPage: (Int, Float, (() -> Unit)?) -> Unit = turnPage@{ rawDirection, startProgress, explicitCommit ->
            val direction = if (rawDirection >= 0) 1 else -1
            val isFromInteractiveDrag = startProgress > 0f

            // Preserve Panel-by-Panel intra-page / intra-spread stepping order
            if (explicitCommit == null && !isFromInteractiveDrag) {
                if (latestIsFullPagePeek) {
                    if (direction > 0) latestOnStepNext() else latestOnStepPrev()
                    return@turnPage
                }
                if (latestReadingMode == ReadingMode.PANEL_BY_PANEL || latestReadingMode == ReadingMode.BUBBLE_ZOOM) {
                    if (latestIsTwoPageSpreadActive && latestSpreadPanelSteps.isNotEmpty()) {
                        if (direction > 0 && latestCurrentSpreadStepIndex + 1 < latestSpreadPanelSteps.size) {
                            latestOnStepNext()
                            return@turnPage
                        }
                        if (direction < 0 && latestCurrentSpreadStepIndex > 0) {
                            latestOnStepPrev()
                            return@turnPage
                        }
                    } else {
                        val totalSteps = when (latestReadingMode) {
                            ReadingMode.BUBBLE_ZOOM -> latestAnalysis?.bubbleSteps?.size?.coerceAtLeast(1) ?: 1
                            else -> latestAnalysis?.panelSteps?.size?.coerceAtLeast(1) ?: 1
                        }
                        if (direction > 0 && latestCurrentStepIndex + 1 < totalSteps) {
                            latestOnStepNext()
                            return@turnPage
                        }
                        if (direction < 0 && latestCurrentStepIndex > 0) {
                            latestOnStepPrev()
                            return@turnPage
                        }
                    }
                }
            }

            if (isTurningPage && !isFromInteractiveDrag) {
                return@turnPage
            }

            val spreadMode = latestIsTwoPageSpreadActive && latestActiveSpread != null
            val targetSpread = if (spreadMode) {
                if (direction > 0) latestNextSpread else latestPrevSpread
            } else {
                null
            }
            val targetPage = if (spreadMode) {
                targetSpread?.primaryPageIndex
            } else {
                (latestCurrentPage + direction).takeIf { it in 0 until latestPageCount }
            }

            if (targetPage == null) {
                if (direction > 0) {
                    explicitCommit?.invoke() ?: latestOnStepNext()
                }
                return@turnPage
            }

            val commit: () -> Unit = explicitCommit ?: {
                if (direction > 0) latestOnStepNext() else latestOnStepPrev()
            }

            val instantTurn = latestEInkMode || latestPageTurnAnimation == PageTurnAnimation.NONE
            val curBmp = latestBitmap
            val curSpread = latestActiveSpread
            val curSecBmp = latestSpreadSecondaryBitmap
            val curReadingMode = latestReadingMode
            val curAlwaysShowInPairs = latestAlwaysShowInPairs
            val curComicType = latestComicType
            val curPageSnapshot = latestCurrentPage
            val myToken = ++activeTurnToken

            isTurningPage = true
            curlAnimationJob?.cancel()
            curlAnimationJob = coroutineScope.launch {
                try {
                    // Double-buffer guarantee: keep current page visible until destination bitmap(s) are ready
                    val loader = latestOnEnsurePageBitmapReady
                    if (spreadMode && targetSpread != null) {
                        var destPri = resolveCachedPageBitmap(targetSpread.primaryPageIndex)
                        if (destPri == null && loader != null) {
                            destPri = loader(targetSpread.primaryPageIndex)?.takeIf { !it.isRecycled }
                            if (destPri != null) pageBitmapCache[pageCacheKey(latestComicId, targetSpread.primaryPageIndex)] = destPri
                        }
                        val secIdx = targetSpread.secondaryPageIndex
                        var destSec = secIdx?.let { resolveCachedPageBitmap(it) }
                        if (destSec == null && secIdx != null && loader != null) {
                            destSec = loader(secIdx)?.takeIf { !it.isRecycled }
                            if (destSec != null) pageBitmapCache[pageCacheKey(latestComicId, secIdx)] = destSec
                        }

                        if (instantTurn) {
                            interactiveDragProgress = null
                            curlActive = false
                            curlIsSpreadMode = false
                            awaitingCommittedPage = null
                            commit()
                            return@launch
                        }

                        val advancing = direction > 0
                        val movingRtoL = if (curComicType == ComicType.MANGA) !advancing else advancing
                        val turningOnLeft = (curComicType.readingDirection != ReadingDirection.RIGHT_TO_LEFT)
                        val curVisual = buildActiveSpreadCurlVisual(
                            isTwoPageSpreadActive = true,
                            activeSpread = curSpread,
                            currentPage = curPageSnapshot,
                            primaryBitmap = curBmp,
                            secondaryBitmap = curSecBmp,
                            alwaysShowInPairs = curAlwaysShowInPairs,
                            readingMode = curReadingMode
                        )
                        val destVisual = buildAdjacentSpreadCurlVisual(
                            spread = targetSpread,
                            primaryBitmap = destPri,
                            secondaryBitmap = destSec,
                            alwaysShowInPairs = curAlwaysShowInPairs,
                            readingMode = curReadingMode
                        )

                        curlIsSpreadMode = true
                        curlMovingRightToLeft = movingRtoL
                        curlTurningOnLeftSide = turningOnLeft
                        if (advancing) {
                            curlTurningSpreadVisual = curVisual
                            curlUnderneathSpreadVisual = destVisual
                        } else {
                            curlTurningSpreadVisual = destVisual
                            curlUnderneathSpreadVisual = curVisual
                        }
                        curlTurningBitmap = null
                        curlUnderneathBitmap = null
                    } else {
                        var destBmp = resolveCachedPageBitmap(targetPage)
                        if (destBmp == null && loader != null) {
                            destBmp = loader(targetPage)?.takeIf { !it.isRecycled }
                            if (destBmp != null) pageBitmapCache[pageCacheKey(latestComicId, targetPage)] = destBmp
                        }

                        if (instantTurn) {
                            interactiveDragProgress = null
                            curlActive = false
                            curlIsSpreadMode = false
                            awaitingCommittedPage = null
                            commit()
                            return@launch
                        }

                        val advancing = direction > 0
                        val movingRtoL = if (curComicType == ComicType.MANGA) !advancing else advancing
                        val turningOnLeft = (curComicType.readingDirection != ReadingDirection.RIGHT_TO_LEFT)

                        curlIsSpreadMode = false
                        curlMovingRightToLeft = movingRtoL
                        curlTurningOnLeftSide = turningOnLeft
                        curlTurningSpreadVisual = null
                        curlUnderneathSpreadVisual = null
                        if (advancing) {
                            curlTurningBitmap = curBmp
                            curlUnderneathBitmap = destBmp
                        } else {
                            curlTurningBitmap = destBmp
                            curlUnderneathBitmap = curBmp
                        }
                    }

                    val clampedStart = startProgress.coerceIn(0f, 0.99f)
                    val remainingMs = ((1f - clampedStart) * 320f).roundToInt().coerceIn(85, 320)
                    pageTurnProgress.snapTo(clampedStart)
                    interactiveDragProgress = null
                    curlActive = true
                    pageTurnProgress.animateTo(
                        targetValue = 1f,
                        animationSpec = tween(durationMillis = remainingMs, easing = FastOutSlowInEasing)
                    )

                    // Commit the page index ONLY at the end of the flip while holding the settled destination frame
                    awaitingCommittedPage = targetPage
                    commit()

                    // Safety cleanup if parent didn't mutate currentPage (e.g. standalone test callback)
                    delay(64L)
                    if (activeTurnToken == myToken && awaitingCommittedPage == targetPage) {
                        awaitingCommittedPage = null
                        curlActive = false
                        curlIsSpreadMode = false
                        curlTurningBitmap = null
                        curlUnderneathBitmap = null
                        curlTurningSpreadVisual = null
                        curlUnderneathSpreadVisual = null
                    }
                } finally {
                    if (activeTurnToken == myToken) {
                        isTurningPage = false
                    }
                }
            }
        }
        val latestTurnPage by rememberUpdatedState(turnPage)

        DisposableEffect(pageTurnHandle) {
            pageTurnHandle?.onTurnPage = { dir ->
                latestTurnPage(dir, 0f, null)
            }
            onDispose {
                pageTurnHandle?.onTurnPage = null
            }
        }

        val volumeController = LocalVolumeKeyController.current
        DisposableEffect(volumeController) {
            volumeController.registerZoomResetInterceptor {
                val isPanelMode = latestReadingMode == ReadingMode.PANEL_BY_PANEL && !latestIsFullPagePeek
                val isPanelZoomed = isPanelMode && (panelExtraScale > 1.03f || panelHasManualPan)
                if (isPanelZoomed) {
                    panelExtraScale = 1f
                    panelExtraTx = 0f
                    panelExtraTy = 0f
                    panelHasManualPan = false
                    latestOnUserActivity()
                    true
                } else {
                    false
                }
            }
            onDispose {
                volumeController.unregisterZoomResetInterceptor()
            }
        }

        val onFullPageSingleTap: (Offset) -> Unit = onTap@{ offset ->
            val curScale = if (latestEInkMode) {
                latestCurrentPageZoomState.scale
            } else {
                latestFullPageZoomScaleAnim.value
            }
            val curOffset = if (latestEInkMode) {
                latestCurrentPageZoomState.offset
            } else {
                latestFullPageZoomOffsetAnim.value
            }
            // Corner dog-ear bookmarking is active strictly in Full Page mode (disabled in Panel-by-Panel & Bubble Zoom)
            if (latestReadingMode == ReadingMode.FULL_PAGE) {
                val mappedPoint = mapViewportTapToCanvasSpace(
                    tapOffset = offset,
                    viewportWidth = latestBoxW,
                    viewportHeight = latestBoxH,
                    scale = curScale,
                    offset = curOffset
                )
                val cornerHitSizePx = with(density) { 56.dp.toPx() }
                if (latestIsDualBitmapSpread) {
                    val leftIdx = latestActiveSpread?.leftPageIndex
                    val rightIdx = latestActiveSpread?.rightPageIndex
                    val lRect = latestLeftSheetRect
                    val rRect = latestRightSheetRect
                    if (leftIdx != null && lRect != null &&
                        hitTestCornerFold(mappedPoint, lRect, FoldCorner.TOP_LEFT, cornerHitSizePx)
                    ) {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        latestOnUserActivity()
                        latestOnToggleBookmark(leftIdx)
                        return@onTap
                    }
                    if (rightIdx != null && rRect != null &&
                        hitTestCornerFold(mappedPoint, rRect, FoldCorner.TOP_RIGHT, cornerHitSizePx)
                    ) {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        latestOnUserActivity()
                        latestOnToggleBookmark(rightIdx)
                        return@onTap
                    }
                } else {
                    val sRect = latestSingleSheetRect
                    if (sRect != null && hitTestCornerFold(mappedPoint, sRect, FoldCorner.TOP_RIGHT, cornerHitSizePx)) {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        latestOnUserActivity()
                        latestOnToggleBookmark(latestCurrentPage)
                        return@onTap
                    }
                }
            }
            if (curScale > 1.01f) {
                latestOnToggleHud()
            } else {
                val axisFrac = offset.x / latestBoxW
                val curComicType = latestComicType
                when {
                    axisFrac < 0.28f -> {
                        val dir = if (curComicType.readingDirection == ReadingDirection.RIGHT_TO_LEFT) 1 else -1
                        latestTurnPage(dir, 0f, null)
                    }
                    axisFrac > 0.72f -> {
                        val dir = if (curComicType.readingDirection == ReadingDirection.RIGHT_TO_LEFT) -1 else 1
                        latestTurnPage(dir, 0f, null)
                    }
                    else -> latestOnToggleHud()
                }
            }
        }
        val latestOnFullPageSingleTap by rememberUpdatedState(onFullPageSingleTap)
        val latestOnFullPageDoubleTap by rememberUpdatedState(newValue = { offset: Offset ->
            toggleFullPageZoom(offset)
        })

        // Panel-by-Panel tap & transform detectors (kept completely unchanged)
        val panelTapModifier = Modifier
            .fillMaxSize()
            .pointerInput(boxW, boxH, fittedW, fittedH, baseLeft, baseTop) {
                val doubleTapMaxDistancePx = with(density) { 56.dp.toPx() }
                detectReaderTapGestures(
                    doubleTapMaxDistancePx = doubleTapMaxDistancePx,
                    shouldDetectLongPress = { true },
                    shouldAwaitDoubleTap = { _ ->
                        val isPanelMode = latestReadingMode == ReadingMode.PANEL_BY_PANEL && !latestIsFullPagePeek
                        val isBubbleMode = latestReadingMode == ReadingMode.BUBBLE_ZOOM && !latestIsFullPagePeek
                        isPanelMode || isBubbleMode
                    },
                    onDoubleTap = { tapOffset ->
                        val curMode = latestReadingMode
                        val curBasePose = latestBasePose
                        val curRotated = latestIsPanelRotated
                        if (curMode == ReadingMode.PANEL_BY_PANEL) {
                            if (panelExtraScale > 1.03f || panelHasManualPan) {
                                panelExtraScale = 1f
                                panelExtraTx = 0f
                                panelExtraTy = 0f
                                panelHasManualPan = false
                            } else {
                                val preTap = screenPointToPreRotation(tapOffset, curRotated)
                                val desiredExtra = latestDoubleTapZoomScale.coerceIn(1.5f, 3.0f)
                                val newTotalScale = (curBasePose.scale * desiredExtra).coerceIn(1f, 9.0f)
                                val actualExtra = (newTotalScale / curBasePose.scale).coerceAtLeast(1f)
                                val startTx = if (panelHasManualPan) panelExtraTx else curBasePose.tx
                                val startTy = if (panelHasManualPan) panelExtraTy else curBasePose.ty
                                val anchorTx = startTx * actualExtra
                                val anchorTy = startTy * actualExtra
                                val rawTx = anchorTx + (boxW * 0.5f - preTap.x) * (actualExtra - 1f)
                                val rawTy = anchorTy + (boxH * 0.5f - preTap.y) * (actualExtra - 1f)
                                val (cx, cy) = clampOffset(
                                    rawTx,
                                    rawTy,
                                    newTotalScale,
                                    isRotated = curRotated,
                                    anchorTx = anchorTx,
                                    anchorTy = anchorTy
                                )
                                panelExtraScale = actualExtra
                                panelExtraTx = cx
                                panelExtraTy = cy
                            }
                        } else if (curMode == ReadingMode.BUBBLE_ZOOM && !latestIsFullPagePeek) {
                            val useSpread = latestUseSpreadPanelSteps
                            if (!latestActiveStepIsOverview) {
                                // Dismiss enlarged bubble on double-tap anywhere on screen
                                latestOnSelectBubbleStep(0, useSpread)
                            } else {
                                val normX = (tapOffset.x - latestBaseLeft) / latestFittedW.coerceAtLeast(1f)
                                val normY = (tapOffset.y - latestBaseTop) / latestFittedH.coerceAtLeast(1f)
                                if (normX in -0.02f..1.02f && normY in -0.02f..1.02f) {
                                    val candidates = if (useSpread) {
                                        latestSpreadPanelSteps.mapIndexedNotNull { idx, step ->
                                            if (step.isFullPageOverview) null else idx to step.spreadBounds
                                        }
                                    } else {
                                        latestAnalysis?.bubbleSteps.orEmpty().mapIndexedNotNull { idx, step ->
                                            if (step.isFullPageOverview) null else idx to step.bounds
                                        }
                                    }
                                    val hitStepIdx = findBubbleStepIndexAtNormalizedPoint(
                                        normX = normX,
                                        normY = normY,
                                        steps = candidates
                                    )
                                    if (hitStepIdx != null) {
                                        latestOnSelectBubbleStep(hitStepIdx, useSpread)
                                    }
                                }
                            }
                        }
                    },
                    onTap = { offset ->
                        val curMode = latestReadingMode
                        val curPeek = latestIsFullPagePeek
                        val curComicType = latestComicType
                        val curRotated = latestIsPanelRotated

                        val isPanelMode = curMode != ReadingMode.FULL_PAGE && !curPeek
                        val isPanelZoomed = isPanelMode && (panelExtraScale > 1.03f || panelHasManualPan)

                        val axisFrac = if (curRotated) offset.y / boxH else offset.x / boxW
                        val isLateral = (offset.x < boxW * 0.28f || offset.x > boxW * 0.72f) ||
                            (curRotated && (offset.y < boxH * 0.28f || offset.y > boxH * 0.72f))

                        if (isPanelZoomed) {
                            if (isLateral) {
                                panelExtraScale = 1f
                                panelExtraTx = 0f
                                panelExtraTy = 0f
                                panelHasManualPan = false
                                return@detectReaderTapGestures
                            } else {
                                latestOnToggleHud()
                                return@detectReaderTapGestures
                            }
                        }

                        when {
                            axisFrac < 0.28f -> {
                                val dir = if (curComicType.readingDirection == ReadingDirection.RIGHT_TO_LEFT) 1 else -1
                                latestTurnPage(dir, 0f, null)
                            }
                            axisFrac > 0.72f -> {
                                val dir = if (curComicType.readingDirection == ReadingDirection.RIGHT_TO_LEFT) -1 else 1
                                latestTurnPage(dir, 0f, null)
                            }
                            else -> latestOnToggleHud()
                        }
                    },
                    onLongPress = { _ ->
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        latestOnToggleGuidedMode()
                    }
                )
            }

        // Outer container modifier:
        // - In Full Page mode: observes drag/pinch/swipe in PointerEventPass.Initial ONLY after exceeding touchSlop or 2+ fingers,
        //   never calling awaitFirstDown and never consuming taps so the single detectTapGestures on the Full Page node owns all taps/double-taps.
        // - In Panel-by-Panel mode: preserves exact existing Panel-by-Panel gesture pipeline.
        val outerGestureModifier = if (isNormalFullPageMode) {
            Modifier
                .fillMaxSize()
                .pointerInput(isNormalFullPageMode) {
                    awaitPointerEventScope {
                        val slop = viewConfiguration.touchSlop
                        while (true) {
                            var event = awaitPointerEvent(PointerEventPass.Initial)
                            if (!event.changes.any { it.pressed }) continue

                            var swipeX = 0f
                            var lastPanX = 0f
                            var totalPan = Offset.Zero
                            var totalZoom = 1f
                            var didZoomOrPan = false
                            var pastSlop = false
                            var interactiveTurnActive = false
                            var interactiveDelta = 0
                            var interactiveRightToLeft = true
                            var interactiveProgress = 0f
                            var workingScale = if (latestEInkMode) {
                                latestCurrentPageZoomState.scale
                            } else {
                                latestFullPageZoomScaleAnim.value
                            }
                            var workingOffset = if (latestEInkMode) {
                                latestCurrentPageZoomState.offset
                            } else {
                                latestFullPageZoomOffsetAnim.value
                            }

                            while (event.changes.any { it.pressed }) {
                                event = awaitPointerEvent(PointerEventPass.Initial)
                                val pressedCount = event.changes.count { it.pressed }
                                if (pressedCount == 0) {
                                    if (pastSlop) {
                                        event.changes.forEach { it.consume() }
                                    }
                                    break
                                }

                                val zoomChange = event.calculateZoom()
                                val panChange = event.calculatePan()
                                val centroid = event.calculateCentroid(useCurrent = false)

                                totalPan += panChange
                                totalZoom *= zoomChange

                                if (!pastSlop) {
                                    if (pressedCount > 1 || abs(totalZoom - 1f) > 0.03f || totalPan.getDistance() > slop) {
                                        pastSlop = true
                                    }
                                }

                                if (pastSlop) {
                                    val curBoxW = latestBoxW
                                    val curBoxH = latestBoxH
                                    val curFittedW = latestVisibleFittedW
                                    val curFittedH = latestVisibleFittedH
                                    val maxScrollXAt1 = ((curFittedW - curBoxW) * 0.5f).coerceAtLeast(0f)
                                    val maxScrollYAt1 = ((curFittedH - curBoxH) * 0.5f).coerceAtLeast(0f)

                                    if (!interactiveTurnActive && (pressedCount > 1 || abs(zoomChange - 1f) > 0.01f || workingScale > 1.01f)) {
                                        fullPageZoomAnimJob?.cancel()
                                        val nextScale = (workingScale * zoomChange).coerceIn(1f, 4.5f)
                                        val nextOffset = if (nextScale > 1.01f) {
                                            val ratio = nextScale / workingScale.coerceAtLeast(1f)
                                            val zoomedX = if (abs(ratio - 1f) > 0.002f && centroid.isSpecified()) {
                                                workingOffset.x * ratio + (curBoxW * 0.5f - centroid.x) * (ratio - 1f)
                                            } else {
                                                workingOffset.x
                                            }
                                            val zoomedY = if (abs(ratio - 1f) > 0.002f && centroid.isSpecified()) {
                                                workingOffset.y * ratio + (curBoxH * 0.5f - centroid.y) * (ratio - 1f)
                                            } else {
                                                workingOffset.y
                                            }
                                            clampFullPageZoomOffset(
                                                offset = Offset(zoomedX + panChange.x, zoomedY + panChange.y),
                                                scale = nextScale,
                                                viewportSize = Size(curBoxW, curBoxH),
                                                contentWidth = curFittedW,
                                                contentHeight = curFittedH
                                            )
                                        } else {
                                            Offset.Zero
                                        }
                                        workingScale = if (nextScale > 1.01f) nextScale else 1f
                                        workingOffset = nextOffset
                                        val snapScale = workingScale
                                        val snapOffset = workingOffset
                                        if (latestEInkMode) {
                                            latestPersistFullPageZoomState(
                                                latestCurrentPage,
                                                ZoomState(snapScale, snapOffset)
                                            )
                                        }
                                        val targetScaleAnim = latestFullPageZoomScaleAnim
                                        val targetOffsetAnim = latestFullPageZoomOffsetAnim
                                        coroutineScope.launch {
                                            targetScaleAnim.snapTo(snapScale)
                                            targetOffsetAnim.snapTo(snapOffset)
                                        }
                                        didZoomOrPan = true
                                        event.changes.forEach { it.consume() }
                                    } else if (panChange != Offset.Zero) {
                                        val canScrollVertically = !interactiveTurnActive &&
                                            maxScrollYAt1 > 2f &&
                                            abs(totalPan.y) > abs(totalPan.x) * 1.05f
                                        val canScrollHorizontally = !interactiveTurnActive &&
                                            maxScrollXAt1 > 2f &&
                                            ((panChange.x > 0f && fitScrollTx < maxScrollXAt1 - 1f) ||
                                                (panChange.x < 0f && fitScrollTx > -maxScrollXAt1 + 1f))

                                        if (canScrollVertically || canScrollHorizontally) {
                                            fitScrollTx = (fitScrollTx + if (maxScrollXAt1 > 2f) panChange.x else 0f)
                                                .coerceIn(-maxScrollXAt1, maxScrollXAt1)
                                            fitScrollTy = (fitScrollTy + if (maxScrollYAt1 > 2f) panChange.y else 0f)
                                                .coerceIn(-maxScrollYAt1, maxScrollYAt1)
                                            didZoomOrPan = true
                                            event.changes.forEach { it.consume() }
                                        } else {
                                            swipeX += panChange.x
                                            if (abs(panChange.x) > 0.5f) {
                                                lastPanX = panChange.x
                                            }
                                            if (!latestEInkMode && latestPageTurnAnimation != PageTurnAnimation.NONE && workingScale <= 1.01f) {
                                                val movingRtoL = swipeX < 0f
                                                val requestedDelta = if (movingRtoL) {
                                                    if (latestComicType.readingDirection == ReadingDirection.RIGHT_TO_LEFT) -1 else 1
                                                } else {
                                                    if (latestComicType.readingDirection == ReadingDirection.RIGHT_TO_LEFT) 1 else -1
                                                }
                                                val spreadMode = latestIsTwoPageSpreadActive && latestActiveSpread != null
                                                val targetSpread = if (spreadMode) {
                                                    if (requestedDelta > 0) latestNextSpread else latestPrevSpread
                                                } else {
                                                    null
                                                }
                                                val canTurn = if (spreadMode) {
                                                    targetSpread != null
                                                } else {
                                                    (requestedDelta > 0 && latestCurrentPage + 1 < latestPageCount) ||
                                                        (requestedDelta < 0 && latestCurrentPage > 0)
                                                }
                                                if (canTurn && abs(swipeX) > 2f) {
                                                    interactiveTurnActive = true
                                                    interactiveDelta = requestedDelta
                                                    interactiveRightToLeft = movingRtoL
                                                    val pageSwipeSpan = (min(curFittedW, curBoxW) * 0.82f).coerceAtLeast(140f)
                                                    interactiveProgress = (abs(swipeX) / pageSwipeSpan).coerceIn(0f, 0.99f)

                                                    val curBmp = latestBitmap
                                                    val targetSingleIdx = latestCurrentPage + requestedDelta
                                                    val targetBmp = resolveCachedPageBitmap(targetSingleIdx)
                                                    val turningOnLeft = (latestComicType.readingDirection != ReadingDirection.RIGHT_TO_LEFT)

                                                    curlAnimationJob?.cancel()
                                                    curlAnimationJob = null
                                                    curlIsSpreadMode = spreadMode
                                                    curlMovingRightToLeft = movingRtoL
                                                    curlTurningOnLeftSide = turningOnLeft
                                                    if (spreadMode) {
                                                        val curSpreadVisual = buildActiveSpreadCurlVisual(
                                                            isTwoPageSpreadActive = true,
                                                            activeSpread = latestActiveSpread,
                                                            currentPage = latestCurrentPage,
                                                            primaryBitmap = curBmp,
                                                            secondaryBitmap = latestSpreadSecondaryBitmap,
                                                            alwaysShowInPairs = latestAlwaysShowInPairs,
                                                            readingMode = latestReadingMode
                                                        )
                                                        val targetSpreadVisual = buildAdjacentSpreadCurlVisual(
                                                            spread = targetSpread,
                                                            primaryBitmap = targetSpread?.primaryPageIndex?.let { resolveCachedPageBitmap(it) },
                                                            secondaryBitmap = targetSpread?.secondaryPageIndex?.let { resolveCachedPageBitmap(it) },
                                                            alwaysShowInPairs = latestAlwaysShowInPairs,
                                                            readingMode = latestReadingMode
                                                        )
                                                        if (requestedDelta > 0) {
                                                            curlTurningSpreadVisual = curSpreadVisual
                                                            curlUnderneathSpreadVisual = targetSpreadVisual
                                                        } else {
                                                            curlTurningSpreadVisual = targetSpreadVisual
                                                            curlUnderneathSpreadVisual = curSpreadVisual
                                                        }
                                                    } else {
                                                        curlTurningSpreadVisual = null
                                                        curlUnderneathSpreadVisual = null
                                                        if (requestedDelta > 0) {
                                                            curlTurningBitmap = curBmp
                                                            curlUnderneathBitmap = targetBmp
                                                        } else {
                                                            curlTurningBitmap = targetBmp
                                                            curlUnderneathBitmap = curBmp
                                                        }
                                                    }
                                                    interactiveDragProgress = interactiveProgress
                                                    curlActive = true
                                                } else if (interactiveTurnActive) {
                                                    interactiveTurnActive = false
                                                    interactiveDragProgress = null
                                                    curlActive = false
                                                    curlIsSpreadMode = false
                                                    curlTurningSpreadVisual = null
                                                    curlUnderneathSpreadVisual = null
                                                }
                                            }
                                            event.changes.forEach { it.consume() }
                                        }
                                    }
                                }
                            }

                            if (didZoomOrPan) {
                                latestPersistFullPageZoomState(
                                    latestCurrentPage,
                                    ZoomState(workingScale, workingOffset)
                                )
                            } else if (interactiveTurnActive) {
                                val sameDirFlick = (interactiveRightToLeft && lastPanX < -8f) ||
                                    (!interactiveRightToLeft && lastPanX > 8f)
                                val shouldCommit = interactiveProgress >= 0.28f ||
                                    (interactiveProgress >= 0.10f && sameDirFlick)
                                if (shouldCommit) {
                                    latestTurnPage(interactiveDelta, interactiveProgress, null)
                                } else {
                                    val returnMs = (interactiveProgress * 260f).roundToInt().coerceIn(90, 240)
                                    curlAnimationJob?.cancel()
                                    curlAnimationJob = coroutineScope.launch {
                                        pageTurnProgress.snapTo(interactiveProgress)
                                        interactiveDragProgress = null
                                        pageTurnProgress.animateTo(
                                            targetValue = 0f,
                                            animationSpec = tween(durationMillis = returnMs, easing = FastOutSlowInEasing)
                                        )
                                        curlActive = false
                                        curlIsSpreadMode = false
                                        curlTurningBitmap = null
                                        curlUnderneathBitmap = null
                                        curlTurningSpreadVisual = null
                                        curlUnderneathSpreadVisual = null
                                    }
                                }
                            } else if (pastSlop && workingScale <= 1.01f && abs(swipeX) > 85f) {
                                val dir = if (swipeX > 0f) {
                                    if (latestComicType.readingDirection == ReadingDirection.RIGHT_TO_LEFT) 1 else -1
                                } else {
                                    if (latestComicType.readingDirection == ReadingDirection.RIGHT_TO_LEFT) -1 else 1
                                }
                                latestTurnPage(dir, 0f, null)
                            }
                        }
                    }
                }
        } else {
            // Panel-by-Panel: stable keys so pointerInput never resets mid-tap during panel switches
            panelTapModifier.pointerInput(readingMode, boxW, boxH, fittedW, fittedH) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    var swipeAxis = 0f
                    var totalPan = Offset.Zero
                    var totalZoom = 1f
                    var didZoomOrPan = false
                    var pastSlop = false
                    val slop = viewConfiguration.touchSlop

                    do {
                        val curBasePose = latestBasePose
                        val curRotated = latestIsPanelRotated
                        val curDragToPan = (latestPanelSwipeAction == PanelSwipeAction.DRAG_TO_PAN)

                        val event = awaitPointerEvent()
                        val zoomChange = event.calculateZoom()
                        val panChange = event.calculatePan()
                        val centroid = event.calculateCentroid(useCurrent = false)
                        val pointerCount = event.changes.count { it.pressed }

                        totalPan += panChange
                        totalZoom *= zoomChange

                        if (!pastSlop) {
                            if (pointerCount > 1 || abs(totalZoom - 1f) > 0.03f || totalPan.getDistance() > slop) {
                                pastSlop = true
                            }
                        }

                        if (pastSlop) {
                            val allowPanelZoom = latestReadingMode == ReadingMode.PANEL_BY_PANEL
                            if (allowPanelZoom && (pointerCount > 1 || abs(zoomChange - 1f) > 0.01f || panelExtraScale > 1.03f || curDragToPan)) {
                                val prevTotal = curBasePose.scale * panelExtraScale
                                val prevTx = if (panelExtraScale > 1.03f || panelHasManualPan) panelExtraTx else curBasePose.tx
                                val prevTy = if (panelExtraScale > 1.03f || panelHasManualPan) panelExtraTy else curBasePose.ty

                                val nextExtra = (panelExtraScale * zoomChange).coerceIn(1f, 3.5f)
                                val nextTotal = (curBasePose.scale * nextExtra).coerceIn(1f, 9.0f)
                                val clampedExtra = (nextTotal / curBasePose.scale).coerceAtLeast(1f)

                                if (clampedExtra > 1.03f || curDragToPan || panelHasManualPan) {
                                    val ratio = nextTotal / prevTotal
                                    val preCentroid = if (centroid.isSpecified()) {
                                        screenPointToPreRotation(centroid, curRotated)
                                    } else {
                                        Offset.Unspecified
                                    }
                                    val zoomedTx = if (abs(ratio - 1f) > 0.002f && preCentroid.isSpecified()) {
                                        prevTx * ratio + (boxW * 0.5f - preCentroid.x) * (ratio - 1f)
                                    } else {
                                        prevTx
                                    }
                                    val zoomedTy = if (abs(ratio - 1f) > 0.002f && preCentroid.isSpecified()) {
                                        prevTy * ratio + (boxH * 0.5f - preCentroid.y) * (ratio - 1f)
                                    } else {
                                        prevTy
                                    }
                                    val prePan = screenPanToPreRotation(panChange, curRotated)
                                    val (cx, cy) = clampOffset(
                                        zoomedTx + prePan.x,
                                        zoomedTy + prePan.y,
                                        nextTotal,
                                        isRotated = curRotated,
                                        anchorTx = curBasePose.tx * clampedExtra,
                                        anchorTy = curBasePose.ty * clampedExtra
                                    )
                                    panelExtraScale = clampedExtra
                                    panelExtraTx = cx
                                    panelExtraTy = cy
                                    if (clampedExtra <= 1.03f && curDragToPan) {
                                        panelHasManualPan = true
                                    }
                                } else {
                                    panelExtraScale = 1f
                                    panelExtraTx = 0f
                                    panelExtraTy = 0f
                                    panelHasManualPan = false
                                }
                                didZoomOrPan = true
                                event.changes.forEach { it.consume() }
                            } else if (panChange != Offset.Zero) {
                                swipeAxis += if (curRotated) panChange.y else panChange.x
                                event.changes.forEach { it.consume() }
                            }
                        }
                    } while (event.changes.any { it.pressed })

                    val releasedSwipeAction = latestPanelSwipeAction
                    if (!didZoomOrPan && releasedSwipeAction != PanelSwipeAction.DRAG_TO_PAN && panelExtraScale <= 1.03f && abs(swipeAxis) > 80f) {
                        val moveForward = if (swipeAxis > 0f) {
                            latestComicType.readingDirection == ReadingDirection.RIGHT_TO_LEFT
                        } else {
                            latestComicType.readingDirection != ReadingDirection.RIGHT_TO_LEFT
                        }
                        when (releasedSwipeAction) {
                            PanelSwipeAction.CHANGE_PAGE -> {
                                val dir = if (moveForward) 1 else -1
                                latestTurnPage(dir, 0f) {
                                    if (moveForward) latestOnPageNext() else latestOnPagePrev()
                                }
                            }
                            PanelSwipeAction.CHANGE_PANEL -> {
                                val dir = if (moveForward) 1 else -1
                                latestTurnPage(dir, 0f, null)
                            }
                            PanelSwipeAction.DRAG_TO_PAN -> Unit
                        }
                    }
                }
            }
        }

        val fullPageTapModifier = if (isNormalFullPageMode) {
            Modifier
                .fillMaxSize()
                .pointerInput(currentPage) {
                    detectTapGestures(
                        onDoubleTap = { offset ->
                            latestOnFullPageDoubleTap(offset)
                        },
                        onTap = { offset ->
                            latestOnFullPageSingleTap(offset)
                        },
                        onLongPress = { _ ->
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            latestOnToggleGuidedMode()
                        }
                    )
                }
        } else {
            Modifier.fillMaxSize()
        }

        val appliedFullPageScale = if (isNormalFullPageMode) {
            if (eInkMode) currentPageZoomState.scale else fullPageZoomScaleAnim.value
        } else {
            1f
        }
        val appliedFullPageOffset = if (isNormalFullPageMode) {
            if (eInkMode) currentPageZoomState.offset else fullPageZoomOffsetAnim.value
        } else {
            Offset.Zero
        }

        Box(modifier = outerGestureModifier) {
            Box(modifier = fullPageTapModifier) {
                // Draw directly in 1:1 screen-pixel coordinates so Panel-by-Panel & Zoom NEVER stretch a pre-downscaled texture
                Canvas(
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("reader_page_canvas")
                        .graphicsLayer {
                            if (isNormalFullPageMode) {
                                scaleX = appliedFullPageScale
                                scaleY = appliedFullPageScale
                                translationX = appliedFullPageOffset.x
                                translationY = appliedFullPageOffset.y
                                transformOrigin = TransformOrigin(0.5f, 0.5f)
                            }
                        }
                ) {
                    if (isCenteredSoloPreDouble && !useAutoPageBackground) {
                        // When alwaysShowInPairs=false, the solo page preceding a double page sits centered over paper background (never black)
                        drawRect(color = resolveFillerPaperColor(eInkMode))
                    }
                    val centerX = boxW * 0.5f
                    val centerY = boxH * 0.5f
                    val drawScale = if (isNormalFullPageMode) 1f else animScale
                    val drawTx = if (isNormalFullPageMode) fitScrollTx else animTx
                    val drawTy = if (isNormalFullPageMode) fitScrollTy else animTy
                    val drawRotation = if (isNormalFullPageMode) 0f else animRotation
                    val dstLeft = centerX + (baseLeft - centerX) * drawScale + drawTx
                    val dstTop = centerY + (baseTop - centerY) * drawScale + drawTy
                    val dstW = fittedW * drawScale
                    val dstH = fittedH * drawScale

                    withTransform({
                        if (abs(drawRotation) > 0.05f) {
                            rotate(degrees = drawRotation, pivot = Offset(centerX, centerY))
                        }
                    }) {
                    if (isDualBitmapSpread) {
                        val halfW = dstW * 0.5f
                        val spineX = dstLeft + halfW
                        val paperColorArgb = resolveFillerPaperColorArgb(eInkMode)
                        val fillerDensity = this.density
                        val fillerScaledDensity = this.density * this.fontScale
                        val refImg = leftSpreadImage ?: rightSpreadImage ?: imageBitmap
                        val refScale = min(
                            halfW / refImg.width.toFloat().coerceAtLeast(1f),
                            dstH / refImg.height.toFloat().coerceAtLeast(1f)
                        )
                        val refDrawW = refImg.width * refScale
                        val refDrawH = refImg.height * refScale
                        val refDrawTop = dstTop + (dstH - refDrawH) * 0.5f

                        val applySpreadCrop = autoMarginCrop && (!useSpreadPanelSteps || activeStepIsOverview)

                        if (leftSpreadImage != null) {
                            val leftImg = leftSpreadImage
                            val lCrop = if (applySpreadCrop) leftSpreadCropRect else PageMarginCropDetector.FULL_PAGE_BOUNDS
                            val lSrcX = (lCrop.left * leftImg.width).roundToInt().coerceIn(0, (leftImg.width - 1).coerceAtLeast(0))
                            val lSrcY = (lCrop.top * leftImg.height).roundToInt().coerceIn(0, (leftImg.height - 1).coerceAtLeast(0))
                            val lSrcW = (lCrop.width * leftImg.width).roundToInt().coerceIn(1, (leftImg.width - lSrcX).coerceAtLeast(1))
                            val lSrcH = (lCrop.height * leftImg.height).roundToInt().coerceIn(1, (leftImg.height - lSrcY).coerceAtLeast(1))
                            val scaleL = min(halfW / lSrcW.toFloat().coerceAtLeast(1f), dstH / lSrcH.toFloat().coerceAtLeast(1f))
                            val drawW = lSrcW * scaleL
                            val drawH = lSrcH * scaleL
                            val drawLeft = spineX - drawW
                            val drawTop = dstTop + (dstH - drawH) * 0.5f
                            val leftPageIdx = activeSpread?.leftPageIndex
                            val leftOverlay = leftPageIdx?.let { visiblePageTranslations[it] }
                            val drawLeftSheet: () -> Unit = {
                                drawImage(
                                    image = leftImg,
                                    srcOffset = IntOffset(lSrcX, lSrcY),
                                    srcSize = IntSize(lSrcW, lSrcH),
                                    dstOffset = IntOffset(drawLeft.roundToInt(), drawTop.roundToInt()),
                                    dstSize = IntSize(drawW.roundToInt().coerceAtLeast(1), drawH.roundToInt().coerceAtLeast(1)),
                                    filterQuality = FilterQuality.High,
                                    colorFilter = activeColorFilter
                                )
                                if (leftOverlay != null) {
                                    val fullW = leftImg.width * scaleL
                                    val fullH = leftImg.height * scaleL
                                    val fullLeft = drawLeft - lCrop.left * fullW
                                    val fullTop = drawTop - lCrop.top * fullH
                                    clipRect(drawLeft, drawTop, drawLeft + drawW, drawTop + drawH) {
                                        drawIntoCanvas { canvas ->
                                            translatedOverlayPainter.drawOverlay(
                                                canvas = canvas.nativeCanvas,
                                                overlay = leftOverlay,
                                                pageLeft = fullLeft,
                                                pageTop = fullTop,
                                                pageWidth = fullW,
                                                pageHeight = fullH,
                                                eInkMode = eInkMode
                                            )
                                        }
                                    }
                                }
                            }
                            val lFold = if (isNormalFullPageMode) leftSpreadFoldAnim.value else 0f
                            val lPageRect = Rect(drawLeft, drawTop, drawLeft + drawW, drawTop + drawH)
                            if (lFold > 0.01f) {
                                val foldSizePx = computePageFoldSizePx(
                                    pageWidth = drawW,
                                    pageHeight = drawH,
                                    minFoldPx = 20.dp.toPx(),
                                    maxFoldPx = 44.dp.toPx()
                                ) * lFold
                                clipPath(buildCornerCutoutPath(lPageRect, FoldCorner.TOP_LEFT, foldSizePx), ClipOp.Difference) {
                                    drawLeftSheet()
                                }
                                drawPageCornerDogEar(
                                    pageRect = lPageRect,
                                    corner = FoldCorner.TOP_LEFT,
                                    foldProgress = lFold,
                                    accentColor = accentColor,
                                    eInkMode = eInkMode
                                )
                            } else {
                                drawLeftSheet()
                            }
                        } else if (showFillerOnLeft) {
                            drawIntoCanvas { canvas ->
                                drawComicFillerPage(
                                    canvas = canvas.nativeCanvas,
                                    pageLeft = spineX - refDrawW,
                                    pageTop = refDrawTop,
                                    pageWidth = refDrawW,
                                    pageHeight = refDrawH,
                                    message = fillerStoryContinuesText,
                                    paperColorArgb = paperColorArgb,
                                    density = fillerDensity,
                                    scaledDensity = fillerScaledDensity,
                                    tailPointsLeft = true
                                )
                            }
                        }

                        if (rightSpreadImage != null) {
                            val rightImg = rightSpreadImage
                            val rCrop = if (applySpreadCrop) rightSpreadCropRect else PageMarginCropDetector.FULL_PAGE_BOUNDS
                            val rSrcX = (rCrop.left * rightImg.width).roundToInt().coerceIn(0, (rightImg.width - 1).coerceAtLeast(0))
                            val rSrcY = (rCrop.top * rightImg.height).roundToInt().coerceIn(0, (rightImg.height - 1).coerceAtLeast(0))
                            val rSrcW = (rCrop.width * rightImg.width).roundToInt().coerceIn(1, (rightImg.width - rSrcX).coerceAtLeast(1))
                            val rSrcH = (rCrop.height * rightImg.height).roundToInt().coerceIn(1, (rightImg.height - rSrcY).coerceAtLeast(1))
                            val scaleR = min(halfW / rSrcW.toFloat().coerceAtLeast(1f), dstH / rSrcH.toFloat().coerceAtLeast(1f))
                            val drawW = rSrcW * scaleR
                            val drawH = rSrcH * scaleR
                            val drawLeft = spineX
                            val drawTop = dstTop + (dstH - drawH) * 0.5f
                            val rightPageIdx = activeSpread?.rightPageIndex
                            val rightOverlay = rightPageIdx?.let { visiblePageTranslations[it] }
                            val drawRightSheet: () -> Unit = {
                                drawImage(
                                    image = rightImg,
                                    srcOffset = IntOffset(rSrcX, rSrcY),
                                    srcSize = IntSize(rSrcW, rSrcH),
                                    dstOffset = IntOffset(drawLeft.roundToInt(), drawTop.roundToInt()),
                                    dstSize = IntSize(drawW.roundToInt().coerceAtLeast(1), drawH.roundToInt().coerceAtLeast(1)),
                                    filterQuality = FilterQuality.High,
                                    colorFilter = activeColorFilter
                                )
                                if (rightOverlay != null) {
                                    val fullW = rightImg.width * scaleR
                                    val fullH = rightImg.height * scaleR
                                    val fullLeft = drawLeft - rCrop.left * fullW
                                    val fullTop = drawTop - rCrop.top * fullH
                                    clipRect(drawLeft, drawTop, drawLeft + drawW, drawTop + drawH) {
                                        drawIntoCanvas { canvas ->
                                            translatedOverlayPainter.drawOverlay(
                                                canvas = canvas.nativeCanvas,
                                                overlay = rightOverlay,
                                                pageLeft = fullLeft,
                                                pageTop = fullTop,
                                                pageWidth = fullW,
                                                pageHeight = fullH,
                                                eInkMode = eInkMode
                                            )
                                        }
                                    }
                                }
                            }
                            val rFold = if (isNormalFullPageMode) rightSpreadFoldAnim.value else 0f
                            val rPageRect = Rect(drawLeft, drawTop, drawLeft + drawW, drawTop + drawH)
                            if (rFold > 0.01f) {
                                val foldSizePx = computePageFoldSizePx(
                                    pageWidth = drawW,
                                    pageHeight = drawH,
                                    minFoldPx = 20.dp.toPx(),
                                    maxFoldPx = 44.dp.toPx()
                                ) * rFold
                                clipPath(buildCornerCutoutPath(rPageRect, FoldCorner.TOP_RIGHT, foldSizePx), ClipOp.Difference) {
                                    drawRightSheet()
                                }
                                drawPageCornerDogEar(
                                    pageRect = rPageRect,
                                    corner = FoldCorner.TOP_RIGHT,
                                    foldProgress = rFold,
                                    accentColor = accentColor,
                                    eInkMode = eInkMode
                                )
                            } else {
                                drawRightSheet()
                            }
                        } else if (showFillerOnRight) {
                            drawIntoCanvas { canvas ->
                                drawComicFillerPage(
                                    canvas = canvas.nativeCanvas,
                                    pageLeft = spineX,
                                    pageTop = refDrawTop,
                                    pageWidth = refDrawW,
                                    pageHeight = refDrawH,
                                    message = fillerStoryContinuesText,
                                    paperColorArgb = paperColorArgb,
                                    density = fillerDensity,
                                    scaledDensity = fillerScaledDensity,
                                    tailPointsLeft = false
                                )
                            }
                        }

                        val hasLeftContent = leftSpreadImage != null || showFillerOnLeft
                        val hasRightContent = rightSpreadImage != null || showFillerOnRight
                        if (hasLeftContent && hasRightContent && !eInkMode) {
                            val gutterW = 14.dp.toPx()
                            drawRect(
                                brush = Brush.horizontalGradient(
                                    colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.24f), Color.Transparent),
                                    startX = spineX - gutterW * 0.5f,
                                    endX = spineX + gutterW * 0.5f
                                ),
                                topLeft = Offset(spineX - gutterW * 0.5f, dstTop),
                                size = Size(gutterW, dstH)
                            )
                        }
                    } else {
                        // Single page, centered pre-double solo page, OR wide double-page (rendered complete and centered without splitting)
                        // In Panel-by-Panel zoomed steps we draw the full bitmap so panels near margins are never clipped;
                        // in Full Page, Panel overview, and Bubble Zoom we draw only the non-destructive cropped content rect.
                        val clipSingleMargins = PageMarginCropDetector.isEffectivelyCropped(effectiveSingleCrop) &&
                            (readingMode != ReadingMode.PANEL_BY_PANEL || activeStepIsOverview)
                        val sPageRect: Rect
                        val drawSingleSheet: () -> Unit
                        if (clipSingleMargins) {
                            val cSrcX = (effectiveSingleCrop.left * imageBitmap.width).roundToInt()
                                .coerceIn(0, (imageBitmap.width - 1).coerceAtLeast(0))
                            val cSrcY = (effectiveSingleCrop.top * imageBitmap.height).roundToInt()
                                .coerceIn(0, (imageBitmap.height - 1).coerceAtLeast(0))
                            val cSrcW = (effectiveSingleCrop.width * imageBitmap.width).roundToInt()
                                .coerceIn(1, (imageBitmap.width - cSrcX).coerceAtLeast(1))
                            val cSrcH = (effectiveSingleCrop.height * imageBitmap.height).roundToInt()
                                .coerceIn(1, (imageBitmap.height - cSrcY).coerceAtLeast(1))
                            val cDstLeft = dstLeft + effectiveSingleCrop.left * dstW
                            val cDstTop = dstTop + effectiveSingleCrop.top * dstH
                            val cDstW = effectiveSingleCrop.width * dstW
                            val cDstH = effectiveSingleCrop.height * dstH
                            sPageRect = Rect(cDstLeft, cDstTop, cDstLeft + cDstW, cDstTop + cDstH)
                            drawSingleSheet = {
                                drawImage(
                                    image = imageBitmap,
                                    srcOffset = IntOffset(cSrcX, cSrcY),
                                    srcSize = IntSize(cSrcW, cSrcH),
                                    dstOffset = IntOffset(cDstLeft.roundToInt(), cDstTop.roundToInt()),
                                    dstSize = IntSize(cDstW.roundToInt().coerceAtLeast(1), cDstH.roundToInt().coerceAtLeast(1)),
                                    filterQuality = FilterQuality.High,
                                    colorFilter = activeColorFilter
                                )
                                val pageOverlay = visiblePageTranslations[currentPage]
                                if (pageOverlay != null) {
                                    clipRect(cDstLeft, cDstTop, cDstLeft + cDstW, cDstTop + cDstH) {
                                        drawIntoCanvas { canvas ->
                                            translatedOverlayPainter.drawOverlay(
                                                canvas = canvas.nativeCanvas,
                                                overlay = pageOverlay,
                                                pageLeft = dstLeft,
                                                pageTop = dstTop,
                                                pageWidth = dstW,
                                                pageHeight = dstH,
                                                eInkMode = eInkMode
                                            )
                                        }
                                    }
                                }
                            }
                        } else {
                            sPageRect = Rect(dstLeft, dstTop, dstLeft + dstW, dstTop + dstH)
                            drawSingleSheet = {
                                drawImage(
                                    image = imageBitmap,
                                    srcOffset = IntOffset.Zero,
                                    srcSize = IntSize(imageBitmap.width, imageBitmap.height),
                                    dstOffset = IntOffset(dstLeft.roundToInt(), dstTop.roundToInt()),
                                    dstSize = IntSize(dstW.roundToInt().coerceAtLeast(1), dstH.roundToInt().coerceAtLeast(1)),
                                    filterQuality = FilterQuality.High,
                                    colorFilter = activeColorFilter
                                )
                                val pageOverlay = visiblePageTranslations[currentPage]
                                if (pageOverlay != null) {
                                    drawIntoCanvas { canvas ->
                                        translatedOverlayPainter.drawOverlay(
                                            canvas = canvas.nativeCanvas,
                                            overlay = pageOverlay,
                                            pageLeft = dstLeft,
                                            pageTop = dstTop,
                                            pageWidth = dstW,
                                            pageHeight = dstH,
                                            eInkMode = eInkMode
                                        )
                                    }
                                }
                            }
                        }
                        val sFold = if (isNormalFullPageMode) singleFoldAnim.value else 0f
                        if (sFold > 0.01f) {
                            val foldSizePx = computePageFoldSizePx(
                                pageWidth = sPageRect.width,
                                pageHeight = sPageRect.height,
                                minFoldPx = 20.dp.toPx(),
                                maxFoldPx = 44.dp.toPx()
                            ) * sFold
                            clipPath(buildCornerCutoutPath(sPageRect, FoldCorner.TOP_RIGHT, foldSizePx), ClipOp.Difference) {
                                drawSingleSheet()
                            }
                            drawPageCornerDogEar(
                                pageRect = sPageRect,
                                corner = FoldCorner.TOP_RIGHT,
                                foldProgress = sFold,
                                accentColor = accentColor,
                                eInkMode = eInkMode
                            )
                        } else {
                            drawSingleSheet()
                        }
                    }

                    // Theater Scrim outside active panel using ClipOp.Difference (never erases image pixels; off in Bubble Zoom)
                    val shouldDim = dimOutsidePanel &&
                        readingMode != ReadingMode.BUBBLE_ZOOM &&
                        !isNormalFullPageMode &&
                        (analysis != null || useSpreadPanelSteps) &&
                        !activeStepIsOverview

                    if (shouldDim) {
                        val cutout = activeFocusRect
                        val cutLeft = dstLeft + cutout.left * dstW
                        val cutTop = dstTop + cutout.top * dstH
                        val cutW = cutout.width * dstW
                        val cutH = cutout.height * dstH

                        val cutoutPath = Path().apply {
                            addRoundRect(
                                RoundRect(
                                    rect = Rect(cutLeft, cutTop, cutLeft + cutW, cutTop + cutH),
                                    cornerRadius = CornerRadius(12f, 12f)
                                )
                            )
                        }
                        clipPath(cutoutPath, clipOp = ClipOp.Difference) {
                            drawRect(
                                color = Color.Black.copy(alpha = 0.72f),
                                topLeft = Offset(dstLeft, dstTop),
                                size = Size(dstW, dstH)
                            )
                        }
                    }

                    // Optional numbered sequence overlay (visible on full-page overview / full-page peek)
                    val shouldDrawGuides = showPanelGuides &&
                        isStepGuidedMode &&
                        (analysis != null || useSpreadPanelSteps) &&
                        (activeStepIsOverview || isFullPagePeek)
                    if (shouldDrawGuides) {
                        val guideBoxes: List<Pair<Int, NormalizedRect>> = if (useSpreadPanelSteps) {
                            spreadPanelSteps
                                .filter { !it.isFullPageOverview }
                                .mapIndexed { idx, step -> idx to step.spreadBounds }
                        } else if (readingMode == ReadingMode.BUBBLE_ZOOM) {
                            analysis?.bubbles?.map { it.index to it.bounds }.orEmpty()
                        } else {
                            analysis?.panels?.map { it.index to it.bounds }.orEmpty()
                        }
                        val activeGuideIndex = if (useSpreadPanelSteps) {
                            if (activeSpreadStep?.isFullPageOverview == true) null
                            else spreadPanelSteps.take(currentSpreadStepIndex + 1).count { !it.isFullPageOverview } - 1
                        } else {
                            activePanelStep?.panelIndex
                        }

                        guideBoxes.forEach { (itemIndex, bounds) ->
                            val pLeft = dstLeft + bounds.left * dstW
                            val pTop = dstTop + bounds.top * dstH
                            val pW = bounds.width * dstW
                            val pH = bounds.height * dstH
                            val isCurrent = readingMode != ReadingMode.FULL_PAGE && itemIndex == activeGuideIndex

                            drawRect(
                                color = if (isCurrent) accentColor else secondaryAccentColor.copy(alpha = 0.82f),
                                topLeft = Offset(pLeft, pTop),
                                size = Size(pW, pH),
                                style = Stroke(width = if (isCurrent) 3.dp.toPx() else 1.5.dp.toPx())
                            )

                            val badgeLabel = "${itemIndex + 1}"
                            val badgeLayout = textMeasurer.measure(
                                text = badgeLabel,
                                style = TextStyle(
                                    color = if (isCurrent) onAccentColor else Color.White,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            )
                            val pad = 7.dp.toPx()
                            val badgeW = badgeLayout.size.width + pad * 2
                            val badgeH = badgeLayout.size.height + pad
                            val badgeX = if (comicType.readingDirection == ReadingDirection.RIGHT_TO_LEFT) {
                                (pLeft + pW - badgeW - 6.dp.toPx()).coerceAtLeast(pLeft)
                            } else {
                                pLeft + 6.dp.toPx()
                            }
                            val badgeY = pTop + 6.dp.toPx()
                            drawRoundRect(
                                color = if (isCurrent) accentColor else Color(0xCC16181D),
                                topLeft = Offset(badgeX, badgeY),
                                size = Size(badgeW, badgeH),
                                cornerRadius = CornerRadius(8.dp.toPx(), 8.dp.toPx())
                            )
                            drawText(
                                textLayoutResult = badgeLayout,
                                topLeft = Offset(badgeX + pad, badgeY + pad * 0.45f)
                            )
                        }
                    }
                }
            }

            // Floating enlarged Bubble Zoom pop-out card over stationary comic page
            val hasResolvedBubbleStep = if (useSpreadPanelSteps) {
                activeSpreadStep != null && !activeSpreadStep.isFullPageOverview
            } else {
                activePanelStep != null && !activePanelStep.isFullPageOverview
            }
            val isBubbleZoomStepActive = readingMode == ReadingMode.BUBBLE_ZOOM &&
                !isNormalFullPageMode &&
                hasResolvedBubbleStep &&
                !activeStepIsOverview &&
                !curlActive &&
                activeFocusRect.width > 0.01f &&
                activeFocusRect.height > 0.01f

            val rawCropSourceBitmap = if (useSpreadPanelSteps && activeSpreadStep != null && isDualBitmapSpread) {
                when {
                    activeSpread?.leftPageIndex == activeSpreadStep.sourcePageIndex -> leftSpreadImage
                    activeSpread?.rightPageIndex == activeSpreadStep.sourcePageIndex -> rightSpreadImage
                    else -> null
                } ?: imageBitmap
            } else {
                imageBitmap
            }
            val rawCropSourcePageIndex = if (useSpreadPanelSteps && activeSpreadStep != null) {
                activeSpreadStep.sourcePageIndex
            } else {
                currentPage
            }
            val rawCropPageBounds = if (useSpreadPanelSteps && activeSpreadStep != null) {
                activeSpreadStep.pageBounds
            } else {
                activeFocusRect
            }

            var lastBubbleFocusRect by remember(currentPage) { mutableStateOf(NormalizedRect(0.25f, 0.25f, 0.75f, 0.75f)) }
            var lastBubbleCropBounds by remember(currentPage) { mutableStateOf(NormalizedRect(0.25f, 0.25f, 0.75f, 0.75f)) }
            var lastBubbleCropPageIdx by remember(currentPage) { mutableIntStateOf(currentPage) }
            if (isBubbleZoomStepActive) {
                lastBubbleFocusRect = activeFocusRect
                lastBubbleCropBounds = rawCropPageBounds
                lastBubbleCropPageIdx = rawCropSourcePageIndex
            }
            val effectiveBubbleFocusRect = if (isBubbleZoomStepActive) activeFocusRect else lastBubbleFocusRect
            val cropPageBounds = if (isBubbleZoomStepActive) rawCropPageBounds else lastBubbleCropBounds
            val cropSourcePageIndex = if (isBubbleZoomStepActive) rawCropSourcePageIndex else lastBubbleCropPageIdx
            val cropSourceBitmap = if (isBubbleZoomStepActive) rawCropSourceBitmap else imageBitmap

            val origScreenLeft = baseLeft + effectiveBubbleFocusRect.left * fittedW
            val origScreenTop = baseTop + effectiveBubbleFocusRect.top * fittedH
            val origScreenW = (effectiveBubbleFocusRect.width * fittedW).coerceAtLeast(24f)
            val origScreenH = (effectiveBubbleFocusRect.height * fittedH).coerceAtLeast(24f)
            val origCenterX = origScreenLeft + origScreenW * 0.5f
            val origCenterY = origScreenTop + origScreenH * 0.5f

            val bubbleMarginPx = with(density) { 16.dp.toPx() }
            val bubbleTopSafePx = with(density) { 20.dp.toPx() }
            val bubbleBottomSafePx = with(density) { 24.dp.toPx() }
            val maxPopW = (boxW - bubbleMarginPx * 2f).coerceAtLeast(100f)
            val maxPopH = (boxH - bubbleTopSafePx - bubbleBottomSafePx).coerceAtMost(boxH * 0.58f).coerceAtLeast(100f)
            val desiredBubbleScale = computeBubbleZoomScale(
                configuredZoomScale = doubleTapZoomScale,
                origScreenW = origScreenW,
                origScreenH = origScreenH,
                maxPopW = maxPopW,
                maxPopH = maxPopH
            )
            val minPopW = min(origScreenW, maxPopW)
            val minPopH = min(origScreenH, maxPopH)
            val targetPopW = (origScreenW * desiredBubbleScale).coerceIn(minPopW, maxPopW)
            val targetPopH = (origScreenH * desiredBubbleScale).coerceIn(minPopH, maxPopH)
            val targetPopLeft = (origCenterX - targetPopW * 0.5f)
                .coerceIn(bubbleMarginPx, (boxW - bubbleMarginPx - targetPopW).coerceAtLeast(bubbleMarginPx))
            val targetPopTop = (origCenterY - targetPopH * 0.5f)
                .coerceIn(bubbleTopSafePx, (boxH - bubbleBottomSafePx - targetPopH).coerceAtLeast(bubbleTopSafePx))

            val useInstantBubbleSnap = eInkMode || !panelTransitionAnimated
            val bubbleAnimSpec = if (useInstantBubbleSnap) {
                snap<Float>()
            } else {
                spring<Float>(dampingRatio = 0.84f, stiffness = 620f)
            }
            val targetBubbleAlpha = if (isBubbleZoomStepActive) 1f else 0f
            val targetBubbleLeft = if (isBubbleZoomStepActive) targetPopLeft else origScreenLeft
            val targetBubbleTop = if (isBubbleZoomStepActive) targetPopTop else origScreenTop
            val targetBubbleW = if (isBubbleZoomStepActive) targetPopW else origScreenW
            val targetBubbleH = if (isBubbleZoomStepActive) targetPopH else origScreenH

            val animBubbleAlphaState by animateFloatAsState(
                targetValue = targetBubbleAlpha,
                animationSpec = bubbleAnimSpec,
                label = "bubbleAlpha"
            )
            val animBubbleLeftState by animateFloatAsState(
                targetValue = targetBubbleLeft,
                animationSpec = bubbleAnimSpec,
                label = "bubbleLeft"
            )
            val animBubbleTopState by animateFloatAsState(
                targetValue = targetBubbleTop,
                animationSpec = bubbleAnimSpec,
                label = "bubbleTop"
            )
            val animBubbleWState by animateFloatAsState(
                targetValue = targetBubbleW,
                animationSpec = bubbleAnimSpec,
                label = "bubbleW"
            )
            val animBubbleHState by animateFloatAsState(
                targetValue = targetBubbleH,
                animationSpec = bubbleAnimSpec,
                label = "bubbleH"
            )

            val animBubbleAlpha = if (useInstantBubbleSnap) targetBubbleAlpha else animBubbleAlphaState
            val animBubbleLeft = if (useInstantBubbleSnap) targetBubbleLeft else animBubbleLeftState
            val animBubbleTop = if (useInstantBubbleSnap) targetBubbleTop else animBubbleTopState
            val animBubbleW = if (useInstantBubbleSnap) targetBubbleW else animBubbleWState
            val animBubbleH = if (useInstantBubbleSnap) targetBubbleH else animBubbleHState

            if (isBubbleZoomStepActive || animBubbleAlpha > 0.02f) {
                val bubbleShape = RoundedCornerShape(16.dp)
                val bubbleWidthDp = with(density) { animBubbleW.coerceAtLeast(1f).toDp() }
                val bubbleHeightDp = with(density) { animBubbleH.coerceAtLeast(1f).toDp() }
                val srcX = (cropPageBounds.left * cropSourceBitmap.width).roundToInt()
                    .coerceIn(0, (cropSourceBitmap.width - 1).coerceAtLeast(0))
                val srcY = (cropPageBounds.top * cropSourceBitmap.height).roundToInt()
                    .coerceIn(0, (cropSourceBitmap.height - 1).coerceAtLeast(0))
                val srcW = (cropPageBounds.width * cropSourceBitmap.width).roundToInt()
                    .coerceIn(1, (cropSourceBitmap.width - srcX).coerceAtLeast(1))
                val srcH = (cropPageBounds.height * cropSourceBitmap.height).roundToInt()
                    .coerceIn(1, (cropSourceBitmap.height - srcY).coerceAtLeast(1))
                val popOverlay = visiblePageTranslations[cropSourcePageIndex]

                Box(
                    modifier = Modifier
                        .offset { IntOffset(animBubbleLeft.roundToInt(), animBubbleTop.roundToInt()) }
                        .size(bubbleWidthDp, bubbleHeightDp)
                        .graphicsLayer { alpha = animBubbleAlpha.coerceIn(0f, 1f) }
                        .shadow(
                            elevation = if (eInkMode) 0.dp else 18.dp,
                            shape = bubbleShape,
                            clip = false,
                            ambientColor = Color.Black.copy(alpha = 0.45f),
                            spotColor = Color.Black.copy(alpha = 0.55f)
                        )
                        .clip(bubbleShape)
                        .background(resolveFillerPaperColor(eInkMode))
                        .testTag("reader_bubble_zoom_overlay")
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        drawImage(
                            image = cropSourceBitmap,
                            srcOffset = IntOffset(srcX, srcY),
                            srcSize = IntSize(srcW, srcH),
                            dstOffset = IntOffset.Zero,
                            dstSize = IntSize(
                                size.width.roundToInt().coerceAtLeast(1),
                                size.height.roundToInt().coerceAtLeast(1)
                            ),
                            filterQuality = FilterQuality.High,
                            colorFilter = activeColorFilter
                        )
                        if (popOverlay != null && cropPageBounds.width > 0.005f && cropPageBounds.height > 0.005f) {
                            val virtualPageW = size.width / cropPageBounds.width
                            val virtualPageH = size.height / cropPageBounds.height
                            val virtualPageLeft = -cropPageBounds.left * virtualPageW
                            val virtualPageTop = -cropPageBounds.top * virtualPageH
                            drawIntoCanvas { canvas ->
                                translatedOverlayPainter.drawOverlay(
                                    canvas = canvas.nativeCanvas,
                                    overlay = popOverlay,
                                    pageLeft = virtualPageLeft,
                                    pageTop = virtualPageTop,
                                    pageWidth = virtualPageW,
                                    pageHeight = virtualPageH,
                                    eInkMode = eInkMode
                                )
                            }
                        }
                    }
                }
            }
            }

            // Animated page turn overlay (Curved Page or 3D flat Book Flip; instant in E-Ink mode)
            val flipP = interactiveDragProgress ?: pageTurnProgress.value
            if (!eInkMode && curlActive && pageTurnAnimation != PageTurnAnimation.NONE) {
                val flipBuffers = remember { BookFlipScratchBuffers() }
                val readerBackgroundColor = MaterialTheme.colorScheme.background
                val liveSpreadVisual = buildActiveSpreadCurlVisual(
                    isTwoPageSpreadActive = isTwoPageSpreadActive,
                    activeSpread = activeSpread,
                    currentPage = currentPage,
                    primaryBitmap = bitmap,
                    secondaryBitmap = validSecondaryBitmap,
                    alwaysShowInPairs = alwaysShowInPairs,
                    readingMode = readingMode
                )
                Canvas(modifier = Modifier.fillMaxSize()) {
                    if (curlIsSpreadMode) {
                        if (pageTurnAnimation == PageTurnAnimation.CURVED_PAGE) {
                            drawCurvedBookSpreadFlip(
                                buffers = flipBuffers,
                                boxW = boxW,
                                boxH = boxH,
                                progress = flipP,
                                movingRightToLeft = curlMovingRightToLeft,
                                turningOnLeftSide = curlTurningOnLeftSide,
                                backgroundColor = readerBackgroundColor,
                                turningVisual = curlTurningSpreadVisual,
                                underneathVisual = curlUnderneathSpreadVisual,
                                liveVisual = liveSpreadVisual,
                                fillerMessage = fillerStoryContinuesText,
                                eInkMode = eInkMode
                            )
                        } else {
                            drawPlayBooksSpreadFlip(
                                buffers = flipBuffers,
                                boxW = boxW,
                                boxH = boxH,
                                progress = flipP,
                                movingRightToLeft = curlMovingRightToLeft,
                                turningOnLeftSide = curlTurningOnLeftSide,
                                backgroundColor = readerBackgroundColor,
                                turningVisual = curlTurningSpreadVisual,
                                underneathVisual = curlUnderneathSpreadVisual,
                                liveVisual = liveSpreadVisual,
                                fillerMessage = fillerStoryContinuesText,
                                eInkMode = eInkMode
                            )
                        }
                    } else {
                        if (pageTurnAnimation == PageTurnAnimation.CURVED_PAGE) {
                            drawCurvedBookSinglePageFlip(
                                buffers = flipBuffers,
                                boxW = boxW,
                                boxH = boxH,
                                progress = flipP,
                                movingRightToLeft = curlMovingRightToLeft,
                                turningOnLeftSide = curlTurningOnLeftSide,
                                backgroundColor = readerBackgroundColor,
                                turningBitmap = curlTurningBitmap,
                                underneathBitmap = curlUnderneathBitmap,
                                liveBitmap = bitmap
                            )
                        } else {
                            drawPlayBooksSinglePageFlip(
                                buffers = flipBuffers,
                                boxW = boxW,
                                boxH = boxH,
                                progress = flipP,
                                movingRightToLeft = curlMovingRightToLeft,
                                turningOnLeftSide = curlTurningOnLeftSide,
                                backgroundColor = readerBackgroundColor,
                                turningBitmap = curlTurningBitmap,
                                underneathBitmap = curlUnderneathBitmap,
                                liveBitmap = bitmap
                            )
                        }
                    }
                }
            }

            // E-ink Anti-Ghosting Screen Refresh Flash
            if (eInkMode && eInkFlashPhase > 0) {
                val flashColor = if (eInkFlashPhase == 1) Color.Black else Color.White
                Canvas(modifier = Modifier.fillMaxSize()) {
                    drawRect(color = flashColor)
                }
            }
        }
    }
}

private fun buildActiveSpreadCurlVisual(
    isTwoPageSpreadActive: Boolean,
    activeSpread: SpreadSlot?,
    currentPage: Int,
    primaryBitmap: Bitmap?,
    secondaryBitmap: Bitmap?,
    alwaysShowInPairs: Boolean = true,
    readingMode: ReadingMode = ReadingMode.FULL_PAGE
): SpreadFlipVisual {
    val validPrimary = primaryBitmap?.takeIf { !it.isRecycled }
    val validSecondary = secondaryBitmap?.takeIf { !it.isRecycled }
    if (!isTwoPageSpreadActive || activeSpread == null) {
        return SpreadFlipVisual(validPrimary, null, isWideSinglePage = false)
    }
    if (activeSpread.isWideSinglePage ||
        (validPrimary != null && SpreadLayoutCalculator.isWideSpreadDimensions(validPrimary.width, validPrimary.height))
    ) {
        return SpreadFlipVisual(validPrimary, null, isWideSinglePage = true)
    }
    val leftBmp = when {
        activeSpread.leftPageIndex == currentPage -> validPrimary
        activeSpread.leftPageIndex != null -> validSecondary
        else -> null
    }
    val rightBmp = when {
        activeSpread.rightPageIndex == currentPage -> validPrimary
        activeSpread.rightPageIndex != null -> validSecondary
        else -> null
    }
    val applyPreDouble = readingMode == ReadingMode.FULL_PAGE &&
        activeSpread.isPrecedingWideDoublePage
    return SpreadFlipVisual(
        leftBitmap = leftBmp,
        rightBitmap = rightBmp,
        isWideSinglePage = false,
        fillerOnLeft = applyPreDouble && alwaysShowInPairs && activeSpread.hasFillerOnLeft,
        fillerOnRight = applyPreDouble && alwaysShowInPairs && activeSpread.hasFillerOnRight,
        isCenteredSoloPage = applyPreDouble && !alwaysShowInPairs
    )
}

private fun buildAdjacentSpreadCurlVisual(
    spread: SpreadSlot?,
    primaryBitmap: Bitmap?,
    secondaryBitmap: Bitmap?,
    alwaysShowInPairs: Boolean = true,
    readingMode: ReadingMode = ReadingMode.FULL_PAGE
): SpreadFlipVisual? {
    if (spread == null) return null
    val validPrimary = primaryBitmap?.takeIf { !it.isRecycled }
    val validSecondary = secondaryBitmap?.takeIf { !it.isRecycled }
    if (spread.isWideSinglePage ||
        (validPrimary != null && SpreadLayoutCalculator.isWideSpreadDimensions(validPrimary.width, validPrimary.height))
    ) {
        val bmp = validPrimary ?: validSecondary ?: return null
        return SpreadFlipVisual(bmp, null, isWideSinglePage = true)
    }
    val leftBmp = when {
        spread.leftPageIndex == spread.primaryPageIndex -> validPrimary
        spread.leftPageIndex == spread.secondaryPageIndex -> validSecondary
        else -> null
    }
    val rightBmp = when {
        spread.rightPageIndex == spread.primaryPageIndex -> validPrimary
        spread.rightPageIndex == spread.secondaryPageIndex -> validSecondary
        else -> null
    }
    val applyPreDouble = readingMode == ReadingMode.FULL_PAGE &&
        spread.isPrecedingWideDoublePage
    val visual = SpreadFlipVisual(
        leftBitmap = leftBmp,
        rightBitmap = rightBmp,
        isWideSinglePage = false,
        fillerOnLeft = applyPreDouble && alwaysShowInPairs && spread.hasFillerOnLeft,
        fillerOnRight = applyPreDouble && alwaysShowInPairs && spread.hasFillerOnRight,
        isCenteredSoloPage = applyPreDouble && !alwaysShowInPairs
    )
    return if (visual.hasValidBitmap()) visual else null
}

private fun Offset.isSpecified(): Boolean = this != Offset.Unspecified && x.isFinite() && y.isFinite()

private sealed interface TapReleaseResult {
    data class CleanTap(val position: Offset) : TapReleaseResult
    data object Aborted : TapReleaseResult
}

private suspend fun PointerInputScope.detectReaderTapGestures(
    doubleTapMaxDistancePx: Float,
    shouldDetectLongPress: () -> Boolean,
    shouldAwaitDoubleTap: (Offset) -> Boolean,
    onDoubleTap: (Offset) -> Unit,
    onTap: (Offset) -> Unit,
    onLongPress: (Offset) -> Unit
) {
    val touchSlop = viewConfiguration.touchSlop
    val doubleTapTimeout = viewConfiguration.doubleTapTimeoutMillis.coerceAtMost(220L)
    val longPressTimeout = viewConfiguration.longPressTimeoutMillis

    awaitEachGesture {
        var pendingDown: PointerInputChange? = awaitFirstDown(requireUnconsumed = false)
        while (pendingDown != null) {
            val down = pendingDown
            pendingDown = null

            val firstResult: TapReleaseResult? = if (shouldDetectLongPress()) {
                withTimeoutOrNull(longPressTimeout) {
                    awaitCleanTapRelease(down, touchSlop)
                }
            } else {
                awaitCleanTapRelease(down, touchSlop)
            }

            if (firstResult == null) {
                // Long-press timeout triggered while finger held still
                onLongPress(down.position)
                awaitRemainingPointersUp()
                break
            }

            if (firstResult !is TapReleaseResult.CleanTap) {
                awaitRemainingPointersUp()
                break
            }

            val upPos = firstResult.position
            if (!shouldAwaitDoubleTap(upPos)) {
                onTap(upPos)
                break
            }

            val secondDown = withTimeoutOrNull(doubleTapTimeout) {
                awaitFirstDown(requireUnconsumed = false)
            }
            if (secondDown == null) {
                onTap(upPos)
                break
            }

            if ((secondDown.position - upPos).getDistance() > doubleTapMaxDistancePx) {
                // Tapped somewhere far (e.g. center then side edge): flush first tap and process new tap immediately
                onTap(upPos)
                pendingDown = secondDown
                continue
            }

            val secondResult = withTimeoutOrNull(doubleTapTimeout) {
                awaitCleanTapRelease(secondDown, touchSlop)
            }
            if (secondResult is TapReleaseResult.CleanTap) {
                onDoubleTap(secondResult.position)
            } else {
                awaitRemainingPointersUp()
            }
        }
    }
}

private suspend fun AwaitPointerEventScope.awaitCleanTapRelease(
    down: PointerInputChange,
    touchSlop: Float
): TapReleaseResult {
    while (true) {
        val event = awaitPointerEvent()
        if (event.changes.count { it.pressed } > 1 || event.changes.any { it.isConsumed }) {
            return TapReleaseResult.Aborted
        }
        val tracked = event.changes.firstOrNull { it.id == down.id } ?: event.changes.firstOrNull()
        if (tracked == null || !tracked.pressed) {
            val upPos = tracked?.position ?: down.position
            return if ((upPos - down.position).getDistance() <= touchSlop) {
                TapReleaseResult.CleanTap(upPos)
            } else {
                TapReleaseResult.Aborted
            }
        }
        if ((tracked.position - down.position).getDistance() > touchSlop) {
            return TapReleaseResult.Aborted
        }
    }
}

private suspend fun AwaitPointerEventScope.awaitRemainingPointersUp() {
    while (currentEvent.changes.any { it.pressed }) {
        awaitPointerEvent()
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
