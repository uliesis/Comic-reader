package com.example.data.vision

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import com.example.model.BubbleFocusStep
import com.example.model.ComicType
import com.example.model.DetectedBubble
import com.example.model.DetectedPanel
import com.example.model.NormalizedRect
import com.example.model.PageAnalysisResult
import com.example.model.PanelFocusStep
import com.example.model.ReadingDirection
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.tensorflow.lite.Interpreter
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.MappedByteBuffer
import java.nio.channels.FileChannel
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

class PanelAndBubbleDetector(context: Context? = null) {

    private val appContext = context?.applicationContext
    private val interpreterMutex = Mutex()
    private var interpreter: Interpreter? = null
    private var interpreterInitAttempted = false

    private data class DetectionBox(
        val rect: NormalizedRect,
        val confidence: Float,
        val classId: Int
    )

    suspend fun analyzePage(
        bitmap: Bitmap,
        pageIndex: Int,
        comicType: ComicType
    ): PageAnalysisResult = withContext(Dispatchers.Default) {
        val direction = comicType.readingDirection
        val origW = bitmap.width.coerceAtLeast(1)
        val origH = bitmap.height.coerceAtLeast(1)

        // Primary: on-device YOLO26n TFLite panel & text-bubble detector (leoxs22/manga-panel-detector-yolo26n)
        val yoloResult = runYoloInference(bitmap)

        val panelRects: List<NormalizedRect>
        val textRects: List<NormalizedRect>

        if (yoloResult != null && yoloResult.first.isNotEmpty()) {
            panelRects = sortNormalizedRectsHierarchical(yoloResult.first, direction)
                .map { it.padded(0.008f, 0.008f) }
            textRects = yoloResult.second
        } else {
            // Heuristic fallback (used if TFLite native runtime is unavailable, e.g. JVM unit tests, or no boxes found)
            val fallback = runHeuristicFallback(bitmap, direction)
            panelRects = fallback.first
            textRects = fallback.second
        }

        val finalPanels = if (panelRects.isEmpty()) {
            listOf(NormalizedRect(0f, 0f, 1f, 1f))
        } else {
            panelRects
        }

        val assignedBubblesByPanel = assignBubblesToPanels(finalPanels, textRects)

        val detectedPanels = finalPanels.mapIndexed { panelIdx, panelBounds ->
            val rawBubbles = assignedBubblesByPanel[panelIdx].orEmpty()
            val bubbles = if (rawBubbles.isNotEmpty()) {
                sortNormalizedRectsHierarchical(rawBubbles, direction).mapIndexed { bIdx, bRect ->
                    DetectedBubble(
                        index = bIdx,
                        panelIndex = panelIdx,
                        bounds = bRect.padded(0.012f, 0.012f),
                        isFallbackZone = false
                    )
                }
            } else {
                buildFallbackZones(panelBounds, direction).mapIndexed { bIdx, bRect ->
                    DetectedBubble(
                        index = bIdx,
                        panelIndex = panelIdx,
                        bounds = bRect,
                        isFallbackZone = true
                    )
                }
            }
            DetectedPanel(
                index = panelIdx,
                bounds = panelBounds,
                bubbles = bubbles
            )
        }

        // Panel-by-Panel sequence: Full Page Overview -> Panel 1..N -> Full Page Overview
        val panelSteps = buildPanelSteps(detectedPanels)

        // Bubble Zoom sequence: Full Page Overview -> Bubble 1..M -> Full Page Overview
        val bubbleSteps = buildBubbleSteps(detectedPanels)

        PageAnalysisResult(
            pageIndex = pageIndex,
            imageWidth = origW,
            imageHeight = origH,
            panels = detectedPanels,
            panelSteps = panelSteps,
            bubbleSteps = bubbleSteps,
            readingDirection = direction
        )
    }

    private fun buildPanelSteps(panels: List<DetectedPanel>): List<PanelFocusStep> {
        val fullPage = NormalizedRect(0f, 0f, 1f, 1f)
        if (panels.isEmpty()) {
            return listOf(PanelFocusStep(0, null, fullPage, isFullPageOverview = true))
        }
        if (panels.size == 1 && panels[0].bounds.area > 0.85f) {
            return listOf(PanelFocusStep(0, null, fullPage, isFullPageOverview = true))
        }

        val steps = ArrayList<PanelFocusStep>(panels.size + 2)
        // 1. Full page before starting with the first panel
        steps.add(
            PanelFocusStep(
                stepIndex = 0,
                panelIndex = null,
                bounds = fullPage,
                isFullPageOverview = true
            )
        )
        // 2. Each panel in reading order
        panels.forEachIndexed { idx, panel ->
            steps.add(
                PanelFocusStep(
                    stepIndex = idx + 1,
                    panelIndex = panel.index,
                    bounds = panel.bounds,
                    isFullPageOverview = false
                )
            )
        }
        // 3. Full page again after the last panel
        steps.add(
            PanelFocusStep(
                stepIndex = panels.size + 1,
                panelIndex = null,
                bounds = fullPage,
                isFullPageOverview = true
            )
        )
        return steps
    }

