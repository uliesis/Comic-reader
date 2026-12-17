package com.example.model

import androidx.annotation.StringRes
import androidx.compose.runtime.Immutable
import com.example.R
import java.util.Locale

enum class AppLanguage(val tag: String, val nativeLabel: String) {
    ENGLISH("en", "English"),
    SPANISH("es", "Español");

    val locale: Locale
        get() = when (this) {
            ENGLISH -> Locale.ENGLISH
            SPANISH -> Locale("es")
        }
}

enum class AppThemeMode(
    val label: String,
    @StringRes val labelRes: Int
) {
    SYSTEM("System", R.string.theme_system),
    LIGHT("Light", R.string.theme_light),
    DARK("Dark", R.string.theme_dark)
}

enum class ReadingMode(
    val label: String,
    val shortLabel: String,
    @StringRes val labelRes: Int,
    @StringRes val shortLabelRes: Int
) {
    FULL_PAGE("Full Page", "Normal", R.string.mode_full_page, R.string.mode_full_page_short),
    PANEL_BY_PANEL("Panel by Panel", "Guided View", R.string.mode_panel_by_panel, R.string.mode_guided_view),
    BUBBLE_ZOOM("Bubble Zoom", "Bubbles", R.string.mode_bubble_zoom, R.string.mode_bubble_zoom_short),
    VERTICAL_SCROLL("Vertical Scroll", "Vertical", R.string.mode_vertical_scroll, R.string.mode_vertical_scroll_short)
}

enum class ReadingDirection(
    val arrowLabel: String,
    val description: String,
    @StringRes val descriptionRes: Int
) {
    LEFT_TO_RIGHT("L→R", "Left to Right", R.string.dir_ltr_desc),
    RIGHT_TO_LEFT("R→L", "Right to Left", R.string.dir_rtl_desc)
}

enum class ComicType(
    val label: String,
    val readingDirection: ReadingDirection,
    @StringRes val labelRes: Int,
    @StringRes val fullLabelRes: Int
) {
    // Comic reads Left to Right; Manga reads Right to Left; Webtoon reads vertically (L→R fallback)
    COMIC("Comic", ReadingDirection.LEFT_TO_RIGHT, R.string.type_comic_short, R.string.type_comic),
    MANGA("Manga", ReadingDirection.RIGHT_TO_LEFT, R.string.type_manga_short, R.string.type_manga),
    WEBTOON("Webtoon", ReadingDirection.LEFT_TO_RIGHT, R.string.type_webtoon_short, R.string.type_webtoon)
}

enum class ArchiveFormat(val extension: String) {
    CBZ("CBZ"),
    CBR("CBR"),
    PDF("PDF")
}

enum class PageTurnAnimation(
    val label: String,
    val description: String,
    @StringRes val labelRes: Int,
    @StringRes val descriptionRes: Int
) {
    CURVED_PAGE("Curved Page", "Flexible arched slide and curved book flip", R.string.page_turn_curved, R.string.page_turn_curved_desc),
    BOOK_FLIP("Book Page", "Page turns like a physical book", R.string.page_turn_book_flip, R.string.page_turn_book_flip_desc),
    NONE("None", "Instant page change", R.string.page_turn_none, R.string.page_turn_none_desc)
}

enum class PanelSwipeAction(
    val label: String,
    val description: String,
    @StringRes val labelRes: Int,
    @StringRes val descriptionRes: Int
) {
    CHANGE_PAGE("Change page", "Swipe switches directly to next or previous page", R.string.panel_swipe_change_page, R.string.panel_swipe_change_page_desc),
    CHANGE_PANEL("Change panel", "Swipe advances to next or previous panel", R.string.panel_swipe_change_panel, R.string.panel_swipe_change_panel_desc),
    DRAG_TO_PAN("Drag to pan in panel mode", "Drag moves the image freely inside the panel", R.string.panel_swipe_drag_to_pan, R.string.panel_swipe_drag_to_pan_desc)
}

enum class LibraryViewMode(
    val label: String,
    @StringRes val labelRes: Int
) {
    SERIES("Series", R.string.view_series),
    ALL("All", R.string.view_all)
}

enum class LibraryDisplayLayout {
    GRID,
    LIST
}

enum class FullPageFitMode(
    @StringRes val labelRes: Int,
    @StringRes val shortLabelRes: Int,
    @StringRes val descriptionRes: Int
) {
    FIT_PAGE(
        labelRes = R.string.reader_fit_page,
        shortLabelRes = R.string.reader_fit_page_short,
        descriptionRes = R.string.reader_fit_page_desc
    ),
    FIT_WIDTH(
        labelRes = R.string.reader_fit_width,
        shortLabelRes = R.string.reader_fit_width_short,
        descriptionRes = R.string.reader_fit_width_desc
    ),
    FIT_HEIGHT(
        labelRes = R.string.reader_fit_height,
        shortLabelRes = R.string.reader_fit_height_short,
        descriptionRes = R.string.reader_fit_height_desc
    )
}

@Immutable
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

@Immutable
data class DetectedPanel(
    val index: Int,
    val bounds: NormalizedRect
)

@Immutable
data class DetectedBubble(
    val index: Int,
    val bounds: NormalizedRect,
    val panelIndex: Int? = null
)

@Immutable
data class PanelFocusStep(
    val stepIndex: Int,
    val panelIndex: Int?,
    val bounds: NormalizedRect,
    val isFullPageOverview: Boolean
)

@Immutable
data class PageAnalysisResult(
    val pageIndex: Int,
    val imageWidth: Int,
    val imageHeight: Int,
    val panels: List<DetectedPanel>,
    val panelSteps: List<PanelFocusStep>,
    val readingDirection: ReadingDirection,
    val bubbles: List<DetectedBubble> = emptyList(),
    val bubbleSteps: List<PanelFocusStep> = emptyList()
)

@Immutable
data class PageIndexEntry(
    val entryName: String,
    val uncompressedSize: Long = -1L,
    val entryIndex: Int = -1
)
