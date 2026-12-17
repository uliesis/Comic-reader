package com.example.data.vision

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import android.graphics.Bitmap
import android.os.Build
import com.example.model.NormalizedRect
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.nio.LongBuffer
import kotlin.math.max
import kotlin.math.min

/**
 * Offline ONNX speech-bubble detector backed by Hugging Face
 * `ogkalu/comic-text-and-bubble-detector` (`detector-v4-s_int8.onnx`).
 *
 * Input contract:
 *  - `images`: float32 [1, 3, 640, 640] RGB in [0f, 1f], NCHW (no ImageNet mean/std normalization)
 *  - `orig_target_sizes`: int64 [1, 2] as [origWidth, origHeight]
 *
 * Output contract (RT-DETR-v2):
 *  - `labels`: int64 [1, 300] (0=bubble, 1=text_bubble, 2=text_free)
 *  - `boxes`: float32 [1, 300, 4] in pixel [x1, y1, x2, y2] in original image coordinates
 *  - `scores`: float32 [1, 300]
 */
class ComicBubbleOnnxDetector(context: Context?) {

    private val appContext = context?.applicationContext
    private val mutex = Mutex()
    private var env: OrtEnvironment? = null
    private var session: OrtSession? = null
    private var initAttempted = false

    data class RawBubbleDetection(
        val bounds: NormalizedRect,
        val confidence: Float,
        val classId: Int
    )

    suspend fun detectBubbles(bitmap: Bitmap): List<NormalizedRect>? {
        if (bitmap.isRecycled || bitmap.width <= 0 || bitmap.height <= 0) return null
        val ortEnvAndSession = getOrInitSession() ?: return null
        val (ortEnv, ortSession) = ortEnvAndSession

        val origW = bitmap.width.coerceAtLeast(1)
        val origH = bitmap.height.coerceAtLeast(1)

        val resized = if (origW == INPUT_SIZE && origH == INPUT_SIZE) {
            bitmap
        } else {
            Bitmap.createScaledBitmap(bitmap, INPUT_SIZE, INPUT_SIZE, true)
        }
        val softwareBitmap = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            resized.config == Bitmap.Config.HARDWARE
        ) {
            resized.copy(Bitmap.Config.ARGB_8888, false)
        } else {
            resized
        } ?: return null

