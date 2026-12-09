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
    fun `detector orders panels and speech bubbles L-to-R for Comic and R-to-L for Manga with full-page bookends`() = runBlocking {
        val bmp = createSyntheticFourPanelComicPage()
        val detector = PanelAndBubbleDetector()

        val comicResult = detector.analyzePage(bmp, pageIndex = 0, comicType = ComicType.COMIC)
        assertEquals("panels=${comicResult.panels}", 4, comicResult.panels.size)
        // Comic order: Top-Left -> Top-Right -> Bottom-Left -> Bottom-Right
        assertTrue(comicResult.panels[0].bounds.centerX < 0.5f && comicResult.panels[0].bounds.centerY < 0.5f)
        assertTrue(comicResult.panels[1].bounds.centerX > 0.5f && comicResult.panels[1].bounds.centerY < 0.5f)
        assertTrue(comicResult.panels[2].bounds.centerX < 0.5f && comicResult.panels[2].bounds.centerY > 0.5f)
        assertTrue(comicResult.panels[3].bounds.centerX > 0.5f && comicResult.panels[3].bounds.centerY > 0.5f)

        // Panel-by-panel steps: FullPage(0) -> Panel1..4 -> FullPage(5)
        assertEquals(6, comicResult.panelSteps.size)
        assertTrue(comicResult.panelSteps.first().isFullPageOverview)
        assertEquals(0, comicResult.panelSteps[1].panelIndex)
        assertEquals(3, comicResult.panelSteps[4].panelIndex)
        assertTrue(comicResult.panelSteps.last().isFullPageOverview)

        // Bubbles in top-left panel should be detected first in Comic L->R mode, bookended by full-page overview steps
        assertTrue(comicResult.bubbleSteps.first().isFullPageOverview)
        assertTrue(comicResult.bubbleSteps.last().isFullPageOverview)
        val nonFallbackBubbles = comicResult.bubbleSteps.filter { !it.isFullPageOverview && !it.isFallbackZone }
        assertTrue("Expected detected speech bubbles, got ${comicResult.bubbleSteps}", nonFallbackBubbles.isNotEmpty())
        assertTrue(nonFallbackBubbles.first().bubbleBounds.centerX < 0.5f)

        val mangaResult = detector.analyzePage(bmp, pageIndex = 0, comicType = ComicType.MANGA)
        assertEquals(4, mangaResult.panels.size)
        // Manga order: Top-Right -> Top-Left -> Bottom-Right -> Bottom-Left
        assertTrue(mangaResult.panels[0].bounds.centerX > 0.5f && mangaResult.panels[0].bounds.centerY < 0.5f)
        assertTrue(mangaResult.panels[1].bounds.centerX < 0.5f && mangaResult.panels[1].bounds.centerY < 0.5f)
        assertTrue(mangaResult.panels[2].bounds.centerX > 0.5f && mangaResult.panels[2].bounds.centerY > 0.5f)
        assertTrue(mangaResult.panels[3].bounds.centerX < 0.5f && mangaResult.panels[3].bounds.centerY > 0.5f)
        assertEquals(6, mangaResult.panelSteps.size)
        assertTrue(mangaResult.panelSteps.first().isFullPageOverview)
        assertTrue(mangaResult.panelSteps.last().isFullPageOverview)
        assertTrue(mangaResult.bubbleSteps.first().isFullPageOverview)
        assertTrue(mangaResult.bubbleSteps.last().isFullPageOverview)
        val mangaRealBubbles = mangaResult.bubbleSteps.filter { !it.isFullPageOverview && !it.isFallbackZone }
        assertTrue(mangaRealBubbles.first().bubbleBounds.centerX > 0.5f)

        bmp.recycle()
    }

    @Test
    fun `navigation route encoding preserves SAF document URIs without double decoding`() {
        val safUri = "content://com.android.externalstorage.documents/tree/primary%3AComics/document/primary%3AComics%2FVol%201%2Fissue_01.cbz"
        val route = com.example.ui.navigation.Routes.reader(safUri)
        val token = route.removePrefix("reader/")
        assertEquals(safUri, com.example.ui.navigation.Routes.decodeBookUri(token))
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
