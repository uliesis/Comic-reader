package com.example

import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.content.res.Resources
import android.os.Bundle
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.data.local.LegacyStorageCleanup
import com.example.model.AppLanguage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import com.example.model.AppThemeMode
import com.example.ui.i18n.AppLocaleManager
import com.example.ui.i18n.ProvideAppLocale
import com.example.ui.library.LibraryViewModel
import com.example.ui.navigation.PanelFlowNavHost
import com.example.ui.reader.LocalVolumeKeyController
import com.example.ui.reader.VolumeKeyController
import com.example.ui.theme.PanelFlowTheme
import com.example.widget.ReadingProgressWidgetProvider
import com.example.widget.ReadingProgressWidgetUpdater

class MainActivity : ComponentActivity() {

    private val volumeKeyController = VolumeKeyController()
    private val pendingWidgetBookUri = MutableStateFlow<String?>(null)

    @Volatile
    private var currentAppLanguage: AppLanguage = AppLanguage.ENGLISH
    private var cachedResourcesLanguage: AppLanguage? = null
    private var cachedBaseConfig: Configuration? = null
    private var cachedLocalizedResources: Resources? = null

    override fun attachBaseContext(newBase: Context) {
        val savedLanguage = AppLocaleManager.readSavedLanguage(newBase)
        currentAppLanguage = savedLanguage
        AppLocaleManager.setLanguage(savedLanguage)
        val localizedConfig = AppLocaleManager.buildLocalizedConfiguration(
            newBase.resources.configuration,
            savedLanguage
        )
        super.attachBaseContext(newBase.createConfigurationContext(localizedConfig))
    }

    override fun getResources(): Resources {
        val superRes = super.getResources()
        val base = baseContext ?: return superRes
        val lang = currentAppLanguage
        val superConfig = superRes.configuration
        val cached = cachedLocalizedResources
        if (cached != null &&
            cachedResourcesLanguage == lang &&
            cachedBaseConfig != null &&
            cachedBaseConfig == superConfig
        ) {
            return cached
        }
        val localizedConfig = AppLocaleManager.buildLocalizedConfiguration(superConfig, lang)
        val localizedRes = base.createConfigurationContext(localizedConfig).resources
        cachedResourcesLanguage = lang
        cachedBaseConfig = Configuration(superConfig)
        cachedLocalizedResources = localizedRes
        return localizedRes
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        extractWidgetBookUri(intent)
        lifecycleScope.launch(Dispatchers.IO) {
            LegacyStorageCleanup.runOnce(applicationContext)
        }
        enableEdgeToEdge()
        setContent {
            val libraryViewModel: LibraryViewModel = viewModel()
            val state by libraryViewModel.uiState.collectAsStateWithLifecycle()
            val pendingOpenBookUri by pendingWidgetBookUri.collectAsStateWithLifecycle()
            val appLanguage = state.preferences.appLanguage

            // Synchronously update Activity resources and AppLocaleManager so any newly opened
            // Dialog, AlertDialog, ModalBottomSheet, or DropdownMenu resolves in the active language.
            currentAppLanguage = appLanguage
            AppLocaleManager.setLanguage(appLanguage)
            val appThemeMode = state.preferences.themeMode
            LaunchedEffect(appLanguage, appThemeMode) {
                AppLocaleManager.persistLanguageSync(applicationContext, appLanguage)
                ReadingProgressWidgetUpdater.requestUpdate(applicationContext)
            }

            val darkTheme = when (state.preferences.themeMode) {
                AppThemeMode.SYSTEM -> isSystemInDarkTheme()
                AppThemeMode.LIGHT -> false
                AppThemeMode.DARK -> true
            }
            val view = LocalView.current
            LaunchedEffect(darkTheme) {
                val controller = WindowCompat.getInsetsController(window, view)
                controller.isAppearanceLightStatusBars = !darkTheme
                controller.isAppearanceLightNavigationBars = !darkTheme
            }

            val isEInk = state.preferences.eInkMode
            CompositionLocalProvider(
                LocalVolumeKeyController provides volumeKeyController
            ) {
                ProvideAppLocale(language = appLanguage) {
                    PanelFlowTheme(
                        darkTheme = darkTheme,
                        dynamicColor = !isEInk,
                        eInkMode = isEInk
                    ) {
                        PanelFlowNavHost(
                            libraryViewModel = libraryViewModel,
                            pendingOpenBookUri = pendingOpenBookUri,
                            onConsumePendingOpenBookUri = { pendingWidgetBookUri.value = null }
                        )
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        extractWidgetBookUri(intent)
    }

    private fun extractWidgetBookUri(intent: Intent?) {
        val uri = intent?.getStringExtra(ReadingProgressWidgetProvider.EXTRA_OPEN_BOOK_URI)
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?: return
        pendingWidgetBookUri.value = uri
        intent.removeExtra(ReadingProgressWidgetProvider.EXTRA_OPEN_BOOK_URI)
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (volumeKeyController.isActive) {
            when (keyCode) {
                KeyEvent.KEYCODE_VOLUME_DOWN -> {
                    if (event?.repeatCount == 0) {
                        volumeKeyController.dispatchNext()
                    }
                    return true
                }
                KeyEvent.KEYCODE_VOLUME_UP -> {
                    if (event?.repeatCount == 0) {
                        volumeKeyController.dispatchPrev()
                    }
                    return true
                }
            }
        }
        return super.onKeyDown(keyCode, event)
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent?): Boolean {
        if (volumeKeyController.isActive &&
            (keyCode == KeyEvent.KEYCODE_VOLUME_DOWN || keyCode == KeyEvent.KEYCODE_VOLUME_UP)
        ) {
            return true
        }
        return super.onKeyUp(keyCode, event)
    }
}
