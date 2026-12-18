package com.example.ui.reader

import android.graphics.Bitmap
import android.graphics.Color
import com.example.model.NormalizedRect
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Non-destructive automatic page margin detector.
 *
 * Computes normalized content bounds in [0..1] original-page coordinates so the reader can
 * visually trim uniform outer borders (white, cream, black, or solid scan margins) without
 * mutating the source Bitmap or shifting Panel-by-Panel, Bubble Zoom, or OCR coordinates.
 */
object PageMarginCropDetector {

    val FULL_PAGE_BOUNDS = NormalizedRect(0f, 0f, 1f, 1f)

    private const val MAX_ANALYSIS_DIM = 240
    private const val MAX_CROP_FRACTION = 0.18f
    private const val MIN_MEANINGFUL_CROP = 0.015f
    private const val MIN_REMAINING_SPAN = 0.64f
    private const val SAFETY_PADDING = 0.008f
    private const val COLOR_TOLERANCE = 26
    private const val MAX_NON_MARGIN_RATIO = 0.015f

    fun isEffectivelyCropped(rect: NormalizedRect): Boolean {
        return rect.left > 0.004f ||
            rect.top > 0.004f ||
            rect.right < 0.996f ||
            rect.bottom < 0.996f
    }

    fun detectContentBounds(
        bitmap: Bitmap?,
        preserveLeftEdge: Boolean = false,
        preserveRightEdge: Boolean = false
    ): NormalizedRect {
        if (bitmap == null || bitmap.isRecycled) return FULL_PAGE_BOUNDS
        val srcW = bitmap.width
        val srcH = bitmap.height
        if (srcW < 16 || srcH < 16) return FULL_PAGE_BOUNDS

        val maxDim = max(srcW, srcH)
        val scale = if (maxDim > MAX_ANALYSIS_DIM) MAX_ANALYSIS_DIM.toFloat() / maxDim.toFloat() else 1f
        val w = (srcW * scale).roundToInt().coerceAtLeast(16)
        val h = (srcH * scale).roundToInt().coerceAtLeast(16)

        val workingBitmap: Bitmap
        val createdTemp: Boolean
        if (w == srcW && h == srcH) {
            workingBitmap = bitmap
            createdTemp = false
        } else {
            workingBitmap = try {
                Bitmap.createScaledBitmap(bitmap, w, h, true)
            } catch (_: Throwable) {
                return FULL_PAGE_BOUNDS
            }
            createdTemp = workingBitmap !== bitmap
        }

        return try {
            val pixels = IntArray(w * h)
            workingBitmap.getPixels(pixels, 0, w, 0, 0, w, h)
            detectFromPixels(
                pixels = pixels,
                width = w,
                height = h,
                preserveLeftEdge = preserveLeftEdge,
                preserveRightEdge = preserveRightEdge
            )
        } catch (_: Throwable) {
            FULL_PAGE_BOUNDS
        } finally {
            if (createdTemp && !workingBitmap.isRecycled) {
                workingBitmap.recycle()
            }
        }
    }

    private const val MAX_NEUTRAL_CHROMA = 46

    private fun isNeutralMarginColor(color: Int): Boolean {
        val r = Color.red(color)
        val g = Color.green(color)
        val b = Color.blue(color)
        val maxC = max(r, max(g, b))
        val minC = min(r, min(g, b))
        return (maxC - minC) <= MAX_NEUTRAL_CHROMA
    }

    private fun colorsClose(c1: Int, c2: Int): Boolean {
        return abs(Color.red(c1) - Color.red(c2)) <= COLOR_TOLERANCE &&
            abs(Color.green(c1) - Color.green(c2)) <= COLOR_TOLERANCE &&
            abs(Color.blue(c1) - Color.blue(c2)) <= COLOR_TOLERANCE
    }

