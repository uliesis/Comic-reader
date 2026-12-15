package com.example.ui.stats

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.net.Uri
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

data class RecapSharePalette(
    val bgTop: Color,
    val bgBottom: Color,
    val cardSurface: Color,
    val accent: Color,
    val onBackground: Color,
    val mutedText: Color,
    val borderColor: Color
)

data class RecapShareCardPayload(
    val cardIndex: Int,
    val year: Int,
    val headerLabel: String,
    val heroText: String,
    val shortDescription: String,
    val supportingLines: List<String> = emptyList(),
    val coverPath: String? = null,
    val palette: RecapSharePalette,
    val eInkMode: Boolean,
    val periodBadgeText: String = year.toString(),
    val filePeriodTag: String = year.toString()
)

object YearlyRecapShareRenderer {

    const val IMAGE_WIDTH = 1080
    const val IMAGE_HEIGHT = 1920
    private const val SHARE_DIR_NAME = "recap_shares"

    fun renderCardBitmap(payload: RecapShareCardPayload): Bitmap {
        val bitmap = Bitmap.createBitmap(IMAGE_WIDTH, IMAGE_HEIGHT, Bitmap.Config.ARGB_8888)
        val composeCanvas = Canvas(bitmap.asImageBitmap())
        val nativeCanvas = composeCanvas.nativeCanvas
        val p = payload.palette
        val eInk = payload.eInkMode

        // 1. Background fill (strictly solid B/W in E-Ink, soft vertical app-color backdrop otherwise)
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        if (eInk) {
            bgPaint.color = p.bgTop.toArgb()
        } else {
            bgPaint.shader = LinearGradient(
                0f,
                0f,
                0f,
                IMAGE_HEIGHT.toFloat(),
                p.bgTop.toArgb(),
                p.bgBottom.toArgb(),
                Shader.TileMode.CLAMP
            )
        }
        nativeCanvas.drawRect(0f, 0f, IMAGE_WIDTH.toFloat(), IMAGE_HEIGHT.toFloat(), bgPaint)

        // Subtle decorative framing accents in non-E-Ink mode
        if (!eInk) {
            val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = p.accent.copy(alpha = 0.12f).toArgb()
            }
            nativeCanvas.drawCircle(IMAGE_WIDTH * 0.88f, IMAGE_HEIGHT * 0.14f, 260f, glowPaint)
            nativeCanvas.drawCircle(IMAGE_WIDTH * 0.14f, IMAGE_HEIGHT * 0.84f, 220f, glowPaint)
        }

