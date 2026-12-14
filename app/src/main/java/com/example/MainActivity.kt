package com.example

import android.os.Bundle
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.model.AppThemeMode
import com.example.ui.i18n.AppLocaleManager
import com.example.ui.i18n.LocalAppLanguage
import com.example.ui.library.LibraryViewModel
import com.example.ui.navigation.PanelFlowNavHost
import com.example.ui.reader.LocalVolumeKeyController
import com.example.ui.reader.VolumeKeyController
import com.example.ui.theme.PanelFlowTheme

class MainActivity : ComponentActivity() {

    private val volumeKeyController = VolumeKeyController()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val libraryViewModel: LibraryViewModel = viewModel()
            val state by libraryViewModel.uiState.collectAsStateWithLifecycle()
            val appLanguage = state.preferences.appLanguage
            AppLocaleManager.setLanguage(appLanguage)

            val baseContext = LocalContext.current
            val baseConfig = LocalConfiguration.current
            val localizedConfig = remember(baseConfig, appLanguage) {
                AppLocaleManager.buildLocalizedConfiguration(baseConfig, appLanguage)
            }
            val localizedContext = remember(baseContext, appLanguage, localizedConfig) {
                AppLocaleManager.wrapContext(baseContext, appLanguage)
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
                LocalVolumeKeyController provides volumeKeyController,
                LocalAppLanguage provides appLanguage,
                LocalConfiguration provides localizedConfig,
                LocalContext provides localizedContext
            ) {
                PanelFlowTheme(
                    darkTheme = darkTheme,
                    dynamicColor = !isEInk,
                    eInkMode = isEInk
                ) {
                    PanelFlowNavHost(libraryViewModel = libraryViewModel)
                }
            }
        }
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
