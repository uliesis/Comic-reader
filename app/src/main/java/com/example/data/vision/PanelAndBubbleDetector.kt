package com.example.data.vision

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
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
import kotlin.math.pow
import kotlin.math.roundToInt

class PanelAndBubbleDetector(context: Context? = null) {

    private val appContext = context?.applicationContext

    private val panelInterpreterMutex = Mutex()
    private var panelInterpreter: Interpreter? = null
    private var panelInterpreterInitAttempted = false
    private val bubbleOnnxDetector = ComicBubbleOnnxDetector(appContext)

    private data class DetectionBox(
        val rect: NormalizedRect,
        val confidence: Float,
        val classId: Int
    )

    private data class GutterColor(
        val r: Int,
        val g: Int,
        val b: Int,
        val luma: Float
    )

    private data class PixelBox(
        val left: Int,
        val top: Int,
        val right: Int,
        val bottom: Int
    ) {
        val width: Int get() = right - left + 1
        val height: Int get() = bottom - top + 1
    }

    suspend fun analyzePage(
        bitmap: Bitmap,
        pageIndex: Int,
        comicType: ComicType,
        customPanels: List<NormalizedRect>? = null,
        forceAutoDetect: Boolean = false,
        detectBubbles: Boolean = true,
        predetectedBubbles: List<NormalizedRect>? = null,
        isCustomBubbles: Boolean = false
    ): PageAnalysisResult = withContext(Dispatchers.Default) {
        val direction = comicType.readingDirection
        val origW = bitmap.width.coerceAtLeast(1)
        val origH = bitmap.height.coerceAtLeast(1)

        val validCustomPanels = if (!forceAutoDetect) {
            customPanels
                ?.map { it.clamped() }
                ?.filter { it.width >= 0.02f && it.height >= 0.02f }
                .orEmpty()
        } else {
            emptyList()
        }
        val usingCustomPanels = validCustomPanels.isNotEmpty()

        val panelRects: List<NormalizedRect> = if (usingCustomPanels) {
            validCustomPanels
        } else {
            // Detect panels using YOLO26n TFLite (with dark-frame / inverted rescue passes if needed)
            val yoloPanels = runYoloPanelInference(bitmap)

            if (!yoloPanels.isNullOrEmpty()) {
                val yoloCoverage = estimateUnionCoverage(yoloPanels)
                val resolvedPanels = if (yoloPanels.size <= 1 || yoloCoverage < 0.46f) {
                    // Dark-framed or heavily stylized pages can cause YOLO to emit 0-1 panels; consult dark-aware heuristic
                    val heuristicPanels = runHeuristicFallback(bitmap, direction)
                    if (heuristicPanels.size >= 2 &&
                        scorePanelRects(heuristicPanels) > scorePanelRects(yoloPanels) + 0.15f
                    ) {
                        heuristicPanels
                    } else {
                        yoloPanels
                    }
                } else {
                    yoloPanels
                }
                sortNormalizedRectsHierarchical(resolvedPanels, direction)
                    .map { it.padded(0.008f, 0.008f) }
            } else {
                // Heuristic fallback (used if TFLite native runtime is unavailable, e.g. JVM unit tests)
                runHeuristicFallback(bitmap, direction)
            }
        }

        val finalPanels = if (panelRects.isEmpty()) {
            listOf(NormalizedRect(0f, 0f, 1f, 1f))
        } else {
            panelRects
        }

        val detectedPanels = finalPanels.mapIndexed { panelIdx, panelBounds ->
            DetectedPanel(
                index = panelIdx,
                bounds = panelBounds
            )
        }

        // Panel-by-Panel sequence: Full Page Overview -> Panel 1..N -> Full Page Overview
        val panelSteps = buildPanelSteps(detectedPanels, hasCustomPanels = usingCustomPanels)

        val rawBubbles = when {
            predetectedBubbles != null -> predetectedBubbles
            detectBubbles -> bubbleOnnxDetector.detectBubbles(bitmap).orEmpty()
            else -> emptyList()
        }
        val (orderedBubbles, bubbleSteps) = buildBubbleStepsForPanels(
            panels = detectedPanels,
            rawBubbles = rawBubbles,
            direction = direction,
            preserveOrder = isCustomBubbles
        )

        PageAnalysisResult(
            pageIndex = pageIndex,
            imageWidth = origW,
            imageHeight = origH,
            panels = detectedPanels,
            panelSteps = panelSteps,
            readingDirection = direction,
            bubbles = orderedBubbles,
            bubbleSteps = bubbleSteps
        )
    }

    suspend fun detectBubbles(bitmap: Bitmap): List<NormalizedRect> = withContext(Dispatchers.Default) {
        bubbleOnnxDetector.detectBubbles(bitmap).orEmpty()
    }

