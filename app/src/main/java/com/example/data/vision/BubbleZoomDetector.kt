package com.example.data.vision

import android.graphics.Bitmap
import android.graphics.Rect
import androidx.compose.runtime.Immutable
import com.example.model.NormalizedRect
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.TextRecognizer
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

enum class BubbleCornerStyle {
    ROUNDED,
    RECTANGULAR
}

@Immutable
data class DetectedBubble(
    val pageIndex: Int,
    val bounds: NormalizedRect,
    val textBounds: NormalizedRect,
    val isBoxedOrBalloon: Boolean,
    val cornerStyle: BubbleCornerStyle = BubbleCornerStyle.ROUNDED
)

interface BubbleTextBlockProvider {
    suspend fun detectTextBlocks(bitmap: Bitmap): List<NormalizedRect>
}

class MlKitBubbleTextBlockProvider : BubbleTextBlockProvider {
    private val recognizer: TextRecognizer? by lazy {
        runCatching {
            TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        }.getOrNull()
    }

    override suspend fun detectTextBlocks(bitmap: Bitmap): List<NormalizedRect> {
        if (bitmap.isRecycled || bitmap.width < 32 || bitmap.height < 32) return emptyList()
        val client = recognizer ?: return emptyList()

        // Scale overly large bitmaps to <= 1800px max dimension for fast OCR
        val maxSide = max(bitmap.width, bitmap.height)
        val ocrBitmap: Bitmap
        val createdTemp: Boolean
        if (maxSide > 1800) {
            val scale = 1800f / maxSide.toFloat()
            val w = (bitmap.width * scale).roundToInt().coerceAtLeast(32)
            val h = (bitmap.height * scale).roundToInt().coerceAtLeast(32)
            ocrBitmap = Bitmap.createScaledBitmap(bitmap, w, h, true)
            createdTemp = ocrBitmap !== bitmap
        } else {
            ocrBitmap = bitmap
            createdTemp = false
        }

        return try {
            val w = ocrBitmap.width.toFloat().coerceAtLeast(1f)
            val h = ocrBitmap.height.toFloat().coerceAtLeast(1f)
            val rawBoxes = processInputImage(client, InputImage.fromBitmap(ocrBitmap, 0))
            rawBoxes.mapNotNull { rect ->
                val norm = NormalizedRect(
                    left = (rect.left / w).coerceIn(0f, 1f),
                    top = (rect.top / h).coerceIn(0f, 1f),
                    right = (rect.right / w).coerceIn(0f, 1f),
                    bottom = (rect.bottom / h).coerceIn(0f, 1f)
                ).clamped()
                // Ignore tiny dots or degenerate page-wide spans
                if (norm.width < 0.012f && norm.height < 0.010f) null
                else if (norm.width > 0.88f && norm.height > 0.88f) null
                else norm
            }
        } catch (_: Throwable) {
            emptyList()
        } finally {
            if (createdTemp && !ocrBitmap.isRecycled) {
                ocrBitmap.recycle()
            }
        }
    }

    private suspend fun processInputImage(
        client: TextRecognizer,
        image: InputImage
    ): List<Rect> = suspendCancellableCoroutine { cont ->
        try {
            client.process(image)
                .addOnSuccessListener { result ->
                    if (!cont.isActive) return@addOnSuccessListener
                    val boxes = result.textBlocks.mapNotNull { it.boundingBox }
                    cont.resume(boxes)
                }
                .addOnFailureListener {
                    if (cont.isActive) cont.resume(emptyList())
                }
                .addOnCanceledListener {
                    if (cont.isActive) cont.resume(emptyList())
                }
        } catch (_: Throwable) {
            if (cont.isActive) cont.resume(emptyList())
        }
    }
}