    private fun buildBubbleSteps(panels: List<DetectedPanel>): List<BubbleFocusStep> {
        val fullPage = NormalizedRect(0f, 0f, 1f, 1f)
        val rawBubbles = mutableListOf<Pair<DetectedPanel, DetectedBubble>>()
        for (panel in panels) {
            for (bubble in panel.bubbles) {
                rawBubbles.add(panel to bubble)
            }
        }
        if (rawBubbles.isEmpty()) {
            return listOf(
                BubbleFocusStep(
                    globalIndex = 0,
                    panelIndex = null,
                    bubbleNumber = null,
                    panelBounds = fullPage,
                    bubbleBounds = fullPage,
                    isFallbackZone = false,
                    isFullPageOverview = true
                )
            )
        }

        val steps = ArrayList<BubbleFocusStep>(rawBubbles.size + 2)
        // 1. Full page before the first bubble
        steps.add(
            BubbleFocusStep(
                globalIndex = 0,
                panelIndex = null,
                bubbleNumber = null,
                panelBounds = fullPage,
                bubbleBounds = fullPage,
                isFallbackZone = false,
                isFullPageOverview = true
            )
        )
        // 2. Each bubble in reading order
        rawBubbles.forEachIndexed { idx, (panel, bubble) ->
            steps.add(
                BubbleFocusStep(
                    globalIndex = idx + 1,
                    panelIndex = panel.index,
                    bubbleNumber = idx + 1,
                    panelBounds = panel.bounds,
                    bubbleBounds = bubble.bounds,
                    isFallbackZone = bubble.isFallbackZone,
                    isFullPageOverview = false
                )
            )
        }
        // 3. Full page again after the last bubble
        steps.add(
            BubbleFocusStep(
                globalIndex = rawBubbles.size + 1,
                panelIndex = null,
                bubbleNumber = null,
                panelBounds = fullPage,
                bubbleBounds = fullPage,
                isFallbackZone = false,
                isFullPageOverview = true
            )
        )
        return steps
    }

