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
import com.example.data.local.ReaderPreferences
import com.example.model.ComicType
import com.example.ui.reader.BookFlipScratchBuffers
import com.example.ui.reader.PLAY_BOOKS_CAMERA_DEPTH_MULTIPLIER
import com.example.ui.reader.PLAY_BOOKS_CAST_SHADOW_INTENSITY
import com.example.ui.reader.PLAY_BOOKS_HINGE_LIFT_DP
import com.example.ui.reader.PLAY_BOOKS_HINGE_SCALE_BOOST
import com.example.ui.reader.CURVED_PAGE_MESH_COLS
import com.example.ui.reader.CURVED_PAGE_MESH_ROWS
import com.example.ui.reader.SpreadFlipVisual
import com.example.ui.reader.SpreadLayoutCalculator
import com.example.ui.reader.buildCurvedSpreadHalfMesh
import com.example.ui.reader.buildHinge3DMatrix
import com.example.ui.reader.computeHingeLiftFactor
import com.example.ui.reader.drawComicFillerPage
import com.example.ui.reader.drawCurvedBookSinglePageFlip
import com.example.ui.reader.drawCurvedBookSpreadFlip
import com.example.ui.reader.drawPlayBooksSinglePageFlip
import com.example.ui.reader.drawPlayBooksSpreadFlip
import com.example.ui.reader.resolveFillerPaperColorArgb
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
    fun buildHinge3DMatrix_liftsOuterEdgeTowardViewerWithSoftPerspectiveAndLocksHinge() {
        val buffers = BookFlipScratchBuffers()

        // Right leaf hinged at x = 960 rotating +45 deg (right-to-left) must lift outer edge closer (taller)
        val rightMat = buildHinge3DMatrix(
            buffers = buffers,
            hingeX = 960f,
            centerY = 540f,
            rotateYDeg = 45f,
            leafWidth = 720f,
            leafHeight = 1080f
        )
        val rightPts = floatArrayOf(
            960f, 0f,     // hinge top
            960f, 1080f,  // hinge bottom
            1680f, 0f,    // outer top
            1680f, 1080f  // outer bottom
        )
        rightMat.mapPoints(rightPts)
        assertEquals(960f, rightPts[0], 0.5f)
        assertEquals(0f, rightPts[1], 0.5f)
        assertEquals(960f, rightPts[2], 0.5f)
        assertEquals(1080f, rightPts[3], 0.5f)
        assertTrue("Outer edge X should foreshorten inward from 1680 toward 960, got ${rightPts[4]}", rightPts[4] in 1050f..1620f)
        assertTrue("Outer top Y should lift closer/taller (< 0), got ${rightPts[5]}", rightPts[5] < -10f)
        assertTrue("Outer bottom Y should lift closer/taller (> 1080), got ${rightPts[7]}", rightPts[7] > 1090f)

        // Left leaf hinged at x = 960 rotating -45 deg (left-to-right) must lift outer left edge closer (taller)
        val leftMat = buildHinge3DMatrix(
            buffers = buffers,
            hingeX = 960f,
            centerY = 540f,
            rotateYDeg = -45f,
            leafWidth = 720f,
            leafHeight = 1080f
        )
        val leftPts = floatArrayOf(
            960f, 0f,
            240f, 0f,
            240f, 1080f
        )
        leftMat.mapPoints(leftPts)
        assertEquals(960f, leftPts[0], 0.5f)
        assertTrue("Outer left X should foreshorten inward from 240 toward 960, got ${leftPts[2]}", leftPts[2] in 300f..870f)
        assertTrue("Outer left top Y should lift closer/taller (< 0), got ${leftPts[3]}", leftPts[3] < -10f)
        assertTrue("Outer left bottom Y should lift closer/taller (> 1080), got ${leftPts[5]}", leftPts[5] > 1090f)
    }

    @Test
    fun drawPlayBooksSinglePageFlip_portraitComicAndManga_rotatesFlatAroundSpineInBothDirections() {
        val buffers = BookFlipScratchBuffers()
        val p1 = Bitmap.createBitmap(400, 600, Bitmap.Config.ARGB_8888).apply {
            eraseColor(AndroidColor.rgb(220, 40, 40))
        }
        val p2 = Bitmap.createBitmap(400, 600, Bitmap.Config.ARGB_8888).apply {
            eraseColor(AndroidColor.rgb(40, 80, 220))
        }
        val out = Bitmap.createBitmap(1080, 1920, Bitmap.Config.ARGB_8888)
        val composeCanvas = androidx.compose.ui.graphics.Canvas(Canvas(out))
        val drawScope = CanvasDrawScope()

        // Sweep all progress values & directions without error
        drawScope.draw(
            density = Density(2f),
            layoutDirection = LayoutDirection.Ltr,
            canvas = composeCanvas,
            size = Size(1080f, 1920f)
        ) {
            for (rtl in listOf(true, false)) {
                for (leftHinge in listOf(true, false)) {
                    for (p in listOf(0f, 0.25f, 0.50f, 0.75f, 0.99f)) {
                        drawPlayBooksSinglePageFlip(
                            buffers = buffers,
                            boxW = 1080f,
                            boxH = 1920f,
                            progress = p,
                            movingRightToLeft = rtl,
                            turningOnLeftSide = leftHinge,
                            backgroundColor = Color.White,
                            turningBitmap = p1,
                            underneathBitmap = p2,
                            liveBitmap = p1
                        )
                    }
                }
            }
        }
        assertEquals(Color.White.toArgb(), buffers.bgMaskPaint.color)

        // Comic LTR forward at p = 0.50: front of P1 (RED) hinged at left covers left side; stationary P2 (BLUE) uncovered on right
        out.eraseColor(AndroidColor.BLACK)
        drawScope.draw(
            density = Density(2f),
            layoutDirection = LayoutDirection.Ltr,
            canvas = composeCanvas,
            size = Size(1080f, 1920f)
        ) {
            drawPlayBooksSinglePageFlip(
                buffers = buffers,
                boxW = 1080f,
                boxH = 1920f,
                progress = 0.50f,
                movingRightToLeft = true,
                turningOnLeftSide = true,
                backgroundColor = Color.White,
                turningBitmap = p1,
                underneathBitmap = p2,
                liveBitmap = p1
            )
        }
        val comicLeft = out.getPixel(220, 960)
        val comicRight = out.getPixel(980, 960)
        assertEquals(255, AndroidColor.alpha(comicLeft))
        assertEquals(255, AndroidColor.alpha(comicRight))
        assertTrue("Expected turning P1 (RED) near left spine", AndroidColor.red(comicLeft) > AndroidColor.blue(comicLeft) + 60)
        assertTrue("Expected uncovered stationary P2 (BLUE) on right", AndroidColor.blue(comicRight) > AndroidColor.red(comicRight) + 60)

        // Comic LTR backward at p = 0.50: returning P1 (RED) swings out from left spine over stationary P2 (BLUE)
        out.eraseColor(AndroidColor.BLACK)
        drawScope.draw(
            density = Density(2f),
            layoutDirection = LayoutDirection.Ltr,
            canvas = composeCanvas,
            size = Size(1080f, 1920f)
        ) {
            drawPlayBooksSinglePageFlip(
                buffers = buffers,
                boxW = 1080f,
                boxH = 1920f,
                progress = 0.50f,
                movingRightToLeft = false,
                turningOnLeftSide = true,
                backgroundColor = Color.White,
                turningBitmap = p1,
                underneathBitmap = p2,
                liveBitmap = p1
            )
        }
        val bwdLeft = out.getPixel(220, 960)
        val bwdRight = out.getPixel(980, 960)
        assertTrue("Expected returning P1 (RED) swinging from left spine", AndroidColor.red(bwdLeft) > AndroidColor.blue(bwdLeft) + 60)
        assertTrue("Expected stationary P2 (BLUE) still visible on right", AndroidColor.blue(bwdRight) > AndroidColor.red(bwdRight) + 60)

        // Manga RTL forward at p = 0.50: front of P1 (RED) hinged at right covers right side; stationary P2 (BLUE) uncovered on left
        out.eraseColor(AndroidColor.BLACK)
        drawScope.draw(
            density = Density(2f),
            layoutDirection = LayoutDirection.Ltr,
            canvas = composeCanvas,
            size = Size(1080f, 1920f)
        ) {
            drawPlayBooksSinglePageFlip(
                buffers = buffers,
                boxW = 1080f,
                boxH = 1920f,
                progress = 0.50f,
                movingRightToLeft = false,
                turningOnLeftSide = false,
                backgroundColor = Color.White,
                turningBitmap = p1,
                underneathBitmap = p2,
                liveBitmap = p1
            )
        }
        val mangaLeft = out.getPixel(100, 960)
        val mangaRight = out.getPixel(860, 960)
        assertTrue("Expected uncovered stationary P2 (BLUE) on left in Manga", AndroidColor.blue(mangaLeft) > AndroidColor.red(mangaLeft) + 60)
        assertTrue("Expected turning P1 (RED) near right spine in Manga", AndroidColor.red(mangaRight) > AndroidColor.blue(mangaRight) + 60)

        p1.recycle()
        p2.recycle()
        out.recycle()
    }

    @Test
    fun drawPlayBooksSinglePageFlip_landscapeSinglePage_showsOpaqueBacksidePast90DegreesInBothDirections() {
        val buffers = BookFlipScratchBuffers()
        val p1 = Bitmap.createBitmap(400, 600, Bitmap.Config.ARGB_8888).apply {
            eraseColor(AndroidColor.rgb(220, 40, 40))
        }
        val p2 = Bitmap.createBitmap(400, 600, Bitmap.Config.ARGB_8888).apply {
            eraseColor(AndroidColor.rgb(30, 80, 230))
        }
        val out = Bitmap.createBitmap(1920, 1080, Bitmap.Config.ARGB_8888)
        val composeCanvas = androidx.compose.ui.graphics.Canvas(Canvas(out))
        val drawScope = CanvasDrawScope()

        // Fitted 400x600 in 1920x1080 -> pageLeft=600, pageRight=1320 (width=720), spineMargin=600 -> full 0..180 deg flip
        // 1. Comic LTR forward at p = 0.70 (126 deg): backside (BLUE attenuated over warm paper) swings onto left margin [~140..600]
        out.eraseColor(AndroidColor.BLACK)
        drawScope.draw(
            density = Density(2f),
            layoutDirection = LayoutDirection.Ltr,
            canvas = composeCanvas,
            size = Size(1920f, 1080f)
        ) {
            drawPlayBooksSinglePageFlip(
                buffers = buffers,
                boxW = 1920f,
                boxH = 1080f,
                progress = 0.70f,
                movingRightToLeft = true,
                turningOnLeftSide = true,
                backgroundColor = Color.White,
                turningBitmap = p1,
                underneathBitmap = p2,
                liveBitmap = p1
            )
        }
        val comicBackside = out.getPixel(400, 540)
        val comicStationary = out.getPixel(960, 540)
        assertEquals(255, AndroidColor.alpha(comicBackside))
        assertTrue(
            "Expected opaque attenuated BLUE backside on left of spine at p=0.70, got r=${AndroidColor.red(comicBackside)} g=${AndroidColor.green(comicBackside)} b=${AndroidColor.blue(comicBackside)}",
            AndroidColor.blue(comicBackside) > AndroidColor.red(comicBackside) + 50
        )
        assertTrue("Expected stationary P2 (BLUE) on main page area", AndroidColor.blue(comicStationary) > AndroidColor.red(comicStationary) + 120)

        // 2. Manga RTL forward at p = 0.70 (126 deg): backside (BLUE attenuated over warm paper) swings onto right margin [1320..~1780]
        out.eraseColor(AndroidColor.BLACK)
        drawScope.draw(
            density = Density(2f),
            layoutDirection = LayoutDirection.Ltr,
            canvas = composeCanvas,
            size = Size(1920f, 1080f)
        ) {
            drawPlayBooksSinglePageFlip(
                buffers = buffers,
                boxW = 1920f,
                boxH = 1080f,
                progress = 0.70f,
                movingRightToLeft = false,
                turningOnLeftSide = false,
                backgroundColor = Color.White,
                turningBitmap = p1,
                underneathBitmap = p2,
                liveBitmap = p1
            )
        }
        val mangaBackside = out.getPixel(1520, 540)
        assertEquals(255, AndroidColor.alpha(mangaBackside))
        assertTrue(
            "Expected opaque attenuated BLUE backside on right of spine in Manga at p=0.70, got r=${AndroidColor.red(mangaBackside)} g=${AndroidColor.green(mangaBackside)} b=${AndroidColor.blue(mangaBackside)}",
            AndroidColor.blue(mangaBackside) > AndroidColor.red(mangaBackside) + 50
        )

        p1.recycle()
        p2.recycle()
        out.recycle()
    }

    @Test
    fun drawPlayBooksSpreadFlip_comicLtr_rotatesRightLeafFlatAroundCenterWithFullBacksideAndStationaryLeftPage() {
        val buffers = BookFlipScratchBuffers()
        val p1 = Bitmap.createBitmap(400, 600, Bitmap.Config.ARGB_8888).apply { eraseColor(AndroidColor.rgb(220, 30, 30)) }
        val p2 = Bitmap.createBitmap(400, 600, Bitmap.Config.ARGB_8888).apply { eraseColor(AndroidColor.rgb(30, 200, 40)) }
        val p3 = Bitmap.createBitmap(400, 600, Bitmap.Config.ARGB_8888).apply { eraseColor(AndroidColor.rgb(30, 80, 230)) }
        val p4 = Bitmap.createBitmap(400, 600, Bitmap.Config.ARGB_8888).apply { eraseColor(AndroidColor.rgb(230, 210, 20)) }

        val spreadA = SpreadFlipVisual(p1, p2, isWideSinglePage = false)
        val spreadB = SpreadFlipVisual(p3, p4, isWideSinglePage = false)

        val out = Bitmap.createBitmap(1920, 1080, Bitmap.Config.ARGB_8888)
        val composeCanvas = androidx.compose.ui.graphics.Canvas(Canvas(out))
        val drawScope = CanvasDrawScope()

        // Fitted 800x600 in 1920x1080 -> pageLeft=240, spineX=960, pageRight=1680 (halfW=720)
        // 1. Forward Comic LTR at p = 0.25 (45 deg):
        //    - Left half (x=600) stays stationary P1 (RED)
        //    - Inner right (x=1150) shows rotating front P2 (GREEN)
        //    - Outer right (x=1620) uncovers stationary P4 (YELLOW)
        out.eraseColor(AndroidColor.BLACK)
        drawScope.draw(
            density = Density(2f),
            layoutDirection = LayoutDirection.Ltr,
            canvas = composeCanvas,
            size = Size(1920f, 1080f)
        ) {
            drawPlayBooksSpreadFlip(
                buffers = buffers,
                boxW = 1920f,
                boxH = 1080f,
                progress = 0.25f,
                movingRightToLeft = true,
                turningOnLeftSide = true,
                backgroundColor = Color.White,
                turningVisual = spreadA,
                underneathVisual = spreadB,
                liveVisual = spreadA
            )
        }
        val stationaryLeft = out.getPixel(600, 540)
        assertTrue("Expected stationary left page P1 (RED) at p=0.25", AndroidColor.red(stationaryLeft) > 150 && AndroidColor.red(stationaryLeft) > AndroidColor.blue(stationaryLeft) + 80)
        val frontLeaf = out.getPixel(1150, 540)
        assertTrue("Expected rotating front right leaf P2 (GREEN) at p=0.25", AndroidColor.green(frontLeaf) > 110 && AndroidColor.green(frontLeaf) > AndroidColor.red(frontLeaf) + 60)
        val uncoveredRight = out.getPixel(1620, 540)
        assertTrue("Expected uncovered destination right page P4 (YELLOW) at p=0.25", AndroidColor.red(uncoveredRight) > 150 && AndroidColor.green(uncoveredRight) > 150 && AndroidColor.blue(uncoveredRight) < 80)

        // 2. Forward Comic LTR at p = 0.75 (135 deg):
        //    - Backside leaf spans ~[370..960] showing FULL destination left page P3 (BLUE) across entire width (not a thin strip)
        //    - Outer left (x=280) still shows stationary P1 (RED) until leaf lands
        //    - Right half (x=1320) shows stationary P4 (YELLOW)
        out.eraseColor(AndroidColor.BLACK)
        drawScope.draw(
            density = Density(2f),
            layoutDirection = LayoutDirection.Ltr,
            canvas = composeCanvas,
            size = Size(1920f, 1080f)
        ) {
            drawPlayBooksSpreadFlip(
                buffers = buffers,
                boxW = 1920f,
                boxH = 1080f,
                progress = 0.75f,
                movingRightToLeft = true,
                turningOnLeftSide = true,
                backgroundColor = Color.White,
                turningVisual = spreadA,
                underneathVisual = spreadB,
                liveVisual = spreadA
            )
        }
        for (sampleX in listOf(460, 680, 900)) {
            val backPx = out.getPixel(sampleX, 540)
            assertEquals("Expected opaque backside pixel at x=$sampleX", 255, AndroidColor.alpha(backPx))
            assertTrue(
                "Expected full-width destination left page P3 (BLUE) at x=$sampleX, got r=${AndroidColor.red(backPx)} g=${AndroidColor.green(backPx)} b=${AndroidColor.blue(backPx)}",
                AndroidColor.blue(backPx) > 120 &&
                    AndroidColor.blue(backPx) > AndroidColor.red(backPx) + 60 &&
                    AndroidColor.blue(backPx) > AndroidColor.green(backPx) + 40
            )
        }
        val peekingLeft = out.getPixel(270, 540)
        assertTrue("Expected stationary P1 (RED) still visible ahead of arriving leaf at x=270", AndroidColor.red(peekingLeft) > AndroidColor.blue(peekingLeft) + 50)
        val settledRight = out.getPixel(1320, 540)
        assertTrue("Expected uncovered destination right page P4 (YELLOW)", AndroidColor.red(settledRight) > 150 && AndroidColor.green(settledRight) > 150)

        // 3. Backward Comic LTR (spreadB -> spreadA) at p = 0.75 (135 deg):
        //    - Backside unfolds P2 (GREEN) across the right half
        out.eraseColor(AndroidColor.BLACK)
        drawScope.draw(
            density = Density(2f),
            layoutDirection = LayoutDirection.Ltr,
            canvas = composeCanvas,
            size = Size(1920f, 1080f)
        ) {
            drawPlayBooksSpreadFlip(
                buffers = buffers,
                boxW = 1920f,
                boxH = 1080f,
                progress = 0.75f,
                movingRightToLeft = false,
                turningOnLeftSide = true,
                backgroundColor = Color.White,
                turningVisual = spreadA,
                underneathVisual = spreadB,
                liveVisual = spreadA
            )
        }
        for (sampleX in listOf(1020, 1240, 1460)) {
            val backRightPx = out.getPixel(sampleX, 540)
            assertEquals(255, AndroidColor.alpha(backRightPx))
            assertTrue(
                "Expected SpreadA right page P2 (GREEN) on backward Comic turn backside at x=$sampleX",
                AndroidColor.green(backRightPx) > 110 && AndroidColor.green(backRightPx) > AndroidColor.blue(backRightPx) + 50
            )
        }

        p1.recycle()
        p2.recycle()
        p3.recycle()
        p4.recycle()
        out.recycle()
    }

    @Test
    fun drawPlayBooksSpreadFlip_mangaRtl_rotatesLeftLeafFlatAroundCenterWithFullBacksideAndStationaryRightPage() {
        val buffers = BookFlipScratchBuffers()
        val p2 = Bitmap.createBitmap(400, 600, Bitmap.Config.ARGB_8888).apply { eraseColor(AndroidColor.rgb(30, 200, 40)) }
        val p1 = Bitmap.createBitmap(400, 600, Bitmap.Config.ARGB_8888).apply { eraseColor(AndroidColor.rgb(220, 30, 30)) }
        val p4 = Bitmap.createBitmap(400, 600, Bitmap.Config.ARGB_8888).apply { eraseColor(AndroidColor.rgb(230, 210, 20)) }
        val p3 = Bitmap.createBitmap(400, 600, Bitmap.Config.ARGB_8888).apply { eraseColor(AndroidColor.rgb(30, 80, 230)) }

        val spreadA = SpreadFlipVisual(p2, p1, isWideSinglePage = false)
        val spreadB = SpreadFlipVisual(p4, p3, isWideSinglePage = false)

        val out = Bitmap.createBitmap(1920, 1080, Bitmap.Config.ARGB_8888)
        val composeCanvas = androidx.compose.ui.graphics.Canvas(Canvas(out))
        val drawScope = CanvasDrawScope()

        // 1. Forward Manga RTL at p = 0.25 (45 deg):
        //    - Right half (x=1320) stays stationary P1 (RED)
        //    - Inner left (x=770) shows rotating front P2 (GREEN)
        //    - Outer left (x=300) uncovers stationary P4 (YELLOW)
        out.eraseColor(AndroidColor.BLACK)
        drawScope.draw(
            density = Density(2f),
            layoutDirection = LayoutDirection.Ltr,
            canvas = composeCanvas,
            size = Size(1920f, 1080f)
        ) {
            drawPlayBooksSpreadFlip(
                buffers = buffers,
                boxW = 1920f,
                boxH = 1080f,
                progress = 0.25f,
                movingRightToLeft = false,
                turningOnLeftSide = false,
                backgroundColor = Color.White,
                turningVisual = spreadA,
                underneathVisual = spreadB,
                liveVisual = spreadA
            )
        }
        val stationaryRight = out.getPixel(1320, 540)
        assertTrue("Expected stationary right page P1 (RED) at p=0.25", AndroidColor.red(stationaryRight) > 150 && AndroidColor.red(stationaryRight) > AndroidColor.blue(stationaryRight) + 80)
        val frontLeftLeaf = out.getPixel(770, 540)
        assertTrue("Expected rotating front left leaf P2 (GREEN) at p=0.25", AndroidColor.green(frontLeftLeaf) > 110 && AndroidColor.green(frontLeftLeaf) > AndroidColor.red(frontLeftLeaf) + 60)
        val uncoveredLeft = out.getPixel(300, 540)
        assertTrue("Expected uncovered destination left page P4 (YELLOW) at p=0.25", AndroidColor.red(uncoveredLeft) > 150 && AndroidColor.green(uncoveredLeft) > 150 && AndroidColor.blue(uncoveredLeft) < 80)

        // 2. Forward Manga RTL at p = 0.75 (135 deg):
        //    - Backside unfolds full destination right page P3 (BLUE) across right half [960..~1550]
        out.eraseColor(AndroidColor.BLACK)
        drawScope.draw(
            density = Density(2f),
            layoutDirection = LayoutDirection.Ltr,
            canvas = composeCanvas,
            size = Size(1920f, 1080f)
        ) {
            drawPlayBooksSpreadFlip(
                buffers = buffers,
                boxW = 1920f,
                boxH = 1080f,
                progress = 0.75f,
                movingRightToLeft = false,
                turningOnLeftSide = false,
                backgroundColor = Color.White,
                turningVisual = spreadA,
                underneathVisual = spreadB,
                liveVisual = spreadA
            )
        }
        for (sampleX in listOf(1020, 1240, 1460)) {
            val backPx = out.getPixel(sampleX, 540)
            assertEquals("Expected opaque backside pixel at x=$sampleX", 255, AndroidColor.alpha(backPx))
            assertTrue(
                "Expected full-width destination right page P3 (BLUE) at x=$sampleX, got r=${AndroidColor.red(backPx)} g=${AndroidColor.green(backPx)} b=${AndroidColor.blue(backPx)}",
                AndroidColor.blue(backPx) > 120 &&
                    AndroidColor.blue(backPx) > AndroidColor.red(backPx) + 60 &&
                    AndroidColor.blue(backPx) > AndroidColor.green(backPx) + 40
            )
        }

        // 3. Backward Manga RTL (spreadB -> spreadA) at p = 0.75 (135 deg):
        //    - Backside unfolds P2 (GREEN) across left half
        out.eraseColor(AndroidColor.BLACK)
        drawScope.draw(
            density = Density(2f),
            layoutDirection = LayoutDirection.Ltr,
            canvas = composeCanvas,
            size = Size(1920f, 1080f)
        ) {
            drawPlayBooksSpreadFlip(
                buffers = buffers,
                boxW = 1920f,
                boxH = 1080f,
                progress = 0.75f,
                movingRightToLeft = true,
                turningOnLeftSide = false,
                backgroundColor = Color.White,
                turningVisual = spreadA,
                underneathVisual = spreadB,
                liveVisual = spreadA
            )
        }
        for (sampleX in listOf(460, 680, 900)) {
            val backLeftPx = out.getPixel(sampleX, 540)
            assertEquals(255, AndroidColor.alpha(backLeftPx))
            assertTrue(
                "Expected SpreadA left page P2 (GREEN) on backward Manga turn backside at x=$sampleX",
                AndroidColor.green(backLeftPx) > 110 && AndroidColor.green(backLeftPx) > AndroidColor.blue(backLeftPx) + 50
            )
        }

        // 4. Safety fallback when underneathVisual == null (never blank white or transparent)
        out.eraseColor(AndroidColor.BLACK)
        drawScope.draw(
            density = Density(2f),
            layoutDirection = LayoutDirection.Ltr,
            canvas = composeCanvas,
            size = Size(1920f, 1080f)
        ) {
            drawPlayBooksSpreadFlip(
                buffers = buffers,
                boxW = 1920f,
                boxH = 1080f,
                progress = 0.75f,
                movingRightToLeft = false,
                turningOnLeftSide = false,
                backgroundColor = Color.White,
                turningVisual = spreadA,
                underneathVisual = null,
                liveVisual = spreadA
            )
        }
        val fallbackPx = out.getPixel(1240, 540)
        assertEquals(255, AndroidColor.alpha(fallbackPx))
        assertTrue(
            "Expected attenuated GREEN fallback ink on backside when destination spread is null",
            AndroidColor.green(fallbackPx) > AndroidColor.blue(fallbackPx) + 30
        )

        p2.recycle()
        p1.recycle()
        p4.recycle()
        p3.recycle()
        out.recycle()
    }

    @Test
    fun drawPlayBooksFlip_handlesWideSoloCoverAndRecycledBitmapsSafely() {
        val buffers = BookFlipScratchBuffers()
        val live = Bitmap.createBitmap(200, 300, Bitmap.Config.ARGB_8888).apply { eraseColor(AndroidColor.RED) }
        val wide = Bitmap.createBitmap(1200, 700, Bitmap.Config.ARGB_8888).apply { eraseColor(AndroidColor.CYAN) }
        val recycled = Bitmap.createBitmap(200, 300, Bitmap.Config.ARGB_8888).apply { recycle() }
        val out = Bitmap.createBitmap(1080, 960, Bitmap.Config.ARGB_8888)
        val composeCanvas = androidx.compose.ui.graphics.Canvas(Canvas(out))
        val drawScope = CanvasDrawScope()

        drawScope.draw(
            density = Density(2f),
            layoutDirection = LayoutDirection.Ltr,
            canvas = composeCanvas,
            size = Size(1080f, 960f)
        ) {
            drawPlayBooksSinglePageFlip(
                buffers = buffers,
                boxW = 1080f,
                boxH = 960f,
                progress = 0.5f,
                movingRightToLeft = true,
                turningOnLeftSide = true,
                backgroundColor = Color(0xFF14161A),
                turningBitmap = recycled,
                underneathBitmap = null,
                liveBitmap = live
            )
            drawPlayBooksSinglePageFlip(
                buffers = buffers,
                boxW = 1080f,
                boxH = 960f,
                progress = 0.5f,
                movingRightToLeft = true,
                turningOnLeftSide = true,
                backgroundColor = Color.White,
                turningBitmap = recycled,
                underneathBitmap = recycled,
                liveBitmap = recycled
            )
            for (p in listOf(0f, 0.25f, 0.5f, 0.75f, 0.99f)) {
                drawPlayBooksSpreadFlip(
                    buffers = buffers,
                    boxW = 1080f,
                    boxH = 960f,
                    progress = p,
                    movingRightToLeft = true,
                    turningOnLeftSide = true,
                    backgroundColor = Color.White,
                    turningVisual = SpreadFlipVisual(null, live, isWideSinglePage = false),
                    underneathVisual = SpreadFlipVisual(wide, null, isWideSinglePage = true),
                    liveVisual = SpreadFlipVisual(null, live, isWideSinglePage = false)
                )
            }
        }

        live.recycle()
        wide.recycle()
        out.recycle()
    }

    @Test
    fun hingeLiftFactorAndParameters_followSmoothEaseInOutCurveWithinSpec() {
        assertTrue(PLAY_BOOKS_CAMERA_DEPTH_MULTIPLIER in 8.0f..12.0f)
        assertTrue(PLAY_BOOKS_HINGE_LIFT_DP in 12.0f..20.0f)
        assertTrue(PLAY_BOOKS_HINGE_SCALE_BOOST in 0.02f..0.04f)
        assertTrue(PLAY_BOOKS_CAST_SHADOW_INTENSITY in 0.18f..0.25f)

        assertEquals(0f, computeHingeLiftFactor(0f), 0.0001f)
        assertEquals(1f, computeHingeLiftFactor(90f), 0.0001f)
        assertEquals(0f, computeHingeLiftFactor(180f), 0.0001f)
        assertEquals(0.5f, computeHingeLiftFactor(45f), 0.0001f)
        assertEquals(0.5f, computeHingeLiftFactor(135f), 0.0001f)

        // Symmetric forward and backward across 90 degrees
        for (deg in listOf(10f, 25f, 45f, 70f, 85f)) {
            assertEquals(computeHingeLiftFactor(deg), computeHingeLiftFactor(180f - deg), 0.0001f)
        }
        // Monotonic rise 0 -> 90 and monotonic fall 90 -> 180
        var prev = -1f
        for (deg in 0..90 step 5) {
            val v = computeHingeLiftFactor(deg.toFloat())
            assertTrue("Expected monotonic rise at $deg deg", v >= prev)
            prev = v
        }
        for (deg in 95..180 step 5) {
            val v = computeHingeLiftFactor(deg.toFloat())
            assertTrue("Expected monotonic fall at $deg deg", v <= prev)
            prev = v
        }
    }

    @Test
    fun buildHinge3DMatrix_appliesZLiftAndSubtleScaleWhileKeepingHingeAxisLocked() {
        val buffers = BookFlipScratchBuffers()

        // Identity at 0 deg with zero lift and 1.0 scale
        val restMat = buildHinge3DMatrix(
            buffers = buffers,
            hingeX = 960f,
            centerY = 540f,
            rotateYDeg = 0f,
            leafWidth = 720f,
            leafHeight = 1080f,
            translationZPx = 0f,
            liftScale = 1f
        )
        val restPts = floatArrayOf(960f, 0f, 1680f, 1080f)
        restMat.mapPoints(restPts)
        assertEquals(960f, restPts[0], 0.01f)
        assertEquals(0f, restPts[1], 0.01f)
        assertEquals(1680f, restPts[2], 0.01f)
        assertEquals(1080f, restPts[3], 0.01f)

        // Lifted at 45 deg: hinge X stays anchored on 960 while top/bottom lift outward smoothly due to Z lift + scale
        val liftedMat = buildHinge3DMatrix(
            buffers = buffers,
            hingeX = 960f,
            centerY = 540f,
            rotateYDeg = 45f,
            leafWidth = 720f,
            leafHeight = 1080f,
            translationZPx = 32f,
            liftScale = 1.03f
        )
        val liftedPts = floatArrayOf(
            960f, 0f,     // hinge top
            960f, 1080f,  // hinge bottom
            1680f, 0f,    // outer top
            1680f, 1080f  // outer bottom
        )
        liftedMat.mapPoints(liftedPts)
        assertEquals(960f, liftedPts[0], 0.5f)
        assertEquals(960f, liftedPts[2], 0.5f)
        assertTrue("Lifted hinge top should rise slightly above 0 due to Z lift + 1.03 scale, got ${liftedPts[1]}", liftedPts[1] < -10f)
        assertTrue("Lifted hinge bottom should extend slightly below 1080, got ${liftedPts[3]}", liftedPts[3] > 1090f)
        assertTrue("Outer edge should lift even further toward viewer than hinge, top=${liftedPts[5]} vs hinge=${liftedPts[1]}", liftedPts[5] < liftedPts[1] - 10f)
    }

    @Test
    fun wideDoublePage_detectsStrict130AspectAndStandsSoloWithoutSkippingOrDuplicatingPages() {
        assertEquals(1.3f, SpreadLayoutCalculator.WIDE_SPREAD_ASPECT_THRESHOLD, 0.0001f)
        assertFalse("1.30 exactly is not strictly greater than 1.3", SpreadLayoutCalculator.isWideSpreadDimensions(1300, 1000))
        assertFalse("Normal portrait page is not wide", SpreadLayoutCalculator.isWideSpreadDimensions(800, 1200))
        assertFalse("Slightly wide 1.2 ratio is not a double page", SpreadLayoutCalculator.isWideSpreadDimensions(1200, 1000))
        assertTrue("1.301 ratio triggers double page", SpreadLayoutCalculator.isWideSpreadDimensions(1301, 1000))
        assertTrue("Standard 2:1 double page triggers double page", SpreadLayoutCalculator.isWideSpreadDimensions(2400, 1200))

        // Comic LTR: 7 pages (0..6) with wide double-page at index 2
        // Expected spreads: [0] cover, [1] solo before double, [2] wide solo, [3,4] normal pair resumed, [5,6] normal pair
        val comicSpreads = SpreadLayoutCalculator.buildSpreads(
            pageCount = 7,
            comicType = ComicType.COMIC,
            widePageIndices = setOf(2)
        )
        assertEquals(5, comicSpreads.size)
        assertEquals(listOf(0), comicSpreads[0].readingOrderPages)
        assertEquals(listOf(1), comicSpreads[1].readingOrderPages)
        assertFalse(comicSpreads[1].isWideSinglePage)
        assertEquals(listOf(2), comicSpreads[2].readingOrderPages)
        assertTrue(comicSpreads[2].isWideSinglePage)
        assertEquals(listOf(3, 4), comicSpreads[3].readingOrderPages)
        assertEquals(3, comicSpreads[3].leftPageIndex)
        assertEquals(4, comicSpreads[3].rightPageIndex)
        assertEquals(listOf(5, 6), comicSpreads[4].readingOrderPages)
        // Every page 0..6 appears exactly once in reading order
        assertEquals((0 until 7).toList(), comicSpreads.flatMap { it.readingOrderPages })

        // Manga RTL: 7 pages (0..6) with wide double-page at index 3
        // Expected spreads: [0] cover, [1,2] pair (2|1), [3] wide solo, [4,5] normal pair resumed (5|4), [6] trailing solo
        val mangaSpreads = SpreadLayoutCalculator.buildSpreads(
            pageCount = 7,
            comicType = ComicType.MANGA,
            widePageIndices = setOf(3)
        )
        assertEquals(5, mangaSpreads.size)
        assertEquals(listOf(0), mangaSpreads[0].readingOrderPages)
        assertEquals(listOf(1, 2), mangaSpreads[1].readingOrderPages)
        assertEquals(2, mangaSpreads[1].leftPageIndex)
        assertEquals(1, mangaSpreads[1].rightPageIndex)
        assertEquals(listOf(3), mangaSpreads[2].readingOrderPages)
        assertTrue(mangaSpreads[2].isWideSinglePage)
        assertEquals(listOf(4, 5), mangaSpreads[3].readingOrderPages)
        assertEquals(5, mangaSpreads[3].leftPageIndex)
        assertEquals(4, mangaSpreads[3].rightPageIndex)
        assertEquals(listOf(6), mangaSpreads[4].readingOrderPages)
        assertEquals((0 until 7).toList(), mangaSpreads.flatMap { it.readingOrderPages })
    }

    @Test
    fun preDoubleFillerSlots_mirrorForComicAndManga_excludeTrailingOddAndNeverCountInPages() {
        // Default preference is true
        assertTrue(ReaderPreferences().alwaysShowInPairs)

        // Comic (LTR): 8 pages (0..7) with wide double-page at 2
        // Spreads: [0] cover, [1] pre-double (left=1, filler right), [2] wide, [3,4] pair, [5,6] pair, [7] trailing odd (NO filler)
        val comicSpreads = SpreadLayoutCalculator.buildSpreads(
            pageCount = 8,
            comicType = ComicType.COMIC,
            widePageIndices = setOf(2)
        )
        assertEquals(6, comicSpreads.size)
        assertFalse(comicSpreads[0].isPrecedingWideDoublePage)
        assertTrue(comicSpreads[1].isPrecedingWideDoublePage)
        assertEquals(1, comicSpreads[1].leftPageIndex)
        assertEquals(null, comicSpreads[1].rightPageIndex)
        assertTrue(comicSpreads[1].hasFillerOnRight)
        assertFalse(comicSpreads[1].hasFillerOnLeft)
        assertEquals(listOf(1), comicSpreads[1].readingOrderPages)
        assertTrue(comicSpreads[2].isWideSinglePage)
        assertEquals(listOf(2), comicSpreads[2].readingOrderPages)
        assertEquals(listOf(3, 4), comicSpreads[3].readingOrderPages)
        assertFalse(comicSpreads[5].isPrecedingWideDoublePage)
        assertFalse(comicSpreads[5].hasFillerOnLeft)
        assertFalse(comicSpreads[5].hasFillerOnRight)
        // Exact same real page count, filler never counted
        assertEquals((0 until 8).toList(), comicSpreads.flatMap { it.readingOrderPages })

        // Manga (RTL): mirrored! Page 1 sits on RIGHT, filler sits on LEFT
        val mangaSpreads = SpreadLayoutCalculator.buildSpreads(
            pageCount = 8,
            comicType = ComicType.MANGA,
            widePageIndices = setOf(2)
        )
        assertEquals(6, mangaSpreads.size)
        assertTrue(mangaSpreads[1].isPrecedingWideDoublePage)
        assertEquals(null, mangaSpreads[1].leftPageIndex)
        assertEquals(1, mangaSpreads[1].rightPageIndex)
        assertTrue(mangaSpreads[1].hasFillerOnLeft)
        assertFalse(mangaSpreads[1].hasFillerOnRight)
        assertEquals(listOf(1), mangaSpreads[1].readingOrderPages)
        assertTrue(mangaSpreads[2].isWideSinglePage)
        assertEquals(listOf(3, 4), mangaSpreads[3].readingOrderPages)
        assertEquals(4, mangaSpreads[3].leftPageIndex)
        assertEquals(3, mangaSpreads[3].rightPageIndex)
        assertFalse(mangaSpreads[5].isPrecedingWideDoublePage)
        assertEquals((0 until 8).toList(), mangaSpreads.flatMap { it.readingOrderPages })
    }

    @Test
    fun drawComicFillerPage_andSpreadFlip_renderPaperSpeechBubbleAndCenteredSoloWithoutBlackGap() {
        val paperWarm = resolveFillerPaperColorArgb(eInkMode = false)
        val paperEInk = resolveFillerPaperColorArgb(eInkMode = true)
        assertEquals(AndroidColor.WHITE, paperEInk)
        assertNotEquals(AndroidColor.BLACK, paperWarm)

        // 1. Direct comic filler page render: warm paper outside bubble, white interior + black border/text inside
        val fillerOut = Bitmap.createBitmap(720, 1080, Bitmap.Config.ARGB_8888)
        fillerOut.eraseColor(AndroidColor.BLACK)
        val fillerCanvas = Canvas(fillerOut)
        drawComicFillerPage(
            canvas = fillerCanvas,
            pageLeft = 0f,
            pageTop = 0f,
            pageWidth = 720f,
            pageHeight = 1080f,
            message = "¡La historia continúa en la siguiente página!",
            paperColorArgb = paperWarm,
            density = 2f,
            scaledDensity = 2f,
            tailPointsLeft = false
        )
        assertEquals("Corner of filler page must be paper color, not black", paperWarm, fillerOut.getPixel(20, 20))
        var whiteBubblePixels = 0
        var blackInkPixels = 0
        for (y in 320..760 step 4) {
            for (x in 120..600 step 4) {
                val px = fillerOut.getPixel(x, y)
                if (px == AndroidColor.WHITE) whiteBubblePixels++
                if (AndroidColor.red(px) < 40 && AndroidColor.green(px) < 40 && AndroidColor.blue(px) < 40) {
                    blackInkPixels++
                }
            }
        }
        assertTrue("Expected white speech bubble interior pixels, found $whiteBubblePixels", whiteBubblePixels > 500)
        assertTrue("Expected black 3dp outline & bold 18sp text pixels, found $blackInkPixels", blackInkPixels > 100)

        // 2. Spread flip with filler page (alwaysShowInPairs=true) vs centered solo page (alwaysShowInPairs=false)
        val buffers = BookFlipScratchBuffers()
        val p1 = Bitmap.createBitmap(400, 600, Bitmap.Config.ARGB_8888).apply { eraseColor(AndroidColor.rgb(210, 40, 40)) }
        val wide = Bitmap.createBitmap(1200, 700, Bitmap.Config.ARGB_8888).apply { eraseColor(AndroidColor.rgb(40, 90, 220)) }
        val out = Bitmap.createBitmap(1920, 1080, Bitmap.Config.ARGB_8888)
        val composeCanvas = androidx.compose.ui.graphics.Canvas(Canvas(out))
        val drawScope = CanvasDrawScope()

        // Comic LTR with filler on RIGHT at p = 0.05 (leaf starting to turn from right filler half)
        out.eraseColor(AndroidColor.BLACK)
        drawScope.draw(
            density = Density(2f),
            layoutDirection = LayoutDirection.Ltr,
            canvas = composeCanvas,
            size = Size(1920f, 1080f)
        ) {
            drawPlayBooksSpreadFlip(
                buffers = buffers,
                boxW = 1920f,
                boxH = 1080f,
                progress = 0.05f,
                movingRightToLeft = true,
                turningOnLeftSide = true,
                backgroundColor = Color.Black,
                turningVisual = SpreadFlipVisual(leftBitmap = p1, rightBitmap = null, fillerOnRight = true),
                underneathVisual = SpreadFlipVisual(leftBitmap = wide, rightBitmap = null, isWideSinglePage = true),
                liveVisual = SpreadFlipVisual(leftBitmap = p1, rightBitmap = null, fillerOnRight = true),
                fillerMessage = "The story continues on the next page!",
                eInkMode = false
            )
        }
        val rightFillerCornerPx = out.getPixel(1100, 120)
        assertTrue(
            "Expected light paper color on right filler half (not black), got r=${AndroidColor.red(rightFillerCornerPx)} g=${AndroidColor.green(rightFillerCornerPx)} b=${AndroidColor.blue(rightFillerCornerPx)}",
            AndroidColor.red(rightFillerCornerPx) > 180 && AndroidColor.green(rightFillerCornerPx) > 180 && AndroidColor.blue(rightFillerCornerPx) > 180
        )

        // Centered solo page (alwaysShowInPairs=false) at p = 0.05: outer side background is paper color, NOT black!
        out.eraseColor(AndroidColor.BLACK)
        drawScope.draw(
            density = Density(2f),
            layoutDirection = LayoutDirection.Ltr,
            canvas = composeCanvas,
            size = Size(1920f, 1080f)
        ) {
            drawPlayBooksSpreadFlip(
                buffers = buffers,
                boxW = 1920f,
                boxH = 1080f,
                progress = 0.05f,
                movingRightToLeft = true,
                turningOnLeftSide = true,
                backgroundColor = Color.Black,
                turningVisual = SpreadFlipVisual(leftBitmap = p1, rightBitmap = null, isCenteredSoloPage = true),
                underneathVisual = SpreadFlipVisual(leftBitmap = wide, rightBitmap = null, isWideSinglePage = true),
                liveVisual = SpreadFlipVisual(leftBitmap = p1, rightBitmap = null, isCenteredSoloPage = true),
                fillerMessage = "",
                eInkMode = false
            )
        }
        val outerMarginPx = out.getPixel(40, 540)
        assertEquals("Outer margin behind centered solo page must be paper color, not black", paperWarm, outerMarginPx)
        val centerPagePx = out.getPixel(940, 540)
        assertTrue("Expected centered solo page (RED) at center of screen", AndroidColor.red(centerPagePx) > AndroidColor.blue(centerPagePx) + 80)

        fillerOut.recycle()
        p1.recycle()
        wide.recycle()
        out.recycle()
    }

    @Test
    fun drawCurvedBookSinglePageFlip_slidesArchedSheetInComicAndMangaWithoutMirrorBackside() {
        val buffers = BookFlipScratchBuffers()
        val p1 = Bitmap.createBitmap(400, 600, Bitmap.Config.ARGB_8888).apply {
            eraseColor(AndroidColor.rgb(220, 40, 40))
        }
        val p2 = Bitmap.createBitmap(400, 600, Bitmap.Config.ARGB_8888).apply {
            eraseColor(AndroidColor.rgb(40, 80, 220))
        }
        val out = Bitmap.createBitmap(1080, 1920, Bitmap.Config.ARGB_8888)
        val composeCanvas = androidx.compose.ui.graphics.Canvas(Canvas(out))
        val drawScope = CanvasDrawScope()

        // Sweep all directions and progress states cleanly
        drawScope.draw(
            density = Density(2f),
            layoutDirection = LayoutDirection.Ltr,
            canvas = composeCanvas,
            size = Size(1080f, 1920f)
        ) {
            for (rtl in listOf(true, false)) {
                for (leftHinge in listOf(true, false)) {
                    for (p in listOf(0f, 0.25f, 0.50f, 0.75f, 0.99f)) {
                        drawCurvedBookSinglePageFlip(
                            buffers = buffers,
                            boxW = 1080f,
                            boxH = 1920f,
                            progress = p,
                            movingRightToLeft = rtl,
                            turningOnLeftSide = leftHinge,
                            backgroundColor = Color.White,
                            turningBitmap = p1,
                            underneathBitmap = p2,
                            liveBitmap = p1
                        )
                    }
                }
            }
        }

        // Comic LTR forward at p = 0.50: sliding P1 (RED) covers left half; stationary P2 (BLUE) uncovered on right
        out.eraseColor(AndroidColor.BLACK)
        drawScope.draw(
            density = Density(2f),
            layoutDirection = LayoutDirection.Ltr,
            canvas = composeCanvas,
            size = Size(1080f, 1920f)
        ) {
            drawCurvedBookSinglePageFlip(
                buffers = buffers,
                boxW = 1080f,
                boxH = 1920f,
                progress = 0.50f,
                movingRightToLeft = true,
                turningOnLeftSide = true,
                backgroundColor = Color.White,
                turningBitmap = p1,
                underneathBitmap = p2,
                liveBitmap = p1
            )
        }
        val comicLeft = out.getPixel(220, 960)
        val comicRight = out.getPixel(900, 960)
        assertTrue("Expected sliding P1 (RED) on left half", AndroidColor.red(comicLeft) > AndroidColor.blue(comicLeft) + 60)
        assertTrue("Expected stationary P2 (BLUE) uncovered on right", AndroidColor.blue(comicRight) > AndroidColor.red(comicRight) + 60)

        // Manga RTL forward at p = 0.50: sliding P1 (RED) covers right half; stationary P2 (BLUE) uncovered on left
        out.eraseColor(AndroidColor.BLACK)
        drawScope.draw(
            density = Density(2f),
            layoutDirection = LayoutDirection.Ltr,
            canvas = composeCanvas,
            size = Size(1080f, 1920f)
        ) {
            drawCurvedBookSinglePageFlip(
                buffers = buffers,
                boxW = 1080f,
                boxH = 1920f,
                progress = 0.50f,
                movingRightToLeft = false,
                turningOnLeftSide = false,
                backgroundColor = Color.White,
                turningBitmap = p1,
                underneathBitmap = p2,
                liveBitmap = p1
            )
        }
        val mangaLeft = out.getPixel(180, 960)
        val mangaRight = out.getPixel(860, 960)
        assertTrue("Expected stationary P2 (BLUE) uncovered on left in Manga", AndroidColor.blue(mangaLeft) > AndroidColor.red(mangaLeft) + 60)
        assertTrue("Expected sliding P1 (RED) on right half in Manga", AndroidColor.red(mangaRight) > AndroidColor.blue(mangaRight) + 60)

        p1.recycle()
        p2.recycle()
        out.recycle()
    }

    @Test
    fun drawCurvedBookSpreadFlip_curvesAcrossSpineAndRevealsDestinationPage() {
        val buffers = BookFlipScratchBuffers()
        val p1 = Bitmap.createBitmap(400, 600, Bitmap.Config.ARGB_8888).apply { eraseColor(AndroidColor.rgb(200, 40, 40)) }
        val p2 = Bitmap.createBitmap(400, 600, Bitmap.Config.ARGB_8888).apply { eraseColor(AndroidColor.rgb(220, 140, 30)) }
        val p3 = Bitmap.createBitmap(400, 600, Bitmap.Config.ARGB_8888).apply { eraseColor(AndroidColor.rgb(30, 180, 80)) }
        val p4 = Bitmap.createBitmap(400, 600, Bitmap.Config.ARGB_8888).apply { eraseColor(AndroidColor.rgb(40, 80, 220)) }
        val beforeSpread = SpreadFlipVisual(leftBitmap = p1, rightBitmap = p2)
        val afterSpread = SpreadFlipVisual(leftBitmap = p3, rightBitmap = p4)
        val out = Bitmap.createBitmap(1920, 1080, Bitmap.Config.ARGB_8888)
        val composeCanvas = androidx.compose.ui.graphics.Canvas(Canvas(out))
        val drawScope = CanvasDrawScope()

        // Sweep forward and backward spread flips across Comic & Manga
        drawScope.draw(
            density = Density(2f),
            layoutDirection = LayoutDirection.Ltr,
            canvas = composeCanvas,
            size = Size(1920f, 1080f)
        ) {
            for (rtl in listOf(true, false)) {
                for (leftHinge in listOf(true, false)) {
                    for (p in listOf(0.05f, 0.25f, 0.50f, 0.75f, 0.96f)) {
                        drawCurvedBookSpreadFlip(
                            buffers = buffers,
                            boxW = 1920f,
                            boxH = 1080f,
                            progress = p,
                            movingRightToLeft = rtl,
                            turningOnLeftSide = leftHinge,
                            backgroundColor = Color.Black,
                            turningVisual = beforeSpread,
                            underneathVisual = afterSpread,
                            liveVisual = beforeSpread,
                            fillerMessage = "Continues",
                            eInkMode = false
                        )
                    }
                }
            }
        }

        // At p = 0.75 in Comic LTR forward: curved sheet unfolds onto left half revealing P3 (GREEN), while P4 (BLUE) rests on right
        out.eraseColor(AndroidColor.BLACK)
        drawScope.draw(
            density = Density(2f),
            layoutDirection = LayoutDirection.Ltr,
            canvas = composeCanvas,
            size = Size(1920f, 1080f)
        ) {
            drawCurvedBookSpreadFlip(
                buffers = buffers,
                boxW = 1920f,
                boxH = 1080f,
                progress = 0.75f,
                movingRightToLeft = true,
                turningOnLeftSide = true,
                backgroundColor = Color.Black,
                turningVisual = beforeSpread,
                underneathVisual = afterSpread,
                liveVisual = beforeSpread
            )
        }
        val landingGreen = out.getPixel(780, 540)
        val stationaryBlue = out.getPixel(1320, 540)
        assertTrue("Expected green destination left page unfolding near spine", AndroidColor.green(landingGreen) > AndroidColor.red(landingGreen) + 40)
        assertTrue("Expected blue destination right page stationary on right", AndroidColor.blue(stationaryBlue) > AndroidColor.red(stationaryBlue) + 60)

        p1.recycle()
        p2.recycle()
        p3.recycle()
        p4.recycle()
        out.recycle()
    }

    @Test
    fun buildCurvedSpreadHalfMesh_outerEdgeLeadsSpineAndNeverPinchesInwardInFullHeightLandscape() {
        val buffers = BookFlipScratchBuffers()
        val cols = CURVED_PAGE_MESH_COLS
        val rows = CURVED_PAGE_MESH_ROWS
        val stride = cols + 1
        val spineX = 960f
        val pageTop = 0f // Full-height landscape (no top margin)
        val pageHeight = 1080f
        val halfW = 720f

        for (leafOnRight in listOf(true, false)) {
            buildCurvedSpreadHalfMesh(
                spineX = spineX,
                pageTop = pageTop,
                pageHeight = pageHeight,
                halfW = halfW,
                baseT = 0.50f,
                leafOnRight = leafOnRight,
                verts = buffers.curvedMeshVerts,
                colors = buffers.curvedMeshColors
            )

            val spineCol = if (leafOnRight) 0 else cols
            val nextSpineCol = if (leafOnRight) 1 else (cols - 1)
            val prevOuterCol = if (leafOnRight) (cols - 1) else 1
            val outerCol = if (leafOnRight) cols else 0

            val midRow = rows / 2
            val spineX0 = buffers.curvedMeshVerts[(midRow * stride + spineCol) * 2]
            val spineX1 = buffers.curvedMeshVerts[(midRow * stride + nextSpineCol) * 2]
            val outerXPrev = buffers.curvedMeshVerts[(midRow * stride + prevOuterCol) * 2]
            val outerXEnd = buffers.curvedMeshVerts[(midRow * stride + outerCol) * 2]

            assertEquals("Spine edge must stay anchored at spineX", spineX, spineX0, 0.5f)
            val spineStepW = kotlin.math.abs(spineX1 - spineX0)
            val outerStepW = kotlin.math.abs(outerXEnd - outerXPrev)
            assertTrue(
                "Outer edge must foreshorten more than spine (outer leads lift): spineStep=$spineStepW, outerStep=$outerStepW",
                outerStepW < spineStepW * 0.85f
            )

            val spineTopY = buffers.curvedMeshVerts[spineCol * 2 + 1]
            val outerTopY = buffers.curvedMeshVerts[outerCol * 2 + 1]
            val spineBotY = buffers.curvedMeshVerts[(rows * stride + spineCol) * 2 + 1]
            val outerBotY = buffers.curvedMeshVerts[(rows * stride + outerCol) * 2 + 1]
            assertEquals(pageTop, spineTopY, 0.5f)
            assertEquals(pageTop + pageHeight, spineBotY, 0.5f)
            assertTrue(
                "Outer edge must lift toward viewer (topY <= spineTopY), never shrink inward: outerTopY=$outerTopY",
                outerTopY < spineTopY - 2f
            )
            assertTrue(
                "Outer edge must lift toward viewer (botY >= spineBotY), never shrink inward: outerBotY=$outerBotY",
                outerBotY > spineBotY + 2f
            )
        }
    }
}
