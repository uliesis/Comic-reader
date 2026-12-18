package com.example.data.local

import android.content.Context
import androidx.compose.runtime.Immutable
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.model.AppLanguage
import com.example.model.AppThemeMode
import com.example.model.ComicType
import com.example.model.FullPageFitMode
import com.example.model.LibraryDisplayLayout
import com.example.model.LibraryViewMode
import com.example.model.PageTurnAnimation
import com.example.model.PanelSwipeAction
import com.example.model.ReadingMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlin.math.abs

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "reader_preferences")

val DOUBLE_TAP_ZOOM_OPTIONS = listOf(1.5f, 2.0f, 2.5f, 3.0f)
const val DEFAULT_DOUBLE_TAP_ZOOM_SCALE = 2.5f

fun sanitizeDoubleTapZoomScale(value: Float): Float {
    if (!value.isFinite()) return DEFAULT_DOUBLE_TAP_ZOOM_SCALE
    return DOUBLE_TAP_ZOOM_OPTIONS.minByOrNull { abs(it - value) } ?: DEFAULT_DOUBLE_TAP_ZOOM_SCALE
}

@Immutable
data class ReaderPreferences(
    val defaultReadingMode: ReadingMode = ReadingMode.FULL_PAGE,
    val defaultComicType: ComicType = ComicType.COMIC,
    val showPanelGuides: Boolean = true,
    val dimOutsidePanel: Boolean = true,
    val autoRotateWidePanels: Boolean = false,
    val panelSwipeAction: PanelSwipeAction = PanelSwipeAction.CHANGE_PANEL,
    val themeMode: AppThemeMode = AppThemeMode.SYSTEM,
    val volumeKeysNavigate: Boolean = true,
    val doubleTapZoomScale: Float = DEFAULT_DOUBLE_TAP_ZOOM_SCALE,
    val pageTurnAnimation: PageTurnAnimation = PageTurnAnimation.BOOK_FLIP,
    val panelTransitionAnimated: Boolean = true,
    val eInkMode: Boolean = false,
    val keepScreenOn: Boolean = true,
    val libraryViewMode: LibraryViewMode = LibraryViewMode.SERIES,
    val libraryDisplayLayout: LibraryDisplayLayout = LibraryDisplayLayout.GRID,
    val libraryDefaultExpanded: Boolean = false,
    val fullPageFitMode: FullPageFitMode = FullPageFitMode.FIT_PAGE,
    val twoPageLandscapeEnabled: Boolean = true,
    val alwaysShowInPairs: Boolean = true,
    val autoUpdateEnabled: Boolean = true,
    val autoUpdateWifiOnly: Boolean = false,
    val lastUpdateCheckAtMs: Long = 0L,
    val skippedUpdateTag: String = "",
    val statsResetV2Completed: Boolean = false,
    val appLanguage: AppLanguage = AppLanguage.ENGLISH,
    val autoTranslateEnabled: Boolean = false,
    val preferBubbleZoomGuidedMode: Boolean = false,
    val autoPageBackgroundColor: Boolean = true,
    val autoMarginCrop: Boolean = false
) {
    val panelDragToPan: Boolean
        get() = panelSwipeAction == PanelSwipeAction.DRAG_TO_PAN
}

class ReaderPreferencesStore(private val context: Context) {

