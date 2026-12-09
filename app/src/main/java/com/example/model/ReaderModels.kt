package com.example.model

enum class ReadingMode(val label: String, val shortLabel: String) {
    PANEL_BY_PANEL("Panel by Panel", "Guided View"),
    BUBBLE_ZOOM("Bubble Zoom", "Bubble Zoom")
}

enum class ReadingDirection(val arrowLabel: String, val description: String) {
    RIGHT_TO_LEFT("R→L", "Right to Left"),
    LEFT_TO_RIGHT("L→R", "Left to Right")
}

enum class ComicType(
    val label: String,
    val readingDirection: ReadingDirection
) {
    // Per specification: right to left for comics, left to right for manga
    COMIC("Comic", ReadingDirection.RIGHT_TO_LEFT),
    MANGA("Manga", ReadingDirection.LEFT_TO_RIGHT)
}

enum class ArchiveFormat(val extension: String) {
    CBZ("CBZ"),
    CBR("CBR")
}

data class NormalizedRect(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float
) {
    val width: Float get() = (right - left).coerceAtLeast(0f)
    val height: Float get() = (bottom - top).coerceAtLeast(0f)
    val centerX: Float get() = (left + right) * 0.5f
    val centerY: Float get() = (top + bottom) * 0.5f
    val area: Float get() = width * height

    fun contains(x: Float, y: Float): Boolean {
        return x in left..right && y in top..bottom
    }

    fun clamped(): NormalizedRect {
        val l = left.coerceIn(0f, 1f)
        val t = top.coerceIn(0f, 1f)
        val r = right.coerceIn(l, 1f)
        val b = bottom.coerceIn(t, 1f)
        return NormalizedRect(l, t, r, b)
    }

    fun padded(padX: Float, padY: Float): NormalizedRect {
        return NormalizedRect(
            left = (left - padX).coerceIn(0f, 1f),
            top = (top - padY).coerceIn(0f, 1f),
            right = (right + padX).coerceIn(0f, 1f),
            bottom = (bottom + padY).coerceIn(0f, 1f)
        )
    }
}

data class DetectedBubble(
    val index: Int,
    val panelIndex: Int,
    val bounds: NormalizedRect,
    val isFallbackZone: Boolean = false
)

data class DetectedPanel(
    val index: Int,
    val bounds: NormalizedRect,
    val bubbles: List<DetectedBubble>
)

data class BubbleFocusStep(
    val globalIndex: Int,
    val panelIndex: Int,
    val panelBounds: NormalizedRect,
    val bubbleBounds: NormalizedRect,
    val isFallbackZone: Boolean
)

data class PageAnalysisResult(
    val pageIndex: Int,
    val imageWidth: Int,
    val imageHeight: Int,
    val panels: List<DetectedPanel>,
    val bubbleSteps: List<BubbleFocusStep>,
    val readingDirection: ReadingDirection
)
