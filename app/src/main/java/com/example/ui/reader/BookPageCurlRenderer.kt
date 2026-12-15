package com.example.ui.reader

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color as AndroidColor
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import androidx.compose.runtime.Stable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

// -----------------------------------------------------------------------------
// Play Books-Style 3D Flat Hinged Page Flip Constants
// -----------------------------------------------------------------------------

/** Soft 3D camera perspective distance multiplier relative to rotating leaf width (8..12x). */
const val PLAY_BOOKS_CAMERA_DEPTH_MULTIPLIER = 10.0f

/** Peak Z lift at rotationY = 90 degrees in dp (12..20 dp), returning smoothly to 0 at 0 and 180 deg. */
const val PLAY_BOOKS_HINGE_LIFT_DP = 16f

/** Peak subtle scale boost at rotationY = 90 degrees (1.0 -> 1.03 -> 1.0, within 1.02..1.04). */
const val PLAY_BOOKS_HINGE_SCALE_BOOST = 0.03f

/** Attenuated mirrored ink alpha for single-page backside / unpreloaded fallback (0f..1f). */
const val PLAY_BOOKS_BACKSIDE_INK_ALPHA = 0.62f

/** Maximum directional shading intensity on the rotating leaf at 90 degrees (0f..1f). */
const val PLAY_BOOKS_LEAF_SHADE_INTENSITY = 0.22f

/** Maximum cast shadow alpha on the stationary page underneath at 90 degrees (0.18..0.25). */
const val PLAY_BOOKS_CAST_SHADOW_INTENSITY = 0.22f

/**
 * Smooth easeInOut bell curve peaking at 1.0 at rotationY = 90 degrees and easing to 0.0 at 0 and 180 degrees.
 * Symmetric for forward and backward turns with zero discontinuity across 90 degrees.
 */
internal fun computeHingeLiftFactor(angleDeg: Float): Float {
    val t = (1f - abs(angleDeg.coerceIn(0f, 180f) - 90f) / 90f).coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
}

/**
 * Reusable scratch buffers, camera, matrices, and paints for Play Books-style
 * 3D flat hinged page-flip rendering (zero per-frame allocations).
 */
@Stable
class BookFlipScratchBuffers {
    val leafMatrix = Matrix()
    val matrixValues = FloatArray(9)
    val shaderMatrix = Matrix()
    val probePoints = FloatArray(4)

    val srcRect = Rect()
    val dstRect = RectF()
    val clipRect = RectF()

    val bgMaskPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = AndroidColor.WHITE
        style = Paint.Style.FILL
    }

    val pageBitmapPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

    val paperBackingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = AndroidColor.rgb(252, 249, 243)
        style = Paint.Style.FILL
    }

    val backsideInkPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
        alpha = (PLAY_BOOKS_BACKSIDE_INK_ALPHA * 255f).roundToInt().coerceIn(0, 255)
    }

    val leafShadePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = AndroidColor.BLACK
        style = Paint.Style.FILL
    }

    private val shadowPeak = (PLAY_BOOKS_CAST_SHADOW_INTENSITY * 255f).roundToInt().coerceIn(0, 255)
    private val shadowMid = (PLAY_BOOKS_CAST_SHADOW_INTENSITY * 0.56f * 255f).roundToInt().coerceIn(0, 255)
    private val shadowSoft = (PLAY_BOOKS_CAST_SHADOW_INTENSITY * 0.20f * 255f).roundToInt().coerceIn(0, 255)
    private val shadowTail = (PLAY_BOOKS_CAST_SHADOW_INTENSITY * 0.05f * 255f).roundToInt().coerceIn(0, 255)

    val castShadowShader = LinearGradient(
        0f, 0f, 1f, 0f,
        intArrayOf(
            AndroidColor.argb(shadowPeak, 0, 0, 0),
            AndroidColor.argb(shadowMid, 0, 0, 0),
            AndroidColor.argb(shadowSoft, 0, 0, 0),
            AndroidColor.argb(shadowTail, 0, 0, 0),
            AndroidColor.TRANSPARENT
        ),
        floatArrayOf(0f, 0.22f, 0.52f, 0.80f, 1f),
        Shader.TileMode.CLAMP
    )
    val castShadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        shader = castShadowShader
        style = Paint.Style.FILL
    }

    val leafGradientShader = LinearGradient(
        0f, 0f, 1f, 0f,
        intArrayOf(
            AndroidColor.argb(56, 0, 0, 0),
            AndroidColor.argb(20, 0, 0, 0),
            AndroidColor.TRANSPARENT
        ),
        floatArrayOf(0f, 0.45f, 1f),
        Shader.TileMode.CLAMP
    )
    val leafGradientPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        shader = leafGradientShader
        style = Paint.Style.FILL
    }

    val spineGutterShader = LinearGradient(
        0f, 0f, 1f, 0f,
        intArrayOf(
            AndroidColor.TRANSPARENT,
            AndroidColor.argb(60, 0, 0, 0),
            AndroidColor.TRANSPARENT
        ),
        floatArrayOf(0f, 0.5f, 1f),
        Shader.TileMode.CLAMP
    )
    val spineGutterPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        shader = spineGutterShader
        style = Paint.Style.FILL
    }

    val outerEdgeRimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = AndroidColor.argb(46, 30, 28, 24)
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.SQUARE
    }
}

/**
 * Visual snapshot of a 2-page spread (or single wide double-page spread) for 3D flat flip rendering.
 */
@Stable
data class SpreadFlipVisual(
    val leftBitmap: Bitmap?,
    val rightBitmap: Bitmap?,
    val isWideSinglePage: Boolean = false,
    val fillerOnLeft: Boolean = false,
    val fillerOnRight: Boolean = false,
    val isCenteredSoloPage: Boolean = false
) {
    val referenceBitmap: Bitmap?
        get() = leftBitmap?.takeIf { !it.isRecycled } ?: rightBitmap?.takeIf { !it.isRecycled }

    fun hasValidBitmap(): Boolean = referenceBitmap != null

    fun hasSameBitmaps(other: SpreadFlipVisual?): Boolean {
        if (other == null) return false
        return leftBitmap === other.leftBitmap &&
            rightBitmap === other.rightBitmap &&
            isWideSinglePage == other.isWideSinglePage &&
            fillerOnLeft == other.fillerOnLeft &&
            fillerOnRight == other.fillerOnRight &&
            isCenteredSoloPage == other.isCenteredSoloPage
    }
}