    private object Keys {
        val DEFAULT_READING_MODE = stringPreferencesKey("default_reading_mode")
        val DEFAULT_COMIC_TYPE = stringPreferencesKey("default_comic_type")
        val SHOW_PANEL_GUIDES = booleanPreferencesKey("show_panel_guides")
        val DIM_OUTSIDE_PANEL = booleanPreferencesKey("dim_outside_panel")
        val AUTO_ROTATE_WIDE_PANELS = booleanPreferencesKey("auto_rotate_wide_panels")
        val PANEL_DRAG_TO_PAN = booleanPreferencesKey("panel_drag_to_pan")
        val PANEL_SWIPE_ACTION = stringPreferencesKey("panel_swipe_action")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val VOLUME_KEYS_NAVIGATE = booleanPreferencesKey("volume_keys_navigate")
        val DOUBLE_TAP_ZOOM_SCALE = floatPreferencesKey("double_tap_zoom_scale")
        val PAGE_TURN_ANIMATION = stringPreferencesKey("page_turn_animation")
        val PANEL_TRANSITION_ANIMATED = booleanPreferencesKey("panel_transition_animated")
        val E_INK_MODE = booleanPreferencesKey("e_ink_mode")
        val KEEP_SCREEN_ON = booleanPreferencesKey("keep_screen_on")
        val LIBRARY_VIEW_MODE = stringPreferencesKey("library_view_mode")
        val LIBRARY_DISPLAY_LAYOUT = stringPreferencesKey("library_display_layout")
        val LIBRARY_DEFAULT_EXPANDED = booleanPreferencesKey("library_default_expanded")
        val FULL_PAGE_FIT_MODE = stringPreferencesKey("full_page_fit_mode")
        val TWO_PAGE_LANDSCAPE_ENABLED = booleanPreferencesKey("two_page_landscape_enabled")
        val ALWAYS_SHOW_IN_PAIRS = booleanPreferencesKey("always_show_in_pairs")
        val AUTO_UPDATE_ENABLED = booleanPreferencesKey("auto_update_enabled")
        val AUTO_UPDATE_WIFI_ONLY = booleanPreferencesKey("auto_update_wifi_only")
        val LAST_UPDATE_CHECK_AT_MS = longPreferencesKey("last_update_check_at_ms")
        val SKIPPED_UPDATE_TAG = stringPreferencesKey("skipped_update_tag")
        val STATS_RESET_V2_COMPLETED = booleanPreferencesKey("stats_reset_v2_completed")
        val APP_LANGUAGE = stringPreferencesKey("app_language")
        val AUTO_TRANSLATE_ENABLED = booleanPreferencesKey("auto_translate_enabled")
        val PREFER_BUBBLE_ZOOM_GUIDED_MODE = booleanPreferencesKey("prefer_bubble_zoom_guided_mode")
        val AUTO_PAGE_BACKGROUND_COLOR = booleanPreferencesKey("auto_page_background_color")
        val AUTO_MARGIN_CROP = booleanPreferencesKey("auto_margin_crop")
    }