    private suspend fun runYoloInference(bitmap: Bitmap): Pair<List<NormalizedRect>, List<NormalizedRect>>? {
        val ctx = appContext ?: return null
        return interpreterMutex.withLock {
            val interp = getOrCreateInterpreter(ctx) ?: return@withLock null
            try {
                val origW = bitmap.width.coerceAtLeast(1)
                val origH = bitmap.height.coerceAtLeast(1)

                val inputSize = YOLO_INPUT_SIZE
                val scale = min(inputSize.toFloat() / origW.toFloat(), inputSize.toFloat() / origH.toFloat())
                val newW = (origW * scale).roundToInt().coerceIn(1, inputSize)
                val newH = (origH * scale).roundToInt().coerceIn(1, inputSize)
                val padX = (inputSize - newW) * 0.5f
                val padY = (inputSize - newH) * 0.5f

                val letterbox = Bitmap.createBitmap(inputSize, inputSize, Bitmap.Config.ARGB_8888)
                val canvas = Canvas(letterbox)
                canvas.drawColor(Color.rgb(114, 114, 114))
                val paint = Paint(Paint.FILTER_BITMAP_FLAG)
                canvas.drawBitmap(
                    bitmap,
                    null,
                    RectF(padX, padY, padX + newW, padY + newH),
                    paint
                )

                val pixels = IntArray(inputSize * inputSize)
                letterbox.getPixels(pixels, 0, inputSize, 0, 0, inputSize, inputSize)
                letterbox.recycle()

                val inputBuffer = ByteBuffer.allocateDirect(inputSize * inputSize * 3 * 4)
                    .order(ByteOrder.nativeOrder())
                for (c in pixels) {
                    inputBuffer.putFloat(((c shr 16) and 0xFF) / 255.0f)
                    inputBuffer.putFloat(((c shr 8) and 0xFF) / 255.0f)
                    inputBuffer.putFloat((c and 0xFF) / 255.0f)
                }
                inputBuffer.rewind()

                val output = Array(1) { Array(YOLO_MAX_DETECTIONS) { FloatArray(6) } }
                interp.run(inputBuffer, output)

                val detections = output[0]
                var maxCoord = 0f
                for (det in detections) {
                    if (det[4] >= 0.18f) {
                        maxCoord = max(maxCoord, max(max(det[0], det[1]), max(det[2], det[3])))
                    }
                }
                val coordScale = if (maxCoord > 1.5f) inputSize.toFloat() else 1f

                val rawPanels = mutableListOf<DetectionBox>()
                val rawTexts = mutableListOf<DetectionBox>()

                for (det in detections) {
                    val conf = det[4]
                    val cls = det[5].roundToInt()
                    if (cls == CLASS_PANEL && conf < PANEL_CONF_THRESHOLD) continue
                    if (cls == CLASS_TEXT && conf < TEXT_CONF_THRESHOLD) continue
                    if (cls != CLASS_PANEL && cls != CLASS_TEXT) continue

                    val lx1 = (det[0] / coordScale) * inputSize
                    val ly1 = (det[1] / coordScale) * inputSize
                    val lx2 = (det[2] / coordScale) * inputSize
                    val ly2 = (det[3] / coordScale) * inputSize

                    val nx1 = ((lx1 - padX) / newW.toFloat()).coerceIn(0f, 1f)
                    val ny1 = ((ly1 - padY) / newH.toFloat()).coerceIn(0f, 1f)
                    val nx2 = ((lx2 - padX) / newW.toFloat()).coerceIn(0f, 1f)
                    val ny2 = ((ly2 - padY) / newH.toFloat()).coerceIn(0f, 1f)

                    val rect = NormalizedRect(nx1, ny1, nx2, ny2)
                    if (cls == CLASS_PANEL) {
                        if (rect.width >= 0.05f && rect.height >= 0.035f) {
                            rawPanels.add(DetectionBox(rect, conf, cls))
                        }
                    } else {
                        if (rect.width >= 0.018f && rect.height >= 0.015f) {
                            rawTexts.add(DetectionBox(rect, conf, cls))
                        }
                    }
                }

                val nmsPanels = applyNmsAndContainmentFilter(rawPanels, iouThreshold = 0.45f)
                val nmsTexts = applyNmsAndContainmentFilter(rawTexts, iouThreshold = 0.45f)
                Pair(nmsPanels.map { it.rect }, nmsTexts.map { it.rect })
            } catch (_: Throwable) {
                null
            }
        }
    }

    private fun getOrCreateInterpreter(context: Context): Interpreter? {
        if (interpreter != null) return interpreter
        if (interpreterInitAttempted) return null
        interpreterInitAttempted = true
        return try {
            val modelBuffer = loadModelFile(context, MODEL_ASSET_NAME)
            val options = Interpreter.Options().apply {
                setNumThreads(4)
            }
            Interpreter(modelBuffer, options).also { interpreter = it }
        } catch (_: Throwable) {
            null
        }
    }

    private fun loadModelFile(context: Context, assetName: String): ByteBuffer {
        return try {
            val fd = context.assets.openFd(assetName)
            FileInputStream(fd.fileDescriptor).use { fis ->
                val channel = fis.channel
                val mapped: MappedByteBuffer = channel.map(
                    FileChannel.MapMode.READ_ONLY,
                    fd.startOffset,
                    fd.declaredLength
                )
                mapped
            }
        } catch (_: Throwable) {
            val bytes = context.assets.open(assetName).use { it.readBytes() }
            ByteBuffer.allocateDirect(bytes.size)
                .order(ByteOrder.nativeOrder())
                .apply {
                    put(bytes)
                    rewind()
                }
        }
    }

    private fun applyNmsAndContainmentFilter(
        boxes: List<DetectionBox>,
        iouThreshold: Float
    ): List<DetectionBox> {
        if (boxes.size <= 1) return boxes
        val sorted = boxes.sortedByDescending { it.confidence }
        val kept = mutableListOf<DetectionBox>()
        for (candidate in sorted) {
            var suppressed = false
            for (existing in kept) {
                val iou = computeIoU(candidate.rect, existing.rect)
                if (iou > iouThreshold) {
                    suppressed = true
                    break
                }
                // Suppress smaller box if >80% of its area lies inside an already-kept higher-confidence box
                val inter = intersectionArea(candidate.rect, existing.rect)
                val candArea = candidate.rect.area
                if (candArea > 0f && inter / candArea > 0.80f) {
                    suppressed = true
                    break
                }
            }
            if (!suppressed) {
                kept.add(candidate)
            }
        }
        return kept
    }

