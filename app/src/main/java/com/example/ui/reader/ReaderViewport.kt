package com.example.ui.reader

import android.graphics.Bitmap
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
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
import com.example.model.ReadingDirection
import com.example.model.ReadingMode
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

private data class CameraPose(
    val scale: Float,
    val tx: Float,
    val ty: Float,
    val rotation: Float = 0f
)

@Composable
fun ReaderViewport(
    bitmap: Bitmap,
    analysis: PageAnalysisResult?,
    readingMode: ReadingMode,
    comicType: ComicType,
    currentStepIndex: Int,
    showPanelGuides: Boolean,
    dimOutsidePanel: Boolean,
    autoRotateWidePanels: Boolean,
    panelDragToPan: Boolean,
    isFullPagePeek: Boolean,
    accentColor: Color,
    onAccentColor: Color,
    secondaryAccentColor: Color,
    onSecondaryAccentColor: Color,
    onStepNext: () -> Unit,
    onStepPrev: () -> Unit,
    onSelectStep: (Int) -> Unit,
    onToggleHud: () -> Unit,
    modifier: Modifier = Modifier
) {
    val imageBitmap = remember(bitmap) { bitmap.asImageBitmap() }
    val textMeasurer = rememberTextMeasurer()
    val density = LocalDensity.current

    var loupePos by remember { mutableStateOf<Offset?>(null) }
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

        // Base Panel-by-Panel framing before any double-tap zoom inside the panel
        val basePose = remember(
            readingMode,
            isNormalFullPageMode,
            activePanelIsOverview,
            activePanelRect,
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

                val zoom = if (shouldRotate) rotatedZoom else uprightZoom
                val rotation = if (shouldRotate) 90f else 0f
                val panelCenterX = baseLeft + activePanelRect.centerX * fittedW
                val panelCenterY = baseTop + activePanelRect.centerY * fittedH
                val dx = (boxW * 0.5f - panelCenterX) * zoom
                val dy = (boxH * 0.5f - panelCenterY) * zoom
                CameraPose(zoom, dx, dy, rotation)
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
                            scale = (basePose.scale * panelExtraScale).coerceIn(1f, 7.5f),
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

        val animScale by animateFloatAsState(
            targetValue = targetPose.scale,
            animationSpec = spring(
                dampingRatio = 0.88f,
                stiffness = Spring.StiffnessMediumLow
            ),
            label = "panelScale"
        )
        val animTx by animateFloatAsState(
            targetValue = targetPose.tx,
            animationSpec = spring(
                dampingRatio = 0.88f,
                stiffness = Spring.StiffnessMediumLow
            ),
            label = "panelTx"
        )
        val animTy by animateFloatAsState(
            targetValue = targetPose.ty,
            animationSpec = spring(
                dampingRatio = 0.88f,
                stiffness = Spring.StiffnessMediumLow
            ),
            label = "panelTy"
        )
        val animRotation by animateFloatAsState(
            targetValue = targetPose.rotation,
            animationSpec = spring(
                dampingRatio = 0.88f,
                stiffness = Spring.StiffnessMediumLow
            ),
            label = "panelRotation"
        )

        val tapModifier = Modifier
            .fillMaxSize()
            .pointerInput(
                readingMode,
                isNormalFullPageMode,
                comicType,
                analysis,
                currentStepIndex,
                activePanelIsOverview,
                basePose,
                boxW,
                boxH,
                fittedW,
                fittedH,
                baseLeft,
                baseTop
            ) {
                detectTapGestures(
                    onDoubleTap = { tapOffset ->
                        when {
                            isNormalFullPageMode -> {
                                if (manualScale > 1.08f) {
                                    manualScale = 1f
                                    manualTx = 0f
                                    manualTy = 0f
                                } else {
                                    val newScale = 2.5f
                                    val rawTx = (boxW * 0.5f - tapOffset.x) * (newScale - 1f)
                                    val rawTy = (boxH * 0.5f - tapOffset.y) * (newScale - 1f)
                                    val (cx, cy) = clampOffset(rawTx, rawTy, newScale)
                                    manualScale = newScale
                                    manualTx = cx
                                    manualTy = cy
                                }
                            }
                            readingMode == ReadingMode.PANEL_BY_PANEL -> {
                                if (panelExtraScale > 1.05f) {
                                    // Second double-tap returns cleanly to the exact panel that was shown
                                    panelExtraScale = 1f
                                    panelExtraTx = 0f
                                    panelExtraTy = 0f
                                    panelHasManualPan = false
                                } else {
                                    // First double-tap zooms in on the panel at the tapped location
                                    val preTap = screenPointToPreRotation(tapOffset, isPanelRotated)
                                    val desiredExtra = if (activePanelIsOverview) 2.5f else 2.0f
                                    val newTotalScale = (basePose.scale * desiredExtra).coerceIn(1f, 7.5f)
                                    val actualExtra = (newTotalScale / basePose.scale).coerceAtLeast(1f)
                                    val startTx = if (panelHasManualPan) panelExtraTx else basePose.tx
                                    val startTy = if (panelHasManualPan) panelExtraTy else basePose.ty
                                    val anchorTx = startTx * actualExtra
                                    val anchorTy = startTy * actualExtra
                                    val rawTx = anchorTx + (boxW * 0.5f - preTap.x) * (actualExtra - 1f)
                                    val rawTy = anchorTy + (boxH * 0.5f - preTap.y) * (actualExtra - 1f)
                                    val (cx, cy) = clampOffset(
                                        rawTx,
                                        rawTy,
                                        newTotalScale,
                                        isRotated = isPanelRotated,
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
                        if (isNormalFullPageMode && manualScale > 1.08f) {
                            onToggleHud()
                            return@detectTapGestures
                        }
                        if (readingMode == ReadingMode.PANEL_BY_PANEL && !isFullPagePeek && panelExtraScale > 1.05f) {
                            onToggleHud()
                            return@detectTapGestures
                        }

                        // In Bubble Zoom, tapping directly on any detected bubble jumps straight to it
                        if (readingMode == ReadingMode.BUBBLE_ZOOM && !isFullPagePeek && analysis != null) {
                            val normX = (offset.x - baseLeft) / fittedW
                            val normY = (offset.y - baseTop) / fittedH
                            val hitIdx = analysis.bubbleSteps.indexOfFirst { step ->
                                !step.isFullPageOverview &&
                                    step.bubbleBounds.padded(0.02f, 0.02f).contains(normX, normY)
                            }
                            if (hitIdx >= 0 && hitIdx != currentStepIndex) {
                                onSelectStep(hitIdx)
                                return@detectTapGestures
                            }
                        }

                        // Directional tap zones:
                        // Manga (R->L): Left side advances Next, Right side goes Previous
                        // Comic (L->R): Right side advances Next, Left side goes Previous
                        val fracX = offset.x / boxW
                        when {
                            fracX < 0.28f -> {
                                if (comicType.readingDirection == ReadingDirection.RIGHT_TO_LEFT) {
                                    onStepNext()
                                } else {
                                    onStepPrev()
                                }
                            }
                            fracX > 0.72f -> {
                                if (comicType.readingDirection == ReadingDirection.RIGHT_TO_LEFT) {
                                    onStepPrev()
                                } else {
                                    onStepNext()
                                }
                            }
                            else -> onToggleHud()
                        }
                    },
                    onLongPress = { offset ->
                        if (readingMode == ReadingMode.BUBBLE_ZOOM && !isFullPagePeek) {
                            loupePos = offset
                        }
                    }
                )
            }

        val gestureModifier = when {
            isNormalFullPageMode -> {
                tapModifier.pointerInput(isNormalFullPageMode, comicType, boxW, boxH, fittedW, fittedH) {
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false)
                        var swipeX = 0f
                        var totalPan = Offset.Zero
                        var totalZoom = 1f
                        var didZoomOrPan = false
                        var pastSlop = false
                        val slop = viewConfiguration.touchSlop

                        do {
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
                                if (pointerCount > 1 || abs(zoomChange - 1f) > 0.01f || manualScale > 1.03f) {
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
                                    event.changes.forEach { it.consume() }
                                }
                            }
                        } while (event.changes.any { it.pressed })

                        if (!didZoomOrPan && manualScale <= 1.03f && abs(swipeX) > 85f) {
                            if (swipeX > 0f) {
                                if (comicType.readingDirection == ReadingDirection.RIGHT_TO_LEFT) onStepNext() else onStepPrev()
                            } else {
                                if (comicType.readingDirection == ReadingDirection.RIGHT_TO_LEFT) onStepPrev() else onStepNext()
                            }
                        }
                    }
                }
            }

            readingMode == ReadingMode.BUBBLE_ZOOM -> {
                tapModifier.pointerInput(readingMode, comicType) {
                    detectDragGestures(
                        onDragStart = { start ->
                            swipeAccumulator = 0f
                            if (loupePos != null) {
                                loupePos = start
                            }
                        },
                        onDragEnd = {
                            if (loupePos == null) {
                                val threshold = 85f
                                if (swipeAccumulator > threshold) {
                                    if (comicType.readingDirection == ReadingDirection.RIGHT_TO_LEFT) onStepNext() else onStepPrev()
                                } else if (swipeAccumulator < -threshold) {
                                    if (comicType.readingDirection == ReadingDirection.RIGHT_TO_LEFT) onStepPrev() else onStepNext()
                                }
                            }
                            loupePos = null
                            swipeAccumulator = 0f
                        },
                        onDragCancel = {
                            loupePos = null
                            swipeAccumulator = 0f
                        },
                        onDrag = { change, dragAmount ->
                            if (loupePos != null) {
                                change.consume()
                                loupePos = change.position
                            } else {
                                swipeAccumulator += dragAmount.x
                            }
                        }
                    )
                }
            }

            else -> {
                // Panel-by-Panel: drag pans image freely if panelDragToPan is enabled, or swipes panels if disabled
                tapModifier.pointerInput(
                    readingMode,
                    comicType,
                    panelDragToPan,
                    basePose,
                    boxW,
                    boxH,
                    fittedW,
                    fittedH
                ) {
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false)
                        var swipeX = 0f
                        var totalPan = Offset.Zero
                        var totalZoom = 1f
                        var didZoomOrPan = false
                        var pastSlop = false
                        val slop = viewConfiguration.touchSlop

                        do {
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
                                if (pointerCount > 1 || abs(zoomChange - 1f) > 0.01f || panelExtraScale > 1.03f || panelDragToPan) {
                                    val prevTotal = basePose.scale * panelExtraScale
                                    val prevTx = if (panelExtraScale > 1.03f || panelHasManualPan) panelExtraTx else basePose.tx
                                    val prevTy = if (panelExtraScale > 1.03f || panelHasManualPan) panelExtraTy else basePose.ty

                                    val nextExtra = (panelExtraScale * zoomChange).coerceIn(1f, 3.5f)
                                    val nextTotal = (basePose.scale * nextExtra).coerceIn(1f, 7.5f)
                                    val clampedExtra = (nextTotal / basePose.scale).coerceAtLeast(1f)

                                    if (clampedExtra > 1.03f || panelDragToPan || panelHasManualPan) {
                                        val ratio = nextTotal / prevTotal
                                        val preCentroid = if (centroid.isSpecified()) {
                                            screenPointToPreRotation(centroid, isPanelRotated)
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
                                        val prePan = screenPanToPreRotation(panChange, isPanelRotated)
                                        val (cx, cy) = clampOffset(
                                            zoomedTx + prePan.x,
                                            zoomedTy + prePan.y,
                                            nextTotal,
                                            isRotated = isPanelRotated,
                                            anchorTx = basePose.tx * clampedExtra,
                                            anchorTy = basePose.ty * clampedExtra
                                        )
                                        panelExtraScale = clampedExtra
                                        panelExtraTx = cx
                                        panelExtraTy = cy
                                        if (clampedExtra <= 1.03f && panelDragToPan) {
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
                                    swipeX += panChange.x
                                    event.changes.forEach { it.consume() }
                                }
                            }
                        } while (event.changes.any { it.pressed })

                        if (!didZoomOrPan && !panelDragToPan && panelExtraScale <= 1.03f && abs(swipeX) > 80f) {
                            if (swipeX > 0f) {
                                if (comicType.readingDirection == ReadingDirection.RIGHT_TO_LEFT) onStepNext() else onStepPrev()
                            } else {
                                if (comicType.readingDirection == ReadingDirection.RIGHT_TO_LEFT) onStepPrev() else onStepNext()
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
                        !(readingMode == ReadingMode.BUBBLE_ZOOM && activeBubbleIsOverview)

                    if (shouldDim) {
                        val cutout = if (readingMode == ReadingMode.PANEL_BY_PANEL) {
                            activePanelRect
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
                        drawRoundRect(
                            color = accentColor.copy(alpha = 0.85f),
                            topLeft = Offset(cutLeft, cutTop),
                            size = Size(cutW, cutH),
                            cornerRadius = CornerRadius(12f, 12f),
                            style = Stroke(width = 2.5.dp.toPx())
                        )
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

            // Bubble Zoom Pop-Out Magnified Lens (only on actual bubbles, not full-page overview steps)
            if (readingMode == ReadingMode.BUBBLE_ZOOM &&
                activeBubbleStep != null &&
                !activeBubbleStep.isFullPageOverview &&
                !isFullPagePeek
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

            // Freehand long-press Magnifier Loupe in Bubble Zoom
            loupePos?.let { touch ->
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val radius = 78.dp.toPx()
                    val zoom = 2.6f
                    val loupeCenter = Offset(
                        x = touch.x.coerceIn(radius + 12f, boxW - radius - 12f),
                        y = (touch.y - radius - 42.dp.toPx()).coerceAtLeast(radius + 20f)
                    )

                    val normX = ((touch.x - baseLeft) / fittedW).coerceIn(0f, 1f)
                    val normY = ((touch.y - baseTop) / fittedH).coerceIn(0f, 1f)
                    val halfSrcW = ((radius / zoom) / fittedW * bmpW).roundToInt().coerceAtLeast(16)
                    val halfSrcH = ((radius / zoom) / fittedH * bmpH).roundToInt().coerceAtLeast(16)
                    val cx = (normX * bmpW).roundToInt()
                    val cy = (normY * bmpH).roundToInt()
                    val srcL = (cx - halfSrcW).coerceIn(0, imageBitmap.width - 2)
                    val srcT = (cy - halfSrcH).coerceIn(0, imageBitmap.height - 2)
                    val srcR = (cx + halfSrcW).coerceIn(srcL + 2, imageBitmap.width)
                    val srcB = (cy + halfSrcH).coerceIn(srcT + 2, imageBitmap.height)

                    val circlePath = Path().apply {
                        addOval(
                            Rect(
                                loupeCenter.x - radius,
                                loupeCenter.y - radius,
                                loupeCenter.x + radius,
                                loupeCenter.y + radius
                            )
                        )
                    }
                    drawCircle(
                        color = Color.Black.copy(alpha = 0.6f),
                        radius = radius + 6f,
                        center = Offset(loupeCenter.x, loupeCenter.y + 6f)
                    )
                    clipPath(circlePath) {
                        drawRect(
                            color = Color.White,
                            topLeft = Offset(loupeCenter.x - radius, loupeCenter.y - radius),
                            size = Size(radius * 2, radius * 2)
                        )
                        drawImage(
                            image = imageBitmap,
                            srcOffset = IntOffset(srcL, srcT),
                            srcSize = IntSize((srcR - srcL).coerceAtLeast(2), (srcB - srcT).coerceAtLeast(2)),
                            dstOffset = IntOffset((loupeCenter.x - radius).roundToInt(), (loupeCenter.y - radius).roundToInt()),
                            dstSize = IntSize((radius * 2).roundToInt(), (radius * 2).roundToInt()),
                            filterQuality = FilterQuality.High
                        )
                    }
                    drawCircle(
                        color = secondaryAccentColor,
                        radius = radius,
                        center = loupeCenter,
                        style = Stroke(width = 3.5.dp.toPx())
                    )
                }
            }
        }
    }
}

private fun Offset.isSpecified(): Boolean = this != Offset.Unspecified && x.isFinite() && y.isFinite()
