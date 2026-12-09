package com.example.data.vision

import android.graphics.Bitmap
import android.graphics.Color
import com.example.model.BubbleFocusStep
import com.example.model.ComicType
import com.example.model.DetectedBubble
import com.example.model.DetectedPanel
import com.example.model.NormalizedRect
import com.example.model.PageAnalysisResult
import com.example.model.ReadingDirection
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

class PanelAndBubbleDetector {

    suspend fun analyzePage(
        bitmap: Bitmap,
        pageIndex: Int,
        comicType: ComicType
    ): PageAnalysisResult = withContext(Dispatchers.Default) {
        val direction = comicType.readingDirection
        val origW = bitmap.width.coerceAtLeast(1)
        val origH = bitmap.height.coerceAtLeast(1)

        // Downscale to ~520px max dimension for fast, accurate layout analysis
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
        if (analysisBmp !== bitmap) {
            analysisBmp.recycle()
        }

        val luma = FloatArray(w * h)
        val sat = FloatArray(w * h)
        for (i in pixels.indices) {
            val c = pixels[i]
            val r = Color.red(c)
            val g = Color.green(c)
            val b = Color.blue(c)
            luma[i] = 0.299f * r + 0.587f * g + 0.114f * b
            val maxC = max(r, max(g, b))
            val minC = min(r, min(g, b))
            sat[i] = (maxC - minC).toFloat()
        }

        val gutterColor = estimateGutterColor(pixels, w, h)
        val contentMask = buildContentMask(pixels, luma, w, h, gutterColor)

        val rawPanels = detectPanelsRecursive(contentMask, w, h, direction)
        val panels = if (rawPanels.isEmpty()) {
            listOf(NormalizedRect(0f, 0f, 1f, 1f))
        } else {
            rawPanels
        }

        val detectedPanels = panels.mapIndexed { panelIdx, panelBounds ->
            val bubbles = detectSpeechBubblesInPanel(
                luma = luma,
                sat = sat,
                w = w,
                h = h,
                panelBounds = panelBounds,
                panelIndex = panelIdx,
                gutterLuma = gutterColor.luma,
                direction = direction
            )
            DetectedPanel(
                index = panelIdx,
                bounds = panelBounds,
                bubbles = bubbles
            )
        }

        val bubbleSteps = mutableListOf<BubbleFocusStep>()
        var globalStep = 0
        for (panel in detectedPanels) {
            for (bubble in panel.bubbles) {
                bubbleSteps.add(
                    BubbleFocusStep(
                        globalIndex = globalStep++,
                        panelIndex = panel.index,
                        panelBounds = panel.bounds,
                        bubbleBounds = bubble.bounds,
                        isFallbackZone = bubble.isFallbackZone
                    )
                )
            }
        }

        PageAnalysisResult(
            pageIndex = pageIndex,
            imageWidth = origW,
            imageHeight = origH,
            panels = detectedPanels,
            bubbleSteps = bubbleSteps,
            readingDirection = direction
        )
    }

    private data class GutterColor(
        val r: Int,
        val g: Int,
        val b: Int,
        val luma: Float
    )

