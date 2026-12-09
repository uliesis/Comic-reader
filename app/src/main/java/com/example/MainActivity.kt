package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.ui.library.LibraryViewModel
import com.example.ui.navigation.PanelFlowNavHost
import com.example.ui.theme.PanelFlowTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val libraryViewModel: LibraryViewModel = viewModel()
            val state by libraryViewModel.uiState.collectAsStateWithLifecycle()
            PanelFlowTheme(darkTheme = state.preferences.useDarkTheme) {
                PanelFlowNavHost(libraryViewModel = libraryViewModel)
            }
        }
    }
}