        // 2. Main centered poster frame with generous safe margins for Stories/WhatsApp/Posts
        val cardRect = RectF(84f, 150f, IMAGE_WIDTH - 84f, IMAGE_HEIGHT - 150f)
        val cardRadius = if (eInk) 32f else 56f
        val cardBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = p.cardSurface.toArgb()
            style = Paint.Style.FILL
        }
        nativeCanvas.drawRoundRect(cardRect, cardRadius, cardRadius, cardBgPaint)

        val cardBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = p.borderColor.toArgb()
            style = Paint.Style.STROKE
            strokeWidth = if (eInk) 6f else 4f
        }
        nativeCanvas.drawRoundRect(cardRect, cardRadius, cardRadius, cardBorderPaint)

        // 3. Period pill at top of card (year or month + year)
        val badgeText = payload.periodBadgeText.ifBlank { payload.year.toString() }
        val pillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (eInk) p.onBackground.toArgb() else p.accent.copy(alpha = 0.16f).toArgb()
            style = Paint.Style.FILL
        }
        val yearTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (eInk) p.cardSurface.toArgb() else p.accent.toArgb()
            textSize = if (badgeText.length > 8) 38f else 46f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        val maxPillHalfW = cardRect.width() / 2f - 48f
        val pillHalfW = (yearTextPaint.measureText(badgeText) / 2f + 48f)
            .coerceIn(120f, maxPillHalfW.coerceAtLeast(120f))
        val pillRect = RectF(IMAGE_WIDTH / 2f - pillHalfW, 232f, IMAGE_WIDTH / 2f + pillHalfW, 316f)
        nativeCanvas.drawRoundRect(pillRect, 42f, 42f, pillPaint)

        val textBaselineY = pillRect.centerY() - (yearTextPaint.descent() + yearTextPaint.ascent()) / 2f
        nativeCanvas.drawText(
            badgeText,
            IMAGE_WIDTH / 2f,
            textBaselineY,
            yearTextPaint
        )

        // 4. Header label below year pill
        val headerPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = p.mutedText.toArgb()
            textSize = 42f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            letterSpacing = 0.06f
        }
        val contentWidth = (cardRect.width() - 140f).toInt().coerceAtLeast(300)
        val headerY = 368f
        val headerHeight = drawCenteredParagraph(
            canvas = nativeCanvas,
            text = payload.headerLabel.uppercase(),
            paint = headerPaint,
            width = contentWidth,
            centerX = IMAGE_WIDTH / 2f,
            topY = headerY,
            maxLines = 2
        )

        // 5. Optional cover artwork (Card #4: Top Series)
        var cursorY = headerY + headerHeight + 70f
        val coverBitmap = decodeCoverBitmap(payload.coverPath)
        if (coverBitmap != null) {
            val coverW = 390f
            val coverH = 560f
            val coverRect = RectF(
                IMAGE_WIDTH / 2f - coverW / 2f,
                cursorY,
                IMAGE_WIDTH / 2f + coverW / 2f,
                cursorY + coverH
            )
            drawRoundedCover(
                canvas = nativeCanvas,
                cover = coverBitmap,
                destRect = coverRect,
                radius = if (eInk) 18f else 32f,
                borderColor = p.borderColor.toArgb(),
                grayscale = eInk
            )
            coverBitmap.recycle()
            cursorY = coverRect.bottom + 64f
        } else {
            cursorY = 660f
        }

        // 6. Hero number / main stat (auto-scaled so nothing ever overflows)
        val heroLength = payload.heroText.length
        val heroSize = when {
            coverBitmap != null -> when {
                heroLength <= 14 -> 82f
                heroLength <= 26 -> 68f
                else -> 56f
            }
            heroLength <= 4 -> 220f
            heroLength <= 7 -> 176f
            heroLength <= 12 -> 132f
            heroLength <= 20 -> 96f
            else -> 72f
        }
        val heroPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (eInk) p.onBackground.toArgb() else p.accent.toArgb()
            textSize = heroSize
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val heroHeight = drawCenteredParagraph(
            canvas = nativeCanvas,
            text = payload.heroText,
            paint = heroPaint,
            width = contentWidth,
            centerX = IMAGE_WIDTH / 2f,
            topY = cursorY,
            maxLines = 3
        )
        cursorY += heroHeight + 40f

        // 7. Short description
        val descPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = p.onBackground.toArgb()
            textSize = 54f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val descHeight = drawCenteredParagraph(
            canvas = nativeCanvas,
            text = payload.shortDescription,
            paint = descPaint,
            width = contentWidth,
            centerX = IMAGE_WIDTH / 2f,
            topY = cursorY,
            maxLines = 3
        )
        cursorY += descHeight + 36f

        // 8. Supporting lines (e.g., pages in best month/day, or unlocked achievements list)
        if (payload.supportingLines.isNotEmpty()) {
            val subPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = p.mutedText.toArgb()
                textSize = 38f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
            }
            for (line in payload.supportingLines.take(6)) {
                if (cursorY > cardRect.bottom - 220f) break
                val lineH = drawCenteredParagraph(
                    canvas = nativeCanvas,
                    text = line,
                    paint = subPaint,
                    width = contentWidth,
                    centerX = IMAGE_WIDTH / 2f,
                    topY = cursorY,
                    maxLines = 2
                )
                cursorY += lineH + 14f
            }
        }

        // 9. Bottom divider + "PanelFlow" logo lockup
        val dividerY = cardRect.bottom - 180f
        val dividerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = p.borderColor.toArgb()
            strokeWidth = 3f
        }
        nativeCanvas.drawLine(
            cardRect.left + 120f,
            dividerY,
            cardRect.right - 120f,
            dividerY,
            dividerPaint
        )

        drawPanelFlowLogoLockup(
            canvas = nativeCanvas,
            centerX = IMAGE_WIDTH / 2f,
            centerY = cardRect.bottom - 92f,
            inkColor = p.onBackground.toArgb(),
            accentColor = if (eInk) p.onBackground.toArgb() else p.accent.toArgb()
        )

        return bitmap
    }

    private fun drawCenteredParagraph(
        canvas: android.graphics.Canvas,
        text: String,
        paint: TextPaint,
        width: Int,
        centerX: Float,
        topY: Float,
        maxLines: Int
    ): Float {
        val layout = StaticLayout.Builder.obtain(text, 0, text.length, paint, width)
            .setAlignment(Layout.Alignment.ALIGN_CENTER)
            .setIncludePad(false)
            .setMaxLines(maxLines)
            .build()
        canvas.save()
        canvas.translate(centerX - width / 2f, topY)
        layout.draw(canvas)
        canvas.restore()
        return layout.height.toFloat()
    }

    private fun decodeCoverBitmap(path: String?): Bitmap? {
        if (path.isNullOrBlank()) return null
        val file = File(path)
        if (!file.exists()) return null
        return runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(path, bounds)
            val sample = computeInSampleSize(bounds.outWidth, bounds.outHeight, 600, 900)
            val opts = BitmapFactory.Options().apply { inSampleSize = sample }
            BitmapFactory.decodeFile(path, opts)
        }.getOrNull()
    }

    private fun computeInSampleSize(width: Int, height: Int, reqW: Int, reqH: Int): Int {
        var inSampleSize = 1
        if (width <= 0 || height <= 0) return 1
        while ((width / inSampleSize) > reqW * 2 && (height / inSampleSize) > reqH * 2) {
            inSampleSize *= 2
        }
        return inSampleSize
    }

    private fun drawRoundedCover(
        canvas: android.graphics.Canvas,
        cover: Bitmap,
        destRect: RectF,
        radius: Float,
        borderColor: Int,
        grayscale: Boolean
    ) {
        val saveCount = canvas.save()
        val clipPath = Path().apply {
            addRoundRect(destRect, radius, radius, Path.Direction.CW)
        }
        canvas.clipPath(clipPath)

        // Center-crop src rect
        val srcRatio = cover.width.toFloat() / cover.height.coerceAtLeast(1).toFloat()
        val dstRatio = destRect.width() / destRect.height().coerceAtLeast(1f)
        val srcRect = if (srcRatio > dstRatio) {
            val cropW = (cover.height * dstRatio).toInt().coerceAtLeast(1)
            val left = ((cover.width - cropW) / 2).coerceAtLeast(0)
            Rect(left, 0, left + cropW, cover.height)
        } else {
            val cropH = (cover.width / dstRatio).toInt().coerceAtLeast(1)
            val top = ((cover.height - cropH) / 2).coerceAtLeast(0)
            Rect(0, top, cover.width, top + cropH)
        }

        val bmpPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        if (grayscale) {
            val cm = ColorMatrix().apply { setSaturation(0f) }
            bmpPaint.colorFilter = ColorMatrixColorFilter(cm)
        }
        canvas.drawBitmap(cover, srcRect, destRect, bmpPaint)
        canvas.restoreToCount(saveCount)

        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = borderColor
            style = Paint.Style.STROKE
            strokeWidth = 4f
        }
        canvas.drawRoundRect(destRect, radius, radius, borderPaint)
    }

    private fun drawPanelFlowLogoLockup(
        canvas: android.graphics.Canvas,
        centerX: Float,
        centerY: Float,
        inkColor: Int,
        accentColor: Int
    ) {
        val logoText = "PanelFlow"
        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = inkColor
            textSize = 52f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.LEFT
        }
        val textWidth = textPaint.measureText(logoText)
        val iconSize = 46f
        val gap = 18f
        val totalWidth = iconSize + gap + textWidth
        val startX = centerX - totalWidth / 2f

        // Minimal comic-panel emblem (3 balanced panels)
        val iconTop = centerY - iconSize / 2f
        val panelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = accentColor
            style = Paint.Style.FILL
        }
        canvas.drawRoundRect(
            RectF(startX, iconTop, startX + iconSize * 0.45f, iconTop + iconSize),
            6f,
            6f,
            panelPaint
        )
        canvas.drawRoundRect(
            RectF(startX + iconSize * 0.55f, iconTop, startX + iconSize, iconTop + iconSize * 0.45f),
            6f,
            6f,
            panelPaint
        )
        canvas.drawRoundRect(
            RectF(startX + iconSize * 0.55f, iconTop + iconSize * 0.55f, startX + iconSize, iconTop + iconSize),
            6f,
            6f,
            panelPaint
        )

        canvas.drawText(
            logoText,
            startX + iconSize + gap,
            centerY + 18f,
            textPaint
        )
    }

    fun saveBitmapToCacheAndGetUri(
        context: Context,
        bitmap: Bitmap,
        year: Int,
        cardIndex: Int
    ): Uri {
        return saveBitmapToCacheAndGetUri(
            context = context,
            bitmap = bitmap,
            periodTag = year.toString(),
            cardIndex = cardIndex
        )
    }

    fun saveBitmapToCacheAndGetUri(
        context: Context,
        bitmap: Bitmap,
        periodTag: String,
        cardIndex: Int
    ): Uri {
        val shareDir = File(context.cacheDir, SHARE_DIR_NAME)
        if (!shareDir.exists()) {
            shareDir.mkdirs()
        }
        // Keep cache tidy by removing previous recap PNGs
        shareDir.listFiles()?.forEach { old ->
            if (old.isFile && old.name.endsWith(".png")) {
                runCatching { old.delete() }
            }
        }
        val safeTag = periodTag.ifBlank { "recap" }.replace(Regex("[^a-zA-Z0-9_-]"), "_")
        val outFile = File(shareDir, "panelflow_recap_${safeTag}_card_${cardIndex + 1}.png")
        FileOutputStream(outFile).use { fos ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, fos)
        }
        val authority = "${context.packageName}.fileprovider"
        return try {
            FileProvider.getUriForFile(context, authority, outFile)
        } catch (e: IllegalArgumentException) {
            runCatching {
                val field = FileProvider::class.java.getDeclaredField("sCache")
                field.isAccessible = true
                (field.get(null) as? MutableMap<*, *>)?.remove(authority)
            }
            FileProvider.getUriForFile(context, authority, outFile)
        }
    }

    fun buildShareChooserIntent(
        contentUri: Uri,
        chooserTitle: String
    ): Intent {
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = "image/png"
            putExtra(Intent.EXTRA_STREAM, contentUri)
            clipData = ClipData.newRawUri(null, contentUri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        return Intent.createChooser(sendIntent, chooserTitle).apply {
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    suspend fun shareRecapCard(
        context: Context,
        payload: RecapShareCardPayload,
        chooserTitle: String
    ): Result<Uri> {
        return runCatching {
            val uri = withContext(Dispatchers.IO) {
                val bmp = renderCardBitmap(payload)
                try {
                    saveBitmapToCacheAndGetUri(
                        context = context,
                        bitmap = bmp,
                        periodTag = payload.filePeriodTag.ifBlank { payload.year.toString() },
                        cardIndex = payload.cardIndex
                    )
                } finally {
                    bmp.recycle()
                }
            }
            withContext(Dispatchers.Main) {
                val chooser = buildShareChooserIntent(uri, chooserTitle)
                context.startActivity(chooser)
            }
            uri
        }
    }
}