    private fun assignBubblesToPanels(
        panels: List<NormalizedRect>,
        bubbles: List<NormalizedRect>
    ): Map<Int, MutableList<NormalizedRect>> {
        val map = mutableMapOf<Int, MutableList<NormalizedRect>>()
        if (panels.isEmpty() || bubbles.isEmpty()) return map

        for (bubble in bubbles) {
            val cx = bubble.centerX
            val cy = bubble.centerY
            var targetIdx = panels.indexOfFirst { it.padded(0.015f, 0.015f).contains(cx, cy) }
            if (targetIdx < 0) {
                // Pick panel with largest intersection area or nearest center
                var bestScore = -1f
                panels.forEachIndexed { idx, p ->
                    val inter = intersectionArea(bubble, p)
                    if (inter > bestScore) {
                        bestScore = inter
                        targetIdx = idx
                    }
                }
            }
            if (targetIdx >= 0) {
                map.getOrPut(targetIdx) { mutableListOf() }.add(bubble)
            }
        }
        return map
    }

    // -------------------------------------------------------------------------
    // Improved Heuristic Fallback (used in JVM tests or if TFLite cannot initialize)
    // -------------------------------------------------------------------------

    private data class GutterColor(val r: Int, val g: Int, val b: Int, val luma: Float)
    private data class PixelBox(val left: Int, val top: Int, val right: Int, val bottom: Int) {
        val width: Int get() = right - left + 1
        val height: Int get() = bottom - top + 1
        val area: Int get() = width * height
    }

    private fun runHeuristicFallback(
        bitmap: Bitmap,
        direction: ReadingDirection
    ): Pair<List<NormalizedRect>, List<NormalizedRect>> {
        val origW = bitmap.width.coerceAtLeast(1)
        val origH = bitmap.height.coerceAtLeast(1)
        val maxDim = 520
        val scale = min(1f, maxDim.toFloat() / max(origW, origH).toFloat())
        val w = (origW * scale).roundToInt().coerceAtLeast(32)
        val h = (origH * scale).roundToInt().coerceAtLeast(32)

        val analysisBmp = if (w != origW || h != origH) {
            Bitmap.createScaledBitmap(bitmap, w, h, true)
        } else {
            bitmap
        }
        val pixels = IntArray(w * h)
        analysisBmp.getPixels(pixels, 0, w, 0, 0, w, h)
        if (analysisBmp !== bitmap) analysisBmp.recycle()

        val luma = FloatArray(w * h)
        val sat = FloatArray(w * h)
        for (i in pixels.indices) {
            val c = pixels[i]
            val r = Color.red(c)
            val g = Color.green(c)
            val b = Color.blue(c)
            luma[i] = 0.299f * r + 0.587f * g + 0.114f * b
            sat[i] = (max(r, max(g, b)) - min(r, min(g, b))).toFloat()
        }

        val gutter = estimateGutterColor(pixels, w, h)
        val mask = buildContentMask(pixels, luma, w, h, gutter)
        val panels = detectPanelsRecursiveHeuristic(mask, w, h, direction)
            .ifEmpty { listOf(NormalizedRect(0f, 0f, 1f, 1f)) }

        val bubbles = mutableListOf<NormalizedRect>()
        for (p in panels) {
            bubbles.addAll(detectSpeechBubblesHeuristic(luma, sat, w, h, p, gutter.luma))
        }
        return Pair(panels, bubbles)
    }

    private fun estimateGutterColor(pixels: IntArray, w: Int, h: Int): GutterColor {
        val rs = ArrayList<Int>()
        val gs = ArrayList<Int>()
        val bs = ArrayList<Int>()
        val borderDepth = 4.coerceAtMost(min(w, h) / 4).coerceAtLeast(1)

        fun samplePixel(x: Int, y: Int) {
            val c = pixels[y * w + x]
            rs.add(Color.red(c))
            gs.add(Color.green(c))
            bs.add(Color.blue(c))
        }
        for (y in 0 until borderDepth) {
            for (x in 0 until w step 2) {
                samplePixel(x, y)
                samplePixel(x, h - 1 - y)
            }
        }
        for (x in 0 until borderDepth) {
            for (y in borderDepth until (h - borderDepth) step 2) {
                samplePixel(x, y)
                samplePixel(w - 1 - x, y)
            }
        }
        if (rs.isEmpty()) return GutterColor(255, 255, 255, 255f)
        rs.sort(); gs.sort(); bs.sort()
        val mid = rs.size / 2
        val r = rs[mid]; val g = gs[mid]; val b = bs[mid]
        return GutterColor(r, g, b, 0.299f * r + 0.587f * g + 0.114f * b)
    }