    fun applyBubblesToAnalysis(
        analysis: PageAnalysisResult,
        rawBubbles: List<NormalizedRect>,
        isCustomBubbles: Boolean = false
    ): PageAnalysisResult {
        val (orderedBubbles, bubbleSteps) = buildBubbleStepsForPanels(
            panels = analysis.panels,
            rawBubbles = rawBubbles,
            direction = analysis.readingDirection,
            preserveOrder = isCustomBubbles
        )
        return analysis.copy(
            bubbles = orderedBubbles,
            bubbleSteps = bubbleSteps
        )
    }

    fun buildAnalysisFromRects(
        pageIndex: Int,
        imageWidth: Int,
        imageHeight: Int,
        rawRects: List<NormalizedRect>,
        comicType: ComicType,
        isCustom: Boolean,
        predetectedBubbles: List<NormalizedRect> = emptyList(),
        isCustomBubbles: Boolean = false
    ): PageAnalysisResult {
        val direction = comicType.readingDirection
        val orderedRects = if (isCustom) {
            rawRects.map { it.clamped() }.filter { it.width >= 0.02f && it.height >= 0.02f }
        } else {
            sortNormalizedRectsHierarchical(
                rawRects.map { it.clamped() }.filter { it.width >= 0.02f && it.height >= 0.02f },
                direction
            )
        }
        val finalPanels = if (orderedRects.isEmpty()) {
            listOf(NormalizedRect(0f, 0f, 1f, 1f))
        } else {
            orderedRects
        }
        val detectedPanels = finalPanels.mapIndexed { panelIdx, panelBounds ->
            DetectedPanel(index = panelIdx, bounds = panelBounds)
        }
        val panelSteps = buildPanelSteps(detectedPanels, hasCustomPanels = isCustom)
        val (orderedBubbles, bubbleSteps) = buildBubbleStepsForPanels(
            panels = detectedPanels,
            rawBubbles = predetectedBubbles,
            direction = direction,
            preserveOrder = isCustomBubbles
        )
        return PageAnalysisResult(
            pageIndex = pageIndex,
            imageWidth = imageWidth.coerceAtLeast(1),
            imageHeight = imageHeight.coerceAtLeast(1),
            panels = detectedPanels,
            panelSteps = panelSteps,
            readingDirection = direction,
            bubbles = orderedBubbles,
            bubbleSteps = bubbleSteps
        )
    }