private data class PageBoxMetrics(
    val left: Float,
    val top: Float,
    val width: Float,
    val height: Float
) {
    val right: Float get() = left + width
    val bottom: Float get() = top + height
    val centerY: Float get() = top + height * 0.5f
}

private fun updateLinearShaderTransform(
    shader: LinearGradient,
    matrix: Matrix,
    startX: Float,
    startY: Float,
    endX: Float,
    endY: Float
) {
    val dx = endX - startX
    val dy = endY - startY
    val len = hypot(dx, dy).coerceAtLeast(1f)
    val deg = Math.toDegrees(atan2(dy.toDouble(), dx.toDouble())).toFloat()
    matrix.reset()
    matrix.setScale(len, 1f)
    matrix.postRotate(deg)
    matrix.postTranslate(startX, startY)
    shader.setLocalMatrix(matrix)
}

/**
 * Builds a flat 3D perspective rotation matrix around a vertical hinge line `(hingeX, centerY)`
 * with smooth Z-lift (`translationZPx`) and subtle scale (`liftScale`) peaking at 90 degrees.
 *
 * `rotateYDeg > 0` lifts points to the right of `hingeX` toward the viewer (`-Z`).
 * `rotateYDeg < 0` lifts points to the left of `hingeX` toward the viewer (`-Z`).
 * The leaf remains strictly flat (projective homography preserves collinearity with zero curvature).
 */
internal fun buildHinge3DMatrix(
    buffers: BookFlipScratchBuffers,
    hingeX: Float,
    centerY: Float,
    rotateYDeg: Float,
    leafWidth: Float,
    leafHeight: Float,
    translationZPx: Float = 0f,
    liftScale: Float = 1f
): Matrix {
    val cameraDepthPx = max(leafWidth * PLAY_BOOKS_CAMERA_DEPTH_MULTIPLIER, leafHeight * 2.4f)
        .coerceAtLeast(900f)
    val rad = Math.toRadians(rotateYDeg.toDouble())
    val cosT = cos(rad).toFloat()
    val sinT = sin(rad).toFloat()
    val s = liftScale.coerceIn(1f, 1.06f)
    val clampedLiftZ = translationZPx.coerceIn(0f, cameraDepthPx * 0.25f)

    // Exact 3D projective homography for a flat rigid plane scaled by s, rotated by rotateYDeg
    // around the spine (0, 0), and translated toward the camera by clampedLiftZ along -Z:
    //   x' = (s * cosT * x) / ((1 - liftZ / D) - (s * sinT / D) * x)
    //   y' = (s * y)        / ((1 - liftZ / D) - (s * sinT / D) * x)
    val m = buffers.matrixValues
    m[0] = s * cosT
    m[1] = 0f
    m[2] = 0f
    m[3] = 0f
    m[4] = s
    m[5] = 0f
    m[6] = -(s * sinT) / cameraDepthPx
    m[7] = 0f
    m[8] = (1f - clampedLiftZ / cameraDepthPx).coerceAtLeast(0.5f)

    buffers.leafMatrix.setValues(m)
    buffers.leafMatrix.preTranslate(-hingeX, -centerY)
    buffers.leafMatrix.postTranslate(hingeX, centerY)
    return buffers.leafMatrix
}

private fun computeSinglePageMetrics(
    bitmap: Bitmap,
    boxW: Float,
    boxH: Float
): PageBoxMetrics {
    val bW = bitmap.width.toFloat().coerceAtLeast(1f)
    val bH = bitmap.height.toFloat().coerceAtLeast(1f)
    val scale = min(boxW / bW, boxH / bH)
    val fitW = (bW * scale).coerceAtLeast(1f)
    val fitH = (bH * scale).coerceAtLeast(1f)
    return PageBoxMetrics(
        left = (boxW - fitW) * 0.5f,
        top = (boxH - fitH) * 0.5f,
        width = fitW,
        height = fitH
    )
}

private fun computeSpreadMetrics(
    visual: SpreadFlipVisual,
    boxW: Float,
    boxH: Float
): PageBoxMetrics? {
    val validLeft = visual.leftBitmap?.takeIf { !it.isRecycled }
    val validRight = visual.rightBitmap?.takeIf { !it.isRecycled }
    val anyBmp = validLeft ?: validRight ?: return null

    val contentW: Float
    val contentH: Float
    if (visual.isWideSinglePage) {
        contentW = anyBmp.width.toFloat().coerceAtLeast(1f)
        contentH = anyBmp.height.toFloat().coerceAtLeast(1f)
    } else {
        val slotW = max(validLeft?.width ?: 0, validRight?.width ?: 0)
            .toFloat()
            .coerceAtLeast(anyBmp.width.toFloat())
            .coerceAtLeast(1f)
        val slotH = max(validLeft?.height ?: 0, validRight?.height ?: 0)
            .toFloat()
            .coerceAtLeast(anyBmp.height.toFloat())
            .coerceAtLeast(1f)
        contentW = slotW * 2f
        contentH = slotH
    }

    val scale = min(boxW / contentW, boxH / contentH)
    val fitW = (contentW * scale).coerceAtLeast(1f)
    val fitH = (contentH * scale).coerceAtLeast(1f)
    return PageBoxMetrics(
        left = (boxW - fitW) * 0.5f,
        top = (boxH - fitH) * 0.5f,
        width = fitW,
        height = fitH
    )
}

