package com.example.ui.reader

import android.graphics.Bitmap
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.NormalizedRect
import com.example.model.PageTurnAnimation
import com.example.model.ReadingDirection
import com.example.model.ReadingMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt

@Composable
internal fun rememberMarginCropRects(
    autoMarginCrop: Boolean,
    activeBitmap: Bitmap,
    isDualBitmapSpread: Boolean,
    spreadSlot: SpreadSlot?,
    currentPage: Int,
    validSecondaryBitmap: Bitmap?
): MarginCropState {
    val leftSpreadBitmap = if (isDualBitmapSpread && spreadSlot != null) {
        when {
            spreadSlot.leftPageIndex == currentPage -> activeBitmap
            spreadSlot.leftPageIndex != null -> validSecondaryBitmap
            else -> null
        }
    } else null

    val rightSpreadBitmap = if (isDualBitmapSpread && spreadSlot != null) {
        when {
            spreadSlot.rightPageIndex == currentPage -> activeBitmap
            spreadSlot.rightPageIndex != null -> validSecondaryBitmap
            else -> null
        }
    } else null

    val pageCropRect by produceState(
        initialValue = PageMarginCropDetector.FULL_PAGE_BOUNDS,
        key1 = autoMarginCrop,
        key2 = activeBitmap
    ) {
        value = if (!autoMarginCrop) {
            PageMarginCropDetector.FULL_PAGE_BOUNDS
        } else {
            withContext(Dispatchers.Default) {
                PageMarginCropDetector.detectContentBounds(activeBitmap)
            }
        }
    }

    val leftSpreadCropRect by produceState(
        initialValue = PageMarginCropDetector.FULL_PAGE_BOUNDS,
        key1 = autoMarginCrop,
        key2 = leftSpreadBitmap
    ) {
        value = if (!autoMarginCrop || leftSpreadBitmap == null) {
            PageMarginCropDetector.FULL_PAGE_BOUNDS
        } else {
            withContext(Dispatchers.Default) {
                PageMarginCropDetector.detectContentBounds(
                    bitmap = leftSpreadBitmap,
                    preserveRightEdge = true
                )
            }
        }
    }

    val rightSpreadCropRect by produceState(
        initialValue = PageMarginCropDetector.FULL_PAGE_BOUNDS,
        key1 = autoMarginCrop,
        key2 = rightSpreadBitmap
    ) {
        value = if (!autoMarginCrop || rightSpreadBitmap == null) {
            PageMarginCropDetector.FULL_PAGE_BOUNDS
        } else {
            withContext(Dispatchers.Default) {
                PageMarginCropDetector.detectContentBounds(
                    bitmap = rightSpreadBitmap,
                    preserveLeftEdge = true
                )
            }
        }
    }

    return MarginCropState(
        pageCropRect = pageCropRect,
        leftSpreadCropRect = leftSpreadCropRect,
        rightSpreadCropRect = rightSpreadCropRect
    )
}

@Composable
internal fun rememberCornerFoldState(
    currentPage: Int,
    isDualBitmapSpread: Boolean,
    isNormalFullPageMode: Boolean,
    spreadSlot: SpreadSlot?,
    bookmarkedPages: Set<Int>,
    eInkMode: Boolean
): CornerFoldState {
    val isSingleBookmarkedTarget = !isDualBitmapSpread && isNormalFullPageMode && (currentPage in bookmarkedPages)
    val leftSpreadPageIdx = spreadSlot?.leftPageIndex
    val rightSpreadPageIdx = spreadSlot?.rightPageIndex
    val isLeftSpreadBookmarkedTarget = isDualBitmapSpread && isNormalFullPageMode &&
        (leftSpreadPageIdx != null && leftSpreadPageIdx in bookmarkedPages)
    val isRightSpreadBookmarkedTarget = isDualBitmapSpread && isNormalFullPageMode &&
        (rightSpreadPageIdx != null && rightSpreadPageIdx in bookmarkedPages)

    val singleFoldAnim = remember(currentPage, isDualBitmapSpread) {
        Animatable(if (isSingleBookmarkedTarget) 1f else 0f)
    }
    LaunchedEffect(currentPage, isDualBitmapSpread, isSingleBookmarkedTarget, eInkMode) {
        val target = if (isSingleBookmarkedTarget) 1f else 0f
        if (eInkMode) {
            singleFoldAnim.snapTo(target)
        } else {
            singleFoldAnim.animateTo(target, spring(dampingRatio = 0.78f, stiffness = 420f))
        }
    }

    val leftSpreadFoldAnim = remember(leftSpreadPageIdx, isDualBitmapSpread) {
        Animatable(if (isLeftSpreadBookmarkedTarget) 1f else 0f)
    }
    LaunchedEffect(leftSpreadPageIdx, isDualBitmapSpread, isLeftSpreadBookmarkedTarget, eInkMode) {
        val target = if (isLeftSpreadBookmarkedTarget) 1f else 0f
        if (eInkMode) {
            leftSpreadFoldAnim.snapTo(target)
        } else {
            leftSpreadFoldAnim.animateTo(target, spring(dampingRatio = 0.78f, stiffness = 420f))
        }
    }

    val rightSpreadFoldAnim = remember(rightSpreadPageIdx, isDualBitmapSpread) {
        Animatable(if (isRightSpreadBookmarkedTarget) 1f else 0f)
    }
    LaunchedEffect(rightSpreadPageIdx, isDualBitmapSpread, isRightSpreadBookmarkedTarget, eInkMode) {
        val target = if (isRightSpreadBookmarkedTarget) 1f else 0f
        if (eInkMode) {
            rightSpreadFoldAnim.snapTo(target)
        } else {
            rightSpreadFoldAnim.animateTo(target, spring(dampingRatio = 0.78f, stiffness = 420f))
        }
    }

    return CornerFoldState(
        single = singleFoldAnim.value,
        left = leftSpreadFoldAnim.value,
        right = rightSpreadFoldAnim.value
    )
}

