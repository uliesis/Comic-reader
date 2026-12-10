package com.example.ui.reader

import android.graphics.Bitmap
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.delay
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.ComicType
import com.example.model.NormalizedRect
import com.example.model.PageAnalysisResult
import com.example.model.PageTurnAnimation
import com.example.model.ReadingDirection
import com.example.model.ReadingMode
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

private data class CameraPose(
    val scale: Float,
    val tx: Float,
    val ty: Float,
    val rotation: Float = 0f
)

@Composable
fun ReaderViewport(
    bitmap: Bitmap,
    currentPage: Int,
    pageCount: Int = 1,
    prevPageBitmap: Bitmap? = null,
    nextPageBitmap: Bitmap? = null,
    analysis: PageAnalysisResult?,
    readingMode: ReadingMode,
    comicType: ComicType,
    currentStepIndex: Int,
    showPanelGuides: Boolean,
    dimOutsidePanel: Boolean,
    autoRotateWidePanels: Boolean,
    panelDragToPan: Boolean,
    doubleTapZoomScale: Float = 2.5f,
    pageTurnAnimation: PageTurnAnimation = PageTurnAnimation.BOOK_FLIP,
    panelTransitionAnimated: Boolean = true,
    eInkMode: Boolean = false,
    isFullPagePeek: Boolean,
    isBubbleDismissed: Boolean,
    accentColor: Color,
    onAccentColor: Color,
    secondaryAccentColor: Color,
    onSecondaryAccentColor: Color,
    onStepNext: () -> Unit,
    onStepPrev: () -> Unit,
    onSelectStep: (Int) -> Unit,
    onDismissBubble: () -> Unit,
    onToggleGuidedMode: () -> Unit,
    onToggleHud: () -> Unit,
    onViewportSizeChanged: (Float, Float) -> Unit = { _, _ -> },
    modifier: Modifier = Modifier
) {
    val imageBitmap = remember(bitmap) { bitmap.asImageBitmap() }
    val textMeasurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    val coroutineScope = rememberCoroutineScope()

    var swipeAccumulator by remember { mutableFloatStateOf(0f) }

    // Manual zoom/pan state for Normal (Full Page) mode or Full Page peek
    var manualScale by remember { mutableFloatStateOf(1f) }
    var manualTx by remember { mutableFloatStateOf(0f) }
    var manualTy by remember { mutableFloatStateOf(0f) }

    // Extra double-tap / pinch / drag-pan state inside Panel-by-Panel mode
    var panelExtraScale by remember { mutableFloatStateOf(1f) }
    var panelExtraTx by remember { mutableFloatStateOf(0f) }
    var panelExtraTy by remember { mutableFloatStateOf(0f) }
    var panelHasManualPan by remember { mutableStateOf(false) }

    // Book page-turn curl state (shared by interactive finger drag & automatic/panel page turns)
    var lastSettledPage by remember { mutableIntStateOf(currentPage) }
    var lastSettledBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var curlActive by remember { mutableStateOf(false) }
    var curlTurningBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var curlUnderneathBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var curlMovingRightToLeft by remember { mutableStateOf(true) }
    var curlTurningOnLeftSide by remember { mutableStateOf(true) }
    var curlAllowLiveViewportUnderneath by remember { mutableStateOf(true) }
    var curlGrabYFraction by remember { mutableFloatStateOf(0.74f) }
    var pendingCommitTargetPage by remember { mutableStateOf<Int?>(null) }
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

    LaunchedEffect(bitmap, pageTurnAnimation, eInkMode) {
        val previousBmp = lastSettledBitmap
        val previousPage = lastSettledPage
        lastSettledBitmap = bitmap
        lastSettledPage = currentPage

        if (pendingCommitTargetPage == currentPage) {
            // Finger-drag turn already committed and animating toward 1f; reveal live viewport bitmap seamlessly
            pendingCommitTargetPage = null
            curlAllowLiveViewportUnderneath = true
            if (curlTurningBitmap == null) {
                curlTurningBitmap = bitmap
            }
            return@LaunchedEffect
        }
        pendingCommitTargetPage = null
        interactiveDragProgress = null

        if (!eInkMode &&
            previousBmp != null &&
            previousBmp !== bitmap &&
            !previousBmp.isRecycled &&
            previousPage != currentPage &&
            pageTurnAnimation == PageTurnAnimation.BOOK_FLIP
        ) {
            curlAnimationJob?.cancel()
            curlAnimationJob = null
            val advancing = currentPage > previousPage
            val movingRtoL = if (comicType == ComicType.MANGA) !advancing else advancing
            val turningOnLeft = (comicType == ComicType.COMIC)
            curlMovingRightToLeft = movingRtoL
            curlTurningOnLeftSide = turningOnLeft
            curlAllowLiveViewportUnderneath = true
            curlGrabYFraction = 0.74f
            if (advancing) {
                // Turning the old page away to uncover the newly loaded page underneath
                curlTurningBitmap = previousBmp
                curlUnderneathBitmap = null
            } else {
                // Unfolding the newly loaded previous page over the old page
                curlTurningBitmap = bitmap
                curlUnderneathBitmap = previousBmp
            }
            curlActive = true
            pageTurnProgress.snapTo(0f)
            pageTurnProgress.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 480, easing = FastOutSlowInEasing)
            )
            curlActive = false
            curlTurningBitmap = null
            curlUnderneathBitmap = null
        } else {
            curlAnimationJob?.cancel()
            curlAnimationJob = null
            curlActive = false
            curlTurningBitmap = null
            curlUnderneathBitmap = null
            curlAllowLiveViewportUnderneath = true
            pageTurnProgress.snapTo(1f)
        }
    }

    LaunchedEffect(bitmap, readingMode, isFullPagePeek) {
        manualScale = 1f
        manualTx = 0f
        manualTy = 0f
    }

    LaunchedEffect(bitmap, readingMode, currentStepIndex, isFullPagePeek) {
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
            onViewportSizeChanged(boxW, boxH)
        }

        val bmpW = imageBitmap.width.toFloat().coerceAtLeast(1f)
        val bmpH = imageBitmap.height.toFloat().coerceAtLeast(1f)

        val baseScale = min(boxW / bmpW, boxH / bmpH)
        val fittedW = bmpW * baseScale
        val fittedH = bmpH * baseScale
        val baseLeft = (boxW - fittedW) * 0.5f
        val baseTop = (boxH - fittedH) * 0.5f

        val activePanelStep = if (readingMode == ReadingMode.PANEL_BY_PANEL) {
            analysis?.panelSteps?.getOrNull(currentStepIndex)
        } else {
            null
        }
        val activePanelIsOverview = activePanelStep?.isFullPageOverview == true
        val activePanelBubbleRect = activePanelStep?.bubbleBounds

        val activeBubbleStep = if (readingMode == ReadingMode.BUBBLE_ZOOM && !isFullPagePeek) {
            analysis?.bubbleSteps?.getOrNull(currentStepIndex)
        } else {
            null
        }
        val activeBubbleIsOverview = activeBubbleStep?.isFullPageOverview == true

        val activePanelRect: NormalizedRect = when {
            isNormalFullPageMode || analysis == null -> NormalizedRect(0f, 0f, 1f, 1f)
            readingMode == ReadingMode.PANEL_BY_PANEL -> {
                activePanelStep?.bounds ?: NormalizedRect(0f, 0f, 1f, 1f)
            }
            else -> {
                activeBubbleStep?.panelBounds ?: NormalizedRect(0f, 0f, 1f, 1f)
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

        // Base Panel-by-Panel framing (panel overview or small-speech-bubble zoom sub-step)
        val basePose = remember(
            readingMode,
            isNormalFullPageMode,
            activePanelIsOverview,
            activePanelRect,
            activePanelBubbleRect,
            autoRotateWidePanels,
            boxW,
            boxH,
            fittedW,
            fittedH,
            baseLeft,
            baseTop
        ) {
            if (!isNormalFullPageMode && readingMode == ReadingMode.PANEL_BY_PANEL && !activePanelIsOverview) {
                val panelW = (activePanelRect.width * fittedW).coerceAtLeast(40f)
                val panelH = (activePanelRect.height * fittedH).coerceAtLeast(40f)
                val uprightZoom = min((boxW * 0.92f) / panelW, (boxH * 0.86f) / panelH).coerceIn(1f, 4.5f)
                val rotatedZoom = min((boxH * 0.92f) / panelW, (boxW * 0.88f) / panelH).coerceIn(1f, 4.5f)
                val shouldRotate = autoRotateWidePanels &&
                    boxH > boxW * 1.05f &&
                    panelW > panelH * 1.15f &&
                    rotatedZoom > uprightZoom * 1.16f

                val panelZoom = if (shouldRotate) rotatedZoom else uprightZoom
                val rotation = if (shouldRotate) 90f else 0f

                if (activePanelBubbleRect != null) {
                    val bubbleW = (activePanelBubbleRect.width * fittedW).coerceAtLeast(24f)
                    val bubbleH = (activePanelBubbleRect.height * fittedH).coerceAtLeast(24f)
                    val targetBubbleZoom = if (shouldRotate) {
                        min((boxH * 0.84f) / bubbleW, (boxW * 0.72f) / bubbleH).coerceIn(panelZoom, 7.5f)
                    } else {
                        min((boxW * 0.84f) / bubbleW, (boxH * 0.72f) / bubbleH).coerceIn(panelZoom, 7.5f)
                    }
                    val bubbleCenterX = baseLeft + activePanelBubbleRect.centerX * fittedW
                    val bubbleCenterY = baseTop + activePanelBubbleRect.centerY * fittedH
                    val rawDx = (boxW * 0.5f - bubbleCenterX) * targetBubbleZoom
                    val rawDy = (boxH * 0.5f - bubbleCenterY) * targetBubbleZoom
                    val (clampedDx, clampedDy) = clampOffset(
                        rawDx,
                        rawDy,
                        targetBubbleZoom,
                        isRotated = shouldRotate
                    )
                    CameraPose(targetBubbleZoom, clampedDx, clampedDy, rotation)
                } else {
                    val panelCenterX = baseLeft + activePanelRect.centerX * fittedW
                    val panelCenterY = baseTop + activePanelRect.centerY * fittedH
                    val dx = (boxW * 0.5f - panelCenterX) * panelZoom
                    val dy = (boxH * 0.5f - panelCenterY) * panelZoom
                    CameraPose(panelZoom, dx, dy, rotation)
                }
            } else {
                CameraPose(1f, 0f, 0f, 0f)
            }
        }
        val isPanelRotated = basePose.rotation > 45f

        // Final target camera transform
        val targetPose = remember(
            readingMode,
            isNormalFullPageMode,
            manualScale,
            manualTx,
            manualTy,
            basePose,
            panelExtraScale,
            panelExtraTx,
            panelExtraTy,
            panelHasManualPan
        ) {
            when {
                isNormalFullPageMode -> CameraPose(manualScale, manualTx, manualTy, 0f)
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

        val useInstantPanelSnap = eInkMode || (!panelTransitionAnimated &&
            !isNormalFullPageMode &&
            readingMode == ReadingMode.PANEL_BY_PANEL &&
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

        val latestBitmap by rememberUpdatedState(bitmap)
        val latestCurrentPage by rememberUpdatedState(currentPage)
        val latestPageCount by rememberUpdatedState(pageCount)
        val latestPrevPageBitmap by rememberUpdatedState(prevPageBitmap)
        val latestNextPageBitmap by rememberUpdatedState(nextPageBitmap)
        val latestPageTurnAnimation by rememberUpdatedState(pageTurnAnimation)
        val latestReadingMode by rememberUpdatedState(readingMode)
        val latestIsNormalFullPageMode by rememberUpdatedState(isNormalFullPageMode)
        val latestIsFullPagePeek by rememberUpdatedState(isFullPagePeek)
        val latestComicType by rememberUpdatedState(comicType)
        val latestAnalysis by rememberUpdatedState(analysis)
        val latestCurrentStepIndex by rememberUpdatedState(currentStepIndex)
        val latestActivePanelIsOverview by rememberUpdatedState(activePanelIsOverview)
        val latestActiveBubbleStep by rememberUpdatedState(activeBubbleStep)
        val latestIsBubbleDismissed by rememberUpdatedState(isBubbleDismissed)
        val latestBasePose by rememberUpdatedState(basePose)
        val latestIsPanelRotated by rememberUpdatedState(isPanelRotated)
        val latestPanelDragToPan by rememberUpdatedState(panelDragToPan)
        val latestDoubleTapZoomScale by rememberUpdatedState(doubleTapZoomScale)
        val latestOnStepNext by rememberUpdatedState(onStepNext)
        val latestOnStepPrev by rememberUpdatedState(onStepPrev)
        val latestOnSelectStep by rememberUpdatedState(onSelectStep)
        val latestOnDismissBubble by rememberUpdatedState(onDismissBubble)
        val latestOnToggleGuidedMode by rememberUpdatedState(onToggleGuidedMode)
        val latestOnToggleHud by rememberUpdatedState(onToggleHud)

        val tapModifier = Modifier
            .fillMaxSize()
            .pointerInput(boxW, boxH, fittedW, fittedH, baseLeft, baseTop) {
                val doubleTapMaxDistancePx = with(density) { 56.dp.toPx() }
                detectReaderTapGestures(
                    doubleTapMaxDistancePx = doubleTapMaxDistancePx,
                    shouldDetectLongPress = { true },
                    shouldAwaitDoubleTap = { _ ->
                        val isZoomed = (latestIsNormalFullPageMode && manualScale > 1.08f) ||
                            (latestReadingMode == ReadingMode.PANEL_BY_PANEL && !latestIsFullPagePeek && panelExtraScale > 1.05f)
                        isZoomed ||
                            latestIsNormalFullPageMode ||
                            (latestReadingMode == ReadingMode.PANEL_BY_PANEL && !latestIsFullPagePeek)
                    },
                    onDoubleTap = { tapOffset ->
                        val curMode = latestReadingMode
                        val curNormal = latestIsNormalFullPageMode
                        val curBasePose = latestBasePose
                        val curRotated = latestIsPanelRotated
                        val curOverview = latestActivePanelIsOverview
                        when {
                            curNormal -> {
                                if (manualScale > 1.08f) {
                                    manualScale = 1f
                                    manualTx = 0f
                                    manualTy = 0f
                                } else {
                                    val newScale = latestDoubleTapZoomScale.coerceIn(1.5f, 3.0f)
                                    val rawTx = (boxW * 0.5f - tapOffset.x) * (newScale - 1f)
                                    val rawTy = (boxH * 0.5f - tapOffset.y) * (newScale - 1f)
                                    val (cx, cy) = clampOffset(rawTx, rawTy, newScale)
                                    manualScale = newScale
                                    manualTx = cx
                                    manualTy = cy
                                }
                            }
                            curMode == ReadingMode.PANEL_BY_PANEL -> {
                                if (panelExtraScale > 1.05f) {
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
                            }
                        }
                    },
                    onTap = { offset ->
                        val curMode = latestReadingMode
                        val curNormal = latestIsNormalFullPageMode
                        val curPeek = latestIsFullPagePeek
                        val curComicType = latestComicType
                        val curAnalysis = latestAnalysis
                        val curStepIdx = latestCurrentStepIndex
                        val curBubbleStep = latestActiveBubbleStep
                        val curDismissed = latestIsBubbleDismissed
                        val curRotated = latestIsPanelRotated

                        if (curNormal && manualScale > 1.08f) {
                            latestOnToggleHud()
                            return@detectReaderTapGestures
                        }
                        if (curMode == ReadingMode.PANEL_BY_PANEL && !curPeek && panelExtraScale > 1.05f) {
                            latestOnToggleHud()
                            return@detectReaderTapGestures
                        }

                        if (curMode == ReadingMode.BUBBLE_ZOOM && !curPeek) {
                            val fracX = offset.x / boxW
                            val isMiddleTap = fracX in 0.28f..0.72f
                            val hasVisibleBubblePopout = curBubbleStep != null &&
                                !curBubbleStep.isFullPageOverview &&
                                !curDismissed

                            if (isMiddleTap) {
                                if (hasVisibleBubblePopout) {
                                    latestOnDismissBubble()
                                    return@detectReaderTapGestures
                                }

                                if (curAnalysis != null) {
                                    val normX = (offset.x - baseLeft) / fittedW
                                    val normY = (offset.y - baseTop) / fittedH
                                    val hitIdx = curAnalysis.bubbleSteps.indexOfFirst { step ->
                                        !step.isFullPageOverview &&
                                            step.bubbleBounds.padded(0.02f, 0.02f).contains(normX, normY)
                                    }
                                    if (hitIdx >= 0 && (curDismissed || hitIdx != curStepIdx)) {
                                        latestOnSelectStep(hitIdx)
                                        return@detectReaderTapGestures
                                    }
                                }
                            }
                        }

                        val axisFrac = if (curRotated) offset.y / boxH else offset.x / boxW
                        when {
                            axisFrac < 0.28f -> {
                                if (curComicType.readingDirection == ReadingDirection.RIGHT_TO_LEFT) {
                                    latestOnStepNext()
                                } else {
                                    latestOnStepPrev()
                                }
                            }
                            axisFrac > 0.72f -> {
                                if (curComicType.readingDirection == ReadingDirection.RIGHT_TO_LEFT) {
                                    latestOnStepPrev()
                                } else {
                                    latestOnStepNext()
                                }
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

        val gestureModifier = when {
            isNormalFullPageMode -> {
                tapModifier.pointerInput(isNormalFullPageMode, boxW, boxH, fittedW, fittedH) {
                    awaitEachGesture {
                        val firstDown = awaitFirstDown(requireUnconsumed = false)
                        val downY = firstDown.position.y
                        var latestPointerY = downY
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
                        val slop = viewConfiguration.touchSlop

                        do {
                            val event = awaitPointerEvent()
                            event.changes.firstOrNull { it.pressed }?.let { activeChange ->
                                latestPointerY = activeChange.position.y
                            }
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
                                if (!interactiveTurnActive && (pointerCount > 1 || abs(zoomChange - 1f) > 0.01f || manualScale > 1.03f)) {
                                    val nextScale = (manualScale * zoomChange).coerceIn(1f, 4.5f)
                                    if (nextScale > 1.03f) {
                                        val ratio = nextScale / manualScale
                                        val zoomedTx = if (abs(ratio - 1f) > 0.002f && centroid.isSpecified()) {
                                            manualTx * ratio + (boxW * 0.5f - centroid.x) * (ratio - 1f)
                                        } else {
                                            manualTx
                                        }
                                        val zoomedTy = if (abs(ratio - 1f) > 0.002f && centroid.isSpecified()) {
                                            manualTy * ratio + (boxH * 0.5f - centroid.y) * (ratio - 1f)
                                        } else {
                                            manualTy
                                        }
                                        val (cx, cy) = clampOffset(
                                            zoomedTx + panChange.x,
                                            zoomedTy + panChange.y,
                                            nextScale
                                        )
                                        manualScale = nextScale
                                        manualTx = cx
                                        manualTy = cy
                                    } else {
                                        manualScale = 1f
                                        manualTx = 0f
                                        manualTy = 0f
                                    }
                                    didZoomOrPan = true
                                    event.changes.forEach { it.consume() }
                                } else if (panChange != Offset.Zero) {
                                    swipeX += panChange.x
                                    if (abs(panChange.x) > 0.5f) {
                                        lastPanX = panChange.x
                                    }
                                    if (!eInkMode && latestPageTurnAnimation == PageTurnAnimation.BOOK_FLIP && manualScale <= 1.03f) {
                                        val movingRtoL = swipeX < 0f
                                        val requestedDelta = if (movingRtoL) {
                                            if (latestComicType.readingDirection == ReadingDirection.RIGHT_TO_LEFT) -1 else 1
                                        } else {
                                            if (latestComicType.readingDirection == ReadingDirection.RIGHT_TO_LEFT) 1 else -1
                                        }
                                        val canTurn = (requestedDelta > 0 && latestCurrentPage + 1 < latestPageCount) ||
                                            (requestedDelta < 0 && latestCurrentPage > 0)
                                        if (canTurn && abs(swipeX) > 2f) {
                                            interactiveTurnActive = true
                                            interactiveDelta = requestedDelta
                                            interactiveRightToLeft = movingRtoL
                                            val pageSwipeSpan = (fittedW * 0.82f).coerceAtLeast(140f)
                                            interactiveProgress = (abs(swipeX) / pageSwipeSpan).coerceIn(0f, 0.99f)

                                            val grabYNorm = ((latestPointerY - baseTop) / fittedH.coerceAtLeast(1f))
                                                .coerceIn(0.06f, 0.94f)
                                            curlGrabYFraction = grabYNorm

                                            val curBmp = latestBitmap
                                            val targetBmp = if (requestedDelta > 0) latestNextPageBitmap else latestPrevPageBitmap
                                            val turningOnLeft = (latestComicType == ComicType.COMIC)

                                            curlAnimationJob?.cancel()
                                            curlAnimationJob = null
                                            curlMovingRightToLeft = movingRtoL
                                            curlTurningOnLeftSide = turningOnLeft
                                            if (requestedDelta > 0) {
                                                // Advancing: current page is the turning leaf uncovering target page underneath
                                                curlTurningBitmap = curBmp
                                                curlUnderneathBitmap = targetBmp
                                                curlAllowLiveViewportUnderneath = false
                                            } else {
                                                // Going back: previous page unfolds over current page underneath
                                                curlTurningBitmap = targetBmp
                                                curlUnderneathBitmap = curBmp
                                                curlAllowLiveViewportUnderneath = true
                                            }
                                            interactiveDragProgress = interactiveProgress
                                            curlActive = true
                                        } else if (interactiveTurnActive) {
                                            interactiveTurnActive = false
                                            interactiveDragProgress = null
                                            curlActive = false
                                            curlAllowLiveViewportUnderneath = true
                                        }
                                    }
                                    event.changes.forEach { it.consume() }
                                }
                            }
                        } while (event.changes.any { it.pressed })

                        if (interactiveTurnActive) {
                            val sameDirFlick = (interactiveRightToLeft && lastPanX < -8f) ||
                                (!interactiveRightToLeft && lastPanX > 8f)
                            val shouldCommit = interactiveProgress >= 0.28f ||
                                (interactiveProgress >= 0.10f && sameDirFlick)
                            if (shouldCommit) {
                                val targetPage = (latestCurrentPage + interactiveDelta)
                                    .coerceIn(0, (latestPageCount - 1).coerceAtLeast(0))
                                pendingCommitTargetPage = targetPage
                                if (interactiveDelta > 0) latestOnStepNext() else latestOnStepPrev()
                                val remainingMs = ((1f - interactiveProgress) * 320f).roundToInt().coerceIn(85, 320)
                                curlAnimationJob?.cancel()
                                curlAnimationJob = coroutineScope.launch {
                                    pageTurnProgress.snapTo(interactiveProgress)
                                    interactiveDragProgress = null
                                    pageTurnProgress.animateTo(
                                        targetValue = 1f,
                                        animationSpec = tween(durationMillis = remainingMs, easing = FastOutSlowInEasing)
                                    )
                                    curlActive = false
                                    curlTurningBitmap = null
                                    curlUnderneathBitmap = null
                                    curlAllowLiveViewportUnderneath = true
                                }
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
                                    curlTurningBitmap = null
                                    curlUnderneathBitmap = null
                                    curlAllowLiveViewportUnderneath = true
                                }
                            }
                        } else if (!didZoomOrPan && manualScale <= 1.03f && abs(swipeX) > 85f) {
                            if (swipeX > 0f) {
                                if (latestComicType.readingDirection == ReadingDirection.RIGHT_TO_LEFT) latestOnStepNext() else latestOnStepPrev()
                            } else {
                                if (latestComicType.readingDirection == ReadingDirection.RIGHT_TO_LEFT) latestOnStepPrev() else latestOnStepNext()
                            }
                        }
                    }
                }
            }

            readingMode == ReadingMode.BUBBLE_ZOOM -> {
                tapModifier.pointerInput(readingMode) {
                    detectDragGestures(
                        onDragStart = { _ ->
                            swipeAccumulator = 0f
                        },
                        onDragEnd = {
                            val threshold = 85f
                            if (swipeAccumulator > threshold) {
                                if (latestComicType.readingDirection == ReadingDirection.RIGHT_TO_LEFT) latestOnStepNext() else latestOnStepPrev()
                            } else if (swipeAccumulator < -threshold) {
                                if (latestComicType.readingDirection == ReadingDirection.RIGHT_TO_LEFT) latestOnStepPrev() else latestOnStepNext()
                            }
                            swipeAccumulator = 0f
                        },
                        onDragCancel = {
                            swipeAccumulator = 0f
                        },
                        onDrag = { _, dragAmount ->
                            swipeAccumulator += dragAmount.x
                        }
                    )
                }
            }

            else -> {
                // Panel-by-Panel: stable keys so pointerInput never resets mid-tap during panel switches
                tapModifier.pointerInput(readingMode, boxW, boxH, fittedW, fittedH) {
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
                            val curDragToPan = latestPanelDragToPan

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
                                if (pointerCount > 1 || abs(zoomChange - 1f) > 0.01f || panelExtraScale > 1.03f || curDragToPan) {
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

                        if (!didZoomOrPan && !latestPanelDragToPan && panelExtraScale <= 1.03f && abs(swipeAxis) > 80f) {
                            if (swipeAxis > 0f) {
                                if (latestComicType.readingDirection == ReadingDirection.RIGHT_TO_LEFT) latestOnStepNext() else latestOnStepPrev()
                            } else {
                                if (latestComicType.readingDirection == ReadingDirection.RIGHT_TO_LEFT) latestOnStepPrev() else latestOnStepNext()
                            }
                        }
                    }
                }
            }
        }

        Box(modifier = gestureModifier) {
            // Draw directly in 1:1 screen-pixel coordinates so Panel-by-Panel & Zoom NEVER stretch a pre-downscaled texture
            Canvas(modifier = Modifier.fillMaxSize()) {
                val centerX = boxW * 0.5f
                val centerY = boxH * 0.5f
                val dstLeft = centerX + (baseLeft - centerX) * animScale + animTx
                val dstTop = centerY + (baseTop - centerY) * animScale + animTy
                val dstW = fittedW * animScale
                val dstH = fittedH * animScale

                withTransform({
                    if (abs(animRotation) > 0.05f) {
                        rotate(degrees = animRotation, pivot = Offset(centerX, centerY))
                    }
                }) {
                    drawImage(
                        image = imageBitmap,
                        srcOffset = IntOffset.Zero,
                        srcSize = IntSize(imageBitmap.width, imageBitmap.height),
                        dstOffset = IntOffset(dstLeft.roundToInt(), dstTop.roundToInt()),
                        dstSize = IntSize(dstW.roundToInt().coerceAtLeast(1), dstH.roundToInt().coerceAtLeast(1)),
                        filterQuality = FilterQuality.High
                    )

                    // Theater Scrim outside active focus using ClipOp.Difference (never erases image pixels!)
                    val shouldDim = dimOutsidePanel &&
                        !isNormalFullPageMode &&
                        analysis != null &&
                        !(readingMode == ReadingMode.PANEL_BY_PANEL && activePanelIsOverview) &&
                        !(readingMode == ReadingMode.BUBBLE_ZOOM && (activeBubbleIsOverview || isBubbleDismissed))

                    if (shouldDim) {
                        val cutout = if (readingMode == ReadingMode.PANEL_BY_PANEL) {
                            val bub = activePanelBubbleRect
                            if (bub != null) {
                                NormalizedRect(
                                    left = min(activePanelRect.left, bub.left),
                                    top = min(activePanelRect.top, bub.top),
                                    right = max(activePanelRect.right, bub.right),
                                    bottom = max(activePanelRect.bottom, bub.bottom)
                                )
                            } else {
                                activePanelRect
                            }
                        } else {
                            activeBubbleStep?.panelBounds ?: activePanelRect
                        }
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
                                color = Color.Black.copy(alpha = if (readingMode == ReadingMode.PANEL_BY_PANEL) 0.72f else 0.48f),
                                topLeft = Offset(dstLeft, dstTop),
                                size = Size(dstW, dstH)
                            )
                        }
                        if (readingMode != ReadingMode.PANEL_BY_PANEL) {
                            drawRoundRect(
                                color = accentColor.copy(alpha = 0.85f),
                                topLeft = Offset(cutLeft, cutTop),
                                size = Size(cutW, cutH),
                                cornerRadius = CornerRadius(12f, 12f),
                                style = Stroke(width = 2.5.dp.toPx())
                            )
                        }
                    }

                // Subtle speech-bubble outlines in Bubble Zoom
                if (readingMode == ReadingMode.BUBBLE_ZOOM && !isFullPagePeek && analysis != null) {
                    analysis.bubbleSteps.forEachIndexed { idx, step ->
                        if (step.isFullPageOverview) return@forEachIndexed
                        val bLeft = dstLeft + step.bubbleBounds.left * dstW
                        val bTop = dstTop + step.bubbleBounds.top * dstH
                        val bW = step.bubbleBounds.width * dstW
                        val bH = step.bubbleBounds.height * dstH
                        val isActive = idx == currentStepIndex
                        drawRoundRect(
                            color = if (isActive) secondaryAccentColor else Color.White.copy(alpha = 0.35f),
                            topLeft = Offset(bLeft, bTop),
                            size = Size(bW, bH),
                            cornerRadius = CornerRadius(12f, 12f),
                            style = Stroke(width = if (isActive) 3.5f else 1.5f)
                        )
                    }
                }

                // Optional numbered panel/bubble sequence overlay
                if (showPanelGuides && analysis != null) {
                    val activePanelIndex = activePanelStep?.panelIndex
                    analysis.panels.forEach { panel ->
                        val pLeft = dstLeft + panel.bounds.left * dstW
                        val pTop = dstTop + panel.bounds.top * dstH
                        val pW = panel.bounds.width * dstW
                        val pH = panel.bounds.height * dstH
                        val isCurrentPanel = readingMode == ReadingMode.PANEL_BY_PANEL && panel.index == activePanelIndex

                        drawRect(
                            color = if (isCurrentPanel) accentColor else secondaryAccentColor.copy(alpha = 0.82f),
                            topLeft = Offset(pLeft, pTop),
                            size = Size(pW, pH),
                            style = Stroke(width = if (isCurrentPanel) 3.dp.toPx() else 1.5.dp.toPx())
                        )

                        val badgeLabel = "${panel.index + 1}"
                        val badgeLayout = textMeasurer.measure(
                            text = badgeLabel,
                            style = TextStyle(
                                color = if (isCurrentPanel) onAccentColor else Color.White,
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
                            color = if (isCurrentPanel) accentColor else Color(0xCC16181D),
                            topLeft = Offset(badgeX, badgeY),
                            size = Size(badgeW, badgeH),
                            cornerRadius = CornerRadius(8.dp.toPx(), 8.dp.toPx())
                        )
                        drawText(
                            textLayoutResult = badgeLayout,
                            topLeft = Offset(badgeX + pad, badgeY + pad * 0.45f)
                        )
                    }

                    if (readingMode == ReadingMode.BUBBLE_ZOOM) {
                        analysis.bubbleSteps.forEach { step ->
                            if (step.isFullPageOverview) return@forEach
                            val bLeft = dstLeft + step.bubbleBounds.left * dstW
                            val bTop = dstTop + step.bubbleBounds.top * dstH
                            val badgeText = "B${step.bubbleNumber ?: (step.globalIndex + 1)}"
                            val layout = textMeasurer.measure(
                                text = badgeText,
                                style = TextStyle(
                                    color = onSecondaryAccentColor,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            )
                            val bw = layout.size.width + 12f
                            val bh = layout.size.height + 6f
                            drawRoundRect(
                                color = secondaryAccentColor,
                                topLeft = Offset(bLeft, (bTop - bh).coerceAtLeast(dstTop)),
                                size = Size(bw, bh),
                                cornerRadius = CornerRadius(6f, 6f)
                            )
                            drawText(
                                textLayoutResult = layout,
                                topLeft = Offset(bLeft + 6f, (bTop - bh).coerceAtLeast(dstTop) + 3f)
                            )
                        }
                    }
                }
                }
            }

            // Bubble Zoom Pop-Out Magnified Lens (only on actual bubbles, not full-page overview or dismissed)
            if (readingMode == ReadingMode.BUBBLE_ZOOM &&
                activeBubbleStep != null &&
                !activeBubbleStep.isFullPageOverview &&
                !isFullPagePeek &&
                !isBubbleDismissed
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val b = activeBubbleStep.bubbleBounds
                    val srcL = (b.left * bmpW).roundToInt().coerceIn(0, imageBitmap.width - 2)
                    val srcT = (b.top * bmpH).roundToInt().coerceIn(0, imageBitmap.height - 2)
                    val srcR = (b.right * bmpW).roundToInt().coerceIn(srcL + 2, imageBitmap.width)
                    val srcB = (b.bottom * bmpH).roundToInt().coerceIn(srcT + 2, imageBitmap.height)
                    val srcW = (srcR - srcL).coerceAtLeast(2)
                    val srcH = (srcB - srcT).coerceAtLeast(2)

                    val pageBubbleW = b.width * fittedW
                    val pageBubbleCenterX = baseLeft + b.centerX * fittedW
                    val pageBubbleCenterY = baseTop + b.centerY * fittedH

                    val maxPopW = boxW * 0.86f
                    val maxPopH = boxH * 0.52f
                    val targetPopScale = if (activeBubbleStep.isFallbackZone) 1.55f else 2.45f
                    val minPopW = min(maxPopW, 210.dp.toPx())
                    val desiredW = (pageBubbleW * targetPopScale).coerceAtLeast(minPopW).coerceAtMost(maxPopW)
                    val aspect = srcH.toFloat() / srcW.toFloat()
                    var popW = desiredW
                    var popH = popW * aspect
                    if (popH > maxPopH) {
                        popH = maxPopH
                        popW = (popH / aspect).coerceAtMost(maxPopW)
                    }

                    val margin = 14.dp.toPx()
                    val topClearance = 80.dp.toPx()
                    val bottomClearance = 100.dp.toPx()
                    val popLeft = (pageBubbleCenterX - popW * 0.5f)
                        .coerceIn(margin, (boxW - popW - margin).coerceAtLeast(margin))
                    val popTop = (pageBubbleCenterY - popH * 0.5f)
                        .coerceIn(topClearance, (boxH - popH - bottomClearance).coerceAtLeast(topClearance))

                    drawRoundRect(
                        color = Color.Black.copy(alpha = 0.65f),
                        topLeft = Offset(popLeft + 4f, popTop + 8f),
                        size = Size(popW, popH),
                        cornerRadius = CornerRadius(24f, 24f)
                    )

                    val clip = Path().apply {
                        addRoundRect(
                            androidx.compose.ui.geometry.RoundRect(
                                rect = Rect(popLeft, popTop, popLeft + popW, popTop + popH),
                                cornerRadius = CornerRadius(24f, 24f)
                            )
                        )
                    }
                    clipPath(clip) {
                        drawRect(
                            color = Color.White,
                            topLeft = Offset(popLeft, popTop),
                            size = Size(popW, popH)
                        )
                        drawImage(
                            image = imageBitmap,
                            srcOffset = IntOffset(srcL, srcT),
                            srcSize = IntSize(srcW, srcH),
                            dstOffset = IntOffset(popLeft.roundToInt(), popTop.roundToInt()),
                            dstSize = IntSize(popW.roundToInt(), popH.roundToInt()),
                            filterQuality = FilterQuality.High
                        )
                    }

                    drawRoundRect(
                        color = if (activeBubbleStep.isFallbackZone) secondaryAccentColor else accentColor,
                        topLeft = Offset(popLeft, popTop),
                        size = Size(popW, popH),
                        cornerRadius = CornerRadius(24f, 24f),
                        style = Stroke(width = 4.dp.toPx())
                    )
                }
            }

            // Rich 3D Physical Book Page Curl / Flip overlay (interactive finger-drag & panel/button page turns)
            val flipP = interactiveDragProgress ?: pageTurnProgress.value
            if (curlActive && flipP < 0.999f) {
                val turningBmp = curlTurningBitmap
                val underneathBmp = curlUnderneathBitmap
                val turningImage = remember(turningBmp) {
                    if (turningBmp != null && !turningBmp.isRecycled) turningBmp.asImageBitmap() else null
                }
                val underneathImage = remember(underneathBmp) {
                    if (underneathBmp != null && !underneathBmp.isRecycled) underneathBmp.asImageBitmap() else null
                }

                Canvas(modifier = Modifier.fillMaxSize()) {
                    // Bounds strictly matching the actual comic page image on screen (never curling black screen bars)
                    val refImage = turningImage ?: underneathImage ?: imageBitmap
                    val refW = refImage.width.toFloat().coerceAtLeast(1f)
                    val refH = refImage.height.toFloat().coerceAtLeast(1f)
                    val refScale = min(boxW / refW, boxH / refH)
                    val pageW = (refW * refScale).coerceAtLeast(1f)
                    val pageH = (refH * refScale).coerceAtLeast(1f)
                    val pageLeft = (boxW - pageW) * 0.5f
                    val pageTop = (boxH - pageH) * 0.5f
                    val pageRight = pageLeft + pageW
                    val pageBottom = pageTop + pageH

                    val p = flipP.coerceIn(0f, 1f)
                    val curlStrength = sin(p * PI.toFloat()).coerceIn(0f, 1f)
                    val offsetBias = ((curlGrabYFraction.coerceIn(0.06f, 0.94f) - 0.5f) * 2f).coerceIn(-0.88f, 0.88f)
                    val maxHalfSlant = min(pageW * 0.305f, pageH * 0.28f)
                    val halfSlant = maxHalfSlant * offsetBias * curlStrength

                    val foldMidX: Float
                    val topX: Float
                    val bottomX: Float
                    if (curlMovingRightToLeft) {
                        foldMidX = pageRight - p * pageW
                        topX = (foldMidX + halfSlant).coerceIn(pageLeft, pageRight)
                        bottomX = (foldMidX - halfSlant).coerceIn(pageLeft, pageRight)
                    } else {
                        foldMidX = pageLeft + p * pageW
                        topX = (foldMidX - halfSlant).coerceIn(pageLeft, pageRight)
                        bottomX = (foldMidX + halfSlant).coerceIn(pageLeft, pageRight)
                    }

                    val bowSign = if (curlMovingRightToLeft) -1f else 1f
                    val bowAmount = min(pageW * 0.045f, 16.dp.toPx()) * curlStrength * bowSign
                    val creaseCtrlX = ((topX + bottomX) * 0.5f + bowAmount)
                        .coerceIn(pageLeft - 20f, pageRight + 20f)
                    val creaseCtrlY = pageTop + pageH * 0.5f

                    val leftPolyPath = Path().apply {
                        moveTo(pageLeft, pageTop)
                        lineTo(topX, pageTop)
                        quadraticTo(creaseCtrlX, creaseCtrlY, bottomX, pageBottom)
                        lineTo(pageLeft, pageBottom)
                        close()
                    }
                    val rightPolyPath = Path().apply {
                        moveTo(topX, pageTop)
                        lineTo(pageRight, pageTop)
                        lineTo(pageRight, pageBottom)
                        lineTo(bottomX, pageBottom)
                        quadraticTo(creaseCtrlX, creaseCtrlY, topX, pageTop)
                        close()
                    }

                    val turningPath = if (curlTurningOnLeftSide) leftPolyPath else rightPolyPath
                    val underneathPath = if (curlTurningOnLeftSide) rightPolyPath else leftPolyPath

                    // 1. Mask off the live viewport outside underneathPath, or draw preview page inside underneathPath
                    val useExplicitUnderneath = (underneathImage != null && underneathBmp !== bitmap) ||
                        !curlAllowLiveViewportUnderneath
                    if (useExplicitUnderneath) {
                        drawRect(
                            color = Color(0xFF0E1014),
                            topLeft = Offset.Zero,
                            size = Size(boxW, boxH)
                        )
                        if (underneathImage != null) {
                            clipPath(underneathPath) {
                                val uW = underneathImage.width.toFloat().coerceAtLeast(1f)
                                val uH = underneathImage.height.toFloat().coerceAtLeast(1f)
                                val uScale = min(boxW / uW, boxH / uH)
                                val uFitW = uW * uScale
                                val uFitH = uH * uScale
                                val uLeft = (boxW - uFitW) * 0.5f
                                val uTop = (boxH - uFitH) * 0.5f
                                drawImage(
                                    image = underneathImage,
                                    srcOffset = IntOffset.Zero,
                                    srcSize = IntSize(underneathImage.width, underneathImage.height),
                                    dstOffset = IntOffset(uLeft.roundToInt(), uTop.roundToInt()),
                                    dstSize = IntSize(uFitW.roundToInt().coerceAtLeast(1), uFitH.roundToInt().coerceAtLeast(1)),
                                    filterQuality = FilterQuality.High
                                )
                            }
                        }
                    } else {
                        clipPath(underneathPath, clipOp = ClipOp.Difference) {
                            drawRect(
                                color = Color(0xFF0E1014),
                                topLeft = Offset.Zero,
                                size = Size(boxW, boxH)
                            )
                        }
                    }

                    // Geometry vectors along the diagonal/curved crease line P_top -> P_bot
                    val pTop = Offset(topX, pageTop)
                    val pBot = Offset(bottomX, pageBottom)
                    val dx = pBot.x - pTop.x
                    val dy = pBot.y - pTop.y
                    val len = hypot(dx, dy).coerceAtLeast(1f)
                    val ux = dx / len
                    val uy = dy / len
                    // Normal N = (-uy, ux) points roughly leftward (since uy > 0)
                    val nx = -uy
                    val ny = ux
                    val normal = Offset(nx, ny)
                    val midCrease = Offset((pTop.x + pBot.x) * 0.5f, (pTop.y + pBot.y) * 0.5f)
                    // Direction pointing into underneathPath (revealed page)
                    val toRevealedSign = if (curlTurningOnLeftSide) -1f else 1f

                    // 2. Cast angled drop shadow from lifted page onto the revealed page (strictly inside page bounds)
                    val shadowWidth = (58.dp.toPx() * (0.28f + 0.72f * curlStrength)).coerceAtLeast(10f)
                    clipPath(underneathPath) {
                        val dimAlpha = if (curlMovingRightToLeft == curlTurningOnLeftSide) {
                            0.22f * (1f - p)
                        } else {
                            0.22f * p
                        }
                        drawRect(
                            color = Color.Black.copy(alpha = dimAlpha),
                            topLeft = Offset(pageLeft, pageTop),
                            size = Size(pageW, pageH)
                        )
                        val shadowEnd = midCrease + normal * (toRevealedSign * shadowWidth)
                        val shadowStart = midCrease - normal * (toRevealedSign * 8f)
                        drawRect(
                            brush = Brush.linearGradient(
                                0.0f to Color.Black.copy(alpha = 0.62f * curlStrength),
                                0.26f to Color.Black.copy(alpha = 0.30f * curlStrength),
                                1.0f to Color.Transparent,
                                start = shadowStart,
                                end = shadowEnd
                            ),
                            topLeft = Offset(pageLeft, pageTop),
                            size = Size(pageW, pageH)
                        )
                    }

                    // 3. Draw the unpeeled front side of the turning page strictly inside turningPath
                    val tW = refW
                    val tH = refH
                    val tFitW = pageW
                    val tFitH = pageH
                    val tLeft = pageLeft
                    val tTop = pageTop

                    if (turningImage != null) {
                        clipPath(turningPath) {
                            drawRect(
                                color = Color(0xFF0E1014),
                                topLeft = Offset(pageLeft, pageTop),
                                size = Size(pageW, pageH)
                            )
                            drawImage(
                                image = turningImage,
                                srcOffset = IntOffset.Zero,
                                srcSize = IntSize(turningImage.width, turningImage.height),
                                dstOffset = IntOffset(tLeft.roundToInt(), tTop.roundToInt()),
                                dstSize = IntSize(tFitW.roundToInt().coerceAtLeast(1), tFitH.roundToInt().coerceAtLeast(1)),
                                filterQuality = FilterQuality.High
                            )

                            val bendShade = if (curlMovingRightToLeft == curlTurningOnLeftSide) p else (1f - p)
                            drawRect(
                                color = Color.Black.copy(alpha = 0.10f * bendShade),
                                topLeft = Offset(pageLeft, pageTop),
                                size = Size(pageW, pageH)
                            )
                        }
                    }

                    // 4. Reflected corner / curled backside flap showing mirrored ink of the page being turned
                    val cornerEdgeX = if (curlTurningOnLeftSide) pageRight else pageLeft
                    val cornerTop = Offset(cornerEdgeX, pageTop)
                    val cornerBot = Offset(cornerEdgeX, pageBottom)

                    fun computeFlapPoint(corner: Offset, maxSpan: Float): Offset {
                        val vx = corner.x - pTop.x
                        val vy = corner.y - pTop.y
                        val signedD = vx * nx + vy * ny
                        val dist = abs(signedD)
                        val proj = corner - normal * signedD
                        val effectiveDist = dist / (1f + dist / maxSpan.coerceAtLeast(1f))
                        val flapDirSign = -toRevealedSign // Opposite of revealed side => into turning side
                        return proj + normal * (flapDirSign * effectiveDist)
                    }

                    val maxFlapSpan = min(pageW * 0.30f, 128.dp.toPx()) * (0.28f + 0.72f * curlStrength)
                    val flapTop = computeFlapPoint(cornerTop, maxFlapSpan)
                    val flapBot = computeFlapPoint(cornerBot, maxFlapSpan)
                    val midOuter = Offset((flapTop.x + flapBot.x) * 0.5f, (flapTop.y + flapBot.y) * 0.5f)
                    val outerCtrl = Offset(
                        x = midOuter.x - toRevealedSign * normal.x * (bowAmount * 0.35f).let { abs(it) },
                        y = midOuter.y
                    )
                    val flapThickness = hypot(midOuter.x - midCrease.x, midOuter.y - midCrease.y)

                    if (flapThickness > 2.5f) {
                        val flapPath = Path().apply {
                            moveTo(pTop.x, pTop.y)
                            lineTo(flapTop.x, flapTop.y)
                            quadraticTo(outerCtrl.x, outerCtrl.y, flapBot.x, flapBot.y)
                            lineTo(pBot.x, pBot.y)
                            quadraticTo(creaseCtrlX, creaseCtrlY, pTop.x, pTop.y)
                            close()
                        }

                        val clipPadY = 18.dp.toPx()
                        clipRect(
                            left = pageLeft,
                            top = (pageTop - clipPadY).coerceAtLeast(0f),
                            right = pageRight,
                            bottom = (pageBottom + clipPadY).coerceAtMost(boxH)
                        ) {
                            // Subtle drop shadow cast by curled flap onto the unpeeled page underneath
                            val underShadowEnd = midOuter - normal * (toRevealedSign * (22.dp.toPx() * curlStrength + 6f))
                            clipPath(turningPath) {
                                drawRect(
                                    brush = Brush.linearGradient(
                                        0.0f to Color.Black.copy(alpha = 0.42f * curlStrength),
                                        1.0f to Color.Transparent,
                                        start = midOuter,
                                        end = underShadowEnd
                                    ),
                                    topLeft = Offset(pageLeft, pageTop),
                                    size = Size(pageW, pageH)
                                )
                            }

                            // Curled backside leaf itself
                            clipPath(flapPath) {
                                // Opaque paper base
                                drawRect(
                                    color = Color(0xFFECE7DD),
                                    topLeft = Offset(pageLeft - 24f, (pageTop - clipPadY).coerceAtLeast(0f)),
                                    size = Size(pageW + 48f, pageH + clipPadY * 2f)
                                )

                                // Mirrored ink bleed-through of the SAME comic page reflected across crease line F
                                val reflectImg = turningImage ?: imageBitmap
                                val lineAngleDeg = Math.toDegrees(atan2(dy.toDouble(), dx.toDouble())).toFloat()
                                withTransform({
                                    translate(left = pTop.x, top = pTop.y)
                                    rotate(degrees = lineAngleDeg, pivot = Offset.Zero)
                                    scale(scaleX = -1f, scaleY = 1f, pivot = Offset.Zero)
                                    rotate(degrees = -lineAngleDeg, pivot = Offset.Zero)
                                    translate(left = -pTop.x, top = -pTop.y)
                                }) {
                                    drawImage(
                                        image = reflectImg,
                                        srcOffset = IntOffset.Zero,
                                        srcSize = IntSize(reflectImg.width, reflectImg.height),
                                        dstOffset = IntOffset(tLeft.roundToInt(), tTop.roundToInt()),
                                        dstSize = IntSize(tFitW.roundToInt().coerceAtLeast(1), tFitH.roundToInt().coerceAtLeast(1)),
                                        alpha = 0.38f,
                                        filterQuality = FilterQuality.High
                                    )
                                }

                                // Cylindrical paper shading + specular highlight perpendicular to crease line F
                                drawPath(
                                    path = flapPath,
                                    brush = Brush.linearGradient(
                                        0.0f to Color(0xFF423E38).copy(alpha = 0.34f),
                                        0.28f to Color(0xFFFFFFFF).copy(alpha = 0.56f),
                                        0.62f to Color(0xFFF6F2EA).copy(alpha = 0.30f),
                                        0.90f to Color(0xFF8A8378).copy(alpha = 0.42f),
                                        1.0f to Color(0xFF3A3630).copy(alpha = 0.50f),
                                        start = midCrease,
                                        end = midOuter
                                    )
                                )
                            }

                            // Crisp specular edge along the fold crest & subtle outer rim on the lifted edge
                            val crestPath = Path().apply {
                                moveTo(pTop.x, pTop.y)
                                quadraticTo(creaseCtrlX, creaseCtrlY, pBot.x, pBot.y)
                            }
                            drawPath(
                                path = crestPath,
                                color = Color.White.copy(alpha = 0.72f * curlStrength),
                                style = Stroke(width = 1.8.dp.toPx())
                            )
                            val outerRimPath = Path().apply {
                                moveTo(flapTop.x, flapTop.y)
                                quadraticTo(outerCtrl.x, outerCtrl.y, flapBot.x, flapBot.y)
                            }
                            drawPath(
                                path = outerRimPath,
                                color = Color.Black.copy(alpha = 0.22f * curlStrength),
                                style = Stroke(width = 1.2.dp.toPx())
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
