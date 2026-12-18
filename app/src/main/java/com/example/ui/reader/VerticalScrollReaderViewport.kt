package com.example.ui.reader

import android.graphics.Bitmap
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListLayoutInfo
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.translation.TranslatedPageOverlay
import com.example.model.ScanEnhancementUtils
import com.example.model.ScanPreset
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

private const val VERTICAL_ZOOM_ANIM_MS = 250
private const val DEFAULT_COMIC_ASPECT_RATIO = 0.67f

internal fun computeMostVisiblePageIndex(layoutInfo: LazyListLayoutInfo): Int? {
    val visibleItems = layoutInfo.visibleItemsInfo
    if (visibleItems.isEmpty()) return null
    val viewportStart = layoutInfo.viewportStartOffset
    val viewportEnd = layoutInfo.viewportEndOffset
    var bestIndex: Int? = null
    var bestVisiblePx = -1
    for (item in visibleItems) {
        val itemStart = item.offset
        val itemEnd = item.offset + item.size
        val visiblePx = (min(itemEnd, viewportEnd) - max(itemStart, viewportStart)).coerceAtLeast(0)
        if (visiblePx > bestVisiblePx) {
            bestVisiblePx = visiblePx
            bestIndex = item.index
        }
    }
    return bestIndex
}