@Composable
internal fun ReaderMainPageCanvas(
    page: ViewportPageInput,
    config: ViewportDisplayConfig,
    layout: ViewportLayoutMetrics,
    crops: MarginCropState,
    folds: CornerFoldState,
    imageBitmap: ImageBitmap,
    activeColorFilter: ColorFilter?,
    translatedOverlayPainter: TranslatedOverlayPainter,
    textMeasurer: TextMeasurer,
    fillerStoryContinuesText: String,
    isNormalFullPageMode: Boolean,
    appliedFullPageScale: Float,
    appliedFullPageOffset: Offset,
    fitScrollTx: Float,
    fitScrollTy: Float,
    animScale: Float,
    animTx: Float,
    animTy: Float,
    animRotation: Float
) {
    Canvas(
        modifier = Modifier
            .fillMaxSize()
            .testTag("reader_page_canvas")
            .graphicsLayer {
                if (isNormalFullPageMode) {
                    scaleX = appliedFullPageScale
                    scaleY = appliedFullPageScale
                    translationX = appliedFullPageOffset.x
                    translationY = appliedFullPageOffset.y
                    transformOrigin = TransformOrigin(0.5f, 0.5f)
                }
            }
    ) {
        if (layout.isCenteredSoloPreDouble && !config.useAutoPageBackground) {
            drawRect(color = resolveFillerPaperColor(config.eInkMode))
        }
        val centerX = layout.boxW * 0.5f
        val centerY = layout.boxH * 0.5f
        val drawScale = if (isNormalFullPageMode) 1f else animScale
        val drawTx = if (isNormalFullPageMode) fitScrollTx else animTx
        val drawTy = if (isNormalFullPageMode) fitScrollTy else animTy
        val drawRotation = if (isNormalFullPageMode) 0f else animRotation
        val dstLeft = centerX + (layout.baseLeft - centerX) * drawScale + drawTx
        val dstTop = centerY + (layout.baseTop - centerY) * drawScale + drawTy
        val dstW = layout.fittedW * drawScale
        val dstH = layout.fittedH * drawScale

        withTransform({
            if (abs(drawRotation) > 0.05f) {
                rotate(degrees = drawRotation, pivot = Offset(centerX, centerY))
            }
        }) {
            if (layout.isDualBitmapSpread) {
                drawDualBitmapSpread(
                    page = page,
                    config = config,
                    layout = layout,
                    crops = crops,
                    folds = folds,
                    imageBitmap = imageBitmap,
                    activeColorFilter = activeColorFilter,
                    translatedOverlayPainter = translatedOverlayPainter,
                    fillerStoryContinuesText = fillerStoryContinuesText,
                    isNormalFullPageMode = isNormalFullPageMode,
                    dstLeft = dstLeft,
                    dstTop = dstTop,
                    dstW = dstW,
                    dstH = dstH
                )
            } else {
                drawSinglePageSheet(
                    page = page,
                    config = config,
                    layout = layout,
                    folds = folds,
                    imageBitmap = imageBitmap,
                    activeColorFilter = activeColorFilter,
                    translatedOverlayPainter = translatedOverlayPainter,
                    isNormalFullPageMode = isNormalFullPageMode,
                    dstLeft = dstLeft,
                    dstTop = dstTop,
                    dstW = dstW,
                    dstH = dstH
                )
            }

            drawTheaterScrimIfNeeded(
                page = page,
                config = config,
                layout = layout,
                isNormalFullPageMode = isNormalFullPageMode,
                dstLeft = dstLeft,
                dstTop = dstTop,
                dstW = dstW,
                dstH = dstH
            )

            drawPanelGuidesIfNeeded(
                page = page,
                config = config,
                layout = layout,
                textMeasurer = textMeasurer,
                dstLeft = dstLeft,
                dstTop = dstTop,
                dstW = dstW,
                dstH = dstH
            )
        }
    }
}

