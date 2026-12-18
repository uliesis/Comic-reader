package com.example.ui.reader

import android.graphics.Bitmap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsIgnoringVisibility
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsIgnoringVisibility
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.model.NormalizedRect
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

private enum class PanelHandle {
    TOP_LEFT,
    TOP_CENTER,
    TOP_RIGHT,
    MID_LEFT,
    MID_RIGHT,
    BOTTOM_LEFT,
    BOTTOM_CENTER,
    BOTTOM_RIGHT
}

private sealed interface EditorDragSession {
    data class Resize(
        val panelIndex: Int,
        val handle: PanelHandle,
        val initialRect: NormalizedRect
    ) : EditorDragSession

    data class Move(
        val panelIndex: Int,
        val initialRect: NormalizedRect,
        val downScreenPos: Offset,
        val wasAlreadySelected: Boolean
    ) : EditorDragSession

    data class Create(
        val startNorm: Offset
    ) : EditorDragSession
}

private val EditorHandleRed = Color(0xFFE53935)
private val EditorPanelBlue = Color(0xFF4FC3F7)
private val EditorBubbleTeal = Color(0xFF26A69A)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PanelEditorView(
    bitmap: Bitmap,
    currentPage: Int,
    panels: List<NormalizedRect>,
    selectedPanelIndex: Int,
    isRedetecting: Boolean,
    isEditingBubbles: Boolean = false,
    onSelectPanel: (Int) -> Unit,
    onUpdatePanel: (Int, NormalizedRect) -> Unit,
    onAddPanel: (NormalizedRect) -> Unit,
    onNudgeSelected: (Float, Float) -> Unit,
    onScaleSelected: (Float) -> Unit,
    onMoveOrderSelected: (Int) -> Unit,
    onDeleteSelected: () -> Unit,
    onRedetect: () -> Unit,
    onSavePanels: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    val imageBitmap = remember(bitmap) { bitmap.asImageBitmap() }
    val textMeasurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val colorScheme = MaterialTheme.colorScheme

    var draftPanelIndex by remember { mutableStateOf<Int?>(null) }
    var draftPanelRect by remember { mutableStateOf<NormalizedRect?>(null) }
    var draftCreateRect by remember { mutableStateOf<NormalizedRect?>(null) }

    val hasSelection = selectedPanelIndex in panels.indices

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colorScheme.background)
            .windowInsetsPadding(WindowInsets.statusBarsIgnoringVisibility)
            .windowInsetsPadding(WindowInsets.navigationBarsIgnoringVisibility)
    ) {
        // Top instructional header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = stringResource(
                    if (isEditingBubbles) R.string.bubble_editor_instructions
                    else R.string.panel_editor_instructions
                ),
                style = MaterialTheme.typography.bodySmall,
                color = colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f).padding(end = 8.dp),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Surface(
                shape = CircleShape,
                color = colorScheme.surfaceVariant,
                border = BorderStroke(1.dp, colorScheme.outlineVariant)
            ) {
                val badgeText = if (hasSelection) {
                    stringResource(R.string.panel_editor_badge_selected, currentPage + 1, selectedPanelIndex + 1, panels.size)
                } else {
                    stringResource(
                        if (isEditingBubbles) R.string.bubble_editor_badge_count
                        else R.string.panel_editor_badge_count,
                        currentPage + 1,
                        panels.size
                    )
                }
                Text(
                    text = badgeText,
                    style = MaterialTheme.typography.labelMedium,
                    color = colorScheme.onSurface,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                )
            }
        }

        // Interactive Comic Page Canvas
        BoxWithConstraints(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 4.dp)
        ) {
            val boxW = with(density) { maxWidth.toPx() }.coerceAtLeast(1f)
            val boxH = with(density) { maxHeight.toPx() }.coerceAtLeast(1f)
            val bmpW = imageBitmap.width.toFloat().coerceAtLeast(1f)
            val bmpH = imageBitmap.height.toFloat().coerceAtLeast(1f)

            val baseScale = min(boxW / bmpW, boxH / bmpH)
            val fittedW = (bmpW * baseScale).coerceAtLeast(1f)
            val fittedH = (bmpH * baseScale).coerceAtLeast(1f)
            val baseLeft = (boxW - fittedW) * 0.5f
            val baseTop = (boxH - fittedH) * 0.5f

            val latestPanels by rememberUpdatedState(panels)
            val latestSelectedIdx by rememberUpdatedState(selectedPanelIndex)
            val latestOnSelectPanel by rememberUpdatedState(onSelectPanel)
            val latestOnUpdatePanel by rememberUpdatedState(onUpdatePanel)
            val latestOnAddPanel by rememberUpdatedState(onAddPanel)

            val handleHitRadiusPx = with(density) { 26.dp.toPx() }
            val minNormSize = if (isEditingBubbles) 0.025f else 0.045f

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(boxW, boxH, fittedW, fittedH, baseLeft, baseTop, isEditingBubbles) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            val downPos = down.position
                            val curPanels = latestPanels
                            val curSelected = latestSelectedIdx

                            fun toNorm(pos: Offset): Offset {
                                return Offset(
                                    x = ((pos.x - baseLeft) / fittedW).coerceIn(0f, 1f),
                                    y = ((pos.y - baseTop) / fittedH).coerceIn(0f, 1f)
                                )
                            }

                            fun findHitHandle(rect: NormalizedRect, pos: Offset): PanelHandle? {
                                val l = baseLeft + rect.left * fittedW
                                val t = baseTop + rect.top * fittedH
                                val r = baseLeft + rect.right * fittedW
                                val b = baseTop + rect.bottom * fittedH
                                val cx = (l + r) * 0.5f
                                val cy = (t + b) * 0.5f
                                val candidates = listOf(
                                    PanelHandle.TOP_LEFT to Offset(l, t),
                                    PanelHandle.TOP_CENTER to Offset(cx, t),
                                    PanelHandle.TOP_RIGHT to Offset(r, t),
                                    PanelHandle.MID_LEFT to Offset(l, cy),
                                    PanelHandle.MID_RIGHT to Offset(r, cy),
                                    PanelHandle.BOTTOM_LEFT to Offset(l, b),
                                    PanelHandle.BOTTOM_CENTER to Offset(cx, b),
                                    PanelHandle.BOTTOM_RIGHT to Offset(r, b)
                                )
                                return candidates
                                    .map { (h, pt) -> h to hypot(pos.x - pt.x, pos.y - pt.y) }
                                    .filter { it.second <= handleHitRadiusPx }
                                    .minByOrNull { it.second }
                                    ?.first
                            }

                            val downNorm = toNorm(downPos)
                            val inPageBounds = downPos.x in (baseLeft - handleHitRadiusPx)..(baseLeft + fittedW + handleHitRadiusPx) &&
                                downPos.y in (baseTop - handleHitRadiusPx)..(baseTop + fittedH + handleHitRadiusPx)

                            if (!inPageBounds) return@awaitEachGesture

                            val selectedRect = curPanels.getOrNull(curSelected)
                            val hitHandle = if (selectedRect != null) findHitHandle(selectedRect, downPos) else null

                            val session: EditorDragSession = if (hitHandle != null && selectedRect != null) {
                                EditorDragSession.Resize(
                                    panelIndex = curSelected,
                                    handle = hitHandle,
                                    initialRect = selectedRect
                                )
                            } else if (selectedRect != null && selectedRect.contains(downNorm.x, downNorm.y)) {
                                EditorDragSession.Move(
                                    panelIndex = curSelected,
                                    initialRect = selectedRect,
                                    downScreenPos = downPos,
                                    wasAlreadySelected = true
                                )
                            } else {
                                val hitOtherIndex = curPanels.indices
                                    .filter { idx -> curPanels[idx].contains(downNorm.x, downNorm.y) }
                                    .minByOrNull { idx -> curPanels[idx].area }
                                if (hitOtherIndex != null) {
                                    EditorDragSession.Move(
                                        panelIndex = hitOtherIndex,
                                        initialRect = curPanels[hitOtherIndex],
                                        downScreenPos = downPos,
                                        wasAlreadySelected = false
                                    )
                                } else {
                                    EditorDragSession.Create(startNorm = downNorm)
                                }
                            }

                            var pastSlop = false
                            val touchSlop = viewConfiguration.touchSlop
                            var lastPos = downPos

                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == down.id }
                                    ?: event.changes.firstOrNull()
                                    ?: break

                                if (!change.pressed) {
                                    change.consume()
                                    break
                                }

                                lastPos = change.position
                                val dragScreenDelta = lastPos - downPos
                                if (!pastSlop && dragScreenDelta.getDistance() > touchSlop) {
                                    pastSlop = true
                                    if (session is EditorDragSession.Move && !session.wasAlreadySelected) {
                                        latestOnSelectPanel(session.panelIndex)
                                    }
                                }

                                if (pastSlop) {
                                    change.consume()
                                    when (session) {
                                        is EditorDragSession.Resize -> {
                                            val curNorm = toNorm(lastPos)
                                            val init = session.initialRect
                                            var l = init.left
                                            var t = init.top
                                            var r = init.right
                                            var b = init.bottom
                                            when (session.handle) {
                                                PanelHandle.TOP_LEFT -> {
                                                    l = curNorm.x.coerceIn(0f, r - minNormSize)
                                                    t = curNorm.y.coerceIn(0f, b - minNormSize)
                                                }
                                                PanelHandle.TOP_CENTER -> {
                                                    t = curNorm.y.coerceIn(0f, b - minNormSize)
                                                }
                                                PanelHandle.TOP_RIGHT -> {
                                                    r = curNorm.x.coerceIn(l + minNormSize, 1f)
                                                    t = curNorm.y.coerceIn(0f, b - minNormSize)
                                                }
                                                PanelHandle.MID_LEFT -> {
                                                    l = curNorm.x.coerceIn(0f, r - minNormSize)
                                                }
                                                PanelHandle.MID_RIGHT -> {
                                                    r = curNorm.x.coerceIn(l + minNormSize, 1f)
                                                }
                                                PanelHandle.BOTTOM_LEFT -> {
                                                    l = curNorm.x.coerceIn(0f, r - minNormSize)
                                                    b = curNorm.y.coerceIn(t + minNormSize, 1f)
                                                }
                                                PanelHandle.BOTTOM_CENTER -> {
                                                    b = curNorm.y.coerceIn(t + minNormSize, 1f)
                                                }
                                                PanelHandle.BOTTOM_RIGHT -> {
                                                    r = curNorm.x.coerceIn(l + minNormSize, 1f)
                                                    b = curNorm.y.coerceIn(t + minNormSize, 1f)
                                                }
                                            }
                                            draftPanelIndex = session.panelIndex
                                            draftPanelRect = NormalizedRect(l, t, r, b)
                                        }
                                        is EditorDragSession.Move -> {
                                            val init = session.initialRect
                                            val w = init.width.coerceAtLeast(minNormSize)
                                            val h = init.height.coerceAtLeast(minNormSize)
                                            val dxNorm = dragScreenDelta.x / fittedW
                                            val dyNorm = dragScreenDelta.y / fittedH
                                            val newL = (init.left + dxNorm).coerceIn(0f, (1f - w).coerceAtLeast(0f))
                                            val newT = (init.top + dyNorm).coerceIn(0f, (1f - h).coerceAtLeast(0f))
                                            draftPanelIndex = session.panelIndex
                                            draftPanelRect = NormalizedRect(
                                                left = newL,
                                                top = newT,
                                                right = (newL + w).coerceAtMost(1f),
                                                bottom = (newT + h).coerceAtMost(1f)
                                            )
                                        }
                                        is EditorDragSession.Create -> {
                                            val curNorm = toNorm(lastPos)
                                            draftCreateRect = NormalizedRect(
                                                left = min(session.startNorm.x, curNorm.x),
                                                top = min(session.startNorm.y, curNorm.y),
                                                right = max(session.startNorm.x, curNorm.x),
                                                bottom = max(session.startNorm.y, curNorm.y)
                                            )
                                        }
                                    }
                                }
                            }

                            if (!pastSlop) {
                                // Clean tap -> select tapped panel (prefer smallest containing panel)
                                val tapNorm = toNorm(lastPos)
                                val tappedIdx = curPanels.indices
                                    .filter { idx -> curPanels[idx].contains(tapNorm.x, tapNorm.y) }
                                    .minByOrNull { idx -> curPanels[idx].area }
                                if (tappedIdx != null) {
                                    latestOnSelectPanel(tappedIdx)
                                }
                            } else {
                                when (session) {
                                    is EditorDragSession.Resize,
                                    is EditorDragSession.Move -> {
                                        val committed = draftPanelRect
                                        val targetIdx = draftPanelIndex
                                        if (committed != null && targetIdx != null) {
                                            latestOnUpdatePanel(targetIdx, committed)
                                        }
                                    }
                                    is EditorDragSession.Create -> {
                                        val created = draftCreateRect
                                        if (created != null && created.width >= minNormSize && created.height >= minNormSize) {
                                            latestOnAddPanel(created)
                                        }
                                    }
                                }
                            }
                            draftPanelIndex = null
                            draftPanelRect = null
                            draftCreateRect = null
                        }
                    }
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    drawImage(
                        image = imageBitmap,
                        srcOffset = IntOffset.Zero,
                        srcSize = IntSize(imageBitmap.width, imageBitmap.height),
                        dstOffset = IntOffset(baseLeft.roundToInt(), baseTop.roundToInt()),
                        dstSize = IntSize(fittedW.roundToInt().coerceAtLeast(1), fittedH.roundToInt().coerceAtLeast(1)),
                        filterQuality = FilterQuality.High
                    )

                    // Draw unselected panels first, then selected panel on top
                    val renderOrder = panels.indices.sortedBy { if (it == selectedPanelIndex) 1 else 0 }
                    for (idx in renderOrder) {
                        val rect = if (draftPanelIndex == idx && draftPanelRect != null) {
                            draftPanelRect!!
                        } else {
                            panels[idx]
                        }
                        val isSelected = idx == selectedPanelIndex
                        val pLeft = baseLeft + rect.left * fittedW
                        val pTop = baseTop + rect.top * fittedH
                        val pW = (rect.width * fittedW).coerceAtLeast(4f)
                        val pH = (rect.height * fittedH).coerceAtLeast(4f)

                        val unselectedBorderColor = if (isEditingBubbles) EditorBubbleTeal else EditorPanelBlue
                        val borderColor = if (isSelected) EditorHandleRed else unselectedBorderColor
                        val fillAlpha = if (isSelected) 0.14f else 0.10f
                        val cornerPx = if (isEditingBubbles) 10.dp.toPx() else 4.dp.toPx()

                        drawRoundRect(
                            color = borderColor.copy(alpha = fillAlpha),
                            topLeft = Offset(pLeft, pTop),
                            size = Size(pW, pH),
                            cornerRadius = CornerRadius(cornerPx, cornerPx)
                        )
                        drawRoundRect(
                            color = borderColor,
                            topLeft = Offset(pLeft, pTop),
                            size = Size(pW, pH),
                            cornerRadius = CornerRadius(cornerPx, cornerPx),
                            style = Stroke(width = if (isSelected) 3.dp.toPx() else 2.2.dp.toPx())
                        )

                        // Panel number badge in top-left corner
                        val badgeLayout = textMeasurer.measure(
                            text = "${idx + 1}",
                            style = TextStyle(
                                color = Color.White,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold
                            )
                        )
                        val padH = 6.dp.toPx()
                        val padV = 3.dp.toPx()
                        val badgeW = badgeLayout.size.width + padH * 2f
                        val badgeH = badgeLayout.size.height + padV * 2f
                        val badgeX = pLeft + 6.dp.toPx()
                        val badgeY = pTop + 6.dp.toPx()
                        drawRoundRect(
                            color = if (isSelected) EditorHandleRed.copy(alpha = 0.90f) else Color(0xB80F172A),
                            topLeft = Offset(badgeX, badgeY),
                            size = Size(badgeW, badgeH),
                            cornerRadius = CornerRadius(6.dp.toPx(), 6.dp.toPx())
                        )
                        drawText(
                            textLayoutResult = badgeLayout,
                            topLeft = Offset(badgeX + padH, badgeY + padV)
                        )

                        // 8 circular red handles with white rings on the selected panel
                        if (isSelected) {
                            val cx = pLeft + pW * 0.5f
                            val cy = pTop + pH * 0.5f
                            val pRight = pLeft + pW
                            val pBottom = pTop + pH
                            val handleCenters = listOf(
                                Offset(pLeft, pTop),
                                Offset(cx, pTop),
                                Offset(pRight, pTop),
                                Offset(pLeft, cy),
                                Offset(pRight, cy),
                                Offset(pLeft, pBottom),
                                Offset(cx, pBottom),
                                Offset(pRight, pBottom)
                            )
                            val outerR = 11.dp.toPx()
                            val innerR = 8.dp.toPx()
                            for (center in handleCenters) {
                                drawCircle(
                                    color = Color.Black.copy(alpha = 0.35f),
                                    radius = outerR + 1.5.dp.toPx(),
                                    center = center
                                )
                                drawCircle(
                                    color = Color.White,
                                    radius = outerR,
                                    center = center
                                )
                                drawCircle(
                                    color = EditorHandleRed,
                                    radius = innerR,
                                    center = center
                                )
                            }
                        }
                    }

                    // Drag-to-create preview rectangle
                    draftCreateRect?.let { cr ->
                        val cLeft = baseLeft + cr.left * fittedW
                        val cTop = baseTop + cr.top * fittedH
                        val cW = (cr.width * fittedW).coerceAtLeast(2f)
                        val cH = (cr.height * fittedH).coerceAtLeast(2f)
                        drawRect(
                            color = EditorHandleRed.copy(alpha = 0.18f),
                            topLeft = Offset(cLeft, cTop),
                            size = Size(cW, cH)
                        )
                        drawRect(
                            color = Color.White,
                            topLeft = Offset(cLeft, cTop),
                            size = Size(cW, cH),
                            style = Stroke(
                                width = 2.5.dp.toPx(),
                                pathEffect = PathEffect.dashPathEffect(floatArrayOf(14f, 10f), 0f)
                            )
                        )
                    }
                }

                if (isRedetecting) {
                    Surface(
                        shape = CircleShape,
                        color = colorScheme.surface.copy(alpha = 0.92f),
                        modifier = Modifier.align(Alignment.Center)
                    ) {
                        CircularProgressIndicator(
                            color = colorScheme.primary,
                            modifier = Modifier.padding(14.dp).size(28.dp)
                        )
                    }
                }
            }
        }

        // Bottom editor controls deck (Material You dynamic colorScheme)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            val moveStep = 0.015f

            // Row 1: Left, Up, Down, Right
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                EditorActionPill(
                    label = stringResource(R.string.panel_editor_left),
                    enabled = hasSelection && !isRedetecting,
                    onClick = { onNudgeSelected(-moveStep, 0f) },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("panel_editor_left_button")
                )
                EditorActionPill(
                    label = stringResource(R.string.panel_editor_up),
                    enabled = hasSelection && !isRedetecting,
                    onClick = { onNudgeSelected(0f, -moveStep) },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("panel_editor_up_button")
                )
                EditorActionPill(
                    label = stringResource(R.string.panel_editor_down),
                    enabled = hasSelection && !isRedetecting,
                    onClick = { onNudgeSelected(0f, moveStep) },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("panel_editor_down_button")
                )
                EditorActionPill(
                    label = stringResource(R.string.panel_editor_right),
                    enabled = hasSelection && !isRedetecting,
                    onClick = { onNudgeSelected(moveStep, 0f) },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("panel_editor_right_button")
                )
            }

            // Row 2: Smaller, Bigger, Behind, Front
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                EditorActionPill(
                    label = stringResource(R.string.panel_editor_smaller),
                    enabled = hasSelection && !isRedetecting,
                    onClick = { onScaleSelected(0.90f) },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("panel_editor_smaller_button")
                )
                EditorActionPill(
                    label = stringResource(R.string.panel_editor_bigger),
                    enabled = hasSelection && !isRedetecting,
                    onClick = { onScaleSelected(1.11f) },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("panel_editor_bigger_button")
                )
                EditorActionPill(
                    label = stringResource(R.string.panel_editor_behind),
                    enabled = hasSelection && selectedPanelIndex > 0 && !isRedetecting,
                    onClick = { onMoveOrderSelected(-1) },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("panel_editor_behind_button")
                )
                EditorActionPill(
                    label = stringResource(R.string.panel_editor_front),
                    enabled = hasSelection && selectedPanelIndex < panels.lastIndex && !isRedetecting,
                    onClick = { onMoveOrderSelected(1) },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("panel_editor_front_button")
                )
            }

            // Row 3: Delete, Redetect
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                EditorActionPill(
                    label = stringResource(R.string.action_delete),
                    icon = Icons.Outlined.DeleteOutline,
                    iconTint = colorScheme.primary,
                    enabled = hasSelection && !isRedetecting,
                    onClick = onDeleteSelected,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("panel_editor_delete_button")
                )
                EditorActionPill(
                    label = stringResource(R.string.panel_editor_redetect),
                    icon = Icons.Outlined.Refresh,
                    iconTint = colorScheme.primary,
                    enabled = !isRedetecting,
                    onClick = onRedetect,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("panel_editor_redetect_button")
                )
            }

            // Row 4: Close & Save panels
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                EditorActionPill(
                    label = stringResource(R.string.action_close),
                    icon = Icons.Outlined.Close,
                    iconTint = colorScheme.onSecondaryContainer,
                    enabled = !isRedetecting,
                    onClick = onClose,
                    modifier = Modifier
                        .weight(0.9f)
                        .heightIn(min = 50.dp)
                        .testTag("panel_editor_close_button")
                )
                Button(
                    onClick = onSavePanels,
                    enabled = !isRedetecting,
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colorScheme.primary,
                        contentColor = colorScheme.onPrimary,
                        disabledContainerColor = colorScheme.primary.copy(alpha = 0.38f),
                        disabledContentColor = colorScheme.onPrimary.copy(alpha = 0.6f)
                    ),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                    modifier = Modifier
                        .weight(1.7f)
                        .height(50.dp)
                        .testTag("panel_editor_save_button")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Save,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(
                            if (isEditingBubbles) R.string.bubble_editor_save
                            else R.string.panel_editor_save
                        ),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
private fun EditorActionPill(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    icon: ImageVector? = null,
    iconTint: Color = MaterialTheme.colorScheme.primary
) {
    val colorScheme = MaterialTheme.colorScheme
    val contentAlpha = if (enabled) 1f else 0.38f
    Surface(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.heightIn(min = 48.dp),
        shape = RoundedCornerShape(14.dp),
        color = colorScheme.secondaryContainer.copy(alpha = if (enabled) 1f else 0.55f),
        border = BorderStroke(1.dp, colorScheme.outlineVariant)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = iconTint.copy(alpha = contentAlpha),
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = colorScheme.onSecondaryContainer.copy(alpha = contentAlpha),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