    internal fun detectFromPixels(
        pixels: IntArray,
        width: Int,
        height: Int,
        preserveLeftEdge: Boolean = false,
        preserveRightEdge: Boolean = false
    ): NormalizedRect {
        if (width < 16 || height < 16 || pixels.size < width * height) {
            return FULL_PAGE_BOUNDS
        }

        val maxTrimX = (width * MAX_CROP_FRACTION).roundToInt().coerceAtLeast(1)
        val maxTrimY = (height * MAX_CROP_FRACTION).roundToInt().coerceAtLeast(1)

        val topColor = medianRowColor(pixels, width, row = 0)
        val bottomColor = medianRowColor(pixels, width, row = height - 1)
        val leftColor = medianColColor(pixels, width, height, col = 0)
        val rightColor = medianColColor(pixels, width, height, col = width - 1)

        val rawTop = scanTopMargin(pixels, width, height, maxTrimY, topColor)
        val rawBottom = scanBottomMargin(pixels, width, height, maxTrimY, bottomColor)
        val rawLeft = if (preserveLeftEdge) 0 else scanLeftMargin(pixels, width, height, maxTrimX, leftColor)
        val rawRight = if (preserveRightEdge) 0 else scanRightMargin(pixels, width, height, maxTrimX, rightColor)

        fun isConfirmedMargin(
            trim: Int,
            color: Int,
            other1Trim: Int,
            other1Color: Int,
            other2Trim: Int,
            other2Color: Int,
            other3Trim: Int,
            other3Color: Int
        ): Boolean {
            if (trim <= 0) return false
            if (isNeutralMarginColor(color)) return true
            return (other1Trim > 0 && colorsClose(color, other1Color)) ||
                (other2Trim > 0 && colorsClose(color, other2Color)) ||
                (other3Trim > 0 && colorsClose(color, other3Color))
        }

        val topTrim = if (isConfirmedMargin(rawTop, topColor, rawBottom, bottomColor, rawLeft, leftColor, rawRight, rightColor)) rawTop else 0
        val bottomTrim = if (isConfirmedMargin(rawBottom, bottomColor, rawTop, topColor, rawLeft, leftColor, rawRight, rightColor)) rawBottom else 0
        val leftTrim = if (isConfirmedMargin(rawLeft, leftColor, rawRight, rightColor, rawTop, topColor, rawBottom, bottomColor)) rawLeft else 0
        val rightTrim = if (isConfirmedMargin(rawRight, rightColor, rawLeft, leftColor, rawTop, topColor, rawBottom, bottomColor)) rawRight else 0

        var leftFrac = leftTrim.toFloat() / width.toFloat()
        var topFrac = topTrim.toFloat() / height.toFloat()
        var rightFrac = 1f - (rightTrim.toFloat() / width.toFloat())
        var bottomFrac = 1f - (bottomTrim.toFloat() / height.toFloat())

        // Apply slight outward safety padding so thin panel ink frames are never clipped
        if (leftFrac > 0f) leftFrac = (leftFrac - SAFETY_PADDING).coerceAtLeast(0f)
        if (topFrac > 0f) topFrac = (topFrac - SAFETY_PADDING).coerceAtLeast(0f)
        if (rightFrac < 1f) rightFrac = (rightFrac + SAFETY_PADDING).coerceAtMost(1f)
        if (bottomFrac < 1f) bottomFrac = (bottomFrac + SAFETY_PADDING).coerceAtMost(1f)

        val trimmedLeft = leftFrac
        val trimmedTop = topFrac
        val trimmedRight = 1f - rightFrac
        val trimmedBottom = 1f - bottomFrac

        val maxSideTrim = max(max(trimmedLeft, trimmedRight), max(trimmedTop, trimmedBottom))
        if (maxSideTrim < MIN_MEANINGFUL_CROP) {
            return FULL_PAGE_BOUNDS
        }

        val remainingW = rightFrac - leftFrac
        val remainingH = bottomFrac - topFrac
        if (remainingW < MIN_REMAINING_SPAN || remainingH < MIN_REMAINING_SPAN) {
            return FULL_PAGE_BOUNDS
        }

        return NormalizedRect(
            left = leftFrac.coerceIn(0f, MAX_CROP_FRACTION),
            top = topFrac.coerceIn(0f, MAX_CROP_FRACTION),
            right = rightFrac.coerceIn(1f - MAX_CROP_FRACTION, 1f),
            bottom = bottomFrac.coerceIn(1f - MAX_CROP_FRACTION, 1f)
        )
    }

    private fun scanTopMargin(pixels: IntArray, w: Int, h: Int, maxTrim: Int, refColor: Int): Int {
        val allowedOutliers = (w * MAX_NON_MARGIN_RATIO).roundToInt().coerceAtLeast(1)
        var trim = 0
        val limit = min(maxTrim, h / 3)
        for (y in 0 until limit) {
            if (isUniformRow(pixels, w, y, refColor, allowedOutliers)) {
                trim = y + 1
            } else {
                break
            }
        }
        return trim
    }