private fun DrawScope.drawDualBitmapSpread(
    page: ViewportPageInput,
    config: ViewportDisplayConfig,
    layout: ViewportLayoutMetrics,
    crops: MarginCropState,
    folds: CornerFoldState,
    imageBitmap: ImageBitmap,
    activeColorFilter: ColorFilter?,
    translatedOverlayPainter: TranslatedOverlayPainter,
    fillerStoryContinuesText: String,
    isNormalFullPageMode: Boolean,
    dstLeft: Float,
    dstTop: Float,
    dstW: Float,
    dstH: Float
) {
    val halfW = dstW * 0.5f
    val spineX = dstLeft + halfW
    val paperColorArgb = resolveFillerPaperColorArgb(config.eInkMode)
    val fillerDensity = this.density
    val fillerScaledDensity = this.density * this.fontScale
    val refImg = layout.leftSpreadImage ?: layout.rightSpreadImage ?: imageBitmap
    val refScale = min(
        halfW / refImg.width.toFloat().coerceAtLeast(1f),
        dstH / refImg.height.toFloat().coerceAtLeast(1f)
    )
    val refDrawW = refImg.width * refScale
    val refDrawH = refImg.height * refScale
    val refDrawTop = dstTop + (dstH - refDrawH) * 0.5f
    val applySpreadCrop = config.autoMarginCrop && (!layout.useSpreadPanelSteps || layout.activeStepIsOverview)

    val leftImg = layout.leftSpreadImage
    if (leftImg != null) {
        drawSpreadHalfSheet(
            image = leftImg,
            crop = if (applySpreadCrop) crops.leftSpreadCropRect else PageMarginCropDetector.FULL_PAGE_BOUNDS,
            pageIdx = page.activeSpread?.leftPageIndex,
            page = page,
            config = config,
            activeColorFilter = activeColorFilter,
            translatedOverlayPainter = translatedOverlayPainter,
            foldProgress = if (isNormalFullPageMode) folds.left else 0f,
            corner = FoldCorner.TOP_LEFT,
            spineX = spineX,
            halfW = halfW,
            dstTop = dstTop,
            dstH = dstH,
            isLeft = true
        )
    } else if (layout.showFillerOnLeft) {
        drawIntoCanvas { canvas ->
            drawComicFillerPage(
                canvas = canvas.nativeCanvas,
                pageLeft = spineX - refDrawW,
                pageTop = refDrawTop,
                pageWidth = refDrawW,
                pageHeight = refDrawH,
                message = fillerStoryContinuesText,
                paperColorArgb = paperColorArgb,
                density = fillerDensity,
                scaledDensity = fillerScaledDensity,
                tailPointsLeft = true
            )
        }
    }

    val rightImg = layout.rightSpreadImage
    if (rightImg != null) {
        drawSpreadHalfSheet(
            image = rightImg,
            crop = if (applySpreadCrop) crops.rightSpreadCropRect else PageMarginCropDetector.FULL_PAGE_BOUNDS,
            pageIdx = page.activeSpread?.rightPageIndex,
            page = page,
            config = config,
            activeColorFilter = activeColorFilter,
            translatedOverlayPainter = translatedOverlayPainter,
            foldProgress = if (isNormalFullPageMode) folds.right else 0f,
            corner = FoldCorner.TOP_RIGHT,
            spineX = spineX,
            halfW = halfW,
            dstTop = dstTop,
            dstH = dstH,
            isLeft = false
        )
    } else if (layout.showFillerOnRight) {
        drawIntoCanvas { canvas ->
            drawComicFillerPage(
                canvas = canvas.nativeCanvas,
                pageLeft = spineX,
                pageTop = refDrawTop,
                pageWidth = refDrawW,
                pageHeight = refDrawH,
                message = fillerStoryContinuesText,
                paperColorArgb = paperColorArgb,
                density = fillerDensity,
                scaledDensity = fillerScaledDensity,
                tailPointsLeft = false
            )
        }
    }

    val hasLeftContent = leftImg != null || layout.showFillerOnLeft
    val hasRightContent = rightImg != null || layout.showFillerOnRight
    if (hasLeftContent && hasRightContent && !config.eInkMode) {
        val gutterW = 14.dp.toPx()
        drawRect(
            brush = Brush.horizontalGradient(
                colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.24f), Color.Transparent),
                startX = spineX - gutterW * 0.5f,
                endX = spineX + gutterW * 0.5f
            ),
            topLeft = Offset(spineX - gutterW * 0.5f, dstTop),
            size = Size(gutterW, dstH)
        )
    }
}

private fun DrawScope.drawSpreadHalfSheet(
    image: ImageBitmap,
    crop: NormalizedRect,
    pageIdx: Int?,
    page: ViewportPageInput,
    config: ViewportDisplayConfig,
    activeColorFilter: ColorFilter?,
    translatedOverlayPainter: TranslatedOverlayPainter,
    foldProgress: Float,
    corner: FoldCorner,
    spineX: Float,
    halfW: Float,
    dstTop: Float,
    dstH: Float,
    isLeft: Boolean
) {
    val srcX = (crop.left * image.width).roundToInt().coerceIn(0, (image.width - 1).coerceAtLeast(0))
    val srcY = (crop.top * image.height).roundToInt().coerceIn(0, (image.height - 1).coerceAtLeast(0))
    val srcW = (crop.width * image.width).roundToInt().coerceIn(1, (image.width - srcX).coerceAtLeast(1))
    val srcH = (crop.height * image.height).roundToInt().coerceIn(1, (image.height - srcY).coerceAtLeast(1))
    val scale = min(halfW / srcW.toFloat().coerceAtLeast(1f), dstH / srcH.toFloat().coerceAtLeast(1f))
    val drawW = srcW * scale
    val drawH = srcH * scale
    val drawLeft = if (isLeft) spineX - drawW else spineX
    val drawTop = dstTop + (dstH - drawH) * 0.5f
    val overlay = pageIdx?.let { page.visiblePageTranslations[it] }

    val drawSheet: () -> Unit = {
        drawImage(
            image = image,
            srcOffset = IntOffset(srcX, srcY),
            srcSize = IntSize(srcW, srcH),
            dstOffset = IntOffset(drawLeft.roundToInt(), drawTop.roundToInt()),
            dstSize = IntSize(drawW.roundToInt().coerceAtLeast(1), drawH.roundToInt().coerceAtLeast(1)),
            filterQuality = FilterQuality.High,
            colorFilter = activeColorFilter
        )
        if (overlay != null) {
            val fullW = image.width * scale
            val fullH = image.height * scale
            val fullLeft = drawLeft - crop.left * fullW
            val fullTop = drawTop - crop.top * fullH
            clipRect(drawLeft, drawTop, drawLeft + drawW, drawTop + drawH) {
                drawIntoCanvas { canvas ->
                    translatedOverlayPainter.drawOverlay(
                        canvas = canvas.nativeCanvas,
                        overlay = overlay,
                        pageLeft = fullLeft,
                        pageTop = fullTop,
                        pageWidth = fullW,
                        pageHeight = fullH,
                        eInkMode = config.eInkMode
                    )
                }
            }
        }
    }

    val pageRect = Rect(drawLeft, drawTop, drawLeft + drawW, drawTop + drawH)
    if (foldProgress > 0.01f) {
        val foldSizePx = computePageFoldSizePx(
            pageWidth = drawW,
            pageHeight = drawH,
            minFoldPx = 20.dp.toPx(),
            maxFoldPx = 44.dp.toPx()
        ) * foldProgress
        clipPath(buildCornerCutoutPath(pageRect, corner, foldSizePx), ClipOp.Difference) {
            drawSheet()
        }
        drawPageCornerDogEar(
            pageRect = pageRect,
            corner = corner,
            foldProgress = foldProgress,
            accentColor = config.accentColor,
            eInkMode = config.eInkMode
        )
    } else {
        drawSheet()
    }
}