    val preferences: Flow<ReaderPreferences> = context.dataStore.data.map { prefs ->
        val mode = prefs[Keys.DEFAULT_READING_MODE]
            ?.let { runCatching { ReadingMode.valueOf(it) }.getOrNull() }
            ?: ReadingMode.FULL_PAGE
        val type = prefs[Keys.DEFAULT_COMIC_TYPE]
            ?.let { runCatching { ComicType.valueOf(it) }.getOrNull() }
            ?: ComicType.COMIC
        val theme = prefs[Keys.THEME_MODE]
            ?.let { runCatching { AppThemeMode.valueOf(it) }.getOrNull() }
            ?: AppThemeMode.SYSTEM
        val doubleTapZoom = prefs[Keys.DOUBLE_TAP_ZOOM_SCALE]
            ?.let(::sanitizeDoubleTapZoomScale)
            ?: DEFAULT_DOUBLE_TAP_ZOOM_SCALE
        val pageTurnAnim = prefs[Keys.PAGE_TURN_ANIMATION]
            ?.let { runCatching { PageTurnAnimation.valueOf(it) }.getOrNull() }
            ?: PageTurnAnimation.BOOK_FLIP
        val swipeAction = prefs[Keys.PANEL_SWIPE_ACTION]
            ?.let { runCatching { PanelSwipeAction.valueOf(it) }.getOrNull() }
            ?: if (prefs[Keys.PANEL_DRAG_TO_PAN] == true) {
                PanelSwipeAction.DRAG_TO_PAN
            } else {
                PanelSwipeAction.CHANGE_PANEL
            }
        ReaderPreferences(
            defaultReadingMode = mode,
            defaultComicType = type,
            showPanelGuides = prefs[Keys.SHOW_PANEL_GUIDES] ?: true,
            dimOutsidePanel = prefs[Keys.DIM_OUTSIDE_PANEL] ?: true,
            autoRotateWidePanels = prefs[Keys.AUTO_ROTATE_WIDE_PANELS] ?: false,
            panelSwipeAction = swipeAction,
            themeMode = theme,
            volumeKeysNavigate = prefs[Keys.VOLUME_KEYS_NAVIGATE] ?: true,
            doubleTapZoomScale = doubleTapZoom,
            pageTurnAnimation = pageTurnAnim,
            panelTransitionAnimated = prefs[Keys.PANEL_TRANSITION_ANIMATED] ?: true,
            eInkMode = prefs[Keys.E_INK_MODE] ?: false,
            keepScreenOn = prefs[Keys.KEEP_SCREEN_ON] ?: true,
            libraryViewMode = prefs[Keys.LIBRARY_VIEW_MODE]
                ?.let { runCatching { LibraryViewMode.valueOf(it) }.getOrNull() }
                ?: LibraryViewMode.SERIES,
            libraryDisplayLayout = prefs[Keys.LIBRARY_DISPLAY_LAYOUT]
                ?.let { runCatching { LibraryDisplayLayout.valueOf(it) }.getOrNull() }
                ?: LibraryDisplayLayout.GRID,
            libraryDefaultExpanded = prefs[Keys.LIBRARY_DEFAULT_EXPANDED] ?: false,
            fullPageFitMode = prefs[Keys.FULL_PAGE_FIT_MODE]
                ?.let { runCatching { FullPageFitMode.valueOf(it) }.getOrNull() }
                ?: FullPageFitMode.FIT_PAGE,
            twoPageLandscapeEnabled = prefs[Keys.TWO_PAGE_LANDSCAPE_ENABLED] ?: true,
            alwaysShowInPairs = prefs[Keys.ALWAYS_SHOW_IN_PAIRS] ?: true,
            autoUpdateEnabled = prefs[Keys.AUTO_UPDATE_ENABLED] ?: true,
            autoUpdateWifiOnly = prefs[Keys.AUTO_UPDATE_WIFI_ONLY] ?: false,
            lastUpdateCheckAtMs = prefs[Keys.LAST_UPDATE_CHECK_AT_MS] ?: 0L,
            skippedUpdateTag = prefs[Keys.SKIPPED_UPDATE_TAG] ?: "",
            statsResetV2Completed = prefs[Keys.STATS_RESET_V2_COMPLETED] ?: false,
            appLanguage = prefs[Keys.APP_LANGUAGE]
                ?.let { runCatching { AppLanguage.valueOf(it) }.getOrNull() }
                ?: AppLanguage.ENGLISH,
            autoTranslateEnabled = prefs[Keys.AUTO_TRANSLATE_ENABLED] ?: false,
            preferBubbleZoomGuidedMode = prefs[Keys.PREFER_BUBBLE_ZOOM_GUIDED_MODE] ?: false,
            autoPageBackgroundColor = prefs[Keys.AUTO_PAGE_BACKGROUND_COLOR] ?: true,
            autoMarginCrop = prefs[Keys.AUTO_MARGIN_CROP] ?: false
        )
    }

    suspend fun setDefaultReadingMode(mode: ReadingMode) {
        context.dataStore.edit { it[Keys.DEFAULT_READING_MODE] = mode.name }
    }

    suspend fun setDefaultComicType(type: ComicType) {
        context.dataStore.edit { it[Keys.DEFAULT_COMIC_TYPE] = type.name }
    }

    suspend fun setShowPanelGuides(enabled: Boolean) {
        context.dataStore.edit { it[Keys.SHOW_PANEL_GUIDES] = enabled }
    }

    suspend fun setDimOutsidePanel(enabled: Boolean) {
        context.dataStore.edit { it[Keys.DIM_OUTSIDE_PANEL] = enabled }
    }

    suspend fun setAutoRotateWidePanels(enabled: Boolean) {
        context.dataStore.edit { it[Keys.AUTO_ROTATE_WIDE_PANELS] = enabled }
    }

    suspend fun setPanelSwipeAction(action: PanelSwipeAction) {
        context.dataStore.edit {
            it[Keys.PANEL_SWIPE_ACTION] = action.name
            it[Keys.PANEL_DRAG_TO_PAN] = (action == PanelSwipeAction.DRAG_TO_PAN)
        }
    }

