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
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Reusable scratch buffers and paints for book page-turn curl rendering.
 * Keeps per-frame allocations at zero so animations stay smooth even on e-readers and low-power tablets.
 */
@Stable
class BookCurlScratchBuffers {
    val leftPolyPath = Path()
    val rightPolyPath = Path()
    val flapPath = Path()
    val crestPath = Path()
    val outerRimPath = Path()

    val androidLeftPoly: android.graphics.Path = leftPolyPath.asAndroidPath()
    val androidRightPoly: android.graphics.Path = rightPolyPath.asAndroidPath()
    val androidFlap: android.graphics.Path = flapPath.asAndroidPath()
    val androidCrest: android.graphics.Path = crestPath.asAndroidPath()
    val androidOuterRim: android.graphics.Path = outerRimPath.asAndroidPath()

    val dstRect = RectF()
    val srcRect = android.graphics.Rect()
    val clipBounds = RectF()

    val bitmapMatrix = Matrix()
    val shaderMatrix = Matrix()

    val bgMaskPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFF0E1014.toInt()
        style = Paint.Style.FILL
    }

    val pageBitmapPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

    val dimOverlayPaint = Paint().apply {
        color = AndroidColor.BLACK
        style = Paint.Style.FILL
    }

    val paperWashPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        // Translucent warm-white paper sheet so the page behind softly shows through
        color = AndroidColor.argb(202, 252, 249, 243)
        style = Paint.Style.FILL
    }

    val reflectedInkPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
        // Attenuated mirrored ink visible through the curled paper backside
        alpha = 72
    }

    val revealedShadowShader = LinearGradient(
        0f, 0f, 1f, 0f,
        intArrayOf(
            AndroidColor.argb(132, 0, 0, 0),
            AndroidColor.argb(72, 0, 0, 0),
            AndroidColor.argb(24, 0, 0, 0),
            AndroidColor.TRANSPARENT
        ),
        floatArrayOf(0f, 0.22f, 0.56f, 1f),
        Shader.TileMode.CLAMP
    )
    val revealedShadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        shader = revealedShadowShader
        style = Paint.Style.FILL
    }

    val underFlapShadowShader = LinearGradient(
        0f, 0f, 1f, 0f,
        intArrayOf(
            AndroidColor.argb(96, 0, 0, 0),
            AndroidColor.argb(38, 0, 0, 0),
            AndroidColor.TRANSPARENT
        ),
        floatArrayOf(0f, 0.38f, 1f),
        Shader.TileMode.CLAMP
    )
    val underFlapShadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        shader = underFlapShadowShader
        style = Paint.Style.FILL
    }

    val cylinderShadeShader = LinearGradient(
        0f, 0f, 1f, 0f,
        intArrayOf(
            AndroidColor.argb(42, 28, 26, 24),
            AndroidColor.argb(192, 255, 255, 255),
            AndroidColor.argb(115, 255, 255, 255),
            AndroidColor.argb(34, 224, 220, 212),
            AndroidColor.argb(46, 32, 30, 28),
            AndroidColor.argb(92, 24, 22, 20)
        ),
        floatArrayOf(0f, 0.16f, 0.38f, 0.68f, 0.90f, 1f),
        Shader.TileMode.CLAMP
    )
    val cylinderShadePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        shader = cylinderShadeShader
        style = Paint.Style.FILL
    }

    val crestStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = AndroidColor.WHITE
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }

    val rimStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = AndroidColor.BLACK
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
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
    turningBitmap: Bitmap?,
    underneathBitmap: Bitmap?,
    liveBitmap: Bitmap
) {
    val validTurning = turningBitmap?.takeIf { !it.isRecycled }
    val validUnderneath = underneathBitmap?.takeIf { !it.isRecycled }
    val validLive = liveBitmap.takeIf { !it.isRecycled }
    val refBmp = validTurning ?: validUnderneath ?: validLive ?: return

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
    val curlStrength = sin(p * PI.toFloat()).coerceIn(0f, 1f)
    val offsetBias = ((grabYFraction.coerceIn(0.06f, 0.94f) - 0.5f) * 2f).coerceIn(-0.88f, 0.88f)
    val maxHalfSlant = min(pageW * 0.28f, pageH * 0.26f)
    val halfSlant = maxHalfSlant * offsetBias * curlStrength

    val foldMidX: Float
    val topX: Float
    val bottomX: Float
    if (movingRightToLeft) {
        foldMidX = pageRight - p * pageW
        topX = (foldMidX + halfSlant).coerceIn(pageLeft, pageRight)
        bottomX = (foldMidX - halfSlant).coerceIn(pageLeft, pageRight)
    } else {
        foldMidX = pageLeft + p * pageW
        topX = (foldMidX - halfSlant).coerceIn(pageLeft, pageRight)
        bottomX = (foldMidX + halfSlant).coerceIn(pageLeft, pageRight)
    }

    val bowSign = if (movingRightToLeft) -1f else 1f
    val bowAmount = min(pageW * 0.048f, 18.dp.toPx()) * curlStrength * bowSign
    val creaseCtrlX = ((topX + bottomX) * 0.5f + bowAmount)
        .coerceIn(pageLeft - 24f, pageRight + 24f)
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

    // 1. Mask live viewport outside underneathPath or draw explicit preview page underneath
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
    val toTurningSign = -toRevealedSign

    drawIntoCanvas { canvas ->
        val native = canvas.nativeCanvas

        // 2. Soft feathered shadow falling onto the revealed page underneath
        val shadowWidth = (66.dp.toPx() * (0.30f + 0.70f * curlStrength)).coerceAtLeast(12f)
        native.save()
        native.clipPath(androidUnderneath)

        val subtleDim = if (movingRightToLeft == turningOnLeftSide) {
            0.05f * (1f - p)
        } else {
            0.05f * p
        }
        if (subtleDim > 0.002f) {
            buffers.dimOverlayPaint.alpha = (subtleDim * 255f).roundToInt().coerceIn(0, 255)
            native.drawRect(pageLeft, pageTop, pageRight, pageBottom, buffers.dimOverlayPaint)
        }

        val shadowStartX = midCreaseX - nx * (toRevealedSign * 4f)
        val shadowStartY = midCreaseY - ny * (toRevealedSign * 4f)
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
        buffers.revealedShadowPaint.alpha = (255f * (0.25f + 0.75f * curlStrength)).roundToInt().coerceIn(0, 255)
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
            val bendShade = if (movingRightToLeft == turningOnLeftSide) p else (1f - p)
            val bendAlpha = (0.08f * bendShade * 255f).roundToInt().coerceIn(0, 255)
            if (bendAlpha > 0) {
                buffers.dimOverlayPaint.alpha = bendAlpha
                native.drawRect(pageLeft, pageTop, pageRight, pageBottom, buffers.dimOverlayPaint)
            }
            native.restore()
        }

        // 4. Curved cylindrical backside flap with translucent paper wash & mirrored ink bleed-through
        val cornerEdgeX = if (turningOnLeftSide) pageRight else pageLeft
        val maxFlapSpan = min(pageW * 0.30f, 126.dp.toPx()) * (0.28f + 0.72f * curlStrength)

        fun computeFlapX(cx: Float, cy: Float): Float {
            val signedD = (cx - pTop.x) * nx + (cy - pTop.y) * ny
            val dist = abs(signedD)
            val projX = cx - nx * signedD
            val effectiveDist = dist / (1f + dist / maxFlapSpan.coerceAtLeast(1f))
            return projX + nx * (toTurningSign * effectiveDist)
        }

        fun computeFlapY(cx: Float, cy: Float): Float {
            val signedD = (cx - pTop.x) * nx + (cy - pTop.y) * ny
            val dist = abs(signedD)
            val projY = cy - ny * signedD
            val effectiveDist = dist / (1f + dist / maxFlapSpan.coerceAtLeast(1f))
            return projY + ny * (toTurningSign * effectiveDist)
        }

        val flapTopX = computeFlapX(cornerEdgeX, pageTop)
        val flapTopY = computeFlapY(cornerEdgeX, pageTop)
        val flapBotX = computeFlapX(cornerEdgeX, pageBottom)
        val flapBotY = computeFlapY(cornerEdgeX, pageBottom)

        val midOuterX = (flapTopX + flapBotX) * 0.5f
        val midOuterY = (flapTopY + flapBotY) * 0.5f
        val flapThickness = hypot(midOuterX - midCreaseX, midOuterY - midCreaseY)

        if (flapThickness > 2.5f) {
            val outerBow = abs(bowAmount) * 0.45f
            val outerCtrlX = midOuterX + nx * (toTurningSign * outerBow)
            val outerCtrlY = midOuterY + ny * (toTurningSign * outerBow)

            // Curved top and bottom paper arches around the rolled cylinder
            val topLift = min(flapThickness * 0.22f, 14.dp.toPx()) *
                curlStrength * (0.72f + 0.45f * (-offsetBias).coerceAtLeast(0f))
            val botDrop = min(flapThickness * 0.22f, 14.dp.toPx()) *
                curlStrength * (0.72f + 0.45f * offsetBias.coerceAtLeast(0f))

            val topMidCtrlX = (pTop.x + flapTopX) * 0.5f
            val topMidCtrlY = min(pTop.y, flapTopY) - topLift
            val botMidCtrlX = (flapBotX + pBot.x) * 0.5f
            val botMidCtrlY = max(flapBotY, pBot.y) + botDrop

            buffers.flapPath.apply {
                reset()
                moveTo(pTop.x, pTop.y)
                quadraticTo(topMidCtrlX, topMidCtrlY, flapTopX, flapTopY)
                quadraticTo(outerCtrlX, outerCtrlY, flapBotX, flapBotY)
                quadraticTo(botMidCtrlX, botMidCtrlY, pBot.x, pBot.y)
                quadraticTo(creaseCtrlX, creaseCtrlY, pTop.x, pTop.y)
                close()
            }

            val clipPadY = 24.dp.toPx()
            native.save()
            buffers.clipBounds.set(
                pageLeft,
                (pageTop - clipPadY).coerceAtLeast(0f),
                pageRight,
                (pageBottom + clipPadY).coerceAtMost(boxH)
            )
            native.clipRect(buffers.clipBounds)

            // 4a. Ambient drop shadow cast by rolled flap onto unpeeled turning page
            val underShadowReach = 26.dp.toPx() * curlStrength + 6f
            val underShadowEndX = outerCtrlX + nx * (toTurningSign * underShadowReach)
            val underShadowEndY = outerCtrlY + ny * (toTurningSign * underShadowReach)
            native.save()
            native.clipPath(androidTurning)
            updateLinearShaderTransform(
                shader = buffers.underFlapShadowShader,
                matrix = buffers.shaderMatrix,
                startX = outerCtrlX,
                startY = outerCtrlY,
                endX = underShadowEndX,
                endY = underShadowEndY
            )
            buffers.underFlapShadowPaint.alpha = (255f * (0.2f + 0.8f * curlStrength)).roundToInt().coerceIn(0, 255)
            native.drawRect(pageLeft, pageTop, pageRight, pageBottom, buffers.underFlapShadowPaint)
            native.restore()

            // 4b. Translucent backside leaf with cylindrical compression & specular lighting
            native.save()
            native.clipPath(buffers.androidFlap)

            // Translucent bright paper layer allowing subtle bleed-through of the page underneath
            buffers.paperWashPaint.alpha = (196 + (28 * (1f - curlStrength)).roundToInt()).coerceIn(185, 226)
            native.drawRect(
                pageLeft - 24f,
                (pageTop - clipPadY).coerceAtLeast(0f),
                pageRight + 24f,
                (pageBottom + clipPadY).coerceAtMost(boxH),
                buffers.paperWashPaint
            )

            // Mirrored & cylindrically foreshortened backside artwork of the turning page
            val reflectBmp = validTurning ?: validLive
            if (reflectBmp != null) {
                val lineAngleDeg = Math.toDegrees(atan2(dy.toDouble(), dx.toDouble())).toFloat()
                // Mild horizontal foreshortening along the curl normal simulates cylinder wrap
                val cylinderWrapScale = -(0.78f + 0.14f * (1f - curlStrength))
                native.save()
                buffers.bitmapMatrix.reset()
                buffers.bitmapMatrix.postTranslate(-pTop.x, -pTop.y)
                buffers.bitmapMatrix.postRotate(-lineAngleDeg)
                buffers.bitmapMatrix.postScale(1f, cylinderWrapScale)
                buffers.bitmapMatrix.postRotate(lineAngleDeg)
                buffers.bitmapMatrix.postTranslate(pTop.x, pTop.y)
                native.concat(buffers.bitmapMatrix)

                buffers.reflectedInkPaint.alpha = (66f + 16f * curlStrength).roundToInt().coerceIn(48, 88)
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

            // Cylindrical lighting gradient & bright crest sheen perpendicular to the fold
            updateLinearShaderTransform(
                shader = buffers.cylinderShadeShader,
                matrix = buffers.shaderMatrix,
                startX = midCreaseX,
                startY = midCreaseY,
                endX = midOuterX,
                endY = midOuterY
            )
            buffers.cylinderShadePaint.alpha = (255f * (0.45f + 0.55f * curlStrength)).roundToInt().coerceIn(0, 255)
            native.drawPath(buffers.androidFlap, buffers.cylinderShadePaint)
            native.restore()

            // 4c. Specular edge along the curved fold crest & subtle outer rim stroke
            buffers.crestPath.apply {
                reset()
                moveTo(pTop.x, pTop.y)
                quadraticTo(creaseCtrlX, creaseCtrlY, pBot.x, pBot.y)
            }
            buffers.crestStrokePaint.strokeWidth = 1.6.dp.toPx()
            buffers.crestStrokePaint.alpha = (0.78f * curlStrength * 255f).roundToInt().coerceIn(0, 255)
            native.drawPath(buffers.androidCrest, buffers.crestStrokePaint)

            buffers.outerRimPath.apply {
                reset()
                moveTo(flapTopX, flapTopY)
                quadraticTo(outerCtrlX, outerCtrlY, flapBotX, flapBotY)
            }
            buffers.rimStrokePaint.strokeWidth = 1.1.dp.toPx()
            buffers.rimStrokePaint.alpha = (0.20f * curlStrength * 255f).roundToInt().coerceIn(0, 255)
            native.drawPath(buffers.androidOuterRim, buffers.rimStrokePaint)

            native.restore()
        }
    }
}
