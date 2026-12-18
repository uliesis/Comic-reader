package com.example.ui.reader

import android.graphics.Bitmap
import androidx.compose.ui.graphics.Color
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Extracts the predominant visible color from a comic page bitmap (or a two-page spread)
 * using fast 3-bit quantized RGB histogram bucketing (512 bins) with exact channel averaging
 * inside the winning bucket.
 */
object PageDominantColorExtractor {

    private const val SAMPLE_COLS = 24
    private const val SAMPLE_ROWS = 32
    private const val BIN_COUNT = 512 // 8 x 8 x 8 RGB bins
    private const val BORDER_FRACTION = 0.12f
    private const val BORDER_WEIGHT = 1.25f
    private const val INTERIOR_WEIGHT = 1.0f

    fun extractPredominantColor(
        primaryBitmap: Bitmap?,
        secondaryBitmap: Bitmap? = null
    ): Color? {
        val validBitmaps = buildList {
            primaryBitmap?.takeIf { !it.isRecycled && it.width > 0 && it.height > 0 }?.let(::add)
            secondaryBitmap?.takeIf { !it.isRecycled && it.width > 0 && it.height > 0 }?.let(::add)
        }
        if (validBitmaps.isEmpty()) return null

        val weights = FloatArray(BIN_COUNT)
        val sumR = FloatArray(BIN_COUNT)
        val sumG = FloatArray(BIN_COUNT)
        val sumB = FloatArray(BIN_COUNT)
        var totalWeight = 0f

        for (bmp in validBitmaps) {
            val w = bmp.width
            val h = bmp.height
            val cols = SAMPLE_COLS.coerceAtMost(w)
            val rows = SAMPLE_ROWS.coerceAtMost(h)
            val stepX = max(1f, w.toFloat() / cols.toFloat())
            val stepY = max(1f, h.toFloat() / rows.toFloat())
            val borderX = w * BORDER_FRACTION
            val borderY = h * BORDER_FRACTION

            for (row in 0 until rows) {
                val y = ((row + 0.5f) * stepY).toInt().coerceIn(0, h - 1)
                val isBorderY = y < borderY || y > (h - borderY)
                for (col in 0 until cols) {
                    val x = ((col + 0.5f) * stepX).toInt().coerceIn(0, w - 1)
                    val pixel = try {
                        bmp.getPixel(x, y)
                    } catch (_: Throwable) {
                        continue
                    }
                    val alpha = (pixel ushr 24) and 0xFF
                    if (alpha < 128) continue

                    val r = (pixel ushr 16) and 0xFF
                    val g = (pixel ushr 8) and 0xFF
                    val b = pixel and 0xFF
                    val bin = ((r ushr 5) shl 6) or ((g ushr 5) shl 3) or (b ushr 5)

                    val isBorder = isBorderY || x < borderX || x > (w - borderX)
                    val sampleWeight = if (isBorder) BORDER_WEIGHT else INTERIOR_WEIGHT

                    weights[bin] += sampleWeight
                    sumR[bin] += r * sampleWeight
                    sumG[bin] += g * sampleWeight
                    sumB[bin] += b * sampleWeight
                    totalWeight += sampleWeight
                }
            }
        }

        if (totalWeight <= 0f) return null

        var bestBin = -1
        var bestWeight = -1f
        for (i in 0 until BIN_COUNT) {
            val w = weights[i]
            if (w > bestWeight) {
                bestWeight = w
                bestBin = i
            }
        }
        if (bestBin < 0 || bestWeight <= 0f) return null

        val avgR = (sumR[bestBin] / bestWeight).roundToInt().coerceIn(0, 255)
        val avgG = (sumG[bestBin] / bestWeight).roundToInt().coerceIn(0, 255)
        val avgB = (sumB[bestBin] / bestWeight).roundToInt().coerceIn(0, 255)
        return Color(red = avgR, green = avgG, blue = avgB)
    }
}
