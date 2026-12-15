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
    fun drawRealisticBookSpreadCurl_comicLtr_turnsRightLeafAroundSpineWithFullBacksideAndStationaryLeftPage() {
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

        // Fitted spread for 800x600 in 1920x1080 -> pageLeft=240, spineX=960, pageRight=1680 (halfW=720)
        // 1. At p = 0.25: stationary left page (p1=RED) stays visible at x=600;
        //    right page p4 (YELLOW) uncovers at outer right x=1580; backside flap shows p3 (BLUE) at x=1340.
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
                progress = 0.25f,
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
        val stationaryLeft = out.getPixel(600, 540)
        assertTrue("Expected stationary left page (RED) at p=0.25", AndroidColor.red(stationaryLeft) > 150 && AndroidColor.red(stationaryLeft) > AndroidColor.blue(stationaryLeft) + 80)
        val uncoveredRight = out.getPixel(1580, 540)
        assertTrue("Expected uncovered destination right page (YELLOW) at p=0.25", AndroidColor.red(uncoveredRight) > 150 && AndroidColor.green(uncoveredRight) > 150 && AndroidColor.blue(uncoveredRight) < 80)
        val earlyFlap = out.getPixel(1340, 540)
        assertEquals(255, AndroidColor.alpha(earlyFlap))
        assertTrue("Expected destination left page (BLUE) in early flap at p=0.25", AndroidColor.blue(earlyFlap) > 150 && AndroidColor.blue(earlyFlap) > AndroidColor.red(earlyFlap) + 80)

        // 2. At p = 0.70: full half-screen width flap spans ~280..960 showing p3 (BLUE) across entire half-page width (not a thin center strip)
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
                progress = 0.70f,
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
        for (sampleX in listOf(340, 600, 880)) {
            val flapPx = out.getPixel(sampleX, 540)
            assertEquals("Expected opaque flap pixel at x=$sampleX", 255, AndroidColor.alpha(flapPx))
            assertTrue(
                "Expected full-width destination left page (BLUE) at x=$sampleX, got r=${AndroidColor.red(flapPx)} g=${AndroidColor.green(flapPx)} b=${AndroidColor.blue(flapPx)}",
                AndroidColor.blue(flapPx) > 150 &&
                    AndroidColor.blue(flapPx) > AndroidColor.red(flapPx) + 80 &&
                    AndroidColor.blue(flapPx) > AndroidColor.green(flapPx) + 60
            )
        }
        val settledRight = out.getPixel(1320, 540)
        assertTrue("Expected uncovered destination right page (YELLOW) across right half", AndroidColor.red(settledRight) > 150 && AndroidColor.green(settledRight) > 150)

        // 3. Backward turn in Comic LTR (spreadB -> spreadA) unfolds right half (p2=GREEN) at p=0.70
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
                progress = 0.70f,
                grabYFraction = 0.50f,
                movingRightToLeft = false,
                turningOnLeftSide = true,
                allowLiveViewportUnderneath = false,
                backgroundColor = Color.White,
                turningVisual = spreadA,
                underneathVisual = spreadB,
                liveVisual = spreadA
            )
        }
        val backTurnRightFlap = out.getPixel(1320, 540)
        assertTrue("Expected SpreadA right page (GREEN) on backward Comic turn backside", AndroidColor.green(backTurnRightFlap) > 140 && AndroidColor.green(backTurnRightFlap) > AndroidColor.blue(backTurnRightFlap) + 50)

        p1.recycle()
        p2.recycle()
        p3.recycle()
        p4.recycle()
        out.recycle()
    }

    @Test
    fun drawRealisticBookSpreadCurl_mangaRtl_turnsLeftLeafAroundSpineWithFullBacksideAndStationaryRightPage() {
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

        // 1. At p = 0.25: stationary right page (p1=RED) stays visible at x=1320;
        //    left page p4 (YELLOW) uncovers at outer left x=300; backside flap shows p3 (BLUE) at x=560.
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
                progress = 0.25f,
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
        val stationaryRight = out.getPixel(1320, 540)
        assertTrue("Expected stationary right page (RED) at p=0.25", AndroidColor.red(stationaryRight) > 150 && AndroidColor.red(stationaryRight) > AndroidColor.blue(stationaryRight) + 80)
        val uncoveredLeft = out.getPixel(300, 540)
        assertTrue("Expected uncovered destination left page (YELLOW) at p=0.25", AndroidColor.red(uncoveredLeft) > 150 && AndroidColor.green(uncoveredLeft) > 150 && AndroidColor.blue(uncoveredLeft) < 80)
        val earlyFlap = out.getPixel(560, 540)
        assertEquals(255, AndroidColor.alpha(earlyFlap))
        assertTrue("Expected destination right page (BLUE) in early Manga flap at p=0.25", AndroidColor.blue(earlyFlap) > 150 && AndroidColor.blue(earlyFlap) > AndroidColor.red(earlyFlap) + 80)

        // 2. At p = 0.70: full half-screen width flap spans ~960..1640 showing p3 (BLUE) across entire right half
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
                progress = 0.70f,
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
        for (sampleX in listOf(1040, 1320, 1580)) {
            val flapPx = out.getPixel(sampleX, 540)
            assertEquals("Expected opaque flap pixel at x=$sampleX", 255, AndroidColor.alpha(flapPx))
            assertTrue(
                "Expected full-width destination right page (BLUE) at x=$sampleX, got r=${AndroidColor.red(flapPx)} g=${AndroidColor.green(flapPx)} b=${AndroidColor.blue(flapPx)}",
                AndroidColor.blue(flapPx) > 150 &&
                    AndroidColor.blue(flapPx) > AndroidColor.red(flapPx) + 80 &&
                    AndroidColor.blue(flapPx) > AndroidColor.green(flapPx) + 60
            )
        }

        // 3. Unpreloaded drag (underneathVisual == null) falls back to attenuated turning page over opaque paper (never blank white)
        // 3a. Comic LTR: spreadA.rightBitmap (p1=RED) turns onto left half (x=600)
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
                progress = 0.70f,
                grabYFraction = 0.50f,
                movingRightToLeft = true,
                turningOnLeftSide = true,
                allowLiveViewportUnderneath = false,
                backgroundColor = Color.White,
                turningVisual = spreadA,
                underneathVisual = null,
                liveVisual = spreadA
            )
        }
        val comicFallbackFlap = out.getPixel(600, 540)
        assertEquals(255, AndroidColor.alpha(comicFallbackFlap))
        assertTrue(
            "Expected fallback mirrored RED ink tint on Comic backside when destination spread is not yet loaded",
            AndroidColor.red(comicFallbackFlap) > AndroidColor.blue(comicFallbackFlap) + 15
        )

        // 3b. Manga RTL: spreadA.leftBitmap (p2=GREEN) turns onto right half (x=1320)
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
                progress = 0.70f,
                grabYFraction = 0.50f,
                movingRightToLeft = false,
                turningOnLeftSide = false,
                allowLiveViewportUnderneath = false,
                backgroundColor = Color.White,
                turningVisual = spreadA,
                underneathVisual = null,
                liveVisual = spreadA
            )
        }
        val mangaFallbackFlap = out.getPixel(1320, 540)
        assertEquals(255, AndroidColor.alpha(mangaFallbackFlap))
        assertTrue(
            "Expected fallback mirrored GREEN ink tint on Manga backside when destination spread is not yet loaded",
            AndroidColor.green(mangaFallbackFlap) > AndroidColor.blue(mangaFallbackFlap) + 15
        )

        p2.recycle()
        p1.recycle()
        p4.recycle()
        p3.recycle()
        out.recycle()
    }

    @Test
    fun drawRealisticBookPageCurl_landscapeSinglePage_behavesLikeVerticalWithoutSpreadRouting() {
        val buffers = BookCurlScratchBuffers()
        val live = Bitmap.createBitmap(800, 600, Bitmap.Config.ARGB_8888).apply {
            eraseColor(AndroidColor.rgb(220, 40, 40))
        }
        val next = Bitmap.createBitmap(800, 600, Bitmap.Config.ARGB_8888).apply {
            eraseColor(AndroidColor.rgb(40, 80, 220))
        }
        val out = Bitmap.createBitmap(1920, 1080, Bitmap.Config.ARGB_8888)
        val composeCanvas = androidx.compose.ui.graphics.Canvas(Canvas(out))
        val drawScope = CanvasDrawScope()

        drawScope.draw(
            density = Density(2f),
            layoutDirection = LayoutDirection.Ltr,
            canvas = composeCanvas,
            size = Size(1920f, 1080f)
        ) {
            drawRealisticBookPageCurl(
                buffers = buffers,
                boxW = 1920f,
                boxH = 1080f,
                progress = 0.35f,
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

        val leftPixel = out.getPixel(400, 540)
        val rightPixel = out.getPixel(1600, 540)
        assertTrue(AndroidColor.red(leftPixel) > AndroidColor.blue(leftPixel))
        assertTrue(AndroidColor.blue(rightPixel) > AndroidColor.red(rightPixel))
        assertEquals(255, AndroidColor.alpha(leftPixel))
        assertEquals(255, AndroidColor.alpha(rightPixel))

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