private fun DrawScope.drawSinglePageSheet(
    page: ViewportPageInput,
    config: ViewportDisplayConfig,
    layout: ViewportLayoutMetrics,
    folds: CornerFoldState,
    imageBitmap: ImageBitmap,
    activeColorFilter: ColorFilter?,
    translatedOverlayPainter: TranslatedOverlayPainter,
    isNormalFullPageMode: Boolean,
    dstLeft: Float,
    dstTop: Float,
    dstW: Float,
    dstH: Float
) {
    val effectiveSingleCrop = layout.effectiveSingleCrop
    val clipSingleMargins = PageMarginCropDetector.isEffectivelyCropped(effectiveSingleCrop) &&
        (config.readingMode != ReadingMode.PANEL_BY_PANEL || layout.activeStepIsOverview)
    val sPageRect: Rect
    val drawSingleSheet: () -> Unit

    if (clipSingleMargins) {
        val cSrcX = (effectiveSingleCrop.left * imageBitmap.width).roundToInt()
            .coerceIn(0, (imageBitmap.width - 1).coerceAtLeast(0))
        val cSrcY = (effectiveSingleCrop.top * imageBitmap.height).roundToInt()
            .coerceIn(0, (imageBitmap.height - 1).coerceAtLeast(0))
        val cSrcW = (effectiveSingleCrop.width * imageBitmap.width).roundToInt()
            .coerceIn(1, (imageBitmap.width - cSrcX).coerceAtLeast(1))
        val cSrcH = (effectiveSingleCrop.height * imageBitmap.height).roundToInt()
            .coerceIn(1, (imageBitmap.height - cSrcY).coerceAtLeast(1))
        val cDstLeft = dstLeft + effectiveSingleCrop.left * dstW
        val cDstTop = dstTop + effectiveSingleCrop.top * dstH
        val cDstW = effectiveSingleCrop.width * dstW
        val cDstH = effectiveSingleCrop.height * dstH
        sPageRect = Rect(cDstLeft, cDstTop, cDstLeft + cDstW, cDstTop + cDstH)
        drawSingleSheet = {
            drawImage(
                image = imageBitmap,
                srcOffset = IntOffset(cSrcX, cSrcY),
                srcSize = IntSize(cSrcW, cSrcH),
                dstOffset = IntOffset(cDstLeft.roundToInt(), cDstTop.roundToInt()),
                dstSize = IntSize(cDstW.roundToInt().coerceAtLeast(1), cDstH.roundToInt().coerceAtLeast(1)),
                filterQuality = FilterQuality.High,
                colorFilter = activeColorFilter
            )
            val pageOverlay = page.visiblePageTranslations[page.currentPage]
            if (pageOverlay != null) {
                clipRect(cDstLeft, cDstTop, cDstLeft + cDstW, cDstTop + cDstH) {
                    drawIntoCanvas { canvas ->
                        translatedOverlayPainter.drawOverlay(
                            canvas = canvas.nativeCanvas,
                            overlay = pageOverlay,
                            pageLeft = dstLeft,
                            pageTop = dstTop,
                            pageWidth = dstW,
                            pageHeight = dstH,
                            eInkMode = config.eInkMode
                        )
                    }
                }
            }
        }
    } else {
        sPageRect = Rect(dstLeft, dstTop, dstLeft + dstW, dstTop + dstH)
        drawSingleSheet = {
            drawImage(
                image = imageBitmap,
                srcOffset = IntOffset.Zero,
                srcSize = IntSize(imageBitmap.width, imageBitmap.height),
                dstOffset = IntOffset(dstLeft.roundToInt(), dstTop.roundToInt()),
                dstSize = IntSize(dstW.roundToInt().coerceAtLeast(1), dstH.roundToInt().coerceAtLeast(1)),
                filterQuality = FilterQuality.High,
                colorFilter = activeColorFilter
            )
            val pageOverlay = page.visiblePageTranslations[page.currentPage]
            if (pageOverlay != null) {
                drawIntoCanvas { canvas ->
                    translatedOverlayPainter.drawOverlay(
                        canvas = canvas.nativeCanvas,
                        overlay = pageOverlay,
                        pageLeft = dstLeft,
                        pageTop = dstTop,
                        pageWidth = dstW,
                        pageHeight = dstH,
                        eInkMode = config.eInkMode
                    )
                }
            }
        }
    }

    val sFold = if (isNormalFullPageMode) folds.single else 0f
    if (sFold > 0.01f) {
        val foldSizePx = computePageFoldSizePx(
            pageWidth = sPageRect.width,
            pageHeight = sPageRect.height,
            minFoldPx = 20.dp.toPx(),
            maxFoldPx = 44.dp.toPx()
        ) * sFold
        clipPath(buildCornerCutoutPath(sPageRect, FoldCorner.TOP_RIGHT, foldSizePx), ClipOp.Difference) {
            drawSingleSheet()
        }
        drawPageCornerDogEar(
            pageRect = sPageRect,
            corner = FoldCorner.TOP_RIGHT,
            foldProgress = sFold,
            accentColor = config.accentColor,
            eInkMode = config.eInkMode
        )
    } else {
        drawSingleSheet()
    }
}