    private fun buildContentMask(
        pixels: IntArray,
        luma: FloatArray,
        w: Int,
        h: Int,
        gutter: GutterColor
    ): BooleanArray {
        val raw = BooleanArray(w * h)
        for (y in 0 until h) {
            for (x in 0 until w) {
                val idx = y * w + x
                val c = pixels[idx]
                val dist = (abs(Color.red(c) - gutter.r) +
                    abs(Color.green(c) - gutter.g) +
                    abs(Color.blue(c) - gutter.b)) / 3f
                val gx = if (x in 1 until w - 1) abs(luma[idx + 1] - luma[idx - 1]) else 0f
                val gy = if (y in 1 until h - 1) abs(luma[idx + w] - luma[idx - w]) else 0f
                raw[idx] = dist > 28f || (gx + gy) > 48f
            }
        }
        val cleaned = BooleanArray(w * h)
        for (y in 1 until h - 1) {
            val rowOff = y * w
            for (x in 1 until w - 1) {
                val idx = rowOff + x
                if (!raw[idx]) continue
                val n = (if (raw[idx - 1]) 1 else 0) + (if (raw[idx + 1]) 1 else 0) +
                    (if (raw[idx - w]) 1 else 0) + (if (raw[idx + w]) 1 else 0)
                cleaned[idx] = n >= 1
            }
        }
        return cleaned
    }

    private fun detectPanelsRecursiveHeuristic(
        mask: BooleanArray,
        w: Int,
        h: Int,
        direction: ReadingDirection
    ): List<NormalizedRect> {
        val root = trimBox(mask, w, h, PixelBox(0, 0, w - 1, h - 1)) ?: return emptyList()
        val minPanelW = (w * 0.11f).roundToInt().coerceAtLeast(18)
        val minPanelH = (h * 0.08f).roundToInt().coerceAtLeast(18)
        val minGutter = max(3, min(w, h) / 140)
        val leafBoxes = mutableListOf<PixelBox>()

        fun splitNode(box: PixelBox, depth: Int) {
            if (depth > 8 || box.width < minPanelW || box.height < minPanelH) {
                if (box.width >= minPanelW / 2 && box.height >= minPanelH / 2) leafBoxes.add(box)
                return
            }
            val hBands = findGutterSplitRanges(mask, w, box, true, minGutter, minPanelH)
            val vBands = findGutterSplitRanges(mask, w, box, false, minGutter, minPanelW)

            val splitHorizontal = when {
                hBands.size > 1 && vBands.size > 1 -> hBands.sumOf { it.second } >= (vBands.sumOf { it.second } * 0.7f).toInt()
                hBands.size > 1 -> true
                vBands.size > 1 -> false
                else -> {
                    leafBoxes.add(box)
                    return
                }
            }

            if (splitHorizontal) {
                for ((range, _) in hBands) {
                    val trimmed = trimBox(mask, w, h, PixelBox(box.left, range.first, box.right, range.last))
                    if (trimmed != null && trimmed.width >= minPanelW / 2 && trimmed.height >= minPanelH / 2) {
                        splitNode(trimmed, depth + 1)
                    }
                }
            } else {
                val ordered = if (direction == ReadingDirection.RIGHT_TO_LEFT) vBands.asReversed() else vBands
                for ((range, _) in ordered) {
                    val trimmed = trimBox(mask, w, h, PixelBox(range.first, box.top, range.last, box.bottom))
                    if (trimmed != null && trimmed.width >= minPanelW / 2 && trimmed.height >= minPanelH / 2) {
                        splitNode(trimmed, depth + 1)
                    }
                }
            }
        }

        splitNode(root, 0)
        return leafBoxes
            .filter { it.width >= minPanelW / 2 && it.height >= minPanelH / 2 }
            .map { box ->
                NormalizedRect(
                    left = box.left.toFloat() / w.toFloat(),
                    top = box.top.toFloat() / h.toFloat(),
                    right = (box.right + 1).toFloat() / w.toFloat(),
                    bottom = (box.bottom + 1).toFloat() / h.toFloat()
                ).padded(0.012f, 0.012f)
            }
    }

