package com.example.ui.reader

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color as AndroidColor
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import androidx.compose.runtime.Stable
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

// -----------------------------------------------------------------------------
// Tunable Book Page-Turn (BOOK_FLIP) Geometry & Shading Constants
// -----------------------------------------------------------------------------

/** Wide bend radius as a fraction of page width (0.35f..0.50f prevents tight tube rolling). */
const val BOOK_CURL_RADIUS_RATIO = 0.42f

/** Semi-rigid sheet stiffness (0f = floppy, 1f = flat board; keeps outer leaf mostly flat). */
const val BOOK_PAGE_STIFFNESS = 0.82f

/** Translucent paper opacity on the flipped backside (0f = invisible, 1f = opaque). */
const val BOOK_BACKSIDE_PAPER_ALPHA = 0.76f

/** Mirrored artwork ink intensity visible through the translucent backside (0f..1f). */
const val BOOK_BACKSIDE_INK_ALPHA = 0.28f

/** Maximum intensity of the wide, feathered drop shadow on the page beneath (0f..1f). */
const val BOOK_SHADOW_INTENSITY = 0.30f

/** Subtle broad highlight intensity across the curved region near the fold (0f..1f). */
const val BOOK_HIGHLIGHT_INTENSITY = 0.20f

/**
 * Reusable scratch buffers and paints for book page-turn curl rendering.
 * Keeps per-frame allocations at zero so animations stay fluid on low-power e-readers.
 */
@Stable
class BookCurlScratchBuffers {
    val leftPolyPath = Path()
    val rightPolyPath = Path()
    val flapPath = Path()
    val outerRimPath = Path()

    val androidLeftPoly: android.graphics.Path = leftPolyPath.asAndroidPath()
    val androidRightPoly: android.graphics.Path = rightPolyPath.asAndroidPath()
    val androidFlap: android.graphics.Path = flapPath.asAndroidPath()
    val androidOuterRim: android.graphics.Path = outerRimPath.asAndroidPath()

    val dstRect = RectF()
    val srcRect = android.graphics.Rect()
    val clipBounds = RectF()

    val bitmapMatrix = Matrix()
    val shaderMatrix = Matrix()

    val bgMaskPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = AndroidColor.WHITE
        style = Paint.Style.FILL
    }

    val pageBitmapPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

    val paperWashPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        // Translucent warm-white paper sheet so the page behind softly shows through
        color = AndroidColor.argb(
            (BOOK_BACKSIDE_PAPER_ALPHA * 255f).roundToInt().coerceIn(0, 255),
            252,
            249,
            243
        )
        style = Paint.Style.FILL
    }

    val reflectedInkPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
        // Attenuated mirrored ink visible through the curled paper backside
        alpha = (BOOK_BACKSIDE_INK_ALPHA * 255f).roundToInt().coerceIn(0, 255)
    }

    private val shadowPeak = (BOOK_SHADOW_INTENSITY * 255f).roundToInt().coerceIn(0, 255)
    private val shadowMid = (BOOK_SHADOW_INTENSITY * 0.54f * 255f).roundToInt().coerceIn(0, 255)
    private val shadowSoft = (BOOK_SHADOW_INTENSITY * 0.20f * 255f).roundToInt().coerceIn(0, 255)
    private val shadowTail = (BOOK_SHADOW_INTENSITY * 0.05f * 255f).roundToInt().coerceIn(0, 255)

    val revealedShadowShader = LinearGradient(
        0f, 0f, 1f, 0f,
        intArrayOf(
            AndroidColor.argb(shadowPeak, 0, 0, 0),
            AndroidColor.argb(shadowMid, 0, 0, 0),
            AndroidColor.argb(shadowSoft, 0, 0, 0),
            AndroidColor.argb(shadowTail, 0, 0, 0),
            AndroidColor.TRANSPARENT
        ),
        floatArrayOf(0f, 0.22f, 0.50f, 0.78f, 1f),
        Shader.TileMode.CLAMP
    )
    val revealedShadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        shader = revealedShadowShader
        style = Paint.Style.FILL
    }

    private val underPeak = (BOOK_SHADOW_INTENSITY * 0.45f * 255f).roundToInt().coerceIn(0, 255)
    private val underSoft = (BOOK_SHADOW_INTENSITY * 0.16f * 255f).roundToInt().coerceIn(0, 255)

    val underFlapShadowShader = LinearGradient(
        0f, 0f, 1f, 0f,
        intArrayOf(
            AndroidColor.argb(underPeak, 0, 0, 0),
            AndroidColor.argb(underSoft, 0, 0, 0),
            AndroidColor.TRANSPARENT
        ),
        floatArrayOf(0f, 0.42f, 1f),
        Shader.TileMode.CLAMP
    )
    val underFlapShadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        shader = underFlapShadowShader
        style = Paint.Style.FILL
    }

    private val creaseTrough = (BOOK_SHADOW_INTENSITY * 0.24f * 255f).roundToInt().coerceIn(0, 255)
    private val hiPeak = (BOOK_HIGHLIGHT_INTENSITY * 255f).roundToInt().coerceIn(0, 255)
    private val hiSoft = (BOOK_HIGHLIGHT_INTENSITY * 0.50f * 255f).roundToInt().coerceIn(0, 255)
    private val edgeAmbient = (BOOK_SHADOW_INTENSITY * 0.16f * 255f).roundToInt().coerceIn(0, 255)

    val cylinderShadeShader = LinearGradient(
        0f, 0f, 1f, 0f,
        intArrayOf(
            AndroidColor.argb(creaseTrough, 24, 22, 20),
            AndroidColor.TRANSPARENT,
            AndroidColor.argb(hiPeak, 255, 255, 255),
            AndroidColor.argb(hiSoft, 255, 255, 255),
            AndroidColor.TRANSPARENT,
            AndroidColor.argb(edgeAmbient, 24, 22, 20)
        ),
        floatArrayOf(0f, 0.08f, 0.24f, 0.48f, 0.80f, 1f),
        Shader.TileMode.CLAMP
    )
    val cylinderShadePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        shader = cylinderShadeShader
        style = Paint.Style.FILL
    }

    val rimStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = AndroidColor.argb(28, 30, 28, 26)
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }

    val spineGutterShader = LinearGradient(
        0f, 0f, 1f, 0f,
        intArrayOf(
            AndroidColor.TRANSPARENT,
            AndroidColor.argb(62, 0, 0, 0),
            AndroidColor.TRANSPARENT
        ),
        floatArrayOf(0f, 0.5f, 1f),
        Shader.TileMode.CLAMP
    )
    val spineGutterPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        shader = spineGutterShader
        style = Paint.Style.FILL
    }
}

/**
 * Visual snapshot of a 2-page spread (or single wide spread) for book page-turn curl rendering.
 */
