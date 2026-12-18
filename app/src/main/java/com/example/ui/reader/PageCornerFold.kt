package com.example.ui.reader

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import kotlin.math.min

enum class FoldCorner {
    TOP_RIGHT,
    TOP_LEFT
}

/**
 * Computes the visual dog-ear triangle side length for a rendered page of dimensions [pageWidth] x [pageHeight].
 */
internal fun computePageFoldSizePx(
    pageWidth: Float,
    pageHeight: Float,
    minFoldPx: Float,
    maxFoldPx: Float
): Float {
    val ref = min(pageWidth, pageHeight).coerceAtLeast(1f)
    return (ref * 0.088f).coerceIn(minFoldPx, maxFoldPx)
}

/**
 * Builds the outer corner triangle that should be cut away (via ClipOp.Difference) from the
 * underlying page bitmap so the bent corner reveals the reader background underneath.
 */
internal fun buildCornerCutoutPath(
    pageRect: Rect,
    corner: FoldCorner,
    foldSizePx: Float
): Path {
    val maxS = min(pageRect.width * 0.45f, pageRect.height * 0.45f).coerceAtLeast(0f)
    val s = foldSizePx.coerceIn(0f, maxS)
    return Path().apply {
        when (corner) {
            FoldCorner.TOP_RIGHT -> {
                moveTo(pageRect.right - s - 0.5f, pageRect.top - 0.5f)
                lineTo(pageRect.right + 0.5f, pageRect.top - 0.5f)
                lineTo(pageRect.right + 0.5f, pageRect.top + s + 0.5f)
                close()
            }
            FoldCorner.TOP_LEFT -> {
                moveTo(pageRect.left - 0.5f, pageRect.top - 0.5f)
                lineTo(pageRect.left + s + 0.5f, pageRect.top - 0.5f)
                lineTo(pageRect.left - 0.5f, pageRect.top + s + 0.5f)
                close()
            }
        }
    }
}

/**
 * Maps a tap in viewport pixel coordinates into the underlying canvas coordinate space when
 * the canvas has a centered graphicsLayer scale & offset applied.
 */
internal fun mapViewportTapToCanvasSpace(
    tapOffset: Offset,
    viewportWidth: Float,
    viewportHeight: Float,
    scale: Float,
    offset: Offset
): Offset {
    val safeScale = scale.coerceAtLeast(0.01f)
    val cx = viewportWidth * 0.5f
    val cy = viewportHeight * 0.5f
    return Offset(
        x = cx + (tapOffset.x - offset.x - cx) / safeScale,
        y = cy + (tapOffset.y - offset.y - cy) / safeScale
    )
}

/**
 * Returns true if [point] lies strictly within the rendered [pageRect] AND within [hitSizePx]
 * of the target outer [corner]. Never matches screen space outside [pageRect].
 */
internal fun hitTestCornerFold(
    point: Offset,
    pageRect: Rect,
    corner: FoldCorner,
    hitSizePx: Float
): Boolean {
    if (pageRect.width <= 4f || pageRect.height <= 4f || hitSizePx <= 0f) return false
    if (point.x !in pageRect.left..pageRect.right || point.y !in pageRect.top..pageRect.bottom) {
        return false
    }
    val effHitW = min(hitSizePx, pageRect.width * 0.36f)
    val effHitH = min(hitSizePx, pageRect.height * 0.32f)
    return when (corner) {
        FoldCorner.TOP_RIGHT -> {
            point.x >= pageRect.right - effHitW && point.y <= pageRect.top + effHitH
        }
        FoldCorner.TOP_LEFT -> {
            point.x <= pageRect.left + effHitW && point.y <= pageRect.top + effHitH
        }
    }
}

/**
 * Renders a realistic folded paper dog-ear corner flap onto the rendered page.
 * Pair with [buildCornerCutoutPath] + `clipPath(..., ClipOp.Difference)` around the page bitmap
 * so the corner genuinely bends inward and exposes the background behind it.
 */
