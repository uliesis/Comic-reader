package com.example.ui.reader

import androidx.compose.runtime.Immutable
import com.example.model.ComicType
import com.example.model.NormalizedRect
import com.example.model.PageAnalysisResult
import com.example.model.PanelFocusStep
import com.example.model.ReadingDirection

/**
 * Represents one visual spread slot in 2-page Landscape Horizontal mode.
 *
 * Rules:
 * - Page 0 (cover) ALWAYS stands alone: right slot for Western Comic (LTR), left slot for Manga (RTL).
 * - A wide double-page image (width / height > 1.3f) ALWAYS occupies a full spread alone ([isWideSinglePage] = true),
 *   rendered complete and centered with ContentScale.Fit across both sides without splitting in either Full Page or Panel-by-Panel mode.
 * - Normal pages pair sequentially in reading order: (1, 2), (3, 4), ...; any trailing odd page stands alone.
 */
@Immutable
data class SpreadSlot(
    val spreadIndex: Int,
    /** Page indices in reading order (1 element for solo cover/wide/odd-last, 2 elements for paired spread). */
    val readingOrderPages: List<Int>,
    /** Page index rendered in the LEFT slot of the horizontal book, or null if empty half. */
    val leftPageIndex: Int?,
    /** Page index rendered in the RIGHT slot of the horizontal book, or null if empty half. */
    val rightPageIndex: Int?,
    /** True when this slot is a single wide double-page image (width / height > 1.3). */
    val isWideSinglePage: Boolean = false,
    /** True when this solo normal page is unpaired specifically because the next page is a wide double-page (> 1.3). */
    val isPrecedingWideDoublePage: Boolean = false
) {
    val primaryPageIndex: Int get() = readingOrderPages.first()
    val secondaryPageIndex: Int? get() = readingOrderPages.getOrNull(1)
    val isPaired: Boolean get() = readingOrderPages.size == 2
    val hasFillerOnLeft: Boolean get() = isPrecedingWideDoublePage && leftPageIndex == null && rightPageIndex != null
    val hasFillerOnRight: Boolean get() = isPrecedingWideDoublePage && rightPageIndex == null && leftPageIndex != null
}

/**
 * One Panel-by-Panel focus step mapped onto a 2-page spread coordinate space [0..1] x [0..1].
 */
@Immutable
data class SpreadPanelStep(
    val spreadStepIndex: Int,
    /** Original 0-based page index in the comic archive. */
    val sourcePageIndex: Int,
    /** Original 0-based step index inside [sourcePageIndex]'s [PageAnalysisResult.panelSteps]. */
    val sourceStepIndex: Int,
    /** Panel index on [sourcePageIndex], or null for full-page/spread overview. */
    val panelIndex: Int?,
    /** Normalized bounds inside the combined spread canvas [0..1] x [0..1]. */
    val spreadBounds: NormalizedRect,
    val isFullPageOverview: Boolean,
    /** Normalized bounds inside the original [sourcePageIndex] image [0..1] x [0..1]. */
    val pageBounds: NormalizedRect = spreadBounds
)

object SpreadLayoutCalculator {

    const val WIDE_SPREAD_ASPECT_THRESHOLD = 1.3f

    fun isWideSpreadDimensions(width: Int, height: Int): Boolean {
        if (width <= 0 || height <= 0) return false
        return width.toFloat() / height.toFloat() > WIDE_SPREAD_ASPECT_THRESHOLD
    }

