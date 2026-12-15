package com.example

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color as AndroidColor
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import com.example.ui.reader.BookCurlScratchBuffers
import com.example.ui.reader.SpreadCurlVisual
import com.example.ui.reader.drawRealisticBookPageCurl
import com.example.ui.reader.drawRealisticBookSpreadCurl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class BookPageCurlTest {

    @Test
    fun drawRealisticBookPageCurl_rendersAcrossProgressAndDirectionsWithoutError() {
        val buffers = BookCurlScratchBuffers()
        val live = Bitmap.createBitmap(400, 600, Bitmap.Config.ARGB_8888).apply {
            eraseColor(AndroidColor.RED)
        }
        val next = Bitmap.createBitmap(400, 600, Bitmap.Config.ARGB_8888).apply {
            eraseColor(AndroidColor.BLUE)
        }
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
    fun drawRealisticBookPageCurl_rendersOpaqueTurningAndRevealedSidesAtMidTurn() {
        val buffers = BookCurlScratchBuffers()
        val live = Bitmap.createBitmap(400, 600, Bitmap.Config.ARGB_8888).apply {
            eraseColor(AndroidColor.rgb(220, 40, 40))
        }
        val next = Bitmap.createBitmap(400, 600, Bitmap.Config.ARGB_8888).apply {
            eraseColor(AndroidColor.rgb(40, 80, 220))
        }
        val out = Bitmap.createBitmap(1080, 1920, Bitmap.Config.ARGB_8888)
        val composeCanvas = androidx.compose.ui.graphics.Canvas(Canvas(out))
        val drawScope = CanvasDrawScope()

        drawScope.draw(
            density = Density(2f),
            layoutDirection = LayoutDirection.Ltr,
            canvas = composeCanvas,
            size = Size(1080f, 1920f)
        ) {
            drawRealisticBookPageCurl(
                buffers = buffers,
                boxW = 1080f,
                boxH = 1920f,
                progress = 0.25f,
                grabYFraction = 0.50f,
                movingRightToLeft = true,
                turningOnLeftSide = true,
                allowLiveViewportUnderneath = false,
                backgroundColor = Color.White,
                turningBitmap = live,
                underneathBitmap = next,
                liveBitmap = live
            )
        }

        // Far-left sample should show the turning page (red-dominant), far-right sample should show the revealed underneath page (blue-dominant)
        val leftPixel = out.getPixel(180, 960)
        val rightPixel = out.getPixel(980, 960)
        assertTrue(AndroidColor.red(leftPixel) > AndroidColor.blue(leftPixel))
        assertTrue(AndroidColor.blue(rightPixel) > AndroidColor.red(rightPixel))
        assertNotEquals(0, AndroidColor.alpha(leftPixel))
        assertNotEquals(0, AndroidColor.alpha(rightPixel))

        live.recycle()
        next.recycle()
        out.recycle()
    }

    @Test
    fun drawRealisticBookSpreadCurl_rendersBothSpreadPagesInLtrAndRtlWithoutError() {
        val buffers = BookCurlScratchBuffers()
        val p1 = Bitmap.createBitmap(400, 600, Bitmap.Config.ARGB_8888).apply { eraseColor(AndroidColor.RED) }
        val p2 = Bitmap.createBitmap(400, 600, Bitmap.Config.ARGB_8888).apply { eraseColor(AndroidColor.GREEN) }
        val p3 = Bitmap.createBitmap(400, 600, Bitmap.Config.ARGB_8888).apply { eraseColor(AndroidColor.BLUE) }
        val p4 = Bitmap.createBitmap(400, 600, Bitmap.Config.ARGB_8888).apply { eraseColor(AndroidColor.YELLOW) }
        val wide = Bitmap.createBitmap(1200, 700, Bitmap.Config.ARGB_8888).apply { eraseColor(AndroidColor.CYAN) }

        val spreadA = SpreadCurlVisual(p1, p2, isWideSinglePage = false)
        val spreadB = SpreadCurlVisual(p3, p4, isWideSinglePage = false)
        val soloCoverLtr = SpreadCurlVisual(null, p1, isWideSinglePage = false)
        val wideSpread = SpreadCurlVisual(wide, null, isWideSinglePage = true)

        val out = Bitmap.createBitmap(1920, 1080, Bitmap.Config.ARGB_8888)
        val composeCanvas = androidx.compose.ui.graphics.Canvas(Canvas(out))
        val drawScope = CanvasDrawScope()

        drawScope.draw(
            density = Density(2f),
            layoutDirection = LayoutDirection.Ltr,
            canvas = composeCanvas,
            size = Size(1920f, 1080f)
        ) {
            // 1. At start of Comic LTR spread turn (progress = 0.08f), BOTH pages of spreadA are visible while spreadB reveals on right
            drawRealisticBookSpreadCurl(
                buffers = buffers,
                boxW = 1920f,
                boxH = 1080f,
                progress = 0.08f,
                grabYFraction = 0.65f,
                movingRightToLeft = true,
                turningOnLeftSide = true,
                allowLiveViewportUnderneath = false,
                backgroundColor = Color.White,
                turningVisual = spreadA,
                underneathVisual = spreadB,
                liveVisual = spreadA
            )
        }
        // Left page (p1 = red) visible in left half; right page (p2 = green) still visible before crease near center-right
        val leftHalfPixel = out.getPixel(600, 540)
        val rightPagePixel = out.getPixel(1100, 540)
        assertTrue(AndroidColor.red(leftHalfPixel) > 150)
        assertTrue(AndroidColor.green(rightPagePixel) > 150)

        drawScope.draw(
            density = Density(2f),
            layoutDirection = LayoutDirection.Ltr,
            canvas = composeCanvas,
            size = Size(1920f, 1080f)
        ) {
            for (p in listOf(0f, 0.25f, 0.50f, 0.75f, 0.99f)) {
                // Manga RTL paired spread turn (left sheet lifts left-to-right)
                drawRealisticBookSpreadCurl(
                    buffers = buffers,
                    boxW = 1920f,
                    boxH = 1080f,
                    progress = p,
                    grabYFraction = 0.50f,
                    movingRightToLeft = false,
                    turningOnLeftSide = false,
                    allowLiveViewportUnderneath = false,
                    backgroundColor = Color(0xFF14161A),
                    turningVisual = spreadA,
                    underneathVisual = spreadB,
                    liveVisual = spreadA
                )
                // Cover solo spread -> paired spread
                drawRealisticBookSpreadCurl(
                    buffers = buffers,
                    boxW = 1920f,
                    boxH = 1080f,
                    progress = p,
                    grabYFraction = 0.74f,
                    movingRightToLeft = true,
                    turningOnLeftSide = true,
                    allowLiveViewportUnderneath = true,
                    backgroundColor = Color.White,
                    turningVisual = soloCoverLtr,
                    underneathVisual = spreadB,
                    liveVisual = soloCoverLtr
                )
                // Wide double-page spread -> paired spread
                drawRealisticBookSpreadCurl(
                    buffers = buffers,
                    boxW = 1920f,
                    boxH = 1080f,
                    progress = p,
                    grabYFraction = 0.74f,
                    movingRightToLeft = true,
                    turningOnLeftSide = true,
                    allowLiveViewportUnderneath = false,
                    backgroundColor = Color.White,
                    turningVisual = wideSpread,
                    underneathVisual = spreadB,
                    liveVisual = wideSpread
                )
            }
        }

        p1.recycle()
        p2.recycle()
        p3.recycle()
        p4.recycle()
        wide.recycle()
        out.recycle()
    }

    @Test
    fun drawRealisticBookSpreadCurl_comicLtr_backsideProgressivelyShowsDestinationLeftPageOpaque() {
        val buffers = BookCurlScratchBuffers()
        val p1 = Bitmap.createBitmap(400, 600, Bitmap.Config.ARGB_8888).apply { eraseColor(AndroidColor.rgb(220, 30, 30)) }
        val p2 = Bitmap.createBitmap(400, 600, Bitmap.Config.ARGB_8888).apply { eraseColor(AndroidColor.rgb(30, 200, 40)) }
        val p3 = Bitmap.createBitmap(400, 600, Bitmap.Config.ARGB_8888).apply { eraseColor(AndroidColor.rgb(30, 80, 230)) }
        val p4 = Bitmap.createBitmap(400, 600, Bitmap.Config.ARGB_8888).apply { eraseColor(AndroidColor.rgb(230, 210, 20)) }

        val spreadA = SpreadCurlVisual(p1, p2, isWideSinglePage = false)
        val spreadB = SpreadCurlVisual(p3, p4, isWideSinglePage = false)

        val out = Bitmap.createBitmap(1920, 1080, Bitmap.Config.ARGB_8888)
        val composeCanvas = androidx.compose.ui.graphics.Canvas(Canvas(out))
        val drawScope = CanvasDrawScope()

        // Fitted spread for 400x600 * 2 = 800x600 in 1920x1080 -> scale=1.8 -> pageW=1440, pageLeft=240, pageRight=1680
        // Check progressive reveal of p3 (BLUE) inside the flap at p = 0.25, 0.45, 0.65
        val sampleProgressAndX = listOf(
            0.25f to 1320, // foldX ~ 1384, flap spans left of foldX -> shows BLUE (not GREEN p2)
            0.45f to 1010, // foldX ~ 1068, flap spans ~600..1068 -> shows BLUE
            0.65f to 680   // foldX ~ 731, flap spans 240..731 -> shows BLUE
        )

        for ((prog, sampleX) in sampleProgressAndX) {
            out.eraseColor(AndroidColor.BLACK)
            drawScope.draw(
                density = Density(2f),
                layoutDirection = LayoutDirection.Ltr,
                canvas = composeCanvas,
                size = Size(1920f, 1080f)
            ) {
                drawRealisticBookSpreadCurl(
                    buffers = buffers,
                    boxW = 1920f,
                    boxH = 1080f,
                    progress = prog,
                    grabYFraction = 0.50f,
                    movingRightToLeft = true,
                    turningOnLeftSide = true,
                    allowLiveViewportUnderneath = false,
                    backgroundColor = Color.White,
                    turningVisual = spreadA,
                    underneathVisual = spreadB,
                    liveVisual = spreadA
                )
            }
            val flapPixel = out.getPixel(sampleX, 540)
            assertEquals("Expected opaque flap pixel at progress=$prog", 255, AndroidColor.alpha(flapPixel))
            assertTrue(
                "Expected destination left page (BLUE) on Comic LTR backside at progress=$prog, got r=${AndroidColor.red(flapPixel)} g=${AndroidColor.green(flapPixel)} b=${AndroidColor.blue(flapPixel)}",
                AndroidColor.blue(flapPixel) > 150 &&
                    AndroidColor.blue(flapPixel) > AndroidColor.red(flapPixel) + 80 &&
                    AndroidColor.blue(flapPixel) > AndroidColor.green(flapPixel) + 60
            )
        }

        p1.recycle()
        p2.recycle()
        p3.recycle()
        p4.recycle()
        out.recycle()
    }

    @Test
    fun drawRealisticBookSpreadCurl_mangaRtl_backsideProgressivelyShowsDestinationRightPageOpaque() {
        val buffers = BookCurlScratchBuffers()
        val p2 = Bitmap.createBitmap(400, 600, Bitmap.Config.ARGB_8888).apply { eraseColor(AndroidColor.rgb(30, 200, 40)) }
        val p1 = Bitmap.createBitmap(400, 600, Bitmap.Config.ARGB_8888).apply { eraseColor(AndroidColor.rgb(220, 30, 30)) }
        val p4 = Bitmap.createBitmap(400, 600, Bitmap.Config.ARGB_8888).apply { eraseColor(AndroidColor.rgb(230, 210, 20)) }
        val p3 = Bitmap.createBitmap(400, 600, Bitmap.Config.ARGB_8888).apply { eraseColor(AndroidColor.rgb(30, 80, 230)) }

        val spreadA = SpreadCurlVisual(p2, p1, isWideSinglePage = false)
        val spreadB = SpreadCurlVisual(p4, p3, isWideSinglePage = false)

        val out = Bitmap.createBitmap(1920, 1080, Bitmap.Config.ARGB_8888)
        val composeCanvas = androidx.compose.ui.graphics.Canvas(Canvas(out))
        val drawScope = CanvasDrawScope()

        // Fitted spread: pageLeft=240, pageRight=1680. Manga RTL sweeps left-to-right; flap extends RIGHT of foldX showing p3 (BLUE)
        val sampleProgressAndX = listOf(
            0.25f to 600,  // foldX ~ 536, flap extends right -> shows BLUE (not GREEN/YELLOW)
            0.45f to 910,  // foldX ~ 852, flap spans ~852..1350 -> shows BLUE
            0.65f to 1240  // foldX ~ 1189, flap spans 1189..1680 -> shows BLUE
        )

        for ((prog, sampleX) in sampleProgressAndX) {
            out.eraseColor(AndroidColor.BLACK)
            drawScope.draw(
                density = Density(2f),
                layoutDirection = LayoutDirection.Ltr,
                canvas = composeCanvas,
                size = Size(1920f, 1080f)
            ) {
                drawRealisticBookSpreadCurl(
                    buffers = buffers,
                    boxW = 1920f,
                    boxH = 1080f,
                    progress = prog,
                    grabYFraction = 0.50f,
                    movingRightToLeft = false,
                    turningOnLeftSide = false,
                    allowLiveViewportUnderneath = false,
                    backgroundColor = Color.White,
                    turningVisual = spreadA,
                    underneathVisual = spreadB,
                    liveVisual = spreadA
                )
            }
            val flapPixel = out.getPixel(sampleX, 540)
            assertEquals("Expected opaque flap pixel at progress=$prog", 255, AndroidColor.alpha(flapPixel))
            assertTrue(
                "Expected destination right page (BLUE) on Manga RTL backside at progress=$prog, got r=${AndroidColor.red(flapPixel)} g=${AndroidColor.green(flapPixel)} b=${AndroidColor.blue(flapPixel)}",
                AndroidColor.blue(flapPixel) > 150 &&
                    AndroidColor.blue(flapPixel) > AndroidColor.red(flapPixel) + 80 &&
                    AndroidColor.blue(flapPixel) > AndroidColor.green(flapPixel) + 60
            )
        }

        p2.recycle()
        p1.recycle()
        p4.recycle()
        p3.recycle()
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
