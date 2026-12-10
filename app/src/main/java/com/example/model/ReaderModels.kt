package com.example.model

enum class AppThemeMode(val label: String) {
    SYSTEM("System"),
    LIGHT("Light"),
    DARK("Dark")
}

const val SHOW_BUBBLE_ZOOM_MODE = false

enum class ReadingMode(val label: String, val shortLabel: String) {
    FULL_PAGE("Full Page", "Normal"),
    PANEL_BY_PANEL("Panel by Panel", "Guided View"),
    BUBBLE_ZOOM("Bubble Zoom", "Bubble Zoom")
}

enum class ReadingDirection(val arrowLabel: String, val description: String) {
    LEFT_TO_RIGHT("L→R", "Left to Right"),
    RIGHT_TO_LEFT("R→L", "Right to Left")
}

enum class ComicType(
    val label: String,
    val readingDirection: ReadingDirection
) {
    // Comic reads Left to Right; Manga reads Right to Left
    COMIC("Comic", ReadingDirection.LEFT_TO_RIGHT),
    MANGA("Manga", ReadingDirection.RIGHT_TO_LEFT)
}

enum class ArchiveFormat(val extension: String) {
    CBZ("CBZ"),
    CBR("CBR")
}

enum class PageTurnAnimation(val label: String, val description: String) {
    BOOK_FLIP("Book Page", "Page turns like a physical book"),
    NONE("None", "Instant page change")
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
    val isFallbackZone: Boolean = false,
    val isSpeechBalloon: Boolean = false
)

data class DetectedPanel(
    val index: Int,
    val bounds: NormalizedRect,
    val bubbles: List<DetectedBubble>
)

data class PanelFocusStep(
    val stepIndex: Int,
    val panelIndex: Int?,
    val bounds: NormalizedRect,
    val isFullPageOverview: Boolean,
    val bubbleBounds: NormalizedRect? = null,
    val bubbleNumberInPanel: Int? = null
)

data class BubbleFocusStep(
    val globalIndex: Int,
    val panelIndex: Int?,
    val bubbleNumber: Int?,
    val panelBounds: NormalizedRect,
    val bubbleBounds: NormalizedRect,
    val isFallbackZone: Boolean,
    val isFullPageOverview: Boolean = false
)

data class PageAnalysisResult(
    val pageIndex: Int,
    val imageWidth: Int,
    val imageHeight: Int,
    val panels: List<DetectedPanel>,
    val panelSteps: List<PanelFocusStep>,
    val bubbleSteps: List<BubbleFocusStep>,
    val readingDirection: ReadingDirection
)
