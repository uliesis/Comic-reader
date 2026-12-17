package com.example.ui.reader

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import com.example.data.translation.TranslatedPageOverlay
import com.example.data.translation.TranslatedTextBlock
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Lightweight frame-cached layout engine that draws translated comic text blocks directly
 * inside the original speech balloon / caption bounding boxes, painting out the original glyphs
 * with the sampled predominant background color.
 */
class TranslatedOverlayPainter {

    private data class LayoutCacheKey(
        val text: String,
        val widthPx: Int,
        val heightPx: Int,
        val textColorArgb: Int
    )

    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val rectF = RectF()
    private val baseTextPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
    }

    private val layoutCache = object : LinkedHashMap<LayoutCacheKey, StaticLayout>(48, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<LayoutCacheKey, StaticLayout>?): Boolean {
            return size > 64
        }
    }

    fun drawOverlay(
        canvas: Canvas,
        overlay: TranslatedPageOverlay,
        pageLeft: Float,
        pageTop: Float,
        pageWidth: Float,
        pageHeight: Float,
        eInkMode: Boolean = false
    ) {
        if (overlay.blocks.isEmpty() || pageWidth <= 1f || pageHeight <= 1f) return
        for (block in overlay.blocks) {
            drawBlock(
                canvas = canvas,
                block = block,
                pageLeft = pageLeft,
                pageTop = pageTop,
                pageWidth = pageWidth,
                pageHeight = pageHeight,
                eInkMode = eInkMode
            )
        }
    }

    private fun drawBlock(
        canvas: Canvas,
        block: TranslatedTextBlock,
        pageLeft: Float,
        pageTop: Float,
        pageWidth: Float,
        pageHeight: Float,
        eInkMode: Boolean
    ) {
        val bx = pageLeft + block.normBounds.left * pageWidth
        val by = pageTop + block.normBounds.top * pageHeight
        val bw = (block.normBounds.width * pageWidth).coerceAtLeast(4f)
        val bh = (block.normBounds.height * pageHeight).coerceAtLeast(4f)

        val cornerRadius = if (eInkMode) {
            0f
        } else {
            min(bw, bh) * 0.16f
        }

        // 1. Cover original text with sampled predominant background color
        bgPaint.color = block.backgroundColorArgb
        rectF.set(bx, by, bx + bw, by + bh)
        if (cornerRadius > 0.5f) {
            canvas.drawRoundRect(rectF, cornerRadius, cornerRadius, bgPaint)
        } else {
            canvas.drawRect(rectF, bgPaint)
        }

        // 2. Render auto-fitted translated text centered cleanly inside the same bounding box
        val text = block.translatedText.trim()
        if (text.isEmpty()) return

        val padX = (bw * 0.045f).coerceIn(2f, 12f)
        val padY = (bh * 0.035f).coerceIn(1f, 8f)
        val availW = (bw - padX * 2f).roundToInt().coerceAtLeast(4)
        val availH = (bh - padY * 2f).roundToInt().coerceAtLeast(4)

        val cacheKey = LayoutCacheKey(
            text = text,
            widthPx = availW,
            heightPx = availH,
            textColorArgb = block.textColorArgb
        )
        val layout = layoutCache[cacheKey] ?: buildFittedLayout(
            text = text,
            availW = availW,
            availH = availH,
            textColorArgb = block.textColorArgb
        ).also { layoutCache[cacheKey] = it }

        val topOffset = by + padY + ((availH - layout.height).coerceAtLeast(0) * 0.5f)
        val saveCount = canvas.save()
        canvas.clipRect(bx, by, bx + bw, by + bh)
        canvas.translate(bx + padX, topOffset)
        layout.draw(canvas)
        canvas.restoreToCount(saveCount)
    }

    private fun buildFittedLayout(
        text: String,
        availW: Int,
        availH: Int,
        textColorArgb: Int
    ): StaticLayout {
        val minTextPx = 6f
        val maxTextPx = max(minTextPx, min(availH * 0.78f, availW * 0.55f))

        var lo = minTextPx
        var hi = maxTextPx
        var bestSize = minTextPx

        val measurePaint = TextPaint(baseTextPaint).apply {
            color = textColorArgb
        }

        for (step in 0 until 12) {
            val mid = (lo + hi) * 0.5f
            measurePaint.textSize = mid
            val candidate = createStaticLayout(text, measurePaint, availW)
            val fitsHeight = candidate.height <= availH
            val fitsLines = (0 until candidate.lineCount).all { lineIdx ->
                candidate.getLineWidth(lineIdx) <= availW + 1f
            }
            if (fitsHeight && fitsLines) {
                bestSize = mid
                lo = mid + 0.35f
            } else {
                hi = mid - 0.35f
            }
            if (hi - lo < 0.4f) break
        }

        measurePaint.textSize = bestSize
        return createStaticLayout(text, measurePaint, availW)
    }

    private fun createStaticLayout(
        text: String,
        paint: TextPaint,
        widthPx: Int
    ): StaticLayout {
        return StaticLayout.Builder.obtain(text, 0, text.length, paint, widthPx.coerceAtLeast(1))
            .setAlignment(Layout.Alignment.ALIGN_CENTER)
            .setIncludePad(false)
            .setLineSpacing(0f, 0.96f)
            .build()
    }
}