    private fun scanBottomMargin(pixels: IntArray, w: Int, h: Int, maxTrim: Int, refColor: Int): Int {
        val allowedOutliers = (w * MAX_NON_MARGIN_RATIO).roundToInt().coerceAtLeast(1)
        var trim = 0
        val limit = min(maxTrim, h / 3)
        for (step in 0 until limit) {
            val y = h - 1 - step
            if (isUniformRow(pixels, w, y, refColor, allowedOutliers)) {
                trim = step + 1
            } else {
                break
            }
        }
        return trim
    }

    private fun scanLeftMargin(pixels: IntArray, w: Int, h: Int, maxTrim: Int, refColor: Int): Int {
        val allowedOutliers = (h * MAX_NON_MARGIN_RATIO).roundToInt().coerceAtLeast(1)
        var trim = 0
        val limit = min(maxTrim, w / 3)
        for (x in 0 until limit) {
            if (isUniformCol(pixels, w, h, x, refColor, allowedOutliers)) {
                trim = x + 1
            } else {
                break
            }
        }
        return trim
    }

    private fun scanRightMargin(pixels: IntArray, w: Int, h: Int, maxTrim: Int, refColor: Int): Int {
        val allowedOutliers = (h * MAX_NON_MARGIN_RATIO).roundToInt().coerceAtLeast(1)
        var trim = 0
        val limit = min(maxTrim, w / 3)
        for (step in 0 until limit) {
            val x = w - 1 - step
            if (isUniformCol(pixels, w, h, x, refColor, allowedOutliers)) {
                trim = step + 1
            } else {
                break
            }
        }
        return trim
    }

    private fun isUniformRow(
        pixels: IntArray,
        w: Int,
        row: Int,
        refColor: Int,
        allowedOutliers: Int
    ): Boolean {
        val refR = Color.red(refColor)
        val refG = Color.green(refColor)
        val refB = Color.blue(refColor)
        val rowOffset = row * w
        var outliers = 0
        for (x in 0 until w) {
            val px = pixels[rowOffset + x]
            if (!isCloseColor(px, refR, refG, refB)) {
                outliers++
                if (outliers > allowedOutliers) return false
            }
        }
        return true
    }

    private fun isUniformCol(
        pixels: IntArray,
        w: Int,
        h: Int,
        col: Int,
        refColor: Int,
        allowedOutliers: Int
    ): Boolean {
        val refR = Color.red(refColor)
        val refG = Color.green(refColor)
        val refB = Color.blue(refColor)
        var outliers = 0
        for (y in 0 until h) {
            val px = pixels[y * w + col]
            if (!isCloseColor(px, refR, refG, refB)) {
                outliers++
                if (outliers > allowedOutliers) return false
            }
        }
        return true
    }

    private fun isCloseColor(px: Int, refR: Int, refG: Int, refB: Int): Boolean {
        return abs(Color.red(px) - refR) <= COLOR_TOLERANCE &&
            abs(Color.green(px) - refG) <= COLOR_TOLERANCE &&
            abs(Color.blue(px) - refB) <= COLOR_TOLERANCE
    }

    private fun medianRowColor(pixels: IntArray, w: Int, row: Int): Int {
        val sampleCount = min(w, 32)
        val rs = IntArray(sampleCount)
        val gs = IntArray(sampleCount)
        val bs = IntArray(sampleCount)
        val rowOffset = row * w
        for (i in 0 until sampleCount) {
            val x = if (sampleCount == 1) 0 else (i * (w - 1)) / (sampleCount - 1)
            val px = pixels[rowOffset + x]
            rs[i] = Color.red(px)
            gs[i] = Color.green(px)
            bs[i] = Color.blue(px)
        }
        rs.sort()
        gs.sort()
        bs.sort()
        val mid = sampleCount / 2
        return Color.rgb(rs[mid], gs[mid], bs[mid])
    }

    private fun medianColColor(pixels: IntArray, w: Int, h: Int, col: Int): Int {
        val sampleCount = min(h, 32)
        val rs = IntArray(sampleCount)
        val gs = IntArray(sampleCount)
        val bs = IntArray(sampleCount)
        for (i in 0 until sampleCount) {
            val y = if (sampleCount == 1) 0 else (i * (h - 1)) / (sampleCount - 1)
            val px = pixels[y * w + col]
            rs[i] = Color.red(px)
            gs[i] = Color.green(px)
            bs[i] = Color.blue(px)
        }
        rs.sort()
        gs.sort()
        bs.sort()
        val mid = sampleCount / 2
        return Color.rgb(rs[mid], gs[mid], bs[mid])
    }
}
