package com.example.data.vision

import android.app.ActivityManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.os.Build
import android.util.Log
import com.example.model.BubbleFocusStep
import com.example.model.DetectedBubble
import com.example.model.NormalizedRect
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
import kotlin.math.roundToInt

data class BubbleDetectionResult(
    val boxes: List<NormalizedRect>,
    val inferenceTimeMs: Long,
    val resolutionUsed: Int,
    val modelLoaded: Boolean
)

class BubbleDetector(context: Context? = null) {

    private val appContext = context?.applicationContext

    private val interpreterMutex = Mutex()
    private var interpreter: Interpreter? = null
    private var interpreterInitAttempted = false

    data class LetterboxSpec(
        val inputW: Int,
        val inputH: Int,
        val contentW: Int,
        val contentH: Int,
        val padX: Float,
        val padY: Float
    )

    suspend fun detectBubbles(
        bitmap: Bitmap,
        forceLightweight: Boolean = false
    ): BubbleDetectionResult = withContext(Dispatchers.Default) {
        val targetResolution = resolveTargetResolution(appContext, forceLightweight)
        val ctx = appContext ?: return@withContext BubbleDetectionResult(
            boxes = emptyList(),
            inferenceTimeMs = 0L,
            resolutionUsed = targetResolution,
            modelLoaded = false
        )

        interpreterMutex.withLock {
            val interp = getOrCreateInterpreter(ctx) ?: return@withLock BubbleDetectionResult(
                boxes = emptyList(),
                inferenceTimeMs = 0L,
                resolutionUsed = targetResolution,
                modelLoaded = false
            )

            val startNs = System.nanoTime()
            try {
                val inputTensor = interp.getInputTensor(0)
                var inputShape = inputTensor.shape()
                if (inputShape.size < 4) {
                    return@withLock BubbleDetectionResult(emptyList(), 0L, targetResolution, modelLoaded = false)
                }

                // Support dynamic-shape exports cleanly while preserving fixed-shape exports (e.g., 1024x1024)
                val isDynamicH = inputShape[1] <= 0
                val isDynamicW = inputShape[2] <= 0
                if (isDynamicH || isDynamicW) {
                    runCatching {
                        interp.resizeInput(0, intArrayOf(1, targetResolution, targetResolution, 3))
                        interp.allocateTensors()
                        inputShape = interp.getInputTensor(0).shape()
                    }
                }

                val isNchw = inputShape[1] == 3 && inputShape[2] > 3 && inputShape[3] > 3
                val modelH = (if (isNchw) inputShape[2] else inputShape[1]).coerceAtLeast(1)
                val modelW = (if (isNchw) inputShape[3] else inputShape[2]).coerceAtLeast(1)

                // On low-end devices / lightweight mode, cap intermediate working bitmap to 640px
                // to reduce memory pressure before letterboxing into the model's expected input tensor.
                val effectivePreScaleMax = min(targetResolution, max(modelW, modelH))
                val workingBitmap = downscaleIfLarger(bitmap, effectivePreScaleMax)
                val shouldRecycleWorking = workingBitmap !== bitmap

                val spec = computeLetterboxSpec(
                    srcWidth = workingBitmap.width,
                    srcHeight = workingBitmap.height,
                    dstWidth = modelW,
                    dstHeight = modelH
                )

                val inputDataType = interp.getInputTensor(0).dataType()
                val inputBuffer = prepareInputBuffer(
                    bitmap = workingBitmap,
                    spec = spec,
                    dataType = inputDataType,
                    isNchw = isNchw,
                    quantScale = interp.getInputTensor(0).quantizationParams().scale,
                    quantZeroPoint = interp.getInputTensor(0).quantizationParams().zeroPoint
                )
                if (shouldRecycleWorking) {
                    workingBitmap.recycle()
                }

                val outputTensor = interp.getOutputTensor(0)
                val outShape = outputTensor.shape()
                val outType = outputTensor.dataType()
                val outQuant = outputTensor.quantizationParams()
                val totalOutElements = outShape.fold(1) { acc, dim -> acc * dim.coerceAtLeast(1) }
                val bytesPerElem = when (outType) {
                    DataType.FLOAT32 -> 4
                    DataType.UINT8, DataType.INT8 -> 1
                    else -> 4
                }
                val outputBuffer = ByteBuffer.allocateDirect(totalOutElements * bytesPerElem)
                    .order(ByteOrder.nativeOrder())

                interp.run(inputBuffer, outputBuffer)
                outputBuffer.rewind()

                val flatOutput = readOutputAsFloatArray(
                    buffer = outputBuffer,
                    count = totalOutElements,
                    dataType = outType,
                    quantScale = outQuant.scale,
                    quantZeroPoint = outQuant.zeroPoint
                )

                val boxes = postprocessOutput(
                    flatOutput = flatOutput,
                    outputShape = outShape,
                    letterbox = spec,
                    confThreshold = CONF_THRESHOLD,
                    nmsIouThreshold = NMS_IOU_THRESHOLD
                )

                val elapsedMs = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(0L)
                Log.d(
                    TAG,
                    "Bubble inference (${modelW}x${modelH}, target=${targetResolution}px, lightweight=$forceLightweight): " +
                        "${elapsedMs}ms, detected=${boxes.size} bubbles"
                )

                BubbleDetectionResult(
                    boxes = boxes,
                    inferenceTimeMs = elapsedMs,
                    resolutionUsed = min(targetResolution, max(modelW, modelH)),
                    modelLoaded = true
                )
            } catch (t: Throwable) {
                val elapsedMs = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(0L)
                Log.w(TAG, "Bubble inference failed after ${elapsedMs}ms: ${t.message}")
                BubbleDetectionResult(
                    boxes = emptyList(),
                    inferenceTimeMs = elapsedMs,
                    resolutionUsed = targetResolution,
                    modelLoaded = false
                )
            }
        }
    }