    private fun findGutterSplitRanges(
        mask: BooleanArray,
        imgW: Int,
        box: PixelBox,
        horizontal: Boolean,
        minGutterThickness: Int,
        minChildSpan: Int
    ): List<Pair<IntRange, Int>> {
        val spanStart = if (horizontal) box.top else box.left
        val spanEnd = if (horizontal) box.bottom else box.right
        val crossLen = if (horizontal) box.width else box.height
        val spanLen = spanEnd - spanStart + 1
        if (spanLen < minChildSpan * 2 + minGutterThickness || crossLen <= 0) return emptyList()

        val density = FloatArray(spanLen)
        for (i in 0 until spanLen) {
            val pos = spanStart + i
            var count = 0
            if (horizontal) {
                val rowOff = pos * imgW
                for (x in box.left..box.right) if (mask[rowOff + x]) count++
            } else {
                for (y in box.top..box.bottom) if (mask[y * imgW + pos]) count++
            }
            density[i] = count.toFloat() / crossLen.toFloat()
        }

        val gutterRuns = mutableListOf<IntRange>()
        var runStart = -1
        for (i in density.indices) {
            if (density[i] <= 0.045f) {
                if (runStart == -1) runStart = i
            } else if (runStart != -1) {
                val len = i - runStart
                if (len >= minGutterThickness && runStart > 0 && i < density.size) {
                    gutterRuns.add((spanStart + runStart) until (spanStart + i))
                }
                runStart = -1
            }
        }
        if (gutterRuns.isEmpty()) return emptyList()

        val segments = mutableListOf<Pair<IntRange, Int>>()
        var cursor = spanStart
        for (gutter in gutterRuns) {
            val segEnd = gutter.first - 1
            if (segEnd - cursor + 1 >= minChildSpan && spanEnd - (gutter.last + 1) + 1 >= minChildSpan) {
                segments.add((cursor..segEnd) to (gutter.last - gutter.first + 1))
                cursor = gutter.last + 1
            }
        }
        if (spanEnd - cursor + 1 >= minChildSpan && segments.isNotEmpty()) {
            segments.add((cursor..spanEnd) to 0)
        }
        return if (segments.size >= 2) segments else emptyList()
    }

    private fun trimBox(mask: BooleanArray, imgW: Int, imgH: Int, box: PixelBox): PixelBox? {
        var l = box.left.coerceIn(0, imgW - 1)
        var r = box.right.coerceIn(0, imgW - 1)
        var t = box.top.coerceIn(0, imgH - 1)
        var b = box.bottom.coerceIn(0, imgH - 1)
        fun rowCount(y: Int): Int {
            var c = 0; val off = y * imgW
            for (x in l..r) if (mask[off + x]) c++
            return c
        }
        fun colCount(x: Int): Int {
            var c = 0
            for (y in t..b) if (mask[y * imgW + x]) c++
            return c
        }
        val minRowPx = max(2, ((r - l + 1) * 0.01f).roundToInt())
        while (t < b && rowCount(t) < minRowPx) t++
        while (b > t && rowCount(b) < minRowPx) b--
        val minColPx = max(2, ((b - t + 1) * 0.01f).roundToInt())
        while (l < r && colCount(l) < minColPx) l++
        while (r > l && colCount(r) < minColPx) r--
        return if (l < r && t < b) PixelBox(l, t, r, b) else null
    }