@Composable
fun VerticalScrollReaderViewport(
    comicId: String,
    pageCount: Int,
    currentPage: Int,
    doubleTapZoomScale: Float = 2.5f,
    eInkMode: Boolean = false,
    scanPreset: ScanPreset = ScanPreset.ORIGINAL,
    scanContrast: Float = ScanEnhancementUtils.DEFAULT_CONTRAST,
    visiblePageTranslations: Map<Int, TranslatedPageOverlay> = emptyMap(),
    pageZoomStates: Map<Int, ZoomState>? = null,
    onPageZoomStateChange: ((Int, ZoomState) -> Unit)? = null,
    onGetCachedPageBitmap: (Int) -> Bitmap? = { null },
    onEnsurePageBitmapReady: (suspend (Int) -> Bitmap?)? = null,
    onViewportSizeChanged: (Int, Int) -> Unit = { _, _ -> },
    onVisiblePageChanged: (Int) -> Unit = {},
    onToggleHud: () -> Unit = {},
    onUserActivity: () -> Unit = {},
    verticalScrollHandle: VerticalScrollHandle? = null,
    backgroundColor: Color = MaterialTheme.colorScheme.background,
    autoMarginCrop: Boolean = false,
    bookmarkedPages: Set<Int> = emptySet(),
    onToggleBookmark: (Int) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val safePageCount = pageCount.coerceAtLeast(0)
    val initialPage = currentPage.coerceIn(0, (safePageCount - 1).coerceAtLeast(0))
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = initialPage)
    val coroutineScope = rememberCoroutineScope()
    val translatedOverlayPainter = remember { TranslatedOverlayPainter() }

    val latestOnVisiblePageChanged by rememberUpdatedState(onVisiblePageChanged)
    val latestOnUserActivity by rememberUpdatedState(onUserActivity)
    val latestOnToggleHud by rememberUpdatedState(onToggleHud)
    val latestOnToggleBookmark by rememberUpdatedState(onToggleBookmark)
    val latestGetCachedBitmap by rememberUpdatedState(onGetCachedPageBitmap)
    val latestEnsureBitmapReady by rememberUpdatedState(onEnsurePageBitmapReady)
    val accentColor = MaterialTheme.colorScheme.primary

    var lastReportedPage by remember(comicId) { mutableIntStateOf(initialPage) }
    val pageAspectRatios = remember(comicId) { mutableStateMapOf<Int, Float>() }
    val fallbackZoomStates = remember(comicId) { mutableStateMapOf<Int, ZoomState>() }

    val activeColorFilter = remember(eInkMode, scanPreset, scanContrast) {
        if (eInkMode || ScanEnhancementUtils.isIdentity(scanPreset, scanContrast)) {
            null
        } else {
            val androidMatrix = ScanEnhancementUtils.createColorMatrix(scanPreset, scanContrast)
            ColorFilter.colorMatrix(ColorMatrix(androidMatrix.array))
        }
    }

    // Sync programmatic page jumps (slider, thumbnail strip, page selector, mode switch)
    LaunchedEffect(comicId, currentPage, safePageCount) {
        if (safePageCount <= 0) return@LaunchedEffect
        val clamped = currentPage.coerceIn(0, safePageCount - 1)
        if (clamped != lastReportedPage) {
            lastReportedPage = clamped
            listState.scrollToItem(clamped)
        }
    }

    // Track the most visible page while scrolling for progress & stats
    LaunchedEffect(comicId, listState, safePageCount) {
        if (safePageCount <= 0) return@LaunchedEffect
        snapshotFlow { computeMostVisiblePageIndex(listState.layoutInfo) }
            .distinctUntilChanged()
            .collect { visibleIdx ->
                if (visibleIdx != null && visibleIdx in 0 until safePageCount && visibleIdx != lastReportedPage) {
                    lastReportedPage = visibleIdx
                    latestOnVisiblePageChanged(visibleIdx)
                }
            }
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(backgroundColor)
            .testTag("vertical_scroll_viewport")
    ) {
        val viewportWidthPx = constraints.maxWidth
        val viewportHeightPx = constraints.maxHeight

        LaunchedEffect(viewportWidthPx, viewportHeightPx) {
            if (viewportWidthPx > 0 && viewportHeightPx > 0) {
                onViewportSizeChanged(viewportWidthPx, viewportHeightPx)
            }
        }

        // Hardware volume keys scroll vertically up (-1) and down (+1) in Vertical Scroll mode
        DisposableEffect(verticalScrollHandle, listState, viewportHeightPx, eInkMode) {
            verticalScrollHandle?.onScroll = { direction ->
                coroutineScope.launch {
                    latestOnUserActivity()
                    val stepPx = (viewportHeightPx.coerceAtLeast(320) * 0.75f) * direction
                    if (eInkMode) {
                        listState.scrollBy(stepPx)
                    } else {
                        listState.animateScrollBy(stepPx)
                    }
                }
            }
            onDispose {
                verticalScrollHandle?.onScroll = null
            }
        }

        LazyColumn(
            state = listState,
            verticalArrangement = Arrangement.spacedBy(0.dp),
            contentPadding = PaddingValues(0.dp),
            modifier = Modifier
                .fillMaxSize()
                .testTag("vertical_scroll_page_list")
        ) {
            items(count = safePageCount, key = { it }) { pageIdx ->
                val savedZoom = if (pageZoomStates != null) {
                    pageZoomStates[pageIdx] ?: ZoomState()
                } else {
                    fallbackZoomStates[pageIdx] ?: ZoomState()
                }
                val persistZoom: (ZoomState) -> Unit = { nextZoom ->
                    if (onPageZoomStateChange != null) {
                        onPageZoomStateChange(pageIdx, nextZoom)
                    } else {
                        fallbackZoomStates[pageIdx] = nextZoom
                    }
                }
                val knownRatio = pageAspectRatios[pageIdx]
                    ?: pageAspectRatios.values.firstOrNull()
                    ?: DEFAULT_COMIC_ASPECT_RATIO

                VerticalScrollPageItem(
                    comicId = comicId,
                    pageIndex = pageIdx,
                    fallbackAspectRatio = knownRatio,
                    zoomState = savedZoom,
                    doubleTapZoomScale = doubleTapZoomScale,
                    eInkMode = eInkMode,
                    autoMarginCrop = autoMarginCrop,
                    colorFilter = activeColorFilter,
                    pageOverlay = visiblePageTranslations[pageIdx],
                    translatedOverlayPainter = translatedOverlayPainter,
                    getCachedBitmap = { latestGetCachedBitmap(pageIdx) },
                    ensureBitmapReady = { latestEnsureBitmapReady?.invoke(pageIdx) },
                    onAspectRatioResolved = { ratio ->
                        pageAspectRatios[pageIdx] = ratio
                    },
                    onZoomStateChange = persistZoom,
                    onToggleHud = { latestOnToggleHud() },
                    onUserActivity = { latestOnUserActivity() },
                    isBookmarked = pageIdx in bookmarkedPages,
                    accentColor = accentColor,
                    onToggleBookmark = { latestOnToggleBookmark(pageIdx) }
                )
            }
        }
    }
}