    private fun estimateGutterColor(pixels: IntArray, w: Int, h: Int): GutterColor {
        val rs = ArrayList<Int>()
        val gs = ArrayList<Int>()
        val bs = ArrayList<Int>()
        val borderDepth = 3.coerceAtMost(min(w, h) / 4).coerceAtLeast(1)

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
        rs.sort()
        gs.sort()
        bs.sort()
        val mid = rs.size / 2
        val r = rs[mid]
        val g = gs[mid]
        val b = bs[mid]
        val l = 0.299f * r + 0.587f * g + 0.114f * b
        return GutterColor(r, g, b, l)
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
                val dr = abs(Color.red(c) - gutter.r)
                val dg = abs(Color.green(c) - gutter.g)
                val db = abs(Color.blue(c) - gutter.b)
                val colorDist = (dr + dg + db) / 3f

                val gx = if (x in 1 until w - 1) abs(luma[idx + 1] - luma[idx - 1]) else 0f
                val gy = if (y in 1 until h - 1) abs(luma[idx + w] - luma[idx - w]) else 0f
                val grad = gx + gy

                raw[idx] = colorDist > 26f || grad > 42f
            }
        }

        // Light despeckle: remove isolated single-pixel specks with 0 content neighbors
        val cleaned = BooleanArray(w * h)
        for (y in 1 until h - 1) {
            val rowOff = y * w
            for (x in 1 until w - 1) {
                val idx = rowOff + x
                if (!raw[idx]) continue
                val neighbors =
                    (if (raw[idx - 1]) 1 else 0) +
                        (if (raw[idx + 1]) 1 else 0) +
                        (if (raw[idx - w]) 1 else 0) +
                        (if (raw[idx + w]) 1 else 0)
                cleaned[idx] = neighbors >= 1
            }
        }
        return cleaned
    }

    private data class PixelBox(val left: Int, val top: Int, val right: Int, val bottom: Int) {
        val width: Int get() = right - left + 1
        val height: Int get() = bottom - top + 1
        val area: Int get() = width * height
    }

    private fun detectPanelsRecursive(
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
                if (box.width >= minPanelW / 2 && box.height >= minPanelH / 2) {
                    leafBoxes.add(box)
                }
                return
            }

            val hBands = findGutterSplitRanges(
                mask = mask,
                imgW = w,
                box = box,
                horizontal = true,
                minGutterThickness = minGutter,
                minChildSpan = minPanelH
            )
            val vBands = findGutterSplitRanges(
                mask = mask,
                imgW = w,
                box = box,
                horizontal = false,
                minGutterThickness = minGutter,
                minChildSpan = minPanelW
            )

            // Choose splitting axis: prefer clean horizontal tiers when both exist,
            // or vertical if only vertical cuts exist (handles tall sidebars cleanly)
            val splitHorizontal = when {
                hBands.size > 1 && vBands.size > 1 -> {
                    val hScore = hBands.sumOf { it.second }
                    val vScore = vBands.sumOf { it.second }
                    hScore >= (vScore * 0.7f).toInt()
                }
                hBands.size > 1 -> true
                vBands.size > 1 -> false
                else -> {
                    leafBoxes.add(box)
                    return
                }
            }

            if (splitHorizontal) {
                // Horizontal tiers are always ordered Top -> Bottom
                for ((range, _) in hBands) {
                    val sub = PixelBox(box.left, range.first, box.right, range.last)
                    val trimmed = trimBox(mask, w, h, sub)
                    if (trimmed != null && trimmed.width >= minPanelW / 2 && trimmed.height >= minPanelH / 2) {
                        splitNode(trimmed, depth + 1)
                    }
                }
            } else {
                // Vertical columns within a tier follow the reading direction:
                // RIGHT_TO_LEFT (Comic) -> reversed (rightmost first)
                // LEFT_TO_RIGHT (Manga) -> natural (leftmost first)
                val orderedBands = if (direction == ReadingDirection.RIGHT_TO_LEFT) {
                    vBands.asReversed()
                } else {
                    vBands
                }
                for ((range, _) in orderedBands) {
                    val sub = PixelBox(range.first, box.top, range.last, box.bottom)
                    val trimmed = trimBox(mask, w, h, sub)
                    if (trimmed != null && trimmed.width >= minPanelW / 2 && trimmed.height >= minPanelH / 2) {
                        splitNode(trimmed, depth + 1)
                    }
                }
            }
        }

        splitNode(root, 0)

        // Fallback connected-components pass if XY-cut couldn't split an overlapping/staggered page
        val finalBoxes = if (leafBoxes.size <= 1) {
            val ccBoxes = connectedComponentFallback(mask, w, h, minPanelW, minPanelH)
            if (ccBoxes.size > 1) {
                sortBoxesInReadingOrder(ccBoxes, direction)
            } else {
                leafBoxes
            }
        } else {
            leafBoxes
        }

        val padX = 0.012f
        val padY = 0.012f
        return finalBoxes
            .filter { it.width >= minPanelW / 2 && it.height >= minPanelH / 2 }
            .map { box ->
                NormalizedRect(
                    left = box.left.toFloat() / w.toFloat(),
                    top = box.top.toFloat() / h.toFloat(),
                    right = (box.right + 1).toFloat() / w.toFloat(),
                    bottom = (box.bottom + 1).toFloat() / h.toFloat()
                ).padded(padX, padY)
            }
    }

    /**
     * Returns pairs of (segment Range, total gutter width score) when at least 2 valid child spans exist.
     */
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
                for (x in box.left..box.right) {
                    if (mask[rowOff + x]) count++
                }
            } else {
                for (y in box.top..box.bottom) {
                    if (mask[y * imgW + pos]) count++
                }
            }
            density[i] = count.toFloat() / crossLen.toFloat()
        }

        // Identify gutter bands where content density <= 3.5%
        val gutterRuns = mutableListOf<IntRange>()
        var runStart = -1
        for (i in density.indices) {
            if (density[i] <= 0.035f) {
                if (runStart == -1) runStart = i
            } else {
                if (runStart != -1) {
                    val len = i - runStart
                    if (len >= minGutterThickness && runStart > 0 && i < density.size) {
                        gutterRuns.add((spanStart + runStart) until (spanStart + i))
                    }
                    runStart = -1
                }
            }
        }

        if (gutterRuns.isEmpty()) return emptyList()

        val segments = mutableListOf<Pair<IntRange, Int>>()
        var cursor = spanStart
        for (gutter in gutterRuns) {
            val segEnd = gutter.first - 1
            if (segEnd - cursor + 1 >= minChildSpan) {
                val remaining = spanEnd - (gutter.last + 1) + 1
                if (remaining >= minChildSpan) {
                    segments.add((cursor..segEnd) to (gutter.last - gutter.first + 1))
                    cursor = gutter.last + 1
                }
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
            var c = 0
            val off = y * imgW
            for (x in l..r) if (mask[off + x]) c++
            return c
        }

        fun colCount(x: Int): Int {
            var c = 0
            for (y in t..b) if (mask[y * imgW + x]) c++
            return c
        }

        val minRowPixels = max(2, ((r - l + 1) * 0.01f).roundToInt())
        while (t < b && rowCount(t) < minRowPixels) t++
        while (b > t && rowCount(b) < minRowPixels) b--

        val minColPixels = max(2, ((b - t + 1) * 0.01f).roundToInt())
        while (l < r && colCount(l) < minColPixels) l++
        while (r > l && colCount(r) < minColPixels) r--

        if (l >= r || t >= b) return null
        return PixelBox(l, t, r, b)
    }

    private fun connectedComponentFallback(
        mask: BooleanArray,
        w: Int,
        h: Int,
        minPanelW: Int,
        minPanelH: Int
    ): List<PixelBox> {
        // Coarse grid connected components (4x4 cell blocks) for robustness & speed
        val cell = 4
        val gw = (w + cell - 1) / cell
        val gh = (h + cell - 1) / cell
        val grid = BooleanArray(gw * gh)

        for (gy in 0 until gh) {
            val yStart = gy * cell
            val yEnd = min(h, yStart + cell)
            for (gx in 0 until gw) {
                val xStart = gx * cell
                val xEnd = min(w, xStart + cell)
                var hits = 0
                for (y in yStart until yEnd) {
                    val off = y * w
                    for (x in xStart until xEnd) {
                        if (mask[off + x]) hits++
                    }
                }
                grid[gy * gw + gx] = hits >= 2
            }
        }

        val visited = BooleanArray(gw * gh)
        val boxes = mutableListOf<PixelBox>()
        val queue = IntArray(gw * gh)

        for (i in grid.indices) {
            if (!grid[i] || visited[i]) continue
            var head = 0
            var tail = 0
            queue[tail++] = i
            visited[i] = true

            var minX = gw
            var maxX = 0
            var minY = gh
            var maxY = 0

            while (head < tail) {
                val cur = queue[head++]
                val cx = cur % gw
                val cy = cur / gw
                if (cx < minX) minX = cx
                if (cx > maxX) maxX = cx
                if (cy < minY) minY = cy
                if (cy > maxY) maxY = cy

                val neighbors = intArrayOf(
                    if (cx > 0) cur - 1 else -1,
                    if (cx + 1 < gw) cur + 1 else -1,
                    if (cy > 0) cur - gw else -1,
                    if (cy + 1 < gh) cur + gw else -1
                )
                for (n in neighbors) {
                    if (n >= 0 && grid[n] && !visited[n]) {
                        visited[n] = true
                        queue[tail++] = n
                    }
                }
            }

            val pxBox = PixelBox(
                left = (minX * cell).coerceIn(0, w - 1),
                top = (minY * cell).coerceIn(0, h - 1),
                right = ((maxX + 1) * cell - 1).coerceIn(0, w - 1),
                bottom = ((maxY + 1) * cell - 1).coerceIn(0, h - 1)
            )
            if (pxBox.width >= minPanelW && pxBox.height >= minPanelH) {
                boxes.add(pxBox)
            }
        }

        return boxes
    }

    private fun detectSpeechBubblesInPanel(
        luma: FloatArray,
        sat: FloatArray,
        w: Int,
        h: Int,
        panelBounds: NormalizedRect,
        panelIndex: Int,
        gutterLuma: Float,
        direction: ReadingDirection
    ): List<DetectedBubble> {
        val px0 = (panelBounds.left * w).roundToInt().coerceIn(0, w - 1)
        val py0 = (panelBounds.top * h).roundToInt().coerceIn(0, h - 1)
        val px1 = (panelBounds.right * w).roundToInt().coerceIn(px0, w - 1)
        val py1 = (panelBounds.bottom * h).roundToInt().coerceIn(py0, h - 1)

        val pw = px1 - px0 + 1
        val ph = py1 - py0 + 1
        if (pw < 24 || ph < 24) {
            return listOf(DetectedBubble(0, panelIndex, panelBounds, isFallbackZone = true))
        }

        // Bright low-saturation pixels inside the panel (candidate speech balloon interior)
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
        val minBubbleArea = max(140f, pageArea * 0.0035f)
        val maxBubbleArea = pageArea * 0.22f
        val minDim = max(14, min(w, h) / 36)

        val visited = BooleanArray(pw * ph)
        val queue = IntArray(pw * ph)
        val candidates = mutableListOf<PixelBox>()

        for (i in bright.indices) {
            if (!bright[i] || visited[i]) continue
            var head = 0
            var tail = 0
            queue[tail++] = i
            visited[i] = true

            var minX = pw
            var maxX = 0
            var minY = ph
            var maxY = 0
            var touchesOuterEdge = false

            while (head < tail) {
                val cur = queue[head++]
                val cx = cur % pw
                val cy = cur / pw
                if (cx == 0 || cx == pw - 1 || cy == 0 || cy == ph - 1) {
                    touchesOuterEdge = true
                }
                if (cx < minX) minX = cx
                if (cx > maxX) maxX = cx
                if (cy < minY) minY = cy
                if (cy > maxY) maxY = cy

                if (cx > 0 && bright[cur - 1] && !visited[cur - 1]) {
                    visited[cur - 1] = true
                    queue[tail++] = cur - 1
                }
                if (cx + 1 < pw && bright[cur + 1] && !visited[cur + 1]) {
                    visited[cur + 1] = true
                    queue[tail++] = cur + 1
                }
                if (cy > 0 && bright[cur - pw] && !visited[cur - pw]) {
                    visited[cur - pw] = true
                    queue[tail++] = cur - pw
                }
                if (cy + 1 < ph && bright[cur + pw] && !visited[cur + pw]) {
                    visited[cur + pw] = true
                    queue[tail++] = cur + pw
                }
            }

            // If the page has light gutters and this bright blob touches the panel edge & covers > 65% of panel,
            // it is likely the panel's white margin/background rather than a speech bubble.
            val bw = maxX - minX + 1
            val bh = maxY - minY + 1
            val boxArea = (bw * bh).toFloat()
            if (gutterLuma > 200f && touchesOuterEdge && boxArea > (pw * ph * 0.45f)) continue
            if (bw < minDim || bh < minDim) continue
            if (boxArea < minBubbleArea || boxArea > maxBubbleArea) continue

            val aspect = bw.toFloat() / bh.toFloat()
            if (aspect < 0.30f || aspect > 4.2f) continue

            val fillRatio = tail.toFloat() / boxArea
            if (fillRatio < 0.38f) continue

            // Check that the inner core contains dark dialogue lettering ink
            val innerL = minX + (bw * 0.14f).roundToInt()
            val innerR = maxX - (bw * 0.14f).roundToInt()
            val innerT = minY + (bh * 0.14f).roundToInt()
            val innerB = maxY - (bh * 0.14f).roundToInt()
            var darkCount = 0
            var innerTotal = 0
            for (y in innerT..innerB) {
                val imgOff = (py0 + y) * w + px0
                for (x in innerL..innerR) {
                    innerTotal++
                    if (luma[imgOff + x] < 130f) darkCount++
                }
            }
            val darkFraction = if (innerTotal > 0) darkCount.toFloat() / innerTotal.toFloat() else 0f
            if (darkFraction in 0.015f..0.52f) {
                candidates.add(
                    PixelBox(
                        left = px0 + minX,
                        top = py0 + minY,
                        right = px0 + maxX,
                        bottom = py0 + maxY
                    )
                )
            }
        }

        val merged = mergeNearbyBoxes(candidates)
        if (merged.isEmpty()) {
            // Fallback focus zones so Bubble Zoom always steps through silent/stylized panels smoothly
            val zones = buildFallbackZones(panelBounds, direction)
            return zones.mapIndexed { idx, rect ->
                DetectedBubble(
                    index = idx,
                    panelIndex = panelIndex,
                    bounds = rect,
                    isFallbackZone = true
                )
            }
        }

        val sorted = sortBoxesInReadingOrder(merged, direction)
        return sorted.mapIndexed { idx, box ->
            DetectedBubble(
                index = idx,
                panelIndex = panelIndex,
                bounds = NormalizedRect(
                    left = box.left.toFloat() / w.toFloat(),
                    top = box.top.toFloat() / h.toFloat(),
                    right = (box.right + 1).toFloat() / w.toFloat(),
                    bottom = (box.bottom + 1).toFloat() / h.toFloat()
                ).padded(0.014f, 0.014f),
                isFallbackZone = false
            )
        }
    }

    private fun buildFallbackZones(
        panelBounds: NormalizedRect,
        direction: ReadingDirection
    ): List<NormalizedRect> {
        // If panel is very large (e.g. splash or wide double-tier), split into 2 reading-ordered focus zones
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

    private fun mergeNearbyBoxes(boxes: List<PixelBox>): List<PixelBox> {
        if (boxes.size <= 1) return boxes
        val result = boxes.toMutableList()
        var mergedAny = true
        while (mergedAny) {
            mergedAny = false
            outer@ for (i in 0 until result.size) {
                for (j in i + 1 until result.size) {
                    val a = result[i]
                    val b = result[j]
                    val overlapX = min(a.right, b.right) - max(a.left, b.left)
                    val overlapY = min(a.bottom, b.bottom) - max(a.top, b.top)
                    if (overlapX > 0 && overlapY > 0) {
                        val interArea = overlapX * overlapY
                        val minArea = min(a.area, b.area)
                        if (interArea >= minArea * 0.25f) {
                            result[i] = PixelBox(
                                min(a.left, b.left),
                                min(a.top, b.top),
                                max(a.right, b.right),
                                max(a.bottom, b.bottom)
                            )
                            result.removeAt(j)
                            mergedAny = true
                            break@outer
                        }
                    }
                }
            }
        }
        return result
    }

    private fun sortBoxesInReadingOrder(
        boxes: List<PixelBox>,
        direction: ReadingDirection
    ): List<PixelBox> {
        if (boxes.size <= 1) return boxes
        val byTop = boxes.sortedBy { it.top }
        val rows = mutableListOf<MutableList<PixelBox>>()

        for (box in byTop) {
            val matchingRow = rows.firstOrNull { row ->
                val rowTop = row.minOf { it.top }
                val rowBottom = row.maxOf { it.bottom }
                val overlap = min(rowBottom, box.bottom) - max(rowTop, box.top)
                val minH = min(rowBottom - rowTop + 1, box.height)
                overlap >= (minH * 0.35f)
            }
            if (matchingRow != null) {
                matchingRow.add(box)
            } else {
                rows.add(mutableListOf(box))
            }
        }

        val ordered = mutableListOf<PixelBox>()
        for (row in rows) {
            val sortedRow = when (direction) {
                ReadingDirection.RIGHT_TO_LEFT -> row.sortedByDescending { (it.left + it.right) * 0.5f }
                ReadingDirection.LEFT_TO_RIGHT -> row.sortedBy { (it.left + it.right) * 0.5f }
            }
            ordered.addAll(sortedRow)
        }
        return ordered
    }

    companion object {
        /**
         * Pure helper exposed for unit testing directional sorting of normalized rects.
         */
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
