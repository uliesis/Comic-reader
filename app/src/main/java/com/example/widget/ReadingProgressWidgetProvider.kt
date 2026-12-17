package com.example.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.os.Bundle
import android.view.View
import android.widget.RemoteViews
import com.example.MainActivity
import com.example.R
import com.example.data.local.AppDatabase
import com.example.data.local.ComicBookEntity
import com.example.data.local.ReaderPreferencesStore
import com.example.model.AppThemeMode
import com.example.ui.i18n.AppLocaleManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.io.File
import kotlin.math.roundToInt

data class WidgetReadingItem(
    val documentUri: String,
    val title: String,
    val percent: Int,
    val currentPageNumber: Int,
    val pageCount: Int,
    val coverPath: String?
)

data class WidgetReadingsSnapshot(
    val primary: WidgetReadingItem? = null,
    val secondary: List<WidgetReadingItem> = emptyList()
) {
    val isEmpty: Boolean get() = primary == null
}

/**
 * Selects the current in-progress comic and up to 2 next most recently read
 * ongoing comics. Finished books and unread books are excluded.
 */
fun selectWidgetReadings(books: List<ComicBookEntity>): WidgetReadingsSnapshot {
    val inProgress = books
        .filter { (it.lastReadAt > 0L || it.currentPage > 0) && !it.isFinished() }
        .sortedWith(
            compareByDescending<ComicBookEntity> { it.lastReadAt }
                .thenByDescending { it.currentPage }
                .thenBy { it.title.lowercase() }
        )

    if (inProgress.isEmpty()) return WidgetReadingsSnapshot()

    fun ComicBookEntity.toWidgetItem(): WidgetReadingItem {
        val total = pageCount.coerceAtLeast(0)
        val displayPage = if (total > 0) {
            (currentPage + 1).coerceIn(1, total)
        } else {
            (currentPage + 1).coerceAtLeast(1)
        }
        return WidgetReadingItem(
            documentUri = documentUri,
            title = title.ifBlank { fileName },
            percent = (progressFraction * 100f).roundToInt().coerceIn(0, 100),
            currentPageNumber = displayPage,
            pageCount = total,
            coverPath = coverPath
        )
    }

    val primary = inProgress.first().toWidgetItem()
    val secondary = inProgress.drop(1).take(2).map { it.toWidgetItem() }
    return WidgetReadingsSnapshot(primary = primary, secondary = secondary)
}

object ReadingProgressWidgetUpdater {
    fun requestUpdate(context: Context) {
        val appContext = context.applicationContext
        val manager = AppWidgetManager.getInstance(appContext)
        val component = ComponentName(appContext, ReadingProgressWidgetProvider::class.java)
        val ids = runCatching { manager.getAppWidgetIds(component) }.getOrNull() ?: return
        if (ids.isEmpty()) return
        val intent = Intent(appContext, ReadingProgressWidgetProvider::class.java).apply {
            action = AppWidgetManager.ACTION_APPWIDGET_UPDATE
            putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, ids)
        }
        runCatching { appContext.sendBroadcast(intent) }
    }
}

class ReadingProgressWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        if (appWidgetIds.isEmpty()) return
        val pendingResult = goAsync()
        val appContext = context.applicationContext
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                val books = runCatching {
                    AppDatabase.getInstance(appContext).libraryDao().getAllBooksOnce()
                }.getOrDefault(emptyList())
                val themeMode = runCatching {
                    ReaderPreferencesStore(appContext).preferences.first().themeMode
                }.getOrDefault(AppThemeMode.SYSTEM)
                val snapshot = selectWidgetReadings(books)
                for (widgetId in appWidgetIds) {
                    val views = buildRemoteViews(appContext, widgetId, snapshot, themeMode)
                    appWidgetManager.updateAppWidget(widgetId, views)
                }
            } finally {
                pendingResult?.finish()
            }
        }
    }

    override fun onAppWidgetOptionsChanged(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
        newOptions: Bundle?
    ) {
        super.onAppWidgetOptionsChanged(context, appWidgetManager, appWidgetId, newOptions)
        onUpdate(context, appWidgetManager, intArrayOf(appWidgetId))
    }

    companion object {
        const val EXTRA_OPEN_BOOK_URI = "com.example.widget.EXTRA_OPEN_BOOK_URI"

        private const val PRIMARY_COVER_MAX_WIDTH_PX = 280
        private const val PRIMARY_COVER_MAX_HEIGHT_PX = 420
        private const val PRIMARY_CORNER_RADIUS_PX = 6f

        private val LIGHT_PRIMARY_TEXT = Color.parseColor("#FF12151C")
        private val LIGHT_SECONDARY_TEXT = Color.parseColor("#FF4B5565")
        private val DARK_PRIMARY_TEXT = Color.WHITE
        private val DARK_SECONDARY_TEXT = Color.parseColor("#FFB8C2D1")

        internal fun buildRemoteViews(
            context: Context,
            appWidgetId: Int,
            snapshot: WidgetReadingsSnapshot,
            themeMode: AppThemeMode = AppThemeMode.SYSTEM
        ): RemoteViews {
            val localizedContext = createLocalizedContext(context)
            val views = RemoteViews(context.packageName, R.layout.widget_reading_progress)

            when (themeMode) {
                AppThemeMode.SYSTEM -> {
                    views.setImageViewResource(R.id.widget_bg_layer, R.drawable.widget_bg_container)
                    views.setTextColor(
                        R.id.widget_empty_title,
                        localizedContext.getColor(R.color.widget_text_primary)
                    )
                    views.setTextColor(
                        R.id.widget_empty_subtitle,
                        localizedContext.getColor(R.color.widget_text_secondary)
                    )
                    views.setTextColor(
                        R.id.widget_primary_eyebrow,
                        localizedContext.getColor(R.color.widget_text_secondary)
                    )
                    views.setTextColor(
                        R.id.widget_primary_title,
                        localizedContext.getColor(R.color.widget_text_primary)
                    )
                    views.setTextColor(
                        R.id.widget_primary_progress_text,
                        localizedContext.getColor(R.color.widget_text_secondary)
                    )
                }
                AppThemeMode.DARK -> {
                    views.setImageViewResource(R.id.widget_bg_layer, R.drawable.widget_bg_container_dark)
                    views.setTextColor(R.id.widget_empty_title, DARK_PRIMARY_TEXT)
                    views.setTextColor(R.id.widget_empty_subtitle, DARK_SECONDARY_TEXT)
                    views.setTextColor(R.id.widget_primary_eyebrow, DARK_SECONDARY_TEXT)
                    views.setTextColor(R.id.widget_primary_title, DARK_PRIMARY_TEXT)
                    views.setTextColor(R.id.widget_primary_progress_text, DARK_SECONDARY_TEXT)
                }
                AppThemeMode.LIGHT -> {
                    views.setImageViewResource(R.id.widget_bg_layer, R.drawable.widget_bg_container_light)
                    views.setTextColor(R.id.widget_empty_title, LIGHT_PRIMARY_TEXT)
                    views.setTextColor(R.id.widget_empty_subtitle, LIGHT_SECONDARY_TEXT)
                    views.setTextColor(R.id.widget_primary_eyebrow, LIGHT_SECONDARY_TEXT)
                    views.setTextColor(R.id.widget_primary_title, LIGHT_PRIMARY_TEXT)
                    views.setTextColor(R.id.widget_primary_progress_text, LIGHT_SECONDARY_TEXT)
                }
            }

            if (snapshot.isEmpty || snapshot.primary == null) {
                views.setViewVisibility(R.id.widget_empty_state, View.VISIBLE)
                views.setViewVisibility(R.id.widget_content_container, View.GONE)
                views.setTextViewText(
                    R.id.widget_empty_title,
                    localizedContext.getString(R.string.widget_empty_title)
                )
                views.setTextViewText(
                    R.id.widget_empty_subtitle,
                    localizedContext.getString(R.string.widget_empty_subtitle)
                )
                views.setOnClickPendingIntent(
                    R.id.widget_root,
                    createLaunchAppPendingIntent(context, appWidgetId * 10)
                )
                return views
            }

            views.setViewVisibility(R.id.widget_empty_state, View.GONE)
            views.setViewVisibility(R.id.widget_content_container, View.VISIBLE)

            val primary = snapshot.primary
            views.setTextViewText(
                R.id.widget_primary_eyebrow,
                localizedContext.getString(R.string.reading_continue_section)
            )
            views.setTextViewText(R.id.widget_primary_title, primary.title)
            val progressLine = if (primary.pageCount > 0) {
                localizedContext.getString(
                    R.string.widget_reading_page_of,
                    primary.currentPageNumber,
                    primary.pageCount
                )
            } else {
                localizedContext.getString(R.string.widget_reading_percent, primary.percent)
            }
            views.setTextViewText(R.id.widget_primary_progress_text, progressLine)

            bindCover(
                views = views,
                imageViewId = R.id.widget_primary_cover,
                coverPath = primary.coverPath,
                maxWidth = PRIMARY_COVER_MAX_WIDTH_PX,
                maxHeight = PRIMARY_COVER_MAX_HEIGHT_PX,
                cornerRadius = PRIMARY_CORNER_RADIUS_PX
            )
            val openPendingIntent = createOpenBookPendingIntent(
                context = context,
                documentUri = primary.documentUri,
                requestCode = appWidgetId * 10 + 1
            )
            views.setOnClickPendingIntent(R.id.widget_root, openPendingIntent)
            views.setOnClickPendingIntent(R.id.widget_content_container, openPendingIntent)

            return views
        }

        private fun createLocalizedContext(context: Context): Context {
            return runCatching {
                val lang = AppLocaleManager.readSavedLanguage(context)
                val cfg = AppLocaleManager.buildLocalizedConfiguration(
                    context.resources.configuration,
                    lang
                )
                context.createConfigurationContext(cfg)
            }.getOrDefault(context)
        }

        private fun createLaunchAppPendingIntent(context: Context, requestCode: Int): PendingIntent {
            val intent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            }
            return PendingIntent.getActivity(
                context,
                requestCode,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }

        private fun createOpenBookPendingIntent(
            context: Context,
            documentUri: String,
            requestCode: Int
        ): PendingIntent {
            val intent = Intent(context, MainActivity::class.java).apply {
                action = "com.example.widget.OPEN_BOOK_$requestCode"
                putExtra(EXTRA_OPEN_BOOK_URI, documentUri)
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            }
            return PendingIntent.getActivity(
                context,
                requestCode,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }

        private fun bindCover(
            views: RemoteViews,
            imageViewId: Int,
            coverPath: String?,
            maxWidth: Int,
            maxHeight: Int,
            cornerRadius: Float
        ) {
            val bitmap = decodeRoundedWidgetCoverBitmap(
                coverPath = coverPath,
                targetWidth = maxWidth,
                targetHeight = maxHeight,
                cornerRadius = cornerRadius
            )
            if (bitmap != null) {
                views.setImageViewBitmap(imageViewId, bitmap)
            } else {
                views.setImageViewResource(imageViewId, R.drawable.widget_cover_placeholder)
            }
        }

        internal fun decodeRoundedWidgetCoverBitmap(
            coverPath: String?,
            targetWidth: Int,
            targetHeight: Int,
            cornerRadius: Float
        ): Bitmap? {
            val path = coverPath?.trim().takeIf { !it.isNullOrEmpty() } ?: return null
            val file = File(path)
            if (!file.exists() || !file.isFile) return null
            return runCatching {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(path, bounds)
                if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

                var sampleSize = 1
                while ((bounds.outWidth / (sampleSize * 2)) >= targetWidth &&
                    (bounds.outHeight / (sampleSize * 2)) >= targetHeight
                ) {
                    sampleSize *= 2
                }
                val decodeOpts = BitmapFactory.Options().apply {
                    inSampleSize = sampleSize
                    inPreferredConfig = Bitmap.Config.ARGB_8888
                }
                val decoded = BitmapFactory.decodeFile(path, decodeOpts) ?: return null
                try {
                    fitInsideRounded(decoded, targetWidth, targetHeight, cornerRadius)
                } finally {
                    if (!decoded.isRecycled) decoded.recycle()
                }
            }.getOrNull()
        }

        private fun fitInsideRounded(
            source: Bitmap,
            maxWidth: Int,
            maxHeight: Int,
            cornerRadius: Float
        ): Bitmap {
            val srcW = source.width.coerceAtLeast(1).toFloat()
            val srcH = source.height.coerceAtLeast(1).toFloat()
            val scale = minOf(maxWidth.toFloat() / srcW, maxHeight.toFloat() / srcH)
            val outW = (srcW * scale).roundToInt().coerceAtLeast(1)
            val outH = (srcH * scale).roundToInt().coerceAtLeast(1)
            val output = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(output)
            val shader = BitmapShader(source, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
            val matrix = Matrix().apply {
                setScale(outW.toFloat() / srcW, outH.toFloat() / srcH)
            }
            shader.setLocalMatrix(matrix)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
                this.shader = shader
            }
            canvas.drawRoundRect(
                RectF(0f, 0f, outW.toFloat(), outH.toFloat()),
                cornerRadius,
                cornerRadius,
                paint
            )
            return output
        }
    }
}