@Composable
private fun VerticalScrollPageItem(
    comicId: String,
    pageIndex: Int,
    fallbackAspectRatio: Float,
    zoomState: ZoomState,
    doubleTapZoomScale: Float,
    eInkMode: Boolean,
    autoMarginCrop: Boolean,
    colorFilter: ColorFilter?,
    pageOverlay: TranslatedPageOverlay?,
    translatedOverlayPainter: TranslatedOverlayPainter,
    getCachedBitmap: () -> Bitmap?,
    ensureBitmapReady: suspend () -> Bitmap?,
    onAspectRatioResolved: (Float) -> Unit,
    onZoomStateChange: (ZoomState) -> Unit,
    onToggleHud: () -> Unit,
    onUserActivity: () -> Unit,
    isBookmarked: Boolean,
    accentColor: Color,
    onToggleBookmark: () -> Unit
) {
    val coroutineScope = rememberCoroutineScope()
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    val latestOnZoomChange by rememberUpdatedState(onZoomStateChange)
    val latestOnToggleHud by rememberUpdatedState(onToggleHud)
    val latestOnUserActivity by rememberUpdatedState(onUserActivity)
    val latestOnToggleBookmark by rememberUpdatedState(onToggleBookmark)
    val latestDoubleTapZoomScale by rememberUpdatedState(doubleTapZoomScale)
    val latestEInkMode by rememberUpdatedState(eInkMode)
    val foldProgress by animateFloatAsState(
        targetValue = if (isBookmarked) 1f else 0f,
        animationSpec = if (eInkMode) {
            snap()
        } else {
            spring(dampingRatio = 0.78f, stiffness = 420f)
        },
        label = "verticalPageFoldProgress"
    )
    val cornerHitSizePx = with(density) { 56.dp.toPx() }
    val pageContentDesc = stringResource(R.string.cd_page_number, pageIndex + 1)

    var bitmap by remember(comicId, pageIndex) {
        mutableStateOf(getCachedBitmap()?.takeIf { !it.isRecycled })
    }

    LaunchedEffect(comicId, pageIndex) {
        val current = bitmap?.takeIf { !it.isRecycled }
        if (current == null) {
            val loaded = ensureBitmapReady()?.takeIf { !it.isRecycled }
            if (loaded != null) {
                bitmap = loaded
                val ratio = (loaded.width.toFloat() / loaded.height.toFloat()).coerceIn(0.25f, 3.0f)
                onAspectRatioResolved(ratio)
            }
        } else {
            val ratio = (current.width.toFloat() / current.height.toFloat()).coerceIn(0.25f, 3.0f)
            onAspectRatioResolved(ratio)
        }
    }

    val validBitmap = bitmap?.takeIf { !it.isRecycled }
    val cropRect by produceState(
        initialValue = PageMarginCropDetector.FULL_PAGE_BOUNDS,
        key1 = autoMarginCrop,
        key2 = validBitmap
    ) {
        value = if (!autoMarginCrop || validBitmap == null) {
            PageMarginCropDetector.FULL_PAGE_BOUNDS
        } else {
            withContext(Dispatchers.Default) {
                PageMarginCropDetector.detectContentBounds(validBitmap)
            }
        }
    }
    val effectiveCrop = if (autoMarginCrop) cropRect else PageMarginCropDetector.FULL_PAGE_BOUNDS
    val pageAspectRatio = if (validBitmap != null && validBitmap.height > 0) {
        val croppedW = (validBitmap.width * effectiveCrop.width).coerceAtLeast(1f)
        val croppedH = (validBitmap.height * effectiveCrop.height).coerceAtLeast(1f)
        (croppedW / croppedH).coerceIn(0.25f, 3.0f)
    } else {
        fallbackAspectRatio
    }

    var itemSizePx by remember(comicId, pageIndex) { mutableStateOf(IntSize.Zero) }
    val scaleAnim = remember(comicId, pageIndex) { Animatable(zoomState.scale) }
    val offsetAnim = remember(comicId, pageIndex) { Animatable(zoomState.offset, Offset.VectorConverter) }
    var zoomAnimJob by remember(comicId, pageIndex) { mutableStateOf<Job?>(null) }

    LaunchedEffect(zoomState.scale, zoomState.offset) {
        if (zoomAnimJob?.isActive != true) {
            if (abs(scaleAnim.value - zoomState.scale) > 0.005f) {
                scaleAnim.snapTo(zoomState.scale)
            }
            if ((offsetAnim.value - zoomState.offset).getDistance() > 0.5f) {
                offsetAnim.snapTo(zoomState.offset)
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(pageAspectRatio)
            .clipToBounds()
            .onSizeChanged { itemSizePx = it }
            .pointerInput(comicId, pageIndex) {
                detectTapGestures(
                    onTap = { tapOffset ->
                        latestOnUserActivity()
                        val w = itemSizePx.width.toFloat()
                        val h = itemSizePx.height.toFloat()
                        if (w > 4f && h > 4f) {
                            val mappedPoint = mapViewportTapToCanvasSpace(
                                tapOffset = tapOffset,
                                viewportWidth = w,
                                viewportHeight = h,
                                scale = scaleAnim.value,
                                offset = offsetAnim.value
                            )
                            val pageRect = Rect(0f, 0f, w, h)
                            if (hitTestCornerFold(mappedPoint, pageRect, FoldCorner.TOP_RIGHT, cornerHitSizePx)) {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                latestOnToggleBookmark()
                                return@detectTapGestures
                            }
                        }
                        latestOnToggleHud()
                    },
                    onDoubleTap = { tapOffset ->
                        latestOnUserActivity()
                        val w = itemSizePx.width.toFloat().coerceAtLeast(1f)
                        val h = itemSizePx.height.toFloat().coerceAtLeast(1f)
                        val target = computeFullPageDoubleTapTarget(
                            currentScale = scaleAnim.value,
                            selectedZoomLevel = latestDoubleTapZoomScale,
                            tapOffset = tapOffset,
                            viewportSize = Size(w, h)
                        )
                        zoomAnimJob?.cancel()
                        zoomAnimJob = coroutineScope.launch {
                            val spec = if (latestEInkMode) {
                                snap<Float>()
                            } else {
                                tween(durationMillis = VERTICAL_ZOOM_ANIM_MS, easing = FastOutSlowInEasing)
                            }
                            val offsetSpec = if (latestEInkMode) {
                                snap<Offset>()
                            } else {
                                tween(durationMillis = VERTICAL_ZOOM_ANIM_MS, easing = FastOutSlowInEasing)
                            }
                            joinAll(
                                launch { scaleAnim.animateTo(target.scale, animationSpec = spec) },
                                launch { offsetAnim.animateTo(target.offset, animationSpec = offsetSpec) }
                            )
                            latestOnZoomChange(target)
                        }
                    }
                )
            }
            .pointerInput(comicId, pageIndex) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    var pinchActive = false
                    while (true) {
                        val event = awaitPointerEvent()
                        val pressedChanges = event.changes.filter { it.pressed }
                        if (pressedChanges.isEmpty()) break

                        val w = itemSizePx.width.toFloat().coerceAtLeast(1f)
                        val h = itemSizePx.height.toFloat().coerceAtLeast(1f)
                        val itemSize = Size(w, h)

                        if (pressedChanges.size >= 2) {
                            pinchActive = true
                            latestOnUserActivity()
                            zoomAnimJob?.cancel()
                            val zoomFactor = event.calculateZoom()
                            val panDelta = event.calculatePan()
                            val nextScale = (scaleAnim.value * zoomFactor).coerceIn(1.0f, 4.0f)
                            val nextOffset = if (nextScale <= 1.01f) {
                                Offset.Zero
                            } else {
                                clampFullPageZoomOffset(
                                    offset = offsetAnim.value + panDelta,
                                    scale = nextScale,
                                    viewportSize = itemSize
                                )
                            }
                            val finalScale = if (nextScale <= 1.01f) 1.0f else nextScale
                            coroutineScope.launch {
                                scaleAnim.snapTo(finalScale)
                                offsetAnim.snapTo(nextOffset)
                            }
                            latestOnZoomChange(ZoomState(scale = finalScale, offset = nextOffset))
                            pressedChanges.forEach { it.consume() }
                        } else if (!pinchActive && scaleAnim.value > 1.01f) {
                            val panDelta = event.calculatePan()
                            if (panDelta != Offset.Zero) {
                                val currentOffset = offsetAnim.value
                                val nextOffset = clampFullPageZoomOffset(
                                    offset = currentOffset + panDelta,
                                    scale = scaleAnim.value,
                                    viewportSize = itemSize
                                )
                                val movedX = abs(nextOffset.x - currentOffset.x) > 0.25f
                                val movedY = abs(nextOffset.y - currentOffset.y) > 0.25f
                                val horizontalDominant = abs(panDelta.x) >= abs(panDelta.y)
                                if (movedX || movedY || horizontalDominant) {
                                    latestOnUserActivity()
                                    zoomAnimJob?.cancel()
                                    coroutineScope.launch {
                                        offsetAnim.snapTo(nextOffset)
                                    }
                                    latestOnZoomChange(ZoomState(scale = scaleAnim.value, offset = nextOffset))
                                    pressedChanges.forEach { it.consume() }
                                }
                            }
                        }
                    }
                }
            }
            .testTag("vertical_scroll_page_$pageIndex"),
        contentAlignment = Alignment.Center
    ) {
        if (validBitmap != null) {
            val imageBitmap = remember(validBitmap) { validBitmap.asImageBitmap() }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .semantics { contentDescription = pageContentDesc }
                    .graphicsLayer {
                        scaleX = scaleAnim.value
                        scaleY = scaleAnim.value
                        translationX = offsetAnim.value.x
                        translationY = offsetAnim.value.y
                        transformOrigin = TransformOrigin(0.5f, 0.5f)
                    }
            ) {
                val isCropped = PageMarginCropDetector.isEffectivelyCropped(effectiveCrop)
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val pageRect = Rect(0f, 0f, size.width, size.height)
                    val srcX = if (isCropped) {
                        (effectiveCrop.left * imageBitmap.width).roundToInt()
                            .coerceIn(0, (imageBitmap.width - 1).coerceAtLeast(0))
                    } else 0
                    val srcY = if (isCropped) {
                        (effectiveCrop.top * imageBitmap.height).roundToInt()
                            .coerceIn(0, (imageBitmap.height - 1).coerceAtLeast(0))
                    } else 0
                    val srcW = if (isCropped) {
                        (effectiveCrop.width * imageBitmap.width).roundToInt()
                            .coerceIn(1, (imageBitmap.width - srcX).coerceAtLeast(1))
                    } else imageBitmap.width
                    val srcH = if (isCropped) {
                        (effectiveCrop.height * imageBitmap.height).roundToInt()
                            .coerceIn(1, (imageBitmap.height - srcY).coerceAtLeast(1))
                    } else imageBitmap.height

                    val drawPageAndOverlay: () -> Unit = {
                        drawImage(
                            image = imageBitmap,
                            srcOffset = IntOffset(srcX, srcY),
                            srcSize = IntSize(srcW, srcH),
                            dstOffset = IntOffset.Zero,
                            dstSize = IntSize(
                                size.width.roundToInt().coerceAtLeast(1),
                                size.height.roundToInt().coerceAtLeast(1)
                            ),
                            colorFilter = colorFilter,
                            filterQuality = FilterQuality.Medium
                        )
                        if (pageOverlay != null && pageOverlay.blocks.isNotEmpty()) {
                            if (isCropped) {
                                val fullW = size.width / effectiveCrop.width.coerceAtLeast(0.01f)
                                val fullH = size.height / effectiveCrop.height.coerceAtLeast(0.01f)
                                val fullLeft = -effectiveCrop.left * fullW
                                val fullTop = -effectiveCrop.top * fullH
                                clipRect(0f, 0f, size.width, size.height) {
                                    drawIntoCanvas { canvas ->
                                        translatedOverlayPainter.drawOverlay(
                                            canvas = canvas.nativeCanvas,
                                            overlay = pageOverlay,
                                            pageLeft = fullLeft,
                                            pageTop = fullTop,
                                            pageWidth = fullW,
                                            pageHeight = fullH,
                                            eInkMode = eInkMode
                                        )
                                    }
                                }
                            } else {
                                drawIntoCanvas { canvas ->
                                    translatedOverlayPainter.drawOverlay(
                                        canvas = canvas.nativeCanvas,
                                        overlay = pageOverlay,
                                        pageLeft = 0f,
                                        pageTop = 0f,
                                        pageWidth = size.width,
                                        pageHeight = size.height,
                                        eInkMode = eInkMode
                                    )
                                }
                            }
                        }
                    }

                    if (foldProgress > 0.01f) {
                        val foldSizePx = computePageFoldSizePx(
                            pageWidth = size.width,
                            pageHeight = size.height,
                            minFoldPx = 20.dp.toPx(),
                            maxFoldPx = 44.dp.toPx()
                        ) * foldProgress
                        val cutoutPath = buildCornerCutoutPath(
                            pageRect = pageRect,
                            corner = FoldCorner.TOP_RIGHT,
                            foldSizePx = foldSizePx
                        )
                        clipPath(cutoutPath, clipOp = ClipOp.Difference) {
                            drawPageAndOverlay()
                        }
                        drawPageCornerDogEar(
                            pageRect = pageRect,
                            corner = FoldCorner.TOP_RIGHT,
                            foldProgress = foldProgress,
                            accentColor = accentColor,
                            eInkMode = eInkMode
                        )
                    } else {
                        drawPageAndOverlay()
                    }
                }
            }
        } else {
            CircularProgressIndicator(
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(28.dp)
            )
        }
    }
}