private fun drawBitmapFittedInRect(
    canvas: Canvas,
    bitmap: Bitmap,
    rectLeft: Float,
    rectTop: Float,
    rectWidth: Float,
    rectHeight: Float,
    alignRightToSpine: Boolean? = null,
    mirrored: Boolean = false,
    buffers: BookFlipScratchBuffers,
    paint: Paint
) {
    if (bitmap.isRecycled) return
    val bW = bitmap.width.toFloat().coerceAtLeast(1f)
    val bH = bitmap.height.toFloat().coerceAtLeast(1f)
    val scale = min(rectWidth / bW, rectHeight / bH)
    val drawW = bW * scale
    val drawH = bH * scale
    val drawLeft = when (alignRightToSpine) {
        true -> rectLeft + rectWidth - drawW
        false -> rectLeft
        null -> rectLeft + (rectWidth - drawW) * 0.5f
    }
    val drawTop = rectTop + (rectHeight - drawH) * 0.5f

    buffers.srcRect.set(0, 0, bitmap.width, bitmap.height)
    buffers.dstRect.set(drawLeft, drawTop, drawLeft + drawW, drawTop + drawH)

    if (mirrored) {
        canvas.save()
        canvas.scale(-1f, 1f, drawLeft + drawW * 0.5f, drawTop)
        canvas.drawBitmap(bitmap, buffers.srcRect, buffers.dstRect, paint)
        canvas.restore()
    } else {
        canvas.drawBitmap(bitmap, buffers.srcRect, buffers.dstRect, paint)
    }
}

private fun drawSpreadHalfContent(
    canvas: Canvas,
    visual: SpreadFlipVisual,
    drawLeftHalf: Boolean,
    halfLeft: Float,
    halfTop: Float,
    halfWidth: Float,
    halfHeight: Float,
    mirrored: Boolean = false,
    buffers: BookFlipScratchBuffers,
    paint: Paint,
    fillerMessage: String = "",
    paperColorArgb: Int = resolveFillerPaperColorArgb(eInkMode = false),
    density: Float = 2f,
    scaledDensity: Float = 2f
): Boolean {
    if (visual.isWideSinglePage) {
        val wideBmp = visual.referenceBitmap ?: return false
        val halfSrcW = (wideBmp.width / 2).coerceAtLeast(1)
        if (drawLeftHalf) {
            buffers.srcRect.set(0, 0, halfSrcW, wideBmp.height)
        } else {
            buffers.srcRect.set(halfSrcW, 0, wideBmp.width, wideBmp.height)
        }
        buffers.dstRect.set(halfLeft, halfTop, halfLeft + halfWidth, halfTop + halfHeight)
        if (mirrored) {
            canvas.save()
            canvas.scale(-1f, 1f, halfLeft + halfWidth * 0.5f, halfTop)
            canvas.drawBitmap(wideBmp, buffers.srcRect, buffers.dstRect, paint)
            canvas.restore()
        } else {
            canvas.drawBitmap(wideBmp, buffers.srcRect, buffers.dstRect, paint)
        }
        return true
    }

    if (visual.isCenteredSoloPage) {
        val soloBmp = visual.referenceBitmap ?: return false
        val prevPaperColor = buffers.paperBackingPaint.color
        val prevPaperAlpha = buffers.paperBackingPaint.alpha
        buffers.paperBackingPaint.color = paperColorArgb
        buffers.paperBackingPaint.alpha = 255
        canvas.drawRect(halfLeft, halfTop, halfLeft + halfWidth, halfTop + halfHeight, buffers.paperBackingPaint)
        buffers.paperBackingPaint.color = prevPaperColor
        buffers.paperBackingPaint.alpha = prevPaperAlpha

        val bW = soloBmp.width.toFloat().coerceAtLeast(1f)
        val bH = soloBmp.height.toFloat().coerceAtLeast(1f)
        val scale = min(halfWidth / bW, halfHeight / bH)
        val drawW = bW * scale
        val drawH = bH * scale
        val spineX = if (drawLeftHalf) halfLeft + halfWidth else halfLeft
        val drawLeft = spineX - drawW * 0.5f
        val drawTop = halfTop + (halfHeight - drawH) * 0.5f

        canvas.save()
        canvas.clipRect(halfLeft, halfTop, halfLeft + halfWidth, halfTop + halfHeight)
        buffers.srcRect.set(0, 0, soloBmp.width, soloBmp.height)
        buffers.dstRect.set(drawLeft, drawTop, drawLeft + drawW, drawTop + drawH)
        if (mirrored) {
            canvas.scale(-1f, 1f, halfLeft + halfWidth * 0.5f, halfTop)
        }
        canvas.drawBitmap(soloBmp, buffers.srcRect, buffers.dstRect, paint)
        canvas.restore()
        return true
    }

    if ((drawLeftHalf && visual.fillerOnLeft) || (!drawLeftHalf && visual.fillerOnRight)) {
        val refBmp = visual.referenceBitmap
        val fillerW: Float
        val fillerH: Float
        if (refBmp != null && !refBmp.isRecycled) {
            val bW = refBmp.width.toFloat().coerceAtLeast(1f)
            val bH = refBmp.height.toFloat().coerceAtLeast(1f)
            val scale = min(halfWidth / bW, halfHeight / bH)
            fillerW = bW * scale
            fillerH = bH * scale
        } else {
            fillerW = halfWidth
            fillerH = halfHeight
        }
        val fillerLeft = if (drawLeftHalf) halfLeft + halfWidth - fillerW else halfLeft
        val fillerTop = halfTop + (halfHeight - fillerH) * 0.5f
        drawComicFillerPage(
            canvas = canvas,
            pageLeft = fillerLeft,
            pageTop = fillerTop,
            pageWidth = fillerW,
            pageHeight = fillerH,
            message = fillerMessage,
            paperColorArgb = paperColorArgb,
            density = density,
            scaledDensity = scaledDensity,
            tailPointsLeft = drawLeftHalf,
            mirrored = mirrored
        )
        return true
    }

    val bmp = if (drawLeftHalf) {
        visual.leftBitmap?.takeIf { !it.isRecycled }
    } else {
        visual.rightBitmap?.takeIf { !it.isRecycled }
    } ?: return false

    drawBitmapFittedInRect(
        canvas = canvas,
        bitmap = bmp,
        rectLeft = halfLeft,
        rectTop = halfTop,
        rectWidth = halfWidth,
        rectHeight = halfHeight,
        alignRightToSpine = drawLeftHalf,
        mirrored = mirrored,
        buffers = buffers,
        paint = paint
    )
    return true
}