    private fun buildPanelSteps(
        panels: List<DetectedPanel>,
        hasCustomPanels: Boolean = false
    ): List<PanelFocusStep> {
        val fullPage = NormalizedRect(0f, 0f, 1f, 1f)
        if (panels.isEmpty()) {
            return listOf(PanelFocusStep(0, null, fullPage, isFullPageOverview = true))
        }
        if (!hasCustomPanels && panels.size == 1 && panels[0].bounds.area > 0.85f) {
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

    private data class PageLightingStats(
        val borderMedianLuma: Float,
        val meanLuma: Float,
        val darkFraction: Float
    ) {
        val isDarkPage: Boolean
            get() = borderMedianLuma < 95f || (meanLuma < 110f && darkFraction > 0.52f)
    }

    private fun inspectPageLighting(bitmap: Bitmap): PageLightingStats {
        val w = 96
        val h = ((bitmap.height.toFloat() / bitmap.width.coerceAtLeast(1)) * w).roundToInt().coerceIn(48, 160)
        val small = Bitmap.createScaledBitmap(bitmap, w, h, false)
        val px = IntArray(w * h)
        small.getPixels(px, 0, w, 0, 0, w, h)
        if (small !== bitmap) small.recycle()

        var sumLuma = 0f
        var darkCount = 0
        val borderLumas = ArrayList<Float>(w * 4)
        val ring = 3

        for (y in 0 until h) {
            val rowOff = y * w
            for (x in 0 until w) {
                val c = px[rowOff + x]
                val luma = 0.299f * ((c shr 16) and 0xFF) +
                    0.587f * ((c shr 8) and 0xFF) +
                    0.114f * (c and 0xFF)
                sumLuma += luma
                if (luma < 58f) darkCount++
                if (y < ring || y >= h - ring || x < ring || x >= w - ring) {
                    borderLumas.add(luma)
                }
            }
        }
        borderLumas.sort()
        val borderMed = if (borderLumas.isNotEmpty()) borderLumas[borderLumas.size / 2] else 255f
        val total = (w * h).toFloat().coerceAtLeast(1f)
        return PageLightingStats(
            borderMedianLuma = borderMed,
            meanLuma = sumLuma / total,
            darkFraction = darkCount / total
        )
    }

    private suspend fun runYoloPanelInference(bitmap: Bitmap): List<NormalizedRect>? {
        val ctx = appContext ?: return null
        return panelInterpreterMutex.withLock {
            val interp = getOrCreatePanelInterpreter(ctx) ?: return@withLock null
            try {
                val lighting = inspectPageLighting(bitmap)
                val primary = runSingleYoloPass(interp, bitmap, invertColors = false, shadowLift = false)
                val primaryCoverage = estimateUnionCoverage(primary.map { it.rect })

                val candidates = mutableListOf(primary)

                // Dark margins/gutters: invert colors so black gutters become white (matching training distribution)
                val needsRescue = primary.size <= 1 ||
                    primaryCoverage < 0.56f ||
                    (lighting.isDarkPage && primary.size <= 2)

                if (needsRescue && lighting.isDarkPage) {
                    candidates.add(runSingleYoloPass(interp, bitmap, invertColors = true, shadowLift = false))
                }

                val bestAfterInvert = candidates.maxByOrNull { scoreDetectionBoxes(it) } ?: primary
                val bestInvertCoverage = estimateUnionCoverage(bestAfterInvert.map { it.rect })

                // Thick dark frames / dark panel interiors: shadow-lift pass if panels are still sparse
                if (bestAfterInvert.size <= 1 || bestInvertCoverage < 0.48f) {
                    candidates.add(runSingleYoloPass(interp, bitmap, invertColors = false, shadowLift = true))
                }

                val winner = candidates.maxByOrNull { scoreDetectionBoxes(it) } ?: primary
                val mergedPanels = winner.toMutableList()
                val winnerCoverage = estimateUnionCoverage(mergedPanels.map { it.rect })

                // Rescue any missing strong panels found by another pass in uncovered page regions
                if (winnerCoverage < 0.74f && candidates.size > 1) {
                    for (other in candidates) {
                        if (other === winner) continue
                        for (box in other) {
                            if (box.confidence < PANEL_CONF_THRESHOLD || box.rect.area < 0.045f) continue
                            val overlapsExisting = mergedPanels.any { kept ->
                                val iou = computeIoU(box.rect, kept.rect)
                                val inter = intersectionArea(box.rect, kept.rect)
                                val minA = min(box.rect.area, kept.rect.area).coerceAtLeast(1e-5f)
                                iou > 0.16f || (inter / minA) > 0.25f
                            }
                            if (!overlapsExisting) {
                                mergedPanels.add(box)
                            }
                        }
                    }
                }

                val finalPanels = pruneOuterPageBorderBoxes(
                    applyNmsAndContainmentFilter(
                        boxes = mergedPanels,
                        iouThreshold = 0.45f,
                        preserveInsetSmallerThanRatio = 0.55f
                    )
                )
                finalPanels.map { it.rect }
            } catch (_: Throwable) {
                null
            }
        }
    }

    private fun runSingleYoloPass(
        interp: Interpreter,
        bitmap: Bitmap,
        invertColors: Boolean,
        shadowLift: Boolean
    ): List<DetectionBox> {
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
        val padRgb = if (invertColors) 0 else 114
        canvas.drawColor(Color.rgb(padRgb, padRgb, padRgb))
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

        val lut = when {
            invertColors -> INVERT_LUT
            shadowLift -> SHADOW_LIFT_LUT
            else -> IDENTITY_LUT
        }

        val inputBuffer = ByteBuffer.allocateDirect(inputSize * inputSize * 3 * 4)
            .order(ByteOrder.nativeOrder())
        for (c in pixels) {
            inputBuffer.putFloat(lut[(c shr 16) and 0xFF])
            inputBuffer.putFloat(lut[(c shr 8) and 0xFF])
            inputBuffer.putFloat(lut[c and 0xFF])
        }
        inputBuffer.rewind()

        val output = Array(1) { Array(YOLO_MAX_DETECTIONS) { FloatArray(6) } }
        interp.run(inputBuffer, output)

        val detections = output[0]
        var maxCoord = 0f
        for (det in detections) {
            if (det[4] >= 0.16f) {
                maxCoord = max(maxCoord, max(max(det[0], det[1]), max(det[2], det[3])))
            }
        }
        val coordScale = if (maxCoord > 1.5f) inputSize.toFloat() else 1f

        val primaryPanels = mutableListOf<DetectionBox>()
        val rescuePanels = mutableListOf<DetectionBox>()

        for (det in detections) {
            val conf = det[4]
            val cls = det[5].roundToInt()
            if (cls != CLASS_PANEL || conf < PANEL_RESCUE_CONF_THRESHOLD) continue

            val lx1 = (det[0] / coordScale) * inputSize
            val ly1 = (det[1] / coordScale) * inputSize
            val lx2 = (det[2] / coordScale) * inputSize
            val ly2 = (det[3] / coordScale) * inputSize

            val nx1 = ((lx1 - padX) / newW.toFloat()).coerceIn(0f, 1f)
            val ny1 = ((ly1 - padY) / newH.toFloat()).coerceIn(0f, 1f)
            val nx2 = ((lx2 - padX) / newW.toFloat()).coerceIn(0f, 1f)
            val ny2 = ((ly2 - padY) / newH.toFloat()).coerceIn(0f, 1f)

            val rect = NormalizedRect(nx1, ny1, nx2, ny2)
            if (rect.width >= 0.05f && rect.height >= 0.035f && rect.area >= 0.012f) {
                val box = DetectionBox(rect, conf, cls)
                if (conf >= PANEL_CONF_THRESHOLD) {
                    primaryPanels.add(box)
                } else if (rect.area >= 0.03f) {
                    rescuePanels.add(box)
                }
            }
        }

        val combinedPanels = primaryPanels.toMutableList()
        for (rescue in rescuePanels.sortedByDescending { it.confidence }) {
            val overlapsPrimary = combinedPanels.any { kept ->
                val iou = computeIoU(rescue.rect, kept.rect)
                val inter = intersectionArea(rescue.rect, kept.rect)
                val candA = rescue.rect.area.coerceAtLeast(1e-5f)
                iou > 0.22f || (inter / candA) > 0.35f
            }
            if (!overlapsPrimary) {
                combinedPanels.add(rescue)
            }
        }

        return pruneOuterPageBorderBoxes(
            applyNmsAndContainmentFilter(
                boxes = combinedPanels,
                iouThreshold = 0.45f,
                preserveInsetSmallerThanRatio = 0.55f
            )
        )
    }

    private fun scoreDetectionBoxes(boxes: List<DetectionBox>): Float {
        if (boxes.isEmpty()) return 0f
        val rectScore = scorePanelRects(boxes.map { it.rect })
        val meanConf = boxes.map { it.confidence }.average().toFloat()
        return rectScore + meanConf * 0.25f
    }

    private fun scorePanelRects(rects: List<NormalizedRect>): Float {
        if (rects.isEmpty()) return 0f
        val coverage = estimateUnionCoverage(rects)
        val multiBonus = when {
            rects.size >= 3 -> 0.55f
            rects.size == 2 -> 0.35f
            else -> 0f
        }
        // Slight penalty if too many tiny noisy fragments
        val overSplitPenalty = if (rects.size > 10) (rects.size - 10) * 0.08f else 0f
        return coverage + multiBonus - overSplitPenalty
    }

    private fun estimateUnionCoverage(rects: List<NormalizedRect>): Float {
        if (rects.isEmpty()) return 0f
        if (rects.size == 1) return rects[0].area
        var covered = 0
        val cols = 24
        val rows = 32
        for (ry in 0 until rows) {
            val py = (ry + 0.5f) / rows
            for (rx in 0 until cols) {
                val px = (rx + 0.5f) / cols
                if (rects.any { it.contains(px, py) }) {
                    covered++
                }
            }
        }
        return covered.toFloat() / (cols * rows).toFloat()
    }

    private fun getOrCreatePanelInterpreter(context: Context): Interpreter? {
        if (panelInterpreter != null) return panelInterpreter
        if (panelInterpreterInitAttempted) return null
        panelInterpreterInitAttempted = true
        return try {
            val modelBuffer = loadModelFile(context, PANEL_MODEL_ASSET_NAME)
            val options = Interpreter.Options().apply {
                setNumThreads(4)
            }
            Interpreter(modelBuffer, options).also { panelInterpreter = it }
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
        iouThreshold: Float,
        preserveInsetSmallerThanRatio: Float = 0f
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
                // Suppress near-duplicate nested detections, while optionally preserving smaller distinct inset panels
                val inter = intersectionArea(candidate.rect, existing.rect)
                val candArea = candidate.rect.area
                val existingArea = existing.rect.area
                if (candArea > 0f && existingArea > 0f && inter / candArea > 0.80f) {
                    val isDistinctInset = preserveInsetSmallerThanRatio > 0f &&
                        candArea < existingArea * preserveInsetSmallerThanRatio
                    if (!isDistinctInset) {
                        suppressed = true
                        break
                    }
                }
            }
            if (!suppressed) {
                kept.add(candidate)
            }
        }
        return kept
    }

    /**
     * On irregular/borderless pages, models occasionally emit an outer page-frame box (>= 82% of page)
     * in addition to the actual panels inside it. Prune that redundant outer container when >= 2
     * substantial panels already lie inside it.
     */
    private fun pruneOuterPageBorderBoxes(boxes: List<DetectionBox>): List<DetectionBox> {
        if (boxes.size < 3) return boxes
        return boxes.filter { outer ->
            if (outer.rect.area < 0.82f) return@filter true
            val containedChildren = boxes.count { child ->
                if (child === outer || child.rect.area < 0.04f || child.rect.area > outer.rect.area * 0.72f) {
                    false
                } else {
                    val inter = intersectionArea(child.rect, outer.rect)
                    inter / child.rect.area > 0.80f
                }
            }
            containedChildren < 2
        }
    }

    private fun runHeuristicFallback(
        bitmap: Bitmap,
        direction: ReadingDirection
    ): List<NormalizedRect> {
        val origW = bitmap.width.coerceAtLeast(1)
        val origH = bitmap.height.coerceAtLeast(1)
        val maxDim = 720
        val scale = min(1f, maxDim.toFloat() / max(origW, origH).toFloat())
        val w = (origW * scale).roundToInt().coerceAtLeast(32)
        val h = (origH * scale).roundToInt().coerceAtLeast(32)

        val analysisBmp = if (w != origW || h != origH) {
            // filter = false preserves crisp 1-2px gutters between thick black panel borders
            Bitmap.createScaledBitmap(bitmap, w, h, false)
        } else {
            bitmap
        }
        val pixels = IntArray(w * h)
        analysisBmp.getPixels(pixels, 0, w, 0, 0, w, h)
        if (analysisBmp !== bitmap) analysisBmp.recycle()

        val luma = FloatArray(w * h)
        for (i in pixels.indices) {
            val c = pixels[i]
            val r = Color.red(c)
            val g = Color.green(c)
            val b = Color.blue(c)
            luma[i] = 0.299f * r + 0.587f * g + 0.114f * b
        }

        val gutter = estimateGutterColor(pixels, w, h)
        val mask = buildContentMask(pixels, luma, w, h, gutter)
        return detectPanelsRecursiveHeuristic(mask, luma, w, h, gutter.luma, direction)
            .ifEmpty { listOf(NormalizedRect(0f, 0f, 1f, 1f)) }
    }

    private fun estimateGutterColor(pixels: IntArray, w: Int, h: Int): GutterColor {
        val rs = ArrayList<Int>()
        val gs = ArrayList<Int>()
        val bs = ArrayList<Int>()
        val borderDepth = 5.coerceAtMost(min(w, h) / 4).coerceAtLeast(1)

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
        val isDarkGutter = gutter.luma < 90f
        val distThreshold = if (isDarkGutter) 24f else 28f
        val gradThreshold = if (isDarkGutter) 40f else 48f
        val raw = BooleanArray(w * h)
        val strongColor = BooleanArray(w * h)

        for (y in 0 until h) {
            for (x in 0 until w) {
                val idx = y * w + x
                val c = pixels[idx]
                val dist = (abs(Color.red(c) - gutter.r) +
                    abs(Color.green(c) - gutter.g) +
                    abs(Color.blue(c) - gutter.b)) / 3f
                val gx = if (x in 1 until w - 1) abs(luma[idx + 1] - luma[idx - 1]) else 0f
                val gy = if (y in 1 until h - 1) abs(luma[idx + w] - luma[idx - w]) else 0f
                raw[idx] = dist > distThreshold || (gx + gy) > gradThreshold
                strongColor[idx] = dist > (distThreshold + 14f)
            }
        }
        val cleaned = BooleanArray(w * h)
        for (y in 1 until h - 1) {
            val rowOff = y * w
            for (x in 1 until w - 1) {
                val idx = rowOff + x
                if (!raw[idx]) continue
                if (strongColor[idx]) {
                    cleaned[idx] = true
                    continue
                }
                val n = (if (raw[idx - 1]) 1 else 0) + (if (raw[idx + 1]) 1 else 0) +
                    (if (raw[idx - w]) 1 else 0) + (if (raw[idx + w]) 1 else 0)
                if (isDarkGutter) {
                    val diag = (if (raw[idx - w - 1]) 1 else 0) + (if (raw[idx - w + 1]) 1 else 0) +
                        (if (raw[idx + w - 1]) 1 else 0) + (if (raw[idx + w + 1]) 1 else 0)
                    cleaned[idx] = (n + diag) >= 2
                } else {
                    cleaned[idx] = n >= 1
                }
            }
        }
        return cleaned
    }

    private fun detectPanelsRecursiveHeuristic(
        mask: BooleanArray,
        luma: FloatArray,
        w: Int,
        h: Int,
        gutterLuma: Float,
        direction: ReadingDirection
    ): List<NormalizedRect> {
        val root = trimBox(mask, w, h, PixelBox(0, 0, w - 1, h - 1)) ?: return emptyList()
        val minPanelW = (w * 0.11f).roundToInt().coerceAtLeast(18)
        val minPanelH = (h * 0.08f).roundToInt().coerceAtLeast(18)
        val minGutter = max(3, min(w, h) / 150)

        fun collectLeaves(startBox: PixelBox): List<PixelBox> {
            val leaves = mutableListOf<PixelBox>()

            fun splitNode(box: PixelBox, depth: Int) {
                if (depth > 8 || box.width < minPanelW || box.height < minPanelH) {
                    if (box.width >= minPanelW / 2 && box.height >= minPanelH / 2) leaves.add(box)
                    return
                }
                val hBands = findGutterSplitRanges(mask, luma, w, box, true, minGutter, minPanelH, gutterLuma)
                val vBands = findGutterSplitRanges(mask, luma, w, box, false, minGutter, minPanelW, gutterLuma)

                val splitHorizontal = when {
                    hBands.size > 1 && vBands.size > 1 -> hBands.sumOf { it.second } >= (vBands.sumOf { it.second } * 0.7f).toInt()
                    hBands.size > 1 -> true
                    vBands.size > 1 -> false
                    else -> {
                        leaves.add(box)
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

            splitNode(startBox, 0)
            return leaves
        }

        var leafBoxes = collectLeaves(root)
        // If an enclosing solid dark outer frame prevented splitting at depth 0, peel the frame and re-try
        if (leafBoxes.size <= 1 && root.width > w * 0.72f && root.height > h * 0.72f) {
            val peeled = stripEnclosingDarkFrame(luma, w, root)
            if (peeled != null) {
                val peeledLeaves = collectLeaves(peeled)
                if (peeledLeaves.size >= 2) {
                    leafBoxes = peeledLeaves
                }
            }
        }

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

    private fun stripEnclosingDarkFrame(luma: FloatArray, imgW: Int, box: PixelBox): PixelBox? {
        val maxPeelX = (box.width * 0.045f).roundToInt().coerceIn(2, 24)
        val maxPeelY = (box.height * 0.045f).roundToInt().coerceIn(2, 24)

        fun isDarkRow(y: Int): Boolean {
            var dark = 0
            val off = y * imgW
            for (x in box.left..box.right) {
                if (luma[off + x] < 48f) dark++
            }
            return dark.toFloat() / box.width.toFloat() >= 0.88f
        }

        fun isDarkCol(x: Int): Boolean {
            var dark = 0
            for (y in box.top..box.bottom) {
                if (luma[y * imgW + x] < 48f) dark++
            }
            return dark.toFloat() / box.height.toFloat() >= 0.88f
        }

        var l = box.left
        var r = box.right
        var t = box.top
        var b = box.bottom

        var steps = 0
        while (t < b && steps < maxPeelY && isDarkRow(t)) { t++; steps++ }
        steps = 0
        while (b > t && steps < maxPeelY && isDarkRow(b)) { b--; steps++ }
        steps = 0
        while (l < r && steps < maxPeelX && isDarkCol(l)) { l++; steps++ }
        steps = 0
        while (r > l && steps < maxPeelX && isDarkCol(r)) { r--; steps++ }

        return if (l != box.left || r != box.right || t != box.top || b != box.bottom) {
            PixelBox(l, t, r, b)
        } else {
            null
        }
    }

    private fun findGutterSplitRanges(
        mask: BooleanArray,
        luma: FloatArray,
        imgW: Int,
        box: PixelBox,
        horizontal: Boolean,
        minGutterThickness: Int,
        minChildSpan: Int,
        gutterLuma: Float
    ): List<Pair<IntRange, Int>> {
        val spanStart = if (horizontal) box.top else box.left
        val spanEnd = if (horizontal) box.bottom else box.right
        val crossLen = if (horizontal) box.width else box.height
        val spanLen = spanEnd - spanStart + 1
        if (spanLen < minChildSpan * 2 + minGutterThickness || crossLen <= 0) return emptyList()

        // Slight inset (2%) ignores thin enclosing outer frame lines running along box edges
        val crossInset = (crossLen * 0.02f).roundToInt().coerceIn(0, 4)
        val crossStart = (if (horizontal) box.left else box.top) + crossInset
        val crossEnd = (if (horizontal) box.right else box.bottom) - crossInset
        val effCrossLen = (crossEnd - crossStart + 1).coerceAtLeast(1)

        val density = FloatArray(spanLen)
        val darkBar = BooleanArray(spanLen)
        val lineMeanLuma = FloatArray(spanLen)

        for (i in 0 until spanLen) {
            val pos = spanStart + i
            var count = 0
            var darkFlatCount = 0
            var lumaSum = 0f
            if (horizontal) {
                val rowOff = pos * imgW
                for (x in crossStart..crossEnd) {
                    val idx = rowOff + x
                    if (mask[idx]) count++
                    val lum = luma[idx]
                    lumaSum += lum
                    val gx = if (x > crossStart) abs(lum - luma[idx - 1]) else 0f
                    if (lum < 36f && gx < 18f) darkFlatCount++
                }
            } else {
                for (y in crossStart..crossEnd) {
                    val idx = y * imgW + pos
                    if (mask[idx]) count++
                    val lum = luma[idx]
                    lumaSum += lum
                    val gy = if (y > crossStart) abs(lum - luma[idx - imgW]) else 0f
                    if (lum < 36f && gy < 18f) darkFlatCount++
                }
            }
            density[i] = count.toFloat() / effCrossLen.toFloat()
            darkBar[i] = (darkFlatCount.toFloat() / effCrossLen.toFloat()) >= 0.94f
            lineMeanLuma[i] = lumaSum / effCrossLen.toFloat()
        }

        val maxMaskDensity = if (gutterLuma < 90f) 0.068f else 0.058f
        val gutterRuns = mutableListOf<IntRange>()
        var runStart = -1
        for (i in density.indices) {
            if (density[i] <= maxMaskDensity) {
                if (runStart == -1) runStart = i
            } else if (runStart != -1) {
                val len = i - runStart
                if (len >= minGutterThickness && runStart > 0 && i < density.size) {
                    gutterRuns.add((spanStart + runStart) until (spanStart + i))
                }
                runStart = -1
            }
        }

        // If no standard gutter found on a light page, check for solid dark separating bars between lighter panels
        if (gutterRuns.isEmpty() && gutterLuma > 150f) {
            val maxDarkBarLen = (spanLen * 0.075f).roundToInt().coerceAtLeast(minGutterThickness + 2)
            var darkRunStart = -1
            for (i in darkBar.indices) {
                if (darkBar[i]) {
                    if (darkRunStart == -1) darkRunStart = i
                } else if (darkRunStart != -1) {
                    val len = i - darkRunStart
                    if (len in minGutterThickness..maxDarkBarLen && darkRunStart > 3 && i + 3 < darkBar.size) {
                        val beforeBright = ((darkRunStart - 4).coerceAtLeast(0) until darkRunStart)
                            .map { lineMeanLuma[it] }.average() > 68.0
                        val afterBright = (i until (i + 4).coerceAtMost(lineMeanLuma.size))
                            .map { lineMeanLuma[it] }.average() > 68.0
                        if (beforeBright && afterBright) {
                            gutterRuns.add((spanStart + darkRunStart) until (spanStart + i))
                        }
                    }
                    darkRunStart = -1
                }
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

    companion object {
        private const val PANEL_MODEL_ASSET_NAME = "manga_panel_detector_int8.tflite"
        private const val YOLO_INPUT_SIZE = 640
        private const val YOLO_MAX_DETECTIONS = 300
        private const val CLASS_PANEL = 0
        private const val PANEL_CONF_THRESHOLD = 0.26f
        private const val PANEL_RESCUE_CONF_THRESHOLD = 0.18f

        private val IDENTITY_LUT = FloatArray(256) { i -> i / 255.0f }
        private val INVERT_LUT = FloatArray(256) { i -> (255 - i) / 255.0f }
        private val SHADOW_LIFT_LUT = FloatArray(256) { i -> (i / 255.0f).pow(0.60f) }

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
         * Handles standard grids, horizontal strips, tall sidebar + stacked-panel layouts,
         * and slanted/diagonal irregular panels with small bounding-box overlap.
         */
        fun sortNormalizedRectsHierarchical(
            rects: List<NormalizedRect>,
            direction: ReadingDirection,
            depth: Int = 0
        ): List<NormalizedRect> {
            if (rects.size <= 1) return rects
            if (depth > 8) return sortNormalizedRects(rects, direction)

            // 1. Strict XY-Cut (0.025f) preserves clean grids and sidebar layouts
            trySplitAndSort(rects, direction, depth, tolerance = 0.025f, maxGroupOverlap = 1f)?.let {
                return it
            }

            // 2. Relaxed XY-Cut (0.075f) for slanted/diagonal irregular panels whose corners slightly cross
            trySplitAndSort(rects, direction, depth, tolerance = 0.075f, maxGroupOverlap = 0.14f)?.let {
                return it
            }

            // 3. Fallback row-clustering for heavily staggered/inset layouts
            return sortNormalizedRects(rects, direction)
        }

        private fun trySplitAndSort(
            rects: List<NormalizedRect>,
            direction: ReadingDirection,
            depth: Int,
            tolerance: Float,
            maxGroupOverlap: Float
        ): List<NormalizedRect>? {
            val sortedByTop = rects.sortedBy { it.top }
            var runningMaxBottom = sortedByTop[0].bottom
            for (i in 1 until sortedByTop.size) {
                val candidate = sortedByTop[i]
                if (candidate.top >= runningMaxBottom - tolerance) {
                    val topGroup = sortedByTop.subList(0, i)
                    val bottomGroup = sortedByTop.subList(i, sortedByTop.size)
                    if (groupsHaveLowOverlap(topGroup, bottomGroup, maxGroupOverlap)) {
                        return sortNormalizedRectsHierarchical(topGroup, direction, depth + 1) +
                            sortNormalizedRectsHierarchical(bottomGroup, direction, depth + 1)
                    }
                }
                runningMaxBottom = max(runningMaxBottom, candidate.bottom)
            }

            val sortedByLeft = rects.sortedBy { it.left }
            var runningMaxRight = sortedByLeft[0].right
            for (i in 1 until sortedByLeft.size) {
                val candidate = sortedByLeft[i]
                if (candidate.left >= runningMaxRight - tolerance) {
                    val leftGroup = sortedByLeft.subList(0, i)
                    val rightGroup = sortedByLeft.subList(i, sortedByLeft.size)
                    if (groupsHaveLowOverlap(leftGroup, rightGroup, maxGroupOverlap)) {
                        return if (direction == ReadingDirection.RIGHT_TO_LEFT) {
                            sortNormalizedRectsHierarchical(rightGroup, direction, depth + 1) +
                                sortNormalizedRectsHierarchical(leftGroup, direction, depth + 1)
                        } else {
                            sortNormalizedRectsHierarchical(leftGroup, direction, depth + 1) +
                                sortNormalizedRectsHierarchical(rightGroup, direction, depth + 1)
                        }
                    }
                }
                runningMaxRight = max(runningMaxRight, candidate.right)
            }
            return null
        }

        private fun groupsHaveLowOverlap(
            a: List<NormalizedRect>,
            b: List<NormalizedRect>,
            maxOverlapRatio: Float
        ): Boolean {
            if (maxOverlapRatio >= 1f) return true
            for (ra in a) {
                for (rb in b) {
                    val inter = intersectionArea(ra, rb)
                    val minArea = min(ra.area, rb.area)
                    if (minArea > 0f && inter / minArea > maxOverlapRatio) {
                        return false
                    }
                }
            }
            return true
        }

        fun sortNormalizedRects(
            rects: List<NormalizedRect>,
            direction: ReadingDirection
        ): List<NormalizedRect> {
            if (rects.size <= 1) return rects
            val byTop = rects.sortedBy { it.centerY }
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
            return rows.sortedBy { row -> row.map { it.centerY }.average() }
                .flatMap { row ->
                    when (direction) {
                        ReadingDirection.RIGHT_TO_LEFT -> row.sortedByDescending { it.centerX }
                        ReadingDirection.LEFT_TO_RIGHT -> row.sortedBy { it.centerX }
                    }
                }
        }

        /**
         * Orders detected speech bubbles respecting the explicit [panels] reading sequence
         * (so editing/reordering panels via Panel Editor immediately updates bubble order),
         * then sorts bubbles inside each panel using [direction], producing:
         * `Full Page Overview -> Bubble 1..N -> Full Page Overview`.
         */
        fun buildBubbleStepsForPanels(
            panels: List<DetectedPanel>,
            rawBubbles: List<NormalizedRect>,
            direction: ReadingDirection,
            preserveOrder: Boolean = false
        ): Pair<List<DetectedBubble>, List<PanelFocusStep>> {
            val fullPage = NormalizedRect(0f, 0f, 1f, 1f)
            val cleaned = rawBubbles
                .map { it.clamped() }
                .filter { it.width >= 0.02f && it.height >= 0.015f }

            if (cleaned.isEmpty()) {
                return emptyList<DetectedBubble>() to listOf(
                    PanelFocusStep(
                        stepIndex = 0,
                        panelIndex = null,
                        bounds = fullPage,
                        isFullPageOverview = true
                    )
                )
            }

            val orderedBubbles = ArrayList<DetectedBubble>(cleaned.size)
            if (preserveOrder) {
                cleaned.forEachIndexed { idx, rect ->
                    orderedBubbles.add(DetectedBubble(index = idx, bounds = rect, panelIndex = null))
                }
            } else if (panels.isEmpty()) {
                val sortedAll = sortNormalizedRects(cleaned, direction)
                sortedAll.forEachIndexed { idx, rect ->
                    orderedBubbles.add(DetectedBubble(index = idx, bounds = rect, panelIndex = null))
                }
            } else {
                val perPanel = Array(panels.size) { mutableListOf<NormalizedRect>() }
                val unassigned = mutableListOf<NormalizedRect>()

                for (bubble in cleaned) {
                    var bestPanelPos = -1
                    var bestScore = 0f
                    panels.forEachIndexed { pos, panel ->
                        val inter = intersectionArea(bubble, panel.bounds)
                        val frac = inter / bubble.area.coerceAtLeast(1e-5f)
                        val centerInside = panel.bounds.contains(bubble.centerX, bubble.centerY)
                        val score = frac + if (centerInside) 0.35f else 0f
                        if (score > bestScore && (frac >= 0.18f || centerInside)) {
                            bestScore = score
                            bestPanelPos = pos
                        }
                    }
                    if (bestPanelPos >= 0) {
                        perPanel[bestPanelPos].add(bubble)
                    } else {
                        unassigned.add(bubble)
                    }
                }

                panels.forEachIndexed { pos, panel ->
                    val insideSorted = sortNormalizedRects(perPanel[pos], direction)
                    insideSorted.forEach { rect ->
                        orderedBubbles.add(
                            DetectedBubble(
                                index = orderedBubbles.size,
                                bounds = rect,
                                panelIndex = panel.index
                            )
                        )
                    }
                }
                if (unassigned.isNotEmpty()) {
                    sortNormalizedRects(unassigned, direction).forEach { rect ->
                        orderedBubbles.add(
                            DetectedBubble(
                                index = orderedBubbles.size,
                                bounds = rect,
                                panelIndex = null
                            )
                        )
                    }
                }
            }

            val steps = ArrayList<PanelFocusStep>(orderedBubbles.size + 2)
            steps.add(
                PanelFocusStep(
                    stepIndex = 0,
                    panelIndex = null,
                    bounds = fullPage,
                    isFullPageOverview = true
                )
            )
            orderedBubbles.forEachIndexed { idx, bubble ->
                steps.add(
                    PanelFocusStep(
                        stepIndex = idx + 1,
                        panelIndex = bubble.index,
                        bounds = bubble.bounds,
                        isFullPageOverview = false
                    )
                )
            }
            steps.add(
                PanelFocusStep(
                    stepIndex = orderedBubbles.size + 1,
                    panelIndex = null,
                    bounds = fullPage,
                    isFullPageOverview = true
                )
            )
            return orderedBubbles to steps
        }
    }
}
