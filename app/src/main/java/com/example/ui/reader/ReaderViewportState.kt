package com.example.ui.reader

import android.graphics.Bitmap
import android.util.Log
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.AnimationVector2D
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.example.data.translation.TranslatedPageOverlay
import com.example.model.ComicType
import com.example.model.FullPageFitMode
import com.example.model.NormalizedRect
import com.example.model.PageAnalysisResult
import com.example.model.PageTurnAnimation
import com.example.model.PanelSwipeAction
import com.example.model.ReadingDirection
import com.example.model.ReadingMode
import com.example.model.ScanPreset
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

private const val TAG_FULL_PAGE_ZOOM = "PanelFlowFullPageZoom"
private const val FULL_PAGE_ZOOM_ANIM_MS = 250

internal fun pageCacheKey(comicId: String, pageIndex: Int): String = "$comicId#$pageIndex"

internal data class CameraPose(
    val scale: Float,
    val tx: Float,
    val ty: Float,
    val rotation: Float = 0f
)

internal data class MarginCropState(
    val pageCropRect: NormalizedRect,
    val leftSpreadCropRect: NormalizedRect,
    val rightSpreadCropRect: NormalizedRect
)

internal data class CornerFoldState(
    val single: Float,
    val left: Float,
    val right: Float
)

internal class ViewportPageInput(
    val bitmap: Bitmap,
    val comicId: String,
    val currentPage: Int,
    val pageCount: Int,
    val isLoading: Boolean,
    val prevPageBitmap: Bitmap?,
    val nextPageBitmap: Bitmap?,
    val analysis: PageAnalysisResult?,
    val sharpenedBitmap: Bitmap?,
    val isTwoPageSpreadActive: Boolean,
    val alwaysShowInPairs: Boolean,
    val activeSpread: SpreadSlot?,
    val spreadSecondaryBitmap: Bitmap?,
    val prevSpread: SpreadSlot?,
    val prevSpreadPrimaryBitmap: Bitmap?,
    val prevSpreadSecondaryBitmap: Bitmap?,
    val nextSpread: SpreadSlot?,
    val nextSpreadPrimaryBitmap: Bitmap?,
    val nextSpreadSecondaryBitmap: Bitmap?,
    val spreadPanelSteps: List<SpreadPanelStep>,
    val currentSpreadStepIndex: Int,
    val visiblePageTranslations: Map<Int, TranslatedPageOverlay>,
    val bookmarkedPages: Set<Int>
)

internal class ViewportDisplayConfig(
    val readingMode: ReadingMode,
    val comicType: ComicType,
    val currentStepIndex: Int,
    val showPanelGuides: Boolean,
    val dimOutsidePanel: Boolean,
    val autoRotateWidePanels: Boolean,
    val panelSwipeAction: PanelSwipeAction,
    val doubleTapZoomScale: Float,
    val pageTurnAnimation: PageTurnAnimation,
    val panelTransitionAnimated: Boolean,
    val eInkMode: Boolean,
    val scanPreset: ScanPreset,
    val scanContrast: Float,
    val isFullPagePeek: Boolean,
    val fullPageFitMode: FullPageFitMode,
    val accentColor: Color,
    val onAccentColor: Color,
    val secondaryAccentColor: Color,
    val useAutoPageBackground: Boolean,
    val autoMarginCrop: Boolean
)

internal class ViewportCallbacks(
    val pageTurnHandle: PageTurnHandle?,
    val pageZoomStates: Map<Int, ZoomState>?,
    val onPageZoomStateChange: ((Int, ZoomState) -> Unit)?,
    val onEnsurePageBitmapReady: (suspend (Int) -> Bitmap?)?,
    val onStepNext: () -> Unit,
    val onStepPrev: () -> Unit,
    val onSelectBubbleStep: (Int, Boolean) -> Unit,
    val onPageNext: () -> Unit,
    val onPagePrev: () -> Unit,
    val onViewportSizeChanged: (Int, Int) -> Unit,
    val onRequestHighRes: () -> Unit,
    val onToggleGuidedMode: () -> Unit,
    val onToggleHud: () -> Unit,
    val onUserActivity: () -> Unit,
    val onToggleBookmark: (Int) -> Unit
)

internal class ViewportLayoutMetrics(
    val boxW: Float,
    val boxH: Float,
    val showTwoPageSlots: Boolean,
    val isWideSpread: Boolean,
    val showFillerOnLeft: Boolean,
    val showFillerOnRight: Boolean,
    val isCenteredSoloPreDouble: Boolean,
    val isDualBitmapSpread: Boolean,
    val leftSpreadImage: ImageBitmap?,
    val rightSpreadImage: ImageBitmap?,
    val leftSpreadBitmap: Bitmap?,
    val rightSpreadBitmap: Bitmap?,
    val effectiveSingleCrop: NormalizedRect,
    val fittedW: Float,
    val fittedH: Float,
    val visibleFittedW: Float,
    val visibleFittedH: Float,
    val baseLeft: Float,
    val baseTop: Float,
    val defaultManualTx: Float,
    val defaultManualTy: Float,
    val isStepGuidedMode: Boolean,
    val useSpreadPanelSteps: Boolean,
    val activeSpreadStep: SpreadPanelStep?,
    val activePanelStep: com.example.model.PanelFocusStep?,
    val activeStepIsOverview: Boolean,
    val activeFocusRect: NormalizedRect,
    val singleSheetRect: Rect?,
    val leftSheetRect: Rect?,
    val rightSheetRect: Rect?
)

internal class ReaderViewportRuntimeState {
    val fallbackZoomStates = mutableStateMapOf<Int, ZoomState>()
    var lastFallbackZoomPage by mutableIntStateOf(-1)

    var fullPageZoomAnimJob by mutableStateOf<Job?>(null)
    var pendingDoubleTapZoom by mutableStateOf<Pair<Int, Offset>?>(null)
    var cacheReadyTick by mutableIntStateOf(0)

    var lastFitScrollPage: Int = Int.MIN_VALUE
    var lastFitScrollMode: FullPageFitMode? = null
    var fitScrollTx by mutableFloatStateOf(0f)
    var fitScrollTy by mutableFloatStateOf(0f)

    var panelExtraScale by mutableFloatStateOf(1f)
    var panelExtraTx by mutableFloatStateOf(0f)
    var panelExtraTy by mutableFloatStateOf(0f)
    var panelHasManualPan by mutableStateOf(false)

