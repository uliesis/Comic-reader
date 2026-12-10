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
import org.tensorflow.lite.DataType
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

    private val bubbleInterpreterMutex = Mutex()
    private var bubbleInterpreter: Interpreter? = null
    private var bubbleInterpreterInitAttempted = false

    private data class DetectionBox(
        val rect: NormalizedRect,
        val confidence: Float,
        val classId: Int
    )

    private data class BubbleCropSlot(
        val panelIndex: Int?, // null = full-page pass
        val sourceBounds: NormalizedRect,
        val realW: Float,
        val realH: Float,
        val padX: Float,
        val padY: Float
    )

    suspend fun analyzePage(
        bitmap: Bitmap,
        pageIndex: Int,
        comicType: ComicType,
        customPanels: List<NormalizedRect>? = null,
        forceAutoDetect: Boolean = false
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

        val panelRects: List<NormalizedRect>
        val backupTextRects: List<NormalizedRect>
        var usedHeuristicBubblesOnly = false

        if (usingCustomPanels) {
            panelRects = validCustomPanels
            backupTextRects = emptyList()
        } else {
            // 1. Detect panels first using YOLO26n TFLite (with dark-frame / inverted rescue passes if needed)
            val yoloPanelResult = runYoloPanelInference(bitmap)

            if (yoloPanelResult != null && yoloPanelResult.first.isNotEmpty()) {
                val yoloPanels = yoloPanelResult.first
                val yoloCoverage = estimateUnionCoverage(yoloPanels)
                val resolvedPanels = if (yoloPanels.size <= 1 || yoloCoverage < 0.46f) {
                    // Dark-framed or heavily stylized pages can cause YOLO to emit 0-1 panels; consult dark-aware heuristic
                    val heuristic = runHeuristicFallback(bitmap, direction)
                    val heuristicPanels = heuristic.first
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
                panelRects = sortNormalizedRectsHierarchical(resolvedPanels, direction)
                    .map { it.padded(0.008f, 0.008f) }
                backupTextRects = yoloPanelResult.second
            } else {
                // Heuristic fallback (used if TFLite native runtime is unavailable, e.g. JVM unit tests)
                val fallback = runHeuristicFallback(bitmap, direction)
                panelRects = fallback.first
                backupTextRects = fallback.second
                usedHeuristicBubblesOnly = true
            }
        }

        val finalPanels = if (panelRects.isEmpty()) {
            listOf(NormalizedRect(0f, 0f, 1f, 1f))
        } else {
            panelRects
        }

        // 2. Detect speech bubbles inside each detected panel using YOLOv4-tiny (yolo_seeneva.tflite)
        val yolov4BubblesByPanel = runYolov4TinyBubbleInferencePerPanel(bitmap, finalPanels)
        val backupBubblesByPanel = assignBubblesToPanels(finalPanels, backupTextRects)

        val detectedPanels = finalPanels.mapIndexed { panelIdx, panelBounds ->
            val primaryBubbles = yolov4BubblesByPanel?.get(panelIdx).orEmpty()
            // Strictly distinguish actual speech balloons (YOLOv4 class 0, or enclosed white bubbles in JVM heuristic fallback)
            // from general YOLO26n CLASS_TEXT (SFX, narration captions, titles) and synthetic fallback zones.
            val hasConfirmedSpeechBalloons = primaryBubbles.isNotEmpty() ||
                (usedHeuristicBubblesOnly && yolov4BubblesByPanel == null)
            val rawBubbles = primaryBubbles.ifEmpty {
                backupBubblesByPanel[panelIdx].orEmpty()
            }
            val bubbles = if (rawBubbles.isNotEmpty()) {
                sortNormalizedRectsHierarchical(rawBubbles, direction).mapIndexed { bIdx, bRect ->
                    DetectedBubble(
                        index = bIdx,
                        panelIndex = panelIdx,
                        bounds = bRect.padded(0.012f, 0.012f),
                        isFallbackZone = false,
                        isSpeechBalloon = hasConfirmedSpeechBalloons
                    )
                }
            } else {
                buildFallbackZones(panelBounds, direction).mapIndexed { bIdx, bRect ->
                    DetectedBubble(
                        index = bIdx,
                        panelIndex = panelIdx,
                        bounds = bRect,
                        isFallbackZone = true,
                        isSpeechBalloon = false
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
        val panelSteps = buildPanelSteps(detectedPanels, hasCustomPanels = usingCustomPanels)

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

    private suspend fun runYoloPanelInference(bitmap: Bitmap): Pair<List<NormalizedRect>, List<NormalizedRect>>? {
        val ctx = appContext ?: return null
        return panelInterpreterMutex.withLock {
            val interp = getOrCreatePanelInterpreter(ctx) ?: return@withLock null
            try {
                val lighting = inspectPageLighting(bitmap)
                val primary = runSingleYoloPass(interp, bitmap, invertColors = false, shadowLift = false)
                val primaryPanels = primary.first
                val primaryCoverage = estimateUnionCoverage(primaryPanels.map { it.rect })

                val candidates = mutableListOf(primary)

                // Dark margins/gutters: invert colors so black gutters become white (matching training distribution)
                val needsRescue = primaryPanels.size <= 1 ||
                    primaryCoverage < 0.56f ||
                    (lighting.isDarkPage && primaryPanels.size <= 2)

                if (needsRescue && lighting.isDarkPage) {
                    candidates.add(runSingleYoloPass(interp, bitmap, invertColors = true, shadowLift = false))
                }

                val bestAfterInvert = candidates.maxByOrNull { scoreDetectionBoxes(it.first) } ?: primary
                val bestInvertCoverage = estimateUnionCoverage(bestAfterInvert.first.map { it.rect })

                // Thick dark frames / dark panel interiors: shadow-lift pass if panels are still sparse
                if (bestAfterInvert.first.size <= 1 || bestInvertCoverage < 0.48f) {
                    candidates.add(runSingleYoloPass(interp, bitmap, invertColors = false, shadowLift = true))
                }

                val winner = candidates.maxByOrNull { scoreDetectionBoxes(it.first) } ?: primary
                val mergedPanels = winner.first.toMutableList()
                val winnerCoverage = estimateUnionCoverage(mergedPanels.map { it.rect })

                // Rescue any missing strong panels found by another pass in uncovered page regions
                if (winnerCoverage < 0.74f && candidates.size > 1) {
                    for (other in candidates) {
                        if (other === winner) continue
                        for (box in other.first) {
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
                val bestTexts = if (winner.second.size >= primary.second.size) winner.second else primary.second
                Pair(finalPanels.map { it.rect }, bestTexts.map { it.rect })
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
    ): Pair<List<DetectionBox>, List<DetectionBox>> {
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
        val rawTexts = mutableListOf<DetectionBox>()

        for (det in detections) {
            val conf = det[4]
            val cls = det[5].roundToInt()
            if (cls == CLASS_PANEL && conf < PANEL_RESCUE_CONF_THRESHOLD) continue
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
                if (rect.width >= 0.05f && rect.height >= 0.035f && rect.area >= 0.012f) {
                    val box = DetectionBox(rect, conf, cls)
                    if (conf >= PANEL_CONF_THRESHOLD) {
                        primaryPanels.add(box)
                    } else if (rect.area >= 0.03f) {
                        rescuePanels.add(box)
                    }
                }
            } else {
                if (rect.width >= 0.018f && rect.height >= 0.015f) {
                    rawTexts.add(DetectionBox(rect, conf, cls))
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

        val nmsPanels = pruneOuterPageBorderBoxes(
            applyNmsAndContainmentFilter(
                boxes = combinedPanels,
                iouThreshold = 0.45f,
                preserveInsetSmallerThanRatio = 0.55f
            )
        )
        val nmsTexts = applyNmsAndContainmentFilter(rawTexts, iouThreshold = 0.45f)
        return Pair(nmsPanels, nmsTexts)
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

    /**
     * Runs YOLOv4-tiny Darknet TFLite model (yolo_seeneva.tflite) on the full page AND
     * individually on each detected panel crop to locate speech balloons reliably at all scales.
     */
    private suspend fun runYolov4TinyBubbleInferencePerPanel(
        bitmap: Bitmap,
        panels: List<NormalizedRect>
    ): Map<Int, List<NormalizedRect>>? {
        val ctx = appContext ?: return null
        if (panels.isEmpty()) return emptyMap()
        return bubbleInterpreterMutex.withLock {
            val interp = getOrCreateBubbleInterpreter(ctx) ?: return@withLock null
            var tileBmp: Bitmap? = null
            try {
                val inTensor = interp.getInputTensor(0)
                val inShape = inTensor.shape()
                val batchSize = inShape.getOrElse(0) { 1 }.coerceAtLeast(1)
                val inputH = inShape.getOrElse(1) { YOLOV4_DEFAULT_HEIGHT }.coerceAtLeast(1)
                val inputW = inShape.getOrElse(2) { YOLOV4_DEFAULT_WIDTH }.coerceAtLeast(1)

                // yolo_seeneva.tflite has dynamic output shapes (`[]`) on boxes/classes prior to the first run
                // because of NonMaxSuppressionV5 + PACK; match outputs by shape/name/DataType without requiring
                // static pre-run dimensions >= 3.
                var boxesIdx = -1
                var classesIdx = -1
                var validIdx = -1
                val outCount = interp.outputTensorCount
                for (i in 0 until outCount) {
                    val tensor = interp.getOutputTensor(i)
                    val shape = tensor.shape()
                    val dtype = tensor.dataType()
                    val name = tensor.name()
                    val elems = if (shape.isNotEmpty()) shape.fold(1) { acc, d -> acc * d } else 0
                    when {
                        validIdx < 0 && ((shape.size == 1 && shape[0] == batchSize) ||
                            (shape.isNotEmpty() && elems == batchSize) ||
                            name == "Identity_2") -> {
                            validIdx = i
                        }
                        boxesIdx < 0 && dtype == DataType.FLOAT32 &&
                            ((shape.size >= 3 && shape.last() == 5) || shape.isEmpty() || name == "Identity") -> {
                            boxesIdx = i
                        }
                        classesIdx < 0 -> {
                            classesIdx = i
                        }
                    }
                }
                if (boxesIdx < 0 || classesIdx < 0 || validIdx < 0) {
                    return@withLock null
                }

                val boxesType = interp.getOutputTensor(boxesIdx).dataType()
                val classesType = interp.getOutputTensor(classesIdx).dataType()
                val validType = interp.getOutputTensor(validIdx).dataType()

                val inputBuffer = ByteBuffer.allocateDirect(batchSize * inputH * inputW * 3 * 4)
                    .order(ByteOrder.nativeOrder())
                val validBufSize = max(interp.getOutputTensor(validIdx).numBytes(), batchSize * 4)
                val validBuf = ByteBuffer.allocateDirect(validBufSize).order(ByteOrder.nativeOrder())

                val bmpW = bitmap.width.coerceAtLeast(1)
                val bmpH = bitmap.height.coerceAtLeast(1)
                tileBmp = Bitmap.createBitmap(inputW, inputH, Bitmap.Config.ARGB_8888)
                val canvas = Canvas(tileBmp)
                val paint = Paint(Paint.FILTER_BITMAP_FLAG)
                val pixels = IntArray(inputW * inputH)

                // Slot 0 = Full page (matches yolo_seeneva.tflite's 480x736 full-page training aspect/scale),
                // followed by per-panel crops for extra sensitivity on tiny bubbles in dense grids.
                val jobs = ArrayList<Pair<Int?, NormalizedRect>>(panels.size + 1)
                jobs.add(null to NormalizedRect(0f, 0f, 1f, 1f))
                if (!(panels.size == 1 && panels[0].area >= 0.88f)) {
                    panels.forEachIndexed { idx, bounds ->
                        jobs.add(idx to bounds)
                    }
                }

                val fullPageCandidates = mutableListOf<DetectionBox>()
                val panelCropCandidates = mutableMapOf<Int, MutableList<DetectionBox>>()

                var startIdx = 0
                while (startIdx < jobs.size) {
                    inputBuffer.clear()
                    val slots = mutableListOf<BubbleCropSlot>()

                    for (slot in 0 until batchSize) {
                        val jobIdx = startIdx + slot
                        if (jobIdx < jobs.size) {
                            val (panelIdx, sourceBounds) = jobs[jobIdx]
                            val srcL = (sourceBounds.left * bmpW).roundToInt().coerceIn(0, bmpW - 1)
                            val srcT = (sourceBounds.top * bmpH).roundToInt().coerceIn(0, bmpH - 1)
                            val srcR = (sourceBounds.right * bmpW).roundToInt().coerceIn(srcL + 1, bmpW)
                            val srcB = (sourceBounds.bottom * bmpH).roundToInt().coerceIn(srcT + 1, bmpH)
                            val cropW = (srcR - srcL).coerceAtLeast(1)
                            val cropH = (srcB - srcT).coerceAtLeast(1)

                            val scale = min(
                                inputW.toFloat() / cropW.toFloat(),
                                inputH.toFloat() / cropH.toFloat()
                            )
                            val realW = (cropW * scale).coerceIn(1f, inputW.toFloat())
                            val realH = (cropH * scale).coerceIn(1f, inputH.toFloat())
                            val padX = (inputW - realW) * 0.5f
                            val padY = (inputH - realH) * 0.5f

                            canvas.drawColor(Color.BLACK)
                            canvas.drawBitmap(
                                bitmap,
                                android.graphics.Rect(srcL, srcT, srcR, srcB),
                                RectF(padX, padY, padX + realW, padY + realH),
                                paint
                            )
                            tileBmp.getPixels(pixels, 0, inputW, 0, 0, inputW, inputH)
                            for (c in pixels) {
                                inputBuffer.putFloat(((c shr 16) and 0xFF) / 255.0f)
                                inputBuffer.putFloat(((c shr 8) and 0xFF) / 255.0f)
                                inputBuffer.putFloat((c and 0xFF) / 255.0f)
                            }
                            slots.add(BubbleCropSlot(panelIdx, sourceBounds, realW, realH, padX, padY))
                        } else {
                            // Zero-pad remaining batch slots when batchSize > 1
                            val zeroFloats = inputW * inputH * 3
                            for (z in 0 until zeroFloats) {
                                inputBuffer.putFloat(0f)
                            }
                        }
                    }

                    inputBuffer.rewind()
                    validBuf.clear()

                    // Only ask LiteRT to copy the static-shaped valid-count tensor during run();
                    // read dynamic-shaped boxes and classes directly from native tensor buffers afterward.
                    val outputsMap = hashMapOf<Int, Any>(validIdx to validBuf)
                    interp.runForMultipleInputsOutputs(arrayOf(inputBuffer), outputsMap)
                    validBuf.rewind()

                    val boxesTensor = interp.getOutputTensor(boxesIdx)
                    val classesTensor = interp.getOutputTensor(classesIdx)
                    val boxesBytes = boxesTensor.numBytes()
                    val classesBytes = classesTensor.numBytes()
                    val boxesPerSlot = if (boxesBytes > 0) boxesBytes / (batchSize * 5 * 4) else 0
                    val classesPerSlot = if (classesBytes > 0) classesBytes / (batchSize * 4) else 0
                    val maxPerSlot = min(boxesPerSlot, classesPerSlot).coerceAtLeast(0)
                    val boxesBuf = if (maxPerSlot > 0) boxesTensor.asReadOnlyBuffer() else null
                    val classesBuf = if (maxPerSlot > 0) classesTensor.asReadOnlyBuffer() else null

                    if (boxesBuf != null && classesBuf != null && maxPerSlot > 0) {
                        for ((slotIdx, slotInfo) in slots.withIndex()) {
                            val validCount = readIntAt(validBuf, validType, slotIdx).coerceIn(0, maxPerSlot)
                            for (b in 0 until validCount) {
                                val classFlatIdx = slotIdx * classesPerSlot + b
                                val classId = readIntAt(classesBuf, classesType, classFlatIdx)
                                if (classId != YOLOV4_CLASS_SPEECH_BALLOON) continue

                                val boxOffset = (slotIdx * boxesPerSlot + b) * 5
                                val yMin = readFloatAt(boxesBuf, boxesType, boxOffset + 0)
                                val xMin = readFloatAt(boxesBuf, boxesType, boxOffset + 1)
                                val yMax = readFloatAt(boxesBuf, boxesType, boxOffset + 2)
                                val xMax = readFloatAt(boxesBuf, boxesType, boxOffset + 3)
                                val conf = readFloatAt(boxesBuf, boxesType, boxOffset + 4)

                                if (conf < YOLOV4_BUBBLE_CONF_THRESHOLD) continue

                                val lx1 = ((xMin * inputW.toFloat() - slotInfo.padX) / slotInfo.realW).coerceIn(0f, 1f)
                                val ly1 = ((yMin * inputH.toFloat() - slotInfo.padY) / slotInfo.realH).coerceIn(0f, 1f)
                                val lx2 = ((xMax * inputW.toFloat() - slotInfo.padX) / slotInfo.realW).coerceIn(lx1, 1f)
                                val ly2 = ((yMax * inputH.toFloat() - slotInfo.padY) / slotInfo.realH).coerceIn(ly1, 1f)

                                val sb = slotInfo.sourceBounds
                                val pageRect = NormalizedRect(
                                    left = sb.left + lx1 * sb.width,
                                    top = sb.top + ly1 * sb.height,
                                    right = sb.left + lx2 * sb.width,
                                    bottom = sb.top + ly2 * sb.height
                                ).clamped()

                                val areaLimit = if (slotInfo.panelIndex == null) 0.45f else sb.area * 0.85f
                                if (pageRect.width >= 0.015f &&
                                    pageRect.height >= 0.012f &&
                                    pageRect.area <= areaLimit
                                ) {
                                    val det = DetectionBox(pageRect, conf, classId)
                                    if (slotInfo.panelIndex == null) {
                                        fullPageCandidates.add(det)
                                    } else {
                                        panelCropCandidates.getOrPut(slotInfo.panelIndex) { mutableListOf() }.add(det)
                                    }
                                }
                            }
                        }
                    }

                    startIdx += batchSize
                }

                // Assign full-page speech balloons to their panels and merge with per-panel crop detections
                val filteredFullPage = applyNmsAndContainmentFilter(fullPageCandidates, iouThreshold = 0.45f)
                val resultByPanel = mutableMapOf<Int, List<NormalizedRect>>()
                for (det in filteredFullPage) {
                    val cx = det.rect.centerX
                    val cy = det.rect.centerY
                    var targetIdx = panels.indexOfFirst { it.padded(0.02f, 0.02f).contains(cx, cy) }
                    if (targetIdx < 0) {
                        var bestRatio = 0.30f
                        panels.forEachIndexed { idx, p ->
                            val inter = intersectionArea(det.rect, p)
                            val ratio = if (det.rect.area > 0f) inter / det.rect.area else 0f
                            if (ratio > bestRatio) {
                                bestRatio = ratio
                                targetIdx = idx
                            }
                        }
                    }
                    if (targetIdx >= 0) {
                        panelCropCandidates.getOrPut(targetIdx) { mutableListOf() }.add(det)
                    }
                }

                for (pIdx in panels.indices) {
                    val combined = panelCropCandidates[pIdx].orEmpty()
                    resultByPanel[pIdx] = if (combined.isNotEmpty()) {
                        applyNmsAndContainmentFilter(combined, iouThreshold = 0.45f).map { it.rect }
                    } else {
                        emptyList()
                    }
                }
                resultByPanel
            } catch (_: Throwable) {
                null
            } finally {
                tileBmp?.recycle()
            }
        }
    }

    private fun readIntAt(buf: ByteBuffer, dataType: DataType, index: Int): Int {
        val byteIndex = index * 4
        if (byteIndex + 4 > buf.capacity()) return 0
        return when (dataType) {
            DataType.FLOAT32 -> buf.getFloat(byteIndex).roundToInt()
            else -> buf.getInt(byteIndex)
        }
    }

    private fun readFloatAt(buf: ByteBuffer, dataType: DataType, index: Int): Float {
        val byteIndex = index * 4
        if (byteIndex + 4 > buf.capacity()) return 0f
        return when (dataType) {
            DataType.INT32 -> buf.getInt(byteIndex).toFloat()
            else -> buf.getFloat(byteIndex)
        }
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

    private fun getOrCreateBubbleInterpreter(context: Context): Interpreter? {
        if (bubbleInterpreter != null) return bubbleInterpreter
        if (bubbleInterpreterInitAttempted) return null
        bubbleInterpreterInitAttempted = true
        return try {
            val modelBuffer = loadModelFile(context, BUBBLE_MODEL_ASSET_NAME)
            val options = Interpreter.Options().apply {
                setNumThreads(4)
            }
            Interpreter(modelBuffer, options).also { bubbleInterpreter = it }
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
                // Pick panel with largest positive intersection area
                var bestScore = 0f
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
        val panels = detectPanelsRecursiveHeuristic(mask, luma, w, h, gutter.luma, direction)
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
        private const val PANEL_MODEL_ASSET_NAME = "manga_panel_detector_int8.tflite"
        private const val BUBBLE_MODEL_ASSET_NAME = "yolo_seeneva.tflite"
        private const val YOLO_INPUT_SIZE = 640
        private const val YOLO_MAX_DETECTIONS = 300
        private const val CLASS_PANEL = 0
        private const val CLASS_TEXT = 1
        private const val PANEL_CONF_THRESHOLD = 0.26f
        private const val PANEL_RESCUE_CONF_THRESHOLD = 0.18f
        private const val TEXT_CONF_THRESHOLD = 0.24f

        private val IDENTITY_LUT = FloatArray(256) { i -> i / 255.0f }
        private val INVERT_LUT = FloatArray(256) { i -> (255 - i) / 255.0f }
        private val SHADOW_LIFT_LUT = FloatArray(256) { i -> (i / 255.0f).pow(0.60f) }

        private const val YOLOV4_DEFAULT_WIDTH = 480
        private const val YOLOV4_DEFAULT_HEIGHT = 736
        private const val YOLOV4_CLASS_SPEECH_BALLOON = 0
        private const val YOLOV4_BUBBLE_CONF_THRESHOLD = 0.30f
        const val SMALL_BUBBLE_SCREEN_WIDTH_RATIO = 0.38f

        /**
         * Expands base Panel-by-Panel steps with zoomed sub-steps for speech bubbles
         * whose rendered width on screen is small relative to the screen width.
         * Strictly targets confirmed speech balloons ([DetectedBubble.isSpeechBalloon])
         * and ignores general text detections and fallback zones.
         */
        fun buildEffectivePanelSteps(
            analysis: PageAnalysisResult,
            autoZoomSmallBubbles: Boolean,
            autoRotateWidePanels: Boolean,
            viewportWidthPx: Float,
            viewportHeightPx: Float
        ): List<PanelFocusStep> {
            val baseSteps = analysis.panelSteps
            if (!autoZoomSmallBubbles || viewportWidthPx <= 1f || viewportHeightPx <= 1f) {
                return baseSteps
            }

            val bmpW = analysis.imageWidth.toFloat().coerceAtLeast(1f)
            val bmpH = analysis.imageHeight.toFloat().coerceAtLeast(1f)
            val baseScale = min(viewportWidthPx / bmpW, viewportHeightPx / bmpH)
            val fittedW = bmpW * baseScale
            val fittedH = bmpH * baseScale

            val panelsByIndex = analysis.panels.associateBy { it.index }

            fun findQualifyingSmallBubbles(
                panel: DetectedPanel,
                panelZoom: Float,
                shouldRotate: Boolean
            ): List<DetectedBubble> {
                val readingScreenW = if (shouldRotate) viewportHeightPx else viewportWidthPx
                val readingScreenH = if (shouldRotate) viewportWidthPx else viewportHeightPx
                return panel.bubbles.filter { bubble ->
                    if (!bubble.isSpeechBalloon || bubble.isFallbackZone) return@filter false
                    val bNormW = bubble.bounds.width
                    val bNormH = bubble.bounds.height
                    if (bNormW <= 0.005f || bNormH <= 0.005f) return@filter false

                    val bubbleBaseW = bNormW * fittedW
                    val bubbleBaseH = bNormH * fittedH
                    val renderedWidthPx = bubbleBaseW * panelZoom
                    val widthRatio = renderedWidthPx / readingScreenW.coerceAtLeast(1f)
                    if (widthRatio >= SMALL_BUBBLE_SCREEN_WIDTH_RATIO) return@filter false

                    val targetBubbleZoom = min(
                        (readingScreenW * 0.84f) / bubbleBaseW.coerceAtLeast(24f),
                        (readingScreenH * 0.72f) / bubbleBaseH.coerceAtLeast(24f)
                    ).coerceIn(panelZoom, 7.5f)
                    targetBubbleZoom > panelZoom * 1.15f
                }
            }

            // Single splash panel case where baseSteps is just [FullPageOverview]
            if (baseSteps.size == 1 && baseSteps[0].isFullPageOverview && analysis.panels.size == 1) {
                val splashPanel = analysis.panels[0]
                val smallBubbles = findQualifyingSmallBubbles(
                    panel = splashPanel,
                    panelZoom = 1f,
                    shouldRotate = false
                )
                if (smallBubbles.isEmpty()) return baseSteps
                val expanded = ArrayList<PanelFocusStep>(smallBubbles.size + 2)
                expanded.add(baseSteps[0].copy(stepIndex = 0))
                smallBubbles.forEachIndexed { bIdx, bubble ->
                    expanded.add(
                        PanelFocusStep(
                            stepIndex = expanded.size,
                            panelIndex = splashPanel.index,
                            bounds = splashPanel.bounds,
                            isFullPageOverview = false,
                            bubbleBounds = bubble.bounds,
                            bubbleNumberInPanel = bIdx + 1
                        )
                    )
                }
                expanded.add(baseSteps[0].copy(stepIndex = expanded.size))
                return expanded
            }

            val expanded = ArrayList<PanelFocusStep>(baseSteps.size * 2)
            for (step in baseSteps) {
                expanded.add(step.copy(stepIndex = expanded.size))
                if (step.isFullPageOverview) continue
                val panelIndex = step.panelIndex ?: continue
                val panel = panelsByIndex[panelIndex] ?: continue

                val panelW = (panel.bounds.width * fittedW).coerceAtLeast(40f)
                val panelH = (panel.bounds.height * fittedH).coerceAtLeast(40f)
                val uprightZoom = min((viewportWidthPx * 0.92f) / panelW, (viewportHeightPx * 0.86f) / panelH)
                    .coerceIn(1f, 4.5f)
                val rotatedZoom = min((viewportHeightPx * 0.92f) / panelW, (viewportWidthPx * 0.88f) / panelH)
                    .coerceIn(1f, 4.5f)
                val shouldRotate = autoRotateWidePanels &&
                    viewportHeightPx > viewportWidthPx * 1.05f &&
                    panelW > panelH * 1.15f &&
                    rotatedZoom > uprightZoom * 1.16f
                val panelZoom = if (shouldRotate) rotatedZoom else uprightZoom

                val smallBubbles = findQualifyingSmallBubbles(panel, panelZoom, shouldRotate)
                smallBubbles.forEachIndexed { bIdx, bubble ->
                    expanded.add(
                        PanelFocusStep(
                            stepIndex = expanded.size,
                            panelIndex = panel.index,
                            bounds = panel.bounds,
                            isFullPageOverview = false,
                            bubbleBounds = bubble.bounds,
                            bubbleNumberInPanel = bIdx + 1
                        )
                    )
                }
            }
            return expanded
        }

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
    }
}