        return try {
            val floatBuf = prepareNchwRgbBuffer(softwareBitmap)
            val sizeBuf = LongBuffer.wrap(buildOrigTargetSizes(origW, origH))

            OnnxTensor.createTensor(ortEnv, floatBuf, longArrayOf(1, 3, INPUT_SIZE.toLong(), INPUT_SIZE.toLong())).use { imageTensor ->
                OnnxTensor.createTensor(ortEnv, sizeBuf, longArrayOf(1, 2)).use { sizeTensor ->
                    val inputs = mapOf(
                        "images" to imageTensor,
                        "orig_target_sizes" to sizeTensor
                    )
                    ortSession.run(inputs).use { results ->
                        val labelsRaw = extractLongArray(results.get(0).value)
                        val boxesRaw = extractBoxesArray(results.get(1).value)
                        val scoresRaw = extractFloatArray(results.get(2).value)
                        postProcessDetections(
                            labels = labelsRaw,
                            boxes = boxesRaw,
                            scores = scoresRaw,
                            imageWidth = origW,
                            imageHeight = origH
                        )
                    }
                }
            }
        } catch (_: Throwable) {
            null
        } finally {
            if (softwareBitmap !== resized && !softwareBitmap.isRecycled) {
                softwareBitmap.recycle()
            }
            if (resized !== bitmap && !resized.isRecycled) {
                resized.recycle()
            }
        }
    }

    private suspend fun getOrInitSession(): Pair<OrtEnvironment, OrtSession>? = mutex.withLock {
        val cachedEnv = env
        val cachedSession = session
        if (cachedEnv != null && cachedSession != null) return cachedEnv to cachedSession
        if (initAttempted) return null
        initAttempted = true

        val ctx = appContext ?: return null
        return try {
            val modelBytes = ctx.assets.open(MODEL_ASSET).use { it.readBytes() }
            val ortEnv = OrtEnvironment.getEnvironment()
            val opts = OrtSession.SessionOptions().apply {
                setIntraOpNumThreads(2)
                setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT)
            }
            val ortSession = ortEnv.createSession(modelBytes, opts)
            env = ortEnv
            session = ortSession
            ortEnv to ortSession
        } catch (_: Throwable) {
            null
        }
    }

    private fun prepareNchwRgbBuffer(bitmap: Bitmap): FloatBuffer {
        val planeSize = INPUT_SIZE * INPUT_SIZE
        val pixels = IntArray(planeSize)
        bitmap.getPixels(pixels, 0, INPUT_SIZE, 0, 0, INPUT_SIZE, INPUT_SIZE)

        val byteBuffer = ByteBuffer.allocateDirect(3 * planeSize * 4).order(ByteOrder.nativeOrder())
        val floatBuffer = byteBuffer.asFloatBuffer()
        val array = FloatArray(3 * planeSize)
        val inv255 = 1f / 255f

        for (i in 0 until planeSize) {
            val c = pixels[i]
            array[i] = ((c shr 16) and 0xFF) * inv255
            array[planeSize + i] = ((c shr 8) and 0xFF) * inv255
            array[2 * planeSize + i] = (c and 0xFF) * inv255
        }
        floatBuffer.put(array)
        floatBuffer.rewind()
        return floatBuffer
    }

    private fun extractLongArray(raw: Any?): LongArray {
        return when (raw) {
            is Array<*> -> (raw.firstOrNull() as? LongArray) ?: LongArray(0)
            is LongArray -> raw
            else -> LongArray(0)
        }
    }

    private fun extractFloatArray(raw: Any?): FloatArray {
        return when (raw) {
            is Array<*> -> (raw.firstOrNull() as? FloatArray) ?: FloatArray(0)
            is FloatArray -> raw
            else -> FloatArray(0)
        }
    }

    @Suppress("UNCHECKED_CAST")
    private fun extractBoxesArray(raw: Any?): Array<FloatArray> {
        return when (raw) {
            is Array<*> -> {
                val first = raw.firstOrNull()
                if (first is Array<*>) {
                    first as? Array<FloatArray> ?: emptyArray()
                } else {
                    emptyArray()
                }
            }
            else -> emptyArray()
        }
    }

    companion object {
        private const val MODEL_ASSET = "detector-v4-s_int8.onnx"
        const val INPUT_SIZE = 640

        const val CLASS_BUBBLE = 0
        const val CLASS_TEXT_BUBBLE = 1
        const val CLASS_TEXT_FREE = 2

        /**
         * RT-DETR-v2 scales normalized `[x1, y1, x2, y2]` output boxes by `[orig_target_sizes[0],
         * orig_target_sizes[1], orig_target_sizes[0], orig_target_sizes[1]]`, so this tensor MUST be
         * passed in `[origWidth, origHeight]` order.
         */
        internal fun buildOrigTargetSizes(origWidth: Int, origHeight: Int): LongArray {
            return longArrayOf(origWidth.coerceAtLeast(1).toLong(), origHeight.coerceAtLeast(1).toLong())
        }

        fun postProcessDetections(
            labels: LongArray,
            boxes: Array<FloatArray>,
            scores: FloatArray,
            imageWidth: Int,
            imageHeight: Int,
            minScore: Float = 0.36f,
            nmsIoUThreshold: Float = 0.48f
        ): List<NormalizedRect> {
            val w = imageWidth.toFloat().coerceAtLeast(1f)
            val h = imageHeight.toFloat().coerceAtLeast(1f)
            val count = minOf(labels.size, boxes.size, scores.size)
            val candidates = ArrayList<RawBubbleDetection>()

            for (i in 0 until count) {
                val score = scores[i]
                val classId = labels[i].toInt()
                val threshold = when (classId) {
                    CLASS_BUBBLE, CLASS_TEXT_BUBBLE -> minScore
                    CLASS_TEXT_FREE -> (minScore + 0.14f)
                    else -> continue
                }
                if (score < threshold) continue
                val b = boxes[i]
                if (b.size < 4) continue

                val norm = NormalizedRect(
                    left = (b[0] / w).coerceIn(0f, 1f),
                    top = (b[1] / h).coerceIn(0f, 1f),
                    right = (b[2] / w).coerceIn(0f, 1f),
                    bottom = (b[3] / h).coerceIn(0f, 1f)
                ).clamped()

                if (norm.width < 0.018f || norm.height < 0.014f) continue
                if (norm.area > 0.65f) continue

                candidates.add(RawBubbleDetection(norm, score, classId))
            }

            if (candidates.isEmpty()) return emptyList()

            // Prefer explicit speech bubble containers (class 0 & 1) and high confidence during NMS,
            // plus suppress redundant `text_bubble` inside a matching `bubble` container.
            val sorted = candidates.sortedWith(
                compareByDescending<RawBubbleDetection> {
                    if (it.classId == CLASS_BUBBLE) it.confidence + 0.08f
                    else if (it.classId == CLASS_TEXT_BUBBLE) it.confidence + 0.03f
                    else it.confidence - 0.10f
                }
            )

            val kept = ArrayList<RawBubbleDetection>()
            for (cand in sorted) {
                var suppressed = false
                for (existing in kept) {
                    val iou = rectIoU(cand.bounds, existing.bounds)
                    if (iou >= nmsIoUThreshold) {
                        suppressed = true
                        break
                    }
                    // If `text_bubble` or `text_free` sits almost completely inside an already kept speech bubble, skip duplicate
                    val overlapFrac = intersectionArea(cand.bounds, existing.bounds) /
                        cand.bounds.area.coerceAtLeast(1e-5f)
                    if (overlapFrac >= 0.72f && existing.classId == CLASS_BUBBLE) {
                        suppressed = true
                        break
                    }
                }
                if (!suppressed) {
                    kept.add(cand)
                }
            }

            return kept.map { det ->
                // Add slight comfortable breathing margin around bubble contours
                det.bounds.padded(0.010f, 0.010f).clamped()
            }
        }

        private fun intersectionArea(a: NormalizedRect, b: NormalizedRect): Float {
            val l = max(a.left, b.left)
            val t = max(a.top, b.top)
            val r = min(a.right, b.right)
            val bt = min(a.bottom, b.bottom)
            if (r <= l || bt <= t) return 0f
            return (r - l) * (bt - t)
        }

        private fun rectIoU(a: NormalizedRect, b: NormalizedRect): Float {
            val inter = intersectionArea(a, b)
            if (inter <= 0f) return 0f
            val union = a.area + b.area - inter
            return if (union > 0f) inter / union else 0f
        }
    }
}