/**
 * Play Books-style 3D flat hinged single-page flip used in portrait mode AND in landscape mode
 * when 2-page spread mode is disabled.
 *
 * The leaf remains completely flat and rigid (no curl, bend, or tube deformation), rotating around
 * the spine hinge (left edge for Comic LTR, right edge for Manga RTL) with soft 3D perspective,
 * an opaque mirrored & attenuated backside when rotated past 90 degrees, and a soft moving drop
 * shadow cast onto the stationary page underneath.
 */
fun DrawScope.drawPlayBooksSinglePageFlip(
    buffers: BookFlipScratchBuffers,
    boxW: Float,
    boxH: Float,
    progress: Float,
    movingRightToLeft: Boolean,
    turningOnLeftSide: Boolean,
    backgroundColor: Color,
    turningBitmap: Bitmap?,
    underneathBitmap: Bitmap?,
    liveBitmap: Bitmap
) {
    val validTurning = turningBitmap?.takeIf { !it.isRecycled }
    val validUnderneath = underneathBitmap?.takeIf { !it.isRecycled }
    val validLive = liveBitmap.takeIf { !it.isRecycled }

    // Comic LTR: turningOnLeftSide = true -> forward is movingRightToLeft = true
    // Manga RTL: turningOnLeftSide = false -> forward is movingRightToLeft = false
    val isAdvancing = (movingRightToLeft == turningOnLeftSide)
    val beforeBitmap = if (isAdvancing) {
        validTurning ?: validLive ?: validUnderneath
    } else {
        validUnderneath ?: validLive ?: validTurning
    } ?: return
    val afterBitmap = if (isAdvancing) {
        validUnderneath ?: validLive ?: beforeBitmap
    } else {
        validTurning ?: validLive ?: beforeBitmap
    }

    val metrics = computeSinglePageMetrics(beforeBitmap, boxW, boxH)
    buffers.bgMaskPaint.color = backgroundColor.toArgb()

    // Hinge is always the spine edge: left edge for Comic, right edge for Manga
    val hingeOnLeft = turningOnLeftSide
    val hingeX = if (hingeOnLeft) metrics.left else metrics.right
    val spineMargin = if (hingeOnLeft) metrics.left else (boxW - metrics.right)

    // Adapt maximum rotation angle cleanly to visible spine-side margin:
    // - Full 0..180 deg when there is visible space past the spine (landscape 1-page / tablets),
    //   showing the mirrored & attenuated backside swinging across the spine side.
    // - Smooth 0..90 deg when the page sits flush against the screen bezel (edge-to-edge portrait),
    //   so both forward and backward drags respond from the very first pixel without dead travel.
    val marginFraction = (spineMargin / metrics.width.coerceAtLeast(1f)).coerceIn(0f, 1f)
    val maxAngleDeg = if (marginFraction <= 0.01f) {
        90f
    } else {
        (90f + 90f * (marginFraction / 0.35f).coerceIn(0f, 1f)).coerceIn(90f, 180f)
    }

    val p = progress.coerceIn(0f, 1f)
    if (p >= 0.999f) {
        val settledMetrics = computeSinglePageMetrics(afterBitmap, boxW, boxH)
        drawIntoCanvas { canvas ->
            val native = canvas.nativeCanvas
            native.drawRect(0f, 0f, boxW, boxH, buffers.bgMaskPaint)
            buffers.pageBitmapPaint.alpha = 255
            drawBitmapFittedInRect(
                canvas = native,
                bitmap = afterBitmap,
                rectLeft = settledMetrics.left,
                rectTop = settledMetrics.top,
                rectWidth = settledMetrics.width,
                rectHeight = settledMetrics.height,
                buffers = buffers,
                paint = buffers.pageBitmapPaint
            )
        }
        return
    }
    val angleDeg = if (isAdvancing) {
        p * maxAngleDeg
    } else {
        (1f - p) * maxAngleDeg
    }.coerceIn(0f, 180f)

    val rad = Math.toRadians(angleDeg.toDouble())
    val sinA = sin(rad).toFloat().coerceIn(0f, 1f)
    val liftFactor = computeHingeLiftFactor(angleDeg)
    val liftZPx = PLAY_BOOKS_HINGE_LIFT_DP.dp.toPx() * liftFactor
    val liftScale = 1f + PLAY_BOOKS_HINGE_SCALE_BOOST * liftFactor

    // Stationary page sitting underneath on [metrics.left, metrics.right]
    val stationaryUnderneath = if (isAdvancing) afterBitmap else beforeBitmap
    // Rotating flat leaf front face (shown when 0 <= angle <= 90)
    val leafFrontBitmap = if (isAdvancing) beforeBitmap else afterBitmap
    // Rotating flat leaf backside (shown when 90 < angle <= 180, preloaded, mirrored & attenuated)
    val leafBackBitmap = if (isAdvancing) afterBitmap else beforeBitmap

    drawIntoCanvas { canvas ->
        val native = canvas.nativeCanvas

        // 1. Solid reader background
        native.drawRect(0f, 0f, boxW, boxH, buffers.bgMaskPaint)

        // 2. Stationary page underneath (never moves while the upper leaf rotates)
        buffers.pageBitmapPaint.alpha = 255
        drawBitmapFittedInRect(
            canvas = native,
            bitmap = stationaryUnderneath,
            rectLeft = metrics.left,
            rectTop = metrics.top,
            rectWidth = metrics.width,
            rectHeight = metrics.height,
            buffers = buffers,
            paint = buffers.pageBitmapPaint
        )

        val showingFront = angleDeg <= 90f
        if (showingFront) {
            val rotateYDeg = if (hingeOnLeft) angleDeg else -angleDeg
            val mat = buildHinge3DMatrix(
                buffers = buffers,
                hingeX = hingeX,
                centerY = metrics.centerY,
                rotateYDeg = rotateYDeg,
                leafWidth = metrics.width,
                leafHeight = metrics.height,
                translationZPx = liftZPx,
                liftScale = liftScale
            )

            // Probe projected outer edge X for moving black gradient shadow anchored at the spine
            val outerRawX = if (hingeOnLeft) metrics.right else metrics.left
            buffers.probePoints[0] = outerRawX
            buffers.probePoints[1] = metrics.centerY
            mat.mapPoints(buffers.probePoints)
            val projectedOuterX = buffers.probePoints[0].coerceIn(metrics.left, metrics.right)

            // 3. Soft black gradient shadow anchored at spine and following the rotating leaf (alpha 0 -> 0.22 -> 0)
            if (liftFactor > 0.005f) {
                val shadowTail = (metrics.width * (0.22f + 0.14f * liftFactor)).coerceAtLeast(24.dp.toPx())
                val shadowEndX = if (hingeOnLeft) {
                    (projectedOuterX + shadowTail).coerceAtMost(metrics.right + 16f)
                } else {
                    (projectedOuterX - shadowTail).coerceAtLeast(metrics.left - 16f)
                }
                native.save()
                buffers.clipRect.set(metrics.left, metrics.top, metrics.right, metrics.bottom)
                native.clipRect(buffers.clipRect)
                updateLinearShaderTransform(
                    shader = buffers.castShadowShader,
                    matrix = buffers.shaderMatrix,
                    startX = hingeX,
                    startY = metrics.top,
                    endX = shadowEndX,
                    endY = metrics.top
                )
                buffers.castShadowPaint.alpha = (255f * liftFactor).roundToInt().coerceIn(0, 255)
                native.drawRect(metrics.left, metrics.top, metrics.right, metrics.bottom, buffers.castShadowPaint)
                native.restore()
            }

            // 4. Flat rigid 3D rotating leaf (front side)
            if (angleDeg < 89.6f) {
                native.save()
                native.concat(mat)

                // Opaque warm paper base so leaf is never transparent
                buffers.paperBackingPaint.alpha = 255
                native.drawRect(
                    metrics.left,
                    metrics.top,
                    metrics.right,
                    metrics.bottom,
                    buffers.paperBackingPaint
                )

                buffers.pageBitmapPaint.alpha = 255
                drawBitmapFittedInRect(
                    canvas = native,
                    bitmap = leafFrontBitmap,
                    rectLeft = metrics.left,
                    rectTop = metrics.top,
                    rectWidth = metrics.width,
                    rectHeight = metrics.height,
                    buffers = buffers,
                    paint = buffers.pageBitmapPaint
                )

                // Soft directional 3D shading as leaf turns toward 90 degrees
                if (sinA > 0.01f) {
                    val shadeAlpha = (255f * PLAY_BOOKS_LEAF_SHADE_INTENSITY * sinA).roundToInt().coerceIn(0, 255)
                    buffers.leafShadePaint.alpha = shadeAlpha
                    native.drawRect(metrics.left, metrics.top, metrics.right, metrics.bottom, buffers.leafShadePaint)

                    val gradStart = hingeX
                    val gradEnd = outerRawX
                    updateLinearShaderTransform(
                        shader = buffers.leafGradientShader,
                        matrix = buffers.shaderMatrix,
                        startX = gradStart,
                        startY = metrics.top,
                        endX = gradEnd,
                        endY = metrics.top
                    )
                    buffers.leafGradientPaint.alpha = (255f * sinA).roundToInt().coerceIn(0, 255)
                    native.drawRect(metrics.left, metrics.top, metrics.right, metrics.bottom, buffers.leafGradientPaint)

                    buffers.outerEdgeRimPaint.strokeWidth = 1.dp.toPx()
                    buffers.outerEdgeRimPaint.alpha = (64f * sinA).roundToInt().coerceIn(0, 255)
                    native.drawLine(outerRawX, metrics.top, outerRawX, metrics.bottom, buffers.outerEdgeRimPaint)
                }

                native.restore()
            }
        } else if (angleDeg > 90.4f && spineMargin > 1f) {
            // Backside of the single-page leaf swinging out onto the spine-side margin (90..180 deg).
            // Smoothly fades near the very end of the settle so it exits without popping.
            val backProgress = ((angleDeg - 90f) / (maxAngleDeg - 90f).coerceAtLeast(1f)).coerceIn(0f, 1f)
            val edgeFade = if (backProgress > 0.82f) {
                (1f - (backProgress - 0.82f) / 0.18f).coerceIn(0f, 1f)
            } else {
                1f
            }
            if (edgeFade > 0.01f) {
                val rotateYDeg = if (hingeOnLeft) {
                    angleDeg - 180f // -90 -> 0 deg on left side of hinge
                } else {
                    180f - angleDeg // +90 -> 0 deg on right side of hinge
                }
                val mat = buildHinge3DMatrix(
                    buffers = buffers,
                    hingeX = hingeX,
                    centerY = metrics.centerY,
                    rotateYDeg = rotateYDeg,
                    leafWidth = metrics.width,
                    leafHeight = metrics.height,
                    translationZPx = liftZPx,
                    liftScale = liftScale
                )

                val backLeft = if (hingeOnLeft) hingeX - metrics.width else hingeX
                val backRight = backLeft + metrics.width
                val outerRawX = if (hingeOnLeft) backLeft else backRight

                // Soft black gradient shadow anchored at the spine easing back to 0 as leaf lands at 180 deg
                if (liftFactor > 0.005f) {
                    val spineShadowW = (metrics.width * (0.16f + 0.14f * liftFactor)).coerceAtLeast(16.dp.toPx())
                    val sEnd = if (hingeOnLeft) hingeX + spineShadowW else hingeX - spineShadowW
                    native.save()
                    buffers.clipRect.set(metrics.left, metrics.top, metrics.right, metrics.bottom)
                    native.clipRect(buffers.clipRect)
                    updateLinearShaderTransform(
                        shader = buffers.castShadowShader,
                        matrix = buffers.shaderMatrix,
                        startX = hingeX,
                        startY = metrics.top,
                        endX = sEnd,
                        endY = metrics.top
                    )
                    buffers.castShadowPaint.alpha = (255f * liftFactor).roundToInt().coerceIn(0, 255)
                    native.drawRect(metrics.left, metrics.top, metrics.right, metrics.bottom, buffers.castShadowPaint)
                    native.restore()
                }

                native.save()
                native.concat(mat)

                // Opaque warm paper sheet (never transparent or blank)
                buffers.paperBackingPaint.alpha = (255f * edgeFade).roundToInt().coerceIn(0, 255)
                native.drawRect(backLeft, metrics.top, backRight, metrics.bottom, buffers.paperBackingPaint)

                // Mirrored & softly attenuated preloaded page on the backside
                buffers.backsideInkPaint.alpha = (255f * PLAY_BOOKS_BACKSIDE_INK_ALPHA * edgeFade)
                    .roundToInt()
                    .coerceIn(0, 255)
                drawBitmapFittedInRect(
                    canvas = native,
                    bitmap = leafBackBitmap,
                    rectLeft = backLeft,
                    rectTop = metrics.top,
                    rectWidth = metrics.width,
                    rectHeight = metrics.height,
                    mirrored = true,
                    buffers = buffers,
                    paint = buffers.backsideInkPaint
                )

                if (sinA > 0.01f) {
                    buffers.leafShadePaint.alpha = (255f * PLAY_BOOKS_LEAF_SHADE_INTENSITY * sinA * edgeFade)
                        .roundToInt()
                        .coerceIn(0, 255)
                    native.drawRect(backLeft, metrics.top, backRight, metrics.bottom, buffers.leafShadePaint)

                    buffers.outerEdgeRimPaint.strokeWidth = 1.dp.toPx()
                    buffers.outerEdgeRimPaint.alpha = (56f * sinA * edgeFade).roundToInt().coerceIn(0, 255)
                    native.drawLine(outerRawX, metrics.top, outerRawX, metrics.bottom, buffers.outerEdgeRimPaint)
                }

                native.restore()
            }
        }
    }
}