class BubbleZoomDetector(
    private val textBlockProvider: BubbleTextBlockProvider = MlKitBubbleTextBlockProvider()
) {
    private val cacheMutex = Mutex()
    private val pageCache = object : LinkedHashMap<String, List<DetectedBubble>>(24, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, List<DetectedBubble>>?): Boolean {
            return size > 24
        }
    }

    fun getCachedBubbles(cacheKey: String): List<DetectedBubble>? {
        return synchronized(pageCache) { pageCache[cacheKey] }
    }

    fun clearCache() {
        synchronized(pageCache) { pageCache.clear() }
    }

    suspend fun detectBubbles(
        bitmap: Bitmap,
        pageIndex: Int,
        cacheKey: String? = null
    ): List<DetectedBubble> {
        if (bitmap.isRecycled || bitmap.width < 32 || bitmap.height < 32) return emptyList()
        if (cacheKey != null) {
            getCachedBubbles(cacheKey)?.let { return it }
        }

        return cacheMutex.withLock {
            if (cacheKey != null) {
                getCachedBubbles(cacheKey)?.let { return@withLock it }
            }
            val detected = detectBubblesUncached(bitmap, pageIndex)
            if (cacheKey != null) {
                synchronized(pageCache) {
                    pageCache[cacheKey] = detected
                }
            }
            detected
        }
    }

    private suspend fun detectBubblesUncached(
        bitmap: Bitmap,
        pageIndex: Int
    ): List<DetectedBubble> = withContext(Dispatchers.Default) {
        if (bitmap.isRecycled || bitmap.width < 32 || bitmap.height < 32) return@withContext emptyList()

        val textBlocks = try {
            textBlockProvider.detectTextBlocks(bitmap)
        } catch (_: Throwable) {
            emptyList()
        }
        if (textBlocks.isEmpty()) return@withContext emptyList()

        // Downscale once to a compact working grid so interior flood-fill takes only a few ms
        val maxWorkWidth = 640
        val workW = min(bitmap.width, maxWorkWidth).coerceAtLeast(32)
        val workH = ((bitmap.height.toFloat() / bitmap.width.toFloat()) * workW)
            .roundToInt()
            .coerceAtLeast(32)
        val workBitmap = if (bitmap.width == workW && bitmap.height == workH) {
            bitmap
        } else {
            Bitmap.createScaledBitmap(bitmap, workW, workH, true)
        }
        val pixels = IntArray(workW * workH)
        try {
            workBitmap.getPixels(pixels, 0, workW, 0, 0, workW, workH)
        } finally {
            if (workBitmap !== bitmap && !workBitmap.isRecycled) {
                workBitmap.recycle()
            }
        }

        val rawBubbles = textBlocks.map { textRect ->
            expandTextRectToBubble(
                pixels = pixels,
                workW = workW,
                workH = workH,
                pageIndex = pageIndex,
                textRect = textRect
            )
        }
        mergeOverlappingBubbles(rawBubbles)
    }

    internal fun expandTextRectToBubble(
        pixels: IntArray,
        workW: Int,
        workH: Int,
        pageIndex: Int,
        textRect: NormalizedRect
    ): DetectedBubble {
        val clampedText = textRect.clamped()
        val tx0 = (clampedText.left * (workW - 1)).roundToInt().coerceIn(0, workW - 1)
        val ty0 = (clampedText.top * (workH - 1)).roundToInt().coerceIn(0, workH - 1)
        val tx1 = (clampedText.right * (workW - 1)).roundToInt().coerceIn(tx0, workW - 1)
        val ty1 = (clampedText.bottom * (workH - 1)).roundToInt().coerceIn(ty0, workH - 1)
        val textW = (tx1 - tx0 + 1).coerceAtLeast(1)
        val textH = (ty1 - ty0 + 1).coerceAtLeast(1)

        val bg = estimateDominantInteriorColor(pixels, workW, workH, tx0, ty0, tx1, ty1)
        if (bg == null) {
            val fallback = padBorderlessTextRect(clampedText)
            return DetectedBubble(
                pageIndex = pageIndex,
                bounds = fallback,
                textBounds = clampedText,
                isBoxedOrBalloon = false,
                cornerStyle = BubbleCornerStyle.ROUNDED
            )
        }

        // First attempt with standard tolerance; if it leaks into background, retry tighter
        val attempt1 = floodFillBubbleInterior(
            pixels = pixels,
            workW = workW,
            workH = workH,
            tx0 = tx0,
            ty0 = ty0,
            tx1 = tx1,
            ty1 = ty1,
            bgR = bg.r,
            bgG = bg.g,
            bgB = bg.b,
            colorTolerance = 68,
            searchMultiplier = 1.9f
        )
        val fill = attempt1 ?: floodFillBubbleInterior(
            pixels = pixels,
            workW = workW,
            workH = workH,
            tx0 = tx0,
            ty0 = ty0,
            tx1 = tx1,
            ty1 = ty1,
            bgR = bg.r,
            bgG = bg.g,
            bgB = bg.b,
            colorTolerance = 38,
            searchMultiplier = 1.25f
        )

        if (fill == null) {
            val fallback = padBorderlessTextRect(clampedText)
            return DetectedBubble(
                pageIndex = pageIndex,
                bounds = fallback,
                textBounds = clampedText,
                isBoxedOrBalloon = false,
                cornerStyle = BubbleCornerStyle.ROUNDED
            )
        }

        // Include crisp border stroke & slight margin around the detected interior
        val rawW = (fill.maxX - fill.minX + 1).coerceAtLeast(1)
        val rawH = (fill.maxY - fill.minY + 1).coerceAtLeast(1)
        val borderPadX = max(3, (rawW * 0.045f).roundToInt()).coerceAtMost(9)
        val borderPadY = max(3, (rawH * 0.055f).roundToInt()).coerceAtMost(9)

        val finalMinX = min(fill.minX - borderPadX, tx0 - 2).coerceIn(0, workW - 1)
        val finalMinY = min(fill.minY - borderPadY, ty0 - 2).coerceIn(0, workH - 1)
        val finalMaxX = max(fill.maxX + borderPadX, tx1 + 2).coerceIn(finalMinX, workW - 1)
        val finalMaxY = max(fill.maxY + borderPadY, ty1 + 2).coerceIn(finalMinY, workH - 1)

        val bounds = NormalizedRect(
            left = finalMinX.toFloat() / (workW - 1).coerceAtLeast(1),
            top = finalMinY.toFloat() / (workH - 1).coerceAtLeast(1),
            right = finalMaxX.toFloat() / (workW - 1).coerceAtLeast(1),
            bottom = finalMaxY.toFloat() / (workH - 1).coerceAtLeast(1)
        ).clamped()

        return DetectedBubble(
            pageIndex = pageIndex,
            bounds = bounds,
            textBounds = clampedText,
            isBoxedOrBalloon = true,
            cornerStyle = fill.cornerStyle
        )
    }

    private data class DominantColor(
        val r: Int,
        val g: Int,
        val b: Int
    )

    private data class FloodFillResult(
        val minX: Int,
        val minY: Int,
        val maxX: Int,
        val maxY: Int,
        val cornerStyle: BubbleCornerStyle
    )

    private fun estimateDominantInteriorColor(
        pixels: IntArray,
        workW: Int,
        workH: Int,
        tx0: Int,
        ty0: Int,
        tx1: Int,
        ty1: Int
    ): DominantColor? {
        // Sample inside text box + 2px ring around text box; quantize to 16x16x16 bins (4096 max)
        val sx0 = (tx0 - 2).coerceIn(0, workW - 1)
        val sy0 = (ty0 - 2).coerceIn(0, workH - 1)
        val sx1 = (tx1 + 2).coerceIn(sx0, workW - 1)
        val sy1 = (ty1 + 2).coerceIn(sy0, workH - 1)

        val bins = HashMap<Int, IntArray>(32)
        var totalSamples = 0
        val step = if ((sx1 - sx0) * (sy1 - sy0) > 2500) 2 else 1

        var y = sy0
        while (y <= sy1) {
            val rowOff = y * workW
            var x = sx0
            while (x <= sx1) {
                val c = pixels[rowOff + x]
                val r = (c shr 16) and 0xFF
                val g = (c shr 8) and 0xFF
                val b = c and 0xFF
                val key = ((r shr 4) shl 8) or ((g shr 4) shl 4) or (b shr 4)
                val acc = bins.getOrPut(key) { IntArray(4) }
                acc[0]++
                acc[1] += r
                acc[2] += g
                acc[3] += b
                totalSamples++
                x += step
            }
            y += step
        }

        if (totalSamples == 0 || bins.isEmpty()) return null

        // Prefer brightest dominant bin among top-2 if comic lettering is dense, otherwise true mode
        val sorted = bins.entries.sortedByDescending { it.value[0] }
        val top = sorted.first().value
        if (top[0] * 100 < totalSamples * 28) {
            // Very noisy/photographic background behind text
            return null
        }

        val count = top[0].coerceAtLeast(1)
        val bgR = top[1] / count
        val bgG = top[2] / count
        val bgB = top[3] / count
        return DominantColor(bgR, bgG, bgB)
    }

    private fun floodFillBubbleInterior(
        pixels: IntArray,
        workW: Int,
        workH: Int,
        tx0: Int,
        ty0: Int,
        tx1: Int,
        ty1: Int,
        bgR: Int,
        bgG: Int,
        bgB: Int,
        colorTolerance: Int,
        searchMultiplier: Float
    ): FloodFillResult? {
        val textW = (tx1 - tx0 + 1).coerceAtLeast(1)
        val textH = (ty1 - ty0 + 1).coerceAtLeast(1)
        val padX = max(18, (textW * searchMultiplier).roundToInt()).coerceAtMost((workW * 0.30f).roundToInt())
        val padY = max(18, (textH * searchMultiplier).roundToInt()).coerceAtMost((workH * 0.28f).roundToInt())

        val winL = (tx0 - padX).coerceIn(0, workW - 1)
        val winT = (ty0 - padY).coerceIn(0, workH - 1)
        val winR = (tx1 + padX).coerceIn(winL, workW - 1)
        val winB = (ty1 + padY).coerceIn(winT, workH - 1)
        val winW = winR - winL + 1
        val winH = winB - winT + 1

        val visited = BooleanArray(winW * winH)
        val queue = IntArray(winW * winH)
        var head = 0
        var tail = 0

        fun matchesBg(px: Int, py: Int): Boolean {
            val c = pixels[py * workW + px]
            val r = (c shr 16) and 0xFF
            val g = (c shr 8) and 0xFF
            val b = c and 0xFF
            return abs(r - bgR) + abs(g - bgG) + abs(b - bgB) <= colorTolerance
        }

        fun enqueue(px: Int, py: Int) {
            val idx = (py - winT) * winW + (px - winL)
            if (!visited[idx]) {
                visited[idx] = true
                queue[tail++] = idx
            }
        }

        // Seed from matching pixels inside textRect so fill escapes across words/lines cleanly
        for (py in ty0..ty1) {
            for (px in tx0..tx1) {
                if (matchesBg(px, py)) {
                    enqueue(px, py)
                }
            }
        }
        if (tail == 0) return null

        var minX = tx0
        var minY = ty0
        var maxX = tx1
        var maxY = ty1
        var filledCount = 0
        var windowEdgeHits = 0

        while (head < tail) {
            val idx = queue[head++]
            val lx = idx % winW
            val ly = idx / winW
            val px = winL + lx
            val py = winT + ly

            filledCount++
            if (px < minX) minX = px
            if (px > maxX) maxX = px
            if (py < minY) minY = py
            if (py > maxY) maxY = py

            if (px == winL || px == winR || py == winT || py == winB) {
                windowEdgeHits++
            }

            if (lx > 0) {
                val nIdx = idx - 1
                if (!visited[nIdx] && matchesBg(px - 1, py)) {
                    visited[nIdx] = true
                    queue[tail++] = nIdx
                }
            }
            if (lx + 1 < winW) {
                val nIdx = idx + 1
                if (!visited[nIdx] && matchesBg(px + 1, py)) {
                    visited[nIdx] = true
                    queue[tail++] = nIdx
                }
            }
            if (ly > 0) {
                val nIdx = idx - winW
                if (!visited[nIdx] && matchesBg(px, py - 1)) {
                    visited[nIdx] = true
                    queue[tail++] = nIdx
                }
            }
            if (ly + 1 < winH) {
                val nIdx = idx + winW
                if (!visited[nIdx] && matchesBg(px, py + 1)) {
                    visited[nIdx] = true
                    queue[tail++] = nIdx
                }
            }
        }

        val filledW = maxX - minX + 1
        val filledH = maxY - minY + 1

        // Leak guard: if flood escaped into whole page margin or touched much of search window edge
        val maxWindowPerimeter = (winW + winH) * 2
        if (windowEdgeHits > maxWindowPerimeter * 0.25f) return null
        if (filledW > workW * 0.68f || filledH > workH * 0.52f) return null
        if (filledCount < 16) return null

        // Determine corner style (rectangular caption box vs rounded/oval speech balloon)
        val cornerSize = min(filledW, filledH).let { max(2, (it * 0.14f).roundToInt()).coerceAtMost(8) }
        var cornerTotal = 0
        var cornerFilled = 0
        for (cy in 0 until cornerSize) {
            for (cx in 0 until cornerSize) {
                val points = arrayOf(
                    (minX + cx) to (minY + cy),
                    (maxX - cx) to (minY + cy),
                    (minX + cx) to (maxY - cy),
                    (maxX - cx) to (maxY - cy)
                )
                for ((px, py) in points) {
                    if (px in winL..winR && py in winT..winB) {
                        cornerTotal++
                        if (visited[(py - winT) * winW + (px - winL)]) {
                            cornerFilled++
                        }
                    }
                }
            }
        }
        val cornerFillRatio = if (cornerTotal > 0) cornerFilled.toFloat() / cornerTotal else 0f
        val cornerStyle = if (cornerFillRatio >= 0.56f) {
            BubbleCornerStyle.RECTANGULAR
        } else {
            BubbleCornerStyle.ROUNDED
        }

        return FloodFillResult(
            minX = minX,
            minY = minY,
            maxX = maxX,
            maxY = maxY,
            cornerStyle = cornerStyle
        )
    }

    private fun padBorderlessTextRect(textRect: NormalizedRect): NormalizedRect {
        val padX = (textRect.width * 0.16f).coerceIn(0.015f, 0.045f)
        val padY = (textRect.height * 0.20f).coerceIn(0.012f, 0.040f)
        return textRect.padded(padX, padY)
    }

    private fun mergeOverlappingBubbles(bubbles: List<DetectedBubble>): List<DetectedBubble> {
        if (bubbles.size <= 1) return bubbles
        val result = mutableListOf<DetectedBubble>()
        val used = BooleanArray(bubbles.size)

        for (i in bubbles.indices) {
            if (used[i]) continue
            var cur = bubbles[i]
            used[i] = true
            var mergedAny = true
            while (mergedAny) {
                mergedAny = false
                for (j in bubbles.indices) {
                    if (used[j]) continue
                    val other = bubbles[j]
                    val iLeft = max(cur.bounds.left, other.bounds.left)
                    val iTop = max(cur.bounds.top, other.bounds.top)
                    val iRight = min(cur.bounds.right, other.bounds.right)
                    val iBottom = min(cur.bounds.bottom, other.bounds.bottom)
                    if (iRight > iLeft && iBottom > iTop) {
                        val interArea = (iRight - iLeft) * (iBottom - iTop)
                        val minArea = min(cur.bounds.area, other.bounds.area).coerceAtLeast(1e-6f)
                        val sameStyleMerge = cur.isBoxedOrBalloon && other.isBoxedOrBalloon && (interArea / minArea) >= 0.55f
                        val centerInside = cur.bounds.contains(other.bounds.centerX, other.bounds.centerY) &&
                            other.bounds.contains(cur.bounds.centerX, cur.bounds.centerY) &&
                            (interArea / minArea) >= 0.50f
                        if (sameStyleMerge || centerInside) {
                            cur = cur.copy(
                                bounds = NormalizedRect(
                                    left = min(cur.bounds.left, other.bounds.left),
                                    top = min(cur.bounds.top, other.bounds.top),
                                    right = max(cur.bounds.right, other.bounds.right),
                                    bottom = max(cur.bounds.bottom, other.bounds.bottom)
                                ).clamped(),
                                textBounds = NormalizedRect(
                                    left = min(cur.textBounds.left, other.textBounds.left),
                                    top = min(cur.textBounds.top, other.textBounds.top),
                                    right = max(cur.textBounds.right, other.textBounds.right),
                                    bottom = max(cur.textBounds.bottom, other.textBounds.bottom)
                                ).clamped()
                            )
                            used[j] = true
                            mergedAny = true
                        }
                    }
                }
            }
            result.add(cur)
        }
        return result
    }

    companion object {
        fun buildPageCacheKey(
            comicId: String,
            pageIndex: Int,
            width: Int,
            height: Int,
            isCleanScan: Boolean
        ): String = "$comicId#$pageIndex#${width}x${height}#clean=$isCleanScan"

        fun findBubbleAt(
            bubbles: List<DetectedBubble>,
            normX: Float,
            normY: Float,
            touchSlop: Float = 0.025f
        ): DetectedBubble? {
            if (bubbles.isEmpty()) return null
            // Prefer smallest enclosing bubble on direct hit
            val direct = bubbles
                .filter { it.bounds.contains(normX, normY) }
                .minByOrNull { it.bounds.area }
            if (direct != null) return direct

            // Otherwise check within touch slop, preferring closest center
            return bubbles
                .filter { it.bounds.padded(touchSlop, touchSlop).contains(normX, normY) }
                .minByOrNull { b ->
                    val dx = b.bounds.centerX - normX
                    val dy = b.bounds.centerY - normY
                    dx * dx + dy * dy
                }
        }
    }
}
