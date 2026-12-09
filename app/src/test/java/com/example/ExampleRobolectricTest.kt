package com.example

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import androidx.test.core.app.ApplicationProvider
import com.example.data.vision.PanelAndBubbleDetector
import com.example.model.ComicType
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    @Test
    fun `read string from context`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val appName = context.getString(R.string.app_name)
        assertEquals("PanelFlow", appName)
    }

    @Test
    fun `detector orders panels and speech bubbles R-to-L for Comic and L-to-R for Manga`() = runBlocking {
        val bmp = createSyntheticFourPanelComicPage()
        val detector = PanelAndBubbleDetector()

        val comicResult = detector.analyzePage(bmp, pageIndex = 0, comicType = ComicType.COMIC)
        assertEquals("panels=${comicResult.panels}", 4, comicResult.panels.size)
        // Comic order: Top-Right -> Top-Left -> Bottom-Right -> Bottom-Left
        assertTrue(comicResult.panels[0].bounds.centerX > 0.5f && comicResult.panels[0].bounds.centerY < 0.5f)
        assertTrue(comicResult.panels[1].bounds.centerX < 0.5f && comicResult.panels[1].bounds.centerY < 0.5f)
        assertTrue(comicResult.panels[2].bounds.centerX > 0.5f && comicResult.panels[2].bounds.centerY > 0.5f)
        assertTrue(comicResult.panels[3].bounds.centerX < 0.5f && comicResult.panels[3].bounds.centerY > 0.5f)

        // Bubbles in top-right panel should be detected (at least 1 real bubble)
        val nonFallbackBubbles = comicResult.bubbleSteps.filter { !it.isFallbackZone }
        assertTrue("Expected detected speech bubbles, got ${comicResult.bubbleSteps}", nonFallbackBubbles.isNotEmpty())
        assertTrue(comicResult.bubbleSteps.first().bubbleBounds.centerX > 0.5f)

        val mangaResult = detector.analyzePage(bmp, pageIndex = 0, comicType = ComicType.MANGA)
        assertEquals(4, mangaResult.panels.size)
        // Manga order: Top-Left -> Top-Right -> Bottom-Left -> Bottom-Right
        assertTrue(mangaResult.panels[0].bounds.centerX < 0.5f && mangaResult.panels[0].bounds.centerY < 0.5f)
        assertTrue(mangaResult.panels[1].bounds.centerX > 0.5f && mangaResult.panels[1].bounds.centerY < 0.5f)
        assertTrue(mangaResult.panels[2].bounds.centerX < 0.5f && mangaResult.panels[2].bounds.centerY > 0.5f)
        assertTrue(mangaResult.panels[3].bounds.centerX > 0.5f && mangaResult.panels[3].bounds.centerY > 0.5f)
        assertTrue(mangaResult.bubbleSteps.first().bubbleBounds.centerX < 0.5f)

        bmp.recycle()
    }

    private fun createSyntheticFourPanelComicPage(): Bitmap {
        val w = 400
        val h = 600
        val pixels = IntArray(w * h) { Color.WHITE }

        fun fillRect(l: Int, t: Int, r: Int, b: Int, color: Int) {
            for (y in t.coerceAtLeast(0)..b.coerceAtMost(h - 1)) {
                val off = y * w
                for (x in l.coerceAtLeast(0)..r.coerceAtMost(w - 1)) {
                    pixels[off + x] = color
                }
            }
        }

        fun strokeRect(l: Int, t: Int, r: Int, b: Int, thickness: Int, color: Int) {
            fillRect(l, t, r, t + thickness - 1, color)
            fillRect(l, b - thickness + 1, r, b, color)
            fillRect(l, t, l + thickness - 1, b, color)
            fillRect(r - thickness + 1, t, r, b, color)
        }

        val panels = listOf(
            intArrayOf(24, 24, 186, 282),
            intArrayOf(214, 24, 376, 282),
            intArrayOf(24, 318, 186, 576),
            intArrayOf(214, 318, 376, 576)
        )

        for (p in panels) {
            val (pl, pt, pr, pb) = p
            fillRect(pl, pt, pr, pb, Color.DKGRAY)
            strokeRect(pl, pt, pr, pb, 4, Color.BLACK)

            // Enclosed white speech bubble with dark dialogue strokes inside each panel
            val bl = pl + 28
            val bt = pt + 24
            val br = bl + 96
            val bb = bt + 56
            fillRect(bl, bt, br, bb, Color.WHITE)
            strokeRect(bl, bt, br, bb, 3, Color.BLACK)
            fillRect(bl + 16, bt + 18, br - 16, bt + 22, Color.BLACK)
            fillRect(bl + 20, bt + 32, br - 20, bt + 36, Color.BLACK)
        }

        return Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply {
            setPixels(pixels, 0, w, 0, 0, w, h)
        }
    }
}
