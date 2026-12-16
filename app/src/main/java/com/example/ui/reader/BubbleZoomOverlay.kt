package com.example.ui.reader

import android.graphics.Bitmap
import android.graphics.RectF
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.example.data.vision.BubbleCornerStyle
import com.example.data.vision.DetectedBubble
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

data class DisplayedPageSlot(
    val pageIndex: Int,
    val bitmap: Bitmap,
    val imageBitmap: ImageBitmap,
    val screenRect: RectF
)

@Immutable
data class ActiveBubblePopup(
    val pageIndex: Int,
    val bubble: DetectedBubble,
    val imageBitmap: ImageBitmap,
    val originRect: RectF,
    val targetRect: RectF
)

data class BubbleSlotHit(
    val slot: DisplayedPageSlot,
    val normX: Float,
    val normY: Float
)

internal fun findDisplayedSlotForTap(
    tapOffset: Offset,
    slots: List<DisplayedPageSlot>,
    edgeSlopPx: Float = 16f
): BubbleSlotHit? {
    if (slots.isEmpty()) return null

    // Exact containment first
    val direct = slots.firstOrNull { slot ->
        val r = slot.screenRect
        r.width() > 1f && r.height() > 1f &&
            tapOffset.x >= r.left && tapOffset.x <= r.right &&
            tapOffset.y >= r.top && tapOffset.y <= r.bottom
    }
    if (direct != null) {
        val r = direct.screenRect
        return BubbleSlotHit(
            slot = direct,
            normX = ((tapOffset.x - r.left) / r.width()).coerceIn(0f, 1f),
            normY = ((tapOffset.y - r.top) / r.height()).coerceIn(0f, 1f)
        )
    }

    // Fallback within edgeSlopPx
    val near = slots.firstOrNull { slot ->
        val r = slot.screenRect
        r.width() > 1f && r.height() > 1f &&
            tapOffset.x >= r.left - edgeSlopPx && tapOffset.x <= r.right + edgeSlopPx &&
            tapOffset.y >= r.top - edgeSlopPx && tapOffset.y <= r.bottom + edgeSlopPx
    } ?: return null

    val r = near.screenRect
    return BubbleSlotHit(
        slot = near,
        normX = ((tapOffset.x - r.left) / r.width()).coerceIn(0f, 1f),
        normY = ((tapOffset.y - r.top) / r.height()).coerceIn(0f, 1f)
    )
}

internal fun computeBubbleOriginRect(
    slotRect: RectF,
    bubbleBounds: com.example.model.NormalizedRect
): RectF {
    val w = slotRect.width().coerceAtLeast(1f)
    val h = slotRect.height().coerceAtLeast(1f)
    return RectF(
        slotRect.left + bubbleBounds.left * w,
        slotRect.top + bubbleBounds.top * h,
        slotRect.left + bubbleBounds.right * w,
        slotRect.top + bubbleBounds.bottom * h
    )
}

internal fun computeBubblePopupTargetRect(
    originRect: RectF,
    viewportW: Float,
    viewportH: Float,
    marginPx: Float,
    preferredZoom: Float
): RectF {
    val safeMargin = marginPx.coerceIn(0f, min(viewportW, viewportH) * 0.18f)
    val origW = originRect.width().coerceAtLeast(16f)
    val origH = originRect.height().coerceAtLeast(16f)

    val maxW = (viewportW - safeMargin * 2f).coerceAtLeast(origW)
    val maxH = (viewportH - safeMargin * 2f).coerceAtLeast(origH)
    val maxFitScale = min(maxW / origW, maxH / origH).coerceAtLeast(1f)

    val baseZoom = preferredZoom.coerceIn(1.8f, 2.8f)
    // Ensure very small dialogue bubbles still enlarge cleanly enough to read comfortably
    val minReadableW = min(viewportW * 0.56f, maxW)
    val readableScale = if (origW < minReadableW) {
        (minReadableW / origW).coerceAtMost(3.25f)
    } else {
        baseZoom
    }
    val finalScale = max(baseZoom, readableScale)
        .coerceAtMost(min(3.4f, maxFitScale))
        .coerceAtLeast(1f)

    val targetW = (origW * finalScale).coerceAtMost(maxW)
    val targetH = (origH * finalScale).coerceAtMost(maxH)

    val minLeft = safeMargin
    val maxLeft = (viewportW - safeMargin - targetW).coerceAtLeast(minLeft)
    val minTop = safeMargin
    val maxTop = (viewportH - safeMargin - targetH).coerceAtLeast(minTop)

    val desiredLeft = (originRect.centerX() - targetW * 0.5f).coerceIn(minLeft, maxLeft)
    val desiredTop = (originRect.centerY() - targetH * 0.5f).coerceIn(minTop, maxTop)

    return RectF(desiredLeft, desiredTop, desiredLeft + targetW, desiredTop + targetH)
}