private fun DrawScope.drawTheaterScrimIfNeeded(
    page: ViewportPageInput,
    config: ViewportDisplayConfig,
    layout: ViewportLayoutMetrics,
    isNormalFullPageMode: Boolean,
    dstLeft: Float,
    dstTop: Float,
    dstW: Float,
    dstH: Float
) {
    val shouldDim = config.dimOutsidePanel &&
        config.readingMode != ReadingMode.BUBBLE_ZOOM &&
        !isNormalFullPageMode &&
        (page.analysis != null || layout.useSpreadPanelSteps) &&
        !layout.activeStepIsOverview
    if (!shouldDim) return

    val cutout = layout.activeFocusRect
    val cutLeft = dstLeft + cutout.left * dstW
    val cutTop = dstTop + cutout.top * dstH
    val cutW = cutout.width * dstW
    val cutH = cutout.height * dstH

    val cutoutPath = Path().apply {
        addRoundRect(
            RoundRect(
                rect = Rect(cutLeft, cutTop, cutLeft + cutW, cutTop + cutH),
                cornerRadius = CornerRadius(12f, 12f)
            )
        )
    }
    clipPath(cutoutPath, clipOp = ClipOp.Difference) {
        drawRect(
            color = Color.Black.copy(alpha = 0.72f),
            topLeft = Offset(dstLeft, dstTop),
            size = Size(dstW, dstH)
        )
    }
}

private fun DrawScope.drawPanelGuidesIfNeeded(
    page: ViewportPageInput,
    config: ViewportDisplayConfig,
    layout: ViewportLayoutMetrics,
    textMeasurer: TextMeasurer,
    dstLeft: Float,
    dstTop: Float,
    dstW: Float,
    dstH: Float
) {
    val shouldDrawGuides = config.showPanelGuides &&
        layout.isStepGuidedMode &&
        (page.analysis != null || layout.useSpreadPanelSteps) &&
        (layout.activeStepIsOverview || config.isFullPagePeek)
    if (!shouldDrawGuides) return

    val guideBoxes: List<Pair<Int, NormalizedRect>> = if (layout.useSpreadPanelSteps) {
        page.spreadPanelSteps
            .filter { !it.isFullPageOverview }
            .mapIndexed { idx, step -> idx to step.spreadBounds }
    } else if (config.readingMode == ReadingMode.BUBBLE_ZOOM) {
        page.analysis?.bubbles?.map { it.index to it.bounds }.orEmpty()
    } else {
        page.analysis?.panels?.map { it.index to it.bounds }.orEmpty()
    }

    val activeGuideIndex = if (layout.useSpreadPanelSteps) {
        if (layout.activeSpreadStep?.isFullPageOverview == true) null
        else page.spreadPanelSteps.take(page.currentSpreadStepIndex + 1).count { !it.isFullPageOverview } - 1
    } else {
        layout.activePanelStep?.panelIndex
    }

    guideBoxes.forEach { (itemIndex, bounds) ->
        val pLeft = dstLeft + bounds.left * dstW
        val pTop = dstTop + bounds.top * dstH
        val pW = bounds.width * dstW
        val pH = bounds.height * dstH
        val isCurrent = config.readingMode != ReadingMode.FULL_PAGE && itemIndex == activeGuideIndex

        drawRect(
            color = if (isCurrent) config.accentColor else config.secondaryAccentColor.copy(alpha = 0.82f),
            topLeft = Offset(pLeft, pTop),
            size = Size(pW, pH),
            style = Stroke(width = if (isCurrent) 3.dp.toPx() else 1.5.dp.toPx())
        )

        val badgeLabel = "${itemIndex + 1}"
        val badgeLayout = textMeasurer.measure(
            text = badgeLabel,
            style = TextStyle(
                color = if (isCurrent) config.onAccentColor else Color.White,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold
            )
        )
        val pad = 7.dp.toPx()
        val badgeW = badgeLayout.size.width + pad * 2
        val badgeH = badgeLayout.size.height + pad
        val badgeX = if (config.comicType.readingDirection == ReadingDirection.RIGHT_TO_LEFT) {
            (pLeft + pW - badgeW - 6.dp.toPx()).coerceAtLeast(pLeft)
        } else {
            pLeft + 6.dp.toPx()
        }
        val badgeY = pTop + 6.dp.toPx()
        drawRoundRect(
            color = if (isCurrent) config.accentColor else Color(0xCC16181D),
            topLeft = Offset(badgeX, badgeY),
            size = Size(badgeW, badgeH),
            cornerRadius = CornerRadius(8.dp.toPx(), 8.dp.toPx())
        )
        drawText(
            textLayoutResult = badgeLayout,
            topLeft = Offset(badgeX + pad, badgeY + pad * 0.45f)
        )
    }
}