    /**
     * Computes all [SpreadSlot]s for a book of [pageCount] pages, honoring cover solo placement,
     * [widePageIndices] solo spreads, and [comicType] reading direction (LTR vs RTL).
     */
    fun buildSpreads(
        pageCount: Int,
        comicType: ComicType,
        widePageIndices: Set<Int> = emptySet()
    ): List<SpreadSlot> {
        if (pageCount <= 0) return emptyList()
        val isRtl = comicType.readingDirection == ReadingDirection.RIGHT_TO_LEFT
        val spreads = ArrayList<SpreadSlot>((pageCount / 2) + 2)

        // Page 0 (cover) ALWAYS stands alone: right for Western Comic (LTR), left for Manga (RTL)
        val coverWide = 0 in widePageIndices
        spreads.add(
            SpreadSlot(
                spreadIndex = 0,
                readingOrderPages = listOf(0),
                leftPageIndex = if (coverWide || isRtl) 0 else null,
                rightPageIndex = if (coverWide || !isRtl) 0 else null,
                isWideSinglePage = coverWide
            )
        )

        var p = 1
        while (p < pageCount) {
            if (p in widePageIndices) {
                spreads.add(
                    SpreadSlot(
                        spreadIndex = spreads.size,
                        readingOrderPages = listOf(p),
                        leftPageIndex = p,
                        rightPageIndex = p,
                        isWideSinglePage = true
                    )
                )
                p += 1
            } else if (p + 1 < pageCount && (p + 1) !in widePageIndices) {
                val first = p
                val second = p + 1
                spreads.add(
                    SpreadSlot(
                        spreadIndex = spreads.size,
                        readingOrderPages = listOf(first, second),
                        leftPageIndex = if (isRtl) second else first,
                        rightPageIndex = if (isRtl) first else second,
                        isWideSinglePage = false
                    )
                )
                p += 2
            } else {
                // Odd trailing page (or page right before a wide double-page) stands alone on the leading side
                val followedByWideDouble = (p + 1 < pageCount) && ((p + 1) in widePageIndices)
                spreads.add(
                    SpreadSlot(
                        spreadIndex = spreads.size,
                        readingOrderPages = listOf(p),
                        leftPageIndex = if (isRtl) null else p,
                        rightPageIndex = if (isRtl) p else null,
                        isWideSinglePage = false,
                        isPrecedingWideDoublePage = followedByWideDouble
                    )
                )
                p += 1
            }
        }
        return spreads
    }

    fun findSpreadForPage(
        pageIndex: Int,
        pageCount: Int,
        comicType: ComicType,
        widePageIndices: Set<Int> = emptySet()
    ): SpreadSlot? {
        val spreads = buildSpreads(pageCount, comicType, widePageIndices)
        if (spreads.isEmpty()) return null
        val clamped = pageIndex.coerceIn(0, pageCount - 1)
        return spreads.firstOrNull { clamped in it.readingOrderPages } ?: spreads.first()
    }

    /**
     * Maps normalized bounds [0..1] on a single page into the combined spread space [0..1]:
     * - For a wide single page or solo single-image canvas: identity.
     * - For a 2-slot spread where [pageSlotIsLeft] is true: x maps into [0.0, leftWeight].
     * - For a 2-slot spread where [pageSlotIsLeft] is false: x maps into [leftWeight, 1.0].
     */
    fun mapPageRectToSpread(
        rect: NormalizedRect,
        pageSlotIsLeft: Boolean,
        leftSlotFraction: Float = 0.5f
    ): NormalizedRect {
        val leftW = leftSlotFraction.coerceIn(0.1f, 0.9f)
        val rightW = 1f - leftW
        return if (pageSlotIsLeft) {
            NormalizedRect(
                left = rect.left * leftW,
                top = rect.top,
                right = rect.right * leftW,
                bottom = rect.bottom
            ).clamped()
        } else {
            NormalizedRect(
                left = leftW + rect.left * rightW,
                top = rect.top,
                right = leftW + rect.right * rightW,
                bottom = rect.bottom
            ).clamped()
        }
    }