internal fun RectF.containsPoint(point: Offset, paddingPx: Float = 0f): Boolean {
    return point.x >= left - paddingPx &&
        point.x <= right + paddingPx &&
        point.y >= top - paddingPx &&
        point.y <= bottom + paddingPx
}

@Composable
internal fun BubbleZoomPopupOverlay(
    popup: ActiveBubblePopup?,
    isVisible: Boolean,
    eInkMode: Boolean,
    activeColorFilter: ColorFilter?,
    closeContentDescription: String,
    onDismissFinished: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (popup == null) return
    val density = LocalDensity.current
    val progress = remember(popup) { Animatable(0f) }

    LaunchedEffect(popup, isVisible, eInkMode) {
        if (isVisible) {
            if (eInkMode) {
                progress.snapTo(1f)
            } else {
                progress.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(durationMillis = 200, easing = FastOutSlowInEasing)
                )
            }
        } else {
            if (eInkMode) {
                progress.snapTo(0f)
            } else {
                progress.animateTo(
                    targetValue = 0f,
                    animationSpec = tween(durationMillis = 150, easing = FastOutSlowInEasing)
                )
            }
            onDismissFinished()
        }
    }

    val p = progress.value.coerceIn(0f, 1f)
    val curLeft = popup.originRect.left + (popup.targetRect.left - popup.originRect.left) * p
    val curTop = popup.originRect.top + (popup.targetRect.top - popup.originRect.top) * p
    val curW = (popup.originRect.width() + (popup.targetRect.width() - popup.originRect.width()) * p)
        .coerceAtLeast(1f)
    val curH = (popup.originRect.height() + (popup.targetRect.height() - popup.originRect.height()) * p)
        .coerceAtLeast(1f)

    val cornerShape = if (popup.bubble.cornerStyle == BubbleCornerStyle.RECTANGULAR) {
        RoundedCornerShape(8.dp)
    } else {
        RoundedCornerShape(18.dp)
    }
    val curWidthDp = with(density) { curW.toDp() }
    val curHeightDp = with(density) { curH.toDp() }
    val shadowPx = if (eInkMode) 0f else with(density) { (18.dp * p).toPx() }
    val borderWidth = if (eInkMode) 2.dp else 0.75.dp
    val borderColor = if (eInkMode) {
        Color.Black
    } else {
        Color.Black.copy(alpha = 0.22f * p)
    }

    val bmpW = popup.imageBitmap.width.coerceAtLeast(1)
    val bmpH = popup.imageBitmap.height.coerceAtLeast(1)
    val srcX = (popup.bubble.bounds.left * bmpW).roundToInt().coerceIn(0, bmpW - 1)
    val srcY = (popup.bubble.bounds.top * bmpH).roundToInt().coerceIn(0, bmpH - 1)
    val srcR = (popup.bubble.bounds.right * bmpW).roundToInt().coerceIn(srcX + 1, bmpW)
    val srcB = (popup.bubble.bounds.bottom * bmpH).roundToInt().coerceIn(srcY + 1, bmpH)
    val srcW = (srcR - srcX).coerceAtLeast(1)
    val srcH = (srcB - srcY).coerceAtLeast(1)

    Box(modifier = modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .offset { IntOffset(curLeft.roundToInt(), curTop.roundToInt()) }
                .size(width = curWidthDp, height = curHeightDp)
                .graphicsLayer {
                    shadowElevation = shadowPx
                    shape = cornerShape
                    clip = true
                    ambientShadowColor = Color.Black.copy(alpha = 0.65f)
                    spotShadowColor = Color.Black.copy(alpha = 0.80f)
                }
                .border(width = borderWidth, color = borderColor, shape = cornerShape)
                .semantics { contentDescription = closeContentDescription }
                .testTag("bubble_zoom_popup_card")
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val dstW = size.width.roundToInt().coerceAtLeast(1)
                val dstH = size.height.roundToInt().coerceAtLeast(1)
                if (abs(dstW) > 0 && abs(dstH) > 0) {
                    drawImage(
                        image = popup.imageBitmap,
                        srcOffset = IntOffset(srcX, srcY),
                        srcSize = IntSize(srcW, srcH),
                        dstOffset = IntOffset.Zero,
                        dstSize = IntSize(dstW, dstH),
                        filterQuality = FilterQuality.High,
                        colorFilter = activeColorFilter
                    )
                }
            }
        }
    }
}