    suspend fun setThemeMode(mode: AppThemeMode) {
        context.dataStore.edit { it[Keys.THEME_MODE] = mode.name }
    }

    suspend fun setVolumeKeysNavigate(enabled: Boolean) {
        context.dataStore.edit { it[Keys.VOLUME_KEYS_NAVIGATE] = enabled }
    }

    suspend fun setDoubleTapZoomScale(scale: Float) {
        context.dataStore.edit { it[Keys.DOUBLE_TAP_ZOOM_SCALE] = sanitizeDoubleTapZoomScale(scale) }
    }

    suspend fun setPageTurnAnimation(animation: PageTurnAnimation) {
        context.dataStore.edit { it[Keys.PAGE_TURN_ANIMATION] = animation.name }
    }

    suspend fun setPanelTransitionAnimated(animated: Boolean) {
        context.dataStore.edit { it[Keys.PANEL_TRANSITION_ANIMATED] = animated }
    }

    suspend fun setEInkMode(enabled: Boolean) {
        context.dataStore.edit { it[Keys.E_INK_MODE] = enabled }
    }

    suspend fun setKeepScreenOn(enabled: Boolean) {
        context.dataStore.edit { it[Keys.KEEP_SCREEN_ON] = enabled }
    }

    suspend fun setLibraryViewMode(mode: LibraryViewMode) {
        context.dataStore.edit { it[Keys.LIBRARY_VIEW_MODE] = mode.name }
    }

    suspend fun setLibraryDisplayLayout(layout: LibraryDisplayLayout) {
        context.dataStore.edit { it[Keys.LIBRARY_DISPLAY_LAYOUT] = layout.name }
    }

    suspend fun setLibraryDefaultExpanded(expanded: Boolean) {
        context.dataStore.edit { it[Keys.LIBRARY_DEFAULT_EXPANDED] = expanded }
    }

    suspend fun setFullPageFitMode(mode: FullPageFitMode) {
        context.dataStore.edit { it[Keys.FULL_PAGE_FIT_MODE] = mode.name }
    }

    suspend fun setTwoPageLandscapeEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.TWO_PAGE_LANDSCAPE_ENABLED] = enabled }
    }

    suspend fun setAlwaysShowInPairs(enabled: Boolean) {
        context.dataStore.edit { it[Keys.ALWAYS_SHOW_IN_PAIRS] = enabled }
    }

    suspend fun setAutoUpdateEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.AUTO_UPDATE_ENABLED] = enabled }
    }

    suspend fun setAutoUpdateWifiOnly(wifiOnly: Boolean) {
        context.dataStore.edit { it[Keys.AUTO_UPDATE_WIFI_ONLY] = wifiOnly }
    }

    suspend fun setLastUpdateCheckAtMs(timestampMs: Long) {
        context.dataStore.edit { it[Keys.LAST_UPDATE_CHECK_AT_MS] = timestampMs }
    }

    suspend fun setSkippedUpdateTag(tag: String) {
        context.dataStore.edit { it[Keys.SKIPPED_UPDATE_TAG] = tag }
    }

    suspend fun setStatsResetV2Completed(completed: Boolean) {
        context.dataStore.edit { it[Keys.STATS_RESET_V2_COMPLETED] = completed }
    }

    suspend fun setAppLanguage(language: AppLanguage) {
        com.example.ui.i18n.AppLocaleManager.persistLanguageSync(context, language)
        context.dataStore.edit { it[Keys.APP_LANGUAGE] = language.name }
    }

    suspend fun setAutoTranslateEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.AUTO_TRANSLATE_ENABLED] = enabled }
    }

    suspend fun setPreferBubbleZoomGuidedMode(enabled: Boolean) {
        context.dataStore.edit { it[Keys.PREFER_BUBBLE_ZOOM_GUIDED_MODE] = enabled }
    }

    suspend fun setAutoPageBackgroundColor(enabled: Boolean) {
        context.dataStore.edit { it[Keys.AUTO_PAGE_BACKGROUND_COLOR] = enabled }
    }

    suspend fun setAutoMarginCrop(enabled: Boolean) {
        context.dataStore.edit { it[Keys.AUTO_MARGIN_CROP] = enabled }
    }
}