    /**
     * Builds the ordered Panel-by-Panel sequence across a [SpreadSlot]:
     * - For a wide single page: treats it as one single full page (NO splitting).
     * - For a solo cover/odd page: uses that page's panel steps placed in its side slot.
     * - For a paired 2-page spread: plays all panels of the first page in reading order,
     *   then all panels of the second page in reading order (LTR for Comic, RTL for Manga).
     *   Leading overview step shows the whole spread once.
     */
    fun buildSpreadPanelSteps(
        spread: SpreadSlot,
        primaryAnalysis: PageAnalysisResult?,
        secondaryAnalysis: PageAnalysisResult?,
        leftSlotFraction: Float = 0.5f,
        stepsSelector: (PageAnalysisResult) -> List<PanelFocusStep> = { it.panelSteps },
        includeTrailingOverview: Boolean = false
    ): List<SpreadPanelStep> {
        val steps = ArrayList<SpreadPanelStep>()
        val fullSpreadRect = NormalizedRect(0f, 0f, 1f, 1f)

        // Wide single page in guided mode: NEVER split into two pages!
        if (spread.isWideSinglePage) {
            val pageSteps = primaryAnalysis?.let(stepsSelector).orEmpty()
            if (pageSteps.isEmpty()) {
                return listOf(
                    SpreadPanelStep(
                        spreadStepIndex = 0,
                        sourcePageIndex = spread.primaryPageIndex,
                        sourceStepIndex = 0,
                        panelIndex = null,
                        spreadBounds = fullSpreadRect,
                        isFullPageOverview = true,
                        pageBounds = fullSpreadRect
                    )
                )
            }
            pageSteps.forEachIndexed { idx, step ->
                steps.add(
                    SpreadPanelStep(
                        spreadStepIndex = idx,
                        sourcePageIndex = spread.primaryPageIndex,
                        sourceStepIndex = idx,
                        panelIndex = step.panelIndex,
                        spreadBounds = step.bounds,
                        isFullPageOverview = step.isFullPageOverview,
                        pageBounds = step.bounds
                    )
                )
            }
            return steps
        }

        // Start with spread overview step
        steps.add(
            SpreadPanelStep(
                spreadStepIndex = 0,
                sourcePageIndex = spread.primaryPageIndex,
                sourceStepIndex = 0,
                panelIndex = null,
                spreadBounds = fullSpreadRect,
                isFullPageOverview = true,
                pageBounds = fullSpreadRect
            )
        )

        fun appendPageSteps(pageIndex: Int, analysis: PageAnalysisResult?) {
            val pageSteps: List<PanelFocusStep> = analysis?.let(stepsSelector).orEmpty()
            val isLeft = spread.leftPageIndex == pageIndex
            // Skip overview steps so spread overview appears only at start (and optional trailing overview)
            val panelOnly = pageSteps.filter { !it.isFullPageOverview }
            if (panelOnly.isEmpty()) {
                if (!includeTrailingOverview) {
                    val halfRect = mapPageRectToSpread(fullSpreadRect, isLeft, leftSlotFraction)
                    steps.add(
                        SpreadPanelStep(
                            spreadStepIndex = steps.size,
                            sourcePageIndex = pageIndex,
                            sourceStepIndex = 0,
                            panelIndex = null,
                            spreadBounds = halfRect,
                            isFullPageOverview = false,
                            pageBounds = fullSpreadRect
                        )
                    )
                }
                return
            }
            for (step in panelOnly) {
                val mapped = mapPageRectToSpread(step.bounds, isLeft, leftSlotFraction)
                steps.add(
                    SpreadPanelStep(
                        spreadStepIndex = steps.size,
                        sourcePageIndex = pageIndex,
                        sourceStepIndex = step.stepIndex,
                        panelIndex = step.panelIndex,
                        spreadBounds = mapped,
                        isFullPageOverview = step.isFullPageOverview,
                        pageBounds = step.bounds
                    )
                )
            }
        }

        // Reading order: primaryPage first, then secondaryPage (handles both Comic LTR and Manga RTL)
        appendPageSteps(spread.primaryPageIndex, primaryAnalysis)
        spread.secondaryPageIndex?.let { secPage ->
            appendPageSteps(secPage, secondaryAnalysis)
        }
        if (includeTrailingOverview && steps.size > 1) {
            steps.add(
                SpreadPanelStep(
                    spreadStepIndex = steps.size,
                    sourcePageIndex = spread.secondaryPageIndex ?: spread.primaryPageIndex,
                    sourceStepIndex = (secondaryAnalysis ?: primaryAnalysis)?.let(stepsSelector)?.lastIndex ?: 0,
                    panelIndex = null,
                    spreadBounds = fullSpreadRect,
                    isFullPageOverview = true,
                    pageBounds = fullSpreadRect
                )
            )
        }
        return steps
    }

    /**
     * Given a target (pageIndex, stepIndexOnPage) when rotating from Portrait -> Landscape,
     * finds the exact matching spread step index so orientation changes never lose the active panel.
     */
    fun findSpreadStepIndexForPageStep(
        spreadSteps: List<SpreadPanelStep>,
        pageIndex: Int,
        stepIndexOnPage: Int
    ): Int {
        if (spreadSteps.isEmpty()) return 0
        val exact = spreadSteps.indexOfFirst {
            it.sourcePageIndex == pageIndex && it.sourceStepIndex == stepIndexOnPage
        }
        if (exact >= 0) return exact
        val samePage = spreadSteps.indexOfFirst { it.sourcePageIndex == pageIndex }
        return if (samePage >= 0) samePage else 0
    }
}
