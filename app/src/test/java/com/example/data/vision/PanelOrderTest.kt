package com.example.data.vision

import com.example.model.ComicType
import com.example.model.NormalizedRect
import com.example.model.ReadingDirection
import org.junit.Assert.assertEquals
import org.junit.Test

class PanelOrderTest {

    @Test
    fun comicType_usesRightToLeftDirection() {
        assertEquals(ReadingDirection.RIGHT_TO_LEFT, ComicType.COMIC.readingDirection)
    }

    @Test
    fun mangaType_usesLeftToRightDirection() {
        assertEquals(ReadingDirection.LEFT_TO_RIGHT, ComicType.MANGA.readingDirection)
    }

    @Test
    fun sortNormalizedRects_ordersComicRightToLeft_andMangaLeftToRight() {
        val topLeft = NormalizedRect(0.05f, 0.05f, 0.45f, 0.45f)
        val topRight = NormalizedRect(0.55f, 0.05f, 0.95f, 0.45f)
        val bottomLeft = NormalizedRect(0.05f, 0.52f, 0.45f, 0.95f)
        val bottomRight = NormalizedRect(0.55f, 0.52f, 0.95f, 0.95f)
        val input = listOf(topLeft, bottomRight, bottomLeft, topRight)

        val comicOrder = PanelAndBubbleDetector.sortNormalizedRects(
            input,
            ComicType.COMIC.readingDirection
        )
        assertEquals(listOf(topRight, topLeft, bottomRight, bottomLeft), comicOrder)

        val mangaOrder = PanelAndBubbleDetector.sortNormalizedRects(
            input,
            ComicType.MANGA.readingDirection
        )
        assertEquals(listOf(topLeft, topRight, bottomLeft, bottomRight), mangaOrder)
    }
}