    val pageBitmapCache: LinkedHashMap<String, Bitmap> =
        object : LinkedHashMap<String, Bitmap>(16, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Bitmap>?): Boolean {
                return size > 12
            }
        }

    var curlActive by mutableStateOf(false)
    var curlIsSpreadMode by mutableStateOf(false)
    var curlTurningBitmap by mutableStateOf<Bitmap?>(null)
    var curlUnderneathBitmap by mutableStateOf<Bitmap?>(null)
    var curlTurningSpreadVisual by mutableStateOf<SpreadFlipVisual?>(null)
    var curlUnderneathSpreadVisual by mutableStateOf<SpreadFlipVisual?>(null)
    var curlMovingRightToLeft by mutableStateOf(true)
    var curlTurningOnLeftSide by mutableStateOf(true)
    var awaitingCommittedPage by mutableStateOf<Int?>(null)
    var isTurningPage by mutableStateOf(false)
    var activeTurnToken by mutableIntStateOf(0)
    var interactiveDragProgress by mutableStateOf<Float?>(null)
    var curlAnimationJob by mutableStateOf<Job?>(null)
    val pageTurnProgress: Animatable<Float, AnimationVector1D> = Animatable(1f)

    var eInkFlashPhase by mutableIntStateOf(0)
    var isInitialPageOrStep by mutableStateOf(true)

    var prevStepKey: String? = null

    fun clearPanelManualTransform() {
        panelExtraScale = 1f
        panelExtraTx = 0f
        panelExtraTy = 0f
        panelHasManualPan = false
    }

    fun resetCurlVisuals(clearInteractive: Boolean = false, clearAwaiting: Boolean = true) {
        if (clearAwaiting) awaitingCommittedPage = null
        if (clearInteractive) interactiveDragProgress = null
        curlAnimationJob?.cancel()
        curlAnimationJob = null
        curlActive = false
        curlIsSpreadMode = false
        curlTurningBitmap = null
        curlUnderneathBitmap = null
        curlTurningSpreadVisual = null
        curlUnderneathSpreadVisual = null
        isTurningPage = false
    }

    fun seedPageCache(page: ViewportPageInput, validSecondaryBitmap: Bitmap?) {
        if (!page.bitmap.isRecycled) {
            pageBitmapCache[pageCacheKey(page.comicId, page.currentPage)] = page.bitmap
        }
        page.prevPageBitmap?.takeIf { !it.isRecycled }?.let {
            if (page.currentPage > 0) pageBitmapCache[pageCacheKey(page.comicId, page.currentPage - 1)] = it
        }
        page.nextPageBitmap?.takeIf { !it.isRecycled }?.let {
            if (page.currentPage + 1 < page.pageCount) {
                pageBitmapCache[pageCacheKey(page.comicId, page.currentPage + 1)] = it
            }
        }
        page.activeSpread?.let { spread ->
            val secIdx = if (spread.primaryPageIndex == page.currentPage) {
                spread.secondaryPageIndex
            } else {
                spread.primaryPageIndex
            }
            if (secIdx != null && validSecondaryBitmap != null) {
                pageBitmapCache[pageCacheKey(page.comicId, secIdx)] = validSecondaryBitmap
            }
        }
        page.prevSpread?.let { spread ->
            page.prevSpreadPrimaryBitmap?.takeIf { !it.isRecycled }?.let {
                pageBitmapCache[pageCacheKey(page.comicId, spread.primaryPageIndex)] = it
            }
            spread.secondaryPageIndex?.let { secIdx ->
                page.prevSpreadSecondaryBitmap?.takeIf { !it.isRecycled }?.let {
                    pageBitmapCache[pageCacheKey(page.comicId, secIdx)] = it
                }
            }
        }
        page.nextSpread?.let { spread ->
            page.nextSpreadPrimaryBitmap?.takeIf { !it.isRecycled }?.let {
                pageBitmapCache[pageCacheKey(page.comicId, spread.primaryPageIndex)] = it
            }
            spread.secondaryPageIndex?.let { secIdx ->
                page.nextSpreadSecondaryBitmap?.takeIf { !it.isRecycled }?.let {
                    pageBitmapCache[pageCacheKey(page.comicId, secIdx)] = it
                }
            }
        }
    }
}

