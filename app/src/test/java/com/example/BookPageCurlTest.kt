package com.example

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import com.example.ui.reader.BookCurlScratchBuffers
import com.example.ui.reader.drawRealisticBookPageCurl
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class BookPageCurlTest {

    @Test
    fun drawRealisticBookPageCurl_rendersAcrossProgressAndDirectionsWithoutError() {
        val buffers = BookCurlScratchBuffers()
        val live = Bitmap.createBitmap(400, 600, Bitmap.Config.ARGB_8888)
        val next = Bitmap.createBitmap(400, 600, Bitmap.Config.ARGB_8888)
        val out = Bitmap.createBitmap(1080, 1920, Bitmap.Config.ARGB_8888)
        val nativeCanvas = Canvas(out)
        val composeCanvas = androidx.compose.ui.graphics.Canvas(nativeCanvas)
        val drawScope = CanvasDrawScope()

        val progresses = listOf(0f, 0.25f, 0.50f, 0.75f, 0.99f)
        val grabs = listOf(0.10f, 0.50f, 0.90f)
        val dirs = listOf(true, false)

        drawScope.draw(
            density = Density(2f),
            layoutDirection = LayoutDirection.Ltr,
            canvas = composeCanvas,
            size = Size(1080f, 1920f)
        ) {
            for (rtl in dirs) {
                for (leftSide in dirs) {
                    for (grab in grabs) {
                        for (p in progresses) {
                            drawRealisticBookPageCurl(
                                buffers = buffers,
                                boxW = 1080f,
                                boxH = 1920f,
                                progress = p,
                                grabYFraction = grab,
                                movingRightToLeft = rtl,
                                turningOnLeftSide = leftSide,
                                allowLiveViewportUnderneath = false,
                                backgroundColor = Color.White,
                                turningBitmap = live,
                                underneathBitmap = next,
                                liveBitmap = live
                            )
                        }
                    }
                }
            }
        }

        // Mask paint must adopt the active reader background color (white/light, dark, or e-ink)
        assertEquals(Color.White.toArgb(), buffers.bgMaskPaint.color)

        live.recycle()
        next.recycle()
        out.recycle()
    }

    @Test
    fun drawRealisticBookPageCurl_handlesRecycledAndNullBitmapsSafely() {
        val buffers = BookCurlScratchBuffers()
        val live = Bitmap.createBitmap(200, 300, Bitmap.Config.ARGB_8888)
        val recycled = Bitmap.createBitmap(200, 300, Bitmap.Config.ARGB_8888).apply { recycle() }
        val out = Bitmap.createBitmap(540, 960, Bitmap.Config.ARGB_8888)
        val composeCanvas = androidx.compose.ui.graphics.Canvas(Canvas(out))
        val drawScope = CanvasDrawScope()

        drawScope.draw(
            density = Density(2f),
            layoutDirection = LayoutDirection.Ltr,
            canvas = composeCanvas,
            size = Size(540f, 960f)
        ) {
            drawRealisticBookPageCurl(
                buffers = buffers,
                boxW = 540f,
                boxH = 960f,
                progress = 0.5f,
                grabYFraction = 0.5f,
                movingRightToLeft = true,
                turningOnLeftSide = true,
                allowLiveViewportUnderneath = true,
                backgroundColor = Color(0xFF14161A),
                turningBitmap = recycled,
                underneathBitmap = null,
                liveBitmap = live
            )
            // Also verify no crash when even liveBitmap is recycled
            drawRealisticBookPageCurl(
                buffers = buffers,
                boxW = 540f,
                boxH = 960f,
                progress = 0.5f,
                grabYFraction = 0.5f,
                movingRightToLeft = true,
                turningOnLeftSide = true,
                allowLiveViewportUnderneath = true,
                backgroundColor = Color.White,
                turningBitmap = recycled,
                underneathBitmap = recycled,
                liveBitmap = recycled
            )
        }

        live.recycle()
        out.recycle()
    }
}