@Stable
data class SpreadCurlVisual(
    val leftBitmap: Bitmap?,
    val rightBitmap: Bitmap?,
    val isWideSinglePage: Boolean = false
) {
    val referenceBitmap: Bitmap?
        get() = leftBitmap?.takeIf { !it.isRecycled } ?: rightBitmap?.takeIf { !it.isRecycled }

    fun hasValidBitmap(): Boolean = referenceBitmap != null

    fun hasSameBitmaps(other: SpreadCurlVisual?): Boolean {
        if (other == null) return false
        return leftBitmap === other.leftBitmap &&
            rightBitmap === other.rightBitmap &&
            isWideSinglePage == other.isWideSinglePage
    }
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

private fun drawBitmapFittedInBox(
    canvas: Canvas,
    bitmap: Bitmap,
    boxW: Float,
    boxH: Float,
    buffers: BookCurlScratchBuffers,
    paint: Paint
) {
    if (bitmap.isRecycled) return
    val bW = bitmap.width.toFloat().coerceAtLeast(1f)
    val bH = bitmap.height.toFloat().coerceAtLeast(1f)
    val scale = min(boxW / bW, boxH / bH)
    val fitW = bW * scale
    val fitH = bH * scale
    val left = (boxW - fitW) * 0.5f
    val top = (boxH - fitH) * 0.5f
    buffers.srcRect.set(0, 0, bitmap.width, bitmap.height)
    buffers.dstRect.set(left, top, left + fitW, top + fitH)
    canvas.drawBitmap(bitmap, buffers.srcRect, buffers.dstRect, paint)
}

fun DrawScope.drawRealisticBookPageCurl(
    buffers: BookCurlScratchBuffers,
    boxW: Float,
    boxH: Float,
    progress: Float,
    grabYFraction: Float,
    movingRightToLeft: Boolean,
    turningOnLeftSide: Boolean,
    allowLiveViewportUnderneath: Boolean,
    backgroundColor: Color,
    turningBitmap: Bitmap?,
    underneathBitmap: Bitmap?,
    liveBitmap: Bitmap
) {
    val validTurning = turningBitmap?.takeIf { !it.isRecycled }
    val validUnderneath = underneathBitmap?.takeIf { !it.isRecycled }
    val validLive = liveBitmap.takeIf { !it.isRecycled }
    val refBmp = validTurning ?: validUnderneath ?: validLive ?: return

    buffers.bgMaskPaint.color = backgroundColor.toArgb()

    val refW = refBmp.width.toFloat().coerceAtLeast(1f)
    val refH = refBmp.height.toFloat().coerceAtLeast(1f)
    val refScale = min(boxW / refW, boxH / refH)
    val pageW = (refW * refScale).coerceAtLeast(1f)
    val pageH = (refH * refScale).coerceAtLeast(1f)
    val pageLeft = (boxW - pageW) * 0.5f
    val pageTop = (boxH - pageH) * 0.5f
    val pageRight = pageLeft + pageW
    val pageBottom = pageTop + pageH

    val p = progress.coerceIn(0f, 1f)
    val smoothP = p * p * (3f - 2f * p)
    // Gentle S-ease so at 25% the corner just lifts, 50% is halfway, and 75% is nearly flat across
    val sweepT = (p * 0.65f + smoothP * 0.35f).coerceIn(0f, 1f)
    val liftSin = sin(p * PI.toFloat()).coerceIn(0f, 1f)
    val liftEnvelope = liftSin.pow(1.6f).coerceIn(0f, 1f)

    val stiffness = BOOK_PAGE_STIFFNESS.coerceIn(0f, 1f)
    val radiusRatio = BOOK_CURL_RADIUS_RATIO.coerceIn(0.35f, 0.50f)
    val curveRadius = pageW * radiusRatio

    val offsetBias = ((grabYFraction.coerceIn(0.08f, 0.92f) - 0.5f) * 2f).coerceIn(-0.84f, 0.84f)
    val maxHalfSlant = min(pageW * 0.13f, pageH * 0.10f) * (1.12f - 0.35f * stiffness)
    val halfSlant = maxHalfSlant * offsetBias * liftEnvelope

    val foldMidX: Float
    val topX: Float
    val bottomX: Float
    if (movingRightToLeft) {
        foldMidX = pageRight - sweepT * pageW
        topX = (foldMidX + halfSlant).coerceIn(pageLeft, pageRight)
        bottomX = (foldMidX - halfSlant).coerceIn(pageLeft, pageRight)
    } else {
        foldMidX = pageLeft + sweepT * pageW
        topX = (foldMidX - halfSlant).coerceIn(pageLeft, pageRight)
        bottomX = (foldMidX + halfSlant).coerceIn(pageLeft, pageRight)
    }

    val bowSign = if (movingRightToLeft) -1f else 1f
    val bowAmount = min(pageW * 0.024f, 10.dp.toPx()) * (1.1f - 0.55f * stiffness) * liftEnvelope * bowSign
    val creaseCtrlX = ((topX + bottomX) * 0.5f + bowAmount)
        .coerceIn(pageLeft - 16f, pageRight + 16f)
    val creaseCtrlY = pageTop + pageH * 0.5f

    buffers.leftPolyPath.apply {
        reset()
        moveTo(pageLeft, pageTop)
        lineTo(topX, pageTop)
        quadraticTo(creaseCtrlX, creaseCtrlY, bottomX, pageBottom)
        lineTo(pageLeft, pageBottom)
        close()
    }
    buffers.rightPolyPath.apply {
        reset()
        moveTo(topX, pageTop)
        lineTo(pageRight, pageTop)
        lineTo(pageRight, pageBottom)
        lineTo(bottomX, pageBottom)
        quadraticTo(creaseCtrlX, creaseCtrlY, topX, pageTop)
        close()
    }

    val underneathComposePath = if (turningOnLeftSide) buffers.rightPolyPath else buffers.leftPolyPath
    val androidTurning = if (turningOnLeftSide) buffers.androidLeftPoly else buffers.androidRightPoly
    val androidUnderneath = if (turningOnLeftSide) buffers.androidRightPoly else buffers.androidLeftPoly

    // 1. Preserve the reader's background outside the page & render underneath page cleanly
    val useExplicitUnderneath = (validUnderneath != null && validUnderneath !== liveBitmap) ||
        !allowLiveViewportUnderneath

    if (useExplicitUnderneath) {
        drawIntoCanvas { canvas ->
            val native = canvas.nativeCanvas
            native.drawRect(0f, 0f, boxW, boxH, buffers.bgMaskPaint)
            if (validUnderneath != null) {
                native.save()
                native.clipPath(androidUnderneath)
                drawBitmapFittedInBox(
                    canvas = native,
                    bitmap = validUnderneath,
                    boxW = boxW,
                    boxH = boxH,
                    buffers = buffers,
                    paint = buffers.pageBitmapPaint
                )
                native.restore()
            }
        }
    } else {
        clipPath(underneathComposePath, clipOp = ClipOp.Difference) {
            drawIntoCanvas { canvas ->
                canvas.nativeCanvas.drawRect(0f, 0f, boxW, boxH, buffers.bgMaskPaint)
            }
        }
    }

    // Geometry along the crease line pTop -> pBot
    val pTop = Offset(topX, pageTop)
    val pBot = Offset(bottomX, pageBottom)
    val dx = pBot.x - pTop.x
    val dy = pBot.y - pTop.y
    val len = hypot(dx, dy).coerceAtLeast(1f)
    val ux = dx / len
    val uy = dy / len
    // Normal (-uy, ux) points roughly leftward when dy > 0
    val nx = -uy
    val ny = ux
    val midCreaseX = (pTop.x + pBot.x) * 0.5f
    val midCreaseY = (pTop.y + pBot.y) * 0.5f
    val toRevealedSign = if (turningOnLeftSide) -1f else 1f
    val toTurningX = if (turningOnLeftSide) -1f else 1f

    drawIntoCanvas { canvas ->
        val native = canvas.nativeCanvas

        // 2. Wide, soft feathered shadow cast ONLY onto the revealed page underneath
        val shadowWidth = (pageW * (0.14f + 0.14f * liftEnvelope)).coerceAtLeast(24.dp.toPx())
        native.save()
        native.clipPath(androidUnderneath)

        val shadowStartX = midCreaseX - nx * (toRevealedSign * 2f)
        val shadowStartY = midCreaseY - ny * (toRevealedSign * 2f)
        val shadowEndX = midCreaseX + nx * (toRevealedSign * shadowWidth)
        val shadowEndY = midCreaseY + ny * (toRevealedSign * shadowWidth)
        updateLinearShaderTransform(
            shader = buffers.revealedShadowShader,
            matrix = buffers.shaderMatrix,
            startX = shadowStartX,
            startY = shadowStartY,
            endX = shadowEndX,
            endY = shadowEndY
        )
        buffers.revealedShadowPaint.alpha = (255f * (0.18f + 0.82f * liftEnvelope)).roundToInt().coerceIn(0, 255)
        native.drawRect(pageLeft, pageTop, pageRight, pageBottom, buffers.revealedShadowPaint)
        native.restore()

        // 3. Draw the unpeeled front side of the turning page strictly inside turningPath
        if (validTurning != null) {
            native.save()
            native.clipPath(androidTurning)
            native.drawRect(pageLeft, pageTop, pageRight, pageBottom, buffers.bgMaskPaint)
            drawBitmapFittedInBox(
                canvas = native,
                bitmap = validTurning,
                boxW = boxW,
                boxH = boxH,
                buffers = buffers,
                paint = buffers.pageBitmapPaint
            )
            native.restore()
        }

        // 4. Semi-rigid book page flap with wide curve radius (35%-50% of pageW) and almost-straight edges
        val hingeDistance = if (movingRightToLeft) (pageRight - midCreaseX) else (midCreaseX - pageLeft)
        val peeledSpan = (if (movingRightToLeft == turningOnLeftSide) hingeDistance else (pageW - hingeDistance))
            .coerceAtLeast(0f)

        val flatCarryRatio = 0.78f + 0.16f * stiffness
        val curveAllowance = curveRadius * 0.15f * (1f - 0.30f * stiffness) * liftEnvelope
        val flapWidth = (peeledSpan * flatCarryRatio - curveAllowance * (peeledSpan / pageW))
            .coerceAtLeast(peeledSpan * 0.68f)

        if (flapWidth > 2.5f) {
            val flapTopX = pTop.x + toTurningX * flapWidth
            val flapBotX = pBot.x + toTurningX * flapWidth

            val baseLift = min(pageH * 0.016f, 11.dp.toPx()) * (1.06f - 0.36f * stiffness) * liftEnvelope
            val bendArch = min(flapWidth * 0.055f, 10.dp.toPx()) * (1.10f - 0.45f * stiffness) * liftEnvelope
            val topWeight = 0.48f + 0.52f * (-offsetBias).coerceAtLeast(0f)
            val botWeight = 0.48f + 0.52f * offsetBias.coerceAtLeast(0f)

            val flapTopY = pageTop - baseLift * topWeight
            val flapBotY = pageBottom + baseLift * botWeight

            val midOuterX = (flapTopX + flapBotX) * 0.5f
            val midOuterY = (flapTopY + flapBotY) * 0.5f
            val outerBow = min(pageW * 0.008f, 3.dp.toPx()) * (1f - 0.5f * stiffness) * liftEnvelope
            val outerCtrlX = midOuterX + toTurningX * outerBow
            val outerCtrlY = midOuterY

            val spanTopX = flapTopX - pTop.x
            val spanBotX = flapBotX - pBot.x

            // Cubic Beziers concentrate smooth bending near the crease while outer edges stay nearly straight
            val topC1X = pTop.x + spanTopX * 0.28f
            val topC1Y = pageTop - bendArch * topWeight
            val topC2X = pTop.x + spanTopX * 0.65f
            val topC2Y = flapTopY

            val botC1X = pBot.x + spanBotX * 0.65f
            val botC1Y = flapBotY
            val botC2X = pBot.x + spanBotX * 0.28f
            val botC2Y = pageBottom + bendArch * botWeight

            buffers.flapPath.apply {
                reset()
                moveTo(pTop.x, pTop.y)
                cubicTo(topC1X, topC1Y, topC2X, topC2Y, flapTopX, flapTopY)
                quadraticTo(outerCtrlX, outerCtrlY, flapBotX, flapBotY)
                cubicTo(botC1X, botC1Y, botC2X, botC2Y, pBot.x, pBot.y)
                quadraticTo(creaseCtrlX, creaseCtrlY, pTop.x, pTop.y)
                close()
            }

            val clipPadY = 20.dp.toPx()
            native.save()
            buffers.clipBounds.set(
                pageLeft,
                (pageTop - clipPadY).coerceAtLeast(0f),
                pageRight,
                (pageBottom + clipPadY).coerceAtMost(boxH)
            )
            native.clipRect(buffers.clipBounds)

            // 4a. Soft ambient shadow cast by the lifted outer leaf onto the unpeeled turning page
            val underShadowReach = (34.dp.toPx() * liftEnvelope + 8f)
            val underShadowEndX = outerCtrlX + toTurningX * underShadowReach
            native.save()
            native.clipPath(androidTurning)
            updateLinearShaderTransform(
                shader = buffers.underFlapShadowShader,
                matrix = buffers.shaderMatrix,
                startX = outerCtrlX,
                startY = outerCtrlY,
                endX = underShadowEndX,
                endY = outerCtrlY
            )
            buffers.underFlapShadowPaint.alpha = (255f * (0.15f + 0.85f * liftEnvelope)).roundToInt().coerceIn(0, 255)
            native.drawRect(pageLeft, pageTop, pageRight, pageBottom, buffers.underFlapShadowPaint)
            native.restore()

            // 4b. Translucent backside leaf with preserved paper transparency & mirrored ink
            native.save()
            native.clipPath(buffers.androidFlap)

            val paperAlpha = (BOOK_BACKSIDE_PAPER_ALPHA * 255f + 16f * (1f - liftEnvelope))
                .roundToInt()
                .coerceIn(0, 255)
            buffers.paperWashPaint.alpha = paperAlpha
            native.drawRect(
                pageLeft - 24f,
                (pageTop - clipPadY).coerceAtLeast(0f),
                pageRight + 24f,
                (pageBottom + clipPadY).coerceAtMost(boxH),
                buffers.paperWashPaint
            )

            // Mirrored & gently foreshortened backside artwork of the turning page
            val reflectBmp = validTurning ?: validLive
            if (reflectBmp != null) {
                val lineAngleDeg = Math.toDegrees(atan2(dy.toDouble(), dx.toDouble())).toFloat()
                val semiRigidScale = -(0.86f + 0.10f * (1f - liftEnvelope))
                native.save()
                buffers.bitmapMatrix.reset()
                buffers.bitmapMatrix.postTranslate(-pTop.x, -pTop.y)
                buffers.bitmapMatrix.postRotate(-lineAngleDeg)
                buffers.bitmapMatrix.postScale(1f, semiRigidScale)
                buffers.bitmapMatrix.postRotate(lineAngleDeg)
                buffers.bitmapMatrix.postTranslate(pTop.x, pTop.y)
                native.concat(buffers.bitmapMatrix)

                buffers.reflectedInkPaint.alpha = (BOOK_BACKSIDE_INK_ALPHA * 255f * (0.90f + 0.14f * liftEnvelope))
                    .roundToInt()
                    .coerceIn(0, 255)
                drawBitmapFittedInBox(
                    canvas = native,
                    bitmap = reflectBmp,
                    boxW = boxW,
                    boxH = boxH,
                    buffers = buffers,
                    paint = buffers.reflectedInkPaint
                )
                native.restore()
            }

            // Wide, subtle curve highlight & ambient shading across the bend radius
            updateLinearShaderTransform(
                shader = buffers.cylinderShadeShader,
                matrix = buffers.shaderMatrix,
                startX = midCreaseX,
                startY = midCreaseY,
                endX = midOuterX,
                endY = midOuterY
            )
            buffers.cylinderShadePaint.alpha = (255f * (0.35f + 0.65f * liftEnvelope)).roundToInt().coerceIn(0, 255)
            native.drawPath(buffers.androidFlap, buffers.cylinderShadePaint)
            native.restore()

            // 4c. Whisper-thin outer paper edge so the sheet separates cleanly without harsh lines
            buffers.outerRimPath.apply {
                reset()
                moveTo(flapTopX, flapTopY)
                quadraticTo(outerCtrlX, outerCtrlY, flapBotX, flapBotY)
            }
            buffers.rimStrokePaint.strokeWidth = 0.75.dp.toPx()
            buffers.rimStrokePaint.alpha = (22f * liftEnvelope).roundToInt().coerceIn(0, 255)
            native.drawPath(buffers.androidOuterRim, buffers.rimStrokePaint)

            native.restore()
        }
    }
}

/**
 * Non-mirrored horizontal book page turn used in Full Page mode.
 * Sweeps a vertical spine/fold smoothly across the page horizontally without diagonal curl or upside-down/mirrored text.
 */
fun DrawScope.drawHorizontalBookTurn(
    buffers: BookCurlScratchBuffers,
    boxW: Float,
    boxH: Float,
    progress: Float,
    movingRightToLeft: Boolean,
    allowLiveViewportUnderneath: Boolean,
    backgroundColor: Color,
    turningBitmap: Bitmap?,
    underneathBitmap: Bitmap?,
    liveBitmap: Bitmap
) {
    val validTurning = turningBitmap?.takeIf { !it.isRecycled }
    val validUnderneath = underneathBitmap?.takeIf { !it.isRecycled }
    val validLive = liveBitmap.takeIf { !it.isRecycled }
    val refBmp = validTurning ?: validUnderneath ?: validLive ?: return

    buffers.bgMaskPaint.color = backgroundColor.toArgb()

    val refW = refBmp.width.toFloat().coerceAtLeast(1f)
    val refH = refBmp.height.toFloat().coerceAtLeast(1f)
    val refScale = min(boxW / refW, boxH / refH)
    val pageW = (refW * refScale).coerceAtLeast(1f)
    val pageH = (refH * refScale).coerceAtLeast(1f)
    val pageLeft = (boxW - pageW) * 0.5f
    val pageTop = (boxH - pageH) * 0.5f
    val pageRight = pageLeft + pageW
    val pageBottom = pageTop + pageH

    val p = progress.coerceIn(0f, 1f)
    val smoothP = p * p * (3f - 2f * p)
    val sweepT = (p * 0.5f + smoothP * 0.5f).coerceIn(0f, 1f)
    val liftEnvelope = sin(p * PI.toFloat()).coerceIn(0f, 1f)

    // Vertical fold sweeps strictly horizontally from leading edge to opposite edge
    val foldX = if (movingRightToLeft) {
        pageRight - sweepT * pageW
    } else {
        pageLeft + sweepT * pageW
    }

    buffers.leftPolyPath.apply {
        reset()
        moveTo(pageLeft, pageTop)
        lineTo(foldX, pageTop)
        lineTo(foldX, pageBottom)
        lineTo(pageLeft, pageBottom)
        close()
    }
    buffers.rightPolyPath.apply {
        reset()
        moveTo(foldX, pageTop)
        lineTo(pageRight, pageTop)
        lineTo(pageRight, pageBottom)
        lineTo(foldX, pageBottom)
        close()
    }

    // When movingRightToLeft, the revealed half is on the RIGHT (foldX..pageRight) and turning half is on the LEFT (pageLeft..foldX)
    val turningComposePath = if (movingRightToLeft) buffers.leftPolyPath else buffers.rightPolyPath
    val underneathComposePath = if (movingRightToLeft) buffers.rightPolyPath else buffers.leftPolyPath
    val androidTurning = if (movingRightToLeft) buffers.androidLeftPoly else buffers.androidRightPoly
    val androidUnderneath = if (movingRightToLeft) buffers.androidRightPoly else buffers.androidLeftPoly

    val useExplicitUnderneath = (validUnderneath != null && validUnderneath !== liveBitmap) ||
        !allowLiveViewportUnderneath

    if (useExplicitUnderneath) {
        drawIntoCanvas { canvas ->
            val native = canvas.nativeCanvas
            native.drawRect(0f, 0f, boxW, boxH, buffers.bgMaskPaint)
            if (validUnderneath != null) {
                native.save()
                native.clipPath(androidUnderneath)
                drawBitmapFittedInBox(
                    canvas = native,
                    bitmap = validUnderneath,
                    boxW = boxW,
                    boxH = boxH,
                    buffers = buffers,
                    paint = buffers.pageBitmapPaint
                )
                native.restore()
            }
        }
    } else {
        clipPath(underneathComposePath, clipOp = ClipOp.Difference) {
            drawIntoCanvas { canvas ->
                canvas.nativeCanvas.drawRect(0f, 0f, boxW, boxH, buffers.bgMaskPaint)
            }
        }
    }

    drawIntoCanvas { canvas ->
        val native = canvas.nativeCanvas

        // Unpeeled front side of the turning page
        if (validTurning != null) {
            native.save()
            native.clipPath(androidTurning)
            native.drawRect(pageLeft, pageTop, pageRight, pageBottom, buffers.bgMaskPaint)
            drawBitmapFittedInBox(
                canvas = native,
                bitmap = validTurning,
                boxW = boxW,
                boxH = boxH,
                buffers = buffers,
                paint = buffers.pageBitmapPaint
            )
            native.restore()
        }

        // Soft vertical crease shadow cast onto the revealed page underneath
        val shadowReach = (pageW * (0.10f + 0.08f * liftEnvelope)).coerceAtLeast(18.dp.toPx())
        val shadowEndX = if (movingRightToLeft) foldX + shadowReach else foldX - shadowReach
        native.save()
        native.clipPath(androidUnderneath)
        updateLinearShaderTransform(
            shader = buffers.revealedShadowShader,
            matrix = buffers.shaderMatrix,
            startX = foldX,
            startY = pageTop,
            endX = shadowEndX,
            endY = pageTop
        )
        buffers.revealedShadowPaint.alpha = (255f * (0.20f + 0.80f * liftEnvelope)).roundToInt().coerceIn(0, 255)
        native.drawRect(pageLeft, pageTop, pageRight, pageBottom, buffers.revealedShadowPaint)
        native.restore()

        // Non-mirrored translucent paper turn band on the turning side near the vertical fold
        val turnSpan = if (movingRightToLeft) (pageRight - foldX) else (foldX - pageLeft)
        val bandWidth = min(turnSpan * 0.45f, pageW * 0.22f)
        if (bandWidth > 2f && liftEnvelope > 0.01f) {
            val bandStartX = foldX
            val bandEndX = if (movingRightToLeft) foldX - bandWidth else foldX + bandWidth
            val bandLeft = min(bandStartX, bandEndX).coerceIn(pageLeft, pageRight)
            val bandRight = max(bandStartX, bandEndX).coerceIn(pageLeft, pageRight)
            if (bandRight > bandLeft) {
                native.save()
                native.clipPath(androidTurning)
                updateLinearShaderTransform(
                    shader = buffers.cylinderShadeShader,
                    matrix = buffers.shaderMatrix,
                    startX = bandStartX,
                    startY = pageTop,
                    endX = bandEndX,
                    endY = pageTop
                )
                buffers.cylinderShadePaint.alpha = (255f * 0.65f * liftEnvelope).roundToInt().coerceIn(0, 255)
                native.drawRect(bandLeft, pageTop, bandRight, pageBottom, buffers.cylinderShadePaint)
                native.restore()
            }
        }

        // Subtle vertical fold edge highlight/stroke
        if (liftEnvelope > 0.02f) {
            buffers.rimStrokePaint.strokeWidth = 1.dp.toPx()
            buffers.rimStrokePaint.alpha = (44f * liftEnvelope).roundToInt().coerceIn(0, 255)
            native.drawLine(foldX, pageTop, foldX, pageBottom, buffers.rimStrokePaint)
        }
    }
}

private data class SpreadBoxMetrics(
    val left: Float,
    val top: Float,
    val width: Float,
    val height: Float
)

private fun computeSpreadBoxMetrics(
    visual: SpreadCurlVisual,
    boxW: Float,
    boxH: Float
): SpreadBoxMetrics? {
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
    return SpreadBoxMetrics(
        left = (boxW - fitW) * 0.5f,
        top = (boxH - fitH) * 0.5f,
        width = fitW,
        height = fitH
    )
}

private fun drawSpreadVisualInBox(
    canvas: Canvas,
    visual: SpreadCurlVisual,
    boxW: Float,
    boxH: Float,
    buffers: BookCurlScratchBuffers,
    paint: Paint,
    drawSpineGutter: Boolean,
    gutterWidthPx: Float
) {
    val validLeft = visual.leftBitmap?.takeIf { !it.isRecycled }
    val validRight = visual.rightBitmap?.takeIf { !it.isRecycled }
    val metrics = computeSpreadBoxMetrics(visual, boxW, boxH) ?: return

    if (visual.isWideSinglePage) {
        val wideBmp = validLeft ?: validRight ?: return
        buffers.srcRect.set(0, 0, wideBmp.width, wideBmp.height)
        buffers.dstRect.set(
            metrics.left,
            metrics.top,
            metrics.left + metrics.width,
            metrics.top + metrics.height
        )
        canvas.drawBitmap(wideBmp, buffers.srcRect, buffers.dstRect, paint)
        if (drawSpineGutter) {
            val spineX = metrics.left + metrics.width * 0.5f
            val gHalf = gutterWidthPx * 0.5f
            updateLinearShaderTransform(
                shader = buffers.spineGutterShader,
                matrix = buffers.shaderMatrix,
                startX = spineX - gHalf,
                startY = metrics.top,
                endX = spineX + gHalf,
                endY = metrics.top
            )
            canvas.drawRect(
                spineX - gHalf,
                metrics.top,
                spineX + gHalf,
                metrics.top + metrics.height,
                buffers.spineGutterPaint
            )
        }
        return
    }

    val halfW = metrics.width * 0.5f
    val spineX = metrics.left + halfW

    if (validLeft != null) {
        val bW = validLeft.width.toFloat().coerceAtLeast(1f)
        val bH = validLeft.height.toFloat().coerceAtLeast(1f)
        val scaleL = min(halfW / bW, metrics.height / bH)
        val drawW = bW * scaleL
        val drawH = bH * scaleL
        val drawLeft = spineX - drawW
        val drawTop = metrics.top + (metrics.height - drawH) * 0.5f
        buffers.srcRect.set(0, 0, validLeft.width, validLeft.height)
        buffers.dstRect.set(drawLeft, drawTop, drawLeft + drawW, drawTop + drawH)
        canvas.drawBitmap(validLeft, buffers.srcRect, buffers.dstRect, paint)
    }

    if (validRight != null) {
        val bW = validRight.width.toFloat().coerceAtLeast(1f)
        val bH = validRight.height.toFloat().coerceAtLeast(1f)
        val scaleR = min(halfW / bW, metrics.height / bH)
        val drawW = bW * scaleR
        val drawH = bH * scaleR
        val drawLeft = spineX
        val drawTop = metrics.top + (metrics.height - drawH) * 0.5f
        buffers.srcRect.set(0, 0, validRight.width, validRight.height)
        buffers.dstRect.set(drawLeft, drawTop, drawLeft + drawW, drawTop + drawH)
        canvas.drawBitmap(validRight, buffers.srcRect, buffers.dstRect, paint)
    }

    if (drawSpineGutter && validLeft != null && validRight != null) {
        val gHalf = gutterWidthPx * 0.5f
        updateLinearShaderTransform(
            shader = buffers.spineGutterShader,
            matrix = buffers.shaderMatrix,
            startX = spineX - gHalf,
            startY = metrics.top,
            endX = spineX + gHalf,
            endY = metrics.top
        )
        canvas.drawRect(
            spineX - gHalf,
            metrics.top,
            spineX + gHalf,
            metrics.top + metrics.height,
            buffers.spineGutterPaint
        )
    }
}

private fun drawSpreadBacksideForFlap(
    canvas: Canvas,
    destVisual: SpreadCurlVisual?,
    fallbackTurningVisual: SpreadCurlVisual?,
    destSideIsLeft: Boolean,
    boxW: Float,
    boxH: Float,
    flapEdgeX: Float,
    buffers: BookCurlScratchBuffers,
    paint: Paint
) {
    if (destVisual == null) {
        // Graceful fallback if adjacent spread is not yet decoded during a fast finger drag:
        // render mirrored & attenuated ink of the turning page over warm paper so flap is never blank.
        val fallbackBmp = if (destSideIsLeft) {
            fallbackTurningVisual?.rightBitmap?.takeIf { !it.isRecycled }
                ?: fallbackTurningVisual?.referenceBitmap
        } else {
            fallbackTurningVisual?.leftBitmap?.takeIf { !it.isRecycled }
                ?: fallbackTurningVisual?.referenceBitmap
        } ?: return

        val fallbackMetrics = computeSpreadBoxMetrics(fallbackTurningVisual ?: return, boxW, boxH) ?: return
        val halfW = fallbackMetrics.width * 0.5f
        val spineX = fallbackMetrics.left + halfW
        val bW = fallbackBmp.width.toFloat().coerceAtLeast(1f)
        val bH = fallbackBmp.height.toFloat().coerceAtLeast(1f)
        val scale = min(halfW / bW, fallbackMetrics.height / bH)
        val drawW = bW * scale
        val drawH = bH * scale
        val drawTop = fallbackMetrics.top + (fallbackMetrics.height - drawH) * 0.5f
        val drawLeft = if (destSideIsLeft) {
            flapEdgeX.coerceAtLeast(spineX - drawW)
        } else {
            flapEdgeX.coerceAtMost(spineX + drawW) - drawW
        }

        buffers.reflectedInkPaint.alpha = (BOOK_BACKSIDE_INK_ALPHA * 255f).roundToInt().coerceIn(0, 255)
        nativeDrawMirroredHalf(
            canvas = canvas,
            bitmap = fallbackBmp,
            srcIsLeftHalf = !destSideIsLeft,
            isWideSinglePage = fallbackTurningVisual.isWideSinglePage,
            drawLeft = drawLeft,
            drawTop = drawTop,
            drawW = drawW,
            drawH = drawH,
            buffers = buffers,
            paint = buffers.reflectedInkPaint
        )
        return
    }

    val destMetrics = computeSpreadBoxMetrics(destVisual, boxW, boxH) ?: return
    val destHalfW = destMetrics.width * 0.5f
    val destSpineX = destMetrics.left + destHalfW
    val destPageRight = destMetrics.left + destMetrics.width

    if (destVisual.isWideSinglePage) {
        val wideBmp = destVisual.referenceBitmap ?: return
        val halfSrcW = (wideBmp.width / 2).coerceAtLeast(1)
        if (destSideIsLeft) {
            buffers.srcRect.set(0, 0, halfSrcW, wideBmp.height)
            val drawLeft = flapEdgeX.coerceAtLeast(destMetrics.left)
            buffers.dstRect.set(
                drawLeft,
                destMetrics.top,
                drawLeft + destHalfW,
                destMetrics.top + destMetrics.height
            )
        } else {
            buffers.srcRect.set(halfSrcW, 0, wideBmp.width, wideBmp.height)
            val drawRight = flapEdgeX.coerceAtMost(destPageRight)
            val drawLeft = drawRight - destHalfW
            buffers.dstRect.set(
                drawLeft,
                destMetrics.top,
                drawRight,
                destMetrics.top + destMetrics.height
            )
        }
        canvas.drawBitmap(wideBmp, buffers.srcRect, buffers.dstRect, paint)
        return
    }

    val targetBmp = if (destSideIsLeft) {
        destVisual.leftBitmap?.takeIf { !it.isRecycled }
    } else {
        destVisual.rightBitmap?.takeIf { !it.isRecycled }
    } ?: return

    val bW = targetBmp.width.toFloat().coerceAtLeast(1f)
    val bH = targetBmp.height.toFloat().coerceAtLeast(1f)
    val scale = min(destHalfW / bW, destMetrics.height / bH)
    val drawW = bW * scale
    val drawH = bH * scale
    val drawTop = destMetrics.top + (destMetrics.height - drawH) * 0.5f

    val drawLeft = if (destSideIsLeft) {
        flapEdgeX.coerceAtLeast(destSpineX - drawW)
    } else {
        val drawRight = flapEdgeX.coerceAtMost(destSpineX + drawW)
        drawRight - drawW
    }

    buffers.srcRect.set(0, 0, targetBmp.width, targetBmp.height)
    buffers.dstRect.set(drawLeft, drawTop, drawLeft + drawW, drawTop + drawH)
    canvas.drawBitmap(targetBmp, buffers.srcRect, buffers.dstRect, paint)
}

private fun nativeDrawMirroredHalf(
    canvas: Canvas,
    bitmap: Bitmap,
    srcIsLeftHalf: Boolean,
    isWideSinglePage: Boolean,
    drawLeft: Float,
    drawTop: Float,
    drawW: Float,
    drawH: Float,
    buffers: BookCurlScratchBuffers,
    paint: Paint
) {
    if (bitmap.isRecycled) return
    val halfSrcW = (bitmap.width / 2).coerceAtLeast(1)
    if (isWideSinglePage) {
        if (srcIsLeftHalf) {
            buffers.srcRect.set(0, 0, halfSrcW, bitmap.height)
        } else {
            buffers.srcRect.set(halfSrcW, 0, bitmap.width, bitmap.height)
        }
    } else {
        buffers.srcRect.set(0, 0, bitmap.width, bitmap.height)
    }
    canvas.save()
    val pivotX = drawLeft + drawW * 0.5f
    canvas.scale(-1f, 1f, pivotX, drawTop)
    buffers.dstRect.set(drawLeft, drawTop, drawLeft + drawW, drawTop + drawH)
    canvas.drawBitmap(bitmap, buffers.srcRect, buffers.dstRect, paint)
    canvas.restore()
}

/**
 * Draws the realistic semi-rigid book page-turn curl over a 2-page landscape spread.
 * Only the active half-page leaf turns around the center spine while the opposite page of the spread
 * stays stationary until covered progressively by the opaque, softly shaded backside revealing the
 * destination page across the full half-page leaf width.
 */
fun DrawScope.drawRealisticBookSpreadCurl(
    buffers: BookCurlScratchBuffers,
    boxW: Float,
    boxH: Float,
    progress: Float,
    grabYFraction: Float,
    movingRightToLeft: Boolean,
    turningOnLeftSide: Boolean,
    allowLiveViewportUnderneath: Boolean,
    backgroundColor: Color,
    turningVisual: SpreadCurlVisual?,
    underneathVisual: SpreadCurlVisual?,
    liveVisual: SpreadCurlVisual
) {
    val validTurning = turningVisual?.takeIf { it.hasValidBitmap() }
    val validUnderneath = underneathVisual?.takeIf { it.hasValidBitmap() }
    val validLive = liveVisual.takeIf { it.hasValidBitmap() }

    val isAdvancingTurn = (movingRightToLeft == turningOnLeftSide)
    val beforeSpread = if (isAdvancingTurn) validTurning else validUnderneath
    val afterSpread = if (isAdvancingTurn) validUnderneath else validTurning

    val refVisual = beforeSpread ?: afterSpread ?: validLive ?: return
    val refMetrics = computeSpreadBoxMetrics(refVisual, boxW, boxH) ?: return
    val afterMetrics = afterSpread?.let { computeSpreadBoxMetrics(it, boxW, boxH) }

    buffers.bgMaskPaint.color = backgroundColor.toArgb()

    val pageW = refMetrics.width
    val pageH = refMetrics.height
    val pageLeft = refMetrics.left
    val pageTop = refMetrics.top
    val pageRight = pageLeft + pageW
    val pageBottom = pageTop + pageH
    val halfW = (pageW * 0.5f).coerceAtLeast(1f)
    val spineX = pageLeft + halfW

    val p = progress.coerceIn(0f, 1f)
    val smoothP = p * p * (3f - 2f * p)
    val sweepT = (p * 0.55f + smoothP * 0.45f).coerceIn(0f, 1f)
    val liftSin = sin(p * PI.toFloat()).coerceIn(0f, 1f)
    val liftEnvelope = liftSin.pow(1.4f).coerceIn(0f, 1f)

    // Phase 1 (0..0.65): peel the turning half-page leaf from outer edge toward the center spine
    // Phase 2 (0.65..1.0): hinge at the spine and unfold/settle the full half-width leaf flat onto the destination half
    val peelEndT = 0.65f
    val peelT = (sweepT / peelEndT).coerceIn(0f, 1f)
    val settleT = ((sweepT - peelEndT) / (1f - peelEndT)).coerceIn(0f, 1f)

    val stiffness = BOOK_PAGE_STIFFNESS.coerceIn(0f, 1f)
    val radiusRatio = BOOK_CURL_RADIUS_RATIO.coerceIn(0.35f, 0.50f)
    val curveRadius = halfW * radiusRatio

    val offsetBias = ((grabYFraction.coerceIn(0.08f, 0.92f) - 0.5f) * 2f).coerceIn(-0.84f, 0.84f)
    val maxHalfSlant = min(halfW * 0.14f, pageH * 0.08f) * (1.12f - 0.35f * stiffness)
    val activeSlantFactor = liftEnvelope * (1f - settleT)
    val halfSlant = maxHalfSlant * offsetBias * activeSlantFactor

    val foldMidX: Float
    val topX: Float
    val bottomX: Float
    if (movingRightToLeft) {
        foldMidX = pageRight - peelT * halfW
        topX = (foldMidX + halfSlant).coerceIn(spineX, pageRight)
        bottomX = (foldMidX - halfSlant).coerceIn(spineX, pageRight)
    } else {
        foldMidX = pageLeft + peelT * halfW
        topX = (foldMidX - halfSlant).coerceIn(pageLeft, spineX)
        bottomX = (foldMidX + halfSlant).coerceIn(pageLeft, spineX)
    }

    val bowSign = if (movingRightToLeft) -1f else 1f
    val bowAmount = min(halfW * 0.032f, 10.dp.toPx()) * (1.1f - 0.55f * stiffness) * activeSlantFactor * bowSign
    val creaseCtrlX = if (movingRightToLeft) {
        ((topX + bottomX) * 0.5f + bowAmount).coerceIn(spineX - 8f, pageRight + 12f)
    } else {
        ((topX + bottomX) * 0.5f + bowAmount).coerceIn(pageLeft - 12f, spineX + 8f)
    }
    val creaseCtrlY = pageTop + pageH * 0.5f

    // Partition screen along the active crease (0..foldX vs foldX..boxW)
    buffers.leftPolyPath.apply {
        reset()
        moveTo(0f, 0f)
        lineTo(topX, 0f)
        lineTo(topX, pageTop)
        quadraticTo(creaseCtrlX, creaseCtrlY, bottomX, pageBottom)
        lineTo(bottomX, boxH)
        lineTo(0f, boxH)
        close()
    }
    buffers.rightPolyPath.apply {
        reset()
        moveTo(topX, 0f)
        lineTo(boxW, 0f)
        lineTo(boxW, boxH)
        lineTo(bottomX, boxH)
        lineTo(bottomX, pageBottom)
        quadraticTo(creaseCtrlX, creaseCtrlY, topX, pageTop)
        close()
    }

    // When movingRightToLeft: left side (0..foldX) holds stationary left page + unpeeled right stub;
    // right side (foldX..boxW) reveals afterSpread's right page underneath.
    val underneathComposePath = if (movingRightToLeft) buffers.rightPolyPath else buffers.leftPolyPath
    val androidTurning = if (movingRightToLeft) buffers.androidLeftPoly else buffers.androidRightPoly
    val androidUnderneath = if (movingRightToLeft) buffers.androidRightPoly else buffers.androidLeftPoly
    val gutterW = 14.dp.toPx()

    // 1. Preserve background & render newly uncovered half of afterSpread on the source side
    val useExplicitUnderneath = (afterSpread != null && !afterSpread.hasSameBitmaps(liveVisual)) ||
        !allowLiveViewportUnderneath

    if (useExplicitUnderneath) {
        drawIntoCanvas { canvas ->
            val native = canvas.nativeCanvas
            native.drawRect(0f, 0f, boxW, boxH, buffers.bgMaskPaint)
            if (afterSpread != null) {
                native.save()
                native.clipPath(androidUnderneath)
                drawSpreadVisualInBox(
                    canvas = native,
                    visual = afterSpread,
                    boxW = boxW,
                    boxH = boxH,
                    buffers = buffers,
                    paint = buffers.pageBitmapPaint,
                    drawSpineGutter = true,
                    gutterWidthPx = gutterW
                )
                native.restore()
            }
        }
    } else {
        clipPath(underneathComposePath, clipOp = ClipOp.Difference) {
            drawIntoCanvas { canvas ->
                canvas.nativeCanvas.drawRect(0f, 0f, boxW, boxH, buffers.bgMaskPaint)
            }
        }
    }

    val pTop = Offset(topX, pageTop)
    val pBot = Offset(bottomX, pageBottom)
    val dx = pBot.x - pTop.x
    val dy = pBot.y - pTop.y
    val len = hypot(dx, dy).coerceAtLeast(1f)
    val ux = dx / len
    val uy = dy / len
    val nx = -uy
    val ny = ux
    val midCreaseX = (pTop.x + pBot.x) * 0.5f
    val midCreaseY = (pTop.y + pBot.y) * 0.5f
    val toRevealedSign = if (movingRightToLeft) -1f else 1f
    val toTurningX = if (movingRightToLeft) -1f else 1f

    drawIntoCanvas { canvas ->
        val native = canvas.nativeCanvas

        // 2. Wide, soft feathered shadow cast onto the newly uncovered page underneath
        val shadowWidth = (halfW * (0.14f + 0.12f * liftEnvelope)).coerceAtLeast(20.dp.toPx())
        native.save()
        native.clipPath(androidUnderneath)
        val shadowStartX = midCreaseX - nx * (toRevealedSign * 2f)
        val shadowStartY = midCreaseY - ny * (toRevealedSign * 2f)
        val shadowEndX = midCreaseX + nx * (toRevealedSign * shadowWidth)
        val shadowEndY = midCreaseY + ny * (toRevealedSign * shadowWidth)
        updateLinearShaderTransform(
            shader = buffers.revealedShadowShader,
            matrix = buffers.shaderMatrix,
            startX = shadowStartX,
            startY = shadowStartY,
            endX = shadowEndX,
            endY = shadowEndY
        )
        buffers.revealedShadowPaint.alpha = (255f * (0.14f + 0.86f * liftEnvelope)).roundToInt().coerceIn(0, 255)
        native.drawRect(0f, 0f, boxW, boxH, buffers.revealedShadowPaint)
        native.restore()

        // 3. Draw beforeSpread inside androidTurning so the opposite page of the pair stays stationary and visible
        if (beforeSpread != null) {
            native.save()
            native.clipPath(androidTurning)
            native.drawRect(0f, 0f, boxW, boxH, buffers.bgMaskPaint)
            buffers.pageBitmapPaint.alpha = 255
            drawSpreadVisualInBox(
                canvas = native,
                visual = beforeSpread,
                boxW = boxW,
                boxH = boxH,
                buffers = buffers,
                paint = buffers.pageBitmapPaint,
                drawSpineGutter = true,
                gutterWidthPx = gutterW
            )
            native.restore()
        }

        // 4. Semi-rigid lifted half-page flap with wide curve radius and full half-page width on settle
        val peeledSpan = (peelT * halfW).coerceAtLeast(0f)
        val flatCarryRatio = 0.86f + 0.10f * stiffness
        val curveAllowance = curveRadius * 0.12f * (1f - 0.30f * stiffness) * liftEnvelope
        val peelFlapWidth = (peeledSpan * flatCarryRatio - curveAllowance * (peeledSpan / halfW))
            .coerceAtLeast(peeledSpan * 0.80f)
        val flapWidth = peelFlapWidth + (halfW - peelFlapWidth) * settleT

        if (flapWidth > 2.5f) {
            val flapTopX = pTop.x + toTurningX * flapWidth
            val flapBotX = pBot.x + toTurningX * flapWidth

            val baseLift = min(pageH * 0.016f, 11.dp.toPx()) * (1.06f - 0.36f * stiffness) * liftEnvelope
            val bendArch = min(flapWidth * 0.055f, 10.dp.toPx()) * (1.10f - 0.45f * stiffness) * liftEnvelope
            val topWeight = 0.48f + 0.52f * (-offsetBias).coerceAtLeast(0f)
            val botWeight = 0.48f + 0.52f * offsetBias.coerceAtLeast(0f)

            val flapTopY = pageTop - baseLift * topWeight
            val flapBotY = pageBottom + baseLift * botWeight

            val midOuterX = (flapTopX + flapBotX) * 0.5f
            val midOuterY = (flapTopY + flapBotY) * 0.5f
            val outerBow = min(halfW * 0.012f, 3.dp.toPx()) * (1f - 0.5f * stiffness) * liftEnvelope
            val outerCtrlX = midOuterX + toTurningX * outerBow
            val outerCtrlY = midOuterY

            val spanTopX = flapTopX - pTop.x
            val spanBotX = flapBotX - pBot.x

            val topC1X = pTop.x + spanTopX * 0.28f
            val topC1Y = pageTop - bendArch * topWeight
            val topC2X = pTop.x + spanTopX * 0.65f
            val topC2Y = flapTopY

            val botC1X = pBot.x + spanBotX * 0.65f
            val botC1Y = flapBotY
            val botC2X = pBot.x + spanBotX * 0.28f
            val botC2Y = pageBottom + bendArch * botWeight

            buffers.flapPath.apply {
                reset()
                moveTo(pTop.x, pTop.y)
                cubicTo(topC1X, topC1Y, topC2X, topC2Y, flapTopX, flapTopY)
                quadraticTo(outerCtrlX, outerCtrlY, flapBotX, flapBotY)
                cubicTo(botC1X, botC1Y, botC2X, botC2Y, pBot.x, pBot.y)
                quadraticTo(creaseCtrlX, creaseCtrlY, pTop.x, pTop.y)
                close()
            }

            val clipPadY = 20.dp.toPx()
            val clipLeft = min(pageLeft, afterMetrics?.left ?: pageLeft)
            val clipRight = max(pageRight, (afterMetrics?.let { it.left + it.width } ?: pageRight))
            val clipTop = (min(pageTop, afterMetrics?.top ?: pageTop) - clipPadY).coerceAtLeast(0f)
            val clipBottom = (max(pageBottom, (afterMetrics?.let { it.top + it.height } ?: pageBottom)) + clipPadY).coerceAtMost(boxH)

            native.save()
            buffers.clipBounds.set(clipLeft, clipTop, clipRight, clipBottom)
            native.clipRect(buffers.clipBounds)

            // 4a. Soft ambient shadow cast by lifted leaf onto the stationary/unpeeled turning spread underneath
            val underShadowReach = (34.dp.toPx() * liftEnvelope + 8f)
            val underShadowEndX = outerCtrlX + toTurningX * underShadowReach
            native.save()
            native.clipPath(androidTurning)
            updateLinearShaderTransform(
                shader = buffers.underFlapShadowShader,
                matrix = buffers.shaderMatrix,
                startX = outerCtrlX,
                startY = outerCtrlY,
                endX = underShadowEndX,
                endY = outerCtrlY
            )
            buffers.underFlapShadowPaint.alpha = (255f * (0.10f + 0.90f * liftEnvelope)).roundToInt().coerceIn(0, 255)
            native.drawRect(clipLeft, clipTop, clipRight, clipBottom, buffers.underFlapShadowPaint)
            native.restore()

            // 4b. Opaque warm-paper backside revealing the destination page cleanly across the flap
            native.save()
            native.clipPath(buffers.androidFlap)

            buffers.paperWashPaint.alpha = 255
            native.drawRect(
                clipLeft - 24f,
                clipTop,
                clipRight + 24f,
                clipBottom,
                buffers.paperWashPaint
            )

            val flapEdgeX = if (movingRightToLeft) {
                min(flapTopX, min(flapBotX, outerCtrlX))
            } else {
                max(flapTopX, max(flapBotX, outerCtrlX))
            }
            // Gently paper-attenuated while lifted, easing smoothly to full crisp opacity (255) at settle
            buffers.pageBitmapPaint.alpha = (224f + 31f * (1f - liftEnvelope)).roundToInt().coerceIn(224, 255)
            drawSpreadBacksideForFlap(
                canvas = native,
                destVisual = afterSpread,
                fallbackTurningVisual = beforeSpread,
                destSideIsLeft = movingRightToLeft,
                boxW = boxW,
                boxH = boxH,
                flapEdgeX = flapEdgeX,
                buffers = buffers,
                paint = buffers.pageBitmapPaint
            )
            buffers.pageBitmapPaint.alpha = 255

            updateLinearShaderTransform(
                shader = buffers.cylinderShadeShader,
                matrix = buffers.shaderMatrix,
                startX = midCreaseX,
                startY = midCreaseY,
                endX = midOuterX,
                endY = midOuterY
            )
            buffers.cylinderShadePaint.alpha = (255f * 0.85f * liftEnvelope).roundToInt().coerceIn(0, 255)
            native.drawPath(buffers.androidFlap, buffers.cylinderShadePaint)
            native.restore()

            // 4c. Whisper-thin outer edge highlight fading smoothly on settle
            buffers.outerRimPath.apply {
                reset()
                moveTo(flapTopX, flapTopY)
                quadraticTo(outerCtrlX, outerCtrlY, flapBotX, flapBotY)
            }
            buffers.rimStrokePaint.strokeWidth = 0.75.dp.toPx()
            buffers.rimStrokePaint.alpha = (22f * liftEnvelope).roundToInt().coerceIn(0, 255)
            native.drawPath(buffers.androidOuterRim, buffers.rimStrokePaint)

            native.restore()
        }
    }
}