internal fun computeViewportLayout(
    page: ViewportPageInput,
    config: ViewportDisplayConfig,
    activeBitmap: Bitmap,
    imageBitmap: ImageBitmap,
    validSecondaryBitmap: Bitmap?,
    secondaryImageBitmap: ImageBitmap?,
    crops: MarginCropState,
    boxW: Float,
    boxH: Float,
    fitScrollTx: Float,
    fitScrollTy: Float,
    isNormalFullPageMode: Boolean
): ViewportLayoutMetrics {
    val bmpW = imageBitmap.width.toFloat().coerceAtLeast(1f)
    val bmpH = imageBitmap.height.toFloat().coerceAtLeast(1f)

    val currentBitmapIsWide = SpreadLayoutCalculator.isWideSpreadDimensions(page.bitmap.width, page.bitmap.height)
    val spreadSlot = page.activeSpread
    val showTwoPageSlots = page.isTwoPageSpreadActive && spreadSlot != null
    val isWideSpread = page.isTwoPageSpreadActive && (spreadSlot?.isWideSinglePage == true || currentBitmapIsWide)
    val applyPreDoublePairRule = showTwoPageSlots &&
        !isWideSpread &&
        config.readingMode == ReadingMode.FULL_PAGE &&
        spreadSlot?.isPrecedingWideDoublePage == true
    val showFillerOnLeft = applyPreDoublePairRule && page.alwaysShowInPairs && spreadSlot?.hasFillerOnLeft == true
    val showFillerOnRight = applyPreDoublePairRule && page.alwaysShowInPairs && spreadSlot?.hasFillerOnRight == true
    val isCenteredSoloPreDouble = applyPreDoublePairRule && !page.alwaysShowInPairs
    val isDualBitmapSpread = showTwoPageSlots && !isWideSpread && !isCenteredSoloPreDouble

    val leftSpreadImage = if (isDualBitmapSpread && spreadSlot != null) {
        when {
            spreadSlot.leftPageIndex == page.currentPage -> imageBitmap
            spreadSlot.leftPageIndex != null -> secondaryImageBitmap
            else -> null
        }
    } else null

    val rightSpreadImage = if (isDualBitmapSpread && spreadSlot != null) {
        when {
            spreadSlot.rightPageIndex == page.currentPage -> imageBitmap
            spreadSlot.rightPageIndex != null -> secondaryImageBitmap
            else -> null
        }
    } else null

    val leftSpreadBitmap = if (isDualBitmapSpread && spreadSlot != null) {
        when {
            spreadSlot.leftPageIndex == page.currentPage -> activeBitmap
            spreadSlot.leftPageIndex != null -> validSecondaryBitmap
            else -> null
        }
    } else null

    val rightSpreadBitmap = if (isDualBitmapSpread && spreadSlot != null) {
        when {
            spreadSlot.rightPageIndex == page.currentPage -> activeBitmap
            spreadSlot.rightPageIndex != null -> validSecondaryBitmap
            else -> null
        }
    } else null

    val effectiveSingleCrop = if (!isDualBitmapSpread && config.autoMarginCrop) {
        crops.pageCropRect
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
        min(boxW / framingW, boxH / framingH)
    } else if (isNormalFullPageMode) {
        when (config.fullPageFitMode) {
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

    val defaultManualTx = if (isNormalFullPageMode && config.fullPageFitMode == FullPageFitMode.FIT_HEIGHT && visibleFittedW > boxW) {
        val maxX = (visibleFittedW - boxW) * 0.5f
        if (config.comicType == ComicType.MANGA) -maxX else maxX
    } else {
        0f
    }
    val defaultManualTy = if (isNormalFullPageMode && config.fullPageFitMode == FullPageFitMode.FIT_WIDTH && visibleFittedH > boxH) {
        (visibleFittedH - boxH) * 0.5f
    } else {
        0f
    }

    val isStepGuidedMode = config.readingMode == ReadingMode.PANEL_BY_PANEL || config.readingMode == ReadingMode.BUBBLE_ZOOM
    val useSpreadPanelSteps = showTwoPageSlots && isStepGuidedMode && page.spreadPanelSteps.isNotEmpty()
    val activeSpreadStep = if (useSpreadPanelSteps) page.spreadPanelSteps.getOrNull(page.currentSpreadStepIndex) else null
    val activePanelStep = when (config.readingMode) {
        ReadingMode.PANEL_BY_PANEL -> page.analysis?.panelSteps?.getOrNull(config.currentStepIndex)
        ReadingMode.BUBBLE_ZOOM -> page.analysis?.bubbleSteps?.getOrNull(config.currentStepIndex)
        else -> null
    }
    val activeStepIsOverview = when (config.readingMode) {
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
        page.analysis == null -> NormalizedRect(0f, 0f, 1f, 1f)
        isStepGuidedMode -> activePanelStep?.bounds ?: NormalizedRect(0f, 0f, 1f, 1f)
        else -> NormalizedRect(0f, 0f, 1f, 1f)
    }

    val clipSingleMarginsInFullPage = !isDualBitmapSpread &&
        PageMarginCropDetector.isEffectivelyCropped(effectiveSingleCrop) &&
        (config.readingMode != ReadingMode.PANEL_BY_PANEL || activeStepIsOverview)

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
    } else null

    val applySpreadCropInFullPage = isDualBitmapSpread &&
        config.autoMarginCrop &&
        (!useSpreadPanelSteps || activeStepIsOverview)

    val leftSheetRect: Rect? = if (isDualBitmapSpread && leftSpreadImage != null) {
        computeSpreadSheetRect(
            image = leftSpreadImage,
            crop = if (applySpreadCropInFullPage) crops.leftSpreadCropRect else PageMarginCropDetector.FULL_PAGE_BOUNDS,
            baseLeft = baseLeft + fitScrollTx,
            baseTop = baseTop + fitScrollTy,
            fittedW = fittedW,
            fittedH = fittedH,
            isLeft = true
        )
    } else null

    val rightSheetRect: Rect? = if (isDualBitmapSpread && rightSpreadImage != null) {
        computeSpreadSheetRect(
            image = rightSpreadImage,
            crop = if (applySpreadCropInFullPage) crops.rightSpreadCropRect else PageMarginCropDetector.FULL_PAGE_BOUNDS,
            baseLeft = baseLeft + fitScrollTx,
            baseTop = baseTop + fitScrollTy,
            fittedW = fittedW,
            fittedH = fittedH,
            isLeft = false
        )
    } else null

    return ViewportLayoutMetrics(
        boxW = boxW,
        boxH = boxH,
        showTwoPageSlots = showTwoPageSlots,
        isWideSpread = isWideSpread,
        showFillerOnLeft = showFillerOnLeft,
        showFillerOnRight = showFillerOnRight,
        isCenteredSoloPreDouble = isCenteredSoloPreDouble,
        isDualBitmapSpread = isDualBitmapSpread,
        leftSpreadImage = leftSpreadImage,
        rightSpreadImage = rightSpreadImage,
        leftSpreadBitmap = leftSpreadBitmap,
        rightSpreadBitmap = rightSpreadBitmap,
        effectiveSingleCrop = effectiveSingleCrop,
        fittedW = fittedW,
        fittedH = fittedH,
        visibleFittedW = visibleFittedW,
        visibleFittedH = visibleFittedH,
        baseLeft = baseLeft,
        baseTop = baseTop,
        defaultManualTx = defaultManualTx,
        defaultManualTy = defaultManualTy,
        isStepGuidedMode = isStepGuidedMode,
        useSpreadPanelSteps = useSpreadPanelSteps,
        activeSpreadStep = activeSpreadStep,
        activePanelStep = activePanelStep,
        activeStepIsOverview = activeStepIsOverview,
        activeFocusRect = activeFocusRect,
        singleSheetRect = singleSheetRect,
        leftSheetRect = leftSheetRect,
        rightSheetRect = rightSheetRect
    )
}

private fun computeSpreadSheetRect(
    image: ImageBitmap,
    crop: NormalizedRect,
    baseLeft: Float,
    baseTop: Float,
    fittedW: Float,
    fittedH: Float,
    isLeft: Boolean
): Rect {
    val halfW = fittedW * 0.5f
    val spineX = baseLeft + halfW
    val srcX = (crop.left * image.width).roundToInt().coerceIn(0, (image.width - 1).coerceAtLeast(0))
    val srcY = (crop.top * image.height).roundToInt().coerceIn(0, (image.height - 1).coerceAtLeast(0))
    val srcW = (crop.width * image.width).roundToInt().coerceIn(1, (image.width - srcX).coerceAtLeast(1))
    val srcH = (crop.height * image.height).roundToInt().coerceIn(1, (image.height - srcY).coerceAtLeast(1))
    val scale = min(halfW / srcW.toFloat().coerceAtLeast(1f), fittedH / srcH.toFloat().coerceAtLeast(1f))
    val drawW = srcW * scale
    val drawH = srcH * scale
    val drawLeft = if (isLeft) spineX - drawW else spineX
    val drawTop = baseTop + (fittedH - drawH) * 0.5f
    return Rect(drawLeft, drawTop, drawLeft + drawW, drawTop + drawH)
}

internal fun computeBaseCameraPose(
    readingMode: ReadingMode,
    isNormalFullPageMode: Boolean,
    activeStepIsOverview: Boolean,
    activeFocusRect: NormalizedRect,
    autoRotateWidePanels: Boolean,
    layout: ViewportLayoutMetrics
): CameraPose {
    if (!isNormalFullPageMode && readingMode == ReadingMode.PANEL_BY_PANEL && !activeStepIsOverview) {
        val targetW = (activeFocusRect.width * layout.fittedW).coerceAtLeast(32f)
        val targetH = (activeFocusRect.height * layout.fittedH).coerceAtLeast(32f)
        val uprightZoom = min((layout.boxW * 0.92f) / targetW, (layout.boxH * 0.86f) / targetH).coerceIn(1f, 4.5f)
        val rotatedZoom = min((layout.boxH * 0.92f) / targetW, (layout.boxW * 0.88f) / targetH).coerceIn(1f, 4.5f)
        val shouldRotate = autoRotateWidePanels &&
            layout.boxH > layout.boxW * 1.05f &&
            targetW > targetH * 1.15f &&
            rotatedZoom > uprightZoom * 1.16f

        val stepZoom = if (shouldRotate) rotatedZoom else uprightZoom
        val rotation = if (shouldRotate) 90f else 0f

        val focusCenterX = layout.baseLeft + activeFocusRect.centerX * layout.fittedW
        val focusCenterY = layout.baseTop + activeFocusRect.centerY * layout.fittedH
        val dx = (layout.boxW * 0.5f - focusCenterX) * stepZoom
        val dy = (layout.boxH * 0.5f - focusCenterY) * stepZoom
        return CameraPose(stepZoom, dx, dy, rotation)
    }
    return CameraPose(1f, 0f, 0f, 0f)
}

internal fun computeTargetCameraPose(
    readingMode: ReadingMode,
    isNormalFullPageMode: Boolean,
    basePose: CameraPose,
    state: ReaderViewportRuntimeState
): CameraPose {
    return when {
        isNormalFullPageMode -> CameraPose(1f, 0f, 0f, 0f)
        readingMode == ReadingMode.PANEL_BY_PANEL -> {
            if (state.panelExtraScale > 1.03f || state.panelHasManualPan) {
                CameraPose(
                    scale = (basePose.scale * state.panelExtraScale).coerceIn(1f, 9.0f),
                    tx = state.panelExtraTx,
                    ty = state.panelExtraTy,
                    rotation = basePose.rotation
                )
            } else {
                basePose
            }
        }
        else -> CameraPose(1f, 0f, 0f, 0f)
    }
}

/**
 * Single remembered controller holding live viewport snapshots and interaction logic
 * (gestures, zoom, page turns, bookmark corner taps). Using plain object properties
 * replaces ~55 individual `rememberUpdatedState` locals inside `BoxWithConstraints`,
 * keeping Dalvik register counts low and ART bytecode verification clean.
 */
internal class ReaderViewportController(
    val state: ReaderViewportRuntimeState,
    val coroutineScope: CoroutineScope,
    var density: Density,
    var haptic: HapticFeedback
) {
    lateinit var page: ViewportPageInput
    lateinit var config: ViewportDisplayConfig
    lateinit var callbacks: ViewportCallbacks
    lateinit var layout: ViewportLayoutMetrics
    lateinit var activeBitmap: Bitmap
    var validSecondaryBitmap: Bitmap? = null
    lateinit var currentPageZoomState: ZoomState
    lateinit var persistFullPageZoomState: (Int, ZoomState) -> Unit
    lateinit var fullPageZoomScaleAnim: Animatable<Float, AnimationVector1D>
    lateinit var fullPageZoomOffsetAnim: Animatable<Offset, AnimationVector2D>
    var basePose: CameraPose = CameraPose(1f, 0f, 0f, 0f)
    var isPanelRotated: Boolean = false
    var isNormalFullPageMode: Boolean = true

    fun syncBase(
        page: ViewportPageInput,
        config: ViewportDisplayConfig,
        callbacks: ViewportCallbacks,
        activeBitmap: Bitmap,
        validSecondaryBitmap: Bitmap?,
        currentPageZoomState: ZoomState,
        persistFullPageZoomState: (Int, ZoomState) -> Unit,
        fullPageZoomScaleAnim: Animatable<Float, AnimationVector1D>,
        fullPageZoomOffsetAnim: Animatable<Offset, AnimationVector2D>,
        isNormalFullPageMode: Boolean,
        density: Density,
        haptic: HapticFeedback
    ) {
        this.page = page
        this.config = config
        this.callbacks = callbacks
        this.activeBitmap = activeBitmap
        this.validSecondaryBitmap = validSecondaryBitmap
        this.currentPageZoomState = currentPageZoomState
        this.persistFullPageZoomState = persistFullPageZoomState
        this.fullPageZoomScaleAnim = fullPageZoomScaleAnim
        this.fullPageZoomOffsetAnim = fullPageZoomOffsetAnim
        this.isNormalFullPageMode = isNormalFullPageMode
        this.density = density
        this.haptic = haptic
    }

    fun syncLayout(
        layout: ViewportLayoutMetrics,
        basePose: CameraPose
    ) {
        this.layout = layout
        this.basePose = basePose
        this.isPanelRotated = basePose.rotation > 45f
    }

    fun isLayoutReady(): Boolean = ::layout.isInitialized

    fun resolveCachedPageBitmap(pageIdx: Int): Bitmap? {
        state.pageBitmapCache[pageCacheKey(page.comicId, pageIdx)]?.takeIf { !it.isRecycled }?.let { return it }
        if (pageIdx == page.currentPage && !activeBitmap.isRecycled) return activeBitmap
        if (pageIdx == page.currentPage && !page.bitmap.isRecycled) return page.bitmap
        if (pageIdx == page.currentPage + 1) page.nextPageBitmap?.takeIf { !it.isRecycled }?.let { return it }
        if (pageIdx == page.currentPage - 1) page.prevPageBitmap?.takeIf { !it.isRecycled }?.let { return it }
        if (page.activeSpread?.secondaryPageIndex == pageIdx) validSecondaryBitmap?.takeIf { !it.isRecycled }?.let { return it }
        if (page.nextSpread?.primaryPageIndex == pageIdx) page.nextSpreadPrimaryBitmap?.takeIf { !it.isRecycled }?.let { return it }
        if (page.nextSpread?.secondaryPageIndex == pageIdx) page.nextSpreadSecondaryBitmap?.takeIf { !it.isRecycled }?.let { return it }
        if (page.prevSpread?.primaryPageIndex == pageIdx) page.prevSpreadPrimaryBitmap?.takeIf { !it.isRecycled }?.let { return it }
        if (page.prevSpread?.secondaryPageIndex == pageIdx) page.prevSpreadSecondaryBitmap?.takeIf { !it.isRecycled }?.let { return it }
        return null
    }

    private fun clampPanelOffset(
        tx: Float,
        ty: Float,
        scale: Float,
        isRotated: Boolean = false,
        anchorTx: Float = 0f,
        anchorTy: Float = 0f
    ): Pair<Float, Float> {
        val visibleW = if (isRotated) layout.boxH else layout.boxW
        val visibleH = if (isRotated) layout.boxW else layout.boxH
        val maxTx = max(abs(anchorTx), ((layout.fittedW * scale - visibleW) * 0.5f).coerceAtLeast(0f))
        val maxTy = max(abs(anchorTy), ((layout.fittedH * scale - visibleH) * 0.5f).coerceAtLeast(0f))
        return Pair(tx.coerceIn(-maxTx, maxTx), ty.coerceIn(-maxTy, maxTy))
    }

    private fun screenPointToPreRotation(p: Offset, rotated: Boolean): Offset {
        if (!rotated) return p
        val cx = layout.boxW * 0.5f
        val cy = layout.boxH * 0.5f
        return Offset(cx + (p.y - cy), cy - (p.x - cx))
    }

    private fun screenPanToPreRotation(pan: Offset, rotated: Boolean): Offset {
        return if (rotated) Offset(pan.y, -pan.x) else pan
    }

    fun runFullPageZoomToggle(tapOffset: Offset) {
        val pageSnapshot = page.currentPage
        val scaleAnim = fullPageZoomScaleAnim
        val offsetAnim = fullPageZoomOffsetAnim
        val curScale = if (config.eInkMode) currentPageZoomState.scale else scaleAnim.value
        val viewportSize = Size(layout.boxW, layout.boxH)
        val target = computeFullPageDoubleTapTarget(
            currentScale = curScale,
            selectedZoomLevel = config.doubleTapZoomScale,
            tapOffset = tapOffset,
            viewportSize = viewportSize
        )
        if (curScale <= 1.01f) {
            Log.d(
                TAG_FULL_PAGE_ZOOM,
                "toggleZoom page=$pageSnapshot currentScale=$curScale targetScale=${target.scale} tap=$tapOffset viewport=${viewportSize.width}x${viewportSize.height}"
            )
            if (target.scale <= 1.01f) return
        } else {
            Log.d(
                TAG_FULL_PAGE_ZOOM,
                "toggleZoom reset page=$pageSnapshot currentScale=$curScale targetScale=1.0 tap=$tapOffset"
            )
        }

        state.fullPageZoomAnimJob?.cancel()
        if (config.eInkMode) {
            persistFullPageZoomState(pageSnapshot, target)
            state.fullPageZoomAnimJob = coroutineScope.launch {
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
            state.fullPageZoomAnimJob = coroutineScope.launch {
                val scaleJob = launch { scaleAnim.animateTo(target.scale, tweenSpecFloat) }
                val offsetJob = launch { offsetAnim.animateTo(target.offset, tweenSpecOffset) }
                joinAll(scaleJob, offsetJob)
                persistFullPageZoomState(pageSnapshot, target)
            }
        }
    }

    fun toggleFullPageZoom(tapOffset: Offset) {
        val pageSnapshot = page.currentPage
        val cachedBmp = resolveCachedPageBitmap(pageSnapshot)
        if (cachedBmp == null || cachedBmp.isRecycled) {
            state.pendingDoubleTapZoom = pageSnapshot to tapOffset
            val loader = callbacks.onEnsurePageBitmapReady
            if (loader != null) {
                coroutineScope.launch {
                    val loaded = loader(pageSnapshot)
                    if (loaded != null && !loaded.isRecycled) {
                        state.pageBitmapCache[pageCacheKey(page.comicId, pageSnapshot)] = loaded
                        state.cacheReadyTick++
                    }
                }
            }
            return
        }
        runFullPageZoomToggle(tapOffset)
    }

    fun turnPage(rawDirection: Int, startProgress: Float, explicitCommit: (() -> Unit)?) {
        val direction = if (rawDirection >= 0) 1 else -1
        val isFromInteractiveDrag = startProgress > 0f

        if (explicitCommit == null && !isFromInteractiveDrag) {
            if (config.isFullPagePeek) {
                if (direction > 0) callbacks.onStepNext() else callbacks.onStepPrev()
                return
            }
            if (config.readingMode == ReadingMode.PANEL_BY_PANEL || config.readingMode == ReadingMode.BUBBLE_ZOOM) {
                if (page.isTwoPageSpreadActive && page.spreadPanelSteps.isNotEmpty()) {
                    if (direction > 0 && page.currentSpreadStepIndex + 1 < page.spreadPanelSteps.size) {
                        callbacks.onStepNext()
                        return
                    }
                    if (direction < 0 && page.currentSpreadStepIndex > 0) {
                        callbacks.onStepPrev()
                        return
                    }
                } else {
                    val totalSteps = when (config.readingMode) {
                        ReadingMode.BUBBLE_ZOOM -> page.analysis?.bubbleSteps?.size?.coerceAtLeast(1) ?: 1
                        else -> page.analysis?.panelSteps?.size?.coerceAtLeast(1) ?: 1
                    }
                    if (direction > 0 && config.currentStepIndex + 1 < totalSteps) {
                        callbacks.onStepNext()
                        return
                    }
                    if (direction < 0 && config.currentStepIndex > 0) {
                        callbacks.onStepPrev()
                        return
                    }
                }
            }
        }

        if (state.isTurningPage && !isFromInteractiveDrag) return

        val spreadMode = page.isTwoPageSpreadActive && page.activeSpread != null
        val targetSpread = if (spreadMode) {
            if (direction > 0) page.nextSpread else page.prevSpread
        } else null
        val targetPage = if (spreadMode) {
            targetSpread?.primaryPageIndex
        } else {
            (page.currentPage + direction).takeIf { it in 0 until page.pageCount }
        }

        if (targetPage == null) {
            if (direction > 0) {
                explicitCommit?.invoke() ?: callbacks.onStepNext()
            }
            return
        }

        val commit: () -> Unit = explicitCommit ?: {
            if (direction > 0) callbacks.onStepNext() else callbacks.onStepPrev()
        }

        val instantTurn = config.eInkMode || config.pageTurnAnimation == PageTurnAnimation.NONE
        val curBmp = page.bitmap
        val curSpread = page.activeSpread
        val curSecBmp = validSecondaryBitmap
        val curReadingMode = config.readingMode
        val curAlwaysShowInPairs = page.alwaysShowInPairs
        val curComicType = config.comicType
        val curPageSnapshot = page.currentPage
        val myToken = ++state.activeTurnToken

        state.isTurningPage = true
        state.curlAnimationJob?.cancel()
        state.curlAnimationJob = coroutineScope.launch {
            try {
                val loader = callbacks.onEnsurePageBitmapReady
                if (spreadMode && targetSpread != null) {
                    var destPri = resolveCachedPageBitmap(targetSpread.primaryPageIndex)
                    if (destPri == null && loader != null) {
                        destPri = loader(targetSpread.primaryPageIndex)?.takeIf { !it.isRecycled }
                        if (destPri != null) {
                            state.pageBitmapCache[pageCacheKey(page.comicId, targetSpread.primaryPageIndex)] = destPri
                        }
                    }
                    val secIdx = targetSpread.secondaryPageIndex
                    var destSec = secIdx?.let { resolveCachedPageBitmap(it) }
                    if (destSec == null && secIdx != null && loader != null) {
                        destSec = loader(secIdx)?.takeIf { !it.isRecycled }
                        if (destSec != null) {
                            state.pageBitmapCache[pageCacheKey(page.comicId, secIdx)] = destSec
                        }
                    }

                    if (instantTurn) {
                        state.interactiveDragProgress = null
                        state.curlActive = false
                        state.curlIsSpreadMode = false
                        state.awaitingCommittedPage = null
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

                    state.curlIsSpreadMode = true
                    state.curlMovingRightToLeft = movingRtoL
                    state.curlTurningOnLeftSide = turningOnLeft
                    if (advancing) {
                        state.curlTurningSpreadVisual = curVisual
                        state.curlUnderneathSpreadVisual = destVisual
                    } else {
                        state.curlTurningSpreadVisual = destVisual
                        state.curlUnderneathSpreadVisual = curVisual
                    }
                    state.curlTurningBitmap = null
                    state.curlUnderneathBitmap = null
                } else {
                    var destBmp = resolveCachedPageBitmap(targetPage)
                    if (destBmp == null && loader != null) {
                        destBmp = loader(targetPage)?.takeIf { !it.isRecycled }
                        if (destBmp != null) {
                            state.pageBitmapCache[pageCacheKey(page.comicId, targetPage)] = destBmp
                        }
                    }

                    if (instantTurn) {
                        state.interactiveDragProgress = null
                        state.curlActive = false
                        state.curlIsSpreadMode = false
                        state.awaitingCommittedPage = null
                        commit()
                        return@launch
                    }

                    val advancing = direction > 0
                    val movingRtoL = if (curComicType == ComicType.MANGA) !advancing else advancing
                    val turningOnLeft = (curComicType.readingDirection != ReadingDirection.RIGHT_TO_LEFT)

                    state.curlIsSpreadMode = false
                    state.curlMovingRightToLeft = movingRtoL
                    state.curlTurningOnLeftSide = turningOnLeft
                    state.curlTurningSpreadVisual = null
                    state.curlUnderneathSpreadVisual = null
                    if (advancing) {
                        state.curlTurningBitmap = curBmp
                        state.curlUnderneathBitmap = destBmp
                    } else {
                        state.curlTurningBitmap = destBmp
                        state.curlUnderneathBitmap = curBmp
                    }
                }

                val clampedStart = startProgress.coerceIn(0f, 0.99f)
                val remainingMs = ((1f - clampedStart) * 320f).roundToInt().coerceIn(85, 320)
                state.pageTurnProgress.snapTo(clampedStart)
                state.interactiveDragProgress = null
                state.curlActive = true
                state.pageTurnProgress.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(durationMillis = remainingMs, easing = FastOutSlowInEasing)
                )

                state.awaitingCommittedPage = targetPage
                commit()

                delay(64L)
                if (state.activeTurnToken == myToken && state.awaitingCommittedPage == targetPage) {
                    state.awaitingCommittedPage = null
                    state.curlActive = false
                    state.curlIsSpreadMode = false
                    state.curlTurningBitmap = null
                    state.curlUnderneathBitmap = null
                    state.curlTurningSpreadVisual = null
                    state.curlUnderneathSpreadVisual = null
                }
            } finally {
                if (state.activeTurnToken == myToken) {
                    state.isTurningPage = false
                }
            }
        }
    }

    fun handleFullPageSingleTap(offset: Offset) {
        val curScale = if (config.eInkMode) currentPageZoomState.scale else fullPageZoomScaleAnim.value
        val curOffset = if (config.eInkMode) currentPageZoomState.offset else fullPageZoomOffsetAnim.value

        if (config.readingMode == ReadingMode.FULL_PAGE) {
            val mappedPoint = mapViewportTapToCanvasSpace(
                tapOffset = offset,
                viewportWidth = layout.boxW,
                viewportHeight = layout.boxH,
                scale = curScale,
                offset = curOffset
            )
            val cornerHitSizePx = with(density) { 56.dp.toPx() }
            if (layout.isDualBitmapSpread) {
                val leftIdx = page.activeSpread?.leftPageIndex
                val rightIdx = page.activeSpread?.rightPageIndex
                val lRect = layout.leftSheetRect
                val rRect = layout.rightSheetRect
                if (leftIdx != null && lRect != null &&
                    hitTestCornerFold(mappedPoint, lRect, FoldCorner.TOP_LEFT, cornerHitSizePx)
                ) {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    callbacks.onUserActivity()
                    callbacks.onToggleBookmark(leftIdx)
                    return
                }
                if (rightIdx != null && rRect != null &&
                    hitTestCornerFold(mappedPoint, rRect, FoldCorner.TOP_RIGHT, cornerHitSizePx)
                ) {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    callbacks.onUserActivity()
                    callbacks.onToggleBookmark(rightIdx)
                    return
                }
            } else {
                val sRect = layout.singleSheetRect
                if (sRect != null && hitTestCornerFold(mappedPoint, sRect, FoldCorner.TOP_RIGHT, cornerHitSizePx)) {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    callbacks.onUserActivity()
                    callbacks.onToggleBookmark(page.currentPage)
                    return
                }
            }
        }
        if (curScale > 1.01f) {
            callbacks.onToggleHud()
        } else {
            val axisFrac = offset.x / layout.boxW
            val curComicType = config.comicType
            when {
                axisFrac < 0.28f -> {
                    val dir = if (curComicType.readingDirection == ReadingDirection.RIGHT_TO_LEFT) 1 else -1
                    turnPage(dir, 0f, null)
                }
                axisFrac > 0.72f -> {
                    val dir = if (curComicType.readingDirection == ReadingDirection.RIGHT_TO_LEFT) -1 else 1
                    turnPage(dir, 0f, null)
                }
                else -> callbacks.onToggleHud()
            }
        }
    }

    suspend fun handlePanelTapGestures(scope: PointerInputScope) {
        val doubleTapMaxDistancePx = with(density) { 56.dp.toPx() }
        scope.detectReaderTapGestures(
            doubleTapMaxDistancePx = doubleTapMaxDistancePx,
            shouldDetectLongPress = { true },
            shouldAwaitDoubleTap = { _ ->
                val isPanelMode = config.readingMode == ReadingMode.PANEL_BY_PANEL && !config.isFullPagePeek
                val isBubbleMode = config.readingMode == ReadingMode.BUBBLE_ZOOM && !config.isFullPagePeek
                isPanelMode || isBubbleMode
            },
            onDoubleTap = { tapOffset -> handlePanelOrBubbleDoubleTap(tapOffset) },
            onTap = { offset -> handlePanelOrBubbleSingleTap(offset) },
            onLongPress = { _ ->
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                callbacks.onToggleGuidedMode()
            }
        )
    }

    private fun handlePanelOrBubbleDoubleTap(tapOffset: Offset) {
        val curMode = config.readingMode
        val curBasePose = basePose
        val curRotated = isPanelRotated
        if (curMode == ReadingMode.PANEL_BY_PANEL) {
            if (state.panelExtraScale > 1.03f || state.panelHasManualPan) {
                state.clearPanelManualTransform()
            } else {
                val preTap = screenPointToPreRotation(tapOffset, curRotated)
                val desiredExtra = config.doubleTapZoomScale.coerceIn(1.5f, 3.0f)
                val newTotalScale = (curBasePose.scale * desiredExtra).coerceIn(1f, 9.0f)
                val actualExtra = (newTotalScale / curBasePose.scale).coerceAtLeast(1f)
                val startTx = if (state.panelHasManualPan) state.panelExtraTx else curBasePose.tx
                val startTy = if (state.panelHasManualPan) state.panelExtraTy else curBasePose.ty
                val anchorTx = startTx * actualExtra
                val anchorTy = startTy * actualExtra
                val rawTx = anchorTx + (layout.boxW * 0.5f - preTap.x) * (actualExtra - 1f)
                val rawTy = anchorTy + (layout.boxH * 0.5f - preTap.y) * (actualExtra - 1f)
                val (cx, cy) = clampPanelOffset(
                    rawTx,
                    rawTy,
                    newTotalScale,
                    isRotated = curRotated,
                    anchorTx = anchorTx,
                    anchorTy = anchorTy
                )
                state.panelExtraScale = actualExtra
                state.panelExtraTx = cx
                state.panelExtraTy = cy
            }
        } else if (curMode == ReadingMode.BUBBLE_ZOOM && !config.isFullPagePeek) {
            val useSpread = layout.useSpreadPanelSteps
            if (!layout.activeStepIsOverview) {
                callbacks.onSelectBubbleStep(0, useSpread)
            } else {
                val normX = (tapOffset.x - layout.baseLeft) / layout.fittedW.coerceAtLeast(1f)
                val normY = (tapOffset.y - layout.baseTop) / layout.fittedH.coerceAtLeast(1f)
                if (normX in -0.02f..1.02f && normY in -0.02f..1.02f) {
                    val candidates = if (useSpread) {
                        page.spreadPanelSteps.mapIndexedNotNull { idx, step ->
                            if (step.isFullPageOverview) null else idx to step.spreadBounds
                        }
                    } else {
                        page.analysis?.bubbleSteps.orEmpty().mapIndexedNotNull { idx, step ->
                            if (step.isFullPageOverview) null else idx to step.bounds
                        }
                    }
                    val hitStepIdx = findBubbleStepIndexAtNormalizedPoint(
                        normX = normX,
                        normY = normY,
                        steps = candidates
                    )
                    if (hitStepIdx != null) {
                        callbacks.onSelectBubbleStep(hitStepIdx, useSpread)
                    }
                }
            }
        }
    }

    private fun handlePanelOrBubbleSingleTap(offset: Offset) {
        val curMode = config.readingMode
        val curPeek = config.isFullPagePeek
        val curComicType = config.comicType
        val curRotated = isPanelRotated

        val isPanelMode = curMode != ReadingMode.FULL_PAGE && !curPeek
        val isPanelZoomed = isPanelMode && (state.panelExtraScale > 1.03f || state.panelHasManualPan)

        val axisFrac = if (curRotated) offset.y / layout.boxH else offset.x / layout.boxW
        val isLateral = (offset.x < layout.boxW * 0.28f || offset.x > layout.boxW * 0.72f) ||
            (curRotated && (offset.y < layout.boxH * 0.28f || offset.y > layout.boxH * 0.72f))

        if (isPanelZoomed) {
            if (isLateral) {
                state.clearPanelManualTransform()
            } else {
                callbacks.onToggleHud()
            }
            return
        }

        when {
            axisFrac < 0.28f -> {
                val dir = if (curComicType.readingDirection == ReadingDirection.RIGHT_TO_LEFT) 1 else -1
                turnPage(dir, 0f, null)
            }
            axisFrac > 0.72f -> {
                val dir = if (curComicType.readingDirection == ReadingDirection.RIGHT_TO_LEFT) -1 else 1
                turnPage(dir, 0f, null)
            }
            else -> callbacks.onToggleHud()
        }
    }

    suspend fun handleFullPagePointerEvents(scope: PointerInputScope) {
        scope.awaitPointerEventScope {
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
                var workingScale = if (config.eInkMode) currentPageZoomState.scale else fullPageZoomScaleAnim.value
                var workingOffset = if (config.eInkMode) currentPageZoomState.offset else fullPageZoomOffsetAnim.value

                while (event.changes.any { it.pressed }) {
                    event = awaitPointerEvent(PointerEventPass.Initial)
                    val pressedCount = event.changes.count { it.pressed }
                    if (pressedCount == 0) {
                        if (pastSlop) event.changes.forEach { it.consume() }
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
                        val curBoxW = layout.boxW
                        val curBoxH = layout.boxH
                        val curFittedW = layout.visibleFittedW
                        val curFittedH = layout.visibleFittedH
                        val maxScrollXAt1 = ((curFittedW - curBoxW) * 0.5f).coerceAtLeast(0f)
                        val maxScrollYAt1 = ((curFittedH - curBoxH) * 0.5f).coerceAtLeast(0f)

                        if (!interactiveTurnActive && (pressedCount > 1 || abs(zoomChange - 1f) > 0.01f || workingScale > 1.01f)) {
                            state.fullPageZoomAnimJob?.cancel()
                            val nextScale = (workingScale * zoomChange).coerceIn(1f, 4.5f)
                            val nextOffset = if (nextScale > 1.01f) {
                                val ratio = nextScale / workingScale.coerceAtLeast(1f)
                                val zoomedX = if (abs(ratio - 1f) > 0.002f && centroid.isSpecified()) {
                                    workingOffset.x * ratio + (curBoxW * 0.5f - centroid.x) * (ratio - 1f)
                                } else workingOffset.x
                                val zoomedY = if (abs(ratio - 1f) > 0.002f && centroid.isSpecified()) {
                                    workingOffset.y * ratio + (curBoxH * 0.5f - centroid.y) * (ratio - 1f)
                                } else workingOffset.y
                                clampFullPageZoomOffset(
                                    offset = Offset(zoomedX + panChange.x, zoomedY + panChange.y),
                                    scale = nextScale,
                                    viewportSize = Size(curBoxW, curBoxH),
                                    contentWidth = curFittedW,
                                    contentHeight = curFittedH
                                )
                            } else Offset.Zero
                            workingScale = if (nextScale > 1.01f) nextScale else 1f
                            workingOffset = nextOffset
                            val snapScale = workingScale
                            val snapOffset = workingOffset
                            if (config.eInkMode) {
                                persistFullPageZoomState(page.currentPage, ZoomState(snapScale, snapOffset))
                            }
                            val targetScaleAnim = fullPageZoomScaleAnim
                            val targetOffsetAnim = fullPageZoomOffsetAnim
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
                                ((panChange.x > 0f && state.fitScrollTx < maxScrollXAt1 - 1f) ||
                                    (panChange.x < 0f && state.fitScrollTx > -maxScrollXAt1 + 1f))

                            if (canScrollVertically || canScrollHorizontally) {
                                state.fitScrollTx = (state.fitScrollTx + if (maxScrollXAt1 > 2f) panChange.x else 0f)
                                    .coerceIn(-maxScrollXAt1, maxScrollXAt1)
                                state.fitScrollTy = (state.fitScrollTy + if (maxScrollYAt1 > 2f) panChange.y else 0f)
                                    .coerceIn(-maxScrollYAt1, maxScrollYAt1)
                                didZoomOrPan = true
                                event.changes.forEach { it.consume() }
                            } else {
                                swipeX += panChange.x
                                if (abs(panChange.x) > 0.5f) lastPanX = panChange.x
                                if (!config.eInkMode && config.pageTurnAnimation != PageTurnAnimation.NONE && workingScale <= 1.01f) {
                                    val updated = updateInteractiveSwipeCurl(
                                        swipeX = swipeX,
                                        curFittedW = curFittedW,
                                        curBoxW = curBoxW,
                                        wasActive = interactiveTurnActive
                                    )
                                    interactiveTurnActive = updated.active
                                    if (updated.active) {
                                        interactiveDelta = updated.delta
                                        interactiveRightToLeft = updated.movingRtoL
                                        interactiveProgress = updated.progress
                                    }
                                }
                                event.changes.forEach { it.consume() }
                            }
                        }
                    }
                }

                if (didZoomOrPan) {
                    persistFullPageZoomState(page.currentPage, ZoomState(workingScale, workingOffset))
                } else if (interactiveTurnActive) {
                    val sameDirFlick = (interactiveRightToLeft && lastPanX < -8f) ||
                        (!interactiveRightToLeft && lastPanX > 8f)
                    val shouldCommit = interactiveProgress >= 0.28f ||
                        (interactiveProgress >= 0.10f && sameDirFlick)
                    if (shouldCommit) {
                        turnPage(interactiveDelta, interactiveProgress, null)
                    } else {
                        val returnMs = (interactiveProgress * 260f).roundToInt().coerceIn(90, 240)
                        state.curlAnimationJob?.cancel()
                        state.curlAnimationJob = coroutineScope.launch {
                            state.pageTurnProgress.snapTo(interactiveProgress)
                            state.interactiveDragProgress = null
                            state.pageTurnProgress.animateTo(
                                targetValue = 0f,
                                animationSpec = tween(durationMillis = returnMs, easing = FastOutSlowInEasing)
                            )
                            state.curlActive = false
                            state.curlIsSpreadMode = false
                            state.curlTurningBitmap = null
                            state.curlUnderneathBitmap = null
                            state.curlTurningSpreadVisual = null
                            state.curlUnderneathSpreadVisual = null
                        }
                    }
                } else if (pastSlop && workingScale <= 1.01f && abs(swipeX) > 85f) {
                    val dir = if (swipeX > 0f) {
                        if (config.comicType.readingDirection == ReadingDirection.RIGHT_TO_LEFT) 1 else -1
                    } else {
                        if (config.comicType.readingDirection == ReadingDirection.RIGHT_TO_LEFT) -1 else 1
                    }
                    turnPage(dir, 0f, null)
                }
            }
        }
    }

    private data class InteractiveSwipeResult(
        val active: Boolean,
        val delta: Int = 0,
        val movingRtoL: Boolean = true,
        val progress: Float = 0f
    )

    private fun updateInteractiveSwipeCurl(
        swipeX: Float,
        curFittedW: Float,
        curBoxW: Float,
        wasActive: Boolean
    ): InteractiveSwipeResult {
        val movingRtoL = swipeX < 0f
        val requestedDelta = if (movingRtoL) {
            if (config.comicType.readingDirection == ReadingDirection.RIGHT_TO_LEFT) -1 else 1
        } else {
            if (config.comicType.readingDirection == ReadingDirection.RIGHT_TO_LEFT) 1 else -1
        }
        val spreadMode = page.isTwoPageSpreadActive && page.activeSpread != null
        val targetSpread = if (spreadMode) {
            if (requestedDelta > 0) page.nextSpread else page.prevSpread
        } else null
        val canTurn = if (spreadMode) {
            targetSpread != null
        } else {
            (requestedDelta > 0 && page.currentPage + 1 < page.pageCount) ||
                (requestedDelta < 0 && page.currentPage > 0)
        }
        if (canTurn && abs(swipeX) > 2f) {
            val pageSwipeSpan = (min(curFittedW, curBoxW) * 0.82f).coerceAtLeast(140f)
            val progress = (abs(swipeX) / pageSwipeSpan).coerceIn(0f, 0.99f)
            val curBmp = page.bitmap
            val targetSingleIdx = page.currentPage + requestedDelta
            val targetBmp = resolveCachedPageBitmap(targetSingleIdx)
            val turningOnLeft = (config.comicType.readingDirection != ReadingDirection.RIGHT_TO_LEFT)

            state.curlAnimationJob?.cancel()
            state.curlAnimationJob = null
            state.curlIsSpreadMode = spreadMode
            state.curlMovingRightToLeft = movingRtoL
            state.curlTurningOnLeftSide = turningOnLeft
            if (spreadMode) {
                val curSpreadVisual = buildActiveSpreadCurlVisual(
                    isTwoPageSpreadActive = true,
                    activeSpread = page.activeSpread,
                    currentPage = page.currentPage,
                    primaryBitmap = curBmp,
                    secondaryBitmap = validSecondaryBitmap,
                    alwaysShowInPairs = page.alwaysShowInPairs,
                    readingMode = config.readingMode
                )
                val targetSpreadVisual = buildAdjacentSpreadCurlVisual(
                    spread = targetSpread,
                    primaryBitmap = targetSpread?.primaryPageIndex?.let { resolveCachedPageBitmap(it) },
                    secondaryBitmap = targetSpread?.secondaryPageIndex?.let { resolveCachedPageBitmap(it) },
                    alwaysShowInPairs = page.alwaysShowInPairs,
                    readingMode = config.readingMode
                )
                if (requestedDelta > 0) {
                    state.curlTurningSpreadVisual = curSpreadVisual
                    state.curlUnderneathSpreadVisual = targetSpreadVisual
                } else {
                    state.curlTurningSpreadVisual = targetSpreadVisual
                    state.curlUnderneathSpreadVisual = curSpreadVisual
                }
            } else {
                state.curlTurningSpreadVisual = null
                state.curlUnderneathSpreadVisual = null
                if (requestedDelta > 0) {
                    state.curlTurningBitmap = curBmp
                    state.curlUnderneathBitmap = targetBmp
                } else {
                    state.curlTurningBitmap = targetBmp
                    state.curlUnderneathBitmap = curBmp
                }
            }
            state.interactiveDragProgress = progress
            state.curlActive = true
            return InteractiveSwipeResult(true, requestedDelta, movingRtoL, progress)
        } else if (wasActive) {
            state.interactiveDragProgress = null
            state.curlActive = false
            state.curlIsSpreadMode = false
            state.curlTurningSpreadVisual = null
            state.curlUnderneathSpreadVisual = null
        }
        return InteractiveSwipeResult(false)
    }

    suspend fun handlePanelPointerEvents(scope: PointerInputScope) {
        scope.awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false)
            var swipeAxis = 0f
            var totalPan = Offset.Zero
            var totalZoom = 1f
            var didZoomOrPan = false
            var pastSlop = false
            val slop = viewConfiguration.touchSlop

            do {
                val curBasePose = basePose
                val curRotated = isPanelRotated
                val curDragToPan = (config.panelSwipeAction == PanelSwipeAction.DRAG_TO_PAN)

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
                    val allowPanelZoom = config.readingMode == ReadingMode.PANEL_BY_PANEL
                    if (allowPanelZoom && (pointerCount > 1 || abs(zoomChange - 1f) > 0.01f || state.panelExtraScale > 1.03f || curDragToPan)) {
                        val prevTotal = curBasePose.scale * state.panelExtraScale
                        val prevTx = if (state.panelExtraScale > 1.03f || state.panelHasManualPan) state.panelExtraTx else curBasePose.tx
                        val prevTy = if (state.panelExtraScale > 1.03f || state.panelHasManualPan) state.panelExtraTy else curBasePose.ty

                        val nextExtra = (state.panelExtraScale * zoomChange).coerceIn(1f, 3.5f)
                        val nextTotal = (curBasePose.scale * nextExtra).coerceIn(1f, 9.0f)
                        val clampedExtra = (nextTotal / curBasePose.scale).coerceAtLeast(1f)

                        if (clampedExtra > 1.03f || curDragToPan || state.panelHasManualPan) {
                            val ratio = nextTotal / prevTotal
                            val preCentroid = if (centroid.isSpecified()) {
                                screenPointToPreRotation(centroid, curRotated)
                            } else Offset.Unspecified
                            val zoomedTx = if (abs(ratio - 1f) > 0.002f && preCentroid.isSpecified()) {
                                prevTx * ratio + (layout.boxW * 0.5f - preCentroid.x) * (ratio - 1f)
                            } else prevTx
                            val zoomedTy = if (abs(ratio - 1f) > 0.002f && preCentroid.isSpecified()) {
                                prevTy * ratio + (layout.boxH * 0.5f - preCentroid.y) * (ratio - 1f)
                            } else prevTy
                            val prePan = screenPanToPreRotation(panChange, curRotated)
                            val (cx, cy) = clampPanelOffset(
                                zoomedTx + prePan.x,
                                zoomedTy + prePan.y,
                                nextTotal,
                                isRotated = curRotated,
                                anchorTx = curBasePose.tx * clampedExtra,
                                anchorTy = curBasePose.ty * clampedExtra
                            )
                            state.panelExtraScale = clampedExtra
                            state.panelExtraTx = cx
                            state.panelExtraTy = cy
                            if (clampedExtra <= 1.03f && curDragToPan) {
                                state.panelHasManualPan = true
                            }
                        } else {
                            state.clearPanelManualTransform()
                        }
                        didZoomOrPan = true
                        event.changes.forEach { it.consume() }
                    } else if (panChange != Offset.Zero) {
                        swipeAxis += if (curRotated) panChange.y else panChange.x
                        event.changes.forEach { it.consume() }
                    }
                }
            } while (event.changes.any { it.pressed })

            val releasedSwipeAction = config.panelSwipeAction
            if (!didZoomOrPan && releasedSwipeAction != PanelSwipeAction.DRAG_TO_PAN && state.panelExtraScale <= 1.03f && abs(swipeAxis) > 80f) {
                val moveForward = if (swipeAxis > 0f) {
                    config.comicType.readingDirection == ReadingDirection.RIGHT_TO_LEFT
                } else {
                    config.comicType.readingDirection != ReadingDirection.RIGHT_TO_LEFT
                }
                when (releasedSwipeAction) {
                    PanelSwipeAction.CHANGE_PAGE -> {
                        val dir = if (moveForward) 1 else -1
                        turnPage(dir, 0f) {
                            if (moveForward) callbacks.onPageNext() else callbacks.onPagePrev()
                        }
                    }
                    PanelSwipeAction.CHANGE_PANEL -> {
                        val dir = if (moveForward) 1 else -1
                        turnPage(dir, 0f, null)
                    }
                    PanelSwipeAction.DRAG_TO_PAN -> Unit
                }
            }
        }
    }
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