    private fun downscaleIfLarger(bitmap: Bitmap, maxDim: Int): Bitmap {
        val w = bitmap.width.coerceAtLeast(1)
        val h = bitmap.height.coerceAtLeast(1)
        val longest = max(w, h)
        if (longest <= maxDim) return bitmap
        val ratio = maxDim.toFloat() / longest.toFloat()
        val newW = (w * ratio).roundToInt().coerceAtLeast(1)
        val newH = (h * ratio).roundToInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(bitmap, newW, newH, true)
    }

    private fun prepareInputBuffer(
        bitmap: Bitmap,
        spec: LetterboxSpec,
        dataType: DataType,
        isNchw: Boolean,
        quantScale: Float,
        quantZeroPoint: Int
    ): ByteBuffer {
        val letterbox = Bitmap.createBitmap(spec.inputW, spec.inputH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(letterbox)
        canvas.drawColor(Color.rgb(LETTERBOX_PAD_VALUE, LETTERBOX_PAD_VALUE, LETTERBOX_PAD_VALUE))
        val paint = Paint(Paint.FILTER_BITMAP_FLAG)
        canvas.drawBitmap(
            bitmap,
            null,
            RectF(spec.padX, spec.padY, spec.padX + spec.contentW, spec.padY + spec.contentH),
            paint
        )

        val pixelCount = spec.inputW * spec.inputH
        val pixels = IntArray(pixelCount)
        letterbox.getPixels(pixels, 0, spec.inputW, 0, 0, spec.inputW, spec.inputH)
        letterbox.recycle()

        val elemBytes = if (dataType == DataType.FLOAT32) 4 else 1
        val buffer = ByteBuffer.allocateDirect(pixelCount * 3 * elemBytes)
            .order(ByteOrder.nativeOrder())

        when (dataType) {
            DataType.FLOAT32 -> {
                if (isNchw) {
                    for (channel in 0..2) {
                        val shift = (2 - channel) * 8
                        for (c in pixels) {
                            buffer.putFloat(((c shr shift) and 0xFF) / 255.0f)
                        }
                    }
                } else {
                    for (c in pixels) {
                        buffer.putFloat(((c shr 16) and 0xFF) / 255.0f)
                        buffer.putFloat(((c shr 8) and 0xFF) / 255.0f)
                        buffer.putFloat((c and 0xFF) / 255.0f)
                    }
                }
            }
            DataType.UINT8 -> {
                val safeScale = if (quantScale > 0f) quantScale else 1f / 255f
                for (c in pixels) {
                    val r = (((c shr 16) and 0xFF) / 255.0f / safeScale + quantZeroPoint).roundToInt().coerceIn(0, 255)
                    val g = (((c shr 8) and 0xFF) / 255.0f / safeScale + quantZeroPoint).roundToInt().coerceIn(0, 255)
                    val b = ((c and 0xFF) / 255.0f / safeScale + quantZeroPoint).roundToInt().coerceIn(0, 255)
                    buffer.put(r.toByte())
                    buffer.put(g.toByte())
                    buffer.put(b.toByte())
                }
            }
            DataType.INT8 -> {
                val safeScale = if (quantScale > 0f) quantScale else 1f / 255f
                for (c in pixels) {
                    val r = (((c shr 16) and 0xFF) / 255.0f / safeScale + quantZeroPoint).roundToInt().coerceIn(-128, 127)
                    val g = (((c shr 8) and 0xFF) / 255.0f / safeScale + quantZeroPoint).roundToInt().coerceIn(-128, 127)
                    val b = ((c and 0xFF) / 255.0f / safeScale + quantZeroPoint).roundToInt().coerceIn(-128, 127)
                    buffer.put(r.toByte())
                    buffer.put(g.toByte())
                    buffer.put(b.toByte())
                }
            }
            else -> {
                for (c in pixels) {
                    buffer.putFloat(((c shr 16) and 0xFF) / 255.0f)
                    buffer.putFloat(((c shr 8) and 0xFF) / 255.0f)
                    buffer.putFloat((c and 0xFF) / 255.0f)
                }
            }
        }
        buffer.rewind()
        return buffer
    }

    private fun readOutputAsFloatArray(
        buffer: ByteBuffer,
        count: Int,
        dataType: DataType,
        quantScale: Float,
        quantZeroPoint: Int
    ): FloatArray {
        val out = FloatArray(count)
        when (dataType) {
            DataType.FLOAT32 -> {
                val fb = buffer.asFloatBuffer()
                fb.get(out)
            }
            DataType.UINT8 -> {
                val safeScale = if (quantScale > 0f) quantScale else 1f / 255f
                for (i in 0 until count) {
                    val raw = buffer.get().toInt() and 0xFF
                    out[i] = (raw - quantZeroPoint) * safeScale
                }
            }
            DataType.INT8 -> {
                val safeScale = if (quantScale > 0f) quantScale else 1f / 255f
                for (i in 0 until count) {
                    val raw = buffer.get().toInt()
                    out[i] = (raw - quantZeroPoint) * safeScale
                }
            }
            else -> {
                val fb = buffer.asFloatBuffer()
                fb.get(out)
            }
        }
        return out
    }

    private fun getOrCreateInterpreter(context: Context): Interpreter? {
        if (interpreter != null) return interpreter
        if (interpreterInitAttempted) return null
        interpreterInitAttempted = true
        return try {
            val modelBuffer = loadModelFile(context, MODEL_ASSET_NAME)
            val options = Interpreter.Options().apply {
                setNumThreads(NUM_THREADS)
                setUseXNNPACK(true)
            }
            Interpreter(modelBuffer, options).also { interpreter = it }
        } catch (t: Throwable) {
            Log.w(TAG, "Failed to load $MODEL_ASSET_NAME: ${t.message}")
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

    private data class CandidateBox(
        val rect: NormalizedRect,
        val confidence: Float
    )

    companion object {
        private const val TAG = "BubbleDetector"
        const val MODEL_ASSET_NAME = "bubble-detector.tflite"
        const val HIGH_RES_SIZE = 1024
        const val LIGHTWEIGHT_RES_SIZE = 640
        const val NUM_THREADS = 4
        const val CONF_THRESHOLD = 0.25f
        const val NMS_IOU_THRESHOLD = 0.45f
        private const val LETTERBOX_PAD_VALUE = 114

        fun resolveTargetResolution(context: Context?, forceLightweight: Boolean): Int {
            return if (forceLightweight || isLowEndDevice(context)) {
                LIGHTWEIGHT_RES_SIZE
            } else {
                HIGH_RES_SIZE
            }
        }

        fun isLowEndDevice(context: Context?): Boolean {
            if (context == null) return false

            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
            if (am != null) {
                if (am.isLowRamDevice) return true
                val memInfo = ActivityManager.MemoryInfo()
                am.getMemoryInfo(memInfo)
                // <= 4.5 GB RAM covers 3GB/4GB entry-level / E-Ink devices (e.g., Bigme B7, Helio P35)
                if (memInfo.totalMem in 1L..(4_500L * 1024L * 1024L)) {
                    return true
                }
            }

            if (Runtime.getRuntime().availableProcessors() <= 4) {
                return true
            }

            val hwSignature = buildString {
                append(Build.MANUFACTURER).append(' ')
                append(Build.BRAND).append(' ')
                append(Build.MODEL).append(' ')
                append(Build.HARDWARE).append(' ')
                append(Build.BOARD).append(' ')
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    append(Build.SOC_MODEL)
                }
            }.lowercase()

            return LOW_END_DEVICE_MARKERS.any { hwSignature.contains(it) }
        }

        private val LOW_END_DEVICE_MARKERS = listOf(
            "bigme",
            "helio p35",
            "mt6765",
            "mt6762",
            "mt6761",
            "mt8768",
            "rk3566",
            "rk3562",
            "sc9863",
            "unisoc t606"
        )

        fun computeLetterboxSpec(
            srcWidth: Int,
            srcHeight: Int,
            dstWidth: Int,
            dstHeight: Int
        ): LetterboxSpec {
            val safeW = srcWidth.coerceAtLeast(1)
            val safeH = srcHeight.coerceAtLeast(1)
            val scale = min(dstWidth.toFloat() / safeW.toFloat(), dstHeight.toFloat() / safeH.toFloat())
            val contentW = (safeW * scale).roundToInt().coerceIn(1, dstWidth)
            val contentH = (safeH * scale).roundToInt().coerceIn(1, dstHeight)
            val padX = (dstWidth - contentW) * 0.5f
            val padY = (dstHeight - contentH) * 0.5f
            return LetterboxSpec(
                inputW = dstWidth,
                inputH = dstHeight,
                contentW = contentW,
                contentH = contentH,
                padX = padX,
                padY = padY
            )
        }

        /**
         * Parses Ultralytics YOLOv8 TFLite output tensors:
         * - [1, 4+C, N] (default Ultralytics TFLite export without NMS)
         * - [1, N, 4+C] (transposed raw head)
         * - [1, N, 6]   (when exported with nms=True: x1, y1, x2, y2, conf, cls)
         * Applies confidence filter (>= 0.25) and NMS (IoU 0.45), then maps back to original page [0..1].
         */
        fun postprocessOutput(
            flatOutput: FloatArray,
            outputShape: IntArray,
            letterbox: LetterboxSpec,
            confThreshold: Float = CONF_THRESHOLD,
            nmsIouThreshold: Float = NMS_IOU_THRESHOLD
        ): List<NormalizedRect> {
            if (flatOutput.isEmpty() || outputShape.size < 2) return emptyList()

            val candidates = mutableListOf<CandidateBox>()
            val dim1 = if (outputShape.size >= 3) outputShape[1] else outputShape[0]
            val dim2 = if (outputShape.size >= 3) outputShape[2] else outputShape[1]
            if (dim1 <= 0 || dim2 <= 0) return emptyList()

            val isChannelFirst = dim1 < dim2 && dim1 in 5..128
            val numBoxes = if (isChannelFirst) dim2 else dim1
            val channels = if (isChannelFirst) dim1 else dim2
            if (channels < 5 || flatOutput.size < numBoxes * channels) return emptyList()

            fun valueAt(boxIdx: Int, chIdx: Int): Float {
                return if (isChannelFirst) {
                    flatOutput[chIdx * numBoxes + boxIdx]
                } else {
                    flatOutput[boxIdx * channels + chIdx]
                }
            }

            // Detect Ultralytics NMS=True format ([1, 300, 6]: x1, y1, x2, y2, conf, cls)
            val isNmsSixFormat = !isChannelFirst && channels == 6 && run {
                var nmsLike = 0
                var checked = 0
                val sampleCount = min(numBoxes, 24)
                for (i in 0 until sampleCount) {
                    val conf = valueAt(i, 4)
                    val cls = valueAt(i, 5)
                    if (conf > 0.05f) {
                        checked++
                        val x1 = valueAt(i, 0)
                        val y1 = valueAt(i, 1)
                        val x2 = valueAt(i, 2)
                        val y2 = valueAt(i, 3)
                        val clsNearInt = abs(cls - cls.roundToInt()) < 0.01f && cls >= 0f && cls <= 80f
                        if (x2 >= x1 && y2 >= y1 && clsNearInt) {
                            nmsLike++
                        }
                    }
                }
                checked > 0 && nmsLike == checked
            }

            var maxCoord = 0f
            for (i in 0 until numBoxes) {
                val conf = if (isNmsSixFormat) {
                    valueAt(i, 4)
                } else {
                    var best = 0f
                    for (c in 4 until channels) {
                        best = max(best, valueAt(i, c))
                    }
                    best
                }
                if (conf >= confThreshold) {
                    for (k in 0..3) {
                        maxCoord = max(maxCoord, valueAt(i, k))
                    }
                }
            }
            val coordsArePixels = maxCoord > 1.5f

            for (i in 0 until numBoxes) {
                val conf = if (isNmsSixFormat) {
                    valueAt(i, 4)
                } else if (channels == 6) {
                    valueAt(i, 4)
                } else {
                    var best = 0f
                    for (c in 4 until channels) {
                        best = max(best, valueAt(i, c))
                    }
                    best
                }
                if (!conf.isFinite() || conf < confThreshold) continue

                val lx1: Float
                val ly1: Float
                val lx2: Float
                val ly2: Float
                if (isNmsSixFormat) {
                    val x1 = valueAt(i, 0)
                    val y1 = valueAt(i, 1)
                    val x2 = valueAt(i, 2)
                    val y2 = valueAt(i, 3)
                    if (coordsArePixels) {
                        lx1 = x1; ly1 = y1; lx2 = x2; ly2 = y2
                    } else {
                        lx1 = x1 * letterbox.inputW
                        ly1 = y1 * letterbox.inputH
                        lx2 = x2 * letterbox.inputW
                        ly2 = y2 * letterbox.inputH
                    }
                } else if (channels == 6) {
                    // FP16 6-channel output [1, 6, N]: x, y, w, h in pixels (0..1024)
                    val px = valueAt(i, 0)
                    val py = valueAt(i, 1)
                    val pw = valueAt(i, 2)
                    val ph = valueAt(i, 3)
                    val normCx = px / letterbox.inputW.toFloat()
                    val normCy = py / letterbox.inputH.toFloat()
                    val normBw = pw / letterbox.inputW.toFloat()
                    val normBh = ph / letterbox.inputH.toFloat()
                    val nBoxX1 = normCx - normBw * 0.5f
                    val nBoxY1 = normCy - normBh * 0.5f
                    val nBoxX2 = normCx + normBw * 0.5f
                    val nBoxY2 = normCy + normBh * 0.5f
                    lx1 = nBoxX1 * letterbox.inputW
                    ly1 = nBoxY1 * letterbox.inputH
                    lx2 = nBoxX2 * letterbox.inputW
                    ly2 = nBoxY2 * letterbox.inputH
                } else {
                    val cx = valueAt(i, 0) * if (coordsArePixels) 1f else letterbox.inputW.toFloat()
                    val cy = valueAt(i, 1) * if (coordsArePixels) 1f else letterbox.inputH.toFloat()
                    val bw = valueAt(i, 2) * if (coordsArePixels) 1f else letterbox.inputW.toFloat()
                    val bh = valueAt(i, 3) * if (coordsArePixels) 1f else letterbox.inputH.toFloat()
                    lx1 = cx - bw * 0.5f
                    ly1 = cy - bh * 0.5f
                    lx2 = cx + bw * 0.5f
                    ly2 = cy + bh * 0.5f
                }

                val nx1 = ((lx1 - letterbox.padX) / letterbox.contentW.toFloat()).coerceIn(0f, 1f)
                val ny1 = ((ly1 - letterbox.padY) / letterbox.contentH.toFloat()).coerceIn(0f, 1f)
                val nx2 = ((lx2 - letterbox.padX) / letterbox.contentW.toFloat()).coerceIn(0f, 1f)
                val ny2 = ((ly2 - letterbox.padY) / letterbox.contentH.toFloat()).coerceIn(0f, 1f)

                val rect = NormalizedRect(nx1, ny1, nx2, ny2).clamped()
                if (rect.width >= 0.015f && rect.height >= 0.015f) {
                    candidates.add(CandidateBox(rect = rect, confidence = conf))
                }
            }

            if (candidates.isEmpty()) return emptyList()
            val sorted = candidates.sortedByDescending { it.confidence }
            val kept = mutableListOf<CandidateBox>()
            for (cand in sorted) {
                val suppressed = kept.any { computeIoU(cand.rect, it.rect) > nmsIouThreshold }
                if (!suppressed) {
                    kept.add(cand)
                }
            }
            return kept.map { it.rect }
        }

        /**
         * Sorts raw bubble bounding boxes at read time using the existing reading direction:
         * - Groups bubbles into horizontal rows by vertical overlap so tall bubbles do not misorder.
         * - Rows are ordered top-to-bottom.
         * - Within each row: Comic (LEFT_TO_RIGHT) orders left-to-right; Manga (RIGHT_TO_LEFT) orders right-to-left.
         */
        fun sortBubblesByReadingDirection(
            boxes: List<NormalizedRect>,
            direction: ReadingDirection
        ): List<NormalizedRect> {
            if (boxes.size <= 1) return boxes

            val byCenterY = boxes.sortedWith(compareBy<NormalizedRect> { it.centerY }.thenBy { it.top })
            val rows = mutableListOf<MutableList<NormalizedRect>>()

            for (box in byCenterY) {
                var bestRow: MutableList<NormalizedRect>? = null
                var bestScore = 0f

                for (row in rows) {
                    val avgTop = row.map { it.top }.average().toFloat()
                    val avgBottom = row.map { it.bottom }.average().toFloat()
                    val rowSpanH = (avgBottom - avgTop).coerceAtLeast(1e-4f)
                    val overlap = min(avgBottom, box.bottom) - max(avgTop, box.top)
                    val minH = min(rowSpanH, box.height).coerceAtLeast(1e-4f)
                    val overlapRatio = overlap / minH
                    if (overlapRatio >= 0.30f && overlapRatio > bestScore) {
                        bestScore = overlapRatio
                        bestRow = row
                    }
                }

                if (bestRow != null) {
                    bestRow.add(box)
                } else {
                    rows.add(mutableListOf(box))
                }
            }

            val orderedRows = rows.sortedBy { row -> row.map { it.centerY }.average() }
            val comparator = when (direction) {
                ReadingDirection.LEFT_TO_RIGHT -> compareBy<NormalizedRect>(
                    { it.centerX },
                    { it.top },
                    { it.left }
                )
                ReadingDirection.RIGHT_TO_LEFT -> compareBy<NormalizedRect>(
                    { -it.centerX },
                    { it.top },
                    { -it.right }
                )
            }
            return orderedRows.flatMap { row -> row.sortedWith(comparator) }
        }

        fun buildBubbleSteps(bubbles: List<DetectedBubble>): List<BubbleFocusStep> {
            val fullPage = NormalizedRect(0f, 0f, 1f, 1f)
            if (bubbles.isEmpty()) {
                return listOf(
                    BubbleFocusStep(
                        stepIndex = 0,
                        bubbleIndex = null,
                        bounds = fullPage,
                        isFullPageOverview = true
                    )
                )
            }

            val steps = ArrayList<BubbleFocusStep>(bubbles.size + 2)
            // 1. Start on full page
            steps.add(
                BubbleFocusStep(
                    stepIndex = 0,
                    bubbleIndex = null,
                    bounds = fullPage,
                    isFullPageOverview = true
                )
            )
            // 2. Each bubble in reading order
            bubbles.forEachIndexed { idx, bubble ->
                steps.add(
                    BubbleFocusStep(
                        stepIndex = idx + 1,
                        bubbleIndex = bubble.index,
                        bounds = bubble.bounds,
                        isFullPageOverview = false
                    )
                )
            }
            // 3. End on full page before advancing to next page
            steps.add(
                BubbleFocusStep(
                    stepIndex = bubbles.size + 1,
                    bubbleIndex = null,
                    bounds = fullPage,
                    isFullPageOverview = true
                )
            )
            return steps
        }

        private fun computeIoU(a: NormalizedRect, b: NormalizedRect): Float {
            val ix = (min(a.right, b.right) - max(a.left, b.left)).coerceAtLeast(0f)
            val iy = (min(a.bottom, b.bottom) - max(a.top, b.top)).coerceAtLeast(0f)
            val inter = ix * iy
            val union = a.area + b.area - inter
            return if (union > 0f) inter / union else 0f
        }
    }
}