    private fun detectSpeechBubblesHeuristic(
        luma: FloatArray,
        sat: FloatArray,
        w: Int,
        h: Int,
        panelBounds: NormalizedRect,
        gutterLuma: Float
    ): List<NormalizedRect> {
        val px0 = (panelBounds.left * w).roundToInt().coerceIn(0, w - 1)
        val py0 = (panelBounds.top * h).roundToInt().coerceIn(0, h - 1)
        val px1 = (panelBounds.right * w).roundToInt().coerceIn(px0, w - 1)
        val py1 = (panelBounds.bottom * h).roundToInt().coerceIn(py0, h - 1)
        val pw = px1 - px0 + 1
        val ph = py1 - py0 + 1
        if (pw < 24 || ph < 24) return emptyList()

        val bright = BooleanArray(pw * ph)
        for (y in 0 until ph) {
            val imgOff = (py0 + y) * w + px0
            val pOff = y * pw
            for (x in 0 until pw) {
                val idx = imgOff + x
                bright[pOff + x] = luma[idx] >= 214f && sat[idx] <= 38f
            }
        }

        val pageArea = (w * h).toFloat()
        val minArea = max(140f, pageArea * 0.0035f)
        val maxArea = pageArea * 0.22f
        val minDim = max(14, min(w, h) / 36)
        val visited = BooleanArray(pw * ph)
        val queue = IntArray(pw * ph)
        val out = mutableListOf<NormalizedRect>()

        for (i in bright.indices) {
            if (!bright[i] || visited[i]) continue
            var head = 0; var tail = 0
            queue[tail++] = i; visited[i] = true
            var minX = pw; var maxX = 0; var minY = ph; var maxY = 0
            var touchesOuter = false
            while (head < tail) {
                val cur = queue[head++]
                val cx = cur % pw; val cy = cur / pw
                if (cx == 0 || cx == pw - 1 || cy == 0 || cy == ph - 1) touchesOuter = true
                if (cx < minX) minX = cx; if (cx > maxX) maxX = cx
                if (cy < minY) minY = cy; if (cy > maxY) maxY = cy
                if (cx > 0 && bright[cur - 1] && !visited[cur - 1]) { visited[cur - 1] = true; queue[tail++] = cur - 1 }
                if (cx + 1 < pw && bright[cur + 1] && !visited[cur + 1]) { visited[cur + 1] = true; queue[tail++] = cur + 1 }
                if (cy > 0 && bright[cur - pw] && !visited[cur - pw]) { visited[cur - pw] = true; queue[tail++] = cur - pw }
                if (cy + 1 < ph && bright[cur + pw] && !visited[cur + pw]) { visited[cur + pw] = true; queue[tail++] = cur + pw }
            }
            val bw = maxX - minX + 1; val bh = maxY - minY + 1
            val boxArea = (bw * bh).toFloat()
            if (gutterLuma > 200f && touchesOuter && boxArea > (pw * ph * 0.45f)) continue
            if (bw < minDim || bh < minDim || boxArea < minArea || boxArea > maxArea) continue
            val aspect = bw.toFloat() / bh.toFloat()
            if (aspect < 0.30f || aspect > 4.2f || (tail.toFloat() / boxArea) < 0.38f) continue

            val innerL = minX + (bw * 0.14f).roundToInt()
            val innerR = maxX - (bw * 0.14f).roundToInt()
            val innerT = minY + (bh * 0.14f).roundToInt()
            val innerB = maxY - (bh * 0.14f).roundToInt()
            var darkCount = 0; var innerTotal = 0
            for (y in innerT..innerB) {
                val imgOff = (py0 + y) * w + px0
                for (x in innerL..innerR) {
                    innerTotal++
                    if (luma[imgOff + x] < 130f) darkCount++
                }
            }
            val darkFraction = if (innerTotal > 0) darkCount.toFloat() / innerTotal.toFloat() else 0f
            if (darkFraction in 0.015f..0.52f) {
                out.add(
                    NormalizedRect(
                        left = (px0 + minX).toFloat() / w.toFloat(),
                        top = (py0 + minY).toFloat() / h.toFloat(),
                        right = (px0 + maxX + 1).toFloat() / w.toFloat(),
                        bottom = (py0 + maxY + 1).toFloat() / h.toFloat()
                    )
                )
            }
        }
        return out
    }

    private fun buildFallbackZones(
        panelBounds: NormalizedRect,
        direction: ReadingDirection
    ): List<NormalizedRect> {
        if (panelBounds.width > 0.68f && panelBounds.height > 0.45f) {
            val midX = panelBounds.centerX
            val leftHalf = NormalizedRect(panelBounds.left, panelBounds.top, midX + 0.04f, panelBounds.bottom).clamped()
            val rightHalf = NormalizedRect(midX - 0.04f, panelBounds.top, panelBounds.right, panelBounds.bottom).clamped()
            return if (direction == ReadingDirection.RIGHT_TO_LEFT) {
                listOf(rightHalf, leftHalf)
            } else {
                listOf(leftHalf, rightHalf)
            }
        }
        return listOf(panelBounds)
    }

