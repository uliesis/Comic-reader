package com.example.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.model.ComicType
import com.example.model.ReadingMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "reader_preferences")

data class ReaderPreferences(
    val defaultReadingMode: ReadingMode = ReadingMode.PANEL_BY_PANEL,
    val defaultComicType: ComicType = ComicType.COMIC,
    val showPanelGuides: Boolean = false,
    val dimOutsidePanel: Boolean = true,
    val useDarkTheme: Boolean = true
)

class ReaderPreferencesStore(private val context: Context) {

    private object Keys {
        val DEFAULT_READING_MODE = stringPreferencesKey("default_reading_mode")
        val DEFAULT_COMIC_TYPE = stringPreferencesKey("default_comic_type")
        val SHOW_PANEL_GUIDES = booleanPreferencesKey("show_panel_guides")
        val DIM_OUTSIDE_PANEL = booleanPreferencesKey("dim_outside_panel")
        val USE_DARK_THEME = booleanPreferencesKey("use_dark_theme")
    }

    val preferences: Flow<ReaderPreferences> = context.dataStore.data.map { prefs ->
        val mode = prefs[Keys.DEFAULT_READING_MODE]
            ?.let { runCatching { ReadingMode.valueOf(it) }.getOrNull() }
            ?: ReadingMode.PANEL_BY_PANEL
        val type = prefs[Keys.DEFAULT_COMIC_TYPE]
            ?.let { runCatching { ComicType.valueOf(it) }.getOrNull() }
            ?: ComicType.COMIC
        ReaderPreferences(
            defaultReadingMode = mode,
            defaultComicType = type,
            showPanelGuides = prefs[Keys.SHOW_PANEL_GUIDES] ?: false,
            dimOutsidePanel = prefs[Keys.DIM_OUTSIDE_PANEL] ?: true,
            useDarkTheme = prefs[Keys.USE_DARK_THEME] ?: true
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

    suspend fun setUseDarkTheme(enabled: Boolean) {
        context.dataStore.edit { it[Keys.USE_DARK_THEME] = enabled }
    }
}