internal fun DrawScope.drawPageCornerDogEar(
    pageRect: Rect,
    corner: FoldCorner,
    foldProgress: Float,
    accentColor: Color,
    eInkMode: Boolean
) {
    val clampedProgress = foldProgress.coerceIn(0f, 1f)
    if (clampedProgress <= 0.01f || pageRect.width <= 8f || pageRect.height <= 8f) return

    val maxFoldPx = 44.dp.toPx()
    val minFoldPx = 20.dp.toPx()
    val baseFold = computePageFoldSizePx(pageRect.width, pageRect.height, minFoldPx, maxFoldPx)
    val s = baseFold * clampedProgress

    val creaseTop: Offset
    val creaseSide: Offset
    val foldedTip: Offset
    val shadowDx: Float
    val shadowDy: Float

    when (corner) {
        FoldCorner.TOP_RIGHT -> {
            creaseTop = Offset(pageRect.right - s, pageRect.top)
            creaseSide = Offset(pageRect.right, pageRect.top + s)
            foldedTip = Offset(pageRect.right - s, pageRect.top + s)
            shadowDx = -2.8.dp.toPx() * clampedProgress
            shadowDy = 4.2.dp.toPx() * clampedProgress
        }
        FoldCorner.TOP_LEFT -> {
            creaseTop = Offset(pageRect.left + s, pageRect.top)
            creaseSide = Offset(pageRect.left, pageRect.top + s)
            foldedTip = Offset(pageRect.left + s, pageRect.top + s)
            shadowDx = 2.8.dp.toPx() * clampedProgress
            shadowDy = 4.2.dp.toPx() * clampedProgress
        }
    }

    if (!eInkMode) {
        val softShadowPath = Path().apply {
            moveTo(creaseTop.x, creaseTop.y)
            lineTo(creaseSide.x, creaseSide.y)
            lineTo(foldedTip.x + shadowDx, foldedTip.y + shadowDy)
            close()
        }
        drawPath(
            path = softShadowPath,
            color = Color.Black.copy(alpha = 0.24f * clampedProgress),
            style = Fill
        )
    }

    val flapPath = Path().apply {
        moveTo(creaseTop.x, creaseTop.y)
        lineTo(creaseSide.x, creaseSide.y)
        lineTo(foldedTip.x, foldedTip.y)
        close()
    }

    if (eInkMode) {
        drawPath(
            path = flapPath,
            color = Color(0xFFF3F3F3),
            style = Fill
        )
        drawPath(
            path = flapPath,
            color = Color.Black,
            style = Stroke(width = 1.6.dp.toPx())
        )
    } else {
        val flapBrush = when (corner) {
            FoldCorner.TOP_RIGHT -> Brush.linearGradient(
                colors = listOf(Color(0xFFFCF8EF), Color(0xFFE7DFCB), Color(0xFFD6CCB3)),
                start = foldedTip,
                end = Offset((creaseTop.x + creaseSide.x) * 0.5f, (creaseTop.y + creaseSide.y) * 0.5f)
            )
            FoldCorner.TOP_LEFT -> Brush.linearGradient(
                colors = listOf(Color(0xFFFCF8EF), Color(0xFFE7DFCB), Color(0xFFD6CCB3)),
                start = foldedTip,
                end = Offset((creaseTop.x + creaseSide.x) * 0.5f, (creaseTop.y + creaseSide.y) * 0.5f)
            )
        }
        drawPath(path = flapPath, brush = flapBrush, style = Fill)

        // Subtle bookmark accent sheen on the folded paper underside so it's unmistakable on white paper too
        drawPath(
            path = flapPath,
            color = accentColor.copy(alpha = 0.16f * clampedProgress),
            style = Fill
        )

        // Crisp paper fold border + subtle crease shadow along the fold edge
        drawPath(
            path = flapPath,
            color = Color.Black.copy(alpha = 0.22f * clampedProgress),
            style = Stroke(width = 1.dp.toPx())
        )
        drawLine(
            color = accentColor.copy(alpha = 0.72f * clampedProgress),
            start = creaseTop,
            end = creaseSide,
            strokeWidth = 1.6.dp.toPx(),
            cap = StrokeCap.Round
        )
    }
}

/**
 * Draws a compact dog-ear corner marker badge at the top-right corner of thumbnail cards.
 */
internal fun DrawScope.drawCompactCornerBookmarkBadge(
    cardSize: Size,
    accentColor: Color,
    cutoutBackgroundColor: Color,
    eInkMode: Boolean
) {
    val s = min(cardSize.width, cardSize.height).coerceAtLeast(12f) * 0.26f
    val r = cardSize.width
    val cutout = Path().apply {
        moveTo(r - s, 0f)
        lineTo(r, 0f)
        lineTo(r, s)
        close()
    }
    drawPath(path = cutout, color = cutoutBackgroundColor, style = Fill)

    val flap = Path().apply {
        moveTo(r - s, 0f)
        lineTo(r, s)
        lineTo(r - s, s)
        close()
    }
    drawPath(
        path = flap,
        color = if (eInkMode) Color.White else accentColor,
        style = Fill
    )
    drawPath(
        path = flap,
        color = if (eInkMode) Color.Black else Color.Black.copy(alpha = 0.28f),
        style = Stroke(width = 1.dp.toPx())
    )
}