    companion object {
        private const val MODEL_ASSET_NAME = "manga_panel_detector_int8.tflite"
        private const val YOLO_INPUT_SIZE = 640
        private const val YOLO_MAX_DETECTIONS = 300
        private const val CLASS_PANEL = 0
        private const val CLASS_TEXT = 1
        private const val PANEL_CONF_THRESHOLD = 0.28f
        private const val TEXT_CONF_THRESHOLD = 0.24f

        private fun intersectionArea(a: NormalizedRect, b: NormalizedRect): Float {
            val ix = (min(a.right, b.right) - max(a.left, b.left)).coerceAtLeast(0f)
            val iy = (min(a.bottom, b.bottom) - max(a.top, b.top)).coerceAtLeast(0f)
            return ix * iy
        }

        private fun computeIoU(a: NormalizedRect, b: NormalizedRect): Float {
            val inter = intersectionArea(a, b)
            val union = a.area + b.area - inter
            return if (union > 0f) inter / union else 0f
        }

        /**
         * Recursive XY-Cut reading-order sorter for arbitrary 2D comic/manga panel bounding boxes.
         * Handles standard grids, horizontal strips, and tall sidebar + stacked-panel layouts.
         */
        fun sortNormalizedRectsHierarchical(
            rects: List<NormalizedRect>,
            direction: ReadingDirection,
            depth: Int = 0
        ): List<NormalizedRect> {
            if (rects.size <= 1) return rects
            if (depth > 8) return sortNormalizedRects(rects, direction)

            // 1. Try horizontal split (top group vs bottom group with minimal vertical overlap)
            val sortedByTop = rects.sortedBy { it.top }
            var runningMaxBottom = sortedByTop[0].bottom
            for (i in 1 until sortedByTop.size) {
                val candidate = sortedByTop[i]
                val overlapTolerance = 0.025f
                if (candidate.top >= runningMaxBottom - overlapTolerance) {
                    val topGroup = sortedByTop.subList(0, i)
                    val bottomGroup = sortedByTop.subList(i, sortedByTop.size)
                    return sortNormalizedRectsHierarchical(topGroup, direction, depth + 1) +
                        sortNormalizedRectsHierarchical(bottomGroup, direction, depth + 1)
                }
                runningMaxBottom = max(runningMaxBottom, candidate.bottom)
            }

            // 2. Try vertical split (left group vs right group) — respects reading direction
            val sortedByLeft = rects.sortedBy { it.left }
            var runningMaxRight = sortedByLeft[0].right
            for (i in 1 until sortedByLeft.size) {
                val candidate = sortedByLeft[i]
                val overlapTolerance = 0.025f
                if (candidate.left >= runningMaxRight - overlapTolerance) {
                    val leftGroup = sortedByLeft.subList(0, i)
                    val rightGroup = sortedByLeft.subList(i, sortedByLeft.size)
                    return if (direction == ReadingDirection.RIGHT_TO_LEFT) {
                        sortNormalizedRectsHierarchical(rightGroup, direction, depth + 1) +
                            sortNormalizedRectsHierarchical(leftGroup, direction, depth + 1)
                    } else {
                        sortNormalizedRectsHierarchical(leftGroup, direction, depth + 1) +
                            sortNormalizedRectsHierarchical(rightGroup, direction, depth + 1)
                    }
                }
                runningMaxRight = max(runningMaxRight, candidate.right)
            }

            // 3. Fallback row-clustering for staggered/overlapping layouts
            return sortNormalizedRects(rects, direction)
        }

        fun sortNormalizedRects(
            rects: List<NormalizedRect>,
            direction: ReadingDirection
        ): List<NormalizedRect> {
            if (rects.size <= 1) return rects
            val byTop = rects.sortedBy { it.top }
            val rows = mutableListOf<MutableList<NormalizedRect>>()
            for (rect in byTop) {
                val matchingRow = rows.firstOrNull { row ->
                    val rowTop = row.minOf { it.top }
                    val rowBottom = row.maxOf { it.bottom }
                    val overlap = min(rowBottom, rect.bottom) - max(rowTop, rect.top)
                    val minH = min(rowBottom - rowTop, rect.height)
                    minH > 0f && overlap >= (minH * 0.35f)
                }
                if (matchingRow != null) {
                    matchingRow.add(rect)
                } else {
                    rows.add(mutableListOf(rect))
                }
            }
            return rows.flatMap { row ->
                when (direction) {
                    ReadingDirection.RIGHT_TO_LEFT -> row.sortedByDescending { it.centerX }
                    ReadingDirection.LEFT_TO_RIGHT -> row.sortedBy { it.centerX }
                }
            }
        }
    }
}
