package com.example.ui.reader

import android.graphics.Canvas
import android.graphics.Color as AndroidColor
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import com.example.ui.theme.WarmPaper
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Resolves the blank paper sheet color used for decorative filler pages and centered solo
 * pre-double pages: warm paper in standard themes, pure white in E-Ink mode.
 */
internal fun resolveFillerPaperColor(eInkMode: Boolean): Color =
    if (eInkMode) Color.White else WarmPaper

internal fun resolveFillerPaperColorArgb(eInkMode: Boolean): Int =
    resolveFillerPaperColor(eInkMode).toArgb()

/**
 * Draws a blank paper-colored filler page with a decorative comic speech bubble centered inside it.
 *
 * Visual spec:
 * - Paper-colored blank page sheet (no comic artwork).
 * - Centered large oval comic speech bubble: pure white fill, 3 dp black border, small tail at bottom.
 * - Centered bold black text at 18 sp.
 */
internal fun drawComicFillerPage(
    canvas: Canvas,
    pageLeft: Float,
    pageTop: Float,
    pageWidth: Float,
    pageHeight: Float,
    message: String,
    paperColorArgb: Int,
    density: Float,
    scaledDensity: Float,
    tailPointsLeft: Boolean = false,
    mirrored: Boolean = false
) {
    if (pageWidth <= 2f || pageHeight <= 2f) return

    canvas.save()
    canvas.clipRect(pageLeft, pageTop, pageLeft + pageWidth, pageTop + pageHeight)
    if (mirrored) {
        canvas.scale(-1f, 1f, pageLeft + pageWidth * 0.5f, pageTop)
    }

    // 1. Blank paper sheet background
    val paperPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = paperColorArgb
        style = Paint.Style.FILL
    }
    canvas.drawRect(pageLeft, pageTop, pageLeft + pageWidth, pageTop + pageHeight, paperPaint)

    if (message.isNotBlank()) {
        val safeDensity = density.coerceAtLeast(0.5f)
        val safeScaledDensity = scaledDensity.coerceAtLeast(0.5f)
        val borderWidthPx = 3f * safeDensity
        val textSizePx = 18f * safeScaledDensity

        val textPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = AndroidColor.BLACK
            textSize = textSizePx
            typeface = Typeface.DEFAULT_BOLD
            isSubpixelText = true
        }

        val maxBubbleW = (pageWidth - 20f * safeDensity).coerceAtLeast(pageWidth * 0.72f)
        val ovalW = (pageWidth * 0.84f)
            .coerceAtMost(maxBubbleW)
            .coerceAtLeast((pageWidth * 0.58f).coerceAtLeast(1f))

        val innerTextW = (ovalW * 0.72f).roundToInt().coerceAtLeast(1)
        val textLayout = StaticLayout.Builder
            .obtain(message, 0, message.length, textPaint, innerTextW)
            .setAlignment(Layout.Alignment.ALIGN_CENTER)
            .setIncludePad(false)
            .build()

        val tailHeightPx = (16f * safeDensity).coerceAtMost(pageHeight * 0.08f)
        val tailBaseHalfW = (10f * safeDensity).coerceAtMost(ovalW * 0.12f)
        val verticalPaddingPx = 42f * safeDensity
        val minOvalH = ovalW * 0.56f
        val maxOvalH = (pageHeight * 0.68f - tailHeightPx).coerceAtLeast(textLayout.height + 20f * safeDensity)
        val ovalH = max(textLayout.height + verticalPaddingPx, minOvalH)
            .coerceAtMost(maxOvalH)
            .coerceAtLeast(24f * safeDensity)

        val centerX = pageLeft + pageWidth * 0.5f
        val ovalCenterY = pageTop + pageHeight * 0.5f - tailHeightPx * 0.35f
        val ovalRect = RectF(
            centerX - ovalW * 0.5f,
            ovalCenterY - ovalH * 0.5f,
            centerX + ovalW * 0.5f,
            ovalCenterY + ovalH * 0.5f
        )

        val ovalPath = Path().apply {
            addOval(ovalRect, Path.Direction.CW)
        }

        // Small speech tail emerging smoothly from the bottom of the oval
        val tailAnchorX = centerX + if (tailPointsLeft) -ovalW * 0.06f else ovalW * 0.06f
        val tailTipX = tailAnchorX + if (tailPointsLeft) -10f * safeDensity else 10f * safeDensity
        val tailTopY = ovalRect.bottom - 8f * safeDensity
        val tailTipY = ovalRect.bottom + tailHeightPx
        val tailPath = Path().apply {
            moveTo(tailAnchorX - tailBaseHalfW, tailTopY)
            lineTo(tailTipX, tailTipY)
            lineTo(tailAnchorX + tailBaseHalfW, tailTopY)
            close()
        }

        val bubblePath = Path()
        if (!bubblePath.op(ovalPath, tailPath, Path.Op.UNION)) {
            bubblePath.set(ovalPath)
            bubblePath.addPath(tailPath)
        }

        // 2. Pure white speech bubble interior
        val bubbleFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = AndroidColor.WHITE
            style = Paint.Style.FILL
        }
        canvas.drawPath(bubblePath, bubbleFillPaint)

        // 3. Crisp 3 dp black comic outline around oval + tail
        val bubbleBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = AndroidColor.BLACK
            style = Paint.Style.STROKE
            strokeWidth = borderWidthPx
            strokeJoin = Paint.Join.ROUND
            strokeCap = Paint.Cap.ROUND
        }
        canvas.drawPath(bubblePath, bubbleBorderPaint)

        // 4. Centered bold 18 sp black text inside the oval
        val textX = centerX - textLayout.width * 0.5f
        val textY = ovalCenterY - textLayout.height * 0.5f
        canvas.save()
        canvas.translate(textX, textY)
        textLayout.draw(canvas)
        canvas.restore()
    }

    canvas.restore()
}
