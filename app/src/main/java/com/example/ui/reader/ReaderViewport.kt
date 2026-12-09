package com.example.ui.reader

import android.graphics.Bitmap
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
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
import androidx.compose.ui.graphics.asImageBitmap
import com.example.model.ComicType
import com.example.model.NormalizedRect
import com.example.model.PageAnalysisResult
import com.example.model.ReadingDirection
import com.example.model.ReadingMode
import com.example.ui.theme.AmberGold
import com.example.ui.theme.Vermilion
import kotlin.math.min
import kotlin.math.roundToInt

@Composable
fun ReaderViewport(
    bitmap: Bitmap,
    analysis: PageAnalysisResult?,
    readingMode: ReadingMode,
    comicType: ComicType,
    currentStepIndex: Int,
    showPanelGuides: Boolean,
    dimOutsidePanel: Boolean,
    isFullPagePeek: Boolean,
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

        val activePanelRect: NormalizedRect = when {
            isFullPagePeek || analysis == null -> NormalizedRect(0f, 0f, 1f, 1f)
            readingMode == ReadingMode.PANEL_BY_PANEL -> {
                analysis.panels.getOrNull(currentStepIndex)?.bounds ?: NormalizedRect(0f, 0f, 1f, 1f)
            }
            else -> {
                analysis.bubbleSteps.getOrNull(currentStepIndex)?.panelBounds ?: NormalizedRect(0f, 0f, 1f, 1f)
            }
        }

        val activeBubbleStep = if (readingMode == ReadingMode.BUBBLE_ZOOM) {
            analysis?.bubbleSteps?.getOrNull(currentStepIndex)
        } else {
            null
        }

        // Camera target transform for Guided View (Panel by Panel)
        val (targetScale, targetTx, targetTy) = remember(
            readingMode,
            isFullPagePeek,
            activePanelRect,
            boxW,
            boxH,
            fittedW,
            fittedH,
            baseLeft,
            baseTop
        ) {
            if (readingMode == ReadingMode.PANEL_BY_PANEL && !isFullPagePeek) {
                val panelW = (activePanelRect.width * fittedW).coerceAtLeast(40f)
                val panelH = (activePanelRect.height * fittedH).coerceAtLeast(40f)
                val zoom = min((boxW * 0.90f) / panelW, (boxH * 0.86f) / panelH).coerceIn(1f, 4.5f)
                val panelCenterX = baseLeft + activePanelRect.centerX * fittedW
                val panelCenterY = baseTop + activePanelRect.centerY * fittedH
                val dx = (boxW * 0.5f - panelCenterX) * zoom
                val dy = (boxH * 0.5f - panelCenterY) * zoom
                Triple(zoom, dx, dy)
            } else {
                Triple(1f, 0f, 0f)
            }
        }

        val animScale by animateFloatAsState(
            targetValue = targetScale,
            animationSpec = spring(
                dampingRatio = 0.88f,
                stiffness = Spring.StiffnessMediumLow
            ),
            label = "panelScale"
        )
        val animTx by animateFloatAsState(
            targetValue = targetTx,
            animationSpec = spring(
                dampingRatio = 0.88f,
                stiffness = Spring.StiffnessMediumLow
            ),
            label = "panelTx"
        )
        val animTy by animateFloatAsState(
            targetValue = targetTy,
            animationSpec = spring(
                dampingRatio = 0.88f,
                stiffness = Spring.StiffnessMediumLow
            ),
            label = "panelTy"
        )

        val interactionModifier = Modifier
            .fillMaxSize()
            .pointerInput(readingMode, comicType, analysis, boxW, boxH, fittedW, fittedH, baseLeft, baseTop) {
                detectTapGestures(
                    onTap = { offset ->
                        // In Bubble Zoom, check if the user tapped directly on any detected bubble
                        if (readingMode == ReadingMode.BUBBLE_ZOOM && analysis != null) {
                            val normX = (offset.x - baseLeft) / fittedW
                            val normY = (offset.y - baseTop) / fittedH
                            val hitIdx = analysis.bubbleSteps.indexOfFirst { step ->
                                step.bubbleBounds.padded(0.02f, 0.02f).contains(normX, normY)
                            }
                            if (hitIdx >= 0 && hitIdx != currentStepIndex) {
                                onSelectStep(hitIdx)
                                return@detectTapGestures
                            }
                        }

                        // Directional tap zones:
                        // Comic (R->L): Left side advances Next (right-to-left), Right side goes Previous
                        // Manga (L->R): Right side advances Next (left-to-right), Left side goes Previous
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
                        if (readingMode == ReadingMode.BUBBLE_ZOOM) {
                            loupePos = offset
                        }
                    }
                )
            }
            .pointerInput(readingMode, comicType) {
                if (readingMode == ReadingMode.BUBBLE_ZOOM) {
                    detectDragGestures(
                        onDragStart = { start ->
                            // Only activate loupe if starting near center or holding; quick horizontal swipes still step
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
                } else {
                    detectHorizontalDragGestures(
                        onDragStart = { swipeAccumulator = 0f },
                        onDragEnd = {
                            val threshold = 80f
                            if (swipeAccumulator > threshold) {
                                if (comicType.readingDirection == ReadingDirection.RIGHT_TO_LEFT) onStepNext() else onStepPrev()
                            } else if (swipeAccumulator < -threshold) {
                                if (comicType.readingDirection == ReadingDirection.RIGHT_TO_LEFT) onStepPrev() else onStepNext()
                            }
                            swipeAccumulator = 0f
                        },
                        onHorizontalDrag = { _, dragAmount ->
                            swipeAccumulator += dragAmount
                        }
                    )
                }
            }

        Box(modifier = interactionModifier) {
            // Base page canvas (transformed smoothly in Guided View, full page in Bubble Zoom)
            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer(
                        scaleX = animScale,
                        scaleY = animScale,
                        translationX = animTx,
                        translationY = animTy,
                        compositingStrategy = CompositingStrategy.Offscreen
                    )
            ) {
                drawImage(
                    image = imageBitmap,
                    srcOffset = IntOffset.Zero,
                    srcSize = IntSize(imageBitmap.width, imageBitmap.height),
                    dstOffset = IntOffset(baseLeft.roundToInt(), baseTop.roundToInt()),
                    dstSize = IntSize(fittedW.roundToInt(), fittedH.roundToInt())
                )

                // Theater Scrim outside active focus in Panel-by-Panel (or Bubble Zoom)
                if (dimOutsidePanel && !isFullPagePeek && analysis != null) {
                    val cutout = if (readingMode == ReadingMode.PANEL_BY_PANEL) {
                        activePanelRect
                    } else {
                        activeBubbleStep?.panelBounds ?: activePanelRect
                    }
                    val cutLeft = baseLeft + cutout.left * fittedW
                    val cutTop = baseTop + cutout.top * fittedH
                    val cutW = cutout.width * fittedW
                    val cutH = cutout.height * fittedH

                    drawRect(
                        color = Color.Black.copy(alpha = if (readingMode == ReadingMode.PANEL_BY_PANEL) 0.72f else 0.48f),
                        topLeft = Offset(baseLeft, baseTop),
                        size = Size(fittedW, fittedH)
                    )
                    drawRoundRect(
                        color = Color.Transparent,
                        topLeft = Offset(cutLeft, cutTop),
                        size = Size(cutW, cutH),
                        cornerRadius = CornerRadius(8f, 8f),
                        blendMode = BlendMode.Clear
                    )
                    drawRoundRect(
                        color = Vermilion.copy(alpha = 0.75f),
                        topLeft = Offset(cutLeft, cutTop),
                        size = Size(cutW, cutH),
                        cornerRadius = CornerRadius(8f, 8f),
                        style = Stroke(width = 2.5f / animScale.coerceAtLeast(1f))
                    )
                }

                // Subtle speech-bubble outlines in Bubble Zoom so user sees tappable dialogue bubbles
                if (readingMode == ReadingMode.BUBBLE_ZOOM && analysis != null) {
                    analysis.bubbleSteps.forEachIndexed { idx, step ->
                        val bLeft = baseLeft + step.bubbleBounds.left * fittedW
                        val bTop = baseTop + step.bubbleBounds.top * fittedH
                        val bW = step.bubbleBounds.width * fittedW
                        val bH = step.bubbleBounds.height * fittedH
                        val isActive = idx == currentStepIndex
                        drawRoundRect(
                            color = if (isActive) AmberGold else Color.White.copy(alpha = 0.35f),
                            topLeft = Offset(bLeft, bTop),
                            size = Size(bW, bH),
                            cornerRadius = CornerRadius(12f, 12f),
                            style = Stroke(width = if (isActive) 3.5f else 1.5f)
                        )
                    }
                }

                // Optional numbered panel/bubble sequence overlay (shows exact R->L / L->R detection order)
                if (showPanelGuides && analysis != null) {
                    analysis.panels.forEach { panel ->
                        val pLeft = baseLeft + panel.bounds.left * fittedW
                        val pTop = baseTop + panel.bounds.top * fittedH
                        val pW = panel.bounds.width * fittedW
                        val pH = panel.bounds.height * fittedH
                        val isCurrentPanel = readingMode == ReadingMode.PANEL_BY_PANEL && panel.index == currentStepIndex

                        drawRect(
                            color = if (isCurrentPanel) Vermilion else AmberGold.copy(alpha = 0.8f),
                            topLeft = Offset(pLeft, pTop),
                            size = Size(pW, pH),
                            style = Stroke(width = (if (isCurrentPanel) 4f else 2f) / animScale.coerceAtLeast(1f))
                        )

                        val badgeLabel = "${panel.index + 1}"
                        val badgeLayout = textMeasurer.measure(
                            text = badgeLabel,
                            style = TextStyle(
                                color = Color.White,
                                fontSize = (13f / animScale.coerceAtLeast(1f)).coerceAtLeast(7f).sp,
                                fontWeight = FontWeight.Bold
                            )
                        )
                        val pad = 8f / animScale.coerceAtLeast(1f)
                        val badgeW = badgeLayout.size.width + pad * 2
                        val badgeH = badgeLayout.size.height + pad
                        val badgeX = if (comicType.readingDirection == ReadingDirection.RIGHT_TO_LEFT) {
                            (pLeft + pW - badgeW - 6f).coerceAtLeast(pLeft)
                        } else {
                            pLeft + 6f
                        }
                        val badgeY = pTop + 6f
                        drawRoundRect(
                            color = if (isCurrentPanel) Vermilion else Color(0xCC16181D),
                            topLeft = Offset(badgeX, badgeY),
                            size = Size(badgeW, badgeH),
                            cornerRadius = CornerRadius(8f, 8f)
                        )
                        drawText(
                            textLayoutResult = badgeLayout,
                            topLeft = Offset(badgeX + pad, badgeY + pad * 0.45f)
                        )
                    }

                    if (readingMode == ReadingMode.BUBBLE_ZOOM) {
                        analysis.bubbleSteps.forEach { step ->
                            val bLeft = baseLeft + step.bubbleBounds.left * fittedW
                            val bTop = baseTop + step.bubbleBounds.top * fittedH
                            val badgeText = "B${step.globalIndex + 1}"
                            val layout = textMeasurer.measure(
                                text = badgeText,
                                style = TextStyle(
                                    color = Color.Black,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            )
                            val bw = layout.size.width + 12f
                            val bh = layout.size.height + 6f
                            drawRoundRect(
                                color = AmberGold,
                                topLeft = Offset(bLeft, (bTop - bh).coerceAtLeast(baseTop)),
                                size = Size(bw, bh),
                                cornerRadius = CornerRadius(6f, 6f)
                            )
                            drawText(
                                textLayoutResult = layout,
                                topLeft = Offset(bLeft + 6f, (bTop - bh).coerceAtLeast(baseTop) + 3f)
                            )
                        }
                    }
                }
            }

            // Bubble Zoom Pop-Out Magnified Lens (drawn crisp in screen space over the full page)
            if (readingMode == ReadingMode.BUBBLE_ZOOM && activeBubbleStep != null && !isFullPagePeek) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val b = activeBubbleStep.bubbleBounds
                    val srcL = (b.left * bmpW).roundToInt().coerceIn(0, imageBitmap.width - 2)
                    val srcT = (b.top * bmpH).roundToInt().coerceIn(0, imageBitmap.height - 2)
                    val srcR = (b.right * bmpW).roundToInt().coerceIn(srcL + 2, imageBitmap.width)
                    val srcB = (b.bottom * bmpH).roundToInt().coerceIn(srcT + 2, imageBitmap.height)
                    val srcW = (srcR - srcL).coerceAtLeast(2)
                    val srcH = (srcB - srcT).coerceAtLeast(2)

                    val pageBubbleW = b.width * fittedW
                    val pageBubbleH = b.height * fittedH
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

                    // Subtle dark shadow behind the popped bubble lens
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
                            dstSize = IntSize(popW.roundToInt(), popH.roundToInt())
                        )
                    }

                    drawRoundRect(
                        color = if (activeBubbleStep.isFallbackZone) AmberGold else Vermilion,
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
                        drawRect(color = Color.White, topLeft = Offset(loupeCenter.x - radius, loupeCenter.y - radius), size = Size(radius * 2, radius * 2))
                        drawImage(
                            image = imageBitmap,
                            srcOffset = IntOffset(srcL, srcT),
                            srcSize = IntSize((srcR - srcL).coerceAtLeast(2), (srcB - srcT).coerceAtLeast(2)),
                            dstOffset = IntOffset((loupeCenter.x - radius).roundToInt(), (loupeCenter.y - radius).roundToInt()),
                            dstSize = IntSize((radius * 2).roundToInt(), (radius * 2).roundToInt())
                        )
                    }
                    drawCircle(
                        color = AmberGold,
                        radius = radius,
                        center = loupeCenter,
                        style = Stroke(width = 3.5.dp.toPx())
                    )
                }
            }
        }
    }
}