/**
 * Play Books-style 3D flat hinged 2-page spread flip for horizontal 2-page mode.
 *
 * Only ONE side's flat half-page leaf rotates 0..180 degrees around the center spine (`spineX`):
 * - Comic LTR (forward): right leaf turns right-to-left around `spineX`; its backside reveals
 *   the destination LEFT page (`afterSpread.leftBitmap`) across the full half-page width while
 *   the current left page remains visible and stationary until covered.
 * - Manga RTL (forward): left leaf turns left-to-right around `spineX`; its backside reveals
 *   the destination RIGHT page (`afterSpread.rightBitmap`) across the full half-page width while
 *   the current right page remains visible and stationary until covered.
 * - Backward turns in both Comic and Manga mirror the exact same rigid-hinge geometry cleanly.
 */
fun DrawScope.drawPlayBooksSpreadFlip(
    buffers: BookFlipScratchBuffers,
    boxW: Float,
    boxH: Float,
    progress: Float,
    movingRightToLeft: Boolean,
    turningOnLeftSide: Boolean,
    backgroundColor: Color,
    turningVisual: SpreadFlipVisual?,
    underneathVisual: SpreadFlipVisual?,
    liveVisual: SpreadFlipVisual,
    fillerMessage: String = "",
    eInkMode: Boolean = false
) {
    val validTurning = turningVisual?.takeIf { it.hasValidBitmap() }
    val validUnderneath = underneathVisual?.takeIf { it.hasValidBitmap() }
    val validLive = liveVisual.takeIf { it.hasValidBitmap() }

    val isAdvancing = (movingRightToLeft == turningOnLeftSide)
    val beforeSpread = if (isAdvancing) validTurning else validUnderneath
    val afterSpread = if (isAdvancing) validUnderneath else validTurning

    val refVisual = beforeSpread ?: afterSpread ?: validLive ?: return
    val metrics = computeSpreadMetrics(refVisual, boxW, boxH) ?: return

    val paperColorArgb = resolveFillerPaperColorArgb(eInkMode)
    val densityPx = this.density
    val scaledDensityPx = this.density * this.fontScale
    val activeBgArgb = if (
        (progress < 0.5f && beforeSpread?.isCenteredSoloPage == true) ||
        (progress >= 0.5f && afterSpread?.isCenteredSoloPage == true)
    ) {
        paperColorArgb
    } else {
        backgroundColor.toArgb()
    }
    buffers.bgMaskPaint.color = activeBgArgb

    val halfW = (metrics.width * 0.5f).coerceAtLeast(1f)
    val spineX = metrics.left + halfW
    val gutterW = 14.dp.toPx()

    val p = progress.coerceIn(0f, 1f)
    val angleDeg = (180f * p).coerceIn(0f, 180f)
    val rad = Math.toRadians(angleDeg.toDouble())
    val sinA = sin(rad).toFloat().coerceIn(0f, 1f)
    val liftFactor = computeHingeLiftFactor(angleDeg)
    val liftZPx = PLAY_BOOKS_HINGE_LIFT_DP.dp.toPx() * liftFactor
    val liftScale = 1f + PLAY_BOOKS_HINGE_SCALE_BOOST * liftFactor

    // When movingRightToLeft:
    //   - Leaf starts on RIGHT half (0..90 deg) and lands on LEFT half (90..180 deg)
    //   - Stationary LEFT base = beforeSpread.left (covered during 90..180 deg)
    //   - Stationary RIGHT base = afterSpread.right (uncovered during 0..90 deg)
    // When !movingRightToLeft:
    //   - Leaf starts on LEFT half (0..90 deg) and lands on RIGHT half (90..180 deg)
    //   - Stationary RIGHT base = beforeSpread.right (covered during 90..180 deg)
    //   - Stationary LEFT base = afterSpread.left (uncovered during 0..90 deg)
    val baseLeftVisual = if (movingRightToLeft) beforeSpread else afterSpread
    val baseRightVisual = if (movingRightToLeft) afterSpread else beforeSpread

    drawIntoCanvas { canvas ->
        val native = canvas.nativeCanvas

        // 1. Solid reader background
        native.drawRect(0f, 0f, boxW, boxH, buffers.bgMaskPaint)

        // 2. Stationary base spread halves (left stays still; right stays still)
        buffers.pageBitmapPaint.alpha = 255
        if (baseLeftVisual != null) {
            native.save()
            buffers.clipRect.set(metrics.left, metrics.top, spineX, metrics.bottom)
            native.clipRect(buffers.clipRect)
            drawSpreadHalfContent(
                canvas = native,
                visual = baseLeftVisual,
                drawLeftHalf = true,
                halfLeft = metrics.left,
                halfTop = metrics.top,
                halfWidth = halfW,
                halfHeight = metrics.height,
                buffers = buffers,
                paint = buffers.pageBitmapPaint,
                fillerMessage = fillerMessage,
                paperColorArgb = paperColorArgb,
                density = densityPx,
                scaledDensity = scaledDensityPx
            )
            native.restore()
        }

        if (baseRightVisual != null) {
            native.save()
            buffers.clipRect.set(spineX, metrics.top, metrics.right, metrics.bottom)
            native.clipRect(buffers.clipRect)
            drawSpreadHalfContent(
                canvas = native,
                visual = baseRightVisual,
                drawLeftHalf = false,
                halfLeft = spineX,
                halfTop = metrics.top,
                halfWidth = halfW,
                halfHeight = metrics.height,
                buffers = buffers,
                paint = buffers.pageBitmapPaint,
                fillerMessage = fillerMessage,
                paperColorArgb = paperColorArgb,
                density = densityPx,
                scaledDensity = scaledDensityPx
            )
            native.restore()
        }

        // Subtle center binding gutter shadow on the resting spread
        val gHalf = gutterW * 0.5f
        updateLinearShaderTransform(
            shader = buffers.spineGutterShader,
            matrix = buffers.shaderMatrix,
            startX = spineX - gHalf,
            startY = metrics.top,
            endX = spineX + gHalf,
            endY = metrics.top
        )
        native.drawRect(
            spineX - gHalf,
            metrics.top,
            spineX + gHalf,
            metrics.bottom,
            buffers.spineGutterPaint
        )

        val showingFront = angleDeg <= 90f
        if (showingFront) {
            // Leaf is on the starting half, rotating from 0 -> 90 deg toward the center spine
            val leafOnRight = movingRightToLeft
            val leafLeft = if (leafOnRight) spineX else metrics.left
            val leafRight = leafLeft + halfW
            val outerRawX = if (leafOnRight) leafRight else leafLeft
            val rotateYDeg = if (leafOnRight) angleDeg else -angleDeg

            val mat = buildHinge3DMatrix(
                buffers = buffers,
                hingeX = spineX,
                centerY = metrics.centerY,
                rotateYDeg = rotateYDeg,
                leafWidth = halfW,
                leafHeight = metrics.height,
                translationZPx = liftZPx,
                liftScale = liftScale
            )

            buffers.probePoints[0] = outerRawX
            buffers.probePoints[1] = metrics.centerY
            mat.mapPoints(buffers.probePoints)
            val projectedOuterX = buffers.probePoints[0].coerceIn(leafLeft, leafRight)

            // 3. Soft black gradient shadow anchored at the center spine following the lifting leaf (alpha 0 -> 0.22 -> 0)
            if (liftFactor > 0.005f) {
                val shadowTail = (halfW * (0.24f + 0.18f * liftFactor)).coerceAtLeast(22.dp.toPx())
                val shadowEndX = if (leafOnRight) {
                    (projectedOuterX + shadowTail).coerceAtMost(metrics.right + 12f)
                } else {
                    (projectedOuterX - shadowTail).coerceAtLeast(metrics.left - 12f)
                }
                native.save()
                buffers.clipRect.set(leafLeft, metrics.top, leafRight, metrics.bottom)
                native.clipRect(buffers.clipRect)
                updateLinearShaderTransform(
                    shader = buffers.castShadowShader,
                    matrix = buffers.shaderMatrix,
                    startX = spineX,
                    startY = metrics.top,
                    endX = shadowEndX,
                    endY = metrics.top
                )
                buffers.castShadowPaint.alpha = (255f * liftFactor).roundToInt().coerceIn(0, 255)
                native.drawRect(leafLeft, metrics.top, leafRight, metrics.bottom, buffers.castShadowPaint)
                native.restore()
            }

            // 4. Flat rigid 3D rotating leaf (front side)
            if (angleDeg < 89.6f) {
                native.save()
                native.concat(mat)

                buffers.paperBackingPaint.alpha = 255
                native.drawRect(leafLeft, metrics.top, leafRight, metrics.bottom, buffers.paperBackingPaint)

                if (beforeSpread != null) {
                    buffers.pageBitmapPaint.alpha = 255
                    drawSpreadHalfContent(
                        canvas = native,
                        visual = beforeSpread,
                        drawLeftHalf = !leafOnRight,
                        halfLeft = leafLeft,
                        halfTop = metrics.top,
                        halfWidth = halfW,
                        halfHeight = metrics.height,
                        buffers = buffers,
                        paint = buffers.pageBitmapPaint,
                        fillerMessage = fillerMessage,
                        paperColorArgb = paperColorArgb,
                        density = densityPx,
                        scaledDensity = scaledDensityPx
                    )
                }

                if (sinA > 0.01f) {
                    buffers.leafShadePaint.alpha = (255f * PLAY_BOOKS_LEAF_SHADE_INTENSITY * sinA)
                        .roundToInt()
                        .coerceIn(0, 255)
                    native.drawRect(leafLeft, metrics.top, leafRight, metrics.bottom, buffers.leafShadePaint)

                    updateLinearShaderTransform(
                        shader = buffers.leafGradientShader,
                        matrix = buffers.shaderMatrix,
                        startX = spineX,
                        startY = metrics.top,
                        endX = outerRawX,
                        endY = metrics.top
                    )
                    buffers.leafGradientPaint.alpha = (255f * sinA).roundToInt().coerceIn(0, 255)
                    native.drawRect(leafLeft, metrics.top, leafRight, metrics.bottom, buffers.leafGradientPaint)

                    buffers.outerEdgeRimPaint.strokeWidth = 1.dp.toPx()
                    buffers.outerEdgeRimPaint.alpha = (60f * sinA).roundToInt().coerceIn(0, 255)
                    native.drawLine(outerRawX, metrics.top, outerRawX, metrics.bottom, buffers.outerEdgeRimPaint)
                }

                native.restore()
            }
        } else {
            // Backside of the flat rotating leaf unfolding across the FULL opposite half (90 -> 180 deg)
            val landingOnLeft = movingRightToLeft
            val leafLeft = if (landingOnLeft) metrics.left else spineX
            val leafRight = leafLeft + halfW
            val outerRawX = if (landingOnLeft) leafLeft else leafRight
            val rotateYDeg = if (landingOnLeft) {
                angleDeg - 180f // -90 -> 0 deg landing flat on LEFT half
            } else {
                180f - angleDeg // +90 -> 0 deg landing flat on RIGHT half
            }

            val mat = buildHinge3DMatrix(
                buffers = buffers,
                hingeX = spineX,
                centerY = metrics.centerY,
                rotateYDeg = rotateYDeg,
                leafWidth = halfW,
                leafHeight = metrics.height,
                translationZPx = liftZPx,
                liftScale = liftScale
            )

            buffers.probePoints[0] = outerRawX
            buffers.probePoints[1] = metrics.centerY
            mat.mapPoints(buffers.probePoints)
            val projectedOuterX = buffers.probePoints[0].coerceIn(leafLeft, leafRight)

            // 3. Soft black gradient shadow anchored at the center spine sweeping ahead of the descending leaf (alpha 0.22 -> 0)
            if (liftFactor > 0.005f) {
                val shadowTail = (halfW * (0.24f + 0.18f * liftFactor)).coerceAtLeast(22.dp.toPx())
                val shadowEndX = if (landingOnLeft) {
                    (projectedOuterX - shadowTail).coerceAtLeast(metrics.left - 12f)
                } else {
                    (projectedOuterX + shadowTail).coerceAtMost(metrics.right + 12f)
                }
                native.save()
                buffers.clipRect.set(leafLeft, metrics.top, leafRight, metrics.bottom)
                native.clipRect(buffers.clipRect)
                updateLinearShaderTransform(
                    shader = buffers.castShadowShader,
                    matrix = buffers.shaderMatrix,
                    startX = spineX,
                    startY = metrics.top,
                    endX = shadowEndX,
                    endY = metrics.top
                )
                buffers.castShadowPaint.alpha = (255f * liftFactor).roundToInt().coerceIn(0, 255)
                native.drawRect(leafLeft, metrics.top, leafRight, metrics.bottom, buffers.castShadowPaint)
                native.restore()
            }

            // 4. Flat rigid 3D rotating leaf (backside revealing destination page across full half width)
            if (angleDeg > 90.4f) {
                native.save()
                native.concat(mat)

                // Always start with opaque warm paper backing so the backside is never blank or transparent
                buffers.paperBackingPaint.alpha = 255
                native.drawRect(leafLeft, metrics.top, leafRight, metrics.bottom, buffers.paperBackingPaint)

                // Gently paper-attenuated while tilted near 90 deg, easing smoothly to crisp 255 at 180 deg
                val destAlpha = (224f + 31f * (1f - sinA)).roundToInt().coerceIn(224, 255)
                buffers.pageBitmapPaint.alpha = destAlpha
                val drewDest = afterSpread != null && drawSpreadHalfContent(
                    canvas = native,
                    visual = afterSpread,
                    drawLeftHalf = landingOnLeft,
                    halfLeft = leafLeft,
                    halfTop = metrics.top,
                    halfWidth = halfW,
                    halfHeight = metrics.height,
                    buffers = buffers,
                    paint = buffers.pageBitmapPaint,
                    fillerMessage = fillerMessage,
                    paperColorArgb = paperColorArgb,
                    density = densityPx,
                    scaledDensity = scaledDensityPx
                )
                buffers.pageBitmapPaint.alpha = 255

                if (!drewDest && beforeSpread != null) {
                    // Safety fallback if destination half wasn't decoded yet (or solo cover empty half):
                    // draw mirrored attenuated turning page ink over opaque warm paper so backside is never blank.
                    buffers.backsideInkPaint.alpha = (PLAY_BOOKS_BACKSIDE_INK_ALPHA * 255f)
                        .roundToInt()
                        .coerceIn(0, 255)
                    drawSpreadHalfContent(
                        canvas = native,
                        visual = beforeSpread,
                        drawLeftHalf = !landingOnLeft,
                        halfLeft = leafLeft,
                        halfTop = metrics.top,
                        halfWidth = halfW,
                        halfHeight = metrics.height,
                        mirrored = true,
                        buffers = buffers,
                        paint = buffers.backsideInkPaint,
                        fillerMessage = fillerMessage,
                        paperColorArgb = paperColorArgb,
                        density = densityPx,
                        scaledDensity = scaledDensityPx
                    )
                }

                if (sinA > 0.01f) {
                    buffers.leafShadePaint.alpha = (255f * PLAY_BOOKS_LEAF_SHADE_INTENSITY * sinA)
                        .roundToInt()
                        .coerceIn(0, 255)
                    native.drawRect(leafLeft, metrics.top, leafRight, metrics.bottom, buffers.leafShadePaint)

                    updateLinearShaderTransform(
                        shader = buffers.leafGradientShader,
                        matrix = buffers.shaderMatrix,
                        startX = spineX,
                        startY = metrics.top,
                        endX = outerRawX,
                        endY = metrics.top
                    )
                    buffers.leafGradientPaint.alpha = (255f * sinA).roundToInt().coerceIn(0, 255)
                    native.drawRect(leafLeft, metrics.top, leafRight, metrics.bottom, buffers.leafGradientPaint)

                    buffers.outerEdgeRimPaint.strokeWidth = 1.dp.toPx()
                    buffers.outerEdgeRimPaint.alpha = (56f * sinA).roundToInt().coerceIn(0, 255)
                    native.drawLine(outerRawX, metrics.top, outerRawX, metrics.bottom, buffers.outerEdgeRimPaint)
                }

                native.restore()
            }
        }
    }
}