@Composable
internal fun BubbleZoomOverlayCard(
    page: ViewportPageInput,
    config: ViewportDisplayConfig,
    layout: ViewportLayoutMetrics,
    imageBitmap: ImageBitmap,
    activeColorFilter: ColorFilter?,
    translatedOverlayPainter: TranslatedOverlayPainter,
    isNormalFullPageMode: Boolean,
    curlActive: Boolean
) {
    val density = LocalDensity.current
    val activeSpreadStep = layout.activeSpreadStep
    val activePanelStep = layout.activePanelStep
    val hasResolvedBubbleStep = if (layout.useSpreadPanelSteps) {
        activeSpreadStep != null && !activeSpreadStep.isFullPageOverview
    } else {
        activePanelStep != null && !activePanelStep.isFullPageOverview
    }
    val isBubbleZoomStepActive = config.readingMode == ReadingMode.BUBBLE_ZOOM &&
        !isNormalFullPageMode &&
        hasResolvedBubbleStep &&
        !layout.activeStepIsOverview &&
        !curlActive &&
        layout.activeFocusRect.width > 0.01f &&
        layout.activeFocusRect.height > 0.01f

    val rawCropSourceBitmap = if (layout.useSpreadPanelSteps && activeSpreadStep != null && layout.isDualBitmapSpread) {
        when {
            page.activeSpread?.leftPageIndex == activeSpreadStep.sourcePageIndex -> layout.leftSpreadImage
            page.activeSpread?.rightPageIndex == activeSpreadStep.sourcePageIndex -> layout.rightSpreadImage
            else -> null
        } ?: imageBitmap
    } else {
        imageBitmap
    }
    val rawCropSourcePageIndex = if (layout.useSpreadPanelSteps && activeSpreadStep != null) {
        activeSpreadStep.sourcePageIndex
    } else {
        page.currentPage
    }
    val rawCropPageBounds = if (layout.useSpreadPanelSteps && activeSpreadStep != null) {
        activeSpreadStep.pageBounds
    } else {
        layout.activeFocusRect
    }

    var lastBubbleFocusRect by remember(page.currentPage) { mutableStateOf(NormalizedRect(0.25f, 0.25f, 0.75f, 0.75f)) }
    var lastBubbleCropBounds by remember(page.currentPage) { mutableStateOf(NormalizedRect(0.25f, 0.25f, 0.75f, 0.75f)) }
    var lastBubbleCropPageIdx by remember(page.currentPage) { mutableIntStateOf(page.currentPage) }
    if (isBubbleZoomStepActive) {
        lastBubbleFocusRect = layout.activeFocusRect
        lastBubbleCropBounds = rawCropPageBounds
        lastBubbleCropPageIdx = rawCropSourcePageIndex
    }
    val effectiveBubbleFocusRect = if (isBubbleZoomStepActive) layout.activeFocusRect else lastBubbleFocusRect
    val cropPageBounds = if (isBubbleZoomStepActive) rawCropPageBounds else lastBubbleCropBounds
    val cropSourcePageIndex = if (isBubbleZoomStepActive) rawCropSourcePageIndex else lastBubbleCropPageIdx
    val cropSourceBitmap = if (isBubbleZoomStepActive) rawCropSourceBitmap else imageBitmap

    val origScreenLeft = layout.baseLeft + effectiveBubbleFocusRect.left * layout.fittedW
    val origScreenTop = layout.baseTop + effectiveBubbleFocusRect.top * layout.fittedH
    val origScreenW = (effectiveBubbleFocusRect.width * layout.fittedW).coerceAtLeast(24f)
    val origScreenH = (effectiveBubbleFocusRect.height * layout.fittedH).coerceAtLeast(24f)
    val origCenterX = origScreenLeft + origScreenW * 0.5f
    val origCenterY = origScreenTop + origScreenH * 0.5f

    val bubbleMarginPx = with(density) { 16.dp.toPx() }
    val bubbleTopSafePx = with(density) { 20.dp.toPx() }
    val bubbleBottomSafePx = with(density) { 24.dp.toPx() }
    val maxPopW = (layout.boxW - bubbleMarginPx * 2f).coerceAtLeast(100f)
    val maxPopH = (layout.boxH - bubbleTopSafePx - bubbleBottomSafePx).coerceAtMost(layout.boxH * 0.58f).coerceAtLeast(100f)
    val desiredBubbleScale = computeBubbleZoomScale(
        configuredZoomScale = config.doubleTapZoomScale,
        origScreenW = origScreenW,
        origScreenH = origScreenH,
        maxPopW = maxPopW,
        maxPopH = maxPopH
    )
    val minPopW = min(origScreenW, maxPopW)
    val minPopH = min(origScreenH, maxPopH)
    val targetPopW = (origScreenW * desiredBubbleScale).coerceIn(minPopW, maxPopW)
    val targetPopH = (origScreenH * desiredBubbleScale).coerceIn(minPopH, maxPopH)
    val targetPopLeft = (origCenterX - targetPopW * 0.5f)
        .coerceIn(bubbleMarginPx, (layout.boxW - bubbleMarginPx - targetPopW).coerceAtLeast(bubbleMarginPx))
    val targetPopTop = (origCenterY - targetPopH * 0.5f)
        .coerceIn(bubbleTopSafePx, (layout.boxH - bubbleBottomSafePx - targetPopH).coerceAtLeast(bubbleTopSafePx))

    val useInstantBubbleSnap = config.eInkMode || !config.panelTransitionAnimated
    val bubbleAnimSpec = if (useInstantBubbleSnap) {
        snap<Float>()
    } else {
        spring<Float>(dampingRatio = 0.84f, stiffness = 620f)
    }
    val targetBubbleAlpha = if (isBubbleZoomStepActive) 1f else 0f
    val targetBubbleLeft = if (isBubbleZoomStepActive) targetPopLeft else origScreenLeft
    val targetBubbleTop = if (isBubbleZoomStepActive) targetPopTop else origScreenTop
    val targetBubbleW = if (isBubbleZoomStepActive) targetPopW else origScreenW
    val targetBubbleH = if (isBubbleZoomStepActive) targetPopH else origScreenH

    val animBubbleAlphaState by animateFloatAsState(targetBubbleAlpha, bubbleAnimSpec, label = "bubbleAlpha")
    val animBubbleLeftState by animateFloatAsState(targetBubbleLeft, bubbleAnimSpec, label = "bubbleLeft")
    val animBubbleTopState by animateFloatAsState(targetBubbleTop, bubbleAnimSpec, label = "bubbleTop")
    val animBubbleWState by animateFloatAsState(targetBubbleW, bubbleAnimSpec, label = "bubbleW")
    val animBubbleHState by animateFloatAsState(targetBubbleH, bubbleAnimSpec, label = "bubbleH")

    val animBubbleAlpha = if (useInstantBubbleSnap) targetBubbleAlpha else animBubbleAlphaState
    val animBubbleLeft = if (useInstantBubbleSnap) targetBubbleLeft else animBubbleLeftState
    val animBubbleTop = if (useInstantBubbleSnap) targetBubbleTop else animBubbleTopState
    val animBubbleW = if (useInstantBubbleSnap) targetBubbleW else animBubbleWState
    val animBubbleH = if (useInstantBubbleSnap) targetBubbleH else animBubbleHState

    if (isBubbleZoomStepActive || animBubbleAlpha > 0.02f) {
        val bubbleShape = RoundedCornerShape(16.dp)
        val bubbleWidthDp = with(density) { animBubbleW.coerceAtLeast(1f).toDp() }
        val bubbleHeightDp = with(density) { animBubbleH.coerceAtLeast(1f).toDp() }
        val srcX = (cropPageBounds.left * cropSourceBitmap.width).roundToInt()
            .coerceIn(0, (cropSourceBitmap.width - 1).coerceAtLeast(0))
        val srcY = (cropPageBounds.top * cropSourceBitmap.height).roundToInt()
            .coerceIn(0, (cropSourceBitmap.height - 1).coerceAtLeast(0))
        val srcW = (cropPageBounds.width * cropSourceBitmap.width).roundToInt()
            .coerceIn(1, (cropSourceBitmap.width - srcX).coerceAtLeast(1))
        val srcH = (cropPageBounds.height * cropSourceBitmap.height).roundToInt()
            .coerceIn(1, (cropSourceBitmap.height - srcY).coerceAtLeast(1))
        val popOverlay = page.visiblePageTranslations[cropSourcePageIndex]

        Box(
            modifier = Modifier
                .offset { IntOffset(animBubbleLeft.roundToInt(), animBubbleTop.roundToInt()) }
                .size(bubbleWidthDp, bubbleHeightDp)
                .graphicsLayer { alpha = animBubbleAlpha.coerceIn(0f, 1f) }
                .shadow(
                    elevation = if (config.eInkMode) 0.dp else 18.dp,
                    shape = bubbleShape,
                    clip = false,
                    ambientColor = Color.Black.copy(alpha = 0.45f),
                    spotColor = Color.Black.copy(alpha = 0.55f)
                )
                .clip(bubbleShape)
                .background(resolveFillerPaperColor(config.eInkMode))
                .testTag("reader_bubble_zoom_overlay")
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                drawImage(
                    image = cropSourceBitmap,
                    srcOffset = IntOffset(srcX, srcY),
                    srcSize = IntSize(srcW, srcH),
                    dstOffset = IntOffset.Zero,
                    dstSize = IntSize(
                        size.width.roundToInt().coerceAtLeast(1),
                        size.height.roundToInt().coerceAtLeast(1)
                    ),
                    filterQuality = FilterQuality.High,
                    colorFilter = activeColorFilter
                )
                if (popOverlay != null && cropPageBounds.width > 0.005f && cropPageBounds.height > 0.005f) {
                    val virtualPageW = size.width / cropPageBounds.width
                    val virtualPageH = size.height / cropPageBounds.height
                    val virtualPageLeft = -cropPageBounds.left * virtualPageW
                    val virtualPageTop = -cropPageBounds.top * virtualPageH
                    drawIntoCanvas { canvas ->
                        translatedOverlayPainter.drawOverlay(
                            canvas = canvas.nativeCanvas,
                            overlay = popOverlay,
                            pageLeft = virtualPageLeft,
                            pageTop = virtualPageTop,
                            pageWidth = virtualPageW,
                            pageHeight = virtualPageH,
                            eInkMode = config.eInkMode
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun PageTurnAndEInkOverlay(
    page: ViewportPageInput,
    config: ViewportDisplayConfig,
    state: ReaderViewportRuntimeState,
    validSecondaryBitmap: Bitmap?,
    boxW: Float,
    boxH: Float,
    fillerStoryContinuesText: String
) {
    val flipP = state.interactiveDragProgress ?: state.pageTurnProgress.value
    if (!config.eInkMode && state.curlActive && config.pageTurnAnimation != PageTurnAnimation.NONE) {
        val flipBuffers = remember { BookFlipScratchBuffers() }
        val readerBackgroundColor = MaterialTheme.colorScheme.background
        val liveSpreadVisual = buildActiveSpreadCurlVisual(
            isTwoPageSpreadActive = page.isTwoPageSpreadActive,
            activeSpread = page.activeSpread,
            currentPage = page.currentPage,
            primaryBitmap = page.bitmap,
            secondaryBitmap = validSecondaryBitmap,
            alwaysShowInPairs = page.alwaysShowInPairs,
            readingMode = config.readingMode
        )
        Canvas(modifier = Modifier.fillMaxSize()) {
            if (state.curlIsSpreadMode) {
                if (config.pageTurnAnimation == PageTurnAnimation.CURVED_PAGE) {
                    drawCurvedBookSpreadFlip(
                        buffers = flipBuffers,
                        boxW = boxW,
                        boxH = boxH,
                        progress = flipP,
                        movingRightToLeft = state.curlMovingRightToLeft,
                        turningOnLeftSide = state.curlTurningOnLeftSide,
                        backgroundColor = readerBackgroundColor,
                        turningVisual = state.curlTurningSpreadVisual,
                        underneathVisual = state.curlUnderneathSpreadVisual,
                        liveVisual = liveSpreadVisual,
                        fillerMessage = fillerStoryContinuesText,
                        eInkMode = config.eInkMode
                    )
                } else {
                    drawPlayBooksSpreadFlip(
                        buffers = flipBuffers,
                        boxW = boxW,
                        boxH = boxH,
                        progress = flipP,
                        movingRightToLeft = state.curlMovingRightToLeft,
                        turningOnLeftSide = state.curlTurningOnLeftSide,
                        backgroundColor = readerBackgroundColor,
                        turningVisual = state.curlTurningSpreadVisual,
                        underneathVisual = state.curlUnderneathSpreadVisual,
                        liveVisual = liveSpreadVisual,
                        fillerMessage = fillerStoryContinuesText,
                        eInkMode = config.eInkMode
                    )
                }
            } else {
                if (config.pageTurnAnimation == PageTurnAnimation.CURVED_PAGE) {
                    drawCurvedBookSinglePageFlip(
                        buffers = flipBuffers,
                        boxW = boxW,
                        boxH = boxH,
                        progress = flipP,
                        movingRightToLeft = state.curlMovingRightToLeft,
                        turningOnLeftSide = state.curlTurningOnLeftSide,
                        backgroundColor = readerBackgroundColor,
                        turningBitmap = state.curlTurningBitmap,
                        underneathBitmap = state.curlUnderneathBitmap,
                        liveBitmap = page.bitmap
                    )
                } else {
                    drawPlayBooksSinglePageFlip(
                        buffers = flipBuffers,
                        boxW = boxW,
                        boxH = boxH,
                        progress = flipP,
                        movingRightToLeft = state.curlMovingRightToLeft,
                        turningOnLeftSide = state.curlTurningOnLeftSide,
                        backgroundColor = readerBackgroundColor,
                        turningBitmap = state.curlTurningBitmap,
                        underneathBitmap = state.curlUnderneathBitmap,
                        liveBitmap = page.bitmap
                    )
                }
            }
        }
    }

    if (config.eInkMode && state.eInkFlashPhase > 0) {
        val flashColor = if (state.eInkFlashPhase == 1) Color.Black else Color.White
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawRect(color = flashColor)
        }
    }
}

internal fun buildActiveSpreadCurlVisual(
    isTwoPageSpreadActive: Boolean,
    activeSpread: SpreadSlot?,
    currentPage: Int,
    primaryBitmap: Bitmap?,
    secondaryBitmap: Bitmap?,
    alwaysShowInPairs: Boolean = true,
    readingMode: ReadingMode = ReadingMode.FULL_PAGE
): SpreadFlipVisual {
    val validPrimary = primaryBitmap?.takeIf { !it.isRecycled }
    val validSecondary = secondaryBitmap?.takeIf { !it.isRecycled }
    if (!isTwoPageSpreadActive || activeSpread == null) {
        return SpreadFlipVisual(validPrimary, null, isWideSinglePage = false)
    }
    if (activeSpread.isWideSinglePage ||
        (validPrimary != null && SpreadLayoutCalculator.isWideSpreadDimensions(validPrimary.width, validPrimary.height))
    ) {
        return SpreadFlipVisual(validPrimary, null, isWideSinglePage = true)
    }
    val leftBmp = when {
        activeSpread.leftPageIndex == currentPage -> validPrimary
        activeSpread.leftPageIndex != null -> validSecondary
        else -> null
    }
    val rightBmp = when {
        activeSpread.rightPageIndex == currentPage -> validPrimary
        activeSpread.rightPageIndex != null -> validSecondary
        else -> null
    }
    val applyPreDouble = readingMode == ReadingMode.FULL_PAGE &&
        activeSpread.isPrecedingWideDoublePage
    return SpreadFlipVisual(
        leftBitmap = leftBmp,
        rightBitmap = rightBmp,
        isWideSinglePage = false,
        fillerOnLeft = applyPreDouble && alwaysShowInPairs && activeSpread.hasFillerOnLeft,
        fillerOnRight = applyPreDouble && alwaysShowInPairs && activeSpread.hasFillerOnRight,
        isCenteredSoloPage = applyPreDouble && !alwaysShowInPairs
    )
}

internal fun buildAdjacentSpreadCurlVisual(
    spread: SpreadSlot?,
    primaryBitmap: Bitmap?,
    secondaryBitmap: Bitmap?,
    alwaysShowInPairs: Boolean = true,
    readingMode: ReadingMode = ReadingMode.FULL_PAGE
): SpreadFlipVisual? {
    if (spread == null) return null
    val validPrimary = primaryBitmap?.takeIf { !it.isRecycled }
    val validSecondary = secondaryBitmap?.takeIf { !it.isRecycled }
    if (spread.isWideSinglePage ||
        (validPrimary != null && SpreadLayoutCalculator.isWideSpreadDimensions(validPrimary.width, validPrimary.height))
    ) {
        val bmp = validPrimary ?: validSecondary ?: return null
        return SpreadFlipVisual(bmp, null, isWideSinglePage = true)
    }
    val leftBmp = when {
        spread.leftPageIndex == spread.primaryPageIndex -> validPrimary
        spread.leftPageIndex == spread.secondaryPageIndex -> validSecondary
        else -> null
    }
    val rightBmp = when {
        spread.rightPageIndex == spread.primaryPageIndex -> validPrimary
        spread.rightPageIndex == spread.secondaryPageIndex -> validSecondary
        else -> null
    }
    val applyPreDouble = readingMode == ReadingMode.FULL_PAGE &&
        spread.isPrecedingWideDoublePage
    val visual = SpreadFlipVisual(
        leftBitmap = leftBmp,
        rightBitmap = rightBmp,
        isWideSinglePage = false,
        fillerOnLeft = applyPreDouble && alwaysShowInPairs && spread.hasFillerOnLeft,
        fillerOnRight = applyPreDouble && alwaysShowInPairs && spread.hasFillerOnRight,
        isCenteredSoloPage = applyPreDouble && !alwaysShowInPairs
    )
    return if (visual.hasValidBitmap()) visual else null
}
